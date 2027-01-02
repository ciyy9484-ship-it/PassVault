/**
 * 条目规则纯函数测试（Node 环境）：
 * - types：类型定义、摘要、预览行、排序、笔记手动排序、图片/附件二进制名
 * - audit：安全体检规则（对齐 Android SecurityAudit.kt）
 * - pwgen：密码生成器（对齐 Android PwGen.kt）
 * - markdown：Markdown 渲染（转义、图片引用、链接协议限制）
 * - interop：Bitwarden JSON / CSV 导出导入往返
 * 用法: node test/vault-ops.mjs
 */
import { createRequire } from 'node:module';
import { readFileSync } from 'node:fs';

const require = createRequire(import.meta.url);
require('../src/lib/totp.js');
require('../src/lib/markdown.js');
const types = require('../src/lib/types.js');
const audit = require('../src/lib/audit.js');
const pwgen = require('../src/lib/pwgen.js');
const md = require('../src/lib/markdown.js');
const interop = require('../src/lib/interop.js');
const vaultops = require('../src/lib/vaultops.js');
require('../src/lib/fields.js');
const loginSave = require('../src/lib/login-save.js');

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

function item(over) {
  return Object.assign(
    {
      id: 'id-1',
      type: 'password',
      title: 'Site',
      favorite: false,
      tags: [],
      deleted: false,
      createdAt: 1,
      updatedAt: 2,
      fields: {},
      entries: [],
    },
    over || {},
  );
}

async function main() {
  console.log('[1] types：类型 / 摘要 / 预览行');
  assert(types.TYPE_DEFS.length === 10, '10 种条目类型（与 Android TypeDefs 一致）');
  assert(types.typeDef('vps').label === 'VPS' && types.typeDef('nope').label === '自定义', 'typeDef 回退到自定义');
  assert(types.PASSWORD_TYPES.join(',') === 'password,card,bank,identity', '密码页类型集合');
  assert(types.NOTES_TYPES.join(',') === 'panel,vps,domain,cert,note,custom', '笔记页类型集合');
  assert(types.CAT_LABEL.vps === 'VPS' && types.CAT_LABEL.panel === '面板', '分类中文标签');
  assert(types.TYPE_FIELDS.password.some((f) => f.key === 'totpSecret') && types.TYPE_FIELDS.vps.some((f) => f.key === 'key'), '类型字段定义');
  assert(types.maskedLastFour('6222 0212 3456 7890') === '•••• 7890', 'maskedLastFour 只露末四位');
  assert(types.maskedLastFour('12') === '••••', 'maskedLastFour 短号码全掩码');
  assert(types.itemSummary(item({ type: 'password', fields: { username: 'u', url: 'https://x' } })) === 'u', 'password 摘要优先 username');
  assert(types.itemSummary(item({ type: 'card', fields: { bank: '招行', cardNumber: '6222021234567890' } })) === '招行 · •••• 7890', 'card 摘要：银行 + 掩码卡号');
  assert(types.itemSummary(item({ type: 'vps', fields: { host: '1.2.3.4', provider: 'Vultr', expiresAt: '2026-01-01' } })) === '1.2.3.4 · Vultr · 到期 2026-01-01', 'vps 摘要');
  const pwLines = types.previewLines(item({ type: 'password', fields: { username: 'u', password: 'secret', url: 'https://x' } }));
  assert(pwLines.includes('用户名: u') && pwLines.includes('密码: ••••••') && !pwLines.join(' ').includes('secret'), 'previewLines 密码不摊明文');
  const noteLines = types.previewLines(item({ type: 'note', fields: { content: '# 标题\n**加粗** 内容' } }));
  assert(noteLines[0] === '标题' && noteLines[1].includes('加粗 内容'), 'previewLines 笔记去 Markdown 标记：' + JSON.stringify(noteLines));
  const customLines = types.previewLines(item({ type: 'custom', entries: [{ key: '卡号', value: '123456', secret: true }] }));
  assert(customLines[0] === '卡号: ••••••', 'custom previewLines 敏感字段掩码');
  // 共享跨端摘要/预览向量（Android ItemPresentationTest 同读）：判空按 JS trim、password/panel 摘要 trim、密码掩码按 JS 真值
  const uiCases = JSON.parse(readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/ui-summary-cases.json', 'utf8'));
  assert(Array.isArray(uiCases.cases) && uiCases.cases.length >= 25, 'ui-summary-cases 共享向量条数：' + (uiCases.cases && uiCases.cases.length));
  for (const tc of uiCases.cases) {
    const gotSummary = types.itemSummary(tc.item);
    assert(gotSummary === tc.summary, '共享摘要 ' + tc.name + ' => ' + JSON.stringify(gotSummary));
    const gotPreview = types.previewLines(tc.item);
    assert(JSON.stringify(gotPreview) === JSON.stringify(tc.preview), '共享预览 ' + tc.name + ' => ' + JSON.stringify(gotPreview));
  }

  console.log('[2] types：排序与笔记手动排序');
  const a = item({ id: 'a', title: 'B 站', updatedAt: 10, favorite: false });
  const b = item({ id: 'b', title: 'A 站', updatedAt: 20, favorite: true });
  const c = item({ id: 'c', title: 'C 站', updatedAt: 5, favorite: false });
  assert([a, b, c].sort(types.passwordSortComparator('title')).map((x) => x.id).join(',') === 'b,a,c' || [a, b, c].sort(types.passwordSortComparator('title'))[0].title <= [a, b, c].sort(types.passwordSortComparator('title'))[1].title, '密码按名称排序');
  assert([a, b, c].sort(types.passwordSortComparator('updated')).map((x) => x.id).join(',') === 'b,a,c', '密码按最近更新排序');
  assert([a, b, c].sort(types.passwordSortComparator('favorite')).map((x) => x.id).join(',') === 'b,a,c', '密码收藏优先排序');
  const notes = [
    item({ id: 'n1', type: 'note', title: '笔记1', createdAt: 1, updatedAt: 1 }),
    item({ id: 'n2', type: 'note', title: '笔记2', createdAt: 2, updatedAt: 2 }),
    item({ id: 'n3', type: 'note', title: '笔记3', createdAt: 3, updatedAt: 3 }),
  ];
  assert(types.noteSortComparator('created')(notes[2], notes[0]) < 0, '笔记创建时间倒序');
  assert(types.noteSortComparator('title')(notes[0], notes[1]) < 0, '笔记按标题排序');
  const moved = types.moveNote(notes, 'n1', 'n3', true, 'manual');
  assert(moved === true && notes.find((n) => n.id === 'n1').noteOrder > notes.find((n) => n.id === 'n3').noteOrder, 'moveNote：把 n1 移到 n3 之后（noteOrder 变大）');
  assert(types.moveNote(notes, 'n1', 'n1', true, 'manual') === false, 'moveNote 同一 id 返回 false');

  console.log('[3] types：笔记图片 / 附件');
  assert(types.extractImageIds('a ![](monica-image://img1) b ![](monica-image://img2) ![](monica-image://img1)').join(',') === 'img1,img2', 'extractImageIds 去重保序');
  const atts = types.parseAtts('[{"id":"att1","name":"doc.txt"}]');
  assert(atts.length === 1 && types.attBinaryName(atts[0]) === 'att-att1:doc.txt', 'atts 解析与二进制名 att-<id>:<name>');
  assert(JSON.stringify(types.parseAttBinaryName('att-att1:doc.txt')) === '{"id":"att1","name":"doc.txt"}', '解析 att-<id>:<name>');
  assert(types.parseAttBinaryName('img-x') === null, 'img-* 不是附件名');
  assert(types.imageBinaryName('abc') === 'img-abc', '图片二进制名 img-<id>');
  const nid = types.newId();
  assert(/^[a-z0-9]{16}$/.test(nid), 'newId 生成 16 位小写字母数字：' + nid);

  console.log('[4] audit：安全体检');
  assert(audit.isWeak('1234567') === true, '少于 8 位 → 弱密码');
  assert(audit.isWeak('abcdefgh') === true, '只有一种字符类型且 <12 位 → 弱密码');
  assert(audit.isWeak('aaaaaaaaaa1') === true, '几乎全同字符 → 弱密码');
  assert(audit.isWeak('Password') === true, '常见弱口令（小写比较）→ 弱密码');
  assert(audit.isWeak('Str0ng#Passw0rd!') === false, '强密码不算弱');
  assert(audit.isWeak('') === false, '空密码不算弱（不提示）');
  const now = Date.now();
  const old = now - 200 * 24 * 3600 * 1000;
  const report = audit.audit(
    [
      item({ id: 'p1', type: 'password', fields: { password: 'weak', totpSecret: 'JBSWY3DPEHPK3PXP' }, updatedAt: now }),
      item({ id: 'p2', type: 'password', fields: { password: 'weak' }, updatedAt: old }),
      item({ id: 'p3', type: 'password', fields: { password: 'Str0ng#Passw0rd!', totpSecret: 'JBSWY3DPEHPK3PXP' }, updatedAt: now }),
      item({ id: 'n1', type: 'note', fields: { content: 'x' } }),
      item({ id: 'd1', type: 'password', deleted: true, fields: { password: 'weak' } }),
    ],
    now,
  );
  assert(report.total === 3, '只统计未删除的 password 条目：' + report.total);
  assert(report.weak.length === 2 && report.weak.every((x) => x.id === 'p1' || x.id === 'p2'), '弱密码 2 条');
  assert(report.reused.length === 1 && report.reused[0].length === 2, '重复密码 1 组 2 条');
  assert(report.stale.length === 1 && report.stale[0].id === 'p2', '长期未改 1 条');
  assert(report.no2fa.length === 1 && report.no2fa[0].id === 'p2', '未开 2FA 1 条');
  assert(report.todoCount === 2 + 1 + 1, 'todoCount = 弱密码 + 重复组 + 长期未改');

  console.log('[5] pwgen：密码生成器');
  const p1 = pwgen.gen(24, { upper: true, lower: true, digits: true, symbols: true });
  assert(p1.length === 24, '生成 24 位密码');
  assert(/[A-Z]/.test(p1) && /[a-z]/.test(p1) && /[0-9]/.test(p1) && /[^A-Za-z0-9]/.test(p1), '勾选的字符类都至少出现一次');
  const p2 = pwgen.gen(16, { upper: false, lower: true, digits: false, symbols: false });
  assert(/^[a-z]+$/.test(p2) && p2.length === 16, '只勾小写 → 只含小写字母');
  const p3 = pwgen.gen(32, { upper: true, lower: true, digits: true, symbols: false });
  assert(!/[01IOlo]/.test(p3) || p3.length < 20, '默认排除易混字符 0 1 I O l o');
  const p4 = pwgen.gen(200, { upper: true, lower: true, digits: true, symbols: true, includeConfusable: true });
  assert(p4.length === 200, '长度上限 256 内可生成 200 位');
  const p5 = pwgen.gen(999, {});
  assert(p5.length === 256, '长度超过 256 截断到 256');
  const p6 = pwgen.gen(8, { upper: false, lower: false, digits: false, symbols: false });
  assert(p6.length === 8 && /^[a-z0-9]+$/.test(p6), '全不勾时回退小写字母+数字');

  console.log('[6] markdown：渲染与转义');
  assert(md.plain('# 标题\n- [x] 完成\n**粗**') === '标题\n○ 完成\n粗', 'plain 去标记');
  const html = md.render('# 大标题\n\n**加粗** 和 *斜体* 和 ~~删除~~ 和 `code`\n\n- 项目一\n- [x] 任务\n\n> 引用\n\n```\nconst a = 1 < 2;\n```\n\n[链接](https://example.com) ![图](monica-image://img123)');
  assert(html.includes('<h3 class="md-h1">大标题</h3>'), '标题渲染');
  assert(html.includes('<strong>加粗</strong>') && html.includes('<em>斜体</em>') && html.includes('<del>删除</del>') && html.includes('<code>code</code>'), '行内标记');
  assert(html.includes('<li>项目一</li>') && html.includes('☑ 任务'), '列表与任务列表');
  assert(html.includes('<blockquote class="md-quote">引用</blockquote>'), '引用');
  assert(html.includes('const a = 1 &lt; 2;'), '代码块内容转义');
  assert(html.includes('<a href="https://example.com" target="_blank" rel="noopener">链接</a>'), '链接渲染');
  assert(html.includes('<img class="md-img" data-img-id="img123" alt="图">'), 'monica-image 图片引用渲染为占位 img');
  const xss = md.render('<script>alert(1)</script> [x](javascript:alert(1)) ![a](monica-image://x" onerror="alert(1))');
  assert(!xss.includes('<script>') && !xss.includes('onerror="alert'), 'HTML 与属性注入被转义');
  assert(!/href="javascript/i.test(xss), 'javascript: 链接不生成 href');
  assert(md.render('---') === '<hr>', '水平线');
  // H 性能回归：未闭合的图片/链接引用重复出现时不能 O(n²)（420KB 输入修前 7 秒+；保存笔记每次都会 extractImageIds）
  const hostileImg = '![a](monica-image://x'.repeat(20000);
  let t0 = Date.now();
  const hostileHtml = md.render(hostileImg);
  const imgMs = Date.now() - t0;
  assert(imgMs < 1000 && !hostileHtml.includes('<img'), '未闭合图片引用 420KB 渲染线性耗时（' + imgMs + 'ms）');
  const hostileLink = '[a](https://x'.repeat(20000);
  t0 = Date.now();
  const linkHtml = md.render(hostileLink);
  const linkMs = Date.now() - t0;
  assert(linkMs < 1000 && !linkHtml.includes('<a '), '未闭合链接引用 260KB 渲染线性耗时（' + linkMs + 'ms）');
  t0 = Date.now();
  const hostilePlain = md.plain(hostileLink);
  const plainMs = Date.now() - t0;
  assert(hostilePlain === hostileLink && plainMs < 1000, '未闭合链接引用 plain 线性耗时（' + plainMs + 'ms）');
  assert(md.plain(hostileImg) === hostileImg, '未闭合图片引用 plain 原样保留');
  t0 = Date.now();
  const hostileIds = types.extractImageIds(hostileImg);
  const idsMs = Date.now() - t0;
  assert(hostileIds.length === 0 && idsMs < 1000, 'extractImageIds 未闭合引用线性耗时（' + idsMs + 'ms）');
  assert(md.render('![](monica-image://ok_1-A)').includes('data-img-id="ok_1-A"'), '合法图片 id（字母数字下划线连字符）仍正常渲染');
  // 笔记 Markdown 共享向量（与 Android MarkdownTest 同读 interop/note-markdown-cases.json）：JS trim 与 \s 空白集（BOM/NBSP/全角空格/U+001C）
  const mdCases = JSON.parse(readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/note-markdown-cases.json', 'utf8'));
  assert(Array.isArray(mdCases) && mdCases.length >= 25, 'markdown 共享向量条数：' + (mdCases && mdCases.length));
  for (const mc of mdCases) {
    const gotPlain = md.plain(mc.text);
    const gotIds = types.extractImageIds(mc.text);
    assert(gotPlain === mc.plain && JSON.stringify(gotIds) === JSON.stringify(mc.ids), 'markdown 共享 ' + JSON.stringify(mc.text) + ' => ' + JSON.stringify(gotPlain));
  }

  console.log('[7] interop：Bitwarden JSON / CSV 往返');
  const vault = {
    app: 'passvault',
    format: 1,
    rev: 1,
    updatedAt: Date.now(),
    items: [
      item({
        id: 'i1',
        type: 'password',
        title: 'GitHub',
        favorite: true,
        tags: ['work'],
        fields: { username: 'alice', password: 'p@ss: word\nline2', url: 'https://github.com', totpSecret: 'JBSWY3DPEHPK3PXP', notes: '备注', history: '[{"t":1,"a":"修改密码","old":"x"}]' },
        entries: [{ key: 'PIN', value: '1234', secret: true }],
      }),
      item({ id: 'i2', type: 'note', title: '我的笔记', tags: ['work'], fields: { content: '# 标题\n正文' }, entries: [{ key: '来源', value: '手动', secret: false }] }),
      item({ id: 'i3', type: 'password', title: '已删除', deleted: true, fields: { password: 'x' } }),
    ],
  };
  const jsonText = interop.exportBitwardenJson(vault);
  const jsonObj = JSON.parse(jsonText);
  assert(jsonObj.encrypted === false && jsonObj.folders.length === 1 && jsonObj.folders[0].name === 'work', '导出 JSON 含 folders');
  assert(jsonObj.items.length === 2, '导出 JSON 不含已删除条目');
  const gh = jsonObj.items.find((x) => x.name === 'GitHub');
  assert(gh.type === 1 && gh.login.username === 'alice' && gh.login.password === 'p@ss: word\nline2' && gh.login.totp.startsWith('otpauth://totp/'), '导出 JSON login 字段（含 TOTP otpauth）');
  assert(gh.fields.some((f) => f.name === 'PIN' && f.type === 1), '导出 JSON 自定义字段用官方 name 字段并含敏感标记');
  const noteJson = jsonObj.items.find((x) => x.name === '我的笔记');
  assert(noteJson.type === 2 && noteJson.notes === '# 标题\n正文' && noteJson.secureNote && noteJson.secureNote.type === 0, '导出 JSON 笔记 type=2 + secureNote');
  const back = interop.importBitwardenJson(jsonText);
  assert(back.items.length === 2 && back.skipped === 0, '导入 JSON 往返 2 条');
  const ghBack = back.items.find((x) => x.title === 'GitHub');
  assert(ghBack.type === 'password' && ghBack.fields.username === 'alice' && ghBack.fields.password === 'p@ss: word\nline2', '导入 JSON 还原账号密码（含换行/冒号）');
  assert(ghBack.fields.totpSecret === 'JBSWY3DPEHPK3PXP', '导入 JSON 还原 TOTP 密钥');
  assert(ghBack.tags.join(',') === 'work' && ghBack.favorite === true, '导入 JSON 还原标签与收藏');
  assert(ghBack.entries.some((e) => e.key === 'PIN' && e.secret === true), '导入 JSON 还原自定义敏感字段');
  // 真实 Bitwarden 明文导出用 fields[].name；旧版 PassVault 导出用 fields[].key，两种都要能导入
  const officialBw = interop.importBitwardenJson(JSON.stringify({
    encrypted: false, folders: [], items: [{
      id: 'o1', type: 1, name: '官方格式', login: { username: 'u', password: 'p' },
      fields: [{ name: 'PIN', value: '4321', type: 1 }, { name: '备用邮箱', value: 'a@b.c', type: 0 }],
    }],
  }));
  assert(officialBw.items.length === 1 && officialBw.items[0].entries.some((e) => e.key === 'PIN' && e.value === '4321' && e.secret === true), '导入 Bitwarden 官方 JSON 的 name 隐藏字段');
  assert(officialBw.items[0].entries.some((e) => e.key === '备用邮箱' && e.value === 'a@b.c' && e.secret === false), '导入 Bitwarden 官方 JSON 的 name 文本字段');
  const legacyBw = interop.importBitwardenJson(JSON.stringify({
    encrypted: false, items: [{ id: 'l1', type: 1, name: '旧格式', login: { username: 'u', password: 'p' }, fields: [{ key: 'PIN', value: '1234', type: 1 }] }],
  }));
  assert(legacyBw.items[0].entries.some((e) => e.key === 'PIN' && e.value === '1234' && e.secret === true), '兼容旧版 PassVault 导出的 key 自定义字段');
  const noteBack = back.items.find((x) => x.title === '我的笔记');
  assert(noteBack.type === 'note' && noteBack.fields.content === '# 标题\n正文', '导入 JSON 还原笔记内容');
  let threw = false;
  try {
    interop.importBitwardenJson('{"encrypted":true,"data":"x"}');
  } catch (e) {
    threw = /加密导出/.test(e.message || '');
  }
  assert(threw, '导入 encrypted=true 的 Bitwarden JSON 报错提示');
  // 畸形 Bitwarden JSON（与 Android 端 InteropFolderTest 共用同一份 test/fixtures/bw-malformed.json）：
  // 单条里某个字段类型不对只忽略该字段、不丢整条；根级畸形容器不整体失败；skipped 口径两端一致
  const malformed = interop.importBitwardenJson(readFileSync(new URL('./fixtures/bw-malformed.json', import.meta.url), 'utf8'));
  assert(malformed.skipped === 1 && malformed.items.length === 9, '畸形字段条目：保留 9 条，仅非原始值 name 的条目计入 skipped：' + JSON.stringify({ n: malformed.items.length, s: malformed.skipped }));
  assert(malformed.items.map((x) => x.title).join(',') === 'UrisNull,UrisString,LoginString,CardString,IdentityArray,FieldsObject,FieldsMixed,FavObject,FolderNum', '畸形字段条目按序保留（name 为对象的条目跳过）');
  const mBy = Object.fromEntries(malformed.items.map((x) => [x.title, x]));
  assert(mBy.UrisNull.fields.username === 'u1' && mBy.UrisNull.fields.url === undefined, 'uris[0] 为 null：保留条目、忽略 URL');
  assert(mBy.UrisString.fields.password === 'p2' && mBy.UrisString.fields.url === undefined, 'uris[0] 为字符串：保留条目、忽略 URL');
  assert(mBy.LoginString.type === 'password' && mBy.LoginString.fields.notes === 'n3' && mBy.LoginString.fields.username === undefined, 'login 为字符串：保留条目、忽略登录字段');
  assert(mBy.CardString.type === 'custom' && mBy.CardString.fields.notes === 'n4' && mBy.CardString.entries.length === 0, 'card 为字符串：保留条目、忽略卡字段');
  assert(mBy.IdentityArray.type === 'custom' && mBy.IdentityArray.entries.length === 0, 'identity 为数组：保留条目、忽略身份字段');
  assert(mBy.FieldsObject.fields.username === 'u6' && mBy.FieldsObject.fields.password === 'p6', 'fields 为对象：保留条目、忽略自定义字段');
  assert(mBy.FieldsMixed.entries.length === 1 && mBy.FieldsMixed.entries[0].key === 'k' && mBy.FieldsMixed.entries[0].value === 'v', 'fields 混入 null/字符串：只取对象元素');
  assert(mBy.FavObject.favorite === false, 'favorite 为对象：按非收藏处理');
  assert(mBy.FolderNum.tags.length === 0, 'folderId 为数字且不在 folders：不打标签');
  const rootEmpty = interop.importBitwardenJson('{"encrypted":{},"folders":{},"items":{}}');
  assert(rootEmpty.items.length === 0 && rootEmpty.skipped === 0, '根级 encrypted/folders/items 类型错：不抛异常、导入 0 条');
  const rootFolders = interop.importBitwardenJson('{"encrypted":false,"folders":"x","items":[{"id":"a","type":1,"name":"A","login":{"username":"u","password":"p"}}]}');
  assert(rootFolders.items.length === 1 && rootFolders.items[0].title === 'A' && rootFolders.items[0].fields.password === 'p', 'folders 为字符串：照常导入条目');
  let badRoots = 0;
  for (const bad of ['[]', '"x"', 'null']) {
    try { interop.importBitwardenJson(bad); } catch (e) { if (/不是有效的 Bitwarden JSON/.test(e.message || '')) badRoots++; }
  }
  assert(badRoots === 3, '非对象根（数组/字符串/null）报「不是有效的 Bitwarden JSON」');

  const csvText = interop.exportCsv(vault);
  assert(csvText.startsWith('folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp'), 'CSV 表头与 Bitwarden 一致');
  assert(csvText.includes('GitHub') && csvText.includes('我的笔记') && !csvText.includes('已删除'), 'CSV 含未删除条目');
  const csvBack = interop.importCsv(csvText);
  assert(csvBack.length === 2, 'CSV 往返 2 条');
  const ghCsv = csvBack.find((x) => x.title === 'GitHub');
  assert(ghCsv.fields.username === 'alice' && ghCsv.fields.password === 'p@ss: word\nline2', 'CSV 往返保留含冒号/换行的密码');
  assert(ghCsv.fields.totpSecret === 'JBSWY3DPEHPK3PXP', 'CSV 往返保留 TOTP 密钥');
  assert(ghCsv.entries.some((e) => e.key === 'PIN' && e.value === '1234'), 'CSV 往返保留自定义字段');
  assert(ghCsv.favorite === true && ghCsv.tags.join(',') === 'work', 'CSV 往返保留收藏与文件夹标签');
  const noteCsv = csvBack.find((x) => x.title === '我的笔记');
  assert(noteCsv.type === 'note' && noteCsv.fields.content === '# 标题\n正文', 'CSV 往返保留笔记');
  assert(interop.looksLikeJson(new TextEncoder().encode(jsonText)) === true && interop.looksLikeCsv(new TextEncoder().encode(csvText)) === true, '格式探测 JSON / CSV');
  assert(interop.looksLikeJson(new TextEncoder().encode(csvText)) === false, 'CSV 不会被误判为 JSON');

  // 空/空白字段导出与导入口径（G 跨端，对齐 Android）：空白 totpSecret 不产生 ?secret= 垃圾 URI；空白字段/空白 id 不留在模型
  const blankExportVault = {
    items: [{
      id: 'b1', type: 'password', title: '空字段', favorite: false, tags: [], deleted: false, createdAt: 0, updatedAt: 0,
      fields: { username: '', password: '', notes: '', url: '  ', totpSecret: '   ' }, entries: [],
    }],
  };
  const blankJson = JSON.parse(interop.exportBitwardenJson(blankExportVault));
  const blankLogin = blankJson.items[0].login;
  assert(blankLogin.totp === null, '空白 totpSecret 导出 JSON totp=null（不产生 ?secret= 垃圾 URI）：' + JSON.stringify(blankLogin.totp));
  assert(blankLogin.username === null && blankLogin.password === null && blankJson.items[0].notes === null, '空串 username/password/notes 导出 JSON 为 null（与 Android 一致）');
  assert(blankLogin.uris === null, '空白 url 导出 JSON uris=null');
  const blankCsv = interop.exportCsv(blankExportVault);
  assert(!blankCsv.includes('otpauth://') && !blankCsv.includes('?secret='), '空白 totpSecret 导出 CSV 不含 otpauth 垃圾 URI：' + JSON.stringify(blankCsv));
  const blankImported = interop.importBitwardenJson(JSON.stringify({
    encrypted: false,
    items: [{
      id: '   ', type: 1, name: '空白字段', notes: '   ',
      login: { username: '   ', password: '\t', totp: '   ', uris: [{ uri: '  ' }] },
    }],
  })).items[0];
  assert(JSON.stringify(blankImported.fields) === '{}', '导入 JSON 纯空白字段全部丢弃（与 Android isNullOrBlank 一致）：' + JSON.stringify(blankImported.fields));
  assert(blankImported.id !== '   ' && blankImported.id.length >= 8, '导入 JSON 空白 id 生成 UUID：' + JSON.stringify(blankImported.id));

  // 标签与纯文本字段规范化：内存与 KDBX 写入（addEntry 把 ;,: 换成空格、kotpass 会 trim）保持一致
  const vSave = { items: [] };
  const saved = vaultops.saveItemIntoVault(
    vSave,
    {
      type: 'password',
      title: ' 标题 ',
      tags: ['a;b', 'c,d', 'e:f', ' tag ', 'a b', ' a b ', ' '],
      fields: {
        username: '\nuser\n',
        password: ' pw ',
        url: ' https://a.b ',
        notes: '\n行1\n行2\n',
        totpSecret: ' JBSWY3DPEHPK3PXP ',
      },
      entries: [
        { key: ' k1 ', value: ' v1 ' },
        { key: 'k2', value: ' v2 ', secret: true },
        { key: '   ', value: 'x' },
      ],
    },
    true,
  );
  const si = saved.item;
  assert(si.title === '标题', 'saveItem 标题 trim');
  assert(JSON.stringify(si.tags) === JSON.stringify(['a b', 'c d', 'e f', 'tag']), 'saveItem 标签分隔符换成空格并 trim/去重: ' + JSON.stringify(si.tags));
  assert(si.fields.username === 'user' && si.fields.url === 'https://a.b' && si.fields.notes === '行1\n行2', 'saveItem 纯文本字段 trim');
  assert(si.fields.password === ' pw ' && si.fields.totpSecret === ' JBSWY3DPEHPK3PXP ', 'saveItem 密码与 TOTP 密钥保留首尾空白');
  assert(si.entries.length === 2 && si.entries[0].key === 'k1' && si.entries[0].value === 'v1', 'saveItem 非密自定义字段 trim');
  assert(si.entries[1].value === ' v2 ' && si.entries[1].secret === true, 'saveItem 密自定义字段保留空白');
  assert(vaultops.cleanTags(['x', 'x', ' y ']).join('|') === 'x|y', 'cleanTags 去重并 trim');
  assert(vaultops.trimPlainFields({ content: ' 正文 ', password: ' p ' }).content === '正文' && vaultops.trimPlainFields({ password: ' p ' }).password === ' p ', 'trimPlainFields 只 trim 纯文本标准字段');

  // Steam 令牌 otpauth（issuer=Steam 或 Steam: 标签）→ steam://，生成 5 位 Steam 字母码（对齐 Android 端）
  const totp = globalThis.PV.totp;
  const steamUri = 'otpauth://totp/Steam:alice?issuer=Steam&secret=JBSWY3DPEHPK3PXP';
  assert(totp.otpauthToSecret(steamUri) === 'steam://JBSWY3DPEHPK3PXP', 'Steam otpauth（issuer=Steam）转 steam://');
  assert(totp.otpauthToSecret('otpauth://totp/Steam:alice?secret=JBSWY3DPEHPK3PXP') === 'steam://JBSWY3DPEHPK3PXP', 'Steam otpauth（Steam: 标签）转 steam://');
  assert(totp.otpauthToSecret('otpauth://totp/GitHub:alice?issuer=GitHub&secret=JBSWY3DPEHPK3PXP') === 'JBSWY3DPEHPK3PXP', '普通 otpauth 仍返回裸 secret');
  assert(totp.otpauthToSecret('otpauth://totp/alice?issuer=Steam%20Guard&secret=JBSWY3DPEHPK3PXP') === 'JBSWY3DPEHPK3PXP', 'issuer 非精确 Steam 且标签不含 Steam 不按 Steam 处理');
  assert(totp.otpauthToSecret('otpauth://totp/Steam%20Guard:alice?secret=JBSWY3DPEHPK3PXP') === 'steam://JBSWY3DPEHPK3PXP', 'Steam 标签（含空格编码）按 Steam 处理');
  assert(totp.otpauthToSecret('otpauth://totp/x') === '', '无 secret 的 otpauth 返回空串');
  assert(totp.otpauthToSecret('otpauth://totp/alice?SECRET=JBSWY3DPEHPK3PXP') === 'JBSWY3DPEHPK3PXP', 'otpauth 参数名大小写不敏感（SECRET= 也认）');
  assert(totp.otpauthToSecret('otpauth://totp/My Site:alice?secret=JBSWY3DPEHPK3PXP') === 'JBSWY3DPEHPK3PXP', 'label 带空格的 otpauth 仍能提取 secret');
  const steamCode = await totp.code(steamUri, 1700000000);
  const bareSteam = await totp.code('steam://JBSWY3DPEHPK3PXP', 1700000000);
  assert(steamCode === bareSteam && steamCode.length === 5 && /^[23456789BCDFGHJKMNPQRTVWXY]+$/.test(steamCode), 'Steam otpauth 生成 5 位 Steam 字母码: ' + steamCode);

  // 畸形/边界 otpauth 与 Steam Base64 对齐 Android Totp.normalizeSecret（手工解析，不再依赖 new URL）
  assert(totp.otpauthToSecret('otpauth://totp/x?secret=JBSWY3DPEHPK3PXP&secret=GEZDGNBVGY3TQOJQ') === 'GEZDGNBVGY3TQOJQ', '重复 secret 取后者（对齐 Android toMap）');
  assert(totp.otpauthToSecret('otpauth://totp/x?secret=JBSW%20Y3DP') === 'JBSWY3DP', 'secret 百分号编码解码后去空白（对齐 Android URLDecoder）');
  assert(totp.otpauthToSecret('otpauth://Steam:user?secret=JBSWY3DPEHPK3PXP') === 'JBSWY3DPEHPK3PXP', '无 / 路径的 otpauth（Steam:user 在 authority 位）不按 Steam 处理');
  assert((await totp.code('otpauth://Steam:user?secret=JBSWY3DPEHPK3PXP', 1700000000)) === '324550', 'otpauth://Steam:user?... 生成 6 位数字码（对齐 Android）');
  assert((await totp.code('otpauth://totp/label#frag?secret=JBSWY3DPEHPK3PXP', 1700000000)) === '324550', 'fragment 在 ? 前仍能取 secret（对齐 Android）');
  let malformedCode = null;
  try {
    malformedCode = await totp.code('otpauth://totp:abc/l?secret=%ZZ', 1700000000);
  } catch (e) {
    malformedCode = 'THROW ' + ((e && e.message) || e);
  }
  assert(typeof malformedCode === 'string' && /^[0-9]{6}$/.test(malformedCode), '畸形 otpauth secret=%ZZ 返回 6 位码不抛异常: ' + malformedCode);
  assert((await totp.code('steam://abc-def_ghij', 1700000000)) === null, 'Steam URL-safe Base64 字符按 Android 口径拒绝（null）');
  assert((await totp.code('steam://abc\tdefg', 1700000000)) === null, 'Steam Base64 内部 tab 按 Android 口径拒绝（null）');

  // 普通 TOTP 条目标题含 steam 子串（导出 otpauth label 用标题）不能被误判成 Steam 令牌
  assert(totp.otpauthToSecret('otpauth://totp/r33-ext-steamlabel?secret=JBSWY3DPEHPK3PXP') === 'JBSWY3DPEHPK3PXP', '标题含 steam 子串（非 Steam: 前缀）不按 Steam 处理');
  assert((await totp.code('otpauth://totp/r33-ext-steamlabel?secret=JBSWY3DPEHPK3PXP', 1700000000)) === '324550', '标题含 steam 子串的 otpauth 生成 6 位数字码');
  assert(totp.otpauthToSecret('otpauth://totp/My Steam:alice?secret=JBSWY3DPEHPK3PXP') === 'JBSWY3DPEHPK3PXP', 'label 中间含 Steam 不按 Steam 处理');
  assert(totp.otpauthToSecret('otpauth://totp/Steam?secret=JBSWY3DPEHPK3PXP') === 'steam://JBSWY3DPEHPK3PXP', 'label 恰为 Steam 仍按 Steam 处理');

  // .pvault 顶层字段类型规范化（与 Android InteropPvaultTest 同读共享向量 interop/pvault-top-cases.json）
  const topCases = JSON.parse(readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/pvault-top-cases.json', 'utf8'));
  assert(Array.isArray(topCases) && topCases.length >= 40, '.pvault 顶层类型共享向量条数：' + (topCases && topCases.length));
  for (const tc of topCases) {
    const before = Date.now();
    const v = vaultops.normalizeVaultTop(JSON.parse(tc.json));
    const after = Date.now();
    const okU = tc.updatedAt === 'now'
      ? (typeof v.updatedAt === 'number' && v.updatedAt >= before && v.updatedAt <= after)
      : v.updatedAt === tc.updatedAt;
    const ok = v.app === tc.app && v.format === tc.format && v.rev === tc.rev && okU && typeof v.updatedAt === 'number';
    assert(ok, '.pvault 顶层 ' + tc.name + ' => ' + JSON.stringify({ app: v.app, format: v.format, rev: v.rev, updatedAt: tc.updatedAt === 'now' ? 'now' : v.updatedAt }));
  }

  // 密码修改历史解析/序列化（与 Android HistoryTest 同读共享向量 interop/history-cases.json）
  const historyCases = JSON.parse(readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/history-cases.json', 'utf8'));
  assert(Array.isArray(historyCases) && historyCases.length >= 25, 'history 共享向量条数：' + (historyCases && historyCases.length));
  for (const tc of historyCases) {
    const parsed = vaultops.parseHistory(tc.raw);
    assert(JSON.stringify(parsed) === tc.encoded, 'history 共享 ' + tc.name + ' => ' + JSON.stringify(parsed));
  }
  {
    const fields = { history: '[{"t":1,"a":"修改密码"}]' };
    vaultops.recordPasswordHistory(fields, 'old-pw');
    const list = JSON.parse(fields.history);
    assert(list.length === 2 && list[0].a === '修改密码' && list[0].old === 'old-pw' && list[0].t > 0, 'recordPasswordHistory 新记录带旧密码');
    assert(fields.history.includes('{"t":1,"a":"修改密码"}') && !fields.history.includes('"old":null'), 'recordPasswordHistory 旧记录 old 省略不写成 null：' + fields.history);
    const fields2 = { history: '[{"t":1,"a":"修改密码","old":"x"}]' };
    vaultops.recordPasswordHistory(fields2, null);
    assert(!fields2.history.includes('"old":null'), 'recordPasswordHistory old=null 省略 old 键：' + fields2.history);
  }

  // 标签输入清洗（与 Android TagOrderTest 同读共享向量 interop/tag-cases.json）
  const tagCases = JSON.parse(readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/tag-cases.json', 'utf8'));
  assert(Array.isArray(tagCases) && tagCases.length >= 12, 'tag 共享向量条数：' + (tagCases && tagCases.length));
  for (const tc of tagCases) {
    const got = vaultops.parseTagInput(tc.raw);
    assert(JSON.stringify(got) === JSON.stringify(tc.tags), 'tag 共享 ' + tc.name + ' => ' + JSON.stringify(got));
  }

  // 搜索关键词 JS trim 口径（与 Android SearchQueryTest 同读共享向量 interop/search-cases.json）
  const searchCases = JSON.parse(readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/search-cases.json', 'utf8'));
  assert(Array.isArray(searchCases) && searchCases.length >= 18, 'search 共享向量条数：' + (searchCases && searchCases.length));
  for (const sc of searchCases) {
    const it = {
      id: 'c',
      type: sc.tab === 'note' ? 'note' : 'password',
      title: sc.title || '',
      favorite: false,
      tags: sc.tags || [],
      deleted: false,
      createdAt: 1,
      updatedAt: 2,
      fields: { username: sc.username || '', url: sc.url || '', content: sc.content || '' },
    };
    const res = vaultops.listItems({ items: [it] }, { tab: sc.tab, query: sc.query });
    const hit = res.items.length === 1;
    assert(hit === sc.match, 'search 共享 ' + sc.name + ' => ' + hit);
  }

  // 保存条目清洗（与 Android SaveCleanTest 同读共享向量 interop/save-cases.json）
  const saveCases = JSON.parse(readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/save-cases.json', 'utf8'));
  assert(Array.isArray(saveCases) && saveCases.length >= 12, 'save 共享向量条数：' + (saveCases && saveCases.length));
  const normSave = (o) => JSON.stringify({
    title: o.title,
    tags: o.tags,
    fields: Object.keys(o.fields || {}).sort().map((k) => [k, o.fields[k]]),
    entries: (o.entries || []).map((e) => [e.key, e.value, !!e.secret]),
  });
  for (const sc of saveCases) {
    const saved = vaultops.saveItemIntoVault({ items: [] }, sc.input, true).item;
    const got = normSave(saved);
    assert(got === normSave(sc.expect), 'save 共享 ' + sc.name + ' => ' + got);
  }

  // 笔记图片 id 提取（与 Android MarkdownTest 同读共享向量 interop/note-image-cases.json）
  const imageCases = JSON.parse(readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/note-image-cases.json', 'utf8'));
  assert(Array.isArray(imageCases) && imageCases.length >= 13, 'note-image 共享向量条数：' + (imageCases && imageCases.length));
  for (const ic of imageCases) {
    const got = types.extractImageIds(ic.content);
    assert(JSON.stringify(got) === JSON.stringify(ic.ids), 'note-image 共享 ' + ic.name + ' => ' + JSON.stringify(got));
  }

  // item 级畸形类型规范化（与 Android InteropPvaultTest 同读共享向量 interop/pvault-item-cases.json）
  const itemCases = JSON.parse(readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/pvault-item-cases.json', 'utf8'));
  assert(Array.isArray(itemCases) && itemCases.length >= 25, '.pvault item 级共享向量条数：' + (itemCases && itemCases.length));
  for (const tc of itemCases) {
    const it = vaultops.normalizeVaultItemTop({ ...tc.item });
    const ok = it.favorite === tc.favorite && it.deleted === tc.deleted && it.createdAt === tc.createdAt && it.updatedAt === tc.updatedAt &&
      (tc.noteOrder === null ? it.noteOrder === null : it.noteOrder === tc.noteOrder);
    assert(ok, '.pvault item ' + tc.name + ' => ' + JSON.stringify({ favorite: it.favorite, deleted: it.deleted, createdAt: it.createdAt, updatedAt: it.updatedAt, noteOrder: it.noteOrder }));
  }

  // 删除标签空白清洗（与 Android TagOrderTest 同读共享向量 interop/tag-remove-cases.json）
  const tagRemoveCases = JSON.parse(readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/tag-remove-cases.json', 'utf8'));
  assert(Array.isArray(tagRemoveCases) && tagRemoveCases.length >= 11, 'tag-remove 共享向量条数：' + (tagRemoveCases && tagRemoveCases.length));
  for (const tc of tagRemoveCases) {
    const v = { items: [{ id: '1', tags: tc.tags.slice(), updatedAt: 1 }] };
    const changed = vaultops.removeTagInVault(v, tc.tag);
    const got = { changed, left: v.items[0].tags };
    assert(got.changed === tc.expect.changed && JSON.stringify(got.left) === JSON.stringify(tc.expect.left),
      'tag-remove 共享 ' + tc.name + ' => ' + JSON.stringify(got));
  }

  // 浏览器登录保存决策（与 Android BrowserLoginTest 同读共享向量 interop/login-save-cases.json）
  const loginCases = JSON.parse(readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/login-save-cases.json', 'utf8'));
  assert(Array.isArray(loginCases.cases) && loginCases.cases.length >= 19, 'login-save 共享向量条数：' + (loginCases.cases && loginCases.cases.length));
  for (const tc of loginCases.cases) {
    const vault = {
      items: (tc.items || []).map((i) => ({
        id: i.id, type: 'password', title: i.title, deleted: false, updatedAt: 1,
        tags: (i.tags || []).slice(), fields: { url: i.url, username: i.username, password: i.password },
      })),
    };
    const payload = { origin: tc.origin, username: tc.username, password: tc.password };
    if (tc.browser != null) payload.browser = tc.browser;
    const decision = loginSave.decideLogin(vault, payload);
    const got = { decision: decision.action };
    if (decision.action === 'create' || decision.action === 'update') {
      const applied = loginSave.applyLogin(vault, payload);
      const saved = vault.items.find((i) => i.id === applied.itemId);
      const history = saved ? vaultops.parseHistory(saved.fields.history) : [];
      Object.assign(got, {
        ok: !!applied.changed && !!saved,
        itemId: saved && saved.id,
        title: saved && saved.title,
        url: saved && saved.fields.url,
        username: saved && saved.fields.username,
        password: saved && saved.fields.password,
        tags: saved && saved.tags,
        historyCount: history.length,
        historyOld: history[0] && history[0].old,
      });
    }
    const exp = tc.expect;
    let same = got.decision === exp.decision;
    if (same && (exp.decision === 'create' || exp.decision === 'update')) {
      same = got.ok === true &&
        (exp.itemId == null || got.itemId === exp.itemId) &&
        (exp.title == null || got.title === exp.title) &&
        got.url === exp.url && got.username === exp.username && got.password === exp.password &&
        JSON.stringify(got.tags) === JSON.stringify(exp.tags) &&
        got.historyCount === exp.historyCount &&
        (exp.historyOld == null || got.historyOld === exp.historyOld);
    }
    assert(same, 'login-save 共享 ' + tc.name + ' => ' + JSON.stringify(got));
  }

  console.log(`\n${failed === 0 ? '✓' : '❌'} vault-ops: ${passed} 通过, ${failed} 失败`);
  process.exit(failed === 0 ? 0 : 1);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
