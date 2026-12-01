/* 页面脚本（对齐 Bitwarden 的内联填充菜单）：
 * 1) 点到账号 / 密码输入框时，在输入框下方弹出该站点的凭据列表，点一条即填充
 * 2) 提交登录表单时把登录信息交给后台「待保存」队列（不自动写入保险库）
 */
(() => {
  if (window.__pvInstalled) return;
  window.__pvInstalled = true;

  const MENU_ID = "pv-inline-menu-host";
  const CRED_TTL = 15000;
  const FILL_COOLDOWN = 30000;

  let menuEl = null;
  let anchorEl = null;
  let menuTarget = null;
  let lastFillAt = 0;
  let credCache = { at: 0, items: [], locked: false };
  let openSeq = 0;
  const dbg = { lastPayload: null, lastError: null, opens: 0 };
  try { window.__pvDebug = dbg; } catch { /* 忽略 */ }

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

  function hostOf(url) {
    try { return new URL(url).hostname.toLowerCase().replace(/^www\./, ""); }
    catch { return ""; }
  }

  // ---------- 凭据查询 ----------

  async function getCreds() {
    if (Date.now() - credCache.at < CRED_TTL) return credCache;
    let res = null;
    try {
      res = await chrome.runtime.sendMessage({ type: "pv-site-creds" });
    } catch (e) {
      dbg.lastError = String(e && e.message || e);
      return credCache;
    }
    if (!res || !res.ok) return credCache;
    credCache = {
      at: Date.now(),
      items: res.locked ? [] : (res.items || []),
      locked: Boolean(res.locked),
    };
    return credCache;
  }

  // ---------- 输入框内的小图标（插件存活信号 + 手动打开菜单） ----------

  let launcherEl = null;

  function hideLauncher() {
    if (launcherEl) launcherEl.remove();
    launcherEl = null;
  }

  function positionLauncher(input) {
    if (!launcherEl || !input) return;
    const r = input.getBoundingClientRect();
    if (r.width < 60 || r.height < 16) { hideLauncher(); return; }
    const size = 22;
    launcherEl.style.top = Math.round(r.top + (r.height - size) / 2) + "px";
    launcherEl.style.left = Math.round(r.right - size - 6) + "px";
  }

  function showLauncher(input, target) {
    hideLauncher();
    const host = document.createElement("div");
    host.id = "pv-launcher-host";
    host.style.cssText = "all:initial;position:fixed;z-index:2147483646;";
    const root = host.attachShadow({ mode: "open" });
    root.innerHTML = `
      <style>
        :host { all: initial; }
        .pvbtn {
          width: 22px; height: 22px; border-radius: 50%; border: 0; cursor: pointer;
          background: #3482FF; color: #fff; font-size: 12px; line-height: 22px; padding: 0;
          box-shadow: 0 1px 4px rgba(0,0,0,.3);
        }
        .pvbtn:hover { filter: brightness(1.08); }
      </style>
      <button class="pvbtn" title="PassVault 填充">🔐</button>`;
    const btn = root.querySelector(".pvbtn");
    btn.addEventListener("mousedown", (e) => e.preventDefault());
    btn.addEventListener("click", () => { openMenuFor(input, target).catch(() => {}); });
    (document.documentElement || document.body).appendChild(host);
    launcherEl = host;
    positionLauncher(input);
  }

  // ---------- 内联菜单 ----------

  function closeMenu() {
    if (menuEl) menuEl.remove();
    menuEl = null;
    anchorEl = null;
    menuTarget = null;
  }

  function positionMenu() {
    if (!menuEl || !anchorEl) return;
    const r = anchorEl.getBoundingClientRect();
    const width = Math.max(240, Math.min(360, Math.round(r.width) || 240));
    const left = Math.max(8, Math.min(r.left, window.innerWidth - width - 8));
    let top = r.bottom + 6;
    menuEl.style.left = left + "px";
    menuEl.style.top = top + "px";
    menuEl.style.width = width + "px";
    const h = menuEl.getBoundingClientRect().height || 140;
    if (top + h > window.innerHeight - 8) {
      top = Math.max(8, r.top - h - 6);
      menuEl.style.top = top + "px";
    }
  }

  function renderMenu(payload, target, input) {
    closeMenu();
    const host = document.createElement("div");
    host.id = MENU_ID;
    host.style.cssText = "all:initial;position:fixed;z-index:2147483647;";
    const root = host.attachShadow({ mode: "open" });

    const items = payload.items || [];
    const rows = items.length
      ? items.map((c, i) => `<div class="item" data-i="${i}">
            <span class="u">${escapeHtml(c.username || "(无账号)")}</span>
            <span class="t">${escapeHtml(c.title || "")}</span>
          </div>`).join("")
      : `<div class="empty">${payload.locked ? "保险库已锁定" : "这个站点还没有保存的账号"}</div>`;

    const unlockRow = payload.locked
      ? `<div class="item unlock" data-unlock="1">🔒 解锁 PassVault</div>`
      : "";

    root.innerHTML = `
      <style>
        :host { all: initial; }
        .menu {
          background: #fff; border-radius: 12px; box-shadow: 0 8px 28px rgba(0,0,0,.22);
          padding: 6px; max-height: 260px; overflow: auto; color: #1a1a1a;
          font: 13px/1.4 -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
        }
        .head {
          display: flex; align-items: center; gap: 6px; padding: 6px 8px 4px;
          color: #8a8f99; font-size: 11px; letter-spacing: .3px;
        }
        .item { display: flex; align-items: baseline; gap: 8px; padding: 9px 10px; border-radius: 8px; cursor: pointer; }
        .item:hover { background: #eef4ff; }
        .u { font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
        .t { color: #8a8f99; font-size: 11.5px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
        .empty { padding: 10px; color: #8a8f99; font-size: 12.5px; }
        .unlock { color: #2b5cb8; font-weight: 600; }
      </style>
      <div class="menu">
        <div class="head">🔐 PassVault</div>
        ${rows}
        ${unlockRow}
      </div>`;

    // 点菜单不让输入框失焦
    root.addEventListener("mousedown", (e) => e.preventDefault());

    root.querySelectorAll(".item[data-i]").forEach((el) => {
      el.addEventListener("click", () => {
        const cred = items[Number(el.dataset.i)];
        if (fillTarget(target, cred)) closeMenu();
      });
    });
    const unlock = root.querySelector("[data-unlock]");
    if (unlock) {
      unlock.addEventListener("click", () => {
        chrome.runtime.sendMessage({ type: "pv-open-popup" }).catch(() => {});
        closeMenu();
      });
    }

    (document.body || document.documentElement).appendChild(host);
    menuEl = host;
    anchorEl = input;
    menuTarget = target;
    positionMenu();
  }

  async function openMenuFor(input, target) {
    showLauncher(input, target);
    const seq = ++openSeq;
    dbg.opens++;
    const payload = await getCreds();
    dbg.lastPayload = payload;
    if (seq !== openSeq) return;
    if (!document.contains(input)) return;
    if (!payload.items.length && !payload.locked) return;
    renderMenu(payload, target, input);
  }

  // ---------- 填充 ----------

  function fillTarget(target, cred) {
    if (!target || !cred) return false;
    const userEl = target.user || usernameNear(target.pw);
    if (userEl) setValue(userEl, cred.username || "");
    if (target.pw) setValue(target.pw, cred.password || "");
    lastFillAt = Date.now();
    return true;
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

  // ---------- 事件 ----------

  function isFillableInput(el) {
    if (!el || el.tagName !== "INPUT") return false;
    const type = (el.type || "").toLowerCase();
    if (!["password", "text", "email", "tel"].includes(type)) return false;
    return visible(el);
  }

  document.addEventListener(
    "mousedown",
    (e) => {
      if (!menuEl) return;
      const path = e.composedPath ? e.composedPath() : [];
      if (path.includes(menuEl)) return;
      closeMenu();
    },
    true
  );

  document.addEventListener(
    "focusin",
    (e) => {
      const el = e.target;
      if (!isFillableInput(el)) return;
      const target = findLoginTarget();
      if (!target) return;
      if (el !== target.pw && el !== target.user) return;
      showLauncher(el, target);
      openMenuFor(el, target).catch(() => {});
    },
    true
  );

  document.addEventListener(
    "focusout",
    () => {
      if (!menuEl) return;
      setTimeout(() => {
        if (!menuEl) return;
        const a = document.activeElement;
        if (a === anchorEl) return;
        closeMenu();
        hideLauncher();
      }, 180);
    },
    true
  );

  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && menuEl) closeMenu();
  }, true);

  window.addEventListener("scroll", () => {
    if (menuEl) positionMenu();
    if (launcherEl && anchorEl) positionLauncher(anchorEl);
  }, true);
  window.addEventListener("resize", () => {
    if (menuEl) positionMenu();
    if (launcherEl && anchorEl) positionLauncher(anchorEl);
  }, true);

  chrome.runtime.onMessage.addListener((msg, _sender, reply) => {
    if (msg && msg.type === "pv-ping") {
      reply({ ok: true, href: location.href });
      return;
    }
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
})();