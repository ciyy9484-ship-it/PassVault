/* 页面脚本：
 * 1) 检测登录表单 → 向后台要该域名的凭据 → 顶部弹出填充条（参照 Bitwarden 的 notification bar）
 * 2) 用户点「填充」时把账号密码写进页面
 * 3) 用户提交登录表单时把登录信息交给后台「待保存」队列（不自动写入保险库）
 */
(() => {
  if (window.__pvInstalled) return;
  window.__pvInstalled = true;

  const BAR_ID = "pv-autofill-bar-host";
  const FILL_COOLDOWN = 30000;

  let lastFillAt = 0;
  let barDismissed = false;
  let lastDetectAt = 0;
  let detectTimer = null;
  let lastHref = location.href;

  // ---------- 基础工具 ----------

  function setValue(el, value) {
    const proto = el.tagName === "TEXTAREA"
      ? HTMLTextAreaElement.prototype
      : HTMLInputElement.prototype;
    const setter = Object.getOwnPropertyDescriptor(proto, "value")?.set;
    if (setter) setter.call(el, value);
    else el.value = value;
    el.dispatchEvent(new Event("input", { bubbles: true }));
    el.dispatchEvent(new Event("change", { bubbles: true }));
  }

  function visible(el) {
    if (!el || el.disabled) return false;
    const r = el.getBoundingClientRect();
    if (r.width <= 0 || r.height <= 0) return false;
    return getComputedStyle(el).visibility !== "hidden";
  }

  function passwordFields(scope) {
    return Array.from((scope || document).querySelectorAll('input[type="password"]')).filter(visible);
  }

  function usernameNear(pw) {
    const scope = pw.form || document;
    const candidates = Array.from(scope.querySelectorAll("input"))
      .filter((el) => visible(el) && el !== pw)
      .filter((el) => ["text", "email", "tel", ""].includes((el.type || "").toLowerCase()));
    const before = candidates.filter(
      (el) => el.compareDocumentPosition(pw) & Node.DOCUMENT_POSITION_FOLLOWING
    );
    return before[before.length - 1] || candidates[0] || null;
  }

  function findLoginTarget() {
    const pws = passwordFields(document);
    // 只认「单个密码框」的登录表单；注册/改密页（多密码框）不弹
    if (pws.length !== 1) return null;
    const pw = pws[0];
    return { pw, user: usernameNear(pw) };
  }

  function escapeHtml(s) {
    return String(s ?? "").replace(/[&<>"']/g, (c) => ({
      "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;",
    })[c]);
  }

  // ---------- 填充 ----------

  function fillTarget(target, cred) {
    if (!target) return false;
    const userEl = target.user || usernameNear(target.pw);
    if (userEl) setValue(userEl, cred.username || "");
    if (target.pw) setValue(target.pw, cred.password || "");
    lastFillAt = Date.now();
    return true;
  }

  // ---------- 顶部填充条 ----------

  function removeBar() {
    const el = document.getElementById(BAR_ID);
    if (el) el.remove();
  }

  function renderBar(items, target) {
    removeBar();
    const host = document.createElement("div");
    host.id = BAR_ID;
    host.style.cssText = "all:initial;position:fixed;top:0;left:0;right:0;z-index:2147483647;";
    const root = host.attachShadow({ mode: "open" });
    root.innerHTML = `
      <style>
        :host { all: initial; }
        .bar { display:flex; align-items:center; gap:10px; height:44px; padding:0 14px;
          background:#1f2a3a; color:#fff; font:13px/1.4 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;
          box-shadow:0 2px 8px rgba(0,0,0,.25); }
        .logo { font-size:16px; }
        .txt { flex:1; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
        .btn { border:0; border-radius:999px; padding:6px 14px; font:inherit; cursor:pointer;
          background:#3482FF; color:#fff; }
        .btn:hover { filter:brightness(.95); }
        .btn.ghost { background:transparent; color:#c7d2e0; font-size:16px; padding:4px 8px; }
        .list { padding:6px; background:#fff; border-radius:0 0 12px 12px;
          box-shadow:0 6px 20px rgba(0,0,0,.18); max-height:220px; overflow:auto; }
        .item { display:flex; align-items:center; gap:8px; padding:9px 10px; border-radius:8px;
          cursor:pointer; color:#1a1a1a; }
        .item:hover { background:#eef4ff; }
        .u { font-weight:600; }
        .t { color:#8a8f99; font-size:12px; }
        .hidden { display:none; }
      </style>
      <div class="bar">
        <span class="logo">🔐</span>
        <span class="txt">PassVault：此站点有 ${items.length} 条登录信息</span>
        <button class="btn" id="fill">填充</button>
        <button class="btn ghost" id="close" title="关闭">✕</button>
      </div>
      <div class="list hidden" id="list">
        ${items.map((c, i) => `<div class="item" data-i="${i}">
            <span class="u">${escapeHtml(c.username || "(无账号)")}</span>
            <span class="t">${escapeHtml(c.title || "")}</span>
          </div>`).join("")}
      </div>`;

    root.getElementById("close").onclick = () => {
      barDismissed = true;
      removeBar();
    };

    const list = root.getElementById("list");
    const doFill = (cred) => {
      if (fillTarget(target, cred)) removeBar();
    };

    if (items.length === 1) {
      root.getElementById("fill").onclick = () => doFill(items[0]);
    } else {
      root.getElementById("fill").onclick = () => list.classList.toggle("hidden");
      root.querySelectorAll(".item").forEach((el) => {
        el.onclick = () => doFill(items[Number(el.dataset.i)]);
      });
    }

    (document.body || document.documentElement).appendChild(host);
  }

  // ---------- 检测 ----------

  async function detect() {
    if (barDismissed || window.top !== window) return;
    if (document.getElementById(BAR_ID)) return;
    const target = findLoginTarget();
    if (!target) {
      removeBar();
      return;
    }
    lastDetectAt = Date.now();
    let res = null;
    try {
      res = await chrome.runtime.sendMessage({ type: "pv-site-creds" });
    } catch { return; }
    if (!res || !res.ok || res.locked || !res.items || !res.items.length) return;
    if (barDismissed) return;
    // 表单可能在这几百毫秒里被 SPA 重绘，重新取一次
    const fresh = findLoginTarget() || target;
    renderBar(res.items, fresh);
  }

  function scheduleDetect(delay = 800) {
    clearTimeout(detectTimer);
    detectTimer = setTimeout(detect, delay);
  }

  // ---------- 登录捕获 ----------

  function capture(scope) {
    if (Date.now() - lastFillAt < FILL_COOLDOWN) return;
    const pws = passwordFields(scope || document);
    if (pws.length !== 1) return;
    const pw = pws[0];
    const value = pw.value || "";
    if (!value || value.length > 500) return;
    const user = usernameNear(pw);
    chrome.runtime
      .sendMessage({
        type: "pv-capture",
        username: (user?.value || "").slice(0, 200),
        password: value,
        title: document.title || "",
      })
      .catch(() => {});
  }

  // ---------- 消息：弹窗点「填充」 ----------

  chrome.runtime.onMessage.addListener((msg, _sender, reply) => {
    if (!msg || msg.type !== "pv-fill") return;
    const inputs = Array.from(document.querySelectorAll("input:not([type=hidden]), textarea"))
      .filter(visible);
    const password =
      inputs.find((el) => el.type === "password") ||
      inputs.find((el) => /pass|pwd|secret/i.test(`${el.name} ${el.id} ${el.placeholder}`));
    const username =
      inputs.find((el) => /user|email|login|account|name/i.test(`${el.name} ${el.id} ${el.placeholder}`)) ||
      inputs.find((el) => (el.type === "text" || el.type === "email") && el !== password);

    if (username) setValue(username, msg.username || "");
    if (password) setValue(password, msg.password || "");
    lastFillAt = Date.now();
    reply({ ok: Boolean(username || password) });
  });

  // ---------- 事件绑定 ----------

  document.addEventListener(
    "submit",
    (e) => {
      const form = e.target;
      if (form && form.tagName === "FORM") setTimeout(() => capture(form), 0);
    },
    true
  );

  document.addEventListener(
    "click",
    (e) => {
      const btn = e.target.closest?.('button, input[type="submit"], [role="button"]');
      if (!btn) return;
      const form = btn.closest("form");
      setTimeout(() => capture(form || document), 300);
    },
    true
  );

  document.addEventListener(
    "keydown",
    (e) => {
      if (e.key !== "Enter") return;
      const el = e.target;
      if (!el || el.type !== "password") return;
      setTimeout(() => capture(el.form || document), 300);
    },
    true
  );

  document.addEventListener(
    "focusin",
    (e) => {
      const el = e.target;
      if (!el || el.tagName !== "INPUT") return;
      if (el.type !== "password" && el.type !== "text" && el.type !== "email") return;
      if (Date.now() - lastDetectAt < 3000) return;
      scheduleDetect(300);
    },
    true
  );

  // SPA 路由变化后重新检测
  setInterval(() => {
    if (location.href === lastHref) return;
    lastHref = location.href;
    barDismissed = false;
    removeBar();
    scheduleDetect(600);
  }, 1500);

  const observer = new MutationObserver(() => {
    if (barDismissed) return;
    if (document.getElementById(BAR_ID)) return;
    if (Date.now() - lastDetectAt < 2000) return;
    scheduleDetect(900);
  });

  function start() {
    scheduleDetect(1000);
    try {
      observer.observe(document.documentElement, { childList: true, subtree: true });
    } catch { /* 部分页面 DOM 还没就绪 */ }
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", start, { once: true });
  } else {
    start();
  }
})();