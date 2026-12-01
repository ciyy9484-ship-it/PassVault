/* PassVault 内容脚本（结构对齐 Bitwarden）：
 * - document_start 全站注入
 * - 聚焦账号/密码框时，用 web_accessible_resources 的独立页面做填充菜单
 * - 菜单与页面用 postMessage 通信，凭据由后台解密后下发
 * - 提交登录表单时把凭据交给后台「待保存」队列
 */
(() => {
  if (window.__pvAutofill) return;
  window.__pvAutofill = true;

  const OVERLAY_ID = "pv-overlay-frame";
  const TOP = window.top === window;
  let overlay = null;
  let anchorEl = null;
  let lastFillAt = 0;
  let overlayReady = false;
  let overlayRevision = 0;
  let currentHost = "";

  function setValue(el, value) {
    const proto = el.tagName === "TEXTAREA" ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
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
    if (pws.length !== 1) return null;
    return { pw: pws[0], user: usernameNear(pws[0]) };
  }

  function hostOf(url) {
    try {
      return new URL(url).hostname.toLowerCase().replace(/^www\./, "");
    } catch {
      return "";
    }
  }

  function closeOverlay() {
    overlayRevision++;
    if (overlay) overlay.remove();
    overlay = null;
    anchorEl = null;
    overlayReady = false;
  }

  function positionOverlay() {
    if (!overlay || !anchorEl) return;
    const r = anchorEl.getBoundingClientRect();
    const { width, height } = overlay.getBoundingClientRect();
    const left = Math.max(8, Math.min(r.left, window.innerWidth - width - 8));
    const above = r.top - height - 6;
    const below = r.bottom + 6;
    const top = anchorEl.type === "password" && above >= 8 ? above
      : below + height <= window.innerHeight - 8 ? below : Math.max(8, above);
    overlay.style.left = Math.round(left) + "px";
    overlay.style.top = Math.round(top) + "px";
  }

  function openOverlay(input) {
    closeOverlay();
    const host = hostOf(location.href);
    if (!host) return;
    currentHost = host;
    anchorEl = input;
    // 诊断用：?pvFallback=1 强制走 Shadow DOM 降级菜单
    if (/[?&]pvFallback=1/.test(location.search)) {
      activateFallback(input);
      return;
    }
    const frame = document.createElement("iframe");
    frame.id = OVERLAY_ID;
    frame.src = chrome.runtime.getURL("overlay/menu.html") + "?host=" + encodeURIComponent(host);
    frame.style.cssText =
      "all:initial;position:fixed;z-index:2147483647;border:0;width:320px;height:260px;background:transparent;visibility:hidden;";
    (document.body || document.documentElement).appendChild(frame);
    overlay = frame;
    positionOverlay();
    // Keep a blocked frame invisible and discard it before requesting the fallback menu.
    setTimeout(() => {
      if (overlay !== frame || overlayReady) return;
      frame.remove();
      overlay = null;
      activateFallback(input);
    }, 1400);
  }

  /** iframe 被拦截时的降级：内容脚本自己渲染菜单 */
  async function activateFallback(input) {
    const revision = overlayRevision;
    let res = null;
    try {
      res = await chrome.runtime.sendMessage({ type: "pv-creds", host: currentHost });
    } catch { /* The extension may have been reloaded during the request. */ }
    if (overlayRevision !== revision || document.activeElement !== input) return;
    closeOverlay();
    if (!res?.ok) return;
    const hostEl = document.createElement("div");
    hostEl.id = OVERLAY_ID;
    hostEl.style.cssText = "all:initial;position:fixed;z-index:2147483647;";
    const root = hostEl.attachShadow({ mode: "open" });
    const items = res.items || [];
    const rows = res.locked
      ? '<div class="item unlock" id="unlock">🔒 解锁 PassVault</div>'
      : (items.length
          ? items.map((c, i) =>
              '<div class="item" data-i="' + i + '"><span class="u">' +
              esc(c.username || "(无账号)") + '</span><span class="t">' + esc(c.title || "") + '</span></div>'
            ).join("")
          : '<div class="empty">这个站点还没有保存的账号</div>');
    root.innerHTML =
      '<style>' +
      ':host{all:initial}.menu{background:#fff;border-radius:12px;box-shadow:0 8px 28px rgba(0,0,0,.22);' +
      'padding:6px;font:13px/1.4 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;color:#1a1a1a}' +
      '.head{font-size:11px;color:#8a8f99;padding:4px 8px 6px}.item{display:flex;gap:8px;padding:9px 10px;' +
      'border-radius:8px;cursor:pointer}.item:hover{background:#eef4ff}.u{font-weight:600}.t{color:#8a8f99;' +
      'font-size:11.5px}.empty{padding:10px;color:#8a8f99}.unlock{color:#2b5cb8;font-weight:600}' +
      '</style><div class="menu"><div class="head">🔐 PassVault · ' + esc(currentHost) + '</div>' + rows + '</div>';
    root.querySelectorAll("[data-i]").forEach((el) => {
      el.addEventListener("click", () => {
        const c = items[Number(el.dataset.i)];
        fillTarget(c.username || "", c.password || "");
      });
    });
    const unlock = root.getElementById("unlock");
    if (unlock) {
      unlock.addEventListener("click", () => {
        chrome.runtime.sendMessage({ type: "pv-open-popup" }).catch(() => {});
        closeOverlay();
      });
    }
    (document.documentElement || document.body).appendChild(hostEl);
    overlay = hostEl;
    anchorEl = input;
    positionOverlay();
  }

  function esc(s) {
    return String(s ?? "").replace(/[&<>"']/g, (c) => ({
      "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;",
    })[c]);
  }

  function fillTarget(username, password) {
    const target = findLoginTarget();
    if (!target) return;
    if (target.user) setValue(target.user, username);
    setValue(target.pw, password);
    lastFillAt = Date.now();
    closeOverlay();
  }

  window.addEventListener("message", (e) => {
    if (overlay?.tagName !== "IFRAME" || e.source !== overlay.contentWindow) return;
    if (e.origin !== new URL(overlay.src).origin) return;
    const msg = e.data || {};
    if (msg.type === "pv-ready") {
      overlayReady = true;
      overlay.style.visibility = "visible";
      return;
    }
    if (msg.type === "pv-fill") {
      fillTarget(msg.username || "", msg.password || "");
      return;
    }
    if (msg.type === "pv-unlock") {
      chrome.runtime.sendMessage({ type: "pv-open-popup" }).catch(() => {});
      closeOverlay();
      return;
    }
    if (msg.type === "pv-close") closeOverlay();
    if (msg.type === "pv-resize" && overlay) {
      const h = Math.max(120, Math.min(360, Number(msg.height) || 260));
      overlay.style.height = h + "px";
      positionOverlay();
    }
  });

  document.addEventListener(
    "focusin",
    (e) => {
      const el = e.target;
      if (!el || el.tagName !== "INPUT" || !TOP) return;
      const type = (el.type || "").toLowerCase();
      if (!["password", "text", "email", "tel"].includes(type)) return;
      const target = findLoginTarget();
      if (!target) return;
      if (el !== target.pw && el !== target.user) return;
      openOverlay(el);
    },
    true
  );

  document.addEventListener("mousedown", e => {
    const path = e.composedPath();
    if (anchorEl && !path.includes(anchorEl) && !path.includes(overlay)) closeOverlay();
  }, true);

  document.addEventListener("click", e => {
    const input = e.target;
    if (!TOP || anchorEl || input !== document.activeElement) return;
    const target = findLoginTarget();
    if (input === target?.pw || input === target?.user) openOverlay(input);
  }, true);

  document.addEventListener("focusout", () => {
    if (!anchorEl) return;
    const revision = overlayRevision;
    setTimeout(() => {
      if (overlayRevision !== revision) return;
      if (document.activeElement !== anchorEl && document.activeElement !== overlay) closeOverlay();
    }, 200);
  }, true);

  document.addEventListener("input", e => {
    if (e.isTrusted && e.target === anchorEl) closeOverlay();
  }, true);

  document.addEventListener("keydown", e => {
    if (e.key === "Escape" && anchorEl) closeOverlay();
  }, true);

  window.addEventListener("scroll", () => { if (overlay) positionOverlay(); }, true);
  window.addEventListener("resize", () => { if (overlay) positionOverlay(); }, true);

  chrome.runtime.onMessage.addListener((msg, _sender, reply) => {
    if (msg && msg.type === "pv-ping") {
      reply({ ok: true, href: location.href });
      return;
    }
    if (!msg || msg.type !== "pv-fill") return;
    const inputs = Array.from(document.querySelectorAll("input:not([type=hidden]), textarea")).filter(visible);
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

  function capture(scope) {
    if (Date.now() - lastFillAt < 30000) return;
    if (!TOP) return;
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