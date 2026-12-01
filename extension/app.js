"use strict";
/* ============================================================
 * PassVault Web 端 — 与 Android 端共用 docs/vault-format.md 规范
 * ============================================================ */

const DEFAULT_ITERS = 310000;
const LS_CFG = "pv_cfg", LS_CACHE = "pv_cache", SS_MPW = "pv_mpw";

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
  try { await navigator.clipboard.writeText(t); }
  catch { const ta = document.createElement("textarea"); ta.value = t; document.body.appendChild(ta); ta.select(); document.execCommand("copy"); ta.remove(); }
  toast("已复制");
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
const S = { mpw: null, vault: null, cfg: null, tab: "passwords", notesFilter: "all", search: "", syncing: false, lastSyncOk: null, editing: null, genTarget: null, askPwResolve: null, davPass: null };

function loadCfg() {
  try { S.cfg = JSON.parse(localStorage.getItem(LS_CFG)) || {}; } catch { S.cfg = {}; }
  S.cfg.autosync = S.cfg.autosync !== false;
  S.cfg.lockMin = S.cfg.lockMin ?? 5;
  // 扩展里默认不把主密码写进 sessionStorage（Web 端原为默认记住）
  // 扩展里默认「关闭浏览器前免输主密码」，实际存放在 chrome.storage.session（内存）
  S.cfg.rememberSess = S.cfg.rememberSess !== false;
  if (S.cfg.theme === undefined) S.cfg.theme = matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light";
}
function saveCfg() { localStorage.setItem(LS_CFG, JSON.stringify(S.cfg)); applyTheme(); }
function applyTheme() { document.documentElement.dataset.theme = S.cfg.theme; }
function davConfigured() { return !!(S.cfg.dav && S.cfg.dav.url); }

/* ---------- 本地缓存（存的是加密后的 vault.bin 字节） ---------- */
function cacheGet() { const b = localStorage.getItem(LS_CACHE); return b ? b64ToBytes(b) : null; }
function cachePut(bytes) { localStorage.setItem(LS_CACHE, bytesToB64(bytes)); }
function cacheClear() { localStorage.removeItem(LS_CACHE); }

async function saveLocalVault(vault) {
  S.vault = vault;
  const json = JSON.stringify(vault);
  const bytes = await encryptVault(S.mpw, json);
  cachePut(bytes);
  scheduleSync();
}

/* ---------- 数据模型 ---------- */
function newVault() { return { app: "passvault", format: 1, rev: 1, updatedAt: now(), items: [] }; }
function newItem(type) {
  return { id: genId(), type, title: "", favorite: false, tags: [], deleted: false, createdAt: now(), updatedAt: now(), fields: {}, entries: [] };
}
function mergeVaults(local, remote) {
  const map = new Map();
  for (const it of local.items || []) map.set(it.id, it);
  let localAhead = false;
  for (const it of remote.items || []) {
    const cur = map.get(it.id);
    if (!cur) { map.set(it.id, it); continue; }
    if ((it.updatedAt || 0) > (cur.updatedAt || 0)) { map.set(it.id, it); }
    else if ((it.updatedAt || 0) < (cur.updatedAt || 0)) { localAhead = true; }
  }
  for (const it of local.items || []) if (!(remote.items || []).some(r => r.id === it.id)) localAhead = true;
  const items = [...map.values()].sort((a, b) => (b.updatedAt || 0) - (a.updatedAt || 0));
  const vault = { app: "passvault", format: 1, rev: Math.max(local.rev || 0, remote.rev || 0) + 1, updatedAt: now(), items };
  return { vault, localAhead };
}

/* ---------- WebDAV ---------- */
function davUrl() {
  const base = (S.cfg.dav.url || "").replace(/\/+$/, "");
  const dir = (S.cfg.dav.dir || "passvault").replace(/^\/+|\/+$/g, "");
  return { dir, file: `${base}/${dir}/vault.bin`, mkcol: `${base}/${dir}` };
}
/* ---------- WebDAV 密码：用主密码加密存储，只在解锁后解密到内存 ---------- */
async function encryptSecret(text) {
  return bytesToB64(await encryptVault(S.mpw, text));
}
async function decryptSecret(b64) {
  return await decryptVault(S.mpw, b64ToBytes(b64));
}
async function loadDavPass() {
  S.davPass = null;
  const d = S.cfg.dav || {};
  // 老版本明文迁移：拿到主密码后立刻加密，删除明文
  if (typeof d.password === "string" && d.password) {
    try {
      d.passwordEnc = await encryptSecret(d.password);
      S.davPass = d.password;
      delete d.password;
      saveCfg();
    } catch { /* 迁移失败就先用内存值跑，下次再试 */ S.davPass = d.password; }
    return;
  }
  if (d.passwordEnc) {
    try { S.davPass = await decryptSecret(d.passwordEnc); } catch { S.davPass = null; }
  }
}
function davHeaders(extra = {}) {
  const h = { ...extra };
  const user = S.cfg.dav?.username || "";
  const pass = S.davPass || "";
  if (user || pass) h.Authorization = "Basic " + btoa(unescape(encodeURIComponent(user + ":" + pass)));
  return h;
}
async function davRaw(url, method, extra, body) {
  const res = await fetch(url, { method, headers: davHeaders(extra), body });
  return res;
}
async function davTest() {
  const { mkcol } = davUrl();
  const res = await davRaw(mkcol, "PROPFIND", { Depth: "0" });
  if (res.status === 207 || res.ok) return true;
  if (res.status === 404) { // 目录还不存在：能收到 404 说明服务可达，尝试建目录
    const r2 = await davRaw(mkcol, "MKCOL");
    if (r2.ok || r2.status === 201 || r2.status === 405) return true;
    throw new Error("目录不存在且创建失败（HTTP " + r2.status + "），请手动在网盘里建目录");
  }
  throw new Error(`HTTP ${res.status}${res.status === 401 ? "（账号或密码错误）" : res.status === 403 || res.status === 405 ? "（请检查 URL 是否指向 WebDAV 服务）" : ""}`);
}
async function davGet() {
  const { file } = davUrl();
  const res = await davRaw(file, "GET", { Accept: "application/octet-stream" });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`下载失败 HTTP ${res.status}`);
  return new Uint8Array(await res.arrayBuffer());
}
async function davMkcol() {
  const { mkcol } = davUrl();
  await davRaw(mkcol, "MKCOL").catch(() => {});
}
async function davPut(bytes) {
  const { file } = davUrl();
  const res = await davRaw(file, "PUT", { "Content-Type": "application/octet-stream" }, bytes);
  if (!res.ok) throw new Error(`上传失败 HTTP ${res.status}`);
}

/* ---------- 同步 ---------- */
function setSyncState(txt, spinning) {
  $("#syncstate").textContent = txt;
  $("#syncIco").className = spinning ? "spin" : "";
}
let syncTimer = null;
function scheduleSync() {
  if (!davConfigured() || !S.cfg.autosync || !S.mpw) { setSyncState(davConfigured() ? "本地模式（自动同步已关）" : "本地模式（未配置 WebDAV）", false); return; }
  clearTimeout(syncTimer);
  syncTimer = setTimeout(() => syncNow({ silent: true }).catch(e => { setSyncState("同步失败：" + e.message, false); }), 1500);
}
async function syncNow({ silent = false, force = false } = {}) {
  if (!davConfigured()) { if (!silent) toast("请先在设置里配置 WebDAV"); return; }
  if (S.syncing) return;
  const mpw = S.mpw; // 立即捕获，避免锁定置空后读到 null
  if (!mpw) return;
  S.syncing = true;
  try {
    setSyncState("正在同步…", true);
    const remoteBytes = await davGet();
    let remote = null;
    if (remoteBytes) {
      try { remote = JSON.parse(await decryptVault(mpw, remoteBytes)); }
      catch (e) {
        if (!(force && e.message === "BAD_PASSWORD")) throw e;
        remote = null; // 修改主密码后远端仍是旧密码：以本机为准覆盖
      }
    }
    else await davMkcol();
    const local = S.vault || newVault();
    let merged = local, localAhead = false;
    if (remote) { const r = mergeVaults(local, remote); merged = r.vault; localAhead = r.localAhead; }
    S.vault = merged;
    const mergedJson = JSON.stringify(merged);
    if (!remote || mergedJson !== JSON.stringify(remote)) {
      const bytes = await encryptVault(mpw, mergedJson);
      await davPut(bytes);
    }
    cachePut(await encryptVault(mpw, mergedJson));
    S.lastSyncOk = now();
    setSyncState(`已同步 · ${fmtTime(S.lastSyncOk)}`, false);
    if (!silent) toast("同步完成");
    renderTab();
  } catch (e) {
    const friendly = e.message === "BAD_PASSWORD" ? "WebDAV 上的文件主密码与本机不一致" : e.message;
    setSyncState("同步失败：" + friendly, false);
    if (!silent) toast("同步失败：" + friendly);
    throw e;
  } finally { S.syncing = false; }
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
function typeMeta(t) { return TYPES[t] || TYPES.custom; }
function itemSummary(it) {
  const f = it.fields || {};
  if (it.type === "password") return f.username || f.url || "";
  if (it.type === "panel") return f.url || f.username || "";
  if (it.type === "vps") return [f.host, f.provider, f.expiresAt ? "到期 " + f.expiresAt : ""].filter(Boolean).join(" · ");
  if (it.type === "domain") return [f.domain, f.registrar, f.expiresAt ? "到期 " + f.expiresAt : ""].filter(Boolean).join(" · ");
  if (it.type === "cert") return [f.domain, f.issuer, f.expiresAt ? "到期 " + f.expiresAt : ""].filter(Boolean).join(" · ");
  if (it.type === "note") return (f.content || "").slice(0, 60);
  if (it.type === "custom") return (it.entries || []).map(e => e.key).join(" / ");
  return Object.values(f || {}).join(" · ").slice(0, 60);
}

/* ---------- 解锁 / 创建 ---------- */
function showLockHint() {
  const hasCache = !!cacheGet();
  $("#lockHint").textContent = hasCache ? "输入主密码解锁本机保险库" : davConfigured() ? "输入主密码，从 WebDAV 拉取保险库" : "输入主密码开始使用";
  $("#createLinkWrap").classList.toggle("hidden", hasCache || davConfigured());
}
async function unlockFlow(password) {
  const bytes = cacheGet();
  if (bytes) {
    try {
      const json = await decryptVault(password, bytes);
      S.mpw = password;
      await loadDavPass();
      enterApp(password, JSON.parse(json));
      return true;
    } catch (e) {
      S.mpw = null; S.davPass = null;
      if (e.message === "BAD_PASSWORD") return false;
      throw e;
    }
  }
  if (davConfigured()) {
    S.mpw = password;
    await loadDavPass();
    try {
      const remoteBytes = await davGet();
      if (!remoteBytes) throw new Error("WebDAV 上还没有保险库文件，请先「创建新保险库」");
      const json = await decryptVault(password, remoteBytes);
      const vault = JSON.parse(json);
      cachePut(await encryptVault(password, json));
      enterApp(password, vault);
      return true;
    } catch (e) {
      S.mpw = null; S.davPass = null;
      throw e;
    }
  }
  throw new Error("EMPTY");
}
async function createVaultFlow(password) {
  const vault = newVault();
  S.mpw = password; S.vault = vault;
  await loadDavPass();
  cachePut(await encryptVault(password, JSON.stringify(vault)));
  if (davConfigured()) { try { await davMkcol(); await davPut(await encryptVault(password, JSON.stringify(vault))); toast("已上传到 WebDAV"); } catch (e) { toast("WebDAV 上传失败：" + e.message); } }
  enterApp(password, vault);
}
function enterApp(password, vault) {
  S.mpw = password; S.vault = vault;
  if ($("#rememberSess").checked || S.cfg.rememberSess) sessionStorage.setItem(SS_MPW, password);
  $("#lock").style.display = "none"; $("#app").style.display = "block";
  resetActivity();
  renderTab(); refreshSyncUI();
  scheduleSync();
}

/* ---------- 渲染：Tab ---------- */
function renderTab() {
  document.querySelectorAll(".navitem").forEach(b => b.classList.toggle("on", b.dataset.tab === S.tab));
  $("#tabPasswords").classList.toggle("hidden", S.tab !== "passwords");
  $("#tabNotes").classList.toggle("hidden", S.tab !== "notes");
  $("#tabGen").classList.toggle("hidden", S.tab !== "gen");
  $("#tabSettings").classList.toggle("hidden", S.tab !== "settings");
  $("#search").classList.toggle("hidden", S.tab === "gen" || S.tab === "settings");
  if (S.tab === "passwords") renderPasswords();
  if (S.tab === "notes") renderNotes();
  if (S.tab === "gen") renderGenTab();
  if (S.tab === "settings") renderSettingsTab();
  refreshSyncUI();
}

function visibleItems(types) {
  const q = S.search.trim().toLowerCase();
  return (S.vault.items || [])
    .filter(it => !it.deleted)
    .filter(it => types.includes(it.type))
    .filter(it => !q || [it.title, itemSummary(it), ...(it.tags || []), ...Object.values(it.fields || {})].join(" ").toLowerCase().includes(q))
    .sort((a, b) => (b.favorite - a.favorite) || ((b.updatedAt || 0) - (a.updatedAt || 0)));
}

function itemCard(it, opts = {}) {
  const m = typeMeta(it.type);
  const s = itemSummary(it);
  const hasPw = it.fields && it.fields.password;
  const hasUser = it.fields && it.fields.username;
  const totp = (it.fields && it.fields.totpSecret) ? `<div class="totpc" data-totp="${it.id}" style="margin-top:4px">⏱ <span data-code>······</span> <span class="cd" data-cd></span></div>` : "";
  return `<div class="item" data-id="${it.id}">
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
  const items = visibleItems(["password"]);
  $("#tabPasswords").innerHTML = items.length
    ? items.map(it => itemCard(it)).join("")
    : `<div class="empty"><div class="big">🔑</div>还没有密码条目，点右上角 ＋ 新增</div>`;
}

function renderNotes() {
  const cats = ["all", ...NOTES_TYPES];
  const counts = {};
  for (const c of cats) counts[c] = (S.vault.items || []).filter(it => !it.deleted && (c === "all" || it.type === c)).length;
  const chips = cats.map(c => `<button class="chip ${S.notesFilter === c ? "on" : ""}" data-cat="${c}">${TYPE_LABEL[c]}${counts[c] ? ` <b>${counts[c]}</b>` : ""}</button>`).join("");
  const types = S.notesFilter === "all" ? NOTES_TYPES : [S.notesFilter];
  const items = visibleItems(types);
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
  const live = document.querySelectorAll("[data-totp]");
  if (!live.length) return;
  for (const box of live) {
    const it = S.vault.items.find(x => x.id === box.dataset.totp);
    if (!it || !it.fields || !it.fields.totpSecret) continue;
    const code = await totpCode(it.fields.totpSecret);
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
  if (!it) return;
  const m = typeMeta(it.type);
  const rows = [];
  if (it.type === "custom") {
    for (const e of it.entries || []) rows.push({ k: e.key, v: e.value, secret: e.secret, mono: e.secret });
  } else {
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
        ${r.url ? `<button class="ibtn" onclick="openUrl('${esc(r.v)}')">↗</button>` : ""}
        ${r.secret ? `<button class="ibtn" data-reveal="dfv${i}">👁</button>` : ""}
        <button class="ibtn" data-copyi="${i}">📋</button>
      </div>`).join("")}
    </div>
    <div class="row-actions">
      <button class="btn" id="dFav">${it.favorite ? "★ 取消收藏" : "☆ 收藏"}</button>
      <button class="btn" id="dEdit">✏️ 编辑</button>
      <button class="btn danger" id="dDel">🗑 删除</button>
    </div>`;
  window._detailRows = rows;
  $("#detailSheet").querySelectorAll("[data-copyi]").forEach(b => b.onclick = () => copyText(rows[+b.dataset.copyi].v));
  $("#detailSheet").querySelectorAll("[data-reveal]").forEach(b => b.onclick = () => $("#" + b.dataset.reveal).classList.toggle("blur"));
  if (it.fields && it.fields.totpSecret) {
    $("#totpCopyKey").onclick = () => copyText(it.fields.totpSecret);
    $("#totpCopyCode").onclick = async () => { const c = await totpCode(it.fields.totpSecret); if (c) copyText(c); };
  }
  $("#dFav").onclick = () => { it.favorite = !it.favorite; it.updatedAt = now(); S.vault.rev++; touch(); closeModal("mDetail"); };
  $("#dEdit").onclick = () => { closeModal("mDetail"); openEdit(it); };
  $("#dDel").onclick = () => {
    showConfirm("删除条目", `确定删除「${it.title}」吗？删除会同步到其他设备。`, () => {
      it.deleted = true; it.updatedAt = now(); S.vault.rev++;
      touch(); closeModal("mDetail"); toast("已删除");
    });
  };
  $("#mDetail").classList.add("show");
}
window.openUrl = u => { if (!/^https?:\/\//i.test(u)) u = "https://" + u; window.open(u, "_blank"); };

/* ---------- 新增 / 编辑 ---------- */
function openTypePicker() {
  $("#typeGrid").innerHTML = Object.entries(TYPES).map(([k, v]) =>
    `<button class="etype" data-t="${k}"><span class="te">${v.emoji}</span>${v.label}</button>`).join("");
  $("#typeGrid").querySelectorAll(".etype").forEach(b => b.onclick = () => { closeModal("mType"); openEdit(null, b.dataset.t); });
  $("#mType").classList.add("show");
}
function openEdit(existing, type, opts = {}) {
  const it = existing || newItem(type || "password");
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
    for (const [k, lbl, kind] of m.fields) {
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
  S.editing = { it, existed: !!existing };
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
function saveEdit() {
  const { it, existed } = S.editing;
  const title = $("#eTitle").value.trim();
  if (!title) { toast("请填写名称"); return; }
  it.title = title;
  if (it.type === "custom") { /* entries 已实时写入 it.entries */ }
  else {
    const m = typeMeta(it.type);
    for (const [k] of m.fields) { const el = $(`#ef_${k}`); if (el) it.fields[k] = el.value.trim(); }
    if (it.type === "note") it.fields.content = $("#ef_content").value;
  }
  it.tags = $("#eTags").value.split(/[,，]/).map(s => s.trim()).filter(Boolean);
  it.favorite = $("#eFav").checked;
  it.updatedAt = now();
  if (!existed) S.vault.items.unshift(it);
  S.vault.rev++; S.vault.updatedAt = now();
  touch();
  closeModal("mEdit");
  toast(existed ? "已保存" : "已添加");
}
function touch() { saveLocalVault(S.vault).then(() => { renderTab(); }); }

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
    <div class="row-actions" style="margin-top:10px">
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
    <div class="note">导出文件即 WebDAV 上的加密文件，需主密码才能打开。</div>
    <div class="sect">主密码</div>
    <div class="row-actions" style="margin-top:6px"><button class="btn" id="sChangePw">修改主密码</button></div>
    <div class="sect">危险区</div>
    <div class="row-actions" style="margin-top:6px"><button class="btn danger" id="sWipe">清空本机数据（不影响 WebDAV）</button></div>
    <div class="note">PassVault v${(typeof chrome !== "undefined" && chrome.runtime && chrome.runtime.getManifest) ? chrome.runtime.getManifest().version : "1.1"} · AES-256-GCM + PBKDF2(310000) · 主密码不离开本机<br>支持 TOTP 两步验证码 · 与 Android 端共用同一加密格式与 WebDAV 文件</div>`;
  $("#sDavTest").onclick = async () => { await saveDav(); try { await davTest(); toast("连接成功 ✓"); } catch (e) { toast("连接失败：" + e.message + "（若为浏览器 CORS 拦截，请把本页部署到与 WebDAV 同域，或给 WebDAV 加 CORS 响应头）", 4200); } };
  $("#sSyncNow").onclick = async () => { await saveDav(); syncNow().catch(() => {}); };
  $("#sAutosync").onchange = e => { S.cfg.autosync = e.target.checked; saveCfg(); refreshSyncUI(); if (S.cfg.autosync) scheduleSync(); };
  $("#sRemember").onchange = e => { S.cfg.rememberSess = e.target.checked; saveCfg(); };
  $("#sLockMin").onchange = e => { S.cfg.lockMin = +e.target.value; saveCfg(); };
  $("#sTheme").onchange = e => { S.cfg.theme = e.target.value; saveCfg(); };
  $("#sExport").onclick = exportVault;
  $("#sImport").onclick = async () => { await saveDav(); $("#fileImport").click(); };
  $("#sChangePw").onclick = openChangePw;
  $("#sWipe").onclick = () => showConfirm("清空本机数据", "将删除本浏览器中的保险库缓存与设置（WebDAV 上的文件不受影响）。确定吗？", () => {
    cacheClear(); sessionStorage.removeItem(SS_MPW);
    showConfirm("再次确认", "真的要清空吗？此操作不可恢复。", () => location.reload());
  });
}
async function saveDav() {
  const prev = S.cfg.dav || {};
  const typed = $("#sDavPass")?.value || "";
  const dav = {
    url: $("#sDavUrl").value.trim(),
    username: $("#sDavUser").value.trim(),
    dir: $("#sDavDir").value.trim() || "passvault"
  };
  if (typed) {
    dav.passwordEnc = await encryptSecret(typed);
    S.davPass = typed;
  } else if (prev.passwordEnc) {
    dav.passwordEnc = prev.passwordEnc;
  }
  S.cfg.dav = dav;
  saveCfg(); refreshSyncUI();
}
function refreshSyncUI() {
  if (S.syncing) return;
  if (!davConfigured()) setSyncState("本地模式（未配置 WebDAV）", false);
  else if (!S.cfg.autosync) setSyncState("WebDAV 已配置 · 手动同步", false);
  else setSyncState(S.lastSyncOk ? `已同步 · ${fmtTime(S.lastSyncOk)}` : "WebDAV 已配置 · 自动同步开启", false);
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
  if (!f) return;
  const bytes = new Uint8Array(await f.arrayBuffer());
  importBytes(bytes);
};
async function importBytes(bytes) {
  const tryPw = async pw => {
    const json = await decryptVault(pw, bytes);
    return JSON.parse(json);
  };
  let remote;
  try { remote = await tryPw(sessionStorage.getItem(SS_MPW) || prompt("该备份文件的主密码：")); }
  catch (e1) {
    if (e1.message !== "BAD_PASSWORD") { toast("导入失败：" + e1.message); return; }
    const pw = await askPw("导入备份需要该文件的主密码");
    if (!pw) return;
    try { remote = await tryPw(pw); } catch { toast("主密码错误"); return; }
  }
  const r = mergeVaults(S.vault, remote);
  await saveLocalVault(r.vault);
  renderTab();
  toast(`导入完成，合并后共 ${(r.vault.items || []).filter(i => !i.deleted).length} 条`);
}
function askPw(hint) {
  return new Promise(resolve => {
    S.askPwResolve = resolve;
    $("#askPwHint").textContent = hint;
    $("#askPwInput").value = ""; $("#askPwMsg").textContent = "";
    $("#mAskPw").classList.add("show");
    setTimeout(() => $("#askPwInput").focus(), 80);
  });
}
$("#askPwOk").onclick = () => { const v = $("#askPwInput").value; $("#mAskPw").classList.remove("show"); S.askPwResolve && S.askPwResolve(v); };
function openChangePw() {
  showConfirm("修改主密码", "修改会重新加密数据并同步到 WebDAV，其他设备下次同步时需要输入新主密码。继续吗？", async () => {
    const old = await askPw("输入当前主密码");
    if (!old) return;
    const bytes = cacheGet();
    try { if (bytes) await decryptVault(old, bytes); } catch { toast("当前主密码不正确"); return; }
    const nw = await askPw("输入新主密码");
    if (!nw || nw.length < 6) { toast("新主密码至少 6 位"); return; }
    const nw2 = await askPw("再次输入新主密码");
    if (nw !== nw2) { toast("两次输入不一致"); return; }
    S.mpw = nw;
    sessionStorage.setItem(SS_MPW, nw);
    await saveLocalVault(S.vault);
    if (S.cfg.autosync && davConfigured()) try { await syncNow({ silent: true, force: true }); } catch {}
    toast("主密码已修改 ✓");
  });
}

/* ---------- 确认框 ---------- */
function showConfirm(title, text, onOk) {
  if (confirm(title + "\n\n" + text)) onOk();
}

/* ---------- 通用事件 ---------- */
function closeModal(id) { $("#" + id).classList.remove("show"); }
document.addEventListener("click", e => {
  const m = e.target.closest(".modal");
  if (m && (e.target === m || e.target.closest("[data-close]"))) { m.classList.remove("show"); if (m.id === "mAskPw" && S.askPwResolve) { S.askPwResolve(null); S.askPwResolve = null; } }
});
document.querySelectorAll(".navitem").forEach(b => b.onclick = () => { S.tab = b.dataset.tab; renderTab(); });
$("#search").addEventListener("input", e => { S.search = e.target.value; if (S.tab === "passwords") renderPasswords(); if (S.tab === "notes") renderNotes(); });
document.getElementById("app").addEventListener("click", e => {
  const row = e.target.closest(".item");
  if (!row) return;
  const id = row.dataset.id;
  const act = e.target.closest("[data-act]");
  const it = S.vault.items.find(x => x.id === id);
  if (!it) return;
  if (act) {
    e.stopPropagation();
    if (act.dataset.act === "copyPw") copyText(it.fields.password || "");
    if (act.dataset.act === "copyUser") copyText(it.fields.username || "");
    if (act.dataset.act === "fav") { it.favorite = !it.favorite; it.updatedAt = now(); S.vault.rev++; touch(); }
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
function lockNow() {
  if (S.cfg.autosync && davConfigured() && S.syncing === false) { syncNow({ silent: true }).catch(() => {}); }
  S.mpw = null; S.vault = null; S.davPass = null;
  sessionStorage.removeItem(SS_MPW);
  $("#app").style.display = "none"; $("#lock").style.display = "flex";
  $("#modeCreate").classList.add("hidden");
  $("#modeUnlock").classList.remove("hidden");
  $("#mpw").value = ""; $("#lockMsg").textContent = "";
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
  if (!pw) return;
  $("#btnUnlock").disabled = true; $("#lockMsg").textContent = "";
  try {
    const ok = await unlockFlow(pw);
    if (!ok) {
      $("#lockMsg").textContent = "主密码错误";
      $(".lock-card").classList.add("shake");
      setTimeout(() => $(".lock-card").classList.remove("shake"), 400);
    }
  } catch (e) {
    $("#lockMsg").textContent = e.message === "EMPTY" ? "" : "出错：" + e.message;
    if (e.message === "EMPTY") { $("#modeUnlock").classList.add("hidden"); $("#modeCreate").classList.remove("hidden"); }
  } finally { $("#btnUnlock").disabled = false; }
};
$("#mpw").addEventListener("keydown", e => { if (e.key === "Enter") $("#btnUnlock").click(); });
$("#createLink").onclick = e => { e.preventDefault(); $("#modeUnlock").classList.add("hidden"); $("#modeCreate").classList.remove("hidden"); };
$("#backToUnlock").onclick = e => { e.preventDefault(); $("#modeCreate").classList.add("hidden"); $("#modeUnlock").classList.remove("hidden"); };
$("#btnCreate").onclick = async () => {
  const a = $("#mpwNew").value, b = $("#mpwNew2").value;
  const msg = $("#createMsg");
  if (a.length < 6) { msg.textContent = "主密码至少 6 位"; return; }
  if (a !== b) { msg.textContent = "两次输入不一致"; return; }
  msg.textContent = "";
  $("#btnCreate").disabled = true;
  try { await createVaultFlow(a); } catch (e) { msg.textContent = "出错：" + e.message; } finally { $("#btnCreate").disabled = false; }
};
["mpwNew", "mpwNew2"].forEach(id => $("#" + id).addEventListener("keydown", e => { if (e.key === "Enter") $("#btnCreate").click(); }));
document.addEventListener("keydown", e => { if (e.key === "Escape") document.querySelectorAll(".modal.show").forEach(m => m.classList.remove("show")); });

/* ---------- 启动 ---------- */
loadCfg();
applyTheme();
showLockHint();
/* 会话内记住的主密码自动解锁 */
(async () => {
  const pw = sessionStorage.getItem(SS_MPW);
  if (pw && cacheGet()) {
    try { const ok = await unlockFlow(pw); if (!ok) sessionStorage.removeItem(SS_MPW); } catch { sessionStorage.removeItem(SS_MPW); }
  }
})();
