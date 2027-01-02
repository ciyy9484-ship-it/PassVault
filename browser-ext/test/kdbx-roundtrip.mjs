/**
 * Node 侧交叉验证脚本（不进扩展包）：
 *  1. 用 src/lib/kdbx.js 生成 KDBX4 → pykeepass 独立读回，核对字段/PV_* customData
 *  2. pykeepass 生成 KDBX4 → src/lib/kdbx.js 读回，核对条目还原
 * 用法: node test/kdbx-roundtrip.mjs
 */
import { JSDOM } from 'jsdom';
import { createRequire } from 'node:module';
import { writeFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import path from 'node:path';

const dom = new JSDOM('');
global.DOMParser = dom.window.DOMParser;
global.XMLSerializer = dom.window.XMLSerializer;

const require = createRequire(import.meta.url);
global.kdbxweb = require('kdbxweb');

const totp = require('../src/lib/totp.js');
global.PV = { totp };
const kdbx = require('../src/lib/kdbx.js');

const PASSWORD = 'test-master-password-2026';
const PY_ENV = { ...process.env, PYTHONIOENCODING: 'utf-8', PYTHONUTF8: '1' };
const OUT_DIR = path.resolve('test/tmp');

function assert(cond, msg) {
  if (!cond) throw new Error('断言失败: ' + msg);
  console.log('  ✓ ' + msg);
}

const sampleVault = {
  app: 'passvault',
  format: 1,
  rev: 3,
  updatedAt: Date.now(),
  items: [
    {
      id: '11111111-2222-4333-8444-555555555555',
      type: 'password',
      title: 'GitHub',
      favorite: true,
      tags: ['dev', '工作'],
      deleted: false,
      createdAt: 1735560000000,
      updatedAt: 1735560001000,
      fields: {
        username: 'alice@example.com',
        password: 'p@ssw0rd!<&>"',
        url: 'https://github.com/login',
        totpSecret: 'JBSWY3DPEHPK3PXP',
        notes: '两行备注\n第二行',
      },
      entries: [{ key: 'recovery-code', value: 'abc-123', secret: true }],
    },
    {
      id: 'not-a-uuid-item-id',
      type: 'note',
      title: 'VPS 记录',
      favorite: false,
      tags: [],
      deleted: false,
      createdAt: 1735560002000,
      updatedAt: 1735560003000,
      fields: { content: '# 标题\n正文内容', isMarkdown: '1' },
      entries: [],
    },
    {
      id: '99999999-8888-4777-8666-555555555555',
      type: 'panel',
      title: '宝塔面板',
      favorite: false,
      tags: ['ops'],
      deleted: false,
      createdAt: 1735560004000,
      updatedAt: 1735560005000,
      fields: {
        url: 'https://panel.example.com:8888',
        username: 'admin',
        password: 'panel-pass',
        notes: '内网',
      },
      entries: [],
    },
    {
      id: 'aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee',
      type: 'password',
      title: '已删除站点',
      favorite: false,
      tags: [],
      deleted: true,
      createdAt: 1735560006000,
      updatedAt: 1735560007000,
      fields: { username: 'gone', password: 'gone-pass', url: 'https://gone.example.com' },
      entries: [],
    },
  ],
};

async function step1_encode() {
  console.log('\n[1] 插件 encode → pykeepass 独立读回');
  const buf = await kdbx.encode(sampleVault, PASSWORD);
  assert(buf instanceof ArrayBuffer && buf.byteLength > 100, 'KDBX 字节已生成 (' + buf.byteLength + 'B)');
  writeFileSync(path.join(OUT_DIR, 'ext.kdbx'), Buffer.from(buf));
  return buf;
}

async function step2_pykeepass_read() {
  const script = `
import json, sys
from pykeepass import PyKeePass
from lxml import etree

kp = PyKeePass(sys.argv[1], password=sys.argv[2])

def read_custom_data(entry):
    """pykeepass 不暴露 entry customData；直接从 XML 节点读（KDBX 4.1 的 CustomData）"""
    out = {}
    try:
        raw = entry.dump_xml()
        if isinstance(raw, str):
            raw = raw.encode('utf-8')
        root = etree.fromstring(raw)
    except Exception:
        return out
    for node in root.iter():
        tag = etree.QName(node).localname
        if tag == 'CustomData':
            for item in node:
                if etree.QName(item).localname != 'Item':
                    continue
                key = val = None
                for child in item:
                    name = etree.QName(child).localname
                    if name == 'Key':
                        key = child.text
                    elif name == 'Value':
                        val = child.text
                if key:
                    out[key] = val
    return out

out = []
for e in kp.entries:
    groups = e.group.name if e.group else None
    out.append({
        "title": e.title, "username": e.username, "password": e.password,
        "url": e.url, "notes": e.notes, "group": groups,
        "tags": sorted(e.tags) if e.tags else [],
        "custom": read_custom_data(e),
        "otp": e.otp, "uuid": str(e.uuid),
        "customProps": {k: str(v) for k, v in e.custom_properties.items()},
    })
print(json.dumps(out, ensure_ascii=False, indent=1))
`;
  const out = execFileSync('python', ['-c', script, path.join(OUT_DIR, 'ext.kdbx'), PASSWORD], { encoding: 'utf8', env: PY_ENV });
  const entries = JSON.parse(out);
  console.log('  pykeepass 读到', entries.length, '条');

  const gh = entries.find((e) => e.title === 'GitHub');
  assert(!!gh, '第三方能解出 GitHub 条目');
  assert(gh.username === 'alice@example.com', 'UserName 字段正确');
  assert(gh.password === 'p@ssw0rd!<&>"', 'Password 字段正确（受保护字符串可解）');
  assert(gh.url === 'https://github.com/login', 'URL 字段正确');
  assert(gh.notes.indexOf('第二行') > 0, 'Notes 保留换行');
  assert(gh.tags.includes('dev') && gh.tags.includes('工作'), '标签写入成功');
  assert(gh.custom.PV_Type === 'password', 'PV_Type 写入 entry customData');
  assert(gh.custom.PV_Favorite === '1', 'PV_Favorite 写入 entry customData');
  assert(gh.custom.PV_Id === '11111111-2222-4333-8444-555555555555', 'PV_Id 保留原 id');
  assert(!!gh.otp && gh.otp.startsWith('otpauth://'), 'standard otp 字段为 otpauth URI: ' + gh.otp);
  assert(String(gh.customProps['recovery-code'] || '').includes('abc-123'), '自定义受保护字段可被第三方读取');

  const note = entries.find((e) => e.title === 'VPS 记录');
  assert(!!note && note.notes.indexOf('# 标题') === 0, 'note 类型正文写入 Notes');
  assert(note.custom.PV_Id === 'not-a-uuid-item-id', '非 UUID 的 id 原样保留在 PV_Id');

  const panel = entries.find((e) => e.title === '宝塔面板');
  assert(!!panel && panel.custom.PV_Type === 'panel', 'panel 类型正确');

  const gone = entries.find((e) => e.title === '已删除站点');
  assert(!!gone, '墓碑条目仍在文件中');
  assert(gone.group === '回收站', '删除条目进入回收站分组');
  assert(gone.custom.PV_Deleted === '1', 'PV_Deleted=1 标记存在');

  return entries;
}

async function step3_pykeepass_write() {
  console.log('\n[2] pykeepass 写入 → 插件 decode 读回');
  const script = `
import sys
from pykeepass import create_database
kp = create_database(sys.argv[1], password=sys.argv[2])
g = kp.add_group(kp.root_group, 'Imported')
e = kp.add_entry(g, '外部站点', 'bob', 'ext-pass', url='https://external.example.org')
e.notes = '第三方写入'
e.tags = ['external']
e.set_custom_property('PV_Type', 'password')
e.set_custom_property('PV_Id', 'ext-item-1')
e.set_custom_property('PV_Updated_At_UNUSED', '0')
n = kp.add_entry(g, '外部笔记', '', '')
n.notes = '笔记正文'
n.set_custom_property('PV_Type', 'note')
n.set_custom_property('PV_Id', 'ext-note-1')
kp.save()
print('pykeepass 写入完成')
`;
  execFileSync('python', ['-c', script, path.join(OUT_DIR, 'third.kdbx'), PASSWORD], { encoding: 'utf8', env: PY_ENV });

  const bytes = await import('node:fs').then((fs) => fs.readFileSync(path.join(OUT_DIR, 'third.kdbx')));
  const vault = await kdbx.decode(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength), PASSWORD);
  assert(vault.items.length === 2, '插件读到 2 条 (' + vault.items.length + ')');

  const site = vault.items.find((i) => i.title === '外部站点');
  assert(!!site, '能读到第三方写入的条目');
  assert(site.fields.username === 'bob', 'username 还原');
  assert(site.fields.password === 'ext-pass', '密码还原');
  assert(site.fields.url === 'https://external.example.org', 'url 还原');
  assert(site.type === 'password', 'PV_Type 从 customData 还原');
  assert(site.id === 'ext-item-1', 'PV_Id 还原');

  const note = vault.items.find((i) => i.title === '外部笔记');
  assert(!!note && note.fields.content === '笔记正文', 'note 正文还原到 content');
  return vault;
}

async function step4_repack() {
  console.log('\n[3] 往返：插件读回后再写出，第三方仍能解');
  const bytes = await import('node:fs').then((fs) => fs.readFileSync(path.join(OUT_DIR, 'ext.kdbx')));
  const vault = await kdbx.decode(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength), PASSWORD);
  assert(vault.items.length === 4, '插件读回自己写的 4 条');
  const gh = vault.items.find((i) => i.title === 'GitHub');
  assert(gh.fields.password === 'p@ssw0rd!<&>"', '往返后密码不变');
  assert(gh.fields.totpSecret === 'JBSWY3DPEHPK3PXP', '往返后 TOTP 密钥不变 (otpauth 已剥壳)');
  assert(gh.fields.notes.indexOf('第二行') > 0, '往返后备注完整');
  assert((gh.entries || []).some((e) => e.key === 'recovery-code' && e.value === 'abc-123' && e.secret), '往返后自定义受保护字段不丢');
  assert(gh.favorite === true, '往返后收藏状态保留');
  assert(gh.tags.includes('工作'), '往返后标签保留');

  const gone = vault.items.find((i) => i.title === '已删除站点');
  assert(gone.deleted === true, '回收站条目仍标记 deleted');

  const out2 = await kdbx.encode(vault, PASSWORD);
  writeFileSync(path.join(OUT_DIR, 'repack.kdbx'), Buffer.from(out2));
  const script = `
import sys
from pykeepass import PyKeePass
kp = PyKeePass(sys.argv[1], password=sys.argv[2])
print(len(kp.entries))
`;
  const n = execFileSync('python', ['-c', script, path.join(OUT_DIR, 'repack.kdbx'), PASSWORD], { encoding: 'utf8', env: PY_ENV }).trim();
  assert(n === '4', '重写后第三方仍读到 4 条');
}

async function step5_preserve_binaries() {
  console.log('\n[4] 保留源 KDBX 的二进制（笔记图片/附件）');
  // 用 kdbxweb 直接构造带 entry.binaries 的源 KDBX（模拟 Android 端写入的图片/附件二进制）
  const creds = new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(PASSWORD));
  const db = kdbxweb.Kdbx.create(creds, 'passvault');
  const noteGroup = db.createGroup(db.getDefaultGroup(), '笔记');
  const e = db.createEntry(noteGroup);
  e.fields.set('Title', '带图片的笔记');
  e.fields.set('Notes', '正文 pvimg-abc123');
  e.customData = new Map([
    ['PV_Id', { value: 'note-with-binary-1' }],
    ['PV_Type', { value: 'note' }],
    ['PV_CreatedAt', { value: '1735560000000' }],
    ['PV_UpdatedAt', { value: '1735560001000' }],
  ]);
  const imgBytes = new Uint8Array([137, 80, 78, 71, 13, 10, 26, 10, 1, 2, 3, 4]);
  const bin = await db.createBinary(imgBytes.buffer);
  e.binaries.set('pvimg-abc123', bin);
  const srcBytes = await db.save();

  // 1) 扩展 decode 源 KDBX
  const vault = await kdbx.decode(srcBytes, PASSWORD);
  const note = vault.items.find((i) => i.title === '带图片的笔记');
  assert(!!note && note.type === 'note' && note.fields.content === '正文 pvimg-abc123', '解码源 KDBX 的笔记条目');

  // 2) 模拟扩展保存新登录：新增密码条目，然后带 baseKdbx 重新编码
  vault.items.push({
    id: '77777777-8888-4999-8aaa-bbbbbbbbbbbb',
    type: 'password',
    title: 'example.com',
    favorite: false,
    tags: [],
    deleted: false,
    createdAt: Date.now(),
    updatedAt: Date.now(),
    fields: { username: 'carol', password: 'carol-pass', url: 'https://example.com' },
    entries: [],
  });
  const outBytes = await kdbx.encode(vault, PASSWORD, srcBytes);

  // 3) 用 kdbxweb 读回输出：笔记条目的二进制必须还在且内容一致
  const checkDb = await kdbxweb.Kdbx.load(
    outBytes,
    new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(PASSWORD)),
  );
  let found = null;
  const walk = (g) => {
    for (const en of g.entries || []) {
      if (String(en.fields.get('Title')) === '带图片的笔记') found = en;
    }
    for (const c of g.groups || []) walk(c);
  };
  walk(checkDb.groups[0]);
  assert(!!found, '输出 KDBX 仍包含笔记条目');
  const kept = found && found.binaries.get('pvimg-abc123');
  assert(!!kept, '输出 KDBX 保留笔记图片二进制引用 pvimg-abc123');
  const val = kept && typeof kept === 'object' && 'value' in kept ? kept.value : kept;
  const arr = val instanceof Uint8Array ? Array.from(val) : Array.from(new Uint8Array(val));
  assert(JSON.stringify(arr) === JSON.stringify(Array.from(imgBytes)), '保留的二进制字节与源一致');
  let hasExample = false;
  const walk2 = (g) => {
    for (const en of g.entries || []) {
      if (String(en.fields.get('Title')) === 'example.com') hasExample = true;
    }
    for (const c of g.groups || []) walk2(c);
  };
  walk2(checkDb.groups[0]);
  assert(hasExample, '新增的 example.com 条目也写入输出 KDBX');
}

async function step6_normalize_roundtrip() {
  console.log('6) 标签分隔符与纯文本字段规范化后内存 == KDBX 往返');
  require('../src/lib/types.js');
  require('../src/lib/markdown.js');
  require('../src/lib/audit.js');
  const vaultops = require('../src/lib/vaultops.js');
  const v = { items: [] };
  const saved = vaultops.saveItemIntoVault(
    v,
    {
      type: 'password',
      title: ' 空白与标签 ',
      tags: ['a;b', 'c,d', 'e:f', ' tag ', 'a b', ' a b ', ' '],
      fields: { username: '\nuser\n', password: ' pw ', url: ' https://a.b ', notes: '\n行1\n行2\n', totpSecret: 'JBSWY3DPEHPK3PXP' },
      entries: [{ key: ' k1 ', value: ' v1 ' }, { key: 'k2', value: ' v2 ', secret: true }],
    },
    true,
  );
  const mem = saved.item;
  const bytes = await kdbx.encode({ app: 'passvault', format: 1, rev: 1, updatedAt: Date.now(), items: [mem] }, PASSWORD);
  const back = (await kdbx.decode(bytes, PASSWORD)).items[0];
  assert(back.title === mem.title, '规范化标题与 KDBX 往返一致: ' + JSON.stringify(back.title));
  assert(JSON.stringify(back.tags) === JSON.stringify(mem.tags), '规范化标签与 KDBX 往返一致: ' + JSON.stringify(back.tags));
  assert(
    back.fields.username === mem.fields.username && back.fields.url === mem.fields.url && back.fields.notes === mem.fields.notes,
    '纯文本字段与 KDBX 往返一致',
  );
  assert(back.fields.password === mem.fields.password && back.fields.totpSecret === mem.fields.totpSecret, '密码与 TOTP 密钥往返保留');
  assert(JSON.stringify(back.entries) === JSON.stringify(mem.entries), '自定义字段与 KDBX 往返一致: ' + JSON.stringify(back.entries));
}

async function step7_protected_conflict_and_rekey() {
  console.log('\n[5] 内置敏感字段与同名自定义字段冲突 + 改主密码保留二进制');
  const cardVault = {
    app: 'passvault',
    format: 1,
    rev: 1,
    updatedAt: Date.now(),
    items: [{
      id: '22222222-3333-4444-8555-666666666666',
      type: 'card',
      title: '我的银行卡',
      favorite: false,
      tags: [],
      deleted: false,
      createdAt: 1735560000000,
      updatedAt: 1735560001000,
      fields: { cardNumber: '4111111111111111', cvv: '123', pin: '4567' },
      entries: [{ key: 'cvv', value: '自定义-cvv', secret: false }, { key: 'bank', value: '招行', secret: false }],
    }],
  };
  const cardBytes = await kdbx.encode(cardVault, PASSWORD);
  const cardBack = (await kdbx.decode(cardBytes, PASSWORD)).items[0];
  assert(
    cardBack.fields.cardNumber === '4111111111111111' && cardBack.fields.cvv === '123' && cardBack.fields.pin === '4567',
    '内置敏感字段往返保留',
  );
  assert(
    (cardBack.entries || []).some((e) => e.key === 'cvv' && e.value === '自定义-cvv' && !e.secret),
    '同名自定义字段 cvv 不被内置敏感字段覆盖: ' + JSON.stringify(cardBack.entries),
  );
  assert((cardBack.entries || []).some((e) => e.key === 'bank' && e.value === '招行'), '其他自定义字段保留');

  const checkDb = await kdbxweb.Kdbx.load(
    cardBytes,
    new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(PASSWORD)),
  );
  let cardEntry = null;
  const walk = (g) => {
    for (const en of g.entries || []) if (String(en.fields.get('Title')) === '我的银行卡') cardEntry = en;
    for (const c of g.groups || []) walk(c);
  };
  walk(checkDb.groups[0]);
  assert(!!cardEntry, '输出 KDBX 含银行卡条目');
  const mapped = cardEntry && cardEntry.customData && cardEntry.customData.get('PV_Protected_cvv');
  assert(!!mapped && mapped.value === 'cvv (2)', 'PV_Protected_cvv 记录实际键名 cvv (2): ' + (mapped && mapped.value));
  assert(!!cardEntry && String(cardEntry.fields.get('cvv')) === '自定义-cvv', '同名自定义字段写入 KDBX 字段 cvv');
  const cvv2 = cardEntry && cardEntry.fields.get('cvv (2)');
  assert(
    !!cvv2 && typeof cvv2 === 'object' && typeof cvv2.getText === 'function' && cvv2.getText() === '123',
    '内置 cvv 以受保护字符串写入 cvv (2)',
  );

  const OLD = PASSWORD;
  const NEW = 'new-master-password-2026';
  const srcCreds = new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(OLD));
  const srcDb = kdbxweb.Kdbx.create(srcCreds, 'passvault');
  const noteGroup = srcDb.createGroup(srcDb.getDefaultGroup(), '笔记');
  const ne = srcDb.createEntry(noteGroup);
  ne.fields.set('Title', '改密码前带图笔记');
  ne.fields.set('Notes', '正文 pvimg-rekey');
  ne.customData = new Map([
    ['PV_Id', { value: 'note-rekey-1' }],
    ['PV_Type', { value: 'note' }],
    ['PV_CreatedAt', { value: '1735560000000' }],
    ['PV_UpdatedAt', { value: '1735560001000' }],
  ]);
  const imgBytes = new Uint8Array([137, 80, 78, 71, 9, 8, 7, 6, 5, 4, 3, 2]);
  ne.binaries.set('pvimg-rekey', await srcDb.createBinary(imgBytes.buffer));
  const oldBytes = await srcDb.save();

  const oldVault = await kdbx.decode(oldBytes, OLD);
  const newBytes = await kdbx.encode(oldVault, NEW, oldBytes, null, OLD);
  const newDb = await kdbxweb.Kdbx.load(
    newBytes,
    new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(NEW)),
  );
  let rekeyNote = null;
  const walk3 = (g) => {
    for (const en of g.entries || []) if (String(en.fields.get('Title')) === '改密码前带图笔记') rekeyNote = en;
    for (const c of g.groups || []) walk3(c);
  };
  walk3(newDb.groups[0]);
  const kept = rekeyNote && rekeyNote.binaries.get('pvimg-rekey');
  const val = kept && typeof kept === 'object' && 'value' in kept ? kept.value : kept;
  const arr = val ? (val instanceof Uint8Array ? Array.from(val) : Array.from(new Uint8Array(val))) : [];
  assert(JSON.stringify(arr) === JSON.stringify(Array.from(imgBytes)), '改主密码后旧库的图片二进制仍保留在新密码 KDBX 中');

  // decode 时顺手收集二进制（第 3 参数），encode 直接复用（第 6 参数）：不再为收集二进制二次解密 baseKdbx
  const bins = new Map();
  await kdbx.decode(oldBytes, OLD, bins);
  assert(bins.has('note-rekey-1') && bins.get('note-rekey-1').has('pvimg-rekey'), 'decode 第 3 参数收集到条目二进制');
  const newBytes2 = await kdbx.encode(oldVault, NEW, oldBytes, null, 'wrong-base-password', bins);
  const newDb2 = await kdbxweb.Kdbx.load(
    newBytes2,
    new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(NEW)),
  );
  let rekeyNote2 = null;
  const walk4 = (g) => {
    for (const en of g.entries || []) if (String(en.fields.get('Title')) === '改密码前带图笔记') rekeyNote2 = en;
    for (const c of g.groups || []) walk4(c);
  };
  walk4(newDb2.groups[0]);
  const kept2 = rekeyNote2 && rekeyNote2.binaries.get('pvimg-rekey');
  const val2 = kept2 && typeof kept2 === 'object' && 'value' in kept2 ? kept2.value : kept2;
  const arr2 = val2 ? (val2 instanceof Uint8Array ? Array.from(val2) : Array.from(new Uint8Array(val2))) : [];
  assert(
    JSON.stringify(arr2) === JSON.stringify(Array.from(imgBytes)),
    'encode 传入预收集二进制时不再解密 baseKdbx，二进制直接写入新库',
  );
}

async function step8_legacy_external_kdbx() {
  console.log('\n[7] 外部 KeePass 旧库（KDBX 3.1 / 4.0，无 PV_* 元数据）导入 id 与 Android 一致');
  const LEGACY_PW = 'kdbx-compat-pw-2026';
  const hexUuid = (ab) => {
    const b = new Uint8Array(ab);
    const h = Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('');
    return h.slice(0, 8) + '-' + h.slice(8, 12) + '-' + h.slice(12, 16) + '-' + h.slice(16, 20) + '-' + h.slice(20);
  };
  for (const version of [3, 4]) {
    const creds = new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(LEGACY_PW));
    const db = kdbxweb.Kdbx.create(creds, 'KeePass旧库');
    db.header.setVersion(version);
    if (version === 4) db.header.versionMinor = 0;
    const g = db.getDefaultGroup();
    const e = db.createEntry(g);
    e.fields.set('Title', '外部登录');
    e.fields.set('UserName', 'ext@example.com');
    e.fields.set('Password', kdbxweb.ProtectedValue.fromString('ext-pass-456'));
    e.fields.set('URL', 'https://ext.example.com');
    e.fields.set('Notes', '外部备注');
    e.times.creationTime = new Date(1704067200000);
    e.times.lastModTime = new Date(1704153600000);
    e.times.lastAccessTime = new Date(1704153600000);
    e.times.locationChanged = new Date(1704153600000);
    const bytes = await db.save();

    const loaded = await kdbxweb.Kdbx.load(bytes, creds);
    const expectedId = hexUuid(loaded.groups[0].entries[0].uuid.bytes);
    assert(/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(expectedId), `KDBX ${version === 3 ? '3.1' : '4.0'} 样本 uuid 为小写 hex`);
    const vault = await kdbx.decode(bytes, LEGACY_PW);
    const item = vault.items[0];
    assert(!!item && item.title === '外部登录' && item.type === 'password', `KDBX ${version === 3 ? '3.1' : '4.0'} 外部条目类型与标题正确`);
    assert(!!item && item.id === expectedId, `KDBX ${version === 3 ? '3.1' : '4.0'} 无 PV_Id 条目的 id 用 hex UUID（与 Android UUID.toString 一致）: ${item && item.id}`);
    assert(!!item && item.fields.username === 'ext@example.com' && item.fields.password === 'ext-pass-456' && item.fields.notes === '外部备注', `KDBX ${version === 3 ? '3.1' : '4.0'} 外部条目字段还原`);
    assert(!!item && item.createdAt === 1704067200000 && item.updatedAt === 1704153600000, `KDBX ${version === 3 ? '3.1' : '4.0'} 外部条目时间取 KDBX times`);
    const reBytes = await kdbx.encode(vault, LEGACY_PW);
    const reVault = await kdbx.decode(reBytes, LEGACY_PW);
    assert(reVault.items[0].id === expectedId, `KDBX ${version === 3 ? '3.1' : '4.0'} 外部库导入-导出往返 id 不漂移`);
  }
}

async function step10_duplicate_uuid() {
  console.log('\n[10] 重复 UUID 的 KDBX：后出现的条目分配确定性新 id（#2），不静默丢条目');
  const pw = 'dup-uuid-pw-2026';
  await kdbx.encode({ app: 'passvault', format: 1, items: [] }, 'warmup-pw'); // 注入 argon2 实现供 kdbxweb 直接 save
  const creds = new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(pw));
  const db = kdbxweb.Kdbx.create(creds, 'dupdb');
  const g = db.getDefaultGroup();
  const mk = (title, user, pass) => {
    const e = db.createEntry(g);
    e.fields.set('Title', title);
    e.fields.set('UserName', user);
    e.fields.set('Password', kdbxweb.ProtectedValue.fromString(pass));
    return e;
  };
  const e1 = mk('重复 A', 'ua', 'pa');
  const e2 = mk('重复 B', 'ub', 'pb');
  mk('正常 C', 'uc', 'pc');
  e2.uuid = e1.uuid;
  const bytes = Buffer.from(await db.save());
  const ab = bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength);
  const dec = await kdbx.decode(ab, pw);
  assert(dec.items.length === 3, '3 条全部保留（不因重复 UUID 丢条目）: ' + dec.items.length);
  const ids = dec.items.map((i) => i.id);
  assert(new Set(ids).size === 3, '3 条 id 互不相同: ' + ids.join(','));
  const dup = dec.items.filter((i) => i.title.startsWith('重复'));
  assert(dup.length === 2 && dup[0].id !== dup[1].id, '重复 UUID 的两条各自保留：' + dup.map((i) => i.title + '=' + i.id).join(' | '));
  assert(dup[1].id === dup[0].id + '#2', '后出现的条目 id 为「原 id#2」（确定性）: ' + dup[1].id);
  assert(
    dup[0].fields.username === 'ua' && dup[1].fields.username === 'ub' &&
      dup[0].fields.password === 'pa' && dup[1].fields.password === 'pb',
    '两条重复 UUID 条目字段各自保留',
  );
  const reBuf = Buffer.from(await kdbx.encode(dec, pw));
  const back = await kdbx.decode(reBuf.buffer.slice(reBuf.byteOffset, reBuf.byteOffset + reBuf.byteLength), pw);
  assert(back.items.length === 3, '重编码后仍 3 条: ' + back.items.length);
  assert(
    JSON.stringify(back.items.map((i) => i.id).sort()) === JSON.stringify(ids.slice().sort()),
    '重编码重开 id 不漂移: ' + back.items.map((i) => i.id).join(','),
  );
  const again = await kdbx.decode(ab, pw);
  assert(JSON.stringify(again.items.map((i) => i.id)) === JSON.stringify(ids), '两次解码结果一致（确定性）');
}

async function step9_kdf_limits() {
  console.log('[9] KDF 极端参数（防恶意 KDBX 卡死/OOM）');
  const crypto = await import('node:crypto');
  const vault = { items: [{ id: 'dddd0001-0000-4000-8000-000000000001', type: 'password', title: 'KDF 限制', favorite: false, tags: [], deleted: false, createdAt: 1, updatedAt: 2, fields: { username: 'u', password: 'p' }, entries: [] }] };
  const good = Buffer.from(await kdbx.encode(vault, PASSWORD));
  function patchKdfAndRehash(key, value) {
    const b = Buffer.from(good);
    let pos = 12;
    let headerEnd = -1;
    let target = -1;
    let targetSize = 0;
    while (pos + 5 <= b.length) {
      const id = b[pos];
      const size = b.readUInt32LE(pos + 1);
      const start = pos + 5;
      const end = start + size;
      if (id === 11) {
        let p = start + 2;
        while (p + 1 <= end) {
          const type = b[p]; p += 1;
          if (type === 0) break;
          const keyLen = b.readUInt32LE(p); p += 4;
          const k = b.slice(p, p + keyLen).toString('utf8'); p += keyLen;
          const valLen = b.readUInt32LE(p); p += 4;
          if (k === key && (valLen === 8 || valLen === 4)) { target = p; targetSize = valLen; }
          p += valLen;
        }
      }
      pos = end;
      if (id === 0) { headerEnd = pos; break; }
    }
    assert(target > 0 && headerEnd > 0, '找到 KDF 参数 ' + key + ' 与 header 结尾');
    if (targetSize === 8) b.writeBigUInt64LE(BigInt(value), target);
    else b.writeUInt32LE(Number(value), target);
    crypto.createHash('sha256').update(b.slice(0, headerEnd)).digest().copy(b, headerEnd);
    return b;
  }
  async function rejects(bytes, label) {
    const t0 = Date.now();
    let rejected = false;
    try {
      await kdbx.decode(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength), PASSWORD);
    } catch (e) {
      rejected = true;
      const msg = String((e && e.message) || e);
      assert(msg.includes('KDF 参数超出安全上限'), label + ' 被拒绝：' + msg.slice(0, 70));
    }
    assert(rejected, label + ' 必须被拒绝');
    assert(Date.now() - t0 < 2000, label + ' 快速拒绝（' + (Date.now() - t0) + 'ms）');
  }
  await rejects(patchKdfAndRehash('I', 1000000000n), 'Argon2 迭代 10^9');
  await rejects(patchKdfAndRehash('M', 1073741824n), 'Argon2 内存 1TB');
  await rejects(patchKdfAndRehash('P', 1000n), 'Argon2 并行度 1000');
  const back = await kdbx.decode(good.buffer.slice(good.byteOffset, good.byteOffset + good.byteLength), PASSWORD);
  assert(back.items.length === 1 && back.items[0].title === 'KDF 限制', '正常 KDF 参数的库仍可打开');
}

async function step11_blank_totp() {
  console.log('\n[11] 空白 totpSecret 不写 otp/TOTP 字段（对齐 Android isNotBlank）');
  const vault = {
    app: 'passvault', format: 1, rev: 1, updatedAt: Date.now(),
    items: [{
      id: '33333333-2929-4929-8929-000000000029', type: 'password', title: '空白 TOTP', favorite: false, tags: [], deleted: false,
      createdAt: 1, updatedAt: 2, fields: { username: 'u', password: 'p', totpSecret: '   ' }, entries: [],
    }],
  };
  const buf = await kdbx.encode(vault, PASSWORD);
  const db = await globalThis.kdbxweb.Kdbx.load(buf, new globalThis.kdbxweb.KdbxCredentials(globalThis.kdbxweb.ProtectedValue.fromString(PASSWORD)));
  const all = [];
  const walk = (g) => {
    for (const e of g.entries) all.push(e);
    for (const c of g.groups) walk(c);
  };
  walk(db.getDefaultGroup());
  const entry = all.find((e) => e.fields.get('Title') === '空白 TOTP');
  assert(!!entry, '空白 TOTP 条目已写入');
  const otp = entry.fields.get('otp');
  const legacy = entry.fields.get('TOTP');
  const otpText = otp ? (otp.getText ? otp.getText() : String(otp)) : '';
  const legacyText = legacy ? (legacy.getText ? legacy.getText() : String(legacy)) : '';
  assert(!otp && !legacy, '空白 totpSecret 不写 otp/TOTP 字段（实际 otp=' + JSON.stringify(otpText) + ' TOTP=' + JSON.stringify(legacyText) + '）');
  const back = await kdbx.decode(buf, PASSWORD);
  assert(!('totpSecret' in back.items[0].fields), '往返后模型里无 totpSecret 字段');
  assert(back.items[0].fields.totpSecret === undefined, 'totpSecret 不为空串残留：' + JSON.stringify(back.items[0].fields.totpSecret));
}

async function step12_empty_title_totp_label() {
  console.log('\n[12] 空标题条目 TOTP URI label 对齐 Android（PassVault）');
  const vault = {
    app: 'passvault', format: 1, rev: 1, updatedAt: Date.now(),
    items: [{
      id: '44444444-2929-4929-8929-000000000030', type: 'password', title: '', favorite: false, tags: [], deleted: false,
      createdAt: 1, updatedAt: 2, fields: { username: 'u', password: 'p', totpSecret: 'JBSWY3DPEHPK3PXP' }, entries: [],
    }],
  };
  const buf = await kdbx.encode(vault, PASSWORD);
  const db = await globalThis.kdbxweb.Kdbx.load(buf, new globalThis.kdbxweb.KdbxCredentials(globalThis.kdbxweb.ProtectedValue.fromString(PASSWORD)));
  const all = [];
  const walk = (g) => {
    for (const e of g.entries) all.push(e);
    for (const c of g.groups) walk(c);
  };
  walk(db.getDefaultGroup());
  const entry = all.find((e) => e.fields.get('Title') === '');
  assert(!!entry, '空标题条目已写入');
  const otp = entry.fields.get('otp');
  const legacy = entry.fields.get('TOTP');
  const otpText = otp ? (otp.getText ? otp.getText() : String(otp)) : '';
  const legacyText = legacy ? (legacy.getText ? legacy.getText() : String(legacy)) : '';
  const expect = 'otpauth://totp/PassVault?secret=JBSWY3DPEHPK3PXP';
  assert(otpText === expect, '空标题 otp 字段 label 为 PassVault（实际 ' + JSON.stringify(otpText) + '）');
  assert(legacyText === expect, '空标题 TOTP 字段 label 为 PassVault（实际 ' + JSON.stringify(legacyText) + '）');
  const back = await kdbx.decode(buf, PASSWORD);
  assert(back.items.length === 1 && back.items[0].fields.totpSecret === 'JBSWY3DPEHPK3PXP', '空标题条目 TOTP 密钥往返保留');
}

async function step13_zero_timestamps() {
  console.log('\n[13] createdAt/updatedAt=0（无时间条目）往返保持 0，不补当前时间');
  const vault = {
    app: 'passvault', format: 1, rev: 1, updatedAt: 0,
    items: [{
      id: '00000000-0000-4000-8000-000000000013',
      type: 'password', title: 'r38-zero-time', favorite: false, tags: [], deleted: false,
      createdAt: 0, updatedAt: 0,
      fields: { username: 'u', password: 'p' }, entries: [],
    }],
  };
  const buf = await kdbx.encode(vault, PASSWORD);
  const back = await kdbx.decode(buf, PASSWORD);
  assert(back.items.length === 1, '零时间条目往返数量 1');
  assert(back.items[0].createdAt === 0 && back.items[0].updatedAt === 0,
    '零时间条目 createdAt/updatedAt 往返保持 0（实际 ' + back.items[0].createdAt + '/' + back.items[0].updatedAt + '）');
  const buf2 = await kdbx.encode(back, PASSWORD);
  const back2 = await kdbx.decode(buf2, PASSWORD);
  assert(back2.items[0].createdAt === 0 && back2.items[0].updatedAt === 0, '二次保存仍为 0（保存-重开-再保存幂等）');
  assert(back2.items[0].title === 'r38-zero-time' && back2.items[0].fields.password === 'p', '零时间条目内容保留');
}

async function step14_zero_created_updated_nonzero() {
  console.log('\n[14] Android 导出形态：createdAt=0 且 updatedAt>0（编辑过的导入条目）decode 后 createdAt 保持 0');
  const creds = new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(PASSWORD));
  const db = kdbxweb.Kdbx.create(creds, 'PassVault');
  const entry = db.createEntry(db.getDefaultGroup());
  entry.fields.set('Title', 'r39-android-edit');
  entry.fields.set('UserName', 'r39u');
  entry.customData = new Map();
  entry.customData.set('PV_Id', { value: '00000000-0000-4000-8000-000000000014' });
  entry.customData.set('PV_Type', { value: 'password' });
  entry.customData.set('PV_CreatedAt', { value: '0' });
  entry.customData.set('PV_UpdatedAt', { value: '1798726423911' });
  entry.times.creationTime = new Date(1798726423000);
  entry.times.lastModTime = new Date(1798726423911);
  entry.times.lastAccessTime = new Date(1798726423911);
  entry.times.locationChanged = new Date(1798726423911);
  const bytes = await db.save();
  const back = await kdbx.decode(bytes, PASSWORD);
  const it = back.items.find((i) => i.title === 'r39-android-edit');
  assert(!!it, 'Android 导出形态条目可解码');
  assert(it.createdAt === 0 && it.updatedAt === 1798726423911,
    'createdAt=0/updatedAt=T 解码保持 0/T（实际 ' + it.createdAt + '/' + it.updatedAt + '）');
  const out = await kdbx.encode(back, PASSWORD);
  const back2 = await kdbx.decode(out, PASSWORD);
  const it2 = back2.items.find((i) => i.title === 'r39-android-edit');
  assert(it2.createdAt === 0 && it2.updatedAt === 1798726423911, '再保存往返仍 0/T（幂等）');
}

async function step15_bom_protected_text() {
  console.log('\n[15] ProtectedValue 明文前导 BOM（U+FEFF）解码保留');
  const vault = {
    app: 'passvault', format: 1, rev: 1, updatedAt: Date.now(),
    items: [{
      id: '22222222-3333-4444-8555-666666666666', type: 'password', title: 'r43-bom-protected',
      favorite: false, tags: [], deleted: false, createdAt: 1700000000000, updatedAt: 1700000000000,
      fields: { username: 'u', password: '\uFEFF', notes: 'n' },
      entries: [{ key: 'pin', value: '\uFEFF', secret: true }],
    }],
  };
  const bytes = await kdbx.encode(vault, PASSWORD);
  const back = await kdbx.decode(bytes, PASSWORD);
  const it = back.items.find((i) => i.title === 'r43-bom-protected');
  assert(!!it, '含 BOM 密码条目可解码');
  assert(it.fields.password === '\uFEFF', 'BOM-only 密码解码保留（实际 len=' + (it.fields.password || '').length + '）');
  const pin = (it.entries || []).find((e) => e.key === 'pin');
  assert(pin && pin.value === '\uFEFF' && pin.secret === true, 'BOM-only secret 自定义字段解码保留');
  const out = await kdbx.encode(back, PASSWORD);
  const back2 = await kdbx.decode(out, PASSWORD);
  const it2 = back2.items.find((i) => i.title === 'r43-bom-protected');
  assert(it2.fields.password === '\uFEFF', '再保存往返 BOM 密码仍保留（幂等）');
}

async function step16_proto_type_fields() {
  console.log('\n[16] type/字段键为原型属性名（__proto__/constructor/toString）');
  const fs = await import('node:fs');
  const protoFields = JSON.parse('{"username":"proto-u","password":"proto-p","__proto__":"proto-val"}');
  const vault = {
    app: 'passvault', format: 1, rev: 1, updatedAt: Date.now(),
    items: [
      { id: 'proto-type-1', type: '__proto__', title: '原型键类型', favorite: false, tags: [], deleted: false, createdAt: 1, updatedAt: 2, fields: protoFields, entries: [] },
      { id: 'proto-type-2', type: 'constructor', title: '构造器类型', favorite: false, tags: [], deleted: false, createdAt: 1, updatedAt: 2, fields: { username: 'ctor-u', password: 'ctor-p' }, entries: [] },
      { id: 'proto-type-3', type: 'toString', title: '字符串化类型', favorite: false, tags: [], deleted: false, createdAt: 1, updatedAt: 2, fields: { username: 'str-u', password: 'str-p' }, entries: [] },
    ],
  };
  const bytes = await kdbx.encode(vault, PASSWORD);
  const back = await kdbx.decode(bytes, PASSWORD);
  const it = back.items.find((i) => i.id === 'proto-type-1');
  assert(!!it, 'type="__proto__" 条目编码后可解码');
  assert(it.type === '__proto__', 'type="__proto__" 原样保留（Android 端同）');
  assert(Object.prototype.hasOwnProperty.call(it.fields, '__proto__') && it.fields['__proto__'] === 'proto-val', 'fields["__proto__"] 自定义字段往返保留');
  const it2 = back.items.find((i) => i.id === 'proto-type-2');
  assert(!!it2 && it2.type === 'constructor', 'type="constructor" 条目保留');
  const it3 = back.items.find((i) => i.id === 'proto-type-3');
  assert(!!it3 && it3.type === 'toString', 'type="toString" 条目保留');
  // 共享跨端样本（Android ProtoTypeKeyTest 读同一份）：interop/kdbx-proto-type.kdbx
  const sharedPath = path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/kdbx-proto-type.kdbx');
  const rawShared = fs.readFileSync(sharedPath);
  const sharedAb = rawShared.buffer.slice(rawShared.byteOffset, rawShared.byteOffset + rawShared.byteLength);
  const sharedVault = await kdbx.decode(sharedAb, PASSWORD);
  assert(sharedVault.items.length === 2, '共享样本解码保留 2 条（实际 ' + sharedVault.items.length + '）');
  const sp = sharedVault.items.find((i) => i.id === 'proto-type-1');
  assert(!!sp && sp.type === '__proto__' && sp.fields['__proto__'] === 'proto-val', '共享样本 type/字段原型键两端同读');
}

async function main() {
  const fs = await import('node:fs');
  fs.mkdirSync(OUT_DIR, { recursive: true });
  await step1_encode();
  await step2_pykeepass_read();
  await step3_pykeepass_write();
  await step4_repack();
  await step5_preserve_binaries();
  await step6_normalize_roundtrip();
  await step7_protected_conflict_and_rekey();
  await step8_legacy_external_kdbx();
  await step9_kdf_limits();
  await step10_duplicate_uuid();
  await step11_blank_totp();
  await step12_empty_title_totp_label();
  await step13_zero_timestamps();
  await step14_zero_created_updated_nonzero();
  await step15_bom_protected_text();
  await step16_proto_type_fields();
  await step17_shared_type_vector();
  await step18_shared_pvdata_vector();
  await step19_shared_ismarkdown_vector();
  await step20_shared_decode_meta_vector();
  await step21_shared_id_vector();
  await step22_shared_corrupt_vector();
  await step23_shared_kdbx3_kdf_vector();
  console.log('\n全部交叉验证通过 ✅');
}

async function step20_shared_decode_meta_vector() {
  console.log('[20] 共享向量：KDBX 解码元数据（外部修改时间/回收站时间/PV 时间解析；interop/kdbx-decode-meta-cases.kdbx）');
  const fs = await import('node:fs');
  const kb = fs.readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/kdbx-decode-meta-cases.kdbx');
  const exp = JSON.parse(fs.readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/kdbx-decode-meta-expected.json', 'utf8'));
  assert(Array.isArray(exp) && exp.length >= 6, 'kdbx decode meta 共享向量条数：' + exp.length);
  const vault = await kdbx.decode(kb.buffer.slice(kb.byteOffset, kb.byteOffset + kb.byteLength), 'interop-pw');
  for (const e of exp) {
    const it = vault.items.find((i) => i.id === e.id);
    assert(!!it, '找到条目 ' + e.id);
    assert(it.title === e.title, 'decode meta title ' + e.id + ' => ' + JSON.stringify(it.title));
    assert(it.deleted === e.deleted, 'decode meta deleted ' + e.id + ' => ' + it.deleted);
    assert(it.createdAt === e.createdAt, 'decode meta createdAt ' + e.id + ' => ' + it.createdAt);
    assert(it.updatedAt === e.updatedAt, 'decode meta updatedAt ' + e.id + ' => ' + it.updatedAt);
  }
}

async function step21_shared_id_vector() {
  console.log('[21] 共享向量：外部 KDBX 条目 id 与 entry uuid 映射（Android KdbxVaultTest / CrossEndInteropTest 同读 interop/kdbx-id-*）');
  const fs = await import('node:fs');
  const dir = [
    path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop'),
    path.resolve('android/app/src/test/resources/interop'),
  ].find((p) => fs.existsSync(path.join(p, 'kdbx-id-expected.json')));
  assert(!!dir, '找到共享向量目录');
  const hexUuid = (ab) => {
    const b = new Uint8Array(ab);
    const h = Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('');
    return h.slice(0, 8) + '-' + h.slice(8, 12) + '-' + h.slice(12, 16) + '-' + h.slice(16, 20) + '-' + h.slice(20);
  };
  // 1) item.id → entry uuid（Java UUID.fromString 严格/宽松 + nameUUIDFromBytes）
  const uuidCases = JSON.parse(fs.readFileSync(path.join(dir, 'kdbx-id-uuid-cases.json'), 'utf8')).cases;
  assert(uuidCases.length >= 20, 'uuid 映射向量条数：' + uuidCases.length);
  for (const c of uuidCases) {
    const actual = hexUuid(kdbx.uuidForItemId(c.id));
    const expected = c.uuid.replace(/^MD5:/, '');
    assert(actual === expected, 'uuidForItemId(' + JSON.stringify(c.id) + ') 期望 ' + expected + ' 实际 ' + actual);
  }
  // 2) decode id 规则（空白 PV_Id 回退 uuid hex、带空格 PV_Id 原样保留）
  const exp = JSON.parse(fs.readFileSync(path.join(dir, 'kdbx-id-expected.json'), 'utf8'));
  const kb = fs.readFileSync(path.join(dir, exp.kdbx));
  const vault = await kdbx.decode(kb.buffer.slice(kb.byteOffset, kb.byteOffset + kb.byteLength), exp.password);
  assert(vault.items.length === exp.cases.length, 'decode 条目数 ' + vault.items.length);
  for (const c of exp.cases) {
    const it = vault.items.find((i) => i.title === c.title);
    assert(!!it && it.id === c.id, 'decode id 规则 ' + c.title + ' 期望 ' + JSON.stringify(c.id) + ' 实际 ' + JSON.stringify(it && it.id));
  }
  // 3) 无 PV_Id 外部 note 条目：二进制映射按 item.id 命中、重编码保留
  const binExp = JSON.parse(fs.readFileSync(path.join(dir, 'kdbx-id-bin-expected.json'), 'utf8'));
  const binRaw = fs.readFileSync(path.join(dir, binExp.kdbx));
  const binAb = binRaw.buffer.slice(binRaw.byteOffset, binRaw.byteOffset + binRaw.byteLength);
  const binVault = await kdbx.decode(binAb, binExp.password);
  const note = binVault.items.find((i) => i.id === binExp.itemId);
  assert(!!note && note.type === 'note', '外部 note 条目 id 为 hex UUID: ' + (note && note.id));
  const rb = await kdbx.readBinaries(binAb, binExp.password);
  assert(!!rb[note.id], 'readBinaries 按 item.id 命中二进制映射');
  for (const name of binExp.binaries) assert(!!rb[note.id][name], 'readBinaries 含 ' + name);
  assert(rb[note.id]['img-img1'] === kdbx.bytesToBase64(new Uint8Array(binExp.imgBytes)), 'readBinaries img-img1 字节一致');
  const out = await kdbx.encode(binVault, binExp.password, binAb);
  const outDb = await kdbxweb.Kdbx.load(out, new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(binExp.password)));
  let outEntry = null;
  const walk = (g) => { for (const en of g.entries || []) if (String(en.fields.get('Title')) === note.title) outEntry = en; for (const c of g.groups || []) walk(c); };
  walk(outDb.groups[0]);
  assert(!!outEntry, '输出 KDBX 仍含外部 note 条目');
  for (const name of binExp.binaries) assert(!!outEntry.binaries.get(name), '重编码保留无 PV_Id 条目二进制 ' + name);
}

async function step19_shared_ismarkdown_vector() {
  console.log('[19] 共享向量：isMarkdown 等未知字段往返保留（Android KdbxVaultTest 同读 interop/kdbx-ismarkdown-cases.json）');
  const fs = await import('node:fs');
  const cases = JSON.parse(fs.readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/kdbx-ismarkdown-cases.json', 'utf8'));
  assert(cases.length >= 4, 'isMarkdown 向量 4 条');
  for (let i = 0; i < cases.length; i++) {
    const c = cases[i];
    const item = {
      id: '81818181-0000-4000-8000-' + String(i + 1).padStart(12, '0'),
      type: c.type, title: c.name, favorite: false, tags: [], deleted: false, createdAt: 1, updatedAt: 2,
      fields: { ...c.fields }, entries: [],
    };
    const bytes = await kdbx.encode({ app: 'passvault', format: 1, rev: 1, updatedAt: Date.now(), items: [item] }, PASSWORD);
    const back = (await kdbx.decode(bytes, PASSWORD)).items[0];
    for (const [k, v] of Object.entries(c.expect)) {
      const actual = back.fields[k] === undefined ? null : back.fields[k];
      assert(actual === v, c.name + ' fields.' + k + ' 期望 ' + JSON.stringify(v) + ' 实际 ' + JSON.stringify(actual));
    }
  }
}

async function step18_shared_pvdata_vector() {
  console.log('[18] 共享向量：KDBX PV_Data 非字符串/顶层非对象/_pvNoteOrder/_pvEntries（Android KdbxVaultTest 同读 interop/kdbx-pvdata-cases.json）');
  const fs = await import('node:fs');
  const vaultops = require('../src/lib/vaultops.js');
  const cases = JSON.parse(fs.readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/kdbx-pvdata-cases.json', 'utf8'));
  assert(Array.isArray(cases) && cases.length >= 33, 'kdbx pvdata 共享向量条数：' + cases.length);
  const creds = new kdbxweb.KdbxCredentials(kdbxweb.ProtectedValue.fromString(PASSWORD));
  const db = kdbxweb.Kdbx.create(creds, 'PassVault');
  const root = db.groups[0];
  for (const c of cases) {
    const e = db.createEntry(root);
    e.fields.set('Title', c.name);
    for (const [k, v] of Object.entries(c.kdbxFields || {})) e.fields.set(k, v);
    e.customData = new Map([
      ['PV_Id', { value: 'pvdata-' + c.name }],
      ['PV_Type', { value: 'password' }],
      ['PV_Data', { value: c.pvData }],
    ]);
  }
  const bytes = await db.save();
  const vault = await kdbx.decode(bytes, PASSWORD);
  const eqFields = (a, b) => {
    const ka = Object.keys(a).sort();
    const kb = Object.keys(b).sort();
    if (ka.length !== kb.length) return false;
    return ka.every((k, i) => k === kb[i] && a[k] === b[k]);
  };
  const eqEntries = (a, b) => a.length === b.length
    && a.every((e, i) => e.key === b[i].key && e.value === b[i].value && e.secret === b[i].secret);
  for (const c of cases) {
    const it = vault.items.find((i) => i.title === c.name);
    assert(!!it, '找到条目 ' + c.name);
    // 模拟 service-worker normalizeVault 的 item 级规范化（noteOrder 截断等）
    vaultops.normalizeVaultItemTop(it);
    assert(eqFields(it.fields || {}, c.fields), 'pvdata fields ' + c.name + ' => ' + JSON.stringify(it.fields));
    assert((it.noteOrder == null ? null : it.noteOrder) === c.noteOrder, 'pvdata noteOrder ' + c.name + ' => ' + JSON.stringify(it.noteOrder));
    assert(eqEntries(it.entries || [], c.entries), 'pvdata entries ' + c.name + ' => ' + JSON.stringify(it.entries));
  }
}

async function step17_shared_type_vector() {
  console.log('[17] 共享向量：第三方 KDBX 条目类型判定（Android KdbxVaultTest 同读 interop/kdbx-type-cases.kdbx）');
  const fs = await import('node:fs');
  const kb = fs.readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/kdbx-type-cases.kdbx');
  const exp = JSON.parse(fs.readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/kdbx-type-expected.json', 'utf8'));
  const vault = await kdbx.decode(kb.buffer.slice(kb.byteOffset, kb.byteOffset + kb.byteLength), 'interop-pw');
  assert(Array.isArray(exp) && exp.length >= 7, 'kdbx 类型共享向量条数：' + exp.length);
  for (const e of exp) {
    const it = vault.items.find((i) => i.title === e.title);
    assert(!!it, '找到条目 ' + e.title);
    assert(it.type === e.type, 'kdbx 类型共享 ' + e.title + ' => ' + JSON.stringify(it.type));
  }
}

async function step22_shared_corrupt_vector() {
  console.log('\n[22] 共享向量：损坏/截断 KDBX + KDF 极端值（interop/corrupt-kdbx.json，12 样本两端同读）');
  const fs = await import('node:fs');
  const vec = JSON.parse(fs.readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/corrupt-kdbx.json', 'utf8'));
  assert(vec.samples.length === 12, '共享样本 12 条');
  for (const s of vec.samples) {
    const bytes = Buffer.from(s.b64 || '', 'base64');
    const ab = bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength);
    let rejected = false;
    let msg = '';
    const t0 = Date.now();
    try {
      await kdbx.decode(ab, vec.password);
    } catch (e) {
      rejected = true;
      msg = (e && e.message) || String(e);
    }
    const ms = Date.now() - t0;
    assert(rejected, s.name + ' 必须被拒绝');
    assert(ms < 2000, s.name + ' 快速拒绝（' + ms + 'ms）');
    if (s.name.startsWith('kdf-')) {
      assert(msg.includes('KDF 参数超出安全上限'), s.name + ' 应给出 KDF 上限提示：' + msg.slice(0, 60));
    } else {
      assert(msg === 'KDBX 文件损坏或格式不正确', s.name + ' 损坏类应提示中文损坏文案：' + msg.slice(0, 60));
    }
  }
  const vault = { items: [{ id: 'dddd0001-0000-4000-8000-000000000001', type: 'password', title: 'pw', favorite: false, tags: [], deleted: false, createdAt: 1, updatedAt: 2, fields: { username: 'u', password: 'p' }, entries: [] }] };
  const good = Buffer.from(await kdbx.encode(vault, vec.password));
  let pwMsg = '';
  try {
    await kdbx.decode(good.buffer.slice(good.byteOffset, good.byteOffset + good.byteLength), 'definitely-wrong-password');
  } catch (e) {
    pwMsg = (e && e.message) || String(e);
  }
  assert(pwMsg === '保险库密码错误', '错密码提示保险库密码错误：' + pwMsg);
}

async function step23_shared_kdbx3_kdf_vector() {
  console.log('\n[23] 共享向量：KDBX 3.1 TransformRounds 上限（interop/corrupt-kdbx3.json，两端同读）');
  const fs = await import('node:fs');
  const vec = JSON.parse(fs.readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/corrupt-kdbx3.json', 'utf8'));
  assert(vec.samples.length >= 4, 'KDBX3 共享样本 >= 4 条');
  for (const s of vec.samples) {
    const bytes = Buffer.from(s.b64 || '', 'base64');
    const ab = bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength);
    let rejected = false;
    let msg = '';
    let items = -1;
    const t0 = Date.now();
    try {
      const v = await kdbx.decode(ab, vec.password);
      items = (v.items || []).length;
    } catch (e) {
      rejected = true;
      msg = (e && e.message) || String(e);
    }
    const ms = Date.now() - t0;
    if (s.expect === 'ok') {
      assert(!rejected && items === 1, s.name + ' 正常 KDBX3.1 应成功（items=' + items + '）：' + msg.slice(0, 60));
    } else {
      assert(rejected, s.name + ' 必须被拒绝');
      assert(ms < 2000, s.name + ' 快速拒绝（' + ms + 'ms）');
      if (s.expect === 'kdf-limit') {
        assert(msg.includes('KDF 参数超出安全上限'), s.name + ' 应给出 KDF 上限提示：' + msg.slice(0, 80));
      }
    }
  }
}

main().catch((e) => {
  console.error('\n❌ ' + e.message);
  console.error(e.stack);
  process.exit(1);
});
