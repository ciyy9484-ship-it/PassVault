/**
 * TOTP：移植自 Android 端 Totp.kt（RFC 6238 / HMAC-SHA1 / 30s / 6 位）+ Steam Guard。
 *
 * 与 Android 端一致：
 * - 密钥为 Base32（RFC 4648，无空格），忽略非字母表字符
 * - steam:// 前缀：含小写字母视为 Base64（maFile 的 shared_secret），否则按 Base32
 * - Steam 用 5 位自定义字母表输出
 */
(function (root) {
  'use strict';

  const ALPHABET = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  const PERIOD = 30;
  const DIGITS = 6;
  const STEAM_PREFIX = 'steam://';
  const STEAM_ALPHABET = '23456789BCDFGHJKMNPQRTVWXY';
  const STEAM_DIGITS = 5;

  function base32Decode(input) {
    const clean = String(input || '').toUpperCase().replace(/=/g, '').replace(/\s+/g, '');
    let bits = 0;
    let value = 0;
    const out = [];
    for (const ch of clean) {
      const idx = ALPHABET.indexOf(ch);
      if (idx < 0) continue;
      value = (value << 5) | idx;
      bits += 5;
      if (bits >= 8) {
        out.push((value >>> (bits - 8)) & 0xff);
        bits -= 8;
      }
    }
    return new Uint8Array(out);
  }

  function base64Decode(input) {
    try {
      const clean = String(input || '').replace(/\s+/g, '');
      const binary = atob(clean.replace(/-/g, '+').replace(/_/g, '/'));
      const out = new Uint8Array(binary.length);
      for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
      return out;
    } catch (_) {
      return new Uint8Array(0);
    }
  }

  /** otpauth://totp/...?secret=XXX → 裸 secret；steam:// 原样保留；issuer=Steam 或 Steam: 标签的 otpauth 转 steam://（对齐 Android 端） */
  function otpauthToSecret(raw) {
    const t = String(raw || '').trim();
    if (/^steam:\/\//i.test(t)) return t.replace(/\s+/g, '');
    if (!/^otpauth:\/\//i.test(t)) return t;
    let secret = '';
    let isSteam = false;
    try {
      const url = new URL(t);
      // 参数名大小写不敏感（?SECRET= / ?Issuer= 也要认，对齐 Android 端）
      let s = '';
      let issuer = '';
      for (const [k, v] of url.searchParams) {
        const key = k.toLowerCase();
        if (key === 'secret') s = v;
        else if (key === 'issuer') issuer = v;
      }
      secret = s ? s.replace(/\s+/g, '') : '';
      let label = url.pathname.replace(/^\//, '');
      try {
        label = decodeURIComponent(label);
      } catch (_) {
        /* 保留原始 label */
      }
      isSteam = issuer.toLowerCase() === 'steam' || /steam/i.test(label);
    } catch (_) {
      const m = /[?&]secret=([^&]+)/i.exec(t);
      secret = m ? decodeURIComponent(m[1]).replace(/\s+/g, '') : '';
      isSteam = /steam/i.test(t);
    }
    if (!secret) return '';
    return isSteam ? 'steam://' + secret : secret;
  }

  async function hmacSha1(keyBytes, message) {
    const key = await crypto.subtle.importKey(
      'raw',
      keyBytes,
      { name: 'HMAC', hash: 'SHA-1' },
      false,
      ['sign'],
    );
    const sig = await crypto.subtle.sign('HMAC', key, message);
    return new Uint8Array(sig);
  }

  /**
   * 生成 6 位（Steam 为 5 位字母数字）动态码。
   * @param {string} secret Base32 / steam://xxx / otpauth:// 完整 URI
   * @param {number} [atSeconds] 时间戳（秒），默认当前时间
   * @returns {Promise<string|null>}
   */
  async function code(secret, atSeconds) {
    const nowSec = typeof atSeconds === 'number' ? atSeconds : Math.floor(Date.now() / 1000);
    const raw0 = String(secret || '').trim();
    if (!raw0) return null;

    const bare = otpauthToSecret(raw0);
    if (!bare) return null;
    const isSteam = /^steam:\/\//i.test(bare);
    const body = isSteam ? bare.replace(/^steam:\/\//i, '').trim() : bare;

    let key;
    if (isSteam && /[a-z]/.test(body)) {
      key = base64Decode(body);
    } else {
      key = base32Decode(body);
    }
    if (!key.length) return null;

    const counter = Math.floor(nowSec / PERIOD);
    const msg = new Uint8Array(8);
    // JS 位运算只有 32 位，counter 高位用除法拆开
    const high = Math.floor(counter / 0x100000000);
    const low = counter >>> 0;
    msg[0] = (high >>> 24) & 0xff;
    msg[1] = (high >>> 16) & 0xff;
    msg[2] = (high >>> 8) & 0xff;
    msg[3] = high & 0xff;
    msg[4] = (low >>> 24) & 0xff;
    msg[5] = (low >>> 16) & 0xff;
    msg[6] = (low >>> 8) & 0xff;
    msg[7] = low & 0xff;

    let mac;
    try {
      mac = await hmacSha1(key, msg);
    } catch (_) {
      return null;
    }

    const offset = mac[mac.length - 1] & 0x0f;
    const binary =
      ((mac[offset] & 0x7f) << 24) |
      ((mac[offset + 1] & 0xff) << 16) |
      ((mac[offset + 2] & 0xff) << 8) |
      (mac[offset + 3] & 0xff);

    if (isSteam) {
      let v = binary >>> 0;
      let out = '';
      for (let i = 0; i < STEAM_DIGITS; i++) {
        out += STEAM_ALPHABET[v % STEAM_ALPHABET.length];
        v = Math.floor(v / STEAM_ALPHABET.length);
      }
      return out;
    }
    return String((binary >>> 0) % 1000000).padStart(DIGITS, '0');
  }

  function secondsRemaining(atSeconds) {
    const nowSec = typeof atSeconds === 'number' ? atSeconds : Math.floor(Date.now() / 1000);
    return PERIOD - (nowSec % PERIOD);
  }

  /** 把纯 base32 密钥包成 Android 端写入的 otpauth:// URI 形式 */
  function toOtpauth(secret, title) {
    const s = String(secret || '').trim();
    if (/^otpauth:\/\//i.test(s) || /^steam:\/\//i.test(s)) return s;
    const label = encodeURIComponent(title || 'PassVault');
    return 'otpauth://totp/' + label + '?secret=' + s.replace(/\s+/g, '').toUpperCase();
  }

  const api = {
    PERIOD,
    DIGITS,
    base32Decode,
    otpauthToSecret,
    toOtpauth,
    code,
    secondsRemaining,
  };

  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).totp = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
