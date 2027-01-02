/**
 * service worker 端到端测试（Node 环境）：
 * - mock chrome.storage / chrome.runtime / chrome.offscreen
 * - 用 esbuild 把 offscreen.js 与 service-worker.js 打成 ESM bundle 后加载（与扩展构建同一份源码）
 * - 对仓库自带的 tools/dav_mock_server.py 实测解锁、匹配、保存登录、同步、本地导入
 * 用法: node test/service-worker.mjs
 */
import { JSDOM } from 'jsdom';
import { createRequire } from 'node:module';
import { spawn } from 'node:child_process';
import { mkdirSync, readFileSync, rmSync } from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
import * as esbuild from 'esbuild';

const require = createRequire(import.meta.url);
const dom = new JSDOM('');
globalThis.DOMParser = dom.window.DOMParser;
globalThis.XMLSerializer = dom.window.XMLSerializer;
globalThis.kdbxweb = require('kdbxweb');

const totp = require('../src/lib/totp.js');
globalThis.PV = { totp };
const kdbx = require('../src/lib/kdbx.js');
const pvlt = require('../src/lib/pvlt.js');
const { WebDavClient } = require('../src/lib/webdav.js');

const PASSWORD = 'test-master-password-2026';
const VERSION = JSON.parse(readFileSync('src/manifest.json', 'utf8')).version;
const PORT = 18323;
const REPO = path.resolve('..', 'PassVault-v1.14.2');
const SERVER = path.join(REPO, 'tools', 'dav_mock_server.py');
const ROOT = path.resolve('test/tmp/sw-davroot');
const TMP = path.resolve('test/tmp');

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

// ---------- chrome mock ----------

const store = { local: new Map(), session: new Map() };
let quotaFail = false;
function makeArea(map) {
  return {
    async get(keys) {
      if (keys == null) return Object.fromEntries(map);
      if (typeof keys === 'string') return map.has(keys) ? { [keys]: map.get(keys) } : {};
      if (Array.isArray(keys)) {
        const out = {};
        for (const k of keys) if (map.has(k)) out[k] = map.get(k);
        return out;
      }
      const out = {};
      for (const [k, def] of Object.entries(keys)) out[k] = map.has(k) ? map.get(k) : def;
      return out;
    },
    async set(obj) {
      if (map === store.local && quotaFail && Object.prototype.hasOwnProperty.call(obj, 'pvCache')) {
        throw new Error('QUOTA_BYTES quota exceeded');
      }
      for (const [k, v] of Object.entries(obj)) map.set(k, v);
    },
    async remove(keys) {
      for (const k of Array.isArray(keys) ? keys : [keys]) map.delete(k);
    },
    async clear() {
      map.clear();
    },
  };
}

const listeners = [];
const alarmListeners = [];
const alarmsCreated = [];
globalThis.chrome = {
  storage: { local: makeArea(store.local), session: makeArea(store.session) },
  alarms: {
    create(name, info) {
      alarmsCreated.push({ name, info });
    },
    get(name, cb) {
      const found = alarmsCreated.find((a) => a.name === name) || null;
      if (typeof cb === 'function') cb(found);
    },
    clear(name) {
      for (let i = alarmsCreated.length - 1; i >= 0; i--) if (alarmsCreated[i].name === name) alarmsCreated.splice(i, 1);
    },
    onAlarm: { addListener(fn) { alarmListeners.push(fn); } },
  },
  runtime: {
    lastError: undefined,
    getManifest: () => ({ version: VERSION }),
    onMessage: { addListener(fn) { listeners.push(fn); } },
    sendMessage(msg, cb) {
      const p = new Promise((resolve) => {
        let settled = false;
        const done = (res) => {
          if (!settled) {
            settled = true;
            resolve(res);
          }
        };
        for (const fn of listeners) {
          const ret = fn(msg, {}, done);
          if (ret === true) return;
        }
        done(undefined);
      });
      if (typeof cb === 'function') {
        p.then(cb);
        return;
      }
      return p;
    },
    getContexts: async () => [{ contextType: 'OFFSCREEN_DOCUMENT' }],
  },
  offscreen: { createDocument: async () => {} },
};

// GitHub API mock：service worker 顶部会自动检查更新（maybeAutoCheckUpdate），导入 bundle 前就位
const realFetch = globalThis.fetch.bind(globalThis);
let ghMode = 'same'; // same | newer | fail
let ghFetchCount = 0;
let davDelayMs = 0; // 模拟慢 WebDAV：并发测试里让同步请求悬在半空
let davFailMode = 'none'; // none | 503 | network | put503：模拟远端 5xx / 断网 / 上传失败
const PNG_BYTES = new Uint8Array([137, 80, 78, 71, 13, 10, 26, 10, 1, 2, 3, 4, 5, 6]);
let iconFetchCount = 0;
let iconMode = 'ok'; // ok | fail
globalThis.fetch = async (url, init) => {
  const u = String(url);
  if (
    u.startsWith('https://icons.bitwarden.net/') ||
    u.startsWith('https://www.google.com/s2/favicons') ||
    u.startsWith('https://icons.duckduckgo.com/')
  ) {
    iconFetchCount++;
    if (iconMode === 'fail') return new Response('not found', { status: 404 });
    return new Response(PNG_BYTES, { status: 200, headers: { 'Content-Type': 'image/png' } });
  }
  if (u.startsWith('https://api.github.com/')) {
    ghFetchCount++;
    if (ghMode === 'fail') throw new Error('github unreachable');
    const version = ghMode === 'newer' ? '1.0.0' : VERSION;
    const body = [
      {
        tag_name: 'v' + (ghMode === 'newer' ? '9.9.9' : '0.0.1'),
        html_url: 'https://github.com/ciyy9484-ship-it/PassVault/releases/tag/test',
        draft: false,
        assets: [
          { name: 'PassVault-vtest.apk', browser_download_url: 'https://example.com/PassVault.apk' },
          {
            name: 'PassVault-BrowserExt-v' + version + '.zip',
            browser_download_url: 'https://example.com/PassVault-BrowserExt-v' + version + '.zip',
          },
        ],
      },
    ];
    return new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } });
  }
  if (u.startsWith('http://127.0.0.1:' + PORT)) {
    if (davFailMode === '503') return new Response('Service Unavailable', { status: 503 });
    if (davFailMode === 'network') throw new TypeError('Failed to fetch');
    if (davFailMode === 'put503' && init && String(init.method || 'GET').toUpperCase() === 'PUT') {
      return new Response('Service Unavailable', { status: 503 });
    }
  }
  if (davDelayMs > 0 && (u.startsWith('http://127.0.0.1:') || u.startsWith('http://localhost:'))) {
    await new Promise((r) => setTimeout(r, davDelayMs));
  }
  return realFetch(url, init);
};

function sendToSw(msg) {
  return new Promise((resolve) => {
    let settled = false;
    const done = (res) => {
      if (!settled) {
        settled = true;
        resolve(res);
      }
    };
    for (const fn of listeners) {
      const ret = fn(msg, {}, done);
      if (ret === true) return;
    }
    done(undefined);
  });
}

// ---------- mock WebDAV ----------

function startServer(port) {
  const child = spawn('python', ['-I', SERVER, String(port), ROOT], {
    env: { ...process.env },
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('mock 服务器启动超时')), 8000);
    child.stdout.on('data', (d) => {
      if (String(d).includes('DAV mock on')) {
        clearTimeout(timer);
        resolve(child);
      }
    });
    child.stderr.on('data', () => {});
    child.on('exit', (code) => {
      clearTimeout(timer);
      reject(new Error('mock 服务器退出: ' + code));
    });
  });
}

async function waitReachable(port) {
  for (let i = 0; i < 50; i++) {
    try {
      await fetch('http://127.0.0.1:' + port + '/');
      return;
    } catch (_) {
      await new Promise((r) => setTimeout(r, 100));
    }
  }
  throw new Error('端口 ' + port + ' 不可达');
}

function toArrayBuffer(bytes) {
  const b = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  return b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength);
}

async function main() {
  rmSync(ROOT, { recursive: true, force: true });
  mkdirSync(ROOT, { recursive: true });
  mkdirSync(TMP, { recursive: true });

  // 打包 offscreen 与 service worker（与扩展构建同一份源码）
  await esbuild.build({
    entryPoints: ['src/background/offscreen.js'],
    bundle: true,
    format: 'esm',
    platform: 'browser',
    target: ['chrome116'],
    outfile: path.join(TMP, 'offscreen.bundle.mjs'),
    logLevel: 'silent',
  });
  await esbuild.build({
    entryPoints: ['src/background/service-worker.js'],
    bundle: true,
    format: 'esm',
    platform: 'browser',
    target: ['chrome116'],
    outfile: path.join(TMP, 'sw.bundle.mjs'),
    logLevel: 'silent',
  });

  await import(pathToFileURL(path.join(TMP, 'offscreen.bundle.mjs')).href);
  await import(pathToFileURL(path.join(TMP, 'sw.bundle.mjs')).href);

  const srv = await startServer(PORT);
  await waitReachable(PORT);

  try {
    // 准备远端初始 KDBX
    const vault0 = {
      app: 'passvault',
      format: 1,
      rev: 1,
      updatedAt: Date.now(),
      items: [
        {
          id: '11111111-2222-4333-8444-555555555555',
          type: 'password',
          title: 'GitHub',
          favorite: true,
          tags: ['dev'],
          deleted: false,
          createdAt: 1,
          updatedAt: 2,
          fields: {
            username: 'alice@example.com',
            password: 'old-pass',
            url: 'https://github.com',
            totpSecret: 'JBSWY3DPEHPK3PXP',
          },
          entries: [],
        },
        {
          id: '22222222-3333-4444-8555-666666666666',
          type: 'password',
          title: 'GitLab',
          favorite: false,
          tags: [],
          deleted: false,
          createdAt: 1,
          updatedAt: 2,
          fields: { username: 'bob', password: 'gl-pass', url: 'https://gitlab.com' },
          entries: [],
        },
      ],
    };
    const kdbxBytes = new Uint8Array(await kdbx.encode(vault0, PASSWORD));
    const dav = new WebDavClient({ url: 'http://127.0.0.1:' + PORT, user: '', pass: '', dir: 'passvault' });
    await dav.putKdbx(kdbxBytes, { createOnly: true });

    console.log('[1] 配置与解锁');
    const status0 = await sendToSw({ type: 'pv:status' });
    assert(status0.ok && status0.locked === true && status0.configured === false, '初始状态：锁定且未配置');

    const saved = await sendToSw({
      type: 'pv:config-save',
      config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: '', davDir: 'passvault' },
    });
    assert(saved.ok && saved.configured === true, '保存 WebDAV 配置');

    const tested = await sendToSw({
      type: 'pv:config-test',
      config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: '', davDir: 'passvault' },
    });
    assert(tested.ok === true, '测试连接成功');

    const bad = await sendToSw({ type: 'pv:unlock', password: 'wrong-password' });
    assert(bad.ok === false, '错误密码解锁失败');

    const unlocked = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
    assert(unlocked.ok === true && unlocked.source === 'remote' && unlocked.count === 2, '正确密码从 WebDAV 解锁，2 条');

    console.log('[2] 匹配 / 凭据 / TOTP / 搜索');
    const matches = await sendToSw({ type: 'pv:get-matches', domain: 'github.com' });
    assert(matches.ok && matches.matches.length === 1 && matches.matches[0].title === 'GitHub', '匹配 github.com → GitHub');

    const cred = await sendToSw({ type: 'pv:get-credential', id: '11111111-2222-4333-8444-555555555555' });
    assert(
      cred.ok && cred.credential.username === 'alice@example.com' && cred.credential.password === 'old-pass',
      '读取凭据',
    );

    const totpRes = await sendToSw({ type: 'pv:totp', id: '11111111-2222-4333-8444-555555555555' });
    assert(totpRes.ok && /^\d{6}$/.test(totpRes.code), 'TOTP 6 位码');

    const search = await sendToSw({ type: 'pv:search', query: 'git' });
    assert(search.ok && search.items.length === 2, '搜索 git 返回 2 条');

    // 空白 TOTP 密钥口径（BOM-only）：搜索 hasTotp 按 JS trim 判 false、getTotp 报「没有 TOTP 密钥」（对齐 Android JsText.isBlank）
    const blankTotpId = 'e2e00000-0000-4000-8000-0000000000b1';
    const saveBlankTotp = await sendToSw({
      type: 'pv:item-save',
      isNew: true,
      item: {
        id: blankTotpId,
        type: 'password',
        title: 'BlankTotp',
        favorite: false,
        tags: [],
        fields: { username: 'blank', password: 'pw', totpSecret: '\uFEFF' },
        entries: [],
      },
    });
    assert(saveBlankTotp.ok && saveBlankTotp.created, '保存 BOM-only TOTP 密钥条目');
    const blankSearch = await sendToSw({ type: 'pv:search', query: 'BlankTotp' });
    assert(
      blankSearch.ok && blankSearch.items.length === 1 && blankSearch.items[0].hasTotp === false,
      '搜索 hasTotp 对 BOM-only 密钥判 false：' + JSON.stringify(blankSearch.items),
    );
    const blankTotp = await sendToSw({ type: 'pv:totp', id: blankTotpId });
    assert(
      blankTotp.ok === false && blankTotp.error === '该条目没有 TOTP 密钥',
      'BOM-only 密钥 getTotp 报「没有 TOTP 密钥」：' + JSON.stringify(blankTotp),
    );
    await sendToSw({ type: 'pv:item-delete', id: blankTotpId });
    await sendToSw({ type: 'pv:item-purge', id: blankTotpId });

    console.log('[3] 保存登录（精确 origin）');
    const checkNew = await sendToSw({
      type: 'pv:check-login',
      payload: { origin: 'https://example.com', username: 'carol', password: 'new-pass' },
    });
    assert(checkNew.action === 'create', '新站点 check-login → create');

    const saveNew = await sendToSw({
      type: 'pv:save-login',
      payload: { origin: 'https://example.com', username: 'carol', password: 'new-pass', browser: 'Chrome' },
    });
    assert(saveNew.ok && saveNew.changed && saveNew.created, '新站点保存成功');

    const checkSame = await sendToSw({
      type: 'pv:check-login',
      payload: { origin: 'https://example.com', username: 'carol', password: 'new-pass' },
    });
    assert(checkSame.action === 'unchanged', '同密码 check-login → unchanged');

    const checkUpd = await sendToSw({
      type: 'pv:check-login',
      payload: { origin: 'https://github.com', username: 'alice@example.com', password: 'newer-pass' },
    });
    assert(checkUpd.action === 'update', '已有站点新密码 → update');

    const saveUpd = await sendToSw({
      type: 'pv:save-login',
      payload: { origin: 'https://github.com', username: 'alice@example.com', password: 'newer-pass' },
    });
    assert(saveUpd.ok && saveUpd.changed && !saveUpd.created, '更新已有条目成功');

    const checkSub = await sendToSw({
      type: 'pv:check-login',
      payload: { origin: 'https://www.github.com', username: 'alice@example.com', password: 'x' },
    });
    assert(checkSub.action === 'create', '子域精确 origin → create（不更新主域条目）');

    const checkOtherUser = await sendToSw({
      type: 'pv:check-login',
      payload: { origin: 'https://github.com', username: 'bob', password: 'x' },
    });
    assert(checkOtherUser.action === 'create', '同站不同账号 → create（不覆盖他人密码）');

    console.log('[3b] 旧密码为空的条目首次设置密码不记 history（对齐 Android BrowserLoginHistoryTest）');
    {
      const noPwId = '33333333-4444-4555-8666-777777777777';
      const saveNoPw = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: {
          id: noPwId,
          type: 'password',
          title: 'NoPwSite',
          favorite: false,
          tags: [],
          fields: { username: 'nopw', url: 'https://nopw.example.com' },
          entries: [],
        },
      });
      assert(saveNoPw.ok && saveNoPw.created, '创建无密码条目');
      const setFirstPw = await sendToSw({
        type: 'pv:save-login',
        payload: { origin: 'https://nopw.example.com', username: 'nopw', password: 'first-pass' },
      });
      assert(setFirstPw.ok && setFirstPw.changed && !setFirstPw.created, '无密码条目首次设置密码走 update');
      const noPwDetail = await sendToSw({ type: 'pv:item-get', id: noPwId });
      assert(noPwDetail.ok && noPwDetail.item.fields.password === 'first-pass', '首次设置密码已写入');
      assert(
        noPwDetail.ok && !noPwDetail.item.fields.history && noPwDetail.item.history.length === 0,
        '旧密码为空不记 history：' + JSON.stringify(noPwDetail.item.fields.history),
      );
      await sendToSw({ type: 'pv:item-delete', id: noPwId });
      await sendToSw({ type: 'pv:item-purge', id: noPwId });
    }

    console.log('[4] 同步与远端校验');
    const sync = await sendToSw({ type: 'pv:sync' });
    assert(sync.ok === true, '同步成功');

    const remote = await dav.getKdbx();
    const decoded = await kdbx.decode(toArrayBuffer(remote.bytes), PASSWORD);
    const exampleItem = decoded.items.find((i) => i.title === 'example.com');
    assert(!!exampleItem && exampleItem.fields.username === 'carol', '远端 KDBX 包含新保存的条目');
    const gh = decoded.items.find((i) => i.title === 'GitHub');
    assert(gh.fields.password === 'newer-pass', '远端 KDBX 中 GitHub 密码已更新');
    const history = JSON.parse(gh.fields.history || '[]');
    assert(history.some((h) => h.a === '修改密码' && h.old === 'old-pass'), '密码修改历史记录旧密码');

    console.log('[4b] 三方合并：拉取远端修改（模拟 Android 端编辑）');
    {
      const cur = await dav.getKdbx();
      const rv = await kdbx.decode(toArrayBuffer(cur.bytes), PASSWORD);
      const gl = rv.items.find((i) => i.title === 'GitLab');
      gl.fields.password = 'gl-pass-android';
      gl.updatedAt = Date.now() + 5000;
      await dav.putKdbx(new Uint8Array(await kdbx.encode(rv, PASSWORD)), { ifMatch: cur.etag });
      const s = await sendToSw({ type: 'pv:sync' });
      assert(s.ok && s.action === 'up-to-date', '远端只改一条：同步 up-to-date（无需上传）');
      const cred = await sendToSw({ type: 'pv:get-credential', id: '22222222-3333-4444-8555-666666666666' });
      assert(cred.ok && cred.credential.password === 'gl-pass-android', '扩展拿到远端新密码 gl-pass-android');
    }

    console.log('[4c] 冲突合并：本地修改 + 远端修改同一条目 → 胜者 + 冲突副本');
    {
      const sess = store.session.get('pvSession');
      const ghLocal = sess.vault.items.find((i) => i.title === 'GitHub');
      ghLocal.fields.password = 'offline-pass-1';
      ghLocal.updatedAt = Date.now() + 10000;
      const cur = await dav.getKdbx();
      const rv = await kdbx.decode(toArrayBuffer(cur.bytes), PASSWORD);
      const ghR = rv.items.find((i) => i.title === 'GitHub');
      ghR.fields.username = 'alice-android@example.com';
      ghR.updatedAt = Date.now() + 9000;
      await dav.putKdbx(new Uint8Array(await kdbx.encode(rv, PASSWORD)), { ifMatch: cur.etag });

      const s = await sendToSw({ type: 'pv:sync' });
      assert(s.ok && s.action === 'synced', '冲突同步成功并上传合并结果：' + JSON.stringify(s));
      const after = await dav.getKdbx();
      const decoded = await kdbx.decode(toArrayBuffer(after.bytes), PASSWORD);
      const gh = decoded.items.find((i) => i.id === '11111111-2222-4333-8444-555555555555');
      assert(
        !!gh && gh.fields.password === 'offline-pass-1' && gh.fields.username === 'alice@example.com',
        '胜者（本地，updatedAt 更新）保留 password=offline-pass-1',
      );
      const copies = decoded.items.filter((i) => (i.fields || {}).conflictOf === '11111111-2222-4333-8444-555555555555');
      assert(copies.length === 1, '败者被复制为 1 条冲突副本');
      const copy = copies[0] || {};
      assert(
        typeof copy.title === 'string' &&
          copy.title.startsWith('GitHub (冲突副本 ') &&
          copy.fields.username === 'alice-android@example.com' &&
          copy.fields.password === 'newer-pass',
        '冲突副本保留远端修改内容（username=alice-android@example.com, password=newer-pass）',
      );
      assert(copy && copy.id !== gh.id, '冲突副本使用新 id');
      const srch = await sendToSw({ type: 'pv:search', query: '冲突副本' });
      assert(srch.ok && srch.items.some((i) => i.title.includes('冲突副本')), '扩展搜索能看到冲突副本');

      const s2 = await sendToSw({ type: 'pv:sync' });
      assert(s2.ok && s2.action === 'up-to-date', '再次同步 up-to-date，不重复生成冲突副本');
      const after2 = await dav.getKdbx();
      const decoded2 = await kdbx.decode(toArrayBuffer(after2.bytes), PASSWORD);
      assert(
        decoded2.items.filter((i) => (i.fields || {}).conflictOf === '11111111-2222-4333-8444-555555555555').length === 1,
        '远端仍只有 1 条冲突副本',
      );
    }

    console.log('[4c2] 冲突副本清理 history 遗留记录（对齐 Android History.stripNonPassword）');
    {
      const legacy = JSON.stringify([
        { t: 1, a: '修改密码', old: null, x: 1 },
        { t: 2, a: '修改密码' },
        { t: 3, a: '同步覆盖', old: 'y' },
      ]);
      const sess = store.session.get('pvSession');
      const glLocal = sess.vault.items.find((i) => i.id === '22222222-3333-4444-8555-666666666666');
      glLocal.fields.password = 'gl-local-conflict';
      glLocal.fields.history = legacy;
      glLocal.updatedAt = Date.now() + 20000;
      const cur = await dav.getKdbx();
      const rv = await kdbx.decode(toArrayBuffer(cur.bytes), PASSWORD);
      const glR = rv.items.find((i) => i.id === '22222222-3333-4444-8555-666666666666');
      glR.fields.username = 'gl-remote-conflict';
      glR.fields.history = legacy;
      glR.updatedAt = Date.now() + 19000;
      await dav.putKdbx(new Uint8Array(await kdbx.encode(rv, PASSWORD)), { ifMatch: cur.etag });

      const s = await sendToSw({ type: 'pv:sync' });
      assert(s.ok && s.action === 'synced', '冲突同步成功并上传合并结果：' + JSON.stringify(s));
      const after = await dav.getKdbx();
      const decoded = await kdbx.decode(toArrayBuffer(after.bytes), PASSWORD);
      const copies = decoded.items.filter((i) => (i.fields || {}).conflictOf === '22222222-3333-4444-8555-666666666666');
      assert(copies.length === 1, '生成 1 条冲突副本');
      const copy = copies[0] || {};
      assert(
        copy.fields && copy.fields.history === '[{"t":1,"a":"修改密码"},{"t":2,"a":"修改密码"}]',
        '冲突副本 history 只保留「修改密码」并省略 old=null/未知字段：' + JSON.stringify(copy.fields && copy.fields.history),
      );
    }

    console.log('[4d] 保存登录时保留远端笔记条目的二进制（图片/附件）');
    {
      const cur = await dav.getKdbx();
      const kw = globalThis.kdbxweb;
      const creds = new kw.KdbxCredentials(kw.ProtectedValue.fromString(PASSWORD));
      const db = await kw.Kdbx.load(toArrayBuffer(cur.bytes), creds);
      const noteGroup = db.groups[0].groups.find((g) => g.name === '笔记') || db.createGroup(db.getDefaultGroup(), '笔记');
      const e = db.createEntry(noteGroup);
      e.fields.set('Title', '带图片的笔记');
      e.fields.set('Notes', '正文 pvimg-abc123');
      e.customData = new Map([
        ['PV_Id', { value: 'note-with-binary-1' }],
        ['PV_Type', { value: 'note' }],
        ['PV_CreatedAt', { value: String(Date.now()) }],
        ['PV_UpdatedAt', { value: String(Date.now()) }],
      ]);
      const img = new Uint8Array([137, 80, 78, 71, 13, 10, 26, 10, 7, 7, 7]);
      e.binaries.set('pvimg-abc123', await db.createBinary(img.buffer));
      const withBin = new Uint8Array(await db.save());
      await dav.putKdbx(withBin, { ifMatch: cur.etag });

      const s = await sendToSw({ type: 'pv:sync' });
      assert(s.ok, '同步拉取带图片的笔记条目');
      const noteCred = await sendToSw({ type: 'pv:get-credential', id: 'note-with-binary-1' });
      assert(noteCred.ok && noteCred.credential.title === '带图片的笔记', '同步后扩展 vault 包含笔记条目');

      const saved2 = await sendToSw({
        type: 'pv:save-login',
        payload: { origin: 'https://keepbin.example.com', username: 'eve', password: 'eve-pass' },
      });
      assert(saved2.ok && saved2.changed && saved2.created, '保存新登录（触发扩展重新编码上传）');
      const saved2Sync = await sendToSw({ type: 'pv:sync' });
      assert(saved2Sync.ok === true, '后台同步队列排空：' + JSON.stringify(saved2Sync));

      const after = await dav.getKdbx();
      const check = await kw.Kdbx.load(
        toArrayBuffer(after.bytes),
        new kw.KdbxCredentials(kw.ProtectedValue.fromString(PASSWORD)),
      );
      let note = null;
      const walk = (g) => {
        for (const en of g.entries || []) if (String(en.fields.get('Title')) === '带图片的笔记') note = en;
        for (const c of g.groups || []) walk(c);
      };
      walk(check.groups[0]);
      const kept = note && note.binaries.get('pvimg-abc123');
      const val = kept && typeof kept === 'object' && 'value' in kept ? kept.value : kept;
      const arr = val ? Array.from(new Uint8Array(val)) : null;
      assert(
        !!kept && JSON.stringify(arr) === JSON.stringify(Array.from(img)),
        '扩展重新编码上传后，远端笔记条目的图片二进制仍在且字节一致',
      );
    }

    console.log('[4e] 离线保存（WebDAV 不可达）→ 稍后同步冲突合并保留两边');
    {
      // 用 davFailMode 模拟断网而不是改 davUrl：改连接目标会（正确地）清空同步基线
      davFailMode = 'network';
      const off = await sendToSw({
        type: 'pv:save-login',
        payload: { origin: 'https://github.com', username: 'alice@example.com', password: 'offline-pass-2' },
      });
      assert(off.ok && off.changed && off.syncing === true, '离线保存立即返回（本地已保存，后台同步排队）：' + JSON.stringify(off));
      // 等后台同步在离线模式下跑完（失败后保留本地会话修改与本地缓存）
      const offBg = await sendToSw({ type: 'pv:sync' });
      assert(offBg.ok === false, '离线时后台同步失败并保留本地修改：' + JSON.stringify(offBg));
      davFailMode = 'none';

      const cur = await dav.getKdbx();
      const rv = await kdbx.decode(toArrayBuffer(cur.bytes), PASSWORD);
      const ghR = rv.items.find((i) => i.id === '11111111-2222-4333-8444-555555555555');
      ghR.fields.password = 'android-pass-2';
      ghR.updatedAt = Date.now() + 60000;
      await dav.putKdbx(new Uint8Array(await kdbx.encode(rv, PASSWORD)), { ifMatch: cur.etag });

      const s = await sendToSw({ type: 'pv:sync' });
      assert(s.ok && s.action === 'synced', '离线修改与远端修改冲突时同步成功上传合并结果：' + JSON.stringify(s));
      const after = await dav.getKdbx();
      const decoded = await kdbx.decode(toArrayBuffer(after.bytes), PASSWORD);
      const gh = decoded.items.find((i) => i.id === '11111111-2222-4333-8444-555555555555');
      assert(!!gh && gh.fields.password === 'android-pass-2', '胜者为远端较新版本 password=android-pass-2');
      const copy = decoded.items.find(
        (i) =>
          (i.fields || {}).conflictOf === '11111111-2222-4333-8444-555555555555' &&
          (i.fields || {}).password === 'offline-pass-2',
      );
      assert(!!copy, '扩展离线修改被保留为冲突副本（password=offline-pass-2）');
      const s2 = await sendToSw({ type: 'pv:sync' });
      assert(s2.ok && s2.action === 'up-to-date', '冲突解决后再次同步 up-to-date');
    }

    console.log('[4f] 离线保存后恢复在线：save-login / 无变化操作不丢本地未同步修改');
    {
      davFailMode = 'network';
      const offA = await sendToSw({
        type: 'pv:save-login',
        payload: { origin: 'https://offline-keep.example.com', username: 'keep', password: 'keep-pw' },
      });
      assert(offA.ok && offA.changed && offA.created && offA.syncing === true, '离线保存新登录立即返回（后台同步排队）');
      const bgA = await sendToSw({ type: 'pv:sync' });
      assert(bgA.ok === false, '离线时后台同步失败（本地缓存保留）');
      davFailMode = 'none';
      const onB = await sendToSw({
        type: 'pv:save-login',
        payload: { origin: 'https://online-second.example.com', username: 'on2', password: 'on2-pw' },
      });
      assert(onB.ok && onB.changed && onB.created && onB.syncing === true, '恢复在线后 save-login 保存第二条登录成功');
      const sB = await sendToSw({ type: 'pv:sync' });
      assert(sB.ok === true, '后台同步完成（队列排空）：' + JSON.stringify(sB));
      const curF = await dav.getKdbx();
      const rvF = await kdbx.decode(toArrayBuffer(curF.bytes), PASSWORD);
      const keepA = rvF.items.find((i) => (i.fields || {}).url === 'https://offline-keep.example.com');
      const secondB = rvF.items.find((i) => (i.fields || {}).url === 'https://online-second.example.com');
      assert(!!keepA && keepA.fields.password === 'keep-pw', 'save-login 合并后离线保存的条目仍保留并上传');
      assert(!!secondB, 'save-login 新条目已上传');

      davFailMode = 'network';
      const offC = await sendToSw({
        type: 'pv:save-login',
        payload: { origin: 'https://offline-noop.example.com', username: 'noop', password: 'noop-pw' },
      });
      assert(offC.ok && offC.changed && offC.created, '离线保存第三条登录');
      davFailMode = 'none';
      const noop = await sendToSw({ type: 'pv:item-favorite', id: '00000000-0000-0000-0000-000000000000' });
      assert(noop.ok === true, '对不存在条目切换收藏返回 ok');
      const curG = await dav.getKdbx();
      const rvG = await kdbx.decode(toArrayBuffer(curG.bytes), PASSWORD);
      assert(
        rvG.items.some((i) => (i.fields || {}).url === 'https://offline-noop.example.com'),
        '无变化操作后离线保存的条目仍保留并上传',
      );
      const syncF = await sendToSw({ type: 'pv:sync' });
      assert(syncF.ok && syncF.action === 'up-to-date', '合并上传后同步 up-to-date');
    }

    console.log('[4g] 离线 + 同账号多条（ambiguous）保存登录返回失败，不谎报已保存');
    {
      const dup1 = await sendToSw({
        type: 'pv:save-login',
        payload: { origin: 'https://dup-origin.example.com', username: 'dup', password: 'dup-p1' },
      });
      assert(dup1.ok && dup1.created, '创建 dup 第一条');
      const dup2 = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: {
          id: crypto.randomUUID(),
          type: 'password',
          title: 'Dup2',
          favorite: false,
          tags: [],
          fields: { username: 'dup', password: 'dup-p2', url: 'https://dup-origin.example.com' },
          entries: [],
        },
      });
      assert(dup2.ok, '创建同 origin 同账号第二条');
      await sendToSw({
        type: 'pv:config-save',
        config: { davUrl: 'http://127.0.0.1:1', davUser: '', davPass: '', davDir: 'passvault' },
      });
      const ambOff = await sendToSw({
        type: 'pv:save-login',
        payload: { origin: 'https://dup-origin.example.com', username: 'dup', password: 'dup-p3' },
      });
      assert(ambOff.ok === false && /多个同账号/.test(ambOff.error || ''), '离线 ambiguous 返回失败：' + JSON.stringify(ambOff));
      await sendToSw({
        type: 'pv:config-save',
        config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: '', davDir: 'passvault' },
      });
      const syncAmb = await sendToSw({ type: 'pv:sync' });
      assert(syncAmb.ok && syncAmb.action === 'up-to-date', 'ambiguous 后同步仍 up-to-date');
    }

    console.log('[5] 锁定与本地导入');
    const locked = await sendToSw({ type: 'pv:lock' });
    assert(locked.ok === true, '锁定成功');
    const statusLocked = await sendToSw({ type: 'pv:status' });
    assert(statusLocked.locked === true, '锁定后状态为锁定');

    const pvault = await pvlt.encrypt(PASSWORD, JSON.stringify(vault0));
    const imp1 = await sendToSw({
      type: 'pv:import-local',
      format: 'pvault',
      data: Buffer.from(pvault).toString('base64'),
      password: PASSWORD,
    });
    assert(imp1.ok && imp1.count === 2, '.pvault 导入并解锁');
    const cacheAfterImp1 = store.local.get('pvCache') || {};
    assert(typeof cacheAfterImp1.kdbx === 'string' && cacheAfterImp1.kdbx.length > 100, '本地导入 .pvault 后写入本地缓存（锁定后可重新解锁）');

    const imp2 = await sendToSw({
      type: 'pv:import-local',
      format: 'kdbx',
      data: Buffer.from(kdbxBytes).toString('base64'),
      password: PASSWORD,
    });
    assert(imp2.ok && imp2.count === 2, '.kdbx 导入并解锁');
    const cacheAfterImp2 = store.local.get('pvCache') || {};
    assert(cacheAfterImp2.kdbx === Buffer.from(kdbxBytes).toString('base64'), '本地导入 KDBX 后写入本地缓存（保留原始文件字节）');

    console.log('[6] 跨页面待保存暂存');
    const pendingPayload = { origin: 'https://pending.example.com', username: 'dave', password: 'p1' };
    await sendToSw({ type: 'pv:pending-save', payload: pendingPayload });
    const got = await sendToSw({ type: 'pv:get-pending-save' });
    assert(got.ok && got.pending && got.pending.username === 'dave', '暂存待保存登录可读回');
    await sendToSw({ type: 'pv:clear-pending-save' });
    const cleared = await sendToSw({ type: 'pv:get-pending-save' });
    assert(cleared.ok && cleared.pending === null, '清除后待保存为空');

    console.log('[7] 检查更新（GitHub Release 扩展 zip 版本比较）');
    {
      // SW 顶部 maybeAutoCheckUpdate 已自动检查一次（ghMode=same → 与当前同版本）
      const waitInfo = async () => {
        for (let i = 0; i < 60; i++) {
          if (store.local.has('pvUpdateInfo')) return store.local.get('pvUpdateInfo');
          await new Promise((r) => setTimeout(r, 50));
        }
        return null;
      };
      const auto = await waitInfo();
      assert(!!auto && auto.current === VERSION && auto.hasUpdate === false, 'SW 启动后自动检查更新并写入 pvUpdateInfo：' + JSON.stringify(auto));
      const st0 = await sendToSw({ type: 'pv:status' });
      assert(st0.ok && st0.version === VERSION && st0.update === null, 'status 带当前版本，且无更新时 update 为 null');
      assert(
        alarmsCreated.some((a) => a.name === 'pv-update-check' && a.info && a.info.periodInMinutes === 720),
        '注册 12 小时一次的 pv-update-check 定时器',
      );

      ghMode = 'newer';
      const chk = await sendToSw({ type: 'pv:check-update' });
      assert(chk.ok && chk.hasUpdate === true && chk.latest === '1.0.0' && chk.current === VERSION, '检查更新发现 1.0.0：' + JSON.stringify(chk));
      assert(chk.url === 'https://example.com/PassVault-BrowserExt-v1.0.0.zip', '返回新版 zip 下载链接');
      const st1 = await sendToSw({ type: 'pv:status' });
      assert(st1.update && st1.update.latest === '1.0.0' && st1.update.url === chk.url, 'status 带更新信息供 popup/options 显示');

      // 定时器触发也会重新检查
      const before = ghFetchCount;
      for (const fn of alarmListeners) fn({ name: 'pv-update-check' });
      for (let i = 0; i < 50 && ghFetchCount === before; i++) await new Promise((r) => setTimeout(r, 50));
      assert(ghFetchCount > before, 'pv-update-check 定时器触发后重新检查');

      // 断网：检查失败，不覆盖上次结果
      ghMode = 'fail';
      const failed = await sendToSw({ type: 'pv:check-update' });
      assert(failed.ok === false && /github unreachable/.test(failed.error || ''), '网络失败时返回错误不抛异常');
      const kept = store.local.get('pvUpdateInfo');
      assert(!!kept && kept.latest === '1.0.0', '检查失败不覆盖上次成功结果');

      // 恢复且无更新：status.update 清空
      ghMode = 'same';
      const same = await sendToSw({ type: 'pv:check-update' });
      assert(same.ok && same.hasUpdate === false, '恢复后检查为已是最新');
      const st2 = await sendToSw({ type: 'pv:status' });
      assert(st2.update === null, '已是最新时 status.update 为 null');
    }

    console.log('[8] 条目 CRUD / 笔记二进制 / 生成器 / 体检 / 回收站 / 导入导出 / 偏好');
    {
      const list0 = await sendToSw({ type: 'pv:list', tab: 'password', category: 'all', query: '', sort: 'title' });
      assert(list0.ok && list0.items.length >= 2 && Array.isArray(list0.tags), 'pv:list 密码页返回条目与标签：' + list0.items.length);
      const listNote0 = await sendToSw({ type: 'pv:list', tab: 'note', category: 'all', query: '', sort: 'manual' });
      assert(listNote0.ok && listNote0.counts && typeof listNote0.counts.note === 'number', 'pv:list 笔记页返回分类计数');

      const gen = await sendToSw({ type: 'pv:pwgen', len: 20, opt: { upper: true, lower: true, digits: true, symbols: false } });
      assert(gen.ok && gen.password.length === 20 && /^[A-Za-z0-9]+$/.test(gen.password), '密码生成器 20 位字母数字：' + gen.password);

      const auditRes = await sendToSw({ type: 'pv:audit' });
      assert(auditRes.ok && auditRes.report && auditRes.report.total >= 2 && Array.isArray(auditRes.report.weak), '安全体检返回报告：total=' + auditRes.report.total + ' todo=' + auditRes.report.todoCount);

      const newId = 'aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee';
      const savedNew = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: {
          id: newId,
          type: 'password',
          title: 'MyNewSite',
          favorite: true,
          tags: ['work', 'temp'],
          fields: { username: 'u1', password: 'weak', url: 'https://newsite.example.com' },
          entries: [{ key: 'PIN', value: '1234', secret: true }],
        },
      });
      assert(savedNew.ok && savedNew.created === true && savedNew.item.title === 'MyNewSite', '新建密码条目成功：' + JSON.stringify(savedNew.ok ? savedNew.item.title : savedNew));
      const list1 = await sendToSw({ type: 'pv:list', tab: 'password', category: 'tag:work', query: '', sort: 'title' });
      assert(list1.ok && list1.items.some((i) => i.id === newId), '按标签 work 筛选命中新条目');

      const savedEdit = await sendToSw({
        type: 'pv:item-save',
        isNew: false,
        item: {
          id: newId,
          type: 'password',
          title: 'MyNewSite',
          favorite: true,
          tags: ['work', 'temp'],
          fields: { username: 'u1', password: 'StrongerPass#2026', url: 'https://newsite.example.com' },
          entries: [{ key: 'PIN', value: '1234', secret: true }],
        },
      });
      assert(savedEdit.ok && savedEdit.created === false, '编辑密码条目成功');
      const detail = await sendToSw({ type: 'pv:item-get', id: newId });
      assert(detail.ok && detail.item.history.length === 1 && detail.item.history[0].old === 'weak', '修改密码记录旧密码历史：' + JSON.stringify(detail.item.history));
      assert(detail.item.fields.password === 'StrongerPass#2026', '详情返回新密码');
      const favRes = await sendToSw({ type: 'pv:item-favorite', id: newId });
      assert(favRes.ok && favRes.favorite === false, '切换收藏为 false');
      const tagRes = await sendToSw({ type: 'pv:tag-remove', tag: 'temp' });
      assert(tagRes.ok && tagRes.changedCount >= 1, '删除标签 temp');
      const detail2 = await sendToSw({ type: 'pv:item-get', id: newId });
      assert(detail2.item.tags.join(',') === 'work', '标签 temp 已移除');

      await sendToSw({ type: 'pv:item-delete', id: newId });
      const listAfterDel = await sendToSw({ type: 'pv:list', tab: 'password', category: 'all', query: 'MyNewSite', sort: 'title' });
      assert(listAfterDel.ok && !listAfterDel.items.some((i) => i.id === newId), '删除后列表不再显示');
      const trash1 = await sendToSw({ type: 'pv:trash-list' });
      assert(trash1.ok && trash1.items.some((i) => i.id === newId), '回收站能看到已删除条目');
      await sendToSw({ type: 'pv:item-restore', id: newId });
      const trash2 = await sendToSw({ type: 'pv:trash-list' });
      assert(trash2.ok && !trash2.items.some((i) => i.id === newId), '恢复后离开回收站');
      await sendToSw({ type: 'pv:item-delete', id: newId });
      await sendToSw({ type: 'pv:item-purge', id: newId });
      const trash3 = await sendToSw({ type: 'pv:trash-list' });
      assert(trash3.ok && !trash3.items.some((i) => i.id === newId), '彻底删除后回收站不再有该条目');

      const png = new Uint8Array([137, 80, 78, 71, 13, 10, 26, 10, 1, 2, 3, 4, 5, 6]);
      const noteId = 'bbbbbbbb-cccc-4ddd-8eee-ffffffffffff';
      const savedNote = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: {
          id: noteId,
          type: 'note',
          title: '带图笔记',
          favorite: false,
          tags: [],
          fields: { content: '# 标题\n\n![](monica-image://imgabc123)', atts: JSON.stringify([{ id: 'att1', name: 'doc.txt' }]) },
          entries: [],
        },
        binaries: {
          add: [
            { name: 'img-imgabc123', data: Buffer.from(png).toString('base64') },
            { name: 'att-att1:doc.txt', data: Buffer.from('hello attachment').toString('base64') },
          ],
        },
      });
      assert(savedNote.ok && savedNote.created === true, '新建笔记（带图片/附件）成功：' + JSON.stringify(savedNote.ok ? savedNote.item.title : savedNote));
      const bins1 = await sendToSw({ type: 'pv:item-binaries', id: noteId });
      assert(
        bins1.ok &&
          bins1.binaries['img-imgabc123'] === Buffer.from(png).toString('base64') &&
          bins1.binaries['att-att1:doc.txt'] === Buffer.from('hello attachment').toString('base64'),
        '笔记图片/附件二进制可读回：' + Object.keys(bins1.binaries || {}).join(','),
      );
      const remote1 = await dav.getKdbx();
      const dec1 = await kdbx.decode(toArrayBuffer(remote1.bytes), PASSWORD);
      const noteRemote = dec1.items.find((i) => i.id === noteId);
      assert(!!noteRemote && noteRemote.type === 'note' && noteRemote.fields.content.includes('monica-image://imgabc123'), '远端 KDBX 含笔记正文与图片引用');
      assert(!!noteRemote && String(noteRemote.fields.atts || '').includes('att1'), '远端 KDBX 保留笔记 atts 元数据：' + String(noteRemote && noteRemote.fields.atts));
      const rb1 = await kdbx.readBinaries(toArrayBuffer(remote1.bytes), PASSWORD);
      assert(
        !!rb1[noteId] &&
          rb1[noteId]['img-imgabc123'] === Buffer.from(png).toString('base64') &&
          rb1[noteId]['att-att1:doc.txt'] === Buffer.from('hello attachment').toString('base64'),
        '远端 KDBX entry.binaries 含图片与附件二进制',
      );

      const savedNote2 = await sendToSw({
        type: 'pv:item-save',
        isNew: false,
        item: { id: noteId, type: 'note', title: '带图笔记', favorite: false, tags: [], fields: { content: '纯文本笔记' }, entries: [] },
      });
      assert(savedNote2.ok, '编辑笔记移除图片/附件成功');
      const bins2 = await sendToSw({ type: 'pv:item-binaries', id: noteId });
      assert(bins2.ok && Object.keys(bins2.binaries).length === 0, '移除引用后条目二进制被清理：' + Object.keys(bins2.binaries || {}).join(','));
      const remote2 = await dav.getKdbx();
      const rb2 = await kdbx.readBinaries(toArrayBuffer(remote2.bytes), PASSWORD);
      assert(!rb2[noteId] || Object.keys(rb2[noteId]).length === 0, '远端 KDBX 的图片/附件二进制已移除');

      const n1 = 'cccccccc-dddd-4eee-8fff-000000000001';
      const n2 = 'cccccccc-dddd-4eee-8fff-000000000002';
      await sendToSw({ type: 'pv:item-save', isNew: true, item: { id: n1, type: 'note', title: '笔记A', fields: { content: 'A' }, entries: [], tags: [] } });
      await sendToSw({ type: 'pv:item-save', isNew: true, item: { id: n2, type: 'note', title: '笔记B', fields: { content: 'B' }, entries: [], tags: [] } });
      const moved = await sendToSw({ type: 'pv:note-move', sourceId: n1, targetId: n2, after: true, sort: 'manual' });
      assert(moved.ok && moved.changed === true, '笔记手动排序 move A after B');
      const dA = await sendToSw({ type: 'pv:item-get', id: n1 });
      const dB = await sendToSw({ type: 'pv:item-get', id: n2 });
      assert(dA.item.noteOrder != null && dB.item.noteOrder != null && dA.item.noteOrder > dB.item.noteOrder, 'A 的 noteOrder 大于 B：' + dA.item.noteOrder + ' > ' + dB.item.noteOrder);

      const expJson = await sendToSw({ type: 'pv:export', format: 'json' });
      const jsonText = Buffer.from(expJson.base64 || '', 'base64').toString('utf8');
      assert(expJson.ok && jsonText.includes('"items"') && jsonText.includes('笔记A'), '导出 Bitwarden JSON 含条目');
      const expCsv = await sendToSw({ type: 'pv:export', format: 'csv' });
      const csvText = Buffer.from(expCsv.base64 || '', 'base64').toString('utf8');
      assert(expCsv.ok && csvText.startsWith('folder,favorite,type,name,notes,fields') && csvText.includes('笔记A'), '导出 CSV 含条目');
      const expKdbx = await sendToSw({ type: 'pv:export', format: 'kdbx' });
      assert(expKdbx.ok && expKdbx.filename.endsWith('.kdbx') && expKdbx.base64.length > 100, '导出 KDBX 成功');
      const expPvault = await sendToSw({ type: 'pv:export', format: 'pvault' });
      assert(expPvault.ok && expPvault.filename.endsWith('.pvault') && expPvault.base64.length > 20, '导出 .pvault 成功');

      const impCsv = await sendToSw({ type: 'pv:import', format: 'auto', data: Buffer.from(csvText, 'utf8').toString('base64'), password: '' });
      assert(impCsv.ok && impCsv.count > 0, '导入 CSV（自动识别）成功：' + JSON.stringify(impCsv));
      const impJson = await sendToSw({ type: 'pv:import', format: 'auto', data: Buffer.from(jsonText, 'utf8').toString('base64'), password: '' });
      assert(impJson.ok && impJson.count > 0, '导入 Bitwarden JSON（自动识别）成功：' + JSON.stringify(impJson));
      const impKdbx = await sendToSw({ type: 'pv:import', format: 'auto', data: expKdbx.base64, password: PASSWORD });
      assert(impKdbx.ok === true && impKdbx.count > 0, '导入 KDBX（自动识别）成功：' + JSON.stringify(impKdbx));
      const listAfterKdbx = await sendToSw({ type: 'pv:list', tab: 'note', category: 'all', query: '', sort: 'title' });
      assert(
        (listAfterKdbx.items || []).some((x) => x.title === '笔记A'),
        '导入 KDBX 后条目在库中（笔记A）',
      );

      const prefsSaved = await sendToSw({ type: 'pv:prefs-save', prefs: { theme: 'dark', autoLockMin: 15, autoSync: false } });
      assert(prefsSaved.ok && prefsSaved.prefs.theme === 'dark' && prefsSaved.prefs.autoLockMin === 15 && prefsSaved.prefs.autoSync === false, '保存偏好（主题/自动锁定/自动同步）');
      const stPrefs = await sendToSw({ type: 'pv:status' });
      assert(stPrefs.prefs.theme === 'dark' && stPrefs.prefs.autoSync === false, 'status 带偏好');
      const localOnlyId = 'dddddddd-eeee-4fff-8000-111111111111';
      const savedLocal = await sendToSw({ type: 'pv:item-save', isNew: true, item: { id: localOnlyId, type: 'password', title: 'LocalOnly', fields: { username: 'x', password: 'y' }, entries: [], tags: [] } });
      assert(savedLocal.ok && /本地缓存/.test(savedLocal.warning || ''), '关闭自动同步时保存只写本地缓存：' + JSON.stringify(savedLocal.warning));
      const afterRemote = await dav.getKdbx();
      const decAfter = await kdbx.decode(toArrayBuffer(afterRemote.bytes), PASSWORD);
      assert(!decAfter.items.some((i) => i.id === localOnlyId), '关闭自动同步时远端未写入该条目');
      await sendToSw({ type: 'pv:prefs-save', prefs: { autoSync: true } });
      const sync2 = await sendToSw({ type: 'pv:sync' });
      assert(sync2.ok && sync2.action === 'synced', '恢复自动同步后立即同步上传本地修改：' + JSON.stringify(sync2));
      const remote3 = await dav.getKdbx();
      const dec3 = await kdbx.decode(toArrayBuffer(remote3.bytes), PASSWORD);
      assert(dec3.items.some((i) => i.id === localOnlyId), '同步后远端含本地新增条目');
      const savedDomain = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: { id: 'eeeeeeee-ffff-4000-8000-222222222222', type: 'password', title: 'DomainSite', fields: { url: 'https://www.Example.com/login', username: 'u', password: 'p' }, entries: [], tags: [] },
      });
      assert(savedDomain.ok, '新建带网址条目成功');
      const listDom = await sendToSw({ type: 'pv:list', tab: 'password', category: 'all', query: 'DomainSite', sort: 'title' });
      const domItem = listDom.items && listDom.items.find((i) => i.title === 'DomainSite');
      assert(!!domItem && domItem.domain === 'example.com', '列表条目带网站域名（去 www.）：' + (domItem && domItem.domain));
    }

    console.log('[8.5] 同步进行中清空本机数据（并发竞态）');
    {
      // 同步请求悬在半空（慢 WebDAV）时用户点「清空本机数据」：清空不能被随后完成的同步写回覆盖
      davDelayMs = 500;
      const syncPromise = sendToSw({ type: 'pv:sync' });
      await new Promise((r) => setTimeout(r, 100));
      const clearRes = await sendToSw({ type: 'pv:clear-local' });
      assert(clearRes.ok, '同步进行中清空本机数据返回成功');
      const syncRes = await syncPromise;
      davDelayMs = 0;
      assert(syncRes && (syncRes.ok || syncRes.error), '进行中的同步有明确结果：' + JSON.stringify(syncRes));
      assert(
        !store.session.has('pvSession') && !store.session.has('pvSessionMeta'),
        '清空后会话不被进行中的同步写回：' + JSON.stringify([...store.session.keys()]),
      );
      assert(
        !store.local.has('pvCache') && !store.local.has('pvConfig') && !store.local.has('pvBaseHashes') && !store.local.has('pvPrefs'),
        '清空后缓存/配置/基线不被进行中的同步写回：' + JSON.stringify([...store.local.keys()]),
      );
    }

    console.log('[8.6] 配置/偏好保存与清空本机数据并发（清空后不残留）');
    {
      const savedCfg = await sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT + '/dav', davUser: 'u', davDir: 'passvault' } });
      assert(savedCfg.ok !== false, '并发前保存配置成功');
      const savedPrefs = await sendToSw({ type: 'pv:prefs-save', prefs: { theme: 'light' } });
      assert(savedPrefs.ok && savedPrefs.prefs.theme === 'light', '并发前保存偏好成功');
      const clipSched = await sendToSw({ type: 'pv:clipboard-clear-later', text: 'wipe-clip-secret' });
      assert(clipSched.ok && store.session.has('pvClipboardPending'), '并发前调度剪贴板清除');
      const [cfgRes, prefRes, clearRes] = await Promise.all([
        sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT + '/dav', davUser: 'u', davDir: 'passvault' } }),
        sendToSw({ type: 'pv:prefs-save', prefs: { theme: 'dark' } }),
        sendToSw({ type: 'pv:clear-local' }),
      ]);
      assert(clearRes && clearRes.ok, '并发清空返回成功');
      assert(!store.local.has('pvConfig'), '并发清空后不残留 pvConfig：' + JSON.stringify([...store.local.keys()]));
      assert(!store.local.has('pvPrefs'), '并发清空后不残留 pvPrefs：' + JSON.stringify([...store.local.keys()]));
      assert(!store.session.has('pvClipboardPending'), '并发清空后不残留待清除剪贴板记录');
      assert(!alarmsCreated.some((a) => a.name === 'pv-clipboard-clear'), '并发清空后取消剪贴板清除 alarm');
    }

    console.log('[8.7] 解锁中重复提交与解锁/锁定并发');
    {
      // 重新配置并解锁（上一段清空了本机数据）
      const cfg = await sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: '', davDir: 'passvault' } });
      assert(cfg.ok && cfg.configured === true, '并发解锁测试前重新配置 WebDAV');
      const [u1, u2] = await Promise.all([
        sendToSw({ type: 'pv:unlock', password: PASSWORD }),
        sendToSw({ type: 'pv:unlock', password: PASSWORD }),
      ]);
      assert(u1.ok === true && u2.ok === true, '并发两次相同密码解锁都成功：' + JSON.stringify([u1.ok, u2.ok]));
      assert(!!store.session.get('pvSession'), '并发解锁后会话存在');
      // 并发：错误密码 + 正确密码 → 错误密码那次失败，最终会话是正确密码那次写入的
      await sendToSw({ type: 'pv:lock' });
      const [badU, goodU] = await Promise.all([
        sendToSw({ type: 'pv:unlock', password: 'wrong-password-2' }),
        sendToSw({ type: 'pv:unlock', password: PASSWORD }),
      ]);
      assert(badU.ok === false, '并发解锁中错误密码那次失败');
      assert(goodU.ok === true, '并发解锁中正确密码那次成功');
      const sess = store.session.get('pvSession');
      assert(!!sess && sess.password === PASSWORD, '并发解锁后会话是正确密码那次写入的（错误密码不覆盖）');
      // 并发：锁定 + 解锁（锁定先入队 → 解锁后执行 → 最终已解锁）
      await sendToSw({ type: 'pv:lock' });
      const [lockRes, unlockAfter] = await Promise.all([
        sendToSw({ type: 'pv:lock' }),
        sendToSw({ type: 'pv:unlock', password: PASSWORD }),
      ]);
      assert(lockRes.ok === true && unlockAfter.ok === true, '锁定与解锁并发都返回成功');
      assert(!!store.session.get('pvSession'), '锁定先入队、解锁后入队 → 最终保持已解锁');
      // 并发：解锁 + 锁定（解锁先入队 → 锁定后执行 → 最终锁定）
      const [unlockFirst, lockSecond] = await Promise.all([
        sendToSw({ type: 'pv:unlock', password: PASSWORD }),
        sendToSw({ type: 'pv:lock' }),
      ]);
      assert(unlockFirst.ok === true && lockSecond.ok === true, '解锁与锁定并发都返回成功');
      assert(!store.session.get('pvSession'), '解锁先入队、锁定后入队 → 最终锁定（会话被清）');
      // 解锁中并发保存条目：要么提示锁定，要么成功，不崩溃且最终已解锁
      const [saveDuring, unlockDuring] = await Promise.all([
        sendToSw({ type: 'pv:item-save', isNew: true, item: { id: 'e0000001-0000-4000-8000-000000000001', type: 'password', title: '解锁中保存', fields: { password: 'x' }, entries: [], tags: [] } }),
        sendToSw({ type: 'pv:unlock', password: PASSWORD }),
      ]);
      assert(unlockDuring.ok === true, '解锁中并发保存时解锁成功');
      assert(saveDuring && (saveDuring.ok === true || saveDuring.locked === true || /锁定/.test(String(saveDuring.error || ''))), '解锁中并发保存有明确结果（成功或提示锁定）：' + JSON.stringify(saveDuring));
    }

    console.log('[8.8] 浏览器重启后保持解锁（本地加密会话持久化）');
    {
      const st0 = await sendToSw({ type: 'pv:status' });
      assert(st0.ok && st0.locked === false, '持久化测试前已解锁');
      assert(st0.prefs && st0.prefs.keepUnlocked === true, '默认开启「浏览器重启后保持解锁」');
      assert(store.local.has('pvSessionPersist'), '解锁后写入本地加密会话副本（pvSessionPersist）');
      const persisted = store.local.get('pvSessionPersist');
      assert(persisted && persisted.v === 1 && typeof persisted.n === 'string' && typeof persisted.c === 'string', '持久副本格式为 {v:1,n,c}');
      assert(!JSON.stringify(persisted).includes(PASSWORD), '持久副本不含明文主密码');
      assert(!JSON.stringify(persisted).includes('解锁中保存'), '持久副本不含明文条目内容');
      // 模拟浏览器重启/扩展重载：storage.session 清空
      store.session.clear();
      const st1 = await sendToSw({ type: 'pv:status' });
      assert(st1.ok && st1.locked === false, '浏览器重启（session 清空）后自动恢复解锁：' + JSON.stringify({ locked: st1.locked }));
      assert(st1.itemCount > 0, '恢复后条目数正常：' + st1.itemCount);
      const list1 = await sendToSw({ type: 'pv:list', tab: 'password', category: 'all', query: '', sort: 'title' });
      assert(list1.ok && (list1.items || []).length > 0, '恢复后无需重新输入主密码即可读取条目：' + (list1.items || []).length);
      assert(!!store.session.get('pvSessionMeta'), '恢复后写回 pvSessionMeta 供 popup 快速显示');
      // 手动锁定 → 清除持久副本
      const lock1 = await sendToSw({ type: 'pv:lock' });
      assert(lock1.ok === true && !store.local.has('pvSessionPersist'), '手动锁定清除本地会话副本');
      store.session.clear();
      const st2 = await sendToSw({ type: 'pv:status' });
      assert(st2.locked === true, '手动锁定后即使清 session 也不会恢复解锁（需重新输入主密码）');
      // 关闭开关：不写持久副本；解锁后清 session → 保持锁定
      const prefOff = await sendToSw({ type: 'pv:prefs-save', prefs: { keepUnlocked: false } });
      assert(prefOff.ok && prefOff.prefs.keepUnlocked === false, '关闭「浏览器重启后保持解锁」');
      const un2 = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(un2.ok === true && !store.local.has('pvSessionPersist'), '关闭开关后解锁不写本地会话副本');
      store.session.clear();
      const st3 = await sendToSw({ type: 'pv:status' });
      assert(st3.locked === true, '关闭开关后浏览器重启需重新输入主密码');
      // 重新开启 + 解锁 → 副本损坏不崩溃
      await sendToSw({ type: 'pv:prefs-save', prefs: { keepUnlocked: true } });
      const un3 = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(un3.ok === true && store.local.has('pvSessionPersist'), '重新开启后解锁写回本地会话副本');
      store.local.set('pvSessionPersist', { v: 1, n: 'bad', c: 'bad' });
      store.session.clear();
      const st4 = await sendToSw({ type: 'pv:status' });
      assert(st4.ok && st4.locked === true, '本地会话副本损坏时不崩溃，回到锁定状态');
      // 清空本机数据后无残留
      const un4 = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(un4.ok === true && store.local.has('pvSessionPersist'), '损坏后重新解锁成功并写回副本');
      // 解锁状态下关闭再重新开启「浏览器重启后保持解锁」：立即重写当前会话副本，重启后仍保持解锁
      const off2 = await sendToSw({ type: 'pv:prefs-save', prefs: { keepUnlocked: false } });
      assert(off2.ok && !store.local.has('pvSessionPersist'), '解锁状态下关闭开关立即清除本地会话副本');
      const on2 = await sendToSw({ type: 'pv:prefs-save', prefs: { keepUnlocked: true } });
      assert(on2.ok && store.local.has('pvSessionPersist'), '重新开启开关立即写回当前会话副本（无需重新解锁）');
      store.session.clear();
      const st5 = await sendToSw({ type: 'pv:status' });
      assert(st5.ok && st5.locked === false, '重新开启后模拟浏览器重启仍保持解锁：locked=' + st5.locked);
      const list5 = await sendToSw({ type: 'pv:list', tab: 'password', category: 'all', query: '', sort: 'title' });
      assert(list5.ok && (list5.items || []).length > 0, '重启恢复后可读取条目：' + (list5.items || []).length);
      await sendToSw({ type: 'pv:clear-local' });
      assert(!store.local.has('pvSessionPersist') && !store.local.has('pvConfig'), '清空本机数据后本地会话副本不残留');
    }

    console.log('[8.9] 远端 5xx / 断网时同步失败不损坏本地数据，恢复后同步成功');
    {
      const cfg = await sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: '', davDir: 'passvault' } });
      assert(cfg.ok && cfg.configured === true, '弱网测试前重新配置 WebDAV');
      const un = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(un.ok === true, '弱网测试前重新解锁成功：' + JSON.stringify({ ok: un.ok, locked: un.locked }));
      const sess = store.session.get('pvSession');
      const target = sess.vault.items.find((i) => i.type === 'password' && !i.deleted && i.id !== '22222222-3333-4444-8555-666666666666');
      assert(!!target, '找到用于弱网测试的条目');
      target.fields.password = 'weak-net-pass';
      target.updatedAt = Date.now() + 60000;
      const tid = target.id;

      davFailMode = '503';
      const s503 = await sendToSw({ type: 'pv:sync' });
      assert(s503.ok === false && /读取远端失败/.test(String(s503.error || '')), '远端 503 时同步失败并给出明确错误：' + JSON.stringify(s503));
      const st503 = await sendToSw({ type: 'pv:status' });
      assert(st503.ok && st503.locked === false, '同步失败后仍保持解锁（会话未损坏）');
      assert((store.session.get('pvSession').vault.items.find((i) => i.id === tid) || {}).fields.password === 'weak-net-pass', '同步失败后本地修改仍保留');

      davFailMode = 'network';
      const sNet = await sendToSw({ type: 'pv:sync' });
      assert(sNet.ok === false && /读取远端失败/.test(String(sNet.error || '')), '断网时同步失败并给出明确错误：' + JSON.stringify(sNet));
      assert((store.session.get('pvSession').vault.items.find((i) => i.id === tid) || {}).fields.password === 'weak-net-pass', '断网后本地修改仍保留');

      davFailMode = 'put503';
      const sPut = await sendToSw({ type: 'pv:sync' });
      assert(sPut.ok === false && !!sPut.error, '上传 503 时同步失败并给出明确错误：' + JSON.stringify(sPut));
      const stPut = await sendToSw({ type: 'pv:status' });
      assert(stPut.ok && stPut.locked === false, '上传失败后仍保持解锁');
      assert((store.session.get('pvSession').vault.items.find((i) => i.id === tid) || {}).fields.password === 'weak-net-pass', '上传失败后本地修改仍保留');

      davFailMode = 'none';
      const sOk = await sendToSw({ type: 'pv:sync' });
      assert(sOk.ok === true && sOk.action === 'synced', '网络恢复后同步成功：' + JSON.stringify(sOk));
      const after = await dav.getKdbx();
      const decoded = await kdbx.decode(toArrayBuffer(after.bytes), PASSWORD);
      const remoteItem = decoded.items.find((i) => i.id === tid);
      assert(!!remoteItem && remoteItem.fields.password === 'weak-net-pass', '远端已包含断网期间的本地修改');
      const s2 = await sendToSw({ type: 'pv:sync' });
      assert(s2.ok === true && s2.action === 'up-to-date', '恢复同步后再次同步 up-to-date');
    }

    console.log('[8.10] 自动锁定与在途慢同步并发（锁定后会话不被写回复活）');
    {
      const p = await sendToSw({ type: 'pv:prefs-save', prefs: { autoLockMin: 1 } });
      assert(p.ok && p.prefs.autoLockMin === 1, '设置自动锁定 1 分钟');
      davDelayMs = 800;
      const syncPromise = sendToSw({ type: 'pv:sync' });
      await new Promise((r) => setTimeout(r, 150));
      // 慢同步悬在半空时用户已空闲超时：把最后活动时间改到 2 分钟前，再发一条普通消息触发自动锁定
      store.session.set('pvLastActiveAt', Date.now() - 120000);
      const stDuring = await sendToSw({ type: 'pv:status' });
      assert(stDuring.ok && stDuring.locked === true, '慢同步进行中自动锁定触发（状态返回已锁定）：' + JSON.stringify({ locked: stDuring.locked }));
      const syncRes = await syncPromise;
      davDelayMs = 0;
      assert(syncRes && syncRes.ok === false && syncRes.locked === true, '自动锁定后慢同步完成提示已锁定：' + JSON.stringify(syncRes));
      const stAfter = await sendToSw({ type: 'pv:status' });
      assert(stAfter.locked === true, '自动锁定后慢同步完成不把会话写回复活：' + JSON.stringify({ locked: stAfter.locked }));
      assert(!store.session.has('pvSession') && !store.session.has('pvSessionMeta'), '自动锁定后 session 不残留会话：' + JSON.stringify([...store.session.keys()]));
      assert(!store.local.has('pvSessionPersist'), '自动锁定后本地加密会话副本不残留（浏览器重启也不复活）');
      // 慢保存（上传 PUT 悬空）同样不复活会话
      const un0 = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(un0.ok === true, '慢保存测试前重新解锁成功');
      davDelayMs = 600;
      const savePromise = sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: { id: 'e0000002-0000-4000-8000-000000000002', type: 'password', title: '慢保存自动锁定', fields: { password: 'x' }, entries: [], tags: [] },
      });
      await new Promise((r) => setTimeout(r, 150));
      store.session.set('pvLastActiveAt', Date.now() - 120000);
      const stSaveDuring = await sendToSw({ type: 'pv:status' });
      assert(stSaveDuring.ok && stSaveDuring.locked === true, '慢保存进行中自动锁定触发：' + JSON.stringify({ locked: stSaveDuring.locked }));
      const saveRes = await savePromise;
      davDelayMs = 0;
      assert(saveRes && saveRes.ok === false && saveRes.locked === true, '自动锁定后慢保存完成提示已锁定：' + JSON.stringify(saveRes));
      const stSaveAfter = await sendToSw({ type: 'pv:status' });
      assert(stSaveAfter.locked === true && !store.session.has('pvSession') && !store.local.has('pvSessionPersist'), '自动锁定后慢保存不复活会话：' + JSON.stringify({ locked: stSaveAfter.locked }));
      await sendToSw({ type: 'pv:prefs-save', prefs: { autoLockMin: 0 } });
      const un = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(un.ok === true, '自动锁定并发测试后重新解锁成功');
    }

    console.log('[9] 清空本机数据');
    {
      const cleared = await sendToSw({ type: 'pv:clear-local' });
      assert(cleared.ok, '清空本机数据成功');
      const st = await sendToSw({ type: 'pv:status' });
      assert(st.locked === true && st.configured === false && st.hasCache === false, '清空后回到未配置/未解锁状态');
    }

    console.log('[10] 网站图标（在线开关、缓存与负缓存）');
    {
      const prefs0 = await sendToSw({ type: 'pv:prefs-get' });
      assert(prefs0.ok && prefs0.prefs.onlineIcons === false, '在线网站图标默认关闭');

      iconFetchCount = 0;
      const off = await sendToSw({ type: 'pv:favicon-get', domains: ['example.com'] });
      assert(off.ok && off.icons['example.com'] === null && iconFetchCount === 0, '关闭时不发网络请求：' + JSON.stringify(off.icons));

      const on = await sendToSw({ type: 'pv:prefs-save', prefs: { onlineIcons: true } });
      assert(on.ok && on.prefs.onlineIcons === true, '开启在线网站图标');
      const stOn = await sendToSw({ type: 'pv:status' });
      assert(stOn.prefs.onlineIcons === true, 'status 带在线图标偏好');

      iconFetchCount = 0;
      iconMode = 'ok';
      const got = await sendToSw({ type: 'pv:favicon-get', domains: ['www.Example.com'] });
      const expectData = 'data:image/png;base64,' + Buffer.from(PNG_BYTES).toString('base64');
      assert(got.ok && got.icons['example.com'] === expectData, '在线获取图标并转成 data URL');
      assert(iconFetchCount === 1, '第一个源（Bitwarden）成功即停止：' + iconFetchCount);

      iconFetchCount = 0;
      const again = await sendToSw({ type: 'pv:favicon-get', domains: ['example.com'] });
      assert(again.icons['example.com'] === expectData && iconFetchCount === 0, '第二次命中内存缓存不再请求');

      const stored = store.local.get('pvFavicons');
      assert(!!(stored && stored['example.com'] && stored['example.com'].data === expectData), '图标写入本地缓存');

      iconFetchCount = 0;
      iconMode = 'fail';
      const failedIcon = await sendToSw({ type: 'pv:favicon-get', domains: ['missing.example.net'] });
      assert(failedIcon.ok && failedIcon.icons['missing.example.net'] === null, '三个源都失败返回 null');
      assert(iconFetchCount === 3, '失败时依次尝试三个源：' + iconFetchCount);
      iconFetchCount = 0;
      const failedAgain = await sendToSw({ type: 'pv:favicon-get', domains: ['missing.example.net'] });
      assert(failedAgain.icons['missing.example.net'] === null && iconFetchCount === 0, '失败负缓存 10 分钟内不再请求');

      iconFetchCount = 0;
      const invalid = await sendToSw({ type: 'pv:favicon-get', domains: ['192.168.1.1', 'localhost', ''] });
      assert(invalid.ok && Object.keys(invalid.icons).length === 0 && iconFetchCount === 0, '非法域名/内网 IP 不请求图标服务');
      iconMode = 'ok';
    }

    console.log('[12] storage.local 配额不足容错');
    {
      await sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: '', davDir: 'passvault' } });
      quotaFail = true;
      const un2 = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(un2.ok === true && un2.source === 'remote', '配额不足时解锁仍成功：' + JSON.stringify(un2).slice(0, 120));
      const saved2 = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: { id: 'ffffffff-0000-4000-8000-333333333333', type: 'password', title: 'QuotaSite', fields: { username: 'a', password: 'b' }, entries: [], tags: [] },
      });
      assert(saved2.ok === true, '配额不足时保存条目仍成功（不抛错）：' + JSON.stringify(saved2).slice(0, 120));
      // 本地模式（未配置 WebDAV）+ 配额不足：缓存没写进去，必须明确告知「本地保存失败」（对齐 Android LOCAL_SAVE_FAIL_PREFIX），
      // 不能谎称「变更只保存在本地缓存」（实测浏览器重启后条目丢失）
      await sendToSw({ type: 'pv:config-save', config: { davUrl: '' } });
      const savedLocalQuota = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: { id: 'ffffffff-0000-4000-8000-444444444444', type: 'password', title: 'QuotaLocal', fields: { username: 'a', password: 'b' }, entries: [], tags: [] },
      });
      assert(
        savedLocalQuota.ok === true && /本地保存失败/.test(savedLocalQuota.warning || '') && /未写入本机存储/.test(savedLocalQuota.warning || ''),
        '本地模式配额不足保存：明确提示本地保存失败：' + JSON.stringify(savedLocalQuota).slice(0, 160),
      );
      const savedLoginQuota = await sendToSw({
        type: 'pv:save-login',
        payload: { origin: 'https://quota-local.example', username: 'qu', password: 'qp', browser: 'Chrome' },
      });
      assert(
        savedLoginQuota.ok === true && /本地保存失败/.test(savedLoginQuota.warning || ''),
        '本地模式配额不足保存登录：明确提示本地保存失败：' + JSON.stringify(savedLoginQuota).slice(0, 160),
      );
      // 关闭自动同步（仍配置 WebDAV）+ 配额不足：同样提示本地保存失败
      await sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: '', davDir: 'passvault' } });
      await sendToSw({ type: 'pv:prefs-save', prefs: { autoSync: false } });
      const savedNoAuto = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: { id: 'ffffffff-0000-4000-8000-555555555555', type: 'password', title: 'QuotaNoAuto', fields: { username: 'a', password: 'b' }, entries: [], tags: [] },
      });
      assert(
        savedNoAuto.ok === true && /本地保存失败/.test(savedNoAuto.warning || ''),
        '关闭自动同步配额不足保存：明确提示本地保存失败：' + JSON.stringify(savedNoAuto).slice(0, 160),
      );
      // 上传失败降级到本地缓存 + 配额不足：提示同时含上传失败与本地保存失败
      await sendToSw({ type: 'pv:prefs-save', prefs: { autoSync: true } });
      davFailMode = 'put503';
      const savedPutQuota = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: { id: 'ffffffff-0000-4000-8000-666666666666', type: 'password', title: 'QuotaPut', fields: { username: 'a', password: 'b' }, entries: [], tags: [] },
      });
      davFailMode = 'none';
      assert(
        savedPutQuota.ok === true && /上传失败/.test(savedPutQuota.warning || '') && /本地保存失败/.test(savedPutQuota.warning || ''),
        '上传失败且本地缓存失败：提示上传失败+本地保存失败：' + JSON.stringify(savedPutQuota).slice(0, 160),
      );
      quotaFail = false;
    }

    console.log('[12b] 旧配置/畸形 pvPrefs 字段类型容错（对齐 Android Prefs sStr/sBool/sInt 回退默认）');
    {
      const prevPrefs = store.local.get('pvPrefs');
      store.local.set('pvPrefs', { theme: 123, autoLockMin: 'abc', autoSync: 'false', onlineIcons: 'false', keepUnlocked: 'false' });
      const mal = await sendToSw({ type: 'pv:prefs-get' });
      assert(mal && mal.ok && mal.prefs.theme === 'system', '畸形 theme(123) 回退 system：' + JSON.stringify(mal && mal.prefs));
      assert(mal && mal.ok && mal.prefs.autoLockMin === 0, '畸形 autoLockMin("abc") 回退 0：' + JSON.stringify(mal && mal.prefs.autoLockMin));
      assert(mal && mal.ok && mal.prefs.autoSync === true, '字符串 "false" autoSync 回退默认 true：' + JSON.stringify(mal && mal.prefs.autoSync));
      assert(mal && mal.ok && mal.prefs.onlineIcons === false, '字符串 "false" onlineIcons 回退默认 false：' + JSON.stringify(mal && mal.prefs.onlineIcons));
      assert(mal && mal.ok && mal.prefs.keepUnlocked === true, '字符串 "false" keepUnlocked 回退默认 true：' + JSON.stringify(mal && mal.prefs.keepUnlocked));
      store.local.set('pvPrefs', ['x']);
      const mal2 = await sendToSw({ type: 'pv:prefs-get' });
      assert(mal2 && mal2.ok && mal2.prefs.theme === 'system' && mal2.prefs.autoSync === true && mal2.prefs.autoLockMin === 0, '非对象 pvPrefs 回退默认');
      if (prevPrefs === undefined) store.local.delete('pvPrefs');
      else store.local.set('pvPrefs', prevPrefs);
    }

    console.log('[12c] 解锁失败冷却（对齐 Android UnlockCooldown：5 次失败冷却 30 秒）');
    {
      store.local.delete('pvUnlockFails');
      store.local.delete('pvUnlockUntil');
      await sendToSw({ type: 'pv:lock' });
      for (let i = 1; i <= 4; i++) {
        const r = await sendToSw({ type: 'pv:unlock', password: 'wrong-cooldown-' + i });
        assert(r && r.ok === false && r.error === '保险库密码错误', `第 ${i} 次错误密码只返回密码错误（未冷却）`);
      }
      assert(store.local.get('pvUnlockFails') === 4, '前 4 次失败累计 pvUnlockFails=4：' + store.local.get('pvUnlockFails'));
      assert(!store.local.has('pvUnlockUntil'), '前 4 次失败未进入冷却');
      const empty = await sendToSw({ type: 'pv:unlock', password: '' });
      assert(
        empty && empty.ok === false && empty.error === '请输入保险库密码' && store.local.get('pvUnlockFails') === 4,
        '空密码不计入失败次数：' + JSON.stringify(empty),
      );
      const fifth = await sendToSw({ type: 'pv:unlock', password: 'wrong-cooldown-5' });
      assert(
        fifth && fifth.ok === false && fifth.error === '密码错误次数过多，已冷却 30 秒',
        '第 5 次失败提示已冷却 30 秒：' + JSON.stringify(fifth),
      );
      const until = store.local.get('pvUnlockUntil');
      assert(typeof until === 'number' && until > Date.now() && until <= Date.now() + 30000, '冷却截止时间在 30 秒内：' + until);
      assert(store.local.get('pvUnlockFails') === 0, '进入冷却时失败计数清零');
      const during = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(
        during && during.ok === false && /^尝试次数过多，请 \d+ 秒后再试$/.test(during.error || ''),
        '冷却期间正确密码也被拒：' + JSON.stringify(during),
      );
      const stLocked = await sendToSw({ type: 'pv:status' });
      assert(stLocked && stLocked.locked === true, '冷却期间仍未解锁');
      // 冷却持久化在 storage.local：session 清空（扩展重载）后仍拒绝
      store.session.clear();
      const duringReload = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(duringReload && duringReload.ok === false && /尝试次数过多/.test(duringReload.error || ''), '扩展重载后冷却仍生效');
      // 损坏的超长冷却值（> now+60s）丢弃，不永久锁死
      store.local.set('pvUnlockUntil', Date.now() + 3600 * 1000);
      const brokenGuard = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(brokenGuard && brokenGuard.ok === true, '损坏的超长冷却值被丢弃，正确密码可解锁：' + JSON.stringify(brokenGuard));
      assert(!store.local.has('pvUnlockUntil') && !store.local.has('pvUnlockFails'), '解锁成功后清除冷却与失败计数');
      // 再次触发冷却并模拟到期：解锁成功并清零
      await sendToSw({ type: 'pv:lock' });
      for (let i = 1; i <= 5; i++) await sendToSw({ type: 'pv:unlock', password: 'wrong-cooldown-again-' + i });
      assert(store.local.has('pvUnlockUntil'), '再次 5 次失败进入冷却');
      store.local.set('pvUnlockUntil', Date.now() - 1);
      const okAfter = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(okAfter && okAfter.ok === true, '冷却到期后正确密码解锁成功：' + JSON.stringify(okAfter));
      assert(!store.local.has('pvUnlockUntil') && !store.local.has('pvUnlockFails'), '到期解锁后清除冷却与失败计数');
    }

    console.log('[11] 受保护二进制（ProtectedValue）读取');
    {
      const creds = new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString('prot-pw'));
      const db = kdbxweb.Kdbx.create(creds, 'passvault');
      const entry = db.createEntry(db.getDefaultGroup());
      entry.fields.set('Title', 'ProtectedBin');
      const png2 = new Uint8Array([137, 80, 78, 71, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12]);
      const bin = await db.createBinary(kdbxweb.ProtectedValue.fromBinary(png2));
      entry.binaries.set('att-pt1:secret.png', bin);
      const saved = new Uint8Array(await db.save());
      const out = await kdbx.readBinaries(saved.buffer.slice(saved.byteOffset, saved.byteOffset + saved.byteLength), 'prot-pw');
      const itemBins = Object.values(out)[0] || {};
      assert(
        itemBins['att-pt1:secret.png'] === Buffer.from(png2).toString('base64'),
        '受保护二进制读出原始字节（不是 XOR 混淆数据）',
      );
    }

    console.log('[13] WebDAV 密码加密存储与剪贴板自动清除');
    {
      const saveRes = await sendToSw({
        type: 'pv:config-save',
        config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: 'u@example.com', davPass: 'dav-secret-pass-1', davDir: 'passvault' },
      });
      assert(saveRes.ok === true, '已解锁时保存配置成功');
      const rawCfg = store.local.get('pvConfig') || {};
      assert(!rawCfg.davPass, 'pvConfig 不存明文 WebDAV 密码');
      assert(typeof rawCfg.davPassEnc === 'string' && rawCfg.davPassEnc.length > 20, 'pvConfig 存了加密后的 davPassEnc');
      assert(rawCfg.davUser === 'u@example.com' && String(rawCfg.davUrl).includes('127.0.0.1'), '其余配置字段照常保存');
      await sendToSw({
        type: 'pv:config-save',
        config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '\uFEFF alice \u00A0', davPass: '', davDir: 'passvault' },
      });
      const trimmedCfg = store.local.get('pvConfig') || {};
      assert(trimmedCfg.davUser === 'alice', 'config-save 按 JS trim 清洗 davUser：' + JSON.stringify(trimmedCfg.davUser));
      await sendToSw({
        type: 'pv:config-save',
        config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: 'u@example.com', davPass: '', davDir: 'passvault' },
      });
      const gotCfg = await sendToSw({ type: 'pv:config-get' });
      assert(gotCfg.ok && gotCfg.config.davPass === 'dav-secret-pass-1', '已解锁时 config-get 返回解密后的密码（供表单回填）');
      assert(gotCfg.config.hasDavPass === true, 'config-get 标记 hasDavPass');
      assert(!('davPassEnc' in gotCfg.config), 'config-get 不向页面暴露密文字段');

      await sendToSw({ type: 'pv:lock' });
      const lockedCfg = await sendToSw({ type: 'pv:config-get' });
      assert(
        lockedCfg.ok && lockedCfg.config.davPass === '' && lockedCfg.config.hasDavPass === true,
        '锁定后 config-get 不返回明文（hasDavPass=true）',
      );
      const lockedTest = await sendToSw({
        type: 'pv:config-test',
        config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: 'u@example.com', davPass: '', davDir: 'passvault' },
      });
      assert(
        lockedTest.ok === false && /解锁/.test(lockedTest.error || ''),
        '锁定且表单留空时测试连接提示先解锁：' + (lockedTest.error || ''),
      );

      const preSave = await sendToSw({
        type: 'pv:config-save',
        config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: 'u@example.com', davPass: 'dav-secret-pass-2', davDir: 'passvault' },
      });
      assert(preSave.ok === true && preSave.pendingPassEncrypt === true, '未解锁保存新密码：提示解锁后加密保存');
      const rawCfg2 = store.local.get('pvConfig') || {};
      assert(!rawCfg2.davPass && rawCfg2.davPassEnc === rawCfg.davPassEnc, '未解锁保存的新密码不写进 storage.local（保留旧密文）');
      assert(store.session.get('pvPendingDavPass') === 'dav-secret-pass-2', '未解锁保存的新密码暂存在 storage.session');
      const lockedCfg2 = await sendToSw({ type: 'pv:config-get' });
      assert(lockedCfg2.config.davPass === 'dav-secret-pass-2', '未解锁时 config-get 返回暂存的新密码（用于解锁连 WebDAV）');

      const un3 = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(un3.ok === true && un3.source === 'remote', '用暂存的新 WebDAV 密码解锁成功');
      const rawCfg3 = store.local.get('pvConfig') || {};
      assert(
        !rawCfg3.davPass && typeof rawCfg3.davPassEnc === 'string' && rawCfg3.davPassEnc !== rawCfg.davPassEnc,
        '解锁后新密码用主密码加密写入 pvConfig',
      );
      assert(store.session.get('pvPendingDavPass') === undefined, '解锁后清除暂存的明文密码');
      assert(store.session.get('pvDavPass') === 'dav-secret-pass-2', '解锁后明文只保存在 storage.session（内存）');
      const dec3 = await pvlt.decrypt(PASSWORD, Buffer.from(rawCfg3.davPassEnc, 'base64'));
      assert(dec3 === 'dav-secret-pass-2', 'davPassEnc 可用主密码解密回原密码');

      store.local.set('pvConfig', { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: 'legacy-plain-pass', davDir: 'passvault' });
      store.session.delete('pvDavPass');
      store.session.delete('pvSession');
      store.session.delete('pvSessionMeta');
      const un4 = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(un4.ok === true, '旧版明文配置解锁成功');
      const rawCfg4 = store.local.get('pvConfig') || {};
      assert(!rawCfg4.davPass && typeof rawCfg4.davPassEnc === 'string', '解锁后旧版明文 davPass 迁移为密文并删除明文');
      const dec4 = await pvlt.decrypt(PASSWORD, Buffer.from(rawCfg4.davPassEnc, 'base64'));
      assert(dec4 === 'legacy-plain-pass', '迁移后的密文可用主密码解密');

      // 损坏的 davPassEnc：忽略密文、用本地缓存解锁并提示重新保存 WebDAV 密码（不能报「保险库密码错误」）
      store.local.set('pvConfig', { davUrl: 'http://127.0.0.1:' + PORT, davUser: 'u@example.com', davPassEnc: 'corrupted-not-base64!!!', davDir: 'passvault' });
      store.session.delete('pvDavPass');
      store.session.delete('pvSession');
      store.session.delete('pvSessionMeta');
      const unCorrupt = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(
        unCorrupt.ok === true && unCorrupt.source === 'cache',
        '损坏的 davPassEnc 不阻止解锁（走本地缓存）：' + JSON.stringify({ ok: unCorrupt.ok, source: unCorrupt.source, error: unCorrupt.error }),
      );
      assert(/WebDAV 密码密文已损坏/.test(unCorrupt.warning || ''), '解锁提示密文损坏需重新保存 WebDAV 密码：' + (unCorrupt.warning || ''));
      const rawCfg5 = store.local.get('pvConfig') || {};
      assert(rawCfg5.davPassEnc === 'corrupted-not-base64!!!', '损坏的密文保留不删（重新保存密码时覆盖）');

      // 有效 PVLT 密文但主密码不对：仍按原逻辑报保险库密码错误
      store.local.set('pvConfig', { davUrl: 'http://127.0.0.1:' + PORT, davUser: 'u@example.com', davPassEnc: rawCfg4.davPassEnc, davDir: 'passvault' });
      store.session.delete('pvDavPass');
      store.session.delete('pvSession');
      store.session.delete('pvSessionMeta');
      const unWrong = await sendToSw({ type: 'pv:unlock', password: 'wrong-password-xxx' });
      assert(unWrong.ok === false && unWrong.error === '保险库密码错误', '有效密文但主密码不对仍报保险库密码错误：' + (unWrong.error || ''));
      store.session.delete('pvSession');
      store.session.delete('pvSessionMeta');
      store.session.delete('pvDavPass');
      const unBack = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(unBack.ok === true, '恢复正常配置后解锁成功');

      // 密文格式有效但被篡改（AES-GCM 校验失败）：主密码正确时用本地缓存验证并降级解锁
      const goodBytes = Buffer.from(rawCfg4.davPassEnc, 'base64');
      const tampered = Buffer.from(goodBytes);
      tampered[tampered.length - 1] ^= 0x01;
      const tamperedEnc = tampered.toString('base64');
      store.local.set('pvConfig', { davUrl: 'http://127.0.0.1:' + PORT, davUser: 'u@example.com', davPassEnc: tamperedEnc, davDir: 'passvault' });
      store.session.delete('pvDavPass');
      store.session.delete('pvSession');
      store.session.delete('pvSessionMeta');
      const unTampered = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(
        unTampered.ok === true && unTampered.source === 'cache' && /WebDAV 密码密文已损坏/.test(unTampered.warning || ''),
        '有效密文被篡改时不误报密码错误（降级本地缓存解锁并提示）：' +
          JSON.stringify({ ok: unTampered.ok, source: unTampered.source, error: unTampered.error, warning: unTampered.warning }),
      );
      assert((store.local.get('pvConfig') || {}).davPassEnc === tamperedEnc, '被篡改的密文保留不删（重新保存密码时覆盖）');
      store.session.delete('pvDavPass');
      store.session.delete('pvSession');
      store.session.delete('pvSessionMeta');
      const unTamperedWrong = await sendToSw({ type: 'pv:unlock', password: 'wrong-password-xxx' });
      assert(
        unTamperedWrong.ok === false && unTamperedWrong.error === '保险库密码错误',
        '篡改密文 + 错误主密码仍报保险库密码错误：' + (unTamperedWrong.error || ''),
      );

      // 恢复原配置并重新从远端解锁，后续剪贴板测试继续
      store.local.set('pvConfig', { davUrl: 'http://127.0.0.1:' + PORT, davUser: 'u@example.com', davPassEnc: rawCfg4.davPassEnc, davDir: 'passvault' });
      store.session.delete('pvDavPass');
      store.session.delete('pvSession');
      store.session.delete('pvSessionMeta');
      const unBack2 = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(unBack2.ok === true && unBack2.source === 'remote', '恢复正常配置后重新从远端解锁成功');

      const clipRes = await sendToSw({ type: 'pv:clipboard-clear-later', text: 'super-secret-clip' });
      assert(clipRes.ok === true && clipRes.scheduled === true, '复制后调度剪贴板清除');
      const pendingClip = store.session.get('pvClipboardPending');
      assert(pendingClip && pendingClip.text === 'super-secret-clip', '待清除的剪贴板内容只在 storage.session');
      const clipAlarm = alarmsCreated.filter((a) => a.name === 'pv-clipboard-clear').pop();
      assert(!!clipAlarm && clipAlarm.info && clipAlarm.info.when > Date.now(), '创建 30 秒后触发的清除 alarm');
      for (const fn of alarmListeners) fn({ name: 'pv-clipboard-clear' });
      await new Promise((r) => setTimeout(r, 300));
      assert(!!store.session.get('pvClipboardPending'), 'alarm 触发后 offscreen 清不掉时保留待清除记录（等 popup 清理）');
      await sendToSw({ type: 'pv:clipboard-clear-done' });
      assert(store.session.get('pvClipboardPending') === undefined, 'popup 清理完成后删除待清除记录');
      const clipLock = await sendToSw({ type: 'pv:clipboard-clear-later', text: 'lock-secret-clip' });
      await sendToSw({ type: 'pv:lock' });
      assert(clipLock.ok && store.session.get('pvClipboardPending') === undefined, '锁定时清除待清除记录');
      assert(store.session.get('pvDavPass') === undefined, '锁定时清除 session 里的 WebDAV 明文密码');
    }

    console.log('[14] 并发保存与极端输入');
    {
      const un5 = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(un5.ok === true, '并发测试前解锁成功');
      // 本地缓存路径（关闭自动同步）：同时保存两条新条目，不应丢更新
      await sendToSw({ type: 'pv:prefs-save', prefs: { autoSync: false } });
      const [r1, r2] = await Promise.all([
        sendToSw({
          type: 'pv:item-save',
          isNew: true,
          item: { id: 'c0000001-0000-4000-8000-000000000001', type: 'password', title: '并发A', fields: { password: 'a' }, entries: [], tags: [] },
        }),
        sendToSw({
          type: 'pv:item-save',
          isNew: true,
          item: { id: 'c0000001-0000-4000-8000-000000000002', type: 'password', title: '并发B', fields: { password: 'b' }, entries: [], tags: [] },
        }),
      ]);
      assert(r1.ok && r2.ok, '并发保存两条都返回成功：' + JSON.stringify([r1.ok, r2.ok]));
      const list = await sendToSw({ type: 'pv:list', tab: 'password', category: 'all', query: '', sort: 'title' });
      const titles = (list.items || []).map((x) => x.title);
      assert(titles.includes('并发A') && titles.includes('并发B'), '并发保存两条都保留（无丢更新）：' + titles.filter((t) => t.startsWith('并发')).join('、'));
      await sendToSw({ type: 'pv:prefs-save', prefs: { autoSync: true } });

      // 极端输入：超长标题/标签/字段、特殊字符、控制字符
      const longTitle = '长'.repeat(500);
      const saveLong = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: {
          id: 'c0000001-0000-4000-8000-000000000003',
          type: 'password',
          title: longTitle,
          fields: { username: 'u'.repeat(1000), password: 'p'.repeat(500), notes: '备注'.repeat(5000) },
          entries: [{ key: 'k'.repeat(100), value: 'v'.repeat(1000), secret: true }],
          tags: Array.from({ length: 60 }, (_, i) => '标签' + i),
        },
      });
      assert(saveLong.ok === true, '超长标题/字段/60 个标签保存成功');
      const listLong = await sendToSw({ type: 'pv:list', tab: 'password', category: 'all', query: '', sort: 'title' });
      const itemLong = (listLong.items || []).find((x) => x.id === 'c0000001-0000-4000-8000-000000000003');
      assert(!!itemLong && itemLong.title === longTitle && itemLong.tags.length === 60, '超长条目完整保留（标题 500 字、60 个标签）');

      const ctrlSave = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: {
          id: 'c0000001-0000-4000-8000-000000000004',
          type: 'password',
          title: '控制\u0000字符\u0001标题',
          fields: { username: 'user\u0007name', password: 'pw\u0000\u0002', notes: '备注\u0000\n换行' },
          entries: [],
          tags: ['标\u0000签'],
        },
      });
      assert(ctrlSave.ok === true, '含控制字符的条目保存成功');
      const ctrlDetail = await sendToSw({ type: 'pv:item-get', id: 'c0000001-0000-4000-8000-000000000004' });
      const itCtrl = ctrlDetail && ctrlDetail.item;
      assert(!!itCtrl && itCtrl.title === '控制字符标题', '控制字符被清洗，标题不丢失其余文字：' + JSON.stringify(itCtrl && itCtrl.title));
      assert(!!itCtrl && itCtrl.fields.password === 'pw', '密码字段里的控制字符同样被清洗（内存与 KDBX 一致）：' + JSON.stringify(itCtrl && itCtrl.fields.password));
      assert(!!itCtrl && itCtrl.fields.username === 'username', '用户名字段里的控制字符被清洗：' + JSON.stringify(itCtrl && itCtrl.fields.username));
      assert(!!itCtrl && itCtrl.fields.notes === '备注\n换行', '备注保留换行、去掉其余控制字符：' + JSON.stringify(itCtrl && itCtrl.fields.notes));
      assert(!!itCtrl && Array.isArray(itCtrl.tags) && itCtrl.tags.includes('标签'), '标签里的控制字符被清洗：' + JSON.stringify(itCtrl && itCtrl.tags));
      const ctrlList = await sendToSw({ type: 'pv:list', tab: 'password', category: 'all', query: '', sort: 'title' });
      const ctrlBrief = (ctrlList.items || []).find((x) => x.id === 'c0000001-0000-4000-8000-000000000004');
      assert(!!ctrlBrief && ctrlBrief.title === '控制字符标题', '列表标题同样已清洗控制字符');

      // 锁定后从本地缓存的 KDBX 重新解锁：清洗后的值与内存一致（控制字符不会导致 KDBX 内容漂移）
      store.local.set('pvConfig', { davUrl: '', davUser: '', davDir: 'passvault' });
      await sendToSw({ type: 'pv:lock' });
      const unCtrl = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(unCtrl.ok === true && unCtrl.source === 'cache', '清洗后的条目已写入 KDBX 缓存并可重新解锁：' + JSON.stringify({ ok: unCtrl.ok, source: unCtrl.source, error: unCtrl.error }));
      const ctrlDetail2 = await sendToSw({ type: 'pv:item-get', id: 'c0000001-0000-4000-8000-000000000004' });
      const itCtrl2 = ctrlDetail2 && ctrlDetail2.item;
      assert(!!itCtrl2 && itCtrl2.title === '控制字符标题' && itCtrl2.fields.password === 'pw', '重新解锁后标题/密码与控制字符清洗结果一致');

      // 畸形 .pvault 导入：null 条目、非字符串字段、重复/缺失 id 不应让列表/搜索崩溃或丢条目
      // 共享跨端样本（Android InteropPvaultTest 读同一份）：interop/pvault-weird.json
      const weirdVault = JSON.parse(readFileSync(path.resolve(REPO, 'android/app/src/test/resources/interop/pvault-weird.json'), 'utf8'));
      const weirdBytes = await pvlt.encrypt(PASSWORD, JSON.stringify(weirdVault));
      const impWeird = await sendToSw({
        type: 'pv:import',
        format: 'pvault',
        data: Buffer.from(weirdBytes).toString('base64'),
        password: PASSWORD,
      });
      assert(impWeird.ok === true && impWeird.count === 6, '畸形 .pvault 导入成功（丢弃 null/数组元素，保留 6 条有效条目）：' + JSON.stringify(impWeird));
      const listWeirdPw = await sendToSw({ type: 'pv:list', tab: 'password', category: 'all', query: '', sort: 'title' });
      const listWeirdNote = await sendToSw({ type: 'pv:list', tab: 'note', category: 'all', query: '', sort: 'title' });
      assert(listWeirdPw.ok === true && listWeirdNote.ok === true, '导入畸形条目后列表不崩溃');
      const weirdPw = (listWeirdPw.items || []).find((x) => x.title === '12345');
      assert(!!weirdPw && weirdPw.summary === '678', '非字符串字段被规范化为字符串：' + JSON.stringify(weirdPw && weirdPw.summary));
      const weirdNote = (listWeirdNote.items || []).find((x) => x.title === '重复 id 笔记');
      assert(!!weirdNote && weirdNote.preview.length > 0, '重复 id 的条目都保留（第二个换新 id）');
      const searchWeird = await sendToSw({ type: 'pv:search', query: '678' });
      assert(searchWeird.ok === true && (searchWeird.items || []).length > 0, '畸形导入后搜索不崩溃');
      // 数字字段按 JS String(number) 规范化、entries 内嵌数组保留空条目、tags 数字转字符串（Android InteropPvaultTest 同断言）
      const weirdNum = await sendToSw({ type: 'pv:item-get', id: 'num-fields' });
      const itNum = weirdNum && weirdNum.item;
      assert(
        !!itNum && itNum.fields.n === '1' && itNum.fields.e === '100' && itNum.fields.small === '1.5' &&
          itNum.fields.big === '123456789012345680000' && itNum.fields.neg === '0' && itNum.fields.yes === 'true',
        '数字字段按 JS String(number) 规范化：' + JSON.stringify(itNum && itNum.fields),
      );
      assert(
        !!itNum && Array.isArray(itNum.entries) && itNum.entries.length === 1 && itNum.entries[0].key === '' &&
          itNum.entries[0].value === '' && itNum.entries[0].secret === false,
        'entries 内嵌数组保留空条目：' + JSON.stringify(itNum && itNum.entries),
      );
      assert(!!itNum && Array.isArray(itNum.tags) && itNum.tags.join(',') === '1,ok', 'tags 数字转 JS 字符串：' + JSON.stringify(itNum && itNum.tags));
      const weirdStr = await sendToSw({ type: 'pv:item-get', id: 'str-fields' });
      assert(
        !!weirdStr && weirdStr.item && Object.keys(weirdStr.item.fields).length === 0,
        '字符串 fields 非对象归空：' + JSON.stringify(weirdStr && weirdStr.item && weirdStr.item.fields),
      );
      const weirdArr = await sendToSw({ type: 'pv:item-get', id: 'arr-fields' });
      assert(
        !!weirdArr && weirdArr.item && weirdArr.item.fields['0'] === '10' && weirdArr.item.fields['1'] === 'x' && !('2' in weirdArr.item.fields),
        '数组 fields 按索引展开跳过 null：' + JSON.stringify(weirdArr && weirdArr.item && weirdArr.item.fields),
      );

      // 原型键：type="__proto__" 与 fields["__proto__"] 经 .pvault 导入保留（Android ProtoTypeKeyTest 同口径）
      const protoVaultJson = '{"app":"passvault","format":1,"rev":1,"updatedAt":1798800000000,"items":[{"id":"proto-pv-1","type":"__proto__","title":"原型键 .pvault","favorite":false,"tags":[],"deleted":false,"createdAt":1,"updatedAt":2,"fields":{"username":"u","password":"p","__proto__":"proto-val"},"entries":[]}]}';
      const protoBytes = await pvlt.encrypt(PASSWORD, protoVaultJson);
      const impProto = await sendToSw({ type: 'pv:import', format: 'pvault', data: Buffer.from(protoBytes).toString('base64'), password: PASSWORD });
      assert(impProto.ok === true && impProto.count === 1, '含原型键的 .pvault 导入成功：' + JSON.stringify(impProto));
      const protoDetail = await sendToSw({ type: 'pv:item-get', id: 'proto-pv-1' });
      const itProto = protoDetail && protoDetail.item;
      assert(
        !!itProto && itProto.type === '__proto__' && Object.prototype.hasOwnProperty.call(itProto.fields, '__proto__') && itProto.fields['__proto__'] === 'proto-val',
        'type="__proto__" 与 fields["__proto__"] 导入后保留：' + JSON.stringify(itProto && { type: itProto.type, fields: itProto.fields }),
      );

      // item 级畸形类型：createdAt 字符串 / updatedAt 小数 / noteOrder 字符串经 .pvault 导入规范化为数字（Android InteropPvaultTest 同向量）
      const itemTypeJson = '{"app":"passvault","format":1,"rev":1,"updatedAt":1798800000000,"items":[{"id":"item-top-1","type":"password","title":"item 级类型","favorite":"false","deleted":"0","createdAt":"1798800000000","updatedAt":123.9,"noteOrder":"3","fields":{"username":"u","password":"p"},"entries":[]}]}';
      const itemTypeBytes = await pvlt.encrypt(PASSWORD, itemTypeJson);
      const impItemType = await sendToSw({ type: 'pv:import', format: 'pvault', data: Buffer.from(itemTypeBytes).toString('base64'), password: PASSWORD });
      assert(impItemType.ok === true && impItemType.count === 1, '含 item 级畸形类型的 .pvault 导入成功：' + JSON.stringify(impItemType));
      const itemTypeDetail = await sendToSw({ type: 'pv:item-get', id: 'item-top-1' });
      const itType = itemTypeDetail && itemTypeDetail.item;
      assert(
        !!itType && itType.createdAt === 1798800000000 && itType.updatedAt === 123 && itType.noteOrder === 3,
        'item 级畸形类型规范化为数字：' + JSON.stringify(itType && { createdAt: itType.createdAt, updatedAt: itType.updatedAt, noteOrder: itType.noteOrder }),
      );

      // 保存登录与导入的控制字符同样清洗（内存与 KDBX 一致）
      const ctrlLogin = await sendToSw({
        type: 'pv:save-login',
        payload: { origin: 'https://ctrl-login.example.com', username: 'user\u0000name', password: 'pw\u0001ord' },
      });
      assert(ctrlLogin.ok === true && !!ctrlLogin.itemId, '含控制字符的登录保存成功');
      const ctrlLoginDetail = await sendToSw({ type: 'pv:item-get', id: ctrlLogin.itemId });
      const itLogin = ctrlLoginDetail && ctrlLoginDetail.item;
      assert(
        !!itLogin && itLogin.fields.username === 'username' && itLogin.fields.password === 'pword',
        '保存登录的用户名/密码控制字符被清洗：' + JSON.stringify({ u: itLogin && itLogin.fields.username, p: itLogin && itLogin.fields.password }),
      );

      const ctrlCsv =
        'folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n' +
        ',0,login,"CSV\u0000标题","备注\u0001",,0,https://csv.example.com,u\u0002,pw\u0003,\n';
      const impCtrlCsv = await sendToSw({
        type: 'pv:import',
        format: 'csv',
        data: Buffer.from(ctrlCsv, 'utf8').toString('base64'),
        password: '',
      });
      assert(impCtrlCsv.ok === true && impCtrlCsv.count === 1, '含控制字符的 CSV 导入成功：' + JSON.stringify(impCtrlCsv));
      const listCtrlCsv = await sendToSw({ type: 'pv:list', tab: 'password', category: 'all', query: '', sort: 'title' });
      const csvBrief = (listCtrlCsv.items || []).find((x) => x.title === 'CSV标题');
      assert(!!csvBrief, 'CSV 导入的标题控制字符被清洗：' + (listCtrlCsv.items || []).map((x) => x.title).filter((t) => t.startsWith('CSV')).join('|'));
    }

    console.log('[15] 改主密码保留笔记图片二进制');
    {
      const NEW_PASSWORD = 'new-master-password-2026';
      const dav = new WebDavClient({ url: 'http://127.0.0.1:' + PORT, user: '', pass: '', dir: 'passvault' });
      const cfgBack = await sendToSw({
        type: 'pv:config-save',
        config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: '', davDir: 'passvault' },
      });
      assert(cfgBack.ok === true, '恢复 WebDAV 配置成功');
      await sendToSw({ type: 'pv:lock' });
      const unR = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(
        unR.ok === true && unR.source === 'remote',
        '改密码前从远端解锁成功：' + JSON.stringify({ ok: unR.ok, source: unR.source, error: unR.error }),
      );
      const png3 = new Uint8Array([137, 80, 78, 71, 13, 10, 26, 10, 7, 7, 7, 7]);
      const rekeyNoteId = 'bbbbbbbb-cccc-4ddd-8eee-000000000015';
      const savedRekey = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: {
          id: rekeyNoteId,
          type: 'note',
          title: '改密码带图笔记',
          favorite: false,
          tags: [],
          fields: { content: '正文 ![](monica-image://imgrekey)' },
          entries: [],
        },
        binaries: { add: [{ name: 'img-imgrekey', data: Buffer.from(png3).toString('base64') }] },
      });
      assert(savedRekey.ok === true && savedRekey.created === true, '新建带图片笔记成功');
      const before = await dav.getKdbx();
      const rbBefore = await kdbx.readBinaries(toArrayBuffer(before.bytes), PASSWORD);
      assert(
        !!rbBefore[rekeyNoteId] && rbBefore[rekeyNoteId]['img-imgrekey'] === Buffer.from(png3).toString('base64'),
        '改密码前远端含图片二进制',
      );

      const cp = await sendToSw({ type: 'pv:change-password', oldPassword: PASSWORD, newPassword: NEW_PASSWORD });
      assert(cp.ok === true, '修改主密码成功：' + JSON.stringify(cp));
      const after = await dav.getKdbx();
      const decNew = await kdbx.decode(toArrayBuffer(after.bytes), NEW_PASSWORD);
      assert(decNew.items.some((i) => i.id === rekeyNoteId), '远端 KDBX 可用新密码解码且含笔记条目');
      const rbAfter = await kdbx.readBinaries(toArrayBuffer(after.bytes), NEW_PASSWORD);
      assert(
        !!rbAfter[rekeyNoteId] && rbAfter[rekeyNoteId]['img-imgrekey'] === Buffer.from(png3).toString('base64'),
        '改主密码后远端 KDBX 仍保留笔记图片二进制：' + JSON.stringify(Object.keys(rbAfter[rekeyNoteId] || {})),
      );
      const stNew = await sendToSw({ type: 'pv:status' });
      assert(stNew.locked === false, '改密码后仍处于解锁状态');
      await sendToSw({ type: 'pv:lock' });
      const unNew = await sendToSw({ type: 'pv:unlock', password: NEW_PASSWORD });
      assert(
        unNew.ok === true && unNew.source === 'remote',
        '可用新主密码重新从远端解锁：' + JSON.stringify({ ok: unNew.ok, source: unNew.source, error: unNew.error }),
      );
      const binsNew = await sendToSw({ type: 'pv:item-binaries', id: rekeyNoteId });
      assert(
        binsNew.ok && binsNew.binaries['img-imgrekey'] === Buffer.from(png3).toString('base64'),
        '用新主密码解锁后笔记图片二进制可读回',
      );
      const cpBack = await sendToSw({ type: 'pv:change-password', oldPassword: NEW_PASSWORD, newPassword: PASSWORD });
      assert(cpBack.ok === true, '把主密码改回原值成功：' + JSON.stringify(cpBack));
      const afterBack = await dav.getKdbx();
      const rbBack = await kdbx.readBinaries(toArrayBuffer(afterBack.bytes), PASSWORD);
      assert(
        !!rbBack[rekeyNoteId] && rbBack[rekeyNoteId]['img-imgrekey'] === Buffer.from(png3).toString('base64'),
        '改回主密码后图片二进制仍在',
      );
      await sendToSw({ type: 'pv:config-save', config: { davUrl: '', davUser: '', davDir: 'passvault' } });
    }

    console.log('[16] 全库标签（pv:tags，供编辑页关联标签面板）');
    {
      const tagNote = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: {
          id: 'bbbbbbbb-cccc-4ddd-8eee-000000000016',
          type: 'note',
          title: '标签测试笔记',
          favorite: false,
          tags: ['笔记标签', '工作'],
          fields: { content: 'x' },
          entries: [],
        },
      });
      assert(tagNote.ok === true, '新建带标签笔记成功');
      const tagsRes = await sendToSw({ type: 'pv:tags' });
      assert(tagsRes.ok === true && Array.isArray(tagsRes.tags), 'pv:tags 返回标签数组：' + JSON.stringify(tagsRes.tags));
      assert(tagsRes.tags.includes('工作') && tagsRes.tags.includes('笔记标签'), 'pv:tags 含密码与笔记条目的标签');
      assert(new Set(tagsRes.tags).size === tagsRes.tags.length, 'pv:tags 去重');
      const sorted = tagsRes.tags.slice().sort(new Intl.Collator('zh-CN').compare);
      assert(JSON.stringify(tagsRes.tags) === JSON.stringify(sorted), 'pv:tags 按中文排序');
      const delRes = await sendToSw({ type: 'pv:item-delete', id: 'bbbbbbbb-cccc-4ddd-8eee-000000000016' });
      const tagsRes2 = await sendToSw({ type: 'pv:tags' });
      assert(
        delRes.ok === true && !tagsRes2.tags.includes('笔记标签') && !tagsRes2.tags.includes('工作') && tagsRes2.tags.includes('dev'),
        '已删除条目的标签不出现在 pv:tags：' + JSON.stringify({ del: delRes.ok, changed: delRes.changed, tags: tagsRes2.tags.slice(-6) }),
      );
    }

    console.log('[16b] 换库同步：远端换成与基线无交集的新库 → 本地条目全部保留（不当作远端删除）');
    {
      const cfg16 = await sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: '', davDir: 'passvault' } });
      assert(cfg16.ok && cfg16.configured === true, '配置 WebDAV 供换库同步使用');
      const before = store.session.get('pvSession').vault.items.length;
      const cur = await dav.getKdbx();
      const fresh = {
        rev: 1,
        updatedAt: Date.now(),
        items: [
          {
            id: '99999999-aaaa-4bbb-8ccc-dddddddddddd',
            type: 'password',
            title: '远端新库条目',
            favorite: false,
            deleted: false,
            createdAt: Date.now(),
            updatedAt: Date.now(),
            tags: [],
            fields: { username: 'new', password: 'newpw' },
            entries: [],
          },
        ],
      };
      await dav.putKdbx(new Uint8Array(await kdbx.encode(fresh, PASSWORD)), { ifMatch: cur.etag });
      const s = await sendToSw({ type: 'pv:sync' });
      assert(s.ok && s.action === 'synced', '换库同步成功并上传合并结果：' + JSON.stringify(s));
      const after = await dav.getKdbx();
      const decoded = await kdbx.decode(toArrayBuffer(after.bytes), PASSWORD);
      assert(decoded.items.length === before + 1, `本地 ${before} 条全部保留 + 远端新库条目（合并后 ${decoded.items.length} 条）`);
      assert(decoded.items.some((i) => i.id === '99999999-aaaa-4bbb-8ccc-dddddddddddd'), '远端新库条目并入');
      assert(decoded.items.some((i) => i.id === '11111111-2222-4333-8444-555555555555'), '本地旧条目未被当作远端删除');
    }

    console.log('[16c] WebDAV 连接目标变化清空同步基线（与 Android setDavConfig 对齐）');
    {
      await sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: '', davDir: 'passvault' } });
      store.local.set('pvBaseHashes', { 'aaaaaaaa-0000-4000-8000-000000000001': 'hash' });
      // 只重存相同连接目标：基线保留
      await sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: '', davDir: 'passvault' } });
      assert(!!store.local.get('pvBaseHashes'), '相同连接目标保存配置保留同步基线');
      // 地址变化 → 清基线
      await sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT + '/other', davUser: '', davPass: '', davDir: 'passvault' } });
      assert(!store.local.has('pvBaseHashes'), 'WebDAV 地址变化清空同步基线');
      // 目录变化 → 清基线
      store.local.set('pvBaseHashes', { 'aaaaaaaa-0000-4000-8000-000000000001': 'hash' });
      await sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT + '/other', davUser: '', davPass: '', davDir: 'vault2' } });
      assert(!store.local.has('pvBaseHashes'), 'WebDAV 目录变化清空同步基线');
      // 账号变化 → 清基线
      store.local.set('pvBaseHashes', { 'aaaaaaaa-0000-4000-8000-000000000001': 'hash' });
      await sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT + '/other', davUser: 'alice', davPass: '', davDir: 'vault2' } });
      assert(!store.local.has('pvBaseHashes'), 'WebDAV 账号变化清空同步基线');
      // 恢复原配置供后续测试
      await sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: '', davDir: 'passvault' } });
    }

    console.log('[17] 锁定/清空本机数据清除 offscreen 缓存（主密码与附件二进制不残留）');
    {
      const cfg = await sendToSw({ type: 'pv:config-save', config: { davUrl: 'http://127.0.0.1:' + PORT, davUser: '', davPass: '', davDir: 'passvault' } });
      assert(cfg.ok && cfg.configured === true, '配置 WebDAV 供 KDBX 解码路径使用');
      const probe = async (expected) => {
        const r = await chrome.runtime.sendMessage({ target: 'offscreen', type: 'offscreen:clear' });
        assert(r && r.ok === true && r.cleared === expected, 'offscreen 缓存探针（期望 cleared=' + expected + '）：' + JSON.stringify(r));
      };
      const un1 = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(un1.ok === true, '解锁成功（走 KDBX 解码，offscreen 缓存建立）：' + JSON.stringify({ ok: un1.ok, error: un1.error }));
      await probe(true);
      const lk1 = await sendToSw({ type: 'pv:lock' });
      assert(lk1.ok === true, '锁定成功');
      await probe(false);
      const un2 = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(un2.ok === true, '重新解锁成功');
      await probe(true);
      const sv = await sendToSw({
        type: 'pv:item-save',
        isNew: true,
        item: {
          id: 'cccccccc-dddd-4eee-8fff-000000000017',
          type: 'password',
          title: 'offscreen 缓存清理测试',
          favorite: false,
          tags: [],
          fields: { username: 'u', password: 'p' },
          entries: [],
        },
      });
      assert(sv.ok === true, '保存条目成功（触发 KDBX 编码）：' + JSON.stringify({ ok: sv.ok, error: sv.error }));
      await probe(false);
      const un3 = await sendToSw({ type: 'pv:unlock', password: PASSWORD });
      assert(un3.ok === true, '再次解锁成功');
      const cl = await sendToSw({ type: 'pv:clear-local' });
      assert(cl.ok === true, '清空本机数据成功');
      await probe(false);
    }
  } finally {
    srv.kill();
  }

  console.log(`\n${failed === 0 ? '✓' : '❌'} service-worker: ${passed} 通过, ${failed} 失败`);
  process.exit(failed === 0 ? 0 : 1);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
