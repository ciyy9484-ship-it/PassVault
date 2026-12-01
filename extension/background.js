/* 登录捕获的后台服务：只做「收下待保存记录 + 角标」，绝不自动写保险库。
 * 真正的保存必须由用户在弹窗里确认（与 Bitwarden 的 save prompt 一致）。 */

const KEY = "pv_pending";
const TTL = 60 * 60 * 1000; // 待保存记录 1 小时后自动过期
const MAX = 20;

async function readPending() {
  const got = await chrome.storage.local.get(KEY);
  const list = Array.isArray(got[KEY]) ? got[KEY] : [];
  const now = Date.now();
  return list.filter((x) => x && now - Number(x.ts || 0) < TTL);
}

async function writePending(list) {
  const out = list.slice(-MAX);
  await chrome.storage.local.set({ [KEY]: out });
  await chrome.action.setBadgeBackgroundColor({ color: "#EA4335" }).catch(() => {});
  await chrome.action.setBadgeText({ text: out.length ? String(out.length) : "" }).catch(() => {});
}

function hostOf(url) {
  try {
    return new URL(url).hostname.toLowerCase().replace(/^www\./, "");
  } catch {
    return "";
  }
}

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