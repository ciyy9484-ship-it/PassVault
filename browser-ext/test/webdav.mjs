/**
 * WebDAV 客户端测试（对仓库自带的 tools/dav_mock_server.py 实测）：
 *  - 连接测试 / 首次新建 / 条件写入 / 412 冲突 / 不支持 MOVE 的回退
 * 用法: node test/webdav.mjs
 */
import { spawn } from 'node:child_process';
import { createRequire } from 'node:module';
import { mkdirSync, rmSync } from 'node:fs';
import path from 'node:path';

const require = createRequire(import.meta.url);
const { WebDavClient, DavError, validateServerUrl, parseMultistatusMeta } = require('../src/lib/webdav.js');

const REPO = path.resolve('..', 'PassVault-v1.14.2');
const SERVER = path.join(REPO, 'tools', 'dav_mock_server.py');
const ROOT = path.resolve('test/tmp/davroot');

function assert(cond, msg) {
  if (!cond) throw new Error('断言失败: ' + msg);
  console.log('  ✓ ' + msg);
}

function startServer(port, env) {
  const child = spawn('python', ['-I', SERVER, String(port), ROOT], {
    env: { ...process.env, ...env },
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

/** 一个自造的最小 KDBX 头（≥64 字节），只为过 isKdbx 校验 */
function fakeKdbx(tag) {
  const b = new Uint8Array(128);
  b.set([0x03, 0xd9, 0xa2, 0x9a], 0); // KDBX 魔数
  const t = new TextEncoder().encode(tag);
  b.set(t, 16);
  return b;
}

async function main() {
  rmSync(ROOT, { recursive: true, force: true });
  mkdirSync(ROOT, { recursive: true });

  // ---- 单元：地址策略 ----
  console.log('[0] 地址策略');
  assert(validateServerUrl('https://dav.jianguoyun.com/dav/') === null, 'https 地址通过');
  assert(validateServerUrl('http://127.0.0.1:18322') === null, '本机回环 http 通过');
  assert(!!validateServerUrl('http://dav.example.com'), '公网 http 被拒绝');
  assert(!!validateServerUrl(''), '空地址被拒绝');
  assert(parseMultistatusMeta('<D:multistatus><D:response><D:getetag>"abc"</D:getetag></D:response></D:multistatus>').etag === '"abc"', 'multistatus 解析 ETag');

  const port = 18322;
  const srv = await startServer(port, {});
  await waitReachable(port);

  try {
    const client = new WebDavClient({
      url: 'http://127.0.0.1:' + port,
      user: 'u',
      pass: 'p',
      dir: 'passvault',
    });

    console.log('\n[1] 连接测试 + 空远端');
    await client.test();
    assert(true, 'PROPFIND 目录可通（目录尚不存在时 404 也算可达）');
    const empty = await client.getKdbx();
    assert(empty === null, '远端没有 passvault.kdbx 时返回 null');

    console.log('\n[2] 首次新建（createOnly）');
    const v1 = fakeKdbx('v1');
    await client.putKdbx(v1, { createOnly: true });
    const got1 = await client.getKdbx();
    assert(got1 && got1.bytes.length === 128, '新建后读回字节长度正确');
    assert(got1.bytes[0] === 0x03 && got1.bytes[1] === 0xd9, '文件头是 KDBX 魔数');
    assert(!!got1.etag, '读到强 ETag: ' + got1.etag);
    assert(!!got1.lastModified, '读到 Last-Modified: ' + got1.lastModified);

    console.log('\n[3] createOnly 已存在 → 412');
    let err = null;
    try { await client.putKdbx(fakeKdbx('dup'), { createOnly: true }); } catch (e) { err = e; }
    assert(err instanceof DavError && err.code === 412, 'createOnly 在文件存在时抛 412');

    console.log('\n[4] 带 If-Match 的条件写入');
    const v2 = fakeKdbx('v2');
    await client.putKdbx(v2, { ifMatch: got1.etag });
    const got2 = await client.getKdbx();
    assert(new TextDecoder().decode(got2.bytes.slice(16, 18)) === 'v2', '条件写入后内容变为 v2');
    assert(got2.etag !== got1.etag, 'ETag 随内容变化');

    console.log('\n[5] 过期 If-Match → 412（不覆盖）');
    err = null;
    try { await client.putKdbx(fakeKdbx('v3'), { ifMatch: got1.etag }); } catch (e) { err = e; }
    assert(err instanceof DavError && err.code === 412, '用旧 ETag 写入抛 412');
    const still = await client.getKdbx();
    assert(new TextDecoder().decode(still.bytes.slice(16, 18)) === 'v2', '412 后远端内容未被覆盖');

    console.log('\n[6] 不带条件头也能写（服务器无并发）');
    await client.putKdbx(fakeKdbx('v4'), {});
    const got4 = await client.getKdbx();
    assert(new TextDecoder().decode(got4.bytes.slice(16, 18)) === 'v4', '无条件写入成功');

    console.log('\n[7] .bak 备份生成 + 临时文件清理');
    const fs = await import('node:fs');
    const files = fs.readdirSync(path.join(ROOT, 'passvault'));
    assert(files.includes('passvault.kdbx.bak'), '存在 passvault.kdbx.bak 备份');
    assert(!files.some((f) => f.startsWith('passvault.kdbx.upload-')), '没有残留的临时上传文件');
  } finally {
    srv.kill();
  }

  console.log('\n[8] 不支持 MOVE 的服务器 → 回退直接条件 PUT');
  const port2 = 18323;
  const srv2 = await startServer(port2, { DAV_NO_MOVE: '1' });
  await waitReachable(port2);
  try {
    const client2 = new WebDavClient({ url: 'http://127.0.0.1:' + port2, dir: 'passvault-nomove' });
    await client2.putKdbx(fakeKdbx('a1'), { createOnly: true });
    const g1 = await client2.getKdbx();
    await client2.putKdbx(fakeKdbx('a2'), { ifMatch: g1.etag });
    const g2 = await client2.getKdbx();
    assert(new TextDecoder().decode(g2.bytes.slice(16, 18)) === 'a2', 'MOVE 不可用时回退条件 PUT 成功');

    let err2 = null;
    try { await client2.putKdbx(fakeKdbx('a3'), { ifMatch: g1.etag }); } catch (e) { err2 = e; }
    assert(err2 instanceof DavError && err2.code === 412, 'MOVE 不可用时过期 If-Match 仍抛 412');
    const g3 = await client2.getKdbx();
    assert(new TextDecoder().decode(g3.bytes.slice(16, 18)) === 'a2', '412 后内容仍是 a2');
  } finally {
    srv2.kill();
  }

  console.log('\n全部 WebDAV 测试通过 ✅');
}

main().catch((e) => {
  console.error('\n❌ ' + e.message);
  console.error(e.stack);
  process.exit(1);
});
