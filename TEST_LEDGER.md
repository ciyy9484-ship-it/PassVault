# PassVault 测试台账

更新时间：2027-01-01 11:45 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 40KB / 400 行**：超过就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账只保留最近 20 轮 / 30 条。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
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
| Markdown 渲染/预览空白口径两端不同：Android Md.plain/build/MdRich 用 Kotlin trim/isBlank 与 Java 正则 \s（只含 ASCII 空白、BOM 不算空白），扩展 markdown.js 用 JS trim 与 JS \s → BOM/NBSP/全角空格行扩展识别、Android 原样保留 | JsText 加 trimEnd；Markdown.kt 全改 JsText + JS_WS 字符类；共享向量 note-markdown-cases 10→25 条两端同读；反向红 2 | c0b412c | v1.17.69 |
| 保存条目清洗两端不同：Android putItem 用 sanitizeInPlace（留空串字段/空 key→自定义字段/空标题留空），扩展 saveItemIntoVault 删空串字段、丢空 key、空标题未命名；EditScreen 校验 Kotlin isBlank vs JS trim | 新增 sanitizedForSave/sanitizeForSaveInPlace、putItem 改调用；EditScreen 3 处改 JsText.isBlank；共享向量 save-cases 14 条；反向红 1 | 14aa5da | v1.17.68 |
| 搜索空白集两端不一致：Android 搜索/选择器 Kotlin trim/isBlank，扩展 listItems/matchQuery/runSearch JS trim → BOM-only/BOM+r35 扩展返全部/命中与 Android 相反 | searchQuery/passwordMatchesQuery/HomeScreen/AutofillPickerModel 改 JsText；共享 search-cases 19 条；反向红 3 | 0e4c8ab | v1.17.67 |
| 标签清洗口径不同：Android TagOrder/EditScreen Kotlin trim（BOM 非空白），扩展 parseTagInput/listAllTags JS trim（BOM 空白）→ BOM 包裹扩展得 tag、Android 留 BOM；BOM-only 扩展过滤 Android 留 | TagOrder 改 JsText、EditScreen 4 处改用 parseInput；parseTagInput 抽 vaultops；共享 tag-cases 13 条；反向红 1 | 9228507+cdbcb07 | ext-v0.4.52+v1.17.66 |
| 密码修改历史两端不同：扩展 applyLogin 旧密码为空也写 history(old:null)（Android 不记）；parseHistory/recordPasswordHistory 写 "old":null 而 Android History.encode 省略 | applyLogin 加 oldPw 非空判断；两函数 old==null 省略；stripNonPasswordHistory 委托 parseHistory；共享向量 history-cases 10 条；反向红 5/2 | a7ed3b6 | ext-v0.4.51 |
| 显示层摘要/预览/详情行判空两端不同：扩展 JS trim，Android Kotlin isBlank/ifBlank（BOM 不算空白、U+001C–1F 算空白）→ " alice " 摘要扩展 alice Android 留空格、BOM 字段扩展回退 Android 显 BOM、空白密码扩展显掩码 Android 不显、标题回退仅空串 | Ui/DetailScreen/HomeScreen/Settings 改 JsText.isBlank/trim；共享向量 ui-summary 28 条两端同读；反向红 2 | 59bd766 | v1.17.65 |
| TOTP 普通 secret 归一化两端不同：Bitwarden JSON/CSV 导入带空格 totp（"JBSW Y3DP EHPK 3PXP"）扩展 otpauthToSecret 第 71 行 return t 保留空格，Android normalizeSecret 第 120 行 replace(" ","") 去空格 | Android Totp.normalizeSecret 改 return t；共享向量 totp-cases normalized 13 条两端同读（扩展 edge-cases +3）；反向红 3 | 1bbf8ba | v1.17.64 |

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2027-01-01 | A/G Markdown + G 字节级往返 + C 解锁三连点 + I 深色/字体 + J 产物 | 16384 v1.17.69/147：install -r 保留 75 项；r35-ext-note 边界 Markdown 渲染「BOM标题/☑ 任务/NBSP标题/全角项/▎ 引用」（修前原样）；导出 KDBX 92 items→扩展往返 idem=true；解锁三连点 75 项；night+font1.5 正常恢复；APK 9108b3b9… 签名 a071dacd… | round-20270101-1116/ |
| 2027-01-01 | A/G 保存清洗+G .pvault 往返+C 冷启动+I Chrome 填充+J 产物 | 16384 v1.17.68/146：install -r 保留 74 项解锁 0 FATAL；r63-save-old 清空 2FA 保存→导出 fields={}（修前为 {"totpSecret":""}）；r63-e2e TOTP 453872=扩展→删除→恢复→导出 92 items；force-stop 冷启动 74 项；Chrome 填充 r63u/••；APK d086275a… 签名 a071dacd… | round-20270101-1045/ |
| 2027-01-01 | A/G 搜索 trim + E 升级 + J 产物 | 16384 v1.17.67/145：install -r 保留密码 73 项解锁 0 FATAL；搜 r35→8 项、搜 " r35 "（前后空格）→8 项、清空→73 项；APK 10443251B digest 36a9c254…、签名 a071dacd…；扩展 1246 项（vault-ops 308） | round-20270101-1014/ |
| 2027-01-01 | A/G 标签清洗排序 + E 升级 + J 产物 | 16384 v1.17.66/144：install -r 保留密码 73 项解锁 0 FATAL；编辑 r35nbspu 标签面板输入 " tagA , tagB , tagA "→确定仅 tagA/tagB 两 chip（trim+去重）→保存详情 #r35 #tagA #tagB→取消选中恢复 #r35；ext zip 251693B digest 6a935711…；APK 10443251B f6c20cc8… | round-20270101-0944/ |
| 2027-01-01 | G 改不同条目合并+C 冷启动+D 令牌过期+J 产物 | 16384 v1.17.65/143：本地改 r54-密码备注 r60-local + 扩展改 r54-笔记 content r60-ext→导入→导出 16029B 90 items 两条各取所改 mergeOk=true（verify-r60-merge2.txt）；force-stop 冷启动解锁 73 项 0 FATAL；BwTokenExpiryTest 随 482；ext zip 248560B digest 884ab442… | round-20270101-0910/ |
| 2027-01-01 | G .pvault 往返+D 令牌过期+A 自动填充匹配+安全体检+J 产物 | 16384 v1.17.65/143：导入 r59 6 条→102 items→导出 33653B→扩展解密 r59-pv-panel/r59b-pv-panel password=" " 保留 spaceOk/bomOk=true；旧版卡片无「密码: ••••••」→新版有；BwTokenExpiryTest/AutofillLogicTest 随 481 全绿；0 FATAL | round-20270101-0834/ |
## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
| 2027-01-01 | 剩余 Kotlin trim 未对齐：App.removeTag/Prefs(WebDAV/BW 配置)/UrlPolicy/WebDavClient/UpdateChecker/Favicon（Markdown 第 64 轮已修 v1.17.69） | grep 对照 | P2，最早第 65 轮（单端输入/显示层低频） |
| 2027-01-01 | history 严格 vs 宽容（第 63 轮建议提及，台账无明细记录） | 待补复现脚本 | P2，最早第 65 轮（本轮未复现，下轮先补复现确认现象） |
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

## 下轮建议（每轮开场必看，最新的在最上面）
> 每轮结束把「下轮建议主攻维度 + 具体候选」写在这里，并删掉上一轮那行（只保留最近 1~2 条建议，避免堆积）。
> **开场第 1 步除了读台账，必须读这一节并优先按它执行**；如果本轮换了方向，要在覆盖记录里写明原因。
| 轮次 | 建议主攻 | 具体候选 / 理由 |
|---|---|---|
| 第 64 轮 → 第 65 轮 | 必选 G×1 + C/D×1 + 超期回归 | 候选：G 导出→导入→再导出（第 59 轮）、G 两端同时改同一条目（第 56 轮）、G 两端同时改不同条目（第 60 轮）；D 断网/弱网（第 57 轮）、D 令牌过期/存储只读写满（第 60 轮）；超期回归：C 双端同时改同一条目（第 47 轮）、F 剪贴板定时清除（第 48 轮）、F 锁定后自动填充失效（第 50 轮）、B Markdown fuzz（第 3 轮） |
| 第 64 轮 → 第 65 轮 | 自选 ◐/⬜ + 候选评估 | ◐ 最久未碰：F 导出权限（第 60 轮）、I 雨见真机填充（第 55 轮）、D 断网（第 57 轮）、F 内存残留/TOTP（第 57 轮）；未修候选评估：剩余 Kotlin trim（P2，App.removeTag/Prefs/UrlPolicy/Favicon/WebDavClient/UpdateChecker）、history 严格 vs 宽容（P2，先补复现）；⬜ 低 API（blocked） |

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
| A | 导入导出（KDBX/JSON/CSV） | ✅ | 第 60 轮 | 16384 v1.17.65 重建库：导入 r56 备份 KDBX 90 items→合并 r60-ext-mod2→导出 16029B 90 items（verify-r60-merge2.txt）；第 59 轮；第 56 轮 |
| A | Bitwarden 登录/两步验证/拉取/推送/退出 | ✅ | 第 55 轮 | 超期回归（第 47 轮）：BwImportFlowTest/BwTokenExpiryTest/BwMerge 等随 Android 全量 477 通过；folderId 保留第 47 轮；空白口径第 40 轮 |
| A | 安全体检各项判定 | ✅ | 第 59 轮 | 超期回归 481 全量：audit 共享样本随全量通过；第 50 轮 16384 v1.17.56 安全体检页面正常（r50-03）；第 34 轮 isWeak 对齐 9fbb941 |
| A | 列表摘要/预览/详情行/标题回退两端一致 | ✅ | 第 64 轮 | Markdown 预览（Md.plain）/详情渲染（Md.build/MdRich）空白口径对齐扩展（c0b412c，共享向量 note-markdown 25 条）；16384 r35-ext-note 边界渲染正确；第 59 轮；第 56 轮 |
| A | 设置项生效与持久化 | ✅ | 第 52 轮 | 回归 16384 v1.17.58：清除 WebDAV 配置→表单清空+syncStatus 本地模式→force-stop 重启仍本地模式 67 项、清除按钮禁用（r52-20..22）；第 50 轮自动同步持久化；第 36 轮 |
| B 畸形与恶意输入 | 畸形 JSON / Bitwarden 导入 | ✅ | 第 56 轮 | .pvault item 级畸形类型 28 条共享向量两端同读（扩展 vault-ops 203 + sw 300、Android InteropPvaultTest 7）；顶层类型第 55 轮；原型键第 54 轮 |
| B | Markdown/图片引用 O(n²) fuzz | ✅ | 第 64 轮 | 回归 488 全量：MarkdownTest O(n²) 线性用例过；共享向量 note-markdown 10→25 条（BOM/NBSP/全角空格/U+001C/U+2028）两端同读，Md.plain/build 空白口径对齐扩展；第 3 轮 |
| B | 损坏/截断 KDBX、KDF 极端值 | ✅ | 第 41 轮 | 16384 v1.17.49 导入 500B 截断样本 toast 报错不崩、条目仍 48（r41-13/14）；CorruptKdbxTest 全量 455；kdbx-roundtrip [9]；KDF 上限第 24 轮 |
| B | 压缩炸弹、重复 UUID、超长字符串 | ✅ | 第 18 轮 | 炸弹 200MB：扩展 10.4s/1102MB 不崩、Android OOM 修复（r18）；50MB 第 13 轮；重复 UUID 第 15 轮；超长第 12 轮 |
| B | emoji/零宽/RTL/组合字符 | ✅ | 第 34 轮 | audit-cases 新增 emoji-mixed-a/1、emoji-cjk 代理对弱密码判定两端一致（9fbb941/f0ec735）；unicode-cases.kdbx 跨端逐字符一致 第 9 轮 |
| B | 畸形 TOTP secret / base32 填充 | ✅ | 第 58 轮 | 带空格普通 secret 归一化两端同规则（normalized 13 条共享向量两端同读，反向红 3）；Steam Base64 无 padding 10 条两端一致；%FF/负时间第 57 轮；第 37 轮 |
| C | 慢 WebDAV 同步 × 清空本机数据 | ✅ | 第 54 轮 | 回归 service-worker 298 项全通过：[8.5] 同步中清空 [8.6] 配置/偏好×清空；第 45 轮；6ec6cda 第 4 轮 |
| C | 配置/偏好保存 × 清空并发 | ✅ | 第 4 轮 | 6ec6cda |
| C | 解锁中重复提交、锁定/切换库 | ✅ | 第 64 轮 | 回归 16384 v1.17.69：force-stop 冷启动→输主密码→解锁按钮连点 3 次→仅进一次首页 75 项、0 FATAL（r64-triple*.xml）；第 55 轮；第 52 轮 |
| C | 扩展重载/浏览器重启状态恢复 | ✅ | 第 60 轮 | 回归 service-worker 304 项全通过：[8.8] 会话持久化（不含明文/重启恢复/锁定清除/损坏回锁定）；第 53 轮；第 46 轮 |
| C | Android 切后台被系统杀掉再回来 | ✅ | 第 63 轮 | 回归 16384 v1.17.68：force-stop → 冷启动锁屏 4 文本 → 解锁首页 74 项、0 FATAL（r63-cold-lock/home.xml）；第 60 轮；第 56 轮 |
| C | 双端同时改同一条目/分组 | ✅ | 第 47 轮 | 回归：MergeCrossEndTest 17 组样本随全量 461 通过（same-item-local/remote-newer、history-legacy、existing-conflict-copy-retry），两端 mergeVaults 同条目冲突逻辑核对一致；第 40 轮文件导入双向；第 8 轮冲突副本 |
| D 环境与异常 | WebDAV MOVE 不可用回退 | ✅ | 第 1 轮 | ext-v0.4.23 临时文件清理回归 |
| D | 未配置 WebDAV 点同步 | ✅ | 第 1 轮 | toast 不崩溃 |
| D | SAF 导出权限（0 字节） | ✅ | 第 5 轮 | MediaStore 兜底；KDBX 2861B / .pvault 3050B 实测 |
| D | 断网/弱网/超时/远端 5xx | ◐ | 第 57 轮 | 16384 v1.17.63 WebDAV mock：同步成功→停 mock 网络异常重试 1 次→失败→恢复→503 重试后「服务器错误（503）」→清除回本地；webdav 56+WebDavClientTest 随 478；写满未测 |
| D | 令牌过期、存储只读/写满 | ◐ | 第 60 轮 | 回归：BwTokenExpiryTest 随 Android 全量 482 通过；第 59 轮；16384 chmod 555 第 47 轮；写满未测 |
| D | 系统时间跳变、跨时区 | ✅ | 第 51 轮 | 回归 16384 v1.17.57：输错 5 次冷却→改时间 +1h 仍「请 18 秒后再试」→auto_time 恢复后到期解锁 63 项（r51-40..42）；第 41 轮 ±1h 不绕过/不延长 |
| D | 输入法遮挡、软键盘切换 | ✅ | 第 42 轮 | 回归 16384 v1.17.50：搜狗键盘 mInputShown=true 解锁按钮上移 1046 可点解锁 48 项（r42-21..23）；第 32 轮；xime 全屏键盘回车解锁第 16 轮；仅模拟器两种输入法 |
| E 升级与迁移 | KDBX 3.1/4.0 旧库两端读取 | ✅ | 第 48 轮 | 回归：扩展 kdbx.decode kdbx31/kdbx40/kdbx31-external 与 Android CrossEndInteropTest 期望逐项一致（r48-oldlib-pwgen-search.txt ALL OK）；全量 464 通过；第 24 轮 |
| E | 外部 KeePass 库 id 对齐 | ✅ | 第 4 轮 | 6ec6cda |
| E | 旧配置字段缺失默认值 | ✅ | 第 4 轮 | getConfig/getPrefs 核对 |
| E | 覆盖安装保留数据（install -r） | ✅ | 第 64 轮 | 回归 16384：v1.17.68/146→v1.17.69/147 install -r 保留 75 项解锁 0 FATAL；第 62 轮；第 61 轮 |
| E | 扩展目录原地热覆盖后状态不丢 | ✅ | 第 61 轮 | 雨见 0.4.51→0.4.52 覆盖 16 文件 cmp 一致（备份 0.4.51，exclude_matches/crx-shim/.crx_storage_patch 保留，runtime 0.4.52）；第 56 轮；第 55 轮 |
| E | 卸载重装清数据后首启 | ✅ | 第 60 轮 | 16384 v1.17.65：主密码未知→pm clear→首启建库(<主密码>)→导入 r56 备份 90 items（73 密码）；基线变更：丢失 r57-r59 12 条测试条目；第 57 轮；第 49 轮 |
| E | 降级安装行为 | ✅ | 第 52 轮 | 回归 16384：v1.17.58/136 → install -d v1.17.57/135 成功→解锁保留 67 项本地模式 0 FATAL（r52-30）→install -r 升回 v1.17.58/136；第 19 轮 v1.17.34→33 |
| E | 旧版数据目录多版本连续升级 | ✅ | 第 20 轮 | 16384 卸载重装 v1.17.24→建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步解锁 1 项 fatal 0（r20-v117*-home.xml） |
| F 安全与隐私 | 清空数据后会话不复活 | ✅ | 第 2 轮 | service-worker 216 项并发清空用例 |
| F | 剪贴板定时清除 | ✅ | 第 48 轮 | 回归 16384 v1.17.53：详情复制密码→粘贴对照 r40p2026（r48-54）→47s 后粘贴为空（r48-55）；force-stop 55s 冷启动后粘贴为空（r48-50..52）；第 19/9 轮 |
| F | 切后台/锁屏自动锁定 | ✅ | 第 49 轮 | 回归 16384 v1.17.55：lock_min=1→Home 后台 81s→回前台锁屏页（r49-17）；第 33 轮 v1.17.42 81s；第 6 轮 70s |
| F | 锁定后自动填充立即失效 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：force-stop 后 Chrome 点密码框仅「解锁 PassVault/点击解锁」（r50-10）→点击进 PassVault 解锁页非填充（r50-11）；第 34 轮 r34-32/33 |
| F | 日志/崩溃不吐明文密钥 | ✅ | 第 5 轮 | AppLog 调用点扫描无明文密钥 |
| F | 导出文件权限与落盘位置 | ◐ | 第 60 轮 | 回归 16384 v1.17.65：导出 KDBX SAF 0B 回退 Downloads passvault-20270101-094139.kdbx 16029B rwxrwxrwx；第 56 轮；权限位不可深测、写满未测 |
| F | FLAG_SECURE 生效 | ✅ | 第 5 轮 | MainActivity/两个 Activity 按 blockCapture 设置 |
| F | 内存残留密钥、TOTP 窗口容错 | ◐ | 第 57 轮 | 超期回归：共享向量 162 条+remaining 15 两端同读（负时间/非法编码已修）；16384 详情码 776123 与扩展一致；BwImportKeyZeroizeTest 随 478；concatToString 残留不可清零第 33 轮 |
| F | 解锁会话持久化副本安全（加密/清除） | ✅ | 第 7 轮 | [8.8]：副本加密不含明文、锁定/超时/清空/关闭均清除、损坏不崩溃 |
| G | 导出→导入→再导出字段一致 | ✅ | 第 59 轮 | 16384 v1.17.65：导入 r59 6 条→102 items→导出 .pvault 33653B→扩展解密 102 items，r59-pv-panel/r59b-pv-panel password=" " 保留 spaceOk/bomOk/panelSpaceKept=true（verify-r59-pvault.txt）；第 58 轮；第 55 轮 |
| G | 畸形数据两端解析一致 | ✅ | 第 61 轮 | 标签清洗/排序空白口径对齐（9228507+cdbcb07，ext-v0.4.52+v1.17.66）：TagOrder.parseInput/ordered 改 JsText、EditScreen 4 处改用 TagOrder.parseInput、扩展 parseTagInput 抽到 vaultops；共享向量 tag-cases 13 条两端同读（含 BOM/NBSP/全角空格/U+001C，扩展 vault-ops 288、Android 483）；原型键第 54 轮；.pvault 畸形第 51/49 轮 |
| G | 两端同时改不同条目后合并 | ✅ | 第 60 轮 | 16384 v1.17.65：本地改 r54-密码备注 r60-local + 扩展改 r54-笔记 content r60-ext→导入 r60-ext-mod2→导出 16029B 90 items 两条各取所改 mergeOk=true（verify-r60-merge2.txt）；第 55 轮；第 48 轮 |
| G | 两端同时改同一条目冲突处理 | ✅ | 第 56 轮 | 16384 v1.17.62：本地改 r54-密码备注 r56-local + 扩展改同条目 notes r56-ext→导入（无基线）按 updatedAt 远端胜 main=r56-ext（与扩展无基线 merge 同规则）；冲突副本路径扩展 [4c] 1 副本+Android MergeCrossEndTest/SyncConflictTest 随 478；第 47 轮 |
| G | 字节级往返 + 保存-重开-再保存幂等 | ✅ | 第 64 轮 | 16384 v1.17.69：Android 导出 KDBX 16653B 92 items → 扩展 decode→encode→decode idem=true（verify-r64-rt.txt）；第 54 轮；第 51 轮 |
| G | .pvault 扩展↔Android 解密往返 | ✅ | 第 63 轮 | 16384 v1.17.68 导出 r63-new/r63-final.pvault → 扩展 pvlt 解密：r63-e2e 字段完整、r63-save-old fields={}（修前 r63-old2 为 {"totpSecret":""}）；第 57 轮；第 55 轮 |
| H 规模与性能 | 2000 条库两端性能基准 | ✅ | 第 53 轮 | 复测 bench-ext.mjs（bench-ext-r53-idle.txt）：listItems 7.1ms/查询 6.1ms/audit 7.8ms/match 25.8ms/JSON 18.1/26.3ms/CSV 11.3/37.6ms/kdbx encode 470.5ms/decode 519.4ms；与第 48 轮同量级；见性能基线 |
| H | 批量导入 500 条、大附件 | ✅ | 第 50 轮 | 回归：BulkImportTest 随全量 468 通过；12MB 附件跨端往返 sha256 704821f4 第 19 轮（att-ext/att-verify.txt）；500 条批量导入第 13 轮 |
| H | APK 冷启动、常驻内存峰值 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：冷启动 TotalTime 729ms（r50-15）；第 49 轮 861ms；第 48 轮 478/340ms；第 13 轮 1220ms/PSS 68.7MB |
| H | UI 卡顿（jank）观察 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：gfxinfo 121 帧 janky 5(4.13%)、50th 17ms/90th 18ms/95th 29ms/99th 93ms、Missed Vsync 1（r50-gfxinfo.txt）；第 19 轮 137 帧 6(4.38%) |
| I 兼容性与手工 | Android 自动填充服务识别 | ✅ | 第 1 轮 | dumpsys autofill |
| I | 真实 Edge/Chrome/雨见自动填充（iframe/多表单/动态渲染） | ◐ | 第 55 轮 | 回归 browser-e2e 79 项（Edge headless 真实扩展 0.4.49）随全量 1100 通过；第 52 轮 fill-e2e 13/13；雨见真机未点测 |
| I | 保存提示条、密码生成器插入 | ✅ | 第 52 轮 | 回归 fill-e2e 0.4.47：iframe 内提交保存提示条存在、动态表单新密码框生成 16 位强密码同步确认框（fill-e2e-r52.log 13/13）；第 10 轮 browser-e2e [5b] |
| I | 深色模式、字体放大、TalkBack | ◐ | 第 64 轮 | 回归 16384 v1.17.69：ui_night_mode yes + font_scale 1.5 锁屏 4 文本/解锁首页 75 项 0 FATAL→恢复 no/1.0（r64-night-*/r64-restore-lock.xml）；TalkBack 无设备 |
| I | 横竖屏/分屏/小窗、不同 DPI | ◐ | 第 58 轮 | 回归 16384 v1.17.64：wm size 1600x900 + density 420 + rotation 1 锁屏 4 文本/首页 78 项（99 nodes）0 FATAL→恢复 900x1600/320/rotation 0；分屏 blocked 第 21 轮；第 53 轮 |
| I | 真实 Chrome/短信/微信触发自动填充 | ◐ | 第 63 轮 | 16384 v1.17.68 Chromium：点密码框→「选择 PassVault 密码」→picker 搜 r63-e2e→填充用户名 r63u、密码 ••（r63-chrome-filled.xml）；短信/微信缺 App |
| I | 低 API 级别模拟器抽查 | ⬜ | — | 第 26 轮 blocked：本机仅 MuMu Android 15（无低 API 模拟器） |
| J 发布产物验收 | zip/apk digest + 签名 + 版本号 | ✅ | 第 64 轮 | APK v1.17.69 10443251B digest 9108b3b9… 一致、签名 a071dacd…；Android Release 带 zip 295145cd…（CI 重建，251693B）；ext-v0.4.52 未变（扩展代码未改不发版）；雨见 0.4.52 |
| J | 解压清单无多余文件、雨见目录与 dist 字节一致 | ✅ | 第 64 轮 | ext-v0.4.52 未变（雨见 16 文件 cmp 一致/runtime 0.4.52 沿用第 61 轮，本轮无扩展发版） |

**覆盖率速查（每轮更新）**：✅ 已验证 55 项 / ◐ 部分 8 项 / ⬜ 未覆盖 1 项（共 64 子项）；未覆盖率 2%，优先补 ⬜。

## flaky 用例
| 用例 | 现象 | 处理 |
|---|---|---|

## 性能基线
| 指标 | 值 | 设备/版本 | 日期 |
|---|---|---|---|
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
|---|---|---|---|
| Android 单测 | 488 | 2027-01-01 | v1.17.69 / versionCode 147（+1：MarkdownTest build JS whitespace） |
| 浏览器扩展 | 1287（9 套件：fields 80 / vault-ops 349 / favicon 35 / update 32 / kdbx-roundtrip 114 / webdav 56 / edge-cases 238 / service-worker 304 / browser-e2e 79） | 2027-01-01 | ext-v0.4.52（未发版；+26：vault-ops 323→349 读共享向量 note-markdown-cases） |

## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2027-01-01 | c0b412c(A) | v1.17.69 | release 53081659932 ✓ | APK 10443251B 9108b3b9… digest 一致、签名 a071dacd…；16384 v1.17.68/146→v1.17.69/147 install -r 保留 75 项；r35-ext-note 边界 Markdown 渲染正确；KDBX 往返 idem=true 92 items；解锁三连点 75 项；Android 488 全绿；扩展 1287（vault-ops 349 读 note-markdown-cases，无发版） |


> 更早记录见 `docs/ledger-archive/2026-Q4.md`、`docs/ledger-archive/2027-Q1.md`
