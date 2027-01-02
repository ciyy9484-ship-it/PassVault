/**
 * 网页表单字段识别：移植自 Android 端 AutofillParser.kt / BrowserLogin.kt 的规则。
 *
 * 与 Android 端保持一致的要点：
 * - 分类优先级：OTP > PASSWORD > USERNAME；支付密码 / 安全码 / CVV 一律不碰
 * - 英文关键词按 token 边界匹配，避免 hotel 命中 tel、bypass 命中 pass
 * - 密码角色（current / new / confirm）决定是否允许填充与保存
 * - loginOrigin 只认精确 origin（保留 www、子域、端口），不拿主域猜
 */
(function (root) {
  'use strict';

  const PASSWORD_HINTS = new Set([
    'password', 'newpassword', 'new-password', 'currentpassword', 'current-password', 'passwd', 'pwd',
  ]);

  const USERNAME_HINTS = new Set([
    'username', 'newusername', 'email', 'emailaddress', 'email-address',
    'phone', 'phonenumber', 'tel', 'account', 'login',
  ]);

  const OTP_HINTS = new Set([
    'smsotpcode', 'emailotpcode', '2faappotpcode', 'one-time-code', 'onetimecode', 'otp', 'totp', '2fa',
  ]);

  const PASSWORD_CJK_KEYWORDS = ['密码', '口令', '登录密码', '账户密码', '登录口令'];

  const PASSWORD_TOKEN_REGEX = /(^|[^a-z])(pass|passwd|password|passcode|pwd|secret)([^a-z]|$)/;

  const OTP_KEYWORDS = [
    'one-time-code', 'onetimecode', 'totp', 'otp', '2fa', 'mfa',
    '验证码', '动态码', '动态口令', '二步验证', '两步验证', '校验码',
  ];

  const USERNAME_KEYWORDS = [
    'username', 'user_name', 'user-name', 'userid', 'user_id',
    'email', 'e-mail', 'account', 'login', 'signin', 'sign-in',
    'phone', 'mobile', 'tel',
    '用户名', '账号', '账户', '帐号', '邮箱', '电子邮箱', '手机号', '手机号码', '登录名',
  ];

  const EXCLUDE_KEYWORDS = [
    'search', 'query', 'find', 'filter', 'comment', 'message', 'reply', 'subject',
    '搜索', '查找', '筛选', '评论', '留言', '回复', '标题', '备注',
  ];

  const NON_TEXT_TYPES = new Set(['search', 'hidden', 'submit', 'button', 'checkbox', 'radio', 'file']);

  function isLoopback(host) {
    return host === 'localhost' || host === '127.0.0.1' || host === '::1' || host === '[::1]';
  }

  /** 密码角色：confirm / new / current / password */
  function passwordRole(signals) {
    const text = (signals || [])
      .join(' ')
      .toLowerCase()
      .replace(/-/g, '')
      .replace(/_/g, '')
      .replace(/ /g, '');
    if (text.includes('confirm') || text.includes('repeat') || text.includes('retype') || text.includes('reenter') ||
        text.includes('again') || text.includes('password2') || text.includes('确认') || text.includes('再次输入') ||
        text.includes('重复') || text.includes('再输入')) {
      return 'confirm';
    }
    if (text.includes('newpassword') || text.includes('newpwd') || text.includes('新密码')) return 'new';
    if (text.includes('currentpassword') || text.includes('oldpassword') || text.includes('旧密码') || text.includes('原密码')) {
      return 'current';
    }
    return 'password';
  }

  /**
   * 关键词匹配：中文按原串包含；英文按 token 边界匹配，
   * 避免 hotel 命中 tel、automobile 命中 mobile、research 命中 search。
   * 允许 token 以关键词开头（emailaddress 命中 email、mobilenumber 命中 mobile）。
   */
  function matchesKeyword(tokenized, joined, keyword) {
    if ([...keyword].some((ch) => ch.codePointAt(0) > 127)) return joined.includes(keyword);
    const kw = keyword.replace(/_/g, ' ').replace(/-/g, ' ');
    if ((' ' + tokenized + ' ').includes(' ' + kw + ' ')) return true;
    return tokenized.split(' ').some((t) => t.startsWith(kw) && t.length > kw.length);
  }

  /**
   * 字段分类：返回 'username' | 'password' | 'otp' | null
   * @param {object} opts
   * @param {string[]} [opts.autofillHints]
   * @param {string|null} [opts.htmlInputType]
   * @param {string|null} [opts.htmlAutocomplete]
   * @param {boolean} [opts.isPasswordInputType]
   * @param {boolean} [opts.isEmailInputType]
   * @param {string[]} [opts.signals]
   */
  function classifyField(opts) {
    const o = opts || {};
    const autofillHints = o.autofillHints || [];
    const htmlInputType = o.htmlInputType == null ? null : String(o.htmlInputType);
    const htmlAutocomplete = o.htmlAutocomplete == null ? null : String(o.htmlAutocomplete);
    const isPasswordInputType = !!o.isPasswordInputType;
    const isEmailInputType = !!o.isEmailInputType;
    const signals = o.signals || [];

    const rawSignals = signals.join(' ');
    const joined = rawSignals.toLowerCase();
    const declared = (autofillHints.join(' ') + ' ' + (htmlAutocomplete || '')).toLowerCase();
    const compactSignals = joined.replace(/[\s\-_]+/g, '');
    const tokenizedSignals = rawSignals
      .replace(/([a-z0-9])([A-Z])/g, '$1 $2')
      .toLowerCase()
      .replace(/-/g, ' ')
      .replace(/_/g, ' ')
      .replace(/\s+/g, ' ')
      .trim();
    const compactDeclared = declared.replace(/[\s\-_]+/g, '');

    if (
      OTP_KEYWORDS.some((k) => {
        const kk = k.replace(/-/g, '');
        return compactSignals.includes(kk) || compactDeclared.includes(kk);
      }) ||
      compactSignals.includes('smscode')
    ) {
      return 'otp';
    }

    if (
      ['cc-csc', 'cc-number', 'cvv', 'cvc', 'creditcard'].some((k) => joined.includes(k) || declared.includes(k)) ||
      ['安全码', '支付密码'].some((k) => compactSignals.includes(k) || declared.includes(k))
    ) {
      return null;
    }

    for (const raw of autofillHints) {
      const h = String(raw).trim().toLowerCase().replace(/ /g, '');
      if (!h) continue;
      if (OTP_HINTS.has(h)) return 'otp';
      if (PASSWORD_HINTS.has(h) || h.includes('password')) return 'password';
      if (USERNAME_HINTS.has(h)) return 'username';
    }

    const autoTokens = (htmlAutocomplete || '').toLowerCase().split(/[\s\t]+/).filter((t) => t);
    for (const token of autoTokens) {
      if (OTP_HINTS.has(token)) return 'otp';
      if (PASSWORD_HINTS.has(token)) return 'password';
      if (USERNAME_HINTS.has(token)) return 'username';
    }

    const htmlType = htmlInputType ? htmlInputType.trim().toLowerCase() : '';
    if (isPasswordInputType || htmlType === 'password') return 'password';
    if (NON_TEXT_TYPES.has(htmlType)) return null;

    const hasExclude = EXCLUDE_KEYWORDS.some((k) => matchesKeyword(tokenizedSignals, joined, k));

    if (PASSWORD_CJK_KEYWORDS.some((k) => compactSignals.includes(k)) || PASSWORD_TOKEN_REGEX.test(tokenizedSignals)) {
      return 'password';
    }
    if (isEmailInputType || htmlType === 'email') return 'username';
    if (!hasExclude && USERNAME_KEYWORDS.some((k) => matchesKeyword(tokenizedSignals, joined, k))) {
      return 'username';
    }
    return null;
  }

  /**
   * 登录 origin：精确到 scheme + host + 端口，保留 www / 子域。
   * 只接受域名或 localhost；带路径/凭据/控制字符的输入拒绝（stored=true 时允许已存 URL 带路径）。
   * 明文 http 只允许本机回环地址。
   */
  function loginOrigin(raw, scheme, stored) {
    const text = raw == null ? '' : String(raw).trim();
    if (!text || text.length > 4096) return null;
    for (let i = 0; i < text.length; i++) {
      const c = text.charCodeAt(i);
      if (c < 0x20 || c === 0x7f || text[i] === '\\') return null;
    }
    const protocol = scheme ? String(scheme).toLowerCase() : '';
    const withScheme = text.includes('://') ? text : (protocol || 'https') + '://' + text;
    let url;
    try {
      url = new URL(withScheme);
    } catch (_) {
      return null;
    }
    if (protocol && protocol !== url.protocol.slice(0, -1)) return null;
    if (url.username || url.password) return null;
    if (!stored && (url.pathname !== '/' || url.search || url.hash)) return null;
    const host = url.hostname.replace(/\.+$/, '');
    if (host.length < 1 || host.length > 253) return null;
    if (!host.includes('.') && host !== 'localhost') return null;
    for (const part of host.split('.')) {
      if (part.length < 1 || part.length > 63 || part.startsWith('-') || part.endsWith('-')) return null;
      if (!/^[a-z0-9-]+$/.test(part)) return null;
    }
    const origin = url.protocol + '//' + host + (url.port ? ':' + url.port : '');
    if (url.protocol === 'https:') return origin;
    if (url.protocol === 'http:' && isLoopback(host)) return origin;
    return null;
  }

  /**
   * 从表单的密码字段里选出要填充/保存的字段（返回 key 数组）。
   * 新密码和确认框必须一致，旧密码 + 新密码混在一起分不清时返回空。
   * @param {Map|object} fields key → role
   */
  function selectPasswordFields(fields) {
    const entries = fields instanceof Map ? [...fields.entries()] : Object.entries(fields || {});
    const byRole = { new: [], confirm: [], current: [], password: [] };
    for (const [key, role] of entries) {
      if (byRole[role]) byRole[role].push(key);
    }
    if (byRole.current.length > 1 || byRole.confirm.length > 1) return [];
    let selected;
    if (byRole.new.length > 0) {
      selected = [...byRole.new, ...byRole.confirm, ...byRole.password];
    } else if (byRole.current.length > 0 && entries.length === 1) {
      selected = [...byRole.current];
    } else if (byRole.current.length > 0) {
      return [];
    } else if (byRole.password.length > 0) {
      selected = [...byRole.password, ...byRole.confirm];
    } else {
      return [];
    }
    return selected.length >= 1 && selected.length <= 2 ? selected : [];
  }

  /**
   * 聚焦字段后要填哪几个框（对齐 Android AutofillFieldPairing.select，共享向量 interop/autofill-pairing-cases.json）。
   * fields 为同一作用域内按文档顺序排列的字段 [{kind:'username'|'password'|'otp', role}]；
   * activeIndex 为聚焦字段在 fields 中的下标（未定位到聚焦字段传 -1）。
   * 规则同 nearestField：聚焦框自身可填就用自身，账号优先取上方最近、密码/验证码优先取下方最近；
   * 验证码聚焦只填验证码，其他聚焦只填账号/密码（与 fillTotp / fillFromItem 一致）。
   */
  function planFillFields(fields, activeIndex) {
    const list = Array.isArray(fields) ? fields : [];
    const fillablePassword = (f) =>
      !!f && f.kind === 'password' && (f.role == null || f.role === 'password' || f.role === 'current');
    const indices = (pred) => {
      const out = [];
      for (let i = 0; i < list.length; i++) if (pred(list[i])) out.push(i);
      return out;
    };
    const nearest = (arr, preferBefore) => {
      if (arr.length === 0) return -1;
      if (activeIndex < 0 || activeIndex >= list.length) return arr[0];
      let before = -1;
      let after = -1;
      for (const i of arr) {
        if (i < activeIndex) before = i;
        else if (i > activeIndex && after < 0) after = i;
      }
      return preferBefore ? (before >= 0 ? before : after) : (after >= 0 ? after : before);
    };
    const active = activeIndex >= 0 && activeIndex < list.length ? list[activeIndex] : null;
    if (active && active.kind === 'otp') return { username: -1, password: -1, otp: activeIndex };
    return {
      username: active && active.kind === 'username' ? activeIndex : nearest(indices((f) => f && f.kind === 'username'), true),
      password: active && fillablePassword(active) ? activeIndex : nearest(indices(fillablePassword), false),
      otp: -1,
    };
  }

  /**
   * 自动填充时单个凭据值是否可填：按 JS String.prototype.trim() 判空（与 Android CredentialFieldPlan.build 的
   * JsText.isBlank 同一口径，共享向量 interop/fill-value-cases.json）。空白值返回 null（不填），非空原样返回（不 trim）。
   */
  function fillValue(v) {
    if (v == null) return null;
    const s = String(v);
    return s.trim() === '' ? null : s;
  }

  const api = {
    PASSWORD_HINTS,
    USERNAME_HINTS,
    OTP_HINTS,
    PASSWORD_CJK_KEYWORDS,
    PASSWORD_TOKEN_REGEX,
    OTP_KEYWORDS,
    USERNAME_KEYWORDS,
    EXCLUDE_KEYWORDS,
    passwordRole,
    matchesKeyword,
    classifyField,
    loginOrigin,
    selectPasswordFields,
    planFillFields,
    fillValue,
    isLoopback,
  };

  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).fields = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
