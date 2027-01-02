/**
 * 浏览器端到端实测（Edge headless + 真实扩展 dist/）：
 * - 加载扩展，确认 service worker 注册
 * - options 页面配置 WebDAV 并测试连接
 * - popup 页面用主密码从 WebDAV 解锁
 * - 测试登录页：聚焦密码框自动填充、浮层候选、OTP 字段显示 TOTP
 * - 提交新密码 → 跨页面跳转后出现保存提示 → 点保存 → 校验 WebDAV 上的 KDBX 已更新
 * 用法: node test/browser-e2e.mjs
 */
import { JSDOM } from 'jsdom';
import { createRequire } from 'node:module';
import { spawn, execFileSync } from 'node:child_process';
import crypto from 'node:crypto';
import http from 'node:http';
import { cpSync, mkdirSync, readFileSync, rmSync } from 'node:fs';
import path from 'node:path';

const require = createRequire(import.meta.url);
const dom = new JSDOM('');
globalThis.DOMParser = dom.window.DOMParser;
globalThis.XMLSerializer = dom.window.XMLSerializer;
globalThis.kdbxweb = require('kdbxweb');
globalThis.PV = { totp: require('../src/lib/totp.js') };
const kdbx = require('../src/lib/kdbx.js');
const { WebDavClient } = require('../src/lib/webdav.js');

const PASSWORD = 'test-master-password-2026';
const EXT_MANIFEST = JSON.parse(readFileSync('src/manifest.json', 'utf8'));
const EXT_VERSION = EXT_MANIFEST.version;

/** 与 Chrome/Edge 相同规则：扩展 ID = SHA-256(公钥 SPKI DER) 前 16 字节映射到 a-p */
function extensionIdFromKey(keyB64) {
  const spki = Buffer.from(keyB64, 'base64');
  const hash = crypto.createHash('sha256').update(spki).digest();
  let id = '';
  for (let i = 0; i < 16; i++) id += String.fromCharCode(97 + (hash[i] >> 4)) + String.fromCharCode(97 + (hash[i] & 15));
  return id;
}
const EXPECTED_EXT_ID = EXT_MANIFEST.key ? extensionIdFromKey(EXT_MANIFEST.key) : '';
const DAV_PORT = 18330;
const SITE_PORT = 18331;
const CDP_PORT = 9346; // 避开 Capy 桌面应用占用的 9335/9336 调试端口
const EDGE = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const EXT_DIST = path.resolve('dist');
const REPO = path.resolve('..', 'PassVault-v1.14.2');
const SERVER = path.join(REPO, 'tools', 'dav_mock_server.py');
const DAV_ROOT = path.resolve('test/tmp/e2e-davroot');
const PROFILE = path.resolve('test/tmp/e2e-edge-profile');

let passed = 0;
let failed = 0;
function assert(cond, msg) {
  if (cond) {
    passed++;
    console.log('  ✓ ' + msg);
  } else {
    failed++;
    console.error('  ❌ ' + msg);
  }
}

function sleep(ms) {
  return new Promise((r) => setTimeout(r, ms));
}

async function waitFor(fn, timeoutMs, label) {
  const start = Date.now();
  let lastErr = null;
  while (Date.now() - start < timeoutMs) {
    try {
      const v = await fn();
      if (v) return v;
    } catch (e) {
      lastErr = e;
    }
    await sleep(200);
  }
  throw new Error('等待超时：' + label + (lastErr ? '（' + lastErr.message + '）' : ''));
}

// ---------- CDP ----------

class Cdp {
  constructor(wsUrl) {
    this.wsUrl = wsUrl;
    this.seq = 0;
    this.pending = new Map();
  }
  async connect() {
    this.ws = new WebSocket(this.wsUrl);
    await new Promise((resolve, reject) => {
      this.ws.onopen = () => resolve();
      this.ws.onerror = () => reject(new Error('CDP WebSocket 连接失败'));
    });
    this.ws.onmessage = (ev) => {
      const msg = JSON.parse(ev.data);
      if (msg.id && this.pending.has(msg.id)) {
        const p = this.pending.get(msg.id);
        this.pending.delete(msg.id);
        if (msg.error) p.reject(new Error(msg.error.message));
        else p.resolve(msg.result);
      }
    };
  }
  send(method, params) {
    const id = ++this.seq;
    return new Promise((resolve, reject) => {
      this.pending.set(id, { resolve, reject });
      this.ws.send(JSON.stringify({ id, method, params: params || {} }));
    });
  }
  async eval(expression) {
    const res = await this.send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
    if (res.exceptionDetails) {
      const desc =
        (res.exceptionDetails.exception && res.exceptionDetails.exception.description) || res.exceptionDetails.text;
      throw new Error('页面执行出错：' + desc);
    }
    return res.result ? res.result.value : undefined;
  }
  close() {
    try {
      this.ws.close();
    } catch (_) {}
  }
}

async function openTab(url) {
  const res = await fetch('http://127.0.0.1:' + CDP_PORT + '/json/new?' + encodeURIComponent(url), { method: 'PUT' });
  const target = await res.json();
  const cdp = new Cdp(target.webSocketDebuggerUrl);
  await cdp.connect();
  await cdp.send('Runtime.enable');
  await cdp.send('DOM.enable');
  await waitFor(async () => (await cdp.eval('document.readyState')) === 'complete', 10000, '页面加载 ' + url);
  return cdp;
}

function findNode(root, predicate) {
  if (!root) return null;
  if (predicate(root)) return root;
  const lists = [];
  if (root.shadowRoots) lists.push(...root.shadowRoots);
  if (root.children) lists.push(...root.children);
  if (root.contentDocument) lists.push(root.contentDocument);
  for (const child of lists) {
    const found = findNode(child, predicate);
    if (found) return found;
  }
  return null;
}

function findAllNodes(root, predicate, out) {
  out = out || [];
  if (!root) return out;
  if (predicate(root)) out.push(root);
  const lists = [];
  if (root.shadowRoots) lists.push(...root.shadowRoots);
  if (root.children) lists.push(...root.children);
  if (root.contentDocument) lists.push(root.contentDocument);
  for (const child of lists) findAllNodes(child, predicate, out);
  return out;
}

async function nodeText(cdp, node) {
  const resolved = await cdp.send('DOM.resolveNode', { nodeId: node.nodeId });
  const r = await cdp.send('Runtime.callFunctionOn', {
    objectId: resolved.object.objectId,
    functionDeclaration: 'function() { return this.textContent; }',
    returnByValue: true,
  });
  return (r.result && r.result.value) || '';
}

function hasClass(node, cls) {
  const attrs = node.attributes || [];
  for (let i = 0; i < attrs.length; i += 2) {
    if (attrs[i] === 'class' && String(attrs[i + 1]).split(/\s+/).includes(cls)) return true;
  }
  return false;
}

async function pierceDoc(cdp) {
  const doc = await cdp.send('DOM.getDocument', { depth: -1, pierce: true });
  return doc.root;
}

async function clickNode(cdp, node) {
  const resolved = await cdp.send('DOM.resolveNode', { nodeId: node.nodeId });
  await cdp.send('Runtime.callFunctionOn', {
    objectId: resolved.object.objectId,
    functionDeclaration: 'function() { this.click(); }',
  });
}

// ---------- 测试页面 ----------

function startSite() {
  const page = `<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8"><title>Local Test Login</title></head>
<body>
  <h1>Local Test Login</h1>
  <form id="login-form" action="/welcome" method="get">
    <label for="username">用户名</label>
    <input id="username" name="username" type="text" autocomplete="username">
    <label for="password">密码</label>
    <input id="password" name="password" type="password" autocomplete="current-password">
    <label for="otp">验证码</label>
    <input id="otp" name="otp" type="text" autocomplete="one-time-code" inputmode="numeric">
    <button type="submit">登录</button>
  </form>
</body></html>`;
  const server = http.createServer((req, res) => {
    if (req.url.startsWith('/welcome')) {
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      res.end('<!doctype html><html><head><meta charset="utf-8"><title>Welcome</title></head><body><h1>Welcome</h1></body></html>');
      return;
    }
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
    res.end(page);
  });
  return new Promise((resolve) => server.listen(SITE_PORT, '0.0.0.0', () => resolve(server)));
}

function startDav() {
  const child = spawn('python', ['-I', SERVER, String(DAV_PORT), DAV_ROOT], {
    env: { ...process.env },
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('mock WebDAV 启动超时')), 8000);
    child.stdout.on('data', (d) => {
      if (String(d).includes('DAV mock on')) {
        clearTimeout(timer);
        resolve(child);
      }
    });
    child.stderr.on('data', () => {});
    child.on('exit', (code) => {
      clearTimeout(timer);
      reject(new Error('mock WebDAV 退出: ' + code));
    });
  });
}

async function waitReachable(port) {
  for (let i = 0; i < 50; i++) {
    try {
      await fetch('http://127.0.0.1:' + port + '/');
      return;
    } catch (_) {
      await sleep(100);
    }
  }
  throw new Error('端口 ' + port + ' 不可达');
}

function toArrayBuffer(bytes) {
  const b = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  return b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength);
}

async function main() {
  rmSync(DAV_ROOT, { recursive: true, force: true });
  rmSync(PROFILE, { recursive: true, force: true });
  mkdirSync(DAV_ROOT, { recursive: true });
  mkdirSync(PROFILE, { recursive: true });

  const site = await startSite();
  const davSrv = await startDav();
  await waitReachable(DAV_PORT);

  // 初始 KDBX：站点 http://127.0.0.1:18331
  const vault0 = {
    app: 'passvault',
    format: 1,
    rev: 1,
    updatedAt: Date.now(),
    items: [
      {
        id: '11111111-2222-4333-8444-555555555555',
        type: 'password',
        title: 'Local Test',
        favorite: true,
        tags: [],
        deleted: false,
        createdAt: 1,
        updatedAt: 2,
        fields: {
          username: 'alice',
          password: 'secret123',
          url: 'http://127.0.0.1:' + SITE_PORT,
          totpSecret: 'JBSWY3DPEHPK3PXP',
        },
        entries: [],
      },
    ],
  };
  const kdbxBytes = new Uint8Array(await kdbx.encode(vault0, PASSWORD));
  const dav = new WebDavClient({ url: 'http://127.0.0.1:' + DAV_PORT, user: '', pass: '', dir: 'passvault' });
  await dav.putKdbx(kdbxBytes, { createOnly: true });

  const edge = spawn(
    EDGE,
    [
      '--headless=new',
      '--remote-debugging-port=' + CDP_PORT,
      '--user-data-dir=' + PROFILE,
      '--disable-extensions-except=' + EXT_DIST,
      '--load-extension=' + EXT_DIST,
      '--host-resolver-rules=MAP * 127.0.0.1',
      '--no-proxy-server',
      '--no-first-run',
      '--no-default-browser-check',
      '--disable-gpu',
      '--window-size=1000,800',
      'about:blank',
    ],
    { stdio: 'ignore' },
  );

  let extId = null;
  let edge2 = null;
  try {
    console.log('[1] 扩展加载');
    extId = await waitFor(async () => {
      const res = await fetch('http://127.0.0.1:' + CDP_PORT + '/json/list');
      const list = await res.json();
      const sw = list.find((t) => t.type === 'service_worker' && /\/background\/service-worker\.js$/.test(t.url || ''));
      if (!sw) return null;
      const m = /^chrome-extension:\/\/([a-p]+)\//.exec(sw.url);
      return m ? m[1] : null;
    }, 20000, '扩展 service worker 注册');
    assert(!!extId, '扩展 service worker 已注册，ID=' + extId);
    assert(
      !!EXPECTED_EXT_ID && extId === EXPECTED_EXT_ID,
      '扩展 ID 由 manifest.key 固定：' + extId + '（期望 ' + EXPECTED_EXT_ID + '）',
    );

    console.log('[1b] 换目录加载同一扩展：扩展 ID 不变（不会变成新扩展）');
    {
      const copyDir = path.resolve('test/tmp/e2e-ext-copy');
      const profile2 = path.resolve('test/tmp/e2e-edge-profile2');
      rmSync(copyDir, { recursive: true, force: true });
      rmSync(profile2, { recursive: true, force: true });
      cpSync(EXT_DIST, copyDir, { recursive: true });
      mkdirSync(profile2, { recursive: true });
      const CDP_PORT2 = 9348;
      edge2 = spawn(
        EDGE,
        [
          '--headless=new',
          '--remote-debugging-port=' + CDP_PORT2,
          '--user-data-dir=' + profile2,
          '--disable-extensions-except=' + copyDir,
          '--load-extension=' + copyDir,
          '--no-first-run',
          '--no-default-browser-check',
          '--disable-gpu',
          'about:blank',
        ],
        { stdio: 'ignore' },
      );
      const extId2 = await waitFor(async () => {
        const res = await fetch('http://127.0.0.1:' + CDP_PORT2 + '/json/list');
        const list = await res.json();
        const sw = list.find((t) => t.type === 'service_worker' && /\/background\/service-worker\.js$/.test(t.url || ''));
        if (!sw) return null;
        const m = /^chrome-extension:\/\/([a-p]+)\//.exec(sw.url);
        return m ? m[1] : null;
      }, 20000, '复制目录加载的扩展 service worker 注册');
      assert(extId2 === extId, '复制到不同目录加载后扩展 ID 仍为 ' + extId + '（同 ID → 配置与解锁状态保留）');
      try {
        execFileSync('taskkill', ['/PID', String(edge2.pid), '/T', '/F'], { stdio: 'ignore' });
      } catch (_) {}
      edge2 = null;
    }

    console.log('[2] options 页面配置 WebDAV');
    const options = await openTab('chrome-extension://' + extId + '/options/options.html');
    await sleep(800);
    await options.eval(`(() => {
      document.getElementById('dav-url').value = 'http://127.0.0.1:${DAV_PORT}/';
      document.getElementById('dav-dir').value = 'passvault';
      document.getElementById('btn-save').click();
    })()`);
    await waitFor(
      async () => (await options.eval(`document.getElementById('config-msg').textContent`)).includes('配置已保存'),
      8000,
      '保存配置',
    );
    assert(true, 'options 保存 WebDAV 配置成功');
    const optStatus = await options.eval(`document.getElementById('status-line').textContent`);
    assert(
      optStatus.includes('WebDAV：http://127.0.0.1:' + DAV_PORT + ' / passvault') && !optStatus.includes('/ /'),
      '地址带尾斜杠时状态行不出现两条斜杠：' + optStatus,
    );
    const versionLine = await options.eval(`document.getElementById('version-line').textContent`);
    assert(versionLine.includes('当前版本：v' + EXT_VERSION), 'options 显示当前扩展版本：' + versionLine);
    await options.eval(`document.getElementById('btn-test').click()`);
    await waitFor(
      async () => (await options.eval(`document.getElementById('config-msg').textContent`)).includes('连接成功'),
      10000,
      '测试连接',
    );
    assert(true, 'options 测试连接成功');
    // 深色模式（prefers-color-scheme: dark）适配：options 页跟随系统深色
    await options.send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'dark' }] });
    await sleep(150);
    const optDark = await options.eval(
      `JSON.stringify({ bg: getComputedStyle(document.body).backgroundColor, card: getComputedStyle(document.querySelector('.card')).backgroundColor, text: getComputedStyle(document.body).color })`,
    );
    assert(
      optDark === JSON.stringify({ bg: 'rgb(18, 18, 18)', card: 'rgb(30, 30, 30)', text: 'rgb(242, 242, 242)' }),
      'options 页深色模式配色（#121212 / #1e1e1e / #f2f2f2）：' + optDark,
    );
    await options.send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'light' }] });

    console.log('[2c] popup 锁定视图内设置（不再打开 options 页面）');
    {
      const pL = await openTab('chrome-extension://' + extId + '/popup/popup.html');
      await waitFor(async () => (await pL.eval(`document.getElementById('view-locked').hidden === false`)), 5000, 'popup 锁定视图');
      const tabsBefore = await pL.eval(`chrome.tabs.query({}).then((t) => t.length)`);
      await pL.eval(`document.getElementById('link-options').click()`);
      await waitFor(async () => (await pL.eval(`document.getElementById('subpage').hidden === false`)), 5000, '锁定态设置子页显示');
      const sub = await pL.eval(`document.getElementById('subpage').textContent`);
      assert(
        sub.includes('WebDAV 同步') && sub.includes('保存配置') && sub.includes('本地导入') && sub.includes('导入并解锁'),
        '未解锁也能在悬浮窗内配置 WebDAV 与本地导入：' + sub.slice(0, 80),
      );
      const tabsAfter = await pL.eval(`chrome.tabs.query({}).then((t) => t.length)`);
      assert(tabsAfter === tabsBefore, '点设置不打开新页面（标签页数不变）：' + tabsBefore + ' → ' + tabsAfter);
      await pL.eval(`(() => { const b = [...document.querySelectorAll('#subpage .sub-header button')].find(x => x.textContent === '‹'); if (b) b.click(); })()`);
      await waitFor(
        async () => (await pL.eval(`document.getElementById('subpage').hidden === true && document.getElementById('view-locked').hidden === false`)),
        5000,
        '返回锁屏',
      );
      assert(true, '锁定态设置子页返回后回到解锁视图');
      pL.close();
    }

    console.log('[3] popup 解锁（从 WebDAV 拉取 KDBX）');
    const popup = await openTab('chrome-extension://' + extId + '/popup/popup.html');
    await waitFor(async () => (await popup.eval(`document.getElementById('view-locked').hidden === false`)), 5000, 'popup 锁定视图');
    await popup.eval(`(() => {
      document.getElementById('password').value = ${JSON.stringify(PASSWORD)};
      document.getElementById('unlock-form').requestSubmit();
    })()`);
    await waitFor(async () => (await popup.eval(`document.getElementById('view-unlocked').hidden === false`)), 15000, 'popup 解锁');
    const statusLine = await popup.eval(`document.getElementById('status-line').textContent`);
    assert(statusLine.includes('已解锁') && statusLine.includes('1 条'), 'popup 解锁成功：' + statusLine);
    const listText = await popup.eval(`document.getElementById('list').textContent`);
    assert(listText.includes('Local Test'), 'popup 列表显示 Local Test 条目');

    console.log('[3b] 重新打开 popup：保持解锁，不需要再次输入主密码');
    popup.close();
    const popup2 = await openTab('chrome-extension://' + extId + '/popup/popup.html');
    await waitFor(
      async () => (await popup2.eval(`document.getElementById('status-line').textContent.includes('已解锁')`)),
      8000,
      'popup 重开保持解锁',
    );
    const statusLine2 = await popup2.eval(`document.getElementById('status-line').textContent`);
    assert(statusLine2.includes('已解锁'), '重开 popup 仍显示已解锁：' + statusLine2);
    const listText2 = await popup2.eval(`document.getElementById('list').textContent`);
    assert(listText2.includes('Local Test'), '重开 popup 列表仍显示条目');
    popup2.close();

    console.log('[3c] popup 更新提示（有新版本时显示）');
    {
      const pSet = await openTab('chrome-extension://' + extId + '/popup/popup.html');
      await pSet.eval(`chrome.storage.local.set({ pvUpdateInfo: {
        current: ${JSON.stringify(EXT_VERSION)},
        latest: '9.9.9',
        hasUpdate: true,
        url: 'https://example.com/PassVault-BrowserExt-v9.9.9.zip',
        releaseUrl: 'https://example.com/releases',
        assetName: 'PassVault-BrowserExt-v9.9.9.zip',
        checkedAt: Date.now(),
      } })`);
      pSet.close();
      const p3 = await openTab('chrome-extension://' + extId + '/popup/popup.html');
      await waitFor(
        async () => (await p3.eval(`document.getElementById('update-bar').hidden === false`)),
        8000,
        'popup 更新提示条显示',
      );
      const updText = await p3.eval(`document.getElementById('update-text').textContent`);
      assert(
        updText.includes('发现新版本 v9.9.9') && updText.includes('当前 v' + EXT_VERSION),
        'popup 显示新版本提示：' + updText,
      );
      assert((await p3.eval(`!!document.getElementById('btn-update')`)) === true, 'popup 更新提示条带下载按钮');
      await p3.eval(`chrome.storage.local.remove('pvUpdateInfo')`);
      p3.close();
    }

    console.log('[4] 测试登录页：自动填充与浮层');
    const page = await openTab('http://127.0.0.1:' + SITE_PORT + '/');
    await sleep(600);
    // 无用户手势的脚本 focus() 不应自动填充（防恶意页面脚本诱导读取密码）
    await page.eval(`document.getElementById('password').focus()`);
    await sleep(900);
    const noGesture = await page.eval(
      `JSON.stringify({ u: document.getElementById('username').value, p: document.getElementById('password').value })`,
    );
    assert(noGesture === JSON.stringify({ u: '', p: '' }), '无用户手势的脚本 focus() 不会自动填充');
    await page.eval(`document.getElementById('password').blur()`);
    await sleep(300);
    // 真实点击密码框（用户手势）→ 自动填充
    const rect = JSON.parse(
      await page.eval(
        `(() => { const r = document.getElementById('password').getBoundingClientRect(); return JSON.stringify({ x: r.left + r.width / 2, y: r.top + r.height / 2 }); })()`,
      ),
    );
    await page.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: rect.x, y: rect.y, button: 'left', clickCount: 1 });
    await page.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: rect.x, y: rect.y, button: 'left', clickCount: 1 });
    await waitFor(
      async () => (await page.eval(`document.getElementById('username').value`)) === 'alice',
      8000,
      '自动填充用户名',
    );
    const filled = await page.eval(`JSON.stringify({ u: document.getElementById('username').value, p: document.getElementById('password').value })`);
    assert(filled === JSON.stringify({ u: 'alice', p: 'secret123' }), '聚焦密码框后自动填充账号密码');

    const root1 = await pierceDoc(page);
    const panel = findNode(root1, (n) => hasClass(n, 'pv-panel'));
    assert(!!panel, '浮层 .pv-panel 已显示（closed shadow DOM）');
    const itemNode = findNode(root1, (n) => hasClass(n, 'pv-item'));
    assert(!!itemNode, '浮层里有候选条目');

    // 深色模式：closed shadow DOM 里的浮层也要跟随 prefers-color-scheme
    await page.send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'dark' }] });
    await sleep(150);
    const rootDark = await pierceDoc(page);
    const darkPanel = findNode(rootDark, (n) => hasClass(n, 'pv-panel'));
    let panelDark = '';
    if (darkPanel) {
      const resolved = await page.send('DOM.resolveNode', { nodeId: darkPanel.nodeId });
      const st = await page.send('Runtime.callFunctionOn', {
        objectId: resolved.object.objectId,
        functionDeclaration:
          'function() { const s = getComputedStyle(this); return JSON.stringify({ bg: s.backgroundColor, color: s.color }); }',
        returnByValue: true,
      });
      panelDark = st.result.value;
    }
    assert(
      panelDark === JSON.stringify({ bg: 'rgb(30, 30, 30)', color: 'rgb(242, 242, 242)' }),
      '浮层深色模式配色（#1e1e1e / #f2f2f2）：' + panelDark,
    );
    await page.send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'light' }] });

    // 已自动填充的账号/密码框再次聚焦不再弹候选面板（避免「填好了又弹一次让我填充」）
    await page.eval(`document.getElementById('username').focus()`);
    await sleep(500);
    const rootNoPanel = await pierceDoc(page);
    assert(!findNode(rootNoPanel, (n) => hasClass(n, 'pv-panel')), '已自动填充的账号框聚焦不再弹面板');
    await page.eval(`document.getElementById('password').focus()`);
    await sleep(500);
    const rootNoPanel2 = await pierceDoc(page);
    assert(!findNode(rootNoPanel2, (n) => hasClass(n, 'pv-panel')), '已自动填充的密码框聚焦不再弹面板');

    console.log('[4b] 窄视口浮层不溢出视口（对齐 Android 宽度自适应 widthIn+fillMaxWidth）');
    {
      const narrow = await openTab('http://127.0.0.1:' + SITE_PORT + '/');
      await narrow.send('Emulation.setDeviceMetricsOverride', { width: 320, height: 600, deviceScaleFactor: 1, mobile: false });
      await sleep(600);
      const nr = JSON.parse(
        await narrow.eval(
          `(() => { const e = document.getElementById('password'); const r = e.getBoundingClientRect(); return JSON.stringify({ x: r.left + r.width / 2, y: r.top + r.height / 2, w: window.innerWidth, h: window.innerHeight }); })()`,
        ),
      );
      await narrow.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: nr.x, y: nr.y, button: 'left', clickCount: 1 });
      await narrow.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: nr.x, y: nr.y, button: 'left', clickCount: 1 });
      await sleep(1200);
      const nroot = await pierceDoc(narrow);
      const npanel = findNode(nroot, (n) => hasClass(n, 'pv-panel'));
      assert(!!npanel, '窄视口 320x600 下浮层出现');
      let nrect = null;
      if (npanel) {
        const resolved = await narrow.send('DOM.resolveNode', { nodeId: npanel.nodeId });
        const rr = await narrow.send('Runtime.callFunctionOn', {
          objectId: resolved.object.objectId,
          functionDeclaration:
            'function() { const r = this.getBoundingClientRect(); return JSON.stringify({ left: r.left, top: r.top, right: r.right, bottom: r.bottom, width: r.width }); }',
          returnByValue: true,
        });
        nrect = JSON.parse(rr.result.value);
      }
      assert(
        !!nrect && nrect.left >= 0 && nrect.right <= nr.w && nrect.top >= 0 && nrect.bottom <= nr.h,
        '窄视口 320x600 浮层完全在视口内：' + JSON.stringify(nrect) + ' vp=' + nr.w + 'x' + nr.h,
      );
      try {
        await narrow.send('Page.close');
      } catch (_) {}
      narrow.close();
      await page.send('Page.bringToFront');
      await sleep(400);
    }

    console.log('[5] OTP 字段显示 TOTP');
    await page.eval(`document.getElementById('otp').focus()`);
    await sleep(1200);
    const root2 = await pierceDoc(page);
    const badge = findNode(root2, (n) => hasClass(n, 'pv-badge'));
    let badgeText = '';
    if (badge && badge.children && badge.children[0]) badgeText = badge.children[0].nodeValue || '';
    assert(/^\d{6} · \d+s$/.test(badgeText), 'OTP 字段浮层显示 TOTP 码：' + badgeText);

    console.log('[5b] 注册表单：新密码强度提示 + 生成强密码');
    {
      await page.eval(`(() => {
        const form = document.createElement('form');
        form.id = 'signup-form';
        form.innerHTML = '<input type="text" id="signup-username" name="username" autocomplete="username"><input id="new-password" type="password" name="new_password" autocomplete="new-password"><input id="confirm-password" type="password" name="confirm_password"><button type="submit">注册</button>';
        document.body.appendChild(form);
      })()`);
      const realClick = async (sel) => {
        await page.eval(`document.querySelector('${sel}').scrollIntoView({ block: 'center' })`);
        await sleep(200);
        const r = JSON.parse(
          await page.eval(
            `(() => { const r = document.querySelector('${sel}').getBoundingClientRect(); return JSON.stringify({ x: r.left + r.width / 2, y: r.top + r.height / 2 }); })()`,
          ),
        );
        await page.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: r.x, y: r.y, button: 'left', clickCount: 1 });
        await page.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: r.x, y: r.y, button: 'left', clickCount: 1 });
      };
      const signupVals = async () =>
        page.eval(
          `JSON.stringify({ u: document.getElementById('signup-username').value, n: document.getElementById('new-password').value, c: document.getElementById('confirm-password').value })`,
        );
      // 真实点击（用户手势）确认密码框 / 新密码框：已存登录密码不应被自动填进去（对齐 Android passwordRole）
      await realClick('#confirm-password');
      await sleep(900);
      const afterConfirm = await signupVals();
      assert(afterConfirm === JSON.stringify({ u: '', n: '', c: '' }), '点击确认密码框不自动填充已存登录密码：' + afterConfirm);
      await page.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: 2, y: 2, button: 'left', clickCount: 1 });
      await page.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: 2, y: 2, button: 'left', clickCount: 1 });
      await sleep(300);
      await realClick('#new-password');
      await sleep(900);
      const afterNew = await signupVals();
      assert(afterNew === JSON.stringify({ u: '', n: '', c: '' }), '点击新密码框不自动填充已存登录密码：' + afterNew);
      await waitFor(
        async () => {
          const root = await pierceDoc(page);
          return !!findNode(root, (n) => hasClass(n, 'pv-strength'));
        },
        5000,
        '新密码强度浮层出现',
      );
      assert(true, '新密码框聚焦时弹出强度浮层 .pv-strength');
      const rootS = await pierceDoc(page);
      const genBtn = findNode(rootS, (n) => hasClass(n, 'pv-gen-btn'));
      assert(!!genBtn, '强度浮层带「生成强密码」按钮');
      await page.eval(`(() => { const i = document.getElementById('new-password'); i.focus(); i.value = 'abc'; i.dispatchEvent(new Event('input', { bubbles: true })); })()`);
      await sleep(300);
      const rootS2 = await pierceDoc(page);
      const labelNode = findNode(rootS2, (n) => hasClass(n, 'pv-strength-label'));
      let labelText = '';
      if (labelNode && labelNode.children && labelNode.children[0]) labelText = labelNode.children[0].nodeValue || '';
      assert(labelText.includes('弱'), '弱密码显示「弱」：' + labelText);
      const rootS3 = await pierceDoc(page);
      const genBtn2 = findNode(rootS3, (n) => hasClass(n, 'pv-gen-btn'));
      await clickNode(page, genBtn2);
      await sleep(400);
      const pwVal = await page.eval(`document.getElementById('new-password').value`);
      const confirmVal = await page.eval(`document.getElementById('confirm-password').value`);
      assert(
        pwVal.length === 16 && /[a-z]/.test(pwVal) && /[A-Z]/.test(pwVal) && /[0-9]/.test(pwVal) && /[^A-Za-z0-9]/.test(pwVal),
        '生成 16 位含大小写数字符号的强密码：' + pwVal,
      );
      assert(confirmVal === pwVal, '确认密码框同步填入');
      const rootS4 = await pierceDoc(page);
      const labelNode2 = findNode(rootS4, (n) => hasClass(n, 'pv-strength-label'));
      let labelText2 = '';
      if (labelNode2 && labelNode2.children && labelNode2.children[0]) labelText2 = labelNode2.children[0].nodeValue || '';
      assert(labelText2.includes('很强') || labelText2.includes('强'), '生成后强度显示强/很强：' + labelText2);
      await page.eval(`document.getElementById('password').focus()`);
      await sleep(400);
      const rootS5 = await pierceDoc(page);
      assert(!findNode(rootS5, (n) => hasClass(n, 'pv-strength')), '登录密码框不弹强度浮层');

      // 改密表单：当前密码框仍自动填充，新密码 / 确认密码框不填
      await page.eval(`(() => {
        const form = document.createElement('form');
        form.id = 'change-form';
        form.innerHTML = '<input type="text" id="change-username" name="username" autocomplete="username"><input id="current-password" type="password" name="current_password" autocomplete="current-password"><input id="change-new" type="password" name="new_password" autocomplete="new-password"><input id="change-confirm" type="password" name="confirm_password"><button type="submit">改密</button>';
        document.body.appendChild(form);
      })()`);
      await page.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: 2, y: 2, button: 'left', clickCount: 1 });
      await page.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: 2, y: 2, button: 'left', clickCount: 1 });
      await sleep(300);
      await realClick('#current-password');
      await sleep(900);
      const chVals = await page.eval(
        `JSON.stringify({ u: document.getElementById('change-username').value, cur: document.getElementById('current-password').value, n: document.getElementById('change-new').value, c: document.getElementById('change-confirm').value })`,
      );
      assert(
        chVals === JSON.stringify({ u: 'alice', cur: 'secret123', n: '', c: '' }),
        '改密页当前密码框自动填充，新密码/确认密码框不填：' + chVals,
      );
    }

    console.log('[5c] 无 <form> 的同页多表单（SPA 常见）：只填与当前字段配对的那一组');
    {
      const clickAt = async (sel) => {
        await page.eval(`document.querySelector('${sel}').scrollIntoView({ block: 'center' })`);
        await sleep(250);
        const r = JSON.parse(
          await page.eval(
            `(() => { const e = document.querySelector('${sel}'); const r = e.getBoundingClientRect(); return JSON.stringify({ x: r.left + r.width / 2, y: r.top + r.height / 2 }); })()`,
          ),
        );
        await page.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: r.x, y: r.y, button: 'left', clickCount: 1 });
        await page.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: r.x, y: r.y, button: 'left', clickCount: 1 });
      };
      // 先点空白处关掉上一个表单的候选浮层（fixed 定位的浮层可能挡住新插入的输入框）
      await page.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: 2, y: 2, button: 'left', clickCount: 1 });
      await page.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: 2, y: 2, button: 'left', clickCount: 1 });
      await sleep(300);
      await page.eval(`(() => {
        const wrap = document.createElement('div');
        wrap.id = 'nf-grp1';
        wrap.innerHTML = '<input id="nf-u1" name="username" autocomplete="username"><input id="nf-p1" name="password" type="password" autocomplete="current-password"><input id="nf-u2" name="username" autocomplete="username"><input id="nf-p2" name="password" type="password" autocomplete="current-password">';
        document.body.appendChild(wrap);
      })()`);
      await clickAt('#nf-u2');
      await waitFor(async () => (await page.eval(`document.getElementById('nf-p2').value`)) === 'secret123', 8000, '无 form 第二组账号框填充');
      const nf1 = await page.eval(
        `JSON.stringify({ u1: document.getElementById('nf-u1').value, p1: document.getElementById('nf-p1').value, u2: document.getElementById('nf-u2').value, p2: document.getElementById('nf-p2').value })`,
      );
      assert(
        nf1 === JSON.stringify({ u1: '', p1: '', u2: 'alice', p2: 'secret123' }),
        '点击无 form 第二组账号框只填第二组（不把密码填进第一组）：' + nf1,
      );

      await page.eval(`(() => {
        const wrap = document.createElement('div');
        wrap.id = 'nf-grp2';
        wrap.innerHTML = '<input id="nf-u3" name="username" autocomplete="username"><input id="nf-p3" name="password" type="password" autocomplete="current-password"><input id="nf-u4" name="username" autocomplete="username"><input id="nf-p4" name="password" type="password" autocomplete="current-password">';
        document.body.appendChild(wrap);
      })()`);
      await page.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: 2, y: 2, button: 'left', clickCount: 1 });
      await page.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: 2, y: 2, button: 'left', clickCount: 1 });
      await sleep(300);
      await clickAt('#nf-p4');
      await waitFor(async () => (await page.eval(`document.getElementById('nf-u4').value`)) === 'alice', 8000, '无 form 第二组密码框填充');
      const nf2 = await page.eval(
        `JSON.stringify({ u3: document.getElementById('nf-u3').value, p3: document.getElementById('nf-p3').value, u4: document.getElementById('nf-u4').value, p4: document.getElementById('nf-p4').value })`,
      );
      assert(
        nf2 === JSON.stringify({ u3: '', p3: '', u4: 'alice', p4: 'secret123' }),
        '点击无 form 第二组密码框只填第二组（不把账号填进第一组）：' + nf2,
      );

      // 提交按钮配对：第二组改成 bob/bobpass#9 后点它的提交按钮 → 待保存记录来自第二组
      await page.eval(`(() => {
        const btn = document.createElement('button');
        btn.id = 'nf-btn2';
        btn.type = 'submit';
        btn.textContent = '登录第二组';
        document.getElementById('nf-grp2').appendChild(btn);
        const set = (id, v) => {
          const el = document.getElementById(id);
          const d = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value');
          d.set.call(el, v);
          el.dispatchEvent(new Event('input', { bubbles: true }));
        };
        set('nf-u4', 'bob');
        set('nf-p4', 'bobpass#9');
        btn.click();
      })()`);
      const barText = async () => {
        const root = await pierceDoc(page);
        const bar = findNode(root, (n) => hasClass(n, 'pv-savebar'));
        if (!bar) return '';
        const resolved = await page.send('DOM.resolveNode', { nodeId: bar.nodeId });
        const r = await page.send('Runtime.callFunctionOn', {
          objectId: resolved.object.objectId,
          functionDeclaration: 'function() { return this.textContent; }',
          returnByValue: true,
        });
        return (r.result && r.result.value) || '';
      };
      await waitFor(async () => (await barText()).includes('bob'), 8000, '无 form 第二组提交按钮配对保存');
      const bobBar = await barText();
      assert(bobBar.includes('bob') && !bobBar.includes('alice'), '无 form 第二组提交按钮保存的账号来自第二组（bob 而不是第一组 alice）：' + bobBar);
    }

    console.log('[6] 提交新密码 → 跨页面保存提示 → 保存到 WebDAV');
    await page.eval(`(() => {
      const input = document.getElementById('password');
      const desc = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value');
      desc.set.call(input, 'newpass456');
      input.dispatchEvent(new Event('input', { bubbles: true }));
      input.dispatchEvent(new Event('change', { bubbles: true }));
      document.querySelector('#login-form button[type=submit]').click();
    })()`);
    await waitFor(async () => (await page.eval(`location.pathname`)) === '/welcome', 8000, '表单提交跳转');
    await waitFor(async () => {
      const root = await pierceDoc(page);
      return !!findNode(root, (n) => hasClass(n, 'pv-savebar'));
    }, 8000, '保存提示条出现');
    assert(true, '提交后新页面出现保存提示条 .pv-savebar');

    const root3 = await pierceDoc(page);
    const saveBar = findNode(root3, (n) => hasClass(n, 'pv-savebar'));
    const saveBtn = findNode(saveBar, (n) => n.nodeName === 'BUTTON');
    assert(!!saveBtn, '保存提示条里有保存按钮');
    await clickNode(page, saveBtn);
    await sleep(2500);

    const remote = await dav.getKdbx();
    const decoded = await kdbx.decode(toArrayBuffer(remote.bytes), PASSWORD);
    const item = decoded.items.find((i) => i.title === 'Local Test');
    assert(!!item && item.fields.password === 'newpass456', 'WebDAV 上的 KDBX 密码已更新为 newpass456');
    const history = JSON.parse((item && item.fields.history) || '[]');
    assert(history.some((h) => h.a === '修改密码' && h.old === 'secret123'), '密码修改历史记录了旧密码');

    console.log('[6b] OTP 聚焦只列带 TOTP 的条目（对齐 Android fillCandidates）+ 空白 TOTP 密钥口径');
    {
      const pop = await openTab('chrome-extension://' + extId + '/popup/popup.html');
      await waitFor(async () => (await pop.eval(`document.getElementById('view-unlocked').hidden === false`)), 8000, 'popup 已解锁');
      const setAutoSync = (v) =>
        pop.eval(`new Promise((resolve) => chrome.runtime.sendMessage({ type: 'pv:prefs-save', prefs: { autoSync: ${v} } }, resolve))`);
      // 关闭自动同步：空白 TOTP 密钥条目不会因 KDBX 编码跳过空密钥而被同步剥离，断言才稳定可复现
      await setAutoSync(false);
      const saveItemViaSw = (item) =>
        pop.eval(`new Promise((resolve) => {
          chrome.runtime.sendMessage({ type: 'pv:item-save', isNew: true, item: ${JSON.stringify(item)} }, resolve);
        })`);
      const siteUrl = 'http://127.0.0.1:' + SITE_PORT;
      const saveNoTotp = await saveItemViaSw({
        id: 'e2e00000-0000-4000-8000-0000000000a1',
        type: 'password',
        title: 'NoTotp Login',
        favorite: false,
        tags: [],
        fields: { username: 'bob', password: 'pw2', url: siteUrl },
        entries: [],
      });
      assert(!!(saveNoTotp && saveNoTotp.ok), '新建无 TOTP 同站点条目：' + JSON.stringify(saveNoTotp && saveNoTotp.error));
      const saveSecond = await saveItemViaSw({
        id: 'e2e00000-0000-4000-8000-0000000000a2',
        type: 'password',
        title: 'Second Totp',
        favorite: false,
        tags: [],
        fields: { username: 'carol', password: 'pw3', url: siteUrl, totpSecret: 'JBSWY3DPEHPK3PXP' },
        entries: [],
      });
      assert(!!(saveSecond && saveSecond.ok), '新建第二条带 TOTP 条目：' + JSON.stringify(saveSecond && saveSecond.error));
      const saveBlank = await saveItemViaSw({
        id: 'e2e00000-0000-4000-8000-0000000000a3',
        type: 'password',
        title: 'Blank Totp',
        favorite: false,
        tags: [],
        fields: { username: 'blank', password: 'pw4', totpSecret: '\uFEFF' },
        entries: [],
      });
      assert(!!(saveBlank && saveBlank.ok), '新建 BOM-only TOTP 密钥条目');
      const saveLocalhost = await saveItemViaSw({
        id: 'e2e00000-0000-4000-8000-0000000000a4',
        type: 'password',
        title: 'Nototp Site',
        favorite: false,
        tags: [],
        fields: { username: 'lh', password: 'pw5', url: 'http://127.0.0.2:' + SITE_PORT },
        entries: [],
      });
      assert(!!(saveLocalhost && saveLocalhost.ok), '新建 127.0.0.2 无 TOTP 条目');
      const searchRes = await pop.eval(
        `new Promise((resolve) => chrome.runtime.sendMessage({ type: 'pv:search', query: 'Blank Totp' }, resolve))`,
      );
      assert(
        searchRes && searchRes.ok && searchRes.items.length === 1 && searchRes.items[0].hasTotp === false,
        '搜索结果 hasTotp 对 BOM-only 密钥判 false：' + JSON.stringify(searchRes && searchRes.items),
      );
      const totpBlankRes = await pop.eval(
        `new Promise((resolve) => chrome.runtime.sendMessage({ type: 'pv:totp', id: 'e2e00000-0000-4000-8000-0000000000a3' }, resolve))`,
      );
      assert(
        totpBlankRes && totpBlankRes.ok === false && totpBlankRes.error === '该条目没有 TOTP 密钥',
        'BOM-only 密钥 getTotp 报「没有 TOTP 密钥」：' + JSON.stringify(totpBlankRes),
      );
      await setAutoSync(true);
      pop.close();
      const popDetail = await openTab('chrome-extension://' + extId + '/popup/popup.html');
      await waitFor(async () => (await popDetail.eval(`document.getElementById('list').textContent.includes('Blank Totp')`)), 8000, 'Blank Totp 出现在列表');
      await popDetail.eval(
        `(() => { for (const b of document.querySelectorAll('#list .item-head')) { if (b.textContent.includes('Blank Totp')) { b.click(); break; } } })()`,
      );
      await waitFor(async () => (await popDetail.eval(`document.getElementById('subpage').hidden === false`)), 5000, '打开 Blank Totp 详情');
      const blankDetail = await popDetail.eval(
        `JSON.stringify({ totpRow: !!document.querySelector('#subpage .totp-row'), copyTotp: [...document.querySelectorAll('#subpage button')].some((b) => b.textContent === '复制 TOTP') })`,
      );
      assert(blankDetail === JSON.stringify({ totpRow: false, copyTotp: false }), 'BOM-only TOTP 密钥条目详情不显示动态密码行：' + blankDetail);
      popDetail.close();

      // OTP 字段聚焦：只列带 TOTP 的条目（Local Test + Second Totp），不列 NoTotp Login；收藏徽标不被动态码覆盖
      await page.send('Page.navigate', { url: siteUrl + '/' });
      await waitFor(async () => (await page.eval('document.readyState')) === 'complete', 10000, '回到登录页');
      await sleep(1000);
      const realClickSel = async (sel) => {
        const r = JSON.parse(
          await page.eval(
            `(() => { const e = document.querySelector('${sel}'); const r = e.getBoundingClientRect(); return JSON.stringify({ x: r.left + r.width / 2, y: r.top + r.height / 2 }); })()`,
          ),
        );
        await page.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: r.x, y: r.y, button: 'left', clickCount: 1 });
        await page.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: r.x, y: r.y, button: 'left', clickCount: 1 });
      };
      let otpItemsReady = false;
      for (let i = 0; i < 10 && !otpItemsReady; i++) {
        await realClickSel('#otp');
        await sleep(600);
        const rootTry = await pierceDoc(page);
        otpItemsReady = findAllNodes(rootTry, (n) => hasClass(n, 'pv-item')).length >= 1;
        if (!otpItemsReady) {
          await page.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: 2, y: 2, button: 'left', clickCount: 1 });
          await page.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: 2, y: 2, button: 'left', clickCount: 1 });
          await sleep(300);
        }
      }
      assert(otpItemsReady, 'OTP 浮层候选出现');
      await sleep(1300);
      const rootOtp = await pierceDoc(page);
      const otpItems = findAllNodes(rootOtp, (n) => hasClass(n, 'pv-item'));
      const otpTexts = [];
      for (const n of otpItems) otpTexts.push(await nodeText(page, n));
      assert(
        otpItems.length === 2 && otpTexts.some((t) => t.includes('Local Test')) && otpTexts.some((t) => t.includes('Second Totp')) && !otpTexts.some((t) => t.includes('NoTotp Login')),
        'OTP 聚焦只列带 TOTP 的 2 条（不含 NoTotp Login）：' + JSON.stringify(otpTexts),
      );
      const totpBadges = findAllNodes(rootOtp, (n) => hasClass(n, 'pv-totp'));
      const totpBadgeTexts = [];
      for (const n of totpBadges) totpBadgeTexts.push(await nodeText(page, n));
      assert(
        totpBadges.length === 2 && totpBadgeTexts.every((t) => /^\d{6} · \d+s$/.test(t)),
        '两条 TOTP 徽标各自显示动态码：' + JSON.stringify(totpBadgeTexts),
      );
      const favBadges = findAllNodes(rootOtp, (n) => hasClass(n, 'fav'));
      const favTexts = [];
      for (const n of favBadges) favTexts.push(await nodeText(page, n));
      assert(favBadges.length === 1 && favTexts[0] === '★', '收藏徽标保持 ★ 不被动态码覆盖：' + JSON.stringify(favTexts));
      const secondNode = otpItems.find((n, i) => otpTexts[i].includes('Second Totp'));
      if (secondNode) await clickNode(page, secondNode);
      await waitFor(async () => /^\d{6}$/.test(await page.eval(`document.getElementById('otp').value`)), 5000, '点击 TOTP 候选填入验证码');
      assert(true, 'OTP 聚焦面板点击带 TOTP 条目填入 6 位验证码');

      // 站点只有无 TOTP 的匹配条目：普通输入框仍弹候选（证明 content script 已就绪），OTP 框不弹面板
      await page.send('Page.navigate', { url: 'http://127.0.0.2:' + SITE_PORT + '/' });
      await waitFor(async () => (await page.eval('location.hostname')) === '127.0.0.2', 8000, '导航到 127.0.0.2');
      await sleep(700);
      let lhPanelReady = false;
      for (let i = 0; i < 10 && !lhPanelReady; i++) {
        await realClickSel('#username');
        await sleep(600);
        const rootTry = await pierceDoc(page);
        lhPanelReady = !!findNode(rootTry, (n) => hasClass(n, 'pv-panel'));
        if (!lhPanelReady) {
          await page.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: 2, y: 2, button: 'left', clickCount: 1 });
          await page.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: 2, y: 2, button: 'left', clickCount: 1 });
          await sleep(300);
        }
      }
      assert(lhPanelReady, '127.0.0.2 普通输入框聚焦弹候选面板（content script 就绪）');
      await page.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: 2, y: 2, button: 'left', clickCount: 1 });
      await page.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: 2, y: 2, button: 'left', clickCount: 1 });
      await sleep(350);
      await realClickSel('#otp');
      await sleep(1200);
      const rootLh = await pierceDoc(page);
      assert(!findNode(rootLh, (n) => hasClass(n, 'pv-panel')), '只有无 TOTP 条目的站点聚焦 OTP 框不弹面板');
    }

    console.log('[6c] 同注册域子域唯一匹配（score 84）自动填充（对齐 Android shouldAutoFill >=80）');
    {
      const pop = await openTab('chrome-extension://' + extId + '/popup/popup.html');
      await waitFor(async () => (await pop.eval(`document.getElementById('view-unlocked').hidden === false`)), 8000, 'popup 已解锁');
      const saveSub = await pop.eval(`new Promise((resolve) => {
        chrome.runtime.sendMessage({ type: 'pv:item-save', isNew: true, item: {
          id: 'e2e00000-0000-4000-8000-0000000000b1',
          type: 'password',
          title: 'Sub Domain',
          favorite: false,
          tags: [],
          fields: { username: 'subuser', password: 'subpass', url: 'http://pvtest.test:${SITE_PORT}' },
          entries: [],
        } }, resolve);
      })`);
      assert(!!(saveSub && saveSub.ok), '新建同注册域父域条目 Sub Domain：' + JSON.stringify(saveSub && saveSub.error));
      pop.close();
      const subPage = await openTab('http://login.pvtest.test:' + SITE_PORT + '/');
      await waitFor(async () => (await subPage.eval('location.hostname')) === 'login.pvtest.test', 8000, '子域页面加载');
      await sleep(700);
      const subRect = JSON.parse(
        await subPage.eval(
          `(() => { const e = document.getElementById('password'); const r = e.getBoundingClientRect(); return JSON.stringify({ x: r.left + r.width / 2, y: r.top + r.height / 2 }); })()`,
        ),
      );
      await subPage.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: subRect.x, y: subRect.y, button: 'left', clickCount: 1 });
      await subPage.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: subRect.x, y: subRect.y, button: 'left', clickCount: 1 });
      await waitFor(async () => (await subPage.eval(`document.getElementById('username').value`)) === 'subuser', 8000, '子域唯一匹配自动填充');
      const subVals = JSON.parse(await subPage.eval(`JSON.stringify({ u: document.getElementById('username').value, p: document.getElementById('password').value })`));
      assert(subVals.u === 'subuser' && subVals.p === 'subpass', '同注册域子域唯一匹配（score 84）自动填充账号密码：' + JSON.stringify(subVals));
      subPage.close();
    }

    console.log('[4c] 空白密码条目不填（对齐 Android CredentialFieldPlan JsText.isBlank，共享向量 fill-value-cases）');
    {
      const pop = await openTab('chrome-extension://' + extId + '/popup/popup.html');
      await waitFor(async () => (await pop.eval(`document.getElementById('view-unlocked').hidden === false`)), 8000, 'popup 已解锁');
      const setAutoSync = (v) =>
        pop.eval(`new Promise((resolve) => chrome.runtime.sendMessage({ type: 'pv:prefs-save', prefs: { autoSync: ${v} } }, resolve))`);
      await setAutoSync(false);
      const saveItemViaSw = (item) =>
        pop.eval(`new Promise((resolve) => {
          chrome.runtime.sendMessage({ type: 'pv:item-save', isNew: true, item: ${JSON.stringify(item)} }, resolve);
        })`);
      const siteUrl = 'http://127.0.0.1:' + SITE_PORT;
      const s1 = await saveItemViaSw({
        id: 'e2e00000-0000-4000-8000-0000000000c1',
        type: 'password',
        title: 'Blank NBSP Pw',
        favorite: false,
        tags: [],
        fields: { username: 'nbspuser', password: '\u00A0', url: siteUrl },
        entries: [],
      });
      assert(!!(s1 && s1.ok), '新建 NBSP 密码条目：' + JSON.stringify(s1 && s1.error));
      const s2 = await saveItemViaSw({
        id: 'e2e00000-0000-4000-8000-0000000000c2',
        type: 'password',
        title: 'Blank Space Pw',
        favorite: false,
        tags: [],
        fields: { username: 'spaceuser', password: '   ', url: siteUrl },
        entries: [],
      });
      assert(!!(s2 && s2.ok), '新建空格密码条目：' + JSON.stringify(s2 && s2.error));
      await setAutoSync(true);
      pop.close();
      const pickBlank = async (title) => {
        const pg = await openTab('http://127.0.0.1:' + SITE_PORT + '/');
        await sleep(700);
        const r = JSON.parse(
          await pg.eval(
            `(() => { const e = document.getElementById('password'); const r = e.getBoundingClientRect(); return JSON.stringify({ x: r.left + r.width / 2, y: r.top + r.height / 2 }); })()`,
          ),
        );
        await pg.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: r.x, y: r.y, button: 'left', clickCount: 1 });
        await pg.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: r.x, y: r.y, button: 'left', clickCount: 1 });
        await waitFor(async () => {
          const root = await pierceDoc(pg);
          return !!findNode(root, (n) => hasClass(n, 'pv-panel'));
        }, 8000, '空白密码场景候选面板出现');
        const root = await pierceDoc(pg);
        const items = findAllNodes(root, (n) => hasClass(n, 'pv-item'));
        let target = null;
        for (const it of items) {
          const t = await nodeText(pg, it);
          if (t.includes(title)) {
            target = it;
            break;
          }
        }
        assert(!!target, '候选面板包含条目 ' + title);
        if (target) {
          await clickNode(pg, target);
          await sleep(900);
        }
        const vals = JSON.parse(
          await pg.eval(`JSON.stringify({ u: document.getElementById('username').value, p: document.getElementById('password').value })`),
        );
        pg.close();
        return vals;
      };
      const nbspVals = await pickBlank('Blank NBSP Pw');
      assert(nbspVals.u === 'nbspuser' && nbspVals.p === '', 'NBSP 密码不填（账号照填）：' + JSON.stringify(nbspVals));
      const spaceVals = await pickBlank('Blank Space Pw');
      assert(spaceVals.u === 'spaceuser' && spaceVals.p === '', '纯空格密码不填（账号照填）：' + JSON.stringify(spaceVals));
    }

    console.log('[7] 三 tab 界面：密码 / 笔记 / 设置');
    {
      const p = await openTab('chrome-extension://' + extId + '/popup/popup.html');
      await waitFor(async () => (await p.eval(`document.getElementById('view-unlocked').hidden === false`)), 8000, 'popup 解锁视图');
      await waitFor(async () => (await p.eval(`document.getElementById('list').textContent.includes('Local Test')`)), 8000, '密码列表加载');
      const catText = await p.eval(`document.getElementById('pw-cats').textContent`);
      assert(catText.includes('全部') && catText.includes('收藏') && catText.includes('动态码'), '密码页分类：全部/收藏/动态码');
      assert((await p.eval(`document.getElementById('btn-pw-new').hidden === false`)) === true, '密码页有新建按钮');

      await p.eval(`document.getElementById('btn-pw-new').click()`);
      await waitFor(async () => (await p.eval(`!!document.getElementById('edit-title')`)), 5000, '新建编辑页');
      await p.eval(`(() => {
        document.getElementById('edit-title').value = 'E2E 新站点';
        document.getElementById('ef-username').value = 'e2euser';
        document.getElementById('ef-password').value = 'e2epass#2026';
        document.getElementById('ef-url').value = 'https://e2e.example.com';
        document.querySelector('.tag-edit-btn').click();
      })()`);
      await waitFor(async () => (await p.eval(`!!document.querySelector('.tag-sheet-overlay')`)), 3000, '关联标签面板打开');
      assert((await p.eval(`document.querySelector('.tag-sheet-title').textContent`)) === '关联标签', '编辑页打开「关联标签」底部面板');
      await p.eval(`document.querySelector('.tag-sheet-add').click()`);
      await waitFor(async () => (await p.eval(`!document.querySelector('.tag-sheet-addrow').hidden`)), 3000, '添加输入行展开');
      await p.eval(`(() => {
        const input = document.querySelector('.tag-sheet-addrow input');
        input.value = 'e2e, 测试';
        input.dispatchEvent(new Event('input', { bubbles: true }));
        document.querySelector('.tag-sheet-ok').click();
      })()`);
      await waitFor(
        async () =>
          await p.eval(
            `[...document.querySelectorAll('.tag-option')].some((b) => b.textContent === 'e2e') && document.querySelectorAll('.tag-option.on').length === 2`,
          ),
        3000,
        '新标签按分隔符拆分并自动选中',
      );
      await p.eval(`document.querySelector('.tag-sheet-save').click()`);
      await waitFor(
        async () =>
          await p.eval(
            `!document.querySelector('.tag-sheet-overlay') && !!document.querySelector('.tag-edit-chips') && document.querySelector('.tag-edit-chips').textContent.includes('e2e')`,
          ),
        3000,
        '面板保存回写编辑页 chips',
      );
      await p.eval(`document.querySelector('.tag-edit-chips .tag-chip').click()`);
      await waitFor(async () => (await p.eval(`!!document.querySelector('.tag-sheet-overlay')`)), 3000, '点击已选标签再次打开面板');
      assert((await p.eval(`document.querySelectorAll('.tag-option.on').length`)) === 2, '再次打开面板时已选标签保持选中');
      await p.eval(`document.querySelector('.tag-sheet-overlay').dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))`);
      await waitFor(async () => (await p.eval(`!document.querySelector('.tag-sheet-overlay')`)), 3000, '点击遮罩关闭面板');
      await p.eval(`document.getElementById('btn-edit-save').click()`);
      await waitFor(async () => (await p.eval(`document.getElementById('list').textContent.includes('E2E 新站点')`)), 8000, '新条目出现在列表');
      assert(true, '新建密码条目（面板选标签）后列表出现 E2E 新站点');

      await p.eval(`(() => { for (const b of document.querySelectorAll('#list .item-head')) { if (b.textContent.includes('E2E 新站点')) { b.click(); break; } } })()`);
      await waitFor(async () => (await p.eval(`!!document.querySelector('#subpage .sub-header') && document.getElementById('subpage').textContent.includes('e2euser')`)), 8000, '详情页显示');
      const detailText = await p.eval(`document.getElementById('subpage').textContent`);
      assert(detailText.includes('e2euser') && detailText.includes('https://e2e.example.com'), '详情页显示账号与网址');
      assert(detailText.includes('••••••'), '详情页密码默认掩码');

      // 点「显示」看明文，30 秒后自动隐藏（测试里把 30000ms 的 setTimeout 加速到 400ms）
      {
        await p.eval(`(() => {
          window.__origSetTimeout = window.setTimeout;
          window.setTimeout = function (fn, ms) {
            return window.__origSetTimeout(fn, ms === 30000 ? 400 : ms);
          };
          const row = [...document.querySelectorAll('#subpage .field-row')].find((r) => { const l = r.querySelector('.field-label'); return l && l.textContent === '密码'; });
          const btn = [...row.querySelectorAll('.field-actions button')].find((b) => b.textContent === '显示');
          btn.click();
        })()`);
        await waitFor(async () => (await p.eval(`document.getElementById('subpage').textContent.includes('e2epass#2026')`)), 3000, '点击显示出现明文密码');
        assert(true, '点「显示」后显示明文密码');
        await waitFor(
          async () => (await p.eval(`!document.getElementById('subpage').textContent.includes('e2epass#2026') && document.getElementById('subpage').textContent.includes('••••••')`)),
          3000,
          '明文自动隐藏',
        );
        assert(true, '显示 30 秒后自动隐藏回掩码');
        await p.eval(`window.setTimeout = window.__origSetTimeout`);
      }

      // 复制密码后调度 30 秒自动清空剪贴板（记录只放 storage.session，并创建清除 alarm）
      {
        await p.eval(`(() => {
          const row = [...document.querySelectorAll('#subpage .field-row')].find((r) => { const l = r.querySelector('.field-label'); return l && l.textContent === '密码'; });
          const btn = [...row.querySelectorAll('.field-actions button')].find((b) => b.textContent === '复制');
          btn.click();
        })()`);
        await waitFor(
          async () =>
            await p.eval(
              `chrome.storage.session.get('pvClipboardPending').then((r) => !!(r.pvClipboardPending && r.pvClipboardPending.text === 'e2epass#2026'))`,
            ),
          5000,
          '剪贴板待清除记录',
        );
        assert(true, '复制密码后写入待清除剪贴板记录（storage.session）');
        const hasAlarm = await p.eval(`chrome.alarms.get('pv-clipboard-clear').then((a) => !!a)`);
        assert(hasAlarm === true, '复制后创建剪贴板清除 alarm');
        // 模拟 30 秒到期后重新打开 popup：popup 打开时清空剪贴板里的敏感内容
        await p.eval(`chrome.storage.session.get('pvClipboardPending').then((r) => chrome.storage.session.set({ pvClipboardPending: { text: r.pvClipboardPending.text, at: Date.now() - 60000 } }))`);
        const p2 = await openTab('chrome-extension://' + extId + '/popup/popup.html');
        await waitFor(
          async () => (await p2.eval(`navigator.clipboard.readText().then((t) => t === '').catch(() => false)`)),
          8000,
          '打开 popup 时清理过期剪贴板',
        );
        const pendingAfter = await p2.eval(`chrome.storage.session.get('pvClipboardPending').then((r) => !r.pvClipboardPending)`);
        assert(pendingAfter === true, '过期剪贴板内容在打开 popup 时被清空并删除待清除记录');
        p2.close();
      }

      await p.eval(`(() => { const b = [...document.querySelectorAll('#subpage .sub-header button')].find(x => x.textContent === '‹'); if (b) b.click(); })()`);
      await waitFor(async () => (await p.eval(`document.getElementById('subpage').hidden === true`)), 5000, '返回列表');

      // 删除标签：右键标签 chip → 页内确认弹层（不能调用原生 window.confirm：雨见 Electron 扩展弹窗会失焦隐藏/卡住）
      {
        await waitFor(async () => (await p.eval(`!!document.querySelector('#pw-cats button[data-cat="tag:e2e"]')`)), 5000, '标签 chip 出现');
        await p.eval(`window.__confirmCalled = false; window.confirm = () => { window.__confirmCalled = true; return false; }`);
        const rightClickTag = () =>
          p.eval(`document.querySelector('#pw-cats button[data-cat="tag:e2e"]').dispatchEvent(new MouseEvent('contextmenu', { bubbles: true, cancelable: true }))`);
        await rightClickTag();
        await waitFor(async () => (await p.eval(`!!document.querySelector('.confirm-overlay')`)), 3000, '删除标签确认弹层');
        const confirmMsg = await p.eval(`document.querySelector('.confirm-msg').textContent`);
        assert(confirmMsg.includes('删除标签「e2e」'), '右键标签弹出页内确认弹层：' + confirmMsg);
        assert((await p.eval(`window.__confirmCalled`)) === false, '删除标签不调用原生 window.confirm');
        await p.eval(`document.querySelector('.confirm-actions button.ghost').click()`);
        await waitFor(async () => (await p.eval(`!document.querySelector('.confirm-overlay')`)), 3000, '取消后弹层关闭');
        assert((await p.eval(`!!document.querySelector('#pw-cats button[data-cat="tag:e2e"]')`)) === true, '点取消不删除标签，界面仍可操作');
        await p.eval(`document.querySelector('#pw-cats button[data-cat="tag:e2e"]').click()`);
        await waitFor(async () => (await p.eval(`document.querySelector('#pw-cats button[data-cat="tag:e2e"]').className.includes('active')`)), 3000, '取消后标签筛选可点击');
        await p.eval(`document.querySelector('#pw-cats button[data-cat="all"]').click()`);
        await waitFor(async () => (await p.eval(`document.querySelector('#pw-cats button[data-cat="all"]').className.includes('active')`)), 3000, '切回全部分类');
        await rightClickTag();
        await waitFor(async () => (await p.eval(`!!document.querySelector('.confirm-overlay')`)), 3000, '确认弹层再次出现');
        await p.eval(`document.querySelector('.confirm-actions button.danger-btn').click()`);
        await waitFor(async () => (await p.eval(`!document.querySelector('#pw-cats button[data-cat="tag:e2e"]')`)), 15000, '标签从分类栏消失');
        assert((await p.eval(`window.__confirmCalled`)) === false, '确认删除标签也不调用原生 window.confirm');
        assert((await p.eval(`!!document.querySelector('.confirm-overlay')`)) === false, '删除标签后确认弹层关闭');
        const tagList = await p.eval(`new Promise((resolve) => chrome.runtime.sendMessage({ type: 'pv:list', tab: 'password', category: 'all', query: '', sort: 'title' }, resolve))`);
        const itemAfter = (tagList && tagList.items || []).find((x) => x.title === 'E2E 新站点');
        assert(
          !!itemAfter && Array.isArray(itemAfter.tags) && !itemAfter.tags.includes('e2e') && itemAfter.tags.includes('测试'),
          '删除标签后条目只移除 e2e，保留其他标签：' + JSON.stringify(itemAfter && itemAfter.tags),
        );
        const remoteTag = await dav.getKdbx();
        const decTag = await kdbx.decode(toArrayBuffer(remoteTag.bytes), PASSWORD);
        const itTag = decTag.items.find((i) => i.title === 'E2E 新站点');
        assert(!!itTag && !itTag.tags.includes('e2e') && itTag.tags.includes('测试'), 'WebDAV 上的 KDBX 已移除 e2e 标签');
      }

      // 平板检测（tablet.js 外部脚本，扩展 CSP 禁止内联脚本）：
      // 非触屏桌面（1920×1080）保持 360×580；触屏 + 屏幕短边 ≥ 600 启用 440×600
      {
        const probe = async (metrics, touch, noTouch) => {
          const pt = await openTab('about:blank');
          await pt.send('Emulation.setDeviceMetricsOverride', metrics);
          if (touch) await pt.send('Emulation.setTouchEmulationEnabled', touch);
          if (noTouch) {
            // headless Edge 默认 maxTouchPoints=10（模拟触屏）：用 CDP 注入脚本模拟非触屏桌面
            await pt.send('Page.enable');
            await pt.send('Page.addScriptToEvaluateOnNewDocument', {
              source:
                "try { Object.defineProperty(Navigator.prototype, 'maxTouchPoints', { get: function () { return 0; }, configurable: true }); } catch (e) {}" +
                "try { Object.defineProperty(navigator, 'maxTouchPoints', { value: 0, configurable: true }); } catch (e) {}",
            });
          }
          await pt.send('Page.navigate', { url: 'chrome-extension://' + extId + '/popup/popup.html' });
          await waitFor(
            async () => (await pt.eval(`location.href.includes('popup/popup.html') && document.readyState === 'complete' && !!document.getElementById('app')`)),
            10000,
            '模拟 popup 加载',
          );
          const info = JSON.parse(
            await pt.eval(
              `JSON.stringify({ mtp: navigator.maxTouchPoints, min: Math.min(screen.width, screen.height), on: document.documentElement.classList.contains('tablet'), w: getComputedStyle(document.body).width, h: getComputedStyle(document.body).height })`,
            ),
          );
          pt.close();
          return info;
        };
        const deskInfo = await probe(
          { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false, screenWidth: 1920, screenHeight: 1080 },
          null,
          true,
        );
        assert(
          deskInfo.mtp === 0 && deskInfo.on === false && deskInfo.w === '360px',
          '桌面（非触屏）popup 保持 360×580，不误触发平板布局：' + JSON.stringify(deskInfo),
        );
        const tabInfo = await probe(
          { width: 800, height: 1280, deviceScaleFactor: 1, mobile: true, screenWidth: 800, screenHeight: 1280 },
          { enabled: true, maxTouchPoints: 5 },
          false,
        );
        assert(
          tabInfo.on === true && tabInfo.w === '440px' && tabInfo.h === '600px',
          '触屏 + 屏幕短边 ≥ 600 时启用平板布局 440×600：' + JSON.stringify(tabInfo),
        );
      }

      await p.eval(`document.getElementById('btn-pwgen').click()`);
      await waitFor(async () => (await p.eval(`!!document.querySelector('#subpage .pw-box') && document.querySelector('#subpage .pw-box').textContent.length >= 12`)), 5000, '生成器显示密码');
      const pw = await p.eval(`document.querySelector('#subpage .pw-box').textContent`);
      assert(typeof pw === 'string' && pw.length >= 12, '密码生成器生成 12+ 位密码：' + pw);
      await p.eval(`(() => { const b = [...document.querySelectorAll('#subpage .sub-header button')].find(x => x.textContent === '‹'); if (b) b.click(); })()`);
      await waitFor(async () => (await p.eval(`document.getElementById('subpage').hidden === true`)), 5000, '返回列表');

      // 编辑页内生成器「使用此密码」：应回到编辑页并填入密码字段（不能把编辑页关掉）
      await p.eval(`document.getElementById('btn-pw-new').click()`);
      await waitFor(async () => (await p.eval(`!!document.getElementById('ef-password')`)), 5000, '新建条目编辑页');
      await p.eval(`document.getElementById('ef-password').closest('.edit-field').querySelector('button[title="生成密码"]').click()`);
      await waitFor(async () => (await p.eval(`!!document.querySelector('#subpage .pw-box') && document.querySelector('#subpage .pw-box').textContent.length >= 12`)), 5000, '编辑页生成器显示密码');
      const genPw = await p.eval(`document.querySelector('#subpage .pw-box').textContent`);
      await p.eval(`(() => { const b = [...document.querySelectorAll('#subpage .actions-row button')].find(x => x.textContent === '使用此密码'); if (b) b.click(); })()`);
      await waitFor(async () => (await p.eval(`!!document.getElementById('ef-password') && document.getElementById('ef-password').value === ${JSON.stringify(genPw)}`)), 5000, '使用此密码后回到编辑页并填入密码');
      assert(true, '编辑页生成器使用此密码后回到编辑页并填入密码字段');
      await p.eval(`(() => { const b = [...document.querySelectorAll('#subpage .sub-header button')].find(x => x.textContent === '‹'); if (b) b.click(); })()`);
      await waitFor(async () => (await p.eval(`document.getElementById('subpage').hidden === true`)), 5000, '返回列表');

      // 详情页 TOTP：异步生成码正常显示，复制 TOTP 复制的是 6 位动态码（不是 [object Promise]）
      const totpItemId = 'e2e00000-0000-4000-8000-000000000002';
      const saveTotpRes = await p.eval(`new Promise((resolve) => {
        chrome.runtime.sendMessage({
          type: 'pv:item-save',
          isNew: true,
          item: {
            id: ${JSON.stringify(totpItemId)},
            type: 'password',
            title: 'E2E TOTP 条目',
            favorite: false,
            tags: [],
            fields: { username: 'totpuser', password: 'totppass#1', totpSecret: 'JBSWY3DPEHPK3PXP' },
            entries: []
          }
        }, resolve);
      })`);
      assert(!!(saveTotpRes && saveTotpRes.ok), '新建带 TOTP 的条目成功：' + JSON.stringify(saveTotpRes && saveTotpRes.error));
      await p.eval(`document.querySelector('#bottom-nav [data-tab="note"]').click()`);
      await waitFor(async () => (await p.eval(`document.getElementById('tab-note').hidden === false`)), 5000, '切到笔记 tab');
      await p.eval(`document.querySelector('#bottom-nav [data-tab="password"]').click()`);
      await waitFor(async () => (await p.eval(`document.getElementById('list').textContent.includes('E2E TOTP 条目')`)), 8000, 'TOTP 条目出现在列表');
      await p.eval(`(() => { for (const b of document.querySelectorAll('#list .item-head')) { if (b.textContent.includes('E2E TOTP 条目')) { b.click(); break; } } })()`);
      await waitFor(
        async () => (await p.eval(`!!document.querySelector('#subpage .totp-code') && /^[0-9]{3} [0-9]{3}$/.test(document.querySelector('#subpage .totp-code').textContent.trim())`)),
        8000,
        '详情页 TOTP 码显示',
      );
      const totpText = await p.eval(`document.querySelector('#subpage .totp-code').textContent.trim()`);
      assert(/^[0-9]{3} [0-9]{3}$/.test(totpText), '详情页 TOTP 码为 6 位数字：' + totpText);
      // headless 下 popup tab 可能未聚焦，clipboard.writeText 会抛 Document is not focused；这里捕获写入值来断言复制内容
      await p.eval(`(() => { window.__clipWrites = []; navigator.clipboard.writeText = (t) => { window.__clipWrites.push(String(t)); return Promise.resolve(); }; })()`);
      await p.eval(`chrome.storage.session.remove('pvClipboardPending')`);
      await p.eval(`(() => { const row = document.querySelector('#subpage .totp-row'); const btn = [...row.querySelectorAll('button')].find((b) => b.textContent === '复制'); btn.click(); })()`);
      await waitFor(
        async () => (await p.eval(`chrome.storage.session.get('pvClipboardPending').then((r) => !!(r.pvClipboardPending && /^[0-9]{6}$/.test(r.pvClipboardPending.text)))`)),
        5000,
        '复制 TOTP 写入 6 位码到剪贴板',
      );
      const clipTotp = await p.eval(`chrome.storage.session.get('pvClipboardPending').then((r) => r.pvClipboardPending.text)`);
      assert(/^[0-9]{6}$/.test(clipTotp), '复制 TOTP 复制的是 6 位动态码：' + clipTotp);
      await p.eval(`chrome.storage.session.remove('pvClipboardPending')`);
      await p.eval(`(() => { const btn = [...document.querySelectorAll('#subpage .actions-row button')].find((b) => b.textContent === '复制 TOTP'); if (btn) btn.click(); })()`);
      await waitFor(
        async () => (await p.eval(`chrome.storage.session.get('pvClipboardPending').then((r) => !!(r.pvClipboardPending && /^[0-9]{6}$/.test(r.pvClipboardPending.text)))`)),
        5000,
        '复制 TOTP 按钮写入 6 位码到剪贴板',
      );
      const clipTotp2 = await p.eval(`chrome.storage.session.get('pvClipboardPending').then((r) => r.pvClipboardPending.text)`);
      assert(/^[0-9]{6}$/.test(clipTotp2), '底部「复制 TOTP」复制的是 6 位动态码：' + clipTotp2);
      const clipWrites = await p.eval(`window.__clipWrites.slice()`);
      assert(
        clipWrites.length === 2 && clipWrites.every((t) => /^[0-9]{6}$/.test(t)),
        '两次复制 TOTP 写入剪贴板的都是 6 位动态码（不是 [object Promise]）：' + JSON.stringify(clipWrites),
      );
      await p.eval(`(() => { delete navigator.clipboard.writeText; })()`);
      await p.eval(`(() => { const b = [...document.querySelectorAll('#subpage .sub-header button')].find(x => x.textContent === '‹'); if (b) b.click(); })()`);
      await waitFor(async () => (await p.eval(`document.getElementById('subpage').hidden === true`)), 5000, '返回列表');

      await p.eval(`document.getElementById('btn-audit').click()`);
      await waitFor(async () => (await p.eval(`document.getElementById('subpage').textContent.includes('密码条目')`)), 8000, '体检报告显示');
      assert(true, '安全体检显示报告');
      await p.eval(`(() => { const b = [...document.querySelectorAll('#subpage .sub-header button')].find(x => x.textContent === '‹'); if (b) b.click(); })()`);
      await waitFor(async () => (await p.eval(`document.getElementById('subpage').hidden === true`)), 5000, '返回列表');

      await p.eval(`document.querySelector('#bottom-nav [data-tab="note"]').click()`);
      await waitFor(async () => (await p.eval(`document.getElementById('tab-note').hidden === false`)), 5000, '切到笔记 tab');
      const noteCats = await p.eval(`document.getElementById('note-cats').textContent`);
      assert(
        noteCats.includes('全部') && noteCats.includes('面板') && noteCats.includes('VPS') && noteCats.includes('域名') && noteCats.includes('证书') && noteCats.includes('笔记') && noteCats.includes('自定义'),
        '笔记页分类：全部/面板/VPS/域名/证书/笔记/自定义',
      );
      await p.eval(`document.getElementById('btn-note-new').click()`);
      await waitFor(async () => (await p.eval(`!!document.getElementById('edit-content')`)), 5000, '新建笔记编辑页');
      await p.eval(`(() => {
        document.getElementById('edit-title').value = 'E2E 笔记';
        document.getElementById('edit-content').value = '# 标题\\n\\n**加粗** 与 [链接](https://example.com)';
        document.getElementById('btn-edit-save').click();
      })()`);
      await waitFor(async () => (await p.eval(`document.getElementById('note-list').textContent.includes('E2E 笔记')`)), 8000, '笔记出现在列表');
      assert(true, '新建笔记后笔记列表出现 E2E 笔记');
      await p.eval(`(() => { for (const c of document.querySelectorAll('#note-list .note-card')) { if (c.textContent.includes('E2E 笔记')) { c.click(); break; } } })()`);
      await waitFor(async () => (await p.eval(`!!document.querySelector('#subpage .md-body') && document.querySelector('#subpage .md-body').innerHTML.includes('strong')`)), 8000, '笔记详情 Markdown 渲染');
      const mdHtml = await p.eval(`document.querySelector('#subpage .md-body').innerHTML`);
      assert(mdHtml.includes('<strong>加粗</strong>') && mdHtml.includes('href="https://example.com"'), '笔记详情渲染 Markdown 粗体与链接');
      await p.eval(`(() => { const b = [...document.querySelectorAll('#subpage .sub-header button')].find(x => x.textContent === '‹'); if (b) b.click(); })()`);
      await waitFor(async () => (await p.eval(`document.getElementById('subpage').hidden === true`)), 5000, '返回列表');

      // 带图片的笔记：正文 monica-image:// 引用，图片从 KDBX 二进制加载为 data URL
      const pngB64 = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==';
      const noteImgId = 'e2e00000-0000-4000-8000-000000000001';
      const saveImgRes = await p.eval(`new Promise((resolve) => {
        chrome.runtime.sendMessage({
          type: 'pv:item-save',
          isNew: true,
          item: {
            id: ${JSON.stringify(noteImgId)},
            type: 'note',
            title: 'E2E 图片笔记',
            favorite: false,
            tags: [],
            fields: { content: '# 图片\\n\\n![](monica-image://e2eimg1)\\n\\n![](monica-image://dot.img2)' },
            entries: []
          },
          binaries: { add: [{ name: 'img-e2eimg1', data: ${JSON.stringify(pngB64)} }, { name: 'img-dot.img2', data: ${JSON.stringify(pngB64)} }] }
        }, resolve);
      })`);
      assert(!!(saveImgRes && saveImgRes.ok), '新建带图片的笔记成功：' + JSON.stringify(saveImgRes && saveImgRes.error));
      await p.eval(`document.querySelector('#bottom-nav [data-tab="password"]').click()`);
      await waitFor(async () => (await p.eval(`document.getElementById('tab-password').hidden === false`)), 5000, '切回密码 tab');
      await p.eval(`document.querySelector('#bottom-nav [data-tab="note"]').click()`);
      await waitFor(async () => (await p.eval(`document.getElementById('note-list').textContent.includes('E2E 图片笔记')`)), 8000, '图片笔记出现在列表');
      await p.eval(`(() => { for (const c of document.querySelectorAll('#note-list .note-card')) { if (c.textContent.includes('E2E 图片笔记')) { c.click(); break; } } })()`);
      await waitFor(
        async () => (await p.eval(`(() => { const img = document.querySelector('#subpage .md-body img.md-img'); return !!img && img.src.startsWith('data:image/png') && img.complete && img.naturalWidth > 0; })()`)),
        8000,
        '笔记图片加载',
      );
      const imgInfo = await p.eval(`(() => { const img = document.querySelector('#subpage .md-body img.md-img'); return { src: img ? img.src.slice(0, 30) : '', w: img ? img.naturalWidth : 0, miss: document.querySelector('#subpage').textContent.includes('未找到二进制') }; })()`);
      assert(imgInfo.src.startsWith('data:image/png') && imgInfo.w > 0 && !imgInfo.miss, '笔记详情显示 KDBX 里的图片：' + JSON.stringify(imgInfo));
      await waitFor(
        async () => (await p.eval(`(() => { const imgs = [...document.querySelectorAll('#subpage .md-body img.md-img')]; return imgs.length === 2 && imgs.every((i) => i.src.startsWith('data:image/png') && i.complete && i.naturalWidth > 0); })()`)),
        8000,
        '笔记两张图片加载（含点号 id dot.img2）',
      );
      const imgInfo2 = await p.eval(`(() => { const imgs = [...document.querySelectorAll('#subpage .md-body img.md-img')]; return { n: imgs.length, allLoaded: imgs.length === 2 && imgs.every((i) => i.src.startsWith('data:image/png') && i.complete && i.naturalWidth > 0), miss: document.querySelector('#subpage').textContent.includes('未找到二进制') }; })()`);
      assert(imgInfo2.n === 2 && imgInfo2.allLoaded && !imgInfo2.miss, '带点号图片 id（dot.img2）也加载 KDBX 二进制：' + JSON.stringify(imgInfo2));
      // 锁定再解锁：清理内存里的笔记二进制缓存后重新打开带图笔记，图片仍从 KDBX 正常加载
      await p.eval(`document.getElementById('btn-lock').click()`);
      await waitFor(async () => (await p.eval(`document.getElementById('view-locked').hidden === false`)), 8000, '锁定后回到解锁视图');
      await p.eval(`(() => {
        document.getElementById('password').value = ${JSON.stringify(PASSWORD)};
        document.getElementById('unlock-form').requestSubmit();
      })()`);
      await waitFor(
        async () => (await p.eval(`document.getElementById('view-unlocked').hidden === false && document.getElementById('subpage').hidden === true`)),
        10000,
        '重新解锁成功',
      );
      await waitFor(async () => (await p.eval(`document.getElementById('note-list').textContent.includes('E2E 图片笔记')`)), 8000, '解锁后图片笔记出现在列表');
      await p.eval(`(() => { for (const c of document.querySelectorAll('#note-list .note-card')) { if (c.textContent.includes('E2E 图片笔记')) { c.click(); break; } } })()`);
      await waitFor(
        async () => (await p.eval(`(() => { const img = document.querySelector('#subpage .md-body img.md-img'); return !!img && img.src.startsWith('data:image/png') && img.complete && img.naturalWidth > 0; })()`)),
        8000,
        '锁定解锁后笔记图片仍加载',
      );
      assert(true, '锁定 → 解锁后重新打开带图笔记，图片仍正常加载');
      await p.eval(`(() => { const b = [...document.querySelectorAll('#subpage .sub-header button')].find(x => x.textContent === '‹'); if (b) b.click(); })()`);
      await waitFor(async () => (await p.eval(`document.getElementById('subpage').hidden === true`)), 5000, '返回列表');

      // 顶部「设置」按钮也在悬浮窗内切到设置 tab，不再打开 options 页面
      await p.eval(`document.getElementById('btn-options').click()`);
      await waitFor(
        async () => (await p.eval(`document.getElementById('tab-settings').hidden === false && document.getElementById('page-title').textContent === '设置'`)),
        5000,
        '顶部设置按钮切到设置 tab',
      );
      assert(true, '顶部「设置」按钮在悬浮窗内切到设置 tab（不打开新页面）');
      await p.eval(`document.querySelector('#bottom-nav [data-tab="settings"]').click()`);
      await waitFor(async () => (await p.eval(`document.getElementById('tab-settings').hidden === false`)), 5000, '切到设置 tab');
      await waitFor(async () => (await p.eval(`document.getElementById('set-version-sub').textContent.includes('v' + ${JSON.stringify(EXT_VERSION)})`)), 5000, '设置页显示版本');
      const verSub = await p.eval(`document.getElementById('set-version-sub').textContent`);
      assert(verSub.includes('v' + EXT_VERSION), '设置页显示版本：' + verSub);
      await p.eval(`document.querySelector('#tab-settings .set-row[data-sub="appearance"]').click()`);
      await waitFor(async () => (await p.eval(`!!document.getElementById('toggle-online-icons')`)), 5000, '外观与主题子页显示');
      const favOff = await p.eval(`document.getElementById('toggle-online-icons').checked`);
      assert(favOff === false, '在线网站图标默认关闭');
      await p.eval(`document.getElementById('toggle-online-icons').click()`);
      await waitFor(async () => (await p.eval(`document.getElementById('msg').textContent.includes('已开启在线网站图标')`)), 5000, '开启在线网站图标');
      const favPref = await p.eval(`chrome.storage.local.get('pvPrefs').then((r) => !!(r.pvPrefs && r.pvPrefs.onlineIcons))`);
      assert(favPref === true, '在线网站图标偏好已保存（开）');
      await p.eval(`document.getElementById('toggle-online-icons').click()`);
      await waitFor(async () => (await p.eval(`document.getElementById('msg').textContent.includes('已关闭在线网站图标')`)), 5000, '关闭在线网站图标');
      const favPref2 = await p.eval(`chrome.storage.local.get('pvPrefs').then((r) => !!(r.pvPrefs && r.pvPrefs.onlineIcons))`);
      assert(favPref2 === false, '在线网站图标偏好已保存（关）');
      await p.eval(`(() => { const b = [...document.querySelectorAll('#subpage .sub-header button')].find(x => x.textContent === '‹'); if (b) b.click(); })()`);
      await waitFor(async () => (await p.eval(`document.getElementById('subpage').hidden === true`)), 5000, '返回设置');
      await p.eval(`document.querySelector('#tab-settings .set-row[data-sub="about"]').click()`);
      await waitFor(async () => (await p.eval(`document.getElementById('subpage').textContent.includes('PassVault 浏览器扩展')`)), 5000, '关于页显示');
      assert(true, '关于与更新子页显示');
      p.close();
    }

    console.log('[7b] 主题一致性：用户强制深/浅色时 options 页与网页浮层跟随（对齐 Android 全局 ThemeMode）');
    {
      const setThemePref = async (pref) => {
        const r = await options.eval(
          `new Promise((resolve) => chrome.runtime.sendMessage({ type: 'pv:prefs-save', prefs: { theme: ${JSON.stringify(pref)} } }, resolve))`,
        );
        await sleep(500);
        return r;
      };
      const optState = async () =>
        options.eval(
          `JSON.stringify({ bg: getComputedStyle(document.body).backgroundColor, theme: document.documentElement.dataset.theme || '' })`,
        );
      const panelStyle = async (tab) => {
        const root = await pierceDoc(tab);
        const panel = findNode(root, (n) => hasClass(n, 'pv-panel'));
        if (!panel) return '';
        const resolved = await tab.send('DOM.resolveNode', { nodeId: panel.nodeId });
        const st = await tab.send('Runtime.callFunctionOn', {
          objectId: resolved.object.objectId,
          functionDeclaration:
            'function() { const s = getComputedStyle(this); return JSON.stringify({ bg: s.backgroundColor, color: s.color }); }',
          returnByValue: true,
        });
        return st.result.value;
      };
      const clickSel = async (tab, sel) => {
        const r = JSON.parse(
          await tab.eval(
            `(() => { const e = document.querySelector('${sel}'); const r = e.getBoundingClientRect(); return JSON.stringify({ x: r.left + r.width / 2, y: r.top + r.height / 2 }); })()`,
          ),
        );
        await tab.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: r.x, y: r.y, button: 'left', clickCount: 1 });
        await tab.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: r.x, y: r.y, button: 'left', clickCount: 1 });
      };

      // options 页也跟随系统媒体查询（headless 默认浅色，显式指定避免依赖环境）
      await options.send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'light' }] });
      // 系统浅色 + 用户强制深色
      const r1 = await setThemePref('dark');
      assert(!!(r1 && r1.ok), '设置主题偏好为深色');
      const optDark = await optState();
      assert(
        optDark === JSON.stringify({ bg: 'rgb(18, 18, 18)', theme: 'dark' }),
        'options 页跟随用户强制深色（系统浅色）：' + optDark,
      );
      const tpage = await openTab('http://127.0.0.1:' + SITE_PORT + '/');
      await tpage.send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'light' }] });
      await sleep(900);
      await clickSel(tpage, '#password');
      await sleep(1200);
      const panelDark = await panelStyle(tpage);
      assert(
        panelDark === JSON.stringify({ bg: 'rgb(30, 30, 30)', color: 'rgb(242, 242, 242)' }),
        '网页浮层跟随用户强制深色（系统浅色）：' + panelDark,
      );

      // 系统深色 + 用户强制浅色
      await options.send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'dark' }] });
      const r2 = await setThemePref('light');
      assert(!!(r2 && r2.ok), '设置主题偏好为浅色');
      const optLight = await optState();
      assert(
        optLight === JSON.stringify({ bg: 'rgb(247, 247, 247)', theme: 'light' }),
        'options 页跟随用户强制浅色（系统深色）：' + optLight,
      );
      await tpage.send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'dark' }] });
      await sleep(500);
      const panelLight = await panelStyle(tpage);
      assert(
        panelLight === JSON.stringify({ bg: 'rgb(255, 255, 255)', color: 'rgb(26, 26, 26)' }),
        '网页浮层跟随用户强制浅色（系统深色）：' + panelLight,
      );

      // 跟随系统：系统深色 → 深色，系统浅色 → 浅色
      const r3 = await setThemePref('system');
      assert(!!(r3 && r3.ok), '设置主题偏好为跟随系统');
      const optSysDark = await optState();
      assert(optSysDark === JSON.stringify({ bg: 'rgb(18, 18, 18)', theme: '' }), 'options 页跟随系统深色：' + optSysDark);
      await sleep(300);
      const panelSysDark = await panelStyle(tpage);
      assert(
        panelSysDark === JSON.stringify({ bg: 'rgb(30, 30, 30)', color: 'rgb(242, 242, 242)' }),
        '网页浮层跟随系统深色：' + panelSysDark,
      );
      await tpage.send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'light' }] });
      await sleep(500);
      const panelSysLight = await panelStyle(tpage);
      assert(
        panelSysLight === JSON.stringify({ bg: 'rgb(255, 255, 255)', color: 'rgb(26, 26, 26)' }),
        '网页浮层跟随系统浅色：' + panelSysLight,
      );
      await options.send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'light' }] });
      await sleep(300);
      const optSysLight = await optState();
      assert(optSysLight === JSON.stringify({ bg: 'rgb(247, 247, 247)', theme: '' }), 'options 页跟随系统浅色：' + optSysLight);
      tpage.close();
    }

    options.close();
    popup.close();
    page.close();
  } finally {
    try {
      execFileSync('taskkill', ['/PID', String(edge.pid), '/T', '/F'], { stdio: 'ignore' });
    } catch (_) {}
    if (edge2) {
      try {
        execFileSync('taskkill', ['/PID', String(edge2.pid), '/T', '/F'], { stdio: 'ignore' });
      } catch (_) {}
    }
    try {
      davSrv.kill();
    } catch (_) {}
    try {
      site.close();
    } catch (_) {}
  }

  console.log(`\n${failed === 0 ? '✓' : '❌'} browser-e2e: ${passed} 通过, ${failed} 失败`);
  process.exit(failed === 0 ? 0 : 1);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
