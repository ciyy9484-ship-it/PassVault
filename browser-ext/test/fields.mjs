/**
 * 字段识别测试：移植自 Android 端 AutofillLogicTest.kt / BrowserLoginTest.kt 的用例。
 * 用法: node test/fields.mjs
 */
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const fs = require('node:fs');
const path = require('node:path');
const fields = require('../src/lib/fields.js');
const vaultops = require('../src/lib/vaultops.js');

let passed = 0;
let failed = 0;

function eq(actual, expected, label) {
  if (actual === expected) {
    passed++;
  } else {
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

// ---------- classifyField ----------

eq(fields.classifyField({ autofillHints: ['username'] }), 'username', 'hint username');
eq(fields.classifyField({ autofillHints: ['current-password'] }), 'password', 'hint current-password');
eq(fields.classifyField({ htmlAutocomplete: 'one-time-code' }), 'otp', 'autocomplete one-time-code');
eq(fields.classifyField({ isPasswordInputType: true }), 'password', 'password input type');
eq(fields.classifyField({ signals: ['请输入账号/邮箱'] }), 'username', '中文 账号/邮箱');
eq(fields.classifyField({ signals: ['登录密码'] }), 'password', '中文 登录密码');
eq(fields.classifyField({ signals: ['动态验证码'] }), 'otp', '中文 动态验证码');
eq(fields.classifyField({ htmlInputType: 'search', signals: ['搜索用户'] }), null, 'search 框不识别');
eq(fields.classifyField({ signals: ['search_account'] }), null, 'search_account 排除');

for (const signal of ['密 码', '登录密码', 'Pass word', 'userPwd']) {
  eq(fields.classifyField({ signals: [signal] }), 'password', `密码信号 ${signal}`);
}
ok(fields.classifyField({ signals: ['bypass code'] }) !== 'password', 'bypass code 不是密码');
ok(fields.classifyField({ signals: ['compass'] }) !== 'password', 'compass 不是密码');
eq(fields.classifyField({ signals: ['支付密码'] }), null, '支付密码不碰');
eq(fields.classifyField({ signals: ['安全码'] }), null, '安全码不碰');

for (const signal of ['one_time_code', 'one time code', 'sms_code', 'sms-code']) {
  eq(fields.classifyField({ signals: [signal] }), 'otp', `OTP 信号 ${signal}`);
}

eq(fields.classifyField({ signals: ['hotel'] }), null, 'hotel 不是用户名');
eq(fields.classifyField({ signals: ['automobile'] }), null, 'automobile 不是用户名');
eq(fields.classifyField({ signals: ['emailAddress'] }), 'username', 'emailAddress 是用户名');
eq(fields.classifyField({ signals: ['mobileNumber'] }), 'username', 'mobileNumber 是用户名');

// ---------- 共享向量：classifyField 空白口径（Android AutofillLogicTest 同读 interop/field-classify-cases.json） ----------

const classifyVec = [
  path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/field-classify-cases.json'),
  path.resolve('android/app/src/test/resources/interop/field-classify-cases.json'),
].find((p) => fs.existsSync(p));
ok(!!classifyVec, '共享向量 field-classify-cases.json 存在');
if (classifyVec) {
  const vec = JSON.parse(fs.readFileSync(classifyVec, 'utf8'));
  for (const c of vec.cases) {
    eq(fields.classifyField(c.input), c.expected, `共享向量 ${c.name}`);
  }
}

// ---------- 共享向量：聚焦字段配对（Android AutofillLogicTest 同读 interop/autofill-pairing-cases.json） ----------

const pairingVec = [
  path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/autofill-pairing-cases.json'),
  path.resolve('android/app/src/test/resources/interop/autofill-pairing-cases.json'),
].find((p) => fs.existsSync(p));
ok(!!pairingVec, '共享向量 autofill-pairing-cases.json 存在');
if (pairingVec) {
  const vec = JSON.parse(fs.readFileSync(pairingVec, 'utf8'));
  for (const c of vec.cases) {
    const got = fields.planFillFields(c.fields, c.active);
    eq(JSON.stringify(got), JSON.stringify(c.expect), `共享向量 ${c.name}`);
  }
}

// ---------- passwordRole ----------

eq(fields.passwordRole(['password']), 'password', 'role password');
eq(fields.passwordRole(['new-password']), 'new', 'role new-password');
eq(fields.passwordRole(['新密码']), 'new', 'role 新密码');
eq(fields.passwordRole(['new_pwd']), 'new', 'role new_pwd');
eq(fields.passwordRole(['confirm_password']), 'confirm', 'role confirm_password');
eq(fields.passwordRole(['确认密码']), 'confirm', 'role 确认密码');
eq(fields.passwordRole(['Repeat password']), 'confirm', 'role Repeat password');
eq(fields.passwordRole(['重复密码']), 'confirm', 'role 重复密码');
eq(fields.passwordRole(['请再次输入密码']), 'confirm', 'role 请再次输入密码');
eq(fields.passwordRole(['retype_password']), 'confirm', 'role retype_password');
eq(fields.passwordRole(['password_again']), 'confirm', 'role password_again');
eq(fields.passwordRole(['password2']), 'confirm', 'role password2');
eq(fields.passwordRole(['current-password']), 'current', 'role current-password');
eq(fields.passwordRole(['原密码']), 'current', 'role 原密码');
eq(fields.passwordRole([]), 'password', 'role 默认');

// ---------- selectPasswordFields ----------

const sel = (...roles) => fields.selectPasswordFields(new Map(roles.map((r, i) => [String(i), r])));
eq(JSON.stringify(sel('password')), '["0"]', '选 password');
eq(JSON.stringify(sel('current')), '["0"]', '选 current');
eq(JSON.stringify(sel('new', 'confirm')), '["0","1"]', '选 new+confirm');
eq(JSON.stringify(sel('current', 'new', 'confirm')), '["1","2"]', '改密表单选 new+confirm');
eq(JSON.stringify(sel('password', 'confirm')), '["0","1"]', '选 password+confirm');
eq(JSON.stringify(sel('new', 'new')), '["0","1"]', '选 new+new');
eq(JSON.stringify(sel('current', 'password')), '[]', 'current+password 不选');
eq(JSON.stringify(sel('current', 'current')), '[]', '两个 current 不选');
eq(JSON.stringify(sel('confirm', 'confirm')), '[]', '两个 confirm 不选');
eq(JSON.stringify(sel('new', 'confirm', 'password')), '[]', '三个密码框不选');
eq(JSON.stringify(fields.selectPasswordFields({})), '[]', '空表单不选');

// ---------- loginOrigin ----------

eq(fields.loginOrigin('github.com'), 'https://github.com', 'origin 裸域');
eq(fields.loginOrigin('GitHub.COM'), 'https://github.com', 'origin 大小写');
eq(fields.loginOrigin('https://github.com/login', null, true), 'https://github.com', 'origin 已存 URL 带路径');
eq(fields.loginOrigin('www.github.com'), 'https://www.github.com', 'origin 保留 www');
eq(fields.loginOrigin('login.github.com'), 'https://login.github.com', 'origin 保留子域');
eq(fields.loginOrigin('github.com:8443'), 'https://github.com:8443', 'origin 保留端口');
eq(fields.loginOrigin('https://github.com:8443', null, true), 'https://github.com:8443', 'origin 已存带端口');
eq(fields.loginOrigin('127.0.0.1', 'http'), 'http://127.0.0.1', 'origin 回环 http');
eq(fields.loginOrigin('localhost', 'http'), 'http://localhost', 'origin localhost http');
eq(fields.loginOrigin('localhost'), 'https://localhost', 'origin localhost https');

eq(fields.loginOrigin(null), null, 'origin null');
eq(fields.loginOrigin(''), null, 'origin 空');
eq(fields.loginOrigin('   '), null, 'origin 空白');
eq(fields.loginOrigin('github.com/login'), null, 'origin 带路径拒绝');
eq(fields.loginOrigin('github.com?x=1'), null, 'origin 带 query 拒绝');
eq(fields.loginOrigin('user:pass@github.com'), null, 'origin 带凭据拒绝');
eq(fields.loginOrigin('github.com\u0000.evil.com'), null, 'origin 控制字符拒绝');
eq(fields.loginOrigin('github.com\\@evil.com'), null, 'origin 反斜杠拒绝');
eq(fields.loginOrigin('https://github.com', 'http'), null, 'origin 协议不一致拒绝');
eq(fields.loginOrigin('example.com', 'http'), null, 'origin 明文公网拒绝');
eq(fields.loginOrigin('http://example.com', null, true), null, 'origin 已存明文公网拒绝');
eq(fields.loginOrigin('not a domain'), null, 'origin 非法域名拒绝');
eq(fields.loginOrigin('github..com'), null, 'origin 空段拒绝');
eq(fields.loginOrigin('-github.com'), null, 'origin 连字符开头拒绝');
eq(fields.loginOrigin('a'.repeat(64) + '.com'), null, 'origin 段超长拒绝');
eq(fields.loginOrigin('a'.repeat(5000)), null, 'origin 超长拒绝');
eq(fields.loginOrigin('https://github.com/login?next=%2F#top', null, true), 'https://github.com', 'origin 已存带 query/hash');
eq(fields.loginOrigin('https://github.com/', null, true), 'https://github.com', 'origin 已存带斜杠');
eq(fields.loginOrigin('https://user@github.com', null, true), null, 'origin 已存带用户名拒绝');

// ---------- 共享向量：loginOrigin 空白口径（Android BrowserLoginTest 同读 interop/login-origin-cases.json） ----------

const originVec = [
  path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/login-origin-cases.json'),
  path.resolve('android/app/src/test/resources/interop/login-origin-cases.json'),
].find((p) => fs.existsSync(p));
ok(!!originVec, '共享向量 login-origin-cases.json 存在');
if (originVec) {
  const vec = JSON.parse(fs.readFileSync(originVec, 'utf8'));
  for (const c of vec.cases) {
    eq(fields.loginOrigin(c.raw, c.scheme, c.stored), c.expected, `共享向量 origin ${c.name}`);
  }
}

// ---------- 共享向量：登录保存账号归一化（Android BrowserLoginTest 同读 interop/login-account-cases.json） ----------
// 权威实现是 service-worker.js decideLogin 的 sanitizeText(String(username)).trim()（content.js 提交前已 JS trim 一次）

const accountVec = [
  path.resolve('..', 'PassVault-v1.14.2', 'android/app/src/test/resources/interop/login-account-cases.json'),
  path.resolve('android/app/src/test/resources/interop/login-account-cases.json'),
].find((p) => fs.existsSync(p));
ok(!!accountVec, '共享向量 login-account-cases.json 存在');
if (accountVec) {
  const vec = JSON.parse(fs.readFileSync(accountVec, 'utf8'));
  for (const c of vec.cases) {
    eq(vaultops.sanitizeText(c.raw).trim(), c.expected, `共享向量 loginAccount ${c.name}`);
  }
}

console.log(`\n${failed === 0 ? '✓' : '❌'} fields: ${passed} 通过, ${failed} 失败`);
process.exit(failed === 0 ? 0 : 1);
