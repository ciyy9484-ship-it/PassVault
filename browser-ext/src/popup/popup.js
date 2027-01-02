import '../lib/totp.js';
import '../lib/markdown.js';
import '../lib/pwgen.js';
import '../lib/types.js';
import '../lib/vaultops.js';

(function () {
  'use strict';

  const $ = (id) => document.getElementById(id);
  const PV = globalThis.PV;
  const T = PV.types;

  const state = {
    status: null,
    tab: 'password',
    category: { password: 'all', note: 'all' },
    query: { password: '', note: '' },
    sort: { password: 'title', note: 'manual' },
    list: { password: null, note: null },
    sub: null,
    subHistory: [],
    tabInfo: null,
    binaries: {},
    detail: null,
    edit: null,
    timers: [],
  };

  // ---------- 基础工具 ----------

  function send(message) {
    return new Promise((resolve) => {
      let done = false;
      const finish = (v) => {
        if (done) return;
        done = true;
        clearTimeout(timer);
        resolve(v);
      };
      const timer = setTimeout(() => finish({ ok: false, error: '后台响应超时，请重试' }), 60000);
      chrome.runtime.sendMessage(message, (res) => {
        if (!chrome.runtime.lastError) {
          finish(res || { ok: false, error: '无响应' });
          return;
        }
        setTimeout(() => {
          chrome.runtime.sendMessage(message, (res2) => {
            if (chrome.runtime.lastError) finish({ ok: false, error: chrome.runtime.lastError.message });
            else finish(res2 || { ok: false, error: '无响应' });
          });
        }, 250);
      });
    });
  }

  function el(tag, cls, text) {
    const n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text != null) n.textContent = text;
    return n;
  }

  function loadingEl(text) {
    const n = el('div', 'empty');
    n.appendChild(el('span', 'spinner'));
    n.appendChild(document.createTextNode(text));
    return n;
  }

  function showMsg(text, kind) {
    const node = $('msg');
    if (!text) {
      node.hidden = true;
      return;
    }
    node.textContent = text;
    node.className = 'msg' + (kind ? ' ' + kind : '');
    node.hidden = false;
    if (state.msgTimer) clearTimeout(state.msgTimer);
    state.msgTimer = setTimeout(() => {
      node.hidden = true;
    }, 4000);
  }

  function toast(text, kind) {
    showMsg(text, kind);
  }

  function fmtTime(ms) {
    if (!ms) return '';
    const d = new Date(ms);
    const p = (n) => String(n).padStart(2, '0');
    return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate()) + ' ' + p(d.getHours()) + ':' + p(d.getMinutes());
  }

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

  function mimeFromBase64(b64) {
    let head;
    try {
      head = base64ToBytes(String(b64 || '').slice(0, 24));
    } catch (_) {
      return 'application/octet-stream';
    }
    if (head[0] === 0x89 && head[1] === 0x50 && head[2] === 0x4e && head[3] === 0x47) return 'image/png';
    if (head[0] === 0xff && head[1] === 0xd8) return 'image/jpeg';
    if (head[0] === 0x47 && head[1] === 0x49 && head[2] === 0x46) return 'image/gif';
    if (head[0] === 0x52 && head[1] === 0x49 && head[2] === 0x46 && head[3] === 0x46 && head[8] === 0x57 && head[9] === 0x45 && head[10] === 0x42 && head[11] === 0x50) return 'image/webp';
    return 'application/octet-stream';
  }

  function dataUrlOf(b64) {
    return 'data:' + mimeFromBase64(b64) + ';base64,' + b64;
  }

  function downloadBase64(filename, mime, b64) {
    const bytes = base64ToBytes(b64);
    const blob = new Blob([bytes], { type: mime || 'application/octet-stream' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 5000);
  }

  async function copyText(text, label) {
    const value = String(text == null ? '' : text);
    try {
      await navigator.clipboard.writeText(value);
      if (value) {
        send({ type: 'pv:clipboard-clear-later', text: value });
        setTimeout(() => clearClipboardIfPending(false), 30000);
      }
      toast('已复制' + (label || '') + '（30 秒后自动清空剪贴板）', 'ok');
    } catch (e) {
      toast('复制失败：' + ((e && e.message) || e), 'error');
    }
  }

  // 剪贴板里还留着待清除的敏感内容时（超过 30 秒，或 force）清空；popup 打开时 / 复制后 30 秒触发
  async function clearClipboardIfPending(force) {
    try {
      const r = await chrome.storage.session.get('pvClipboardPending');
      const pending = r && r.pvClipboardPending;
      if (!pending || !pending.text) return false;
      if (!force && Date.now() - (pending.at || 0) < 30000) return false;
      let cur = '';
      try {
        cur = await navigator.clipboard.readText();
      } catch (_) {
        return false;
      }
      if (cur !== pending.text) {
        await send({ type: 'pv:clipboard-clear-done' });
        return false;
      }
      await navigator.clipboard.writeText('');
      await send({ type: 'pv:clipboard-clear-done' });
      return true;
    } catch (_) {
      return false;
    }
  }

  function stopTimers() {
    for (const t of state.timers) clearInterval(t);
    state.timers = [];
  }

  // ---------- 页内确认弹层 ----------
  // 不用 window.confirm：扩展 popup 里原生对话框会让 popup 失焦被隐藏（雨见/Electron 扩展弹窗）或直接卡住。

  let confirmClose = null;

  function confirmDialog(message, opts) {
    const o = opts || {};
    if (confirmClose) confirmClose(false);
    return new Promise((resolve) => {
      const overlay = el('div', 'confirm-overlay');
      const card = el('div', 'confirm-card');
      card.setAttribute('role', 'dialog');
      card.setAttribute('aria-modal', 'true');
      card.appendChild(el('div', 'confirm-msg', message));
      const row = el('div', 'confirm-actions');
      const cancelBtn = el('button', 'ghost', o.cancelText || '取消');
      cancelBtn.type = 'button';
      const okBtn = el('button', o.danger ? 'danger-btn' : 'primary', o.okText || '确定');
      okBtn.type = 'button';
      row.appendChild(cancelBtn);
      row.appendChild(okBtn);
      card.appendChild(row);
      overlay.appendChild(card);

      const finish = (val) => {
        if (confirmClose !== finish) return;
        confirmClose = null;
        document.removeEventListener('keydown', onKey, true);
        overlay.remove();
        resolve(val);
      };
      const onKey = (ev) => {
        if (ev.key === 'Escape') {
          ev.preventDefault();
          ev.stopPropagation();
          finish(false);
        }
      };
      confirmClose = finish;
      cancelBtn.addEventListener('click', () => finish(false));
      okBtn.addEventListener('click', () => finish(true));
      overlay.addEventListener('click', (ev) => {
        if (ev.target === overlay) finish(false);
      });
      document.addEventListener('keydown', onKey, true);
      $('app').appendChild(overlay);
      cancelBtn.focus();
    });
  }

  function canFillTab() {
    const tab = state.tabInfo;
    return !!(tab && tab.id != null && /^https?:/i.test(tab.url || ''));
  }

  // ---------- 主题 ----------

  const darkQuery = window.matchMedia ? window.matchMedia('(prefers-color-scheme: dark)') : null;

  function applyTheme() {
    const pref = (state.status && state.status.prefs && state.status.prefs.theme) || 'system';
    const dark = pref === 'dark' || (pref === 'system' && darkQuery && darkQuery.matches);
    document.documentElement.dataset.theme = dark ? 'dark' : 'light';
  }

  if (darkQuery) {
    try {
      darkQuery.addEventListener('change', applyTheme);
    } catch (_) {}
  }

  // ---------- 主界面渲染 ----------

  function render() {
    const st = state.status;
    if (!st) return;
    $('view-loading').hidden = true;
    const locked = !!st.locked;
    $('view-locked').hidden = !locked;
    $('view-unlocked').hidden = locked;
    $('btn-lock').hidden = locked;
    $('btn-sync').hidden = locked || !st.configured;

    const upd = st.update;
    if (upd && upd.latest) {
      $('update-text').textContent = '发现新版本 v' + upd.latest + '（当前 v' + (st.version || '') + '）';
      $('update-bar').hidden = false;
    } else {
      $('update-bar').hidden = true;
    }

    if (locked) {
      $('lock-tip').textContent = st.configured ? '输入保险库主密码解锁（从 WebDAV 同步）' : '输入保险库主密码解锁';
      $('lock-hint').textContent = st.configured
        ? 'WebDAV：' + String(st.davUrl || '').replace(/\/+$/, '') + (st.davDir ? ' / ' + st.davDir : '')
        : '尚未配置 WebDAV，也没有本地缓存。请先到「设置」配置 WebDAV 或导入本地备份文件。';
    }

    const parts = [];
    parts.push(locked ? '已锁定' : '已解锁 · ' + st.itemCount + ' 条');
    if (st.configured) parts.push(String(st.davUrl || '').replace(/^https?:\/\//, '').replace(/\/+$/, ''));
    else parts.push('未配置 WebDAV');
    if (st.offline) parts.push('离线');
    $('status-line').textContent = parts.join(' · ');

    applyTheme();

    if (locked) {
      $('bottom-nav').hidden = true;
      $('footer').hidden = false;
      if (state.sub && state.sub.name === 'locked-settings') {
        // 未解锁也能在悬浮窗里配置 WebDAV / 本地导入：保留子页，不清理
        $('footer').hidden = true;
        return;
      }
      state.sub = null;
      state.subHistory = [];
      state.detail = null;
      state.edit = null;
      state.binaries = {};
      closeSubUI();
      return;
    }

    $('bottom-nav').hidden = !!state.sub;
    $('footer').hidden = !!state.sub;
    renderNav();
    renderHeader();
    if (!state.sub) renderCurrentTab();
  }

  function renderNav() {
    for (const btn of document.querySelectorAll('#bottom-nav .nav-item')) {
      btn.classList.toggle('active', btn.dataset.tab === state.tab);
    }
  }

  function renderHeader() {
    const titles = { password: '密码', note: '笔记', settings: '设置' };
    $('page-title').textContent = titles[state.tab] || 'PassVault';
    const unlocked = state.status && !state.status.locked;
    $('btn-pwgen').hidden = !unlocked || state.tab !== 'password' || !!state.sub;
    $('btn-audit').hidden = !unlocked || state.tab !== 'password' || !!state.sub;
    $('btn-pw-new').hidden = !unlocked || state.tab !== 'password' || !!state.sub;
    $('btn-note-new').hidden = !unlocked || state.tab !== 'note' || !!state.sub;
  }

  function renderCurrentTab() {
    $('tab-password').hidden = state.tab !== 'password';
    $('tab-note').hidden = state.tab !== 'note';
    $('tab-settings').hidden = state.tab !== 'settings';
    if (state.tab === 'password') renderPasswordTab();
    else if (state.tab === 'note') renderNoteTab();
    else if (state.tab === 'settings') renderSettingsSummaries();
  }

  function switchTab(tab) {
    state.tab = tab;
    closeSubUI();
    state.sub = null;
    state.subHistory = [];
    state.detail = null;
    state.edit = null;
    state.binaries = {};
    stopTimers();
    render();
    if (tab === 'password' || tab === 'note') loadList(tab);
  }

  // ---------- 列表 ----------

  async function loadList(tab) {
    const t = tab || state.tab;
    if (t !== 'password' && t !== 'note') return;
    const res = await send({
      type: 'pv:list',
      tab: t,
      category: state.category[t],
      query: state.query[t],
      sort: state.sort[t],
    });
    if (!res || !res.ok) {
      state.list[t] = null;
      if (t === 'password') renderPasswordTab();
      else renderNoteTab();
      return;
    }
    if (res.locked) {
      await refresh();
      return;
    }
    state.list[t] = res;
    if (t === 'password') renderPasswordTab();
    else renderNoteTab();
  }

  function renderPasswordTab() {
    const res = state.list.password;
    const cats = $('pw-cats');
    cats.textContent = '';
    if (res) {
      const addCat = (label, value, count) => {
        const b = el('button', 'cat' + (state.category.password === value ? ' active' : ''), label + (count != null ? ' ' + count : ''));
        b.type = 'button';
        b.dataset.cat = value;
        if (value.startsWith('tag:')) {
          b.title = '右键删除标签';
          b.addEventListener('contextmenu', (ev) => {
            ev.preventDefault();
            removeTagConfirm(value.slice(4));
          });
        }
        b.addEventListener('click', () => {
          state.category.password = value;
          loadList('password');
        });
        cats.appendChild(b);
      };
      addCat('全部', 'all', res.counts.all);
      addCat('收藏', 'fav', res.counts.fav);
      addCat('动态码', '2fa', res.counts.twofa);
      for (const tag of res.tags || []) addCat(tag, 'tag:' + tag, res.counts.tags ? res.counts.tags[tag] : null);
    }
    const sortLabels = { title: '按名称', updated: '最近更新', favorite: '收藏优先' };
    $('btn-sort-pw').textContent = (sortLabels[state.sort.password] || '按名称') + ' ▾';
    $('pw-count').textContent = res ? res.items.length + ' 项' : '';
    renderList('password');
  }

  function renderNoteTab() {
    const res = state.list.note;
    const cats = $('note-cats');
    cats.textContent = '';
    if (res) {
      const addCat = (label, value, count) => {
        const b = el('button', 'cat' + (state.category.note === value ? ' active' : ''), label + (count != null ? ' ' + count : ''));
        b.type = 'button';
        b.addEventListener('click', () => {
          state.category.note = value;
          loadList('note');
        });
        cats.appendChild(b);
      };
      addCat('全部', 'all', res.counts.all);
      for (const ty of T.NOTES_TYPES) addCat(T.CAT_LABEL[ty] || ty, ty, res.counts[ty] || 0);
    }
    const sortLabels = { manual: '手动排序', updated: '最近更新', created: '创建时间', title: '按标题' };
    $('btn-sort-note').textContent = (sortLabels[state.sort.note] || '手动排序') + ' ▾';
    $('note-count').textContent = res ? res.items.length + ' 篇' : '';
    renderList('note');
  }

  function renderList(tab) {
    if (tab === 'password') renderPasswordList();
    else renderNoteList();
  }

  function renderPasswordList() {
    const list = $('list');
    list.textContent = '';
    const res = state.list.password;
    if (!res) return;
    if (!res.items.length) {
      list.appendChild(el('div', 'empty', state.query.password.trim() ? '没有匹配的条目' : '还没有密码条目'));
      return;
    }
    const groups = new Map();
    for (const item of res.items) {
      const ch = (item.title || '').trim().charAt(0).toUpperCase();
      const key = ch >= 'A' && ch <= 'Z' ? ch : '#';
      if (!groups.has(key)) groups.set(key, []);
      groups.get(key).push(item);
    }
    const favEls = new Map();
    for (const [letter, items] of groups) {
      if (state.sort.password === 'title') list.appendChild(el('div', 'list-section', letter));
      for (const item of items) {
        const def = T.typeDef(item.type);
        const btn = el('button', 'item-head');
        btn.type = 'button';
        const icon = el('span', 'item-icon', def.emoji);
        icon.style.background = def.color;
        btn.appendChild(icon);
        if (item.domain) {
          if (!favEls.has(item.domain)) favEls.set(item.domain, []);
          favEls.get(item.domain).push(icon);
        }
        const main = el('span', 'item-main');
        main.appendChild(el('span', 'item-title', item.title));
        main.appendChild(el('span', 'item-sub', item.summary || def.label));
        btn.appendChild(main);
        if (item.hasTotp) btn.appendChild(el('span', 'badge', '2FA'));
        if (item.favorite) btn.appendChild(el('span', 'badge fav', '★'));
        btn.addEventListener('click', () => openDetail(item.id));
        const wrap = el('div', 'item');
        wrap.appendChild(btn);
        list.appendChild(wrap);
      }
    }
    if (favEls.size) {
      send({ type: 'pv:favicon-get', domains: Array.from(favEls.keys()) }).then((r) => {
        if (!r || !r.ok || !r.icons) return;
        for (const [domain, els] of favEls) {
          const dataUrl = r.icons[domain];
          if (!dataUrl) continue;
          for (const ic of els) {
            if (!ic.isConnected) continue;
            ic.classList.add('fav');
            ic.textContent = '';
            const img = el('img');
            img.alt = '';
            img.src = dataUrl;
            ic.appendChild(img);
          }
        }
      });
    }
  }

  function renderNoteList() {
    const list = $('note-list');
    list.textContent = '';
    const res = state.list.note;
    if (!res) return;
    if (!res.items.length) {
      const empty = el('div', 'empty', state.query.note.trim() ? '没有匹配的笔记' : '还没有笔记');
      empty.style.gridColumn = '1 / -1';
      list.appendChild(empty);
      return;
    }
    for (const item of res.items) {
      const def = T.typeDef(item.type);
      const card = el('button', 'note-card');
      card.type = 'button';
      const top = el('div', 'nc-top');
      const badge = el('span', 'nc-badge', def.emoji + ' ' + def.label);
      badge.style.background = def.color;
      top.appendChild(badge);
      if (item.favorite) top.appendChild(el('span', 'badge fav', '★'));
      card.appendChild(top);
      card.appendChild(el('div', 'nc-title', item.title));
      const lines = (item.preview || []).filter((x) => x && String(x).trim()).slice(0, 3);
      if (lines.length) card.appendChild(el('div', 'nc-lines', lines.join('\n')));
      if (item.tags && item.tags.length) {
        const tags = el('div', 'nc-tags');
        for (const t of item.tags.slice(0, 3)) tags.appendChild(el('span', 'nc-tag', t));
        card.appendChild(tags);
      }
      card.addEventListener('click', () => openDetail(item.id));
      list.appendChild(card);
    }
  }

  async function removeTagConfirm(tag) {
    if (!(await confirmDialog('删除标签「' + tag + '」？会从所有条目上移除并同步到其他设备。', { danger: true, okText: '删除' }))) return;
    const res = await send({ type: 'pv:tag-remove', tag });
    if (res && res.ok) {
      if (state.category.password === 'tag:' + tag) state.category.password = 'all';
      toast('已删除标签', 'ok');
      await refresh();
      await loadList('password');
    } else {
      toast((res && res.error) || '删除标签失败', 'error');
    }
  }

  // ---------- 子页外壳 ----------

  function closeSubUI() {
    stopTimers();
    $('subpage').hidden = true;
    $('subpage').textContent = '';
    $('footer').hidden = false;
    if (state.status && !state.status.locked) $('bottom-nav').hidden = false;
  }

  function subShell(title, actions, buildBody) {
    const page = $('subpage');
    stopTimers();
    page.textContent = '';
    page.hidden = false;
    $('footer').hidden = true;
    $('bottom-nav').hidden = true;
    const header = el('div', 'sub-header');
    const back = el('button', 'icon-btn', '‹');
    back.type = 'button';
    back.title = '返回';
    back.addEventListener('click', backSub);
    header.appendChild(back);
    header.appendChild(el('h2', 'sub-title', title));
    for (const a of actions || []) header.appendChild(a);
    page.appendChild(header);
    const body = el('div', 'sub-body');
    buildBody(body);
    page.appendChild(body);
    return body;
  }

  function backSub() {
    stopTimers();
    if (state.subHistory.length) {
      const prev = state.subHistory.pop();
      state.sub = prev;
      if (prev && prev.name === 'detail') {
        openDetail(prev.id, true);
        return;
      }
      renderSub();
      return;
    }
    state.sub = null;
    state.detail = null;
    state.edit = null;
    closeSubUI();
    render();
  }

  function pushSub(sub) {
    if (state.sub) state.subHistory.push(state.sub);
    state.sub = sub;
    renderSub();
  }

  function renderSub() {
    if (!state.sub) return;
    const name = state.sub.name;
    if (name === 'detail') renderDetail();
    else if (name === 'edit') renderEdit();
    else if (name === 'generator') renderGenerator();
    else if (name === 'audit') renderAudit();
    else if (name === 'trash') renderTrash();
    else if (name === 'sync') renderSyncSub();
    else if (name === 'appearance') renderAppearanceSub();
    else if (name === 'data') renderDataSub();
    else if (name === 'change-password') renderChangePasswordSub();
    else if (name === 'about') renderAboutSub();
    else if (name === 'locked-settings') renderLockedSettingsSub();
  }

  // ---------- 详情 ----------

  async function openDetail(id, fromHistory) {
    stopTimers();
    state.sub = { name: 'detail', id };
    if (!fromHistory) state.subHistory = [];
    renderSub();
    const res = await send({ type: 'pv:item-get', id });
    if (!state.sub || state.sub.name !== 'detail' || state.sub.id !== id) return;
    if (!res || !res.ok) {
      toast((res && res.error) || '读取条目失败', 'error');
      backSub();
      return;
    }
    state.detail = res.item;
    if (res.item.type === 'note') {
      const b = await send({ type: 'pv:item-binaries', id });
      state.binaries[id] = (b && b.ok && b.binaries) || {};
    }
    if (!state.sub || state.sub.name !== 'detail' || state.sub.id !== id) return;
    renderSub();
  }

  function detailRows(item) {
    const f = item.fields || {};
    const rows = [];
    const add = (label, key, kind) => {
      const v = f[key];
      if (v == null || String(v).trim() === '') return;
      rows.push({ label, value: String(v), kind: kind || 'TEXT' });
    };
    if (item.type !== 'custom') {
      if (item.type === 'card') {
        add('发卡银行', 'bank');
        add('卡号', 'cardNumber', 'SECRET');
        add('持卡人', 'cardholder');
        add('有效期', 'expiry');
        add('安全码（CVV）', 'cvv', 'SECRET');
        add('取款密码', 'pin', 'SECRET');
      } else if (item.type === 'bank') {
        add('银行', 'bank');
        add('账户名称', 'accountName');
        add('账号', 'accountNumber', 'SECRET');
        add('开户网点', 'branch');
      } else if (item.type === 'identity') {
        add('证件类型', 'documentType');
        add('姓名', 'fullName');
        add('证件号码', 'documentNumber', 'SECRET');
        add('签发机构', 'issuedBy');
      }
      add('账号', 'username');
      add('密码', 'password', 'SECRET');
      add('网址', 'url', 'URL');
      add('主机', 'host');
      add('端口', 'port');
      add('服务商', 'provider');
      add('域名', 'domain');
      add('注册商', 'registrar');
      add('DNS', 'dnsProvider');
      add('签发机构', 'issuer');
      add('SSH 私钥', 'key', 'SECRET');
      add('到期', 'expiresAt', 'DATE');
      if (item.type !== 'note') add('备注', 'notes');
    } else {
      add('备注', 'notes');
    }
    for (const e of item.entries || []) {
      if (e.key && String(e.key).trim()) rows.push({ label: e.key, value: e.value || '', kind: e.secret ? 'SECRET' : 'TEXT' });
    }
    return rows;
  }

  function renderDetail() {
    const item = state.detail;
    if (!item) {
      subShell('详情', [], (body) => body.appendChild(el('div', 'empty', '加载中…')));
      return;
    }
    const def = T.typeDef(item.type);
    const actions = [];
    const favBtn = el('button', 'icon-btn', item.favorite ? '★' : '☆');
    favBtn.type = 'button';
    favBtn.title = '收藏';
    favBtn.addEventListener('click', async () => {
      const res = await send({ type: 'pv:item-favorite', id: item.id });
      if (res && res.ok) {
        item.favorite = res.favorite;
        openDetail(item.id, true);
        refreshStatusOnly();
      } else toast((res && res.error) || '操作失败', 'error');
    });
    actions.push(favBtn);
    const editBtn = el('button', 'icon-btn', '✎');
    editBtn.type = 'button';
    editBtn.title = '编辑';
    editBtn.addEventListener('click', () => openEdit(item));
    actions.push(editBtn);
    const delBtn = el('button', 'icon-btn', '🗑');
    delBtn.type = 'button';
    delBtn.title = '删除';
    delBtn.style.color = 'var(--danger)';
    delBtn.addEventListener('click', () => deleteItemConfirm(item));
    actions.push(delBtn);

    subShell(item.title || '未命名', actions, (body) => {
      // 类型 + 标签
      const infoCard = el('div', 'detail-card');
      const top = el('div', 'nc-top');
      const badge = el('span', 'nc-badge', def.emoji + ' ' + def.label);
      badge.style.background = def.color;
      top.appendChild(badge);
      if (item.tags && item.tags.length) {
        for (const t of item.tags) top.appendChild(el('span', 'tag-chip', t));
      }
      infoCard.appendChild(top);
      if (item.updatedAt) infoCard.appendChild(el('div', 'hist-row', '最后修改：' + fmtTime(item.updatedAt)));
      body.appendChild(infoCard);

      if (item.type === 'note') {
        body.appendChild(renderNoteBody(item));
      } else {
        const card = el('div', 'detail-card');
        for (const row of detailRows(item)) {
          const rowEl = el('div', 'field-row');
          rowEl.appendChild(el('div', 'field-label', row.label));
          let shown = row.kind !== 'SECRET';
          const valueEl = el('div', 'field-value' + (row.kind === 'SECRET' || row.kind === 'URL' ? ' mono' : ''), shown ? T.detailDisplay(row.value) : '••••••');
          rowEl.appendChild(valueEl);
          const acts = el('div', 'field-actions');
          if (row.kind === 'SECRET') {
            const toggle = el('button', null, '显示');
            toggle.type = 'button';
            let hideTimer = null;
            const applyShown = (next) => {
              shown = next;
              valueEl.textContent = shown ? T.detailDisplay(row.value) : '••••••';
              toggle.textContent = shown ? '隐藏' : '显示';
              if (hideTimer) clearTimeout(hideTimer);
              hideTimer = null;
              if (shown) {
                // 明文只显示 30 秒，之后自动隐藏
                hideTimer = setTimeout(() => applyShown(false), 30000);
                state.timers.push(hideTimer);
              }
            };
            toggle.addEventListener('click', () => applyShown(!shown));
            acts.appendChild(toggle);
          }
          const copy = el('button', null, '复制');
          copy.type = 'button';
          copy.addEventListener('click', () => copyText(row.value, ' ' + row.label));
          acts.appendChild(copy);
          if (row.kind === 'URL') {
            const a = el('a', null, '打开');
            a.href = /^https?:\/\//i.test(row.value) ? row.value : '#';
            a.target = '_blank';
            a.rel = 'noopener';
            acts.appendChild(a);
          }
          rowEl.appendChild(acts);
          card.appendChild(rowEl);
        }
        // TOTP（空白密钥口径同列表/Android DetailScreen：JS trim 后为空视为没有）
        const secret = (item.fields || {}).totpSecret || '';
        const hasTotp = PV.vaultops.hasTotp(item);
        if (hasTotp) {
          const totpRow = el('div', 'totp-row');
          const codeEl = el('span', 'totp-code', '------');
          const remainEl = el('span', 'totp-remain', '');
          const copyBtn = el('button', 'ghost', '复制');
          copyBtn.type = 'button';
          totpRow.appendChild(codeEl);
          totpRow.appendChild(remainEl);
          totpRow.appendChild(copyBtn);
          card.appendChild(totpRow);
          let lastCode = '';
          let updating = false;
          const update = async () => {
            if (updating) return;
            updating = true;
            try {
              const code = await PV.totp.code(secret);
              if (code) {
                codeEl.textContent = code.slice(0, 3) + ' ' + code.slice(3);
                lastCode = code;
                remainEl.textContent = PV.totp.secondsRemaining() + 's';
              } else {
                codeEl.textContent = '密钥无效';
              }
            } finally {
              updating = false;
            }
          };
          copyBtn.addEventListener('click', () => lastCode && copyText(lastCode, '验证码'));
          update();
          state.timers.push(setInterval(update, 1000));
        }
        // 密码修改历史
        if (item.history && item.history.length) {
          const histCard = el('div', 'detail-card');
          histCard.appendChild(el('div', 'field-label', '密码修改历史（最近 8 条）'));
          for (const h of item.history.slice(0, 8)) {
            const row = el('div', 'hist-row');
            row.appendChild(document.createTextNode(fmtTime(h.t) + ' · '));
            row.appendChild(el('b', null, h.old == null ? '（未记录旧密码）' : h.old));
            histCard.appendChild(row);
          }
          body.appendChild(histCard);
        }
        body.appendChild(card);
        // 底部操作
        const acts = el('div', 'actions-row');
        if (canFillTab() && (item.type === 'password' || item.type === 'panel')) {
          const fillBtn = el('button', 'primary', '填充当前页');
          fillBtn.type = 'button';
          fillBtn.addEventListener('click', async () => {
            try {
              const res = await chrome.tabs.sendMessage(state.tabInfo.id, { type: 'pv:fill', id: item.id });
              if (res && res.ok) window.close();
              else toast((res && res.error) || '填充失败', 'error');
            } catch (e) {
              toast('当前页面无法填充（刷新页面后重试）', 'error');
            }
          });
          acts.appendChild(fillBtn);
        }
        const uBtn = el('button', 'ghost', '复制账号');
        uBtn.type = 'button';
        uBtn.addEventListener('click', () => copyText((item.fields || {}).username || '', '账号'));
        acts.appendChild(uBtn);
        const pBtn = el('button', 'ghost', '复制密码');
        pBtn.type = 'button';
        pBtn.addEventListener('click', () => copyText((item.fields || {}).password || '', '密码'));
        acts.appendChild(pBtn);
        if (hasTotp) {
          const tBtn = el('button', 'ghost', '复制 TOTP');
          tBtn.type = 'button';
          tBtn.addEventListener('click', async () => {
            const code = await PV.totp.code(secret);
            if (code) copyText(code, ' TOTP');
            else toast('TOTP 密钥无效', 'error');
          });
          acts.appendChild(tBtn);
        }
        body.appendChild(acts);
      }
    });
  }

  function renderNoteBody(item) {
    const wrap = el('div', 'detail-card');
    const content = (item.fields || {}).content || '';
    const md = el('div', 'md-body');
    md.innerHTML = PV.md.render(T.detailDisplay(content));
    const bins = state.binaries[item.id] || {};
    for (const img of md.querySelectorAll('img.md-img')) {
      const imgId = img.getAttribute('data-img-id');
      const b64 = bins['img-' + imgId];
      if (b64) {
        img.src = dataUrlOf(b64);
        img.alt = img.alt || '';
      } else {
        img.style.display = 'none';
        const miss = el('div', 'hist-row', '（图片 ' + imgId + ' 未找到二进制）');
        img.parentNode.insertBefore(miss, img.nextSibling);
      }
    }
    wrap.appendChild(md);
    if (!content.trim()) wrap.appendChild(el('div', 'hist-row', '（空笔记）'));
    const acts = el('div', 'field-actions');
    const copyAll = el('button', null, '复制全文');
    copyAll.type = 'button';
    copyAll.addEventListener('click', () => copyText(content, '全文'));
    acts.appendChild(copyAll);
    wrap.appendChild(acts);
    // 附件
    if (item.atts && item.atts.length) {
      const attCard = el('div', 'detail-card');
      attCard.appendChild(el('div', 'field-label', '附件（' + item.atts.length + '）'));
      for (const att of item.atts) {
        const row = el('div', 'att-row');
        row.appendChild(el('span', 'att-name', '📎 ' + att.name));
        const binName = T.attBinaryName(att);
        let b64 = bins[binName];
        if (!b64) {
          // 名字不完全一致（其他端改过扩展名/旧格式）时按 id 或文件名兜底匹配
          const keys = Object.keys(bins);
          const fallback =
            keys.find((k) => k.startsWith('att-' + att.id + ':')) ||
            keys.find((k) => k.startsWith('att-') && k.endsWith(':' + att.name));
          if (fallback) b64 = bins[fallback];
        }
        if (b64) {
          const dl = el('button', 'ghost', '下载');
          dl.type = 'button';
          dl.addEventListener('click', () => downloadBase64(att.name, mimeFromBase64(b64), b64));
          row.appendChild(dl);
          if (/^image\//.test(mimeFromBase64(b64))) {
            const view = el('button', 'ghost', '查看');
            view.type = 'button';
            view.addEventListener('click', () => openImageViewer(att.name, b64));
            row.appendChild(view);
          }
        } else {
          row.appendChild(el('span', 'hist-row', '（缺少二进制）'));
        }
        attCard.appendChild(row);
      }
      wrap.appendChild(attCard);
    }
    // 手动排序
    const moveRow = el('div', 'field-actions');
    const up = el('button', null, '上移');
    up.type = 'button';
    up.addEventListener('click', () => moveNoteRelative(item.id, -1));
    const down = el('button', null, '下移');
    down.type = 'button';
    down.addEventListener('click', () => moveNoteRelative(item.id, 1));
    moveRow.appendChild(up);
    moveRow.appendChild(down);
    wrap.appendChild(moveRow);
    return wrap;
  }

  function openImageViewer(name, b64) {
    pushSub({ name: 'viewer' });
    subShell(name || '图片', [], (body) => {
      const img = el('img');
      img.src = dataUrlOf(b64);
      img.style.maxWidth = '100%';
      img.style.borderRadius = '14px';
      body.appendChild(img);
    });
  }

  async function moveNoteRelative(id, dir) {
    const res = state.list.note;
    if (!res || !res.items) return;
    const idx = res.items.findIndex((i) => i.id === id);
    if (idx < 0) return;
    const target = res.items[idx + dir];
    if (!target) {
      toast(dir < 0 ? '已经是第一篇' : '已经是最后一篇');
      return;
    }
    const r = await send({
      type: 'pv:note-move',
      sourceId: id,
      targetId: target.id,
      after: dir > 0,
      sort: state.sort.note,
    });
    if (r && r.ok) {
      toast('已调整顺序', 'ok');
      await loadList('note');
      await refreshStatusOnly();
      openDetail(id, true);
    } else {
      toast((r && r.error) || '调整失败', 'error');
    }
  }

  async function deleteItemConfirm(item) {
    if (!(await confirmDialog('删除「' + T.dialogTitle(item.title) + '」？删除会同步到其他设备，可在 设置 → 回收站 恢复。', { danger: true, okText: '删除' }))) return;
    const res = await send({ type: 'pv:item-delete', id: item.id });
    if (res && res.ok) {
      toast('已删除', 'ok');
      state.sub = null;
      state.subHistory = [];
      state.detail = null;
      delete state.binaries[item.id];
      closeSubUI();
      await refresh();
      await loadList(state.tab);
    } else {
      toast((res && res.error) || '删除失败', 'error');
    }
  }

  // ---------- 编辑 ----------

  function openEdit(existing, presetType) {
    if (state.sub) state.subHistory.push(state.sub);
    const isNew = !existing;
    const base = existing
      ? JSON.parse(JSON.stringify(existing))
      : {
          id: crypto.randomUUID(),
          type: presetType || (state.tab === 'note' ? 'note' : 'password'),
          title: '',
          favorite: false,
          tags: [],
          fields: {},
          entries: [],
          atts: [],
          history: [],
        };
    const type = base.type || 'password';
    state.edit = {
      isNew,
      id: base.id,
      type,
      title: base.title || '',
      favorite: !!base.favorite,
      tagsText: (base.tags || []).join(', '),
      originalFields: Object.assign({}, base.fields || {}),
      fields: Object.assign({}, base.fields || {}),
      entries: (base.entries || []).map((e) => ({ key: e.key || '', value: e.value || '', secret: !!e.secret })),
      content: type === 'note' ? ((base.fields || {}).content || '') : '',
      atts: type === 'note' ? (base.atts || []).slice() : [],
      pendingBinaries: [],
      existingBinaries: null,
      genTarget: null,
    };
    state.sub = { name: 'edit' };
    renderSub();
    if (type === 'note' && existing) {
      send({ type: 'pv:item-binaries', id: base.id }).then((res) => {
        if (res && res.ok && state.edit && state.edit.id === base.id) {
          state.edit.existingBinaries = res.binaries || {};
          if (state.sub && state.sub.name === 'edit') renderEditMedia();
        }
      });
    }
  }

  function captureEditForm() {
    const e = state.edit;
    if (!e) return;
    const titleEl = $('edit-title');
    if (titleEl) e.title = titleEl.value;
    for (const def of T.TYPE_FIELDS[e.type] || []) {
      const node = $('ef-' + def.key);
      if (node) e.fields[def.key] = node.value;
    }
    const contentEl = $('edit-content');
    if (contentEl) e.content = contentEl.value;
    const entriesEl = $('edit-entries');
    if (entriesEl) {
      e.entries = [];
      for (const row of entriesEl.querySelectorAll('.entry-row')) {
        const key = row.querySelector('.entry-key').value.trim();
        const value = row.querySelector('.entry-val').value;
        const secret = row.querySelector('.entry-secret').checked;
        if (key) e.entries.push({ key, value, secret });
      }
    }
    const favEl = $('edit-fav');
    if (favEl) e.favorite = favEl.checked;
  }

  // ---------- 关联标签面板（对齐 Android TagPickerSheet） ----------

  /** 标签输入清洗：走 vaultops.parseTagInput（与 Android TagOrder.parseInput 同一口径，共享向量 interop/tag-cases.json） */
  function parseTagInput(raw) {
    return PV.vaultops.parseTagInput(raw);
  }

  function parseTags(text) {
    return parseTagInput(text);
  }

  function openTagSheet() {
    const e = state.edit;
    const app = $('app');
    if (!e || !app) return;
    const selected = parseTags(e.tagsText);
    const options = [];
    const addOption = (tag) => {
      if (tag && !options.includes(tag)) options.push(tag);
    };
    for (const t of selected) addOption(t);
    let adding = false;
    let closed = false;

    const overlay = el('div', 'tag-sheet-overlay');
    const sheet = el('div', 'tag-sheet');
    overlay.appendChild(sheet);

    const close = () => {
      if (closed) return;
      closed = true;
      overlay.remove();
    };
    overlay.addEventListener('mousedown', (ev) => {
      if (ev.target === overlay) close();
    });

    const head = el('div', 'tag-sheet-head');
    head.appendChild(el('span', 'tag-sheet-title', '关联标签'));
    const addBtn = el('button', 'tag-sheet-add', '添加');
    addBtn.type = 'button';
    head.appendChild(addBtn);
    sheet.appendChild(head);

    const addRow = el('div', 'tag-sheet-addrow');
    addRow.hidden = true;
    const input = el('input');
    input.type = 'text';
    input.placeholder = '新标签名（多个用逗号分隔）';
    input.setAttribute('aria-label', '新标签名');
    const okBtn = el('button', 'ghost tag-sheet-ok', '确定');
    okBtn.type = 'button';
    addRow.appendChild(input);
    addRow.appendChild(okBtn);
    sheet.appendChild(addRow);
    const hint = el('div', 'tag-sheet-hint', '');
    hint.hidden = true;
    sheet.appendChild(hint);

    const list = el('div', 'tag-sheet-list');
    sheet.appendChild(list);

    const saveBtn = el('button', 'primary tag-sheet-save', '保存');
    saveBtn.type = 'button';
    sheet.appendChild(saveBtn);

    function renderOptions() {
      list.textContent = '';
      if (options.length === 0) {
        list.appendChild(el('div', 'tag-sheet-empty', '还没有标签，点右上角「添加」新建一个'));
        return;
      }
      for (const tag of options) {
        const on = selected.includes(tag);
        const chip = el('button', 'tag-option' + (on ? ' on' : ''), tag);
        chip.type = 'button';
        chip.setAttribute('role', 'checkbox');
        chip.setAttribute('aria-checked', on ? 'true' : 'false');
        chip.title = tag;
        chip.addEventListener('click', () => {
          const idx = selected.indexOf(tag);
          if (idx >= 0) selected.splice(idx, 1);
          else selected.push(tag);
          renderOptions();
        });
        list.appendChild(chip);
      }
    }

    function setAdding(on) {
      adding = on;
      addRow.hidden = !on;
      hint.hidden = true;
      addBtn.textContent = on ? '取消' : '添加';
      if (on) {
        input.value = '';
        input.focus();
      }
    }

    function confirmAdd() {
      const parts = parseTagInput(input.value);
      if (parts.length === 0) {
        hint.textContent = '请输入标签名';
        hint.hidden = false;
        input.focus();
        return;
      }
      hint.hidden = true;
      for (const tag of parts) {
        addOption(tag);
        if (!selected.includes(tag)) selected.push(tag);
      }
      input.value = '';
      setAdding(false);
      renderOptions();
    }

    addBtn.addEventListener('click', () => setAdding(!adding));
    okBtn.addEventListener('click', confirmAdd);
    input.addEventListener('input', () => {
      hint.hidden = true;
    });
    input.addEventListener('keydown', (ev) => {
      if (ev.key === 'Enter') {
        ev.preventDefault();
        confirmAdd();
      }
    });
    saveBtn.addEventListener('click', () => {
      e.tagsText = selected.join(', ');
      close();
      captureEditForm();
      renderEdit();
    });

    renderOptions();
    app.appendChild(overlay);
    // 全库未删除条目的标签（含笔记等所有类型，中文排序），对齐 Android 面板的可选范围
    send({ type: 'pv:tags' }).then((res) => {
      if (closed) return;
      const all = res && res.ok && Array.isArray(res.tags) ? res.tags.slice() : [];
      for (const t of selected) if (!all.includes(t)) all.push(t);
      options.length = 0;
      for (const t of all) addOption(t);
      renderOptions();
    });
  }

  function renderEdit() {
    const e = state.edit;
    if (!e) return;
    const def = T.typeDef(e.type);
    const saveBtn = el('button', 'pill-btn', '保存');
    saveBtn.type = 'button';
    saveBtn.style.background = 'var(--accent)';
    saveBtn.style.color = '#ffffff';
    saveBtn.id = 'btn-edit-save';
    saveBtn.addEventListener('click', saveEdit);
    subShell((e.isNew ? '新建' : '编辑') + def.label, [saveBtn], (body) => {
      // 类型选择
      const grid = el('div', 'type-grid');
      for (const td of T.TYPE_DEFS) {
        const cell = el('button', 'type-cell' + (td.type === e.type ? ' active' : ''));
        cell.type = 'button';
        cell.appendChild(el('span', 'te', td.emoji));
        cell.appendChild(el('span', null, td.label));
        cell.addEventListener('click', () => {
          captureEditForm();
          if (e.type === 'note' && td.type !== 'note') {
            // 保留内容到 fields.content
            e.fields.content = e.content;
          }
          e.type = td.type;
          if (td.type === 'note') e.content = e.fields.content || e.content || '';
          renderEdit();
        });
        grid.appendChild(cell);
      }
      body.appendChild(grid);

      // 标题
      const tf = el('div', 'edit-field');
      tf.appendChild(el('label', null, '标题（必填）'));
      const titleInput = el('input');
      titleInput.id = 'edit-title';
      titleInput.type = 'text';
      titleInput.value = e.title;
      titleInput.placeholder = '标题';
      tf.appendChild(titleInput);
      body.appendChild(tf);

      if (e.type === 'note') {
        const cf = el('div', 'edit-field');
        cf.appendChild(el('label', null, '记点什么…（支持 Markdown，可插入图片/附件）'));
        const ta = el('textarea');
        ta.id = 'edit-content';
        ta.rows = 8;
        ta.value = e.content;
        ta.addEventListener('input', () => {
          e.content = ta.value;
        });
        cf.appendChild(ta);
        body.appendChild(cf);

        // 图片 / 附件操作
        const mediaCard = el('div', 'detail-card');
        mediaCard.id = 'edit-media';
        const imgBtn = el('button', 'ghost', '插入图片');
        imgBtn.type = 'button';
        imgBtn.addEventListener('click', () => $('edit-img-file').click());
        const attBtn = el('button', 'ghost', '添加附件');
        attBtn.type = 'button';
        attBtn.style.marginLeft = '6px';
        attBtn.addEventListener('click', () => $('edit-att-file').click());
        const rowBtns = el('div', 'row-btns');
        rowBtns.appendChild(imgBtn);
        rowBtns.appendChild(attBtn);
        mediaCard.appendChild(rowBtns);
        const imgFile = el('input');
        imgFile.type = 'file';
        imgFile.id = 'edit-img-file';
        imgFile.accept = 'image/*';
        imgFile.multiple = true;
        imgFile.hidden = true;
        imgFile.addEventListener('change', onPickImages);
        mediaCard.appendChild(imgFile);
        const attFile = el('input');
        attFile.type = 'file';
        attFile.id = 'edit-att-file';
        attFile.multiple = true;
        attFile.hidden = true;
        attFile.addEventListener('change', onPickAtts);
        mediaCard.appendChild(attFile);
        const mediaList = el('div');
        mediaList.id = 'edit-media-list';
        mediaCard.appendChild(mediaList);
        body.appendChild(mediaCard);
        renderEditMedia();
      } else {
        for (const fd of T.TYPE_FIELDS[e.type] || []) {
          const f = el('div', 'edit-field');
          f.appendChild(el('label', null, fd.label));
          const row = el('div', 'input-row');
          const input = fd.kind === 'MULTILINE' ? el('textarea') : el('input');
          if (fd.kind !== 'MULTILINE') {
            input.type = fd.kind === 'PASSWORD' || fd.kind === 'SECRET' ? 'password' : 'text';
          }
          input.id = 'ef-' + fd.key;
          input.value = e.fields[fd.key] || '';
          if (fd.kind === 'MULTILINE') input.rows = 3;
          row.appendChild(input);
          if (fd.kind === 'PASSWORD' || fd.kind === 'SECRET') {
            const eye = el('button', 'icon-btn', '👁');
            eye.type = 'button';
            eye.title = '显示/隐藏';
            eye.addEventListener('click', () => {
              input.type = input.type === 'password' ? 'text' : 'password';
            });
            row.appendChild(eye);
          }
          if (fd.kind === 'PASSWORD') {
            const gen = el('button', 'icon-btn', '🎲');
            gen.type = 'button';
            gen.title = '生成密码';
            gen.addEventListener('click', () => {
              captureEditForm();
              openGenerator(fd.key);
            });
            row.appendChild(gen);
          }
          f.appendChild(row);
          body.appendChild(f);
        }
      }

      // 自定义字段
      const ef = el('div', 'edit-field');
      ef.appendChild(el('label', null, '自定义字段'));
      const entriesWrap = el('div');
      entriesWrap.id = 'edit-entries';
      for (const entry of e.entries) entriesWrap.appendChild(entryRow(entry));
      ef.appendChild(entriesWrap);
      const addEntry = el('button', 'ghost', '＋ 添加字段');
      addEntry.type = 'button';
      addEntry.addEventListener('click', () => {
        e.entries.push({ key: '', value: '', secret: false });
        entriesWrap.appendChild(entryRow(e.entries[e.entries.length - 1]));
      });
      ef.appendChild(addEntry);
      body.appendChild(ef);

      // 标签：已选 chips + 按钮，点开「关联标签」面板点选已有标签 / 添加新标签
      const tagField = el('div', 'edit-field');
      tagField.appendChild(el('label', null, '标签'));
      const curTags = parseTags(e.tagsText);
      const tagRow = el('div', 'tag-edit-row');
      if (curTags.length === 0) {
        tagRow.appendChild(el('span', 'tag-edit-empty', '未添加标签'));
      } else {
        const chips = el('div', 'tag-edit-chips');
        for (const t of curTags) {
          const chip = el('span', 'tag-chip tag-chip-click', t);
          chip.title = t;
          chip.addEventListener('click', () => {
            captureEditForm();
            openTagSheet();
          });
          chips.appendChild(chip);
        }
        tagRow.appendChild(chips);
      }
      const tagBtn = el('button', 'ghost tag-edit-btn', curTags.length ? '编辑' : '选择标签');
      tagBtn.type = 'button';
      tagBtn.addEventListener('click', () => {
        captureEditForm();
        openTagSheet();
      });
      tagRow.appendChild(tagBtn);
      tagField.appendChild(tagRow);
      body.appendChild(tagField);

      // 收藏
      const favRow = el('label', 'check-row');
      const favInput = el('input');
      favInput.type = 'checkbox';
      favInput.id = 'edit-fav';
      favInput.checked = e.favorite;
      favRow.appendChild(favInput);
      favRow.appendChild(el('span', null, '收藏'));
      body.appendChild(favRow);
    });
  }

  function entryRow(entry) {
    const row = el('div', 'entry-row');
    const k = el('input', 'entry-key');
    k.type = 'text';
    k.placeholder = '字段名称';
    k.value = entry.key || '';
    const v = el('input', 'entry-val');
    v.type = 'text';
    v.placeholder = '字段值';
    v.value = entry.value || '';
    const s = el('input', 'entry-secret');
    s.type = 'checkbox';
    s.title = '敏感字段';
    s.checked = !!entry.secret;
    const del = el('button', 'del', '×');
    del.type = 'button';
    del.addEventListener('click', () => {
      row.remove();
      const list = state.edit.entries;
      const idx = list.indexOf(entry);
      if (idx >= 0) list.splice(idx, 1);
    });
    row.appendChild(k);
    row.appendChild(v);
    row.appendChild(s);
    row.appendChild(del);
    return row;
  }

  function renderEditMedia() {
    const e = state.edit;
    const wrap = $('edit-media-list');
    if (!wrap || !e) return;
    wrap.textContent = '';
    const bins = e.existingBinaries || {};
    const pending = new Map(e.pendingBinaries.map((b) => [b.name, b.data]));
    const imgIds = T.extractImageIds(e.content || '');
    for (const id of imgIds) {
      const name = T.imageBinaryName(id);
      const b64 = pending.get(name) || bins[name];
      const row = el('div', 'att-row');
      if (b64) {
        const img = el('img', 'media-thumb');
        img.src = dataUrlOf(b64);
        row.appendChild(img);
      } else {
        row.appendChild(el('span', 'media-thumb'));
      }
      row.appendChild(el('span', 'att-name', '图片 ' + id));
      const del = el('button', 'ghost', '移除');
      del.type = 'button';
      del.addEventListener('click', () => {
        const ta = $('edit-content');
        const cur = ta ? ta.value : e.content;
        const re = new RegExp('!\\[[^\\[\\]]*\\]\\(monica-image://' + id.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + '\\)', 'g');
        e.content = cur.replace(re, '').replace(/\n{3,}/g, '\n\n');
        if (ta) ta.value = e.content;
        renderEditMedia();
      });
      row.appendChild(del);
      wrap.appendChild(row);
    }
    for (const att of e.atts) {
      const row = el('div', 'att-row');
      row.appendChild(el('span', 'att-name', '📎 ' + att.name));
      const del = el('button', 'ghost', '移除');
      del.type = 'button';
      del.addEventListener('click', () => {
        e.atts = e.atts.filter((a) => a.id !== att.id);
        renderEditMedia();
      });
      row.appendChild(del);
      wrap.appendChild(row);
    }
    if (!imgIds.length && !e.atts.length) {
      wrap.appendChild(el('div', 'hist-row', '还没有图片或附件'));
    }
  }

  async function compressImage(file) {
    const MAX = 1080;
    let bitmap;
    try {
      bitmap = await createImageBitmap(file);
    } catch (_) {
      return null;
    }
    let w = bitmap.width;
    let h = bitmap.height;
    if (w > MAX || h > MAX) {
      const s = MAX / Math.max(w, h);
      w = Math.max(1, Math.round(w * s));
      h = Math.max(1, Math.round(h * s));
    }
    let blob = null;
    try {
      const canvas = new OffscreenCanvas(w, h);
      const ctx = canvas.getContext('2d');
      ctx.drawImage(bitmap, 0, 0, w, h);
      blob = await canvas.convertToBlob({ type: 'image/webp', quality: 0.9 });
    } catch (_) {
      blob = null;
    }
    if (!blob) {
      const canvas = document.createElement('canvas');
      canvas.width = w;
      canvas.height = h;
      canvas.getContext('2d').drawImage(bitmap, 0, 0, w, h);
      blob = await new Promise((resolve) => canvas.toBlob((b) => resolve(b), 'image/webp', 0.9));
    }
    if (!blob) return null;
    return new Uint8Array(await blob.arrayBuffer());
  }

  async function onPickImages(ev) {
    const e = state.edit;
    const files = Array.from((ev.target && ev.target.files) || []);
    ev.target.value = '';
    if (!e || !files.length) return;
    const ta = $('edit-content');
    for (const file of files) {
      const bytes = await compressImage(file);
      if (!bytes) {
        toast('无法读取图片：' + file.name, 'error');
        continue;
      }
      const id = T.newId();
      e.pendingBinaries.push({ name: T.imageBinaryName(id), data: bytesToBase64(bytes) });
      const ref = '![](monica-image://' + id + ')';
      const cur = ta ? ta.value : e.content;
      e.content = cur.trim() ? cur.replace(/\s*$/, '') + '\n\n' + ref + '\n' : ref + '\n';
      if (ta) ta.value = e.content;
    }
    renderEditMedia();
  }

  async function onPickAtts(ev) {
    const e = state.edit;
    const files = Array.from((ev.target && ev.target.files) || []);
    ev.target.value = '';
    if (!e || !files.length) return;
    for (const file of files) {
      if (file.size > 25 * 1024 * 1024) {
        toast('附件超过 25MB，已跳过：' + file.name, 'error');
        continue;
      }
      const bytes = new Uint8Array(await file.arrayBuffer());
      const id = T.newId();
      const att = { id, name: file.name || '附件' };
      e.atts.push(att);
      e.pendingBinaries.push({ name: T.attBinaryName(att), data: bytesToBase64(bytes) });
    }
    renderEditMedia();
  }

  async function saveEdit() {
    const e = state.edit;
    if (!e) return;
    captureEditForm();
    if (!String(e.title || '').trim()) {
      toast('请填写标题', 'error');
      return;
    }
    const entryError = T.validateEntries(e.entries);
    if (entryError) {
      toast(entryError, 'error');
      return;
    }
    const fields = Object.assign({}, e.originalFields);
    for (const def of T.TYPE_FIELDS[e.type] || []) {
      const v = e.fields[def.key];
      if (v == null || String(v) === '') delete fields[def.key];
      else fields[def.key] = String(v);
    }
    if (e.type === 'note') {
      fields.content = e.content || '';
      if (e.atts.length) fields.atts = T.encodeAtts(e.atts);
      else delete fields.atts;
    } else {
      delete fields.atts;
    }
    for (const k of Object.keys(fields)) {
      if (fields[k] == null || String(fields[k]) === '') delete fields[k];
    }
    const tags = parseTags(e.tagsText);
    const item = {
      id: e.id,
      type: e.type,
      title: String(e.title).trim(),
      favorite: !!e.favorite,
      tags,
      fields,
      entries: e.entries.filter((x) => x.key && String(x.key).trim()),
    };
    const btn = $('btn-edit-save');
    if (btn) {
      btn.disabled = true;
      btn.textContent = '保存中…';
    }
    const res = await send({
      type: 'pv:item-save',
      isNew: e.isNew,
      item,
      binaries: e.pendingBinaries.length ? { add: e.pendingBinaries } : null,
    });
    if (btn) {
      btn.disabled = false;
      btn.textContent = '保存';
    }
    if (!res || !res.ok) {
      toast((res && res.error) || '保存失败', 'error');
      return;
    }
    toast(res.warning || (e.isNew ? '已保存' : '已更新'), res.warning ? 'error' : 'ok');
    state.sub = null;
    state.subHistory = [];
    state.detail = null;
    state.edit = null;
    delete state.binaries[e.id];
    closeSubUI();
    await refresh();
    await loadList('password');
    await loadList('note');
  }

  // ---------- 生成器 ----------

  function openGenerator(target) {
    if (state.sub) state.subHistory.push(state.sub);
    state.sub = { name: 'generator', target: target || null, opt: { len: 20, upper: true, lower: true, digits: true, symbols: false, confusable: false }, password: '' };
    renderSub();
  }

  function renderGenerator() {
    const g = state.sub;
    subShell('密码生成器', [], (body) => {
      const pwBox = el('div', 'pw-box', g.password || '点击生成');
      body.appendChild(pwBox);
      const acts = el('div', 'actions-row');
      const regen = el('button', 'ghost', '重新生成');
      regen.type = 'button';
      const copy = el('button', 'ghost', '复制');
      copy.type = 'button';
      acts.appendChild(regen);
      acts.appendChild(copy);
      if (g.target) {
        const use = el('button', 'primary', '使用此密码');
        use.type = 'button';
        use.addEventListener('click', () => {
          if (!g.password) return;
          if (state.edit) state.edit.fields[g.target] = g.password;
          state.sub = state.subHistory.pop() || null;
          if (state.sub && state.sub.name === 'edit') renderSub();
          else {
            state.sub = null;
            closeSubUI();
            render();
          }
        });
        acts.appendChild(use);
      }
      body.appendChild(acts);

      const lenRow = el('div', 'edit-field');
      lenRow.appendChild(el('label', null, '长度：' + g.opt.len));
      const rangeWrap = el('div', 'range-row');
      const range = el('input');
      range.type = 'range';
      range.min = '1';
      range.max = '128';
      range.value = String(g.opt.len);
      const num = el('input');
      num.type = 'number';
      num.min = '1';
      num.max = '256';
      num.value = String(g.opt.len);
      const setLen = (v) => {
        g.opt.len = Math.max(1, Math.min(256, Math.floor(Number(v) || 1)));
        range.value = String(Math.min(128, g.opt.len));
        num.value = String(g.opt.len);
        lenRow.querySelector('label').textContent = '长度：' + g.opt.len;
        regen.click();
      };
      range.addEventListener('input', () => setLen(range.value));
      num.addEventListener('change', () => setLen(num.value));
      rangeWrap.appendChild(range);
      rangeWrap.appendChild(num);
      lenRow.appendChild(rangeWrap);
      body.appendChild(lenRow);

      const card = el('div', 'detail-card');
      const opts = [
        ['upper', '大写字母 A-Z'],
        ['lower', '小写字母 a-z'],
        ['digits', '数字 0-9'],
        ['symbols', '符号 ' + PV.pwgen.SYMBOLS],
        ['confusable', '允许易混字符 0 1 I O l o'],
      ];
      for (const [key, label] of opts) {
        const row = el('label', 'check-row');
        const cb = el('input');
        cb.type = 'checkbox';
        cb.checked = !!g.opt[key];
        cb.addEventListener('change', () => {
          g.opt[key] = cb.checked;
          regen.click();
        });
        row.appendChild(cb);
        row.appendChild(el('span', null, label));
        card.appendChild(row);
      }
      body.appendChild(card);

      regen.addEventListener('click', () => {
        const p = PV.pwgen.gen(g.opt.len, {
          upper: g.opt.upper,
          lower: g.opt.lower,
          digits: g.opt.digits,
          symbols: g.opt.symbols,
          includeConfusable: g.opt.confusable,
        });
        g.password = p;
        pwBox.textContent = p;
      });
      copy.addEventListener('click', () => g.password && copyText(g.password, '密码'));
      regen.click();
    });
  }

  // ---------- 安全体检 ----------

  function renderAudit() {
    subShell('安全体检', [], (body) => {
      const loading = loadingEl('正在体检…');
      body.appendChild(loading);
      send({ type: 'pv:audit' }).then((res) => {
        if (!state.sub || state.sub.name !== 'audit') return;
        body.textContent = '';
        if (!res || !res.ok) {
          body.appendChild(el('div', 'empty', (res && res.error) || '体检失败'));
          return;
        }
        const r = res.report;
        const summary = el('div', 'detail-card');
        summary.appendChild(el('div', 'field-value', '密码条目 ' + r.total + ' 条 · 待处理 ' + r.todoCount + ' 项'));
        summary.appendChild(el('div', 'hist-row', '弱密码 ' + r.weak.length + ' · 重复组 ' + r.reused.length + ' · 长期未改 ' + r.stale.length + ' · 未开 2FA ' + r.no2fa.length));
        body.appendChild(summary);
        if (r.todoCount === 0 && r.no2fa.length === 0) {
          body.appendChild(el('div', 'empty', '很好，没有发现需要处理的问题'));
          return;
        }
        const addList = (title, items) => {
          const card = el('div', 'audit-group');
          card.appendChild(el('h3', null, title));
          const box = el('div', 'detail-card');
          for (const it of items) {
            box.appendChild(briefRow(it, () => openDetail(it.id)));
          }
          card.appendChild(box);
          body.appendChild(card);
        };
        if (r.weak.length) addList('弱密码（' + r.weak.length + '）', r.weak);
        if (r.reused.length) {
          for (const group of r.reused) {
            addList('重复密码 · ' + group.length + ' 条共用', group);
          }
        }
        if (r.stale.length) addList('超过 180 天未改（' + r.stale.length + '）', r.stale);
        if (r.no2fa.length) addList('未开启 2FA（' + r.no2fa.length + '，仅提示）', r.no2fa);
      });
    });
  }

  function briefRow(item, onClick) {
    const row = el('div', 'list-item-row');
    const def = T.typeDef(item.type);
    const main = el('button', 'lr-main');
    main.type = 'button';
    main.appendChild(el('span', 'lr-title', def.emoji + ' ' + item.title));
    main.appendChild(el('span', 'lr-sub', item.summary || def.label));
    main.addEventListener('click', onClick);
    row.appendChild(main);
    return row;
  }

  // ---------- 回收站 ----------

  function openTrash() {
    pushSub({ name: 'trash' });
  }

  function renderTrash() {
    subShell('回收站', [], (body) => {
      const loading = loadingEl('读取中…');
      body.appendChild(loading);
      send({ type: 'pv:trash-list' }).then((res) => {
        if (!state.sub || state.sub.name !== 'trash') return;
        body.textContent = '';
        if (!res || !res.ok) {
          body.appendChild(el('div', 'empty', (res && res.error) || '读取失败'));
          return;
        }
        if (!res.items.length) {
          body.appendChild(el('div', 'empty', '回收站是空的'));
          return;
        }
        const emptyBtn = el('button', 'danger-btn', '清空回收站（' + res.items.length + '）');
        emptyBtn.type = 'button';
        emptyBtn.addEventListener('click', async () => {
          if (!(await confirmDialog('永久删除回收站里的 ' + res.items.length + ' 条？此操作不可恢复。', { danger: true, okText: '永久删除' }))) return;
          const r = await send({ type: 'pv:trash-empty' });
          if (r && r.ok) {
            toast('已永久删除 ' + (r.removed || 0) + ' 条', 'ok');
            await refreshStatusOnly();
            renderTrash();
            refresh();
          } else toast((r && r.error) || '清空失败', 'error');
        });
        body.appendChild(emptyBtn);
        const card = el('div', 'detail-card');
        for (const it of res.items) {
          const def = T.typeDef(it.type);
          const row = el('div', 'list-item-row');
          const main = el('div', 'lr-main');
          main.appendChild(el('span', 'lr-title', def.emoji + ' ' + it.title));
          main.appendChild(el('span', 'lr-sub', def.label + ' · 删除于 ' + fmtTime(it.updatedAt)));
          row.appendChild(main);
          const restore = el('button', 'small', '恢复');
          restore.type = 'button';
          restore.addEventListener('click', async () => {
            const r = await send({ type: 'pv:item-restore', id: it.id });
            if (r && r.ok) {
              toast('已恢复「' + it.title + '」', 'ok');
              await refresh();
              await loadList('password');
              await loadList('note');
              renderTrash();
            } else toast((r && r.error) || '恢复失败', 'error');
          });
          const purge = el('button', 'small danger', '彻底删除');
          purge.type = 'button';
          purge.addEventListener('click', async () => {
            if (!(await confirmDialog('永久删除「' + T.dialogTitle(it.title) + '」？不可恢复。', { danger: true, okText: '永久删除' }))) return;
            const r = await send({ type: 'pv:item-purge', id: it.id });
            if (r && r.ok) {
              toast('已永久删除', 'ok');
              await refresh();
              renderTrash();
            } else toast((r && r.error) || '删除失败', 'error');
          });
          row.appendChild(restore);
          row.appendChild(purge);
          card.appendChild(row);
        }
        body.appendChild(card);
      });
    });
  }

  // ---------- 设置子页 ----------

  function renderLockedSettingsSub() {
    subShell('设置', [], (body) => {
      buildDavForm(body);
      buildLocalImport(body);
      buildVersionCheck(body);
    });
  }

  function buildLocalImport(body) {
    const card = el('div', 'detail-card');
    card.appendChild(el('div', 'field-label', '本地导入（离线 / 应急）'));
    const fileField = el('div', 'edit-field');
    fileField.appendChild(el('label', null, '选择 .kdbx 或 .pvault 文件'));
    const file = el('input');
    file.type = 'file';
    file.accept = '.kdbx,.pvault,.bin';
    fileField.appendChild(file);
    card.appendChild(fileField);
    const passField = el('div', 'edit-field');
    passField.appendChild(el('label', null, '文件密码（主密码 / 同步库密码）'));
    const pass = el('input');
    pass.type = 'password';
    passField.appendChild(pass);
    card.appendChild(passField);
    const msg = el('div', 'msg');
    msg.hidden = true;
    const row = el('div', 'row-btns');
    const btn = el('button', 'primary', '导入并解锁');
    btn.type = 'button';
    row.appendChild(btn);
    card.appendChild(row);
    card.appendChild(msg);
    body.appendChild(card);
    const setMsg = (t, k) => {
      msg.textContent = t;
      msg.className = 'msg' + (k ? ' ' + k : '');
      msg.hidden = false;
    };
    btn.addEventListener('click', async () => {
      const f = file.files && file.files[0];
      const password = pass.value;
      if (!f) return setMsg('请先选择 .kdbx 或 .pvault 文件', 'error');
      if (!password) return setMsg('请输入文件密码', 'error');
      btn.disabled = true;
      setMsg('读取并解密中…', 'info');
      try {
        const buf = await f.arrayBuffer();
        const format = /\.pvault$/i.test(f.name) ? 'pvault' : 'kdbx';
        const res = await send({ type: 'pv:import-local', format, data: bytesToBase64(buf), password });
        if (res && res.ok) {
          setMsg('已导入并解锁，共 ' + res.count + ' 条' + (res.warning ? '。' + res.warning : ''), 'ok');
          pass.value = '';
          await refresh();
        } else setMsg((res && res.error) || '导入失败', 'error');
      } catch (e) {
        setMsg('读取文件失败：' + ((e && e.message) || e), 'error');
      }
      btn.disabled = false;
    });
  }

  function buildVersionCheck(body) {
    const st = state.status || {};
    const card = el('div', 'detail-card');
    card.appendChild(el('div', 'field-label', '版本与更新'));
    card.appendChild(el('div', 'field-value', 'PassVault 浏览器扩展 v' + (st.version || '?')));
    const row = el('div', 'row-btns');
    const check = el('button', 'ghost', '检查更新');
    check.type = 'button';
    row.appendChild(check);
    card.appendChild(row);
    const msg = el('div', 'msg');
    msg.hidden = true;
    card.appendChild(msg);
    const link = el('a', 'link-btn', '');
    link.hidden = true;
    link.target = '_blank';
    link.rel = 'noopener';
    card.appendChild(link);
    body.appendChild(card);
    check.addEventListener('click', async () => {
      check.disabled = true;
      msg.hidden = false;
      msg.className = 'msg info';
      msg.textContent = '正在检查…';
      const res = await send({ type: 'pv:check-update' });
      check.disabled = false;
      if (res && res.ok) {
        if (res.hasUpdate) {
          msg.className = 'msg ok';
          msg.textContent = '发现新版本 v' + res.latest + '（当前 v' + res.current + '）';
          link.href = res.url || res.releaseUrl || '#';
          link.textContent = '下载 v' + res.latest;
          link.hidden = false;
        } else {
          msg.className = 'msg ok';
          msg.textContent = '已是最新版本（v' + res.current + '）';
          link.hidden = true;
        }
      } else {
        msg.className = 'msg error';
        msg.textContent = (res && res.error) || '检查更新失败';
      }
    });
  }

  function buildDavForm(body) {
    const card = el('div', 'detail-card');
    card.appendChild(el('div', 'field-label', 'WebDAV 同步'));
      const mk = (label, type, placeholder) => {
        const f = el('div', 'edit-field');
        f.appendChild(el('label', null, label));
        const i = el('input');
        i.type = type || 'text';
        i.placeholder = placeholder || '';
        f.appendChild(i);
        card.appendChild(f);
        return i;
      };
      const url = mk('服务器地址', 'url', 'https://dav.example.com');
      const user = mk('账号', 'text');
      const pass = mk('密码 / 应用密码', 'password');
      const dir = mk('同步目录', 'text', 'passvault');
      const msg = el('div', 'msg');
      msg.hidden = true;
      const row = el('div', 'row-btns');
      const test = el('button', 'ghost', '测试连接');
      test.type = 'button';
      const save = el('button', 'primary', '保存配置');
      save.type = 'button';
      row.appendChild(test);
      row.appendChild(save);
      card.appendChild(row);
      card.appendChild(msg);
      body.appendChild(card);
      const setMsg = (t, k) => {
        msg.textContent = t;
        msg.className = 'msg' + (k ? ' ' + k : '');
        msg.hidden = false;
      };
      send({ type: 'pv:config-get' }).then((res) => {
        if (!res || !res.ok) return;
        const cfg = res.config || {};
        url.value = cfg.davUrl || '';
        user.value = cfg.davUser || '';
        pass.value = cfg.davPass || '';
        pass.placeholder = !cfg.davPass && cfg.hasDavPass ? '已保存（留空保持不变）' : '';
        dir.value = cfg.davDir || 'passvault';
      });
      const formCfg = () => ({ davUrl: url.value.trim(), davUser: user.value, davPass: pass.value, davDir: dir.value.trim() || 'passvault' });
      test.addEventListener('click', async () => {
        test.disabled = true;
        setMsg('测试中…', 'info');
        const res = await send({ type: 'pv:config-test', config: formCfg() });
        test.disabled = false;
        if (res && res.ok) setMsg('连接成功', 'ok');
        else setMsg((res && res.error) || '连接失败', 'error');
      });
      save.addEventListener('click', async () => {
        save.disabled = true;
        const res = await send({ type: 'pv:config-save', config: formCfg() });
        save.disabled = false;
        if (res && res.ok) {
          setMsg(res.pendingPassEncrypt ? '配置已保存（解锁后加密保存 WebDAV 密码）' : '配置已保存', 'ok');
          await refreshStatusOnly();
        } else setMsg((res && res.error) || '保存失败', 'error');
      });

  }

  function renderSyncSub() {
    subShell('同步与自动锁定', [], (body) => {
      const st = state.status || {};
      const prefs = st.prefs || { autoSync: true, autoLockMin: 0 };
      buildDavForm(body);

      // 自动同步
      const autoCard = el('div', 'detail-card');
      const autoRow = el('div', 'toggle-row');
      const autoMain = el('div', null);
      autoMain.appendChild(el('div', 't-label', '自动同步'));
      autoMain.appendChild(el('div', 't-sub', '保存条目后立即上传 WebDAV；关闭后只写本地缓存'));
      autoRow.appendChild(autoMain);
      const sw = el('label', 'switch');
      const cb = el('input');
      cb.type = 'checkbox';
      cb.checked = prefs.autoSync !== false;
      sw.appendChild(cb);
      sw.appendChild(el('span'));
      autoRow.appendChild(sw);
      autoCard.appendChild(autoRow);
      cb.addEventListener('change', async () => {
        const r = await send({ type: 'pv:prefs-save', prefs: { autoSync: cb.checked } });
        if (r && r.ok) {
          state.status.prefs = r.prefs;
          toast(cb.checked ? '已开启自动同步' : '已关闭自动同步（只写本地缓存）', 'ok');
        }
      });
      body.appendChild(autoCard);

      // 自动锁定
      const lockCard = el('div', 'detail-card');
      lockCard.appendChild(el('div', 'field-label', '自动锁定（最后一次操作后）'));
      const seg = el('div', 'seg');
      const opts = [
        [0, '关闭'],
        [1, '1 分钟'],
        [5, '5 分钟'],
        [15, '15 分钟'],
        [30, '30 分钟'],
      ];
      for (const [val, label] of opts) {
        const b = el('button', val === Number(prefs.autoLockMin) ? 'active' : '', label);
        b.type = 'button';
        b.addEventListener('click', async () => {
          const r = await send({ type: 'pv:prefs-save', prefs: { autoLockMin: val } });
          if (r && r.ok) {
            state.status.prefs = r.prefs;
            for (const x of seg.children) x.classList.remove('active');
            b.classList.add('active');
            toast(val === 0 ? '已关闭自动锁定' : '自动锁定：' + label, 'ok');
          }
        });
        seg.appendChild(b);
      }
      lockCard.appendChild(seg);
      body.appendChild(lockCard);

      // 浏览器重启后保持解锁
      const keepCard = el('div', 'detail-card');
      const keepRow = el('div', 'toggle-row');
      const keepMain = el('div', null);
      keepMain.appendChild(el('div', 't-label', '浏览器重启后保持解锁'));
      keepMain.appendChild(el('div', 't-sub', '在本机加密保存解锁会话，浏览器重启后无需重新输入主密码；关闭后重启浏览器需重新解锁'));
      keepRow.appendChild(keepMain);
      const keepSw = el('label', 'switch');
      const keepCb = el('input');
      keepCb.type = 'checkbox';
      keepCb.id = 'toggle-keep-unlocked';
      keepCb.checked = prefs.keepUnlocked !== false;
      keepSw.appendChild(keepCb);
      keepSw.appendChild(el('span'));
      keepRow.appendChild(keepSw);
      keepCard.appendChild(keepRow);
      body.appendChild(keepCard);
      keepCb.addEventListener('change', async () => {
        const r = await send({ type: 'pv:prefs-save', prefs: { keepUnlocked: keepCb.checked } });
        if (r && r.ok) {
          state.status.prefs = r.prefs;
          toast(keepCb.checked ? '已开启：浏览器重启后保持解锁' : '已关闭：重启浏览器后需重新输入主密码', 'ok');
        }
      });

      const syncBtn = el('button', 'primary', '立即同步');
      syncBtn.type = 'button';
      syncBtn.addEventListener('click', async () => {
        syncBtn.disabled = true;
        toast('同步中…');
        const r = await send({ type: 'pv:sync' });
        syncBtn.disabled = false;
        if (r && r.ok) {
          toast(r.action === 'synced' ? '已同步到 WebDAV' : '已是最新', 'ok');
          await refresh();
          await loadList('password');
          await loadList('note');
        } else toast((r && r.error) || '同步失败', 'error');
      });
      body.appendChild(syncBtn);
    });
  }

  function renderAppearanceSub() {
    subShell('外观与主题', [], (body) => {
      const prefs = (state.status && state.status.prefs) || { theme: 'system' };
      const card = el('div', 'detail-card');
      const opts = [
        ['system', '跟随系统'],
        ['light', '浅色'],
        ['dark', '深色'],
      ];
      for (const [val, label] of opts) {
        const row = el('label', 'choice-row');
        const rb = el('input');
        rb.type = 'radio';
        rb.name = 'theme';
        rb.value = val;
        rb.checked = (prefs.theme || 'system') === val;
        rb.addEventListener('change', async () => {
          const r = await send({ type: 'pv:prefs-save', prefs: { theme: val } });
          if (r && r.ok) {
            state.status.prefs = r.prefs;
            applyTheme();
            renderSettingsSummaries();
            toast('主题：' + label, 'ok');
          }
        });
        row.appendChild(rb);
        row.appendChild(el('span', null, label));
        card.appendChild(row);
      }
      body.appendChild(card);

      const favCard = el('div', 'detail-card');
      const favRow = el('div', 'toggle-row');
      const favMain = el('div', null);
      favMain.appendChild(el('div', 't-label', '在线网站图标'));
      favMain.appendChild(el('div', 't-sub', '开启后会向第三方图标服务查询你保存的域名；默认关闭，只用本地缓存'));
      favRow.appendChild(favMain);
      const favSw = el('label', 'switch');
      const favCb = el('input');
      favCb.type = 'checkbox';
      favCb.id = 'toggle-online-icons';
      favCb.checked = !!prefs.onlineIcons;
      favSw.appendChild(favCb);
      favSw.appendChild(el('span'));
      favRow.appendChild(favSw);
      favCard.appendChild(favRow);
      body.appendChild(favCard);
      favCb.addEventListener('change', async () => {
        const r = await send({ type: 'pv:prefs-save', prefs: { onlineIcons: favCb.checked } });
        if (r && r.ok) {
          state.status.prefs = r.prefs;
          toast(favCb.checked ? '已开启在线网站图标' : '已关闭在线网站图标（只用本地缓存）', 'ok');
          if (favCb.checked) loadList('password');
        } else {
          favCb.checked = !favCb.checked;
          toast((r && r.error) || '保存失败', 'error');
        }
      });
    });
  }

  function renderDataSub() {
    subShell('备份与导入导出', [], (body) => {
      const expCard = el('div', 'detail-card');
      expCard.appendChild(el('div', 'field-label', '导出（明文，注意保管）'));
      const row = el('div', 'row-btns');
      const formats = [
        ['kdbx', 'KDBX（KeePass）'],
        ['pvault', '.pvault 文件'],
        ['json', 'Bitwarden JSON'],
        ['csv', 'CSV'],
      ];
      for (const [fmt, label] of formats) {
        const b = el('button', 'ghost', label);
        b.type = 'button';
        b.addEventListener('click', async () => {
          b.disabled = true;
          const res = await send({ type: 'pv:export', format: fmt });
          b.disabled = false;
          if (res && res.ok) {
            downloadBase64(res.filename, res.mime, res.base64);
            toast('已导出 ' + res.filename, 'ok');
          } else toast((res && res.error) || '导出失败', 'error');
        });
        row.appendChild(b);
      }
      expCard.appendChild(row);
      body.appendChild(expCard);

      const impCard = el('div', 'detail-card');
      impCard.appendChild(el('div', 'field-label', '导入（自动识别 KDBX / .pvault / Bitwarden JSON / CSV）'));
      const file = el('input');
      file.type = 'file';
      file.id = 'import-file';
      file.accept = '.kdbx,.pvault,.json,.csv,.bin';
      impCard.appendChild(file);
      const passField = el('div', 'edit-field');
      passField.style.marginTop = '8px';
      passField.appendChild(el('label', null, '文件密码（KDBX / .pvault 需要）'));
      const pass = el('input');
      pass.type = 'password';
      pass.id = 'import-pass';
      passField.appendChild(pass);
      impCard.appendChild(passField);
      const impBtn = el('button', 'primary', '导入');
      impBtn.type = 'button';
      impBtn.addEventListener('click', async () => {
        const f = file.files && file.files[0];
        if (!f) {
          toast('请先选择文件', 'error');
          return;
        }
        impBtn.disabled = true;
        const bytes = new Uint8Array(await f.arrayBuffer());
        const res = await send({ type: 'pv:import', format: 'auto', data: bytesToBase64(bytes), password: pass.value });
        impBtn.disabled = false;
        if (res && res.ok) {
          toast('已导入 ' + res.count + ' 条' + (res.skipped ? '（跳过 ' + res.skipped + ' 条损坏数据）' : ''), 'ok');
          pass.value = '';
          file.value = '';
          await refresh();
          await loadList('password');
          await loadList('note');
        } else toast((res && res.error) || '导入失败', 'error');
      });
      impCard.appendChild(impBtn);
      body.appendChild(impCard);

      const moreCard = el('div', 'detail-card');
      const trashBtn = el('button', 'ghost', '回收站');
      trashBtn.type = 'button';
      trashBtn.style.marginRight = '8px';
      trashBtn.addEventListener('click', () => pushSub({ name: 'trash' }));
      const cpBtn = el('button', 'ghost', '修改同步库密码');
      cpBtn.type = 'button';
      cpBtn.addEventListener('click', () => pushSub({ name: 'change-password' }));
      moreCard.appendChild(trashBtn);
      moreCard.appendChild(cpBtn);
      body.appendChild(moreCard);
    });
  }

  function renderChangePasswordSub() {
    subShell('修改同步库密码', [], (body) => {
      const card = el('div', 'detail-card');
      const mk = (label, id) => {
        const f = el('div', 'edit-field');
        f.appendChild(el('label', null, label));
        const i = el('input');
        i.type = 'password';
        i.id = id;
        f.appendChild(i);
        card.appendChild(f);
        return i;
      };
      const oldPw = mk('当前密码（同步库密码）', 'cp-old');
      const newPw = mk('新密码（至少 6 位）', 'cp-new');
      const newPw2 = mk('确认新密码', 'cp-new2');
      const btn = el('button', 'primary', '修改密码');
      btn.type = 'button';
      btn.id = 'btn-change-password';
      btn.addEventListener('click', async () => {
        if (!oldPw.value || !newPw.value) {
          toast('请输入当前密码和新密码', 'error');
          return;
        }
        if (newPw.value !== newPw2.value) {
          toast('两次输入的新密码不一致', 'error');
          return;
        }
        if (newPw.value.length < 6) {
          toast('新密码至少 6 位', 'error');
          return;
        }
        if (!(await confirmDialog('修改后 WebDAV 上的 passvault.kdbx 会用新密码重新加密，Android 端需要输入新密码解锁。继续？', { okText: '继续' }))) return;
        btn.disabled = true;
        const res = await send({ type: 'pv:change-password', oldPassword: oldPw.value, newPassword: newPw.value });
        btn.disabled = false;
        if (res && res.ok) {
          toast('密码已修改', 'ok');
          await refresh();
          backSub();
        } else toast((res && res.error) || '修改失败', 'error');
      });
      card.appendChild(btn);
      body.appendChild(card);
      body.appendChild(el('p', 'hint', '修改的是 WebDAV 上 passvault.kdbx 的同步库密码（扩展解锁用的密码）。Android 端下次同步时需要用新密码解锁；本机缓存也会用新密码重新加密。'));
    });
  }

  function renderAboutSub() {
    subShell('关于与更新', [], (body) => {
      const st = state.status || {};
      const card = el('div', 'detail-card');
      card.appendChild(el('div', 'field-value', 'PassVault 浏览器扩展 v' + (st.version || '?')));
      card.appendChild(el('div', 'hist-row', '与 Android 端共用 WebDAV 上的 passvault.kdbx（KDBX4 · Argon2d · AES-256）'));
      const row = el('div', 'row-btns');
      const check = el('button', 'primary', '检查更新');
      check.type = 'button';
      check.id = 'btn-check-update';
      row.appendChild(check);
      card.appendChild(row);
      const msg = el('div', 'msg');
      msg.hidden = true;
      msg.id = 'about-update-msg';
      card.appendChild(msg);
      const link = el('a', 'link-btn', '');
      link.hidden = true;
      link.target = '_blank';
      link.rel = 'noopener';
      link.id = 'about-update-link';
      card.appendChild(link);
      body.appendChild(card);
      const gh = el('a', 'link-btn', 'GitHub 仓库与 Releases');
      gh.href = 'https://github.com/ciyy9484-ship-it/PassVault/releases';
      gh.target = '_blank';
      gh.rel = 'noopener';
      body.appendChild(gh);
      body.appendChild(
        el(
          'p',
          'hint',
          '未打包安装（加载解压缩目录）的扩展浏览器不会自动升级：把新版 zip 解压覆盖到同一个扩展目录，再到扩展管理页点「重新加载」即可。扩展 ID 已固定，WebDAV 配置与本地缓存会保留。',
        ),
      );
      check.addEventListener('click', async () => {
        check.disabled = true;
        msg.hidden = false;
        msg.className = 'msg info';
        msg.textContent = '正在检查…';
        const res = await send({ type: 'pv:check-update' });
        check.disabled = false;
        if (res && res.ok) {
          if (res.hasUpdate) {
            msg.className = 'msg ok';
            msg.textContent = '发现新版本 v' + res.latest + '（当前 v' + res.current + '）';
            link.href = res.url || res.releaseUrl || '#';
            link.textContent = '下载 v' + res.latest;
            link.hidden = false;
          } else {
            msg.className = 'msg ok';
            msg.textContent = '已是最新版本（v' + res.current + '）';
            link.hidden = true;
          }
          await refreshStatusOnly();
        } else {
          msg.className = 'msg error';
          msg.textContent = (res && res.error) || '检查更新失败';
        }
      });
    });
  }

  // ---------- 设置摘要 ----------

  function renderSettingsSummaries() {
    const st = state.status;
    if (!st) return;
    const prefs = st.prefs || {};
    $('set-sync-sub').textContent = st.configured
      ? String(st.davUrl || '').replace(/^https?:\/\//, '').replace(/\/+$/, '') + ' · ' + (prefs.autoSync === false ? '自动同步关' : '自动同步开') + ' · 自动锁定' + (prefs.autoLockMin ? prefs.autoLockMin + '分' : '关')
      : '未配置 WebDAV';
    const themeLabels = { system: '跟随系统', light: '浅色', dark: '深色' };
    $('set-theme-sub').textContent = themeLabels[prefs.theme || 'system'] || '跟随系统';
    $('set-version-sub').textContent = 'v' + (st.version || '');
    send({ type: 'pv:trash-list' }).then((res) => {
      if (res && res.ok && !res.locked) {
        $('set-trash-sub').textContent = res.items.length ? '已删除 ' + res.items.length + ' 条' : '空';
      }
    });
  }

  // ---------- 刷新 ----------

  async function refreshStatusOnly() {
    const st = await send({ type: 'pv:status' });
    if (st && st.ok) {
      state.status = st;
      render();
    }
  }

  async function refresh() {
    const st = await send({ type: 'pv:status' });
    if (!st || st.ok === false) {
      const err = (st && st.error) || '无法连接扩展后台，请重试';
      state.status = { locked: true, configured: false, davUrl: '', davDir: '', offline: false, version: '', update: null, prefs: {} };
      showMsg(err, 'error');
      render();
      return;
    }
    state.status = st;
    render();
    if (!st.locked) {
      if (state.tab === 'password' || state.tab === 'note') await loadList(state.tab);
      if (state.sub && state.sub.name === 'detail' && state.sub.id) openDetail(state.sub.id, true);
    }
  }

  // ---------- 事件 ----------

  function bindEvents() {
    $('unlock-form').addEventListener('submit', async (e) => {
      e.preventDefault();
      const password = $('password').value;
      if (!password) return;
      $('btn-unlock').disabled = true;
      $('btn-unlock').textContent = '解锁中…';
      showMsg('');
      const res = await send({ type: 'pv:unlock', password });
      $('btn-unlock').disabled = false;
      $('btn-unlock').textContent = '解锁';
      if (res && res.ok) {
        $('password').value = '';
        if (res.warning) showMsg(res.warning, 'error');
        await refresh();
      } else {
        showMsg((res && res.error) || '解锁失败', 'error');
      }
    });

    $('search').addEventListener('input', () => {
      state.query.password = $('search').value.trim();
      if (state.searchTimer) clearTimeout(state.searchTimer);
      state.searchTimer = setTimeout(() => loadList('password'), 120);
    });
    $('note-search').addEventListener('input', () => {
      state.query.note = $('note-search').value.trim();
      if (state.noteSearchTimer) clearTimeout(state.noteSearchTimer);
      state.noteSearchTimer = setTimeout(() => loadList('note'), 120);
    });

    $('btn-sort-pw').addEventListener('click', () => {
      const order = ['title', 'updated', 'favorite'];
      state.sort.password = order[(order.indexOf(state.sort.password) + 1) % order.length];
      renderPasswordTab();
      loadList('password');
    });
    $('btn-sort-note').addEventListener('click', () => {
      const order = ['manual', 'updated', 'created', 'title'];
      state.sort.note = order[(order.indexOf(state.sort.note) + 1) % order.length];
      renderNoteTab();
      loadList('note');
    });

    for (const btn of document.querySelectorAll('#bottom-nav .nav-item')) {
      btn.addEventListener('click', () => switchTab(btn.dataset.tab));
    }

    $('btn-lock').addEventListener('click', async () => {
      await clearClipboardIfPending(true);
      await send({ type: 'pv:lock' });
      state.sub = null;
      state.subHistory = [];
      state.detail = null;
      state.edit = null;
      state.binaries = {};
      state.list = { password: null, note: null };
      closeSubUI();
      showMsg('');
      await refresh();
    });

    $('btn-sync').addEventListener('click', async () => {
      $('btn-sync').disabled = true;
      toast('同步中…');
      const res = await send({ type: 'pv:sync' });
      $('btn-sync').disabled = false;
      if (res && res.ok) {
        toast(res.action === 'synced' ? '已同步到 WebDAV' : '已是最新', 'ok');
        await refresh();
      } else toast((res && res.error) || '同步失败', 'error');
    });

    const openSettings = () => {
      if (state.status && !state.status.locked) switchTab('settings');
      else pushSub({ name: 'locked-settings' });
    };
    $('btn-options').addEventListener('click', openSettings);
    $('link-options').addEventListener('click', (e) => {
      e.preventDefault();
      openSettings();
    });
    $('btn-update').addEventListener('click', () => {
      const upd = state.status && state.status.update;
      if (!upd) return;
      chrome.tabs.create({ url: upd.url || upd.releaseUrl || 'https://github.com/ciyy9484-ship-it/PassVault/releases/latest' });
    });

    $('btn-pwgen').addEventListener('click', () => openGenerator(null));
    $('btn-audit').addEventListener('click', () => pushSub({ name: 'audit' }));
    $('btn-pw-new').addEventListener('click', () => openEdit(null, 'password'));
    $('btn-note-new').addEventListener('click', () => openEdit(null, 'note'));

    for (const row of document.querySelectorAll('#tab-settings .set-row[data-sub]')) {
      row.addEventListener('click', () => {
        const name = row.dataset.sub;
        pushSub({ name });
      });
    }
    $('btn-clear-local').addEventListener('click', async () => {
      if (!(await confirmDialog('清空本机数据：删除本机缓存、WebDAV 配置与设置（不影响 WebDAV 上的 passvault.kdbx）。继续？', { danger: true, okText: '清空' }))) return;
      const res = await send({ type: 'pv:clear-local' });
      if (res && res.ok) {
        state.sub = null;
        state.subHistory = [];
        state.detail = null;
        state.edit = null;
        state.binaries = {};
        state.list = { password: null, note: null };
        closeSubUI();
        toast('已清空本机数据', 'ok');
        await refresh();
      } else toast((res && res.error) || '清空失败', 'error');
    });
  }

  // ---------- 启动 ----------

  async function init() {
    bindEvents();
    try {
      const tabs = await chrome.tabs.query({ active: true, currentWindow: true });
      state.tabInfo = tabs && tabs[0] ? tabs[0] : null;
    } catch (_) {}
    try {
      const meta = await chrome.storage.session.get('pvSessionMeta');
      if (meta && meta.pvSessionMeta) {
        $('view-loading').hidden = true;
        $('view-locked').hidden = true;
        $('view-unlocked').hidden = false;
        $('bottom-nav').hidden = false;
      }
    } catch (_) {}
    await refresh();
    clearClipboardIfPending(false);
  }

  init();
})();
