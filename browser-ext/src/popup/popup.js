(function () {
  'use strict';

  const $ = (id) => document.getElementById(id);
  const state = { status: null, items: [], expandedId: null, tab: null, searchTimer: null };

  function send(message) {
    return new Promise((resolve) => {
      chrome.runtime.sendMessage(message, (res) => {
        if (!chrome.runtime.lastError) {
          resolve(res || { ok: false, error: '无响应' });
          return;
        }
        // service worker 冷启动瞬间可能还没注册好消息监听：稍后重试一次
        setTimeout(() => {
          chrome.runtime.sendMessage(message, (res2) => {
            if (chrome.runtime.lastError) resolve({ ok: false, error: chrome.runtime.lastError.message });
            else resolve(res2 || { ok: false, error: '无响应' });
          });
        }, 250);
      });
    });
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
  }

  function canFillTab() {
    const tab = state.tab;
    return !!(tab && tab.id != null && /^https?:/i.test(tab.url || ''));
  }

  async function copyText(text, label) {
    try {
      await navigator.clipboard.writeText(text);
      showMsg('已复制' + (label || ''), 'ok');
      setTimeout(() => showMsg(''), 1800);
    } catch (e) {
      showMsg('复制失败：' + ((e && e.message) || e), 'error');
    }
  }

  function render() {
    const st = state.status;
    if (!st) return;
    $('view-loading').hidden = true;
    $('btn-sync').hidden = st.locked || !st.configured;
    $('btn-lock').hidden = st.locked;
    $('view-locked').hidden = !st.locked;
    $('view-unlocked').hidden = st.locked;

    const upd = st.update;
    if (upd && upd.latest) {
      $('update-text').textContent = '发现新版本 v' + upd.latest + '（当前 v' + (st.version || '') + '）';
      $('update-bar').hidden = false;
    } else {
      $('update-bar').hidden = true;
    }

    if (st.locked) {
      $('lock-tip').textContent = st.configured ? '输入保险库主密码解锁（从 WebDAV 同步）' : '输入保险库主密码解锁';
      $('lock-hint').textContent = st.configured
        ? 'WebDAV：' + st.davUrl + (st.davDir ? ' / ' + st.davDir : '')
        : '尚未配置 WebDAV，也没有本地缓存。请先到「设置」配置 WebDAV 或导入本地备份文件。';
    }

    const parts = [];
    if (st.locked) parts.push('已锁定');
    else parts.push('已解锁 · ' + st.itemCount + ' 条');
    if (st.configured) parts.push(st.davUrl.replace(/^https?:\/\//, ''));
    else parts.push('未配置 WebDAV');
    if (st.offline) parts.push('离线');
    $('status-line').textContent = parts.join(' · ');
  }

  function renderList() {
    const list = $('list');
    list.textContent = '';
    if (!state.items || state.items.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'empty';
      empty.textContent = $('search').value.trim() ? '没有匹配的条目' : '保险库为空';
      list.appendChild(empty);
      return;
    }
    for (const item of state.items) {
      const wrap = document.createElement('div');
      wrap.className = 'item' + (state.expandedId === item.id ? ' open' : '');

      const head = document.createElement('button');
      head.type = 'button';
      head.className = 'item-head';
      const icon = document.createElement('span');
      icon.className = 'item-icon';
      icon.textContent = '🔑';
      head.appendChild(icon);
      const main = document.createElement('span');
      main.className = 'item-main';
      const title = document.createElement('span');
      title.className = 'item-title';
      title.textContent = item.title || '未命名';
      const sub = document.createElement('span');
      sub.className = 'item-sub';
      sub.textContent = item.subtitle || '';
      main.appendChild(title);
      main.appendChild(sub);
      head.appendChild(main);
      if (item.hasTotp) {
        const badge = document.createElement('span');
        badge.className = 'badge';
        badge.textContent = '2FA';
        head.appendChild(badge);
      }
      if (item.favorite) {
        const fav = document.createElement('span');
        fav.className = 'badge fav';
        fav.textContent = '★';
        head.appendChild(fav);
      }
      head.addEventListener('click', () => {
        state.expandedId = state.expandedId === item.id ? null : item.id;
        renderList();
      });
      wrap.appendChild(head);

      if (state.expandedId === item.id) {
        const actions = document.createElement('div');
        actions.className = 'item-actions';
        if (canFillTab()) {
          const fillBtn = document.createElement('button');
          fillBtn.type = 'button';
          fillBtn.className = 'fill';
          fillBtn.textContent = '填充当前页';
          fillBtn.addEventListener('click', async () => {
            try {
              const res = await chrome.tabs.sendMessage(state.tab.id, { type: 'pv:fill', id: item.id });
              if (res && res.ok) window.close();
              else showMsg((res && res.error) || '填充失败', 'error');
            } catch (e) {
              showMsg('当前页面无法填充（刷新页面后重试）', 'error');
            }
          });
          actions.appendChild(fillBtn);
        }
        const userBtn = document.createElement('button');
        userBtn.type = 'button';
        userBtn.textContent = '复制账号';
        userBtn.addEventListener('click', async () => {
          const res = await send({ type: 'pv:get-credential', id: item.id });
          if (res && res.ok) copyText(res.credential.username || '', '账号');
          else showMsg((res && res.error) || '读取失败', 'error');
        });
        actions.appendChild(userBtn);

        const passBtn = document.createElement('button');
        passBtn.type = 'button';
        passBtn.textContent = '复制密码';
        passBtn.addEventListener('click', async () => {
          const res = await send({ type: 'pv:get-credential', id: item.id });
          if (res && res.ok) copyText(res.credential.password || '', '密码');
          else showMsg((res && res.error) || '读取失败', 'error');
        });
        actions.appendChild(passBtn);

        if (item.hasTotp) {
          const totpBtn = document.createElement('button');
          totpBtn.type = 'button';
          totpBtn.textContent = '复制 TOTP';
          totpBtn.addEventListener('click', async () => {
            const res = await send({ type: 'pv:totp', id: item.id });
            if (res && res.ok) copyText(res.code, ' TOTP（' + res.remaining + ' 秒内有效）');
            else showMsg((res && res.error) || '读取失败', 'error');
          });
          actions.appendChild(totpBtn);
        }
        wrap.appendChild(actions);
      }
      list.appendChild(wrap);
    }
  }

  async function loadItems() {
    const res = await send({ type: 'pv:search', query: $('search').value.trim() });
    if (res && res.ok) {
      state.items = res.items || [];
      renderList();
    }
  }

  async function refresh() {
    state.status = await send({ type: 'pv:status' });
    if (!state.status || state.status.ok === false) {
      const err = (state.status && state.status.error) || '无法连接扩展后台，请重试';
      state.status = { locked: true, configured: false, davUrl: '', davDir: '', offline: false };
      showMsg(err, 'error');
    }
    render();
    if (!state.status.locked) await loadItems();
  }

  async function init() {
    try {
      const tabs = await chrome.tabs.query({ active: true, currentWindow: true });
      state.tab = tabs && tabs[0] ? tabs[0] : null;
    } catch (_) {}
    // 已解锁时立刻显示解锁视图（不等 service worker 冷启动），避免先闪一下要输密码的锁定页
    try {
      const meta = await chrome.storage.session.get('pvSessionMeta');
      if (meta && meta.pvSessionMeta) {
        $('view-loading').hidden = true;
        $('view-locked').hidden = true;
        $('view-unlocked').hidden = false;
      }
    } catch (_) {}
    await refresh();
  }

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
    if (state.searchTimer) clearTimeout(state.searchTimer);
    state.searchTimer = setTimeout(loadItems, 120);
  });

  $('btn-sync').addEventListener('click', async () => {
    $('btn-sync').disabled = true;
    showMsg('同步中…');
    const res = await send({ type: 'pv:sync' });
    $('btn-sync').disabled = false;
    if (res && res.ok) {
      showMsg(res.action === 'synced' ? '已同步到 WebDAV' : '已是最新', 'ok');
      await refresh();
    } else {
      showMsg((res && res.error) || '同步失败', 'error');
    }
  });

  $('btn-lock').addEventListener('click', async () => {
    await send({ type: 'pv:lock' });
    state.items = [];
    state.expandedId = null;
    showMsg('');
    await refresh();
  });

  $('btn-update').addEventListener('click', () => {
    const upd = state.status && state.status.update;
    if (!upd) return;
    chrome.tabs.create({ url: upd.url || upd.releaseUrl || 'https://github.com/ciyy9484-ship-it/PassVault/releases/latest' });
  });

  $('btn-options').addEventListener('click', () => chrome.runtime.openOptionsPage());
  $('link-options').addEventListener('click', (e) => {
    e.preventDefault();
    chrome.runtime.openOptionsPage();
  });

  init();
})();
