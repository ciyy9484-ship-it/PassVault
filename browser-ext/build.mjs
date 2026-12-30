/**
 * 构建脚本：把 src/ 打包到 dist/
 *
 * 为什么需要打包：MV3 的 content script 不能是 ES module，且 kdbxweb / hash-wasm 是 npm 包。
 * 用 esbuild 把每个入口单独打成 IIFE，依赖内联进产物，避免运行时加载顺序问题。
 *
 * 用法：node build.mjs [--watch]
 */
import * as esbuild from 'esbuild';
import { cpSync, mkdirSync, rmSync, existsSync, writeFileSync } from 'node:fs';
import path from 'node:path';

const SRC = 'src';
const DIST = 'dist';
const watch = process.argv.includes('--watch');

// 1x1 透明 PNG（图标占位；真实图标放 src/icons/ 会被覆盖）
const PLACEHOLDER_PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==',
  'base64',
);

/** 原样复制的静态文件（.js 由 esbuild 生成，不在此列） */
const STATIC_FILES = [
  'manifest.json',
  'background/offscreen.html',
  'popup/popup.html',
  'popup/popup.css',
  'popup/tablet.js',
  'options/options.html',
  'content/content.css',
];

function copyStatic() {
  for (const rel of STATIC_FILES) {
    const from = path.join(SRC, rel);
    if (!existsSync(from)) continue;
    const to = path.join(DIST, rel);
    mkdirSync(path.dirname(to), { recursive: true });
    cpSync(from, to);
  }
  const iconDir = path.join(DIST, 'icons');
  mkdirSync(iconDir, { recursive: true });
  for (const size of [16, 32, 48, 128]) {
    const name = `icon-${size}.png`;
    const from = path.join(SRC, 'icons', name);
    const to = path.join(iconDir, name);
    if (existsSync(from)) cpSync(from, to);
    else if (!existsSync(to)) writeFileSync(to, PLACEHOLDER_PNG);
  }
  // kdbxweb 的 UMD 浏览器包：offscreen.html 用 <script> 直接加载，避免 esbuild 把 Node 分支的 require("crypto") 打进来
  const kdbxwebDist = path.join('node_modules', 'kdbxweb', 'dist', 'kdbxweb.min.js');
  if (existsSync(kdbxwebDist)) {
    const to = path.join(DIST, 'background', 'kdbxweb.min.js');
    mkdirSync(path.dirname(to), { recursive: true });
    cpSync(kdbxwebDist, to);
  }
}

const commonOptions = {
  bundle: true,
  target: ['chrome116'],
  platform: 'browser',
  logLevel: 'info',
  minify: false,
  sourcemap: false,
  legalComments: 'none',
  define: { 'process.env.NODE_ENV': '"production"' },
};

const builds = [
  // service worker 必须是 ES module（manifest 里 "type": "module"）
  {
    ...commonOptions,
    format: 'esm',
    entryPoints: [path.join(SRC, 'background/service-worker.js')],
    outfile: path.join(DIST, 'background/service-worker.js'),
  },
  // offscreen document：kdbxweb 需要 DOMParser / XMLSerializer，只有 DOM 环境才有
  {
    ...commonOptions,
    format: 'iife',
    entryPoints: [path.join(SRC, 'background/offscreen.js')],
    outfile: path.join(DIST, 'background/offscreen.js'),
  },
  // content script：不能是 module，必须 IIFE
  {
    ...commonOptions,
    format: 'iife',
    entryPoints: [path.join(SRC, 'content/content.js')],
    outfile: path.join(DIST, 'content/content.js'),
  },
  {
    ...commonOptions,
    format: 'iife',
    entryPoints: [path.join(SRC, 'popup/popup.js')],
    outfile: path.join(DIST, 'popup/popup.js'),
  },
  {
    ...commonOptions,
    format: 'iife',
    entryPoints: [path.join(SRC, 'options/options.js')],
    outfile: path.join(DIST, 'options/options.js'),
  },
];

async function main() {
  rmSync(DIST, { recursive: true, force: true });
  mkdirSync(DIST, { recursive: true });

  if (watch) {
    const contexts = await Promise.all(builds.map((b) => esbuild.context(b)));
    await Promise.all(contexts.map((c) => c.watch()));
    console.log('watching...');
  } else {
    await Promise.all(builds.map((b) => esbuild.build(b)));
  }
  copyStatic();
  console.log('build ok → dist/');
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
