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
import { mkdirSync, rmSync } from 'node:fs';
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
      for (const [k, v] of Object.entries(obj)) map.set(k, v);
    },
    async remove(keys) {
      for (const k of Array.isArray(keys) ? keys : [keys]) map.delete(k);
    },
  };
}

const listeners = [];
globalThis.chrome = {
  storage: { local: makeArea(store.local), session: makeArea(store.session) },
  runtime: {
    lastError: undefined,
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

    const imp2 = await sendToSw({
      type: 'pv:import-local',
      format: 'kdbx',
      data: Buffer.from(kdbxBytes).toString('base64'),
      password: PASSWORD,
    });
    assert(imp2.ok && imp2.count === 2, '.kdbx 导入并解锁');

    console.log('[6] 跨页面待保存暂存');
    const pendingPayload = { origin: 'https://pending.example.com', username: 'dave', password: 'p1' };
    await sendToSw({ type: 'pv:pending-save', payload: pendingPayload });
    const got = await sendToSw({ type: 'pv:get-pending-save' });
    assert(got.ok && got.pending && got.pending.username === 'dave', '暂存待保存登录可读回');
    await sendToSw({ type: 'pv:clear-pending-save' });
    const cleared = await sendToSw({ type: 'pv:get-pending-save' });
    assert(cleared.ok && cleared.pending === null, '清除后待保存为空');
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
