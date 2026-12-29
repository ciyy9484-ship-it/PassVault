/**
 * 自动化测试入口：先构建 dist，再依次跑全部单测与浏览器 e2e，汇总结果并写 JSON 报告。
 * 失败套件自动重试（默认 1 次）以区分偶发失败；支持多轮重复运行。
 *
 * 用法:
 *   node test/auto-test.mjs [--rounds N] [--only a,b] [--skip-e2e] [--retry N] [--timeout 秒] [--report 文件]
 * 退出码: 0 全部通过；1 有失败。
 */
import { spawn } from 'node:child_process';
import { mkdirSync, writeFileSync } from 'node:fs';
import path from 'node:path';

const ROOT = path.resolve(import.meta.dirname, '..');
const argv = process.argv.slice(2);
const flag = (name) => argv.includes(name);
const opt = (name, def) => {
  const i = argv.indexOf(name);
  return i >= 0 && i + 1 < argv.length ? argv[i + 1] : def;
};

const ROUNDS = Math.max(1, parseInt(opt('--rounds', '1'), 10) || 1);
const RETRY = Math.max(0, parseInt(opt('--retry', '1'), 10) || 0);
const TIMEOUT_MS = Math.max(10, parseInt(opt('--timeout', '600'), 10) || 600) * 1000;
const SKIP_E2E = flag('--skip-e2e');
const ONLY = (opt('--only', '') || '')
  .split(',')
  .map((s) => s.trim())
  .filter(Boolean);
const REPORT_FILE = path.resolve(ROOT, opt('--report', 'test/tmp/auto-test-report.json'));

const ALL_SUITES = [
  { name: 'fields', file: 'test/fields.mjs', kind: 'unit' },
  { name: 'vault-ops', file: 'test/vault-ops.mjs', kind: 'unit' },
  { name: 'favicon', file: 'test/favicon.mjs', kind: 'unit' },
  { name: 'update', file: 'test/update.mjs', kind: 'unit' },
  { name: 'kdbx-roundtrip', file: 'test/kdbx-roundtrip.mjs', kind: 'unit' },
  { name: 'webdav', file: 'test/webdav.mjs', kind: 'unit' },
  { name: 'edge-cases', file: 'test/edge-cases.mjs', kind: 'unit' },
  { name: 'service-worker', file: 'test/service-worker.mjs', kind: 'unit' },
  { name: 'browser-e2e', file: 'test/browser-e2e.mjs', kind: 'e2e' },
];

const SUITES = ALL_SUITES.filter((s) => {
  if (SKIP_E2E && s.kind === 'e2e') return false;
  if (ONLY.length && !ONLY.includes(s.name)) return false;
  return true;
});

function runNode(file, timeoutMs) {
  return new Promise((resolve) => {
    const child = spawn(process.execPath, [file], { cwd: ROOT, env: process.env });
    let out = '';
    let timedOut = false;
    const append = (d) => {
      out += d.toString();
    };
    child.stdout.on('data', append);
    child.stderr.on('data', append);
    const timer = setTimeout(() => {
      timedOut = true;
      try {
        child.kill('SIGKILL');
      } catch (_) {}
    }, timeoutMs);
    child.on('close', (code) => {
      clearTimeout(timer);
      resolve({ code: timedOut ? 124 : code == null ? 1 : code, out, timedOut });
    });
    child.on('error', (e) => {
      clearTimeout(timer);
      resolve({ code: 1, out: out + '\n' + (e && e.message ? e.message : String(e)), timedOut });
    });
  });
}

function parseResult(out, code) {
  const lines = out.split(/\r?\n/);
  let passed = null;
  let failed = null;
  for (let i = lines.length - 1; i >= 0; i--) {
    const m = /(\d+)\s*通过[，,]\s*(\d+)\s*失败/.exec(lines[i]);
    if (m) {
      passed = Number(m[1]);
      failed = Number(m[2]);
      break;
    }
  }
  if (passed == null && /全部.*通过/.test(out)) {
    passed = lines.filter((l) => /^\s*✓/.test(l)).length;
    failed = 0;
  }
  if (passed == null) {
    passed = lines.filter((l) => /^\s*✓/.test(l)).length;
    failed = code === 0 ? 0 : 1;
  }
  return { passed, failed };
}

function failureLines(out) {
  const lines = out.split(/\r?\n/).filter((l) => l.trim());
  const marked = lines.filter((l) => l.includes('❌'));
  const tail = lines.slice(-30);
  const seen = new Set();
  const merged = [];
  for (const l of [...marked, ...tail]) {
    if (seen.has(l)) continue;
    seen.add(l);
    merged.push(l);
  }
  return merged.slice(0, 40);
}

async function runSuite(suite) {
  let attempt = 0;
  let last = null;
  while (attempt <= RETRY) {
    const t0 = Date.now();
    const res = await runNode(suite.file, TIMEOUT_MS);
    const parsed = parseResult(res.out, res.code);
    const ok = res.code === 0 && parsed.failed === 0;
    last = {
      name: suite.name,
      kind: suite.kind,
      ok,
      code: res.code,
      timedOut: res.timedOut,
      passed: parsed.passed,
      failed: parsed.failed,
      ms: Date.now() - t0,
      attempts: attempt + 1,
      out: res.out,
    };
    if (ok) break;
    attempt++;
    if (attempt <= RETRY) console.log(`     ↻ 重试 ${suite.name}（第 ${attempt + 1} 次）…`);
  }
  last.flaky = last.ok && last.attempts > 1;
  return last;
}

function fmtMs(ms) {
  return (ms / 1000).toFixed(1) + 's';
}

async function main() {
  const startedAt = new Date().toISOString();
  console.log('========== PassVault 浏览器扩展 · 自动化测试 ==========');
  console.log(`套件：${SUITES.map((s) => s.name).join('、')}（共 ${SUITES.length} 个）`);

  const bt0 = Date.now();
  const build = await runNode('build.mjs', 120000);
  if (build.code !== 0) {
    console.error('❌ 构建失败（node build.mjs）：');
    console.error(build.out.split(/\r?\n/).slice(-30).join('\n'));
    process.exit(1);
  }
  console.log(`构建 dist：✓ ${fmtMs(Date.now() - bt0)}`);

  const rounds = [];
  for (let r = 1; r <= ROUNDS; r++) {
    if (ROUNDS > 1) console.log(`\n---------- 第 ${r}/${ROUNDS} 轮 ----------`);
    const results = [];
    for (const suite of SUITES) {
      const res = await runSuite(suite);
      results.push(res);
      const mark = res.ok ? '✓' : '❌';
      const retryNote = res.attempts > 1 ? `（${res.attempts} 次尝试${res.flaky ? '，偶发失败' : ''}）` : '';
      const count = res.ok && res.passed === 0 && res.failed === 0 ? '通过' : `${res.passed} 通过, ${res.failed} 失败`;
      console.log(`  ${mark} ${suite.name.padEnd(16)} ${count.padEnd(18)} ${fmtMs(res.ms)}${retryNote}`);
      if (!res.ok) {
        console.log('     ── 失败详情 ──');
        for (const line of failureLines(res.out)) console.log('     ' + line);
        if (res.timedOut) console.log(`     ⏱ 超时（${TIMEOUT_MS / 1000}s）已终止`);
      }
    }
    rounds.push({ round: r, results });
  }

  const lastRound = rounds[rounds.length - 1];
  const okCount = lastRound.results.filter((x) => x.ok).length;
  const allOk = rounds.every((rd) => rd.results.every((x) => x.ok));

  console.log('\n================== 汇总 ==================');
  for (const rd of rounds) {
    const ok = rd.results.filter((x) => x.ok).length;
    const fail = rd.results.length - ok;
    console.log(`第 ${rd.round} 轮：${ok}/${rd.results.length} 套件通过${fail ? `，${fail} 个失败：` + rd.results.filter((x) => !x.ok).map((x) => x.name).join('、') : ''}`);
  }
  console.log(allOk ? '结果：全部通过 ✅' : `结果：存在失败 ❌（最后一轮 ${okCount}/${lastRound.results.length} 通过）`);

  const report = {
    startedAt,
    finishedAt: new Date().toISOString(),
    rounds: ROUNDS,
    ok: allOk,
    report: rounds.map((rd) => ({
      round: rd.round,
      results: rd.results.map((x) => ({
        name: x.name,
        kind: x.kind,
        ok: x.ok,
        passed: x.passed,
        failed: x.failed,
        ms: x.ms,
        attempts: x.attempts,
        flaky: x.flaky,
        timedOut: x.timedOut,
        failureLines: x.ok ? [] : failureLines(x.out),
      })),
    })),
  };
  try {
    mkdirSync(path.dirname(REPORT_FILE), { recursive: true });
    writeFileSync(REPORT_FILE, JSON.stringify(report, null, 2));
    console.log(`报告：${path.relative(ROOT, REPORT_FILE)}`);
  } catch (e) {
    console.log('报告写入失败：' + e.message);
  }

  process.exit(allOk ? 0 : 1);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
