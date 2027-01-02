/**
 * 站点匹配：移植自 Android 端 AutofillMatcher.kt 的域名规则。
 *
 * 与 Android 端保持一致的要点：
 * - 注册域（baseDomain）比较：同站不同子域给 80 分，完全同名域给 100 分
 * - 多租户平台（alice.github.io / bob.github.io）不按 base 域互配，否则会把 A 的密码填到 B 的站点
 * - IPv4 没有注册域，必须整串比较（192.168.1.1 ≠ 172.16.1.1）
 * - 邮箱（user@example.com）不是域名
 */
(function (root) {
  'use strict';

  // 常见双段公共后缀，避免把 example.com.cn 的注册域误算成 com.cn
  const MULTI_PART_TLDS = new Set([
    'com.cn', 'net.cn', 'org.cn', 'gov.cn', 'edu.cn',
    'co.uk', 'org.uk', 'ac.uk', 'co.jp', 'ne.jp', 'or.jp',
    'com.hk', 'com.tw', 'com.au', 'com.sg', 'com.br',
    'co.kr', 'or.kr', 'com.mx', 'co.in', 'net.in', 'org.in',
    'com.tr', 'com.vn', 'co.th', 'com.my', 'com.ph', 'co.za',
    'com.ua', 'com.ar', 'com.co', 'com.pe', 'com.eg', 'com.sa',
    'com.ng', 'com.pk', 'co.id', 'co.il', 'com.pl',
  ]);

  // 多租户公共后缀：每个子域是独立站点
  const MULTI_TENANT_SUFFIXES = new Set([
    'github.io', 'gitlab.io', 'vercel.app', 'netlify.app', 'pages.dev',
    'herokuapp.com', 'blogspot.com', 'web.app', 'firebaseapp.com',
    'azurewebsites.net', 'cloudfront.net', 's3.amazonaws.com',
    'workers.dev', 'glitch.me', 'repl.co', 'onrender.com',
  ]);

  const FILLABLE_TYPES = new Set(['password', 'panel', 'vps']);

  function isIpv4(host) {
    const parts = host.split('.');
    if (parts.length !== 4) return false;
    return parts.every((p) => p.length > 0 && p.length <= 3 && /^\d+$/.test(p) && Number(p) >= 0 && Number(p) <= 255);
  }

  function isMultiTenantHost(host) {
    const clean = host.trim().replace(/\.+$/, '').toLowerCase().replace(/^www\./, '');
    for (const suffix of MULTI_TENANT_SUFFIXES) {
      if (clean.length > suffix.length + 1 && clean.endsWith('.' + suffix)) return true;
    }
    return false;
  }

  /** 从 URL / 裸主机 / 纯文本里提取规范化的主机名；不是域名时返回 null */
  function normalizeDomain(raw) {
    const text = (raw == null ? '' : String(raw)).trim();
    if (!text) return null;
    if (/^androidapp:\/\//i.test(text)) return null;

    let host = null;
    // user@example.com 是邮箱，不能把 @ 后面当站点
    // 只有位于开头的合法 scheme 才按完整 URL 解析：路径/查询里带 :// 的裸地址
    // （如 example.com/login?next=https://foo.com）按裸主机处理（与 Android normalizeDomain 一致）
    const hasScheme = /^[a-zA-Z][a-zA-Z0-9+.-]*:\/\//.test(text);
    try {
      const url = hasScheme ? new URL(text) : new URL('https://' + text);
      if (url.username || url.password) return null;
      host = url.hostname;
    } catch (_) {
      // URL 解析失败（非法端口如 example.com:abc / 端口超出 0..65535 / 含非法字符）：
      // 与 Android 端 normalizeDomain 一致视为不是域名，不再按冒号切分兜底
      return null;
    }
    const clean = host.trim().replace(/\.+$/, '').toLowerCase().replace(/^www\./, '');
    if (!clean || clean.indexOf('.') < 0) return null;
    return clean;
  }

  function baseDomain(domain) {
    const clean = (domain || '').trim().replace(/\.+$/, '').toLowerCase().replace(/^www\./, '');
    if (!clean) return '';
    if (isIpv4(clean)) return clean;                 // IP 无公共后缀，整串比较
    if (isMultiTenantHost(clean)) return clean;      // 多租户平台：完整主机名即注册域
    const parts = clean.split('.').filter(Boolean);
    if (parts.length <= 2) return clean;
    const lastTwo = parts[parts.length - 2] + '.' + parts[parts.length - 1];
    if (MULTI_PART_TLDS.has(lastTwo) && parts.length >= 3) {
      return parts[parts.length - 3] + '.' + lastTwo;
    }
    return lastTwo;
  }

  function isFillable(item) {
    if (!item || item.deleted) return false;
    if (!FILLABLE_TYPES.has(item.type)) return false;
    const f = item.fields || {};
    return !isEmpty(f.username) || !isEmpty(f.password) || !isEmpty(f.totpSecret);
  }

  function isEmpty(v) {
    return v == null || String(v).trim() === '';
  }

  function collectUrlCandidates(item) {
    const out = [];
    const f = item.fields || {};
    for (const key of ['url', 'host', 'androidPackage']) {
      if (f[key]) out.push(f[key]);
    }
    for (const entry of item.entries || []) {
      const k = String(entry.key || '').trim().toLowerCase();
      if (k === 'url' || k === 'uri' || k === 'package' || k === 'androidpackage' || k === '包名') {
        out.push(entry.value);
      }
    }
    return out;
  }

  /** 与 Android 端 scoreItem 的 targetDomain 分支等价（浏览器插件只处理网页域名） */
  function scoreItem(item, targetDomain) {
    const typeBonus = item.type === 'password' ? 4 : item.type === 'panel' ? 2 : 0;
    let best = 0;
    for (const raw of collectUrlCandidates(item)) {
      const trimmed = String(raw == null ? '' : raw).trim();
      if (!trimmed) continue;
      const itemDomain = normalizeDomain(trimmed);
      if (!itemDomain) continue;
      if (itemDomain === targetDomain) {
        best = Math.max(best, 100 + typeBonus);
      } else if (baseDomain(itemDomain) === baseDomain(targetDomain)) {
        best = Math.max(best, 80 + typeBonus);
      }
    }
    return best;
  }

  // 与 Android 端 MatchedCredential.displayTitle 对齐：空白标题/空白用户名依次回退（返回原始值不 trim），全空为 PassVault
  function displayTitle(item) {
    const f = item.fields || {};
    const title = item.title == null ? '' : String(item.title);
    if (title.trim() !== '') return title;
    const username = f.username == null ? '' : String(f.username);
    if (username.trim() !== '') return username;
    const url = f.url == null ? '' : String(f.url);
    if (url.trim() !== '') return url;
    return 'PassVault';
  }

  /** 与 Android 端 `thenBy { it.displayTitle.lowercase(Locale.ROOT) }` 相同的 UTF-16 码点序（不用依赖运行环境 locale 的 localeCompare） */
  function compareTitle(a, b) {
    const x = displayTitle(a).toLowerCase();
    const y = displayTitle(b).toLowerCase();
    return x < y ? -1 : x > y ? 1 : 0;
  }

  /**
   * 按网页域名匹配条目。
   * @param {Array} items 保险库条目
   * @param {string} webDomain 当前站点主机名（可带端口）
   * @param {number} maxResults
   */
  function matchByDomain(items, webDomain, maxResults) {
    const targetDomain = normalizeDomain(webDomain);
    if (!targetDomain) return [];
    const limit = typeof maxResults === 'number' ? maxResults : Number.MAX_SAFE_INTEGER;

    return (items || [])
      .filter(isFillable)
      .map((item) => ({ item, score: scoreItem(item, targetDomain) }))
      .filter((m) => m.score > 0)
      .sort((a, b) => {
        if (b.score !== a.score) return b.score - a.score;
        const favA = a.item.favorite ? 1 : 0;
        const favB = b.item.favorite ? 1 : 0;
        if (favB !== favA) return favB - favA;
        const upA = a.item.updatedAt || 0;
        const upB = b.item.updatedAt || 0;
        if (upB !== upA) return upB - upA;
        return compareTitle(a.item, b.item);
      })
      .slice(0, limit)
      .map((m) => ({
        item: m.item,
        score: m.score,
        title: displayTitle(m.item),
        subtitle: String((m.item.fields || {}).username == null ? '' : (m.item.fields || {}).username).trim()
          ? (m.item.fields || {}).username
          : normalizeDomain((m.item.fields || {}).url) || '',
        hasTotp: !isEmpty((m.item.fields || {}).totpSecret),
      }));
  }

  /** 解锁后是否自动回填：唯一匹配且分数够高（>= 80） */
  function shouldAutoFill(matches) {
    if (!matches || matches.length !== 1) return false;
    return matches[0].score >= 80;
  }

  /** 全库搜索（popup / 侧边栏用），按标题、用户名、URL 模糊匹配 */
  function search(items, query) {
    const q = (query || '').trim().toLowerCase();
    const pool = (items || []).filter(isFillable);
    if (!q) {
      return pool
        .sort((a, b) => (b.updatedAt || 0) - (a.updatedAt || 0))
        .map((item) => ({ item, title: displayTitle(item) }));
    }
    return pool
      .map((item) => {
        const f = item.fields || {};
        const haystack = [item.title, f.username, f.url, (item.tags || []).join(' ')].join(' ').toLowerCase();
        let score = 0;
        if ((item.title || '').toLowerCase().startsWith(q)) score += 100;
        else if ((item.title || '').toLowerCase().includes(q)) score += 60;
        if ((f.username || '').toLowerCase().includes(q)) score += 40;
        if ((f.url || '').toLowerCase().includes(q)) score += 20;
        if (haystack.includes(q)) score += 5;
        return { item, score, title: displayTitle(item) };
      })
      .filter((r) => r.score > 0)
      .sort((a, b) => b.score - a.score || (b.item.updatedAt || 0) - (a.item.updatedAt || 0))
      .map((r) => ({ item: r.item, title: r.title }));
  }

  const api = {
    MULTI_PART_TLDS,
    MULTI_TENANT_SUFFIXES,
    FILLABLE_TYPES,
    isIpv4,
    isMultiTenantHost,
    normalizeDomain,
    baseDomain,
    isFillable,
    scoreItem,
    matchByDomain,
    shouldAutoFill,
    search,
    displayTitle,
    compareTitle,
  };

  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).match = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
