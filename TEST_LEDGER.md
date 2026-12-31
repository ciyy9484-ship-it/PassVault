# PassVault 测试台账

更新时间：2026-12-31 12:35 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 40KB / 400 行**：超过就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账只保留最近 20 轮 / 30 条。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2026-12-31 11:32–12:30 | 第 21 轮 | A（◐）：popup 设置项真机 33/33 + 修 keepUnlocked 重开不写回副本（ext-v0.4.34）。I（◐）：分屏 blocked（MuMu 不支持）、无 TalkBack。G：ext-r21.kdbx→Android 导入 2 项→导出 1997B→扩展 12 项一致；.pvault 761B 往返。F（◐）：导出落盘 Download 可解。D（◐）：webdav/SW/Android 回归 | 修 1（ext-v0.4.34）；扩展 849、Android 420；无 FATAL/ANR |
| 2026-12-31 11:08–11:16 | 第 20 轮 | E（⬜）：卸载重装 v1.17.24 建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步解锁 1 项 fatal 0。I（◐）：DPI 720x1280/240 首页/详情/设置 0 越界。G/C（必选回归）：全量 420 含 CrossEndDupUuidTest、扩展 kdbx-roundtrip 88、force-stop 冷启动 6 次数据在 | 无新 bug、无产品改动、不发版；扩展 845、Android 420；证据 round-20261231-1108/ |
| 2026-12-31 10:31–11:05 | 第 19 轮 | F：force-stop 后剪贴板明文残留（TOTP→force-stop→47s→粘贴 374915）→ 回前台按记录时刻兜底清除（修）。E（⬜）：降级 v1.17.33 保留 3 项+升回。B（◐）：12MB 附件跨端 sha256 一致。H（⬜）：jank 137 帧 6(4.38%)。I（◐）：解锁后字体 1.3/深色/横屏 0 越界+端到端。G/C（必选回归）：全量 420+[8.7][8.8]+双击解锁 | 修 1（v1.17.36）；扩展 845、Android 420；无 FATAL/ANR |
| 2026-12-31 10:00–10:27 | 第 18 轮 | D（必选 ◐）：Android 存储只读——16384 chmod 555 files 保存无提示、重启丢条（修）。B（自选 ◐）：200MB 炸弹扩展 10.4s/1102MB 不崩、Android 导入 OOM 闪退（修）。A（自选 ◐）：Bitwarden 2FA 真机（错码提示修+正确码成功）。G（必选回归）：CrossEnd/Merge 全量 418 过 | 修 3（v1.17.34 Android）；扩展 845、Android 418；16384 无 FATAL/ANR |
| 2026-12-31 09:29–09:45 | 第 17 轮 | A（自选 ⬜）：搜索排序+密码生成器两端对比——修 Android 笔记「按标题」未用中文 Collator、笔记搜索搜内部字段/Markdown 原文。G（必选回归）：CrossEndInteropTest 9 项 + CrossEndDupUuidTest 1 项过。C（必选回归）：慢 WebDAV×清空/配置×清空 [8.5][8.6] 过 | 修 2 个（v1.17.33，Android）；扩展 845、Android 413；16384 v1.17.33 无 FATAL/ANR |
| 2026-12-31 08:58–09:20 | 第 16 轮 | F（自选 ⬜）：内存残留密钥——锁定/清空清扩展 offscreen 解码缓存（含主密码）与 Android cache/notes_share 解密附件明文。G（必选回归）：CrossEndInteropTest 9 项 + CrossEndDupUuidTest 1 项过。D（必选 ⬜）：16384 输入法遮挡/切换（搜狗高 0、xime 全屏键盘回车解锁） | 修 2 个（ext-v0.4.33、v1.17.32）；扩展 845、Android 411；16384 v1.17.32 无 FATAL/ANR |
| 2026-12-31 08:28–08:50 | 第 15 轮 | B（自选 ◐，按上轮建议）：重复 UUID 的 KDBX 条目——两端 decode 分配确定性新 id（原 id#2…），mergeVaults 不再丢条（修 ext-v0.4.32/v1.17.31）。G（必选）：dup-uuid.kdbx 两端 decode 3 条 id 一致、合并 3 条、重编码重开 id 不漂移 | 修 1 个（ext-v0.4.32、v1.17.31）；扩展 833、Android 409；16384 v1.17.31 无 FATAL/ANR |
| 2026-12-31 02:15–02:35 | 第 14 轮 | E（自选 ⬜）：卸载重装 v1.17.30→首启→创建新库→空库首页→重启解锁。A（自选 ◐）：Bitwarden 真机端到端——mock 8331+adb reverse：登录→新增 3/跳过组织 1/回收站 1→首页 2 项→重新拉取不变 3→编辑推送已更新 1→再拉取不变 3→退出→重启仍未登录。C/F：退出后会话不残留。G（必选）：0.4.31 新 .pvault 844B→Android 解→再导出 878B→扩展解一致 | 0 修复；扩展 825、Android 408；16384 无 FATAL |
| 2026-12-30 01:45–2026-12-31 02:55 | 第 13 轮（无 bug） | G（必选）：0.4.31 重生成 CrossEndInteropTest 9 项过。H（自选 ⬜）：500 条批量导入（ext 14/32/991ms；A 237/114/570、enc 841ms）。I（自选 ⬜）：16384 深色/字体 1.3/横屏锁定页 0 越界 0 FATAL，冷启动 1220ms。B（⬜）：50MB 压缩炸弹两端不崩（ext 2.4s/A 468ms） | 0 修复；扩展 825、Android 408；v1.17.30 无 FATAL |
| 2026-12-30 01:09–2026-12-31 02:35 | 第 12 轮 | D（必选）：扩展 WebDAV 无超时，服务器挂起→同步持写锁卡死全部写操作（修 ext-v0.4.31）。G（必选）+B（自选 ⬜）：超长字符串跨端 1MB 标题/693KB 备注/512KB 字段一致（CrossEndLongFieldTest）；Android 解析 trim 丢末尾换行记候选 | 修 1 个（ext-v0.4.31）；扩展 820→825、Android 406→407；16384 v1.17.30 无 FATAL/ANR |
| 2026-12-30 00:26–2026-12-31 02:25 | 第 11 轮 | G（必选）：CSV 边界 6 条（逗号/引号/换行/公式/emoji/RTL/零宽）扩展→Android→扩展逐字节一致（修 otpauth label）。D（必选）：Android WebDAV 5xx/503/507/断连。E（自选 ⬜）：扩展目录热覆盖 0.4.29→0.4.30 状态不丢。B（自选 ◐）：损坏 KDBX + KDF 极端值（I=10^9 卡死→修） | 修 2 个（ext-v0.4.30、v1.17.30）；扩展 820、Android 406 全绿；16384 实测通过 |
| 2026-12-30 23:57–2026-12-31 01:10 | 第 10 轮 | I（主攻，按上轮建议）：真实 Edge 自动填充实测（有/无 form 多表单、同源 iframe、动态渲染、生成器、锁定后不填充）→ 修无 form 多表单错配（ext-v0.4.29）。G（必选）：TOTP 跨端 126 条一致。D（必选）+A：Bitwarden 2FA/令牌过期 401/断网 7 项 | 修 1 个问题（ext-v0.4.29）；扩展 804→807、Android 389→398 全绿；16384 v1.17.29 无 FATAL/ANR |
| 2026-12-30 23:26–23:58 | 第 9 轮 | F（清遗留）：Android 敏感剪贴板定时清除改 AlarmManager 兜底（进程被杀/休眠仍清除，16384 am kill 46s 后剪贴板已清、前台 46s 已清）。G（必选回归）：Unicode 跨端样本（emoji/零宽/RTL/组合字符）扩展→Android→扩展往返 0 diff + 重开幂等。B（自选 ⬜）：emoji/零宽/RTL/组合字符两端解析一致 | 修 1 个问题（v1.17.29）；两端全绿（扩展 804、Android 389）；16384 实测通过 |

## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| 扩展「浏览器重启后保持解锁」解锁状态下关掉再打开，开关显示已开启但重启浏览器仍需重输主密码 | setPrefs 在 keepUnlocked=false 时清 pvSessionPersist，重新开启只改偏好不写回当前会话 | 56d4d3f | ext-v0.4.34 |
| Android 复制敏感内容后「设置→强行停止」App，45 秒后剪贴板仍保留验证码/密码明文 | force-stop 取消 AlarmManager 且进程不运行，无兜底清除 | b771e76 | v1.17.35 |
| v1.17.35 兜底在 onStart 无焦点时读到 primaryClip=null 并清零待清除记录，force-stop 后重启仍粘贴出验证码 | 无焦点系统拒绝读剪贴板，null 被当成无需清除 | 67edd98 | v1.17.36 |
| Android 本机存储写失败（只读/写满）时编辑页仍 toast「已添加/已保存」，首页只留截断小字，重启后条目丢失 | persist() 失败只设 syncStatus，无 toast/日志 | c2a88c1 | v1.17.34 |
| 200MB 压缩炸弹 KDBX 导入时 OutOfMemoryError 冒到主线程 FATAL EXCEPTION 闪退 | decodeResult 只 catch Exception，OOM 未捕获 | c2a88c1 | v1.17.34 |
| Bitwarden 错误两步验证码提示「请填入验证码后重试」误导（用户已填 6 位码） | parseTokenResponse 把 Invalid two factor token 判成 BwTwoFactorRequired | c2a88c1 | v1.17.34 |
| Android 笔记页「按标题」排序按 UTF-16 码点（中文 < 测试），与密码页（中文 Collator）和扩展（Intl.Collator zh-CN）顺序不一致 | NoteSort.Title 用 compareBy { it.title } 未用 Collator | bf2dea7 | v1.17.33 |
| Android 笔记搜索用 fields.values（含 isMarkdown=1、atts 与 Markdown 原文），搜「1」命中所有笔记；扩展搜 plain 正文+摘要 | 两端搜索字段口径不一致 | bf2dea7 | v1.17.33 |
| 扩展锁定/清空本机数据后 offscreen 文档仍持有主密码明文与解密附件二进制（lastDecodeBinaries 缓存无清除路径，offscreen 常驻） | offscreen.js 缓存 {key,password,binaries} 供 decode→encode 复用但无清理；锁定/清空只清 storage | 1180297 | ext-v0.4.33 |
| Android 手动锁定后 cache/notes_share 下打开附件写出的解密明文仍留在 cache 目录（只有回前台/启动/清空数据才清） | App.lock() 未调用 clearShareCache() | 1fa8001 | v1.17.32 |
| 外部/手工构造的 KDBX 两个 entry 共用同一 uuid 时导入后只留 1 条（两端均如此）：decode 用 uuid 当 id 产生同 id 条目，mergeVaults 用 associateBy id 后者覆盖前者 | 两端 decode 未对重复 id 去重；uuid 是条目标识而非唯一键 | 78d3fdf(E)、0e27499(A) | ext-v0.4.32 / v1.17.31 |
| 扩展 WebDAV 服务器挂起（接受连接不响应/响应头后不发完 body）时 fetch 无超时，同步在 withVaultWriteLock 内无限等待→锁定/解锁/清空/保存/编辑全部写操作卡死 | webdav.js request() 无 AbortController/超时；Android 有 connect 15s/read 60s/call 120s | 811cd55 | ext-v0.4.31 |
| 扩展/Android 打开 KDBX 时 KDF 参数无上限：Argon2 I=10^9 实测扩展 >6s 不返回（卡死），M=1GB 耗时 2.5s | decode/decodeResult 直接把 header 里的 KDF 参数交给 kdbxweb/kotpass 计算 | fdb79d5(E)、1f4168e(A) | ext-v0.4.30 / v1.17.30 |
| Android totpToOtpauth 用 URLEncoder（空格→+、! ' ( ) ~ 被编码），同一 title 的 otpauth label 与扩展 encodeURIComponent 不同，CSV/KDBX/推送 URI 两端不逐字节一致 | URLEncoder 是表单编码而非 RFC 3986 | 1f4168e | v1.17.30 |
| 扩展无 `<form>` 同页多表单（SPA）点第二组账号/密码框会把密码/账号误填进第一组，提交按钮保存也配对第一组 | formScope 无 form 时返回整个容器，填充取 usernames[0]/fillable[0] | e2a58ba | ext-v0.4.29 |
| 历史修复（台账建立前） | 见 RELEASE_NOTES.md（v1.17.22–v1.17.24、ext-v0.4.22 及之前） | — | — |
| Android 敏感剪贴板定时清除靠主线程 Handler.postDelayed，复制密码/验证码后进程被杀/休眠时 45 秒清除不执行，剪贴板保留明文 | Handler 回调随进程被杀/休眠丢失，无持久定时兜底 | e6266a3 | v1.17.29 |
| 两端同时改同一条目生成冲突副本时 fields.history 不一致：扩展保留旧版遗留动作/old:null/未知字段，Android 只留「修改密码」 | 扩展 addConflictCopy 未对齐 Android History.stripNonPassword | f81bc56 | ext-v0.4.28 |
| 扩展「没一会就要输入主密码」：浏览器/雨见重启、扩展重载后即回解锁页需重输主密码（默认 autoLockMin=0，非超时锁定） | 解锁会话仅存 chrome.storage.session（仅浏览器会话内存），重启即清空 | ee45759 | ext-v0.4.27 |
| Android 解锁失败冷却按墙钟 `Prefs.unlockUntil` 计时，改系统时间往后拨可绕过 30 秒冷却、往前拨会延长冷却 | `unlockUntil` 存 `System.currentTimeMillis()`，`unlockWithPassword` 用墙钟比较 | 1db20e0 | v1.17.28 |
| 外部 KeePass 旧库（KDBX 3.1/4.0，无 PV_Id）导入后条目 id 两端不一致（扩展 base64、Android 小写 hex UUID），再导出往返 id 漂移 | 扩展 kdbx.js 用 String(entry.uuid)（base64），base64 id 再导出被 uuidForItemId 走 MD5 派生新 UUID | 6ec6cda | ext-v0.4.26 |
| 配置/偏好保存与清空本机数据并发时，清空后仍残留 pvConfig / pvPrefs | pv:config-save / pv:prefs-save / pv:pending-save / pv:clear-pending-save / pv:clipboard-* 不在 withVaultWriteLock 写锁里 | 6ec6cda | ext-v0.4.26 |
| 笔记 Markdown/图片引用在未闭合引用上 O(n²) 回溯卡死（420KB `![a](x` 重复：扩展 render 7.3s、Android extractImageIds 72s） | 正则 `[^)\s]+`/`[^)]*` 能越过下一个 `![`/`[` 扫到串尾 | 01f9cf6(E)、24c9109(A) | ext-v0.4.25 / v1.17.27 |
| Android SAF 导出被系统拒绝 URI grant 得到 0 字节文件（MuMu Android 15） | 系统层拒绝 grant，App 直接 toast 失败 | 24c9109（`ExportSink` 落盘字节数校验失败后回退 MediaStore.Downloads） | v1.17.27 |
| Android otpauth TOTP URI 的 `#fragment` 被并进密钥算出错误动态码；百分号编码 Steam label 识别不成 `steam://` | `Totp.normalizeSecret` 未截断 `#`；label 未做 URL 解码 | b2d4e43 | v1.17.26 |
| Bitwarden JSON 导入字段类型不对会丢整条或整个导入失败；扩展 `opt()` 对对象返回 `"[object Object]"` | Android `parseBwJsonItem` 直接抛异常；扩展 `opt()` 口径不一致 | b2d4e43（A）、c56b854（E） | v1.17.26 / ext-v0.4.24 |
| 扩展慢 WebDAV 同步中「清空本机数据」，清空后会话/缓存/同步基线又被写回；解锁途中清空同样被写回 | `pv:clear-local` / `pv:unlock` 不在 `withVaultWriteLock` 写锁里 | c56b854 | ext-v0.4.24 |
| Android 导入 Bitwarden JSON/CSV 后 `fields` 残留空字符串，与扩展不一致，可能误判「双方都改」产生冲突副本 | `Interop.parseBwJsonItem` / `importCsv` 未清理空字段 | 8e5759f | v1.17.25 |
| 不支持 MOVE 的 WebDAV 服务器每次上传残留 `passvault.kdbx.upload-*` 临时文件 | `putKdbx` MOVE 失败回退 PUT 成功后未删临时文件 | e1d1288 | ext-v0.4.23 |
| 扩展 popup「自动识别导入 KDBX」必然失败（报缺少 PVLT 标识） | `isKdbxBytes` 检查 `03 9F 02 00` 而非 KDBX 魔数 `03 D9 A2 9A` | e1d1288 | ext-v0.4.23 |

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2026-12-31 | A popup 设置项 + G 跨端 + F 导出落盘 | Edge headless+dist 0.4.34 popup 设置项 33/33（同步/主题/关于/导出/改密/清空）；16384 导入 ext-r21.kdbx→2 项→导出 KDBX 1997B/.pvault 761B 扩展解一致 | popup-settings-e2e.txt；verify-android-export.txt；r21-ui-01..11；device-evidence.txt |
| 2026-12-31 | E 多版本连升 + I 不同 DPI | 卸载重装 v1.17.24 建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步 force-stop 解锁 1 项 fatal 0；720x1280/240 首页 66/详情 15/设置 50 节点 0 越界，恢复 900x1600@320 | r20-v117*-home.xml；r20-dpi-*.xml；device-evidence.txt |
| 2026-12-31 | F force-stop 剪贴板（v1.17.36 修后） | 复制动态码→am force-stop→47s→重启解锁粘贴为空；无焦点时保留记录、解锁/延迟重试（v1.17.35 无焦点清记录失败已修） | r19-ui-18-paste-after-fix2.xml；clip2-green.txt；device-evidence.txt |
| 2026-12-31 | E 降级安装 + B 12MB 附件 + H jank + I 解锁后显示 | 降级 v1.17.33 保留 3 项并升回；12MB 附件跨端 sha256 一致；jank 137 帧 6(4.38%)；字体 1.3/深色/横屏 0 越界；端到端新建→TOTP→编辑→删→恢复→导出 | att-verify.txt；gfxinfo.txt；r19-ui-01..16；device-evidence.txt |
| 2026-12-31 | B 压缩炸弹 200MB | 扩展 Node decode 200MB 炸弹 10.4s/rss 1102MB 不崩；Android 16384 修复前导入 OOM FATAL 闪退→修后不闪退、弹 Toast 提示（guardKdbxDecodeMemory） | ext-bomb200.txt；bomb/android-oom-crash.txt；device-evidence.txt |
| 2026-12-31 | A Bitwarden 2FA 真机 | mock --2fa：登录→2FA 弹窗→发送邮箱验证码→错码 000000 提示修复→正确码 123456 登录成功「已连接」；无 FATAL | bw-mock.log；r18-ui-14..16、20、21；device-evidence.txt |
| 2026-12-31 | D Android 存储只读（修后） | chmod 555 files：保存→首页小字+Toast 两次（已添加/保存失败）+日志「本地缓存写入失败」+无 FATAL；重启丢条属预期（已明确提示） | r18-ui-19；device-evidence.txt |
| 2026-12-31 | A 密码生成器两端对比 | PwGen.kt 与 pwgen.js 字符集/易混字符/每类至少一个/Fisher–Yates/长度 1–256 一致；边界差异 len=0：扩展 16 位 vs Android 1 位（UI 不传 0） | 源码对比 pwgen.js / PwGen.kt |
| 2026-12-31 | A 笔记搜索排序两端一致（修后） | 笔记搜索 7 查询与扩展 r17-probe 逐条一致（NoteSearchSortTest）；笔记按标题排序 Android 用中文 Collator（与密码页同）；真机中文标题未点测（input text 不支持中文） | ext-probe.txt；sort-red/green.txt；device-evidence.txt |
| 2026-12-31 | F 内存残留密钥（锁定清理） | 扩展：解锁解码后探针 cleared:true→pv:lock 后 cleared:false→重新解锁保存条目编码后 cleared:false→pv:clear-local 后 cleared:false；Android：AppLockShareCacheTest 2 项（notes_share 删除、其他 cache 保留、缺目录安全） | offscreen-red/green.txt；android-sharecache-red/green.txt；service-worker [17] |
| 2026-12-31 | D 输入法遮挡/软键盘切换 | 16384 搜狗（默认）点密码框 mInputShown=true 但 IME 窗口高 0 无遮挡；切 xime 全屏键盘（900x1552）盖住 App→输入密码回车（IME Done）解锁成功进首页；LockScreen imePadding+verticalScroll+onDone；已切回搜狗 | input-method.txt；r16-ui-02/04.xml |
| 2026-12-31 | B/G 重复 UUID 跨端 | dup-uuid.kdbx（3 条，两条同 uuid）：扩展 decode 3 条 id 互异（后出现 #2）→Android decodeResult 同规则 3 条一致→mergeVaults 3 条→重编码重开 id 不漂移；扩展 kdbx-roundtrip 8 断言、Android CrossEndDupUuidTest 1 项 | round-20261231-0828/dup-uuid-ext.txt；kdbx-roundtrip-red/green.txt；CrossEndDupUuidTest |
| 2026-12-31 | A/E Bitwarden 真机端到端 | 16384 卸载重装 v1.17.30→首启解锁页→创建新库 pv-test-2026→空库首页；mock 8331+adb reverse：登录→新增 3·跳过组织 1·回收站 1→首页 2 项→重新拉取不变 3→编辑推送已更新 1（mock 收到 PUT c1）→再拉取不变 3→退出→重启仍未登录、本地 2 项保留 | device-evidence.txt；ui-02..26；bw-mock2.log |
## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
| 2026-12-31 | Android 大库编码/导出 OOM 未防护：encode 路径未包 OOM（导入已修） | 库中导入超长备注后导出 KDBX | 未修（第 19 轮评估：200MB 导入已被拒，正常路径难构造超大条目，暂不修） |
| 2026-12-31 | Android（kotpass 0.13.0 / kotlin-xml-builder 1.9.1）解析/写入 KDBX 时 trim 文本节点首尾空白：Notes 末尾换行经 Android 打开保存即丢失（"abc\n"→"abc"，中间换行保留），扩展 kdbxweb 保留→跨端不一致 | gen-long-cases.mjs 原始样本 notes 末尾换行期望 693000 实得 692999 | 未修：第三方库 trim，KdbxVault 层无法恢复；下轮评估升级 kotpass/kotlin-xml-builder |
| 2026-12-30 | Android 剪贴板定时清除靠主线程 Handler.postDelayed：复制密码后进程被杀/设备休眠时 45 秒清除不执行（剪贴板保留明文） | 复制密码后杀进程等 45 秒看剪贴板 | 已修（v1.17.29，e6266a3）：AlarmManager setAndAllowWhileIdle + ClipboardClearReceiver；16384 am kill 46s 后剪贴板已清 |
| 2026-12-30 | Android 设置里强行停止（am force-stop）后系统取消应用 alarm 与广播，剪贴板兜底清除不触发（Android stopped state 机制） | 复制→force-stop→等 45s 剪贴板仍在 | 已修（v1.17.36，67edd98）：Prefs.clip_pending_until + pendingDecision（无焦点保留记录）+ 延迟/解锁重试；16384 force-stop 47s 后重启粘贴为空 |
| 2026-12-30 | 扩展 `pv:config-save`（切换/修改 WebDAV 配置）不在写锁里，与在途同步/解锁并发时可能以旧配置写回 | 慢 WebDAV 下改配置并同步 | 已修（ext-v0.4.26，6ec6cda）：本地写 handler 全进写锁，并发清空不残留 pvConfig/pvPrefs |
| 2026-12-30 | Android 解锁失败冷却用墙钟 `Prefs.unlockUntil`，改系统时间可绕过或延长 | 解锁页多次输错后改系统时间 | 已修（v1.17.28，1db20e0）：单调时钟 + 旧墙钟值迁移；16384 实测改时间 ±1h 不绕过/不延长 |

## 下轮建议（每轮开场必看，最新的在最上面）
> 每轮结束把「下轮建议主攻维度 + 具体候选」写在这里，并删掉上一轮那行（只保留最近 1~2 条建议，避免堆积）。
> **开场第 1 步除了读台账，必须读这一节并优先按它执行**；如果本轮换了方向，要在覆盖记录里写明原因。
| 轮次 | 建议主攻 | 具体候选 / 理由 |
|---|---|---|
| 第 21 轮 → 第 22 轮 | D ◐ 真机弱网/5xx + I ⬜ 真机 App 自动填充 + F ◐ 导出权限 | 候选：D ◐ 16384 配不可达/503 WebDAV 实测超时与提示（第 13 轮→8 轮）；I ⬜ 真机 Chrome/短信/微信自动填充（缺 App 则记 blocked）；I ⬜ 低 API 模拟器（无环境）；F ◐ 导出权限；未修：Android 末尾换行 trim、encode OOM；必选 G×1+C/D×1 |
## 索引（子项级覆盖地图；永不归档）
> 这张表**永不归档**，是判断「哪些做过、哪些没做」的唯一依据。
> **关键规则：不能因为某个大维度做过一次就打成「已覆盖」**——每个维度拆成子项，逐项写状态和最后轮次。
> 状态取值只有三种：`✅ 已验证`（有证据）/ `◐ 部分`（只做了部分子项）/ `⬜ 未覆盖`。
> **选向时看的是子项**：优先挑 `⬜` 和 `◐` 里最久没碰的那种，而不是看大维度。
> **重复检测**：即使某子项标 `✅`，也要写「最后轮次」；超过 6 轮没复测的，下轮应安排一次回归（防回归/防长期未测）。

| 维度 | 子项 | 状态 | 最后轮次 | 证据 / 备注 |
|---|---|---|---|---|
| A 功能正确性与边界 | 条目/分组 CRUD、回收站恢复 | ✅ | 第 19 轮 | 16384 端到端：新建 e2e19(2FA)→TOTP 415524→编辑改密→删除→回收站恢复→导出（r19-ui-08..10） |
| A | 搜索排序、密码生成器 | ✅ | 第 17 轮 | 两端 PwGen 一致；笔记按标题排序 Android 用中文 Collator、笔记搜索 7 查询与扩展一致（NoteSearchSortTest） |
| A | TOTP 生成与倒计时 | ✅ | 第 10 轮 | 126 条跨端样本一致 + 窗口边界（CrossEndTotpTest） |
| A | 导入导出（KDBX/JSON/CSV） | ✅ | 第 11 轮 | CSV 边界 6 条跨端逐字节一致（CrossEndCsvTest 2 项 + csv-verify.txt）；KDBX/JSON 往返第 1–4 轮 |
| A | Bitwarden 登录/两步验证/拉取/推送/退出 | ✅ | 第 18 轮 | 2FA 真机（mock --2fa）：发送邮箱码/错码提示修复/正确码登录成功（r18-ui-14..16、20、21）；登录/拉取/推送/退出第 14 轮（ui-02..26） |
| A | 安全体检各项判定 | ✅ | 第 6 轮 | 23 条跨端样本两端逐条一致 |
| A | 设置项生效与持久化 | ✅ | 第 21 轮 | popup 设置项真机点测 33/33（自动锁定/自动同步/keepUnlocked 修复/测试连接/保存配置/主题/在线图标/检查更新/KDBX 导出/改密/清空）；SW 层第 7 轮 |
| B 畸形与恶意输入 | 畸形 JSON / Bitwarden 导入 | ✅ | 第 2 轮 | bw-malformed.json |
| B | Markdown/图片引用 O(n²) fuzz | ✅ | 第 3 轮 | 修前 7.3s/72s → 1~4ms |
| B | 损坏/截断 KDBX、KDF 极端值 | ✅ | 第 11 轮 | corrupt-result.txt 9 样本两端 8–49ms 报错；KDF I=10^9/M=1GB/P=1000 超限拒绝（fdb79d5/1f4168e）；CorruptKdbxTest；kdbx-roundtrip [9] |
| B | 压缩炸弹、重复 UUID、超长字符串 | ✅ | 第 18 轮 | 炸弹 200MB：扩展 10.4s/1102MB 不崩、Android OOM 修复（r18）；50MB 第 13 轮；重复 UUID 第 15 轮；超长第 12 轮 |
| B | emoji/零宽/RTL/组合字符 | ✅ | 第 9 轮 | unicode-cases.kdbx 跨端往返逐字符一致（emoji/ZWSP/ZWNJ/ZWJ/BOM/RLO/组合字符） |
| B | 畸形 TOTP secret / base32 填充 | ✅ | 第 10 轮 | totp-cases.json 含 INVALID/AAAA/=/空 secret；CrossEndTotpTest 126 条一致 |
| C 状态与并发 | 慢 WebDAV 同步 × 清空本机数据 | ✅ | 第 4 轮 | service-worker 216 项 |
| C | 配置/偏好保存 × 清空并发 | ✅ | 第 4 轮 | 6ec6cda |
| C | 解锁中重复提交、锁定/切换库 | ✅ | 第 19 轮 | 回归：[8.7] 全绿 + 16384 解锁按钮并发双击正常进首页 4 项无 FATAL |
| C | 扩展重载/浏览器重启状态恢复 | ✅ | 第 19 轮 | 回归：service-worker [8.8] 19 项全绿（本轮 845 项） |
| C | Android 切后台被系统杀掉再回来 | ✅ | 第 20 轮 | 回归：连升 6 版本每步 force-stop 冷启动解锁 mig24 数据在；第 6 轮 lock_min/冷启动 |
| C | 双端同时改同一条目/分组 | ✅ | 第 8 轮 | 17 组共享样本双端同时改同一条目/标签冲突两端一致（无分组概念，用 tags 覆盖） |
| D 环境与异常 | WebDAV MOVE 不可用回退 | ✅ | 第 1 轮 | ext-v0.4.23 临时文件清理回归 |
| D | 未配置 WebDAV 点同步 | ✅ | 第 1 轮 | toast 不崩溃 |
| D | SAF 导出权限（0 字节） | ✅ | 第 5 轮 | MediaStore 兜底；KDBX 2861B / .pvault 3050B 实测 |
| D | 断网/弱网/超时/远端 5xx | ◐ | 第 21 轮 | 回归：扩展 webdav 56（超时 5 项）+ SW [8.9] 14 项 + Android 420 全绿；16384 真机弱网未测 |
| D | 令牌过期、存储只读/写满 | ◐ | 第 18 轮 | Android files 只读真机+修复 v1.17.34（r18-ui-19/device-evidence）；令牌过期 BwTokenExpiryTest；扩展存储配额 [12]；Android 写满未测 |
| D | 系统时间跳变、跨时区 | ✅ | 第 5 轮 | 解锁冷却单调时钟，16384 改时间 ±1h 实测 |
| D | 输入法遮挡、软键盘切换 | ✅ | 第 16 轮 | 16384：搜狗键盘高 0；xime 全屏键盘回车解锁成功（input-method.txt）；仅模拟器两种输入法 |
| E 升级与迁移 | KDBX 3.1/4.0 旧库两端读取 | ✅ | 第 4 轮 | cross-end 376 项 |
| E | 外部 KeePass 库 id 对齐 | ✅ | 第 4 轮 | 6ec6cda |
| E | 旧配置字段缺失默认值 | ✅ | 第 4 轮 | getConfig/getPrefs 核对 |
| E | 覆盖安装保留数据（install -r） | ✅ | 第 20 轮 | 连升 5 次 install -r 1.17.28→1.17.36 每步保留 mig24；1.17.24→1.17.25 第 1 轮 |
| E | 扩展目录原地热覆盖后状态不丢 | ✅ | 第 11 轮 | hot-overwrite-result.txt 7/7：0.4.29→0.4.30 ID/WebDAV 配置/解锁/条目保留 |
| E | 卸载重装清数据后首启 | ✅ | 第 20 轮 | 16384 uninstall+install v1.17.24→首启解锁页→创建新库 pv-test-2026→空库首页→建 mig24（r20-ui-01/02）；v1.17.30 第 14 轮 |
| E | 降级安装行为 | ✅ | 第 19 轮 | 16384 install -d v1.17.34→v1.17.33 保留 3 项数据解锁正常、升回 1.17.34（r19-ui-03/04、downgrade-install.txt） |
| E | 旧版数据目录多版本连续升级 | ✅ | 第 20 轮 | 16384 卸载重装 v1.17.24→建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步解锁 1 项 fatal 0（r20-v117*-home.xml） |
| F 安全与隐私 | 清空数据后会话不复活 | ✅ | 第 2 轮 | service-worker 216 项并发清空用例 |
| F | 剪贴板定时清除 | ✅ | 第 19 轮 | v1.17.36：force-stop 后回前台按 clip_pending_until 兜底（无焦点保留记录、解锁重试），16384 重启粘贴为空（r19-ui-18）；AlarmManager 第 9 轮 |
| F | 切后台/锁屏自动锁定 | ✅ | 第 6 轮 | lock_min=1 后台 70s 回前台自动锁定（16384 实测） |
| F | 锁定后自动填充立即失效 | ✅ | 第 10 轮 | fill-e2e：锁定后点击密码框不填充、面板已锁定、get-credential 拒绝、get-matches locked |
| F | 日志/崩溃不吐明文密钥 | ✅ | 第 5 轮 | AppLog 调用点扫描无明文密钥 |
| F | 导出文件权限与落盘位置 | ◐ | 第 21 轮 | 16384 导出 KDBX 1997B/.pvault 761B SAF 0B→MediaStore 兜底落 Download、扩展可解（verify-android-export.txt）；权限位 FUSE 管理未深测 |
| F | FLAG_SECURE 生效 | ✅ | 第 5 轮 | MainActivity/两个 Activity 按 blockCapture 设置 |
| F | 内存残留密钥、TOTP 窗口容错 | ◐ | 第 16 轮 | 锁定/清空清 offscreen 缓存与 notes_share 明文（第 16 轮修复）；TOTP 窗口边界第 10 轮；主密码堆清零未验证 |
| F | 解锁会话持久化副本安全（加密/清除） | ✅ | 第 7 轮 | [8.8]：副本加密不含明文、锁定/超时/清空/关闭均清除、损坏不崩溃 |
| G | 导出→导入→再导出字段一致 | ✅ | 第 21 轮 | ext-r21.kdbx 扩展 0.4.34→Android 导入合并 2 项→导出 1997B→扩展 decode 12 项字段/TOTP 一致（verify-android-export.txt） |
| G | 畸形数据两端解析一致 | ✅ | 第 20 轮 | 回归：CrossEndDupUuidTest 等全量 420 + kdbx-roundtrip 88 全绿；dup-uuid.kdbx 第 15 轮 |
| G | 两端同时改不同条目后合并 | ✅ | 第 18 轮 | 回归 MergeCrossEndTest 全绿（418 项）；diff-items 样本各取所改+双方新增保留第 8 轮 |
| G | 两端同时改同一条目冲突处理 | ✅ | 第 18 轮 | 回归 MergeCrossEndTest/SyncConflictTest 全绿（418 项）；17 组样本+冲突副本 history 对齐（f81bc56）第 8 轮 |
| G | 字节级往返 + 保存-重开-再保存幂等 | ✅ | 第 19 轮 | 回归：CrossEndInteropTest/CrossEndLongFieldTest 全绿（420 项）+12MB 附件扩展→Android→导出→扩展 sha256 一致 |
| G | .pvault 扩展↔Android 解密往返 | ✅ | 第 21 轮 | 回归：16384 导出 761B→扩展 pvlt.decrypt 2 项一致（verify-android-pvault.txt）；0.4.31 样本第 14 轮 |
| H 规模与性能 | 2000 条库两端性能基准 | ✅ | 第 3 轮 | 见性能基线 |
| H | 批量导入 500 条、大附件 | ✅ | 第 19 轮 | 12MB 附件跨端往返 sha256 704821f4 一致（att-ext/att-verify.txt）；500 条批量导入第 13 轮（BulkImportTest） |
| H | APK 冷启动、常驻内存峰值 | ✅ | 第 13 轮 | 16384 冷启动 1220ms、PSS 68.7MB（device-evidence.txt） |
| H | UI 卡顿（jank）观察 | ✅ | 第 19 轮 | 16384 gfxinfo 137 帧 janky 6(4.38%)、50th 5ms/90th 17ms/95th 34ms/99th 450ms（gfxinfo.txt） |
| I 兼容性与手工 | Android 自动填充服务识别 | ✅ | 第 1 轮 | dumpsys autofill |
| I | 真实 Edge/Chrome/雨见自动填充（iframe/多表单/动态渲染） | ◐ | 第 10 轮 | Edge headless 真实扩展：有/无 form 多表单、同源 iframe、动态渲染 13/13（修 ext-v0.4.29）；Chrome/雨见真机未点测 |
| I | 保存提示条、密码生成器插入 | ✅ | 第 10 轮 | fill-e2e iframe 内提交保存提示、动态表单生成 16 位强密码同步确认框；browser-e2e [5b] |
| I | 深色模式、字体放大、TalkBack | ◐ | 第 21 轮 | 16384 无 TalkBack（pm list 空/accessibility null）无法实测朗读；语义标签检查第 20 轮；深色/字体 1.3 第 19 轮 |
| I | 横竖屏/分屏/小窗、不同 DPI | ◐ | 第 21 轮 | 分屏 blocked：MuMu am start --windowingMode 3 仍 fullscreen 900x1600；多 DPI 第 20 轮；横屏第 19 轮 |
| I | 真实 Chrome/短信/微信触发自动填充 | ⬜ | — | 未覆盖 |
| I | 低 API 级别模拟器抽查 | ⬜ | — | 未覆盖 |
| J 发布产物验收 | zip/apk digest + 签名 + 版本号 | ✅ | 第 1–7 轮 | 每轮发版必做 |
| J | 解压清单无多余文件、雨见目录与 dist 字节一致 | ✅ | 第 1–7 轮 | 每轮发版必做 |

**覆盖率速查（每轮更新）**：✅ 已验证 53 项 / ◐ 部分 7 项 / ⬜ 未覆盖 2 项（共 62 子项）；未覆盖率 3%，优先补 ⬜。

## flaky 用例
| 用例 | 现象 | 处理 |
|---|---|---|

## 性能基线
| 指标 | 值 | 设备/版本 | 日期 |
|---|---|---|---|
| 12MB 笔记附件跨端：扩展 encode 687ms / decode 133ms；Android 导入 6.2s、导出 12590317B、PSS 79.8MB | 扩展 0.4.33 / Android v1.17.35 | 2026-12-31 |
| Android UI jank（16384 操作 137 帧）：janky 6 (4.38%)，50th 5ms / 90th 17ms / 95th 34ms / 99th 450ms，Missed Vsync 0 | v1.17.34 / 16384 | 2026-12-31 |
| 200MB 压缩炸弹（206KB→209715200B 备注）：扩展 encode 3675ms / decode 10362ms / rss 1102MB；Android 16384 解码 OOM（修复后拒绝不崩） | 扩展 0.4.33 / Android v1.17.34 | 2026-12-31 |
| 500 条批量导入：扩展 json 导入 14ms / csv 32ms / kdbx 解码 991ms；Android json 237ms / csv 114ms / kdbx 解码 570ms / 编码 841ms / 合并 184ms | 扩展 0.4.31 / Android v1.17.30 | 2026-12-31 |
| Android APK 冷启动 TotalTime / 常驻 PSS | 1220ms / 68.7MB | v1.17.30 / 16384 | 2026-12-31 |
| 扩展 2000 条库 listItems / 搜索 / audit / match / 导出 JSON / 导入 JSON / kdbx encode / decode | 7.6ms / 4.4ms / 9.9ms / 25ms / 17.5ms / 18.4ms / 447ms / 532ms | 扩展 0.4.25 | 2026-12-30 |
| Android Markdown 畸形串 extractImageIds（420KB 未闭合） | 72136ms → 修后 88ms | v1.17.27 / 16384 | 2026-12-30 |

## 两端测试总数基线
| 端 | 总数 | 日期 | 版本 |
|---|---|---|---|
| Android 单测 | 420 | 2026-12-31 | v1.17.36 / versionCode 114 |
| 浏览器扩展 | 849（9 套件：fields 80 / vault-ops 119 / favicon 35 / update 32 / kdbx-roundtrip 88 / webdav 56 / edge-cases 82 / service-worker 280 / browser-e2e 77） | 2026-12-31 | ext-v0.4.34 |

## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2026-12-31 | 56d4d3f(E) | ext-v0.4.34 | ext-v0.4.34 run 52895535688 ✓ | ext zip 6aea31bd… 一致、manifest 0.4.34、zip 与 dist 17/17、雨见 16/16（备份 0.4.33）；扩展 849；Android 无新包（420）；16384 导入 ext-r21→2 项→导出 KDBX 1997B/.pvault 761B 扩展解一致；popup 设置项 33/33；round-20261231-1132/ |
| 2026-12-31 | 无产品改动（仅测试/台账） | 无发版 | 无 | 16384 v1.17.36/114：E 多版本连升 1.17.24→1.17.36 保留 mig24、DPI 720x1280/240 0 越界、force-stop 回归；扩展 845 / Android 420；证据 round-20261231-1108/ |
| 2026-12-31 | 67edd98(A) | v1.17.36 | v1.17.36 run 52889848601 ✓ | APK digest 59e9d1e8… 一致、签名 a071dacd…、16384 v1.17.36/114 保留 4 项：force-stop 47s 后重启粘贴为空；扩展无新包（0.4.33，845）；Android 420；证据 round-20261231-1031/ |
| 2026-12-31 | b771e76(A) | v1.17.35 | v1.17.35 run 52888653455 ✓ | APK digest 0c4168d2… 一致、签名 a071dacd…；16384 装 1.17.35/113 保留 4 项，但 force-stop 绿验证失败（粘贴 087372：onStart 无焦点 primaryClip=null 清掉记录）→ v1.17.36 修正；Android 419；证据 round-20261231-1031/ |
| 2026-12-31 | c2a88c1(A)、eb68417(tools) | v1.17.34 | v1.17.34 run 52885054190 ✓ | APK digest 06c5471b… 一致、签名 a071dacd…、16384 v1.17.34/112 保留数据：只读保存 toast+日志、bomb200 不闪退、2FA 错码提示正确；扩展无新包（0.4.33，845）；Android 418；证据 round-20261231-1000/ |
| 2026-12-31 | bf2dea7(A) | v1.17.33 | v1.17.33 run 52879647116 ✓ | APK digest d0fa0850… 一致、签名 a071dacd…、16384 v1.17.33/111 保留数据、无 FATAL/ANR；扩展无新包（0.4.33，845）；Android 413；证据 round-20261231-0929/ |
| 2026-12-31 | 1180297(E)、1fa8001(A) | ext-v0.4.33、v1.17.32 | ext run 52875946574 ✓；v1.17.32 run 52876295318 ✓ | ext zip 5f42d853… 一致、zip 与 dist 17/17、雨见 16/16（备份 0.4.32）；APK digest 8211ab82… 一致、签名 a071dacd…、16384 v1.17.32/110 保留数据、无 FATAL/ANR；扩展 845 / Android 411；证据 round-20261231-0858/ |
| 2026-12-31 | 78d3fdf(E)、0e27499(A) | ext-v0.4.32、v1.17.31 | ext run 52871315818 ✓；v1.17.31 run 52871768528 ✓ | ext zip 845a020a… 一致、zip 与 dist 17/17、雨见 16/16（备份 0.4.31）；APK digest a65e9f8b… 一致、签名 a071dacd…、16384 v1.17.31/109 保留数据、无 FATAL/ANR；扩展 833 / Android 409；证据 round-20261231-0828/ |
| 2026-12-31 | tools/bw_mock_server 加 PUT/DELETE + .pvault 样本刷新（无产品改动） | 无发版 | 无 | 无产品改动不发版；扩展 825 / Android 408 全绿；16384：卸载重装首启建库、Bitwarden 登录/拉取/推送/退出端到端、无 FATAL/ANR；证据 round-20261231-0215/ |
| 2026-12-31 | 测试样本更新+BulkImportTest（无产品改动） | 无发版 | 无 | 无产品改动不发版；扩展 825 / Android 408 全绿；16384 v1.17.30/108：冷启动 1220ms、PSS 68.7MB、深色/字体 1.3/横屏 0 FATAL/ANR；证据 round-20261231-0145/ |
| 2026-12-31 | 811cd55(E)+CrossEndLongFieldTest | ext-v0.4.31 | ext run 52800467162 ✓ | ext zip 43d8927c… 一致、manifest 0.4.31、zip 与 dist 17/17、雨见 16/16（备份 0.4.30）；Android 无新包（v1.17.30，16384 v1.17.30/108 无 FATAL/ANR）；扩展 825 / Android 407；证据 round-20261231-0109/ |
| 2026-12-31 | fdb79d5(E)、1f4168e(A) | ext-v0.4.30、v1.17.30 | ext run 52794168903 ✓；v1.17.30 run 52794600689 ✓ | ext zip c0f958f0… 一致、manifest 0.4.30、zip 与 dist 17/17、雨见 16/16；APK 8ceea96c… 一致、签名 a071dacd…、16384 v1.17.30/108 无 FATAL/ANR；扩展 820 / Android 406；证据 round-20261231-0026/ |
| 2026-12-31 | e2a58ba(E)+528d258(测试) | ext-v0.4.29 | ext run 52788819415 ✓ | ext zip digest 90a7b82e… 一致、manifest 0.4.29、zip 与 dist 17/17、雨见 16/16 非 manifest 一致（备份 0.4.28）；Android 无新包（v1.17.29，16384 versionName 1.17.29/107 无 FATAL）；扩展 807 / Android 398 全绿；证据 round-20261230-2357/ |
| 2026-12-30 | e6266a3(A) | v1.17.29 | run 52782237458 ✓ | APK digest 4cbb89a3… 一致、签名 a071dacd…、16384 versionName 1.17.29/107 覆盖安装保留数据（10 项）；Release 同含扩展 zip v0.4.28（digest d10b257e…，解压 17/17 与 dist 一致）；16384 实测：alarm 已注册、am kill 46s 后剪贴板已清、前台 46s 已清、无 FATAL/ANR；证据 round-20261230-2326/ |
| 2026-12-30 | f81bc56(E)+Android 测试样本 | ext-v0.4.28 | ext run 52776792048 ✓ | ext zip digest 63919031… 一致、manifest 0.4.28、zip 与 dist 17/17、雨见 16/16 一致（备份 0.4.27）；Android 无新包（v1.17.28 不变，16384 versionName 1.17.28/106 无 FATAL）；扩展 804 / Android 384 全绿；证据 round-20261230-2255/ |
| 2026-12-30 | ee45759(E) | ext-v0.4.27 | ext run 52772519828 ✓ | ext zip digest 0bb0e684… 一致、manifest 0.4.27、zip 与 dist 17/17、雨见 16/16 一致（备份 0.4.26）；Android 无改动（v1.17.28）；扩展 787 / Android 382 全绿；证据 round-20261230-2240/ |
| 2026-12-30 | 875b6bf（仅测试） | 无发版 | 无 | 无产品改动不发版；扩展 768 / Android 382 全绿；16384 实测：force-stop 冷启动解锁、lock_min=1 后台 70s 自动锁定、无 FATAL/ANR；证据 round-20261230-2218/ |
| 2026-12-30 | 1db20e0(A) | v1.17.28 | run 52763988137 ✓ | APK digest 90009692… 一致、签名 a071dacd…、16384 versionName 1.17.28/106 覆盖安装保留数据；Release 同含扩展 zip v0.4.26 digest 01bc2b43… 与 dist 17/17 一致；16384 实测：冷却 ±1h 不绕过/不延长、KDBX/.pvault 兜底 2861B/3050B 可解、无 FATAL/ANR；证据 round-20261230-2145/ |
| 2026-12-30 | 6ec6cda(E) | ext-v0.4.26 | ext run 52759489492 ✓ | ext zip digest 7b755723… 一致、manifest 0.4.26、zip 与 dist 17/17、雨见 16/16 一致（备份 0.4.25）；Android 无新包（v1.17.27）；16384 导入 kdbx31-external.kdbx 后缓存 13 条，外部登录/笔记 id 与扩展一致、无 FATAL/ANR；证据 round-20261230-2110/ |
| 2026-12-30 | c56b854(E)、b2d4e43(A) | ext-v0.4.24、v1.17.26 | ext run 52748605700 ✓；v1.17.26 run 52749148875 ✓ | ext digest 8912771f… 一致、manifest 0.4.24、雨见 16 文件与 dist 一致；APK digest cf3b22e5… 一致、签名 a071dacd…、16384 versionName 1.17.26/104、无 FATAL/ANR；证据 round-20261230-2009/ |
| 2026-12-30 | e1d1288(E)、8e5759f(A) | ext-v0.4.23、v1.17.25 | ext run 52743069501 ✓；v1.17.25 run 52743568910 ✓ | ext digest 4157e27f… 一致、manifest 0.4.23；APK digest 0d2b23b1… 一致、签名 a071dacd…、16384 versionName 1.17.25/103、无 FATAL/ANR；证据 round-20261230-1932/ |
| 2026-12-30 | 01f9cf6(E)、24c9109(A) | ext-v0.4.25、v1.17.27 | ext-v0.4.25 run 52753940843 ✓；v1.17.27 run 52754551595 ✓ | ext zip digest f7eb47ff… 一致、manifest 0.4.25、雨见 16/16 与 dist 17/17 一致；APK digest 82a9da30… 一致、签名 a071dacd…、16384 versionName 1.17.27/105、无 FATAL/ANR；证据 round-20261230-2039/ |

> 更早记录见 `docs/ledger-archive/2026-Q4.md`（第 1–8 轮覆盖记录、第 1–17 轮已排查无问题已归档）。
