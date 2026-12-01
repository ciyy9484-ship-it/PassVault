/* overlay 菜单：独立扩展页面，直接问后台要该域名的凭据，选中后 postMessage 给内容脚本填充 */
const host = new URLSearchParams(location.search).get("host") || "";
const body = document.getElementById("body");
document.getElementById("host").textContent = host;

// 告诉内容脚本菜单已就绪，避免被误判为「iframe 被拦截」
window.parent.postMessage({ type: "pv-ready" }, "*");

function esc(s) {
  return String(s ?? "").replace(/[&<>"']/g, (c) => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;",
  })[c]);
}

function resize() {
  // 让内容脚本按实际高度调整 iframe，避免大片留白
  requestAnimationFrame(() => {
    const h = Math.ceil(document.getElementById("menu").getBoundingClientRect().height);
    window.parent.postMessage({ type: "pv-resize", height: h }, "*");
  });
}

async function load() {
  let res = null;
  try {
    res = await chrome.runtime.sendMessage({ type: "pv-creds", host });
  } catch {
    res = null;
  }
  if (!res || !res.ok) {
    body.innerHTML = '<div class="empty">读取保险库失败</div>';
    resize();
    return;
  }
  if (res.locked) {
    body.innerHTML = '<div class="item unlock" id="unlock">🔒 解锁 PassVault</div>';
    document.getElementById("unlock").addEventListener("click", () => {
      window.parent.postMessage({ type: "pv-unlock" }, "*");
    });
    resize();
    return;
  }
  const items = res.items || [];
  if (!items.length) {
    body.innerHTML = '<div class="empty">这个站点还没有保存的账号</div>';
    resize();
    return;
  }
  body.innerHTML = items.map((c, i) => (
    '<div class="item" data-i="' + i + '">' +
    '<span class="u">' + esc(c.username || "(无账号)") + "</span>" +
    '<span class="t">' + esc(c.title || "") + "</span>" +
    "</div>"
  )).join("");
  body.querySelectorAll(".item").forEach((el) => {
    el.addEventListener("click", () => {
      const c = items[Number(el.dataset.i)];
      window.parent.postMessage({ type: "pv-fill", username: c.username || "", password: c.password || "" }, "*");
    });
  });
  resize();
}

load();