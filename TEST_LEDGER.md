# PassVault 测试台账

更新时间：2027-01-01 13:40 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 40KB / 400 行**：超过就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账只保留最近 20 轮 / 30 条。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2027-01-01 13:17–13:40 | 第 68 轮 | 按建议 G/C+超期回归 F/H+自选 ◐ I：KDBX 类型判定/图片 id/pvault 顶层数字语义契约迁移对齐扩展（共享向量 kdbx-type 7 条/note-image 13 条/pvault-top 36→41，反向红 3）；G 同条目冲突远端胜 mergeOk=true；C 解锁连点 3 次 76 项；F lock_min=1 后台 81s 锁屏；I 深色+字体 1.5；H 2000 条基准同量级；J 不发版（累积 1/3） | 修 3（未发版）；round-20270101-1317/ |
| 2027-01-01 12:47–13:06 | 第 67 轮 | 按建议 G/C+自选 ◐ I+候选评估：URL 校验剥离首尾 C0 对齐扩展 new URL（url-cases 27→35 两端同读，反向红 1）；G 两端同时改不同条目合并 mergeOk=true；C 切后台被杀冷启动 76 项；F 锁定后自动填充仅解锁提示；I 横屏 1600x900/420 76 项；E 150 保留 76；J v1.17.72 | 修 1（v1.17.72）；round-20270101-1248/ |
| 2027-01-01 12:20–12:43 | 第 66 轮 | 按建议 G/C+自选 ◐ F+候选评估：剩余 Kotlin trim 共享点对齐（UrlPolicy/Prefs/removeTag/Favicon/WebDavClient 改 JsText + 扩展 davUser trim；共享向量 77 条两端同读，反向红 7）；G 导出 93 items idem=true；C 扩展重载 [8.8]；F TOTP 470395；E 148→149 保留 76；J ext-v0.4.53+v1.17.71 | 修 1；round-20270101-1220/ |
| 2027-01-01 11:46–12:11 | 第 65 轮 | 按建议 G/B+C/D+自选 ◐ F+候选评估：密码修改历史解析逐条宽容对齐扩展（History.parse 逐条解析 JS Number/String；共享向量 history-cases 10→25 两端同读，反向红 2）；G 导出 93 items 往返 idem=true；D WebDAV mock 断网/503；F 导出权限 16861B 777；F 剪贴板 59s 清空；C 双端同条目远端胜；J v1.17.70 | 修 1（v1.17.70）；round-20270101-1146/ |
| 2027-01-01 11:17–11:45 | 第 64 轮 | 按建议 G/C+自选 ◐ I+候选评估：Markdown 渲染/预览空白口径两端对齐（Md.plain/build/MdRich 改 JsText + JS_WS 正则；共享向量 note-markdown 10→25 条两端同读，反向红 2）；G 字节级往返幂等 idem=true（92 items）；C 解锁三连点 75 项 0 FATAL；I 深色+字体 1.5；J v1.17.69 | 修 1（v1.17.69）；round-20270101-1116/ |
| 2027-01-01 10:45–11:20 | 第 63 轮 | 按建议 G/C+自选 ◐ I：保存字段清洗两端对齐（Android sanitizedForSave 删空串字段/丢空 key 自定义字段/空标题未命名；EditScreen 校验改 JsText；共享向量 save-cases 14 条两端同读，反向红 1）；G .pvault 往返扩展解密；C force-stop 冷启动 74 项；I Chrome 填充；A 端到端新建/编辑/TOTP/删除/恢复/导出 | 修 1（v1.17.68）；round-20270101-1045/ |
| 2027-01-01 10:14–10:28 | 第 62 轮 | 按建议 G/A：搜索关键词 trim 口径两端对齐（HomeScreen 搜索/noteMatchesQuery/passwordMatchesQuery +AutofillPickerModel 改 JsText；共享向量 search-cases 19 条两端同读，反向红 3）；16384 v1.17.67/145 install -r 保留 73 项解锁、搜 r35→8 项、搜 " r35 "→8 项、清空 73 项；J v1.17.67 | 修 1（v1.17.67）；round-20270101-1014/ |
| 2027-01-01 09:44–10:10 | 第 61 轮 | G/A 标签：标签清洗/排序空白口径两端对齐（TagOrder 改 JsText、EditScreen 4 处改用 parseInput、扩展 parseTagInput 抽到 vaultops；共享向量 tag-cases 13 条两端同读，反向红 1）；16384 v1.17.66 install -r 保留 73 项解锁、标签面板 tagA/tagB 去重实测；J ext-v0.4.52+v1.17.66 | 修 1（ext-v0.4.52+v1.17.66）；round-20270101-0944/ |
| 2027-01-01 09:06–09:50 | 第 60 轮 | 按建议：密码修改历史两端对齐（applyLogin 旧密码为空不记、old=null 省略，共享向量 history-cases 10 条两端同读，反向红 5/2）；G 改不同条目合并 mergeOk=true；C 冷启动 73 项；D 令牌过期随 482；E 主密码未知→pm clear 重建+导入 r56 备份 90 items；J ext-v0.4.51 | 修 1（ext-v0.4.51）；round-20270101-0910/ |
| 2027-01-01 08:34–09:10 | 第 59 轮 | 按建议+对比显示层：Android 列表摘要/预览/详情行/标题回退空白与 trim 口径对齐扩展（59bd766 v1.17.65，共享向量 ui-summary 28 条两端同读，反向红 2）；G .pvault 往返 102 items 空格密码保留；D BwTokenExpiryTest+A AutofillLogicTest/安全体检随 481 全绿；E install -r 保留 82 项；J 产物 | 修 1（v1.17.65）；round-20270101-0834/ |
| 2027-01-01 08:04–08:35 | 第 58 轮 | 按建议：TOTP 普通 secret 归一化保留内部空白对齐扩展（1bbf8ba v1.17.64，normalized 13 条共享向量，反向红 3 条）；G .pvault 往返（BW JSON/CSV 带空格 secret 保留）；C 解锁三连点 78 项；I 横屏 1600x900/DPI420 78 项；E install -r 92→95 items；J 产物 | 修 1（v1.17.64）；round-20270101-0804/ |

## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| KDBX 条目类型判定两端不同：无 PV_Type 时 Android 只判 notes 非空且 password 空→note，扩展 kdbx.js 还要求 UserName 空 → 带用户名+备注无密码条目 Android 判 note 扩展判 password | KdbxVault type 改 pv(PV_Type).ifEmpty{ notes 非空 && Password 空 && UserName 空 -> note }；kdbx-type-cases.kdbx 7 条两端同读；反向红 1 | ee63553 | 未发版（第 68 轮，1/3） |
| 笔记图片 id 空白集两端不同：Android extractImageIds 正则 Java \s 不含 NBSP/BOM/全角空格且 Kotlin trim → 尾部 NBSP 等被保留，扩展 types.js 用 JS \s + JS trim 排除 | 正则改 JsText.JS_WS（单一权威，Markdown.kt 复用）+ JsText.trim；note-image-cases.json 13 条两端同读；反向红 1 | ee63553 | 未发版（第 68 轮，1/3） |
| .pvault 顶层数字字符串 trim 两端不同：Android pvaultTopNumber 用 Kotlin trim（BOM 不剥）→ BOM+"7" 得 1，扩展 JS trim 得 7 | Interop pvaultTopNumber 改 JsText.trim；pvault-top-cases 36→41 两端同读；反向红 1 | ee63553 | 未发版（第 68 轮，1/3） |
| URL 校验 C0 差异：U+001C/U+0000 前缀或尾部 URL 扩展 new URL 剥离 C0 接受、Android okhttp 拒绝 | UrlPolicy.error 校验前 text.trim { it <= ' ' } 剥离首尾 C0（判空在剥离前）；normalize 保留原样；url-cases 27→35 两端同读；反向红 1 | d7ae7c6 | v1.17.72 |
| 剩余 Kotlin trim 共享点两端不一致：UrlPolicy 拒 BOM URL、Prefs.setDav/tagOrder、removeTag、Favicon 域名、WebDavClient url/user/dir；扩展 davUser 不 trim | 全改 JsText；UrlPolicy 判 URI scheme；Favicon hostOf IDN；normalizeDavConfig；扩展 davUser trim；向量 77 条；反向红 7 | 0fc856a/c75c17f | ext-v0.4.53 + v1.17.71 |
| 历史解析一端严格一端宽容：Android History.parse 用 kotlinx 严格解码整段 List<HistoryEntry>，history 一条畸形元素（t 字符串/缺 t/null/old 数字）→ 整段空，stripNonPassword 删 history 键（历史丢）；扩展 parseHistory 逐条宽容保留好记录 | History.parse 改逐条解析（JS Number/String 规则），坏元素跳过/转换；共享向量 history-cases 10→25 两端同读；反向红 2 | 2631b0e | v1.17.70 |
| Markdown 渲染/预览空白口径两端不同：Android Md.plain/build/MdRich 用 Kotlin trim/isBlank 与 Java 正则 \s（只含 ASCII 空白、BOM 不算空白），扩展 markdown.js 用 JS trim 与 JS \s → BOM/NBSP/全角空格行扩展识别、Android 原样保留 | JsText 加 trimEnd；Markdown.kt 全改 JsText + JS_WS 字符类；共享向量 note-markdown-cases 10→25 条两端同读；反向红 2 | c0b412c | v1.17.69 |
| 保存条目清洗两端不同：Android putItem 用 sanitizeInPlace（留空串字段/空 key→自定义字段/空标题留空），扩展 saveItemIntoVault 删空串字段、丢空 key、空标题未命名；EditScreen 校验 Kotlin isBlank vs JS trim | 新增 sanitizedForSave/sanitizeForSaveInPlace、putItem 改调用；EditScreen 3 处改 JsText.isBlank；共享向量 save-cases 14 条；反向红 1 | 14aa5da | v1.17.68 |
| 搜索空白集两端不一致：Android 搜索/选择器 Kotlin trim/isBlank，扩展 listItems/matchQuery/runSearch JS trim → BOM-only/BOM+r35 扩展返全部/命中与 Android 相反 | searchQuery/passwordMatchesQuery/HomeScreen/AutofillPickerModel 改 JsText；共享 search-cases 19 条；反向红 3 | 0e4c8ab | v1.17.67 |

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2027-01-01 | G 同条目冲突+C 解锁连点+F 锁屏自锁+I 深色/字体+H 性能基准 | 16384 v1.17.72/150（未发版）：r54-密码备注+r68-local，扩展同条目+r68-ext updatedAt 晚 60s→导入→导出 16941B 93 items remoteWins=true；冷启动连点解锁 3 次→76 项 0 FATAL；lock_min=1 后台 81s 锁屏；night+font1.5 锁屏/首页 76 项→恢复；2000 条 bench 同量级；prefs 3 键 | round-20270101-1317/ |
| 2027-01-01 | G 不同条目合并+C 切后台+F 自动填充+I 横屏+J 产物 | 16384 v1.17.72/150：install -r 保留 76 项 0 FATAL；注入 U+001C dav_url 修前保存被拒/修后通过 normalize 去尾斜杠；合并 r67-local+r67-ext mergeOk=true；force-stop 冷启动 4 文本→76 项；Chromium 锁定点密码框仅解锁提示→解锁页；1600x900/420 76 项→恢复；APK 33cfff6a… 签名 a071dacd… | round-20270101-1248/ |
| 2027-01-01 | G 向量+往返+C 重载+F TOTP+E 安装+J 产物 | 16384 v1.17.71/149：install -r 保留 76 项 0 FATAL；BOM/NBSP dav prefs 修前保存被拒/修后清洗 url/user/dir→清除回基线；导出 16893B 93 items 扩展 idem=true；TOTP 470395=扩展；service-worker 305 [8.8]；APK 24721a94… 签名 a071dacd…；雨见 16 文件一致 | round-20270101-1220/ |
| 2027-01-01 | G history 解析 + G 导出往返 + D 断网/503 + F 导出权限 + F 剪贴板 + J 产物 | 16384 v1.17.70/148：install -r 保留 76 项 0 FATAL；r65-hist 详情「密码修改记录」3 行（修前无）；导出 16861B→扩展 idem=true histOk=true；WebDAV mock 首次 1787ms/断网失败/恢复 1389ms/503 失败/清除回本地；导出落盘 777；复制 59s 粘贴空；双端同条目远端胜 r65-ext | round-20270101-1146/ |
| 2027-01-01 | A/G Markdown + G 字节级往返 + C 解锁三连点 + I 深色/字体 + J 产物 | 16384 v1.17.69/147：install -r 保留 75 项；r35-ext-note 边界 Markdown 渲染「BOM标题/☑ 任务/NBSP标题/全角项/▎ 引用」（修前原样）；导出 KDBX 92 items→扩展往返 idem=true；解锁三连点 75 项；night+font1.5 正常恢复；APK 9108b3b9… 签名 a071dacd… | round-20270101-1116/ |
| 2027-01-01 | A/G 保存清洗+G .pvault 往返+C 冷启动+I Chrome 填充+J 产物 | 16384 v1.17.68/146：install -r 保留 74 项解锁 0 FATAL；r63-save-old 清空 2FA 保存→导出 fields={}（修前为 {"totpSecret":""}）；r63-e2e TOTP 453872=扩展→删除→恢复→导出 92 items；force-stop 冷启动 74 项；Chrome 填充 r63u/••；APK d086275a… 签名 a071dacd… | round-20270101-1045/ |
| 2027-01-01 | A/G 搜索 trim + E 升级 + J 产物 | 16384 v1.17.67/145：install -r 保留密码 73 项解锁 0 FATAL；搜 r35→8 项、搜 " r35 "（前后空格）→8 项、清空→73 项；APK 10443251B digest 36a9c254…、签名 a071dacd…；扩展 1246 项（vault-ops 308） | round-20270101-1014/ |
| 2027-01-01 | A/G 标签清洗排序 + E 升级 + J 产物 | 16384 v1.17.66/144：install -r 保留密码 73 项解锁 0 FATAL；编辑 r35nbspu 标签面板输入 " tagA , tagB , tagA "→确定仅 tagA/tagB 两 chip（trim+去重）→保存详情 #r35 #tagA #tagB→取消选中恢复 #r35；ext zip 251693B digest 6a935711…；APK 10443251B f6c20cc8… | round-20270101-0944/ |
| 2027-01-01 | G 改不同条目合并+C 冷启动+D 令牌过期+J 产物 | 16384 v1.17.65/143：本地改 r54-密码备注 r60-local + 扩展改 r54-笔记 content r60-ext→导入→导出 16029B 90 items 两条各取所改 mergeOk=true（verify-r60-merge2.txt）；force-stop 冷启动解锁 73 项 0 FATAL；BwTokenExpiryTest 随 482；ext zip 248560B digest 884ab442… | round-20270101-0910/ |
| 2027-01-01 | G .pvault 往返+D 令牌过期+A 自动填充匹配+安全体检+J 产物 | 16384 v1.17.65/143：导入 r59 6 条→102 items→导出 33653B→扩展解密 r59-pv-panel/r59b-pv-panel password=" " 保留 spaceOk/bomOk=true；旧版卡片无「密码: ••••••」→新版有；BwTokenExpiryTest/AutofillLogicTest 随 481 全绿；0 FATAL | round-20270101-0834/ |
## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
| 2027-01-01 | URL 解析器 C0 差异：U+001C 前缀 URL 扩展 new URL 剥离 C0 接受、Android okhttp 拒绝；尾部 U+001C 扩展接受、Android 拒绝 | url-cases 追加候选 | 已修（第 67 轮，v1.17.72，d7ae7c6）：UrlPolicy.error 校验前剥离首尾 C0（U+0000–U+0020）+ url-cases 27→35 两端同读（反向红 1） |
| 2027-01-01 | WebDAV 密码空白语义不同：Android Prefs.setDavPass isBlank（空格/BOM 视为空→删密码），扩展仅空串不修改（空格保留）；清除入口也不同 | probe-ext-trim / 代码对照 | 已关闭（第 67 轮评估：UI 语义不同——Android 回填已存密码、清空即删；扩展留空保持原密文；配置不跨端传输、空格密码极低频，不改） |
| 2027-01-01 | 剩余 Kotlin trim 未对齐：App.removeTag/Prefs(WebDAV/BW 配置)/UrlPolicy/WebDavClient/UpdateChecker/Favicon | grep 对照 | 已修（第 66 轮，ext-v0.4.53 + v1.17.71，0fc856a/c75c17f）：UrlPolicy/Prefs.setDav/tagOrder/removeTag/Favicon/WebDavClient 改 JsText + 共享向量 77 条；UpdateChecker/Prefs BW 非共享语义关闭 |
| 2027-01-01 | history 严格 vs 宽容（第 63 轮建议提及，台账无明细记录） | 待补复现脚本 | 已修（第 65 轮，2631b0e v1.17.70）：History.parse 逐条宽容对齐扩展 parseHistory + 共享向量 history-cases 10→25 两端同读（反向红 2） |
| 2027-01-01 | item 级畸形类型（createdAt/updatedAt/favorite/deleted/noteOrder）扩展 normalizeVault 保留原值 vs Android 强类型 | parsePvaultJson 对比 normalizeVault item 字段 | 已修（第 56 轮，ext-v0.4.50 + v1.17.62，662ba9b/3f2497b）：两端 normalizeVaultItemTop/pvaultTopNumber 同规则 + 共享向量 pvault-item 28 条两端同读（反向红 27/1） |
| 2026-12-31 | Android 设置无「清除 WebDAV 配置」入口：配置过 WebDAV 后无法回纯本地模式（第 22 轮发现） | 设置里保存任意 http://127.0.0.1 地址后想恢复本地模式 | 已修（v1.17.58，823b49d）：按钮+确认弹窗、clearDavFrom 清 5 键、16384 清除→重启仍本地模式 67 项（第 52 轮） |
| 2026-12-31 | Android 大库编码/导出 OOM 未防护：encode 路径未包 OOM（导入已修） | 库中导入超长备注后导出 KDBX | 已修（v1.17.59，ce339db）：guardKdbxEncodeMemory 包 encode，KdbxOomGuardTest 2 项（第 53 轮） |
| 2027-01-01 | .pvault 顶层 format/rev/updatedAt 为字符串/布尔、app 为数组/对象时两端类型不同（Android 强类型 Long/Int/String，扩展保留原值） | parsePvaultJson 对比 normalizeVault | 已修（第 55 轮，ext-v0.4.49 + v1.17.61，79e9065/1c72341）：两端 normalizeVaultTop/pvaultTopNumber 同规则 + 共享向量 pvault-top 36 条两端同读（反向红 24/1） |
| 2026-12-31 | Android（kotpass 0.13.0）解析/写入 KDBX 时 trim 文本节点首尾空白：Notes 末尾换行经 Android 打开保存即丢失（"abc\n"→"abc"），扩展保留→跨端不一致 | gen-long-cases.mjs 原始样本 notes 末尾换行期望 693000 实得 692999 | 已关闭（已知限制，第 49 轮评估写 RELEASE_NOTES；kotpass 0.13.0 最新无修复） |
| 2026-12-30 | Android 剪贴板定时清除靠主线程 Handler.postDelayed：复制密码后进程被杀/设备休眠时 45 秒清除不执行（剪贴板保留明文） | 复制密码后杀进程等 45 秒看剪贴板 | 已修（v1.17.29，e6266a3）：AlarmManager setAndAllowWhileIdle + ClipboardClearReceiver；16384 am kill 46s 后剪贴板已清 |
| 2026-12-30 | Android 设置里强行停止（am force-stop）后系统取消应用 alarm 与广播，剪贴板兜底清除不触发（Android stopped state 机制） | 复制→force-stop→等 45s 剪贴板仍在 | 已修（v1.17.36，67edd98）：Prefs.clip_pending_until + pendingDecision（无焦点保留记录）+ 延迟/解锁重试；16384 force-stop 47s 后重启粘贴为空 |
| 2026-12-30 | 扩展 `pv:config-save`（切换/修改 WebDAV 配置）不在写锁里，与在途同步/解锁并发时可能以旧配置写回 | 慢 WebDAV 下改配置并同步 | 已修（ext-v0.4.26，6ec6cda）：本地写 handler 全进写锁，并发清空不残留 pvConfig/pvPrefs |
| 2026-12-30 | Android 解锁失败冷却用墙钟 `Prefs.unlockUntil`，改系统时间可绕过或延长 | 解锁页多次输错后改系统时间 | 已修（v1.17.28，1db20e0）：单调时钟 + 旧墙钟值迁移；16384 实测改时间 ±1h 不绕过/不延长 |
| 2026-12-31 | Android KDBX 导入经 kotpass trim 把 NBSP 标题变空→「未命名」、NBSP 用户名变空（扩展保留 NBSP） | ext-r35.kdbx 导入 16384 后 picker 显示 未命名/r35nbspu；verify-android-export-r35.txt knownDiffs | 已关闭（已知限制，同 kotpass trim 类，第 49 轮评估写 RELEASE_NOTES） |
| 2026-12-31 | Totp.normalizeSecret 仍用 Kotlin trim：BOM 前导 otpauth 不识别、U+001C 前导被 trim（JSON 导入 SEP-only totp Android 丢 totpSecret 扩展保留） | Interop 的 totp 判定已走 JsText，但 normalizeSecret 内部 raw.trim()/\s+ 未对齐 JS trim | 已修（v1.17.46，3c7443c）：Totp/KdbxVault 改走 JsText（第 37 轮） |

## 下轮建议（每轮开场必看，最新在最上面）
> 每轮结束把「下轮建议主攻维度 + 具体候选」写在这里，并删掉上一轮那行（只保留最近 1~2 条建议，避免堆积）。
> **开场第 1 步除了读台账，必须读这一节并优先按它执行**；如果本轮换了方向，要在覆盖记录里写明原因。
| 轮次 | 建议主攻 | 具体候选 / 理由 |
|---|---|---|
| 第 68 轮 → 第 69 轮 | 必选 G×1 + C/D×1 + 超期回归 | 候选：G .pvault 扩展↔Android 解密往返（第 63 轮）、G 字节级往返（第 64 轮）、G 两端同时改不同条目（第 67 轮）；C 解锁中重复提交（第 68 轮）、D 令牌过期（第 60 轮）、D 断网/5xx（第 65 轮）；超期回归：B Markdown fuzz（第 3 轮）、A 自动填充匹配（第 59 轮） |
| 第 68 轮 → 第 69 轮 | 自选 ◐/⬜ + 候选评估 | ◐ 最久未碰：I 雨见真机填充（第 55 轮）、I 真实 Chrome 填充（第 63 轮）、F 内存残留/TOTP（第 66 轮）；候选：KDBX PV_Data 非字符串值 Android Map<String,String> 解码可能丢字段 vs 扩展保留（待验证）；发版计数第 2/3 轮（第 70 轮发版+收敛趋势统计） |

## 索引（子项级覆盖地图；永不归档）
> 这张表**永不归档**，是判断「哪些做过、哪些没做」的唯一依据。
> **关键规则：不能因为某个大维度做过一次就打成「已覆盖」**——每个维度拆成子项，逐项写状态和最后轮次。
> 状态取值只有三种：`✅ 已验证`（有证据）/ `◐ 部分`（只做了部分子项）/ `⬜ 未覆盖`。
> **选向时看的是子项**：优先挑 `⬜` 和 `◐` 里最久没碰的那种，而不是看大维度。
> **重复检测**：即使某子项标 `✅`，也要写「最后轮次」；超过 6 轮没复测的，下轮应安排一次回归（防回归/防长期未测）。

| 维度 | 子项 | 状态 | 最后轮次 | 证据 / 备注 |
|---|---|---|---|---|
| A 功能正确性与边界 | 条目/分组 CRUD、回收站恢复 | ✅ | 第 63 轮 | 端到端 16384 v1.17.68：新建 r63-e2e(TOTP 453872 与扩展一致)→编辑备注→删除 74→回收站恢复 75→导出 92 items；保存清洗对齐（14aa5da，共享向量 save-cases 14 条）；第 55 轮 |
| A | 搜索排序、密码生成器 | ✅ | 第 62 轮 | 搜索关键词 JS trim 口径对齐（0e4c8ab v1.17.67）：HomeScreen/noteMatchesQuery/passwordMatchesQuery/AutofillPickerModel 改 JsText，共享向量 search-cases 19 条两端同读（扩展 vault-ops 308、Android 486），反向红 3；PwGen gen(0) 对齐扩展（96a0d4d，第 51 轮）；中英 Collator 见未修候选 |
| A | 自动填充匹配规则 | ✅ | 第 59 轮 | 超期回归 481 全量：AutofillLogicTest（match-cases 64+17 共享向量）通过；第 49 轮 normalizeDomain/isIpv4 对齐扩展（7be2e62 v1.17.55）；第 35 轮 isJsBlank/jsTrim |
| A | TOTP 生成与倒计时 | ✅ | 第 58 轮 | 回归 479 全量：CrossEndTotpTest 162 条+normalized 13 条；16384 v1.17.64 解锁首页 78 项（r58 3 条带空格 secret 入库）；第 57 轮；第 55 轮 |
| A | 导入导出（KDBX/JSON/CSV） | ✅ | 第 68 轮 | 16384 v1.17.72：导出 16909B→扩展改→导入→导出 16941B 93 items mergeOk=true（verify-r68-conflict.txt）；第 60 轮；第 56 轮 |
| A | Bitwarden 登录/两步验证/拉取/推送/退出 | ✅ | 第 55 轮 | 超期回归（第 47 轮）：BwImportFlowTest/BwTokenExpiryTest/BwMerge 等随 Android 全量 477 通过；folderId 保留第 47 轮；空白口径第 40 轮 |
| A | 安全体检各项判定 | ✅ | 第 59 轮 | 超期回归 481 全量：audit 共享样本随全量通过；第 50 轮 16384 v1.17.56 安全体检页面正常（r50-03）；第 34 轮 isWeak 对齐 9fbb941 |
| A | 列表摘要/预览/详情行/标题回退两端一致 | ✅ | 第 64 轮 | Markdown 预览（Md.plain）/详情渲染（Md.build/MdRich）空白口径对齐扩展（c0b412c，共享向量 note-markdown 25 条）；16384 r35-ext-note 边界渲染正确；第 59 轮；第 56 轮 |
| A | 设置项生效与持久化 | ✅ | 第 67 轮 | 16384 v1.17.72：注入 U+001C 前缀 dav_url 保存通过并 normalize 去尾斜杠（prefs-after-post.xml）；第 66 轮 BOM/NBSP 清洗；第 52 轮 |
| B 畸形与恶意输入 | 畸形 JSON / Bitwarden 导入 | ✅ | 第 56 轮 | .pvault item 级畸形类型 28 条共享向量两端同读（扩展 vault-ops 203 + sw 300、Android InteropPvaultTest 7）；顶层类型第 55 轮；原型键第 54 轮 |
| B | Markdown/图片引用 O(n²) fuzz | ✅ | 第 64 轮 | 回归 488 全量：MarkdownTest O(n²) 线性用例过；共享向量 note-markdown 10→25 条（BOM/NBSP/全角空格/U+001C/U+2028）两端同读，Md.plain/build 空白口径对齐扩展；第 3 轮 |
| B | 损坏/截断 KDBX、KDF 极端值 | ✅ | 第 41 轮 | 16384 v1.17.49 导入 500B 截断样本 toast 报错不崩、条目仍 48（r41-13/14）；CorruptKdbxTest 全量 455；kdbx-roundtrip [9]；KDF 上限第 24 轮 |
| B | 压缩炸弹、重复 UUID、超长字符串 | ✅ | 第 18 轮 | 炸弹 200MB：扩展 10.4s/1102MB 不崩、Android OOM 修复（r18）；50MB 第 13 轮；重复 UUID 第 15 轮；超长第 12 轮 |
| B | emoji/零宽/RTL/组合字符 | ✅ | 第 34 轮 | audit-cases 新增 emoji-mixed-a/1、emoji-cjk 代理对弱密码判定两端一致（9fbb941/f0ec735）；unicode-cases.kdbx 跨端逐字符一致 第 9 轮 |
| B | 畸形 TOTP secret / base32 填充 | ✅ | 第 58 轮 | 带空格普通 secret 归一化两端同规则（normalized 13 条共享向量两端同读，反向红 3）；Steam Base64 无 padding 10 条两端一致；%FF/负时间第 57 轮；第 37 轮 |
| C | 慢 WebDAV 同步 × 清空本机数据 | ✅ | 第 54 轮 | 回归 service-worker 298 项全通过：[8.5] 同步中清空 [8.6] 配置/偏好×清空；第 45 轮；6ec6cda 第 4 轮 |
| C | 配置/偏好保存 × 清空并发 | ✅ | 第 4 轮 | 6ec6cda |
| C | 解锁中重复提交、锁定/切换库 | ✅ | 第 68 轮 | 回归 16384 v1.17.72：force-stop 冷启动→输主密码→解锁连点 3 次→仅进一次首页 76 项 0 FATAL（r68-triple-home.xml）；第 64 轮 |
| C | 扩展重载/浏览器重启状态恢复 | ✅ | 第 66 轮 | 回归 service-worker 305 项全通过：[8.8] 会话持久化（不含明文/重启恢复/锁定清除/损坏回锁定）；第 60 轮 |
| C | Android 切后台被系统杀掉再回来 | ✅ | 第 67 轮 | 回归 16384 v1.17.72：force-stop → 冷启动锁屏 4 文本 → 解锁首页 76 项 0 FATAL（r67-cold-lock/home.xml）；第 63 轮 |
| C | 双端同时改同一条目/分组 | ✅ | 第 65 轮 | 16384 v1.17.70：本地改 r54-密码备注 +r65-local → 扩展改同条目 notes=r65-ext（updatedAt 晚 5s）→ 导入远端胜 r65-ext（r65-r54-detail3.xml）+ MergeCrossEndTest 随全量 489；第 47 轮 |
| D 环境与异常 | WebDAV MOVE 不可用回退 | ✅ | 第 1 轮 | ext-v0.4.23 临时文件清理回归 |
| D | 未配置 WebDAV 点同步 | ✅ | 第 1 轮 | toast 不崩溃 |
| D | SAF 导出权限（0 字节） | ✅ | 第 5 轮 | MediaStore 兜底；KDBX 2861B / .pvault 3050B 实测 |
| D | 断网/弱网/超时/远端 5xx | ◐ | 第 65 轮 | 16384 v1.17.70 WebDAV mock 18362：首次同步 1787ms（MKCOL/PUT 201/GET 200）、停 mock 网络异常重试 1 次失败、恢复 1389ms、503 重试失败、清除回本地（device-applog-r65.txt）；写满未测 |
| D | 令牌过期、存储只读/写满 | ◐ | 第 60 轮 | 回归：BwTokenExpiryTest 随 Android 全量 482 通过；第 59 轮；16384 chmod 555 第 47 轮；写满未测 |
| D | 系统时间跳变、跨时区 | ✅ | 第 51 轮 | 回归 16384 v1.17.57：输错 5 次冷却→改时间 +1h 仍「请 18 秒后再试」→auto_time 恢复后到期解锁 63 项（r51-40..42）；第 41 轮 ±1h 不绕过/不延长 |
| D | 输入法遮挡、软键盘切换 | ✅ | 第 42 轮 | 回归 16384 v1.17.50：搜狗键盘 mInputShown=true 解锁按钮上移 1046 可点解锁 48 项（r42-21..23）；第 32 轮；xime 全屏键盘回车解锁第 16 轮；仅模拟器两种输入法 |
| E 升级与迁移 | KDBX 3.1/4.0 旧库两端读取 | ✅ | 第 48 轮 | 回归：扩展 kdbx.decode kdbx31/kdbx40/kdbx31-external 与 Android CrossEndInteropTest 期望逐项一致（r48-oldlib-pwgen-search.txt ALL OK）；全量 464 通过；第 24 轮 |
| E | 外部 KeePass 库 id 对齐 | ✅ | 第 4 轮 | 6ec6cda |
| E | 旧配置字段缺失默认值 | ✅ | 第 4 轮 | getConfig/getPrefs 核对 |
| E | 覆盖安装保留数据（install -r） | ✅ | 第 67 轮 | 回归 16384：v1.17.71/149→v1.17.72/150 install -r 保留 76 项解锁 0 FATAL（r67-post-home.xml）；第 66 轮 |
| E | 扩展目录原地热覆盖后状态不丢 | ✅ | 第 61 轮 | 雨见 0.4.51→0.4.52 覆盖 16 文件 cmp 一致（备份 0.4.51，exclude_matches/crx-shim/.crx_storage_patch 保留，runtime 0.4.52）；第 56 轮；第 55 轮 |
| E | 卸载重装清数据后首启 | ✅ | 第 60 轮 | 16384 v1.17.65：主密码未知→pm clear→首启建库(<主密码>)→导入 r56 备份 90 items（73 密码）；基线变更：丢失 r57-r59 12 条测试条目；第 57 轮；第 49 轮 |
| E | 降级安装行为 | ✅ | 第 52 轮 | 回归 16384：v1.17.58/136 → install -d v1.17.57/135 成功→解锁保留 67 项本地模式 0 FATAL（r52-30）→install -r 升回 v1.17.58/136；第 19 轮 v1.17.34→33 |
| E | 旧版数据目录多版本连续升级 | ✅ | 第 20 轮 | 16384 卸载重装 v1.17.24→建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步解锁 1 项 fatal 0（r20-v117*-home.xml） |
| F 安全与隐私 | 清空数据后会话不复活 | ✅ | 第 2 轮 | service-worker 216 项并发清空用例 |
| F | 剪贴板定时清除 | ✅ | 第 65 轮 | 16384 v1.17.70：详情复制 r65p → 搜索框粘贴出现（r65-clip-1.xml）→ 59s 后再粘贴为空（r65-clip-2.xml）；force-stop 兜底第 48 轮；第 19/9 轮 |
| F | 切后台/锁屏自动锁定 | ✅ | 第 68 轮 | 回归 16384 v1.17.72：注入 lock_min=1→HOME 后台 81s（13:32:34→13:33:55）→回前台锁屏 4 文本（r68-relock.xml）；第 49 轮 |
| F | 锁定后自动填充立即失效 | ✅ | 第 67 轮 | 回归 16384 v1.17.72：force-stop 后 Chromium 点密码框仅「解锁 PassVault/点击解锁」→ 点击进解锁页（r67-autofill-locked/unlock-auth.xml）；第 50 轮 |
| F | 日志/崩溃不吐明文密钥 | ✅ | 第 5 轮 | AppLog 调用点扫描无明文密钥 |
| F | 导出文件权限与落盘位置 | ◐ | 第 65 轮 | 16384 v1.17.70 导出 KDBX 落盘 Downloads passvault-20270101-120313.kdbx 16861B 权限 777（非 0 字节）；第 60 轮；权限位不可深测、写满未测 |
| F | FLAG_SECURE 生效 | ✅ | 第 5 轮 | MainActivity/两个 Activity 按 blockCapture 设置 |
| F | 内存残留密钥、TOTP 窗口容错 | ◐ | 第 66 轮 | 16384 v1.17.71 r63-e2e 详情码 470395 = 扩展 totp.code 同窗口（verify-r66-totp.txt）；CrossEndTotpTest 162 随 496；concatToString 残留不可清零第 33 轮 |
| F | 解锁会话持久化副本安全（加密/清除） | ✅ | 第 7 轮 | [8.8]：副本加密不含明文、锁定/超时/清空/关闭均清除、损坏不崩溃 |
| G | 导出→导入→再导出字段一致 | ✅ | 第 66 轮 | 16384 v1.17.71：导出 KDBX 16893B 93 items → 扩展 decode/encode/decode idem=true、r65-hist histOk=true（verify-r66-rt.txt）；第 65 轮 |
| G | 畸形数据两端解析一致 | ✅ | 第 68 轮 | 共享向量 url 27+dav 10+favicon 29+tag-remove 11+kdbx-type 7+note-image 13+pvault-top 41 两端同读（JsText 空白集/BOM/NBSP/全角/U+001C）；反向红 3；第 66 轮 |
| G | 两端同时改不同条目后合并 | ✅ | 第 67 轮 | 16384 v1.17.72：设备改 r54-密码条目 notes r67-local + 扩展改 r54-笔记 content r67-ext→导入→导出 16925B 93 items mergeOk=true（verify-r67-merge.txt）；第 60 轮 |
| G | 两端同时改同一条目冲突处理 | ✅ | 第 68 轮 | 16384 v1.17.72：设备改 r54-密码备注 +r68-local，扩展改同条目 +r68-ext updatedAt 晚 60s→导入→导出 16941B 93 items remoteWins=true mergeOk=true（verify-r68-conflict.txt）；第 56 轮 |
| G | 字节级往返 + 保存-重开-再保存幂等 | ✅ | 第 64 轮 | 16384 v1.17.69：Android 导出 KDBX 16653B 92 items → 扩展 decode→encode→decode idem=true（verify-r64-rt.txt）；第 54 轮；第 51 轮 |
| G | .pvault 扩展↔Android 解密往返 | ✅ | 第 63 轮 | 16384 v1.17.68 导出 r63-new/r63-final.pvault → 扩展 pvlt 解密：r63-e2e 字段完整、r63-save-old fields={}（修前 r63-old2 为 {"totpSecret":""}）；第 57 轮；第 55 轮 |
| H 规模与性能 | 2000 条库两端性能基准 | ✅ | 第 68 轮 | 复测 bench-ext.mjs（bench-ext-r68.txt）：listItems 8.9ms/查询 4.8ms/audit 8.4ms/match 25.1ms/JSON 19.4/27.1ms/CSV 13.6/40.8ms/kdbx encode 480.8ms/decode 621.0ms；与第 53 轮同量级；见性能基线 |
| H | 批量导入 500 条、大附件 | ✅ | 第 50 轮 | 回归：BulkImportTest 随全量 468 通过；12MB 附件跨端往返 sha256 704821f4 第 19 轮（att-ext/att-verify.txt）；500 条批量导入第 13 轮 |
| H | APK 冷启动、常驻内存峰值 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：冷启动 TotalTime 729ms（r50-15）；第 49 轮 861ms；第 48 轮 478/340ms；第 13 轮 1220ms/PSS 68.7MB |
| H | UI 卡顿（jank）观察 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：gfxinfo 121 帧 janky 5(4.13%)、50th 17ms/90th 18ms/95th 29ms/99th 93ms、Missed Vsync 1（r50-gfxinfo.txt）；第 19 轮 137 帧 6(4.38%) |
| I 兼容性与手工 | Android 自动填充服务识别 | ✅ | 第 1 轮 | dumpsys autofill |
| I | 真实 Edge/Chrome/雨见自动填充（iframe/多表单/动态渲染） | ◐ | 第 55 轮 | 回归 browser-e2e 79 项（Edge headless 真实扩展 0.4.49）随全量 1100 通过；第 52 轮 fill-e2e 13/13；雨见真机未点测 |
| I | 保存提示条、密码生成器插入 | ✅ | 第 52 轮 | 回归 fill-e2e 0.4.47：iframe 内提交保存提示条存在、动态表单新密码框生成 16 位强密码同步确认框（fill-e2e-r52.log 13/13）；第 10 轮 browser-e2e [5b] |
| I | 深色模式、字体放大、TalkBack | ◐ | 第 68 轮 | 回归 16384 v1.17.72：ui_night_mode yes + font_scale 1.5 锁屏 4 文本/解锁首页 76 项 0 FATAL→恢复 no/1.0（r68-night-*/r68-restore-lock.xml）；TalkBack 无设备 |
| I | 横竖屏/分屏/小窗、不同 DPI | ◐ | 第 67 轮 | 回归 16384 v1.17.72：wm size 1600x900 + density 420 + rotation 1 锁屏 4 文本/首页 76 项 → 恢复 900x1600/320/0（r67-rot-*.xml）；分屏 blocked 第 21 轮；第 58 轮 |
| I | 真实 Chrome/短信/微信触发自动填充 | ◐ | 第 63 轮 | 16384 v1.17.68 Chromium：点密码框→「选择 PassVault 密码」→picker 搜 r63-e2e→填充用户名 r63u、密码 ••（r63-chrome-filled.xml）；短信/微信缺 App |
| I | 低 API 级别模拟器抽查 | ⬜ | — | 第 26 轮 blocked：本机仅 MuMu Android 15（无低 API 模拟器） |
| J 发布产物验收 | zip/apk digest + 签名 + 版本号 | ✅ | 第 67 轮 | APK v1.17.72 10443247B digest 33cfff6a… 一致、签名 a071dacd…；Android Release 附 zip 0.4.53 4d541901…（CI 重建；扩展未发版，雨见 0.4.53）；第 66 轮 |
| J | 解压清单无多余文件、雨见目录与 dist 字节一致 | ✅ | 第 66 轮 | 雨见 0.4.53：zip 17 文件覆盖后 16 文件与 dist cmp 一致（manifest 仅差 exclude_matches 已恢复）、crx-shim.js/.crx_storage_patch 保留、runtime 0.4.53（rainsee-0453-verify.txt） |

**覆盖率速查（每轮更新）**：✅ 已验证 55 项 / ◐ 部分 8 项 / ⬜ 未覆盖 1 项（共 64 子项）；未覆盖率 2%，优先补 ⬜。

## flaky 用例
| 用例 | 现象 | 处理 |
|---|---|---|
| 本周期 | 无 flaky（全量测试首跑即绿） | — |

## 性能基线
| 指标 | 值 | 设备/版本 | 日期 |
|---|---|---|---|
| 扩展 2000 条库复测（第 68 轮）：listItems 8.9ms/搜索 4.8ms/audit 8.4ms/match 25.1ms/JSON 导出 19.4ms/导入 27.1ms/CSV 13.6/40.8ms/kdbx encode 480.8ms/decode 621.0ms | 扩展 0.4.53 / v1.17.72 / 16384 | 2027-01-01 |
| Android 冷启动（第 50 轮 v1.17.56）：TotalTime 729ms；UI gfxinfo 121 帧 janky 5 (4.13%)、50th 17/90th 18/95th 29/99th 93ms | v1.17.56 / 16384 | 2027-01-01 |
| Android 冷启动（第 49 轮 v1.17.55 安装后首次）：am start -W TotalTime 861ms | v1.17.55 / 16384 | 2027-01-01 |
| 扩展 2000 条库复测（第 48 轮）：listItems 6.3ms/搜索 4.5ms/audit 7.8ms/match 15.9ms/JSON 导出 15.4ms/导入 13.6ms/CSV 10.8/24.5ms/kdbx encode 340.5ms/decode 400.6ms；Android 冷启动 478/340ms | 扩展 0.4.47 / v1.17.54 / 16384 | 2027-01-01 |
| 12MB 笔记附件跨端：扩展 encode 687ms / decode 133ms；Android 导入 6.2s、导出 12590317B、PSS 79.8MB | 扩展 0.4.33 / Android v1.17.35 | 2026-12-31 |
| Android UI jank（16384 操作 137 帧）：janky 6 (4.38%)，50th 5ms / 90th 17ms / 95th 34ms / 99th 450ms，Missed Vsync 0 | v1.17.34 / 16384 | 2026-12-31 |
| 200MB 压缩炸弹（206KB→209715200B 备注）：扩展 encode 3675ms / decode 10362ms / rss 1102MB；Android 16384 解码 OOM（修复后拒绝不崩） | 扩展 0.4.33 / Android v1.17.34 | 2026-12-31 |
| 500 条批量导入：扩展 json 导入 14ms / csv 32ms / kdbx 解码 991ms；Android json 237ms / csv 114ms / kdbx 解码 570ms / 编码 841ms / 合并 184ms | 扩展 0.4.31 / Android v1.17.30 | 2026-12-31 |
| Android APK 冷启动 TotalTime / 常驻 PSS | 1220ms / 68.7MB | v1.17.30 / 16384 | 2026-12-31 |
| 扩展 2000 条库 listItems / 搜索 / audit / match / 导出 JSON / 导入 JSON / kdbx encode / decode | 7.6ms / 4.4ms / 9.9ms / 25ms / 17.5ms / 18.4ms / 447ms / 532ms | 扩展 0.4.25 | 2026-12-30 |
| Android Markdown 畸形串 extractImageIds（420KB 未闭合） | 72136ms → 修后 88ms | v1.17.27 / 16384 | 2026-12-30 |

## 两端测试总数基线
| 端 | 总数 | 日期 | 版本 |
|---|---|---|
| Android 单测 | 498 | 2027-01-01 | v1.17.72 / versionCode 150（+2：KdbxVaultTest/MarkdownTest 共享向量 kdbx-type 7 条/note-image 13 条/pvault-top 41 条） |
| 浏览器扩展 | 1450（9 套件：fields 80 / vault-ops 395 / favicon 66 / update 32 / kdbx-roundtrip 129 / webdav 126 / edge-cases 238 / service-worker 305 / browser-e2e 79） | 2027-01-01 | ext-v0.4.53（未发版；+34：vault-ops 376→395、kdbx-roundtrip 114→129 共享向量） |


## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2027-01-01 | ee63553(A) | 未发版（累积 1/3） | — | 16384 v1.17.72/150：G 同条目冲突远端胜 mergeOk=true；C 解锁连点 3 次 76 项；F lock_min=1 后台 81s 锁屏；I 深色+字体 1.5；H 2000 条同量级；Android 498 全绿；扩展 1450 全绿（未发版） |
| 2027-01-01 | d7ae7c6(A) | v1.17.72 | release 53090771635 ✓ | APK 10443247B 33cfff6a… 一致、签名 a071dacd…；16384 149→150 保留 76 项；C0 URL 修前保存被拒/修后校验通过 normalize 去尾斜杠；合并 mergeOk=true；切后台冷启动 76 项；锁定后自动填充仅解锁提示；横屏 1600x900/420 76 项；Android 496 全绿；扩展 1416（无发版） |
| 2027-01-01 | c75c17f(A) + 0fc856a(E) | v1.17.71 + ext-v0.4.53 | release 53088776337 ✓ / 53088489345 ✓ | APK 10443251B 24721a94… 一致、签名 a071dacd…；16384 148→149 保留 76 项；BOM prefs 修前保存被拒/修后清洗→清除回基线；导出 16893B 93 items 扩展 idem=true；TOTP 470395；Android 496 全绿；扩展 1401 全绿；雨见 0.4.53 16 文件 cmp 一致 |
| 2027-01-01 | 2631b0e(A) | v1.17.70 | release 53085062145 ✓ | APK 10443251B e7ef2797… digest 一致、签名 a071dacd…；16384 147→148 install -r 保留 76 项；r65-hist 详情历史 3 行（修前无）；KDBX 往返 idem=true 93 items histOk=true；WebDAV mock 断网/503；剪贴板 59s；双端同条目远端胜；Android 489 全绿；扩展 1302（vault-ops 364，无发版） |


> 更早记录见 `docs/ledger-archive/2026-Q4.md`、`docs/ledger-archive/2027-Q1.md`

