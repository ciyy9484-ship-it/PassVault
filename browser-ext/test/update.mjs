/**
 * 扩展更新检查测试（Node 环境）：
 * - 版本号解析/比较、Release 附件名解析、从 releases 里挑最新扩展 zip
 * - checkForUpdate 用本地 HTTP 服务模拟 GitHub API（成功/无更新/无 zip/HTTP 错误/网络错误）
 * 用法: node test/update.mjs
 */
import http from 'node:http';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const update = require('../src/lib/update.js');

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

function startServer(handler) {
  const server = http.createServer((req, res) => handler(req, res));
  return new Promise((resolve) => server.listen(0, '127.0.0.1', () => resolve(server)));
}

const releases = [
  {
    tag_name: 'v1.17.9',
    html_url: 'https://github.com/ciyy9484-ship-it/PassVault/releases/tag/v1.17.9',
    draft: false,
    assets: [
      { name: 'PassVault-v1.17.9.apk', browser_download_url: 'https://example.com/PassVault-v1.17.9.apk' },
      { name: 'PassVault-BrowserExt-v0.1.3.zip', browser_download_url: 'https://example.com/PassVault-BrowserExt-v0.1.3.zip' },
    ],
  },
  {
    tag_name: 'v1.17.8',
    html_url: 'https://github.com/ciyy9484-ship-it/PassVault/releases/tag/v1.17.8',
    draft: false,
    assets: [
      { name: 'PassVault-v1.17.8.apk', browser_download_url: 'https://example.com/PassVault-v1.17.8.apk' },
      { name: 'PassVault-BrowserExt-v0.1.2.zip', browser_download_url: 'https://example.com/PassVault-BrowserExt-v0.1.2.zip' },
    ],
  },
  {
    tag_name: 'v9.9.9-draft',
    draft: true,
    assets: [{ name: 'PassVault-BrowserExt-v9.9.9.zip', browser_download_url: 'https://example.com/draft.zip' }],
  },
];

async function main() {
  console.log('[1] 版本号解析与比较');
  assert(JSON.stringify(update.parseVersion('0.1.2')) === '[0,1,2]', 'parseVersion(0.1.2)');
  assert(JSON.stringify(update.parseVersion('v1.17.9')) === '[1,17,9]', 'parseVersion(v1.17.9)');
  assert(update.parseVersion('abc') === null && update.parseVersion('') === null, '非法版本号返回 null');
  assert(update.compareVersions('0.1.2', '0.1.1') === 1, '0.1.2 > 0.1.1');
  assert(update.compareVersions('0.1.1', '0.1.2') === -1, '0.1.1 < 0.1.2');
  assert(update.compareVersions('0.1.2', '0.1.2') === 0, '0.1.2 == 0.1.2');
  assert(update.compareVersions('0.10.0', '0.9.9') === 1, '按数字比较 0.10.0 > 0.9.9（不是字符串比较）');
  assert(update.compareVersions('1.0.0', '0.99.99') === 1, '1.0.0 > 0.99.99');
  assert(update.compareVersions('bad', '0.1.0') === 0, '无法解析按相等处理');

  console.log('[2] Release 附件名解析');
  assert(update.assetVersion('PassVault-BrowserExt-v0.1.2.zip') === '0.1.2', '解析 PassVault-BrowserExt-v0.1.2.zip');
  assert(update.assetVersion('PassVault-BrowserExt-v1.17.9.zip') === '1.17.9', '解析三段版本号');
  assert(update.assetVersion('PassVault-v1.17.9.apk') === null, 'APK 不是扩展包');
  assert(update.assetVersion('PassVault-BrowserExt-v0.1.zip') === null, '两段版本号不识别');
  assert(update.assetVersion(null) === null, 'null 安全');

  console.log('[3] 从 releases 里挑最新扩展 zip');
  const picked = update.pickLatestExtension(releases);
  assert(
    picked && picked.version === '0.1.3' && picked.url === 'https://example.com/PassVault-BrowserExt-v0.1.3.zip' && picked.releaseTag === 'v1.17.9',
    '挑出最大版本 0.1.3，忽略 APK 与 draft 的 9.9.9：' + JSON.stringify(picked),
  );
  const picked2 = update.pickLatestExtension(releases.slice(1));
  assert(picked2 && picked2.version === '0.1.2' && picked2.releaseTag === 'v1.17.8', '没有更新 release 时挑出 0.1.2');
  assert(update.pickLatestExtension([]) === null, '空 releases 返回 null');
  assert(update.pickLatestExtension(null) === null, 'null releases 返回 null');
  assert(update.pickLatestExtension([{ draft: false, assets: [{ name: 'x.zip', browser_download_url: 'u' }] }]) === null, '没有扩展 zip 的 release 返回 null');
  assert(
    update.pickLatestExtension([{ assets: [{ name: 'PassVault-BrowserExt-v0.2.0.zip' }] }]) === null,
    '缺 browser_download_url 的附件被忽略',
  );
  const withPre = [
    ...releases,
    {
      tag_name: 'v9.9.8-rc',
      draft: false,
      prerelease: true,
      assets: [{ name: 'PassVault-BrowserExt-v9.9.8.zip', browser_download_url: 'https://example.com/rc.zip' }],
    },
  ];
  const pickedPre = update.pickLatestExtension(withPre);
  assert(pickedPre && pickedPre.version === '0.1.3', '忽略 prerelease 的 9.9.8，挑出正式版 0.1.3：' + JSON.stringify(pickedPre));

  console.log('[4] checkForUpdate（本地 mock GitHub API）');
  let mode = 'ok';
  let lastUrl = '';
  let lastHeaders = {};
  const server = await startServer((req, res) => {
    lastUrl = req.url;
    lastHeaders = req.headers;
    if (mode === 'ok') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify(releases));
    } else if (mode === 'empty') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify([{ tag_name: 'v1', assets: [] }]));
    } else {
      res.writeHead(500, { 'Content-Type': 'application/json' });
      res.end('{}');
    }
  });
  const apiUrl = 'http://127.0.0.1:' + server.address().port + '/releases?per_page=10';

  try {
    const hasUpdate = await update.checkForUpdate({ current: '0.1.2', apiUrl });
    assert(hasUpdate.ok === true && hasUpdate.hasUpdate === true && hasUpdate.latest === '0.1.3', '当前 0.1.2 → 发现 0.1.3：' + JSON.stringify(hasUpdate));
    assert(hasUpdate.current === '0.1.2' && hasUpdate.url === 'https://example.com/PassVault-BrowserExt-v0.1.3.zip', '返回当前版本与下载链接');
    assert(typeof hasUpdate.checkedAt === 'number' && hasUpdate.checkedAt > 0, '返回 checkedAt 时间戳');
    assert(lastUrl === '/releases?per_page=10' && /application\/vnd\.github\+json/.test(lastHeaders.accept || ''), '请求带 GitHub Accept 头');

    const upToDate = await update.checkForUpdate({ current: '0.1.3', apiUrl });
    assert(upToDate.ok === true && upToDate.hasUpdate === false && upToDate.latest === '0.1.3', '当前 0.1.3 → 已是最新');

    const newer = await update.checkForUpdate({ current: '0.1.0', apiUrl });
    assert(newer.ok === true && newer.hasUpdate === true && newer.latest === '0.1.3', '当前 0.1.0 → 发现 0.1.3');

    mode = 'empty';
    const noZip = await update.checkForUpdate({ current: '0.1.2', apiUrl });
    assert(noZip.ok === false && /没有找到扩展 zip/.test(noZip.error || ''), 'release 没有扩展 zip → 报错不崩溃：' + JSON.stringify(noZip));

    mode = 'error';
    const httpErr = await update.checkForUpdate({ current: '0.1.2', apiUrl });
    assert(httpErr.ok === false && /HTTP 500/.test(httpErr.error || ''), 'HTTP 500 → 报错不崩溃：' + JSON.stringify(httpErr));

    const netErr = await update.checkForUpdate({
      current: '0.1.2',
      apiUrl,
      fetch: async () => {
        throw new Error('network down');
      },
    });
    assert(netErr.ok === false && /network down/.test(netErr.error || ''), '网络异常 → 报错不崩溃');

    const badCur = await update.checkForUpdate({ current: '', apiUrl });
    assert(badCur.ok === false && /版本号/.test(badCur.error || ''), '当前版本号无效 → 报错');

    const badJson = await update.checkForUpdate({
      current: '0.1.2',
      apiUrl,
      fetch: async () => ({ ok: true, status: 200, json: async () => { throw new Error('bad json'); } }),
    });
    assert(badJson.ok === false && /bad json/.test(badJson.error || ''), '响应不是 JSON → 报错不崩溃');
  } finally {
    server.close();
  }

  console.log(`\n${failed === 0 ? '✓' : '❌'} update: ${passed} 通过, ${failed} 失败`);
  process.exit(failed === 0 ? 0 : 1);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
