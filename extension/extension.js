/* PassVault Chrome 扩展附加层：
 * 1) 当前网站凭据 + 一键填充
 * 2) 「待保存」登录信息确认（Bitwarden 式：捕获后必须用户点保存）
 * 保险库解锁 / 加密 / TOTP / WebDAV 全部复用 app.js（与 Web 端同源） */
(() => {
  const $ = (sel) => document.querySelector(sel);
  const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;",
  })[c]);

  let tabId = null;
  let host = "";

  const PENDING_KEY = "pv_pending";

  // 会话主密码：存在 chrome.storage.session（内存），浏览器关闭即清空
  const SESSION_KEY = "pv_mpw";

  function saveSessionPassword(pw) {
    if (!pw) return;
    chrome.storage.session.set({ [SESSION_KEY]: pw }).catch(() => {});
  }

  function clearSessionPassword() {
    chrome.storage.session.remove(SESSION_KEY).catch(() => {});
  }

  // 把加密后的保险库同步到 chrome.storage.session，后台才能按域名解密给页面填充
  function syncVaultToSession() {
    try {
      const b64 = localStorage.getItem("pv_cache");
      if (b64) chrome.storage.session.set({ pv_cache_b64: b64 }).catch(() => {});
      else chrome.storage.session.remove("pv_cache_b64").catch(() => {});
      chrome.runtime.sendMessage({ type: "pv-vault-updated" }).catch(() => {});
    } catch { /* 忽略 */ }
  }

  async function tryAutoUnlock() {
    if (typeof S === "undefined" || !S.cfg) return false;
    if (S.cfg.rememberSess === false) return false;
    if (S.vault) return true;
    let pw = null;
    try {
      const got = await chrome.storage.session.get(SESSION_KEY);
      pw = got?.[SESSION_KEY] || null;
    } catch { return false; }
    if (!pw) return false;
    if (typeof cacheGet === "function" && !cacheGet()) return false;
    try {
      const ok = await unlockFlow(pw);
      if (!ok) clearSessionPassword();
      return Boolean(ok);
    } catch {
      clearSessionPassword();
      return false;
    }
  }

  function hostOf(url) {
    try {
      return new URL(url).hostname.toLowerCase().replace(/^www\./, "");
    } catch {
      return "";
    }
  }

  function itemHosts(item) {
    const raw = item.fields?.url || "";
    const out = [hostOf(raw)].filter(Boolean);
    try {
      out.push(new URL("https://" + raw.replace(/^https?:\/\//, "")).hostname.toLowerCase().replace(/^www\./, ""));
    } catch { /* 纯文本备注，忽略 */ }
    return [...new Set(out)];
  }

  function matches(item) {
    const h = host.toLowerCase();
    return itemHosts(item).some((ih) => ih === h || h.endsWith("." + ih) || ih.endsWith("." + h));
  }

  // ---------- 当前网站 ----------

  function renderSite() {
    const panel = $("#sitePanel");
    if (!panel) return;
    const vault = typeof S !== "undefined" ? S.vault : null;
    const found = vault?.items?.filter((it) => !it.deleted && matches(it)) || [];
    if (!host || !found.length) {
      panel.hidden = true;
      panel.innerHTML = "";
      return;
    }
    panel.hidden = false;
    panel.innerHTML =
      '<div class="sp-title">此网站的凭据 · ' + esc(host) + "</div>" +
      found.map((it, i) => {
        const user = esc(it.fields?.username || it.title || "账号");
        return '<div class="sp-row"><div class="sp-name">🔑 ' + user + "</div>" +
          '<button type="button" data-pv-index="' + i + '">填充</button></div>';
      }).join("");
    panel.querySelectorAll("button[data-pv-index]").forEach((btn) => {
      btn.addEventListener("click", () => fill(found[Number(btn.dataset.pvIndex)]));
    });
  }

  async function fill(item) {
    if (!item || tabId == null) return;
    try {
      await chrome.scripting.executeScript({ target: { tabId }, files: ["content/autofill.js"] });
      const res = await chrome.tabs.sendMessage(tabId, {
        type: "pv-fill",
        username: item.fields?.username || "",
        password: item.fields?.password || "",
      });
      if (res?.ok) {
        const t = document.createElement("div");
        t.className = "pv-fill-tip";
        t.textContent = "已填充，请检查页面";
        document.body.appendChild(t);
        setTimeout(() => t.remove(), 1800);
      }
    } catch (e) {
      alert("填充失败：" + (e?.message || e) + "\n（部分页面如支付/登录页禁止脚本注入）");
    }
  }

  // ---------- 待保存的登录信息 ----------

  async function readPending() {
    const got = await chrome.storage.local.get(PENDING_KEY);
    const list = Array.isArray(got[PENDING_KEY]) ? got[PENDING_KEY] : [];
    const now = Date.now();
    return list.filter((x) => x && now - Number(x.ts || 0) < 3600000);
  }

  async function persistPending(list) {
    await chrome.storage.local.set({ [PENDING_KEY]: list });
    try { await chrome.runtime.sendMessage({ type: "pv-pending-refresh" }); } catch { /* worker 未醒 */ }
  }

  async function refreshPending() {
    const panel = $("#pendingPanel");
    if (!panel) return;
    const vault = typeof S !== "undefined" ? S.vault : null;
    const list = await readPending();
    if (!vault || !list.length) {
      panel.hidden = true;
      panel.innerHTML = "";
      return;
    }
    panel.hidden = false;
    panel.innerHTML =
      '<div class="sp-title">待保存的登录信息 · ' + list.length + "</div>" +
      list.map((rec) => {
        const label = esc(rec.host || rec.title || "网站");
        const user = esc(rec.username || "（无账号）");
        return '<div class="sp-row"><div class="sp-name">🌐 ' + label +
          '<span class="sp-user">' + user + "</span></div>" +
          '<button type="button" data-pv-save="' + esc(rec.id) + '">保存</button>' +
          '<button type="button" class="ghost" data-pv-skip="' + esc(rec.id) + '">忽略</button></div>';
      }).join("");
    panel.querySelectorAll("button[data-pv-save]").forEach((btn) => {
      const rec = list.find((x) => x.id === btn.dataset.pvSave);
      btn.addEventListener("click", () => saveRecord(rec));
    });
    panel.querySelectorAll("button[data-pv-skip]").forEach((btn) => {
      const rec = list.find((x) => x.id === btn.dataset.pvSkip);
      btn.addEventListener("click", () => dismiss(rec));
    });
  }

  async function dismiss(rec) {
    const list = await readPending();
    await persistPending(list.filter((x) => x.id !== rec.id));
    await refreshPending();
  }

  async function saveRecord(rec) {
    if (!rec || !S.vault) return;
    const existing = S.vault.items.find((it) =>
      !it.deleted && it.type === "password" &&
      hostOf(it.fields?.url) === rec.host &&
      (it.fields?.username || "") === (rec.username || "")
    );
    if (existing) {
      if (!confirm("已存在 " + rec.host + " 的账号「" + (rec.username || "无账号") + "」，更新密码吗？")) return;
      existing.fields.password = rec.password;
      existing.updatedAt = Date.now();
    } else {
      S.vault.items.push({
        id: crypto.randomUUID(),
        type: "password",
        title: rec.host || rec.title || "新登录",
        favorite: false,
        tags: [],
        deleted: false,
        createdAt: Date.now(),
        updatedAt: Date.now(),
        fields: {
          username: rec.username || "",
          password: rec.password,
          url: rec.url || ("https://" + rec.host),
        },
        entries: [],
      });
    }
    await saveLocalVault(S.vault);
    await dismiss(rec);
    if (typeof renderTab === "function") renderTab();
    if (typeof renderSite === "function") renderSite();
    if (typeof toast === "function") toast("已保存到保险库");
  }

  // ---------- 页面脚本状态 ----------

  async function checkPageScript() {
    const box = document.getElementById("pvDiag");
    if (!box) return;
    const [tab] = await chrome.tabs.query({ active: true, currentWindow: true }).catch(() => []);
    if (!tab || tab.id == null || !/^https?:/i.test(tab.url || "")) { box.hidden = true; return; }
    tabId = tab.id;

    let injectErr = "";
    try {
      await chrome.scripting.executeScript({ target: { tabId }, files: ["content/autofill.js"] });
    } catch (err) {
      injectErr = String((err && err.message) || err);
    }

    let ping = null;
    try {
      ping = await chrome.tabs.sendMessage(tabId, { type: "pv-ping" });
    } catch (err) {
      if (!injectErr) injectErr = String((err && err.message) || err);
    }

    box.hidden = false;
    if (ping && ping.ok) {
      box.className = "pv-diag ok";
      box.innerHTML = `<span>✅ 页面脚本已连接</span><span class="pv-diag-sub">${esc(host || "")}</span>`;
      return;
    }

    const denied = /Cannot access|not allowed|无法访问|权限/i.test(injectErr);
    box.className = "pv-diag bad";
    box.innerHTML = `<div><b>⚠ 页面脚本未运行</b><div class="pv-diag-sub">${esc(injectErr || "未收到响应")}</div></div>
      <button type="button" id="pvDiagFix">重试</button>` +
      (denied ? `<div class="pv-diag-sub">Edge 没允许扩展访问这个站点：到扩展详情页把「站点访问权限」改成「在所有网站上」。</div>` : "");
    const btn = box.querySelector("#pvDiagFix");
    if (btn) btn.onclick = () => checkPageScript();
  }

  try { window.__pvCheck = checkPageScript; } catch { /* 忽略 */ }

  // ---------- 初始化 ----------

  function wrapGlobal(name) {
    const original = window[name];
    if (typeof original !== "function") return;
    window[name] = function (...args) {
      const r = original.apply(this, args);
      renderSite();
      refreshPending();
      return r;
    };
  }

  function wrapSession() {
    const enter = window.enterApp;
    if (typeof enter === "function") {
      window.enterApp = function (password, vault) {
        const r = enter.apply(this, arguments);
        if (S.cfg?.rememberSess !== false) saveSessionPassword(password);
        syncVaultToSession();
        return r;
      };
    }
    const lock = window.lockNow;
    if (typeof lock === "function") {
      window.lockNow = function () {
        clearSessionPassword();
        chrome.storage.session.remove("pv_cache_b64").catch(() => {});
        return lock.apply(this, arguments);
      };
    }
    const cachePutFn = window.cachePut;
    if (typeof cachePutFn === "function") {
      window.cachePut = function (bytes) {
        const r = cachePutFn.apply(this, arguments);
        setTimeout(syncVaultToSession, 0);
        return r;
      };
    }
    const saveFn = window.saveLocalVault;
    if (typeof saveFn === "function") {
      window.saveLocalVault = async function (vault) {
        const r = await saveFn.apply(this, arguments);
        syncVaultToSession();
        return r;
      };
    }
    document.addEventListener("change", (e) => {
      if (e.target?.id !== "sRemember") return;
      if (e.target.checked) {
        if (S.mpw) saveSessionPassword(S.mpw);
      } else {
        clearSessionPassword();
      }
    });
  }

  async function init() {
    try {
      const [t] = await chrome.tabs.query({ active: true, currentWindow: true });
      if (t) {
        tabId = t.id;
        host = hostOf(t.url || "");
        // 插件刚更新/重新加载时，页面里可能还是旧脚本：主动注入一次最新内容脚本
        if (/^https?:/i.test(t.url || "")) {
          checkPageScript().catch(() => {});
        }
      }
    } catch { /* 没有标签页权限时只禁用填充 */ }
    wrapGlobal("renderTab");
    wrapGlobal("enterApp");
    wrapSession();
    window.addEventListener("load", () => { renderSite(); refreshPending(); });
    setTimeout(() => { renderSite(); refreshPending(); }, 300);
    // 有会话密码就直接解锁，实现「关插件不锁、关浏览器才锁」
    setTimeout(() => {
      tryAutoUnlock().then(() => {
        if (S.vault) syncVaultToSession();
        renderSite();
        refreshPending();
      });
    }, 50);
  }

  if (document.readyState === "complete") init();
  else window.addEventListener("load", init);
})();