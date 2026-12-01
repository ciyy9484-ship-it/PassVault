/* PassVault Chrome 扩展附加层：
 * 1) 当前网站凭据 + 一键填充
 * 2) 「待保存」登录信息确认（Bitwarden 式：捕获后必须用户点保存）
 * 保险库解锁、会话状态及同步由 app.js 管理 */
(() => {
  const $ = (sel) => document.querySelector(sel);
  const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;",
  })[c]);

  let tabId = null;
  let host = "";

  const PENDING_KEY = "pv_pending";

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
    if (!item || tabId == null || !S.mpw) return;
    const epoch = S.epoch;
    try {
      await chrome.scripting.executeScript({ target: { tabId }, files: ["content/autofill.js"] });
      if (S.epoch !== epoch || !S.mpw) return;
      const res = await chrome.tabs.sendMessage(tabId, {
        type: "pv-fill",
        username: item.fields?.username || "",
        password: item.fields?.password || "",
      });
      if (res?.ok && S.epoch === epoch) {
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
    const epoch = S.epoch;
    const list = await readPending();
    if (S.epoch !== epoch) return;
    if (!S.vault || !list.length) {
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
    const epoch = S.epoch;
    const existing = S.vault.items.find(it =>
      !it.deleted && it.type === "password" &&
      hostOf(it.fields?.url) === rec.host &&
      (it.fields?.username || "") === (rec.username || "")
    );
    if (existing && !confirm("已存在 " + rec.host + " 的账号「" + (rec.username || "无账号") + "」，更新密码吗？")) return;
    const item = existing
      ? editedItem(existing, { fields: { ...existing.fields, password: rec.password } })
      : { ...newItem("password"), title: rec.host || rec.title || "新登录", fields: {
        username: rec.username || "", password: rec.password, url: rec.url || ("https://" + rec.host)
      } };
    if (await saveItem(item)) {
      await dismiss(rec);
      if (S.epoch === epoch) toast("已保存到保险库");
    }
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

  const render = window.renderTab;
  window.renderTab = function (...args) {
    render.apply(this, args);
    renderSite();
    refreshPending().catch(() => {});
  };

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
    renderSite();
    refreshPending().catch(() => {});
  }

  if (document.readyState === "complete") init();
  else window.addEventListener("load", init);
})();
