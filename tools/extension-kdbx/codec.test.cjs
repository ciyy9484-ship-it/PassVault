const assert = require('node:assert/strict');
const { randomFillSync, webcrypto } = require('node:crypto');
const { readFileSync, writeFileSync } = require('node:fs');
const { resolve } = require('node:path');
const { test } = require('node:test');
const { TextDecoder, TextEncoder } = require('node:util');
const vm = require('node:vm');
const { DOMParser, XMLSerializer } = require('@xmldom/xmldom');

const extension = resolve(__dirname, '../../extension');
const context = vm.createContext({
  crypto: webcrypto, ArrayBuffer, Uint8Array, DOMParser, XMLSerializer, TextDecoder, TextEncoder, URL, URLSearchParams, atob, btoa,
  fetch() { assert.fail('Codec attempted an HTTP request'); }
}, { codeGeneration: { strings: false } });
for (const name of ['vendor/kdbx-bundle.js', 'kdbx.js']) {
  vm.runInContext(readFileSync(resolve(extension, name), 'utf8'), context, { filename: name });
}
const codec = context.PassVaultKdbx;
const v = context.PassVaultKdbxVendor;
const asBrowserBytes = vm.runInContext('Uint8Array.from.bind(Uint8Array)', context);
const vaultOf = (...items) => ({ app: 'passvault', format: 1, rev: 1, updatedAt: 1700000000000, items });
const item = (id, properties = {}) => ({
  id, title: id, type: 'password', favorite: false, deleted: false, tags: [], entries: [], fields: {},
  createdAt: 1700000000123, updatedAt: 1700000000456, ...properties
});
const plain = data => JSON.parse(JSON.stringify(data));
const snapshot = ({ vault }) => plain(vault.items);
const password = 'synthetic-测试';
const dbEntries = db => [...db.getDefaultGroup().allGroupsAndEntries()].filter(o => o instanceof v.KdbxEntry);
const dbEntry = (db, id) => dbEntries(db).find(entry => entry.fields.get('PV_Id') === id);
const read = (bytes, key = password) => codec.read(asBrowserBytes(bytes), key);
const seed = 'JBSWY3DPEHPK3PXP';

let fixture;

test('offline bundle writes Android fields, exact millisecond stamps and tombstones', async () => {
  fixture = await codec.write(vaultOf(
    item('11111111-2222-4333-8444-555555555555', {
      title: '合成 登录', favorite: true, tags: ['测试', '工作'],
      fields: { username: 'tester', password: 'example', url: 'https://example.invalid', notes: '备注', totpSecret: 'jbsw y3dp ehpk 3pxp', vendorKey: 'kept' }
    }),
    item('note', { type: 'note', fields: { content: '合成笔记 ![](monica-image://photo)' } }),
    item('steam', { fields: { totpSecret: 'otpauth://totp/account?issuer=Steam&secret=ABC%20DEF' } }),
    item('gone', { deleted: true }),
    item('custom', { type: 'custom', entries: [{ key: 'token', value: 'synthetic', secret: true }] })
  ), password);
  assert.equal(codec.isKdbx(fixture), true);
  if (process.env.PASSVAULT_SYNTHETIC_EXPORT) writeFileSync(process.env.PASSVAULT_SYNTHETIC_EXPORT, fixture);
  const loaded = await read(fixture);
  if (process.env.PASSVAULT_KOTPASS_SYNTHETIC) {
    const kotpass = await read(readFileSync(process.env.PASSVAULT_KOTPASS_SYNTHETIC));
    assert.deepEqual(snapshot(kotpass), snapshot(loaded));
  }
  const byId = Object.fromEntries(snapshot(loaded).map(it => [it.id, it]));
  const login = byId['11111111-2222-4333-8444-555555555555'];
  assert.equal(login.createdAt, 1700000000123);
  assert.equal(login.updatedAt, 1700000000456);
  assert.equal(login.favorite, true);
  assert.deepEqual(login.tags, ['测试', '工作']);
  assert.deepEqual(login.fields, {
    username: 'tester', password: 'example', url: 'https://example.invalid', notes: '备注', totpSecret: seed, vendorKey: 'kept'
  });
  assert.equal(dbEntry(loaded.db, login.id).fields.get('TOTP'), `otpauth://totp/%E5%90%88%E6%88%90+%E7%99%BB%E5%BD%95?secret=${seed}`);
  assert.equal(byId.note.fields.isMarkdown, '1');
  assert.equal(byId.steam.fields.totpSecret, 'steam://ABCDEF');
  assert.equal(byId.gone.deleted, true);
  assert.equal(dbEntry(loaded.db, 'gone').parentGroup.name, '回收站');
  assert.equal(dbEntry(loaded.db, 'gone').fields.get('PV_Deleted'), '1');
  assert.deepEqual(byId.custom.entries, [{ key: 'token', value: 'synthetic', secret: true }]);
  assert.equal(loaded.db.header.kdfParameters.get('M').value, 32 * 1024 * 1024);
  assert.equal(loaded.db.versionMajor, 4);
});

test('distinguishes wrong key from malformed header, truncation and corrupt blocks', async () => {
  assert.ok(fixture);
  await assert.rejects(read(fixture, 'wrong-key'), { code: 'KDBX_BAD_PASSWORD' });
  const header = v.KdbxHeader.read(new v.BinaryStream(fixture.buffer), new v.KdbxContext({ kdbx: new v.Kdbx() }));
  for (const index of [0, 28, header.endPos + 32, fixture.length - 49, fixture.length - 36]) {
    const bad = fixture.slice();
    bad[index] ^= 1;
    await assert.rejects(read(bad), error => error.code !== 'KDBX_BAD_PASSWORD');
  }
  await assert.rejects(read(fixture.slice(0, -1)), error => error.code !== 'KDBX_BAD_PASSWORD');
});

test('Argon2id edits preserve untouched fields, metadata, histories, timestamps and attachment bytes', async () => {
  const loaded = await read(fixture);
  const { db } = loaded;
  db.setKdf(v.Consts.KdfId.Argon2id);
  db.header.versionMinor = 1;
  db.header.kdfParameters.set('P', v.VarDictionary.ValueType.UInt32, 4);
  db.meta.generator = 'Synthetic Android writer';
  db.meta.desc = 'description';
  db.meta.customData.set('example', { value: 'metadata' });
  const note = dbEntry(db, 'note');
  const sourceGroup = note.parentGroup;
  const customGroup = db.createGroup(sourceGroup, 'nested existing');
  db.move(note, customGroup);
  note.fields.set('User custom', v.ProtectedValue.fromString('keep me'));
  note.customData = new Map([['example', { value: 'entry metadata' }]]);
  const attachment = randomFillSync(new Uint8Array(82_000));
  const image = [133, 127, 88];
  note.binaries.set('att-test:example.bin', await db.binaries.add(asBrowserBytes(attachment)));
  note.binaries.set('img-photo', await db.binaries.add(v.ProtectedValue.fromBinary(asBrowserBytes(image))));
  await db.binaries.add(asBrowserBytes([11, 22, 33]));
  note.pushHistory();
  note.times.lastAccessTime = vm.runInContext('new Date(1700000008000)', context);
  const passkey = db.createEntry(db.getDefaultGroup());
  passkey.fields.set('PV_Id', 'pk');
  passkey.fields.set('PV_Type', 'passkey');
  passkey.fields.set('PV_Data', '{"privateKey":"synthetic","rpId":"example.invalid"}');
  passkey.fields.set('Extension Data', 'unchanged');
  const alien = db.createEntry(db.getDefaultGroup());
  alien.fields.set('PV_Id', 'alien');
  alien.fields.set('PV_Type', 'future-type');
  alien.fields.set('Title', 'Original');
  const nestedTrash = db.createGroup(db.getGroup(db.meta.recycleBinUuid), 'nested trash');
  const inferredDeleted = db.createEntry(nestedTrash);
  inferredDeleted.fields.set('PV_Id', 'nested-deleted');
  const src = await read(new Uint8Array(await db.save()));
  const before = snapshot(src);
  assert.equal(before.find(it => it.id === 'nested-deleted').deleted, true);
  const edited = before.map(it => it.id === 'note' ? { ...it, updatedAt: it.updatedAt + 1234, fields: { ...it.fields, content: 'updated' } }
    : it.id === 'alien' ? { ...it, title: 'ignore a same-time edit' }
    : it.id === 'steam' ? { ...it, deleted: true } : it);
  // The app may omit locally unknown entries. The database remains their source of truth.
  const after = await read(await codec.write(vaultOf(...edited.filter(it => it.id !== 'pk')), password, src.db));
  assert.equal(after.db.header.versionMinor, 1);
  assert.equal(after.db.header.kdfParameters.get('P'), 4);
  assert.equal(after.db.meta.generator, 'Synthetic Android writer');
  assert.equal(after.db.meta.desc, 'description');
  assert.equal(after.db.meta.customData.get('example').value, 'metadata');
  assert.deepEqual(snapshot(after).find(it => it.id === 'pk'), before.find(it => it.id === 'pk'));
  assert.equal(dbEntry(after.db, 'pk').fields.get('Extension Data'), 'unchanged');
  assert.equal(dbEntry(after.db, 'alien').fields.get('Title'), 'Original');
  assert.equal(dbEntry(after.db, 'steam').fields.get('PV_Deleted'), '1');
  assert.equal(dbEntry(after.db, 'steam').parentGroup.uuid.id, after.db.meta.recycleBinUuid.id);
  const newNote = dbEntry(after.db, 'note');
  assert.equal(newNote.parentGroup.uuid.id, customGroup.uuid.id);
  assert.equal(newNote.times.lastAccessTime.getTime(), 1700000008000);
  assert.equal(newNote.fields.get('Notes'), 'updated');
  assert.equal(newNote.fields.get('User custom').getText(), 'keep me');
  assert.equal(newNote.customData.get('example').value, 'entry metadata');
  assert.equal(newNote.history.length, 1);
  assert.match(newNote.history[0].fields.get('Notes'), /合成笔记/);
  assert.deepEqual(new Uint8Array(newNote.binaries.get('att-test:example.bin').value), attachment);
  assert.deepEqual(Array.from(newNote.binaries.get('img-photo').value.getBinary()), image);
  assert.equal(after.db.binaries.getAll().length, 3);
  const cached = snapshot(after).find(it => it.id === 'note');
  assert.deepEqual(cached.fields, { content: 'updated', isMarkdown: '1', atts: '[{"id":"test","name":"example.bin"}]' });
  assert.deepEqual(Object.keys(cached), ['id', 'type', 'title', 'favorite', 'tags', 'deleted', 'createdAt', 'updatedAt', 'fields', 'entries']);
});

test('rejects unsafe Argon2 allocation before creating a WASM buffer', async () => {
  const { db } = await read(fixture);
  db.header.kdfParameters.set('M', v.VarDictionary.ValueType.UInt64, new v.Int64(1024 * 1024 * 1024));
  await assert.rejects(db.save(), /Argon2 parameters exceed browser limits/);
});
