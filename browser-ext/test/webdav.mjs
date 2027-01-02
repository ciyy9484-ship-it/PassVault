/**
 * WebDAV 客户端测试（对仓库自带的 tools/dav_mock_server.py 实测）：
 *  - 连接测试 / 首次新建 / 条件写入 / 412 冲突 / 不支持 MOVE 的回退
 * 用法: node test/webdav.mjs
 */
import { spawn } from 'node:child_process';
import http from 'node:http';
import { createRequire } from 'node:module';
import { mkdirSync, readFileSync, rmSync } from 'node:fs';
import path from 'node:path';

const require = createRequire(import.meta.url);
const {
  WebDavClient, DavError, validateServerUrl, parseMultistatusMeta,
  strongEtag, sameEtag, sameHttpDate, sha256Hex, friendly,
} = require('../src/lib/webdav.js');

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
  const entityXml = '<d:multistatus xmlns:d="DAV:"><d:response><d:href>/dav/passvault/passvault.kdbx</d:href>' +
    '<d:propstat><d:prop><d:getetag>&quot;v1&quot;</d:getetag><d:getlastmodified>Sun, 06 Nov 1994 08:49:37 GMT</d:getlastmodified></d:prop>' +
    '<d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response></d:multistatus>';
  assert(parseMultistatusMeta(entityXml).etag === '"v1"', 'getetag 的 &quot; 实体解码为引号');
  const listed = (href, etag) => '<D:response><D:href>' + href + '</D:href><D:propstat><D:prop><D:getetag>' + etag +
    '</D:getetag></D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>';
  const multiXml = '<D:multistatus xmlns:D="DAV:">' + listed('/dav/', '"dir"') + listed('/dav/other.kdbx', '"other"') +
    listed('http://localhost:8080/dav/%70assvault.kdbx', '"v1"') + '</D:multistatus>';
  assert(parseMultistatusMeta(multiXml, 'http://localhost:8080/dav/passvault.kdbx').etag === '"v1"',
    '多 response（忽略 Depth:0）按 href 认出请求的文件（含绝对地址与编码路径）');
  assert(parseMultistatusMeta('<D:multistatus>' + listed('/dav/', '"dir"') + listed('/dav/other.kdbx', '"other"') + '</D:multistatus>',
    'http://localhost/dav/passvault.kdbx').etag === null, '多 response 里找不到请求的文件时返回 null（不拿别人的 ETag）');
  assert(parseMultistatusMeta('<D:multistatus><D:response><D:propstat><D:prop/><D:status>HTTP/1.1 200 OK</D:status></D:propstat>' +
    '<D:propstat><D:prop><D:getetag/><D:getlastmodified/></D:prop><D:status>HTTP/1.1 404 Not Found</D:status></D:propstat></D:response></D:multistatus>').etag === null,
    '404 propstat 里的空属性不当作取到值');
  assert(parseMultistatusMeta('<?xml version="1.0"?><!DOCTYPE x [<!ENTITY e "x">]><D:multistatus><D:response/></D:multistatus>') === null,
    '带 DOCTYPE 的响应不解析');
  assert(strongEtag('W/"v1"') === null && strongEtag('w/"v1"') === null, '弱 ETag（含小写 w/）被忽略');
  assert(strongEtag('"v1"') === '"v1"' && strongEtag('b7c2f0a1d9e84c6f8a3b5d7e') === 'b7c2f0a1d9e84c6f8a3b5d7e', '带引号与裸写强 ETag 都接受');
  assert(strongEtag('*') === null && strongEtag('bad value') === null, '通配符与带空格的非法 ETag 被拒绝');
  assert(sameEtag('"v1"', 'v1') === true && sameEtag('"v1"', '"v2"') === false, 'sameEtag 忽略带引号/裸写差异');
  assert(sameHttpDate('Sun, 06 Nov 1994 08:49:37 GMT', 'Sun, 06 Nov 1994 08:49:37 GMT') === true, 'sameHttpDate 相同日期');
  assert(sameHttpDate('Sun, 06 Nov 1994 08:49:37 GMT', 'Mon, 07 Nov 1994 08:49:37 GMT') === false, 'sameHttpDate 不同秒不相等');
  assert(sameHttpDate('not a date', 'not a date') === true && sameHttpDate('x', 'y') === false, 'sameHttpDate 解析失败时退化为原文比较');
  assert(await sha256Hex(new TextEncoder().encode('abc')) === 'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad', 'sha256Hex 与标准一致');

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
    const fsNomove = await import('node:fs');
    const filesNomove = fsNomove.readdirSync(path.join(ROOT, 'passvault-nomove'));
    assert(!filesNomove.some((f) => f.startsWith('passvault.kdbx.upload-')), 'MOVE 不可用回退 PUT 后也没有残留临时上传文件：' + filesNomove.join(','));

    let err2 = null;
    try { await client2.putKdbx(fakeKdbx('a3'), { ifMatch: g1.etag }); } catch (e) { err2 = e; }
    assert(err2 instanceof DavError && err2.code === 412, 'MOVE 不可用时过期 If-Match 仍抛 412');
    const g3 = await client2.getKdbx();
    assert(new TextDecoder().decode(g3.bytes.slice(16, 18)) === 'a2', '412 后内容仍是 a2');
  } finally {
    srv2.kill();
  }

  console.log('\n[9] PROPFIND getetag 用 &quot; 实体转义（Nextcloud 风格）');
  {
    const p = 18324;
    const s = await startServer(p, { DAV_PROPFIND_ENTITY: '1' });
    await waitReachable(p);
    try {
      const c = new WebDavClient({ url: 'http://127.0.0.1:' + p, dir: 'passvault-entity' });
      await c.putKdbx(fakeKdbx('e1'), { createOnly: true });
      const g1 = await c.getKdbx();
      await c.putKdbx(fakeKdbx('e2'), { ifMatch: g1.etag });
      const g2 = await c.getKdbx();
      assert(new TextDecoder().decode(g2.bytes.slice(16, 18)) === 'e2', '实体转义的 PROPFIND 下条件写入不再误报 412');
    } finally {
      s.kill();
    }
  }

  console.log('\n[10] PROPFIND 忽略 Depth:0 返回整个目录列表');
  {
    const p = 18325;
    const s = await startServer(p, { DAV_PROPFIND_LIST_ALL: '1' });
    await waitReachable(p);
    try {
      const c = new WebDavClient({ url: 'http://127.0.0.1:' + p, dir: 'passvault-listall' });
      await c.putKdbx(fakeKdbx('l1'), { createOnly: true });
      const g1 = await c.getKdbx();
      await c.putKdbx(fakeKdbx('l2'), { ifMatch: g1.etag });
      const g2 = await c.getKdbx();
      assert(new TextDecoder().decode(g2.bytes.slice(16, 18)) === 'l2', '目录列表排在前时仍按 href 取到文件 ETag，条件写入成功');
    } finally {
      s.kill();
    }
  }

  console.log('\n[11] GET 的 ETag 裸写、PROPFIND 带引号（写法不一致）');
  {
    const p = 18326;
    const s = await startServer(p, { DAV_BARE_GET_ETAG: '1' });
    await waitReachable(p);
    try {
      const c = new WebDavClient({ url: 'http://127.0.0.1:' + p, dir: 'passvault-bare' });
      await c.putKdbx(fakeKdbx('b1'), { createOnly: true });
      const g1 = await c.getKdbx();
      assert(!!g1.etag && !g1.etag.startsWith('"'), 'GET 头裸 ETag 被接受：' + g1.etag);
      await c.putKdbx(fakeKdbx('b2'), { ifMatch: g1.etag });
      const g2 = await c.getKdbx();
      assert(new TextDecoder().decode(g2.bytes.slice(16, 18)) === 'b2', '带引号/裸写不一致时 sameEtag 归一化比较，条件写入成功');
    } finally {
      s.kill();
    }
  }

  console.log('\n[12] 无校验值服务器：替换前按内容复核');
  {
    const p = 18327;
    const s = await startServer(p, { DAV_NO_VALIDATORS: '1' });
    await waitReachable(p);
    try {
      const c = new WebDavClient({ url: 'http://127.0.0.1:' + p, dir: 'passvault-noval' });
      await c.putKdbx(fakeKdbx('n1'), { createOnly: true });
      const got = await c.getKdbx();
      assert(got.etag === null && got.lastModified === null, '无校验值服务器返回 null 校验值');
      assert(typeof got.sha256 === 'string' && got.sha256.length === 64, 'getKdbx 返回内容 sha256');
      const fs = await import('node:fs');
      const remotePath = path.join(ROOT, 'passvault-noval', 'passvault.kdbx');
      fs.writeFileSync(remotePath, fakeKdbx('other'));
      let err412 = null;
      try {
        await c.putKdbx(fakeKdbx('n2'), { expectedSha256: got.sha256 });
      } catch (e) {
        err412 = e;
      }
      assert(err412 instanceof DavError && err412.code === 412, '内容被其他设备改写后按摘要复核抛 412');
      assert(new TextDecoder().decode(fs.readFileSync(remotePath).slice(16, 21)) === 'other', '412 后远端仍是其他设备写入的内容');
      fs.writeFileSync(remotePath, got.bytes);
      await c.putKdbx(fakeKdbx('n3'), { expectedSha256: got.sha256 });
      const after = await c.getKdbx();
      assert(new TextDecoder().decode(after.bytes.slice(16, 18)) === 'n3', '内容未变时按摘要复核通过并完成替换');
    } finally {
      s.kill();
    }
  }

  console.log('\n[13] 保存提速：上传校验返回元数据、MKCOL 缓存、readPrefix');
  {
    const p = 18328;
    const s = await startServer(p, {});
    await waitReachable(p);
    const realFetch = globalThis.fetch;
    const calls = [];
    globalThis.fetch = (url, init) => {
      calls.push(String((init && init.method) || 'GET').toUpperCase());
      return realFetch(url, init);
    };
    try {
      const c = new WebDavClient({ url: 'http://127.0.0.1:' + p, dir: 'passvault-fast' });
      const m1 = await c.putKdbx(fakeKdbx('f1'), { createOnly: true });
      const g1 = await c.getKdbx();
      assert(!!m1 && !!m1.etag && sameEtag(m1.etag, g1.etag), 'createOnly 上传返回校验 GET 的 ETag：' + JSON.stringify(m1));
      const mkcolBefore = calls.filter((m) => m === 'MKCOL').length;
      const m2 = await c.putKdbx(fakeKdbx('f2'), { ifMatch: g1.etag });
      const g2 = await c.getKdbx();
      assert(!!m2 && !!m2.etag && sameEtag(m2.etag, g2.etag), '条件上传返回新 ETag：' + JSON.stringify(m2));
      assert(new TextDecoder().decode(g2.bytes.slice(16, 18)) === 'f2', '条件上传后内容为 f2');
      const mkcolAfter = calls.filter((m) => m === 'MKCOL').length;
      assert(mkcolBefore >= 1 && mkcolAfter === mkcolBefore, '已确认存在的目录不再重复 MKCOL：' + mkcolBefore + ' → ' + mkcolAfter);
      assert(calls.includes('COPY') && calls.includes('PUT') && calls.includes('MOVE'), '仍保留 COPY 备份 / PUT 临时文件 / MOVE 覆盖流程');
      const resp = await realFetch('http://127.0.0.1:' + p + '/passvault-fast/passvault.kdbx');
      const head = await c.readPrefix(resp, 8);
      assert(head.length === 8 && head[0] === 0x03 && head[1] === 0xd9, 'readPrefix 只读取文件头字节');
    } finally {
      globalThis.fetch = realFetch;
      s.kill();
    }
  }

  console.log('\n[14] 请求超时（服务器挂起不无限等）');
  {
    const startHang = (mode) => new Promise((resolve) => {
      const srv = http.createServer((req, res) => {
        if (mode === 'body') {
          res.writeHead(200, { 'Content-Type': 'application/x-kdbx' });
          res.write(Buffer.alloc(64, 1));
        }
      });
      srv.listen(0, '127.0.0.1', () => resolve({ srv, port: srv.address().port }));
    });
    const timed = async (fn) => {
      const t0 = Date.now();
      try { await fn(); return { ms: Date.now() - t0, err: null }; }
      catch (e) { return { ms: Date.now() - t0, err: e }; }
    };
    const a = await startHang('hang');
    try {
      const c = new WebDavClient({ url: 'http://127.0.0.1:' + a.port, dir: 'passvault', timeoutMs: 300 });
      const r1 = await timed(() => c.test());
      assert(r1.err && r1.err.message === '网络请求超时（PROPFIND）：300 毫秒无响应' && r1.ms < 3000,
        '服务器接受连接不响应：PROPFIND 在超时后报错不挂起（' + r1.ms + 'ms）');
      const r2 = await timed(() => c.getKdbx());
      assert(r2.err && /^网络请求超时（GET）/.test(r2.err.message) && r2.ms < 3000,
        '服务器接受连接不响应：GET 在超时后报错不挂起（' + r2.ms + 'ms）');
      const r3 = await timed(() => c.putKdbx(fakeKdbx('t1'), { createOnly: true }));
      assert(r3.err && /^网络请求超时/.test(r3.err.message) && r3.ms < 5000,
        '服务器挂起时上传路径同样超时报错（' + r3.ms + 'ms）');
    } finally {
      a.srv.closeAllConnections && a.srv.closeAllConnections();
      a.srv.close();
    }
    const b = await startHang('body');
    try {
      const c = new WebDavClient({ url: 'http://127.0.0.1:' + b.port, dir: 'passvault', timeoutMs: 300 });
      const r4 = await timed(() => c.getKdbx());
      assert(r4.err && /^网络请求超时（GET）/.test(r4.err.message) && r4.ms < 3000,
        '响应头后挂起 body：读取响应体同样超时报错（' + r4.ms + 'ms）');
    } finally {
      b.srv.closeAllConnections && b.srv.closeAllConnections();
      b.srv.close();
    }
    const d = new WebDavClient({ url: 'http://127.0.0.1:1', dir: 'passvault' });
    assert(d.timeoutMs === 60000, '默认单请求超时 60 秒（对齐 Android readTimeout）');
  }

  console.log('\n[15] 5xx / 连接中断重试一次（对齐 Android WebDavClient.execute）');
  {
    const startFlaky = (handler) => new Promise((resolve) => {
      const srv = http.createServer(handler);
      srv.listen(0, '127.0.0.1', () => resolve({ srv, port: srv.address().port }));
    });
    const stop = (s) => {
      try { s.closeAllConnections && s.closeAllConnections(); } catch (_) {}
      try { s.close(); } catch (_) {}
    };

    // 1) GET 首次 503 → 第二次 200：重试一次后成功
    let seen1 = 0;
    const s1 = await startFlaky((req, res) => {
      seen1++;
      if (seen1 === 1) { res.writeHead(503, { 'Content-Type': 'text/plain' }); res.end('busy'); return; }
      const b = fakeKdbx('retry-503');
      res.writeHead(200, { 'Content-Type': 'application/x-kdbx', 'Content-Length': String(b.length) });
      res.end(Buffer.from(b));
    });
    try {
      const c = new WebDavClient({ url: 'http://127.0.0.1:' + s1.port, dir: 'passvault' });
      const got = await c.getKdbx();
      assert(!!got && got.bytes.length === 128 && seen1 === 2, 'GET 首次 503 重试一次后成功（请求 ' + seen1 + ' 次）');
    } finally { stop(s1.srv); }

    // 2) 持续 500：重试一次后抛出完整友好文案
    let seen2 = 0;
    const s2 = await startFlaky((req, res) => {
      seen2++;
      res.writeHead(500, { 'Content-Type': 'text/plain' });
      res.end('boom');
    });
    try {
      const c = new WebDavClient({ url: 'http://127.0.0.1:' + s2.port, dir: 'passvault' });
      let err = null;
      try { await c.getKdbx(); } catch (e) { err = e; }
      assert(err && err.code === 500 && err.message === '下载失败：服务器错误（500）', '持续 500 重试一次后抛「下载失败：服务器错误（500）」：' + (err && err.message));
      assert(seen2 === 2, '持续 500 共请求 2 次（重试 1 次）：' + seen2);
    } finally { stop(s2.srv); }

    // 3) 临时文件 PUT 不重试（对齐 Android 临时 PUT retry=false）
    let seen3 = 0;
    const s3 = await startFlaky((req, res) => {
      seen3++;
      res.writeHead(500, { 'Content-Type': 'text/plain' });
      res.end('boom');
    });
    try {
      const c = new WebDavClient({ url: 'http://127.0.0.1:' + s3.port, dir: 'passvault' });
      let err = null;
      try { await c.putBytes('http://127.0.0.1:' + s3.port + '/passvault/tmp', fakeKdbx('tmp'), null, '上传临时文件'); } catch (e) { err = e; }
      assert(err && err.message === '上传临时文件失败：服务器错误（500）', '临时文件 PUT 500 文案：' + (err && err.message));
      assert(seen3 === 1, '临时文件 PUT 不重试（请求 ' + seen3 + ' 次）');
    } finally { stop(s3.srv); }

    // 4) 连接中断：重试一次后成功
    let seen4 = 0;
    const s4 = await startFlaky((req, res) => {
      seen4++;
      if (seen4 === 1) { req.socket.destroy(); return; }
      const b = fakeKdbx('retry-drop');
      res.writeHead(200, { 'Content-Type': 'application/x-kdbx', 'Content-Length': String(b.length) });
      res.end(Buffer.from(b));
    });
    try {
      const c = new WebDavClient({ url: 'http://127.0.0.1:' + s4.port, dir: 'passvault' });
      const got = await c.getKdbx();
      assert(!!got && got.bytes.length === 128 && seen4 === 2, '连接中断重试一次后成功（请求 ' + seen4 + ' 次）');
    } finally { stop(s4.srv); }
  }

  // 共享向量（Android WebDavClientTest 同读）：WebDAV 错误文案两端一致（无 action 后空格；临时文件上传用「上传临时文件」）
  {
    const errCases = JSON.parse(readFileSync(path.join(REPO, 'android/app/src/test/resources/interop/dav-error-cases.json'), 'utf8'));
    assert(Array.isArray(errCases) && errCases.length >= 12, 'dav-error 共享向量条数：' + errCases.length);
    for (const c of errCases) {
      assert(friendly(c.code, c.action) === c.message, 'dav-error 共享 ' + c.code + ' ' + c.action + ' => ' + friendly(c.code, c.action));
    }
  }

  // 共享向量（Android UrlPolicyTest / DavConfigTest 同读）：服务器地址与 DAV 配置空白口径两端一致
  {
    const urlCases = JSON.parse(readFileSync(path.join(REPO, 'android/app/src/test/resources/interop/url-cases.json'), 'utf8'));
    assert(Array.isArray(urlCases) && urlCases.length >= 35, 'url-cases 共享向量条数：' + urlCases.length);
    for (const c of urlCases) {
      const err = validateServerUrl(c.raw);
      assert(err === c.error, 'url 共享 ' + c.name + ' error => ' + JSON.stringify(err));
      if (c.error === null) {
        const got = new WebDavClient({ url: c.raw, dir: 'passvault' }).base();
        assert(got === c.normalize, 'url 共享 ' + c.name + ' normalize => ' + JSON.stringify(got));
      }
    }
    const davCases = JSON.parse(readFileSync(path.join(REPO, 'android/app/src/test/resources/interop/dav-cases.json'), 'utf8'));
    assert(Array.isArray(davCases) && davCases.length >= 10, 'dav-cases 共享向量条数：' + davCases.length);
    for (const c of davCases) {
      const cl = new WebDavClient({ url: c.url, user: c.user, pass: 'p', dir: c.dir });
      const got = { url: cl.cfg.url, user: cl.cfg.user, dir: cl.cfg.dir };
      assert(JSON.stringify(got) === JSON.stringify(c.expect), 'dav 共享 ' + c.name + ' => ' + JSON.stringify(got));
    }
  }

  console.log('');
  console.log('[15] 上传后回读校验（共享向量 upload-verify-cases，Android WebDavClientTest 同读）');
  {
    const verifyCases = JSON.parse(readFileSync(path.join(REPO, 'android/app/src/test/resources/interop/upload-verify-cases.json'), 'utf8'));
    assert(Array.isArray(verifyCases.cases) && verifyCases.cases.length >= 11, 'upload-verify 共享向量条数：' + (verifyCases.cases && verifyCases.cases.length));
    let curBytes = null;
    const srv = http.createServer((req, res) => {
      const m = req.method;
      if (m === 'MKCOL') { res.writeHead(405); res.end(); return; }
      if (m === 'COPY' || m === 'PUT' || m === 'DELETE') { res.writeHead(201); res.end(); return; }
      if (m === 'MOVE') { res.writeHead(204); res.end(); return; }
      if (m === 'PROPFIND') {
        res.writeHead(207, { 'Content-Type': 'application/xml' });
        res.end('<?xml version="1.0"?><D:multistatus xmlns:D="DAV:"><D:response><D:href>/dav/passvault.kdbx</D:href><D:propstat><D:prop></D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response></D:multistatus>');
        return;
      }
      if (m === 'GET') { res.writeHead(200, { 'Content-Type': 'application/octet-stream' }); res.end(Buffer.from(curBytes)); return; }
      res.writeHead(404); res.end();
    });
    await new Promise((resolve) => srv.listen(0, '127.0.0.1', resolve));
    const port = srv.address().port;
    try {
      const c = new WebDavClient({ url: 'http://127.0.0.1:' + port, dir: 'dav' });
      for (const tc of verifyCases.cases) {
        curBytes = Uint8Array.from(Buffer.from(tc.hex, 'hex'));
        let got;
        try {
          await c.putKdbx(fakeKdbx('v'), {});
          got = 'pass';
        } catch (e) {
          got = /上传后校验失败/.test(String(e && e.message)) ? 'fail' : 'error:' + (e && e.message);
        }
        assert(got === tc.expect, 'upload-verify 共享 ' + tc.name + ' => ' + got);
      }
    } finally {
      srv.close();
    }
  }

  console.log('\n全部 WebDAV 测试通过 ✅');
}

main().catch((e) => {
  console.error('\n❌ ' + e.message);
  console.error(e.stack);
  process.exit(1);
});
