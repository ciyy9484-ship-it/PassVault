/**
 * 多格式导入导出：移植自 Android 端 Interop.kt（Bitwarden JSON / Bitwarden CSV）。
 * 格式与 Android 端保持一致，两端导出的备份可以互相导入。
 */
(function (root) {
  'use strict';

  const BW_MAPPED_FIELDS = new Set([
    'username', 'password', 'url', 'notes', 'content', 'totpSecret',
    'atts', 'isMarkdown', 'bwId', 'bwDirty', 'bwDeleted', 'bwFolderId', 'conflictOf', 'history', '_pvNoteOrder',
  ]);
  const BW_SECRET_FIELDS = new Set(['cardNumber', 'cvv', 'pin', 'accountNumber', 'documentNumber', 'key']);
  const CSV_HEADER = ['folder', 'favorite', 'type', 'name', 'notes', 'fields', 'reprompt', 'login_uri', 'login_username', 'login_password', 'login_totp'];
  const CSV_FIELD_MARKER = '~PVCSV1~';

  function totp() {
    return (root.PV && root.PV.totp) || null;
  }

  function totpToOtpauth(secret, title) {
    const s = String(secret || '');
    if (/^otpauth:\/\//i.test(s)) return s;
    const t = totp();
    if (t && t.toOtpauth) return t.toOtpauth(s, title || 'PassVault');
    return 'otpauth://totp/' + encodeURIComponent(title || 'PassVault') + '?secret=' + s.replace(/\s+/g, '').toUpperCase();
  }

  function otpauthToSecret(v) {
    const t = String(v || '').trim();
    if (/^steam:\/\//i.test(t)) return t.replace(/\s+/g, '');
    if (!/^otpauth:\/\//i.test(t)) return t;
    const tt = totp();
    if (tt && tt.otpauthToSecret) return tt.otpauthToSecret(t);
    const m = /[?&]secret=([^&]+)/i.exec(t);
    const secret = m ? decodeURIComponent(m[1]).replace(/\s+/g, '') : '';
    if (!secret) return '';
    const steam = /[?&]issuer=steam(?:&|$)/i.test(t) || /^otpauth:\/\/[^/]*\/[^?]*steam/i.test(t);
    return steam ? 'steam://' + secret : secret;
  }

  /** 条目自带 entries + 未映射的 fields（JSON/CSV 共用） */
  function exportFieldEntries(item) {
    const f = (item && item.fields) || {};
    const extra = Object.keys(f)
      .filter((k) => !BW_MAPPED_FIELDS.has(k))
      .filter((k) => f[k] != null && String(f[k]).trim() !== '')
      .map((k) => ({ key: k, value: String(f[k]), secret: BW_SECRET_FIELDS.has(k) }));
    return (item.entries || []).map((e) => ({ key: e.key, value: e.value, secret: !!e.secret })).concat(extra);
  }

  function iso(ms) {
    if (!(ms > 0)) return null;
    try {
      return new Date(ms).toISOString();
    } catch (_) {
      return null;
    }
  }

  // 与 Android 端 parseIsoMillis 口径一致（OffsetDateTime / Instant）：只接受带显式时区的 ISO 8601 日期时间。
  // 无时区/仅日期/非 ISO 写法（Date.parse 能宽松解析）一律当作没有时间戳，避免同一份 JSON
  // 两端导入出不同时间戳，也避免无时区字符串随本机时区漂移。
  // 逐项镜像 java.time（OffsetDateTime.parse / Instant.parse，即 Android 端 parseIsoMillis）：
  // 大写/小写 T/Z 均可、24:00:00 视为次日 00:00（必须带秒且小数只能为 0）、偏移只收 +HH / +HH:MM（不收 +HHMM）、范围 ±18:00。
  const ISO_TZ_RE = /^(\d{4})-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])[Tt](?:(?:[01]\d|2[0-3]):[0-5]\d(?::[0-5]\d(?:\.\d{1,9})?)?|24:00:00(?:\.0{1,9})?)(?:[Zz]|[+-](?:(?:0\d|1[0-7])(?::[0-5]\d)?|18(?::00)?))$/;

  function parseIsoMillis(s) {
    const text = s == null ? '' : String(s);
    if (!ISO_TZ_RE.test(text)) return 0;
    const parts = text.slice(0, 10).split('-').map(Number);
    const check = new Date(Date.UTC(2000, parts[1] - 1, parts[2]));
    check.setUTCFullYear(parts[0]);
    if (check.getUTCFullYear() !== parts[0] || check.getUTCMonth() !== parts[1] - 1 || check.getUTCDate() !== parts[2]) return 0;
    const t = Date.parse(text.replace(/([+-]\d{2})$/, '$1:00'));
    return Number.isFinite(t) ? t : 0;
  }

  // ---------- Bitwarden JSON ----------

  function exportBitwardenJson(vault) {
    const items = (vault && vault.items) || [];
    const folderNames = [];
    for (const it of items) {
      const t = (it.tags || [])[0];
      if (t && !folderNames.includes(t)) folderNames.push(t);
    }
    const folders = folderNames.map((name) => ({ id: name, name }));
    const bwItems = items.filter((it) => !it.deleted).map((item) => {
      const f = item.fields || {};
      const folderId = (item.tags || [])[0] || null;
      const creationDate = iso(item.createdAt);
      const revisionDate = iso(item.updatedAt);
      const fields = exportFieldEntries(item).map((fe) => ({ name: fe.key, value: fe.value, type: fe.secret ? 1 : 0 }));
      if (item.type === 'note') {
        return {
          id: item.id,
          folderId,
          type: 2,
          name: item.title,
          notes: f.content || '',
          favorite: !!item.favorite,
          secureNote: { type: 0 },
          fields: fields.length ? fields : null,
          creationDate,
          revisionDate,
        };
      }
      return {
        id: item.id,
        folderId,
        type: 1,
        name: item.title,
        notes: f.notes || null,
        favorite: !!item.favorite,
        login: {
          username: f.username || null,
          password: f.password || null,
          totp: f.totpSecret && String(f.totpSecret).trim() ? totpToOtpauth(f.totpSecret, item.title) : null,
          uris: f.url && String(f.url).trim() ? [{ uri: f.url }] : null,
        },
        fields: fields.length ? fields : null,
        creationDate,
        revisionDate,
      };
    });
    return JSON.stringify({ encrypted: false, folders, items: bwItems }, null, 2);
  }

  function opt(obj, key) {
    if (!obj || typeof obj !== 'object') return '';
    const v = obj[key];
    // null / 对象 / 数组都不是文本字段：与 Android 端一致按空值忽略，不能因一个字段类型不对丢掉整条
    if (v == null || typeof v === 'object') return '';
    return String(v);
  }

  function addEntry(item, key, value, secret) {
    if (value != null && String(value).trim() !== '') item.entries.push({ key, value: String(value), secret: !!secret });
  }

  function parseBwJsonItem(obj, folderNames) {
    const type = opt(obj, 'type') || '1';
    const name = opt(obj, 'name');
    if (!name.trim()) return null;
    const notes = opt(obj, 'notes');
    const favorite = opt(obj, 'favorite') === 'true' || obj.favorite === true;
    const rawId = opt(obj, 'id');
    // 空白 id 与 Android ifBlank 一致生成 UUID，不把纯空白当条目 id
    const id = rawId.trim() ? rawId : crypto.randomUUID();
    const item = {
      id,
      type: 'password',
      title: name,
      favorite,
      tags: [],
      deleted: false,
      createdAt: 0,
      updatedAt: 0,
      fields: {},
      entries: [],
    };
    const folderId = opt(obj, 'folderId');
    if (folderId && folderNames.has(folderId)) item.tags = [folderNames.get(folderId)];
    if (type === '2') {
      item.type = 'note';
      item.fields.content = notes;
      item.fields.isMarkdown = '1';
    } else if (type === '3') {
      item.type = 'custom';
      const card = obj.card && typeof obj.card === 'object' ? obj.card : {};
      addEntry(item, '持卡人', opt(card, 'cardholderName'), false);
      addEntry(item, '卡组织', opt(card, 'brand'), false);
      addEntry(item, '卡号', opt(card, 'number'), true);
      const exp = [opt(card, 'expYear'), opt(card, 'expMonth')].filter((x) => x.trim());
      if (exp.length) addEntry(item, '有效期', exp.join('/'), false);
      addEntry(item, '安全码', opt(card, 'code'), true);
      if (notes.trim()) item.fields.notes = notes;
    } else if (type === '4') {
      item.type = 'custom';
      const idn = obj.identity && typeof obj.identity === 'object' ? obj.identity : {};
      const full = (opt(idn, 'firstName') + ' ' + opt(idn, 'lastName')).trim();
      addEntry(item, '姓名', full, false);
      addEntry(item, '邮箱', opt(idn, 'email'), false);
      addEntry(item, '电话', opt(idn, 'phone'), false);
      addEntry(item, '公司', opt(idn, 'company'), false);
      const addr = ['address1', 'address2', 'address3', 'city', 'state', 'postalCode', 'country']
        .map((k) => opt(idn, k))
        .filter((x) => x.trim())
        .join(' ');
      addEntry(item, '地址', addr, false);
      addEntry(item, '证件号', opt(idn, 'ssn'), true);
      addEntry(item, '护照号', opt(idn, 'passportNumber'), true);
      addEntry(item, '执照号', opt(idn, 'licenseNumber'), true);
      if (notes.trim()) item.fields.notes = notes;
    } else {
      item.type = 'password';
      const login = obj.login && typeof obj.login === 'object' ? obj.login : null;
      if (login) {
        item.fields.username = opt(login, 'username');
        item.fields.password = opt(login, 'password');
        const t = opt(login, 'totp');
        if (t.trim()) item.fields.totpSecret = otpauthToSecret(t);
        const uris = Array.isArray(login.uris) ? login.uris : [];
        if (uris.length && uris[0] && typeof uris[0] === 'object') item.fields.url = opt(uris[0], 'uri');
      }
      if (notes.trim()) item.fields.notes = notes;
    }
    const fields = Array.isArray(obj.fields) ? obj.fields : [];
    for (const f of fields) {
      if (!f || typeof f !== 'object') continue;
      // Bitwarden 官方 JSON 用 name；兼容旧版 PassVault 导出的 key
      const key = opt(f, 'name') || opt(f, 'key');
      if (key.trim()) item.entries.push({ key, value: opt(f, 'value'), secret: opt(f, 'type') === '1' });
    }
    for (const k of Object.keys(item.fields)) {
      // 与 Android isNullOrBlank 一致：纯空白字段同样不留在模型里（否则跨端指纹/导出不同）
      if (item.fields[k] == null || String(item.fields[k]).trim() === '') delete item.fields[k];
    }
    item.createdAt = parseIsoMillis(opt(obj, 'creationDate'));
    item.updatedAt = parseIsoMillis(opt(obj, 'revisionDate'));
    return item;
  }

  /** 导入 Bitwarden JSON → { items, skipped }；加密导出抛异常（与 Android 一致） */
  function importBitwardenJson(text) {
    const root = JSON.parse(String(text || '').replace(/^\uFEFF/, ''));
    if (!root || typeof root !== 'object' || Array.isArray(root)) throw new Error('不是有效的 Bitwarden JSON');
    if (root.encrypted === true || root.encrypted === 'true') {
      throw new Error('这是 Bitwarden 加密导出（encrypted=true），请改为导出明文 JSON 再导入');
    }
    const folderNames = new Map();
    if (Array.isArray(root.folders)) {
      for (const f of root.folders) {
        if (!f || typeof f !== 'object') continue;
        const id = opt(f, 'id');
        const name = opt(f, 'name');
        if (id && name) folderNames.set(id, name);
      }
    }
    const itemsEl = Array.isArray(root.items) ? root.items : [];
    const items = [];
    let skipped = 0;
    for (const el of itemsEl) {
      try {
        if (!el || typeof el !== 'object') {
          skipped++;
          continue;
        }
        const item = parseBwJsonItem(el, folderNames);
        if (item) items.push(item);
        else skipped++;
      } catch (_) {
        skipped++;
      }
    }
    return { items, skipped };
  }

  // ---------- Bitwarden CSV ----------

  function csvEscape(v) {
    // parseCsv 会把所有 \r 归一成 \n；导出时先归一，裸 \r 不会破坏行结构
    const raw = String(v == null ? '' : v).replace(/\r\n/g, '\n').replace(/\r/g, '\n');
    const s = raw.length && '=+-@'.includes(raw[0]) ? "'" + raw : raw;
    if (s.includes(',') || s.includes('"') || s.includes('\n')) return '"' + s.replace(/"/g, '""') + '"';
    return s;
  }

  function unescapeFormula(v) {
    const s = String(v == null ? '' : v);
    return s.length >= 2 && s[0] === "'" && '=+-@'.includes(s[1]) ? s.slice(1) : s;
  }

  function parseCsv(text) {
    const rows = [];
    let cur = [];
    let field = '';
    let inQuotes = false;
    const s = String(text || '').replace(/\r\n/g, '\n').replace(/\r/g, '\n');
    for (let i = 0; i < s.length; i++) {
      const c = s[i];
      if (inQuotes) {
        if (c === '"') {
          if (i + 1 < s.length && s[i + 1] === '"') {
            field += '"';
            i++;
          } else inQuotes = false;
        } else field += c;
      } else if (c === '"' && field === '') {
        // 只有字段开头的引号才是引用包裹；未加引号字段中间的裸引号按字面保留（RFC 4180）
        inQuotes = true;
      } else if (c === ',') {
        cur.push(field);
        field = '';
      } else if (c === '\n') {
        cur.push(field);
        field = '';
        if (cur.some((x) => x.trim())) rows.push(cur);
        cur = [];
      } else field += c;
    }
    if (field || cur.length) {
      cur.push(field);
      if (cur.some((x) => x.trim())) rows.push(cur);
    }
    return rows;
  }

  function b64urlEncode(text) {
    const bytes = new TextEncoder().encode(text);
    let bin = '';
    for (const b of bytes) bin += String.fromCharCode(b);
    return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  }

  function b64urlDecode(text) {
    const s = String(text || '').replace(/-/g, '+').replace(/_/g, '/');
    const bin = atob(s + '='.repeat((4 - (s.length % 4)) % 4));
    const bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
    return new TextDecoder().decode(bytes);
  }

  /** 字段列编码：简单字段用 `key: value`，含换行/歧义/保留标记的用 ~PVCSV1~<base64url> 完整保留 */
  function encodeCsvFields(entries) {
    return (entries || [])
      .filter((e) => e && e.key && String(e.key).trim())
      .map((entry) => {
        const key = String(entry.key);
        const value = String(entry.value == null ? '' : entry.value);
        const ambiguous =
          unescapeFormula(key) !== key || key !== key.trim() || key.includes(': ') || /[\r\n]/.test(key) ||
          value.includes(': ') || /[\r\n]/.test(value) || key.startsWith(CSV_FIELD_MARKER) || value.startsWith(CSV_FIELD_MARKER);
        if (ambiguous) return CSV_FIELD_MARKER + b64urlEncode(key.length + ':' + key + value);
        return key + ': ' + value;
      })
      .join('\n');
  }

  function decodeCsvField(line) {
    if (!line.startsWith(CSV_FIELD_MARKER) || line.includes(':')) return null;
    let text;
    try {
      text = b64urlDecode(line.slice(CSV_FIELD_MARKER.length));
    } catch (_) {
      return null;
    }
    const sep = text.indexOf(':');
    if (sep < 1 || sep > 10) return null;
    const length = Number(text.slice(0, sep));
    const start = sep + 1;
    if (!Number.isInteger(length) || length < 1 || length > text.length - start) return null;
    const key = text.slice(start, start + length);
    const value = text.slice(start + length);
    if (!key.trim()) return null;
    if (encodeCsvFields([{ key, value }]) !== line) return null;
    return { key, value };
  }

  function parseCsvFields(raw) {
    if (!raw || !String(raw).trim()) return [];
    const out = [];
    for (const line of String(raw).split('\n')) {
      const decoded = decodeCsvField(line);
      if (decoded) {
        out.push(decoded);
        continue;
      }
      const i = line.lastIndexOf(': ');
      if (i <= 0) continue;
      const key = line.slice(0, i).trim();
      if (key) out.push({ key, value: line.slice(i + 2) });
    }
    return out;
  }

  function fav(f) {
    return f ? '1' : '0';
  }

  function exportCsv(vault) {
    const lines = [CSV_HEADER.join(',')];
    for (const item of ((vault && vault.items) || []).filter((it) => !it.deleted)) {
      const f = item.fields || {};
      const fieldsCol = encodeCsvFields(exportFieldEntries(item));
      let row;
      if (item.type === 'note') {
        row = [(item.tags || [])[0] || '', fav(item.favorite), 'note', item.title, f.content || '', fieldsCol, '0', '', '', '', ''];
      } else {
        row = [
          (item.tags || [])[0] || '',
          fav(item.favorite),
          'login',
          item.title,
          f.notes || '',
          fieldsCol,
          '0',
          f.url || '',
          f.username || '',
          f.password || '',
          f.totpSecret && String(f.totpSecret).trim() ? totpToOtpauth(f.totpSecret, item.title) : '',
        ];
      }
      lines.push(row.map(csvEscape).join(','));
    }
    return lines.join('\n') + '\n';
  }

  function importCsv(text) {
    const rows = parseCsv(String(text || '').replace(/^\uFEFF/, ''));
    if (!rows.length) return [];
    const header = rows[0].map((h) => String(h).trim().toLowerCase());
    const col = (row, names) => {
      for (const name of names) {
        const i = header.indexOf(name);
        if (i >= 0 && i < row.length) return unescapeFormula(row[i]);
      }
      return '';
    };
    const out = [];
    for (const row of rows.slice(1)) {
      const name = col(row, ['name']);
      if (!name.trim()) continue;
      const type = (col(row, ['type']) || 'login').toLowerCase();
      const item = {
        id: crypto.randomUUID(),
        type: 'password',
        title: name,
        favorite: col(row, ['favorite']) === 'true' || col(row, ['favorite']) === '1',
        tags: [],
        deleted: false,
        createdAt: 0,
        updatedAt: 0,
        fields: {},
        entries: [],
      };
      const folder = col(row, ['folder']);
      if (folder.trim()) item.tags = [folder];
      if (type === 'note') {
        item.type = 'note';
        item.fields.content = col(row, ['notes']);
        item.fields.isMarkdown = '1';
      } else if (type === 'card' || type === 'identity') {
        item.type = 'custom';
        const notes = col(row, ['notes']);
        if (notes.trim()) item.fields.notes = notes;
      } else {
        item.type = 'password';
        item.fields.url = col(row, ['login_uri', 'url']);
        item.fields.username = col(row, ['login_username', 'username']);
        item.fields.password = col(row, ['login_password', 'password']);
        const t = col(row, ['login_totp']);
        if (t.trim()) item.fields.totpSecret = otpauthToSecret(t);
        const notes = col(row, ['notes', 'note']);
        if (notes.trim()) item.fields.notes = notes;
      }
      for (const k of Object.keys(item.fields)) {
        if (item.fields[k] == null || String(item.fields[k]).trim() === '') delete item.fields[k];
      }
      for (const fe of parseCsvFields(col(row, ['fields']))) {
        item.entries.push({ key: fe.key, value: fe.value, secret: false });
      }
      out.push(item);
    }
    return out;
  }

  // ---------- 格式探测（对齐 Android Interop.looksLikeJson / looksLikeCsv） ----------

  function looksLikeJson(bytes) {
    try {
      const s = typeof bytes === 'string' ? bytes : new TextDecoder().decode(bytes.slice(0, 4096));
      const t = s.replace(/^\uFEFF/, '').trimStart();
      return t.startsWith('{') && t.includes('"items"') && t.includes('"name"');
    } catch (_) {
      return false;
    }
  }

  function looksLikeCsv(bytes) {
    try {
      const s = typeof bytes === 'string' ? bytes : new TextDecoder().decode(bytes.slice(0, 4096));
      const head = s.replace(/^\uFEFF/, '').trimStart().split('\n')[0].toLowerCase();
      return head.startsWith('folder,favorite') || head.includes('login_username') || (head.includes('name') && head.includes('url') && head.includes('username'));
    } catch (_) {
      return false;
    }
  }

  const api = {
    CSV_HEADER,
    exportFieldEntries,
    exportBitwardenJson,
    importBitwardenJson,
    exportCsv,
    importCsv,
    parseCsv,
    parseCsvFields,
    encodeCsvFields,
    looksLikeJson,
    looksLikeCsv,
    totpToOtpauth,
    otpauthToSecret,
  };

  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).interop = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
