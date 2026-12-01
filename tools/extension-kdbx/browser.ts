import { argon2d, argon2id } from 'hash-wasm';
import * as KdbxWeb from 'kdbxweb/lib/index';

const { CryptoEngine, Consts, KdbxError } = KdbxWeb;
const maxMemoryKiB = 256 * 1024;
const maxWorkKiB = 1024 * 1024;

CryptoEngine.setArgon2Impl(async (password, salt, memorySize, iterations, hashLength, parallelism, type, version) => {
  if (version !== 0x13) throw new KdbxError(Consts.ErrorCodes.Unsupported, 'Argon2 version');
  if (!Number.isSafeInteger(parallelism) || parallelism < 1 || parallelism > 16 ||
      !Number.isSafeInteger(iterations) || iterations < 1 || iterations > 32 ||
      !Number.isSafeInteger(memorySize) || memorySize < 8 * parallelism || memorySize > maxMemoryKiB ||
      memorySize * iterations > maxWorkKiB || hashLength !== 32) {
    throw new KdbxError(Consts.ErrorCodes.Unsupported, 'Argon2 parameters exceed browser limits');
  }
  const hash = type === CryptoEngine.Argon2TypeArgon2d ? argon2d : argon2id;
  const digest = await hash({
    password: new Uint8Array(password), salt: new Uint8Array(salt), memorySize, iterations, hashLength,
    parallelism, outputType: 'binary'
  });
  return digest.buffer;
});

Object.assign(globalThis, { PassVaultKdbxVendor: Object.freeze({ ...KdbxWeb }) });
