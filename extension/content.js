/* 页面脚本：
 * 1) 用户点「填充」时，把账号密码写进页面表单
 * 2) 用户提交登录表单时，把登录信息交给后台「待保存」队列（不自动写入保险库）
 */
(() => {
  if (window.__pvInstalled) return;
  window.__pvInstalled = true;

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
    return Array.from(scope.querySelectorAll('input[type="password"]')).filter(visible);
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

  let lastFillAt = 0;

  function capture(scope) {
    // 刚由我们填充过就不要再记一次
    if (Date.now() - lastFillAt < 30000) return;
    const pws = passwordFields(scope || document);
    // 只有「一个密码框」才认为是登录表单；注册/改密页跳过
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

  // 表单提交（含 JS 提交的 form）
  document.addEventListener(
    "submit",
    (e) => {
      const form = e.target;
      if (form && form.tagName === "FORM") setTimeout(() => capture(form), 0);
    },
    true
  );

  // 不少站点用按钮 + JS 提交，没有 form 元素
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

  // 密码框里回车提交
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