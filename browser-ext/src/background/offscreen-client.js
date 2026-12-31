/**
 * Service worker ↔ offscreen document 通道。
 * offscreen document 提供 DOM 环境（DOMParser），供 kdbxweb 解析 KDBX。
 * 二进制数据用 base64 传输（runtime 消息只支持 JSON 序列化）。
 */
export function toBase64(bytes) {
  const b = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let binary = '';
  const chunk = 0x8000;
  for (let i = 0; i < b.length; i += chunk) {
    binary += String.fromCharCode.apply(null, b.subarray(i, i + chunk));
  }
  return btoa(binary);
}

export function fromBase64(b64) {
  const binary = atob(b64);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
  return out;
}

export async function hasOffscreen() {
  try {
    if (chrome.runtime.getContexts) {
      const contexts = await chrome.runtime.getContexts({ contextTypes: ['OFFSCREEN_DOCUMENT'] });
      return contexts.length > 0;
    }
  } catch (_) {}
  try {
    if (chrome.offscreen && chrome.offscreen.hasDocument) return await chrome.offscreen.hasDocument();
  } catch (_) {}
  return false;
}

export async function ensureOffscreen() {
  if (await hasOffscreen()) return;
  try {
    await chrome.offscreen.createDocument({
      url: 'background/offscreen.html',
      reasons: ['DOM_PARSER', 'CLIPBOARD'],
      justification: 'KDBX 文件加解密需要 DOMParser/XMLSerializer',
    });
  } catch (e) {
    // 并发创建时另一个流程已建好，忽略
    if (!/single offscreen|already exists/i.test(String(e && e.message))) throw e;
  }
}

/** 调用 offscreen 并等待结果 */

let callSeq = 0;

export async function callOffscreen(message) {
  await ensureOffscreen();
  const target = { ...message, target: 'offscreen' };
  let lastErr = null;
  for (let attempt = 0; attempt < 3; attempt++) {
    try {
      const res = await chrome.runtime.sendMessage(target);
      if (res != null) return res;
      lastErr = new Error('offscreen 文档未响应');
    } catch (e) {
      lastErr = e;
      // 可能 offscreen 刚被回收，重建后重试
      if (!(await hasOffscreen())) await ensureOffscreen();
    }
    await new Promise((r) => setTimeout(r, 150));
  }
  return { ok: false, error: '无法调用 offscreen 文档：' + (lastErr && lastErr.message ? lastErr.message : '未知错误') };
}
