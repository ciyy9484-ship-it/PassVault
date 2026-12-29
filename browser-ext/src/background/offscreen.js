/**
 * Offscreen document：唯一同时具备 DOM（DOMParser/XMLSerializer）与扩展特权的页面。
 * kdbxweb 的 KDBX 解析依赖 DOM，而 MV3 service worker 里没有，所以编解码放这里。
 * 消息都用 base64 传二进制（chrome.runtime 只支持 JSON 序列化）。
 */
import '../lib/argon2-impl.js';
import '../lib/kdbx.js';
import '../lib/pvlt.js';

const { kdbx, pvlt } = globalThis.PV;

function toBase64(bytes) {
  const b = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let binary = '';
  const chunk = 0x8000;
  for (let i = 0; i < b.length; i += chunk) {
    binary += String.fromCharCode.apply(null, b.subarray(i, i + chunk));
  }
  return btoa(binary);
}

function fromBase64(b64) {
  const binary = atob(b64);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
  return out;
}

function toArrayBuffer(bytes) {
  const b = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  return b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength);
}

function friendlyError(e, fallback) {
  const msg = (e && e.message) || String(e) || fallback;
  if (/password|credential|key|mac|integrity|cipher|padding/i.test(msg)) return '保险库密码错误';
  return msg;
}

chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  if (!msg || msg.target !== 'offscreen') return false;
  handle(msg)
    .then(sendResponse)
    .catch((e) => sendResponse({ ok: false, error: friendlyError(e, '编解码失败') }));
  return true;
});

async function handle(msg) {
  switch (msg.type) {
    case 'offscreen:decode-kdbx': {
      const vault = await kdbx.decode(toArrayBuffer(fromBase64(msg.kdbx)), msg.password);
      return { ok: true, vault };
    }
    case 'offscreen:encode-kdbx': {
      const base = msg.baseKdbx ? toArrayBuffer(fromBase64(msg.baseKdbx)) : null;
      const out = await kdbx.encode(msg.vault, msg.password, base, msg.binaryOps || null);
      return { ok: true, kdbx: toBase64(new Uint8Array(out)) };
    }
    case 'offscreen:read-binaries': {
      const binaries = await kdbx.readBinaries(toArrayBuffer(fromBase64(msg.kdbx)), msg.password);
      return { ok: true, binaries };
    }
    case 'offscreen:decode-pvault': {
      const vault = await pvlt.decrypt(msg.password, fromBase64(msg.pvault));
      return { ok: true, vault };
    }
    default:
      return { ok: false, error: '未知 offscreen 消息：' + msg.type };
  }
}
