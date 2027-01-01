(function () {
  'use strict';

  const $ = (id) => document.getElementById(id);

  function send(message) {
    return new Promise((resolve) => {
      chrome.runtime.sendMessage(message, (res) => {
        if (chrome.runtime.lastError) resolve({ ok: false, error: chrome.runtime.lastError.message });
        else resolve(res || { ok: false, error: '无响应' });
      });
    });
  }

  function showMsg(id, text, kind) {
    const node = $(id);
    node.textContent = text || '';
    node.className = 'msg' + (kind ? ' ' + kind : '');
  }

  function formConfig() {
    return {
      davUrl: $('dav-url').value.trim(),
      davUser: $('dav-user').value,
      davPass: $('dav-pass').value,
      davDir: $('dav-dir').value.trim() || 'passvault',
    };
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

  async function refreshStatus() {
    const st = await send({ type: 'pv:status' });
    if (!st || !st.ok) {
      $('status-line').textContent = '读取状态失败';
      return;
    }
    const parts = [];
    parts.push(st.locked ? '已锁定' : '已解锁 · ' + st.itemCount + ' 条');
    parts.push(st.configured ? 'WebDAV：' + String(st.davUrl || '').replace(/\/+$/, '') + ' / ' + st.davDir : '未配置 WebDAV');
    if (st.hasCache) parts.push('有本地缓存');
    if (st.offline) parts.push('离线');
    $('status-line').textContent = parts.join(' · ');
    $('btn-sync').disabled = st.locked || !st.configured;
    $('btn-lock').disabled = st.locked;
    $('version-line').textContent = '当前版本：v' + (st.version || '未知');
    if (st.update && st.update.latest) {
      $('link-update').href = st.update.url || st.update.releaseUrl || '#';
      $('link-update').textContent = '下载 v' + st.update.latest;
      $('link-update').hidden = false;
    } else {
      $('link-update').hidden = true;
    }
  }

  async function loadConfig() {
    const res = await send({ type: 'pv:config-get' });
    if (!res || !res.ok) return;
    const cfg = res.config || {};
    $('dav-url').value = cfg.davUrl || '';
    $('dav-user').value = cfg.davUser || '';
    $('dav-pass').value = cfg.davPass || '';
    $('dav-pass').placeholder = !cfg.davPass && cfg.hasDavPass ? '已保存（留空保持不变）' : '';
    $('dav-dir').value = cfg.davDir || 'passvault';
  }

  $('btn-test').addEventListener('click', async () => {
    const cfg = formConfig();
    showMsg('config-msg', '测试中…', 'info');
    $('btn-test').disabled = true;
    const res = await send({ type: 'pv:config-test', config: cfg });
    $('btn-test').disabled = false;
    if (res && res.ok) showMsg('config-msg', '连接成功', 'ok');
    else showMsg('config-msg', (res && res.error) || '连接失败', 'error');
  });

  $('btn-save').addEventListener('click', async () => {
    const cfg = formConfig();
    $('btn-save').disabled = true;
    const res = await send({ type: 'pv:config-save', config: cfg });
    $('btn-save').disabled = false;
    if (res && res.ok) {
      showMsg('config-msg', res.pendingPassEncrypt ? '配置已保存（解锁后加密保存 WebDAV 密码）' : '配置已保存', 'ok');
      await refreshStatus();
    } else {
      showMsg('config-msg', (res && res.error) || '保存失败', 'error');
    }
  });

  $('btn-import').addEventListener('click', async () => {
    const file = $('import-file').files && $('import-file').files[0];
    const password = $('import-pass').value;
    if (!file) {
      showMsg('import-msg', '请先选择 .kdbx 或 .pvault 文件', 'error');
      return;
    }
    if (!password) {
      showMsg('import-msg', '请输入文件密码', 'error');
      return;
    }
    $('btn-import').disabled = true;
    showMsg('import-msg', '读取并解密中…', 'info');
    try {
      const buf = await file.arrayBuffer();
      const format = /\.pvault$/i.test(file.name) ? 'pvault' : 'kdbx';
      const res = await send({
        type: 'pv:import-local',
        format,
        data: bytesToBase64(buf),
        password,
      });
      if (res && res.ok) {
        showMsg('import-msg', '已导入并解锁，共 ' + res.count + ' 条' + (res.warning ? '。' + res.warning : ''), 'ok');
        $('import-pass').value = '';
        await refreshStatus();
      } else {
        showMsg('import-msg', (res && res.error) || '导入失败', 'error');
      }
    } catch (e) {
      showMsg('import-msg', '读取文件失败：' + ((e && e.message) || e), 'error');
    }
    $('btn-import').disabled = false;
  });

  $('btn-sync').addEventListener('click', async () => {
    $('btn-sync').disabled = true;
    showMsg('status-msg', '同步中…', 'info');
    const res = await send({ type: 'pv:sync' });
    $('btn-sync').disabled = false;
    if (res && res.ok) {
      showMsg('status-msg', res.action === 'synced' ? '已同步到 WebDAV' : '已是最新', 'ok');
    } else {
      showMsg('status-msg', (res && res.error) || '同步失败', 'error');
    }
    await refreshStatus();
  });

  $('btn-lock').addEventListener('click', async () => {
    await send({ type: 'pv:lock' });
    showMsg('status-msg', '已锁定', 'ok');
    await refreshStatus();
  });

  $('btn-check-update').addEventListener('click', async () => {
    $('btn-check-update').disabled = true;
    showMsg('update-msg', '正在检查…', 'info');
    const res = await send({ type: 'pv:check-update' });
    $('btn-check-update').disabled = false;
    if (res && res.ok) {
      if (res.hasUpdate) {
        showMsg('update-msg', '发现新版本 v' + res.latest + '（当前 v' + res.current + '）', 'ok');
        $('link-update').href = res.url || res.releaseUrl || '#';
        $('link-update').textContent = '下载 v' + res.latest;
        $('link-update').hidden = false;
      } else {
        showMsg('update-msg', '已是最新版本（v' + res.current + '）', 'ok');
        $('link-update').hidden = true;
      }
    } else {
      showMsg('update-msg', (res && res.error) || '检查更新失败', 'error');
    }
  });

  // 主题：跟随 popup「外观与主题」偏好（system/light/dark），未设置时跟随系统
  function applyTheme(pref) {
    if (pref === 'dark' || pref === 'light') document.documentElement.dataset.theme = pref;
    else delete document.documentElement.dataset.theme;
  }

  async function initTheme() {
    const r = await send({ type: 'pv:prefs-get' });
    if (r && r.ok && r.prefs) applyTheme(r.prefs.theme || 'system');
  }

  if (chrome.storage && chrome.storage.onChanged) {
    chrome.storage.onChanged.addListener((changes, area) => {
      if (area === 'local' && changes.pvPrefs) {
        const prefs = changes.pvPrefs.newValue || {};
        applyTheme(prefs.theme || 'system');
      }
    });
  }

  loadConfig().then(refreshStatus);
  initTheme();
})();
