# PassVault 测试台账

更新时间：2026-12-31 17:18 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 40KB / 400 行**：超过就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账只保留最近 20 轮 / 30 条。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2026-12-31 16:57–17:18 | 第 31 轮 | A/G：Bitwarden 拉取卡片有效期只拼存在年月 + 布尔字段原值（v1.17.41）。G：ext-r31.kdbx 3 条→16384 导入 17 项→导出 4717B→扩展 decode 15/15。端到端：r31-e2e 新建→TOTP→删除→恢复→导出。I：fill-e2e 真实扩展 iframe/多表单/动态渲染 13/13；F：内存残留审查 | 修 2（v1.17.41）；扩展 891、Android 438；round-20261231-1657/ |
| 2026-12-31 16:27–16:55 | 第 30 轮 | A/Bitwarden 推送：buildCipherJson 空白 totpSecret 写空密钥 otpauth 推送（v1.17.40）。G：ext-r30.kdbx 3 条→16384 导入 13 项→导出 4141B→扩展 decode 14/14。端到端：r30-e2e 新建→TOTP→删除→恢复→导出。D（◐）：只读 EACCES→恢复保存成功；令牌过期 BwTokenExpiryTest 全绿 | 修 1（v1.17.40）；扩展 891、Android 436；round-20261231-1627/ |
| 2026-12-31 15:57–16:12 | 第 29 轮 | A/G：扩展 kdbx.js 空白 totpSecret 导出写垃圾 otp/TOTP（ext-v0.4.39）。G（必选）：ext-r29.kdbx 3 条→16384 导入 9 项→导出 3581B→扩展 decode 12/12。D（◐）：16384 不可达网络错误 + adb reverse 503 mock 测试连接/同步失败提示正常。I（◐）：browser-e2e 77 自动填充回归 | 修 1（ext-v0.4.39）；扩展 891、Android 435；round-20261231-1557/ |
| 2026-12-31 15:24–15:58 | 第 28 轮 | B/A：空/空白 TOTP 与空白字段导出/导入口径、密码历史条件两端对齐（ext-v0.4.38、v1.17.39）。G（必选）：16384 清空 TOTP 导出 JSON/CSV 无 ?secret= 8/8 + KDBX 3069B 扩展 decode 11/11。C（必选）：双击保存不重复、force-stop 冷启动 5 密码+1 笔记。F（◐）：TOTP 跨 30s 换码 502536→827709 | 修 3；扩展 887、Android 435；round-20261231-1524/ |
| 2026-12-31 14:54–15:10 | 第 27 轮 | A（◐）：自动填充匹配排序/标题回退对齐 Android（ext-v0.4.37）。G（必选）：16384 端到端 r27-e2e 新建→双击保存→编辑→TOTP→删除→恢复→导出 2925B 扩展 decode 12 项一致。C（必选）：双击保存不重复、force-stop 冷启动。F（◐）：导出 rwxrwxrwx/SAF 0B。D 写满 blocked：/data 余 116GB | 修 1（ext-v0.4.37）；扩展 881、Android 427；round-20261231-1454/ |
| 2026-12-31 14:17–15:00 | 第 26 轮 | B（◐）：CSV 裸引号吞行/裸 \r 拆记录/ISO 时间戳口径两端对齐（ext-v0.4.36、v1.17.38）。E（◐）：雨见 0.4.35→0.4.36 热覆盖 16 文件 cmp 一致。G（必选）：16384 端到端 r26-e2e 新建→编辑→TOTP→删除→恢复→导出 2653B 扩展 decode 13 项一致。C（必选）：force-stop 冷启动 4 项在 | 修 3（ext-v0.4.36、v1.17.38）；扩展 874、Android 425；round-20261231-1425/ |
| 2026-12-31 13:35–14:20 | 第 25 轮 | B（◐）：CSV 纯空白字段导入两端不一致（扩展保留 "   "，Android 删）→ 扩展 importCsv trim 判空（ext-v0.4.35，41089ab）。E（◐）：雨见热覆盖 0.4.35 16 文件 cmp 一致。G（必选）：0.4.35 导入空白 CSV→导出无空白→再导入幂等 12/12。C（必选）：16384 冷启动解锁 2 密码+1 笔记 | 修 1（ext-v0.4.35）；扩展 852、Android 422；round-20261231-1335/ |
| 2026-12-31 13:05–13:30 | 第 24 轮 | C（必选）：16384 force-stop 冷启动解锁 3 项、notes/ 保留。G（必选）：导出 KDBX 2333B（3 项含笔记附件）→扩展 decode 附件 att-file.1:doc.pdf 33B sha 一致/img-img.1 70B PNG。F（◐）：lock() 主密码 CharArray 清零审查。B/E 回归：Android 421+扩展 849 全绿 | 无新 bug、无改动、不发版；round-20261231-1305/ |
| 2026-12-31 12:34–13:20 | 第 23 轮 | A（笔记媒体 GC）：导入含 img-img.1/att-file.1:doc.pdf 的 KDBX，v1.17.36 误删 notes 文件（真机红）→ orphanNoteFiles 按 safeId 比较（d1288ea）→ v1.17.37 保留（真机绿）。B/E 回归：全量 421 含 NoteMediaGcTest 5 项。G：扩展生成 r23-gc.kdbx→Android 导入→笔记显示 | 修 1（v1.17.37）；扩展 849、Android 421；无 FATAL/ANR |
| 2026-12-31 12:03–12:14 | 第 22 轮 | D（◐ 真机）：16384 WebDAV 不可达/503/超时 15015ms 测试连接与同步提示正常。I（◐）：Chromium 真机自动填充用户名/密码/TOTP 600747（短信/微信缺 App）。G：导出→扩展 encode 幂等→Android 导入合并 2 项→再导出→扩展 12 项一致 | 无新 bug、无产品改动、不发版；扩展 849、Android 420；证据 round-20261231-1203/ |
| 2026-12-31 11:32–12:30 | 第 21 轮 | A（◐）：popup 设置项真机 33/33 + 修 keepUnlocked 重开不写回副本（ext-v0.4.34）。I（◐）：分屏 blocked（MuMu 不支持）、无 TalkBack。G：ext-r21.kdbx→Android 导入 2 项→导出 1997B→扩展 12 项一致；.pvault 761B 往返。F（◐）：导出落盘 Download 可解。D（◐）：webdav/SW/Android 回归 | 修 1（ext-v0.4.34）；扩展 849、Android 420；无 FATAL/ANR |
| 2026-12-31 11:08–11:16 | 第 20 轮 | E（⬜）：卸载重装 v1.17.24 建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步解锁 1 项 fatal 0。I（◐）：DPI 720x1280/240 首页/详情/设置 0 越界。G/C（必选回归）：全量 420 含 CrossEndDupUuidTest、扩展 kdbx-roundtrip 88、force-stop 冷启动 6 次数据在 | 无新 bug、无产品改动、不发版；扩展 845、Android 420；证据 round-20261231-1108/ |
| 2026-12-31 10:31–11:05 | 第 19 轮 | F：force-stop 后剪贴板明文残留（TOTP→force-stop→47s→粘贴 374915）→ 回前台按记录时刻兜底清除（修）。E（⬜）：降级 v1.17.33 保留 3 项+升回。B（◐）：12MB 附件跨端 sha256 一致。H（⬜）：jank 137 帧 6(4.38%)。I（◐）：解锁后字体 1.3/深色/横屏 0 越界+端到端。G/C（必选回归）：全量 420+[8.7][8.8]+双击解锁 | 修 1（v1.17.36）；扩展 845、Android 420；无 FATAL/ANR |

## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| Android 拉取 Bitwarden 卡片「有效期」拼接未过滤空值：只有年得 "2027/"、只有月得 "/12"，扩展 parseBwJsonItem/Interop 导入是 filter 非空后 join("/")（"2027"/"12"）→ 同条目跨端不一致 | buildItem 用 "${y.orEmpty()}/${m.orEmpty()}" | 8f669cd | v1.17.41 |
| Android 拉取 Bitwarden 布尔自定义字段（type=2）被强制转小写：v.equals("true",true).toString() 把 TRUE 改 true，扩展/Interop 导入原样保留 value | buildItem 布尔分支归一化 | 8f669cd | v1.17.41 |
| Android 推送 Bitwarden 的 buildCipherJson 未对 totpSecret 判空：空串/空白（"   "）生成 otpauth://totp/<标题>?secret= 写进 login.totp/顶层 totp 推送；导出 JSON/CSV/KDBX 已 isNotBlank 判空，推送漏了 | buildCipherJson 直接 totpToOtpauth 未判空 | 9d6cc13 | v1.17.40 |
| 扩展 addEntry 用真值判断 totpSecret：纯空白密钥（"   "）导出 KDBX 写成 otp/TOTP=otpauth://totp/<标题>?secret= 并记 PV_OtpSource=otp；Android isNotBlank 不写→两端导出不一致 | kdbx.js 未 trim 判空 | 4320251 | ext-v0.4.39 |
| 空/空白 totpSecret 导出 Bitwarden JSON/CSV 成垃圾 otpauth://...?secret= URI（Android 清空 TOTP 后 fields 留空串仍导出；扩展空白串同理）；Android 空串 username/password/notes 导出 "" 而扩展 null、note 缺 content 导出 null | 导出未 isNotBlank/trim 判空；空串字段口径未对齐扩展 | 29917bc(E)、83172b9(A) | ext-v0.4.38 / v1.17.39 |
| 扩展导入 Bitwarden JSON 纯空白字段（"   "）残留、空白 id 原样保留（Android isNullOrBlank/ifBlank 已删/生成 UUID）→ 同份 JSON 两端字段集/指纹不同 | parseBwJsonItem 只删 === ''、id 只判真值 | 29917bc | ext-v0.4.38 |
| 密码修改历史记录条件两端不一致：Android 首次设密码（旧空）/清空密码（新空）/非密码类型也记「修改密码」历史（old=null/空），扩展只在旧非空→新非空且不同时记 | EditScreen 只比新旧值、BrowserLogin.prepare 无条件 record | 83172b9 | v1.17.39 |
| 自动填充匹配列表同分同时间条目排序两端不一致：扩展 matchByDomain 用 localeCompare（依赖运行环境 locale，中文排拉丁前），Android 用 UTF-16 码点序；displayTitle/subtitle 回退规则也不同（空白标题不回退、回退域名、'passvault' vs 'PassVault'） | 扩展 match.js 未对齐 Android AutofillMatcher/MatchedCredential 的码点序与回退 | 22fb2aa | ext-v0.4.37 |
| CSV 未加引号字段含裸引号（如 a"b）时 parseCsv 进入引用模式吞掉后续行：2 条导入后只剩 1 条（两端同坏） | parseCsv 任何位置的引号都开启引用，未限定字段开头（RFC 4180） | 011fb6b(E)、8cc8cdb(A) | ext-v0.4.36 / v1.17.38 |
| CSV 标题/备注含裸 \r（如 a\rb）导出后未加引号，再导入被当换行：标题变 a 且多出一条垃圾记录（两端同坏） | csvEscape 只归一 \r\n，裸 \r 未归一 | 011fb6b(E)、8cc8cdb(A) | ext-v0.4.36 / v1.17.38 |
| Bitwarden JSON 时间戳两端不一致：扩展 Date.parse 宽松解析无时区/仅日期/非 ISO 算出时间戳（随本机时区漂移）、+08 得 NaN，Android 返回 0 或接受 +08 | 扩展 parseIsoMillis 未镜像 java.time（OffsetDateTime/Instant）口径 | 011fb6b | ext-v0.4.36 |
| CSV 导入（Bitwarden 格式）后纯空白字段残留：login_username/login_password 只有空格时扩展保留 fields.username="   "，Android isNullOrBlank 删除→同一 CSV 两端字段集不一致 | 扩展 importCsv 清理字段只删 === ''，未删纯空白串 | 41089ab | ext-v0.4.35 |
| 笔记图片/附件 id 含点/空格等字符（外部 KDBX，如 img-img.1、att-file.1:doc.pdf）时，保存/同步触发的媒体回收把仍在引用的文件当孤儿删掉（坏图、附件打不开） | orphanNoteFiles 用未清洗的原始 id 与清洗后的文件名比较 | d1288ea | v1.17.37 |
| 扩展「浏览器重启后保持解锁」解锁状态下关掉再打开，开关显示已开启但重启浏览器仍需重输主密码 | setPrefs 在 keepUnlocked=false 时清 pvSessionPersist，重新开启只改偏好不写回当前会话 | 56d4d3f | ext-v0.4.34 |
| Android 复制敏感内容后「设置→强行停止」App，45 秒后剪贴板仍保留验证码/密码明文 | force-stop 取消 AlarmManager 且进程不运行，无兜底清除 | b771e76 | v1.17.35 |
| v1.17.35 兜底在 onStart 无焦点时读到 primaryClip=null 并清零待清除记录，force-stop 后重启仍粘贴出验证码 | 无焦点系统拒绝读剪贴板，null 被当成无需清除 | 67edd98 | v1.17.36 |
| Android 本机存储写失败（只读/写满）时编辑页仍 toast「已添加/已保存」，首页只留截断小字，重启后条目丢失 | persist() 失败只设 syncStatus，无 toast/日志 | c2a88c1 | v1.17.34 |
| 200MB 压缩炸弹 KDBX 导入时 OutOfMemoryError 冒到主线程 FATAL EXCEPTION 闪退 | decodeResult 只 catch Exception，OOM 未捕获 | c2a88c1 | v1.17.34 |
| Bitwarden 错误两步验证码提示「请填入验证码后重试」误导（用户已填 6 位码） | parseTokenResponse 把 Invalid two factor token 判成 BwTwoFactorRequired | c2a88c1 | v1.17.34 |
| Android 笔记页「按标题」排序按 UTF-16 码点（中文 < 测试），与密码页（中文 Collator）和扩展（Intl.Collator zh-CN）顺序不一致 | NoteSort.Title 用 compareBy { it.title } 未用 Collator | bf2dea7 | v1.17.33 |
| Android 笔记搜索用 fields.values（含 isMarkdown=1、atts 与 Markdown 原文），搜「1」命中所有笔记；扩展搜 plain 正文+摘要 | 两端搜索字段口径不一致 | bf2dea7 | v1.17.33 |
| 扩展锁定/清空本机数据后 offscreen 文档仍持有主密码明文与解密附件二进制（lastDecodeBinaries 缓存无清除路径，offscreen 常驻） | offscreen.js 缓存 {key,password,binaries} 供 decode→encode 复用但无清理；锁定/清空只清 storage | 1180297 | ext-v0.4.33 |

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2026-12-31 | Bitwarden 映射 + G 跨端 + 端到端 + I iframe + F 残留 | 红 2→绿 438；16384 v1.17.41：r31-e2e 新建→TOTP→删除→恢复→导出 4717B decode 15/15；ext-r31 导入 17 项；fill-e2e 13/13；logcat 0 FATAL | round-20261231-1657/（android-fix-red/green、verify-android-export-r31.txt、fill-e2e-r31.txt） |
| 2026-12-31 | A/Bitwarden 推送空白 TOTP + G 跨端 + 端到端 + D 只读回归 | 修前红 1（BwImportFlowTest）→修后绿 436；16384 v1.17.40/118：r30-e2e 新建→TOTP 544582→删除→恢复→导出 4141B decode 14/14；ext-r30 导入 13 项；只读 EACCES→恢复保存成功；logcat 0 FATAL | round-20261231-1627/（android-fix-red/green、verify-android-export-r30.txt、r30-*.xml） |
| 2026-12-31 | A/G 空白 TOTP + G 端到端 + D 不可达/503 + I 自动填充 + E 热覆盖 | 修前红 1（kdbx-roundtrip）→修后绿 92/891；16384 导入 ext-r29.kdbx→导出 3581B→扩展 decode 12/12；不可达/503 无 FATAL；browser-e2e 77；雨见 0.4.39 16/16 cmp | round-20261231-1557/（ext-fix-red/green、ext-full-0439.txt、verify-android-export-r29.txt、r29-*.xml） |
| 2026-12-31 | B/A 导入导出空字段 + 历史条件 + G 端到端 + C 双击保存/冷启动 + F TOTP 窗口 | 修前红 4/5→绿（vault-ops 125、Android 435）；16384 r28 新建→双击保存→清空 TOTP→导出 JSON/CSV 8/8→KDBX decode 11/11→force-stop 在；雨见 0.4.38 16/16 | round-20261231-1524/（ext/android-fix-red/green、verify-export-r28.txt、verify-android-export-r28.txt） |
| 2026-12-31 | A 自动填充匹配排序/标题回退 + G 端到端 + C 双击保存/冷启动 + F 导出权限 | 修前红 5（扩展）→修后绿 edge-cases 114；Android 427 含 2 锚点；16384 r27-e2e 双击保存 4 项不重复、编辑历史/TOTP、删除恢复、导出 2925B decode 12 项一致；D 写满 blocked（/data 余 116GB） | round-20261231-1454/（ext-fix-red/green、verify-android-export-r27.txt、r27-*.xml） |
| 2026-12-31 | B/E CSV 裸引号/裸 \r/ISO 时间戳 + G 端到端 + C 冷启动 | 修前红 15（扩展）/3（Android）→修后绿（edge-cases 107、Android 425）；16384 端到端 r26-e2e 全流程 + 导出 decode 13 项一致；雨见 0.4.36 16/16 cmp | round-20261231-1425/（ext-fix-red/green、android-fix-red/green、verify-android-export-r26.txt） |
| 2026-12-31 | B/E CSV 空白字段跨端 + 扩展热覆盖 + C 冷启动 | CSV 空白字段两端差异修前红/修后绿（edge-cases 2 失败→85 通过，Android CrossEndCsvTest 3 项）；Edge headless dist 0.4.35 实测 12/12；雨见 0.4.35 16 文件 cmp 一致；16384 冷启动密码 2 项+笔记 r23-gc-note | round-20261231-1335/（ext-csv-blank-red/green、ext0435-csv-e2e.txt、r25-cold） |
## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
| 2026-12-31 | Android 推送 Bitwarden 的 buildCipherJson 恒写 folderId:null：更新带文件夹的条目（PUT）会清掉远端文件夹，本地 tags 仍在 | 推送带 tags 条目后 mapSync 回来 tags 为空 | 未修：需保存 folderId 映射（拉取未存 id），下轮评估；第 30 轮发现 |
| 2026-12-31 | 密码生成器边界 gen(0)：扩展回退 16 位（有测试断言），Android coerceIn(1,256) 得 1 位（UI 滑块 6..64 不可达，仅纯函数边界） | node -e "require('./src/lib/pwgen.js').gen(0).length" vs PwGen.gen(0, Opt()).length | 未修（UI 不可达，低优先；第 28 轮对比发现） |
| 2026-12-31 | 密码/笔记「按名称」排序中英混合标题两端不一致：Java Collator(Locale.CHINA) 拉丁在前，扩展 Intl.Collator('zh-CN') 中文在前（纯中文/纯英文一致） | node collprobe2.cjs / java CollProbe2.cpp | 未修：平台 Collator 实现差异，需统一自实现排序键；第 27 轮发现 |
| 2026-12-31 | Android 设置→同步与自动锁定无「清除 WebDAV 配置」入口：配置过 WebDAV 后无法回纯本地模式（只能改地址或清空数据） | 设置里保存任意 http://127.0.0.1 地址后想恢复本地模式 | 未修（UX 缺口，第 22 轮发现；本轮 root 改 pv_prefs dav_url 恢复） |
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
| 第 31 轮 → 第 32 轮 | 回归时效（最久未测子项）+ F 内存残留审查（Android）+ 必选 G×1 + C/D×1 | 回归时效：A 安全体检第 6 轮、A TOTP 第 10 轮、F 自动锁定第 6 轮、D 输入法第 16 轮；F ◐ 内存残留；未修：Android 无清除 WebDAV 入口、buildCipherJson folderId 恒 null、KDBX 末尾换行 trim、encode OOM、Collator 差异、gen(0) 边界 |
## 索引（子项级覆盖地图；永不归档）
> 这张表**永不归档**，是判断「哪些做过、哪些没做」的唯一依据。
> **关键规则：不能因为某个大维度做过一次就打成「已覆盖」**——每个维度拆成子项，逐项写状态和最后轮次。
> 状态取值只有三种：`✅ 已验证`（有证据）/ `◐ 部分`（只做了部分子项）/ `⬜ 未覆盖`。
> **选向时看的是子项**：优先挑 `⬜` 和 `◐` 里最久没碰的那种，而不是看大维度。
> **重复检测**：即使某子项标 `✅`，也要写「最后轮次」；超过 6 轮没复测的，下轮应安排一次回归（防回归/防长期未测）。

| 维度 | 子项 | 状态 | 最后轮次 | 证据 / 备注 |
|---|---|---|---|---|
| A 功能正确性与边界 | 条目/分组 CRUD、回收站恢复 | ✅ | 第 28 轮 | 密码修改历史记录条件对齐扩展（83172b9）；16384 r28-e2e 新建/清空 TOTP 保存/冷启动详情无动态密码；笔记媒体 GC 误删修复（d1288ea，v1.17.37）第 23 轮 |
| A | 搜索排序、密码生成器 | ✅ | 第 28 轮 | 两端 PwGen 一致；笔记按标题排序 Android 用中文 Collator、笔记搜索 7 查询与扩展一致（NoteSearchSortTest）；中英混合 Collator 与 gen(0) 边界差异见未修候选（第 27/28 轮） |
| A | 自动填充匹配规则 | ✅ | 第 27 轮 | matchByDomain tie-break 码点序 + displayTitle/subtitle 回退对齐 Android（ext-v0.4.37，22fb2aa）；Android AutofillLogicTest 2 锚点（427 项）；域名规则/多租户/IP 第 1–10 轮 |
| A | TOTP 生成与倒计时 | ✅ | 第 10 轮 | 126 条跨端样本一致 + 窗口边界（CrossEndTotpTest） |
| A | 导入导出（KDBX/JSON/CSV） | ✅ | 第 31 轮 | Bitwarden 拉取映射：卡片有效期只拼存在年月、布尔字段原值（8f669cd，1.17.41）；推送 buildCipherJson 空白 totpSecret 不写 otp（9d6cc13，1.17.40）；扩展 kdbx.js 空白 TOTP（4320251，0.4.39）；空白字段两端对齐（0.4.38/v1.17.39）；CSV 裸引号 第 26 轮 |
| A | Bitwarden 登录/两步验证/拉取/推送/退出 | ✅ | 第 18 轮 | 2FA 真机（mock --2fa）：发送邮箱码/错码提示修复/正确码登录成功（r18-ui-14..16、20、21）；登录/拉取/推送/退出第 14 轮（ui-02..26） |
| A | 安全体检各项判定 | ✅ | 第 6 轮 | 23 条跨端样本两端逐条一致 |
| A | 设置项生效与持久化 | ✅ | 第 21 轮 | popup 设置项真机点测 33/33（自动锁定/自动同步/keepUnlocked 修复/测试连接/保存配置/主题/在线图标/检查更新/KDBX 导出/改密/清空）；SW 层第 7 轮 |
| B 畸形与恶意输入 | 畸形 JSON / Bitwarden 导入 | ✅ | 第 26 轮 | CSV 裸引号不吞行、裸 \r 归一、ISO 时间 24 条断言两端镜像（CrossEndCsvTest/InteropFolderTest + edge-cases 107）；fuzz 300 次、bw-malformed.json 第 2 轮 |
| B | Markdown/图片引用 O(n²) fuzz | ✅ | 第 3 轮 | 修前 7.3s/72s → 1~4ms |
| B | 损坏/截断 KDBX、KDF 极端值 | ✅ | 第 24 轮 | 回归：CorruptKdbxTest 全绿（421 项）；9 样本两端 8–49ms 报错；KDF I=10^9/M=1GB/P=1000 拒绝（fdb79d5/1f4168e）；kdbx-roundtrip [9] |
| B | 压缩炸弹、重复 UUID、超长字符串 | ✅ | 第 18 轮 | 炸弹 200MB：扩展 10.4s/1102MB 不崩、Android OOM 修复（r18）；50MB 第 13 轮；重复 UUID 第 15 轮；超长第 12 轮 |
| B | emoji/零宽/RTL/组合字符 | ✅ | 第 9 轮 | unicode-cases.kdbx 跨端往返逐字符一致（emoji/ZWSP/ZWNJ/ZWJ/BOM/RLO/组合字符） |
| B | 畸形 TOTP secret / base32 填充 | ✅ | 第 10 轮 | totp-cases.json 含 INVALID/AAAA/=/空 secret；CrossEndTotpTest 126 条一致 |
| C 状态与并发 | 慢 WebDAV 同步 × 清空本机数据 | ✅ | 第 4 轮 | service-worker 216 项 |
| C | 配置/偏好保存 × 清空并发 | ✅ | 第 4 轮 | 6ec6cda |
| C | 解锁中重复提交、锁定/切换库 | ✅ | 第 28 轮 | 回归：16384 v1.17.39 编辑页快速双击保存（0.12s）只新增 1 条 r28-e2e 无重复（5 项）；解锁双击第 19 轮 |
| C | 扩展重载/浏览器重启状态恢复 | ✅ | 第 19 轮 | 回归：service-worker [8.8] 19 项全绿（本轮 845 项） |
| C | Android 切后台被系统杀掉再回来 | ✅ | 第 28 轮 | 回归：16384 v1.17.39 force-stop 冷启动解锁 5 密码（mig24/r21-login/r26-e2e/r27-e2e/r28-e2e）+ 笔记 r23-gc-note，r28 详情无动态密码（r28-cold0/1/2） |
| C | 双端同时改同一条目/分组 | ✅ | 第 8 轮 | 17 组共享样本双端同时改同一条目/标签冲突两端一致（无分组概念，用 tags 覆盖） |
| D 环境与异常 | WebDAV MOVE 不可用回退 | ✅ | 第 1 轮 | ext-v0.4.23 临时文件清理回归 |
| D | 未配置 WebDAV 点同步 | ✅ | 第 1 轮 | toast 不崩溃 |
| D | SAF 导出权限（0 字节） | ✅ | 第 5 轮 | MediaStore 兜底；KDBX 2861B / .pvault 3050B 实测 |
| D | 断网/弱网/超时/远端 5xx | ◐ | 第 29 轮 | 16384 真机：不可达 127.0.0.1:18929「网络错误」+ adb reverse 503 mock「服务器错误（503）」测试连接/同步失败提示正常无 FATAL（r29-sync1..4.xml）；第 22 轮不可达/503/15015ms 超时；UrlPolicy 拒非 loopback http |
| D | 令牌过期、存储只读/写满 | ◐ | 第 30 轮 | 16384 只读回归：chmod 555 files→保存失败「本地缓存写入失败 EACCES」+toast 无崩溃→chmod 755 保存成功（vault.bin 4738B）；令牌过期 BwTokenExpiryTest 436 全绿（refresh invalid_grant/401 文案）；Android 写满未测（/data 余 116GB） |
| D | 系统时间跳变、跨时区 | ✅ | 第 5 轮 | 解锁冷却单调时钟，16384 改时间 ±1h 实测 |
| D | 输入法遮挡、软键盘切换 | ✅ | 第 16 轮 | 16384：搜狗键盘高 0；xime 全屏键盘回车解锁成功（input-method.txt）；仅模拟器两种输入法 |
| E 升级与迁移 | KDBX 3.1/4.0 旧库两端读取 | ✅ | 第 24 轮 | 回归：CrossEndInteropTest 全绿（421 项）+ 扩展 kdbx-roundtrip 88；cross-end 376 项第 4 轮 |
| E | 外部 KeePass 库 id 对齐 | ✅ | 第 4 轮 | 6ec6cda |
| E | 旧配置字段缺失默认值 | ✅ | 第 4 轮 | getConfig/getPrefs 核对 |
| E | 覆盖安装保留数据（install -r） | ✅ | 第 20 轮 | 连升 5 次 install -r 1.17.28→1.17.36 每步保留 mig24；1.17.24→1.17.25 第 1 轮 |
| E | 扩展目录原地热覆盖后状态不丢 | ✅ | 第 29 轮 | 雨见 0.4.38→0.4.39 覆盖 16 文件 cmp 一致（备份 0.4.38，exclude_matches/crx-shim/.crx_storage_patch 保留）；0.4.37→0.4.38 第 28 轮；hot-overwrite 7/7 第 11 轮 |
| E | 卸载重装清数据后首启 | ✅ | 第 20 轮 | 16384 uninstall+install v1.17.24→首启解锁页→创建新库 pv-test-2026→空库首页→建 mig24（r20-ui-01/02）；v1.17.30 第 14 轮 |
| E | 降级安装行为 | ✅ | 第 19 轮 | 16384 install -d v1.17.34→v1.17.33 保留 3 项数据解锁正常、升回 1.17.34（r19-ui-03/04、downgrade-install.txt） |
| E | 旧版数据目录多版本连续升级 | ✅ | 第 20 轮 | 16384 卸载重装 v1.17.24→建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步解锁 1 项 fatal 0（r20-v117*-home.xml） |
| F 安全与隐私 | 清空数据后会话不复活 | ✅ | 第 2 轮 | service-worker 216 项并发清空用例 |
| F | 剪贴板定时清除 | ✅ | 第 19 轮 | v1.17.36：force-stop 后回前台按 clip_pending_until 兜底（无焦点保留记录、解锁重试），16384 重启粘贴为空（r19-ui-18）；AlarmManager 第 9 轮 |
| F | 切后台/锁屏自动锁定 | ✅ | 第 6 轮 | lock_min=1 后台 70s 回前台自动锁定（16384 实测） |
| F | 锁定后自动填充立即失效 | ✅ | 第 10 轮 | fill-e2e：锁定后点击密码框不填充、面板已锁定、get-credential 拒绝、get-matches locked |
| F | 日志/崩溃不吐明文密钥 | ✅ | 第 5 轮 | AppLog 调用点扫描无明文密钥 |
| F | 导出文件权限与落盘位置 | ◐ | 第 27 轮 | 16384 导出 2925B：SAF 0B（passvault-20261231.kdbx (5)）→ MediaStore 兜底 /sdcard/Download rwxrwxrwx；权限位 FUSE 管理（系统固定 rwxrwxrwx 不可深测）；第 21 轮同 |
| F | FLAG_SECURE 生效 | ✅ | 第 5 轮 | MainActivity/两个 Activity 按 blockCapture 设置 |
| F | 内存残留密钥、TOTP 窗口容错 | ◐ | 第 31 轮 | 扩展复核：setSession(null) 清 storage.session 会话（含主密码/vault）/DAV_PASS/persisted 副本/binaries 缓存/offscreen 缓存/剪贴板 pending；Android lock() CharArray 清零+清 pendingTwoFactor/NoteImages/shareCache（第 24 轮）；TOTP 窗口 16384 第 28 轮；concatToString 临时 String 不可清零 |
| F | 解锁会话持久化副本安全（加密/清除） | ✅ | 第 7 轮 | [8.8]：副本加密不含明文、锁定/超时/清空/关闭均清除、损坏不崩溃 |
| G | 导出→导入→再导出字段一致 | ✅ | 第 31 轮 | 16384 v1.17.41：ext-r31.kdbx 3 条→导入 17 项（13 密码 4 笔记）→导出 4717B→扩展 0.4.39 decode 15/15 一致（r31 字段/历史/笔记/r31-e2e TOTP、r30/r29/r28/r27/r23 完好）；第 30 轮 14/14 |
| G | 畸形数据两端解析一致 | ✅ | 第 20 轮 | 回归：CrossEndDupUuidTest 等全量 420 + kdbx-roundtrip 88 全绿；dup-uuid.kdbx 第 15 轮 |
| G | 两端同时改不同条目后合并 | ✅ | 第 18 轮 | 回归 MergeCrossEndTest 全绿（418 项）；diff-items 样本各取所改+双方新增保留第 8 轮 |
| G | 两端同时改同一条目冲突处理 | ✅ | 第 18 轮 | 回归 MergeCrossEndTest/SyncConflictTest 全绿（418 项）；17 组样本+冲突副本 history 对齐（f81bc56）第 8 轮 |
| G | 字节级往返 + 保存-重开-再保存幂等 | ✅ | 第 22 轮 | 16384 导出 1997B→扩展 decode→encode 2053B 幂等 true→Android 导入合并仍 2 项→再导出 1997B→扩展 decode 12 项一致（gen-r22-roundtrip.txt、verify-android-export-r22.txt） |
| G | .pvault 扩展↔Android 解密往返 | ✅ | 第 21 轮 | 回归：16384 导出 761B→扩展 pvlt.decrypt 2 项一致（verify-android-pvault.txt）；0.4.31 样本第 14 轮 |
| H 规模与性能 | 2000 条库两端性能基准 | ✅ | 第 3 轮 | 见性能基线 |
| H | 批量导入 500 条、大附件 | ✅ | 第 19 轮 | 12MB 附件跨端往返 sha256 704821f4 一致（att-ext/att-verify.txt）；500 条批量导入第 13 轮（BulkImportTest） |
| H | APK 冷启动、常驻内存峰值 | ✅ | 第 13 轮 | 16384 冷启动 1220ms、PSS 68.7MB（device-evidence.txt） |
| H | UI 卡顿（jank）观察 | ✅ | 第 19 轮 | 16384 gfxinfo 137 帧 janky 6(4.38%)、50th 5ms/90th 17ms/95th 34ms/99th 450ms（gfxinfo.txt） |
| I 兼容性与手工 | Android 自动填充服务识别 | ✅ | 第 1 轮 | dumpsys autofill |
| I | 真实 Edge/Chrome/雨见自动填充（iframe/多表单/动态渲染） | ◐ | 第 31 轮 | fill-e2e Edge headless 真实扩展 0.4.39 13/13（同源 iframe 填充/浮层/提交保存提示、无 form 多表单、动态渲染、生成强密码、锁定后不填充/拒绝）；browser-e2e 77 第 29 轮；Chrome/雨见真机未点测 |
| I | 保存提示条、密码生成器插入 | ✅ | 第 10 轮 | fill-e2e iframe 内提交保存提示、动态表单生成 16 位强密码同步确认框；browser-e2e [5b] |
| I | 深色模式、字体放大、TalkBack | ◐ | 第 21 轮 | 16384 无 TalkBack（pm list 空/accessibility null）无法实测朗读；语义标签检查第 20 轮；深色/字体 1.3 第 19 轮 |
| I | 横竖屏/分屏/小窗、不同 DPI | ◐ | 第 21 轮 | 分屏 blocked：MuMu am start --windowingMode 3 仍 fullscreen 900x1600；多 DPI 第 20 轮；横屏第 19 轮 |
| I | 真实 Chrome/短信/微信触发自动填充 | ◐ | 第 22 轮 | Chromium 真机：启用 autofill_service→登录页点密码框→probe user=1 pw=1 otp=1→「选择 PassVault 密码」→选 r21-login→用户名/密码/TOTP 600747 填入（r22-ui-09..12）；短信/微信缺 App |
| I | 低 API 级别模拟器抽查 | ⬜ | — | 第 26 轮 blocked：本机仅 MuMu Android 15（无低 API 模拟器） |
| J 发布产物验收 | zip/apk digest + 签名 + 版本号 | ✅ | 第 31 轮 | APK 10443247B 0f1554c6… 一致、签名 a071dacd…、v1.17.41/119、CI 52935946510 ✓；ext zip 247293B 5392b3a5…（Android release 重打包 0.4.39）；第 30 轮 APK c5edf88b… |
| J | 解压清单无多余文件、雨见目录与 dist 字节一致 | ✅ | 第 29 轮 | zip 17 文件与 dist 一致、雨见 16 文件 cmp 一致（备份 0.4.38，manifest 0.4.39 + exclude_matches + runtime 0.4.39） |

**覆盖率速查（每轮更新）**：✅ 已验证 54 项 / ◐ 部分 8 项 / ⬜ 未覆盖 1 项（共 63 子项）；未覆盖率 2%，优先补 ⬜。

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
| Android 单测 | 438 | 2026-12-31 | v1.17.41 / versionCode 119（+BwImportMappingTest 2，8f669cd） |
| 浏览器扩展 | 891（9 套件：fields 80 / vault-ops 125 / favicon 35 / update 32 / kdbx-roundtrip 92 / webdav 56 / edge-cases 114 / service-worker 280 / browser-e2e 77） | 2026-12-31 | ext-v0.4.39 |

## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2026-12-31 | 8f669cd(A) | v1.17.41 | 52935946510 ✓ | APK 10443247B 0f1554c6… 一致、签名 a071dacd…、16384 v1.17.41/119：r31-e2e 新建→TOTP 562235→删除→恢复→导出 4717B decode 15/15、ext-r31 导入 17 项；fill-e2e 13/13；扩展无新包（0.4.39，891）；Android 438；round-20261231-1657/ |
| 2026-12-31 | 9d6cc13(A) | v1.17.40 | 52932307305 ✓ | APK 10443251B c5edf88b… 一致、签名 a071dacd…、16384 v1.17.40/118：r30-e2e 新建→TOTP 544582→删除→恢复→导出 4141B decode 14/14、ext-r30 导入 13 项、只读 EACCES→恢复保存成功；扩展无新包（0.4.39，891）；Android 436；round-20261231-1627/ |
| 2026-12-31 | 4320251(E) | ext-v0.4.39 | ext 52928750706 ✓ | ext zip 247293B e2662dac… 一致、zip 17 与 dist 一致、雨见 16/16（备份 0.4.38）；Android 无新包（v1.17.39/117）；16384 ext-r29.kdbx→导入 9 项→导出 3581B decode 12/12；不可达/503 提示正常；扩展 891/Android 435；round-20261231-1557/ |
| 2026-12-31 | 29917bc(E)、83172b9(A) | ext-v0.4.38、v1.17.39 | ext 52924591979 ✓；APK 52925035099 ✓ | ext zip 247292B 15fcde2a…、雨见 16/16（备份 0.4.37）；APK 10443247B 020b600a…、签名 a071dacd…、16384/117：r28 清空 TOTP 导出 JSON/CSV 8/8、KDBX decode 11/11、双击保存、force-stop；扩展 887/Android 435；round-20261231-1524/ |
| 2026-12-31 | 22fb2aa(E)、033260f(测试) | ext-v0.4.37 | ext 52919851095 ✓ | ext zip 247280B 5d363012… 一致、zip 17 与 dist 一致、雨见 16/16（备份 0.4.36）；Android 无新包（v1.17.38/116）；16384 端到端 r27-e2e+导出 2925B decode 12 项一致；双击保存不重复；扩展 881/Android 427；round-20261231-1454/ |
| 2026-12-31 | 011fb6b(E)、8cc8cdb(A) | ext-v0.4.36、v1.17.38 | ext 52916108656 ✓；v1.17.38 52916474110 ✓ | ext zip f6c457a9… 一致、zip 17 与 dist 一致、雨见 16/16（备份 0.4.35）；APK b18f61cf… 一致、签名 a071dacd…、16384 v1.17.38/116；端到端 r26-e2e+导出 2653B decode 13 项一致；扩展 874/Android 425；round-20261231-1425/ |
| 2026-12-31 | 41089ab(E)、20ea918(测试) | ext-v0.4.35 | ext run 52910820839 ✓ | ext zip 246882B sha256 7833fc85… 与 digest 一致、manifest 0.4.35、zip 17 文件与 dist 一致、雨见 16/16 cmp 一致（备份 0.4.34）；扩展 849→852、Android 421→422；dist 0.4.35 导入空白 CSV 实测 12/12；16384 冷启动 2 密码+1 笔记；round-20261231-1335/ |
| 2026-12-31 | 无产品改动（仅测试/台账） | 无发版 | 无 | 16384 v1.17.37/115：force-stop 冷启动 3 项 notes 保留、导出 KDBX 2333B 扩展 decode 附件一致；扩展 849 / Android 421；证据 round-20261231-1305/ |
| 2026-12-31 | d1288ea(A) | v1.17.37 | v1.17.37 run 52903076512 ✓ | APK digest 68252067… 一致、签名 a071dacd…、16384 v1.17.37/115：r23-gc.kdbx 导入 notes/ 保留 img_1.png、att-file_1（v1.17.36 红：空目录）；扩展无新包（0.4.34，849）；Android 421；证据 round-20261231-1234/ |
| 2026-12-31 | 无产品改动（仅测试/台账） | 无发版 | 无 | 16384 v1.17.36/114：D 真机不可达/503/超时提示正常、Chromium 自动填充成功、G 往返幂等；扩展 849 / Android 420；证据 round-20261231-1203/ |
| 2026-12-31 | 56d4d3f(E) | ext-v0.4.34 | ext-v0.4.34 run 52895535688 ✓ | ext zip 6aea31bd… 一致、manifest 0.4.34、zip 与 dist 17/17、雨见 16/16（备份 0.4.33）；扩展 849；Android 无新包（420）；16384 导入 ext-r21→2 项→导出 KDBX 1997B/.pvault 761B 扩展解一致；popup 设置项 33/33；round-20261231-1132/ |
| 2026-12-31 | 无产品改动（仅测试/台账） | 无发版 | 无 | 16384 v1.17.36/114：E 多版本连升 1.17.24→1.17.36 保留 mig24、DPI 720x1280/240 0 越界、force-stop 回归；扩展 845 / Android 420；证据 round-20261231-1108/ |
| 2026-12-31 | 67edd98(A) | v1.17.36 | v1.17.36 run 52889848601 ✓ | APK digest 59e9d1e8… 一致、签名 a071dacd…、16384 v1.17.36/114 保留 4 项：force-stop 47s 后重启粘贴为空；扩展无新包（0.4.33，845）；Android 420；证据 round-20261231-1031/ |
| 2026-12-31 | b771e76(A) | v1.17.35 | v1.17.35 run 52888653455 ✓ | APK digest 0c4168d2… 一致、签名 a071dacd…；16384 装 1.17.35/113 保留 4 项，但 force-stop 绿验证失败（粘贴 087372：onStart 无焦点 primaryClip=null 清掉记录）→ v1.17.36 修正；Android 419；证据 round-20261231-1031/ |
| 2026-12-31 | c2a88c1(A)、eb68417(tools) | v1.17.34 | v1.17.34 run 52885054190 ✓ | APK digest 06c5471b… 一致、签名 a071dacd…、16384 v1.17.34/112 保留数据：只读保存 toast+日志、bomb200 不闪退、2FA 错码提示正确；扩展无新包（0.4.33，845）；Android 418；证据 round-20261231-1000/ |


> 更早记录见 `docs/ledger-archive/2026-Q4.md`（第 1–8 轮覆盖记录、第 1–17 轮已排查无问题已归档）。
