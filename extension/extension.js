/* PassVault Chrome 扩展附加层：当前网站凭据 + 一键填充
 * 保险库解锁 / 加密 / TOTP / WebDAV 全部复用 app.js（与 Web 端同源） */
(() => {
  const $ = (sel) => document.querySelector(sel);
  const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;",
  })[c]);

  let tabId = null;
  let host = "";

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

  function render() {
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
      await chrome.scripting.executeScript({ target: { tabId }, files: ["content.js"] });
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

  function wrapGlobal(name) {
    const original = window[name];
    if (typeof original !== "function") return;
    window[name] = function (...args) {
      const r = original.apply(this, args);
      render();
      return r;
    };
  }

  async function init() {
    try {
      const [t] = await chrome.tabs.query({ active: true, currentWindow: true });
      if (t) {
        tabId = t.id;
        host = hostOf(t.url || "");
      }
    } catch { /* 没有标签页权限时只禁用填充 */ }
    wrapGlobal("renderTab");
    wrapGlobal("enterApp");
    window.addEventListener("load", render);
    setTimeout(render, 300);
  }

  if (document.readyState === "complete") init();
  else window.addEventListener("load", init);
})();
