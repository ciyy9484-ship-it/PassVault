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
import { callOffscreen, toBase64, fromBase64 } from './offscreen-client.js';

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

const DEFAULT_CONFIG = { davUrl: '', davUser: '', davPass: '', davDir: 'passvault' };

function pv() {
  return globalThis.PV;
}

// ---------- 存储 ----------

async function getConfig() {
  const r = await chrome.storage.local.get(CONFIG_KEY);
  return { ...DEFAULT_CONFIG, ...(r[CONFIG_KEY] || {}) };
}

async function setConfig(cfg) {
  const clean = {
    davUrl: String(cfg.davUrl || '').trim(),
    davUser: String(cfg.davUser || ''),
    davPass: String(cfg.davPass || ''),
    davDir: String(cfg.davDir || 'passvault').trim() || 'passvault',
  };
  await chrome.storage.local.set({ [CONFIG_KEY]: clean });
  return clean;
}

async function getCache() {
  const r = await chrome.storage.local.get(CACHE_KEY);
  return r[CACHE_KEY] || null;
}

async function setCache(cache) {
  await chrome.storage.local.set({ [CACHE_KEY]: cache });
}

async function getSession() {
  const r = await chrome.storage.session.get(SESSION_KEY);
  return r[SESSION_KEY] || null;
}

async function setSession(session) {
  if (session) {
    await chrome.storage.session.set({
      [SESSION_KEY]: session,
      [SESSION_META_KEY]: { unlockedAt: session.unlockedAt || Date.now(), count: activeCount(session.vault) },
    });
  } else {
    await chrome.storage.session.remove([SESSION_KEY, SESSION_META_KEY]);
  }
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

async function encodeKdbx(vault, password, baseKdbxBase64) {
  return callOffscreen({
    type: 'offscreen:encode-kdbx',
    vault,
    password,
    // 远端原始 KDBX（base64）：编码时从里面保留笔记图片/附件等二进制池（与 Android 端共用）
    baseKdbx: baseKdbxBase64 || null,
  });
}

function normalizeVault(vault) {
  const v = vault && typeof vault === 'object' ? vault : {};
  v.app = v.app || 'passvault';
  v.format = v.format || 1;
  v.rev = v.rev || 1;
  v.updatedAt = v.updatedAt || Date.now();
  v.items = Array.isArray(v.items) ? v.items : [];
  for (const item of v.items) {
    item.fields = item.fields && typeof item.fields === 'object' ? item.fields : {};
    item.entries = Array.isArray(item.entries) ? item.entries : [];
    item.tags = Array.isArray(item.tags) ? item.tags : [];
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
      });
    }
  } catch (_) {}
  ensureUpdateAlarm();
  maybeAutoCheckUpdate();
}

// ---------- 业务 ----------

async function getStatus() {
  const cfg = await getConfig();
  const session = await getSession();
  const cache = await getCache();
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

async function testConfig(cfg) {
  const webdav = pv().webdav;
  const err = webdav.validateServerUrl(cfg && cfg.davUrl);
  if (err) return { ok: false, error: err };
  try {
    const client = new webdav.WebDavClient({
      url: cfg.davUrl,
      user: cfg.davUser,
      pass: cfg.davPass,
      dir: cfg.davDir || 'passvault',
    });
    await client.test();
    return { ok: true };
  } catch (e) {
    return { ok: false, error: e.message || String(e) };
  }
}

async function unlock(password) {
  if (!password) return { ok: false, error: '请输入保险库密码' };
  const cfg = await getConfig();
  const cache = await getCache();

  let remote = null;
  let remoteErr = null;
  if (cfg.davUrl) {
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
    if (!res.ok) return res;
    const vault = normalizeVault(res.vault);
    await setSession({
      vault,
      password,
      etag: cache.etag || null,
      lastModified: cache.lastModified || null,
      unlockedAt: Date.now(),
      offline: !!remoteErr,
    });
    return {
      ok: true,
      source: 'cache',
      count: activeCount(vault),
      warning: remoteErr ? 'WebDAV 暂不可用（' + remoteErr.message + '），已使用本地缓存' : '',
    };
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
  const username = String(payload.username || '').trim();
  const password = String(payload.password || '');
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
  const password = String(payload.password || '');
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
async function uploadVaultWithRetry(dav, buildVault, password) {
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
      return {
        ok: false,
        error: '读取远端失败：' + e.message,
        offline: true,
        vault: builtOffline && builtOffline.vault,
        itemId: builtOffline && builtOffline.itemId,
        created: builtOffline && builtOffline.created,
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
        vault: baseVault,
        // 把这次已经下载的字节带回给 syncNow 刷缓存，避免未变化时再 GET 一次（省一半下载流量）
        kdbx: remote ? toBase64(remote.bytes) : null,
        etag: remote && remote.etag,
        lastModified: remote && remote.lastModified,
      };
    }
    const enc = await encodeKdbx(built.vault, password, remote ? toBase64(remote.bytes) : null);
    if (!enc.ok) return enc;
    try {
      await dav.putKdbx(fromBase64(enc.kdbx), {
        ifMatch: remote ? remote.etag : null,
        ifUnmodifiedSince: remote && !remote.etag ? remote.lastModified : null,
        createOnly: !remote,
      });
      const meta = await dav.metaOf(dav.kdbxUrl());
      return {
        ok: true,
        changed: true,
        itemId: built.itemId,
        created: built.created,
        vault: built.vault,
        kdbx: enc.kdbx,
        etag: (meta && meta.etag) || null,
        lastModified: (meta && meta.lastModified) || (remote && remote.lastModified) || null,
      };
    } catch (e) {
      if (e instanceof webdav.DavError && e.code === 412) continue;
      return { ok: false, error: e.message || String(e), offline: true, kdbx: enc.kdbx, vault: built.vault, itemId: built.itemId, created: built.created };
    }
  }
  return { ok: false, error: '保存冲突：远端已被其他设备反复更新，请稍后重试' };
}

async function saveLogin(payload) {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定，请先解锁' };
  const cfg = await getConfig();
  const dav = cfg.davUrl ? makeDav(cfg) : null;

  if (dav) {
    const out = await uploadVaultWithRetry(
      dav,
      async (baseVault) => {
        const vault = normalizeVault(baseVault || JSON.parse(JSON.stringify(session.vault)));
        const applied = applyLogin(vault, payload);
        return { ...applied, vault };
      },
      session.password,
    );
    if (out.ok) {
      const vault = normalizeVault(out.vault);
      await setSession({
        ...session,
        vault,
        etag: out.etag || null,
        lastModified: out.lastModified || null,
        offline: false,
      });
      await setBaseHashes(vault);
      if (out.kdbx) {
        await setCache({ kdbx: out.kdbx, etag: out.etag || null, lastModified: out.lastModified || null });
      }
      return {
        ok: true,
        changed: !!out.changed,
        itemId: out.itemId,
        created: !!out.created,
      };
    }
    if (out.vault) {
      // 上传失败（离线）：先写本地缓存，稍后同步
      const enc = out.kdbx || (await encodeKdbx(out.vault, session.password)).kdbx;
      await setSession({ ...session, vault: out.vault, offline: true });
      if (enc) await setCache({ kdbx: enc, etag: session.etag || null, lastModified: session.lastModified || null });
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

  // 未配置 WebDAV：只写本地缓存（加密的 KDBX）
  const vault = normalizeVault(JSON.parse(JSON.stringify(session.vault)));
  const applied = applyLogin(vault, payload);
  if (applied.error) return { ok: false, error: applied.error };
  if (!applied.changed) return { ok: true, changed: false, itemId: applied.itemId };
  const enc = await encodeKdbx(vault, session.password);
  if (!enc.ok) return enc;
  await setSession({ ...session, vault, offline: true });
  await setCache({ kdbx: enc.kdbx, etag: session.etag || null, lastModified: session.lastModified || null });
  return { ok: true, changed: true, itemId: applied.itemId, created: !!applied.created, warning: '未配置 WebDAV，变更只保存在本地缓存' };
}

async function syncNow() {
  const session = await getSession();
  if (!session) return { ok: false, locked: true, error: '保险库已锁定' };
  const cfg = await getConfig();
  if (!cfg.davUrl) return { ok: false, error: '未配置 WebDAV' };
  const dav = makeDav(cfg);

  const base = await getBaseHashes();
  const out = await uploadVaultWithRetry(
    dav,
    async (baseVault) => {
      if (!baseVault) {
        return { changed: true, vault: normalizeVault(structuredClone(session.vault)) };
      }
      const merged = await mergeVaults(session.vault, baseVault, base);
      const changed = await vaultsDiffer(merged, baseVault);
      return { changed, vault: merged };
    },
    session.password,
  );
  if (!out.ok) {
    if (out.offline) {
      return { ok: false, error: out.error };
    }
    return { ok: false, error: out.error };
  }
  const vault = normalizeVault(out.vault || session.vault);
  await setSession({
    ...session,
    vault,
    etag: out.etag || session.etag || null,
    lastModified: out.lastModified || session.lastModified || null,
    offline: false,
  });
  await setBaseHashes(vault);
  if (out.kdbx) {
    await setCache({ kdbx: out.kdbx, etag: out.etag || null, lastModified: out.lastModified || null });
  } else {
    // 未变化也要把远端最新内容刷进缓存
    try {
      const remote = await dav.getKdbx();
      if (remote) {
        await setCache({ kdbx: toBase64(remote.bytes), etag: remote.etag || null, lastModified: remote.lastModified || null });
        await setSession({ ...session, vault, etag: remote.etag || null, lastModified: remote.lastModified || null, offline: false });
      }
    } catch (_) {}
  }
  return { ok: true, action: out.changed ? 'synced' : 'up-to-date', count: activeCount(vault) };
}

async function importLocal(msg) {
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
  // 本地导入的文件没有远端基线：下次同步退回按 updatedAt 取新
  await clearBaseHashes();
  return { ok: true, count: activeCount(vault), warning: '已从本地文件导入并解锁；该文件不会自动写回 WebDAV，需要时请在设置里点「立即同步」' };
}

// ---------- 消息路由 ----------

const HANDLERS = {
  'pv:status': () => getStatus(),
  'pv:config-get': async () => ({ ok: true, config: await getConfig() }),
  'pv:config-save': async (msg) => {
    await setConfig(msg.config || {});
    return { ...(await getStatus()) };
  },
  'pv:config-test': (msg) => testConfig(msg.config || {}),
  'pv:unlock': (msg) => unlock(msg.password),
  'pv:lock': async () => {
    await setSession(null);
    return { ok: true };
  },
  'pv:get-matches': (msg) => getMatches(msg.domain),
  'pv:get-credential': (msg) => getCredential(msg.id),
  'pv:totp': (msg) => getTotp(msg.id),
  'pv:search': (msg) => searchItems(msg.query),
  'pv:save-login': (msg) => saveLogin(msg.payload || {}),
  'pv:check-login': (msg) => checkLogin(msg.payload || {}),
  'pv:pending-save': (msg) => setPendingSave(msg.payload || {}),
  'pv:get-pending-save': () => getPendingSave(),
  'pv:clear-pending-save': () => clearPendingSave(),
  'pv:sync': () => syncNow(),
  'pv:import-local': (msg) => importLocal(msg),
  'pv:check-update': () => checkForUpdate(),
};

chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  if (!msg || typeof msg.type !== 'string' || !msg.type.startsWith('pv:')) return false;
  const handler = HANDLERS[msg.type];
  if (!handler) {
    sendResponse({ ok: false, error: '未知消息：' + msg.type });
    return false;
  }
  Promise.resolve()
    .then(() => handler(msg, sender))
    .then((res) => sendResponse(res))
    .catch((e) => sendResponse({ ok: false, error: (e && e.message) || String(e) }));
  return true;
});

initUpdateScheduling();
