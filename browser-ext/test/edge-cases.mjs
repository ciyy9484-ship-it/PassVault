/**
 * 边界 / 安全探索测试：纯函数模块的异常输入、极端值与注入场景（自动找 bug 用）。
 * 用法: node test/edge-cases.mjs
 */
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const md = require('../src/lib/markdown.js');
const totp = require('../src/lib/totp.js');
const types = require('../src/lib/types.js');
const pwgen = require('../src/lib/pwgen.js');
const interop = require('../src/lib/interop.js');
const fields = require('../src/lib/fields.js');
const match = require('../src/lib/match.js');
const audit = require('../src/lib/audit.js');
const pvlt = require('../src/lib/pvlt.js');
const vaultops = require('../src/lib/vaultops.js');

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
function noThrow(fn, msg) {
  try {
    const v = fn();
    assert(true, msg);
    return v;
  } catch (e) {
    assert(false, msg + '：' + ((e && e.message) || e));
    return undefined;
  }
}
function throws(fn, msg) {
  try {
    fn();
    assert(false, msg + '（没有抛错）');
  } catch (_) {
    assert(true, msg);
  }
}
async function rejects(promise, msg) {
  try {
    await promise;
    assert(false, msg + '（没有失败）');
  } catch (_) {
    assert(true, msg);
  }
}

async function main() {
  console.log('[1] Markdown 安全渲染边界');
  assert(md.render(null) === '' && md.render(undefined) === '' && md.render('') === '', 'render(null/undefined/空) 返回空串');
  assert(!md.render('<script>alert(1)</script>').includes('<script'), 'render 转义 <script> 标签');
  assert(!md.render('<img src=x onerror=alert(1)>').includes('<img'), 'render 不生成未转义的 <img>');
  const jsLink = md.render('[x](javascript:alert(1))');
  assert(!jsLink.includes('<a ') && !jsLink.includes('href='), 'render 不生成 javascript: 链接');
  const q = md.render('[x](https://example.com/" onmouseover="alert(1))');
  assert(!q.includes('onmouseover="alert'), '链接 URL 里的引号被转义');
  const img = md.render('![](monica-image://abc"><svg>)');
  assert(!img.includes('<svg') && img.includes('data-img-id="abc&quot;&gt;&lt;svg&gt;"'), '图片 id 保留原值并 HTML 转义（不注入标签）');
  assert(md.render('![](monica-image://img.1)').includes('data-img-id="img.1"'), '图片 id 含点号保留（与 KDBX 二进制 img-img.1 匹配）');
  const img2 = md.render('![](monica-image://abc"><svg onload=alert(1)>)');
  assert(!img2.includes('<svg') && img2.includes('&lt;svg'), '带空格的畸形图片引用被整体转义');
  assert(md.render('![](monica-image://ok_1-A)').includes('data-img-id="ok_1-A"'), '合法图片 id 正常渲染');
  assert(!md.render('# <b>t</b>').includes('<b>'), '标题里的 HTML 被转义');
  const code = md.render('```\n<script>x</script>\n```');
  assert(code.includes('&lt;script&gt;') && !code.includes('<script>'), '代码块里的 HTML 被转义');
  const big = md.render('a'.repeat(100000));
  assert(typeof big === 'string' && big.length > 0, '10 万字符输入不抛错');
  const t0 = Date.now();
  const brackets = md.render('['.repeat(1000000));
  const ms = Date.now() - t0;
  assert(typeof brackets === 'string' && ms < 1000, '100 万个 [ 的 1MB 输入线性完成（无 ReDoS）：' + ms + 'ms');
  const linkOk = md.render('见 [官网](https://example.com/a?b=1) 和 ![图](monica-image://img_1)');
  assert(
    linkOk.includes('<a href="https://example.com/a?b=1"') && linkOk.includes('data-img-id="img_1"'),
    '正常链接与图片引用渲染不受影响',
  );
  assert(md.plain(null) === '' && md.plain('**bold** [link](https://x)').includes('bold link'), 'plain 处理空值与标记');

  console.log('[2] 密码生成器边界');
  assert(pwgen.gen(16).length === 16, 'gen(16) 长度 16');
  assert(pwgen.gen(1).length === 1, 'gen(1) 长度 1');
  assert(pwgen.gen(0).length === 16, 'gen(0) 回退默认 16 位');
  assert(pwgen.gen(NaN).length === 16, 'gen(NaN) 回退默认 16 位');
  assert(pwgen.gen(-5).length === 1, 'gen(-5) 下限 1 位');
  assert(pwgen.gen(1000).length === 256, 'gen(1000) 上限 256 位');
  const upperOnly = pwgen.gen(20, { upper: true, lower: false, digits: false, symbols: false });
  assert(/^[A-HJ-NP-Z]+$/.test(upperOnly), '仅大写模式只含非易混大写字母：' + upperOnly);
  const symOnly = pwgen.gen(4, { upper: false, lower: false, digits: false, symbols: true });
  assert([...symOnly].every((c) => pwgen.SYMBOLS.includes(c)), '仅符号模式只含符号');
  assert(!/[IOlo01]/.test(pwgen.gen(300)), '默认排除易混字符 I/O/l/o/0/1');
  assert(pwgen.gen(16) !== pwgen.gen(16), '两次生成结果不同');
  // 共享跨端密码生成器长度样本（Android PwGenTest 读同一份）：gen(len) 边界两端一致
  {
    const fs = require('node:fs');
    const path = require('node:path');
    const candidates = [
      path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/pwgen-cases.json'),
      path.resolve('android/app/src/test/resources/interop/pwgen-cases.json'),
    ];
    const samplePath = candidates.find((p) => fs.existsSync(p));
    assert(!!samplePath, '找到共享密码生成器长度样本 pwgen-cases.json');
    if (samplePath) {
      const raw = JSON.parse(fs.readFileSync(samplePath, 'utf8'));
      for (const c of raw) {
        const got = pwgen.gen(c.len).length;
        assert(got === c.expect, '共享样本 gen(' + c.len + ') 长度 === ' + c.expect + '：' + got);
      }
    }
  }
  // 共享跨端自定义字段校验向量（Android EntriesValidateTest 读同一份）
  {
    const fs = require('node:fs');
    const path = require('node:path');
    const candidates = [
      path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/entries-validate-cases.json'),
      path.resolve('android/app/src/test/resources/interop/entries-validate-cases.json'),
    ];
    const samplePath = candidates.find((p) => fs.existsSync(p));
    assert(!!samplePath, '找到共享自定义字段校验向量 entries-validate-cases.json');
    if (samplePath) {
      const raw = JSON.parse(fs.readFileSync(samplePath, 'utf8'));
      for (const c of raw) {
        assert(types.validateEntries(c.entries) === c.error, '共享样本 validateEntries ' + c.name + ' → ' + c.error);
      }
    }
  }
  // 共享跨端删除确认标题截断向量（Android DialogTitleTest 读同一份）
  {
    const fs = require('node:fs');
    const path = require('node:path');
    const candidates = [
      path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/dialog-title-cases.json'),
      path.resolve('android/app/src/test/resources/interop/dialog-title-cases.json'),
    ];
    const samplePath = candidates.find((p) => fs.existsSync(p));
    assert(!!samplePath, '找到共享删除确认标题向量 dialog-title-cases.json');
    if (samplePath) {
      const raw = JSON.parse(fs.readFileSync(samplePath, 'utf8'));
      for (const c of raw) {
        assert(types.dialogTitle(c.raw) === c.expect, '共享样本 dialogTitle ' + JSON.stringify(c.raw).slice(0, 16) + ' 截断一致');
      }
    }
  }
  // 共享跨端自动填充值判空向量（Android AutofillLogicTest 读同一份）
  {
    const fs = require('node:fs');
    const path = require('node:path');
    const candidates = [
      path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/fill-value-cases.json'),
      path.resolve('android/app/src/test/resources/interop/fill-value-cases.json'),
    ];
    const samplePath = candidates.find((p) => fs.existsSync(p));
    assert(!!samplePath, '找到共享填充值判空向量 fill-value-cases.json');
    if (samplePath) {
      const raw = JSON.parse(fs.readFileSync(samplePath, 'utf8'));
      assert(raw.length >= 12, '共享填充值向量至少 12 条：' + raw.length);
      for (const c of raw) {
        assert(fields.fillValue(c.username) === c.expect.username, '共享样本 fillValue username ' + c.name + ' → ' + JSON.stringify(c.expect.username));
        assert(fields.fillValue(c.password) === c.expect.password, '共享样本 fillValue password ' + c.name + ' → ' + JSON.stringify(c.expect.password));
        assert(fields.fillValue(c.otpCode) === c.expect.otp, '共享样本 fillValue otp ' + c.name + ' → ' + JSON.stringify(c.expect.otp));
      }
      assert(fields.fillValue(null) === null && fields.fillValue(undefined) === null, 'fillValue null/undefined → null');
    }
  }
  // 共享跨端详情显示截断向量（Android DetailDisplayTest 读同一份）
  {
    const fs = require('node:fs');
    const path = require('node:path');
    const candidates = [
      path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/detail-display-cases.json'),
      path.resolve('android/app/src/test/resources/interop/detail-display-cases.json'),
    ];
    const samplePath = candidates.find((p) => fs.existsSync(p));
    assert(!!samplePath, '找到共享详情显示截断向量 detail-display-cases.json');
    if (samplePath) {
      const raw = JSON.parse(fs.readFileSync(samplePath, 'utf8'));
      for (const c of raw) {
        const got = types.detailDisplay(c.value);
        assert(got === c.expect, '共享样本 detailDisplay ' + c.name + ' 一致（长度 ' + Array.from(got).length + '）');
      }
      assert(types.DETAIL_MAX_CHARS === 2000, 'DETAIL_MAX_CHARS === 2000');
      assert(types.detailDisplay(null) === '' && types.detailDisplay(undefined) === '', 'detailDisplay null/undefined → 空串');
    }
  }
  // 共享跨端 Bitwarden JSON 导出向量（Android BwExportTest 读同一份）
  {
    const fs = require('node:fs');
    const path = require('node:path');
    const candidates = [
      path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/bw-export-cases.json'),
      path.resolve('android/app/src/test/resources/interop/bw-export-cases.json'),
    ];
    const samplePath = candidates.find((p) => fs.existsSync(p));
    assert(!!samplePath, '找到共享 Bitwarden 导出向量 bw-export-cases.json');
    if (samplePath) {
      const raw = JSON.parse(fs.readFileSync(samplePath, 'utf8'));
      for (const c of raw) {
        const vault = { app: 'passvault', format: 1, rev: 1, updatedAt: 1, items: c.items.map((it) => Object.assign({ entries: [] }, it)) };
        const out = JSON.parse(interop.exportBitwardenJson(vault));
        assert(JSON.stringify(out.folders) === JSON.stringify(c.folders), '共享导出样本 ' + c.name + ' folders 一致');
        const byId = new Map(out.items.map((it) => [it.id, it]));
        for (const e of c.expect) {
          const oi = byId.get(e.id);
          assert(
            !!oi && (oi.folderId ?? null) === (e.folderId ?? null) && (oi.creationDate ?? null) === (e.creationDate ?? null) && (oi.revisionDate ?? null) === (e.revisionDate ?? null),
            '共享导出样本 ' + c.name + ' ' + e.id + ' folderId/时间戳一致',
          );
        }
      }
    }
  }
  const all = pwgen.gen(32, { symbols: true });
  assert(
    /[A-Z]/.test(all) && /[a-z]/.test(all) && /[0-9]/.test(all) && [...all].some((c) => pwgen.SYMBOLS.includes(c)),
    '大小写+数字+符号每类至少一个',
  );

  console.log('[3] 导入导出往返与畸形输入');
  const vault = {
    items: [
      {
        id: 'x1',
        type: 'password',
        title: '测试, "引号" 🎉',
        favorite: true,
        tags: ['工作'],
        fields: { username: 'user,with,comma', password: 'p"a\nss', url: 'https://example.com/a?b=1&c=2', notes: '第一行\n第二行, "x"' },
        entries: [],
      },
    ],
  };
  const csv = interop.exportCsv(vault);
  const backCsv = interop.importCsv(csv);
  assert(backCsv.length === 1 && backCsv[0].title === '测试, "引号" 🎉', 'CSV 往返：标题含逗号/引号/emoji 不丢');
  assert(backCsv[0].fields.username === 'user,with,comma' && backCsv[0].fields.password === 'p"a\nss', 'CSV 往返：账号/密码含逗号引号换行不丢');
  assert(backCsv[0].fields.url === 'https://example.com/a?b=1&c=2', 'CSV 往返：网址 query 不丢');
  assert(backCsv[0].fields.notes === '第一行\n第二行, "x"', 'CSV 往返：备注多行不丢');
  const json = interop.exportBitwardenJson(vault);
  const backJson = interop.importBitwardenJson(json);
  assert(backJson.items.length === 1 && backJson.items[0].title === '测试, "引号" 🎉', 'Bitwarden JSON 往返：标题不丢');
  assert(backJson.items[0].fields.username === 'user,with,comma' && backJson.items[0].fields.password === 'p"a\nss', 'Bitwarden JSON 往返：账号/密码不丢');
  assert(interop.importCsv('').length === 0 && interop.importCsv('name,url\n').length === 0, '空 CSV / 只有表头返回空数组');
  throws(() => interop.importBitwardenJson('not json'), '畸形 JSON 抛错（由导入流程捕获）');
  noThrow(() => interop.parseCsv('a,"unclosed\nb,c'), 'parseCsv 未闭合引号不抛错');
  noThrow(() => interop.looksLikeJson(null), 'looksLikeJson(null) 不抛错');
  noThrow(() => interop.looksLikeCsv(undefined), 'looksLikeCsv(undefined) 不抛错');
  let csvLines = 'name,url,login_username,login_password\n';
  for (let i = 0; i < 1000; i++) csvLines += 'item' + i + ',https://e.com/' + i + ',u' + i + ',p' + i + '\n';
  const many = interop.importCsv(csvLines);
  assert(many.length === 1000, '1000 行 CSV 全部导入：' + many.length);
  const blankCsv = [
    'folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp',
    ',0,login,blank-user, ,,,https://example.com/login,   ,secret123,',
    ',0,login,blank-password,,, ,https://example.com/2,,   ,',
  ].join('\n') + '\n';
  const blankItems = interop.importCsv(blankCsv);
  assert(blankItems.length === 2, '空白字段 CSV 导入 2 条');
  assert(JSON.stringify(blankItems[0].fields) === JSON.stringify({ url: 'https://example.com/login', password: 'secret123' }), '空白 username 字段被删除（与 Android 一致）');
  assert(JSON.stringify(blankItems[1].fields) === JSON.stringify({ url: 'https://example.com/2' }), '空白 password 字段被删除（与 Android 一致）');

  const bareQuoteCsv = [
    'folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp',
    ',x,login,a"b,,,0,,u,p,',
    ',y,login,second,,,0,,u2,p2,',
  ].join('\n') + '\n';
  const bareQuoteItems = interop.importCsv(bareQuoteCsv);
  assert(bareQuoteItems.length === 2, '未加引号字段里的裸引号不吞后续行：2 条（实际 ' + bareQuoteItems.length + '）');
  assert(bareQuoteItems[0].title === 'a"b' && bareQuoteItems[1].title === 'second', '裸引号按字面保留：' + JSON.stringify(bareQuoteItems.map((i) => i.title)));
  const crVault = { items: [{ id: 'cr', type: 'password', title: 'a\rb', favorite: false, tags: [], deleted: false, createdAt: 0, updatedAt: 0, fields: { username: 'u', password: 'p' }, entries: [] }] };
  const crCsv = interop.exportCsv(crVault);
  assert(!crCsv.includes('\r'), '导出 CSV 不含裸 \\r');
  const crBack = interop.importCsv(crCsv);
  assert(crBack.length === 1 && crBack[0].title === 'a\nb', '标题裸 \\r 归一为 \\n 后往返仍 1 条：' + JSON.stringify(crBack.map((i) => i.title)));
  const isoItem = (c) => interop.importBitwardenJson(JSON.stringify({ encrypted: false, folders: [], items: [{ id: 't', type: 1, name: 'n', creationDate: c, revisionDate: c, login: { username: 'u' } }] })).items[0];
  assert(isoItem('2024-01-01T00:00:00.000Z').createdAt === 1704067200000, 'ISO UTC 时间戳解析');
  assert(isoItem('2024-01-01T00:00:00+08:00').createdAt === 1704038400000, 'ISO +08:00 时间戳解析');
  assert(isoItem('2024-01-01T00:00:00+0800').createdAt === 0, 'ISO +0800 不解析（java.time 只收 +HH:MM / +HH，与 Android 一致）');
  assert(isoItem('2024-01-01T00:00:00+08').createdAt === 1704038400000, 'ISO +08 时间戳解析（与 Android 一致）');
  assert(isoItem('2024-01-01T00:00Z').createdAt === 1704067200000, 'ISO 无秒时间戳解析');
  assert(isoItem('2024-01-01T00:00:00.123456789Z').createdAt === 1704067200123, 'ISO 纳秒截断到毫秒');
  assert(isoItem('2024-01-01T00:00:00+18:00').createdAt === 1704002400000, '+18:00 边界时间戳解析');
  assert(isoItem('2024-01-01T00:00:00+18').createdAt === 1704002400000, '+18 边界时间戳解析');
  assert(isoItem('2024-01-01T00:00:00-18:00').createdAt === 1704132000000, '-18:00 边界时间戳解析');
  assert(isoItem('2024-01-01t00:00:00z').createdAt === 1704067200000, '小写 t/z 解析（java.time 不区分大小写）');
  assert(isoItem('2024-01-01T24:00:00Z').createdAt === 1704153600000 && isoItem('2024-01-01T24:00:00.000Z').createdAt === 1704153600000 && isoItem('2024-01-01T24:00:00+08:00').createdAt === 1704124800000, '24:00:00 视为次日 00:00（与 java.time 一致）');
  assert(isoItem('2024-01-01T24:00Z').createdAt === 0 && isoItem('2024-01-01T24:00+08:00').createdAt === 0 && isoItem('2024-01-01T24:00:00.123Z').createdAt === 0, '24:00 无秒/带非零小数不解析（与 java.time 一致）');
  assert(isoItem('1970-01-01T00:00:00Z').createdAt === 0 && isoItem('1969-12-31T00:00:00Z').createdAt === -86400000, '1970 前后毫秒值（与 Android 一致）');
  assert(isoItem('2024-01-01T00:00:00').createdAt === 0, '无时区时间戳不解析（与 Android 一致，不随本机时区漂移）');
  assert(isoItem('2024-01-01').createdAt === 0, '仅日期不解析（与 Android 一致）');
  assert(isoItem('2024/01/01').createdAt === 0 && isoItem('Dec 31, 2024').createdAt === 0, '非 ISO 时间不解析（与 Android 一致）');
  assert(isoItem('2024-02-30T00:00:00Z').createdAt === 0, '溢出日期不解析（与 Android 一致）');
  assert(isoItem('2024-01-01T24:30:00Z').createdAt === 0 && isoItem('2024-01-01T00:00:00+19:00').createdAt === 0 && isoItem('2024-01-01T00:00:00+18:30').createdAt === 0, '非法时间/超范围时区偏移不解析（与 Android 一致）');

  console.log('[4] 字段识别与域名匹配边界');
  assert(match.normalizeDomain('') === null, 'normalizeDomain 空串返回 null');
  assert(match.normalizeDomain(null) === null, 'normalizeDomain(null) 返回 null');
  assert(match.normalizeDomain('HTTPS://Example.COM:8080/path') === 'example.com', 'normalizeDomain 去协议/端口/路径并小写');
  assert(match.normalizeDomain('例子.测试') === 'xn--fsqu00a.xn--0zwm56d', 'normalizeDomain 中文域名转 punycode（与 Android 端一致）');
  assert(match.normalizeDomain('https://例子.测试/login') === 'xn--fsqu00a.xn--0zwm56d', 'normalizeDomain 带 scheme 中文 URL 转 punycode');
  assert(match.normalizeDomain('https://@example.com') === 'example.com', 'normalizeDomain 空 userinfo 仍按站点处理');
  assert(match.normalizeDomain('https://example.com/a b') === 'example.com', 'normalizeDomain 含空格路径仍取主机');
  assert(match.baseDomain('a.b.example.com') === 'example.com', 'baseDomain 子域归并');
  assert(match.baseDomain('example.co.uk') === 'example.co.uk', 'baseDomain 多段后缀');
  assert(match.baseDomain('localhost') === 'localhost', 'baseDomain 本机主机');
  // 共享跨端匹配样本（Android AutofillLogicTest 读同一份）：normalizeDomain / baseDomain 边界两端一致
  {
    const fs = require('node:fs');
    const path = require('node:path');
    const candidates = [
      path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/match-cases.json'),
      path.resolve('android/app/src/test/resources/interop/match-cases.json'),
    ];
    const samplePath = candidates.find((p) => fs.existsSync(p));
    assert(!!samplePath, '找到共享跨端匹配样本 match-cases.json');
    if (samplePath) {
      const raw = JSON.parse(fs.readFileSync(samplePath, 'utf8'));
      for (const c of raw.normalize) {
        const got = match.normalizeDomain(c.input);
        assert(got === c.expected, '共享样本 normalizeDomain(' + JSON.stringify(c.input) + ') === ' + JSON.stringify(c.expected) + '：' + JSON.stringify(got));
      }
      for (const c of raw.baseDomain) {
        const got = match.baseDomain(c.input);
        assert(got === c.expected, '共享样本 baseDomain(' + JSON.stringify(c.input) + ') === ' + JSON.stringify(c.expected) + '：' + JSON.stringify(got));
      }
    }
  }
  assert(match.isFillable(null) === false, 'isFillable(null) 为 false');
  noThrow(() => match.matchByDomain([], ''), 'matchByDomain 空库/空域名不抛错');
  noThrow(() => match.search([], ''), 'search 空数组不抛错');
  // 自动填充匹配排序与 Android AutofillMatcher 对齐：tie-break 用 UTF-16 码点序（不用依赖运行环境的 localeCompare）
  const sameTime = (id, title) => ({ id, type: 'password', title, favorite: false, tags: [], deleted: false, createdAt: 0, updatedAt: 1000, fields: { username: 'u' + id, password: 'p', url: 'https://example.com' }, entries: [] });
  const mixedTitles = [sameTime('1', '测试'), sameTime('2', '中文'), sameTime('3', 'Apple'), sameTime('4', 'apple'), sameTime('5', '香蕉'), sameTime('6', 'Zebra')];
  const mixedOrder = match.matchByDomain(mixedTitles, 'example.com').map((m) => m.title).join(',');
  assert(mixedOrder === 'Apple,apple,Zebra,中文,测试,香蕉', 'matchByDomain 同分同时间按码点序（与 Android 一致）：' + mixedOrder);
  assert(match.displayTitle({ title: '   ', fields: { username: '', url: 'https://example.com/login' } }) === 'https://example.com/login', '空白标题回退原始 url（与 Android 一致）');
  assert(match.displayTitle({ title: '', fields: { username: ' ', url: '' } }) === 'PassVault', '全空回退 PassVault（与 Android 一致）');
  assert(match.displayTitle({ title: '  ', fields: { username: ' bob ', url: 'https://x.com' } }) === ' bob ', '空白标题回退原始 username（与 Android 一致）');
  assert(match.displayTitle({ title: '正常标题', fields: { username: 'u' } }) === '正常标题', '正常标题原样返回');
  const blankUserMatch = match.matchByDomain([{ id: 's', type: 'password', title: 'T', favorite: false, tags: [], deleted: false, createdAt: 0, updatedAt: 1, fields: { username: '   ', password: 'p', url: 'https://example.com/login' }, entries: [] }], 'example.com');
  assert(blankUserMatch[0].subtitle === 'example.com', '空白 username 的 subtitle 回退域名（与 Android 一致）：' + blankUserMatch[0].subtitle);
  assert(blankUserMatch[0].title === 'T', 'matchByDomain 返回标题');
  noThrow(() => fields.classifyField(null), 'classifyField(null) 不抛错');
  noThrow(
    () => fields.classifyField({ signals: ['<script>alert(1)</script>'], autofillHints: [], htmlAutocomplete: 'x'.repeat(10000) }),
    'classifyField 超长/恶意信号不抛错',
  );

  console.log('[5] 类型与列表边界');
  assert(Array.isArray(types.extractImageIds(null)) && types.extractImageIds(null).length === 0, 'extractImageIds(null) 返回空数组');
  assert(Array.isArray(types.parseAtts(null)) && types.parseAtts(null).length === 0, 'parseAtts(null) 返回空数组');
  noThrow(() => types.moveNote([], 'a', 'b', true, 'manual'), 'moveNote 空列表不抛错');
  noThrow(() => types.maskedLastFour(''), 'maskedLastFour 空串不抛错');
  assert(vaultops.removeTagInVault(null, 'x') === 0, 'removeTagInVault(null) 返回 0');
  const emptyList = vaultops.listItems({ items: [] }, { tab: 'password' });
  assert(emptyList.items.length === 0 && emptyList.counts.all === 0 && emptyList.tags.length === 0, 'listItems 空库返回空列表与 0 计数');
  const weird = vaultops.listItems(
    { items: [{ id: 'a', type: 'password', title: 'A', fields: { password: 'x' }, tags: ['t'] }] },
    { tab: 'password', category: 'tag:不存在' },
  );
  assert(weird.items.length === 0, 'listItems 不存在的标签分类返回空');
  noThrow(
    () => vaultops.listItems({ items: [{ id: 'a', type: 'password', title: 'A' }] }, { tab: 'password', query: '%_\\[]()<script>' }),
    'listItems 特殊字符搜索不抛错',
  );

  console.log('[6] 安全体检边界');
  assert(audit.isWeak('') === false, 'isWeak 空密码不算弱密码（无密码条目不参与）');
  assert(audit.isWeak('1234567') === true, 'isWeak 7 位以下算弱');
  assert(audit.isWeak('abcdefghij') === true, 'isWeak 单类短密码算弱');
  assert(audit.isWeak('abcdefghijkl') === false, 'isWeak 12 位单类不算弱');
  assert(audit.isWeak('Abcdefg1') === false, 'isWeak 8 位三类不算弱');
  assert(audit.isWeak('password') === true, 'isWeak 常见密码算弱');
  assert(audit.isWeak('aaaaaa11') === true, 'isWeak 重复字符算弱');
  assert(audit.isWeak('密码密码密码ab') === true, '中文+小写 8 位只有一类字符算弱（与 Android Unicode 分类一致）');
  assert(audit.isWeak('密码密码密码AB') === true, '中文+大写 8 位只有一类字符算弱');
  assert(audit.isWeak('密码密码ab12') === false, '中文+小写+数字三类不算弱');
  const blankReuse = audit.audit([
    { id: 'b1', type: 'password', fields: { password: '   ' }, updatedAt: Date.now() },
    { id: 'b2', type: 'password', fields: { password: '   ' }, updatedAt: Date.now() },
  ]);
  assert(blankReuse.reused.length === 0, '纯空白密码不参与重复密码分组（与 Android isNullOrBlank 一致）');
  const rep = audit.audit(null);
  assert(rep.total === 0 && rep.weak.length === 0 && rep.todoCount === 0, 'audit(null) 返回空报告');
  const rep2 = audit.audit([
    { id: '1', type: 'password', fields: { password: '123', totpSecret: '' }, updatedAt: 1 },
    { id: '2', type: 'password', fields: { password: '123', totpSecret: 'SECRET' }, updatedAt: Date.now() },
    { id: '3', type: 'note', fields: { content: 'x' }, updatedAt: 1 },
  ]);
  assert(rep2.total === 2 && rep2.reused.length === 1 && rep2.reused[0].length === 2, 'audit 统计重复密码');
  assert(rep2.stale.length === 1 && rep2.no2fa.length === 1, 'audit 统计过期与未绑定 2FA');
  // 共享跨端样本（Android SecurityAuditTest 读同一份）：emoji 代理对、NBSP/BOM 空白判定两端一致
  {
    const fs = require('node:fs');
    const path = require('node:path');
    const candidates = [
      path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/audit-cases.json'),
      path.resolve('android/app/src/test/resources/interop/audit-cases.json'),
    ];
    const samplePath = candidates.find((p) => fs.existsSync(p));
    assert(!!samplePath, '找到共享跨端安全体检样本 audit-cases.json');
    if (samplePath) {
      const raw = JSON.parse(fs.readFileSync(samplePath, 'utf8'));
      const r = audit.audit(raw.items, raw.now);
      const exp = raw.expected;
      assert(r.total === exp.total, '共享样本 total 一致：' + r.total);
      assert(
        JSON.stringify(r.weak.map((i) => i.id)) === JSON.stringify(exp.weak),
        '共享样本 weak 一致：' + JSON.stringify(r.weak.map((i) => i.id)),
      );
      assert(
        JSON.stringify(r.reused.map((g) => g.map((i) => i.id))) === JSON.stringify(exp.reused),
        '共享样本 reused 一致：' + JSON.stringify(r.reused.map((g) => g.map((i) => i.id))),
      );
      assert(
        JSON.stringify(r.stale.map((i) => i.id)) === JSON.stringify(exp.stale),
        '共享样本 stale 一致：' + JSON.stringify(r.stale.map((i) => i.id)),
      );
      assert(
        JSON.stringify(r.no2fa.map((i) => i.id)) === JSON.stringify(exp.no2fa),
        '共享样本 no2fa 一致：' + JSON.stringify(r.no2fa.map((i) => i.id)),
      );
      assert(r.todoCount === exp.todoCount, '共享样本 todoCount 一致：' + r.todoCount);
    }
  }

  console.log('[6b] 自动填充匹配空白口径（NBSP/BOM，与 Android AutofillMatcher 对齐）');
  {
    const nbsp = '\u00A0';
    const bom = '\uFEFF';
    const mk = (id, title, f) => ({ id, type: 'password', title, favorite: false, updatedAt: 10, fields: f });
    const items = [
      mk('nbsp-title', nbsp, { username: 'alice', password: 'pw1', url: 'https://example.com' }),
      mk('nbsp-user', 'nbsp-user', { username: nbsp, password: 'pw2', url: 'https://example.com' }),
      mk('nbsp-pw', 'nbsp-pw', { username: '', password: nbsp, url: 'https://example.com' }),
      mk('bom-totp', 'bom-totp', { username: '', password: '', totpSecret: bom, url: 'https://example.com' }),
    ];
    const res = match.matchByDomain(items, 'example.com');
    const byId = Object.fromEntries(res.map((m) => [m.item.id, m]));
    assert(byId['nbsp-title'] && byId['nbsp-title'].title === 'alice', 'NBSP 标题回退 username（对齐 Android isJsBlank）');
    assert(byId['nbsp-user'] && byId['nbsp-user'].subtitle === 'example.com', 'NBSP 用户名副标题回退 url 域名');
    assert(!byId['nbsp-pw'] && !match.isFillable(items[2]), '仅 NBSP 密码条目不可填充');
    assert(!byId['bom-totp'] && !match.isFillable(items[3]), '仅 BOM totpSecret 条目不可填充');
    assert(match.normalizeDomain(nbsp + 'example.com') === 'example.com', 'normalizeDomain 去前导 NBSP（JS trim 口径）');
  }

  console.log('[6c] 导入导出空白口径（BOM/U+001C，与 Android Interop/JsText 对齐）');
  {
    const bom = '\uFEFF';
    const sep = '\u001C';
    const r = interop.importBitwardenJson(JSON.stringify({ items: [
      { type: 1, name: bom, login: { username: 'u', password: 'p' } },
      { type: 1, name: sep, login: { username: 'u', password: 'p' } },
    ] }));
    assert(r.skipped === 1 && r.items.length === 1 && r.items[0].title === sep, 'JSON 导入：BOM 标题跳过、U+001C 标题保留');
    const mk = (f) => ({ id: 'w', type: 'password', title: 't', favorite: false, tags: [], deleted: false, createdAt: 0, updatedAt: 0, fields: f, entries: [] });
    const out = JSON.parse(interop.exportBitwardenJson({ items: [mk({ username: 'u', password: 'p', totpSecret: bom, url: bom, custom: bom, sep: sep })] })).items[0];
    assert(out.login.totp === null && out.login.uris === null && out.fields.length === 1 && out.fields[0].name === 'sep', 'JSON 导出：BOM-only 字段/2FA/url 不写、U+001C-only 保留');
    const bwOut = JSON.parse(interop.exportBitwardenJson({ items: [mk({ username: 'u', password: 'p', bwId: 'c1', bwDirty: '1', bwDeleted: '1', bwFolderId: 'f1' })] })).items[0];
    assert(bwOut.fields === null && bwOut.folderId === null, 'JSON 导出：bwFolderId 等 Bitwarden 记账字段不进自定义字段（对齐 Android Interop）');
    const csvBw = interop.exportCsv({ items: [mk({ username: 'u', password: 'p', bwFolderId: 'f1' })] });
    assert(!csvBw.includes('bwFolderId'), 'CSV 导出：bwFolderId 不进自定义字段列');
    const csvBom = interop.exportCsv({ items: [mk({ username: 'u', password: 'p', totpSecret: bom, custom: bom })] }).split('\n')[1];
    assert(csvBom === ',0,login,t,,,0,,u,p,', 'CSV 导出：BOM-only totp/字段列为空');
    const csvSep = interop.exportCsv({ items: [mk({ username: 'u', password: 'p', totpSecret: sep, custom: sep })] }).split('\n')[1];
    assert(csvSep === ',0,login,t,,custom: \u001C,0,,u,p,otpauth://totp/t?secret=\u001C', 'CSV 导出：U+001C-only 保留');
    const imp = interop.importCsv('folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n,0,login,' + bom + ',,0,,u,p,\n,0,login,' + sep + ',,0,,u,p,\n');
    assert(imp.length === 1 && imp[0].title === sep, 'CSV 导入：BOM 标题行跳过、U+001C 标题行保留');
    assert(interop.looksLikeJson(new TextEncoder().encode(bom + '{"items":[],"name":"x"}')) && !interop.looksLikeJson(new TextEncoder().encode(sep + '{"items":[],"name":"x"}')), 'looksLikeJson 只按 JS trimStart 跳过空白');
  }

  console.log('[6d] TOTP 归一化/otpauth 空白口径（BOM/NBSP/U+001C，与 Android Totp/JsText 对齐）');
  {
    const bom = '\uFEFF';
    const nbsp = '\u00A0';
    const sep = '\u001C';
    assert(totp.otpauthToSecret(bom + 'otpauth://totp/x?secret=JBSWY3DPEHPK3PXP') === 'JBSWY3DPEHPK3PXP', 'BOM 前导 otpauth 仍按 otpauth 解析（JS trim）');
    assert(totp.otpauthToSecret('otpauth://totp/x?secret=' + nbsp + 'JBSWY3DPEHPK3PXP') === 'JBSWY3DPEHPK3PXP', 'secret 中 NBSP 被去掉（JS \\s）');
    assert(totp.otpauthToSecret('otpauth://totp/steam' + nbsp + 'user?secret=JBSWY3DPEHPK3PXP') === 'steam://JBSWY3DPEHPK3PXP', 'label steam+NBSP 按 Steam（JS \\s）');
    assert(totp.otpauthToSecret('otpauth://totp/steam' + sep + 'user?secret=JBSWY3DPEHPK3PXP') === 'JBSWY3DPEHPK3PXP', 'label steam+U+001C 不按 Steam');
    assert((await totp.code(bom + 'otpauth://totp/x?secret=JBSWY3DPEHPK3PXP', 1700000000)) === '324550', 'BOM 前导 otpauth 出码 324550');
    assert((await totp.code('otpauth://totp/steam' + nbsp + 'user?secret=JBSWY3DPEHPK3PXP', 1700000000)) === '2KM2P', 'steam+NBSP label 出 Steam 码 2KM2P');
    assert(totp.toOtpauth('JBSWY3DPEHPK3PXP', nbsp) === 'otpauth://totp/%C2%A0?secret=JBSWY3DPEHPK3PXP', 'NBSP-only 标题不回退 PassVault');
    assert(totp.toOtpauth(' ' + nbsp + 'JBSWY3DPEHPK3PXP ', 't') === 'otpauth://totp/t?secret=JBSWY3DPEHPK3PXP', 'secret 两端空白/NBSP 清掉');
  }

  console.log('[6e] TOTP 共享向量（Android CrossEndTotpTest 读同一份 interop/totp-cases.json）');
  {
    const fs = require('node:fs');
    const path = require('node:path');
    const candidates = [
      path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/totp-cases.json'),
      path.resolve('android/app/src/test/resources/interop/totp-cases.json'),
    ];
    const samplePath = candidates.find((p) => fs.existsSync(p));
    assert(!!samplePath, '找到共享 TOTP 样本 totp-cases.json');
    if (samplePath) {
      const raw = JSON.parse(fs.readFileSync(samplePath, 'utf8'));
      let bad = 0;
      for (const c of raw.cases) {
        const got = await totp.code(c.secret, c.at);
        if (got !== c.code) {
          bad++;
          if (bad <= 5) console.error('    差异 ' + c.secret + ' @' + c.at + ' 期望 ' + c.code + ' 实得 ' + got);
        }
      }
      assert(bad === 0, '共享向量 ' + raw.cases.length + ' 条 TOTP 码一致（含负时间与非法百分号编码）');
      const norm = raw.normalized || [];
      let badNorm = 0;
      for (const n of norm) if (totp.otpauthToSecret(n.secret) !== n.expected) badNorm++;
      assert(norm.length === 13 && badNorm === 0, '共享向量 ' + norm.length + ' 条 TOTP 归一化一致（普通 secret 保留内部空白，只 trim 两端）');
      const bw = interop.importBitwardenJson(JSON.stringify({ items: [{ name: 'r58', login: { totp: 'JBSW Y3DP EHPK 3PXP' } }] }));
      assert(bw.items[0] && bw.items[0].fields.totpSecret === 'JBSW Y3DP EHPK 3PXP', 'Bitwarden JSON 导入保留带空格 totp secret');
      const csvItems = interop.importCsv('folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n,0,login,r58csv,,,0,,u,p,JBSW Y3DP EHPK 3PXP\n');
      assert(csvItems[0] && csvItems[0].fields.totpSecret === 'JBSW Y3DP EHPK 3PXP', 'CSV 导入保留带空格 totp secret');
      let badRem = 0;
      for (const r of raw.remaining) if (totp.secondsRemaining(r.at) !== r.remaining) badRem++;
      assert(badRem === 0, '共享向量 ' + raw.remaining.length + ' 条剩余秒数一致');

      // 空白 TOTP 密钥口径（Android VaultItem.hasTotp 同读 interop/totp-blank-cases.json）
      const blankPath = candidates
        .map((p) => p.replace('totp-cases.json', 'totp-blank-cases.json'))
        .find((p) => fs.existsSync(p));
      assert(!!blankPath, '找到共享向量 totp-blank-cases.json');
      if (blankPath) {
        const blankRaw = JSON.parse(fs.readFileSync(blankPath, 'utf8'));
        let badBlank = 0;
        for (const c of blankRaw.cases) {
          const got = vaultops.hasTotp({ fields: { totpSecret: c.secret } });
          if (got !== c.hasTotp) {
            badBlank++;
            console.error('    差异 ' + c.name + ' 期望 hasTotp=' + c.hasTotp + ' 实得 ' + got);
          }
        }
        assert(blankRaw.cases.length === 14 && badBlank === 0, '共享向量 ' + blankRaw.cases.length + ' 条 TOTP 空白口径一致（JS trim）');
      }
    }
  }

  console.log('[7] PVLT 加解密边界');
  const roundtrip = async (text) => pvlt.decrypt('pw-主密码-123', await pvlt.encrypt('pw-主密码-123', text));
  assert((await roundtrip(JSON.stringify(''))) === '', 'PVLT 空字符串往返');
  assert((await roundtrip(JSON.stringify('中文🎉"引号"\n换行'))) === '中文🎉"引号"\n换行', 'PVLT 特殊字符往返');
  const longText = 'x'.repeat(50000);
  assert((await roundtrip(JSON.stringify(longText))) === longText, 'PVLT 5 万字符往返');
  const enc = await pvlt.encrypt('right-password', JSON.stringify('secret'));
  await rejects(pvlt.decrypt('wrong-password', enc), 'PVLT 错误密码解密失败');
  const tampered = enc.slice();
  tampered[tampered.length - 1] ^= 1;
  await rejects(pvlt.decrypt('right-password', tampered), 'PVLT 密文被篡改 1 字节解密失败');
  assert(pvlt.isPvlt(null) === false && pvlt.isPvlt([]) === false && pvlt.isPvlt(new Uint8Array(10)) === false, 'isPvlt 非法输入返回 false');
  await rejects(pvlt.decrypt('x', new Uint8Array(10)), 'PVLT 截断/非 PVLT 数据解密失败');

  console.log('[8] 随机输入 fuzz（固定种子，可重现）');
  let seed = 0x12345678;
  function rnd() {
    seed ^= seed << 13;
    seed ^= seed >>> 17;
    seed ^= seed << 5;
    return (seed >>> 0) / 4294967296;
  }
  function rndStr() {
    const chars = ['a', 'Z', '0', ' ', '\n', '\t', '<', '>', '&', '"', "'", '\\', '/', ':', ';', ',', '`', '*', '_', '-', '#', '[', ']', '(', ')', '!', '{', '}', '中', '文', '🎉', '\u0000', '\uFEFF'];
    const n = Math.floor(rnd() * 120);
    let s = '';
    for (let i = 0; i < n; i++) s += chars[Math.floor(rnd() * chars.length)];
    return s;
  }
  let fuzzErr = null;
  for (let i = 0; i < 300; i++) {
    const s = rndStr();
    try {
      md.render(s);
      md.plain(s);
      interop.parseCsv(s);
      interop.importCsv(s);
      interop.looksLikeJson(s);
      interop.looksLikeCsv(s);
      match.normalizeDomain(s);
      match.baseDomain(s);
      fields.classifyField({ signals: [s], autofillHints: [], htmlInputType: 'text', htmlAutocomplete: s });
      types.extractImageIds(s);
      types.parseAtts(s);
      pwgen.gen(1 + Math.floor(rnd() * 32));
    } catch (e) {
      fuzzErr = '输入 #' + i + ' 抛错：' + ((e && e.message) || e) + ' | ' + JSON.stringify(s.slice(0, 40));
      break;
    }
  }
  assert(fuzzErr === null, '300 组随机输入各模块不抛错' + (fuzzErr ? '（' + fuzzErr + '）' : ''));

  console.log(`\n${failed === 0 ? '✓' : '❌'} edge-cases: ${passed} 通过, ${failed} 失败`);
  process.exit(failed === 0 ? 0 : 1);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
