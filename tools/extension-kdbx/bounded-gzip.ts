import { Gunzip, gzipSync as compress } from 'fflate';

const maxExpandedBytes = 128 * 1024 * 1024;
const chunkSize = 16 * 1024;

export function gzipSync(bytes: Uint8Array): Uint8Array {
  if (bytes.length > maxExpandedBytes) throw new Error('KDBX payload exceeds browser limit');
  return compress(bytes);
}

export function gunzipSync(bytes: Uint8Array): Uint8Array {
  if (bytes.length < 18) throw new Error('Truncated KDBX gzip stream');
  const expected = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength).getUint32(bytes.length - 4, true);
  if (expected > maxExpandedBytes) throw new Error('KDBX gzip stream exceeds browser limit');

  let length = 0;
  const chunks: Uint8Array[] = [];
  const gunzip = new Gunzip(chunk => {
    length += chunk.length;
    if (length > expected) throw new Error('Invalid KDBX gzip size');
    chunks.push(chunk);
  });
  // Keep the eight-byte footer together in the last chunk.
  let offset = 0;
  while (offset + chunkSize < bytes.length - 8) {
    gunzip.push(bytes.subarray(offset, offset + chunkSize));
    offset += chunkSize;
  }
  gunzip.push(bytes.subarray(offset), true);
  if (length !== expected) throw new Error('Invalid KDBX gzip size');
  if (chunks.length === 1) return chunks[0];
  const data = new Uint8Array(length);
  offset = 0;
  for (const chunk of chunks) {
    data.set(chunk, offset);
    offset += chunk.length;
  }
  return data;
}
