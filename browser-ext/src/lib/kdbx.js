/**
 * Vault ↔ KDBX4 双向转换，严格对齐 Android 端 KdbxVault.kt 的字段约定。
 *
 * 关键约定（与 Android 端一致，不可随意改动，否则两端会互相读不到数据）：
 * - 标准字段：Title / UserName / Password(加密) / URL / Notes / otp(加密的 otpauth:// URI)
 * - 兼容旧版 TOTP 字段（明文 base32）
 * - PV_* 元数据写入 entry customData（KDBX 4.1），不占自定义字段
 * - notes 类型把正文放 Notes 字段，并把 content 写进 PV_Data
 * - 分组：根组 passvault / 密码 / 笔记 / 其他 / 回收站
 * - 条目 uuid 由 item.id 派生（UUID.fromString 失败则 nameUUIDFromBytes 等价）
 */
(function (root) {
  'use strict';

  // kdbxweb 由宿主注入：浏览器里是 offscreen.html 先加载的 kdbxweb.min.js，Node 测试脚本里是 global.kdbxweb
  const kdbxweb = root.kdbxweb || null;

  const FIELD_ID = 'PV_Id';
  const FIELD_TYPE = 'PV_Type';
  const FIELD_FAVORITE = 'PV_Favorite';
  const FIELD_CREATED_AT = 'PV_CreatedAt';
  const FIELD_UPDATED_AT = 'PV_UpdatedAt';
  const FIELD_DATA = 'PV_Data';
  const FIELD_DELETED = 'PV_Deleted';
  const FIELD_TOTP = 'TOTP';
  const FIELD_OTP = 'otp';
  const FIELD_PV_OTP_SOURCE = 'PV_OtpSource';
  const DATA_NOTE_ORDER = '_pvNoteOrder';
  const DATA_ENTRIES = '_pvEntries';
  const ROOT_GROUP = 'passvault';
  const TRASH_GROUP = '回收站';

  const RESERVED = new Set([
    'Title', 'UserName', 'Password', 'URL', 'Notes',
    FIELD_OTP, FIELD_TOTP, FIELD_ID, FIELD_TYPE, FIELD_FAVORITE,
    FIELD_CREATED_AT, FIELD_UPDATED_AT, FIELD_DATA, FIELD_DELETED, FIELD_PV_OTP_SOURCE,
  ]);

  const PASSWORD_TYPES = new Set(['password', 'card', 'bank', 'identity']);
  const NOTE_TYPES = new Set(['note']);
  const OTHER_TYPES = new Set(['panel', 'vps', 'domain', 'cert', 'custom']);

  // 内置敏感字段：Android 端会把它们以受保护字符串写入，并在 customData 记录实际键名。
  // 用无原型对象：type 来自导入数据，可能是 "__proto__"/"constructor"/"toString"，普通对象的
  // 原型链属性会让 for...of 抛 TypeError（导出直接失败、解码整条被跳过）
  const PROTECTED_TYPE_FIELDS = Object.assign(Object.create(null), {
    card: ['cardNumber', 'cvv', 'pin'],
    bank: ['accountNumber'],
    identity: ['documentNumber'],
  });
  const PROTECTED_KEY_PREFIX = 'PV_Protected_';

  // 外部键（fields 键名）可能是 "__proto__"：普通赋值会改原型而不是建自有属性，字段会丢
  function putOwn(obj, key, value) {
    if (key === '__proto__') Object.defineProperty(obj, key, { value, enumerable: true, writable: true, configurable: true });
    else obj[key] = value;
  }

  // ---------- 工具 ----------

  // kdbxweb 的 ProtectedValue.getText() 用默认 TextDecoder 解码，会剥掉明文前导 BOM（U+FEFF）；
  // Android 端（kotpass）与 .pvault 保留原值，这里读 getBinary() 并用 ignoreBOM 解码对齐两端
  let protectedTextDecoder = null;
  function text(field) {
    if (field == null) return '';
    if (typeof field === 'string') return field;
    if (typeof field.getBinary === 'function') {
      if (!protectedTextDecoder) protectedTextDecoder = new TextDecoder('utf-8', { ignoreBOM: true });
      return protectedTextDecoder.decode(field.getBinary());
    }
    if (typeof field.getText === 'function') return field.getText();
    return String(field);
  }

  /** UUID 文本（8-4-4-4-12）→ 16 字节 ArrayBuffer */
  function uuidTextToBytes(text) {
    const hex = String(text).replace(/-/g, '');
    const out = new Uint8Array(16);
    for (let i = 0; i < 16; i++) out[i] = parseInt(hex.substr(i * 2, 2), 16);
    return out.buffer;
  }

  /** 16 字节 ArrayBuffer → UUID 文本 */
  function uuidBytesToText(buffer) {
    const b = new Uint8Array(buffer);
    const hex = Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('');
    return (
      hex.slice(0, 8) + '-' + hex.slice(8, 12) + '-' + hex.slice(12, 16) + '-' +
      hex.slice(16, 20) + '-' + hex.slice(20, 32)
    );
  }

  /**
   * item.id → KDBX 条目 UUID（16 字节 ArrayBuffer）。
   * 对齐 Android KdbxVault.entryUuid：先按 java.util.UUID.fromString 解析（Android 14+ targetSdk>=34 的
   * fromStringCurrentJava：36 字符标准 8-4-4-4-12，否则 len<=36 且恰 4 个 '-' 的宽松分段解析，见 javaUuidBytes），
   * 失败才用 MD5（UUID v3，等价 Java UUID.nameUUIDFromBytes(item.id.toByteArray())，UTF-8 孤立代理为 '?'）。
   */
  function uuidForItemId(itemId) {
    const raw = itemId == null ? '' : String(itemId);
    const parsed = javaUuidBytes(raw);
    if (parsed) return parsed;
    // Java 的 UUID.nameUUIDFromBytes 是 MD5（v3），这里用 MD5 复刻保证跨端同一 id 映射到同一 uuid
    const digest = md5(javaUtf8Bytes(raw));
    digest[6] = (digest[6] & 0x0f) | 0x30; // version 3
    digest[8] = (digest[8] & 0x3f) | 0x80; // IETF variant
    return digest.buffer;
  }

  /** 对齐 Java String.getBytes(UTF_8)：未配对代理字符替换为 '?'（JS TextEncoder 会替换成 U+FFFD） */
  function javaUtf8Bytes(s) {
    const out = [];
    for (let i = 0; i < s.length; i++) {
      const c = s.charCodeAt(i);
      if (c >= 0xd800 && c <= 0xdbff) {
        const next = i + 1 < s.length ? s.charCodeAt(i + 1) : 0;
        if (next >= 0xdc00 && next <= 0xdfff) {
          const cp = 0x10000 + ((c - 0xd800) << 10) + (next - 0xdc00);
          out.push(0xf0 | (cp >> 18), 0x80 | ((cp >> 12) & 0x3f), 0x80 | ((cp >> 6) & 0x3f), 0x80 | (cp & 0x3f));
          i++;
        } else {
          out.push(0x3f);
        }
      } else if (c >= 0xdc00 && c <= 0xdfff) {
        out.push(0x3f);
      } else if (c < 0x80) {
        out.push(c);
      } else if (c < 0x800) {
        out.push(0xc0 | (c >> 6), 0x80 | (c & 0x3f));
      } else {
        out.push(0xe0 | (c >> 12), 0x80 | ((c >> 6) & 0x3f), 0x80 | (c & 0x3f));
      }
    }
    return new Uint8Array(out);
  }

  /** 对齐 Java Long.parseLong(s, start, end, 16)（可带 +/- 符号；空段/非 hex/超出 long 范围抛异常 → null） */
  function javaParseHexLong(s, start, end) {
    if (end <= start) return null;
    let i = start;
    let sign = 1n;
    const first = s.charCodeAt(i);
    if (first === 0x2b) {
      i++;
    } else if (first === 0x2d) {
      sign = -1n;
      i++;
    }
    if (i >= end) return null;
    let v = 0n;
    const limit = sign > 0n ? 0x7fffffffffffffffn : 0x8000000000000000n;
    for (; i < end; i++) {
      const c = s.charCodeAt(i);
      let d;
      if (c >= 48 && c <= 57) d = c - 48;
      else if (c >= 97 && c <= 102) d = c - 97 + 10;
      else if (c >= 65 && c <= 70) d = c - 65 + 10;
      else return null;
      v = (v << 4n) | BigInt(d);
      if (v > limit) return null;
    }
    return sign * v;
  }

  /** 对齐 Android 14+（targetSdk>=34）java.util.UUID.fromString：返回 16 字节 ArrayBuffer，解析失败返回 null */
  function javaUuidBytes(name) {
    const s = String(name);
    if (s.length === 36 && s[8] === '-' && s[13] === '-' && s[18] === '-' && s[23] === '-') {
      const hex = s.slice(0, 8) + s.slice(9, 13) + s.slice(14, 18) + s.slice(19, 23) + s.slice(24);
      if (/^[0-9a-fA-F]{32}$/.test(hex)) return uuidTextToBytes(hex.toLowerCase());
    }
    if (s.length > 36) return null;
    const d1 = s.indexOf('-');
    const d2 = d1 < 0 ? -1 : s.indexOf('-', d1 + 1);
    const d3 = d2 < 0 ? -1 : s.indexOf('-', d2 + 1);
    const d4 = d3 < 0 ? -1 : s.indexOf('-', d3 + 1);
    const d5 = d4 < 0 ? -1 : s.indexOf('-', d4 + 1);
    if (d4 < 0 || d5 >= 0) return null;
    const p0 = javaParseHexLong(s, 0, d1);
    const p1 = javaParseHexLong(s, d1 + 1, d2);
    const p2 = javaParseHexLong(s, d2 + 1, d3);
    const p3 = javaParseHexLong(s, d3 + 1, d4);
    const p4 = javaParseHexLong(s, d4 + 1, s.length);
    if (p0 == null || p1 == null || p2 == null || p3 == null || p4 == null) return null;
    const most = ((p0 & 0xffffffffn) << 32n) | ((p1 & 0xffffn) << 16n) | (p2 & 0xffffn);
    const least = ((p3 & 0xffffn) << 48n) | (p4 & 0xffffffffffffn);
    const out = new Uint8Array(16);
    for (let i = 0; i < 8; i++) {
      out[i] = Number((most >> BigInt(56 - i * 8)) & 0xffn);
      out[8 + i] = Number((least >> BigInt(56 - i * 8)) & 0xffn);
    }
    return out.buffer;
  }

  // 精简 MD5（RFC 1321），仅用于 UUID v3 派生
  function md5(bytes) {
    function add32(a, b) { return (a + b) & 0xffffffff; }
    function rol(n, c) { return (n << c) | (n >>> (32 - c)); }
    const S = [7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
      5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
      4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
      6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21];
    const K = [];
    for (let i = 0; i < 64; i++) K[i] = Math.floor(Math.abs(Math.sin(i + 1)) * 4294967296) | 0;

    const ml = bytes.length * 8;
    const withPad = (((bytes.length + 8) >> 6) + 1) * 64;
    const buf = new Uint8Array(withPad);
    buf.set(bytes);
    buf[bytes.length] = 0x80;
    const dv = new DataView(buf.buffer);
    dv.setUint32(withPad - 8, ml >>> 0, true);
    dv.setUint32(withPad - 4, Math.floor(ml / 4294967296), true);

    let a0 = 0x67452301, b0 = 0xefcdab89, c0 = 0x98badcfe, d0 = 0x10325476;
    for (let off = 0; off < withPad; off += 64) {
      const M = [];
      for (let i = 0; i < 16; i++) M[i] = dv.getUint32(off + i * 4, true);
      let A = a0, B = b0, C = c0, D = d0;
      for (let i = 0; i < 64; i++) {
        let F, g;
        if (i < 16) { F = (B & C) | (~B & D); g = i; }
        else if (i < 32) { F = (D & B) | (~D & C); g = (5 * i + 1) % 16; }
        else if (i < 48) { F = B ^ C ^ D; g = (3 * i + 5) % 16; }
        else { F = C ^ (B | ~D); g = (7 * i) % 16; }
        const tmp = D;
        D = C;
        C = B;
        B = add32(B, rol(add32(add32(A, F | 0), add32(K[i], M[g])), S[i]));
        A = tmp;
      }
      a0 = add32(a0, A); b0 = add32(b0, B); c0 = add32(c0, C); d0 = add32(d0, D);
    }
    const out = new Uint8Array(16);
    const odv = new DataView(out.buffer);
    odv.setUint32(0, a0, true); odv.setUint32(4, b0, true);
    odv.setUint32(8, c0, true); odv.setUint32(12, d0, true);
    return out;
  }

  /** 把 Argon2 实现注入 kdbxweb（浏览器/Node 均可） */
  let argon2Ready = false;
  function ensureArgon2() {
    if (argon2Ready) return;
    const impl = root.__pvArgon2 || (typeof require === 'function' ? tryRequireArgon2() : null);
    if (!impl) throw new Error('Argon2 实现未加载：无法解密 KDBX4');
    kdbxweb.CryptoEngine.setArgon2Impl(impl);
    argon2Ready = true;
  }

  function tryRequireArgon2() {
    try {
      // Node 侧验证脚本用 hash-wasm
      const { argon2d, argon2id } = require('hash-wasm');
      return async (password, salt, memory, iterations, length, parallelism, type) => {
        const kind = type === 2 ? argon2id : argon2d;
        const hash = await kind({
          password: new Uint8Array(password),
          salt: new Uint8Array(salt),
          parallelism,
          iterations,
          memorySize: memory,
          hashLength: length,
          outputType: 'binary',
        });
        return hash.buffer.slice(hash.byteOffset, hash.byteOffset + hash.byteLength);
      };
    } catch (_) {
      return null;
    }
  }

  // ---------- Vault → KDBX ----------

  /**
   * 从源 KDBX（通常是刚从 WebDAV 下载的远端文件）收集各条目的二进制（笔记图片/附件）。
   * Android 端把笔记图片与附件作为 entry.binaries 写入 KDBX；扩展重编码时必须原样保留，
   * 否则扩展保存一次登录就会把其他设备上的图片/附件二进制抹掉。
   */
  /** kdbxweb 底层错误 → 用户可读中文（对齐 Android KdbxVault：密码类=主密码错误；格式/损坏类=解析失败） */
  function mapLoadError(e) {
    const msg = (e && e.message) || String(e) || '';
    if (/InvalidKey|password|credential/i.test(msg)) return new Error('保险库密码错误');
    if (/FileCorrupt|BadSignature|InvalidVersion|InvalidKdbx|Offset is outside|not enough data|DataView|Unexpected end/i.test(msg)) {
      return new Error('KDBX 文件损坏或格式不正确');
    }
    return e;
  }

  async function collectBinaries(bytes, password) {
    if (!bytes) return new Map();
    const srcCreds = new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(password));
    let srcDb;
    try {
      srcDb = await kdbxweb.Kdbx.load(bytes, srcCreds);
    } catch (e) {
      throw mapLoadError(e);
    }
    return collectBinariesFromDb(srcDb);
  }

  /** 从已解密的 KDBX 数据库对象收集各条目的二进制（decode 时顺手收集，供随后的 encode 复用，避免再次解密） */
  function collectBinariesFromDb(srcDb) {
    const map = new Map();
    const root = srcDb && srcDb.groups && srcDb.groups[0];
    if (!root) return map;
    const walk = (group) => {
      for (const entry of group.entries || []) {
        const id = entryId(entry);
        const bins = new Map();
        for (const [name, bin] of entry.binaries || []) {
          const val = bin && typeof bin === 'object' && 'hash' in bin && 'value' in bin ? bin.value : bin;
          if (val) bins.set(name, val);
        }
        if (bins.size) map.set(id, bins);
      }
      for (const child of group.groups || []) walk(child);
    };
    walk(root);
    return map;
  }

  async function encode(vault, password, baseKdbx, binaryOps, basePassword, prebuiltBinaries) {
    ensureArgon2();
    let sourceBinaries = prebuiltBinaries || null;
    if (baseKdbx && !sourceBinaries) {
      try {
        // 改主密码时 baseKdbx 仍是旧密码加密的，必须用旧密码解密才能取回其中的二进制
        sourceBinaries = await collectBinaries(baseKdbx, basePassword || password);
      } catch (_) {
        sourceBinaries = null;
      }
    }
    const creds = new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(password));
    const db = kdbxweb.Kdbx.create(creds, ROOT_GROUP);

    const pvGroup = db.createGroup(db.getDefaultGroup(), '密码');
    const noteGroup = db.createGroup(db.getDefaultGroup(), '笔记');
    const otherGroup = db.createGroup(db.getDefaultGroup(), '其他');
    const trashGroup = db.createGroup(db.getDefaultGroup(), TRASH_GROUP);
    trashGroup.icon = 43; // TrashBin

    const items = (vault && vault.items) || [];
    for (const item of items) {
      const group = item.deleted
        ? trashGroup
        : PASSWORD_TYPES.has(item.type) ? pvGroup
          : NOTE_TYPES.has(item.type) ? noteGroup
            : otherGroup;
      await addEntry(db, group, item, sourceBinaries, binaryOps && binaryOps[item.id]);
    }

    // 回收站 UUID：Android 端用 meta.recycleBinUuid 标识
    db.meta.recycleBinEnabled = true;
    db.meta.recycleBinUuid = trashGroup.uuid;

    return db.save();
  }

  // XML 1.0 不允许的 C0 控制字符（保留 tab/换行/回车）写入时会被静默丢弃：编码前先清洗，保证内存与 KDBX 内容一致
  function sanitizeXmlText(v) {
    return String(v == null ? '' : v).replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\uFFFE\uFFFF]/g, '');
  }

  async function addEntry(db, group, item, sourceBinaries, ops) {
    const entry = db.createEntry(group);
    const f = item.fields || {};

    entry.uuid = new kdbxweb.KdbxUuid(uuidForItemId(item.id));
    // kdbxweb 用 ", " 拼接标签，但 KeePass 生态（pykeepass / KeePassXC / Android 端 kotpass）按 ";" 拆分。
    // 塞成单元素数组可让 kdbxweb 原样写入 "a;b"；读回时它自己的分隔正则也认 ";",两端都正确。
    const tags = Array.isArray(item.tags) ? item.tags.filter((t) => t && String(t).trim()) : [];
    entry.tags = tags.length ? [tags.map((t) => sanitizeXmlText(t).replace(/[;,:]/g, ' ').trim()).join(';')] : [];
    entry.icon = item.type === 'note' ? 3 : 0;

    const notes = item.type === 'note' ? (f.content || '') : (f.notes || '');
    entry.fields.set('Title', sanitizeXmlText(item.title || ''));
    entry.fields.set('UserName', sanitizeXmlText(f.username || ''));
    entry.fields.set('Password', kdbxweb.ProtectedValue.fromString(sanitizeXmlText(f.password || '')));
    entry.fields.set('URL', sanitizeXmlText(f.url || ''));
    entry.fields.set('Notes', sanitizeXmlText(notes));

    const totpSecret = sanitizeXmlText(f.totpSecret || '');
    // 空白密钥（只有空格/制表符）不写 otp/TOTP 字段：与 Android isNotBlank 一致，避免写出 otpauth://...?secret= 空密钥
    if (totpSecret.trim()) {
      const isSteam = /^steam:\/\//i.test(totpSecret);
      const value = isSteam ? totpSecret : toOtpauth(totpSecret, item.title);
      const protectedOtp = kdbxweb.ProtectedValue.fromString(value);
      entry.fields.set(FIELD_TOTP, protectedOtp);
      if (!isSteam) {
        entry.fields.set(FIELD_OTP, protectedOtp);
      }
    }

    // 自定义字段（entries），跳过保留名并加后缀避免覆盖
    const standard = new Set(['username', 'password', 'url', 'notes', 'content', 'totpSecret']);
    for (const e of item.entries || []) {
      const base = sanitizeXmlText(e.key || '').trim() || '自定义字段';
      let key = base;
      let suffix = 2;
      while (RESERVED.has(key) || entry.fields.has(key)) key = base + ' (' + suffix++ + ')';
      entry.fields.set(key, e.secret
        ? kdbxweb.ProtectedValue.fromString(sanitizeXmlText(e.value || ''))
        : sanitizeXmlText(e.value || ''));
    }

    // PV_Data：非标准字段 + noteOrder（Android 端把额外字段塞这里）
    // atts（笔记附件元数据）也要保留：扩展自己读回附件列表时依赖它，Android 端会从 binaries 重建覆盖
    const extra = {};
    for (const k of Object.keys(f)) {
      // 对齐 Android KdbxVault.encode extra 过滤：只跳过标准字段与空串；isMarkdown 等未知字段一律保留（前向兼容，note 类型读回时仍固定 isMarkdown=1）
      if (standard.has(k)) continue;
      if (f[k] == null || String(f[k]) === '') continue;
      putOwn(extra, k, typeof f[k] === 'string' ? sanitizeXmlText(f[k]) : f[k]);
    }
    if (typeof item.noteOrder === 'number') extra[DATA_NOTE_ORDER] = String(item.noteOrder);

    // 内置敏感字段：以受保护字符串写入并记录映射；与同名自定义字段冲突时加后缀，避免覆盖用户数据
    for (const key of PROTECTED_TYPE_FIELDS[item.type] || []) {
      if (extra[key] == null) continue;
      let actual = key;
      let suffix = 2;
      while (RESERVED.has(actual) || entry.fields.has(actual)) actual = key + ' (' + suffix++ + ')';
      entry.fields.set(actual, kdbxweb.ProtectedValue.fromString(sanitizeXmlText(extra[key])));
      setCustomData(entry, PROTECTED_KEY_PREFIX + key, actual);
      delete extra[key];
    }

    const now = new Date();
    setCustomData(entry, FIELD_ID, item.id);
    setCustomData(entry, FIELD_TYPE, item.type || 'password');
    setCustomData(entry, FIELD_FAVORITE, item.favorite ? '1' : '0');
    if (item.deleted) setCustomData(entry, FIELD_DELETED, '1');
    setCustomData(entry, FIELD_CREATED_AT, String(item.createdAt ?? now.getTime()));
    setCustomData(entry, FIELD_UPDATED_AT, String(item.updatedAt ?? now.getTime()));
    if (Object.keys(extra).length) setCustomData(entry, FIELD_DATA, JSON.stringify(extra));
    if (totpSecret.trim() && !/^steam:\/\//i.test(totpSecret)) {
      setCustomData(entry, FIELD_PV_OTP_SOURCE, FIELD_OTP);
    }

    const created = new Date(item.createdAt ?? now.getTime());
    const updated = new Date(item.updatedAt ?? now.getTime());
    entry.times.creationTime = created;
    entry.times.lastModTime = updated;
    entry.times.lastAccessTime = updated;
    entry.times.locationChanged = updated;

    // 保留源 KDBX 中同一条目的图片/附件二进制（kdbxweb 要求每个引用都来自当前 db 的二进制池），
    // 并应用 binaryOps（add 新图片/附件、remove 被删掉的图片/附件）
    const removeNames = new Set((ops && Array.isArray(ops.remove) ? ops.remove : []).map(String));
    const bins = sourceBinaries && sourceBinaries.get(item.id);
    if (bins && bins.size) {
      for (const [name, val] of bins) {
        if (removeNames.has(String(name))) continue;
        try {
          const withHash = await db.createBinary(val);
          entry.binaries.set(name, withHash);
        } catch (_) {}
      }
    }
    for (const add of (ops && Array.isArray(ops.add) ? ops.add : [])) {
      if (!add || !add.name) continue;
      try {
        const bytes = base64ToBytes(add.data || '');
        const withHash = await db.createBinary(bytes);
        entry.binaries.set(String(add.name), withHash);
      } catch (_) {}
    }
  }

  // ---------- 读取二进制（图片 / 附件） ----------

  function bytesToBase64(bytes) {
    const b = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
    let binary = '';
    const chunk = 0x8000;
    for (let i = 0; i < b.length; i += chunk) {
      binary += String.fromCharCode.apply(null, b.subarray(i, i + chunk));
    }
    return btoa(binary);
  }

  function base64ToBytes(b64) {
    const binary = atob(String(b64 || ''));
    const out = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
    return out;
  }

  /**
   * 读取 KDBX 里所有条目的二进制（笔记图片 img-* / 附件 att-*），返回 { itemId: { name: base64 } }。
   * 用于 popup 展示笔记图片与下载附件；内容不写进 vault，避免把 base64 带进 storage.session。
   */
  async function readBinaries(bytes, password) {
    const map = await collectBinaries(bytes, password);
    const out = {};
    for (const [itemId, bins] of map) {
      const obj = {};
      for (const [name, val] of bins) {
        try {
          let raw = val;
          // KDBX 受保护的二进制在 kdbxweb 里是 ProtectedValue（value 是 XOR 混淆字节），要用 getBinary() 还原明文
          if (raw && typeof raw === 'object' && typeof raw.getBinary === 'function') raw = raw.getBinary();
          else if (raw && typeof raw === 'object' && 'value' in raw && !(raw instanceof Uint8Array) && !(raw instanceof ArrayBuffer)) raw = raw.value;
          if (!raw) continue;
          obj[name] = bytesToBase64(raw);
        } catch (_) {}
      }
      if (Object.keys(obj).length) out[itemId] = obj;
    }
    return out;
  }

  function setCustomData(entry, key, value) {
    const map = entry.customData || (entry.customData = new Map());
    map.set(key, { value: String(value) });
  }

  function toOtpauth(secret, title) {
    if (root.PV && root.PV.totp) return root.PV.totp.toOtpauth(secret, title);
    const s = String(secret || '');
    if (/^otpauth:\/\//i.test(s)) return s;
    return 'otpauth://totp/' + encodeURIComponent(title || 'PassVault') +
      '?secret=' + s.replace(/\s+/g, '').toUpperCase();
  }

  // ---------- KDBX → Vault ----------

  // ---------- KDF 参数安全上限（防恶意 KDBX 卡死/吃满内存） ----------
  // 正常库：Argon2d/id M=64MB=67108864 字节(I=2~10)、KeePass PBKDF2 R=600000；攻击样本 Argon2 I=10^9 实测打开 >6s 不返回
  const KDF_LIMITS = { argon2Iterations: 200, argon2MemoryBytes: 512 * 1024 * 1024, argon2Parallelism: 16, rounds: 10_000_000 };

  function assertSafeKdf(input) {
    const bytes = input instanceof Uint8Array ? input : new Uint8Array(input || 0);
    if (bytes.length < 12) return;
    const dv = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    if (dv.getUint32(0, true) !== 0x9aa2d903) return;
    const sig2 = dv.getUint32(4, true);
    const major = dv.getUint16(10, true);
    if (sig2 === 0xb54bfb67 && major >= 4) {
      let pos = 12;
      while (pos + 5 <= bytes.length) {
        const id = bytes[pos];
        const size = dv.getUint32(pos + 1, true);
        const start = pos + 5;
        const end = start + size;
        if (end > bytes.length) return;
        if (id === 11) {
          checkVariantDict(bytes, dv, start, end);
          return;
        }
        if (id === 0) return;
        pos = end;
      }
      return;
    }
    // KDBX 3.x（含 3.1：与 KDBX4 同签名 0xb54bfb67 但 major=3）：头部字段 6 = TransformRounds（8 字节），
    // 字段 5 是 32 字节 TransformSeed——旧检查按字段 5 且只匹配 fb66/fb65 会漏掉 KDBX3.1 的 rounds 上限
    const isKdbx3 = sig2 === 0xb54bfb66 || sig2 === 0xb54bfb65 || (sig2 === 0xb54bfb67 && major >= 2 && major < 4);
    if (isKdbx3 && major >= 2) {
      let pos = 12;
      while (pos + 3 <= bytes.length) {
        const id = bytes[pos];
        const size = dv.getUint16(pos + 1, true);
        const start = pos + 3;
        const end = start + size;
        if (end > bytes.length) return;
        if (id === 6 && size >= 8) {
          const rounds = Number(dv.getBigUint64(start, true));
          if (rounds > KDF_LIMITS.rounds) {
            throw new Error('KDBX 的 KDF 参数超出安全上限（TransformRounds=' + rounds + '），已拒绝打开');
          }
          return;
        }
        if (id === 0) return;
        pos = end;
      }
    }
  }

  function checkVariantDict(bytes, dv, start, end) {
    let p = start + 2;
    while (p + 1 <= end) {
      const type = bytes[p];
      p += 1;
      if (type === 0) break;
      if (p + 4 > end) break;
      const keyLen = dv.getUint32(p, true);
      p += 4;
      const key = new TextDecoder().decode(bytes.subarray(p, p + keyLen));
      p += keyLen;
      if (p + 4 > end) break;
      const valLen = dv.getUint32(p, true);
      p += 4;
      const valStart = p;
      p += valLen;
      if (p > end) break;
      if (valLen === 8 && type === 5) {
        const v = Number(dv.getBigUint64(valStart, true));
        if (key === 'I' && v > KDF_LIMITS.argon2Iterations) throw new Error('KDBX 的 KDF 参数超出安全上限（Argon2 迭代 ' + v + '），已拒绝打开');
        if (key === 'M' && v > KDF_LIMITS.argon2MemoryBytes) throw new Error('KDBX 的 KDF 参数超出安全上限（Argon2 内存 ' + v + ' 字节），已拒绝打开');
        if (key === 'R' && v > KDF_LIMITS.rounds) throw new Error('KDBX 的 KDF 参数超出安全上限（PBKDF2 迭代 ' + v + '），已拒绝打开');
      }
      if (valLen === 4 && type === 4 && key === 'P') {
        const v = dv.getUint32(valStart, true);
        if (v > KDF_LIMITS.argon2Parallelism) throw new Error('KDBX 的 KDF 参数超出安全上限（Argon2 并行度 ' + v + '），已拒绝打开');
      }
    }
  }

  async function decode(bytes, password, binariesOut) {
    assertSafeKdf(bytes);
    ensureArgon2();
    const creds = new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(password));
    let db;
    try {
      db = await kdbxweb.Kdbx.load(bytes, creds);
    } catch (e) {
      throw mapLoadError(e);
    }
    if (binariesOut instanceof Map) {
      try {
        for (const [id, bins] of collectBinariesFromDb(db)) binariesOut.set(id, bins);
      } catch (_) {}
    }

    const meta = db.meta || {};
    const trashUuid = meta.recycleBinEnabled !== false && meta.recycleBinUuid
      ? String(meta.recycleBinUuid)
      : null;

    const items = [];
    const usedIds = new Set();
    const rootGroup = db.groups[0];
    if (!rootGroup) return { app: 'passvault', format: 1, rev: 1, updatedAt: Date.now(), items: [] };

    walk(rootGroup, false, null);

    function walk(group, inTrash, parentTrashAt) {
      const groupIsTrash = inTrash || (trashUuid && String(group.uuid) === trashUuid);
      // 对齐 Android KdbxVault.walk：进入回收站后，子组的 locationChanged 可代表整组删除时间
      let trashMovedAt = null;
      if (inTrash) {
        const gLoc = group.times && group.times.locationChanged ? group.times.locationChanged.getTime() : null;
        trashMovedAt = maxOrNull([parentTrashAt, gLoc]);
      }
      for (const entry of group.entries || []) {
        try {
          const item = entryToItem(entry, groupIsTrash, trashMovedAt);
          item.id = uniqueId(item.id, usedIds);
          items.push(item);
        } catch (_) {
          // 单条损坏不阻塞整体
        }
      }
      for (const child of group.groups || []) walk(child, groupIsTrash, trashMovedAt);
    }

    return { app: 'passvault', format: 1, rev: 1, updatedAt: Date.now(), items };
  }

  function customData(entry, key) {
    const item = entry.customData && entry.customData.get ? entry.customData.get(key) : null;
    if (item && item.value != null) return String(item.value);
    // 旧版把 PV_* 写在字符串字段
    return text(entry.fields.get(key));
  }

  // 对齐 Android String.toLongOrNull：仅十进制整数（可带 +/-），空/非整数/越界返回 null
  function toLongOrNull(raw) {
    if (raw == null) return null;
    const s = String(raw);
    if (!/^[+-]?\d+$/.test(s)) return null;
    const n = Number(s);
    if (!Number.isFinite(n) || n > 9223372036854775807 || n < -9223372036854775808) return null;
    return n;
  }

  // 对齐 Kotlin String.isBlank()（Char.isWhitespace || Char.isSpaceChar）：Zs/Zl/Zp + \t\n\v\f\r + U+001C-1F（不含 BOM）
  function kotlinBlank(s) {
    return /^[\t\n\u000B\f\r\u001C-\u001F\u0020\u00A0\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u3000]*$/.test(String(s == null ? '' : s));
  }

  function maxOrNull(list) {
    let m = null;
    for (const v of list) if (v != null && (m == null || v > m)) m = v;
    return m;
  }

  function entryToItem(entry, inTrash, trashMovedAt) {
    const title = text(entry.fields.get('Title'));
    const notes = text(entry.fields.get('Notes'));
    const password = text(entry.fields.get('Password'));

    const rawType = customData(entry, FIELD_TYPE) ||
      ((notes && !password && !entry.fields.get('UserName')) ? 'note' : 'password');
    const type = rawType === 'passkey' ? 'custom' : rawType;

    let extra = {};
    const rawData = customData(entry, FIELD_DATA);
    if (rawData) {
      try { extra = JSON.parse(rawData) || {}; } catch (_) { extra = {}; }
    }

    const fields = {
      username: text(entry.fields.get('UserName')),
      password,
      url: text(entry.fields.get('URL')),
    };

    if (type === 'note') {
      fields.content = notes;
      fields.isMarkdown = '1';
    } else if (notes) {
      fields.notes = notes;
    }

    const otp = text(entry.fields.get(FIELD_OTP));
    const legacyOtp = text(entry.fields.get(FIELD_TOTP));
    const hasPairedOtp = customData(entry, FIELD_PV_OTP_SOURCE) === FIELD_OTP;
    const totpField = hasPairedOtp ? otp : (otp || legacyOtp);
    if (totpField) {
      fields.totpSecret = otpauthToSecret(totpField);
    }

    for (const k of Object.keys(extra)) {
      if (k === DATA_NOTE_ORDER || k === DATA_ENTRIES) continue;
      if (extra[k] == null) continue;
      // 对齐 Android KdbxVault.parsePvData：值按 JS String(v) 转字符串（null 跳过）
      putOwn(fields, k, String(extra[k]));
    }

    // 只还原带映射的内置敏感字段
    for (const key of PROTECTED_TYPE_FIELDS[type] || []) {
      const actual = customData(entry, PROTECTED_KEY_PREFIX + key);
      if (actual && entry.fields.has(actual)) fields[key] = text(entry.fields.get(actual));
    }

    for (const k of Object.keys(fields)) {
      if (fields[k] == null || fields[k] === '') delete fields[k];
    }

    // 自定义字段（entries）
    const entries = [];
    for (const [key, value] of entry.fields) {
      if (RESERVED.has(key)) continue;
      if (isProtectedMapped(key, type, entry)) continue;
      entries.push({ key, value: text(value), secret: typeof value !== 'string' });
    }
    // 旧版 PassVault 把自定义字段存在 PV_Data._pvEntries（对齐 Android KdbxVault.legacyEntries）：
    // 与 KDBX 自定义字段同名时后者优先；key 空白判定走 JS trim
    const customKeys = new Set(entries.map((e) => e.key));
    for (const e of parseLegacyEntries(extra[DATA_ENTRIES])) {
      if (e.key.trim() && !customKeys.has(e.key)) entries.push(e);
    }

    // 对齐 Android KdbxVault.entryToItem：外部 KeePass 修改（lastModTime）或移入回收站（locationChanged）
    // 时取较大的 KDBX 时间，避免合并时外部修改输给旧的 PV_UpdatedAt；同秒外部变化 +1 区分编辑与删除的先后
    const markedDeleted = customData(entry, FIELD_DELETED) === '1';
    const passVaultUpdatedAt = toLongOrNull(customData(entry, FIELD_UPDATED_AT));
    const recycledAt = inTrash
      ? maxOrNull([entry.times && entry.times.locationChanged ? entry.times.locationChanged.getTime() : null, trashMovedAt])
      : null;
    const kdbxUpdatedAt = maxOrNull([entry.times && entry.times.lastModTime ? entry.times.lastModTime.getTime() : null, recycledAt]);
    const externalOtpChange = hasPairedOtp && (kotlinBlank(otp) || (!kotlinBlank(legacyOtp) && otp !== legacyOtp));
    const externalTrashMove = inTrash && !markedDeleted && recycledAt != null;
    let updatedAt;
    if (passVaultUpdatedAt == null) {
      updatedAt = kdbxUpdatedAt != null ? kdbxUpdatedAt : Date.now();
    } else if (kdbxUpdatedAt != null && kdbxUpdatedAt > passVaultUpdatedAt) {
      updatedAt = kdbxUpdatedAt;
    } else if ((externalOtpChange || externalTrashMove) && kdbxUpdatedAt != null &&
      Math.floor(kdbxUpdatedAt / 1000) === Math.floor(passVaultUpdatedAt / 1000) &&
      passVaultUpdatedAt < 9223372036854775807) {
      updatedAt = passVaultUpdatedAt + 1;
    } else {
      updatedAt = passVaultUpdatedAt;
    }
    const createdAtRaw = toLongOrNull(customData(entry, FIELD_CREATED_AT));
    const createdAt = createdAtRaw != null
      ? createdAtRaw
      : (entry.times && entry.times.creationTime ? entry.times.creationTime.getTime() : Date.now());

    const item = {
      id: entryId(entry),
      type,
      title: title || '未命名',
      favorite: customData(entry, FIELD_FAVORITE) === '1',
      tags: Array.isArray(entry.tags) ? entry.tags.slice() : [],
      deleted: markedDeleted || !!inTrash,
      createdAt,
      updatedAt,
      fields,
      entries,
    };

    const noteOrder = extra[DATA_NOTE_ORDER];
    if (noteOrder != null && noteOrder !== '') {
      const n = Number(noteOrder);
      if (Number.isFinite(n)) item.noteOrder = n;
    }
    return item;
  }

  /** 重复 UUID 的条目（异常/手工构造的 KDBX）不能互相覆盖：后出现的按 #2、#3 顺序拿确定性新 id（两端一致、重复导入幂等） */
  function uniqueId(base, used) {
    if (!used.has(base)) {
      used.add(base);
      return base;
    }
    let n = 2;
    while (used.has(base + '#' + n)) n++;
    const id = base + '#' + n;
    used.add(id);
    return id;
  }

  /**
   * 外部 KDBX 条目 id：PV_Id 非空白用 PV_Id，否则用小写 hex UUID。
   * 对齐 Android KdbxVault.entryToItem：`pv(FIELD_ID).ifBlank { entry.uuid.toString() }`（Kotlin isBlank，不含 BOM）。
   * decode 与二进制映射（collectBinariesFromDb）必须共用这一规则，否则无 PV_Id 条目的图片/附件取不到、重编码丢失。
   */
  function entryId(entry) {
    const raw = customData(entry, FIELD_ID);
    if (raw && !kotlinBlank(raw)) return raw;
    return entryUuidHex(entry);
  }

  /** 外部 KDBX 条目 UUID → 小写 hex 文本，与 Android 端 UUID.toString() 一致（旧版用 base64 导致跨端 id 不一致） */
  function entryUuidHex(entry) {
    try {
      if (entry && entry.uuid && entry.uuid.bytes) return uuidBytesToText(entry.uuid.bytes);
    } catch (_) {}
    return String((entry && entry.uuid) || '');
  }

  function isProtectedMapped(key, type, entry) {
    for (const k of PROTECTED_TYPE_FIELDS[type] || []) {
      if (customData(entry, PROTECTED_KEY_PREFIX + k) === key) return true;
    }
    return false;
  }

  /**
   * 旧版 PV_Data._pvEntries 解析（对齐 Android `json.decodeFromString<List<FieldEntry>>`）：
   * 非数组 / 元素非对象 / key、value 非字符串 / secret 存在且非布尔 → 整段作废；
   * 缺失字段取默认值（key/value ""、secret false）。
   */
  function parseLegacyEntries(raw) {
    if (raw == null || raw === '') return [];
    let arr;
    try { arr = JSON.parse(raw); } catch (_) { return []; }
    if (!Array.isArray(arr)) return [];
    const out = [];
    for (const e of arr) {
      if (!e || typeof e !== 'object' || Array.isArray(e)) return [];
      const key = e.key === undefined ? '' : e.key;
      const value = e.value === undefined ? '' : e.value;
      const secret = e.secret === undefined ? false : e.secret;
      if (typeof key !== 'string' || typeof value !== 'string' || typeof secret !== 'boolean') return [];
      out.push({ key, value, secret });
    }
    return out;
  }

  function otpauthToSecret(raw) {
    if (root.PV && root.PV.totp) return root.PV.totp.otpauthToSecret(raw);
    const t = String(raw || '').trim();
    if (/^steam:\/\//i.test(t)) return t;
    if (!/^otpauth:\/\//i.test(t)) return t;
    const m = /[?&]secret=([^&]+)/i.exec(t);
    const secret = m ? decodeURIComponent(m[1]).replace(/\s+/g, '') : '';
    if (!secret) return '';
    const steam = /[?&]issuer=steam(?:&|$)/i.test(t) || /^otpauth:\/\/[^/]*\/[^?]*steam/i.test(t);
    return steam ? 'steam://' + secret : secret;
  }

  const api = {
    FIELD_ID, FIELD_TYPE, FIELD_FAVORITE, FIELD_CREATED_AT, FIELD_UPDATED_AT,
    FIELD_DATA, FIELD_DELETED, ROOT_GROUP, TRASH_GROUP,
    encode, decode, readBinaries, uuidForItemId, ensureArgon2, bytesToBase64, base64ToBytes,
  };

  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).kdbx = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
