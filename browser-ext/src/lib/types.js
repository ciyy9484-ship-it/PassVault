/**
 * 条目类型、字段定义、摘要与排序规则：移植自 Android 端 TypeDefs / itemSummary / previewLines /
 * NoteSort / PasswordSort / moveNote（Models.kt、Ui.kt、HomeScreen.kt）。
 *
 * 两端共用同一份 KDBX 数据，字段名与摘要/排序规则必须与 Android 端保持一致。
 */
(function (root) {
  'use strict';

  const TYPE_DEFS = [
    { type: 'password', label: '密码', emoji: '🔑', color: '#3482FF' },
    { type: 'card', label: '银行卡', emoji: '💳', color: '#1677C8' },
    { type: 'bank', label: '银行账户', emoji: '🏦', color: '#1B8A70' },
    { type: 'identity', label: '证件', emoji: '🪪', color: '#8B5CF6' },
    { type: 'panel', label: '面板', emoji: '🖥️', color: '#34C759' },
    { type: 'vps', label: 'VPS', emoji: '🖧', color: '#AF52DE' },
    { type: 'domain', label: '域名', emoji: '🌐', color: '#FF9500' },
    { type: 'cert', label: '证书', emoji: '🛡️', color: '#5856D6' },
    { type: 'note', label: '笔记', emoji: '📝', color: '#8E8E93' },
    { type: 'custom', label: '自定义', emoji: '📦', color: '#FF2D55' },
  ];

  const PASSWORD_TYPES = ['password', 'card', 'bank', 'identity'];
  const NOTES_TYPES = ['panel', 'vps', 'domain', 'cert', 'note', 'custom'];
  const CAT_LABEL = { all: '全部', panel: '面板', vps: 'VPS', domain: '域名', cert: '证书', note: '笔记', custom: '自定义' };

  /** 编辑页字段定义（对齐 EditScreen.kt typeFields；custom 类型用自定义字段 entries） */
  const TYPE_FIELDS = {
    password: [
      { key: 'username', label: '用户名 / 邮箱', kind: 'TEXT' },
      { key: 'password', label: '密码', kind: 'PASSWORD' },
      { key: 'totpSecret', label: '2FA 密钥（TOTP Base32，如 JBSWY3DPEHPK3PXP）', kind: 'TEXT' },
      { key: 'url', label: '网址', kind: 'TEXT' },
      { key: 'notes', label: '备注', kind: 'MULTILINE' },
    ],
    card: [
      { key: 'bank', label: '发卡银行', kind: 'TEXT' },
      { key: 'cardNumber', label: '卡号', kind: 'SECRET' },
      { key: 'cardholder', label: '持卡人', kind: 'TEXT' },
      { key: 'expiry', label: '有效期（MM/YY）', kind: 'TEXT' },
      { key: 'cvv', label: '安全码（CVV）', kind: 'SECRET' },
      { key: 'pin', label: '取款密码', kind: 'SECRET' },
      { key: 'notes', label: '备注', kind: 'MULTILINE' },
    ],
    bank: [
      { key: 'bank', label: '银行', kind: 'TEXT' },
      { key: 'accountName', label: '账户名称', kind: 'TEXT' },
      { key: 'accountNumber', label: '账号', kind: 'SECRET' },
      { key: 'branch', label: '开户网点', kind: 'TEXT' },
      { key: 'notes', label: '备注', kind: 'MULTILINE' },
    ],
    identity: [
      { key: 'documentType', label: '证件类型', kind: 'TEXT' },
      { key: 'fullName', label: '姓名', kind: 'TEXT' },
      { key: 'documentNumber', label: '证件号码', kind: 'SECRET' },
      { key: 'issuedBy', label: '签发机构', kind: 'TEXT' },
      { key: 'expiresAt', label: '有效期至', kind: 'DATE' },
      { key: 'notes', label: '备注', kind: 'MULTILINE' },
    ],
    panel: [
      { key: 'url', label: '面板地址', kind: 'TEXT' },
      { key: 'username', label: '用户名', kind: 'TEXT' },
      { key: 'password', label: '密码', kind: 'PASSWORD' },
      { key: 'totpSecret', label: '2FA 密钥（TOTP Base32）', kind: 'TEXT' },
      { key: 'notes', label: '备注', kind: 'MULTILINE' },
    ],
    vps: [
      { key: 'host', label: 'IP / 主机名', kind: 'TEXT' },
      { key: 'port', label: 'SSH 端口', kind: 'TEXT' },
      { key: 'username', label: '用户名', kind: 'TEXT' },
      { key: 'password', label: '密码', kind: 'PASSWORD' },
      { key: 'key', label: 'SSH 私钥', kind: 'MULTILINE' },
      { key: 'provider', label: '服务商', kind: 'TEXT' },
      { key: 'expiresAt', label: '到期日期（YYYY-MM-DD）', kind: 'DATE' },
      { key: 'notes', label: '备注', kind: 'MULTILINE' },
    ],
    domain: [
      { key: 'domain', label: '域名', kind: 'TEXT' },
      { key: 'registrar', label: '注册商', kind: 'TEXT' },
      { key: 'expiresAt', label: '到期日期（YYYY-MM-DD）', kind: 'DATE' },
      { key: 'dnsProvider', label: 'DNS 服务商', kind: 'TEXT' },
      { key: 'notes', label: '备注', kind: 'MULTILINE' },
    ],
    cert: [
      { key: 'domain', label: '证书域名', kind: 'TEXT' },
      { key: 'issuer', label: '签发机构', kind: 'TEXT' },
      { key: 'expiresAt', label: '到期日期（YYYY-MM-DD）', kind: 'DATE' },
      { key: 'notes', label: '备注', kind: 'MULTILINE' },
    ],
    note: [],
    custom: [],
  };

  const RESERVED_FIELDS = new Set([
    'Title', 'UserName', 'Password', 'URL', 'Notes', 'otp', 'TOTP',
    'PV_Id', 'PV_Type', 'PV_Favorite', 'PV_CreatedAt', 'PV_UpdatedAt', 'PV_Data', 'PV_Deleted', 'PV_OtpSource',
  ]);

  function typeDef(type) {
    return TYPE_DEFS.find((t) => t.type === type) || TYPE_DEFS[TYPE_DEFS.length - 1];
  }

  function isReservedField(key) {
    return RESERVED_FIELDS.has(String(key || ''));
  }

  /**
   * 自定义字段保存前校验（对齐 Android Models.kt validateEntries，共享向量 interop/entries-validate-cases.json）：
   * 完全空白行忽略；空白 key 报错；保留字段名报错；重名报错；通过返回 null。
   */
  function validateEntries(entries) {
    const isBlank = (s) => s == null || String(s).trim() === '';
    const filled = (Array.isArray(entries) ? entries : []).filter((e) => !(isBlank(e && e.key) && isBlank(e && e.value)));
    const keys = new Set();
    for (const e of filled) {
      const key = e && e.key != null ? String(e.key) : '';
      if (isBlank(key)) return '请填写自定义字段名称';
      if (isReservedField(key)) return '「' + key + '」是保留字段，请换个名称';
      if (keys.has(key)) return '自定义字段「' + key + '」重名，请修改';
      keys.add(key);
    }
    return null;
  }

  /**
   * 删除确认等弹窗显示的标题（对齐 Android Ui.dialogTitle，共享向量 interop/dialog-title-cases.json）：
   * 空回退「未命名」，超过 max（默认 40）截断加省略号，避免超长标题撑爆对话框把按钮挤出屏幕。
   */
  function dialogTitle(raw, max = 40) {
    const s = raw == null || String(raw) === '' ? '未命名' : String(raw);
    return s.length > max ? s.slice(0, max) + '…' : s;
  }

  function maskedLastFour(value) {
    const number = String(value == null ? '' : value).replace(/[^0-9A-Za-z]/g, '');
    if (!number) return '';
    return number.length <= 4 ? '••••' : '•••• ' + number.slice(-4);
  }

  /** 列表副标题（对齐 Android itemSummary） */
  function itemSummary(item) {
    const f = (item && item.fields) || {};
    const join = (parts) => parts.filter((p) => p && String(p).trim()).join(' · ');
    switch (item.type) {
      case 'password':
        return String(f.username || '').trim() || f.url || '';
      case 'card':
        return join([f.bank, maskedLastFour(f.cardNumber)]);
      case 'bank':
        return join([f.bank, f.accountName]);
      case 'identity':
        return join([f.documentType, f.fullName]);
      case 'panel':
        return String(f.url || '').trim() || f.username || '';
      case 'vps':
        return join([f.host, f.provider, f.expiresAt ? '到期 ' + f.expiresAt : '']);
      case 'domain':
        return join([f.domain, f.registrar, f.expiresAt ? '到期 ' + f.expiresAt : '']);
      case 'cert':
        return join([f.domain, f.issuer, f.expiresAt ? '到期 ' + f.expiresAt : '']);
      case 'note':
        return String(f.content || '').slice(0, 60);
      case 'custom':
        return (item.entries || []).map((e) => e.key).filter(Boolean).join(' / ');
      default:
        return Object.values(f).join(' · ').slice(0, 60);
    }
  }

  function mdPlain(s) {
    if (root.PV && root.PV.md && root.PV.md.plain) return root.PV.md.plain(s);
    return String(s || '');
  }

  /** 笔记页卡片上的字段预览行（对齐 Android previewLines；密码只显示掩码，不摊明文） */
  function previewLines(item) {
    const f = (item && item.fields) || {};
    const cut = (v) => (String(v).length > 26 ? String(v).slice(0, 26) + '…' : String(v));
    const line = (label, value) => {
      const v = String(value == null ? '' : value);
      if (!v.trim()) return null;
      return label + ': ' + cut(v);
    };
    switch (item.type) {
      case 'password':
        return [line('用户名', f.username), f.password ? '密码: ••••••' : null, line('网址', f.url)].filter(Boolean);
      case 'card':
        return [line('银行', f.bank), line('卡号', maskedLastFour(f.cardNumber)), line('持卡人', f.cardholder), line('有效期', f.expiry)].filter(Boolean);
      case 'bank':
        return [line('银行', f.bank), line('账户', f.accountName), line('账号', maskedLastFour(f.accountNumber))].filter(Boolean);
      case 'identity':
        return [line('证件', f.documentType), line('姓名', f.fullName), line('号码', maskedLastFour(f.documentNumber)), line('有效期', f.expiresAt)].filter(Boolean);
      case 'panel':
        return [line('网址', f.url), line('用户名', f.username), f.password ? '密码: ••••••' : null].filter(Boolean);
      case 'vps':
        return [line('主机', f.host), line('用户名', f.username), line('端口', f.port), line('到期', f.expiresAt), line('服务商', f.provider)].filter(Boolean);
      case 'domain':
        return [line('域名', f.domain), line('注册商', f.registrar), line('到期', f.expiresAt), line('DNS', f.dnsProvider)].filter(Boolean);
      case 'cert':
        return [line('域名', f.domain), line('签发', f.issuer), line('到期', f.expiresAt)].filter(Boolean);
      case 'note':
        return mdPlain(f.content || '').split('\n').slice(0, 6);
      case 'custom':
        return (item.entries || [])
          .filter((e) => e.key && String(e.key).trim())
          .map((e) => e.key + ': ' + (e.secret ? '••••••' : cut(e.value)));
      default:
        return [];
    }
  }

  /**
   * 详情页显示文本上限（Unicode 码点，对齐 Android DetailScreen.detailDisplay，共享向量 interop/detail-display-cases.json）：
   * 超长字段/笔记正文只显示前 DETAIL_MAX_CHARS 个字符 + …，避免把 1MB 文本直接塞进 DOM / Markdown 渲染卡死页面；
   * 复制仍使用完整原值。
   */
  const DETAIL_MAX_CHARS = 2000;
  function detailDisplay(value) {
    const s = String(value == null ? '' : value);
    const cps = Array.from(s);
    return cps.length > DETAIL_MAX_CHARS ? cps.slice(0, DETAIL_MAX_CHARS).join('') + '…' : s;
  }

  // ---------- 排序（对齐 Android NoteSort / PasswordSort） ----------

  const collator = typeof Intl !== 'undefined' && Intl.Collator ? new Intl.Collator('zh-CN') : null;
  const byTitle = (a, b) => (collator ? collator.compare(a.title || '', b.title || '') : String(a.title || '').localeCompare(String(b.title || '')));

  /** 密码页排序：title（按名称）/ updated（最近更新）/ favorite（收藏优先） */
  function passwordSortComparator(sort) {
    if (sort === 'updated') {
      return (a, b) => (b.updatedAt || 0) - (a.updatedAt || 0) || byTitle(a, b);
    }
    if (sort === 'favorite') {
      return (a, b) => (b.favorite ? 1 : 0) - (a.favorite ? 1 : 0) || byTitle(a, b);
    }
    return byTitle;
  }

  /** 笔记页排序：manual（手动排序）/ updated（最近更新）/ created（创建时间）/ title（按标题） */
  function noteSortComparator(sort, hasManualOrder) {
    const updated = (a, b) => (b.favorite ? 1 : 0) - (a.favorite ? 1 : 0) || (b.updatedAt || 0) - (a.updatedAt || 0);
    let base;
    if (sort === 'manual') {
      if (hasManualOrder) {
        base = (a, b) => {
          const an = a.noteOrder != null;
          const bn = b.noteOrder != null;
          if (an !== bn) return an ? 1 : -1;
          if (an && a.noteOrder !== b.noteOrder) return a.noteOrder - b.noteOrder;
          return (b.createdAt || 0) - (a.createdAt || 0);
        };
      } else {
        base = updated;
      }
    } else if (sort === 'created') {
      base = (a, b) => (b.createdAt || 0) - (a.createdAt || 0);
    } else if (sort === 'title') {
      base = byTitle;
    } else {
      base = updated;
    }
    return (a, b) => base(a, b) || String(a.id || '').localeCompare(String(b.id || ''));
  }

  /**
   * 笔记手动排序（移植 Android moveNote）：把 sourceId 移到 targetId 前/后，只给被移动条目改 noteOrder；
   * 邻居给不出排名时按 1_000_000 步长重排全部。
   */
  function moveNote(notes, sourceId, targetId, afterTarget, displayedSort) {
    if (sourceId === targetId) return false;
    const hasManualOrder = notes.some((it) => it.noteOrder != null);
    const baseSort = hasManualOrder ? 'manual' : displayedSort || 'manual';
    const ordered = notes.slice().sort(noteSortComparator(baseSort, hasManualOrder));
    const sourceIdx = ordered.findIndex((it) => it.id === sourceId);
    const targetIdx = ordered.findIndex((it) => it.id === targetId);
    if (sourceIdx < 0 || targetIdx < 0) return false;
    const [source] = ordered.splice(sourceIdx, 1);
    const destination = ordered.findIndex((it) => it.id === targetId) + (afterTarget ? 1 : 0);
    ordered.splice(destination, 0, source);
    const before = ordered[destination - 1];
    const after = ordered[destination + 1];
    const lower = before ? before.noteOrder : null;
    const upper = after ? after.noteOrder : null;
    const step = 1000000;
    let newRank = null;
    if (lower != null && upper != null && upper > lower && upper - 1 > lower) {
      newRank = Math.floor((lower + upper) / 2);
    } else if (upper != null && (!before || lower == null) && upper >= Number.MIN_SAFE_INTEGER + step) {
      newRank = upper - step;
    } else if (lower != null && !after && lower <= Number.MAX_SAFE_INTEGER - step) {
      newRank = lower + step;
    }
    if (newRank != null) {
      source.noteOrder = newRank;
    } else {
      ordered.forEach((it, i) => {
        it.noteOrder = i * step;
      });
    }
    source.updatedAt = Math.max(Date.now(), (source.updatedAt || 0) + 1);
    return true;
  }

  // ---------- 笔记图片 / 附件（对齐 Android KdbxVault / NoteAtts / NoteImages / NoteFiles） ----------

  // 字符类排除 [ 和 ]，图片 id 也排除 [ ]：未闭合的 `![a](monica-image://x` 重复出现时，
  // `[^)\s]+` 会越过下一个 `![` 一路扫到串尾 → O(n²)（420KB 卡 7 秒）
  const IMAGE_REF_RE = /!\[(?:[^\[\]]*)\]\(monica-image:\/\/([^)\s\[\]]+)\)/g;
  const IMAGE_BINARY_PREFIX = 'img-';
  const ATT_BINARY_PREFIX = 'att-';

  function extractImageIds(content) {
    const out = [];
    const seen = new Set();
    const s = String(content || '');
    let m;
    IMAGE_REF_RE.lastIndex = 0;
    while ((m = IMAGE_REF_RE.exec(s))) {
      const id = String(m[1] || '').trim();
      if (id && !seen.has(id)) {
        seen.add(id);
        out.push(id);
      }
    }
    return out;
  }

  function parseAtts(raw) {
    if (!raw) return [];
    try {
      const list = JSON.parse(raw);
      if (!Array.isArray(list)) return [];
      return list
        .filter((a) => a && typeof a === 'object' && a.id)
        .map((a) => ({ id: String(a.id), name: String(a.name || '附件') }));
    } catch (_) {
      return [];
    }
  }

  function encodeAtts(list) {
    return JSON.stringify((list || []).map((a) => ({ id: String(a.id), name: String(a.name || '附件') })));
  }

  function attBinaryName(att) {
    return ATT_BINARY_PREFIX + att.id + ':' + (att.name || '附件');
  }

  function imageBinaryName(id) {
    return IMAGE_BINARY_PREFIX + id;
  }

  /** 解析附件二进制名 att-<id>:<name>；不是附件返回 null */
  function parseAttBinaryName(name) {
    const s = String(name || '');
    if (!s.startsWith(ATT_BINARY_PREFIX)) return null;
    const body = s.slice(ATT_BINARY_PREFIX.length);
    const sep = body.indexOf(':');
    if (sep <= 0) return null;
    return { id: body.slice(0, sep), name: body.slice(sep + 1) };
  }

  /** 新图片 / 附件 id：16 位小写字母数字（对齐 NoteImages.newId / NoteFiles.newId） */
  function newId() {
    const alphabet = 'abcdefghijklmnopqrstuvwxyz0123456789';
    const bytes = new Uint8Array(16);
    if (typeof crypto !== 'undefined' && crypto.getRandomValues) crypto.getRandomValues(bytes);
    else for (let i = 0; i < 16; i++) bytes[i] = Math.floor(Math.random() * 256);
    let s = '';
    for (let i = 0; i < 16; i++) s += alphabet[bytes[i] % alphabet.length];
    return s;
  }

  const api = {
    TYPE_DEFS,
    PASSWORD_TYPES,
    NOTES_TYPES,
    CAT_LABEL,
    TYPE_FIELDS,
    typeDef,
    isReservedField,
    validateEntries,
    dialogTitle,
    maskedLastFour,
    itemSummary,
    previewLines,
    DETAIL_MAX_CHARS,
    detailDisplay,
    passwordSortComparator,
    noteSortComparator,
    moveNote,
    extractImageIds,
    parseAtts,
    encodeAtts,
    attBinaryName,
    imageBinaryName,
    parseAttBinaryName,
    newId,
  };

  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).types = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
