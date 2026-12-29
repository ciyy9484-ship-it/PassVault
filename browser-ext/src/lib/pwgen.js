/**
 * 密码生成器：移植自 Android 端 PwGen.kt（字符集、易混字符开关、每类至少一个、Fisher–Yates 洗牌）。
 * 随机源用 crypto.getRandomValues（等价 SecureRandom）。
 */
(function (root) {
  'use strict';

  const SYMBOLS = '$%&^*()[]@#_!';
  const UPPER = 'ABCDEFGHJKLMNPQRSTUVWXYZ';
  const LOWER = 'abcdefghijkmnpqrstuvwxyz';
  const DIGITS = '23456789';

  function randInt(n) {
    // 拒绝采样避免取模偏差
    const limit = Math.floor(0x100000000 / n) * n;
    const buf = new Uint32Array(1);
    for (;;) {
      if (typeof crypto !== 'undefined' && crypto.getRandomValues) crypto.getRandomValues(buf);
      else buf[0] = Math.floor(Math.random() * 0x100000000);
      if (buf[0] < limit) return buf[0] % n;
    }
  }

  function gen(len, opt) {
    const o = Object.assign({ upper: true, lower: true, digits: true, symbols: false, includeConfusable: false }, opt || {});
    let upper = UPPER;
    let lower = LOWER;
    let digits = DIGITS;
    if (o.includeConfusable) {
      upper += 'IO';
      lower += 'lo';
      digits += '01';
    }
    const classes = [];
    if (o.upper) classes.push(upper);
    if (o.lower) classes.push(lower);
    if (o.digits) classes.push(digits);
    if (o.symbols) classes.push(SYMBOLS);
    if (!classes.length) classes.push(lower + digits);
    const pool = classes.join('');
    const n = Math.max(1, Math.min(256, Math.floor(Number(len) || 16)));
    const chars = new Array(n);
    let pos = 0;
    for (const cls of classes.slice(0, n)) {
      chars[pos++] = cls[randInt(cls.length)];
    }
    while (pos < n) chars[pos++] = pool[randInt(pool.length)];
    for (let i = n - 1; i > 0; i--) {
      const j = randInt(i + 1);
      const t = chars[i];
      chars[i] = chars[j];
      chars[j] = t;
    }
    return chars.join('');
  }

  const api = { SYMBOLS, gen };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).pwgen = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
