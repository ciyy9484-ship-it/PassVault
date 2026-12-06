#!/usr/bin/env python3
"""PassVault MuMu UI 自动化小工具：解决「dump 一次、盲点多次」导致的定位不准。

核心原则：每次 tap 都重新 dump UI 并立即在**同一坐标系**里取中心点点击；
点击前校验节点仍存在、坐标落在当前屏幕范围内。不等键盘/动画收完就点旧坐标，
是此前一连串「误触密码生成器/点进桌面推荐页」的根因。

用法（默认 adb=SDK 里的 adb.exe，serial=127.0.0.1:16384，可用环境变量覆盖）：
  PV_SERIAL=127.0.0.1:16384 python tools/pv_ui.py <命令> [参数]

命令：
  find <正则> [字段]        列出匹配节点（text 或 content-desc），带序号/类名/中心点
  tap <正则> [序号]         重新 dump → 立即点击第 N 个匹配（默认第 0 个）
  taptext <正则> <文本>     点击节点 → input text → 收起键盘（KEYCODE_ESCAPE）
  txt <正则>                打印节点当前文本（读输入框内容用）
  wait <正则> [秒]          轮询等待节点出现（默认 15 秒），出现即退出 0
  exists <正则>             存在则退出 0，否则退出 1
  dump [输出文件]           保存一份当前 UI dump
  rot                       打印 wm size 与最近一次 dump 的朝向（竖屏/横屏）
  fixrot                    锁定系统为竖屏（accelerometer_rotation=0, user_rotation=0）
  app [包名]                把 App 拉回前台（默认 com.passvault.app；误退出到桌面/系统设置时先用它）
  key <键码>                发送 keyevent（4=返回 111=收键盘 66=回车）
  back                      等价 key 4
  tapxy <x> <y>             裸点击（已知准确坐标时用）
  swipe <x1> <y1> <x2> <y2> [毫秒]

匹配语义：正则对 text / content-desc 做 re.search；以 = 开头表示完全相等。
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ADB = os.environ.get(
    "PV_ADB",
    r"C:/Users/17207/.zcode/workspace/draft-d63e3f82-33a4-49a5-9ad1-5f8bba12d64a/buildenv/android-sdk/platform-tools/adb.exe",
)
SERIAL = os.environ.get("PV_SERIAL", "127.0.0.1:16384")


def adb(*args, timeout=30):
    return subprocess.run(
        [ADB, "-s", SERIAL, *args], capture_output=True, timeout=timeout
    )


def sh(cmd, timeout=30):
    return adb("shell", cmd, timeout=timeout)


def dump_xml() -> str:
    """强制取一份新的 UI dump。/dev/tty 偶发返回缓存层级，失败时回落 sdcard 文件。"""
    for attempt in range(3):
        r = adb("exec-out", "uiautomator", "dump", "/dev/tty")
        out = r.stdout.decode("utf-8", "replace")
        if "<hierarchy" in out:
            return clean_xml(out)
        sh("uiautomator dump /sdcard/pv_ui.xml", timeout=20)
        out = sh("cat /sdcard/pv_ui.xml").stdout.decode("utf-8", "replace")
        if "<hierarchy" in out:
            return clean_xml(out)
        time.sleep(0.8 * (attempt + 1))
    raise RuntimeError("uiautomator dump 三次失败（界面可能正在动画中）")


def clean_xml(out: str) -> str:
    """dump 尾部可能带 uiautomator 的提示行（junk after document element）：
    截到最后一个 </hierarchy>，并把 GUI dump 里常见的 \\r 控制字符引用清掉。"""
    i = out.rfind("</hierarchy>")
    if i != -1:
        out = out[: i + len("</hierarchy>")]
    return re.sub(r"&#(\d+);", lambda m: f"&#x{int(m.group(1)):x};", out)


def parse_bounds(s):
    m = re.fullmatch(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", s or "")
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    return (x1, y1, x2, y2)


def nodes():
    root = ET.fromstring(dump_xml())
    out = []
    for el in root.iter("node"):
        b = parse_bounds(el.get("bounds"))
        if not b:
            continue
        x1, y1, x2, y2 = b
        if x2 <= x1 or y2 <= y1:
            continue  # 不可见/零面积节点跳过
        out.append(
            {
                "text": el.get("text") or "",
                "desc": el.get("content-desc") or "",
                "cls": (el.get("class") or "").split(".")[-1],
                "center": ((x1 + x2) // 2, (y1 + y2) // 2),
                "bounds": b,
            }
        )
    return out


def matches(pattern, ns=None):
    ns = ns or nodes()
    if pattern.startswith("="):
        want = pattern[1:]
        return [n for n in ns if pattern_ok_exact(n, want)]
    rx = re.compile(pattern)
    return [n for n in ns if rx.search(n["text"]) or rx.search(n["desc"])]


def pattern_ok_exact(n, want):
    return n["text"] == want or n["desc"] == want


def screen_size():
    r = sh("wm size")
    m = re.search(r"(\d+)x(\d+)", r.stdout.decode())
    return (int(m.group(1)), int(m.group(2))) if m else (0, 0)


def pick(pattern, index):
    ms = matches(pattern)
    if not ms:
        avail = [(n["text"] or n["desc"]) for n in nodes()][:30]
        print(f"未找到匹配 {pattern!r}。当前可见节点：{avail}", file=sys.stderr)
        sys.exit(2)
    if index >= len(ms):
        print(f"序号 {index} 超出匹配数 {len(ms)}", file=sys.stderr)
        sys.exit(2)
    return ms[index]


def cmd_find(args):
    pat = args[0]
    ms = matches(pat)
    if not ms:
        print("无匹配")
        return
    for i, n in enumerate(ms):
        label = n["text"] or n["desc"]
        print(f"[{i}] {n['cls']:<10} {tuple(n['center'])}  {label[:60]!r}")


def cmd_tap(args):
    pat, idx = args[0], (int(args[1]) if len(args) > 1 else 0)
    n = pick(pat, idx)
    x, y = n["center"]
    w, h = screen_size()
    if not (0 <= x <= w and 0 <= y <= h):
        print(
            f"中心点 {(x, y)} 超出屏幕 {w}x{h}：dump 与屏幕朝向不一致，先跑 rot / fixrot",
            file=sys.stderr,
        )
        sys.exit(3)
    adb("shell", "input", "tap", str(x), str(y))
    label = (n["text"] or n["desc"])[:40]
    print(f"tap ({x},{y}) {label!r}")


def cmd_taptext(args):
    pat, text = args[0], args[1]
    cmd_tap([pat, args[2] if len(args) > 2 else "0"])
    time.sleep(0.5)
    sh("input text " + text.replace(" ", "%s"))
    time.sleep(0.3)
    sh("input keyevent 111")  # ESC 收起键盘，避免遮挡下一次点击
    time.sleep(0.6)
    print(f"typed {text!r} + 键盘已收起")


def cmd_txt(args):
    n = pick(args[0], int(args[1]) if len(args) > 1 else 0)
    print(n["text"])


def cmd_wait(args):
    pat, secs = args[0], (float(args[1]) if len(args) > 1 else 15.0)
    deadline = time.time() + secs
    while time.time() < deadline:
        if matches(pat):
            print(f"found {pat!r}")
            return
        time.sleep(0.7)
    print(f"等待 {secs}s 未出现 {pat!r}", file=sys.stderr)
    sys.exit(1)


def cmd_exists(args):
    sys.exit(0 if matches(args[0]) else 1)


def cmd_dump(args):
    xml = dump_xml()
    path = args[0] if args else "pv_ui_dump.xml"
    with open(path, "wb") as f:
        f.write(xml.encode("utf-8"))
    print(f"saved {path} ({len(xml)} bytes)")


def cmd_rot(_args):
    w, h = screen_size()
    ns = nodes()
    maxx = max((n["bounds"][2] for n in ns), default=0)
    maxy = max((n["bounds"][3] for n in ns), default=0)
    orient = "landscape" if maxx > maxy else "portrait"
    ok = (maxx <= w and maxy <= h) or (maxx <= h and maxy <= w)
    print(f"wm size: {w}x{h} | dump 朝向: {orient} (max x={maxx}, y={maxy}) | 一致: {ok}")


def cmd_fixrot(_args):
    sh("settings put system accelerometer_rotation 0")
    sh("settings put system user_rotation 0")
    print("已锁定竖屏")


def cmd_app(args):
    pkg = args[0] if args else "com.passvault.app"
    adb("shell", "am", "start", "-n", f"{pkg}/.MainActivity")
    # 主界面稳定前不返回：后续 find 才不会抓到桌面/动画
    for _ in range(10):
        time.sleep(0.6)
        if matches("PassVault|主密码"):
            print(f"{pkg} 在前台")
            return
    print(f"{pkg} 已启动，但 6s 内未看到主界面/锁屏", file=sys.stderr)
    sys.exit(1)


def cmd_key(args):
    sh("input keyevent " + args[0])
    print(f"keyevent {args[0]}")


def cmd_tapxy(args):
    adb("shell", "input", "tap", args[0], args[1])
    print(f"tap ({args[0]},{args[1]})")


def cmd_swipe(args):
    ms = args[4] if len(args) > 4 else "400"
    adb("shell", "input", "swipe", args[0], args[1], args[2], args[3], ms)
    print("swipe done")


COMMANDS = {
    "find": (cmd_find, 1),
    "tap": (cmd_tap, 1),
    "taptext": (cmd_taptext, 2),
    "txt": (cmd_txt, 1),
    "wait": (cmd_wait, 1),
    "exists": (cmd_exists, 1),
    "dump": (cmd_dump, 0),
    "rot": (cmd_rot, 0),
    "fixrot": (cmd_fixrot, 0),
    "app": (cmd_app, 0),
    "key": (cmd_key, 1),
    "back": (lambda _: cmd_key(["4"]), 0),
    "tapxy": (cmd_tapxy, 2),
    "swipe": (cmd_swipe, 4),
}


def main():
    if len(sys.argv) < 2 or sys.argv[1] in ("-h", "--help"):
        print(__doc__)
        sys.exit(0 if len(sys.argv) >= 2 else 2)
    cmd, args = sys.argv[1], sys.argv[2:]
    if cmd not in COMMANDS:
        print(f"未知命令 {cmd}", file=sys.stderr)
        sys.exit(2)
    fn, min_args = COMMANDS[cmd]
    if len(args) < min_args:
        print(f"{cmd} 至少需要 {min_args} 个参数", file=sys.stderr)
        sys.exit(2)
    fn(args)


if __name__ == "__main__":
    main()
