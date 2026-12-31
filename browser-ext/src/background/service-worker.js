/**
 * passvault 扩展 service worker：
 * - 管理解锁状态（storage.session，仅浏览器会话内存，不落盘）
 * - WebDAV 同步（与 Android 端共用 passvault.kdbx）
 * - KDBX 编解码走 offscreen document（SW 没有 DOMParser）
 * - 给 content script / popup / options 提供消息接口
 */
import '../lib/match.js';
import '../lib/totp.js';
import '../lib/pvlt.js';
import '../lib/webdav.js';
import '../lib/fields.js';
import '../lib/update.js';
import '../lib/markdown.js';
import '../lib/types.js';
import '../lib/audit.js';
import '../lib/pwgen.js';
import '../lib/interop.js';
import '../lib/vaultops.js';
import '../lib/favicon.js';
import { callOffscreen, hasOffscreen, toBase64, fromBase64 } from './offscreen-client.js';

const CONFIG_KEY = 'pvConfig';
const CACHE_KEY = 'pvCache';
const SESSION_KEY = 'pvSession';
// 轻量解锁标记：popup 打开时直接读它判断是否已解锁，不必等 SW 冷启动或读整个 vault
const SESSION_META_KEY = 'pvSessionMeta';
// 上次检查扩展更新的结果（popup / options 直接读，不额外发网络请求）
const UPDATE_KEY = 'pvUpdateInfo';
const UPDATE_ALARM = 'pv-update-check';
const UPDATE_CHECK_INTERVAL_MIN = 720; // 12 小时
const UPDATE_AUTO_MAX_AGE_MS = 24 * 60 * 60 * 1000;
// 扩展偏好（主题 / 自动锁定 / 自动同步 / 在线网站图标）
const PREFS_KEY = 'pvPrefs';
const DEFAULT_PREFS = { theme: 'system', autoLockMin: 0, autoSync: true, onlineIcons: false, keepUnlocked: true };
// 解锁会话的本地加密副本：浏览器重启/扩展重载后 storage.session 清空时恢复解锁（可在设置里关闭）
const PERSIST_KEY = 'pvSessionPersist';
// 离线保存笔记时新增的图片/附件二进制（base64），等下次联网同步时写入远端 KDBX
const PENDING_BINARIES_KEY = 'pvPendingBinaries';
const LAST_ACTIVE_KEY = 'pvLastActiveAt';

const DEFAULT_CONFIG = { davUrl: '', davUser: '', davPass: '', davDir: 'passvault' };
// 解锁后解密出的 WebDAV 密码（仅 storage.session 内存，锁定时清除）
const DAV_PASS_KEY = 'pvDavPass';
// 未解锁时保存的新 WebDAV 密码暂存（仅 storage.session 内存），解锁后用主密码加密写入 pvConfig
const PENDING_DAV_PASS_KEY = 'pvPendingDavPass';
// 复制敏感内容后待清除的剪贴板记录（storage.session，仅内存）
const CLIPBOARD_PENDING_KEY = 'pvClipboardPending';
const CLIPBOARD_ALARM = 'pv-clipboard-clear';
const CLIPBOARD_CLEAR_DELAY_MS = 30 * 1000;

function pv() {
  return globalThis.PV;
}

// ---------- 存储 ----------

async function getRawConfig() {
  const r = await chrome.storage.local.get(CONFIG_KEY);
  return { ...DEFAULT_CONFIG, ...(r[CONFIG_KEY] || {}) };
}

async function encryptDavPass(mainPassword, davPass) {
  // pvlt.decrypt 会把明文 JSON.parse 回值，所以这里 JSON.stringify 一下
  const bytes = await pv().pvlt.encrypt(mainPassword, JSON.stringify(String(davPass)));
  return toBase64(bytes);
}

// 解密 davPassEnc：corrupt=true 表示密文本身损坏/格式非法（不是主密码错），调用方应忽略密文而不是报密码错误
async function decryptDavPassEx(mainPassword, enc) {
  if (!enc) return { value: '', corrupt: false };
  let bytes;
  try {
    bytes = fromBase64(enc);
  } catch (_) {
    return { value: '', corrupt: true };
  }
  if (!pv().pvlt.isPvlt(bytes)) return { value: '', corrupt: true };
  if (!mainPassword) return { value: '', corrupt: false };
  try {
    const v = await pv().pvlt.decrypt(mainPassword, bytes);
    return { value: typeof v === 'string' ? v : String(v == null ? '' : v), corrupt: false };
  } catch (e) {
    const msg = (e && e.message) || '';
    // AES-GCM 解密失败 = 主密码不对（或密文被篡改）；格式版本/迭代数/明文 JSON 异常 = 密文损坏
    return { value: '', corrupt: !/主密码错误或文件损坏/.test(msg) };
  }
}

async function decryptDavPass(mainPassword, enc) {
  const r = await decryptDavPassEx(mainPassword, enc);
  return r.value;
}

/** 写配置：WebDAV 密码只存主密码加密后的密文（davPassEnc），不把明文写进 storage.local */
async function storeConfig(cfg, davPassEnc, legacyDavPass) {
  const clean = {
    davUrl: String(cfg.davUrl || '').trim(),
    davUser: String(cfg.davUser || ''),
    davDir: String(cfg.davDir || 'passvault').trim() || 'passvault',
  };
  if (davPassEnc) clean.davPassEnc = davPassEnc;
  if (legacyDavPass) clean.davPass = legacyDavPass;
  await chrome.storage.local.set({ [CONFIG_KEY]: clean });
  return clean;
}

/**
 * 取配置（含解密后的 davPass，供扩展内部使用）：
 * - 已解锁：从 session 内存（pvDavPass）取；旧版明文/密文兜底
 * - 未解锁：只返回未解锁前暂存的新密码；已保存的密文无法解密 → davPass 为空、hasDavPass=true
 * - 兼容旧版明文 pvConfig.davPass：原样返回，解锁成功后迁移为密文
 */
async function getConfig() {
  const raw = await getRawConfig();
  const out = {
    davUrl: raw.davUrl || '',
    davUser: raw.davUser || '',
    davDir: raw.davDir || 'passvault',
    davPass: '',
    hasDavPass: !!(raw.davPassEnc || raw.davPass),
  };
  const r = await chrome.storage.session.get([DAV_PASS_KEY, PENDING_DAV_PASS_KEY]);
  const session = await getSession();
  if (session) {
    if (r[DAV_PASS_KEY]) out.davPass = r[DAV_PASS_KEY];
    else if (raw.davPass) {
      out.davPass = raw.davPass;
      if (!raw.davPassEnc && session.password) {
        // 升级场景：已解锁时顺手把旧版明文迁移为密文，之后 local 里不再留明文
        try {
          const enc = await encryptDavPass(session.password, raw.davPass);
          await storeConfig(raw, enc);
          await chrome.storage.session.set({ [DAV_PASS_KEY]: raw.davPass });
        } catch (_) {}
      }
    } else if (raw.davPassEnc && session.password) {
      out.davPass = await decryptDavPass(session.password, raw.davPassEnc);
      if (out.davPass) {
        // 浏览器重启后 session 里的 davPass 缓存丢失，解密成功后写回内存缓存
        try {
          await chrome.storage.session.set({ [DAV_PASS_KEY]: out.davPass });
        } catch (_) {}
      }
    }
  } else if (r[PENDING_DAV_PASS_KEY]) {
    out.davPass = r[PENDING_DAV_PASS_KEY];
  }
  return out;
}

async function getCache() {
  const r = await chrome.storage.local.get(CACHE_KEY);
  return r[CACHE_KEY] || null;
}

async function setCache(cache) {
  try {
    await chrome.storage.local.set({ [CACHE_KEY]: cache });
  } catch (_) {
    // 配额不足（未授予 unlimitedStorage 时 storage.local 只有 10MB）不抛错，避免解锁 / 保存整体失败
    return false;
  }
  invalidateBinariesCache();
  return true;
}

async function getPrefs() {
  const r = await chrome.storage.local.get(PREFS_KEY);
  return { ...DEFAULT_PREFS, ...(r[PREFS_KEY] && typeof r[PREFS_KEY] === 'object' ? r[PREFS_KEY] : {}) };
}

async function setPrefs(patch) {
  const cur = await getPrefs();
  const next = { ...cur };
  if (patch && typeof patch === 'object') {
    if (patch.theme === 'system' || patch.theme === 'light' || patch.theme === 'dark') next.theme = patch.theme;
    if (patch.autoLockMin != null) {
      const n = Number(patch.autoLockMin);
      if (Number.isFinite(n) && n >= 0) next.autoLockMin = Math.min(240, Math.floor(n));
    }
    if (patch.autoSync != null) next.autoSync = !!patch.autoSync;
    if (patch.onlineIcons != null) next.onlineIcons = !!patch.onlineIcons;
    if (patch.keepUnlocked != null) next.keepUnlocked = !!patch.keepUnlocked;
  }
  await chrome.storage.local.set({ [PREFS_KEY]: next });
  if (next.keepUnlocked === false) await clearPersistedSession();
  else if (patch && patch.keepUnlocked === true && cur.keepUnlocked === false) {
    const r = await chrome.storage.session.get(SESSION_KEY);
    if (r[SESSION_KEY]) await savePersistedSession(r[SESSION_KEY]);
  }
  return next;
}

async function getSession() {
  const r = await chrome.storage.session.get(SESSION_KEY);
  if (r[SESSION_KEY]) return r[SESSION_KEY];
  const persisted = await loadPersistedSession();
  if (!persisted) return null;
  // 浏览器重启/扩展重载后 storage.session 已清空，从本地加密副本恢复解锁会话；
  // unlockedAt 按恢复时刻重算，相当于重新开始自动锁定计时（不写 LAST_ACTIVE_KEY）
  const restored = { ...persisted, unlockedAt: Date.now() };
  await chrome.storage.session.set({
    [SESSION_KEY]: restored,
    [SESSION_META_KEY]: { unlockedAt: restored.unlockedAt, count: activeCount(restored.vault) },
  });
  return restored;
}

// 锁定/清空本机数据时通知 offscreen 释放最近一次解码缓存（主密码明文与附件二进制不残留）；offscreen 未创建时不新建
async function clearOffscreenCache() {
  try {
    if (!(await hasOffscreen())) return;
    await chrome.runtime.sendMessage({ target: 'offscreen', type: 'offscreen:clear' });
  } catch (_) {}
}

// 会话代数：自动锁定（maybeAutoLock 不在写锁内）可能在慢同步/慢保存进行中清掉会话；
// 写操作完成写回前核对代数，已锁定就不写回——否则在途请求会把锁定的会话复活（锁定优先）
let sessionEpoch = 0;

async function setSession(session) {
  if (session) {
    await chrome.storage.session.set({
      [SESSION_KEY]: session,
      [SESSION_META_KEY]: { unlockedAt: session.unlockedAt || Date.now(), count: activeCount(session.vault) },
    });
    await savePersistedSession(session);
  } else {
    sessionEpoch++;
    await chrome.storage.session.remove([
      SESSION_KEY,
      SESSION_META_KEY,
      LAST_ACTIVE_KEY,
      DAV_PASS_KEY,
      PENDING_DAV_PASS_KEY,
      CLIPBOARD_PENDING_KEY,
    ]);
    await clearPersistedSession();
    invalidateBinariesCache();
    await clearOffscreenCache();
  }
}

/** 慢操作写回会话前核对会话代数：期间被自动锁定/清空则不写回（写回中途被锁定则再清一次），返回是否写入成功 */
async function setSessionChecked(epoch, session) {
  if (epoch !== sessionEpoch) return false;
  await setSession(session);
  if (epoch !== sessionEpoch) {
    await setSession(null);
    return false;
  }
  return true;
}

// ---------- 解锁会话持久化（浏览器重启后保持解锁） ----------
// 会话里含主密码，落盘前用扩展 id 派生密钥做 AES-GCM 加密（本机混淆，不是端到端保护）。
// 手动锁定 / 自动锁定超时 / 清空本机数据 / 关闭开关都会清除本地副本。
async function persistSessionKey() {
  const id = (chrome.runtime && chrome.runtime.id) || 'passvault';
  const material = await crypto.subtle.importKey('raw', new TextEncoder().encode(id), 'PBKDF2', false, ['deriveKey']);
  return crypto.subtle.deriveKey(
    { name: 'PBKDF2', salt: new TextEncoder().encode('passvault-session-persist-v1'), iterations: 1000, hash: 'SHA-256' },
    material,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt'],
  );
}

async function savePersistedSession(session) {
  try {
    const prefs = await getPrefs();
    if (prefs.keepUnlocked === false) return;
    const key = await persistSessionKey();
    const nonce = crypto.getRandomValues(new Uint8Array(12));
    const ct = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv: nonce }, key, new TextEncoder().encode(JSON.stringify(session))));
    await chrome.storage.local.set({ [PERSIST_KEY]: { v: 1, n: toBase64(nonce), c: toBase64(ct) } });
  } catch (_) {}
}

async function loadPersistedSession() {
  try {
    const r = await chrome.storage.local.get(PERSIST_KEY);
    const p = r[PERSIST_KEY];
    if (!p || p.v !== 1 || typeof p.n !== 'string' || typeof p.c !== 'string') return null;
    const key = await persistSessionKey();
    const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: fromBase64(p.n) }, key, fromBase64(p.c));
    const s = JSON.parse(new TextDecoder().decode(plain));
    if (!s || typeof s.password !== 'string' || !s.password || !s.vault || !Array.isArray(s.vault.items)) return null;
    return s;
  } catch (_) {
    return null;
  }
}

async function clearPersistedSession() {
  try {
    await chrome.storage.local.remove(PERSIST_KEY);
  } catch (_) {}
}

// ---------- 笔记图片/附件二进制缓存（SW 内存，按需从 cache.kdbx 解码） ----------

let binariesCache = null;

function invalidateBinariesCache() {
  binariesCache = null;
}

async function getAllBinaries() {
  if (binariesCache) return binariesCache;
  const session = await getSession();
  if (!session) return {};
  const cache = await getCache();
  if (!cache || !cache.kdbx) return {};
  try {
    const res = await callOffscreen({ type: 'offscreen:read-binaries', kdbx: cache.kdbx, password: session.password });
    if (res && res.ok && res.binaries) {
      binariesCache = res.binaries;
      return binariesCache;
    }
  } catch (_) {}
  return {};
}

// ---------- 离线待同步的二进制变更（storage.local） ----------

async function getPendingBinaries() {
  const r = await chrome.storage.local.get(PENDING_BINARIES_KEY);
  const p = r[PENDING_BINARIES_KEY];
  return p && typeof p === 'object' ? p : {};
}

async function setPendingBinaries(map) {
  if (map && Object.keys(map).length) await chrome.storage.local.set({ [PENDING_BINARIES_KEY]: map });
  else await chrome.storage.local.remove(PENDING_BINARIES_KEY);
}

async function savePendingBinaries(ops) {
  if (!ops || !Object.keys(ops).length) return;
  const cur = await getPendingBinaries();
  await setPendingBinaries(mergeBinaryOps(cur, ops));
}

async function clearPendingBinaries(itemIds) {
  const cur = await getPendingBinaries();
  let changed = false;
  for (const id of itemIds || []) {
    if (cur[id]) {
      delete cur[id];
      changed = true;
    }
  }
  if (changed) await setPendingBinaries(cur);
}

/** 合并 binaryOps：{ itemId: { add: [{name,data}], remove: [name] } } */
function mergeBinaryOps(a, b) {
  const out = {};
  for (const src of [a, b]) {
    if (!src || typeof src !== 'object') continue;
    for (const [id, ops] of Object.entries(src)) {
      if (!ops) continue;
      const cur = out[id] || (out[id] = { add: [], remove: [] });
      for (const add of ops.add || []) {
        if (!add || !add.name) continue;
        const idx = cur.add.findIndex((x) => x.name === add.name);
        if (idx >= 0) cur.add[idx] = { name: String(add.name), data: String(add.data || '') };
        else cur.add.push({ name: String(add.name), data: String(add.data || '') });
      }
      for (const name of ops.remove || []) {
        if (!cur.remove.includes(String(name))) cur.remove.push(String(name));
      }
    }
  }
  for (const id of Object.keys(out)) {
    if (!out[id].add.length && !out[id].remove.length) delete out[id];
  }
  return out;
}

function hasBinaryOps(ops) {
  return !!ops && Object.keys(ops).some((id) => {
    const o = ops[id];
    return o && ((o.add && o.add.length) || (o.remove && o.remove.length));
  });
}

// ---------- 自动锁定（按偏好 autoLockMin，最后一次操作后超时锁定） ----------

async function maybeAutoLock() {
  try {
    const prefs = await getPrefs();
    if (!(prefs.autoLockMin > 0)) return false;
    const session = await getSession();
    if (!session) return false;
    const r = await chrome.storage.session.get(LAST_ACTIVE_KEY);
    const last = Number(r[LAST_ACTIVE_KEY]) || session.unlockedAt || 0;
    if (last && Date.now() - last > prefs.autoLockMin * 60000) {
      await clearPendingClipboard().catch(() => {});
      await setSession(null);
      return true;
    }
  } catch (_) {}
  return false;
}

async function touchActivity() {
  try {
    await chrome.storage.session.set({ [LAST_ACTIVE_KEY]: Date.now() });
  } catch (_) {}
}

function makeDav(cfg) {
  const webdav = pv().webdav;
  return new webdav.WebDavClient({
    url: cfg.davUrl,
    user: cfg.davUser,
    pass: cfg.davPass,
    dir: cfg.davDir || 'passvault',
  });
}

// ---------- 编解码（经 offscreen） ----------

async function decodeKdbx(kdbxBase64, password) {
  return callOffscreen({ type: 'offscreen:decode-kdbx', kdbx: kdbxBase64, password });
}

async function encodeKdbx(vault, password, baseKdbxBase64, binaryOps, basePassword) {
  return callOffscreen({
    type: 'offscreen:encode-kdbx',
    vault,
    password,
    // 远端原始 KDBX（base64）：编码时从里面保留笔记图片/附件等二进制池（与 Android 端共用）
    baseKdbx: baseKdbxBase64 || null,
    binaryOps: binaryOps || null,
    // baseKdbx 的加密密码：仅改主密码时与 password 不同（baseKdbx 还是旧密码加密的）
    basePassword: basePassword || null,
  });
}

// 规范化 vault：畸形导入（.pvault / JSON）或异常 KDBX 里的非字符串字段、null 条目、缺失/重复 id 会让列表/搜索/导出崩溃或丢条目，这里统一兜底
function normalizeVault(vault) {
  const v = vault && typeof vault === 'object' ? vault : {};
  // 顶层 app/format/rev/updatedAt 类型规范化（对齐 Android Interop.parsePvaultJson，共享向量 interop/pvault-top-cases.json）
  pv().vaultops.normalizeVaultTop(v);
  v.items = (Array.isArray(v.items) ? v.items : []).filter((it) => it && typeof it === 'object');
  const seenIds = new Set();
  for (const item of v.items) {
    let id = item.id == null ? '' : String(item.id);
    if (!id || seenIds.has(id)) id = crypto.randomUUID();
    item.id = id;
    seenIds.add(id);
    item.type = item.type == null ? 'password' : String(item.type);
    const vo = pv().vaultops;
    const clean = (v) => vo.sanitizeText(v);
    item.title = clean(item.title == null ? '' : item.title).trim();
    const rawFields = item.fields && typeof item.fields === 'object' ? item.fields : {};
    item.fields = vo.trimPlainFields(rawFields);
    item.entries = (Array.isArray(item.entries) ? item.entries : [])
      .filter((e) => e && typeof e === 'object')
      .map((e) => {
        const key = clean(e.key == null ? '' : e.key).trim();
        const value = clean(e.value == null ? '' : e.value);
        return { key, value: e.secret ? value : value.trim(), secret: !!e.secret };
      });
    item.tags = vo.cleanTags(item.tags);
    // item 级畸形类型规范化（对齐 Android parsePvaultJson，共享向量 interop/pvault-item-cases.json）
    vo.normalizeVaultItemTop(item);
  }
  return v;
}

function activeCount(vault) {
  return (vault.items || []).filter((i) => !i.deleted).length;
}

// ---------- 同步基线（对齐 Android 端三方合并） ----------

const BASE_KEY = 'pvBaseHashes';

async function getBaseHashes() {
  const r = await chrome.storage.local.get(BASE_KEY);
  return r[BASE_KEY] && typeof r[BASE_KEY] === 'object' ? r[BASE_KEY] : {};
}

/** 记录「上次与远端一致时」的条目指纹（id → sha256），供下次三方合并识别谁改了什么 */
async function setBaseHashes(vault) {
  const map = {};
  for (const item of (vault && vault.items) || []) {
    if (!item || !item.id) continue;
    map[item.id] = await fingerprintHash(item);
  }
  await chrome.storage.local.set({ [BASE_KEY]: map });
}

async function clearBaseHashes() {
  await chrome.storage.local.remove(BASE_KEY);
}

/** 条目指纹：复刻 Android 端 App.itemFingerprint 的字段顺序与拼接规则 */
function itemFingerprint(item) {
  const f = item.fields || {};
  let s = '';
  s += String(item.type || '') + '|' + String(item.title || '') + '|' + String(!!item.favorite) + '|' + String(!!item.deleted) + '|';
  s += (item.noteOrder == null ? 'null' : String(item.noteOrder)) + '|' + String(item.createdAt || 0) + '|';
  s += (Array.isArray(item.tags) ? item.tags.slice().sort().join(',') : '');
  for (const k of Object.keys(f).sort()) s += '|' + k + '=' + (f[k] == null ? '' : String(f[k]));
  const entries = Array.isArray(item.entries) ? item.entries.slice() : [];
  entries.sort((a, b) => {
    if ((a.key || '') !== (b.key || '')) return (a.key || '') < (b.key || '') ? -1 : 1;
    if ((a.value || '') !== (b.value || '')) return (a.value || '') < (b.value || '') ? -1 : 1;
    return 0;
  });
  for (const e of entries) s += '|e:' + (e.key || '') + '=' + (e.value || '') + String(!!e.secret);
  return s;
}

async function fingerprintHash(item) {
  const data = new TextEncoder().encode(itemFingerprint(item));
  const digest = await crypto.subtle.digest('SHA-256', data);
  return Array.from(new Uint8Array(digest), (b) => b.toString(16).padStart(2, '0')).join('');
}

/** 冲突副本正文指纹：去掉标题/收藏/删除/时间戳与 conflictOf、history 后比较，避免重试时重复复制 */
function conflictBodyFingerprint(item) {
  const fields = {};
  for (const k of Object.keys(item.fields || {})) {
    if (k === 'conflictOf' || k === 'history') continue;
    fields[k] = item.fields[k];
  }
  return itemFingerprint({ ...item, title: '', favorite: false, deleted: false, createdAt: 0, updatedAt: 0, fields });
}

/** 两份 vault 的条目集合（按 id 的指纹）是否不同；忽略顺序与 rev/updatedAt */
async function vaultsDiffer(a, b) {
  const ha = new Map();
  for (const it of (a && a.items) || []) ha.set(it.id, await fingerprintHash(it));
  const hb = new Map();
  for (const it of (b && b.items) || []) hb.set(it.id, await fingerprintHash(it));
  if (ha.size !== hb.size) return true;
  for (const [id, h] of ha) if (hb.get(id) !== h) return true;
  return false;
}

function conflictTimeLabel(ms) {
  const d = new Date(ms);
  const p = (n) => String(n).padStart(2, '0');
  return p(d.getMonth() + 1) + '-' + p(d.getDate()) + ' ' + p(d.getHours()) + ':' + p(d.getMinutes());
}

/** 对齐 Android 端 History.stripNonPassword：冲突副本只保留「修改密码」历史，去掉旧版遗留动作/未知字段，old 为空时省略 */
function stripNonPasswordHistory(fields) {
  if (!fields || typeof fields !== 'object' || !Object.prototype.hasOwnProperty.call(fields, 'history')) return;
  let list = [];
  try {
    const parsed = JSON.parse(fields.history || '[]');
    if (Array.isArray(parsed)) list = parsed;
  } catch (_) {
    list = [];
  }
  const keep = [];
  for (const h of list) {
    if (!h || h.a !== '修改密码') continue;
    const entry = { t: Number(h.t) || 0, a: '修改密码' };
    if (h.old != null) entry.old = String(h.old);
    keep.push(entry);
  }
  if (keep.length) fields.history = JSON.stringify(keep);
  else delete fields.history;
}

/**
 * 三方合并：base 是上次成功同步时的条目指纹（与 Android 端 App.mergeVaults 同一套规则）。
 * - 只有一方改过的条目取改过的那一方
 * - 双方都改过的同一条目：保留 updatedAt 较新的胜者，败者复制成「冲突副本」条目（fields.conflictOf = 胜者 id）
 * - 没有基线时退回按 updatedAt 取新
 * 返回合并后的 vault（与远端不同时 syncNow/saveLogin 会上传）。
 */
async function mergeVaults(localVault, remoteVault, base) {
  const localItems = (localVault && localVault.items) || [];
  const remoteItems = (remoteVault && remoteVault.items) || [];
  const localMap = new Map(localItems.map((i) => [i.id, i]));
  const remoteMap = new Map(remoteItems.map((i) => [i.id, i]));
  const ids = [];
  const seen = new Set();
  for (const id of [...localMap.keys(), ...remoteMap.keys()]) {
    if (!seen.has(id)) {
      seen.add(id);
      ids.push(id);
    }
  }
  const out = [];

  const isConflictCopyOf = (item, winnerId, loser) =>
    item.id !== winnerId &&
    (item.fields || {}).conflictOf === winnerId &&
    conflictBodyFingerprint(item) === conflictBodyFingerprint(loser);

  const addConflictCopy = (loser, winnerId) => {
    if (localItems.some((it) => isConflictCopyOf(it, winnerId, loser))) return;
    if (out.some((it) => isConflictCopyOf(it, winnerId, loser))) return;
    const now = Date.now();
    const copy = {
      ...structuredClone(loser),
      id: crypto.randomUUID(),
      title: String(loser.title || '') + ' (冲突副本 ' + conflictTimeLabel(now) + ')',
      favorite: false,
      deleted: false,
      createdAt: now,
      updatedAt: now,
      tags: Array.isArray(loser.tags) ? loser.tags.slice() : [],
      fields: { ...(loser.fields || {}) },
      entries: (loser.entries || []).map((e) => ({ ...e })),
    };
    copy.fields.conflictOf = winnerId;
    stripNonPasswordHistory(copy.fields);
    out.push(copy);
  };

  for (const id of ids) {
    const l = localMap.get(id);
    const r = remoteMap.get(id);
    const b = base[id] || null;
    if (!l && !r) continue;
    if (!l) {
      // 本地没有：本地删除，或远端新增
      if (b && r && (await fingerprintHash(r)) === b) continue; // 本地删除，远端未改 → 保持删除
      if (r) out.push(r);
      continue;
    }
    if (!r) {
      // 远端没有：远端删除，或本地新增
      if (b && (await fingerprintHash(l)) === b) continue; // 远端删除，本地未改 → 跟随删除
      out.push(l);
      continue;
    }
    const lf = await fingerprintHash(l);
    const rf = await fingerprintHash(r);
    if (lf === rf) {
      out.push(l);
      continue;
    }
    if (!b) {
      // 没有基线：按 updatedAt 取新（同毫秒按指纹收敛）
      if (l.updatedAt > r.updatedAt) out.push(l);
      else if (l.updatedAt < r.updatedAt) out.push(r);
      else if (lf > rf) out.push(l);
      else out.push(r);
      continue;
    }
    const lChanged = lf !== b;
    const rChanged = rf !== b;
    if (lChanged && !rChanged) {
      out.push(l);
    } else if (!lChanged && rChanged) {
      out.push(r);
    } else if (!lChanged && !rChanged) {
      out.push(l);
    } else if (l.deleted && r.deleted) {
      out.push(l.updatedAt >= r.updatedAt ? l : r);
    } else if (l.deleted) {
      out.push(r); // 删除 vs 编辑：编辑优先，避免内容丢失
    } else if (r.deleted) {
      out.push(l);
    } else {
      const winner = l.updatedAt >= r.updatedAt ? l : r;
      const loser = winner === l ? r : l;
      out.push(winner);
      addConflictCopy(loser, winner.id);
    }
  }

  const items = out
    .map((it) => structuredClone(it))
    .sort((a, b) => (b.updatedAt || 0) - (a.updatedAt || 0));
  return {
    ...structuredClone(remoteVault),
    rev: Math.max(localVault.rev || 1, remoteVault.rev || 1) + 1,
    updatedAt: Date.now(),
    items,
  };
}

// ---------- 扩展更新检查 ----------

function currentVersion() {
  try {
    return (chrome.runtime.getManifest && chrome.runtime.getManifest().version) || '';
  } catch (_) {
    return '';
  }
}

async function getUpdateInfo() {
  const r = await chrome.storage.local.get(UPDATE_KEY);
  const info = r[UPDATE_KEY];
  return info && typeof info === 'object' ? info : null;
}

/** 检查 GitHub Releases 里是否有比当前 manifest.version 更新的扩展 zip */
async function checkForUpdate() {
  const version = currentVersion();
  const res = await pv().update.checkForUpdate({
    current: version,
    fetch: (url, init) => fetch(url, init),
  });
  if (!res.ok) return res;
  const info = {
    current: res.current,
    latest: res.latest,
    hasUpdate: res.hasUpdate,
    url: res.url,
    releaseUrl: res.releaseUrl,
    assetName: res.assetName,
    checkedAt: res.checkedAt,
  };
  await chrome.storage.local.set({ [UPDATE_KEY]: info });
  return { ok: true, ...info, version };
}

function ensureUpdateAlarm() {
  if (!chrome.alarms || !chrome.alarms.create) return;
  try {
    if (typeof chrome.alarms.get === 'function') {
      chrome.alarms.get(UPDATE_ALARM, (existing) => {
        if (existing) return;
        try {
          chrome.alarms.create(UPDATE_ALARM, { periodInMinutes: UPDATE_CHECK_INTERVAL_MIN });
        } catch (_) {}
      });
    } else {
      chrome.alarms.create(UPDATE_ALARM, { periodInMinutes: UPDATE_CHECK_INTERVAL_MIN });
    }
  } catch (_) {}
}

/** 距上次检查超过 24 小时就后台检查一次（失败静默，不影响使用） */
async function maybeAutoCheckUpdate() {
  try {
    const info = await getUpdateInfo();
    if (info && Date.now() - (info.checkedAt || 0) < UPDATE_AUTO_MAX_AGE_MS) return;
    await checkForUpdate();
  } catch (_) {}
}

function initUpdateScheduling() {
  try {
    if (chrome.runtime.onInstalled) {
      chrome.runtime.onInstalled.addListener(() => {
        ensureUpdateAlarm();
        checkForUpdate().catch(() => {});
      });
    }
    if (chrome.runtime.onStartup) {
      chrome.runtime.onStartup.addListener(() => {
        ensureUpdateAlarm();
        checkForUpdate().catch(() => {});
      });
    }
    if (chrome.alarms && chrome.alarms.onAlarm) {
      chrome.alarms.onAlarm.addListener((alarm) => {
        if (alarm && alarm.name === UPDATE_ALARM) checkForUpdate().catch(() => {});
        if (alarm && alarm.name === CLIPBOARD_ALARM) clearPendingClipboard().catch(() => {});
      });
    }
  } catch (_) {}
  ensureUpdateAlarm();
  maybeAutoCheckUpdate();
}

// ---------- 业务 ----------

async function getStatus() {
  const cfg = await getRawConfig();
  const session = await getSession();
  const cache = await getCache();
  const prefs = await getPrefs();
  const version = currentVersion();
  const updateInfo = await getUpdateInfo();
  const update =
    updateInfo && updateInfo.hasUpdate && pv().update.compareVersions(updateInfo.latest, version) > 0
      ? { latest: updateInfo.latest, url: updateInfo.url, releaseUrl: updateInfo.releaseUrl, checkedAt: updateInfo.checkedAt }
      : null;
  return {
    ok: true,
    version,
    update,
    prefs,
    locked: !session,
    configured: !!cfg.davUrl,
    davUrl: cfg.davUrl || '',
    davUser: cfg.davUser || '',
    davDir: cfg.davDir || '',
    hasCache: !!(cache && cache.kdbx),
    itemCount: session ? activeCount(session.vault) : 0,
    offline: !!(session && session.offline),
  };
}

async function saveConfig(msg) {
  const incoming = msg.config || {};
  const raw = await getRawConfig();
  const session = await getSession();
  const unlocked = !!session;
  const newPass = String(incoming.davPass || '');
  let enc = raw.davPassEnc || '';
  if (newPass) {
    if (unlocked) {
      if (!session || !session.password) return { ok: false, error: '保险库已锁定，无法加密保存密码' };
      enc = await encryptDavPass(session.password, newPass);
      await chrome.storage.session.set({ [DAV_PASS_KEY]: newPass });
      await chrome.storage.session.remove(PENDING_DAV_PASS_KEY);
    } else {
      // 未解锁时拿不到主密码：新密码先只放 storage.session（内存），解锁后加密写入 pvConfig
      await chrome.storage.session.set({ [PENDING_DAV_PASS_KEY]: newPass });
    }
  }
  // 留空保持原值：已有密文保留密文；旧版明文（无密文）原样保留，等解锁后迁移
  const legacy = !newPass && !enc && raw.davPass ? raw.davPass : '';
  await storeConfig(incoming, enc, legacy);
  const status = await getStatus();
  return { ...status, pendingPassEncrypt: !!newPass && !unlocked };
}

async function testConfig(cfg) {
  const webdav = pv().webdav;
  const err = webdav.validateServerUrl(cfg && cfg.davUrl);
  if (err) return { ok: false, error: err };
  let pass = String((cfg && cfg.davPass) || '');
  if (!pass) {
    const saved = await getConfig();
    pass = saved.davPass || '';
    if (!pass && saved.hasDavPass) {
      return { ok: false, error: '已保存的 WebDAV 密码需要先解锁保险库才能测试' };
    }
  }
  try {
    const client = new webdav.WebDavClient({
      url: cfg.davUrl,
      user: cfg.davUser,
      pass,
      dir: cfg.davDir || 'passvault',
    });
    await client.test();
    return { ok: true };
  } catch (e) {
    return { ok: false, error: e.message || String(e) };
  }
}

/** 解锁成功后收尾：明文 WebDAV 密码只放 storage.session；首次保存 / 旧明文 / 未解锁暂存的密码用主密码加密写入 pvConfig */
async function finishUnlock(password, davPass, passSource, raw) {
  if (davPass) await chrome.storage.session.set({ [DAV_PASS_KEY]: davPass });
  if (davPass && passSource !== 'enc') {
    const enc = await encryptDavPass(password, davPass);
    await storeConfig(raw, enc);
  } else if (raw.davPass) {
    // 旧版明文：解锁后删掉明文（有密文则保留密文）
    await storeConfig(raw, raw.davPassEnc || '');
  }
  if (passSource === 'pending') await chrome.storage.session.remove(PENDING_DAV_PASS_KEY);
}

async function unlock(password) {
  if (!password) return { ok: false, error: '请输入保险库密码' };
  const raw = await getRawConfig();
  const pendingR = await chrome.storage.session.get(PENDING_DAV_PASS_KEY);
  let davPass = '';
  let passSource = 'none';
  let davPassCorrupt = false;
  let davPassUndecrypted = false;
  let davPassWarning = '';
  const corruptWarning = '已保存的 WebDAV 密码密文已损坏，已忽略；请在设置里重新填写并保存 WebDAV 密码';
  if (pendingR[PENDING_DAV_PASS_KEY]) {
    davPass = pendingR[PENDING_DAV_PASS_KEY];
    passSource = 'pending';
  } else if (raw.davPassEnc) {
    const dec = await decryptDavPassEx(password, raw.davPassEnc);
    if (dec.corrupt) {
      // 保存的 WebDAV 密码密文格式非法：忽略密文（不删除，重新保存 WebDAV 密码会覆盖），跳过 WebDAV 直接用本地缓存解锁
      davPassCorrupt = true;
      davPassWarning = corruptWarning;
    } else if (!dec.value) {
      // 密文格式有效但解不开：可能是主密码错，也可能是密文被篡改；先用本地缓存验证主密码再决定
      davPassUndecrypted = true;
    } else {
      davPass = dec.value;
      passSource = 'enc';
    }
  } else if (raw.davPass) {
    davPass = raw.davPass;
    passSource = 'legacy';
  }
  const cfg = { davUrl: raw.davUrl, davUser: raw.davUser, davDir: raw.davDir, davPass };
  const cache = await getCache();
  const skipDav = davPassCorrupt || davPassUndecrypted;

  let remote = null;
  let remoteErr = null;
  if (cfg.davUrl && !skipDav) {
    try {
      remote = await makeDav(cfg).getKdbx();
    } catch (e) {
      remoteErr = e;
    }
  }

  if (remote) {
    const res = await decodeKdbx(toBase64(remote.bytes), password);
    if (!res.ok) return res;
    const vault = normalizeVault(res.vault);
    await setSession({
      vault,
      password,
      etag: remote.etag || null,
      lastModified: remote.lastModified || null,
      unlockedAt: Date.now(),
      offline: false,
    });
    await finishUnlock(password, davPass, passSource, raw);
    await setCache({
      kdbx: toBase64(remote.bytes),
      etag: remote.etag || null,
      lastModified: remote.lastModified || null,
    });
    // 刚与远端一致：记录基线，供后续三方合并识别本机/其他设备的修改
    await setBaseHashes(vault);
    return { ok: true, source: 'remote', count: activeCount(vault) };
  }

  // WebDAV 认证失败不降级到缓存，直接报错
  if (remoteErr && (remoteErr.code === 401 || remoteErr.code === 403)) {
    return { ok: false, error: remoteErr.message };
  }

  if (cache && cache.kdbx) {
    const res = await decodeKdbx(cache.kdbx, password);
    if (!res.ok) {
      if (davPassUndecrypted) return { ok: false, error: '保险库密码错误' };
      return res;
    }
    const vault = normalizeVault(res.vault);
    if (davPassUndecrypted) {
      // 主密码能解开本地缓存，说明密码正确，是保存的 WebDAV 密码密文被篡改/损坏
      davPassCorrupt = true;
      davPassWarning = corruptWarning;
    }
    await setSession({
      vault,
      password,
      etag: cache.etag || null,
      lastModified: cache.lastModified || null,
      unlockedAt: Date.now(),
      offline: !!remoteErr || skipDav,
    });
    await finishUnlock(password, davPass, passSource, raw);
    return {
      ok: true,
      source: 'cache',
      count: activeCount(vault),
      warning: [remoteErr ? 'WebDAV 暂不可用（' + remoteErr.message + '），已使用本地缓存' : '', davPassWarning]
        .filter(Boolean)
        .join('；'),
    };
  }

  if (davPassUndecrypted) return { ok: false, error: '保险库密码错误' };
  if (davPassCorrupt) {
    return { ok: false, error: '已保存的 WebDAV 密码密文已损坏且没有本地缓存，请在设置里重新填写并保存 WebDAV 密码' };
  }
  if (remoteErr) return { ok: false, error: '连接 WebDAV 失败：' + remoteErr.message };
  if (cfg.davUrl) {
    return {
      ok: false,
      error: '远端还没有 passvault.kdbx；请先在 Android 端创建并同步，或在设置中导入本地备份',
    };
  }
  return {
    ok: false,
    error: '尚未配置 WebDAV，也没有本地缓存；请先在设置里配置 WebDAV 或导入本地备份文件',
  };
}

// ---------- 剪贴板自动清除（复制敏感内容 30 秒后，若剪贴板内容未变则清空） ----------

async function scheduleClipboardClear(text) {
  const value = String(text == null ? '' : text);
  if (!value) return { ok: true, scheduled: false };
  await chrome.storage.session.set({ [CLIPBOARD_PENDING_KEY]: { text: value, at: Date.now() } });
  try {
    if (chrome.alarms && chrome.alarms.create) {
      chrome.alarms.create(CLIPBOARD_ALARM, { when: Date.now() + CLIPBOARD_CLEAR_DELAY_MS });
    }
  } catch (_) {}
  return { ok: true, scheduled: true };
}

async function clearPendingClipboard() {
  const r = await chrome.storage.session.get(CLIPBOARD_PENDING_KEY);
  const pending = r[CLIPBOARD_PENDING_KEY];
  if (!pending) return { ok: true, cleared: false };
  if (!pending.text || Date.now() - (pending.at || 0) > 10 * 60 * 1000) {
    await chrome.storage.session.remove(CLIPBOARD_PENDING_KEY);
    return { ok: true, cleared: false };
  }
  // offscreen document 不是聚焦文档，多数浏览器里写不了剪贴板；成功就清掉记录，失败则保留给 popup 打开时清理
  try {
    const res = await callOffscreen({ type: 'offscreen:clipboard-clear', text: pending.text });
    if (res && res.cleared) {
      await chrome.storage.session.remove(CLIPBOARD_PENDING_KEY);
      return { ok: true, cleared: true };
    }
  } catch (_) {}
  return { ok: true, cleared: false };
}

async function ackClipboardCleared() {
  await chrome.storage.session.remove(CLIPBOARD_PENDING_KEY);
  try {
    if (chrome.alarms && chrome.alarms.clear) chrome.alarms.clear(CLIPBOARD_ALARM);
  } catch (_) {}
  return { ok: true };
}

async function getMatches(domain) {
  const session = await getSession();
  if (!session) return { ok: true, locked: true, matches: [] };
  const list = pv().match.matchByDomain(session.vault.items, domain, 20);
  return {
    ok: true,
    locked: false,
    matches: list.map((m) => ({
      id: m.item.id,
      title: m.title,
      subtitle: m.subtitle,
      hasTotp: m.hasTotp,
      favorite: !!m.item.favorite,
      score: m.score,
    })),
  };
}

async function getCredential(id) {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定' };
  const item = session.vault.items.find((i) => i.id === id && !i.deleted);
  if (!item) return { ok: false, error: '条目不存在' };
  const f = item.fields || {};
  return {
    ok: true,
    credential: {
      id: item.id,
      type: item.type,
      title: item.title,
      username: f.username || '',
      password: f.password || '',
      totpSecret: f.totpSecret || '',
      url: f.url || '',
    },
  };
}

async function getTotp(id) {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定' };
  const item = session.vault.items.find((i) => i.id === id && !i.deleted);
  if (!item) return { ok: false, error: '条目不存在' };
  const secret = (item.fields || {}).totpSecret || '';
  if (!secret) return { ok: false, error: '该条目没有 TOTP 密钥' };
  const code = await pv().totp.code(secret);
  if (!code) return { ok: false, error: 'TOTP 密钥无效' };
  return { ok: true, code, remaining: pv().totp.secondsRemaining() };
}

async function searchItems(query) {
  const session = await getSession();
  if (!session) return { ok: true, locked: true, items: [] };
  const list = pv().match.search(session.vault.items, query).slice(0, 50);
  return {
    ok: true,
    locked: false,
    items: list.map((r) => ({
      id: r.item.id,
      title: r.title,
      subtitle: (r.item.fields || {}).username || pv().match.normalizeDomain((r.item.fields || {}).url) || '',
      hasTotp: !!(r.item.fields || {}).totpSecret,
      favorite: !!r.item.favorite,
    })),
  };
}

/** 记录密码修改历史（格式对齐 Android 端 History.record，仅保留「修改密码」） */
function recordPasswordHistory(fields, oldPassword) {
  let list = [];
  try {
    const parsed = JSON.parse(fields.history || '[]');
    if (Array.isArray(parsed)) list = parsed.filter((h) => h && h.a === '修改密码');
  } catch (_) {
    list = [];
  }
  list.unshift({ t: Date.now(), a: '修改密码', old: oldPassword || null });
  fields.history = JSON.stringify(list.slice(0, 20));
}

/**
 * 判断一次登录在保险库里的动作（对齐 Android 端 BrowserLogin.decide）：
 * - 只按精确 origin + 同账号匹配已有条目，不拿主域/子域猜更新对象
 * - 同 origin 同账号多个条目时返回 ambiguous，不擅自覆盖
 * - 返回 { action: 'create'|'update'|'unchanged'|'ambiguous'|'blocked', origin, username, itemId, title, error }
 */
function decideLogin(vault, payload) {
  const fields = pv().fields;
  const rawOrigin = payload.origin || payload.url || '';
  const origin = fields.loginOrigin(rawOrigin, null, true);
  if (!origin) return { action: 'blocked', error: '无法确认当前网站地址' };
  const clean = pv().vaultops.sanitizeText;
  const username = clean(String(payload.username || '')).trim();
  const password = clean(String(payload.password || ''));
  if (!password) return { action: 'blocked', error: '密码为空' };
  const matches = (vault.items || []).filter(
    (i) =>
      !i.deleted &&
      i.type === 'password' &&
      String((i.fields || {}).username || '').trim() === username &&
      fields.loginOrigin((i.fields || {}).url, null, true) === origin,
  );
  if (matches.length === 0) return { action: 'create', origin, username };
  if (matches.length > 1) return { action: 'ambiguous', origin, username, error: '存在多个同账号条目，无法确定更新对象' };
  const item = matches[0];
  if ((item.fields || {}).password === password) {
    return { action: 'unchanged', origin, username, itemId: item.id, title: item.title };
  }
  return { action: 'update', origin, username, itemId: item.id, title: item.title };
}

/** 把一次登录保存到工作区条目；返回 { changed, itemId, created } */
function applyLogin(vault, payload) {
  const decision = decideLogin(vault, payload);
  if (decision.action === 'blocked' || decision.action === 'ambiguous') {
    return { changed: false, error: decision.error || '无法保存该登录' };
  }
  if (decision.action === 'unchanged') {
    return { changed: false, itemId: decision.itemId };
  }
  const now = Date.now();
  const username = decision.username;
  const password = pv().vaultops.sanitizeText(String(payload.password || ''));
  const origin = decision.origin;

  if (decision.action === 'update') {
    const item = vault.items.find((i) => i.id === decision.itemId);
    if (!item) return { changed: false, error: '条目不存在' };
    recordPasswordHistory(item.fields, item.fields.password || '');
    item.fields.password = password;
    if (!item.fields.url) item.fields.url = origin;
    item.updatedAt = Math.max(now, (item.updatedAt || 0) + 1);
    vault.updatedAt = now;
    return { changed: true, itemId: item.id };
  }

  const id = crypto.randomUUID();
  const newItem = {
    id,
    type: 'password',
    title: origin.replace(/^https?:\/\//, ''),
    favorite: false,
    tags: payload.browser ? [String(payload.browser)] : [],
    deleted: false,
    createdAt: now,
    updatedAt: now,
    fields: {
      username,
      password,
      url: origin,
    },
    entries: [],
  };
  vault.items.push(newItem);
  vault.updatedAt = now;
  return { changed: true, itemId: id, created: true };
}

async function checkLogin(payload) {
  const session = await getSession();
  if (!session) return { ok: true, locked: true, action: 'locked' };
  const decision = decideLogin(session.vault, payload);
  return {
    ok: true,
    action: decision.action,
    itemId: decision.itemId || null,
    title: decision.title || '',
    error: decision.error || '',
  };
}

// ---------- 跨页面跳转的待保存登录暂存（storage.session，10 分钟过期） ----------

const PENDING_KEY = 'pvPendingSave';

async function setPendingSave(payload) {
  const clean = {
    origin: String(payload.origin || ''),
    url: String(payload.url || ''),
    username: String(payload.username || ''),
    password: String(payload.password || ''),
    title: String(payload.title || ''),
    browser: String(payload.browser || ''),
    at: Date.now(),
  };
  await chrome.storage.session.set({ [PENDING_KEY]: clean });
  return { ok: true };
}

async function getPendingSave() {
  const r = await chrome.storage.session.get(PENDING_KEY);
  const p = r[PENDING_KEY] || null;
  if (!p) return { ok: true, pending: null };
  if (Date.now() - (p.at || 0) > 10 * 60 * 1000) {
    await chrome.storage.session.remove(PENDING_KEY);
    return { ok: true, pending: null };
  }
  return { ok: true, pending: p };
}

async function clearPendingSave() {
  await chrome.storage.session.remove(PENDING_KEY);
  return { ok: true };
}

/** 上传一个 vault（带并发冲突重试）。成功返回 {ok:true, etag, lastModified} */
async function uploadVaultWithRetry(dav, buildVault, password, binaryOps) {
  const webdav = pv().webdav;
  for (let attempt = 0; attempt < 3; attempt++) {
    let remote;
    try {
      remote = await dav.getKdbx();
    } catch (e) {
      // 离线：仍然基于本地会话构建修改后的 vault，供 saveLogin 写入本地缓存稍后同步
      let builtOffline = null;
      try {
        builtOffline = await buildVault(null);
      } catch (_) {
        builtOffline = null;
      }
      if (builtOffline && builtOffline.error) return { ok: false, error: builtOffline.error };
      return {
        ok: false,
        error: '读取远端失败：' + e.message,
        offline: true,
        vault: builtOffline && builtOffline.vault,
        itemId: builtOffline && builtOffline.itemId,
        created: builtOffline && builtOffline.created,
        extra: builtOffline && builtOffline.extra,
      };
    }
    let baseVault;
    if (remote) {
      const res = await decodeKdbx(toBase64(remote.bytes), password);
      if (!res.ok) return res;
      baseVault = normalizeVault(res.vault);
    } else {
      baseVault = null;
    }
    const built = await buildVault(baseVault);
    if (built.error) return { ok: false, error: built.error };
    if (!built.changed) {
      return {
        ok: true,
        changed: false,
        itemId: built.itemId,
        extra: built.extra,
        vault: built.vault || baseVault,
        // 把这次已经下载的字节带回给 syncNow 刷缓存，避免未变化时再 GET 一次（省一半下载流量）
        kdbx: remote ? toBase64(remote.bytes) : null,
        etag: remote && remote.etag,
        lastModified: remote && remote.lastModified,
      };
    }
    const enc = await encodeKdbx(built.vault, password, remote ? toBase64(remote.bytes) : null, binaryOps);
    if (!enc.ok) return enc;
    try {
      const putMeta = await dav.putKdbx(fromBase64(enc.kdbx), {
        ifMatch: remote ? remote.etag : null,
        ifUnmodifiedSince: remote && !remote.etag ? remote.lastModified : null,
        createOnly: !remote,
        expectedSha256: remote ? remote.sha256 || null : null,
      });
      // 上传后校验的 GET 响应头已带 ETag/Last-Modified，拿不到时才再 PROPFIND 一次
      const meta = putMeta && (putMeta.etag || putMeta.lastModified) ? putMeta : await dav.metaOf(dav.kdbxUrl());
      return {
        ok: true,
        changed: true,
        itemId: built.itemId,
        created: built.created,
        extra: built.extra,
        vault: built.vault,
        kdbx: enc.kdbx,
        etag: (meta && meta.etag) || null,
        lastModified: (meta && meta.lastModified) || (remote && remote.lastModified) || null,
      };
    } catch (e) {
      if (e instanceof webdav.DavError && e.code === 412) continue;
      return { ok: false, error: e.message || String(e), offline: true, kdbx: enc.kdbx, vault: built.vault, itemId: built.itemId, created: built.created, extra: built.extra };
    }
  }
  return { ok: false, error: '保存冲突：远端已被其他设备反复更新，请稍后重试' };
}

function saveLogin(payload) {
  return withVaultWriteLock(() => saveLoginInner(payload));
}

async function saveLoginInner(payload) {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定，请先解锁' };
  const epoch = sessionEpoch;
  const cfg = await getConfig();
  const prefs = await getPrefs();
  const pending = await getPendingBinaries();
  const base = await getBaseHashes();
  const dav = cfg.davUrl && prefs.autoSync !== false ? makeDav(cfg) : null;

  if (dav) {
    const out = await uploadVaultWithRetry(
      dav,
      async (baseVault) => {
        const local = normalizeVault(JSON.parse(JSON.stringify(session.vault)));
        const vault = baseVault ? normalizeVault(await mergeVaults(local, baseVault, base)) : local;
        const applied = applyLogin(vault, payload);
        if (applied.error) return { error: applied.error };
        const mergedChanged = baseVault ? await vaultsDiffer(vault, baseVault) : false;
        return { ...applied, changed: !!applied.changed || mergedChanged, vault };
      },
      session.password,
      pending,
    );
    if (out.ok) {
      const vault = normalizeVault(out.vault);
      if (!(await setSessionChecked(epoch, {
        ...session,
        vault,
        etag: out.etag || null,
        lastModified: out.lastModified || null,
        offline: false,
      }))) {
        return { ok: false, locked: true, error: '保险库已锁定，请先解锁' };
      }
      await setBaseHashes(vault);
      if (out.kdbx) {
        await setCache({ kdbx: out.kdbx, etag: out.etag || null, lastModified: out.lastModified || null });
      }
      await clearPendingBinaries(Object.keys(pending));
      return {
        ok: true,
        changed: !!out.changed,
        itemId: out.itemId,
        created: !!out.created,
      };
    }
    if (out.vault) {
      // 上传失败（离线）：先写本地缓存，稍后同步
      const cache = await getCache();
      const enc = out.kdbx || (await encodeKdbx(out.vault, session.password, cache && cache.kdbx ? cache.kdbx : null, pending)).kdbx;
      if (!(await setSessionChecked(epoch, { ...session, vault: out.vault, offline: true }))) {
        return { ok: false, locked: true, error: '保险库已锁定，请先解锁' };
      }
      if (enc) await setCache({ kdbx: enc, etag: session.etag || null, lastModified: session.lastModified || null });
      await savePendingBinaries(pending);
      return {
        ok: true,
        changed: true,
        itemId: out.itemId,
        created: !!out.created,
        warning: '上传失败（' + out.error + '），已保存到本地缓存，稍后点「立即同步」重试',
      };
    }
    return { ok: false, error: out.error };
  }

  // 未配置 WebDAV 或关闭了自动同步：只写本地缓存（加密的 KDBX）
  const vault = normalizeVault(JSON.parse(JSON.stringify(session.vault)));
  const applied = applyLogin(vault, payload);
  if (applied.error) return { ok: false, error: applied.error };
  if (!applied.changed) return { ok: true, changed: false, itemId: applied.itemId };
  const cache = await getCache();
  const enc = await encodeKdbx(vault, session.password, cache && cache.kdbx ? cache.kdbx : null, pending);
  if (!enc.ok) return enc;
  if (!(await setSessionChecked(epoch, { ...session, vault, offline: true }))) {
    return { ok: false, locked: true, error: '保险库已锁定，请先解锁' };
  }
  await setCache({ kdbx: enc.kdbx, etag: session.etag || null, lastModified: session.lastModified || null });
  await savePendingBinaries(pending);
  return {
    ok: true,
    changed: true,
    itemId: applied.itemId,
    created: !!applied.created,
    warning: dav ? '' : '未配置 WebDAV 或已关闭自动同步，变更只保存在本地缓存',
  };
}

function syncNow() {
  return withVaultWriteLock(() => syncNowInner());
}

async function syncNowInner() {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定' };
  const epoch = sessionEpoch;
  const cfg = await getConfig();
  if (!cfg.davUrl) return { ok: false, error: '未配置 WebDAV' };
  const dav = makeDav(cfg);
  const pending = await getPendingBinaries();
  const base = await getBaseHashes();

  const out = await uploadVaultWithRetry(
    dav,
    async (baseVault) => {
      if (!baseVault) {
        return { changed: true, vault: normalizeVault(structuredClone(session.vault)) };
      }
      const merged = await mergeVaults(session.vault, baseVault, base);
      const changed = (await vaultsDiffer(merged, baseVault)) || hasBinaryOps(pending);
      return { changed, vault: merged };
    },
    session.password,
    pending,
  );
  if (!out.ok) {
    return { ok: false, error: out.error };
  }
  const vault = normalizeVault(out.vault || session.vault);
  if (!(await setSessionChecked(epoch, {
    ...session,
    vault,
    etag: out.etag || session.etag || null,
    lastModified: out.lastModified || session.lastModified || null,
    offline: false,
  }))) {
    return { ok: false, locked: true, error: '保险库已锁定，请先解锁' };
  }
  await setBaseHashes(vault);
  await clearPendingBinaries(Object.keys(pending));
  if (out.kdbx) {
    await setCache({ kdbx: out.kdbx, etag: out.etag || null, lastModified: out.lastModified || null });
  } else {
    // 未变化也要把远端最新内容刷进缓存
    try {
      const remote = await dav.getKdbx();
      if (remote) {
        if (!(await setSessionChecked(epoch, { ...session, vault, etag: remote.etag || null, lastModified: remote.lastModified || null, offline: false }))) {
          return { ok: false, locked: true, error: '保险库已锁定，请先解锁' };
        }
        await setCache({ kdbx: toBase64(remote.bytes), etag: remote.etag || null, lastModified: remote.lastModified || null });
      }
    } catch (_) {}
  }
  return { ok: true, action: out.changed ? 'synced' : 'up-to-date', count: activeCount(vault) };
}

function importLocal(msg) {
  return withVaultWriteLock(() => importLocalInner(msg));
}

async function importLocalInner(msg) {
  // msg: { format: 'kdbx'|'pvault', data: base64, password }
  if (!msg.password) return { ok: false, error: '请输入文件密码（主密码 / 同步库密码）' };
  let res;
  if (msg.format === 'pvault') {
    try {
      const vault = await pv().pvlt.decrypt(msg.password, fromBase64(msg.data));
      res = { ok: true, vault };
    } catch (e) {
      res = { ok: false, error: e.message || String(e) };
    }
  } else {
    res = await decodeKdbx(msg.data, msg.password);
  }
  if (!res.ok) return res;
  const vault = normalizeVault(res.vault);
  await setSession({
    vault,
    password: msg.password,
    etag: null,
    lastModified: null,
    unlockedAt: Date.now(),
    offline: true,
  });
  // 写入本地缓存：导入后锁定/重启仍能从缓存恢复（KDBX 原文件直接缓存以保留图片/附件二进制；.pvault 重新编码为 KDBX）
  if (msg.format === 'pvault') {
    const enc = await encodeKdbx(vault, msg.password, null, null);
    if (enc.ok) await setCache({ kdbx: enc.kdbx, etag: null, lastModified: null });
  } else {
    await setCache({ kdbx: toBase64(fromBase64(msg.data)), etag: null, lastModified: null });
  }
  // 本地导入的文件没有远端基线：下次同步退回按 updatedAt 取新
  await clearBaseHashes();
  return { ok: true, count: activeCount(vault), warning: '已从本地文件导入并解锁；该文件不会自动写回 WebDAV，需要时请在设置里点「立即同步」' };
}

// ---------- 条目编辑 / 笔记 / 回收站 / 导入导出 ----------

/** 计算保存笔记时要从条目二进制里移除的图片/附件（旧有新无） */
function computeRemovedBinaries(oldItem, input) {
  const t = pv().types;
  const out = [];
  if (!oldItem) return out;
  const oldF = oldItem.fields || {};
  const newF = (input && input.fields) || {};
  if (oldItem.type === 'note') {
    const newIsNote = (input && input.type) === 'note';
    const oldImgs = t.extractImageIds(oldF.content || '');
    const newImgs = newIsNote ? t.extractImageIds(newF.content || '') : [];
    for (const id of oldImgs) if (!newImgs.includes(id)) out.push(t.imageBinaryName(id));
    const oldAtts = t.parseAtts(oldF.atts);
    const newAtts = newIsNote ? t.parseAtts(newF.atts) : [];
    const newIds = new Set(newAtts.map((a) => a.id));
    for (const att of oldAtts) if (!newIds.has(att.id)) out.push(t.attBinaryName(att));
  }
  return out;
}

/**
 * 在当前 vault 上应用修改（buildFn 原地修改 vault 并返回 { changed, ...extra }）：
 * - 有 WebDAV 且开启自动同步：先与远端三方合并，再应用修改并上传（带并发重试）
 * - 离线 / 未配置 WebDAV / 关闭自动同步：写本地缓存，二进制变更记入 pvPendingBinaries 等下次同步
 */
// 写操作串行队列：并发保存/同步/改密码/导入都是读-改-写，会互相覆盖 session.vault 与本地缓存，必须依次执行
let vaultWriteQueue = Promise.resolve();
function withVaultWriteLock(fn) {
  const run = vaultWriteQueue.then(() => fn());
  vaultWriteQueue = run.then(() => undefined, () => undefined);
  return run;
}

function mutateVault(buildFn, options) {
  return withVaultWriteLock(() => mutateVaultInner(buildFn, options));
}

async function mutateVaultInner(buildFn, options) {
  const opts = options || {};
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定，请先解锁' };
  const epoch = sessionEpoch;
  const cfg = await getConfig();
  const prefs = await getPrefs();
  const pending = await getPendingBinaries();
  const binaryOps = mergeBinaryOps(pending, opts.binaryOps);
  const dav = cfg.davUrl && prefs.autoSync !== false ? makeDav(cfg) : null;
  const base = await getBaseHashes();

  if (dav) {
    const out = await uploadVaultWithRetry(
      dav,
      async (baseVault) => {
        const local = normalizeVault(JSON.parse(JSON.stringify(session.vault)));
        let vault = local;
        if (baseVault) {
          vault = normalizeVault(await mergeVaults(local, baseVault, base));
        }
        const built = (await buildFn(vault)) || {};
        if (built.error) return { error: built.error };
        const mergedChanged = baseVault ? await vaultsDiffer(vault, baseVault) : false;
        vault.rev = (vault.rev || 1) + 1;
        vault.updatedAt = Date.now();
        return { changed: built.changed !== false || mergedChanged, vault, extra: built };
      },
      session.password,
      binaryOps,
    );
    if (out.ok) {
      const vault = normalizeVault(out.vault || session.vault);
      if (!(await setSessionChecked(epoch, { ...session, vault, etag: out.etag || null, lastModified: out.lastModified || null, offline: false }))) {
        return { ok: false, locked: true, error: '保险库已锁定，请先解锁' };
      }
      await setBaseHashes(vault);
      if (out.kdbx) await setCache({ kdbx: out.kdbx, etag: out.etag || null, lastModified: out.lastModified || null });
      await clearPendingBinaries(Object.keys(binaryOps));
      return { ok: true, vault, extra: out.extra, changed: !!out.changed, offline: false, warning: '' };
    }
    if (out.vault) {
      const cache = await getCache();
      const enc = await encodeKdbx(out.vault, session.password, cache && cache.kdbx ? cache.kdbx : null, binaryOps);
      if (!(await setSessionChecked(epoch, { ...session, vault: out.vault, offline: true }))) {
        return { ok: false, locked: true, error: '保险库已锁定，请先解锁' };
      }
      if (enc.ok) await setCache({ kdbx: enc.kdbx, etag: session.etag || null, lastModified: session.lastModified || null });
      await savePendingBinaries(binaryOps);
      return {
        ok: true,
        vault: out.vault,
        extra: out.extra,
        changed: true,
        offline: true,
        warning: '上传失败（' + out.error + '），已保存到本地缓存，稍后点「立即同步」重试',
      };
    }
    return { ok: false, error: out.error };
  }

  // 本地缓存路径（未配置 WebDAV / 关闭自动同步 / 无网络）
  const local = normalizeVault(JSON.parse(JSON.stringify(session.vault)));
  const built = (await buildFn(local)) || {};
  if (built.error) return { ok: false, error: built.error };
  if (built.changed === false) {
    return { ok: true, vault: session.vault, extra: built, changed: false, offline: false, warning: '' };
  }
  local.rev = (local.rev || 1) + 1;
  local.updatedAt = Date.now();
  const cache = await getCache();
  const enc = await encodeKdbx(local, session.password, cache && cache.kdbx ? cache.kdbx : null, binaryOps);
  if (!enc.ok) return enc;
  if (!(await setSessionChecked(epoch, { ...session, vault: local, offline: true }))) {
    return { ok: false, locked: true, error: '保险库已锁定，请先解锁' };
  }
  await setCache({ kdbx: enc.kdbx, etag: session.etag || null, lastModified: session.lastModified || null });
  await savePendingBinaries(binaryOps);
  return {
    ok: true,
    vault: local,
    extra: built,
    changed: true,
    offline: true,
    warning: cfg.davUrl ? '已关闭自动同步，变更只保存在本地缓存' : '未配置 WebDAV，变更只保存在本地缓存',
  };
}

async function listVaultItems(msg) {
  const session = await getSession();
  if (!session) return { ok: true, locked: true, items: [], tags: [], counts: {}, hasManualOrder: false };
  const res = pv().vaultops.listItems(session.vault, msg || {});
  return { ok: true, locked: false, ...res };
}

/** 全库未删除条目的标签（去重，中文排序），供编辑页「关联标签」面板点选（对齐 Android TagPickerSheet） */
async function listAllTags() {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, tags: [] };
  const out = [];
  const seen = new Set();
  for (const it of (session.vault && session.vault.items) || []) {
    if (!it || it.deleted) continue;
    for (const t of Array.isArray(it.tags) ? it.tags : []) {
      const tag = String(t == null ? '' : t).trim();
      if (tag && !seen.has(tag)) {
        seen.add(tag);
        out.push(tag);
      }
    }
  }
  try {
    const collator = new Intl.Collator('zh-CN');
    out.sort((a, b) => collator.compare(a, b));
  } catch (_) {}
  return { ok: true, tags: out };
}

async function getItemDetail(msg) {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定' };
  const item = pv().vaultops.findItem(session.vault, msg.id);
  if (!item) return { ok: false, error: '条目不存在' };
  return { ok: true, item: pv().vaultops.itemDetail(item) };
}

async function getItemBinaries(msg) {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定' };
  const all = await getAllBinaries();
  return { ok: true, binaries: all[msg.id] || {} };
}

async function saveItem(msg) {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定，请先解锁' };
  const input = { ...(msg.item || {}) };
  if (!input.id) input.id = crypto.randomUUID();
  const isNew = !!msg.isNew;
  const oldItem = session.vault.items.find((it) => it.id === input.id) || null;
  const remove = computeRemovedBinaries(oldItem, input);
  const add = (msg.binaries && Array.isArray(msg.binaries.add) ? msg.binaries.add : [])
    .filter((a) => a && a.name && a.data)
    .map((a) => ({ name: String(a.name), data: String(a.data) }));
  const binaryOps = add.length || remove.length ? { [input.id]: { add, remove } } : null;
  let detail = null;
  const out = await mutateVault((vault) => {
    const res = pv().vaultops.saveItemIntoVault(vault, input, isNew);
    detail = pv().vaultops.itemDetail(res.item);
    return { changed: true, item: res.item, created: res.created, passwordChanged: res.passwordChanged };
  }, { binaryOps });
  if (!out.ok) return out;
  return { ok: true, item: detail, created: !!(out.extra && out.extra.created), warning: out.warning || '' };
}

async function itemAction(msg, kind) {
  const out = await mutateVault((vault) => {
    const ops = pv().vaultops;
    let changed = false;
    let extra = {};
    if (kind === 'delete') changed = ops.deleteItemInVault(vault, msg.id);
    else if (kind === 'restore') changed = ops.restoreItemInVault(vault, msg.id);
    else if (kind === 'purge') changed = ops.purgeItemInVault(vault, msg.id);
    else if (kind === 'trash-empty') {
      const n = ops.emptyTrashInVault(vault);
      extra = { removed: n };
      changed = n > 0;
    } else if (kind === 'favorite') {
      const fav = ops.toggleFavoriteInVault(vault, msg.id);
      extra = { favorite: fav };
      changed = fav != null;
    } else if (kind === 'tag-remove') {
      const n = ops.removeTagInVault(vault, msg.tag);
      extra = { changedCount: n };
      changed = n > 0;
    } else if (kind === 'note-move') {
      const notes = vault.items.filter((it) => it && !it.deleted && pv().types.NOTES_TYPES.includes(it.type));
      changed = pv().types.moveNote(notes, msg.sourceId, msg.targetId, !!msg.after, msg.sort || 'manual');
    }
    return { changed, ...extra };
  });
  if (!out.ok) return out;
  return { ok: true, changed: !!out.changed, ...(out.extra || {}), warning: out.warning || '' };
}

async function trashList() {
  const session = await getSession();
  if (!session) return { ok: true, locked: true, items: [] };
  return { ok: true, locked: false, items: pv().vaultops.listTrash(session.vault) };
}

async function auditNow() {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定' };
  return { ok: true, report: pv().vaultops.auditBriefs(session.vault) };
}

function genPassword(msg) {
  return { ok: true, password: pv().pwgen.gen(msg.len, msg.opt || {}) };
}

function utf8ToBase64(text) {
  return toBase64(new TextEncoder().encode(String(text)));
}

async function exportVault(msg) {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定' };
  const format = String(msg.format || 'kdbx');
  const stamp = new Date().toISOString().slice(0, 10).replace(/-/g, '');
  const pending = await getPendingBinaries();
  if (format === 'kdbx') {
    const cache = await getCache();
    const enc = await encodeKdbx(session.vault, session.password, cache && cache.kdbx ? cache.kdbx : null, pending);
    if (!enc.ok) return enc;
    return { ok: true, filename: 'PassVault-' + stamp + '.kdbx', mime: 'application/octet-stream', base64: enc.kdbx };
  }
  if (format === 'pvault') {
    const bytes = await pv().pvlt.encrypt(session.password, JSON.stringify(session.vault));
    return { ok: true, filename: 'PassVault-' + stamp + '.pvault', mime: 'application/octet-stream', base64: toBase64(bytes) };
  }
  if (format === 'json') {
    const text = pv().interop.exportBitwardenJson(session.vault);
    return { ok: true, filename: 'PassVault-' + stamp + '.json', mime: 'application/json', base64: utf8ToBase64(text) };
  }
  if (format === 'csv') {
    const text = pv().interop.exportCsv(session.vault);
    return { ok: true, filename: 'PassVault-' + stamp + '.csv', mime: 'text/csv', base64: utf8ToBase64(text) };
  }
  return { ok: false, error: '不支持的导出格式：' + format };
}

/** KDBX 文件头魔数（KDBX 2/3/4 通用）：03 D9 A2 9A */
function isKdbxBytes(bytes) {
  return !!bytes && bytes.length >= 4 && bytes[0] === 0x03 && bytes[1] === 0xd9 && bytes[2] === 0xa2 && bytes[3] === 0x9a;
}

async function importVault(msg) {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定' };
  const bytes = fromBase64(msg.data || '');
  const password = String(msg.password || '');
  let format = String(msg.format || 'auto');
  if (format === 'auto') {
    if (isKdbxBytes(bytes)) format = 'kdbx';
    else if (pv().interop.looksLikeJson(bytes)) format = 'json';
    else if (pv().interop.looksLikeCsv(bytes)) format = 'csv';
    else format = 'pvault';
  }
  let imported = [];
  let skipped = 0;
  let binaryOps = null;
  if (format === 'kdbx') {
    if (!password) return { ok: false, error: '请输入文件密码' };
    const res = await decodeKdbx(toBase64(bytes), password);
    if (!res.ok) return res;
    imported = normalizeVault(res.vault).items;
    try {
      const bins = await callOffscreen({ type: 'offscreen:read-binaries', kdbx: toBase64(bytes), password });
      if (bins && bins.ok && bins.binaries) {
        const ops = {};
        for (const [id, map] of Object.entries(bins.binaries)) {
          const add = Object.entries(map).map(([name, data]) => ({ name, data }));
          if (add.length) ops[id] = { add, remove: [] };
        }
        if (Object.keys(ops).length) binaryOps = ops;
      }
    } catch (_) {}
  } else if (format === 'pvault') {
    if (!password) return { ok: false, error: '请输入文件密码' };
    try {
      const vault = await pv().pvlt.decrypt(password, bytes);
      imported = normalizeVault(vault).items;
    } catch (e) {
      return { ok: false, error: (e && e.message) || String(e) };
    }
  } else if (format === 'json') {
    try {
      const res = pv().interop.importBitwardenJson(new TextDecoder().decode(bytes));
      imported = res.items;
      skipped = res.skipped;
    } catch (e) {
      return { ok: false, error: (e && e.message) || String(e) };
    }
  } else if (format === 'csv') {
    imported = pv().interop.importCsv(new TextDecoder().decode(bytes));
  } else {
    return { ok: false, error: '无法识别文件格式' };
  }
  imported = normalizeVault({ items: imported }).items;
  if (!imported.length) return { ok: false, error: '未从文件中解析出任何条目' };
  const remoteVault = { app: 'passvault', format: 1, rev: 1, updatedAt: Date.now(), items: imported };
  const out = await mutateVault(async (vault) => {
    const merged = await mergeVaults(vault, remoteVault, {});
    vault.items = merged.items;
    vault.rev = merged.rev;
    vault.updatedAt = merged.updatedAt;
    return { changed: true, importedCount: imported.length };
  }, { binaryOps });
  if (!out.ok) return out;
  return { ok: true, count: imported.length, skipped, warning: out.warning || '' };
}

function changePassword(msg) {
  return withVaultWriteLock(() => changePasswordInner(msg));
}

async function changePasswordInner(msg) {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定' };
  const epoch = sessionEpoch;
  const oldPw = String(msg.oldPassword || '');
  const newPw = String(msg.newPassword || '');
  if (!oldPw || !newPw) return { ok: false, error: '请输入当前密码和新密码' };
  if (newPw.length < 6) return { ok: false, error: '新密码至少 6 位' };
  const cache = await getCache();
  if (!cache || !cache.kdbx) return { ok: false, error: '没有本地缓存，请先同步一次' };
  const check = await decodeKdbx(cache.kdbx, oldPw);
  if (!check.ok) return { ok: false, error: '当前密码不正确' };
  const cfg = await getConfig();
  const pending = await getPendingBinaries();
  let vault = normalizeVault(check.vault);
  let baseKdbx = cache.kdbx;
  let etag = cache.etag || null;
  let lastModified = cache.lastModified || null;
  let remote = null;
  let dav = null;
  if (cfg.davUrl) {
    dav = makeDav(cfg);
    try {
      remote = await dav.getKdbx();
    } catch (_) {
      remote = null;
    }
    if (remote) {
      const r = await decodeKdbx(toBase64(remote.bytes), oldPw);
      if (!r.ok) return r;
      const base = await getBaseHashes();
      vault = normalizeVault(await mergeVaults(session.vault, normalizeVault(r.vault), base));
      baseKdbx = toBase64(remote.bytes);
    }
  }
  const enc = await encodeKdbx(vault, newPw, baseKdbx, pending, oldPw);
  if (!enc.ok) return enc;
  if (dav) {
    try {
      const putMeta = await dav.putKdbx(fromBase64(enc.kdbx), {
        ifMatch: remote ? remote.etag : null,
        ifUnmodifiedSince: remote && !remote.etag ? remote.lastModified : null,
        createOnly: !remote,
        expectedSha256: remote ? remote.sha256 || null : null,
      });
      const meta = putMeta && (putMeta.etag || putMeta.lastModified) ? putMeta : await dav.metaOf(dav.kdbxUrl());
      etag = (meta && meta.etag) || null;
      lastModified = (meta && meta.lastModified) || (remote && remote.lastModified) || null;
    } catch (e) {
      return { ok: false, error: '上传新密码的 KDBX 失败：' + ((e && e.message) || e) };
    }
  }
  if (!(await setSessionChecked(epoch, { ...session, password: newPw, vault, etag, lastModified, offline: false }))) {
    return { ok: false, locked: true, error: '保险库已锁定，请先解锁' };
  }
  await setBaseHashes(vault);
  await setCache({ kdbx: enc.kdbx, etag, lastModified });
  await clearPendingBinaries(Object.keys(pending));
  // 已保存的 WebDAV 密码密文是用旧主密码加密的，换成新主密码重新加密
  if (cfg.davPass) {
    try {
      const newEnc = await encryptDavPass(newPw, cfg.davPass);
      await storeConfig(cfg, newEnc);
    } catch (_) {}
  }
  return { ok: true };
}

// ---------- 网站图标（favicon）：本地缓存 + 可选在线拉取（默认关闭，对齐 Android 端） ----------

const FAVICON_CACHE_KEY = 'pvFavicons';
const FAVICON_CACHE_MAX = 200;
const FAVICON_MEM_MAX = 60;
const FAVICON_FAIL_TTL_MS = 10 * 60 * 1000;
const FAVICON_MAX_BYTES = 512 * 1024;
const FAVICON_TIMEOUT_MS = 5000;

const faviconMem = new Map();
const faviconFail = new Map();

function faviconLib() {
  return pv().favicon;
}

function faviconMemSet(domain, dataUrl) {
  faviconMem.delete(domain);
  faviconMem.set(domain, dataUrl);
  while (faviconMem.size > FAVICON_MEM_MAX) faviconMem.delete(faviconMem.keys().next().value);
}

function faviconRecentlyFailed(domain) {
  const at = faviconFail.get(domain);
  if (!at) return false;
  if (Date.now() - at < FAVICON_FAIL_TTL_MS) return true;
  faviconFail.delete(domain);
  return false;
}

async function readFaviconCache() {
  try {
    const r = await chrome.storage.local.get(FAVICON_CACHE_KEY);
    const v = r[FAVICON_CACHE_KEY];
    return v && typeof v === 'object' ? v : {};
  } catch (_) {
    return {};
  }
}

function bytesToDataUrl(bytes, mime) {
  let s = '';
  for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
  return 'data:' + mime + ';base64,' + btoa(s);
}

async function fetchFaviconFrom(url) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => {
    try {
      ctrl.abort();
    } catch (_) {}
  }, FAVICON_TIMEOUT_MS);
  try {
    const res = await fetch(url, { credentials: 'omit', cache: 'no-store', signal: ctrl.signal });
    if (!res || !res.ok) return null;
    const type = String(res.headers && res.headers.get ? res.headers.get('content-type') || '' : '').toLowerCase();
    if (type && !/^image\//.test(type) && !type.includes('svg')) return null;
    const buf = new Uint8Array(await res.arrayBuffer());
    if (!buf.length || buf.length > FAVICON_MAX_BYTES) return null;
    let mime = faviconLib().mimeOfBytes(buf);
    if (!mime && /svg/.test(type)) mime = 'image/svg+xml';
    if (!mime && /^image\//.test(type)) mime = type.split(';')[0];
    if (!mime) return null;
    return bytesToDataUrl(buf, mime);
  } catch (_) {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

async function getFavicon(domain) {
  const lib = faviconLib();
  const d = lib.normalizeDomain(domain);
  if (!lib.isValidDomain(d)) return null;
  if (faviconMem.has(d)) return faviconMem.get(d);
  const cache = await readFaviconCache();
  const hit = cache[d];
  if (hit && hit.data) {
    faviconMemSet(d, hit.data);
    return hit.data;
  }
  if (faviconRecentlyFailed(d)) return null;
  const prefs = await getPrefs();
  if (!prefs.onlineIcons) return null;
  for (const src of lib.sourcesFor(d)) {
    const dataUrl = await fetchFaviconFrom(src);
    if (!dataUrl) continue;
    faviconMemSet(d, dataUrl);
    const next = { ...cache, [d]: { data: dataUrl, at: Date.now() } };
    const keys = Object.keys(next);
    if (keys.length > FAVICON_CACHE_MAX) {
      keys.sort((a, b) => (next[a].at || 0) - (next[b].at || 0));
      for (const k of keys.slice(0, keys.length - FAVICON_CACHE_MAX)) delete next[k];
    }
    await chrome.storage.local.set({ [FAVICON_CACHE_KEY]: next });
    return dataUrl;
  }
  faviconFail.set(d, Date.now());
  return null;
}

async function faviconGet(msg) {
  const lib = faviconLib();
  const uniq = [];
  for (const raw of Array.isArray(msg.domains) ? msg.domains : []) {
    const d = lib.normalizeDomain(raw);
    if (lib.isValidDomain(d) && !uniq.includes(d) && uniq.length < 60) uniq.push(d);
  }
  const icons = {};
  let idx = 0;
  const worker = async () => {
    while (idx < uniq.length) {
      const d = uniq[idx++];
      icons[d] = (await getFavicon(d)) || null;
    }
  };
  await Promise.all(Array.from({ length: Math.min(4, uniq.length) }, worker));
  return { ok: true, icons };
}

async function clearLocalData() {
  sessionEpoch++;
  await chrome.storage.local.clear();
  await chrome.storage.session.clear();
  invalidateBinariesCache();
  await clearOffscreenCache();
  faviconMem.clear();
  faviconFail.clear();
  return { ok: true };
}

async function savePrefs(msg) {
  const prefs = await setPrefs(msg.prefs || {});
  return { ok: true, prefs };
}

// ---------- 消息路由 ----------

const HANDLERS = {
  'pv:status': () => getStatus(),
  'pv:config-get': async () => ({ ok: true, config: await getConfig() }),
  // 写本地配置/偏好/待保存项也进写锁：与在途同步/解锁/清空串行，清空后不会被并发写回
  'pv:config-save': (msg) => withVaultWriteLock(() => saveConfig(msg)),
  'pv:config-test': (msg) => testConfig(msg.config || {}),
  'pv:unlock': (msg) => withVaultWriteLock(() => unlock(msg.password)),
  'pv:lock': () => withVaultWriteLock(async () => {
    await clearPendingClipboard().catch(() => {});
    await setSession(null);
    return { ok: true };
  }),
  'pv:clipboard-clear-later': (msg) => withVaultWriteLock(() => scheduleClipboardClear(msg.text)),
  'pv:clipboard-clear-done': () => withVaultWriteLock(() => ackClipboardCleared()),
  'pv:get-matches': (msg) => getMatches(msg.domain),
  'pv:get-credential': (msg) => getCredential(msg.id),
  'pv:totp': (msg) => getTotp(msg.id),
  'pv:search': (msg) => searchItems(msg.query),
  'pv:save-login': (msg) => saveLogin(msg.payload || {}),
  'pv:check-login': (msg) => checkLogin(msg.payload || {}),
  'pv:pending-save': (msg) => withVaultWriteLock(() => setPendingSave(msg.payload || {})),
  'pv:get-pending-save': () => getPendingSave(),
  'pv:clear-pending-save': () => withVaultWriteLock(() => clearPendingSave()),
  'pv:sync': () => syncNow(),
  'pv:import-local': (msg) => importLocal(msg),
  'pv:check-update': () => checkForUpdate(),
  'pv:list': (msg) => listVaultItems(msg),
  'pv:tags': () => listAllTags(),
  'pv:item-get': (msg) => getItemDetail(msg),
  'pv:item-binaries': (msg) => getItemBinaries(msg),
  'pv:item-save': (msg) => saveItem(msg),
  'pv:item-delete': (msg) => itemAction(msg, 'delete'),
  'pv:item-restore': (msg) => itemAction(msg, 'restore'),
  'pv:item-purge': (msg) => itemAction(msg, 'purge'),
  'pv:trash-empty': () => itemAction({}, 'trash-empty'),
  'pv:trash-list': () => trashList(),
  'pv:item-favorite': (msg) => itemAction(msg, 'favorite'),
  'pv:tag-remove': (msg) => itemAction(msg, 'tag-remove'),
  'pv:note-move': (msg) => itemAction(msg, 'note-move'),
  'pv:audit': () => auditNow(),
  'pv:pwgen': (msg) => genPassword(msg),
  'pv:export': (msg) => exportVault(msg),
  'pv:import': (msg) => importVault(msg),
  'pv:change-password': (msg) => changePassword(msg),
  // 清空也进写锁：进行中的同步/保存完成后才清，避免结果在清空后被写回（会话/缓存复活）
  'pv:clear-local': () => withVaultWriteLock(() => clearLocalData()),
  'pv:favicon-get': (msg) => faviconGet(msg),
  'pv:prefs-get': async () => ({ ok: true, prefs: await getPrefs() }),
  'pv:prefs-save': (msg) => withVaultWriteLock(() => savePrefs(msg)),
};

chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  if (!msg || typeof msg.type !== 'string' || !msg.type.startsWith('pv:')) return false;
  const handler = HANDLERS[msg.type];
  if (!handler) {
    sendResponse({ ok: false, error: '未知消息：' + msg.type });
    return false;
  }
  Promise.resolve()
    .then(() => maybeAutoLock())
    .then(() => handler(msg, sender))
    .then(async (res) => {
      await touchActivity();
      sendResponse(res);
    })
    .catch((e) => sendResponse({ ok: false, error: (e && e.message) || String(e) }));
  return true;
});

initUpdateScheduling();
