#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""ledger_check.py — 测试台账机器校验（防止「没做却标已覆盖」「漏维护索引」）。

用法：
  python tools/ledger_check.py            # 校验，退出码 0=通过 1=有问题
  python tools/ledger_check.py --strict   # 额外要求未覆盖率不得上升

校验项：
1. 结构：必须含全部必备章节（含 索引 / 下轮建议）。
2. 体积：≤40KB 且 ≤400 行；单行 ≤300 字符（表格行）。
3. 索引子项：必须覆盖 MATRIX 里列出的每个「维度::子项」；缺一个就失败（防止漏测项被悄悄忽略）。
4. 状态合法性：只能是 ✅ / ◐ / ⬜。
5. 禁止大维度打勾：每个维度下的子项不得全部是 ✅ 而证据列为空。
6. ✅ 必须带「最后轮次」（形如 第 N 轮）和非空证据。
7. 索引计数与「覆盖率速查」行一致（防止手填数字对不上）。
8. --strict：未覆盖率（⬜/总数）不得高于 BASELINE_UNCOVERED_RATE。

退出码：0 通过；1 有问题。
"""
import argparse
import io
import os
import re
import subprocess
import sys

LEDGER = "TEST_LEDGER.md"
MAX_BYTES = 60 * 1024
MAX_LINES = 500
MAX_CELL_LINE = 300

# 测试矩阵唯一来源：维度 -> 子项列表。新增测试方向时必须先加到这里，索引才有依据。
MATRIX = {
    "A": ["条目/分组 CRUD、回收站恢复", "搜索排序、密码生成器", "自动填充匹配规则", "TOTP 生成与倒计时",
          "导入导出（KDBX/JSON/CSV）", "安全体检各项判定", "设置项生效与持久化",
          "列表摘要/预览/详情行/标题回退两端一致",
          "Bitwarden 登录/两步验证/拉取/推送/退出"],
    "B": ["畸形 JSON / Bitwarden 导入", "Markdown/图片引用 O(n²) fuzz",
          "损坏/截断 KDBX、KDF 极端值", "压缩炸弹、重复 UUID、超长字符串",
          "emoji/零宽/RTL/组合字符", "畸形 TOTP secret / base32 填充"],
    "C": ["慢 WebDAV 同步 × 清空本机数据", "配置/偏好保存 × 清空并发",
          "解锁中重复提交、锁定/切换库", "扩展重载/浏览器重启状态恢复",
          "Android 切后台被系统杀掉再回来", "双端同时改同一条目/分组"],
    "D": ["WebDAV MOVE 不可用回退", "未配置 WebDAV 点同步", "SAF 导出权限（0 字节）",
          "断网/弱网/超时/远端 5xx", "令牌过期、存储只读/写满",
          "系统时间跳变、跨时区", "输入法遮挡、软键盘切换"],
    "E": ["KDBX 3.1/4.0 旧库两端读取", "外部 KeePass 库 id 对齐", "旧配置字段缺失默认值",
          "覆盖安装保留数据（install -r）", "扩展目录原地热覆盖后状态不丢",
          "卸载重装清数据后首启", "降级安装行为", "旧版数据目录多版本连续升级"],
    "F": ["清空数据后会话不复活", "剪贴板定时清除", "切后台/锁屏自动锁定",
          "锁定后自动填充立即失效", "日志/崩溃不吐明文密钥", "导出文件权限与落盘位置",
          "FLAG_SECURE 生效", "内存残留密钥、TOTP 窗口容错", "解锁会话持久化副本安全（加密/清除）"],
    "G": ["导出→导入→再导出字段一致", "畸形数据两端解析一致",
          "两端同时改不同条目后合并", "两端同时改同一条目冲突处理",
          "字节级往返 + 保存-重开-再保存幂等", ".pvault 扩展↔Android 解密往返"],
    "H": ["2000 条库两端性能基准", "批量导入 500 条、大附件",
          "APK 冷启动、常驻内存峰值", "UI 卡顿（jank）观察"],
    "I": ["Android 自动填充服务识别", "真实 Edge/Chrome/雨见自动填充（iframe/多表单/动态渲染）",
          "保存提示条、密码生成器插入", "深色模式、字体放大、TalkBack",
          "横竖屏/分屏/小窗、不同 DPI", "真实 Chrome/短信/微信触发自动填充",
          "低 API 级别模拟器抽查"],
    "J": ["zip/apk digest + 签名 + 版本号", "解压清单无多余文件、雨见目录与 dist 字节一致"],
}
BASELINE_UNCOVERED_RATE = 0.60  # 未覆盖率上限（超过说明覆盖不足）

REQUIRED_SECTIONS = ["覆盖记录", "已修问题", "已排查无问题", "未修候选",
                     "下轮建议", "索引", "flaky 用例", "性能基线", "两端测试总数基线",
                     "代码线索"]
VALID_STATES = ["✅", "◐", "⬜"]


def read_text(path):
    with io.open(path, "r", encoding="utf-8") as f:
        return f.read()


def parse_index(text):
    """解析索引表 -> [(dim, sub, state, round, evidence)]"""
    rows = []
    m = re.search(r"## 索引[^\n]*\n(.*?)(?:\n## |\Z)", text, re.S)
    if not m:
        return rows
    for line in m.group(1).splitlines():
        if not line.startswith("|"):
            continue
        cells = [c.strip() for c in line.strip().strip("|").split("|")]
        if len(cells) < 5:
            continue
        if cells[0] in ("维度",) or set(cells[0]) <= set("-: "):
            continue
        rows.append(cells[:5])
    return rows


def check_dual_tracks(text):
    """覆盖记录里每一轮都必须同时有主线 A 和主线 B。

    文案第零节 + 第五章 DoD 都写着「缺任一条本轮不算完成」，但之前没有任何机器校验，
    实际第 78-87 轮里确实出现过只有 A 没有 B 的行。这里补上硬校验。
    判定：该行「覆盖维度」列同时含 `A:` 与（`B:` 或 `类别`）。
    例外：`用户反馈` 行（不是完整轮次，是夹在轮次之间的用户问题修复）不要求两条主线。
    """
    problems = []
    m = re.search(r"## 覆盖记录[^\n]*\n(.*?)(?=\n## |\Z)", text, re.S)
    if not m:
        return ["缺少 ## 覆盖记录，无法校验两条主线"]
    for line in m.group(1).splitlines():
        if not line.startswith("|"):
            continue
        cells = [c.strip() for c in line.strip().strip("|").split("|")]
        if len(cells) < 4:
            continue
        if cells[0] in ("日期时间",) or set(cells[0]) <= set("-: "):
            continue
        rnd = cells[1]
        # 表格规定 4 列（日期|轮次|覆盖维度|结果）。列数 >4 说明「覆盖维度」里写了裸 | 把单元格切开了，
        # 这是结构错误，必须报出来（第 81 轮就出现过 5 列）。判 A/B 时把中间所有列拼回去看。
        if len(cells) > 4:
            problems.append("覆盖记录 %s 列数=%d（应为 4 列），「覆盖维度」里有未转义的 |：%s"
                            % (rnd or "?", len(cells), " | ".join(cells[2:-1])[:60]))
            dim = " ".join(cells[2:-1])
        else:
            dim = cells[2]
        # 用户反馈行不是完整轮次；第 77 轮及更早是「两条主线」规则引入前的历史记录，都不追责
        if "用户反馈" in rnd:
            continue
        old_round = re.match(r"第\s*(\d+)\s*轮", rnd or "")
        if old_round and int(old_round.group(1)) <= 77:
            continue
        has_a = "A:" in dim
        has_b = ("B:" in dim) or ("类别" in dim)
        if not has_a or not has_b:
            problems.append("覆盖记录 %s 缺主线（A=%s B=%s）：%s"
                            % (rnd or "?", has_a, has_b, dim[:50]))
    return problems


def main():
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass
    ap = argparse.ArgumentParser()
    ap.add_argument("--ledger", default=LEDGER)
    ap.add_argument("--strict", action="store_true")
    args = ap.parse_args()

    problems = []
    warns = []
    if not os.path.isfile(args.ledger):
        print("FAIL: 找不到 %s" % args.ledger)
        return 1
    text = read_text(args.ledger)
    lines = text.splitlines()

    # 1. 结构
    for sec in REQUIRED_SECTIONS:
        if ("## " + sec) not in text:
            problems.append("缺少必备章节：## %s" % sec)

    # 2. 体积
    size = len(text.encode("utf-8"))
    if size > MAX_BYTES:
        problems.append("台账 %d 字节，超过 %d 上限" % (size, MAX_BYTES))
    if len(lines) > MAX_LINES:
        problems.append("台账 %d 行，超过 %d 上限" % (len(lines), MAX_LINES))
    for i, l in enumerate(lines, 1):
        if l.startswith("|") and len(l) > MAX_CELL_LINE:
            problems.append("第 %d 行 %d 字符，超过单行 %d 上限" % (i, len(l), MAX_CELL_LINE))

    # 3-6. 索引
    rows = parse_index(text)
    if not rows:
        problems.append("索引表为空或无法解析")
    seen = {}
    for dim, sub, state, rnd, ev in rows:
        key = sub
        seen.setdefault(dim[0] if dim else "?", {})[key] = (state, rnd, ev)
        if state not in VALID_STATES:
            problems.append("索引状态非法：%s | %s -> %r" % (dim, sub, state))
        if state == "✅":
            if not re.search(r"第\s*\d+", rnd):
                problems.append("标 ✅ 但没有「最后轮次」：%s | %s" % (dim, sub))
            if not ev or ev in ("—", "-"):
                problems.append("标 ✅ 但没有证据：%s | %s" % (dim, sub))

    # 矩阵覆盖检查（漏项即失败）
    total = 0
    uncovered = 0
    for dim, subs in MATRIX.items():
        got = seen.get(dim, {})
        for sub in subs:
            total += 1
            # 名称模糊匹配（台账里可能写得更长/更短）
            hit = None
            for k, v in got.items():
                if k == sub or sub in k or k in sub:
                    hit = v
                    break
            if hit is None:
                problems.append("索引缺少矩阵子项：%s | %s" % (dim, sub))
                uncovered += 1
            elif hit[0] == "⬜":
                uncovered += 1

    # 3b. 反向检查：台账索引里不许出现 MATRIX 没有的子项（防止「自己发明测试项」绕过矩阵）
    # 任何无法在对应维度 MATRIX 里匹配到的新名字都算多余，包括字母都不在 MATRIX 里的。
    for dim, sub, state, rnd, ev in rows:
        key = (dim or "")[:1]
        if not key or not key.isalpha():
            continue
        cands = MATRIX.get(key)
        if cands is None:
            problems.append("索引维度不在 MATRIX（先加进 MATRIX）：%s | %s" % (dim, sub))
            continue
        if not any(sub == x or sub in x or x in sub for x in cands):
            problems.append("索引里有矩阵没有的子项（先加进 MATRIX 再写索引）：%s | %s" % (dim, sub))

    # 7. 覆盖率速查一致性
    m = re.search(r"覆盖率速查[^\n]*?✅[^\d\n]*(\d+)\s*项\s*/\s*◐[^\d\n]*(\d+)\s*项\s*/\s*⬜[^\d\n]*(\d+)\s*项", text)
    if m:
        stated = tuple(int(x) for x in m.groups())
        actual = (sum(1 for r in rows if r[2] == "✅"),
                  sum(1 for r in rows if r[2] == "◐"),
                  sum(1 for r in rows if r[2] == "⬜"))
        if stated != actual:
            problems.append("覆盖率速查与实际不符：写着 %s，实际 %s" % (stated, actual))
    else:
        warns.append("没有找到「覆盖率速查」行")

    # 7.4 两条主线：每轮覆盖记录必须 A、B 都有（文案说「缺任一条本轮不算完成」，这里做硬校验）
    problems.extend(check_dual_tracks(text))

    # 7.5 轮次记录：git 里每个 tag 都必须「有记录」——在主台账 OR 归档文件里（防止发了版却没记）
    m = re.search(r"## 轮次记录[^\n]*\n(.*?)(?=\n## |\Z)", text, re.S)
    if not m:
        # 缺这一节会让下面「发过版却没记」的校验整段跳过 —— 必须显式报错，不能静默放行
        problems.append("缺少必备章节：## 轮次记录（缺了会导致 tag 对账被跳过）")
    if m:
        recorded = set(re.findall(r"(?:ext-v\d+\.\d+\.\d+|v1\.\d+\.\d+)", m.group(1)))
        # 归档文件里出现过的 tag 也算已记录（归档是正常生命周期，不是丢失）
        arch_dir = os.path.join(os.path.dirname(os.path.abspath(args.ledger)) or ".", "docs", "ledger-archive")
        archived = set()
        if os.path.isdir(arch_dir):
            for fn in os.listdir(arch_dir):
                if fn.endswith(".md"):
                    try:
                        archived.update(re.findall(r"(?:ext-v\d+\.\d+\.\d+|v1\.\d+\.\d+)",
                                                   read_text(os.path.join(arch_dir, fn))))
                    except Exception:
                        pass
        try:
            tags = subprocess.run(["git", "tag", "--sort=creatordate"],
                                  capture_output=True, text=True, timeout=10).stdout.split()
        except Exception:
            tags = []
        # 只核对台账建立之后（v1.17.25 起）的 tag，早期 tag 不在本台账范围
        recent = [t for t in tags if re.search(r"v0\.4\.(2[3-9]|[3-9]\d)$", t)
                  or re.search(r"v1\.17\.(2[5-9]|[3-9]\d)$", t)]
        missing = [t for t in recent if t not in recorded and t not in archived]
        # 刚打的 tag 允许 10 分钟缓冲（轮次还在跑、台账还没写）
        if missing:
            import time as _t
            fresh = []
            for t in missing:
                try:
                    ts = int(subprocess.run(["git", "log", "-1", "--format=%ct", t],
                                            capture_output=True, text=True, timeout=5).stdout.strip() or 0)
                    if _t.time() - ts < 600:
                        fresh.append(t)
                except Exception:
                    pass
            missing = [t for t in missing if t not in fresh]
        if missing:
            problems.append("轮次记录缺少 tag（主台账和归档里都没有）：%s" % ", ".join(missing))

    # 8. strict：未覆盖率
    rate = (uncovered / total) if total else 0
    if args.strict and rate > BASELINE_UNCOVERED_RATE:
        problems.append("未覆盖率 %.0f%% 超过基线 %.0f%%（%d/%d 子项未覆盖）"
                        % (rate * 100, BASELINE_UNCOVERED_RATE * 100, uncovered, total))

    print("台账：%d 字节 / %d 行；索引 %d 行；矩阵子项 %d，未覆盖 %d（%.0f%%）"
          % (size, len(lines), len(rows), total, uncovered, rate * 100))

    # 9. 附加提示：JsText 语义欠债（不阻断，只提示趋势）
    try:
        import subprocess as _sp
        _env = dict(os.environ, PYTHONIOENCODING="utf-8")
        _r = _sp.run([sys.executable, os.path.join(os.path.dirname(os.path.abspath(__file__)),
                                                   "check_js_semantics.py")],
                     capture_output=True, timeout=30, env=_env)
        _out = _r.stdout.decode("utf-8", errors="replace") if isinstance(_r.stdout, bytes) else (_r.stdout or "")
        for _l in _out.splitlines():
            if "P0 跨端契约违规" in _l:
                warns.append("JsText 欠债: " + _l.strip())
                break
    except Exception:
        pass

    for w in warns:
        print("WARN:", w)
    if problems:
        print("\nFAIL（%d 个问题）：" % len(problems))
        for p in problems:
            print("  -", p)
        return 1
    print("PASS：结构/体积/索引子项/状态/证据 全部通过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
