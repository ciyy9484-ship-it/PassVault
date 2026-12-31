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

// 最近一次 decode 的二进制缓存：保存流程是 decode(远端字节) 后紧接 encode(vault, …, baseKdbx=同一份远端字节)，
// 命中时直接复用 decode 时收集的二进制，避免 encode 为收集二进制再把 baseKdbx 解密一遍（Argon2 很贵）
let lastDecodeBinaries = null;

async function handle(msg) {
  switch (msg.type) {
    case 'offscreen:decode-kdbx': {
      const binaries = new Map();
      const vault = await kdbx.decode(toArrayBuffer(fromBase64(msg.kdbx)), msg.password, binaries);
      lastDecodeBinaries = { key: msg.kdbx, password: msg.password, binaries };
      return { ok: true, vault };
    }
    case 'offscreen:encode-kdbx': {
      const base = msg.baseKdbx ? toArrayBuffer(fromBase64(msg.baseKdbx)) : null;
      const basePassword = msg.basePassword || msg.password;
      const cached =
        msg.baseKdbx && lastDecodeBinaries && lastDecodeBinaries.key === msg.baseKdbx && lastDecodeBinaries.password === basePassword
          ? lastDecodeBinaries.binaries
          : null;
      // 一次性缓存：解码→编码用完即清，不在 offscreen 内存里长期保留主密码与附件二进制
      lastDecodeBinaries = null;
      const out = await kdbx.encode(msg.vault, msg.password, base, msg.binaryOps || null, basePassword, cached);
      return { ok: true, kdbx: toBase64(new Uint8Array(out)) };
    }
    case 'offscreen:clear': {
      const had = lastDecodeBinaries !== null;
      lastDecodeBinaries = null;
      return { ok: true, cleared: had };
    }
    case 'offscreen:read-binaries': {
      const binaries = await kdbx.readBinaries(toArrayBuffer(fromBase64(msg.kdbx)), msg.password);
      return { ok: true, binaries };
    }
    case 'offscreen:decode-pvault': {
      const vault = await pvlt.decrypt(msg.password, fromBase64(msg.pvault));
      return { ok: true, vault };
    }
    case 'offscreen:clipboard-clear': {
      const out = { ok: true, cleared: false, readOk: false, writeOk: false };
      let cur = null;
      try {
        cur = await navigator.clipboard.readText();
        out.readOk = true;
      } catch (e1) {
        out.readErr = (e1 && e1.message) || String(e1);
        try {
          const ta = document.createElement('textarea');
          ta.style.cssText = 'position:fixed;left:-9999px;top:0;opacity:0';
          document.body.appendChild(ta);
          ta.focus();
          const ok = document.execCommand('paste');
          out.execPasteOk = ok;
          if (ok) {
            cur = ta.value;
            out.readOk = true;
          }
          ta.remove();
        } catch (e2) {
          out.execPasteErr = (e2 && e2.message) || String(e2);
        }
      }
      if (!out.readOk) return out;
      if (cur !== msg.text) {
        out.mismatch = String(cur == null ? '' : cur).slice(0, 30);
        return out;
      }
      try {
        await navigator.clipboard.writeText('');
        out.writeOk = true;
        out.cleared = true;
      } catch (e3) {
        out.writeErr = (e3 && e3.message) || String(e3);
        try {
          const ta = document.createElement('textarea');
          ta.value = '';
          ta.style.cssText = 'position:fixed;left:-9999px;top:0;opacity:0';
          document.body.appendChild(ta);
          ta.focus();
          ta.select();
          out.execCopyOk = document.execCommand('copy');
          out.cleared = !!out.execCopyOk;
          ta.remove();
        } catch (e4) {
          out.execCopyErr = (e4 && e4.message) || String(e4);
        }
      }
      return out;
    }
    default:
      return { ok: false, error: '未知 offscreen 消息：' + msg.type };
  }
}
