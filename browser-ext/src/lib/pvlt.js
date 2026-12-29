/**
 * PVLT 本地备份格式（.pvault），格式见 docs/vault-format.md：
 *   "PVLT" | ver(1) | salt(16) | iters(u32 BE) | nonce(12) | AES-256-GCM 密文
 * PBKDF2-HMAC-SHA256(主密码, salt, iters, 32B) → AES-256-GCM，无 AAD，明文为 UTF-8 JSON。
 * 仅用于「本地导入 .pvault」，与 Android 端本机缓存/导出完全一致。
 */
(function (root) {
  'use strict';

  const MAGIC = new Uint8Array([0x50, 0x56, 0x4c, 0x54]); // PVLT
  const DEFAULT_ITERATIONS = 310000;
  const MIN_ITERATIONS = 10000;
  const MAX_ITERATIONS = 2000000;

  function isPvlt(bytes) {
    const b = new Uint8Array(bytes);
    if (b.length < 37) return false;
    return MAGIC.every((v, i) => b[i] === v);
  }

  async function deriveKey(password, salt, iterations) {
    const base = await crypto.subtle.importKey(
      'raw',
      new TextEncoder().encode(password),
      'PBKDF2',
      false,
      ['deriveKey'],
    );
    return crypto.subtle.deriveKey(
      { name: 'PBKDF2', salt, iterations, hash: 'SHA-256' },
      base,
      { name: 'AES-GCM', length: 256 },
      false,
      ['encrypt', 'decrypt'],
    );
  }

  async function decrypt(password, raw) {
    const data = new Uint8Array(raw);
    if (!isPvlt(data)) throw new Error('不是 passvault 文件（缺少 PVLT 标识）');
    if (data[4] !== 1) throw new Error('不支持的 PVLT 格式版本');

    const salt = data.slice(5, 21);
    const iters =
      (data[21] << 24) | (data[22] << 16) | (data[23] << 8) | data[24];
    const iterations = iters >>> 0;
    if (iterations < MIN_ITERATIONS || iterations > MAX_ITERATIONS) {
      throw new Error('PBKDF2 迭代数超出支持范围：' + iterations);
    }
    const nonce = data.slice(25, 37);
    const key = await deriveKey(password, salt, iterations);
    let plain;
    try {
      plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: nonce }, key, data.slice(37));
    } catch (_) {
      throw new Error('主密码错误或文件损坏');
    }
    return JSON.parse(new TextDecoder().decode(plain));
  }

  async function encrypt(password, plainText) {
    const salt = crypto.getRandomValues(new Uint8Array(16));
    const nonce = crypto.getRandomValues(new Uint8Array(12));
    const key = await deriveKey(password, salt, DEFAULT_ITERATIONS);
    const ct = new Uint8Array(
      await crypto.subtle.encrypt({ name: 'AES-GCM', iv: nonce }, key, new TextEncoder().encode(plainText)),
    );
    const out = new Uint8Array(37 + ct.length);
    out.set(MAGIC, 0);
    out[4] = 1;
    out.set(salt, 5);
    new DataView(out.buffer).setUint32(21, DEFAULT_ITERATIONS);
    out.set(nonce, 25);
    out.set(ct, 37);
    return out;
  }

  const api = { isPvlt, decrypt, encrypt, DEFAULT_ITERATIONS };

  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).pvlt = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
