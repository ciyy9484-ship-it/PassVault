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

async function main() {
  const fs = await import('node:fs');
  fs.mkdirSync(OUT_DIR, { recursive: true });
  await step1_encode();
  await step2_pykeepass_read();
  await step3_pykeepass_write();
  await step4_repack();
  console.log('\n全部交叉验证通过 ✅');
}

main().catch((e) => {
  console.error('\n❌ ' + e.message);
  console.error(e.stack);
  process.exit(1);
});
