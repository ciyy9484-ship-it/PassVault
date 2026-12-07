#!/usr/bin/env python3
"""通用 adb UI 自动化小工具（任意 APK，与包名无关）。

解决「dump 一次、盲点多次」导致的定位不准：每次 tap 都重新 dump UI 并立即在
**同一坐标系**里取节点中心点击，点前校验节点存在、坐标落在屏幕范围内。
配套能力：按文本 / content-desc / resource-id 定位、等待节点出现、安装/卸载、
读取前台包名、截图。

连接参数（默认本机 MuMu，可用环境变量覆盖）：
  PV_ADB 或 ADB          adb 可执行文件路径
  PV_SERIAL 或 ANDROID_SERIAL   设备序列号（默认 127.0.0.1:16384）
  PV_PKG                 默认包名（app/install 等命令可省略包名时用）

用法示例（任意 App）：
  python tools/adb_ui.py app com.example.app          # 启动并确认在前台
  python tools/adb_ui.py pkg                          # 当前前台包名/Activity
  python tools/adb_ui.py find 登录                    # 列出匹配节点
  python tools/adb_ui.py find id:login_button         # 按 resource-id 定位
  python tools/adb_ui.py tap 登录                     # 重新 dump 后立即点击
  python tools/adb_ui.py taptext 用户名 alice         # 点输入框→输入→收键盘
  python tools/adb_ui.py wait 欢迎 10                 # 等节点出现
  python tools/adb_ui.py install app.apk [-g]         # -r 覆盖安装，-g 授予权限
  python tools/adb_ui.py shot screen.png              # 截图（FLAG_SECURE 应用会全黑）
  python tools/adb_ui.py swipe 540 1500 540 700
  python tools/adb_ui.py key 4 / back / rot / fixrot

命令一览：
  app [包名]                启动 App 并等它真正到前台（前台包名校验）
  pkg                       打印当前前台包名与 Activity
  install <apk> [-g]        adb install -r（-g 额外授予运行时权限）
  uninstall <包名>          卸载
  clear <包名>              pm clear（清数据）
  find <正则> [字段]        列出匹配节点（text / content-desc / id:资源ID）
  tap <正则> [序号]         重新 dump → 立即点击第 N 个匹配（默认第 0 个）
  taptext <正则> <文本>     点击节点 → input text → 收起键盘（KEYCODE_ESCAPE）
  txt <正则>                打印节点当前文本（读输入框内容用）
  wait <正则> [秒]          轮询等待节点出现（默认 15 秒）
  exists <正则>             存在则退出 0，否则退出 1
  dump [输出文件]           保存一份当前 UI dump
  shot <输出文件>           截图（screencap）
  rot                       打印 wm size 与最近一次 dump 的朝向
  fixrot                    锁定系统为竖屏（accelerometer_rotation=0, user_rotation=0）
  key <键码>                发送 keyevent（4=返回 111=收键盘 66=回车）
  back                      等价 key 4
  tapxy <x> <y>             裸点击（已知准确坐标时用）
  swipe <x1> <y1> <x2> <y2> [毫秒]
  longpress <x> <y> [毫秒]  长按（默认 1000ms）

匹配语义：正则对 text / content-desc 做 re.search；以 = 开头表示完全相等；
以 id: 开头表示匹配 resource-id（子串）。Compose 应用通常没有 resource-id，
用文本匹配即可。
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ADB = (
    os.environ.get("PV_ADB")
    or os.environ.get("ADB")
    or r"C:/Users/17207/.zcode/workspace/draft-d63e3f82-33a4-49a5-9ad1-5f8bba12d64a/buildenv/android-sdk/platform-tools/adb.exe"
)
SERIAL = os.environ.get("PV_SERIAL") or os.environ.get("ANDROID_SERIAL") or "127.0.0.1:16384"
DEFAULT_PKG = os.environ.get("PV_PKG", "")


def adb(*args, timeout=30):
    return subprocess.run(
        [ADB, "-s", SERIAL, *args], capture_output=True, timeout=timeout
    )


def sh(cmd, timeout=30):
    return adb("shell", cmd, timeout=timeout)


def _dump_tty():
    """exec-out 直读；界面切换动画中偶发整条命令卡死，超时视为失败。"""
    try:
        r = adb("exec-out", "uiautomator", "dump", "/dev/tty", timeout=15)
        out = r.stdout.decode("utf-8", "replace")
        return clean_xml(out) if "<hierarchy" in out else None
    except subprocess.TimeoutExpired:
        return None


def _dump_file():
    """落盘再读：/dev/tty 拿不到时的后备路径。"""
    try:
        sh("uiautomator dump /sdcard/adb_ui.xml", timeout=20)
        out = sh("cat /sdcard/adb_ui.xml", timeout=15).stdout.decode("utf-8", "replace")
        return clean_xml(out) if "<hierarchy" in out else None
    except subprocess.TimeoutExpired:
        return None


def _kill_stuck_uiautomator():
    """dump 超时后设备端可能残留 uiautomator 进程占着无障碍通道：清掉再试。
    shell 本身也卡死时这一步同样超时，忽略即可。"""
    try:
        sh("pkill -f uiautomator || true", timeout=8)
    except subprocess.TimeoutExpired:
        pass


def dump_xml() -> str:
    """强制取一份新的 UI dump；超时/空结果都会重试，两次路径交替尝试。"""
    for attempt in range(3):
        x = _dump_tty() or _dump_file()
        if x:
            return x
        _kill_stuck_uiautomator()
        time.sleep(1.0 * (attempt + 1))
    raise RuntimeError(
        "uiautomator dump 三次失败：设备 shell 可能已被卡死的 uiautomator 拖住。"
        "先试 `adb reconnect`；仍无响应时重启模拟器（MuMuManager control -v 0 restart）"
    )


def clean_xml(out: str) -> str:
    """dump 尾部可能带 uiautomator 的提示行（junk after document element）：
    截到最后一个 </hierarchy>，并把 GUI dump 里常见的十进制字符引用转成十六进制。"""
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
                "rid": el.get("resource-id") or "",
                "cls": (el.get("class") or "").split(".")[-1],
                "center": ((x1 + x2) // 2, (y1 + y2) // 2),
                "bounds": b,
            }
        )
    return out


def matches(pattern, ns=None):
    ns = ns or nodes()
    if pattern.startswith("id:"):
        want = pattern[3:]
        return [n for n in ns if want and want in n["rid"]]
    if pattern.startswith("="):
        want = pattern[1:]
        return [n for n in ns if n["text"] == want or n["desc"] == want]
    rx = re.compile(pattern)
    return [n for n in ns if rx.search(n["text"]) or rx.search(n["desc"])]


def screen_size():
    r = sh("wm size")
    m = re.search(r"(\d+)x(\d+)", r.stdout.decode())
    return (int(m.group(1)), int(m.group(2))) if m else (0, 0)


def foreground():
    """当前前台包名：优先 mResumedActivity，其次 mCurrentFocus。"""
    out = sh("dumpsys activity activities").stdout.decode("utf-8", "replace")
    for line in out.splitlines():
        m = re.search(r"mResumedActivity.*?([\w.]+)/[\w.$]+", line)
        if m:
            return m.group(1)
    out = sh("dumpsys window").stdout.decode("utf-8", "replace")
    m = re.search(r"mCurrentFocus=.*?([\w.]+)/", out)
    return m.group(1) if m else None


def pick(pattern, index):
    ms = matches(pattern)
    if not ms:
        avail = [(n["text"] or n["desc"] or n["rid"]) for n in nodes()][:30]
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
        label = n["text"] or n["desc"] or n["rid"]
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
    label = (n["text"] or n["desc"] or n["rid"])[:40]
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
    path = args[0] if args else "ui_dump.xml"
    with open(path, "wb") as f:
        f.write(xml.encode("utf-8"))
    print(f"saved {path} ({len(xml)} bytes)")


def cmd_shot(args):
    path = args[0]
    r = adb("exec-out", "screencap", "-p")
    with open(path, "wb") as f:
        f.write(r.stdout)
    print(f"saved {path} ({len(r.stdout)} bytes) — FLAG_SECURE 应用会是全黑")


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


def launch_component(pkg):
    r = sh(f"cmd package resolve-activity --brief {pkg}")
    lines = [l.strip() for l in r.stdout.decode("utf-8", "replace").splitlines() if l.strip()]
    comp = lines[-1] if lines else ""
    return comp if "/" in comp else None


def cmd_app(args):
    pkg = args[0] if args else DEFAULT_PKG
    if not pkg:
        print("用法：app <包名>（或设置 PV_PKG 环境变量）", file=sys.stderr)
        sys.exit(2)
    comp = launch_component(pkg)
    if comp:
        adb("shell", "am", "start", "-n", comp)
    else:
        # 解析不到启动 Activity 时退回 monkey（要求包内有 LAUNCHER 入口）
        adb("shell", "monkey", "-p", pkg, "-c", "android.intent.category.LAUNCHER", "1")
    deadline = time.time() + 12
    while time.time() < deadline:
        time.sleep(0.6)
        if foreground() == pkg:
            print(f"{pkg} 在前台")
            return
    print(f"已启动 {pkg}，但未确认其在前台（当前：{foreground()}）", file=sys.stderr)
    sys.exit(1)


def cmd_pkg(_args):
    print(foreground() or "(未知)")


def cmd_install(args):
    path = args[0]
    flags = ["-r"] + (["-g"] if "-g" in args[1:] else [])
    r = adb("install", *flags, path, timeout=180)
    out = (r.stdout + r.stderr).decode("utf-8", "replace").strip()
    print(out.splitlines()[-1] if out else "(无输出)")
    sys.exit(0 if "Success" in out else 1)


def cmd_uninstall(args):
    r = adb("uninstall", args[0], timeout=60)
    out = (r.stdout + r.stderr).decode("utf-8", "replace").strip()
    print(out.splitlines()[-1] if out else "(无输出)")


def cmd_clear(args):
    r = sh(f"pm clear {args[0]}")
    print(r.stdout.decode("utf-8", "replace").strip())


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


def cmd_longpress(args):
    ms = args[2] if len(args) > 2 else "1000"
    adb("shell", "input", "swipe", args[0], args[1], args[0], args[1], ms)
    print(f"longpress ({args[0]},{args[1]}) {ms}ms")


COMMANDS = {
    "app": (cmd_app, 0),
    "pkg": (cmd_pkg, 0),
    "install": (cmd_install, 1),
    "uninstall": (cmd_uninstall, 1),
    "clear": (cmd_clear, 1),
    "find": (cmd_find, 1),
    "tap": (cmd_tap, 1),
    "taptext": (cmd_taptext, 2),
    "txt": (cmd_txt, 1),
    "wait": (cmd_wait, 1),
    "exists": (cmd_exists, 1),
    "dump": (cmd_dump, 0),
    "shot": (cmd_shot, 1),
    "rot": (cmd_rot, 0),
    "fixrot": (cmd_fixrot, 0),
    "key": (cmd_key, 1),
    "back": (lambda _: cmd_key(["4"]), 0),
    "tapxy": (cmd_tapxy, 2),
    "swipe": (cmd_swipe, 4),
    "longpress": (cmd_longpress, 2),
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
