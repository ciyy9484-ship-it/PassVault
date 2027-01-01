/**
 * 网站图标规则测试（对齐 Android 端 ui/Favicon.kt 的 domainFor / normalizeDomain / sourcesFor）。
 * 用法: node test/favicon.mjs
 */
import { createRequire } from 'node:module';
import { readFileSync } from 'node:fs';

const require = createRequire(import.meta.url);
const favicon = require('../src/lib/favicon.js');

let passed = 0;
let failed = 0;

function eq(actual, expected, label) {
  if (actual === expected) passed++;
  else {
    failed++;
    console.error(`❌ ${label}: 期望 ${JSON.stringify(expected)}，实际 ${JSON.stringify(actual)}`);
  }
}

function ok(cond, label) {
  if (cond) passed++;
  else {
    failed++;
    console.error(`❌ ${label}`);
  }
}

// ---------- normalizeDomain ----------
eq(favicon.normalizeDomain('Example.COM'), 'example.com', '小写');
eq(favicon.normalizeDomain('  www.example.com. '), 'example.com', '去 www. 与末尾点');
eq(favicon.normalizeDomain('sub.example.com'), 'sub.example.com', '保留子域名');
eq(favicon.normalizeDomain(null), '', 'null 安全');

// ---------- domainFromUrl ----------
eq(favicon.domainFromUrl('https://example.com/login?x=1'), 'example.com', 'https URL');
eq(favicon.domainFromUrl('http://www.example.com:8080/'), 'example.com', '带端口与 www');
eq(favicon.domainFromUrl('example.com'), 'example.com', '纯域名');
eq(favicon.domainFromUrl('example.com/login'), 'example.com', '域名+路径');
eq(favicon.domainFromUrl('WWW.Example.COM'), 'example.com', '纯域名大写');
eq(favicon.domainFromUrl('http://192.168.1.1:8080'), null, 'IPv4 排除');
eq(favicon.domainFromUrl('192.168.1.1'), null, '纯 IPv4 排除');
eq(favicon.domainFromUrl('http://[::1]:8080'), null, 'IPv6 排除');
eq(favicon.domainFromUrl(''), null, '空串');
eq(favicon.domainFromUrl(null), null, 'null');
eq(favicon.domainFromUrl('localhost'), 'localhost', 'localhost 解析与 Android 一致（isValidDomain 拦下）');
eq(favicon.domainFromUrl('http://localhost:3000'), 'localhost', 'localhost URL 解析');
ok(!favicon.isValidDomain('localhost'), 'localhost 不请求图标服务');

// ---------- domainFor（url / address / host 依次回退） ----------
eq(favicon.domainFor('', 'https://b.example.net/x', 'c.example.org'), 'b.example.net', '跳过空 url 用 address');
eq(favicon.domainFor('192.168.0.1', null, 'panel.example.com'), 'panel.example.com', 'IP 回退到 host');
eq(favicon.domainFor(undefined, undefined, undefined), null, '全部为空');

// ---------- isValidDomain ----------
ok(favicon.isValidDomain('example.com'), '合法域名');
ok(!favicon.isValidDomain('1.2.3.4'), 'IP 非法');
ok(!favicon.isValidDomain('localhost'), '无点非法');
ok(!favicon.isValidDomain('a..b.com'), '连续点非法');
ok(!favicon.isValidDomain('evil.com/x'), '带路径非法');

// ---------- sourcesFor（Bitwarden → Google S2 → DuckDuckGo） ----------
const sources = favicon.sourcesFor('www.Example.com');
eq(sources.length, 3, '三个图标源');
eq(sources[0], 'https://icons.bitwarden.net/example.com/icon.png', 'Bitwarden 源');
eq(sources[1], 'https://www.google.com/s2/favicons?domain=example.com&sz=64', 'Google S2 源');
eq(sources[2], 'https://icons.duckduckgo.com/ip3/example.com.ico', 'DuckDuckGo 源');

// ---------- mimeOfBytes ----------
eq(favicon.mimeOfBytes(new Uint8Array([0x89, 0x50, 0x4e, 0x47])), 'image/png', 'PNG 头');
eq(favicon.mimeOfBytes(new Uint8Array([0xff, 0xd8, 0xff])), 'image/jpeg', 'JPEG 头');
eq(favicon.mimeOfBytes(new Uint8Array([0x47, 0x49, 0x46, 0x38])), 'image/gif', 'GIF 头');
eq(favicon.mimeOfBytes(new Uint8Array([0, 0, 1, 0, 1, 0])), 'image/x-icon', 'ICO 头');
eq(
  favicon.mimeOfBytes(new Uint8Array([0x52, 0x49, 0x46, 0x46, 0, 0, 0, 0, 0x57, 0x45, 0x42, 0x50])),
  'image/webp',
  'WebP 头',
);
eq(favicon.mimeOfBytes(new Uint8Array([1, 2, 3])), '', '未知字节');

// ---------- 共享向量（Android FaviconTest 同读） ----------
{
  const v = JSON.parse(readFileSync('../PassVault-v1.14.2/android/app/src/test/resources/interop/favicon-cases.json', 'utf8'));
  ok(v.domainFor.length >= 20, 'favicon domainFor 共享向量条数：' + v.domainFor.length);
  for (const c of v.domainFor) eq(favicon.domainFor(...c.candidates), c.expect, 'favicon 共享 ' + c.name);
  ok(v.normalizeDomain.length >= 9, 'favicon normalizeDomain 共享向量条数：' + v.normalizeDomain.length);
  for (const c of v.normalizeDomain) eq(favicon.normalizeDomain(c.input), c.expect, 'favicon 共享 ' + c.name);
}

console.log(`\n${failed === 0 ? '✓' : '❌'} favicon: ${passed} 通过, ${failed} 失败`);
process.exit(failed === 0 ? 0 : 1);
