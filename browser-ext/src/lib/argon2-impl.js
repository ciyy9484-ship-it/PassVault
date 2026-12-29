/**
 * 浏览器侧的 Argon2 实现注入：kdbxweb 不内置 Argon2，必须由宿主提供。
 * hash-wasm 的 argon2 把 wasm 内联在 JS 里（无外部 fetch），可在扩展页面直接跑。
 * 需要在任何 KDBX 操作之前 import 本模块一次。
 */
import { argon2d, argon2id } from 'hash-wasm';

/** kdbxweb 的 Argon2Fn 签名 → hash-wasm */
const impl = async function (password, salt, memory, iterations, length, parallelism, type) {
  const kind = type === 2 ? argon2id : argon2d; // 0 = Argon2d, 2 = Argon2id
  const hash = await kind({
    password: new Uint8Array(password),
    salt: new Uint8Array(salt),
    parallelism,
    iterations,
    memorySize: memory, // KiB
    hashLength: length,
    outputType: 'binary',
  });
  return hash.buffer.slice(hash.byteOffset, hash.byteOffset + hash.byteLength);
};

globalThis.__pvArgon2 = impl;
export default impl;
