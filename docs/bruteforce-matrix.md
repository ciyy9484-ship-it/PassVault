# 真机暴力实测矩阵（9 类手段）

> 用途：配合 `capy_prompt.md` 的「主线 B」使用。每轮至少选 **2 类**，组合使用。
> 核心思路：**把 App/扩展当黑盒，用操作把它搞坏**，不要读代码猜。

## 环境与工具（都在本机现成）

| 能力 | 命令 |
|---|---|
| 设备状态 | `/d/tool/MuMuPlayer/nx_main/MuMuManager.exe info --vmindex all` |
| 启动模拟器 | `MuMuManager.exe control --vmindex 0 launch` → `adb connect 127.0.0.1:16384` |
| UI 自动化 | `python tools/adb_ui.py`（`app/find/tap/taptext/txt/wait/exists/dump/shot/swipe/key/install/uninstall/clear`） |
| 随机压测 | `adb -s 127.0.0.1:16384 shell monkey -p com.passvault.app --throttle 100 -v <N>` |
| 崩溃日志 | `adb -s 127.0.0.1:16384 logcat -d -v time \| grep -E "FATAL EXCEPTION\|ANR in"` |
| 内存 | `adb -s 127.0.0.1:16384 shell dumpsys meminfo com.passvault.app \| grep -E "TOTAL PSS"` |
| 帧率 | `adb -s 127.0.0.1:16384 shell dumpsys gfxinfo com.passvault.app` |
| 截图 | `python tools/adb_ui.py shot <file>`（FLAG_SECURE 下全黑，改用 dump） |

**16384 是唯一验收设备**；16416 只能开发自测，证据不并入。

---

## 类别 1：随机乱点（monkey fuzz）

**做法**
```bash
adb -s 127.0.0.1:16384 shell monkey -p com.passvault.app \
  --throttle 100 -v --pct-touch 40 --pct-motion 20 --pct-nav 20 --pct-majornav 10 --pct-appswitch 10 \
  <事件数>
```
事件数按轮次递增：**首轮 1000，之后 2000，最多 3000**（上限 3000 是防日志撑爆上下文）。

**看什么**：崩溃、ANR、白屏、卡在某页、返回栈错乱、内存暴涨

**判据**：monkey 结束后 App 必须能回到前台并正常操作；logcat 无 FATAL EXCEPTION / ANR

**证据**：`monkey.log` + `logcat-monkey.txt` + 结束后的 `dump`

---

## 类别 2：快速连点 / 并发操作（race）★优先

**做法**：`adb_ui.py tap` 以 0.1~0.3 秒间隔连点同一按钮 × 20 次；或两个操作交替（保存中立刻返回）

**场景清单**
- 连点「保存」20 次 → 是否产生重复条目
- 连点「删除」→ 是否崩溃 / 删错
- 连点「导入」→ 是否重复导入
- 保存中按 Home 切后台 → 回来后数据在不在
- 导入中锁屏 → 解锁后状态
- 同步中「清空数据」→ 数据是否真的清了（还是被同步写回）
- 解锁页连点「取消」→ 是否绕过
- 密码生成器连点「重新生成」→ 是否卡死

**看什么**：重复条目、数据丢失、崩溃、对话框叠罗汉、状态不一致

**判据**：操作完成后数据必须与「点一次」一致

---

## 类别 3：极端数据量（大/长/多）★优先

**做法**
- 造 2000+ 条目（用 `tools/adb_ui.py` 循环 + 或直接构造 KDBX 导入）
- 单条目 1MB 备注（粘贴超长文本）
- 500 个标签、100 个附件、超长标题（10 万字符）

**看什么**：OOM、卡死、列表白屏、搜索超时、导出失败、内存暴涨

**判据**：每项操作有响应（<5 秒），内存不超基线 3 倍

**基线参考**：正常 PSS 约 60MB（实测 61173 KB）

---

## 类别 4：异常输入（乱填/粘贴/超长/emoji）

**做法**：所有输入框粘贴以下内容，每类一次

| 输入 | 目的 |
|---|---|
| `\uFEFF`（BOM） | 空白判定 |
| `\u00A0`（NBSP） | 空白判定 |
| `\u200B\u200C\u200D`（零宽） | 渲染 |
| `😀👨‍👩‍👧‍👦🇨🇳`（emoji 组合） | 代理对处理 |
| `مرحبا`（RTL） | 双向文本 |
| `' OR 1=1 --`、`<script>` | 注入 |
| 10 万字符 | 长度边界 |
| 纯换行、纯空格 | 空值判定 |
| 二进制乱码（复制随机字节） | 编码 |

**看什么**：崩溃、界面错乱、内容被截断、保存后读不回、导出后导入丢失

**判据**：保存→重开→导出→导入，内容不丢不变

---

## 类别 5：生命周期打断（后台/杀进程/旋转/锁屏）

**做法**
- 操作中途按 Home → 切后台 5 分钟 → 回来
- `adb shell am force-stop com.passvault.app` → 重开
- 旋转屏幕（`settings put system user_rotation 1`）
- 锁屏（`input keyevent 26`）→ 解锁
- 低内存杀进程（`am kill`）

**看什么**：数据未保存、重复提交、状态错乱、崩溃、重新解锁后数据丢失

**判据**：重开后数据完整、状态正确

---

## 类别 6：存储与权限异常

**做法**
- `adb shell pm revoke com.passvault.app android.permission.WRITE_EXTERNAL_STORAGE`
- 填满存储（`dd if=/dev/zero of=/sdcard/fill bs=1M count=<剩余空间>`）
- 只读挂载
- 拒绝权限后重试

**看什么**：崩溃、静默失败、错误提示缺失、数据损坏

**判据**：必须有明确错误提示，不能静默失败或崩溃

**注意**：测完必须清理 `dd` 生成的文件

---

## 类别 7：两端并发（跨端互操作暴力版）★优先

**做法**：扩展与 Android **同时**操作**同一个远端 WebDAV 库**
- 同时改同一条目（一端改标题、另一端同时改密码）
- 同时删同一条目
- 同时导入不同文件
- 一端同步中另一端改数据

**⚠️ 必须是真并发，不许用「导出 KDBX → 脚本改造 → 再导入」模拟。** 那种做法只是离线合并验证：
它绕过了 WebDAV 的条件写（ETag/If-Match）、412 冲突、真实网络往返时序，证明不了两端同时写同一远端库时的行为。

**前置条件**：两端都指向**同一 WebDAV 目录**。本机可用 `python tools/dav_mock_server.py` 起 mock WebDAV；
WebDAV 不可用时记 `blocked：类别7 需要 WebDAV`，**不许降级为离线合并后仍标 ✅**。

**要留的证据**：两侧操作的时间戳（证明时间重叠）、同步前后远端文件哈希、最终两端各自的条目状态、是否产生冲突副本。

**看什么**：冲突副本泛滥、数据丢失、一端覆盖另一端、同步死循环、412 处理是否正确

**判据**：两端最终状态一致，或产生明确的冲突副本（不能静默丢数据）

---

## 类别 8：回归暴力（把历史修复再撞一遍）

**做法**：从台账「已修问题」里挑 3 条，**用当年的复现步骤重跑**

**看什么**：老 bug 复活

**判据**：全部仍为修复态

---

## 类别 9：扩展专属暴力

**做法**
- 反复重载扩展（`chrome://extensions` → 刷新）× 10 次
- 关闭浏览器再开
- 多标签页并发操作
- popup 反复开关 × 20 次
- 断网后操作（`--host-resolver-rules` 或拔网线模拟）
- 扩展更新覆盖（重装）

**看什么**：会话丢失、扩展崩溃、popup 白屏、自动填充失效

**判据**：重载后状态恢复、自动填充仍可用

---

## 每轮执行流程

1. **选类**：至少 2 类，优先 **类别 2 / 3 / 7**（历史 0 覆盖）
2. **写场景**：具体操作序列存到 `~/.capy/work/passvault-test-evidence/round-<YYYYMMDD-HHmm>/scenario.md`
3. **清日志**：`adb logcat -c`
4. **执行**：每步后 dump UI；异常立即停
5. **收证据**：`adb logcat -d > logcat.txt`、关键步骤截图/dump
6. **判定**：异常必须**二次复现**才算 bug；复现不了记「疑似」
7. **记录**：写进台账「覆盖记录」+ 异常进「已修问题」（附操作序列）

## 上下文控制（重要）

- monkey 输出**只 grep 关键行**，原始日志写文件不读进上下文
- logcat 只读 `FATAL EXCEPTION|ANR in` 前后 20 行
- UI dump 只读命中的节点，不整份贴
- 单轮所有日志合计读入 < 80KB
