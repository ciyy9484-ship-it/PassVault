#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""check_js_semantics.py — 检查 Android 业务代码是否绕过 JsText 直接使用原生字符串语义。

背景
----
浏览器扩展侧调用的是 JS 原生 `String.prototype.trim()`，其空白集是
WhiteSpace + LineTerminator（含 BOM U+FEFF、NBSP U+00A0、U+2028/2029，不含 U+001C–U+001F）。
Android/Kotlin 的 `trim()` / `isBlank()` / `isNullOrBlank()` 用的是
Character.isWhitespace ∪ isSpaceChar，**恰好相反**：BOM/NBSP 不算空白，U+001C–U+001F 算空白。

历史教训：KdbxVault 的空字段清理曾用 `isNullOrBlank()`，导致同一份 KDBX
在两端解码后 fields 集合不一致（跨端往返不幂等）。

因此所有**参与跨端数据契约**的字符串处理必须走 `data/JsText.kt`。

用法
----
  python tools/check_js_semantics.py              # 报告模式（默认，exit 0）
  python tools/check_js_semantics.py --strict     # 阻断模式：P0 有违规就 exit 1
  python tools/check_js_semantics.py --json       # 机器可读输出
  python tools/check_js_semantics.py --list-p2    # 连同 P2 白名单一起列出

分类
----
- **P0（必须修）**：跨端数据契约相关文件 —— 导入导出、KDBX 编解码、
  Bitwarden 互操作、自动填充解析/匹配、TOTP、字段清洗、标签排序。
  这些地方口径不一致会导致「同一份数据两端结果不同」。
- **P2（白名单，不修）**：单端内部逻辑 —— UI 展示、Prefs、WebDAV 地址拼接、
  URL 策略、更新检查、应用主逻辑。不参与跨端数据契约，改了只增风险。

新增文件默认归为 P0（保守策略），若确实是单端内部，把它加入 P2 白名单并注明理由。
"""
import argparse
import json
import os
import re
import sys

BASE = os.path.join("android", "app", "src", "main", "java", "com", "passvault", "app")

# P0：跨端数据契约（必须走 JsText）
P0_FILES = {
    "data/Interop.kt",
    "data/KdbxVault.kt",
    "data/VaultStore.kt",
    "data/Models.kt",
    "data/NoteFiles.kt",
    "data/SecurityAudit.kt",
    "data/TagOrder.kt",
    "crypto/Totp.kt",
}
P0_PREFIXES = ("bitwarden/", "autofill/", "crypto/", "data/Pvault")

# P2：单端内部（白名单，不参与跨端契约）
P2_FILES = {
    "App.kt",
    "data/Prefs.kt",
    "data/WebDavClient.kt",
    "data/UrlPolicy.kt",
    "data/UpdateChecker.kt",
}
P2_PREFIXES = ("ui/",)

# 检测模式：绕过 JsText 的原生字符串判定
PATTERN = re.compile(
    r"\.trim\(\)"
    r"|\.trimStart\(\)"
    r"|\.trimEnd\(\)"
    r"|\.isBlank\(\)"
    r"|isNullOrBlank\(\)"
)
# 行内允许的豁免标记（在该行或上一行写 // js-semantics-ok: <理由>）
EXEMPT_MARK = "js-semantics-ok"


def classify(rel):
    if rel in P0_FILES or any(rel.startswith(p) for p in P0_PREFIXES):
        return "P0"
    if rel in P2_FILES or any(rel.startswith(p) for p in P2_PREFIXES):
        return "P2"
    return "P0"  # 新文件默认按 P0 处理（保守）


def scan(base):
    findings = []
    for root, _, files in os.walk(base):
        for fn in files:
            if not fn.endswith(".kt"):
                continue
            path = os.path.join(root, fn)
            rel = os.path.relpath(path, base).replace(os.sep, "/")
            if rel == "data/JsText.kt":
                continue
            with open(path, encoding="utf-8") as f:
                lines = f.readlines()
            in_block_comment = False
            for idx, line in enumerate(lines):
                stripped = line.lstrip()
                # 跳过注释行（行注释 / 块注释），避免把文档里的 trim 当成调用
                # 单行完整块注释 /** ... */ 也整行跳过
                is_single_block = stripped.startswith("/*") and "*/" in stripped
                is_comment = (in_block_comment or stripped.startswith("//")
                              or stripped.startswith("*") or is_single_block)
                if "/*" in line and "*/" not in line:
                    in_block_comment = True
                if "*/" in line:
                    in_block_comment = False
                if is_comment:
                    continue
                m = PATTERN.search(line)
                if not m:
                    continue
                # 豁免：本行或上一行有 js-semantics-ok 标记
                if EXEMPT_MARK in line:
                    continue
                if idx > 0 and EXEMPT_MARK in lines[idx - 1]:
                    continue
                findings.append({
                    "file": rel,
                    "line": idx + 1,
                    "match": m.group(0),
                    "code": line.strip()[:160],
                    "category": classify(rel),
                })
    return findings


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default=BASE, help="Kotlin 源码根目录")
    ap.add_argument("--strict", action="store_true", help="P0 有违规时 exit 1")
    ap.add_argument("--json", action="store_true", help="JSON 输出")
    ap.add_argument("--list-p2", action="store_true", help="同时列出 P2 明细")
    args = ap.parse_args()

    if not os.path.isdir(args.base):
        print("ERROR: 找不到源码目录 %s" % args.base, file=sys.stderr)
        return 2

    findings = scan(args.base)
    p0 = [f for f in findings if f["category"] == "P0"]
    p2 = [f for f in findings if f["category"] == "P2"]

    if args.json:
        print(json.dumps({"p0": p0, "p2": p2,
                          "summary": {"p0": len(p0), "p2": len(p2)}}, ensure_ascii=False, indent=2))
    else:
        print("=== JsText 语义检查（Android 业务代码）===")
        print("P0 跨端契约违规: %d 处（%d 个文件）" % (len(p0), len({f['file'] for f in p0})))
        print("P2 单端内部（白名单，不阻断）: %d 处（%d 个文件）"
              % (len(p2), len({f['file'] for f in p2})))
        if p0:
            print()
            print("--- P0 违规明细（应改用 JsText）---")
            for f in p0:
                print("  %-44s:%-4d %-16s %s" % (f["file"], f["line"], f["match"], f["code"][:70]))
        if args.list_p2 and p2:
            print()
            print("--- P2 明细（单端内部，不要求修改）---")
            for f in p2:
                print("  %-44s:%-4d %s" % (f["file"], f["line"], f["code"][:70]))
        print()
        if p0:
            print("结论: P0 尚有 %d 处未收拢到 JsText。" % len(p0))
            if args.strict:
                print("STRICT 模式: 失败（请修复 P0 违规或加 js-semantics-ok 豁免标记）")
                return 1
        else:
            print("结论: P0 全部走 JsText ✅")

    return 1 if (args.strict and p0) else 0


if __name__ == "__main__":
    sys.exit(main())
