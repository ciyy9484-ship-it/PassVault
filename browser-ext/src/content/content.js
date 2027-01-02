/**
 * Content script：网页里的填充浮层与保存提示。
 *
 * 职责：
 * - 识别页面上的用户名 / 密码 / OTP 输入框（规则移植自 Android 端 AutofillParser.kt）
 * - 聚焦输入框时向 background 请求当前域名的匹配条目，显示浮层候选
 * - 点击候选填充账号密码；OTP 字段显示实时 TOTP 码并填充
 * - 唯一匹配（score>=80，同注册域）且用户手势激活时自动填充（否则只显示浮层，点击候选才填充）
 * - 提交登录表单后提示保存（跨页面跳转通过 background 暂存）
 *
 * 所有 UI 放在 closed shadow DOM 里，避免页面 CSS/脚本干扰。
 */
import '../lib/fields.js';
import '../lib/match.js';
import '../lib/pwgen.js';

(function () {
  'use strict';

  const F = globalThis.PV.fields;
  const PG = globalThis.PV.pwgen;

  const HOST_ID = 'pv-extension-root';
  const PANEL_WIDTH = 320;

  const state = {
    root: null,
    panel: null,
    saveBar: null,
    activeField: null,
    activeKind: null,
    matches: [],
    locked: false,
    themePref: 'system',
    searchResults: null,
    searchQuery: '',
    totpTimer: null,
    hideTimer: null,
    lastSubmit: null,
    autoFilled: new WeakSet(),
    strength: null,
  };

  // ---------- 基础工具 ----------

  function send(message) {
    return new Promise((resolve) => {
      try {
        chrome.runtime.sendMessage(message, (res) => {
          if (chrome.runtime.lastError) resolve({ ok: false, error: chrome.runtime.lastError.message });
          else resolve(res || { ok: false, error: '无响应' });
        });
      } catch (e) {
        resolve({ ok: false, error: (e && e.message) || String(e) });
      }
    });
  }

  function el(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text != null) node.textContent = text;
    return node;
  }

  function detectBrowserName() {
    const ua = navigator.userAgent || '';
    if (/Edg\//.test(ua)) return 'Edge';
    if (/OPR\//.test(ua)) return 'Opera';
    if (/Firefox\//.test(ua)) return 'Firefox';
    if (/Chrome\//.test(ua)) return 'Chrome';
    return '';
  }

  // ---------- 字段识别 ----------

  function isVisible(node) {
    if (!node || !node.isConnected) return false;
    const style = getComputedStyle(node);
    if (style.display === 'none' || style.visibility === 'hidden' || style.visibility === 'collapse') return false;
    if (parseFloat(style.opacity) === 0) return false;
    const rect = node.getBoundingClientRect();
    return rect.width > 0 && rect.height > 0;
  }

  function labelText(node) {
    const parts = [];
    if (node.id) {
      try {
        document.querySelectorAll('label[for="' + CSS.escape(node.id) + '"]').forEach((l) => parts.push(l.textContent || ''));
      } catch (_) {}
    }
    const closest = node.closest('label');
    if (closest) parts.push(closest.textContent || '');
    const labelledBy = node.getAttribute('aria-labelledby');
    if (labelledBy) {
      for (const id of labelledBy.split(/\s+/)) {
        const ref = document.getElementById(id);
        if (ref) parts.push(ref.textContent || '');
      }
    }
    return parts.join(' ').trim();
  }

  function fieldSignals(node) {
    const signals = [];
    for (const attr of ['name', 'id', 'placeholder', 'aria-label', 'autocomplete', 'title']) {
      const v = node.getAttribute(attr);
      if (v) signals.push(v);
    }
    const label = labelText(node);
    if (label) signals.push(label);
    return signals;
  }

  function classifyInput(node) {
    if (!(node instanceof HTMLInputElement)) return null;
    const type = (node.getAttribute('type') || 'text').toLowerCase();
    if (['hidden', 'submit', 'button', 'checkbox', 'radio', 'file', 'image', 'reset'].includes(type)) return null;
    if (node.disabled || node.readOnly) return null;
    if (!isVisible(node)) return null;
    const signals = fieldSignals(node);
    const kind = F.classifyField({
      autofillHints: [],
      htmlInputType: type,
      htmlAutocomplete: node.getAttribute('autocomplete') || null,
      isPasswordInputType: type === 'password',
      isEmailInputType: type === 'email',
      signals,
    });
    if (!kind) return null;
    const role = kind === 'password' ? F.passwordRole(signals) : null;
    return { kind, role };
  }

  function formScope(node) {
    if (node && node.form) return node.form;
    let cur = node && node.parentElement;
    for (let i = 0; i < 6 && cur; i++, cur = cur.parentElement) {
      if (cur.querySelectorAll('input').length >= 2) return cur;
    }
    return document;
  }

  function findFields(scope) {
    const out = { usernames: [], passwords: [], otps: [], all: [] };
    const inputs = (scope || document).querySelectorAll('input');
    for (const input of inputs) {
      const info = classifyInput(input);
      if (!info) continue;
      const entry = { el: input, kind: info.kind, role: info.role };
      out.all.push(entry);
      if (info.kind === 'username') out.usernames.push(entry);
      else if (info.kind === 'password') out.passwords.push(entry);
      else if (info.kind === 'otp') out.otps.push(entry);
    }
    return out;
  }

  // ---------- 填充 ----------

  // 字段配对：无 <form> 的同页多表单（SPA 常见）里按文档顺序选离当前字段最近的那个，
  // 账号优先取上方最近的用户名框，密码/验证码优先取下方最近的密码框（账号在上、密码在下的常见布局）
  function docOrder(a, b) {
    if (a === b) return 0;
    const r = a.compareDocumentPosition(b);
    if (r & Node.DOCUMENT_POSITION_FOLLOWING) return -1;
    if (r & Node.DOCUMENT_POSITION_PRECEDING) return 1;
    return 0;
  }

  function nearestField(list, active, preferBefore) {
    if (!list || list.length === 0) return null;
    const self = list.find((f) => f.el === active);
    if (self) return self.el;
    if (!active || !active.isConnected) return list[0].el;
    let before = null;
    let after = null;
    for (const f of list) {
      const rel = docOrder(f.el, active);
      if (rel < 0) before = f.el;
      else if (rel > 0 && !after) after = f.el;
    }
    return preferBefore ? before || after : after || before;
  }

  // 配对规则统一走 PV.fields.planFillFields（与 Android AutofillFieldPairing.select 共用 interop/autofill-pairing-cases.json）
  function planFillForFound(found, active) {
    const idx = active ? found.all.findIndex((f) => f.el === active) : -1;
    const plan = F.planFillFields(found.all, idx);
    return {
      usernameEl: plan.username >= 0 ? found.all[plan.username].el : null,
      passwordEl: plan.password >= 0 ? found.all[plan.password].el : null,
      otpEl: plan.otp >= 0 ? found.all[plan.otp].el : null,
    };
  }

  function setNativeValue(node, value) {
    const proto = node instanceof HTMLTextAreaElement ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
    const desc = Object.getOwnPropertyDescriptor(proto, 'value');
    if (desc && desc.set) desc.set.call(node, value);
    else node.value = value;
    node.dispatchEvent(new Event('input', { bubbles: true }));
    node.dispatchEvent(new Event('change', { bubbles: true }));
  }

  async function fillFromItem(itemId, focusEl) {
    const res = await send({ type: 'pv:get-credential', id: itemId });
    if (!res || !res.ok) {
      toast((res && res.error) || '获取条目失败');
      return { ok: false };
    }
    const cred = res.credential;
    const scope = formScope(focusEl || document.activeElement);
    const found = findFields(scope);
    const focused = document.activeElement;
    const active =
      focused && focused !== document.body && focused !== document.documentElement ? focused : focusEl || focused;
    const picked = planFillForFound(found, active);
    const userEl = picked.usernameEl;
    const passEl = picked.passwordEl;
    if (!userEl && !passEl) {
      toast('当前页面没有可填充的登录框');
      return { ok: false };
    }
    const username = F.fillValue(cred.username);
    const password = F.fillValue(cred.password);
    if (userEl && username != null) setNativeValue(userEl, username);
    if (passEl && password != null) setNativeValue(passEl, password);
    hidePanel();
    if (passEl) passEl.focus();
    return { ok: true };
  }

  async function fillTotp(itemId, focusEl) {
    const res = await send({ type: 'pv:totp', id: itemId });
    if (!res || !res.ok) {
      toast((res && res.error) || '获取 TOTP 失败');
      return { ok: false };
    }
    const scope = formScope(focusEl || document.activeElement);
    const found = findFields(scope);
    const focused = document.activeElement;
    const active =
      focused && focused !== document.body && focused !== document.documentElement ? focused : focusEl || focused;
    const otpEl = planFillForFound(found, active).otpEl;
    if (!otpEl) {
      toast('当前页面没有验证码输入框');
      return { ok: false };
    }
    const code = F.fillValue(res.code);
    if (code == null) {
      toast('获取 TOTP 失败');
      return { ok: false };
    }
    setNativeValue(otpEl, code);
    hidePanel();
    return { ok: true };
  }

  // ---------- 浮层 UI ----------

  const CSS_TEXT = `
    :host { all: initial; }
    * { box-sizing: border-box; }
    .pv-panel {
      position: fixed;
      width: min(${PANEL_WIDTH}px, calc(100vw - 16px));
      max-height: min(380px, calc(100vh - 16px));
      display: flex;
      flex-direction: column;
      background: #ffffff;
      color: #1a1a1a;
      border: none;
      border-radius: 20px;
      box-shadow: 0 12px 40px rgba(0, 0, 0, 0.18), 0 2px 8px rgba(0, 0, 0, 0.08);
      font-family: "MiSans", "HarmonyOS Sans SC", -apple-system, BlinkMacSystemFont, "Segoe UI", "Microsoft YaHei", sans-serif;
      font-size: 13px;
      line-height: 1.4;
      overflow: hidden;
      z-index: 2147483647;
    }
    .pv-head {
      display: flex;
      align-items: baseline;
      justify-content: space-between;
      padding: 12px 14px 6px;
      background: transparent;
    }
    .pv-brand { font-weight: 700; font-size: 15px; color: #1a1a1a; letter-spacing: -0.2px; }
    .pv-hint { font-size: 11px; color: #8a8a8a; }
    .pv-search { padding: 4px 12px 6px; }
    .pv-search input {
      width: 100%;
      padding: 8px 12px;
      border: none;
      border-radius: 16px;
      font-size: 13px;
      font-family: inherit;
      outline: none;
      background: #f2f2f2;
      color: #1a1a1a;
    }
    .pv-search input:focus { box-shadow: 0 0 0 2px rgba(52, 130, 255, 0.25); }
    .pv-list { overflow-y: auto; padding: 4px 8px 8px; flex: 1; display: flex; flex-direction: column; gap: 2px; }
    .pv-item {
      display: flex;
      align-items: center;
      gap: 10px;
      width: 100%;
      padding: 8px 8px;
      border: none;
      border-radius: 14px;
      background: transparent;
      cursor: pointer;
      text-align: left;
      font: inherit;
      color: inherit;
    }
    .pv-item:hover, .pv-item:focus { background: #f2f2f2; outline: none; }
    .pv-item-icon {
      flex: none;
      width: 32px;
      height: 32px;
      border-radius: 10px;
      background: #3482ff;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 15px;
      line-height: 1;
    }
    .pv-item-main { display: flex; flex-direction: column; min-width: 0; flex: 1; gap: 1px; }
    .pv-item-title { font-weight: 600; font-size: 13px; color: #1a1a1a; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .pv-item-sub { font-size: 11px; color: #8a8a8a; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .pv-badge {
      flex: none;
      font-size: 11px;
      font-weight: 700;
      padding: 3px 7px;
      border-radius: 8px;
      background: #e8f7ef;
      color: #1fb673;
      font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
    }
    .pv-badge.fav { background: transparent; color: #ffb300; padding: 0 2px; font-size: 13px; }
    .pv-empty { padding: 18px 10px; text-align: center; color: #8a8a8a; font-size: 12px; }
    .pv-foot {
      display: flex;
      align-items: center;
      justify-content: space-between;
      padding: 8px 14px 10px;
      background: transparent;
      font-size: 11px;
      color: #999999;
    }
    .pv-foot button {
      border: none;
      background: transparent;
      color: #3482ff;
      cursor: pointer;
      font: inherit;
      font-weight: 600;
      padding: 0;
    }
    .pv-toast {
      position: fixed;
      right: 16px;
      bottom: 16px;
      max-width: 320px;
      padding: 10px 14px;
      border-radius: 14px;
      background: #1a1a1a;
      color: #ffffff;
      font-family: "MiSans", "HarmonyOS Sans SC", -apple-system, BlinkMacSystemFont, "Segoe UI", "Microsoft YaHei", sans-serif;
      font-size: 12px;
      box-shadow: 0 8px 24px rgba(0, 0, 0, 0.25);
      z-index: 2147483647;
    }
    .pv-savebar {
      position: fixed;
      top: 14px;
      right: 14px;
      width: 320px;
      background: #ffffff;
      color: #1a1a1a;
      border: none;
      border-radius: 20px;
      box-shadow: 0 12px 40px rgba(0, 0, 0, 0.18), 0 2px 8px rgba(0, 0, 0, 0.08);
      font-family: "MiSans", "HarmonyOS Sans SC", -apple-system, BlinkMacSystemFont, "Segoe UI", "Microsoft YaHei", sans-serif;
      font-size: 13px;
      overflow: hidden;
      z-index: 2147483647;
    }
    .pv-savebar-head {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 14px 16px 4px;
      font-weight: 700;
      font-size: 14px;
      color: #1a1a1a;
    }
    .pv-savebar-body { padding: 0 16px 10px; }
    .pv-savebar-site { font-weight: 600; font-size: 13px; color: #1a1a1a; word-break: break-all; }
    .pv-savebar-user { font-size: 12px; color: #8a8a8a; word-break: break-all; margin-top: 2px; }
    .pv-savebar-actions { display: flex; gap: 10px; padding: 8px 16px 14px; }
    .pv-btn {
      flex: 1;
      padding: 9px 12px;
      border-radius: 16px;
      border: none;
      background: #f2f2f2;
      color: #1a1a1a;
      cursor: pointer;
      font: inherit;
      font-size: 13px;
      font-weight: 500;
    }
    .pv-btn.primary { background: #3482ff; color: #ffffff; font-weight: 600; }
    .pv-btn:hover { filter: brightness(0.96); }
    .pv-btn:disabled { opacity: 0.6; }
    .pv-savebar-msg { padding: 10px 16px 14px; font-size: 12px; color: #1fb673; }
    .pv-savebar-msg.error { color: #e5484d; }
    .pv-strength { position: fixed; z-index: 2147483647; display: flex; align-items: center; gap: 8px; padding: 7px 10px; background: #ffffff; border: 1px solid rgba(0, 0, 0, 0.1); border-radius: 10px; box-shadow: 0 4px 16px rgba(0, 0, 0, 0.16); font: 12px/1.3 -apple-system, "Segoe UI", "Microsoft YaHei", sans-serif; color: #1a1a1a; white-space: nowrap; }
    .pv-meter { display: flex; gap: 3px; }
    .pv-meter-seg { width: 20px; height: 4px; border-radius: 2px; background: #e2e2e2; }
    .pv-strength-label { color: #555555; }
    .pv-gen-btn { border: none; background: #3482ff; color: #ffffff; border-radius: 7px; padding: 4px 8px; font-size: 12px; font-family: inherit; cursor: pointer; }
    .pv-gen-btn:hover { filter: brightness(0.96); }
    :host([data-theme="dark"]) .pv-panel, :host([data-theme="dark"]) .pv-savebar {
      background: #1e1e1e;
      color: #f2f2f2;
      box-shadow: 0 12px 40px rgba(0, 0, 0, 0.5), 0 2px 8px rgba(0, 0, 0, 0.3);
    }
    :host([data-theme="dark"]) .pv-brand, :host([data-theme="dark"]) .pv-item-title, :host([data-theme="dark"]) .pv-savebar-head, :host([data-theme="dark"]) .pv-savebar-site { color: #f2f2f2; }
    :host([data-theme="dark"]) .pv-search input { background: #2a2a2a; color: #f2f2f2; }
    :host([data-theme="dark"]) .pv-item:hover, :host([data-theme="dark"]) .pv-item:focus { background: #2a2a2a; }
    :host([data-theme="dark"]) .pv-badge { background: #173326; color: #3ddc97; }
    :host([data-theme="dark"]) .pv-btn { background: #2a2a2a; color: #f2f2f2; }
    :host([data-theme="dark"]) .pv-toast { background: #f2f2f2; color: #1a1a1a; }
    :host([data-theme="dark"]) .pv-savebar-msg { color: #3ddc97; }
    :host([data-theme="dark"]) .pv-savebar-msg.error { color: #ff6b6f; }
    :host([data-theme="dark"]) .pv-strength { background: #1e1e1e; border-color: rgba(255, 255, 255, 0.12); color: #f2f2f2; }
    :host([data-theme="dark"]) .pv-meter-seg { background: #3a3a3a; }
    :host([data-theme="dark"]) .pv-strength-label { color: #b0b0b0; }
  `;

  function ensureRoot() {
    if (state.root && state.root.host.isConnected) return state.root;
    const host = document.createElement('div');
    host.id = HOST_ID;
    host.style.cssText = 'all: initial; position: fixed; top: 0; left: 0; width: 0; height: 0; z-index: 2147483647;';
    const shadow = host.attachShadow({ mode: 'closed' });
    const style = document.createElement('style');
    style.textContent = CSS_TEXT;
    shadow.appendChild(style);
    const layer = document.createElement('div');
    layer.className = 'pv-layer';
    shadow.appendChild(layer);
    document.documentElement.appendChild(host);
    state.root = { host, shadow, layer };
    applyTheme();
    return state.root;
  }

  function resolveDark(pref) {
    if (pref === 'dark') return true;
    if (pref === 'light') return false;
    return !!(window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);
  }

  function applyTheme() {
    if (!state.root || !state.root.host) return;
    state.root.host.dataset.theme = resolveDark(state.themePref) ? 'dark' : 'light';
  }

  function toast(text) {
    const root = ensureRoot();
    const old = root.layer.querySelector('.pv-toast');
    if (old) old.remove();
    const node = el('div', 'pv-toast', text);
    root.layer.appendChild(node);
    setTimeout(() => node.remove(), 2600);
  }

  function positionPanel(anchor) {
    const panel = state.panel;
    if (!panel || !anchor) return;
    const rect = anchor.getBoundingClientRect();
    const vw = window.innerWidth;
    const vh = window.innerHeight;
    const width = Math.min(PANEL_WIDTH, Math.max(0, vw - 16));
    let left = rect.left;
    if (left + width > vw - 8) left = Math.max(8, vw - width - 8);
    if (left < 8) left = 8;
    const panelHeight = Math.min(panel.offsetHeight || panel.scrollHeight || 200, vh - 16);
    let top = rect.bottom + 6;
    if (top + panelHeight > vh - 8 && rect.top - panelHeight - 6 > 8) top = rect.top - panelHeight - 6;
    if (top + panelHeight > vh - 8) top = Math.max(8, vh - panelHeight - 8);
    if (top < 8) top = 8;
    panel.style.left = left + 'px';
    panel.style.top = top + 'px';
  }

  function hidePanel() {
    if (state.totpTimer) {
      clearInterval(state.totpTimer);
      state.totpTimer = null;
    }
    if (state.panel) {
      state.panel.remove();
      state.panel = null;
    }
    state.activeField = null;
    state.activeKind = null;
  }

  // ---------- 新密码强度提示 + 生成强密码（注册 / 改密场景） ----------

  function strengthOf(pw) {
    const s = String(pw || '');
    if (!s) return { score: 0, label: '未输入', color: '#d0d0d0', lit: 0 };
    const weak = ['123456', '1234567', '12345678', '123456789', '1234567890', 'password', 'qwerty', 'abc123', '111111', '000000', 'iloveyou', 'admin', 'letmein', 'welcome', 'monkey', 'dragon', '88888888', '666666', 'a123456'];
    const low = s.toLowerCase();
    let classes = 0;
    if (/[a-z]/.test(s)) classes++;
    if (/[A-Z]/.test(s)) classes++;
    if (/[0-9]/.test(s)) classes++;
    if (/[^A-Za-z0-9]/.test(s)) classes++;
    const n = s.length;
    let score;
    if (n < 6 || weak.includes(low) || /^(.)\1+$/.test(s) || /^(0123456789|1234567890|abcdefghij)/.test(low)) score = 0;
    else if (n < 8 || classes <= 1) score = 1;
    else if (n < 10 || classes === 2) score = 2;
    else if (n < 14 || classes === 3) score = 3;
    else score = 4;
    const labels = ['弱', '弱', '中', '强', '很强'];
    const colors = ['#e5484d', '#e5484d', '#b26a00', '#1fb673', '#0e9f6e'];
    return { score, label: labels[score], color: colors[score], lit: Math.max(1, score) };
  }

  /** 是否「新密码」场景：注册 / 改密页的新密码框（确认密码框、当前密码框、登录密码框都不弹） */
  function isNewPasswordContext(field) {
    const info = classifyInput(field);
    if (!info || info.kind !== 'password') return false;
    if (info.role === 'confirm' || info.role === 'current') return false;
    const ac = (field.getAttribute('autocomplete') || '').toLowerCase();
    if (ac === 'new-password') return true;
    if (info.role === 'new') return true;
    const found = findFields(formScope(field));
    if (found.passwords.length >= 2) return true;
    if (found.passwords.length === 1 && found.usernames.length === 0) return true;
    return false;
  }

  function positionStrength(field) {
    const box = state.strength && state.strength.el;
    if (!box || !field) return;
    const rect = field.getBoundingClientRect();
    const vw = window.innerWidth;
    const vh = window.innerHeight;
    const w = box.offsetWidth || 240;
    const h = box.offsetHeight || 34;
    let left = rect.left;
    if (left + w > vw - 8) left = Math.max(8, vw - w - 8);
    if (left < 8) left = 8;
    let top = rect.bottom + 6;
    const panel = state.panel;
    if (panel && panel.isConnected) {
      const pr = panel.getBoundingClientRect();
      if (pr.left < left + w && pr.right > left && pr.top < top + h && pr.bottom > top) top = pr.bottom + 6;
    }
    if (top + h > vh - 8) top = Math.max(8, rect.top - h - 6);
    box.style.left = left + 'px';
    box.style.top = top + 'px';
  }

  function renderStrength(field) {
    if (!isNewPasswordContext(field)) return;
    const root = ensureRoot();
    let box = state.strength && state.strength.el;
    if (!box || !box.isConnected) {
      box = el('div', 'pv-strength');
      const meter = el('div', 'pv-meter');
      for (let i = 0; i < 4; i++) meter.appendChild(el('span', 'pv-meter-seg'));
      box.appendChild(meter);
      box.appendChild(el('span', 'pv-strength-label'));
      const gen = el('button', 'pv-gen-btn', '生成强密码');
      gen.type = 'button';
      gen.addEventListener('mousedown', (e) => e.preventDefault());
      gen.addEventListener('click', () => {
        const f = state.strength && state.strength.field;
        if (!f || !f.isConnected) return;
        const pw = PG.gen(16, { upper: true, lower: true, digits: true, symbols: true });
        setNativeValue(f, pw);
        const confirm = findFields(formScope(f)).passwords.find((p) => p.role === 'confirm');
        if (confirm && confirm.el !== f) setNativeValue(confirm.el, pw);
        renderStrength(f);
        toast('已生成 16 位强密码');
      });
      box.appendChild(gen);
      root.layer.appendChild(box);
    }
    state.strength = { el: box, field };
    const s = strengthOf(field.value);
    const segs = box.querySelectorAll('.pv-meter-seg');
    for (let i = 0; i < segs.length; i++) segs[i].style.background = i < s.lit ? s.color : '#e2e2e2';
    box.querySelector('.pv-strength-label').textContent = field.value ? '强度：' + s.label : '输入新密码';
    positionStrength(field);
  }

  function hideStrength() {
    if (state.strength && state.strength.el) state.strength.el.remove();
    state.strength = null;
  }

  function scheduleHide() {
    if (state.hideTimer) clearTimeout(state.hideTimer);
    state.hideTimer = setTimeout(() => {
      const root = state.root;
      if (!root) return;
      const active = document.activeElement;
      if (active && root.host.contains(active)) return;
      hidePanel();
    }, 180);
  }

  function renderPanel() {
    const root = ensureRoot();
    if (state.panel) state.panel.remove();
    const panel = el('div', 'pv-panel');
    state.panel = panel;

    const head = el('div', 'pv-head');
    head.appendChild(el('span', 'pv-brand', 'PassVault'));
    head.appendChild(el('span', 'pv-hint', state.locked ? '已锁定' : '点击填充'));
    panel.appendChild(head);

    if (state.locked) {
      const empty = el('div', 'pv-empty', 'PassVault 已锁定，点击浏览器工具栏的 PassVault 图标解锁');
      panel.appendChild(empty);
      root.layer.appendChild(panel);
      positionPanel(state.activeField);
      return;
    }

    const searchWrap = el('div', 'pv-search');
    const searchInput = el('input');
    searchInput.type = 'text';
    searchInput.placeholder = '搜索保险库…';
    searchInput.value = state.searchQuery;
    searchInput.addEventListener('input', () => {
      state.searchQuery = searchInput.value;
      runSearch(state.searchQuery);
    });
    searchWrap.appendChild(searchInput);
    panel.appendChild(searchWrap);

    const list = el('div', 'pv-list');
    const items = state.searchResults || state.matches;
    if (!items || items.length === 0) {
      list.appendChild(
        el('div', 'pv-empty', state.searchQuery ? '没有匹配的条目' : '没有匹配当前网站的条目，试试搜索'),
      );
    } else {
      for (const item of items) {
        const btn = el('button', 'pv-item');
        btn.type = 'button';
        btn.appendChild(el('span', 'pv-item-icon', '🔑'));
        const main = el('span', 'pv-item-main');
        main.appendChild(el('span', 'pv-item-title', item.title || '未命名'));
        main.appendChild(el('span', 'pv-item-sub', item.subtitle || ''));
        btn.appendChild(main);
        if (item.hasTotp) {
          const badge = el(
            'span',
            state.activeKind === 'otp' ? 'pv-badge pv-totp' : 'pv-badge',
            state.activeKind === 'otp' ? 'TOTP' : '2FA',
          );
          if (state.activeKind === 'otp') badge.setAttribute('data-id', item.id);
          btn.appendChild(badge);
        }
        if (item.favorite) btn.appendChild(el('span', 'pv-badge fav', '★'));
        btn.addEventListener('mousedown', (e) => e.preventDefault());
        btn.addEventListener('click', () => {
          if (state.activeKind === 'otp') fillTotp(item.id, state.activeField);
          else fillFromItem(item.id, state.activeField);
        });
        list.appendChild(btn);
      }
    }
    panel.appendChild(list);

    const foot = el('div', 'pv-foot');
    foot.appendChild(el('span', '', state.searchResults ? '搜索结果' : '当前网站匹配'));
    const lockBtn = el('button', '', '锁定');
    lockBtn.type = 'button';
    lockBtn.addEventListener('mousedown', (e) => e.preventDefault());
    lockBtn.addEventListener('click', async () => {
      await send({ type: 'pv:lock' });
      state.locked = true;
      state.matches = [];
      state.searchResults = null;
      renderPanel();
    });
    foot.appendChild(lockBtn);
    panel.appendChild(foot);

    root.layer.appendChild(panel);
    positionPanel(state.activeField);

    if (state.activeKind === 'otp') startTotpRefresh();
  }

  async function runSearch(query) {
    const q = (query || '').trim();
    if (!q) {
      state.searchResults = null;
      renderPanel();
      return;
    }
    const res = await send({ type: 'pv:search', query: q });
    if (!res || !res.ok) return;
    let items = res.items || [];
    if (state.activeKind === 'otp') items = items.filter((it) => it.hasTotp);
    state.searchResults = items;
    renderPanel();
  }

  function startTotpRefresh() {
    if (state.totpTimer) clearInterval(state.totpTimer);
    state.totpTimer = setInterval(() => {
      if (!state.panel || state.activeKind !== 'otp') {
        clearInterval(state.totpTimer);
        state.totpTimer = null;
        return;
      }
      refreshTotpBadges();
    }, 1000);
    refreshTotpBadges();
  }

  async function refreshTotpBadges() {
    if (!state.panel) return;
    const items = state.searchResults || state.matches;
    if (!items) return;
    const badges = new Map();
    for (const b of state.panel.querySelectorAll('.pv-totp')) badges.set(b.getAttribute('data-id'), b);
    for (const item of items) {
      if (!item.hasTotp) continue;
      const badge = badges.get(item.id);
      if (!badge) continue;
      const res = await send({ type: 'pv:totp', id: item.id });
      if (res && res.ok) badge.textContent = res.code + ' · ' + res.remaining + 's';
    }
  }

  async function onFieldFocus(field, info) {
    // 已经自动填充过的字段（同表单的账号/密码框）再次聚焦时不弹候选面板，避免「填好了又弹一次」
    if (state.autoFilled.has(field) && field.value) {
      hidePanel();
      return;
    }
    if (state.hideTimer) {
      clearTimeout(state.hideTimer);
      state.hideTimer = null;
    }
    state.activeField = field;
    state.activeKind = info.kind;
    state.searchQuery = '';
    state.searchResults = null;
    const domain = location.hostname;
    const res = await send({ type: 'pv:get-matches', domain });
    if (!res || !res.ok) return;
    if (state.activeField !== field) return;
    state.locked = !!res.locked;
    state.matches = res.matches || [];
    // 验证码框聚焦只保留带 TOTP 的条目（对齐 Android AutofillMatcher.fillCandidates）：
    // 无 TOTP 的密码条目填不了验证码；锁定态不弹解锁面板、无候选不弹空面板
    if (info.kind === 'otp') state.matches = state.matches.filter((m) => m.hasTotp);
    if (state.locked) {
      if (info.kind === 'otp') {
        hidePanel();
        return;
      }
      renderPanel();
      return;
    }
    if (state.matches.length === 0) {
      hidePanel();
      return;
    }
    renderPanel();
    // 唯一匹配（score>=80，与 Android AutofillMatcher.shouldAutoFill 同一口径）+ 用户手势激活时才自动填充（每个字段只自动填一次）：
    // 页面脚本无手势 focus() 不会触发自动填充，避免恶意页面诱导读取密码
    const gestureActive = !!(navigator.userActivation && navigator.userActivation.isActive);
    const roleFillable = info.kind === 'password' && (info.role === 'password' || info.role === 'current');
    if (
      PV.match.shouldAutoFill(state.matches) &&
      gestureActive &&
      (info.kind === 'username' || roleFillable) &&
      !state.autoFilled.has(field)
    ) {
      state.autoFilled.add(field);
      const scope = formScope(field);
      const found = findFields(scope);
      const picked = planFillForFound(found, field);
      const userEl = picked.usernameEl;
      const passEl = picked.passwordEl;
      // 同表单里一起被填充的账号/密码框也记为已自动填充：之后再聚焦它们不再弹候选面板
      if (userEl) state.autoFilled.add(userEl);
      if (passEl) state.autoFilled.add(passEl);
      const cred = await send({ type: 'pv:get-credential', id: state.matches[0].id });
      if (cred && cred.ok) {
        if (userEl && cred.credential.username) setNativeValue(userEl, cred.credential.username);
        if (passEl && cred.credential.password) setNativeValue(passEl, cred.credential.password);
      }
    }
  }

  // ---------- 保存提示 ----------

  function showSaveBar(payload, check) {
    const root = ensureRoot();
    if (state.saveBar) state.saveBar.remove();
    const bar = el('div', 'pv-savebar');
    state.saveBar = bar;

    const head = el('div', 'pv-savebar-head');
    head.appendChild(el('span', '', 'PassVault'));
    head.appendChild(el('span', '', check.action === 'update' ? '更新已保存的密码？' : '保存密码到 PassVault？'));
    bar.appendChild(head);

    const body = el('div', 'pv-savebar-body');
    body.appendChild(el('div', 'pv-savebar-site', payload.origin.replace(/^https?:\/\//, '')));
    body.appendChild(el('div', 'pv-savebar-user', payload.username || '（未填写账号）'));
    bar.appendChild(body);

    const actions = el('div', 'pv-savebar-actions');
    const saveBtn = el('button', 'pv-btn primary', '保存');
    saveBtn.type = 'button';
    const dismissBtn = el('button', 'pv-btn', '不保存');
    dismissBtn.type = 'button';
    actions.appendChild(saveBtn);
    actions.appendChild(dismissBtn);
    bar.appendChild(actions);

    const close = () => {
      bar.remove();
      if (state.saveBar === bar) state.saveBar = null;
    };

    saveBtn.addEventListener('click', async () => {
      saveBtn.disabled = true;
      saveBtn.textContent = '保存中…';
      const res = await send({ type: 'pv:save-login', payload });
      actions.remove();
      const msg = el('div', 'pv-savebar-msg');
      if (res && res.ok) {
        if (!res.changed) msg.textContent = '密码未变化，无需保存';
        else if (res.created) msg.textContent = '已保存到 PassVault';
        else msg.textContent = '已更新 PassVault 中的密码';
        if (res.warning) {
          msg.textContent += '（' + res.warning + '）';
          msg.className = 'pv-savebar-msg error';
        }
      } else {
        msg.textContent = '保存失败：' + ((res && res.error) || '未知错误');
        msg.className = 'pv-savebar-msg error';
      }
      bar.appendChild(msg);
      send({ type: 'pv:clear-pending-save' });
      setTimeout(close, 2200);
    });

    dismissBtn.addEventListener('click', () => {
      close();
      send({ type: 'pv:clear-pending-save' });
    });

    root.layer.appendChild(bar);
  }

  function collectLoginFromScope(scope, anchor) {
    const found = findFields(scope);
    // 无 <form> 的同页多表单（多个登录密码框）：先按提交按钮/输入框选最近的一组，
    // 不能把另一组空密码当成「两次输入不一致」而整页放弃保存
    const fillable = found.passwords.filter((f) => f.role === 'password' || f.role === 'current');
    const hasNewOrConfirm = found.passwords.some((f) => f.role === 'new' || f.role === 'confirm');
    let passwords = found.passwords;
    if (anchor && !(scope instanceof HTMLFormElement) && fillable.length > 1 && !hasNewOrConfirm) {
      const near = nearestField(fillable, anchor, true);
      const only = fillable.find((f) => f.el === near);
      if (only) passwords = [only];
    }
    const map = new Map();
    passwords.forEach((f, i) => map.set(i, f.role || 'password'));
    const selected = F.selectPasswordFields(map);
    if (selected.length === 0) return null;
    const passFields = selected.map((i) => passwords[i]);
    const password = passFields[0].el.value || '';
    if (!password) return null;
    for (const f of passFields.slice(1)) {
      if ((f.el.value || '') !== password) return null;
    }
    const userEl = anchor ? nearestField(found.usernames, passFields[0].el, true) : found.usernames[0]?.el;
    const username = userEl ? (userEl.value || '').trim() : '';
    return { username, password };
  }

  async function onSubmit(scope, anchor) {
    const login = collectLoginFromScope(scope || document, anchor);
    if (!login) return;
    const origin = F.loginOrigin(location.origin, null, false);
    if (!origin) return;
    const now = Date.now();
    if (
      state.lastSubmit &&
      state.lastSubmit.password === login.password &&
      state.lastSubmit.username === login.username &&
      now - state.lastSubmit.at < 1500
    ) {
      return;
    }
    state.lastSubmit = { ...login, at: now };
    const payload = {
      origin,
      url: location.href,
      username: login.username,
      password: login.password,
      title: document.title || '',
      browser: detectBrowserName(),
    };
    send({ type: 'pv:pending-save', payload }).catch(() => {});
    const check = await send({ type: 'pv:check-login', payload });
    if (!check || !check.ok) return;
    if (check.action === 'unchanged' || check.action === 'locked' || check.action === 'blocked' || check.action === 'ambiguous') {
      send({ type: 'pv:clear-pending-save' }).catch(() => {});
      return;
    }
    showSaveBar(payload, check);
  }

  async function checkPendingSave() {
    const res = await send({ type: 'pv:get-pending-save' });
    if (!res || !res.ok || !res.pending) return;
    const pending = res.pending;
    const origin = F.loginOrigin(location.origin, null, false);
    if (!origin || pending.origin !== origin) return;
    // 同一页面已经显示过就不再重复
    if (state.lastSubmit && state.lastSubmit.password === pending.password && state.lastSubmit.username === pending.username) {
      return;
    }
    const check = await send({ type: 'pv:check-login', payload: pending });
    if (!check || !check.ok) return;
    if (check.action === 'unchanged' || check.action === 'locked' || check.action === 'blocked' || check.action === 'ambiguous') {
      send({ type: 'pv:clear-pending-save' }).catch(() => {});
      return;
    }
    showSaveBar(pending, check);
  }

  // ---------- 事件监听 ----------

  document.addEventListener(
    'focusin',
    (e) => {
      const target = e.target;
      if (!(target instanceof HTMLInputElement)) return;
      const root = state.root;
      if (root && root.host.contains(target)) return;
      const info = classifyInput(target);
      if (!info) return;
      onFieldFocus(target, info);
      if (info.kind === 'password' && isNewPasswordContext(target)) renderStrength(target);
    },
    true,
  );

  document.addEventListener(
    'input',
    (e) => {
      const target = e.target;
      if (!(target instanceof HTMLInputElement) || target.type !== 'password') return;
      if (state.strength && state.strength.field === target) renderStrength(target);
    },
    true,
  );

  document.addEventListener(
    'focusout',
    (e) => {
      const target = e.target;
      if (!(target instanceof HTMLInputElement)) return;
      if (state.activeField === target) scheduleHide();
      if (state.strength && state.strength.field === target) {
        setTimeout(() => {
          const root = state.root;
          const active = document.activeElement;
          if (root && active && root.host.contains(active)) return;
          hideStrength();
        }, 150);
      }
    },
    true,
  );

  document.addEventListener(
    'mousedown',
    (e) => {
      const root = state.root;
      if (!root) return;
      const path = e.composedPath ? e.composedPath() : [];
      if (path.includes(root.host)) return;
      if (state.panel) hidePanel();
    },
    true,
  );

  document.addEventListener(
    'keydown',
    (e) => {
      if (e.key === 'Escape' && state.panel) hidePanel();
      if (e.key === 'Enter' && e.target instanceof HTMLInputElement) {
        const info = classifyInput(e.target);
        if (info && info.kind === 'password') {
          setTimeout(() => onSubmit(formScope(e.target), e.target), 0);
        }
      }
    },
    true,
  );

  document.addEventListener(
    'submit',
    (e) => {
      const form = e.target;
      if (form instanceof HTMLFormElement) onSubmit(form);
    },
    true,
  );

  document.addEventListener(
    'click',
    (e) => {
      const path = e.composedPath ? e.composedPath() : [e.target];
      for (const node of path) {
        if (node instanceof HTMLButtonElement) {
          const type = (node.getAttribute('type') || 'submit').toLowerCase();
          if (type === 'button' || type === 'reset') break;
          onSubmit(node.form || node.closest('form') || formScope(node), node);
          break;
        }
        if (node instanceof HTMLInputElement && (node.type === 'submit' || node.type === 'image')) {
          onSubmit(node.form || node.closest('form') || formScope(node), node);
          break;
        }
      }
    },
    true,
  );

  window.addEventListener('resize', () => {
    if (state.panel && state.activeField) positionPanel(state.activeField);
    if (state.strength && state.strength.field) positionStrength(state.strength.field);
  });

  window.addEventListener(
    'scroll',
    () => {
      if (state.panel && state.activeField) positionPanel(state.activeField);
      if (state.strength && state.strength.field) positionStrength(state.strength.field);
    },
    true,
  );

  chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
    if (!msg || typeof msg.type !== 'string') return false;
    if (msg.type === 'pv:fill') {
      fillFromItem(msg.id, document.activeElement)
        .then((r) => sendResponse(r))
        .catch((e) => sendResponse({ ok: false, error: (e && e.message) || String(e) }));
      return true;
    }
    if (msg.type === 'pv:fill-totp') {
      fillTotp(msg.id, document.activeElement)
        .then((r) => sendResponse(r))
        .catch((e) => sendResponse({ ok: false, error: (e && e.message) || String(e) }));
      return true;
    }
    return false;
  });

  // 主题偏好：跟随 popup「外观与主题」（system/light/dark），系统切换时同步
  send({ type: 'pv:prefs-get' }).then((r) => {
    if (r && r.ok && r.prefs) {
      state.themePref = r.prefs.theme || 'system';
      applyTheme();
    }
  });
  try {
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    if (mq && mq.addEventListener) mq.addEventListener('change', applyTheme);
  } catch (_) {}
  try {
    chrome.storage.onChanged.addListener((changes, area) => {
      if (area === 'local' && changes.pvPrefs) {
        const prefs = changes.pvPrefs.newValue || {};
        state.themePref = prefs.theme || 'system';
        applyTheme();
      }
    });
  } catch (_) {}

  // 页面加载后检查是否有跨页面跳转带来的待保存登录
  setTimeout(() => {
    checkPendingSave().catch(() => {});
  }, 400);
})();
