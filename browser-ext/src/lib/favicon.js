/**
 * 网站图标（favicon）规则，对齐 Android 端 ui/Favicon.kt：
 * - domainFor() 从条目字段提取域名（url / address / host），排除 IP 字面量，去掉 www. 前缀
 * - 在线图标默认关闭（只用本地缓存）；开启后依次向 Bitwarden → Google S2 → DuckDuckGo 请求
 */
(function (root) {
  'use strict';

  function normalizeDomain(domain) {
    return String(domain == null ? '' : domain)
      .trim()
      .replace(/\.+$/, '')
      .toLowerCase()
      .replace(/^www\./, '');
  }

  function isIpLiteral(host) {
    const h = String(host || '');
    return /^\d{1,3}(\.\d{1,3}){3}$/.test(h) || h.includes(':');
  }

  function isValidDomain(domain) {
    const d = normalizeDomain(domain);
    if (!d || !d.includes('.') || d.startsWith('.') || d.includes('..')) return false;
    return /^[a-z0-9.-]+$/.test(d) && !isIpLiteral(d);
  }

  function domainFromUrl(rawIn) {
    const raw = String(rawIn == null ? '' : rawIn).trim();
    if (!raw) return null;
    if (/^[A-Za-z0-9.-]+$/.test(raw) && raw.includes('.') && !raw.startsWith('.')) {
      const d = normalizeDomain(raw);
      return d && !isIpLiteral(d) ? d : null;
    }
    try {
      const withScheme = /^http/i.test(raw) ? raw : 'https://' + raw;
      const host = new URL(withScheme).hostname;
      const d = normalizeDomain(host);
      return d && !isIpLiteral(d) ? d : null;
    } catch (_) {
      return null;
    }
  }

  function domainFor(...candidates) {
    for (const c of candidates) {
      const d = domainFromUrl(c);
      if (d) return d;
    }
    return null;
  }

  function sourcesFor(domain) {
    const enc = encodeURIComponent(normalizeDomain(domain));
    return [
      'https://icons.bitwarden.net/' + enc + '/icon.png',
      'https://www.google.com/s2/favicons?domain=' + enc + '&sz=64',
      'https://icons.duckduckgo.com/ip3/' + enc + '.ico',
    ];
  }

  function mimeOfBytes(bytes) {
    const b = bytes || [];
    if (b[0] === 0x89 && b[1] === 0x50 && b[2] === 0x4e && b[3] === 0x47) return 'image/png';
    if (b[0] === 0xff && b[1] === 0xd8) return 'image/jpeg';
    if (b[0] === 0x47 && b[1] === 0x49 && b[2] === 0x46) return 'image/gif';
    if (b[0] === 0x52 && b[1] === 0x49 && b[2] === 0x46 && b[3] === 0x46 && b[8] === 0x57 && b[9] === 0x45 && b[10] === 0x42 && b[11] === 0x50) return 'image/webp';
    if (b[0] === 0x00 && b[1] === 0x00 && b[2] === 0x01 && b[3] === 0x00) return 'image/x-icon';
    if (b[0] === 0x42 && b[1] === 0x4d) return 'image/bmp';
    return '';
  }

  const api = { normalizeDomain, isIpLiteral, isValidDomain, domainFromUrl, domainFor, sourcesFor, mimeOfBytes };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).favicon = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
