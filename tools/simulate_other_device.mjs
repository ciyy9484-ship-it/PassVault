// 模拟另一台设备：读取远端 vault.bin → 解密 → 添加条目 → 重新加密上传
// 用法: node simulate_other_device.mjs <davUrl> <password> <title>
import { webcrypto as crypto } from "node:crypto";

const [davUrl, password, title] = process.argv.slice(2);
const MAGIC = Buffer.from([0x50, 0x56, 0x4c, 0x54]);
const ITERS = 310000;

async function deriveKey(pw, salt, iterations) {
  const base = await crypto.subtle.importKey("raw", new TextEncoder().encode(pw), "PBKDF2", false, ["deriveKey"]);
  return crypto.subtle.deriveKey({ name: "PBKDF2", salt, iterations, hash: "SHA-256" }, base, { name: "AES-GCM", length: 256 }, false, ["encrypt", "decrypt"]);
}

async function decryptFile(pw, bytes) {
  if (Buffer.compare(Buffer.from(bytes.subarray(0, 4)), MAGIC) !== 0) throw new Error("bad magic");
  const salt = bytes.subarray(5, 21), iv = bytes.subarray(25, 37);
  const key = await deriveKey(pw, salt, new DataView(bytes.buffer, bytes.byteOffset).getUint32(21));
  const pt = await crypto.subtle.decrypt({ name: "AES-GCM", iv }, key, bytes.subarray(37));
  return new TextDecoder().decode(pt);
}

async function encryptFile(pw, plain) {
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const key = await deriveKey(pw, salt, ITERS);
  const ct = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, key, new TextEncoder().encode(plain)));
  const out = new Uint8Array(37 + ct.length);
  out.set(MAGIC, 0); out[4] = 1; out.set(salt, 5);
  new DataView(out.buffer).setUint32(21, ITERS);
  out.set(iv, 25); out.set(ct, 37);
  return out;
}

const res = await fetch(davUrl);
if (!res.ok) throw new Error("GET failed " + res.status);
const bytes = new Uint8Array(await res.arrayBuffer());
const vault = JSON.parse(await decryptFile(password, bytes));
console.log("拉取成功，当前条目数:", vault.items.length, "rev:", vault.rev);

vault.items.unshift({
  id: "remote-device-item-" + Date.now(),
  type: "note",
  title,
  favorite: false,
  tags: [],
  deleted: false,
  createdAt: Date.now(),
  updatedAt: Date.now(),
  fields: { content: "这条是「另一台设备」写入的，用来验证跨端解密与合并。" },
  entries: [],
});
vault.rev += 1;
vault.updatedAt = Date.now();

const out = await encryptFile(password, JSON.stringify(vault));
const put = await fetch(davUrl, { method: "PUT", body: out });
console.log("上传:", put.status, "新条目数:", vault.items.length);
