/**
 * 条目操作纯函数：列表/分类/排序/搜索、详情、保存（含密码历史）、收藏/删除/恢复/清空回收站、
 * 标签删除、笔记手动排序、安全体检摘要。规则对齐 Android 端（HomeScreen / App / DetailScreen / EditScreen）。
 * 不触碰 chrome.* 与网络，由 service worker 负责持久化与同步。
 */
(function (root) {
  'use strict';

  function types() {
    return root.PV.types;
  }
  function md() {
    return root.PV.md;
  }

  function hasTotp(item) {
    return !!String(((item && item.fields) || {}).totpSecret || '').trim();
  }

  function domainOf(item) {
    const fav = root.PV && root.PV.favicon;
    if (!fav) return null;
    const f = (item && item.fields) || {};
    return fav.domainFor(f.url, f.address, f.host);
  }

  /** 列表用摘要（不含密码明文） */
  function itemBrief(item) {
    const t = types();
    return {
      id: item.id,
      type: item.type || 'password',
      title: item.title || '未命名',
      summary: t.itemSummary(item),
      preview: t.previewLines(item),
      domain: domainOf(item),
      favorite: !!item.favorite,
      tags: Array.isArray(item.tags) ? item.tags.slice() : [],
      hasTotp: hasTotp(item),
      updatedAt: item.updatedAt || 0,
      createdAt: item.createdAt || 0,
      noteOrder: item.noteOrder == null ? null : item.noteOrder,
      deleted: !!item.deleted,
    };
  }

  function tagList(items) {
    const out = [];
    for (const it of items) {
      for (const t of it.tags || []) {
        if (t && !out.includes(t)) out.push(t);
      }
    }
    return out;
  }

  function matchQuery(item, q) {
    if (!q) return true;
    const t = types();
    const hay = [
      item.title || '',
      t.itemSummary(item),
      (item.tags || []).join(' '),
      item.type === 'note' ? md().plain((item.fields || {}).content || '') : '',
    ]
      .join(' ')
      .toLowerCase();
    return hay.includes(q);
  }

  /**
   * 列表查询：tab=password（密码/银行卡/银行账户/证件）或 note（面板/VPS/域名/证书/笔记/自定义）。
   * category：password: all | fav | 2fa | tag:<标签>；note: all | <类型>
   * sort：password: title | updated | favorite；note: manual | updated | created | title
   */
  function listItems(vault, opts) {
    const o = opts || {};
    const t = types();
    const tab = o.tab === 'note' ? 'note' : 'password';
    const items = (vault && vault.items) || [];
    const pool = items.filter((it) => it && !it.deleted && (tab === 'password' ? t.PASSWORD_TYPES.includes(it.type) : t.NOTES_TYPES.includes(it.type)));
    const category = o.category || 'all';
    const q = String(o.query || '').trim().toLowerCase();
    let base;
    let counts;
    let tags = [];
    if (tab === 'password') {
      tags = tagList(pool);
      counts = {
        all: pool.length,
        fav: pool.filter((it) => it.favorite).length,
        twofa: pool.filter((it) => hasTotp(it)).length,
        tags: Object.fromEntries(tags.map((tag) => [tag, pool.filter((it) => (it.tags || []).includes(tag)).length])),
      };
      if (category === 'fav') base = pool.filter((it) => it.favorite);
      else if (category === '2fa') base = pool.filter((it) => hasTotp(it));
      else if (category.startsWith('tag:')) base = pool.filter((it) => (it.tags || []).includes(category.slice(4)));
      else base = pool;
    } else {
      const hasManualOrder = pool.some((it) => it.noteOrder != null);
      counts = { all: pool.length };
      for (const ty of t.NOTES_TYPES) counts[ty] = pool.filter((it) => it.type === ty).length;
      base = category === 'all' ? pool : pool.filter((it) => it.type === category);
    }
    const filtered = base.filter((it) => matchQuery(it, q));
    const sort = o.sort || (tab === 'password' ? 'title' : 'manual');
    const sorted =
      tab === 'password'
        ? filtered.slice().sort(t.passwordSortComparator(sort))
        : filtered.slice().sort(t.noteSortComparator(sort, pool.some((it) => it.noteOrder != null)));
    return {
      tab,
      items: sorted.map(itemBrief),
      tags,
      counts,
      hasManualOrder: pool.some((it) => it.noteOrder != null),
    };
  }

  // 密码修改历史：解析与序列化对齐 Android History.parse/encode（共享向量 interop/history-cases.json）
  // 只保留「修改密码」，old 为 null 时省略该键（Android kotlinx encodeDefaults=false 省略默认值 null）
  function parseHistory(raw) {
    if (!raw) return [];
    try {
      const list = JSON.parse(raw);
      if (!Array.isArray(list)) return [];
      return list.filter((h) => h && h.a === '修改密码').map((h) => {
        const entry = { t: Number(h.t) || 0, a: '修改密码' };
        if (h.old != null) entry.old = String(h.old);
        return entry;
      });
    } catch (_) {
      return [];
    }
  }

  function recordPasswordHistory(fields, oldPassword) {
    const list = parseHistory(fields.history).slice(0, 19);
    const entry = { t: Date.now(), a: '修改密码' };
    if (oldPassword != null) entry.old = String(oldPassword);
    list.unshift(entry);
    fields.history = JSON.stringify(list);
  }

  // XML 1.0 不允许的 C0 控制字符（保留 \t \n \r）：KDBX 写入时会静默丢失，保存前统一清洗
  function sanitizeText(s) {
    return String(s == null ? '' : s).replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\uFFFE\uFFFF]/g, '');
  }

  // KDBX 标签以 ";" 分隔（kotpass 还会按 "," ":" 拆）：保存前把分隔符换成空格并去重，内存与磁盘一致
  function cleanTags(list) {
    if (!Array.isArray(list)) return [];
    const out = [];
    for (const x of list) {
      const t = sanitizeText(x).replace(/[;,:]/g, ' ').trim();
      if (t && !out.includes(t)) out.push(t);
    }
    return out;
  }

  /**
   * 标签输入清洗（对齐 Android TagOrder.parseInput，共享向量 interop/tag-cases.json）：
   * 去控制字符 → 按中英文逗号/分号/冒号拆分 → JS trim → 去空 → 去重。
   */
  function parseTagInput(raw) {
    const out = [];
    const clean = sanitizeText(raw);
    for (const part of clean.split(/[,，;；:：]/)) {
      const tag = part.trim();
      if (tag && !out.includes(tag)) out.push(tag);
    }
    return out;
  }

  // 纯文本标准字段写入 KDBX XML，Android 端 kotpass 会 trim 两端空白：扩展端保存时同样 trim
  const PLAIN_TEXT_KEYS = ['username', 'url', 'notes', 'content'];

  // 外部键可能是 "__proto__"：普通赋值会改原型而不是建自有属性，字段会丢
  function putOwn(obj, key, value) {
    if (key === '__proto__') Object.defineProperty(obj, key, { value, enumerable: true, writable: true, configurable: true });
    else obj[key] = value;
  }

  function trimPlainFields(fields) {
    const out = {};
    for (const k of Object.keys(fields || {})) {
      const v = fields[k];
      if (v == null) continue;
      const key = sanitizeText(k);
      let clean = sanitizeText(v);
      if (PLAIN_TEXT_KEYS.includes(key)) clean = clean.trim();
      putOwn(out, key, clean);
    }
    return out;
  }

  function cleanFields(fields) {
    const out = {};
    for (const [k, v] of Object.entries(trimPlainFields(fields))) {
      if (v === '') continue;
      putOwn(out, k, v);
    }
    return out;
  }

  // .pvault 顶层字段类型规范化（与 Android Interop.parsePvaultJson 同一规则，共享向量 interop/pvault-top-cases.json）：
  // app 只认非空字符串 / 非零有限数字（JS String(number)）/ true；其余回退 'passvault'。
  // format/rev/updatedAt 只认有限数字或十进制数字字符串（trim 后匹配、Math.trunc）；format/rev 为 0 回退 1，updatedAt 为 0 回退当前时间。
  const TOP_NUM_RE = /^[+-]?(\d+(\.\d*)?|\.\d+)([eE][+-]?\d+)?$/;

  function topNumber(x) {
    if (typeof x === 'number') return Number.isFinite(x) ? Math.trunc(x) : 0;
    if (typeof x === 'string') {
      const t = x.trim();
      if (!TOP_NUM_RE.test(t)) return 0;
      const n = Number(t);
      return Number.isFinite(n) ? Math.trunc(n) : 0;
    }
    return 0;
  }

  function normalizeVaultTop(v) {
    const app = v.app;
    if (typeof app === 'string') v.app = app || 'passvault';
    else if (typeof app === 'number') v.app = Number.isFinite(app) && app !== 0 ? String(app) : 'passvault';
    else if (app === true) v.app = 'true';
    else v.app = 'passvault';
    const f = topNumber(v.format);
    v.format = f !== 0 ? f : 1;
    const r = topNumber(v.rev);
    v.rev = r !== 0 ? r : 1;
    const u = topNumber(v.updatedAt);
    v.updatedAt = u !== 0 ? u : Date.now();
    return v;
  }

  // item 级畸形类型规范化（与 Android Interop.parsePvaultJson 的 pvaultTruthy/pvaultTopNumber 同一规则，
  // 共享向量 interop/pvault-item-cases.json）：favorite/deleted → JS !!（Boolean）；createdAt/updatedAt → topNumber（缺省 0）；
  // noteOrder 缺失/null → null，否则 topNumber。
  function normalizeVaultItemTop(item) {
    item.favorite = !!item.favorite;
    item.deleted = !!item.deleted;
    item.createdAt = topNumber(item.createdAt);
    item.updatedAt = topNumber(item.updatedAt);
    item.noteOrder = item.noteOrder == null ? null : topNumber(item.noteOrder);
    return item;
  }

  /** 详情：完整条目 + 解析后的密码历史 / 附件 / 图片 id（字段值含密码明文，只发给扩展页面） */
  function itemDetail(item) {
    const t = types();
    const f = (item.fields || {});
    return {
      id: item.id,
      type: item.type || 'password',
      title: item.title || '',
      favorite: !!item.favorite,
      tags: Array.isArray(item.tags) ? item.tags.slice() : [],
      deleted: !!item.deleted,
      createdAt: item.createdAt || 0,
      updatedAt: item.updatedAt || 0,
      noteOrder: item.noteOrder == null ? null : item.noteOrder,
      fields: { ...f },
      entries: (item.entries || []).map((e) => ({ key: e.key || '', value: e.value || '', secret: !!e.secret })),
      history: parseHistory(f.history),
      atts: t.parseAtts(f.atts),
      imageIds: item.type === 'note' ? t.extractImageIds(f.content || '') : [],
      typeLabel: t.typeDef(item.type).label,
    };
  }

  /**
   * 把一次编辑写入 vault（原地修改）。
   * input：{ id?, type, title, favorite, tags, fields, entries, noteOrder? }
   * 返回 { item, created, passwordChanged }
   */
  function saveItemIntoVault(vault, input, isNew) {
    const t = types();
    const now = Date.now();
    const items = (vault && vault.items) || [];
    const existingIdx = isNew ? -1 : items.findIndex((it) => it.id === input.id);
    const existing = existingIdx >= 0 ? items[existingIdx] : null;
    const type = String(input.type || (existing && existing.type) || 'password');
    const fields = cleanFields(input.fields || {});
    const entries = (input.entries || [])
      .map((e) => {
        const value = sanitizeText(e.value == null ? '' : e.value);
        return { key: sanitizeText(e.key || '').trim(), value: e.secret ? value : value.trim(), secret: !!e.secret };
      })
      .filter((e) => e.key);
    let passwordChanged = false;

    if (existing) {
      const oldPw = (existing.fields || {}).password || '';
      if (type === 'password' && fields.password && fields.password !== oldPw && oldPw) {
        recordPasswordHistory(fields, oldPw);
        passwordChanged = true;
      } else if ((existing.fields || {}).history && !fields.history) {
        fields.history = existing.fields.history;
      }
      existing.type = type;
      existing.title = sanitizeText(input.title || '').trim() || '未命名';
      existing.favorite = !!input.favorite;
      existing.tags = Array.isArray(input.tags) ? cleanTags(input.tags) : existing.tags || [];
      existing.fields = fields;
      existing.entries = entries;
      existing.deleted = false;
      if (input.noteOrder !== undefined) existing.noteOrder = input.noteOrder;
      existing.updatedAt = Math.max(now, (existing.updatedAt || 0) + 1);
      return { item: existing, created: false, passwordChanged };
    }

    const item = {
      id: input.id || crypto.randomUUID(),
      type,
      title: sanitizeText(input.title || '').trim() || '未命名',
      favorite: !!input.favorite,
      tags: cleanTags(input.tags),
      deleted: false,
      createdAt: now,
      updatedAt: now,
      fields,
      entries,
    };
    if (input.noteOrder !== undefined && input.noteOrder !== null) item.noteOrder = input.noteOrder;
    items.unshift(item);
    return { item, created: true, passwordChanged: false };
  }

  function findItem(vault, id) {
    return ((vault && vault.items) || []).find((it) => it.id === id) || null;
  }

  function touchItem(item, now) {
    item.updatedAt = Math.max(now || Date.now(), (item.updatedAt || 0) + 1);
  }

  function deleteItemInVault(vault, id) {
    const it = findItem(vault, id);
    if (!it || it.deleted) return false;
    it.deleted = true;
    touchItem(it);
    return true;
  }

  function restoreItemInVault(vault, id) {
    const it = findItem(vault, id);
    if (!it || !it.deleted) return false;
    it.deleted = false;
    touchItem(it);
    return true;
  }

  function purgeItemInVault(vault, id) {
    const items = (vault && vault.items) || [];
    const idx = items.findIndex((it) => it.id === id && it.deleted);
    if (idx < 0) return false;
    items.splice(idx, 1);
    return true;
  }

  function emptyTrashInVault(vault) {
    const items = (vault && vault.items) || [];
    const before = items.length;
    vault.items = items.filter((it) => !it.deleted);
    return before - vault.items.length;
  }

  function toggleFavoriteInVault(vault, id) {
    const it = findItem(vault, id);
    if (!it) return null;
    it.favorite = !it.favorite;
    touchItem(it);
    return it.favorite;
  }

  function removeTagInVault(vault, tag) {
    const name = String(tag || '').trim();
    if (!name) return 0;
    let changed = 0;
    for (const it of (vault && vault.items) || []) {
      if (Array.isArray(it.tags) && it.tags.includes(name)) {
        it.tags = it.tags.filter((t) => t !== name);
        touchItem(it);
        changed++;
      }
    }
    return changed;
  }

  function listTrash(vault) {
    return ((vault && vault.items) || [])
      .filter((it) => it && it.deleted)
      .sort((a, b) => (b.updatedAt || 0) - (a.updatedAt || 0))
      .map(itemBrief);
  }

  function auditBriefs(vault, now) {
    const report = root.PV.audit.audit((vault && vault.items) || [], now);
    return {
      total: report.total,
      todoCount: report.todoCount,
      weak: report.weak.map(itemBrief),
      reused: report.reused.map((group) => group.map(itemBrief)),
      stale: report.stale.map(itemBrief),
      no2fa: report.no2fa.map(itemBrief),
    };
  }

  const api = {
    hasTotp,
    sanitizeText,
    cleanTags,
    parseTagInput,
    trimPlainFields,
    cleanFields,
    normalizeVaultTop,
    normalizeVaultItemTop,
    itemBrief,
    listItems,
    parseHistory,
    recordPasswordHistory,
    itemDetail,
    saveItemIntoVault,
    findItem,
    deleteItemInVault,
    restoreItemInVault,
    purgeItemInVault,
    emptyTrashInVault,
    toggleFavoriteInVault,
    removeTagInVault,
    listTrash,
    auditBriefs,
  };

  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).vaultops = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
