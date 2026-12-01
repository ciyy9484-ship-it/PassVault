/* 页面内填充脚本：只在用户点「填充」后由 popup 注入 */
(() => {
  if (window.__pvFillInstalled) return;
  window.__pvFillInstalled = true;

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

  chrome.runtime.onMessage.addListener((msg, _sender, reply) => {
    if (!msg || msg.type !== "pv-fill") return;
    const inputs = Array.from(document.querySelectorAll("input:not([type=hidden]), textarea"))
      .filter((el) => el.offsetParent !== null);
    const password =
      inputs.find((el) => el.type === "password") ||
      inputs.find((el) => /pass|pwd|secret/i.test(`${el.name} ${el.id} ${el.placeholder}`));
    const username =
      inputs.find((el) => /user|email|login|account|name/i.test(`${el.name} ${el.id} ${el.placeholder}`)) ||
      inputs.find((el) => (el.type === "text" || el.type === "email") && el !== password);

    if (username) setValue(username, msg.username || "");
    if (password) setValue(password, msg.password || "");
    reply({ ok: Boolean(username || password) });
  });
})();
