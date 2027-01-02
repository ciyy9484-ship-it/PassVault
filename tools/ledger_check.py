#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""ledger_check.py — 测试台账机器校验（防止「没做却标已覆盖」「漏维护索引」「编造证据」）。

用法：
  python tools/ledger_check.py                 # 校验，退出码 0=通过 1=有问题
  python tools/ledger_check.py --strict        # 额外要求未覆盖率不得高于基线（默认已开）
  python tools/ledger_check.py --no-verify-evidence  # 跳过文件系统/git 真实性校验（仅调试用）

校验项：
 1. 结构：必须含全部必备章节（含 轮次记录 / 索引 / 下轮建议）。
 2. 体积：≤60KB 且 ≤500 行；单行 ≤300 字符。
 3. 表格结构：覆盖记录/已修问题/已排查无问题/未修候选/代码线索/性能基线/轮次记录 列数必须正确。
 4. 索引子项：必须覆盖 MATRIX 里列出的每个「维度::子项」（缺一个就 FAIL），且不得出现 MATRIX 之外的自造子项。
 5. MATRIX 防缩水：MATRIX 内容哈希必须与 tools/matrix.lock 一致（防止改小矩阵降低门槛）。
 6. 状态合法性 + ✅ 必须带「最后轮次」和非空证据。
 7. 覆盖率速查数字与索引一致；未覆盖率按「⬜ 计 1、◐ 计 0.5」计算，不得高于基线。
 8. 两条主线：覆盖记录每一轮必须同时有 A 与 B。
 9. 时间真实性（★2027-01-02 新增）：覆盖记录的起止时间必须满足
      a) 结束时间不得晚于当前时间（+5 分钟缓冲）；
      b) 结束时间与 evidence.md 的 mtime 相差 ≤30 分钟（台账不能比证据早写完）；
      c) 开始时间与 round-* 目录名里编码的时刻相差 ≤30 分钟；
      d) 单轮时长 ≤150 分钟；
      e) 相邻两轮时间不得重叠（按开始时间排序后逐对检查）。
10. 证据真实性（★新增）：台账里出现的每个 round-YYYYMMDD-HHmm 目录都必须真实存在。
11. commit 真实性（★新增）：已修问题/轮次记录里写的每个 commit hash 都必须在 git 对象库里查得到。
12. 修复数量自洽（★新增）：覆盖记录写「修 N」的，已修问题表里对应的版本行数不得少于 N。
13. 轮次记录：git 里每个（台账建立后的）tag 都必须有记录。

退出码：0 通过；1 有问题。
"""
import argparse
import hashlib
import io
import json
import os
import re
import subprocess
import sys
from datetime import datetime, timedelta

LEDGER = "TEST_LEDGER.md"
MAX_BYTES = 60 * 1024
MAX_LINES = 500
MAX_CELL_LINE = 300

# 证据根目录（Capy 每轮把 UI dump / logcat / 复现脚本放这里）
DEFAULT_EVIDENCE_ROOT = os.path.expanduser("~/.capy/work/passvault-test-evidence")

# 时间校验从第几轮开始强制（更早的轮次没有独立证据目录，无法交叉验证）
TIME_CHECK_MIN_ROUND = 78

# 测试矩阵唯一来源：维度 -> 子项列表。新增测试方向时必须先加到这里，并同步更新 tools/matrix.lock。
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

# 未覆盖率上限：⬜ 计 1、◐ 计 0.5。当前实际约 8%，留出余量但要求逐月收敛。
BASELINE_UNCOVERED_RATE = 0.25

REQUIRED_SECTIONS = ["覆盖记录", "已修问题", "已排查无问题", "未修候选",
                     "下轮建议", "索引", "flaky 用例", "性能基线", "两端测试总数基线",
                     "代码线索", "轮次记录"]

# 需要校验列数的表：章节名 -> (期望列数, 允许的例外说明)
TABLE_SPECS = {
    "覆盖记录": 4,
    "已修问题": 4,
    "已排查无问题": 4,
    "未修候选": 4,
    "代码线索": 5,
    "flaky 用例": 3,
    "性能基线": 4,
    "两端测试总数基线": 4,
    "轮次记录": 5,
}

VALID_STATES = ["✅", "◐", "⬜"]

# 回归时效：一个 ✅ 子项超过这么多轮没碰，就重新进入「欠账队列」
STALE_ROUNDS = 6

ROUND_DIR_RE = re.compile(r"round-(\d{8})-(\d{4})")
COMMIT_RE = re.compile(r"\b([0-9a-f]{7,40})\b")


def read_text(path):
    with io.open(path, "r", encoding="utf-8") as f:
        return f.read()


def section_rows(text, section):
    """取某章节下的表格数据行（跳过表头与分隔行），返回 [(line_no, cells)]。"""
    m = re.search(r"## " + re.escape(section) + r"[^\n]*\n(.*?)(?=\n## |\Z)", text, re.S)
    if not m:
        return []
    out = []
    for line in m.group(1).splitlines():
        if not line.startswith("|"):
            continue
        cells = [c.strip() for c in line.strip().strip("|").split("|")]
        if not cells:
            continue
        if set("".join(cells)) <= set("-: "):
            continue
        if cells[0] in ("日期时间", "日期", "轮次", "用例", "指标", "端", "维度", "现象"):
            continue
        out.append((line, cells))
    return out


def build_backlog(text):
    """生成「欠账队列」，按**实际紧迫度**排序（不是简单的状态优先级）。

    背景：64 个子项、每轮只能推进 1–2 个 → 走完一圈要 30–60 轮。
    所以「6 轮没碰就算超期」在数学上不可能全部满足，一刀切会把队列变成
    永远清不完的噪音。这里改成按「距上次验证的轮数」分档：

      P0  ⬜ 未覆盖                —— 从没做过，最高优先
      P1  ◐ 部分 且 >10 轮没碰      —— 做了一半还长期搁置，最容易藏 bug
      P2  ✅ 且 >60 轮没碰          —— 太久没回归，可能已被后续改动破坏
      P3  ◐ 部分（≤10 轮）          —— 最近做过一半，不急
      P4  ✅ 且 20–60 轮没碰        —— 中期回归
      P5  ✅ 且 ≤20 轮没碰          —— 近期验证过，最低优先

    同档内按 age 降序（越久没碰越靠前）。**刚做过的不许再排前面**。
    """
    CUR = 0
    for line, cells in section_rows(text, "覆盖记录"):
        m = re.match(r"第\s*(\d+)\s*轮", cells[1] if len(cells) > 1 else "")
        if m:
            CUR = max(CUR, int(m.group(1)))

    rows = []
    lastdim = ""
    for line, cells in section_rows(text, "索引"):
        if len(cells) < 5:
            continue
        if cells[0] and cells[0][0].isalpha():
            lastdim = cells[0][0]
        if not lastdim:
            continue
        sub, state, rnd, ev = cells[1], cells[2], cells[3], cells[4]
        m = re.search(r"第\s*(\d+)\s*轮", rnd or "")
        last = int(m.group(1)) if m else 0
        age = (CUR - last) if last else 999
        # 「◐ 悬挂超时」判定：在索引证据里数它出现过几个不同的轮次。
        # 一个 ◐ 被碰过 ≥2 次还停在 ◐，说明每次只做一点、永远补不完（2027-01-02 实测 7 个 ◐ 都这样）。
        touches = sorted({int(x) for x in re.findall(r"第\s*(\d+)\s*轮", ev or "")})
        hang = (state == "◐" and len(touches) >= 2)
        # blocked：外部条件做不了（缺设备/缺 App），在证据备注写 `blocked:` 可豁免强制置顶
        blocked = bool(re.search(r"blocked[:：]", ev or "", re.I))

        # 统一「紧迫度分数」排序（越低越紧迫）：
        #   0-1   ⬜ 未覆盖
        #   2     悬挂 ◐（碰过 ≥2 次仍未完成）—— 强制置顶补完，否则永远停在 ◐
        #   10+age ◐ 部分（正常）
        #   20+age ✅ 已验（正常）
        #   +200  近 3 轮刚做过（压后，防同项连续回炉）
        if state == "⬜":
            if blocked:
                score, label, pri = 300, "⬜未覆盖(blocked)", 0
            else:
                score, label, pri = 0, "⬜未覆盖", 0
        elif hang and not blocked:
            score, label, pri = 2, "◐悬挂待收口", 1
        elif state == "◐":
            score = (10 + age) if age > 3 else (200 + age)
            label, pri = "◐部分", (1 if score < 40 else 2)
        else:  # ✅
            score = (20 + age) if age > 3 else (210 + age)
            label, pri = "✅已验", (1 if score < 40 else (2 if score < 80 else 3))
        rows.append({"dim": lastdim, "sub": sub, "state": state, "label": label,
                     "last": last, "age": age, "pri": pri, "score": score,
                     "hang": hang, "blocked": blocked, "touches": len(touches), "evidence": ev})
    rows.sort(key=lambda x: (x["score"], x["dim"]))
    return CUR, rows


def cmd_next(text, count=6):
    """--next：打印本轮建议做的子项清单（给 Capy 开场直接用）。"""
    CUR, rows = build_backlog(text)
    print("当前轮次：第 %d 轮" % CUR)
    if not rows:
        print("没有欠账。")
        return 0

    hang = [r for r in rows if r.get("hang") and not r.get("blocked")]
    blocked_n = sum(1 for r in rows if r.get("blocked"))
    print("=== 欠账分层 ===")
    print("  P0 %-34s %d 项" % ("⬜ 未覆盖（从没做过）", sum(1 for r in rows if r["pri"] == 0)))
    if hang:
        print("  P1 %-34s %d 项  ← 强制收口，别再只做一半" % ("◐ 悬挂待收口（碰过≥2次仍未完成）", len(hang)))
    other_p1 = sum(1 for r in rows if r["pri"] == 1) - len(hang)
    if other_p1:
        print("  P1 %-34s %d 项" % ("其他未完成", other_p1))
    print("  P2 %-34s %d 项" % ("✅ 超期 >60 轮", sum(1 for r in rows if r["pri"] == 2)))
    print("  P3 %-34s %d 项" % ("近期（≤20 轮）", sum(1 for r in rows if r["pri"] == 3)))
    if blocked_n:
        print("  （其中 %d 项标了 blocked，已豁免置顶）" % blocked_n)

    # 维度均衡：同一维度最多占 2 个名额，避免一个维度占满整轮。
    picked, per_dim = [], {}
    for r in rows:
        if len(picked) >= count:
            break
        if per_dim.get(r["dim"], 0) >= 2:
            continue
        picked.append(r)
        per_dim[r["dim"]] = per_dim.get(r["dim"], 0) + 1
    for r in rows:
        if len(picked) >= count:
            break
        if r not in picked:
            picked.append(r)

    print("\n=== 本轮必做（前 %d 项，同一维度最多 2 项）===" % count)
    for i, r in enumerate(picked, 1):
        age = "从未" if r["last"] == 0 else "%d 轮前" % r["age"]
        print("  %d. [P%d %s] %s | %s   (最后：%s)"
              % (i, r["pri"], r["label"], r["dim"], r["sub"], age))
    print("\n分配：前 2 项 → 主线 A（跨端对比）；第 3–4 项 → 主线 B（真机暴力，按维度选类别）。")
    print("做完务必更新 `## 索引` 对应行（状态+轮次+证据），否则下轮还会排在前面。")
    return 0


def parse_index(text):
    """解析索引表 -> [(dim, sub, state, round, evidence)]"""
    rows = []
    for line, cells in section_rows(text, "索引"):
        if len(cells) < 5:
            continue
        if cells[0] == "维度":
            continue
        rows.append(cells[:5])
    return rows


def matrix_fingerprint():
    """MATRIX 的稳定指纹：子项总数 + 内容 sha256（排序后 JSON）。"""
    canon = json.dumps(MATRIX, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    total = sum(len(v) for v in MATRIX.values())
    return total, hashlib.sha256(canon.encode("utf-8")).hexdigest()


def check_matrix_lock():
    """MATRIX 防缩水：内容哈希必须与 tools/matrix.lock 一致。"""
    problems = []
    lock_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "matrix.lock")
    total, digest = matrix_fingerprint()
    if not os.path.isfile(lock_path):
        problems.append("缺少 tools/matrix.lock（MATRIX 基线指纹文件）。"
                        "首次启用请运行：python tools/ledger_check.py --write-matrix-lock")
        return problems
    try:
        lock = json.loads(read_text(lock_path))
    except Exception as e:
        problems.append("tools/matrix.lock 解析失败：%s" % e)
        return problems
    if lock.get("sha256") != digest:
        problems.append(
            "MATRIX 内容被改动（锁定 %s 项/%s…，实际 %s 项/%s…）。"
            "矩阵是防漏测闸门，缩小矩阵等于降低验收标准。"
            "如确需新增测试方向：人工更新 MATRIX 后运行 --write-matrix-lock 并单独提交，"
            "在 commit message 写明新增了什么。"
            % (lock.get("count"), str(lock.get("sha256"))[:8], total, digest[:8]))
    elif lock.get("count") != total:
        problems.append("MATRIX 子项数不符（lock=%s，实际=%d）" % (lock.get("count"), total))
    return problems


def check_round_names_subitem(text):
    """每轮覆盖记录必须点名至少一个 MATRIX 里的具体子项。

    防「写了等于没写」：像「A:回归验证」「B:跑了一些场景」这种泛泛描述，
    既无法对应索引，也无法证明真的做了某个子项 —— 必须 FAIL。
    """
    problems = []

    def keywords(s):
        """把子项名拆成可用于粗匹配的片段：优先按分隔符切，再退回 4 字滑窗。"""
        out = set()
        for part in re.split(r"[、，,/／（）()×+ ]", s):
            part = part.strip()
            if len(part) >= 3:
                out.add(part)
        # 4 字滑窗兜底（处理「合并算法」「安全体检」这类被别的词包住的情况）
        for i in range(len(s) - 3):
            frag = s[i:i + 4]
            if not re.search(r"[、，,/／（）()×+ ]", frag):
                out.add(frag)
        return out

    allsubs = [(dim, s, keywords(s)) for dim, subs in MATRIX.items() for s in subs]
    for line, cells in section_rows(text, "覆盖记录"):
        if len(cells) < 4:
            continue
        rnd = cells[1]
        m = re.match(r"第\s*(\d+)\s*轮", rnd or "")
        if not m or int(m.group(1)) <= 77:
            continue
        dim = cells[2]
        hit = any(kw and kw in dim for _d, _s, kws in allsubs for kw in kws)
        if not hit:
            problems.append("覆盖记录 %s 没有点名任何 MATRIX 子项（「%s」太笼统，无法对应索引）"
                            % (rnd, dim[:60]))
    return problems


def check_dual_tracks(text):
    """覆盖记录里每一轮都必须同时有主线 A 和主线 B。"""
    problems = []
    rows = section_rows(text, "覆盖记录")
    if not rows:
        return ["缺少 ## 覆盖记录，无法校验两条主线"]
    for line, cells in rows:
        if len(cells) < 4:
            continue
        rnd = cells[1]
        dim = cells[2]
        if len(cells) > 4:
            dim = " ".join(cells[2:-1])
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


def check_table_columns(text):
    """所有关键表的列数必须正确 —— 坏行会让整张表在渲染时错位，人眼也不容易发现。"""
    problems = []
    lines = text.splitlines()
    for section, expect in TABLE_SPECS.items():
        m = re.search(r"## " + re.escape(section) + r"[^\n]*\n(.*?)(?=\n## |\Z)", text, re.S)
        if not m:
            continue
        for line in m.group(1).splitlines():
            if not line.startswith("|"):
                continue
            cells = [c.strip() for c in line.strip().strip("|").split("|")]
            if not cells or set("".join(cells)) <= set("-: "):
                continue
            if cells[0] in ("日期时间", "日期", "轮次", "用例", "指标", "端", "维度", "现象"):
                continue
            if len(cells) != expect:
                # 找出行号方便定位
                try:
                    ln = lines.index(line) + 1
                except ValueError:
                    ln = -1
                problems.append("%s 第 %s 行列数=%d（应为 %d）：%s"
                                % (section, ln if ln > 0 else "?", len(cells), expect, line[:60]))
    return problems


def parse_span(cell):
    """从「2027-01-02 02:26–02:50」解析出 (start_dt, end_dt)；跨天也能处理。"""
    m = re.search(r"(\d{4}-\d{2}-\d{2})\s+(\d{2}):(\d{2})\s*[–\-~—]\s*(\d{2}):(\d{2})", cell)
    if not m:
        return None
    d, sh, sm, eh, em = m.groups()
    try:
        start = datetime.strptime("%s %s:%s" % (d, sh, sm), "%Y-%m-%d %H:%M")
        end = datetime.strptime("%s %s:%s" % (d, eh, em), "%Y-%m-%d %H:%M")
    except ValueError:
        return None
    if end < start:  # 跨零点
        end += timedelta(days=1)
    return start, end


def get_commit_times():
    """每轮台账 commit 的提交时间 -> {轮次: datetime}。用 git log 里「第 N 轮」的 docs commit。"""
    out = {}
    ok, log = git_ok(["log", "--format=%H|%ad|%s", "--date=format:%Y-%m-%d %H:%M", "--", "TEST_LEDGER.md"])
    if not ok:
        return out
    for line in log.splitlines():
        parts = line.split("|", 2)
        if len(parts) < 3:
            continue
        _h, when, subject = parts
        m = re.search(r"第\s*(\d+)\s*轮", subject)
        if not m:
            continue
        try:
            dt = datetime.strptime(when.strip(), "%Y-%m-%d %H:%M")
        except ValueError:
            continue
        out.setdefault(int(m.group(1)), dt)
    return out


def check_times(text, evidence_root, commit_times=None):
    """时间真实性：台账写的时间必须能被 git commit 时间与文件系统证据交叉验证。"""
    problems = []
    warnings = []
    commit_times = commit_times or {}
    rows = section_rows(text, "覆盖记录")
    parsed = []
    now = datetime.now()
    for line, cells in rows:
        if len(cells) < 4:
            continue
        rnd_m = re.match(r"第\s*(\d+)\s*轮", cells[1] or "")
        if not rnd_m:
            continue  # 用户反馈行不按轮次校验
        rnd = int(rnd_m.group(1))
        span = parse_span(cells[0])
        if not span:
            problems.append("覆盖记录第 %d 轮日期时间格式无法解析：%r" % (rnd, cells[0][:50]))
            continue
        start, end = span
        parsed.append((rnd, start, end, cells[0]))

        if rnd < TIME_CHECK_MIN_ROUND:
            continue

        # a) 不得写未来时间
        if end > now + timedelta(minutes=5):
            problems.append("覆盖记录第 %d 轮结束时间 %s 晚于当前时间 %s（台账不能预填未来时间）"
                            % (rnd, end.strftime("%H:%M"), now.strftime("%H:%M")))

        # d) 单轮时长
        if (end - start) > timedelta(minutes=150):
            problems.append("覆盖记录第 %d 轮时长 %d 分钟，超过单轮 90 分钟上限（+60 缓冲）"
                            % (rnd, int((end - start).total_seconds() / 60)))

        # b) 与「本轮台账 commit」时间交叉验证 —— 这是最硬的锚点：
        #    台账只能在本轮结束后写，所以 commit 时间必须 >= 声称的结束时间。
        cd = commit_times.get(rnd)
        if cd is not None:
            lag = (cd - end).total_seconds() / 60.0
            if lag > 15:
                problems.append(
                    "覆盖记录第 %d 轮声称结束 %s，但本轮台账 commit 时间是 %s（晚 %d 分钟）——"
                    "结束时间不能早于提交时间 15 分钟以上，看起来是预填的未来时间"
                    % (rnd, end.strftime("%H:%M"), cd.strftime("%H:%M"), int(lag)))
            elif lag < -60:
                warnings.append("覆盖记录第 %d 轮声称结束 %s，但 commit 在 %s（早 %d 分钟），"
                                "请确认该轮记录是否被后续覆盖"
                                % (rnd, end.strftime("%H:%M"), cd.strftime("%H:%M"), int(-lag)))

        # c) 与证据目录交叉验证：目录必须存在，evidence.md 必须存在
        #    注意：证据目录一般写在「结果」列（最后一列），也可能在覆盖维度里，所以整行找。
        dirs = ROUND_DIR_RE.findall(line)
        dname = None
        for h, mi in dirs:
            dname = "round-%s-%s" % (h, mi)
            break
        if not dname:
            problems.append("覆盖记录第 %d 轮没有写证据目录 round-YYYYMMDD-HHmm" % rnd)
            continue
        ev = os.path.join(evidence_root, dname, "evidence.md")
        if not os.path.isfile(ev):
            problems.append("覆盖记录第 %d 轮的证据 %s/evidence.md 不存在" % (rnd, dname))
            continue
        # 起始时间与目录名编码时刻交叉验证
        try:
            d_start = datetime.strptime("%s %s" % (h, mi), "%Y%m%d %H%M")
            if abs((start - d_start).total_seconds()) > 30 * 60:
                problems.append(
                    "覆盖记录第 %d 轮写的开始时间 %s，但证据目录名是 %s（相差 %d 分钟，上限 30）"
                    % (rnd, start.strftime("%H:%M"), dname, int(abs((start - d_start).total_seconds()) / 60)))
        except ValueError:
            pass

    # e) 相邻轮次不得重叠
    parsed.sort(key=lambda x: x[1])
    for (r1, s1, e1, c1), (r2, s2, e2, c2) in zip(parsed, parsed[1:]):
        if r2 < TIME_CHECK_MIN_ROUND:
            continue
        if s2 < e1 - timedelta(minutes=5):
            problems.append("覆盖记录第 %d 轮 %s 与第 %d 轮 %s 时间重叠（同一台 16384 不可能并行跑两轮）"
                            % (r1, c1, r2, c2))
    return problems, warnings


def check_evidence_dirs(text, evidence_root):
    """台账里出现的每个 round-* 目录都必须真实存在。"""
    problems = []
    seen = set()
    for h, mi in ROUND_DIR_RE.findall(text):
        dname = "round-%s-%s" % (h, mi)
        if dname in seen:
            continue
        seen.add(dname)
        if not os.path.isdir(os.path.join(evidence_root, dname)):
            problems.append("证据目录不存在：%s（台账引用了它，但 %s 下没有）"
                            % (dname, evidence_root))
    return problems


def git_ok(args):
    """跑一条 git 命令。Windows 上 git 输出是 UTF-8，但 Python 默认按 GBK 解码，
    遇到中文提交信息会抛 UnicodeDecodeError 并让整条校验静默失效 —— 必须显式指定编码。"""
    try:
        r = subprocess.run(["git"] + args, capture_output=True, text=True, timeout=15,
                           encoding="utf-8", errors="replace")
        return r.returncode == 0, (r.stdout or "").strip()
    except Exception:
        return False, ""


def commit_exists(h):
    if not re.fullmatch(r"[0-9a-f]{7,40}", h):
        return True  # 不是 hash 形态（比如「未发版」）不校验
    ok, _ = git_ok(["cat-file", "-e", h + "^{commit}"])
    return ok


def check_commits(text):
    """已修问题 / 轮次记录 里写的 commit 必须真实存在。"""
    problems = []
    for section, col in (("已修问题", 2), ("轮次记录", 2)):
        for line, cells in section_rows(text, section):
            if len(cells) <= col:
                continue
            cell = cells[col]
            for h in COMMIT_RE.findall(cell):
                if not commit_exists(h):
                    problems.append("%s 里的 commit %s 在 git 里不存在（伪造或写错）：%s"
                                    % (section, h, line[:70]))
    return problems


def check_index_updated(text):
    """索引「最后轮次」不能落后于覆盖记录里实际做的轮次。

    2027-01-02 实测：Capy 会在覆盖记录里写「A:I 横竖屏…」，但索引里那一行
    的「最后轮次」还停在旧值。结果 --next 会把它当成长期没做，反复排到最前面，
    造成同一子项两三轮回炉，真正超期的项反而排不上。
    """
    problems = []
    CUR = 0
    for line, cells in section_rows(text, "覆盖记录"):
        m = re.match(r"第\s*(\d+)\s*轮", cells[1] if len(cells) > 1 else "")
        if m:
            CUR = max(CUR, int(m.group(1)))
    if CUR < 109:
        return problems

    # 收集覆盖记录里每轮点名到的子项关键词 -> 最大轮次
    idx_rows = []
    lastdim = ""
    for line, cells in section_rows(text, "索引"):
        if len(cells) < 5:
            continue
        if cells[0] and cells[0][0].isalpha():
            lastdim = cells[0][0]
        idx_rows.append((lastdim, cells[1], cells[3]))

    def has_phrase(haystack, phrase):
        """子项名要「成块」出现才算命中——避免 '低 API' 这种短词误伤别处的顺带提及。
        规则：名称按分隔符切段，至少一段（≥4 字）完整出现在覆盖维度里。"""
        for part in re.split(r"[、，,/／（）()×+ ]", phrase):
            part = part.strip()
            if len(part) >= 4 and part in haystack:
                return True
        return False

    stale = []
    for dim, sub, rnd in idx_rows:
        m = re.search(r"第\s*(\d+)\s*轮", rnd or "")
        rec = int(m.group(1)) if m else 0
        newest = 0
        for line, cells in section_rows(text, "覆盖记录"):
            mm = re.match(r"第\s*(\d+)\s*轮", cells[1] if len(cells) > 1 else "")
            if not mm or int(mm.group(1)) <= rec:
                continue
            if has_phrase(cells[2] if len(cells) > 2 else "", sub):
                newest = max(newest, int(mm.group(1)))
        if newest > rec:
            stale.append("%s | %s：索引记第 %d 轮，但覆盖记录显示第 %d 轮做过"
                         % (dim, sub[:22], rec, newest))
    if stale:
        problems.append("索引「最后轮次」未更新（会让 --next 反复排同一项）：" + "；".join(stale[:4]))
        if len(stale) > 4:
            problems.append("…另有 %d 个子项同样未更新" % (len(stale) - 4))
    return problems


def check_partial_hang(text):
    """◐ 部分覆盖不能无限悬挂：碰过 ≥2 次、且距最后一次已 >8 轮仍停在 ◐，必须解释。

    2027-01-02 实测 7 个 ◐ 全都处于「每轮碰一点、永远补不完」状态——
    因为 --next 只看「多久没碰」，每碰一次就刷新轮次，它永远排后面、永远收不了口。
    现在 --next 会把悬挂项强制置顶；这条校验防止它被忽略到超时。
    """
    problems = []
    CUR, rows = build_backlog(text)
    if CUR < 109:
        return problems
    for r in rows:
        if r.get("blocked") or r["state"] != "◐":
            continue
        if r.get("hang") and r["age"] > 8:
            problems.append("◐ 悬挂超 8 轮未收口：%s | %s（碰过 %d 次，最后第 %d 轮）"
                            "——要么本轮补成 ✅，要么在索引备注写 `blocked: 原因`"
                            % (r["dim"], r["sub"][:30], r["touches"], r["last"]))
    return problems[:5]


def check_reverse_acceptance(text):
    """反向验收（R1–R8）：每轮至少 3 项，且要能看出是哪几项。

    背景：100+ 轮所有验收都是正向的（证明「做的能用」），没有任何机制证明
    「没做到的会被发现」。时间伪造、坏行、证据路径不存在全是事后被外部查出。
    这里要求覆盖记录的结果列写明做了哪几项 R（如 `R1,R4,R5`）。
    """
    problems = []
    CUR = 0
    for line, cells in section_rows(text, "覆盖记录"):
        m = re.match(r"第\s*(\d+)\s*轮", cells[1] if len(cells) > 1 else "")
        if m:
            CUR = max(CUR, int(m.group(1)))
    if CUR < 109:  # 从第 109 轮起要求（规则新增于第 108 轮后）
        return problems

    missing = []
    for line, cells in section_rows(text, "覆盖记录"):
        m = re.match(r"第\s*(\d+)\s*轮", cells[1] if len(cells) > 1 else "")
        if not m:
            continue
        rnd = int(m.group(1))
        if rnd < 109:
            continue
        result = cells[-1]
        found = set(re.findall(r"\bR([1-8])\b", result))
        if len(found) < 3:
            missing.append("第 %d 轮只记录了 %d 项反向验收（%s），要求 ≥3"
                           % (rnd, len(found), ",".join(sorted("R" + x for x in found)) or "无"))
    if missing:
        problems.extend(missing[:5])
        if len(missing) > 5:
            problems.append("…还有 %d 轮缺反向验收记录" % (len(missing) - 5))
    return problems


def check_user_perspective(text):
    """用户视角交付标准（U1–U6）：每轮至少 1 项，一个季度内 6 项全覆盖。

    正文字段（U1 数据不丢 / U2 升级不坏 / U3 操作步骤 / U4 错误提示 / U5 多设备 / U6 隐私）。
    """
    problems = []
    CUR = 0
    for line, cells in section_rows(text, "覆盖记录"):
        m = re.match(r"第\s*(\d+)\s*轮", cells[1] if len(cells) > 1 else "")
        if m:
            CUR = max(CUR, int(m.group(1)))
    if CUR < 109:
        return problems

    covered = set()
    recent_missing = []
    for line, cells in section_rows(text, "覆盖记录"):
        m = re.match(r"第\s*(\d+)\s*轮", cells[1] if len(cells) > 1 else "")
        if not m:
            continue
        rnd = int(m.group(1))
        if rnd < 109:
            continue
        result = cells[-1]
        found = set(re.findall(r"\bU([1-6])\b", result))
        covered.update(found)
        if not found:
            recent_missing.append(rnd)
    if recent_missing:
        problems.append("第 %s 轮没有记录用户视角验证（U1–U6 至少 1 项）"
                        % ",".join(str(x) for x in recent_missing[:5]))

    # 防偏科：U1「数据不丢」最好做，会被反复挑；U2/U5/U6 更难但更重要。
    # 从第 117 轮起（规则生效 8 轮后）要求至少碰过一项冷门项。
    hard = {"2", "5", "6"}
    hard_seen = covered & hard
    if CUR >= 117 and not hard_seen:
        problems.append("用户视角只做了好做的项（U1/U3/U4），U2 升级兼容 / U5 多设备 / "
                        "U6 隐私安全 一项都没覆盖过——这三项最容易出「用户直接卸载」级别的问题")

    # 全覆盖：规则生效 30 轮后要求 U1–U6 全碰过
    if CUR >= 139:
        miss = [str(i) for i in range(1, 7) if str(i) not in covered]
        if miss:
            problems.append("用户视角 U1–U6 从未覆盖：U%s" % ",U".join(miss))
    return problems


def check_realistic_scale(text):
    """真实规模测试：每 5 轮至少做 1 次，且要留性能基线证据。

    背景：之前 89 轮设备库始终只有 79 项，性能退化/深层文件夹/分页边界永远测不到。
    2027-01-02 起 16384 已换成 ~1339 项真实规模库。这条校验防止「换了库但还是不测」。
    """
    problems = []
    CUR = 0
    for line, cells in section_rows(text, "覆盖记录"):
        m = re.match(r"第\s*(\d+)\s*轮", cells[1] if len(cells) > 1 else "")
        if m:
            CUR = max(CUR, int(m.group(1)))
    if CUR < 104:  # 从第 104 轮开始要求（题库换库是第 103 轮之后）
        return problems

    # 找最近一次「真实规模」记录。
    # 注意：不能只匹配「2000 条」——历史上第 48/68 轮的「扩展 2000 条库复测」是扩展侧的
    # 窄口径基准，不是设备上的真实规模库，用它会让校验永远通过。必须匹配明确的规模标记。
    # 只认「性能基线」表里的记录 —— 这是大库实测的固定落点。
    # 不认覆盖记录/已排查无问题里的顺带提及：那些只是「用大库跑了个小测试」，
    # 不等于做了完整的六项性能检查（冷启动/内存/滚动/搜索/文件夹/同步）。
    scale_kw = re.compile(r"1339 项|真实规模库|rv2000|2000 条导入")
    last = 0
    for line, cells in section_rows(text, "性能基线"):
        if not scale_kw.search(line):
            continue
        m = re.search(r"第\s*(\d+)\s*轮", line)
        # 性能基线行可能写「第 104 轮后」或「（第 104 轮…）」；取所有轮次号里最大的
        nums = [int(x) for x in re.findall(r"第\s*(\d+)\s*轮", line)]
        if nums:
            last = max(last, max(nums))
    if last == 0:
        problems.append("从未做过「真实规模测试」（1339 项大库 / 2000 条），"
                        "或做了但没写进台账——请按提示词「三之二」节执行并记录")
    elif CUR - last > 5:
        problems.append("距上次真实规模测试已 %d 轮（第 %d 轮），超过 5 轮上限"
                        % (CUR - last, last))
    return problems


def check_fix_count(text):
    """覆盖记录写「修 N」的：已修问题表里必须有 N 行能对上。
    优先按结果列里的版本号匹配；结果列没写版本号时，按「已修问题表里该轮次相邻的版本」退化为
    「本轮结果提到修 N」→ 已修问题表总行数至少要有 N 行新增，否则直接判 FAIL。
    """
    problems = []
    fixed_rows = section_rows(text, "已修问题")
    for line, cells in section_rows(text, "覆盖记录"):
        if len(cells) < 4:
            continue
        rnd = cells[1]
        result = cells[-1]
        m = re.search(r"修\s*(\d+)\s*(?:个)?", result)
        if not m:
            continue
        n = int(m.group(1))
        if n == 0:
            continue
        versions = set(re.findall(r"(?:ext-v\d+\.\d+\.\d+|v1\.\d+\.\d+)", result))
        if not versions:
            # 结果列没写版本号 → 无法精确对账，但至少要能证明「有修过东西」
            problems.append("覆盖记录 %s 声称「修 %d」但结果列没写版本号（无法核对已修问题表）：%s"
                            % (rnd, n, result[:60]))
            continue
        hit = 0
        for _, fc in fixed_rows:
            if len(fc) >= 4 and any(v in fc[3] for v in versions):
                hit += 1
        if hit < n:
            problems.append("覆盖记录 %s 声称「修 %d」，但已修问题表里版本 %s 只有 %d 行"
                            % (rnd, n, "/".join(sorted(versions)), hit))
    return problems


def main():
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass
    ap = argparse.ArgumentParser()
    ap.add_argument("--ledger", default=LEDGER)
    ap.add_argument("--strict", action="store_true", help="（保留兼容；未覆盖率默认已强制）")
    ap.add_argument("--evidence-root", default=os.environ.get("CAPY_EVIDENCE_ROOT", DEFAULT_EVIDENCE_ROOT))
    ap.add_argument("--no-verify-evidence", action="store_true",
                    help="跳过文件系统/git 真实性校验（仅在无法访问证据目录时临时使用）")
    ap.add_argument("--write-matrix-lock", action="store_true", help="写入/更新 tools/matrix.lock")
    ap.add_argument("--next", action="store_true",
                    help="打印本轮该做的子项清单（按 ⬜ → ◐ → 超期✅ 排序），不做校验")
    ap.add_argument("--next-count", type=int, default=6, help="--next 输出几项（默认 6）")
    args = ap.parse_args()

    if args.write_matrix_lock:
        total, digest = matrix_fingerprint()
        lock_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "matrix.lock")
        with io.open(lock_path, "w", encoding="utf-8", newline="\n") as f:
            json.dump({"count": total, "sha256": digest, "note": "MATRIX 基线指纹；改动矩阵须人工更新此文件并单独提交"},
                      f, ensure_ascii=False, indent=2)
            f.write("\n")
        print("已写入 %s：%d 项 / %s" % (lock_path, total, digest))
        return 0

    problems = []
    warns = []
    if not os.path.isfile(args.ledger):
        print("FAIL: 找不到 %s" % args.ledger)
        return 1
    text = read_text(args.ledger)
    lines = text.splitlines()

    if args.next:
        return cmd_next(text, args.next_count)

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

    # 3. 所有关键表的列数
    problems.extend(check_table_columns(text))

    # 4-6. 索引
    rows = parse_index(text)
    if not rows:
        problems.append("索引表为空或无法解析")
    seen = {}
    for dim, sub, state, rnd, ev in rows:
        seen.setdefault(dim[0] if dim else "?", {})[sub] = (state, rnd, ev)
        if state not in VALID_STATES:
            problems.append("索引状态非法：%s | %s -> %r" % (dim, sub, state))
        if state == "✅":
            if not re.search(r"第\s*\d+", rnd):
                problems.append("标 ✅ 但没有「最后轮次」：%s | %s" % (dim, sub))
            if not ev or ev in ("—", "-"):
                problems.append("标 ✅ 但没有证据：%s | %s" % (dim, sub))

    # 5. MATRIX 防缩水
    problems.extend(check_matrix_lock())

    # 矩阵覆盖检查（漏项即失败）
    total = 0
    uncovered_hard = 0
    uncovered_soft = 0
    for dim, subs in MATRIX.items():
        got = seen.get(dim, {})
        for sub in subs:
            total += 1
            hit = None
            for k, v in got.items():
                if k == sub or sub in k or k in sub:
                    hit = v
                    break
            if hit is None:
                problems.append("索引缺少矩阵子项：%s | %s" % (dim, sub))
                uncovered_hard += 1
            elif hit[0] == "⬜":
                uncovered_hard += 1
            elif hit[0] == "◐":
                uncovered_soft += 1

    # 3b. 反向检查：索引里不许出现 MATRIX 没有的子项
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

    # 8. 两条主线
    problems.extend(check_dual_tracks(text))
    # 8b. 每轮必须点名具体子项（防泛泛描述）
    problems.extend(check_round_names_subitem(text))

    if not args.no_verify_evidence:
        # 9. 时间真实性
        p, w = check_times(text, args.evidence_root, get_commit_times())
        problems.extend(p)
        warns.extend(w)
        # 10. 证据目录存在性
        problems.extend(check_evidence_dirs(text, args.evidence_root))
        # 11. commit 真实性
        problems.extend(check_commits(text))
        # 12. 修复数量自洽
        problems.extend(check_fix_count(text))
        # 12b. 真实规模测试时效
        problems.extend(check_realistic_scale(text))
        # 12b2. 索引最后轮次是否跟得上覆盖记录（只提示不阻断：
        # 覆盖记录里的「顺带提及」和「专门做」机器分不清，硬 FAIL 会大量误报）
        warns.extend(check_index_updated(text))
        # 12b3. ◐ 悬挂超时（碰过≥2次且 >8 轮未收口）
        problems.extend(check_partial_hang(text))
        # 12c. 反向验收（R1–R8）
        problems.extend(check_reverse_acceptance(text))
        # 12d. 用户视角交付（U1–U6）
        problems.extend(check_user_perspective(text))

    # 13. 轮次记录 vs git tag
    m = re.search(r"## 轮次记录[^\n]*\n(.*?)(?=\n## |\Z)", text, re.S)
    if m:
        recorded = set(re.findall(r"(?:ext-v\d+\.\d+\.\d+|v1\.\d+\.\d+)", m.group(1)))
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
        ok, out = git_ok(["tag", "--sort=creatordate"])
        tags = out.split() if ok else []
        # 只核对台账建立之后（v1.17.25 起）的 tag
        recent = [t for t in tags if re.search(r"v0\.4\.(2[3-9]|[3-9]\d)$", t)
                  or re.search(r"v1\.17\.(2[5-9]|[3-9]\d)$", t)]
        missing = [t for t in recent if t not in recorded and t not in archived]
        if missing:
            import time as _t
            fresh = []
            for t in missing:
                ok2, out2 = git_ok(["log", "-1", "--format=%ct", t])
                try:
                    if ok2 and _t.time() - int(out2) < 600:
                        fresh.append(t)
                except Exception:
                    pass
            missing = [t for t in missing if t not in fresh]
        if missing:
            problems.append("轮次记录缺少 tag（主台账和归档里都没有）：%s" % ", ".join(missing))

    # 8. 未覆盖率（⬜ 计 1、◐ 计 0.5）
    effective = uncovered_hard + 0.5 * uncovered_soft
    rate = (effective / total) if total else 0
    if rate > BASELINE_UNCOVERED_RATE:
        problems.append("未覆盖率 %.1f%% 超过基线 %.0f%%（⬜%d / ◐%d / 共 %d 项，◐ 按半项计）"
                        % (rate * 100, BASELINE_UNCOVERED_RATE * 100, uncovered_hard, uncovered_soft, total))

    print("台账：%d 字节 / %d 行；索引 %d 行；矩阵子项 %d，✅%d / ◐%d / ⬜%d；加权未覆盖率 %.1f%%"
          % (size, len(lines), len(rows), total,
             total - uncovered_hard - uncovered_soft, uncovered_soft, uncovered_hard, rate * 100))

    # 附加提示：JsText 语义欠债（不阻断，只提示趋势）
    try:
        _env = dict(os.environ, PYTHONIOENCODING="utf-8")
        _r = subprocess.run([sys.executable, os.path.join(os.path.dirname(os.path.abspath(__file__)),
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
    print("PASS：结构/体积/列数/索引/矩阵锁定/时间/证据/commit/覆盖率 全部通过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
