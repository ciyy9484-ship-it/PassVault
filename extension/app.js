"use strict";
/* ============================================================
 * PassVault 扩展：本地 PVLT 缓存 + Android WebDAV KDBX 同步
 * ============================================================ */

const DEFAULT_ITERS = 310000;
const LS_CFG = "pv_cfg", LS_CACHE = "pv_cache", SESSION_PW = "pv_mpw", SESSION_CACHE = "pv_cache_b64";

/* ---------- 小工具 ---------- */
const $ = s => document.querySelector(s);
const esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
const now = () => Date.now();
function toast(msg, ms = 2200) {
  const d = document.createElement("div");
  d.className = "toast"; d.textContent = msg;
  $("#toasts").appendChild(d);
  setTimeout(() => { d.style.opacity = "0"; d.style.transition = "opacity .3s"; setTimeout(() => d.remove(), 320); }, ms);
}
function genId() { return crypto.randomUUID ? crypto.randomUUID() : "xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx".replace(/[xy]/g, c => { const r = crypto.getRandomValues(new Uint8Array(1))[0] % 16; return (c === "x" ? r : (r & 0x3 | 0x8)).toString(16); }); }
function rand(n) { return crypto.getRandomValues(new Uint8Array(n)); }
function bytesToB64(b) { let s = ""; for (let i = 0; i < b.length; i += 0x8000) s += String.fromCharCode(...b.subarray(i, i + 0x8000)); return btoa(s); }
function b64ToBytes(s) { const bin = atob(s); const b = new Uint8Array(bin.length); for (let i = 0; i < bin.length; i++) b[i] = bin.charCodeAt(i); return b; }
function u32be(n) { return new Uint8Array([(n >>> 24) & 255, (n >>> 16) & 255, (n >>> 8) & 255, n & 255]); }
function readU32be(b) { return (b[0] << 24 | b[1] << 16 | b[2] << 8 | b[3]) >>> 0; }
async function copyText(t) {
  if (!S.mpw) return;
  const epoch = S.epoch;
  try { await navigator.clipboard.writeText(t); }
  catch {
    if (S.epoch !== epoch) return;
    const ta = document.createElement("textarea");
    ta.value = t; document.body.appendChild(ta); ta.select();
    document.execCommand("copy"); ta.remove();
  }
  if (S.epoch === epoch) toast("已复制");
}
function fmtTime(ts) { if (!ts) return ""; const d = new Date(ts); const p = n => String(n).padStart(2, "0"); return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`; }
function daysLeft(dateStr) { if (!dateStr) return null; const d = new Date(dateStr + "T00:00:00"); if (isNaN(d)) return null; return Math.ceil((d - now()) / 86400000); }

/* ---------- 加密层（与 Android 端保持一致） ---------- */
async function deriveKey(password, salt, iterations) {
  const base = await crypto.subtle.importKey("raw", new TextEncoder().encode(password), "PBKDF2", false, ["deriveKey"]);
  return crypto.subtle.deriveKey({ name: "PBKDF2", salt, iterations, hash: "SHA-256" }, base, { name: "AES-GCM", length: 256 }, false, ["encrypt", "decrypt"]);
}
async function encryptVault(password, jsonText) {
  const salt = rand(16), iters = DEFAULT_ITERS, iv = rand(12);
  const key = await deriveKey(password, salt, iters); // 密钥必须由写入文件的盐派生
  const ct = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, key, new TextEncoder().encode(jsonText)));
  const out = new Uint8Array(37 + ct.length);
  out.set([0x50, 0x56, 0x4C, 0x54, 1], 0); out.set(salt, 5); out.set(u32be(iters), 21); out.set(iv, 25); out.set(ct, 37);
  return out;
}
async function decryptVault(password, bytes) {
  if (bytes.length < 37 || bytes[0] !== 0x50 || bytes[1] !== 0x56 || bytes[2] !== 0x4C || bytes[3] !== 0x54) throw new Error("NOT_VAULT");
  if (bytes[4] !== 1) throw new Error("VERSION");
  const salt = bytes.slice(5, 21), iters = readU32be(bytes.slice(21, 25)), iv = bytes.slice(25, 37);
  const k = await deriveKey(password, salt, iters);
  try {
    const pt = await crypto.subtle.decrypt({ name: "AES-GCM", iv }, k, bytes.slice(37));
    return new TextDecoder().decode(pt);
  } catch { throw new Error("BAD_PASSWORD"); }
}

/* ---------- TOTP（RFC 6238，HMAC-SHA1 / 30s / 6 位） ---------- */
function base32Decode(s) {
  const A = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  let bits = 0, val = 0; const out = [];
  for (const c of String(s || "").toUpperCase().replace(/=+$/, "").replace(/\s+/g, "")) {
    const i = A.indexOf(c); if (i < 0) continue;
    val = (val << 5) | i; bits += 5;
    if (bits >= 8) { out.push((val >>> (bits - 8)) & 255); bits -= 8; }
  }
  return new Uint8Array(out);
}
async function totpCode(secretB32, period = 30, digits = 6) {
  const key = base32Decode(secretB32);
  if (!key.length) return null;
  const counter = Math.floor(Date.now() / 1000 / period);
  const msg = new Uint8Array(8);
  new DataView(msg.buffer).setUint32(4, counter); // 高 32 位为 0，2106 年前够用
  const ck = await crypto.subtle.importKey("raw", key, { name: "HMAC", hash: "SHA-1" }, false, ["sign"]);
  const mac = new Uint8Array(await crypto.subtle.sign("HMAC", ck, msg));
  const off = mac[mac.length - 1] & 0x0f;
  const code = ((mac[off] & 0x7f) << 24 | mac[off + 1] << 16 | mac[off + 2] << 8 | mac[off + 3]) % 10 ** digits;
  return String(code).padStart(digits, "0");
}
function totpRemaining(period = 30) { return period - (Math.floor(Date.now() / 1000) % period); }

/* ---------- 全局状态 ---------- */
const S = { mpw: null, vault: null, cfg: null, tab: "passwords", notesFilter: "all", search: "", lastSyncOk: null, syncError: null, editing: null, genTarget: null, askPwResolve: null, davPass: null, syncPass: null, op: null, epoch: 0 };

function loadCfg() {
  try { S.cfg = JSON.parse(localStorage.getItem(LS_CFG)) || {}; } catch { S.cfg = {}; }
  S.cfg.autosync = S.cfg.autosync !== false;
  S.cfg.lockMin = S.cfg.lockMin ?? 5;
  S.cfg.rememberSess = S.cfg.rememberSess !== false;
  if (S.cfg.theme === undefined) S.cfg.theme = matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light";
}
let openCache, openCfg;
function saveCfg(cfg = S.cfg) {
  if (sharedStateChanged()) { invalidatePopup(); throw new Error("本机设置已更新，请重新解锁后再试"); }
  const encoded = JSON.stringify(cfg);
  localStorage.setItem(LS_CFG, encoded);
  openCfg = encoded;
  S.cfg = cfg;
  applyTheme();
}
function sharedStateChanged() {
  return localStorage.getItem(LS_CACHE) !== openCache || localStorage.getItem(LS_CFG) !== openCfg;
}
function applyTheme() { document.documentElement.dataset.theme = S.cfg.theme; }
function davConfigured() { return !!S.cfg.dav?.url; }

// 同一弹窗只允许一个异步写入者。锁定立即撤销其提交权限并中止网络。
function cancelOp() {
  const op = S.op;
  S.op = null;
  op?.controller.abort();
  settlePw(null);
}
function checkOp(op) {
  if (S.op === op && sharedStateChanged()) invalidatePopup();
  if (S.op !== op) throw new DOMException("操作已取消", "AbortError");
}
async function runOp(kind, fn, onError = e => toast(e.message)) {
  if (S.op || (kind !== "unlock" && !S.mpw)) return false;
  if (sharedStateChanged()) { invalidatePopup(); return false; }
  const op = { kind, controller: new AbortController() };
  S.op = op;
  try { return await fn(op); }
  catch (e) { if (S.op === op) onError(e); return false; }
  finally { if (S.op === op) { S.op = null; refreshSyncUI(); } }
}
function prepareChange() {
  if (S.op?.kind === "sync" || S.op?.kind === "test") { cancelOp(); refreshSyncUI(); }
  if (S.op || !S.mpw) { toast("请等待当前操作完成"); return false; }
  return true;
}

/* ---------- 本地 PVLT 缓存及扩展会话 ---------- */
function cacheGet() { const b = localStorage.getItem(LS_CACHE); return b ? b64ToBytes(b) : null; }
function cachePut(bytes) {
  const encoded = bytesToB64(bytes);
  localStorage.setItem(LS_CACHE, encoded);
  openCache = encoded;
}
let sessionQueue = Promise.resolve();
let sessionVersion = 0;
function publishSession() {
  const pw = S.cfg.rememberSess && S.mpw;
  const cache = pw && localStorage.getItem(LS_CACHE);
  const version = ++sessionVersion;
  const publish = async () => {
    if (version !== sessionVersion || !globalThis.chrome?.storage?.session) return;
    if (pw && cache) {
      if (sharedStateChanged()) return;
      await chrome.storage.session.set({ [SESSION_PW]: pw, [SESSION_CACHE]: cache });
    } else await chrome.storage.session.remove([SESSION_PW, SESSION_CACHE]);
    chrome.runtime.sendMessage({ type: "pv-vault-updated" }).catch(() => {});
  };
  sessionQueue = sessionQueue.then(() => globalThis.navigator?.locks
    ? navigator.locks.request("passvault-session", publish) : publish()).catch(() => {});
  return sessionQueue;
}
function commitVault(vault, bytes) {
  cachePut(bytes);
  S.vault = vault;
  publishSession();
  renderTab({ keepSettings: true });
}
async function saveLocalVault(vault) {
  if (!prepareChange()) return false;
  return runOp("local", async op => {
    const bytes = await encryptVault(S.mpw, JSON.stringify(vault));
    checkOp(op);
    commitVault(vault, bytes);
    scheduleSync();
    return true;
  });
}

/* ---------- 数据模型 ---------- */
function newVault() { return { app: "passvault", format: 1, rev: 1, updatedAt: now(), items: [] }; }
function newItem(type) {
  return { id: genId(), type, title: "", favorite: false, tags: [], deleted: false, createdAt: now(), updatedAt: now(), fields: {}, entries: [] };
}
function validateVault(vault) {
  const record = x => x && typeof x === "object" && !Array.isArray(x);
  if (vault?.app !== "passvault" || vault.format !== 1 || !Array.isArray(vault.items)) throw new Error("保险库格式无效");
  const ids = new Set();
  for (const it of vault.items) {
    if (typeof it?.id !== "string" || !it.id || ids.has(it.id) || typeof it.type !== "string" || !it.type ||
        typeof it.title !== "string" || !Number.isSafeInteger(it.updatedAt) || it.updatedAt < 0 || !record(it.fields) ||
        Object.values(it.fields).some(value => typeof value !== "string") ||
        (it.deleted !== undefined && typeof it.deleted !== "boolean") ||
        (it.tags !== undefined && (!Array.isArray(it.tags) || it.tags.some(t => typeof t !== "string"))) ||
        (it.entries !== undefined && (!Array.isArray(it.entries) || it.entries.some(e => !record(e))))) throw new Error("保险库条目格式无效");
    ids.add(it.id);
  }
  return vault;
}
function mergeVaults(local, remote) {
  const remoteIds = new Set(remote.items.map(it => it.id));
  const map = new Map(local.items.map(it => [it.id, it]));
  let localAhead = local.items.some(it => !remoteIds.has(it.id));
  let remoteAhead = false;
  for (const it of remote.items) {
    const cur = map.get(it.id);
    const localWins = cur && (cur.updatedAt > it.updatedAt || (cur.updatedAt === it.updatedAt && cur.deleted && !it.deleted));
    if (localWins) localAhead = true;
    else {
      map.set(it.id, it);
      if (!cur || JSON.stringify(cur) !== JSON.stringify(it)) remoteAhead = true;
    }
  }
  const items = [...map.values()].sort((a, b) => b.updatedAt - a.updatedAt);
  return { vault: { ...remote, ...local, items, rev: Math.max(local.rev || 0, remote.rev || 0) + 1, updatedAt: now() }, localAhead, remoteAhead };
}
function editedItem(it, changes) {
  return { ...it, ...changes, updatedAt: Math.max(now(), it.updatedAt + 1) };
}
async function saveItem(it) {
  const items = S.vault.items.some(x => x.id === it.id) ? S.vault.items.map(x => x.id === it.id ? it : x) : [it, ...S.vault.items];
  return saveLocalVault({ ...S.vault, items, rev: S.vault.rev + 1, updatedAt: now() });
}

/* ---------- WebDAV ---------- */
function davUrl(dav) {
  let url;
  try { url = new URL(dav.url); } catch { throw new Error("请输入有效的 WebDAV 服务器地址"); }
  if (!/^https?:$/.test(url.protocol) || url.username || url.password || url.search || url.hash) throw new Error("WebDAV 地址必须是无凭据、查询参数或片段的 HTTP(S) URL");
  const segments = (dav.dir || "passvault").replace(/^\/+|\/+$/g, "").split("/");
  if (segments.some(s => !s || s === "." || s === ".." || s.includes("\\"))) throw new Error("WebDAV 目录名无效");
  url.pathname = url.pathname.replace(/\/+$/, "") + "/" + segments.map(encodeURIComponent).join("/");
  return { dir: url.href, file: url.href + "/passvault.kdbx", legacy: url.href + "/vault.bin" };
}
const encryptSecret = async (pw, value) => bytesToB64(await encryptVault(pw, value));
const decryptSecret = (pw, value) => decryptVault(pw, b64ToBytes(value));
async function readDavSecrets(pw) {
  const dav = S.cfg.dav || {};
  const read = async value => { try { return value ? await decryptSecret(pw, value) : null; } catch { return null; } };
  const [storedDavPass, syncPass] = await Promise.all([read(dav.passwordEnc), read(dav.syncPasswordEnc)]);
  const legacy = typeof dav.password === "string" && dav.password ? dav.password : null;
  if (!legacy) return { davPass: storedDavPass, syncPass, migrated: null };
  const { password, ...rest } = dav;
  return { davPass: legacy, syncPass, migrated: { ...rest, passwordEnc: await encryptSecret(pw, legacy) } };
}
function davContext(op) {
  const paths = davUrl(S.cfg.dav);
  const username = S.cfg.dav.username || "";
  if (S.cfg.dav.passwordEnc && S.davPass === null) throw new Error("无法解密已保存的 WebDAV 密码，请在设置中重新输入");
  const auth = username || S.davPass ? "Basic " + bytesToB64(new TextEncoder().encode(username + ":" + (S.davPass || ""))) : null;
  return { paths, auth, op };
}
async function davRaw({ op, auth }, url, method, extra = {}, body) {
  checkOp(op);
  const headers = new Headers(extra);
  if (auth) headers.set("Authorization", auth);
  try {
    // Fetch 会在跨源 GET 重定向时移除 Authorization；omit 禁止携带或保存 Cookie。
    const res = await fetch(url, { method, headers, body, credentials: "omit", redirect: method === "GET" ? "follow" : "error", cache: "no-store", referrerPolicy: "no-referrer", signal: op.controller.signal });
    checkOp(op);
    return res;
  } catch (e) {
    checkOp(op);
    throw new Error(method + " 请求失败：请检查网络、访问权限和服务器重定向设置");
  }
}
function httpError(action, res) {
  return new Error(action + "失败：HTTP " + res.status + (res.status === 401 ? "（检查 WebDAV 账号或应用密码）" : res.status === 403 ? "（检查访问权限）" : ""));
}
async function davGet(ctx, path, label) {
  const res = await davRaw(ctx, path, "GET", { Accept: "application/octet-stream" });
  if (res.status === 404) {
    await res.body?.cancel();
    const probe = await davRaw(ctx, path, "PROPFIND", { Depth: "0" });
    await probe.body?.cancel();
    if (probe.status === 404 && !probe.redirected && probe.url === path) return null;
    throw new Error(label + "下载返回 404，但无法确认原路径不存在（PROPFIND " + probe.status + "）；请检查下载链接或权限，未上传");
  }
  if (res.status !== 200) throw httpError(label + "下载", res);
  const value = res.headers.get("ETag");
  const etag = res.url && new URL(res.url).origin === new URL(path).origin && /^"[\x21\x23-\x7e\x80-\xff]*"$/.test(value || "") ? value : null;
  const bytes = new Uint8Array(await res.arrayBuffer());
  checkOp(ctx.op);
  return { bytes, etag };
}
async function davTest() {
  return runOp("test", async op => {
    const ctx = davContext(op);
    const res = await davRaw(ctx, ctx.paths.dir, "PROPFIND", { Depth: "0" });
    if (!res.ok && res.status !== 404) throw httpError("连接", res);
    toast(res.status === 404 ? "服务可达，目录尚不存在" : "连接成功");
  });
}
async function davPut(ctx, bytes, original) {
  if (!original) {
    const dir = await davRaw(ctx, ctx.paths.dir, "PROPFIND", { Depth: "0" });
    if (dir.status === 404) {
      const res = await davRaw(ctx, ctx.paths.dir, "MKCOL");
      if (!res.ok && res.status !== 405) throw httpError("创建目录", res);
    } else if (!dir.ok) throw httpError("检查目录", dir);
  }
  const conditions = original ? (original.etag ? { "If-Match": original.etag } : {}) : { "If-None-Match": "*" };
  const res = await davRaw(ctx, ctx.paths.file, "PUT", { "Content-Type": "application/x-kdbx", ...conditions }, bytes);
  if (res.status === 412) throw new Error("远端保险库刚被其他设备更新。本机修改已保留，请点击「立即同步」重新下载合并");
  if (!res.ok) throw httpError("上传", res);
}
async function readLegacy(ctx, silent) {
  const old = await davGet(ctx, ctx.paths.legacy, "旧库 vault.bin");
  if (!old) return null;
  const decode = async pw => validateVault(JSON.parse(await decryptVault(pw, old.bytes)));
  const instructions = "请用旧主密码解锁旧库，或在旧版扩展导出 .pvault 后妥善备份；旧文件不会被覆盖";
  try { return await decode(S.mpw); }
  catch (e) {
    if (e.message !== "BAD_PASSWORD") throw new Error("旧库 vault.bin 无法解析，已停止迁移，请先备份并检查该文件");
  }
  checkOp(ctx.op);
  if (silent) throw new Error("旧库 vault.bin 需要旧主密码，请点击「立即同步」进行迁移");
  const pw = await askPw("迁移 vault.bin：请输入旧版扩展的主密码");
  checkOp(ctx.op);
  if (!pw) throw new Error("已取消迁移。" + instructions);
  try { return await decode(pw); }
  catch { throw new Error("无法解密或验证旧库。" + instructions); }
}

/* ---------- 同步 ---------- */
function setSyncState(txt, spinning) {
  $("#syncstate").textContent = txt;
  $("#syncIco").className = spinning ? "spin" : "";
}
let syncTimer = null;
function scheduleSync() {
  clearTimeout(syncTimer);
  if (davConfigured() && S.syncPass && S.cfg.autosync && S.mpw) syncTimer = setTimeout(() => syncNow({ silent: true }), 1500);
}
async function syncNow({ silent = false } = {}) {
  if (!S.mpw) return;
  if (!davConfigured() || !S.syncPass) {
    if (!silent) toast(!davConfigured() ? "请先在设置里配置 WebDAV" : "请在设置中输入并保存同步库密码");
    return;
  }
  if (S.op) { if (!silent) toast("请等待当前操作完成"); return; }
  clearTimeout(syncTimer);
  return runOp("sync", async op => {
    S.syncError = null;
    setSyncState("正在同步…", true);
    const ctx = davContext(op), syncPass = S.syncPass, mpw = S.mpw;
    const codec = globalThis.PassVaultKdbx;
    if (!codec) throw new Error("KDBX 组件未加载，请重新安装完整扩展");
    const original = await davGet(ctx, ctx.paths.file, "同步库");
    let remote, db = null;
    if (original) {
      try {
        const decoded = await codec.read(original.bytes, syncPass);
        remote = validateVault(decoded.vault);
        db = decoded.db;
      } catch (e) {
        if (e.code === "KDBX_BAD_PASSWORD") throw new Error("同步库密码错误：请在设置中输入与 Android 相同的同步库密码；未上传");
        throw new Error("无法读取 KDBX 同步库（文件损坏或不受支持）；未上传");
      }
    } else remote = await readLegacy(ctx, silent);
    checkOp(op);
    const merged = remote ? mergeVaults(S.vault, remote) : { vault: S.vault };
    if (!original || merged.localAhead) {
      const bytes = await codec.write(merged.vault, syncPass, db);
      checkOp(op);
      await davPut(ctx, bytes, original);
    }
    if (merged.remoteAhead) {
      const encrypted = await encryptVault(mpw, JSON.stringify(merged.vault));
      checkOp(op);
      commitVault(merged.vault, encrypted);
    }
    S.lastSyncOk = now();
    if (!silent) toast("同步完成");
    return true;
  }, e => {
    S.syncError = e.message;
    if (!silent) toast("同步失败：" + e.message, 4400);
  });
}

/* ---------- 类型元数据 ---------- */
const TYPES = {
  password: { label: "密码", emoji: "🔑", color: "#3482FF", fields: [["username", "用户名 / 邮箱"], ["password", "密码"], ["totpSecret", "2FA 密钥（TOTP Base32）"], ["url", "网址"], ["notes", "备注", "textarea"]] },
  panel:    { label: "面板", emoji: "🖥️", color: "#34C759", fields: [["url", "面板地址"], ["username", "用户名"], ["password", "密码"], ["totpSecret", "2FA 密钥（TOTP Base32）"], ["notes", "备注", "textarea"]] },
  vps:      { label: "VPS", emoji: "🖧", color: "#AF52DE", fields: [["host", "IP / 主机名"], ["port", "SSH 端口"], ["username", "用户名"], ["password", "密码"], ["key", "SSH 私钥", "textarea"], ["provider", "服务商"], ["expiresAt", "到期日期", "date"], ["notes", "备注", "textarea"]] },
  domain:   { label: "域名", emoji: "🌐", color: "#FF9500", fields: [["domain", "域名"], ["registrar", "注册商"], ["expiresAt", "到期日期", "date"], ["dnsProvider", "DNS 服务商"], ["notes", "备注", "textarea"]] },
  cert:     { label: "证书", emoji: "🛡️", color: "#5856D6", fields: [["domain", "证书域名"], ["issuer", "签发机构"], ["expiresAt", "到期日期", "date"], ["notes", "备注", "textarea"]] },
  note:     { label: "笔记", emoji: "📝", color: "#8E8E93", fields: [["content", "内容", "textarea"]] },
  custom:   { label: "自定义", emoji: "📦", color: "#FF2D55" }
};
/* 密码 tab 只放 password；其余类型归「笔记」tab */
const NOTES_TYPES = ["panel", "vps", "domain", "cert", "note", "custom"];
const TYPE_LABEL = { all: "全部", fav: "收藏", password: "密码", panel: "面板", vps: "VPS", domain: "域名", cert: "证书", note: "笔记", custom: "自定义" };
function typeMeta(t) { return Object.hasOwn(TYPES, t) ? TYPES[t] : { ...TYPES.custom, label: "其他类型" }; }
function itemSummary(it) {
  const f = it.fields || {};
  if (it.type === "password") return f.username || f.url || "";
  if (it.type === "panel") return f.url || f.username || "";
  if (it.type === "vps") return [f.host, f.provider, f.expiresAt ? "到期 " + f.expiresAt : ""].filter(Boolean).join(" · ");
  if (it.type === "domain") return [f.domain, f.registrar, f.expiresAt ? "到期 " + f.expiresAt : ""].filter(Boolean).join(" · ");
  if (it.type === "cert") return [f.domain, f.issuer, f.expiresAt ? "到期 " + f.expiresAt : ""].filter(Boolean).join(" · ");
  if (it.type === "note") return (f.content || "").slice(0, 60);
  if (it.type === "custom") return (it.entries || []).map(e => e.key).join(" / ");
  return f.pkRpId || "";
}

/* ---------- 解锁 / 创建 ---------- */
function showLockHint() {
  const hasCache = !!localStorage.getItem(LS_CACHE);
  $("#lockHint").textContent = hasCache ? "输入主密码解锁本机保险库" : "先创建本地保险库，再配置 WebDAV 同步";
  $("#createLinkWrap").classList.toggle("hidden", hasCache);
  $("#btnUnlock").disabled = !hasCache;
}
async function unlockFlow(password, op) {
  const bytes = cacheGet();
  if (!bytes) throw new Error("请先创建本地保险库");
  let vault;
  try { vault = validateVault(JSON.parse(await decryptVault(password, bytes))); }
  catch (e) { if (e.message === "BAD_PASSWORD") return false; throw e; }
  const secrets = await readDavSecrets(password);
  checkOp(op);
  enterApp(password, vault, secrets);
  scheduleSync();
  return true;
}
async function createVaultFlow(password, op) {
  if (cacheGet()) throw new Error("本机已有保险库，请返回解锁");
  const vault = newVault();
  const [encrypted, secrets] = await Promise.all([encryptVault(password, JSON.stringify(vault)), readDavSecrets(password)]);
  checkOp(op);
  cachePut(encrypted);
  S.tab = "settings";
  enterApp(password, vault, secrets);
}
function enterApp(password, vault, secrets) {
  if (secrets.migrated) saveCfg({ ...S.cfg, dav: secrets.migrated });
  S.mpw = password; S.vault = vault; S.davPass = secrets.davPass; S.syncPass = secrets.syncPass;
  for (const id of ["mpw", "mpwNew", "mpwNew2"]) $("#" + id).value = "";
  publishSession();
  $("#lock").style.display = "none"; $("#app").style.display = "block";
  resetActivity();
  renderTab();
}

/* ---------- 渲染：Tab ---------- */
function renderTab({ keepSettings = false } = {}) {
  document.querySelectorAll(".navitem").forEach(b => b.classList.toggle("on", b.dataset.tab === S.tab));
  $("#tabPasswords").classList.toggle("hidden", S.tab !== "passwords");
  $("#tabNotes").classList.toggle("hidden", S.tab !== "notes");
  $("#tabGen").classList.toggle("hidden", S.tab !== "gen");
  $("#tabSettings").classList.toggle("hidden", S.tab !== "settings");
  $("#search").classList.toggle("hidden", S.tab === "gen" || S.tab === "settings");
  if (S.tab === "passwords") renderPasswords();
  if (S.tab === "notes") renderNotes();
  if (S.tab === "gen") renderGenTab();
  if (S.tab === "settings" && !keepSettings) renderSettingsTab();
  refreshSyncUI();
}

function visibleItems(matchesType) {
  const q = S.search.trim().toLowerCase();
  return (S.vault.items || [])
    .filter(it => !it.deleted)
    .filter(it => matchesType(it.type))
    .filter(it => !q || [it.title, itemSummary(it), ...(it.tags || []), ...Object.values(it.fields || {})].join(" ").toLowerCase().includes(q))
    .sort((a, b) => (b.favorite - a.favorite) || ((b.updatedAt || 0) - (a.updatedAt || 0)));
}

function itemCard(it, opts = {}) {
  const m = typeMeta(it.type);
  const s = itemSummary(it);
  const hasPw = it.fields && it.fields.password;
  const hasUser = it.fields && it.fields.username;
  const totp = (it.fields && it.fields.totpSecret) ? `<div class="totpc" data-totp="${esc(it.id)}" style="margin-top:4px">⏱ <span data-code>······</span> <span class="cd" data-cd></span></div>` : "";
  return `<div class="item" data-id="${esc(it.id)}">
    <div class="ticon" style="background:${m.color}">${m.emoji}</div>
    <div class="meta"><div class="t">${esc(it.title)}${it.favorite ? '<span class="star">★</span>' : ""}${it.tags && it.tags.length ? '<span style="font-size:11px;color:var(--sub)">#' + it.tags.map(esc).join(" #") + "</span>" : ""}</div><div class="s">${esc(s)}</div>${totp}</div>
    <div class="acts">
      ${hasUser ? `<button class="ibtn" data-act="copyUser" title="复制账号">👤</button>` : ""}
      ${hasPw ? `<button class="ibtn" data-act="copyPw" title="复制密码">🔑</button>` : ""}
      <button class="ibtn" data-act="fav" title="收藏">${it.favorite ? "★" : "☆"}</button>
    </div>
  </div>`;
}

function renderPasswords() {
  const items = visibleItems(t => t === "password");
  $("#tabPasswords").innerHTML = items.length
    ? items.map(it => itemCard(it)).join("")
    : `<div class="empty"><div class="big">🔑</div>还没有密码条目，点右上角 ＋ 新增</div>`;
}

function renderNotes() {
  const cats = ["all", ...NOTES_TYPES];
  const counts = {};
  for (const c of cats) counts[c] = (S.vault.items || []).filter(it => !it.deleted && (c === "all" || it.type === c)).length;
  const chips = cats.map(c => `<button class="chip ${S.notesFilter === c ? "on" : ""}" data-cat="${c}">${TYPE_LABEL[c]}${counts[c] ? ` <b>${counts[c]}</b>` : ""}</button>`).join("");
  const items = visibleItems(t => S.notesFilter === "all" ? t !== "password" : t === S.notesFilter);
  const list = items.length
    ? items.map(it => itemCard(it)).join("")
    : `<div class="empty"><div class="big">📝</div>这里记录 VPS / 面板 / 域名 / 证书等基础设施信息<br>点右上角 ＋ 新增</div>`;
  $("#tabNotes").innerHTML = `<div class="chips">${chips}</div>${list}`;
  $("#tabNotes").querySelectorAll(".chip").forEach(b => b.onclick = () => { S.notesFilter = b.dataset.cat; renderNotes(); });
}

function renderGenTab() {
  $("#tabGen").innerHTML = `
    <div class="sect">密码生成器</div>
    <div class="genbox"><div class="pw" id="genTabPw"></div>
      <div class="frow"><button class="btn small" id="genTabRegen">⟳ 重新生成</button><button class="btn small primary" id="genTabCopy">📋 复制</button></div>
    </div>
    <label>长度：<span id="genTabLenV">16</span></label>
    <input type="range" class="slider" id="genTabLen" min="6" max="64" value="16">
    <div class="genopts">
      <label class="chk"><input type="checkbox" id="tgU" checked>大写 A-Z</label>
      <label class="chk"><input type="checkbox" id="tgL" checked>小写 a-z</label>
      <label class="chk"><input type="checkbox" id="tgD" checked>数字 0-9</label>
      <label class="chk"><input type="checkbox" id="tgS">符号 !@#$</label>
      <label class="chk"><input type="checkbox" id="tgE">去掉易混淆 0O1lI</label>
    </div>`;
  const regen = () => {
    const opt = { u: $("#tgU").checked, l: $("#tgL").checked, d: $("#tgD").checked, s: $("#tgS").checked, exclude: $("#tgE").checked };
    $("#genTabLenV").textContent = $("#genTabLen").value;
    $("#genTabPw").textContent = genPassword(+$("#genTabLen").value, opt);
  };
  $("#genTabLen").oninput = regen;
  ["tgU", "tgL", "tgD", "tgS", "tgE"].forEach(id => $("#" + id).onchange = regen);
  $("#genTabRegen").onclick = regen;
  $("#genTabCopy").onclick = () => copyText($("#genTabPw").textContent);
  regen();
}

/* ---------- TOTP 定时刷新 ---------- */
setInterval(async () => {
  if (!S.vault) return;
  const vault = S.vault;
  const live = document.querySelectorAll("[data-totp]");
  if (!live.length) return;
  for (const box of live) {
    const it = vault.items.find(x => x.id === box.dataset.totp);
    if (!it || !it.fields || !it.fields.totpSecret) continue;
    const code = await totpCode(it.fields.totpSecret);
    if (S.vault !== vault || !box.isConnected) return;
    const cd = totpRemaining();
    const c = box.querySelector("[data-code]"), d = box.querySelector("[data-cd]");
    if (c) c.textContent = code ? code.replace(/^(\d{3})(?=\d)/, "$1 ") : "无效密钥";
    if (d) d.textContent = cd + "s";
    const big = document.getElementById("totpLiveCode"), bigCd = document.getElementById("totpLiveCd");
    if (big && document.getElementById("totpLiveId")?.value === it.id) { big.textContent = code || "无效"; if (bigCd) bigCd.textContent = cd + "s 后刷新"; }
  }
}, 1000);

/* ---------- 详情 ---------- */
function openDetail(id) {
  const it = S.vault.items.find(x => x.id === id);
  if (!it || it.deleted) return;
  const m = typeMeta(it.type);
  const rows = [];
  if (it.type === "custom") {
    for (const e of it.entries || []) rows.push({ k: e.key, v: e.value, secret: e.secret, mono: e.secret });
  } else if (Object.hasOwn(TYPES, it.type)) {
    const labels = { username: "账号", password: "密码", totpSecret: "2FA 密钥", url: "网址", host: "主机", port: "端口", key: "SSH 私钥", provider: "服务商", expiresAt: "到期", domain: "域名", registrar: "注册商", dnsProvider: "DNS", issuer: "签发机构", content: "内容", notes: "备注" };
    for (const [k, v] of Object.entries(it.fields || {})) if (v && k !== "totpSecret") rows.push({ k: labels[k] || k, v, secret: k === "password" || k === "key", mono: k === "password" || k === "key", url: k === "url", date: k === "expiresAt" });
  }
  const dl = rows.filter(r => r.date).map(r => daysLeft(r.v)).find(n => n !== null);
  const expireWarn = dl !== null && dl !== undefined ? (dl < 0 ? `<div style="color:var(--danger);font-size:13px;margin:6px 0">⚠ 已过期 ${-dl} 天</div>` : dl <= 30 ? `<div style="color:var(--danger);font-size:13px;margin:6px 0">⚠ ${dl} 天后到期</div>` : "") : "";
  const totpRow = (it.fields && it.fields.totpSecret) ? `
    <div class="dfield"><div class="fk">2FA 验证码</div>
      <div class="fv"><span class="totpbig" id="totpLiveCode">······</span> <span class="totpcd" id="totpLiveCd"></span></div>
      <button class="ibtn" id="totpCopyKey" title="复制密钥">🗝</button>
      <button class="ibtn" id="totpCopyCode" title="复制验证码">📋</button>
    </div>
    <input type="hidden" id="totpLiveId" value="${esc(it.id)}">` : "";
  $("#detailSheet").innerHTML = `
    <h2><span>${m.emoji} ${esc(it.title)}</span><button class="ibtn" data-close>✕</button></h2>
    <div class="sub">${m.label} · 更新于 ${fmtTime(it.updatedAt)}${it.tags && it.tags.length ? " · " + it.tags.map(t => "#" + esc(t)).join(" ") : ""}</div>
    ${expireWarn}
    <div style="margin:14px 0 4px">
      ${totpRow}
      ${rows.map((r, i) => `<div class="dfield"><div class="fk">${esc(r.k)}</div><div class="fv ${r.mono ? "mono" : ""} ${r.secret ? "blur" : ""}" id="dfv${i}">${esc(r.v)}</div>
        ${r.url ? `<button class="ibtn" data-openi="${i}">↗</button>` : ""}
        ${r.secret ? `<button class="ibtn" data-reveal="dfv${i}">👁</button>` : ""}
        <button class="ibtn" data-copyi="${i}">📋</button>
      </div>`).join("")}
    </div>
    <div class="row-actions">
      <button class="btn" id="dFav">${it.favorite ? "★ 取消收藏" : "☆ 收藏"}</button>
      <button class="btn" id="dEdit">✏️ 编辑</button>
      <button class="btn danger" id="dDel">🗑 删除</button>
    </div>`;
  $("#detailSheet").querySelectorAll("[data-openi]").forEach(b => b.onclick = () => openUrl(rows[+b.dataset.openi].v));
  $("#detailSheet").querySelectorAll("[data-copyi]").forEach(b => b.onclick = () => copyText(rows[+b.dataset.copyi].v));
  $("#detailSheet").querySelectorAll("[data-reveal]").forEach(b => b.onclick = () => $("#" + b.dataset.reveal).classList.toggle("blur"));
  if (it.fields && it.fields.totpSecret) {
    $("#totpCopyKey").onclick = () => copyText(it.fields.totpSecret);
    $("#totpCopyCode").onclick = async () => { const epoch = S.epoch; const c = await totpCode(it.fields.totpSecret); if (c && S.epoch === epoch && S.mpw) copyText(c); };
  }
  const latest = () => {
    const current = S.vault?.items.find(x => x.id === id);
    if (!current || current.deleted) { toast("条目已删除"); return null; }
    if (JSON.stringify(current) !== JSON.stringify(it)) { openDetail(id); toast("条目已同步更新，请检查后再操作"); return null; }
    return current;
  };
  $("#dFav").onclick = async () => {
    const current = latest(), sheetAction = $("#dFav");
    if (current && await saveItem(editedItem(current, { favorite: !current.favorite })) && sheetAction.isConnected) openDetail(id);
  };
  $("#dEdit").onclick = () => { const current = latest(); if (current) { closeModal("mDetail"); openEdit(current); } };
  $("#dDel").onclick = () => {
    const current = latest();
    if (!current) return;
    const sheetAction = $("#dDel");
    showConfirm("删除条目", `确定删除「${current.title}」吗？删除会同步到其他设备。`, async () => {
      if (await saveItem(editedItem(current, { deleted: true })) && sheetAction.isConnected) { closeModal("mDetail"); toast("已删除"); }
    });
  };
  $("#mDetail").classList.add("show");
}
function openUrl(u) { if (!/^https?:\/\//i.test(u)) u = "https://" + u; window.open(u, "_blank", "noopener,noreferrer"); }

/* ---------- 新增 / 编辑 ---------- */
function openTypePicker() {
  $("#typeGrid").innerHTML = Object.entries(TYPES).map(([k, v]) =>
    `<button class="etype" data-t="${k}"><span class="te">${v.emoji}</span>${v.label}</button>`).join("");
  $("#typeGrid").querySelectorAll(".etype").forEach(b => b.onclick = () => { closeModal("mType"); openEdit(null, b.dataset.t); });
  $("#mType").classList.add("show");
}
function openEdit(existing, type, opts = {}) {
  const it = existing ? structuredClone(existing) : newItem(type || "password");
  if (opts.title) it.title = opts.title;
  const m = typeMeta(it.type);
  const isCustom = it.type === "custom";
  const typeChips = !existing ? `<div class="chips" style="padding-top:2px">${Object.entries(TYPES).map(([k, v]) =>
    `<button class="chip ${it.type === k ? "on" : ""}" data-et="${k}">${v.emoji} ${v.label}</button>`).join("")}</div>` : "";
  let html = `<h2>${existing ? "编辑" : "新增"} · ${m.emoji} ${m.label} <button class="ibtn" data-close>✕</button></h2>
    ${typeChips}
    <label>名称（必填）</label><input id="eTitle" value="${esc(it.title)}" placeholder="例如：某某网站 / 宝塔面板 / VPS1">`;
  if (isCustom) {
    html += `<label>键值对（勾选表示敏感值）</label><div id="eEntries"></div>
      <button class="btn small" id="eAddEntry">＋ 添加键值对</button>`;
  } else {
    for (const [k, lbl, kind] of m.fields || []) {
      if (kind === "textarea") html += `<label>${lbl}</label><textarea id="ef_${k}" data-k="${k}">${esc(it.fields[k] || "")}</textarea>`;
      else if (kind === "date") html += `<label>${lbl}</label><input type="date" id="ef_${k}" data-k="${k}" value="${esc(it.fields[k] || "")}">`;
      else {
        const isTotp = k === "totpSecret";
        html += `<label>${lbl}</label><div class="frow"><input id="ef_${k}" data-k="${k}" type="${k === "password" ? "password" : "text"}" value="${esc(it.fields[k] || "")}" autocomplete="off" ${isTotp ? 'style="font-family:ui-monospace,monospace"' : ""}>
          ${k === "password" ? `<button class="ibtn" data-toggle-pw="ef_${k}" title="显示">👁</button><button class="ibtn" data-gen-pw="ef_${k}" title="生成密码">🎲</button>` : ""}</div>
          ${isTotp ? `<div style="font-size:11.5px;color:var(--sub);margin-top:-2px">从绑定 App 里导出「 Setup Key / 密钥」粘贴到这里，格式如 JBSWY3DPEHPK3PXP</div>` : ""}`;
      }
    }
  }
  html += `<label>标签（逗号分隔）</label><input id="eTags" value="${esc((it.tags || []).join(", "))}" placeholder="工作, 生产环境">
    <label class="chk" style="margin-top:14px"><input type="checkbox" id="eFav" ${it.favorite ? "checked" : ""}> 收藏</label>
    <div class="row-actions"><button class="btn" data-close>取消</button><button class="btn primary" id="eSave">保存</button></div>`;
  $("#editSheet").innerHTML = html;
  S.editing = { it, existing, initial: Object.fromEntries([...$("#editSheet").querySelectorAll("[data-k], #eTitle, #eTags")].map(el => [el.id, el.value])) };
  if (isCustom) {
    const renderEntries = () => {
      const list = it.entries || [];
      $("#eEntries").innerHTML = list.map((e, i) => `<div class="entryrow">
        <input placeholder="键" value="${esc(e.key)}" data-ek="${i}">
        <input placeholder="值" type="${e.secret ? "password" : "text"}" value="${esc(e.value)}" data-ev="${i}">
        <label class="secret"><input type="checkbox" data-es="${i}" ${e.secret ? "checked" : ""}>密</label>
        <button class="ibtn warn" data-ex="${i}">✕</button></div>`).join("");
      $("#eEntries").querySelectorAll("[data-ek]").forEach(inp => inp.oninput = () => list[+inp.dataset.ek].key = inp.value);
      $("#eEntries").querySelectorAll("[data-ev]").forEach(inp => inp.oninput = () => list[+inp.dataset.ev].value = inp.value);
      $("#eEntries").querySelectorAll("[data-es]").forEach(c => c.onchange = () => { list[+c.dataset.es].secret = c.checked; renderEntries(); });
      $("#eEntries").querySelectorAll("[data-ex]").forEach(b => b.onclick = () => { list.splice(+b.dataset.ex, 1); renderEntries(); });
    };
    if (!it.entries) it.entries = [];
    renderEntries();
    $("#eAddEntry").onclick = () => { it.entries.push({ key: "", value: "", secret: false }); renderEntries(); };
  }
  $("#editSheet").querySelectorAll("[data-et]").forEach(b => b.onclick = () => {
    if (b.dataset.et === it.type) return;
    const title = $("#eTitle").value.trim();
    closeModal("mEdit");
    openEdit(null, b.dataset.et, { title });
  });
  $("#editSheet").querySelectorAll("[data-toggle-pw]").forEach(b => b.onclick = () => {
    const inp = $("#" + b.dataset.togglePw); inp.type = inp.type === "password" ? "text" : "password";
  });
  $("#editSheet").querySelectorAll("[data-gen-pw]").forEach(b => b.onclick = () => { S.genTarget = b.dataset.genPw; openGen(); });
  $("#eSave").onclick = () => saveEdit();
  $("#mEdit").classList.add("show");
}
async function saveEdit() {
  const editing = S.editing;
  if (!editing || !S.vault) return;
  const { it, existing, initial } = editing;
  const current = existing && S.vault.items.find(x => x.id === existing.id);
  if (existing && (!current || current.deleted || JSON.stringify(current) !== JSON.stringify(existing))) {
    toast("该条目已被同步更新。请保留当前输入，关闭后重新打开条目再编辑", 4200);
    return;
  }
  const title = $("#eTitle").value;
  if (!title.trim()) { toast("请填写名称"); return; }
  const tags = $("#eTags").value;
  const fields = { ...it.fields };
  for (const el of $("#editSheet").querySelectorAll("[data-k]")) {
    if (el.value !== initial[el.id]) fields[el.dataset.k] = el.value;
  }
  const result = editedItem(current || it, {
    title: title === initial.eTitle ? it.title : title.trim(), fields,
    tags: tags === initial.eTags ? it.tags : tags.split(/[,，]/).map(s => s.trim()).filter(Boolean),
    favorite: $("#eFav").checked,
    ...(it.type === "custom" ? { entries: it.entries } : {})
  });
  const sheet = $("#editSheet");
  sheet.inert = true;
  const ok = await saveItem(result);
  sheet.inert = false;
  if (S.editing !== editing) return;
  if (ok) { closeModal("mEdit"); toast(existing ? "已保存" : "已添加"); }
}

/* ---------- 生成器 ---------- */
function openGen() {
  $("#mGen").classList.add("show");
  genPw();
}
function genPassword(len, opt) {
  let U = "ABCDEFGHJKLMNPQRSTUVWXYZ", L = "abcdefghijkmnpqrstuvwxyz", D = "23456789";
  if (!opt.exclude) { U += "IO"; L += "lo"; D += "01"; }
  let pool = "";
  if (opt.u) pool += U; if (opt.l) pool += L; if (opt.d) pool += D; if (opt.s) pool += "!@#$%^&*()-_=+[]{};:,.?";
  if (!pool) pool = L + D;
  const bytes = rand(len * 2);
  let out = "";
  for (let i = 0; out.length < len && i < bytes.length; i++) out += pool[bytes[i] % pool.length];
  return out;
}
function genPw() {
  const opt = { u: $("#gU").checked, l: $("#gL").checked, d: $("#gD").checked, s: $("#gS").checked, exclude: $("#gE").checked };
  $("#genLenV").textContent = $("#genLen").value;
  $("#genPw").textContent = genPassword(+$("#genLen").value, opt);
}
function useGen() {
  if (S.genTarget) { const el = $("#" + S.genTarget); if (el) { el.value = $("#genPw").textContent; el.type = "text"; } }
  closeModal("mGen");
}

/* ---------- 设置（Tab 版） ---------- */
function renderSettingsTab() {
  const d = S.cfg.dav || {};
  $("#tabSettings").innerHTML = `
    <div class="sect">WebDAV 同步</div>
    <div class="sub" style="font-size:12.5px;color:var(--sub)">支持坚果云 / Alist / Nextcloud / InfiniCloud 等任何 WebDAV 服务。</div>
    <label>服务器地址（如 https://dav.jianguoyun.com/dav/）</label>
    <input id="sDavUrl" value="${esc(d.url || "")}" placeholder="https://…">
    <div class="grid2">
      <div><label>账号</label><input id="sDavUser" value="${esc(d.username || "")}" autocomplete="off"></div>
      <div><label>密码 / 应用密码</label><input id="sDavPass" type="password" value="" placeholder="${(d.passwordEnc || d.password) ? "已加密保存（留空不修改）" : "WebDAV 密码"}" autocomplete="off"></div>
    </div>
    <label>目录名</label><input id="sDavDir" value="${esc(d.dir || "passvault")}">
    <label for="sSyncPass">同步库密码</label>
    <input id="sSyncPass" type="password" placeholder="${d.syncPasswordEnc ? "已加密保存（留空不修改）" : "与 Android 的同步库密码相同"}" autocomplete="new-password">
    <div class="row-actions" style="margin-top:10px">
      <button class="btn" id="sDavSave">保存设置</button>
      <button class="btn" id="sDavTest">测试连接</button>
      <button class="btn" id="sSyncNow">⟳ 立即同步</button>
    </div>
    <label class="chk"><div class="switch"><input type="checkbox" id="sAutosync" ${S.cfg.autosync ? "checked" : ""}><span class="knob"></span></div> 自动同步（修改后自动推送到 WebDAV）</label>
    <div class="sect">安全</div>
    <label class="chk"><div class="switch"><input type="checkbox" id="sRemember" ${S.cfg.rememberSess ? "checked" : ""}><span class="knob"></span></div> 关闭浏览器前免输主密码（只存在内存里）</label>
    <label>自动锁定（无操作后）</label>
    <select id="sLockMin">
      ${[0, 1, 5, 10, 30].map(v => `<option value="${v}" ${S.cfg.lockMin === v ? "selected" : ""}>${v === 0 ? "不自动锁定" : v + " 分钟"}</option>`).join("")}
    </select>
    <label>外观</label>
    <select id="sTheme">
      <option value="light" ${S.cfg.theme === "light" ? "selected" : ""}>浅色</option>
      <option value="dark" ${S.cfg.theme === "dark" ? "selected" : ""}>深色</option>
    </select>
    <div class="sect">备份</div>
    <div class="row-actions" style="margin-top:6px">
      <button class="btn" id="sExport">⬇ 导出 .pvault</button>
      <button class="btn" id="sImport">⬆ 导入 / 恢复</button>
    </div>
    <div class="note">本地 .pvault 备份用主密码打开。WebDAV 使用独立加密的 passvault.kdbx。</div>
    <div class="sect">主密码</div>
    <div class="row-actions" style="margin-top:6px"><button class="btn" id="sChangePw">修改主密码</button></div>
    <div class="sect">危险区</div>
    <div class="row-actions" style="margin-top:6px"><button class="btn danger" id="sWipe">清空本机数据（不影响 WebDAV）</button></div>
    <div class="note">PassVault v${(typeof chrome !== "undefined" && chrome.runtime && chrome.runtime.getManifest) ? chrome.runtime.getManifest().version : "1.1"} · AES-256-GCM + PBKDF2(310000) · 主密码不离开本机<br>WebDAV 与 Android 共用 passvault.kdbx，由独立的同步库密码加密</div>`;
  $("#sDavSave").onclick = async () => { const epoch = S.epoch; if (await saveDav() && S.epoch === epoch) toast("设置已保存"); };
  $("#sDavTest").onclick = async () => { const epoch = S.epoch; if (await saveDav({ requireUrl: true }) && S.epoch === epoch) await davTest(); };
  $("#sSyncNow").onclick = async () => { const epoch = S.epoch; if (await saveDav({ requireUrl: true }) && S.epoch === epoch) await syncNow(); };
  const preference = (id, key, read, applied = () => {}) => {
    $("#" + id).onchange = e => {
      try { saveCfg({ ...S.cfg, [key]: read(e.target) }); applied(); }
      catch (error) { if (S.mpw) { toast(error.message); e.target[typeof S.cfg[key] === "boolean" ? "checked" : "value"] = S.cfg[key]; } }
    };
  };
  preference("sAutosync", "autosync", el => el.checked, () => { refreshSyncUI(); scheduleSync(); });
  preference("sRemember", "rememberSess", el => el.checked, publishSession);
  preference("sLockMin", "lockMin", el => +el.value);
  preference("sTheme", "theme", el => el.value);
  $("#sExport").onclick = exportVault;
  $("#sImport").onclick = () => $("#fileImport").click();
  $("#sChangePw").onclick = openChangePw;
  $("#sWipe").onclick = () => showConfirm("清空本机数据", "将删除本浏览器中的保险库缓存与设置（WebDAV 上的文件不受影响）。确定吗？", async () => {
    lockNow();
    localStorage.removeItem(LS_CACHE);
    localStorage.removeItem(LS_CFG);
    showLockHint();
    await sessionQueue;
    location.reload();
  });
}
async function saveDav({ requireUrl = false } = {}) {
  if (!prepareChange()) return false;
  clearTimeout(syncTimer);
  return runOp("config", async op => {
    const nodes = ["sDavUrl", "sDavUser", "sDavDir", "sDavPass", "sSyncPass"].map(id => $("#" + id));
    const values = nodes.map(el => el.value);
    const [url, username, dir, davPass, syncPass] = values;
    const dav = { ...S.cfg.dav, url: url.trim(), username: username.trim(), dir: dir.trim() || "passvault" };
    if (requireUrl || dav.url) davUrl(dav);
    const [davEnc, syncEnc] = await Promise.all([
      davPass ? encryptSecret(S.mpw, davPass) : dav.passwordEnc,
      syncPass ? encryptSecret(S.mpw, syncPass) : dav.syncPasswordEnc
    ]);
    checkOp(op);
    if (nodes.some((el, i) => !el.isConnected || el.value !== values[i])) throw new Error("设置表单已变化，请重新保存");
    if (davEnc) dav.passwordEnc = davEnc;
    if (syncEnc) dav.syncPasswordEnc = syncEnc;
    saveCfg({ ...S.cfg, dav });
    if (davPass) S.davPass = davPass;
    if (syncPass) S.syncPass = syncPass;
    S.lastSyncOk = null; S.syncError = null;
    renderSettingsTab();
    return true;
  });
}
function refreshSyncUI() {
  if (S.op?.kind === "sync") return;
  if (!davConfigured()) setSyncState("本地模式（未配置 WebDAV）", false);
  else if (!S.syncPass) setSyncState("本地模式（请在设置中保存同步库密码）", false);
  else if (S.syncError) setSyncState("同步失败：" + S.syncError, false);
  else if (S.lastSyncOk) setSyncState(`已同步 · ${fmtTime(S.lastSyncOk)}`, false);
  else setSyncState(S.cfg.autosync ? "WebDAV 已配置 · 自动同步开启" : "WebDAV 已配置 · 手动同步", false);
}

function exportVault() {
  const bytes = cacheGet();
  if (!bytes) { toast("没有可导出的数据"); return; }
  const d = new Date(), p = n => String(n).padStart(2, "0");
  const a = document.createElement("a");
  a.href = URL.createObjectURL(new Blob([bytes], { type: "application/octet-stream" }));
  a.download = `passvault-${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}.pvault`;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 5000);
  toast("已导出（记得妥善保管）");
}
$("#fileImport").onchange = async e => {
  const f = e.target.files[0]; e.target.value = "";
  if (!f || !prepareChange()) return;
  await runOp("import", async op => {
    const bytes = new Uint8Array(await f.arrayBuffer());
    checkOp(op);
    const decode = async pw => validateVault(JSON.parse(await decryptVault(pw, bytes)));
    let remote;
    try { remote = await decode(S.mpw); }
    catch (e) {
      checkOp(op);
      if (e.message !== "BAD_PASSWORD") throw new Error("导入失败：不是有效的 .pvault 备份");
      const pw = await askPw("请输入该 .pvault 备份的主密码");
      checkOp(op);
      if (!pw) return;
      try { remote = await decode(pw); }
      catch { throw new Error("无法解密或验证备份文件"); }
    }
    checkOp(op);
    const { vault } = mergeVaults(S.vault, remote);
    const encrypted = await encryptVault(S.mpw, JSON.stringify(vault));
    checkOp(op);
    commitVault(vault, encrypted);
    scheduleSync();
    toast(`导入完成，合并后共 ${vault.items.filter(i => !i.deleted).length} 条`);
  });
};
function askPw(hint) {
  return new Promise(resolve => {
    S.askPwResolve = resolve;
    $("#askPwHint").textContent = hint;
    $("#askPwInput").value = ""; $("#askPwMsg").textContent = "";
    $("#mAskPw").classList.add("show");
    $("#askPwInput").focus();
  });
}
function settlePw(value) {
  const resolve = S.askPwResolve;
  S.askPwResolve = null;
  $("#mAskPw").classList.remove("show");
  $("#askPwInput").value = "";
  resolve?.(value);
}
$("#askPwOk").onclick = () => settlePw($("#askPwInput").value);
$("#askPwInput").onkeydown = e => { if (e.key === "Enter") settlePw(e.target.value); };
function openChangePw() {
  showConfirm("修改主密码", "将用新主密码重新加密本机数据和已保存的凭据。WebDAV 同步仍使用当前同步库密码。继续吗？", () => {
    if (!prepareChange()) return;
    clearTimeout(syncTimer);
    runOp("password", async op => {
      const old = await askPw("输入当前主密码");
      checkOp(op);
      if (old === null) return;
      if (old !== S.mpw) throw new Error("当前主密码不正确");
      const nw = await askPw("输入新主密码");
      checkOp(op);
      if (nw === null) return;
      if (nw.length < 6) throw new Error("新主密码至少 6 位");
      const confirmPw = await askPw("再次输入新主密码");
      checkOp(op);
      if (confirmPw === null) return;
      if (nw !== confirmPw) throw new Error("两次输入不一致");
      const dav = S.cfg.dav && { ...S.cfg.dav };
      if ((dav?.passwordEnc && S.davPass === null) || (dav?.syncPasswordEnc && S.syncPass === null)) throw new Error("有已保存的密码无法解密，请在设置中重新输入后再修改主密码");
      const [bytes, davEnc, syncEnc] = await Promise.all([
        encryptVault(nw, JSON.stringify(S.vault)),
        S.davPass === null ? null : encryptSecret(nw, S.davPass),
        S.syncPass === null ? null : encryptSecret(nw, S.syncPass)
      ]);
      checkOp(op);
      if (davEnc) dav.passwordEnc = davEnc;
      if (syncEnc) dav.syncPasswordEnc = syncEnc;
      // Chromium localStorage 单次写入原子；双 key 更新失败时回滚旧配置。
      const oldCfg = S.cfg;
      if (dav) saveCfg({ ...oldCfg, dav });
      try { cachePut(bytes); } catch (e) { if (dav) saveCfg(oldCfg); throw e; }
      S.mpw = nw;
      S.epoch++;
      publishSession();
      toast("主密码已修改");
    });
  });
}

/* ---------- 确认框 ---------- */
function showConfirm(title, text, onOk) {
  if (confirm(title + "\n\n" + text)) onOk();
}

/* ---------- 通用事件 ---------- */
function closeModal(id) {
  if (id === "mAskPw") { settlePw(null); return; }
  $("#" + id).classList.remove("show");
  if (id === "mEdit") { S.editing = null; $("#editSheet").replaceChildren(); }
  if (id === "mDetail") $("#detailSheet").replaceChildren();
}
document.addEventListener("click", e => {
  const m = e.target.closest(".modal");
  if (m && (e.target === m || e.target.closest("[data-close]"))) closeModal(m.id);
});
document.querySelectorAll(".navitem").forEach(b => b.onclick = () => { S.tab = b.dataset.tab; renderTab(); });
$("#search").addEventListener("input", e => { S.search = e.target.value; if (S.tab === "passwords") renderPasswords(); if (S.tab === "notes") renderNotes(); });
document.getElementById("app").addEventListener("click", e => {
  const row = e.target.closest(".item");
  if (!row || !S.vault) return;
  const id = row.dataset.id;
  const act = e.target.closest("[data-act]");
  const it = S.vault.items.find(x => x.id === id);
  if (!it) return;
  if (act) {
    e.stopPropagation();
    if (act.dataset.act === "copyPw") copyText(it.fields.password || "");
    if (act.dataset.act === "copyUser") copyText(it.fields.username || "");
    if (act.dataset.act === "fav") saveItem(editedItem(it, { favorite: !it.favorite }));
    return;
  }
  openDetail(id);
});
$("#btnAdd").onclick = () => {
  if (S.tab === "notes") { openEdit(null, S.notesFilter !== "all" ? S.notesFilter : "note"); return; }
  openTypePicker();
};
$("#btnSync").onclick = () => syncNow().catch(() => {});
$("#btnLock").onclick = () => lockNow();
$("#genLen").oninput = genPw;
["gU", "gL", "gD", "gS", "gE"].forEach(id => $("#" + id).onchange = genPw);
$("#genRegen").onclick = genPw;
$("#genUse").onclick = useGen;

/* ---------- 锁定 & 自动锁定 ---------- */
const popupChannel = typeof BroadcastChannel === "function" ? new BroadcastChannel("passvault-popup") : null;
if (popupChannel) popupChannel.onmessage = e => { if (e.data === "locked") lockNow({ clearSession: false }); };
function invalidatePopup() {
  lockNow({ clearSession: false });
  openCache = localStorage.getItem(LS_CACHE);
  openCfg = localStorage.getItem(LS_CFG);
  loadCfg(); applyTheme();
  $("#lockMsg").textContent = "本机数据已在另一窗口更新，请重新解锁";
}
window.addEventListener("storage", e => { if ((e.key === LS_CACHE || e.key === LS_CFG || e.key === null) && sharedStateChanged()) invalidatePopup(); });
function lockNow({ clearSession = true } = {}) {
  cancelOp(); clearTimeout(syncTimer);
  S.epoch++;
  S.mpw = null; S.vault = null; S.davPass = null; S.syncPass = null;
  S.lastSyncOk = null; S.syncError = null; S.genTarget = null;
  if (clearSession) { publishSession(); popupChannel?.postMessage("locked"); }
  else sessionVersion++;
  $("#app").style.display = "none"; $("#lock").style.display = "flex";
  document.querySelectorAll(".modal.show").forEach(m => closeModal(m.id));
  for (const id of ["tabPasswords", "tabNotes", "tabGen", "tabSettings", "editSheet", "detailSheet", "sitePanel", "pendingPanel", "genPw", "toasts"]) $("#" + id).replaceChildren();
  $("#modeCreate").classList.add("hidden");
  $("#modeUnlock").classList.remove("hidden");
  for (const id of ["mpw", "mpwNew", "mpwNew2", "search"]) $("#" + id).value = "";
  S.search = "";
  $("#lockMsg").textContent = ""; $("#createMsg").textContent = "";
  $("#btnCreate").disabled = false;
  showLockHint();
}

let lastActivity = now();
function resetActivity() { lastActivity = now(); }
["pointerdown", "keydown", "wheel"].forEach(ev => document.addEventListener(ev, resetActivity, { passive: true }));
setInterval(() => {
  if (!S.mpw || !S.cfg.lockMin) return;
  if (now() - lastActivity > S.cfg.lockMin * 60000) { lockNow(); toast("已自动锁定"); }
}, 15000);

/* ---------- 解锁按钮 ---------- */
$("#btnUnlock").onclick = async () => {
  const pw = $("#mpw").value;
  if (!pw || S.op || S.mpw) return;
  const epoch = S.epoch;
  $("#btnUnlock").disabled = true; $("#lockMsg").textContent = "";
  try {
    await runOp("unlock", async op => {
      const ok = await unlockFlow(pw, op);
      checkOp(op);
      if (!ok) $("#lockMsg").textContent = "主密码错误";
    }, e => { $("#lockMsg").textContent = "出错：" + e.message; });
  } finally { if (S.epoch === epoch) showLockHint(); }
};
$("#mpw").addEventListener("keydown", e => { if (e.key === "Enter") $("#btnUnlock").click(); });
$("#createLink").onclick = e => { e.preventDefault(); if (!S.op) { $("#modeUnlock").classList.add("hidden"); $("#modeCreate").classList.remove("hidden"); } };
$("#backToUnlock").onclick = e => { e.preventDefault(); if (!S.op) { $("#modeCreate").classList.add("hidden"); $("#modeUnlock").classList.remove("hidden"); } };
$("#btnCreate").onclick = async () => {
  if (S.op || S.mpw) return;
  const a = $("#mpwNew").value, b = $("#mpwNew2").value;
  const msg = $("#createMsg");
  if (a.length < 6) { msg.textContent = "主密码至少 6 位"; return; }
  if (a !== b) { msg.textContent = "两次输入不一致"; return; }
  const epoch = S.epoch;
  msg.textContent = "";
  $("#btnCreate").disabled = true;
  try { await runOp("unlock", op => createVaultFlow(a, op), e => { msg.textContent = "出错：" + e.message; }); }
  finally { if (S.epoch === epoch) $("#btnCreate").disabled = false; }
};
["mpwNew", "mpwNew2"].forEach(id => $("#" + id).addEventListener("keydown", e => { if (e.key === "Enter") $("#btnCreate").click(); }));
document.addEventListener("keydown", e => { if (e.key === "Escape") {
  if (S.askPwResolve) settlePw(null);
  else document.querySelectorAll(".modal.show").forEach(m => closeModal(m.id));
} });

/* ---------- 启动 ---------- */
openCache = localStorage.getItem(LS_CACHE);
openCfg = localStorage.getItem(LS_CFG);
loadCfg();
applyTheme();
sessionStorage.removeItem(SESSION_PW); // 清理旧版弹窗的重复会话记录
showLockHint();
if (S.cfg.rememberSess && localStorage.getItem(LS_CACHE) && globalThis.chrome?.storage?.session) {
  runOp("unlock", async op => {
    const got = await chrome.storage.session.get(SESSION_PW);
    checkOp(op);
    if (got[SESSION_PW] && !(await unlockFlow(got[SESSION_PW], op))) { checkOp(op); publishSession(); }
  }, () => publishSession());
}
