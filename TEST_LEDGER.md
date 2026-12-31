# PassVault 测试台账

更新时间：2026-12-31 19:05 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 40KB / 400 行**：超过就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账只保留最近 20 轮 / 30 条。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2026-12-31 18:07–19:00 | 第 33 轮 | A/G：扩展 totp.js 畸形 otpauth/Steam Base64 对齐 Android + 标题含 steam 不误判。G：ext-r33→16384 导入→r33-e2e→导出 6301B decode 16/16；ext-r33b→v1.17.42 导入→导出 6557B decode 9/9。TOTP 142 样本一致；改时间 +1h 不绕过；自动锁定 1 分钟 81s 锁屏 | 修 2（0.4.41/1.17.42）；扩展 907/Android 439；round-20261231-1807/ |
| 2026-12-31 17:27–17:52 | 第 32 轮 | A/G：扩展空标题条目 KDBX 导出 TOTP URI label 小写 passvault→PassVault 对齐 Android/interop。G：ext-r32.kdbx 4 条（含空标题 TOTP）→16384 导入 21 项→导出 5517B 22 项→扩展 decode 17/17。端到端 r32-e2e。A：安全体检 17/15/24 与扩展 audit 一致。D：搜狗键盘解锁 | 修 1（ext-v0.4.40）；扩展 895、Android 438；round-20261231-1727/ |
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

## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| 标题含 steam 子串的普通 TOTP 条目（如 r33-ext-steamlabel）导出 KDBX 用标题做 label，再导入被 label 含 Steam 规则误判为 Steam 令牌变 5 位字母码（16384 实测导入 6 位 483668，导出后扩展 decode 2KM2P） | 两端 label.contains/正则 /steam/i 子串匹配过宽 | d8a5b09 | ext-v0.4.41 / v1.17.42 |
| TOTP 畸形 otpauth 解析两端不一致：otpauth://Steam:user?... 扩展 new URL 抛后按整串含 steam 判 Steam 5 位码/Android 6 位码；# 在 ? 前扩展得空密钥；secret=%ZZ 扩展 decodeURIComponent 抛 URIError Android 保留原文出码；Steam Base64 扩展认 -_/空白 Android 拒绝 | 扩展 otpauthToSecret/base64Decode 未对齐 Android Totp.normalizeSecret | d8a5b09 | ext-v0.4.41 |
| 空标题条目（title 空/未规范化）导出 KDBX 时 otp/TOTP 字段 otpauth label 为小写 passvault：kdbx.js 把空 title 传给 totp.toOtpauth 走兜底 passvault，Android KdbxVault/interop.js 兜底都是 PassVault → 两端/两导出路径不一致 | totp.js toOtpauth 与 kdbx.js 兜底默认 label 未对齐 | 3833b32 | ext-v0.4.40 |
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

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2026-12-31 | TOTP 解析/Steam 判定 + G 跨端 + D 系统时间 + F 自动锁定 + 内存残留 | 红 6+3→绿 137/907、红 1→绿 439；16384：ext-r33→r33-e2e→导出 6301B decode 16/16；v1.17.42 ext-r33b→steamlabel2 6 位→导出 6557B decode 9/9；D 改时间 +1h 不绕过；自动锁定 81s 锁屏；lock() 无新问题 | round-20261231-1807/（ext-fix*、verify-android-export-r33*、r33-*.xml） |
| 2026-12-31 | 空标题 TOTP label + G 跨端 + 端到端 + 安全体检 + 输入法 | 红 1→绿 96/895；16384：ext-r32 导入 21 项→r32-e2e→TOTP→删除→恢复→导出 5517B decode 17/17（未命名 otp label 一致）；安全体检 17/15/24 与 audit 一致；搜狗键盘解锁；logcat 0 FATAL | round-20261231-1727/（ext-fix-red/green、verify-android-export-r32.txt、audit-r32.txt、r32-*.xml） |
| 2026-12-31 | Bitwarden 映射 + G 跨端 + 端到端 + I iframe + F 残留 | 红 2→绿 438；16384 v1.17.41：r31-e2e 新建→TOTP→删除→恢复→导出 4717B decode 15/15；ext-r31 导入 17 项；fill-e2e 13/13；logcat 0 FATAL | round-20261231-1657/（android-fix-red/green、verify-android-export-r31.txt、fill-e2e-r31.txt） |
| 2026-12-31 | A/Bitwarden 推送空白 TOTP + G 跨端 + 端到端 + D 只读回归 | 修前红 1（BwImportFlowTest）→修后绿 436；16384 v1.17.40/118：r30-e2e 新建→TOTP 544582→删除→恢复→导出 4141B decode 14/14；ext-r30 导入 13 项；只读 EACCES→恢复保存成功；logcat 0 FATAL | round-20261231-1627/（android-fix-red/green、verify-android-export-r30.txt、r30-*.xml） |
| 2026-12-31 | A/G 空白 TOTP + G 端到端 + D 不可达/503 + I 自动填充 + E 热覆盖 | 修前红 1（kdbx-roundtrip）→修后绿 92/891；16384 导入 ext-r29.kdbx→导出 3581B→扩展 decode 12/12；不可达/503 无 FATAL；browser-e2e 77；雨见 0.4.39 16/16 cmp | round-20261231-1557/（ext-fix-red/green、ext-full-0439.txt、verify-android-export-r29.txt、r29-*.xml） |
| 2026-12-31 | B/A 导入导出空字段 + 历史条件 + G 端到端 + C 双击保存/冷启动 + F TOTP 窗口 | 修前红 4/5→绿（vault-ops 125、Android 435）；16384 r28 新建→双击保存→清空 TOTP→导出 JSON/CSV 8/8→KDBX decode 11/11→force-stop 在；雨见 0.4.38 16/16 | round-20261231-1524/（ext/android-fix-red/green、verify-export-r28.txt、verify-android-export-r28.txt） |
| 2026-12-31 | A 自动填充匹配排序/标题回退 + G 端到端 + C 双击保存/冷启动 + F 导出权限 | 修前红 5（扩展）→修后绿 edge-cases 114；Android 427 含 2 锚点；16384 r27-e2e 双击保存 4 项不重复、编辑历史/TOTP、删除恢复、导出 2925B decode 12 项一致；D 写满 blocked（/data 余 116GB） | round-20261231-1454/（ext-fix-red/green、verify-android-export-r27.txt、r27-*.xml） |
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
| 第 33 轮 → 第 34 轮 | 回归时效（F 锁定后自动填充立即失效 第 10 轮、D 断网/5xx 第 29 轮、A 安全体检 第 32 轮）+ F 内存残留审查（扩展）+ 必选 G×1 + C/D×1 | 候选：F ◐ 内存残留（扩展 lock 路径复核）；回归：F 锁定后自动填充立即失效、D 断网/超时/5xx、A 安全体检；未修：Android 无清除 WebDAV 入口、buildCipherJson folderId 恒 null、KDBX 末尾换行 trim、encode OOM、Collator 差异、gen(0) 边界 |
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
| A | TOTP 生成与倒计时 | ✅ | 第 33 轮 | 142 条跨端样本两端一致（CrossEndTotpTest + vault-ops）；畸形 otpauth/Steam Base64 解析与标题含 steam 子串不误判修复（d8a5b09，0.4.41/1.17.42）；窗口边界第 28 轮 |
| A | 导入导出（KDBX/JSON/CSV） | ✅ | 第 33 轮 | TOTP 解析/Steam 判定对齐（d8a5b09，0.4.41/1.17.42）；空标题 TOTP label 对齐 PassVault（3833b32，0.4.40）；Bitwarden 拉取映射 8f669cd；推送 buildCipherJson 空白 totpSecret 9d6cc13；CSV 裸引号 第 26 轮 |
| A | Bitwarden 登录/两步验证/拉取/推送/退出 | ✅ | 第 18 轮 | 2FA 真机（mock --2fa）：发送邮箱码/错码提示修复/正确码登录成功（r18-ui-14..16、20、21）；登录/拉取/推送/退出第 14 轮（ui-02..26） |
| A | 安全体检各项判定 | ✅ | 第 32 轮 | 回归：16384 v1.17.41 安全体检弹窗 total 17/弱密码 15/待优化 24 与扩展 audit.js 对同库计算一致（weak 列表顺序一致，audit-r32.txt）；23 条跨端样本第 6 轮 |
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
| D | 系统时间跳变、跨时区 | ✅ | 第 33 轮 | 回归：16384 v1.17.41 输错 5 次冷却 30 秒→改时间 +1h 仍提示「请 16 秒后再试」不绕过→改回冷却到期解锁成功；第 5 轮 ±1h 不延长 |
| D | 输入法遮挡、软键盘切换 | ✅ | 第 32 轮 | 回归：16384 搜狗键盘 mInputShown=true 解锁按钮上移 1046 可点解锁成功（回车不提交为搜狗行为）；xime 全屏键盘回车解锁第 16 轮；仅模拟器两种输入法 |
| E 升级与迁移 | KDBX 3.1/4.0 旧库两端读取 | ✅ | 第 24 轮 | 回归：CrossEndInteropTest 全绿（421 项）+ 扩展 kdbx-roundtrip 88；cross-end 376 项第 4 轮 |
| E | 外部 KeePass 库 id 对齐 | ✅ | 第 4 轮 | 6ec6cda |
| E | 旧配置字段缺失默认值 | ✅ | 第 4 轮 | getConfig/getPrefs 核对 |
| E | 覆盖安装保留数据（install -r） | ✅ | 第 20 轮 | 连升 5 次 install -r 1.17.28→1.17.36 每步保留 mig24；1.17.24→1.17.25 第 1 轮 |
| E | 扩展目录原地热覆盖后状态不丢 | ✅ | 第 33 轮 | 雨见 0.4.40→0.4.41 覆盖 16 文件 cmp 一致（备份 0.4.40，exclude_matches/crx-shim/.crx_storage_patch 保留）；0.4.39→0.4.40 第 32 轮 |
| E | 卸载重装清数据后首启 | ✅ | 第 20 轮 | 16384 uninstall+install v1.17.24→首启解锁页→创建新库 pv-test-2026→空库首页→建 mig24（r20-ui-01/02）；v1.17.30 第 14 轮 |
| E | 降级安装行为 | ✅ | 第 19 轮 | 16384 install -d v1.17.34→v1.17.33 保留 3 项数据解锁正常、升回 1.17.34（r19-ui-03/04、downgrade-install.txt） |
| E | 旧版数据目录多版本连续升级 | ✅ | 第 20 轮 | 16384 卸载重装 v1.17.24→建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步解锁 1 项 fatal 0（r20-v117*-home.xml） |
| F 安全与隐私 | 清空数据后会话不复活 | ✅ | 第 2 轮 | service-worker 216 项并发清空用例 |
| F | 剪贴板定时清除 | ✅ | 第 19 轮 | v1.17.36：force-stop 后回前台按 clip_pending_until 兜底（无焦点保留记录、解锁重试），16384 重启粘贴为空（r19-ui-18）；AlarmManager 第 9 轮 |
| F | 切后台/锁屏自动锁定 | ✅ | 第 33 轮 | 回归：16384 v1.17.42 自动锁定 1 分钟→后台 81s 回前台锁屏页（r33-73/74）；第 6 轮 70s |
| F | 锁定后自动填充立即失效 | ✅ | 第 10 轮 | fill-e2e：锁定后点击密码框不填充、面板已锁定、get-credential 拒绝、get-matches locked |
| F | 日志/崩溃不吐明文密钥 | ✅ | 第 5 轮 | AppLog 调用点扫描无明文密钥 |
| F | 导出文件权限与落盘位置 | ◐ | 第 27 轮 | 16384 导出 2925B：SAF 0B（passvault-20261231.kdbx (5)）→ MediaStore 兜底 /sdcard/Download rwxrwxrwx；权限位 FUSE 管理（系统固定 rwxrwxrwx 不可深测）；第 21 轮同 |
| F | FLAG_SECURE 生效 | ✅ | 第 5 轮 | MainActivity/两个 Activity 按 blockCapture 设置 |
| F | 内存残留密钥、TOTP 窗口容错 | ◐ | 第 33 轮 | Android lock() 复核（第 33 轮）：masterPassword CharArray 清零、pendingTwoFactor masterKey fill(0)、NoteImages/shareCache/剪贴板/pendingTotpSecret 清理无新问题；扩展复核第 31 轮；TOTP 窗口第 28 轮；concatToString 临时 String 不可清零 |
| F | 解锁会话持久化副本安全（加密/清除） | ✅ | 第 7 轮 | [8.8]：副本加密不含明文、锁定/超时/清空/关闭均清除、损坏不崩溃 |
| G | 导出→导入→再导出字段一致 | ✅ | 第 33 轮 | 16384 v1.17.41：ext-r33 3 条→导入 19 密码→r33-e2e→导出 6301B 26 条→扩展 0.4.41 decode 16/16（r33-ext-steamlabel 6 位码一致）；v1.17.42：ext-r33b→21 项→导出 6557B 27 条 decode 9/9；第 32 轮 17/17 |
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
| J 发布产物验收 | zip/apk digest + 签名 + 版本号 | ✅ | 第 33 轮 | ext zip 247523B 6eda8631… 一致、雨见 0.4.41 16/16（备份 0.4.40）；APK 10443251B 70a8f2ff… 一致、签名 a071dacd…、16384 v1.17.42/120、CI ext 52949517659 ✓ / Android 52949889575 ✓ |
| J | 解压清单无多余文件、雨见目录与 dist 字节一致 | ✅ | 第 33 轮 | zip 17 文件与 dist 无差异、雨见 16 文件 cmp 一致（manifest 0.4.41 + exclude_matches + runtime 0.4.41，crx-shim/.crx_storage_patch 保留） |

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
| Android 单测 | 439 | 2026-12-31 | v1.17.42 / versionCode 120（+TotpSteamTest 1，d8a5b09） |
| 浏览器扩展 | 907（9 套件：fields 80 / vault-ops 137 / favicon 35 / update 32 / kdbx-roundtrip 96 / webdav 56 / edge-cases 114 / service-worker 280 / browser-e2e 77） | 2026-12-31 | ext-v0.4.41 |

## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2026-12-31 | d8a5b09(E+A) | ext-v0.4.41、v1.17.42 | ext 52949517659 ✓；APK 52949889575 ✓ | ext zip 247523B 6eda8631… 一致、雨见 16/16；APK 10443251B 70a8f2ff… 一致、签名 a071dacd…、16384 v1.17.42/120：ext-r33b 导入 21 项 steamlabel2 6 位 228147、导出 6557B 27 条 decode 9/9；扩展 907/Android 439；round-20261231-1807/ |
| 2026-12-31 | 3833b32(E) | ext-v0.4.40 | ext 52940106656 ✓ | ext zip 247295B 92dd6a8d… 一致、zip 17 与 dist 一致、雨见 16/16（备份 0.4.39）；Android 无新包（v1.17.41/119）；16384 ext-r32 导入 21 项→r32-e2e→导出 5517B decode 17/17；安全体检回归 17/15/24 一致；扩展 895/Android 438；round-20261231-1727/ |
| 2026-12-31 | 8f669cd(A) | v1.17.41 | 52935946510 ✓ | APK 10443247B 0f1554c6… 一致、签名 a071dacd…、16384 v1.17.41/119：r31-e2e 新建→TOTP 562235→删除→恢复→导出 4717B decode 15/15、ext-r31 导入 17 项；fill-e2e 13/13；扩展无新包（0.4.39，891）；Android 438；round-20261231-1657/ |
| 2026-12-31 | 9d6cc13(A) | v1.17.40 | 52932307305 ✓ | APK 10443251B c5edf88b… 一致、签名 a071dacd…、16384 v1.17.40/118：r30-e2e 新建→TOTP 544582→删除→恢复→导出 4141B decode 14/14、ext-r30 导入 13 项、只读 EACCES→恢复保存成功；扩展无新包（0.4.39，891）；Android 436；round-20261231-1627/ |
| 2026-12-31 | 4320251(E) | ext-v0.4.39 | ext 52928750706 ✓ | ext zip 247293B e2662dac… 一致、zip 17 与 dist 一致、雨见 16/16（备份 0.4.38）；Android 无新包（v1.17.39/117）；16384 ext-r29.kdbx→导入 9 项→导出 3581B decode 12/12；不可达/503 提示正常；扩展 891/Android 435；round-20261231-1557/ |
| 2026-12-31 | 29917bc(E)、83172b9(A) | ext-v0.4.38、v1.17.39 | ext 52924591979 ✓；APK 52925035099 ✓ | ext zip 247292B 15fcde2a…、雨见 16/16（备份 0.4.37）；APK 10443247B 020b600a…、签名 a071dacd…、16384/117：r28 清空 TOTP 导出 JSON/CSV 8/8、KDBX decode 11/11、双击保存、force-stop；扩展 887/Android 435；round-20261231-1524/ |
| 2026-12-31 | 22fb2aa(E)、033260f(测试) | ext-v0.4.37 | ext 52919851095 ✓ | ext zip 247280B 5d363012… 一致、zip 17 与 dist 一致、雨见 16/16（备份 0.4.36）；Android 无新包（v1.17.38/116）；16384 端到端 r27-e2e+导出 2925B decode 12 项一致；双击保存不重复；扩展 881/Android 427；round-20261231-1454/ |
| 2026-12-31 | 011fb6b(E)、8cc8cdb(A) | ext-v0.4.36、v1.17.38 | ext 52916108656 ✓；v1.17.38 52916474110 ✓ | ext zip f6c457a9… 一致、zip 17 与 dist 一致、雨见 16/16（备份 0.4.35）；APK b18f61cf… 一致、签名 a071dacd…、16384 v1.17.38/116；端到端 r26-e2e+导出 2653B decode 13 项一致；扩展 874/Android 425；round-20261231-1425/ |
| 2026-12-31 | 41089ab(E)、20ea918(测试) | ext-v0.4.35 | ext run 52910820839 ✓ | ext zip 246882B sha256 7833fc85… 与 digest 一致、manifest 0.4.35、zip 17 文件与 dist 一致、雨见 16/16 cmp 一致（备份 0.4.34）；扩展 849→852、Android 421→422；dist 0.4.35 导入空白 CSV 实测 12/12；16384 冷启动 2 密码+1 笔记；round-20261231-1335/ |
| 2026-12-31 | 无产品改动（仅测试/台账） | 无发版 | 无 | 16384 v1.17.37/115：force-stop 冷启动 3 项 notes 保留、导出 KDBX 2333B 扩展 decode 附件一致；扩展 849 / Android 421；证据 round-20261231-1305/ |
| 2026-12-31 | d1288ea(A) | v1.17.37 | v1.17.37 run 52903076512 ✓ | APK digest 68252067… 一致、签名 a071dacd…、16384 v1.17.37/115：r23-gc.kdbx 导入 notes/ 保留 img_1.png、att-file_1（v1.17.36 红：空目录）；扩展无新包（0.4.34，849）；Android 421；证据 round-20261231-1234/ |


> 更早记录见 `docs/ledger-archive/2026-Q4.md`（第 1–8 轮覆盖记录、第 1–17 轮已排查无问题已归档）。
