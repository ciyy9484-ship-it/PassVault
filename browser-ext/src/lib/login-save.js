/**
 * 浏览器登录保存决策与落地（纯函数，从 service-worker.js 抽出）：
 * - 对齐 Android 端 BrowserLogin.decide / prepare，共享向量 interop/login-save-cases.json
 * - 只按精确 origin + 同账号匹配已有条目，不拿主域/子域猜更新对象
 * - 同 origin 同账号多个条目时返回 ambiguous，不擅自覆盖
 * - decideLogin 返回 { action: 'create'|'update'|'unchanged'|'ambiguous'|'blocked', origin, username, itemId, title, error }
 * - applyLogin 返回 { changed, itemId, created, error }
 */
(function (root) {
  'use strict';

  function fieldsApi() {
    return root.PV.fields;
  }

  function ops() {
    return root.PV.vaultops;
  }

  function decideLogin(vault, payload) {
    const fields = fieldsApi();
    const rawOrigin = payload.origin || payload.url || '';
    const origin = fields.loginOrigin(rawOrigin, null, true);
    if (!origin) return { action: 'blocked', error: '无法确认当前网站地址' };
    const clean = ops().sanitizeText;
    const username = clean(String(payload.username || '')).trim();
    const password = clean(String(payload.password || ''));
    // 纯空白密码（按 JS trim 空白集，含 NBSP / U+3000 / BOM）视为空，对齐 Android BrowserLogin.from 的 JsText.isBlank
    if (!password || !password.trim()) return { action: 'blocked', error: '密码为空' };
    const matches = (vault.items || []).filter(
      (i) =>
        !i.deleted &&
        i.type === 'password' &&
        String((i.fields || {}).username || '').trim() === username &&
        fields.loginOrigin((i.fields || {}).url, null, true) === origin,
    );
    if (matches.length === 0) return { action: 'create', origin, username };
    if (matches.length > 1) return { action: 'ambiguous', origin, username, error: '存在多个同账号条目，无法确定更新对象' };
    const item = matches[0];
    if ((item.fields || {}).password === password) {
      return { action: 'unchanged', origin, username, itemId: item.id, title: item.title };
    }
    return { action: 'update', origin, username, itemId: item.id, title: item.title };
  }

  function applyLogin(vault, payload) {
    const decision = decideLogin(vault, payload);
    if (decision.action === 'blocked' || decision.action === 'ambiguous') {
      return { changed: false, error: decision.error || '无法保存该登录' };
    }
    if (decision.action === 'unchanged') {
      return { changed: false, itemId: decision.itemId };
    }
    const now = Date.now();
    const username = decision.username;
    const password = ops().sanitizeText(String(payload.password || ''));
    const origin = decision.origin;

    if (decision.action === 'update') {
      const item = vault.items.find((i) => i.id === decision.itemId);
      if (!item) return { changed: false, error: '条目不存在' };
      // 对齐 Android BrowserLogin.prepare / History.shouldRecordPasswordChange：旧密码为空（首次设置密码）不记历史
      const oldPw = item.fields.password || '';
      if (oldPw) ops().recordPasswordHistory(item.fields, oldPw);
      item.fields.password = password;
      if (!item.fields.url) item.fields.url = origin;
      // 对齐 Android BrowserLogin.prepare：更新时把来源浏览器补进标签，已存在不重复
      const browser = payload.browser ? String(payload.browser) : '';
      if (browser && !(item.tags || []).includes(browser)) item.tags = [...(item.tags || []), browser];
      item.updatedAt = Math.max(now, (item.updatedAt || 0) + 1);
      vault.updatedAt = now;
      return { changed: true, itemId: item.id };
    }

    const id = crypto.randomUUID();
    const newItem = {
      id,
      type: 'password',
      title: origin.replace(/^https?:\/\//, ''),
      favorite: false,
      tags: payload.browser ? [String(payload.browser)] : [],
      deleted: false,
      createdAt: now,
      updatedAt: now,
      fields: {
        username,
        password,
        url: origin,
      },
      entries: [],
    };
    vault.items.push(newItem);
    vault.updatedAt = now;
    return { changed: true, itemId: id, created: true };
  }

  const api = { decideLogin, applyLogin };

  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).loginSave = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
