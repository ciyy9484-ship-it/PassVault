/**
 * 离线安全体检：移植自 Android 端 SecurityAudit.kt。
 * 只遍历已解锁的内存数据，不联网、不算哈希上传：统计密码页条目里的弱密码、重复密码、
 * 超过 180 天未修改、未绑定两步验证的条目。
 */
(function (root) {
  'use strict';

  const MIN_LENGTH = 8;
  const STALE_DAYS = 180;
  const DAY_MS = 24 * 3600 * 1000;
  const COMMON = new Set([
    'password', 'password1', '12345678', '123456789', '1234567890', 'qwerty123',
    'abc12345', '11111111', '66666666', '88888888', 'iloveyou', 'admin123', '00000000',
  ]);

  function isWeak(password) {
    const p = String(password == null ? '' : password);
    if (!p) return false;
    if (p.length < MIN_LENGTH) return true;
    // 用 Unicode 类别对齐 Android 端 Char.isLowerCase/isUpperCase/isDigit/!isLetterOrDigit：
    // 中文等非 ASCII 字母属于字母类，不能算成第 2 种字符（否则「密码密码密码ab」两端判定相反）
    const classes = [
      /\p{Ll}/u.test(p),
      /\p{Lu}/u.test(p),
      /\p{Nd}/u.test(p),
      /[^\p{L}\p{Nd}]/u.test(p),
    ].filter(Boolean).length;
    if (classes <= 1 && p.length < 12) return true;
    if (new Set(p).size <= 2) return true;
    return COMMON.has(p.toLowerCase());
  }

  function audit(items, now) {
    const at = typeof now === 'number' ? now : Date.now();
    const passwords = (items || []).filter((it) => it && !it.deleted && it.type === 'password');
    const weak = passwords.filter((it) => isWeak(((it.fields || {}).password) || ''));
    const groups = new Map();
    for (const it of passwords) {
      const pw = (it.fields || {}).password;
      if (pw == null || String(pw).trim() === '') continue;
      if (!groups.has(pw)) groups.set(pw, []);
      groups.get(pw).push(it);
    }
    const reused = Array.from(groups.values())
      .filter((g) => g.length >= 2)
      .sort((a, b) => b.length - a.length);
    const cut = at - STALE_DAYS * DAY_MS;
    const stale = passwords.filter((it) => (it.updatedAt || 0) > 0 && (it.updatedAt || 0) < cut);
    const no2fa = passwords.filter((it) => !String((it.fields || {}).totpSecret || '').trim());
    return {
      total: passwords.length,
      weak,
      reused,
      stale,
      no2fa,
      todoCount: weak.length + reused.length + stale.length,
    };
  }

  const api = { MIN_LENGTH, STALE_DAYS, isWeak, audit };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).audit = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
