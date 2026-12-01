/* 后台服务：
 * 1) 登录捕获的待保存队列（不自动写保险库）
 * 2) 页面自动填充：按域名解密保险库，返回匹配的凭据（参照 Bitwarden AutofillService 的思路）
 */

const PENDING_KEY = "pv_pending";
const TTL = 60 * 60 * 1000; // 待保存记录 1 小时后自动过期
const MAX = 20;

const SESSION_PW = "pv_mpw";
const SESSION_CACHE = "pv_cache_b64";
const VAULT_CACHE_TTL = 2 * 60 * 1000;

// ---------- 待保存队列 ----------

async function readPending() {
  const got = await chrome.storage.local.get(PENDING_KEY);
  const list = Array.isArray(got[PENDING_KEY]) ? got[PENDING_KEY] : [];
  const now = Date.now();
  return list.filter((x) => x && now - Number(x.ts || 0) < TTL);
}

async function writePending(list) {
  const out = list.slice(-MAX);
  await chrome.storage.local.set({ [PENDING_KEY]: out });
  await chrome.action.setBadgeBackgroundColor({ color: "#EA4335" }).catch(() => {});
  await chrome.action.setBadgeText({ text: out.length ? String(out.length) : "" }).catch(() => {});
}

// ---------- 保险库解密（只读，用于页面填充） ----------

function b64ToBytes(b64) {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function readU32be(b) {
  return ((b[0] << 24) | (b[1] << 16) | (b[2] << 8) | b[3]) >>> 0;
}

async function decryptVault(password, bytes) {
  const magic = String.fromCharCode(bytes[0], bytes[1], bytes[2], bytes[3]);
  if (magic !== "PVLT") throw new Error("缓存格式不正确");
  const salt = bytes.slice(5, 21);
  const iterations = readU32be(bytes.slice(21, 25));
  const iv = bytes.slice(25, 37);
  const data = bytes.slice(37);
  const base = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(password),
    "PBKDF2",
    false,
    ["deriveKey"]
  );
  const key = await crypto.subtle.deriveKey(
    { name: "PBKDF2", salt, iterations, hash: "SHA-256" },
    base,
    { name: "AES-GCM", length: 256 },
    false,
    ["decrypt"]
  );
  const plain = await crypto.subtle.decrypt({ name: "AES-GCM", iv }, key, data);
  return JSON.parse(new TextDecoder().decode(plain));
}

let vaultCache = { at: 0, pw: "", data: null };

async function readVault() {
  const got = await chrome.storage.session.get([SESSION_PW, SESSION_CACHE]);
  const pw = got[SESSION_PW];
  const cache = got[SESSION_CACHE];
  if (!pw || !cache) return null;
  if (vaultCache.data && vaultCache.pw === pw && Date.now() - vaultCache.at < VAULT_CACHE_TTL) {
    return vaultCache.data;
  }
  const vault = await decryptVault(pw, b64ToBytes(cache));
  vaultCache = { at: Date.now(), pw, data: vault };
  return vault;
}

function hostOf(url) {
  try {
    return new URL(url).hostname.toLowerCase().replace(/^www\./, "");
  } catch {
    return "";
  }
}

function itemHosts(item) {
  const raw = (item.fields && item.fields.url) || "";
  const out = [];
  const direct = hostOf(raw);
  if (direct) out.push(direct);
  try {
    const withScheme = /^https?:\/\//i.test(raw) ? raw : "https://" + raw;
    const h = new URL(withScheme).hostname.toLowerCase().replace(/^www\./, "");
    if (h) out.push(h);
  } catch { /* 不是网址就忽略 */ }
  return [...new Set(out)];
}

function matchesHost(item, host) {
  return itemHosts(item).some((h) => h === host || host.endsWith("." + h) || h.endsWith("." + host));
}

// ---------- 消息处理 ----------

chrome.runtime.onMessage.addListener((msg, sender, reply) => {
  if (!msg || typeof msg !== "object") return;

  // 只接受自家内容脚本从 http(s) 顶层页面发来的捕获
  if (msg.type === "pv-capture") {
    if (sender?.id !== chrome.runtime.id) return;
    if (sender.frameId !== 0) return;
    const url = sender.tab?.url || "";
    if (!/^https?:/i.test(url)) return;

    const password = String(msg.password || "");
    if (!password || password.length > 500) return;
    const username = String(msg.username || "").slice(0, 200);
    const host = hostOf(url);
    if (!host) return;

    (async () => {
      const list = await readPending();
      const dup = list.find(
        (x) => x.host === host && x.username === username && x.password === password && Date.now() - x.ts < 10000
      );
      if (!dup) {
        list.push({
          id: crypto.randomUUID(),
          host,
          url,
          title: String(msg.title || "").slice(0, 120),
          username,
          password,
          ts: Date.now(),
        });
        await writePending(list);
      }
      reply({ ok: true, count: list.length });
    })();
    return true;
  }

  // 页面问：这个站点有没有可填充的凭据？
  if (msg.type === "pv-site-creds") {
    if (sender?.id !== chrome.runtime.id) return;
    if (sender.frameId !== 0) return;
    const host = hostOf(sender.tab?.url || "");
    if (!host) return;

    (async () => {
      try {
        const vault = await readVault();
        if (!vault) {
          reply({ ok: true, locked: true, items: [] });
          return;
        }
        const items = (vault.items || [])
          .filter((it) => !it.deleted && it.type === "password" && matchesHost(it, host))
          .map((it) => ({
            id: it.id,
            title: it.title || "",
            username: (it.fields && it.fields.username) || "",
            password: (it.fields && it.fields.password) || "",
          }));
        reply({ ok: true, locked: false, items });
      } catch (e) {
        reply({ ok: false, error: String((e && e.message) || e), items: [] });
      }
    })();
    return true;
  }

  // overlay 菜单（扩展页面）按域名要凭据
  if (msg.type === "pv-creds") {
    if (sender?.id !== chrome.runtime.id) return;
    const host = String(msg.host || "").toLowerCase().replace(/^www\./, "");
    if (!/^[a-z0-9.-]+$/.test(host)) {
      reply({ ok: false, locked: false, items: [] });
      return;
    }
    (async () => {
      try {
        const vault = await readVault();
        if (!vault) {
          reply({ ok: true, locked: true, items: [] });
          return;
        }
        const items = (vault.items || [])
          .filter((it) => !it.deleted && it.type === "password" && matchesHost(it, host))
          .map((it) => ({
            id: it.id,
            title: it.title || "",
            username: (it.fields && it.fields.username) || "",
            password: (it.fields && it.fields.password) || "",
          }));
        reply({ ok: true, locked: false, items });
      } catch (e) {
        reply({ ok: false, error: String((e && e.message) || e), items: [] });
      }
    })();
    return true;
  }

  // 页面在锁定状态下点「解锁 PassVault」：把弹窗页面开成一个标签页
  if (msg.type === "pv-open-popup") {
    if (sender?.id !== chrome.runtime.id) return;
    chrome.tabs.create({ url: chrome.runtime.getURL("popup.html") }).catch(() => {});
    reply({ ok: true });
    return;
  }

  if (msg.type === "pv-vault-updated") {
    vaultCache = { at: 0, pw: "", data: null };
    reply({ ok: true });
    return;
  }

  if (msg.type === "pv-pending-refresh") {
    (async () => {
      const list = await readPending();
      await writePending(list);
      reply({ ok: true, count: list.length });
    })();
    return true;
  }

  if (msg.type === "pv-pending-count") {
    readPending().then((l) => reply({ ok: true, count: l.length }));
    return true;
  }
});

chrome.runtime.onInstalled.addListener(() => {
  readPending().then(writePending).catch(() => {});
});
chrome.runtime.onStartup.addListener(() => {
  readPending().then(writePending).catch(() => {});
});