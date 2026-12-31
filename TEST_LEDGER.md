# PassVault 测试台账

更新时间：2026-12-31 22:21 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 40KB / 400 行**：超过就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账只保留最近 20 轮 / 30 条。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2026-12-31 22:11–22:28 | 第 39 轮 | G/C/E/J：G 两端改不同条目合并（16384 本地改 r38-e2e -a39 + 扩展改 r37-steam-nbsp b39→合并各取所改）；修扩展 decode PV_CreatedAt="0" 当缺失（第 38 轮 encode 残余，ext-v0.4.44）。C：扩展重载回归。E：雨见 0.43→0.44 热覆盖。J：ext zip 247975B c5983b9b… 一致。扩展 942/Android 454 | 修 1（ext-v0.4.44）；round-20261231-2211/ |
| 2026-12-31 21:27–22:10 | 第 38 轮 | A/F/G/C：BwImport 推送 totpSecret 判空对齐 JsText；kdbx.encode 零时间条目保留 0（?? 取代 ||，ext 0.4.43）。G：导出 10333B 49 条→往返幂等 true→导入 41→再导出 10349B fieldsSame=true。C：force-stop 冷启动 41。F：lock() 复核+copyOfRange 候选。扩展 939/Android 454 | 修 2（v1.17.47/v1.17.48）；round-20261231-2127/ |
| 2026-12-31 20:42–21:35 | 第 37 轮 | A/G/D/I：TOTP 归一化/otpauth 空白口径对齐扩展 JS trim（JsText）。G：r37-json 4 条→导入 36→40 项→详情 Steam 码 GV6R6→导出 JSON 48 条 decode 5/5。D：503 mock「服务器错误（503）」+ 不可达「网络错误」→root 恢复本地模式。I：Chromium 真机填充 r37-bom-otp（otp 208854） | 修 1（v1.17.46）；扩展 921/Android 453；round-20261231-2042/ |
| 2026-12-31 20:12–20:56 | 第 36 轮 | A/G/C/F：Android 导入导出空白判定对齐扩展 JS trim（JsText）。G：r36-json 5 条→导入 32→36 项（BOM 标题跳过）→导出 JSON 44 条 6/6、CSV 44 行、.pvault 14973B 扩展解密。C：解锁双击防重入。F：SAF 0B→MediaStore 兜底。A：自动同步 force-stop 持久化。偏离：D 写满无小分区改 F+A | 修 1（v1.17.45）；扩展 921/Android 450；round-20261231-2012/ |
| 2026-12-31 19:42–20:25 | 第 35 轮 | A/I/G/D/C：Android 自动填充匹配空白口径对齐扩展 JS trim（BOM/U+001C-1F）。G：ext-r35→导入 27 项→r35-e2e→导出 8445B 36 条 decode 8/8；r35-json BOM 验证。D：chmod 555→EACCES→755 保存成功。I：横屏+density420 无 FATAL。C：双端同改单测回归。偏离：D 断网/I 深色上轮刚做 | 修 1（v1.17.44）；扩展 921/Android 441；round-20261231-2010/ |

## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| 扩展 decode 把 PV_CreatedAt="0" 当缺失回退 times.creationTime：Android 导出编辑过的导入条目（createdAt=0、updatedAt>0、creationTime=updatedAt）经扩展解码后 createdAt 变 updatedAt，跨端往返不幂等 | kdbx.decode 用 Number(customData) 逻辑或 times 回退把 "0" 当缺失（第 38 轮只修了 encode） | 6737712 | ext-v0.4.44 |
| Bitwarden 推送 totpSecret 判空仍用 Kotlin isNotBlank：BOM-only totpSecret 经 totpToOtpauth 拼成空密钥 otpauth 推到 Bitwarden（导出已不写）；U+001C-only 导出仍写推送漏掉 | BwImport.kt:225 判空与 Interop/KdbxVault 的 JsText 口径相反 | 314aa7b | v1.17.47 |
| 扩展保存 KDBX 把零时间条目（createdAt/updatedAt=0，JSON 导入条目）改写成当前时间：Android 导出→扩展 encode→回 Android 导入后 11 条导入条目时间 0→now，跨端往返不幂等 | browser-ext/src/lib/kdbx.js encode 用 item.createdAt || now（0 当缺失），与 Android 导出写 PV.createdAt="0"+1970 不一致 | 4c0ee2b | ext-v0.4.43 / v1.17.48 |
| TOTP 归一化/otpauth 空白口径与扩展不一致：BOM 前导 otpauth/steam Android 不识别出垃圾码；secret 含 NBSP/BOM 保留；label steam+NBSP 不按 Steam；totpToOtpauth NBSP-only 标题回退 PassVault | Totp.normalizeSecret/base32Decode/code 与 KdbxVault.totpToOtpauth 用 Kotlin trim/\s（BOM 非空白、U+001C-1F 空白）与 JS trim/\s 相反 | 3c7443c | v1.17.46 |
| 导入导出空白判定与扩展不一致：BOM-only 标题/字段/2FA/url 与 U+001C-1F 在 JSON/CSV 导入导出、格式探测两端相反（BOM 标题 Android 保留扩展跳过等） | Interop.kt 用 Kotlin isBlank/trim（BOM 非空白、U+001C-1F 空白）与 JS trim 相反 | 5d1bd66 | v1.17.45 |
| Android 自动填充匹配空白判定与扩展 JS trim 不一致：BOM（U+FEFF）标题/用户名/密码 Android 视为非空白（显示不可见 BOM、仅 BOM 密码可填充），U+001C-U+001F Android 视为空白而 JS 不视为空白 | Kotlin isBlank/trim 空白集（isWhitespace∪isSpaceChar）与 JS trim 不同（NBSP 两边本就一致） | a8fab0c | v1.17.44 |
| 含 emoji 混合密码（😀😀😀😀a）弱密码判定两端不一致：扩展 new Set(p) 按码点=2 种判弱，Android toSet() 按 UTF-16 Char=3 种不判弱；NBSP/BOM 密码/2FA 扩展 trim 判空、Android isNullOrBlank 不判空 | SecurityAudit 按 Char 去重/分类、isNullOrBlank 口径与 JS 不同 | 9fbb941 | v1.17.43 |
| 深色模式下扩展页面浮层/保存条/强度条与 options 页仍是白底（popup 已有深色主题）：content.js CSS_TEXT 与 options.html 硬编码浅色无 prefers-color-scheme 适配 | 缺 @media (prefers-color-scheme: dark) 适配 | f0ec735 | ext-v0.4.42 |

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2026-12-31 | G 两端同时改不同条目合并+C 扩展重载+E 雨见热覆盖+J 产物 | 红 1→绿 454/942；16384 v1.17.48：r38-e2e 本地备注 -a39 + 扩展 r37-steam-nbsp b39→导入合并 41 项各取所改（r39-12..15）；r37-bom-otp createdAt=0 保持；r39b 导出 10477B 往返幂等 true（verify-r39.txt）；雨见 0.44 16/16；logcat 0 FATAL | round-20261231-2211/（verify-r39.txt、r39-*.xml） |
| 2026-12-31 | A 端到端+Bitwarden 判空+F 内存残留+G 往返幂等+C 冷启动 | 红 1→绿 454/939；16384 v1.17.47/48：r38-e2e 新建/编辑/动态码 959751 与扩展 totp.js 一致/删除 40→恢复 41；KDBX 10333B 49 条→往返幂等 true→导入 41→再导出 10349B fieldsSame=true；force-stop 解锁 41；logcat 0 FATAL | round-20261231-2127/（verify-r38-roundtrip.txt、r38-*.xml） |
| 2026-12-31 | A TOTP 空白+G 跨端+D 5xx/不可达+I Chromium 自动填充 | 红 3→绿 453/921；16384 v1.17.46：r37-json 4 条→40 项（Steam 码 GV6R6 等）→导出 JSON 48 条 crossEndOk 5/5；503「服务器错误（503）」/不可达「网络错误」→恢复本地模式；Chromium 填充 otp 208854；logcat 0 FATAL | round-20261231-2042/（verify-r37-export.txt、r37-*.xml） |
| 2026-12-31 | A 导入导出空白+G 跨端+C 解锁双击+F 导出落盘+A 设置持久化 | 红 9→绿 450/921；16384 v1.17.45：r36-json 5 条→36 项（BOM 标题跳过；SEP 标题经 sanitizeXmlText 清空）→JSON 44 条 6/6、CSV 44 行、.pvault 14973B 扩展解密；解锁双击防重入；自动同步 force-stop 持久化；logcat 0 FATAL | round-20261231-2012/（verify-r36-export/csv/pvault.txt、r36-*.xml） |
## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
| 2026-12-31 | BwImport.buildCipherJson 其他字段空白口径仍用 Kotlin：enc2 isNotBlank、title.ifBlank、entry.key 判空与导出 isNotEmpty 口径不同（BOM/U+001C 边界） | 推送 BOM-only 用户名/标题等字段观察生成 JSON | 未修：同空白口径类（第 38 轮发现，下轮评估） |
| 2026-12-31 | BwImport 4 处 userKey.copyOfRange 临时 32B 密钥副本（pushNew/delete/restore/mapSync/unwrapUserKey）未 fill(0) 清零，GC 前驻留堆 | BwImport.kt:100/101/185/186/264/265/304/305 | 未修：低危内存残留（与 concatToString 同类），第 38 轮 F 审查发现 |
| 2026-12-31 | Android 推送 Bitwarden 的 buildCipherJson 恒写 folderId:null：更新带文件夹的条目（PUT）会清掉远端文件夹，本地 tags 仍在 | 推送带 tags 条目后 mapSync 回来 tags 为空 | 未修：需保存 folderId 映射（拉取未存 id），下轮评估；第 30 轮发现 |
| 2026-12-31 | 密码生成器边界 gen(0)：扩展回退 16 位（有测试断言），Android coerceIn(1,256) 得 1 位（UI 滑块 6..64 不可达，仅纯函数边界） | node -e "require('./src/lib/pwgen.js').gen(0).length" vs PwGen.gen(0, Opt()).length | 未修（UI 不可达，低优先；第 28 轮对比发现） |
| 2026-12-31 | 密码/笔记「按名称」排序中英混合标题两端不一致：Java Collator(Locale.CHINA) 拉丁在前，扩展 Intl.Collator('zh-CN') 中文在前（纯中文/纯英文一致） | node collprobe2.cjs / java CollProbe2.cpp | 未修：平台 Collator 实现差异，需统一自实现排序键；第 27 轮发现 |
| 2026-12-31 | Android 设置→同步与自动锁定无「清除 WebDAV 配置」入口：配置过 WebDAV 后无法回纯本地模式（只能改地址或清空数据） | 设置里保存任意 http://127.0.0.1 地址后想恢复本地模式 | 未修（UX 缺口，第 22 轮发现；第 34 轮再次 root 删 pv_prefs dav_url 恢复本地模式） |
| 2026-12-31 | Android 大库编码/导出 OOM 未防护：encode 路径未包 OOM（导入已修） | 库中导入超长备注后导出 KDBX | 未修（第 19 轮评估：200MB 导入已被拒，正常路径难构造超大条目，暂不修） |
| 2026-12-31 | Android（kotpass 0.13.0 / kotlin-xml-builder 1.9.1）解析/写入 KDBX 时 trim 文本节点首尾空白：Notes 末尾换行经 Android 打开保存即丢失（"abc\n"→"abc"，中间换行保留），扩展 kdbxweb 保留→跨端不一致 | gen-long-cases.mjs 原始样本 notes 末尾换行期望 693000 实得 692999 | 未修：第三方库 trim，KdbxVault 层无法恢复；下轮评估升级 kotpass/kotlin-xml-builder |
| 2026-12-30 | Android 剪贴板定时清除靠主线程 Handler.postDelayed：复制密码后进程被杀/设备休眠时 45 秒清除不执行（剪贴板保留明文） | 复制密码后杀进程等 45 秒看剪贴板 | 已修（v1.17.29，e6266a3）：AlarmManager setAndAllowWhileIdle + ClipboardClearReceiver；16384 am kill 46s 后剪贴板已清 |
| 2026-12-30 | Android 设置里强行停止（am force-stop）后系统取消应用 alarm 与广播，剪贴板兜底清除不触发（Android stopped state 机制） | 复制→force-stop→等 45s 剪贴板仍在 | 已修（v1.17.36，67edd98）：Prefs.clip_pending_until + pendingDecision（无焦点保留记录）+ 延迟/解锁重试；16384 force-stop 47s 后重启粘贴为空 |
| 2026-12-30 | 扩展 `pv:config-save`（切换/修改 WebDAV 配置）不在写锁里，与在途同步/解锁并发时可能以旧配置写回 | 慢 WebDAV 下改配置并同步 | 已修（ext-v0.4.26，6ec6cda）：本地写 handler 全进写锁，并发清空不残留 pvConfig/pvPrefs |
| 2026-12-30 | Android 解锁失败冷却用墙钟 `Prefs.unlockUntil`，改系统时间可绕过或延长 | 解锁页多次输错后改系统时间 | 已修（v1.17.28，1db20e0）：单调时钟 + 旧墙钟值迁移；16384 实测改时间 ±1h 不绕过/不延长 |
| 2026-12-31 | Android KDBX 导入经 kotpass trim 把 NBSP 标题变空→「未命名」、NBSP 用户名变空（扩展保留 NBSP） | ext-r35.kdbx 导入 16384 后 picker 显示 未命名/r35nbspu；verify-android-export-r35.txt knownDiffs | 未修：同 kotpass trim 类（第 35 轮发现） |
| 2026-12-31 | Totp.normalizeSecret 仍用 Kotlin trim：BOM 前导 otpauth 不识别、U+001C 前导被 trim（JSON 导入 SEP-only totp Android 丢 totpSecret 扩展保留） | Interop 的 totp 判定已走 JsText，但 normalizeSecret 内部 raw.trim()/\s+ 未对齐 JS trim | 已修（v1.17.46，3c7443c）：Totp/KdbxVault 改走 JsText（第 37 轮） |
| 2026-12-31 | 导入后 sanitizeInPlace→sanitizeXmlText 删 C0 控制字符（U+001C 等）：SEP 标题/字段值变空串，扩展保留 SEP；Android 导出空名条目扩展导入跳过 | r36-json.json SEP 条目导出 name=""、ext import skipped（verify-r36-export.txt knownDiffs） | 未修：XML 1.0 设计（ControlCharTest），跨端差异记录；下轮评估 |
| 2026-12-31 | BwImport 推送 Bitwarden 的 totpSecret 判空仍用 Kotlin isNotBlank：BOM-only totpSecret 经 totpToOtpauth 生成空密钥 otpauth://totp/<title>?secret= | BwImport.kt:225 totpSecret?.takeIf { it.isNotBlank() } | 已修（v1.17.47，314aa7b）：改 JsText.isBlank（第 38 轮） |

## 下轮建议（每轮开场必看，最新的在最上面）
> 每轮结束把「下轮建议主攻维度 + 具体候选」写在这里，并删掉上一轮那行（只保留最近 1~2 条建议，避免堆积）。
> **开场第 1 步除了读台账，必须读这一节并优先按它执行**；如果本轮换了方向，要在覆盖记录里写明原因。
| 轮次 | 建议主攻 | 具体候选 / 理由 |
|---|---|---|
| 第 39 轮 → 第 40 轮 | 必选 G×1 + C/D×1 + 自选 ◐ 最久未碰 | 候选：buildCipherJson 其他字段空白口径（第 38 轮发现）、BwImport copyOfRange 临时密钥未清零（第 38 轮 F 审查）、D 写满未测（需小分区）、F 导出文件权限（◐ 第 36 轮）、I 真机雨见填充（◐ 第 31 轮）；未修：清除 WebDAV 配置入口、folderId 恒 null、kotpass trim（NBSP/末尾换行）、Collator、gen(0)、sanitizeXmlText C0 跨端差异 |
## 索引（子项级覆盖地图；永不归档）
> 这张表**永不归档**，是判断「哪些做过、哪些没做」的唯一依据。
> **关键规则：不能因为某个大维度做过一次就打成「已覆盖」**——每个维度拆成子项，逐项写状态和最后轮次。
> 状态取值只有三种：`✅ 已验证`（有证据）/ `◐ 部分`（只做了部分子项）/ `⬜ 未覆盖`。
> **选向时看的是子项**：优先挑 `⬜` 和 `◐` 里最久没碰的那种，而不是看大维度。
> **重复检测**：即使某子项标 `✅`，也要写「最后轮次」；超过 6 轮没复测的，下轮应安排一次回归（防回归/防长期未测）。

| 维度 | 子项 | 状态 | 最后轮次 | 证据 / 备注 |
|---|---|---|---|---|
| A 功能正确性与边界 | 条目/分组 CRUD、回收站恢复 | ✅ | 第 38 轮 | 16384 v1.17.47 r38-e2e 新建（标题/用户名/密码/2FA/网址/备注）→编辑 r38u-ed/r38note-ed→动态码 959751 与扩展 totp.js 同窗口一致→删除 40 项→回收站恢复 41 项（r38-03..15）；密码修改历史 83172b9 第 28 轮 |
| A | 搜索排序、密码生成器 | ✅ | 第 28 轮 | 两端 PwGen 一致；笔记按标题排序 Android 用中文 Collator、笔记搜索 7 查询与扩展一致（NoteSearchSortTest）；中英混合 Collator 与 gen(0) 边界差异见未修候选（第 27/28 轮） |
| A | 自动填充匹配规则 | ✅ | 第 35 轮 | AutofillMatcher isJsBlank/jsTrim 对齐 JS trim（BOM/U+001C-1F，a8fab0c，v1.17.44）；16384 r35-json BOM 标题回退用户名/用户名副标题回退域名/仅 BOM 密码不可填充（r35-28/29）；AutofillLogicTest 31 项 + edge-cases 126；第 27 轮 tie-break/回退 |
| A | TOTP 生成与倒计时 | ✅ | 第 37 轮 | Totp.normalizeSecret/code 与 KdbxVault.totpToOtpauth 空白口径改走 JsText 对齐 JS trim（BOM/NBSP/Steam label，3c7443c，v1.17.46）；16384 r37-json 4 条→详情 Steam 码 GV6R6/6 位码→导出 crossEndOk 5/5；142 样本第 33 轮 |
| A | 导入导出（KDBX/JSON/CSV） | ✅ | 第 39 轮 | 16384 v1.17.48 KDBX 导出/导入合并（不同条目各取所改、r37-bom-otp createdAt=0 保持、r39b 往返幂等，verify-r39.txt）；r37-json 4 条→40 项→JSON 48 条 5/5 第 37 轮；Interop JsText 第 36 轮 |
| A | Bitwarden 登录/两步验证/拉取/推送/退出 | ✅ | 第 38 轮 | BwImportFlowTest 新增 pushed totp secret whitespace follows js trim（红 1→绿 10/10，314aa7b v1.17.47）；2FA 真机（mock --2fa）第 18 轮；登录/拉取/推送/退出第 14 轮 |
| A | 安全体检各项判定 | ✅ | 第 34 轮 | isWeak 按 Unicode 码点+JS trim 空白对齐（9fbb941）；16384 导入 23 项弱密码 21 含 r34-ext-emojiweak（r34-11）；共享样本 29 条两端一致（edge-cases 121 + SecurityAuditTest） |
| A | 设置项生效与持久化 | ✅ | 第 36 轮 | 16384 v1.17.45：自动同步关→force-stop→重启解锁→仍关→恢复开（r36-20/22/23）；popup 设置项 33/33 第 21 轮 |
| B 畸形与恶意输入 | 畸形 JSON / Bitwarden 导入 | ✅ | 第 26 轮 | CSV 裸引号不吞行、裸 \r 归一、ISO 时间 24 条断言两端镜像（CrossEndCsvTest/InteropFolderTest + edge-cases 107）；fuzz 300 次、bw-malformed.json 第 2 轮 |
| B | Markdown/图片引用 O(n²) fuzz | ✅ | 第 3 轮 | 修前 7.3s/72s → 1~4ms |
| B | 损坏/截断 KDBX、KDF 极端值 | ✅ | 第 24 轮 | 回归：CorruptKdbxTest 全绿（421 项）；9 样本两端 8–49ms 报错；KDF I=10^9/M=1GB/P=1000 拒绝（fdb79d5/1f4168e）；kdbx-roundtrip [9] |
| B | 压缩炸弹、重复 UUID、超长字符串 | ✅ | 第 18 轮 | 炸弹 200MB：扩展 10.4s/1102MB 不崩、Android OOM 修复（r18）；50MB 第 13 轮；重复 UUID 第 15 轮；超长第 12 轮 |
| B | emoji/零宽/RTL/组合字符 | ✅ | 第 34 轮 | audit-cases 新增 emoji-mixed-a/1、emoji-cjk 代理对弱密码判定两端一致（9fbb941/f0ec735）；unicode-cases.kdbx 跨端逐字符一致 第 9 轮 |
| B | 畸形 TOTP secret / base32 填充 | ✅ | 第 37 轮 | TotpJsWhitespaceTest 3 项（BOM 前导 otpauth/steam、secret NBSP/BOM、steam+NBSP label、NBSP-only；红 3→绿）+ edge-cases [6d] 8 项；totp-cases 126 条第 10 轮 |
| C 状态与并发 | 慢 WebDAV 同步 × 清空本机数据 | ✅ | 第 4 轮 | service-worker 216 项 |
| C | 配置/偏好保存 × 清空并发 | ✅ | 第 4 轮 | 6ec6cda |
| C | 解锁中重复提交、锁定/切换库 | ✅ | 第 36 轮 | 16384 v1.17.45 输入密码后快速双击解锁按钮只解锁一次进首页 32 项无崩溃（r36-01）；编辑页双击保存第 28 轮 |
| C | 扩展重载/浏览器重启状态恢复 | ✅ | 第 39 轮 | 回归：扩展全量 service-worker 280 + browser-e2e 79 通过（ext-full-post.log）；雨见 0.4.43→0.4.44 热覆盖后状态保留；[8.8] 19 项第 19 轮 |
| C | Android 切后台被系统杀掉再回来 | ✅ | 第 38 轮 | 回归 16384 v1.17.48 force-stop 冷启动解锁 41 项含 r38-e2e（r38-28..31）；第 34 轮 24 项（r34-34/35）；第 28 轮 5 密码 |
| C | 双端同时改同一条目/分组 | ✅ | 第 35 轮 | 单测回归：MergeCrossEndTest/SyncConflictTest 随全量 441 项通过；17 组共享样本+冲突副本 history 对齐（f81bc56）第 8 轮 |
| D 环境与异常 | WebDAV MOVE 不可用回退 | ✅ | 第 1 轮 | ext-v0.4.23 临时文件清理回归 |
| D | 未配置 WebDAV 点同步 | ✅ | 第 1 轮 | toast 不崩溃 |
| D | SAF 导出权限（0 字节） | ✅ | 第 5 轮 | MediaStore 兜底；KDBX 2861B / .pvault 3050B 实测 |
| D | 断网/弱网/超时/远端 5xx | ◐ | 第 37 轮 | 16384 v1.17.46：adb reverse + mock503 → 测试连接「服务器错误（503）」；停 mock → 「网络错误」→ root 删 dav_* 恢复本地模式（r37-10..13、app.log）；写满未测 |
| D | 令牌过期、存储只读/写满 | ◐ | 第 35 轮 | 16384 v1.17.44：chmod 555 files→「本地保存失败 vault.bin.tmp EACCES」横幅（r35-31）→755 保存成功 vault.bin 13876B（r35-35）；BwTokenExpiryTest 441 全绿；写满未测（/data 余 116GB） |
| D | 系统时间跳变、跨时区 | ✅ | 第 33 轮 | 回归：16384 v1.17.41 输错 5 次冷却 30 秒→改时间 +1h 仍提示「请 16 秒后再试」不绕过→改回冷却到期解锁成功；第 5 轮 ±1h 不延长 |
| D | 输入法遮挡、软键盘切换 | ✅ | 第 32 轮 | 回归：16384 搜狗键盘 mInputShown=true 解锁按钮上移 1046 可点解锁成功（回车不提交为搜狗行为）；xime 全屏键盘回车解锁第 16 轮；仅模拟器两种输入法 |
| E 升级与迁移 | KDBX 3.1/4.0 旧库两端读取 | ✅ | 第 24 轮 | 回归：CrossEndInteropTest 全绿（421 项）+ 扩展 kdbx-roundtrip 88；cross-end 376 项第 4 轮 |
| E | 外部 KeePass 库 id 对齐 | ✅ | 第 4 轮 | 6ec6cda |
| E | 旧配置字段缺失默认值 | ✅ | 第 4 轮 | getConfig/getPrefs 核对 |
| E | 覆盖安装保留数据（install -r） | ✅ | 第 38 轮 | 回归 16384 v1.17.46/124→v1.17.47/125 保留 40 项（r38-02）、→v1.17.48/126 保留 41 项（r38-27）；第 37 轮 36 项 |
| E | 扩展目录原地热覆盖后状态不丢 | ✅ | 第 39 轮 | 雨见 0.4.43→0.4.44 覆盖 16 文件 cmp 一致（备份 0.4.43，exclude_matches/crx-shim/.crx_storage_patch 保留，runtime 0.4.44）；0.4.42→0.4.43 第 38 轮 |
| E | 卸载重装清数据后首启 | ✅ | 第 20 轮 | 16384 uninstall+install v1.17.24→首启解锁页→创建新库 pv-test-2026→空库首页→建 mig24（r20-ui-01/02）；v1.17.30 第 14 轮 |
| E | 降级安装行为 | ✅ | 第 19 轮 | 16384 install -d v1.17.34→v1.17.33 保留 3 项数据解锁正常、升回 1.17.34（r19-ui-03/04、downgrade-install.txt） |
| E | 旧版数据目录多版本连续升级 | ✅ | 第 20 轮 | 16384 卸载重装 v1.17.24→建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步解锁 1 项 fatal 0（r20-v117*-home.xml） |
| F 安全与隐私 | 清空数据后会话不复活 | ✅ | 第 2 轮 | service-worker 216 项并发清空用例 |
| F | 剪贴板定时清除 | ✅ | 第 19 轮 | v1.17.36：force-stop 后回前台按 clip_pending_until 兜底（无焦点保留记录、解锁重试），16384 重启粘贴为空（r19-ui-18）；AlarmManager 第 9 轮 |
| F | 切后台/锁屏自动锁定 | ✅ | 第 33 轮 | 回归：16384 v1.17.42 自动锁定 1 分钟→后台 81s 回前台锁屏页（r33-73/74）；第 6 轮 70s |
| F | 锁定后自动填充立即失效 | ✅ | 第 34 轮 | 16384 force-stop 后 Chromium 点密码框仅「解锁 PassVault」候选+locked fill 日志，点击进解锁页非填充（r34-32/33）；fill-e2e 第 10 轮 |
| F | 日志/崩溃不吐明文密钥 | ✅ | 第 5 轮 | AppLog 调用点扫描无明文密钥 |
| F | 导出文件权限与落盘位置 | ◐ | 第 36 轮 | 16384 v1.17.45 导出 JSON/CSV/.pvault：SAF 目标 0B→MediaStore 兜底 /sdcard/Download 18073B/14973B/4359B，权限 rwxrwxrwx（FUSE 固定）；明文导出确认弹窗；权限位不可深测 |
| F | FLAG_SECURE 生效 | ✅ | 第 5 轮 | MainActivity/两个 Activity 按 blockCapture 设置 |
| F | 内存残留密钥、TOTP 窗口容错 | ◐ | 第 38 轮 | lock() 复核无新增遗漏（BwImport 无状态）；新发现 4 处 copyOfRange 临时密钥未清零→未修候选；TOTP 窗口 CrossEndTotpTest 边界 1/30 + 16384 959751 与扩展同窗口一致；concatToString 第 33 轮 |
| F | 解锁会话持久化副本安全（加密/清除） | ✅ | 第 7 轮 | [8.8]：副本加密不含明文、锁定/超时/清空/关闭均清除、损坏不崩溃 |
| G | 导出→导入→再导出字段一致 | ✅ | 第 37 轮 | 16384 v1.17.46：r37-json 4 条→导入 40 项→导出 JSON 48 条 decode 5/5（bomOtp/steamNbsp/nbspSecret/nbspOnlyNoTotp/extParity）（verify-r37-export.txt）；第 35 轮 KDBX 36 条 |
| G | 畸形数据两端解析一致 | ✅ | 第 20 轮 | 回归：CrossEndDupUuidTest 等全量 420 + kdbx-roundtrip 88 全绿；dup-uuid.kdbx 第 15 轮 |
| G | 两端同时改不同条目后合并 | ✅ | 第 39 轮 | 16384 v1.17.48：本地改 r38-e2e 备注 -a39 + 扩展改 r37-steam-nbsp 备注 b39→导入合并 41 项各取所改（r39-12..15、verify-r39.txt）；MergeCrossEndTest 第 35 轮；样本第 8 轮 |
| G | 两端同时改同一条目冲突处理 | ✅ | 第 18 轮 | 回归 MergeCrossEndTest/SyncConflictTest 全绿（418 项）；17 组样本+冲突副本 history 对齐（f81bc56）第 8 轮 |
| G | 字节级往返 + 保存-重开-再保存幂等 | ✅ | 第 39 轮 | 16384 v1.17.48 导出 10429B（编辑 r37-bom-otp）→扩展 0.4.44 decode createdAt=0 保持→encode 幂等 true→合并后 r39b 10477B 幂等 true（gen/verify-r39.txt）；第 38 轮零时间 0；第 22 轮 1997B |
| G | .pvault 扩展↔Android 解密往返 | ✅ | 第 36 轮 | 16384 v1.17.45 导出 .pvault 14973B PVLT ver1 iters310000→扩展 pvlt.decrypt 44 items 一致（verify-r36-pvault.txt）；第 21 轮 761B |
| H 规模与性能 | 2000 条库两端性能基准 | ✅ | 第 3 轮 | 见性能基线 |
| H | 批量导入 500 条、大附件 | ✅ | 第 19 轮 | 12MB 附件跨端往返 sha256 704821f4 一致（att-ext/att-verify.txt）；500 条批量导入第 13 轮（BulkImportTest） |
| H | APK 冷启动、常驻内存峰值 | ✅ | 第 13 轮 | 16384 冷启动 1220ms、PSS 68.7MB（device-evidence.txt） |
| H | UI 卡顿（jank）观察 | ✅ | 第 19 轮 | 16384 gfxinfo 137 帧 janky 6(4.38%)、50th 5ms/90th 17ms/95th 34ms/99th 450ms（gfxinfo.txt） |
| I 兼容性与手工 | Android 自动填充服务识别 | ✅ | 第 1 轮 | dumpsys autofill |
| I | 真实 Edge/Chrome/雨见自动填充（iframe/多表单/动态渲染） | ◐ | 第 31 轮 | fill-e2e Edge headless 真实扩展 0.4.39 13/13（同源 iframe 填充/浮层/提交保存提示、无 form 多表单、动态渲染、生成强密码、锁定后不填充/拒绝）；browser-e2e 77 第 29 轮；Chrome/雨见真机未点测 |
| I | 保存提示条、密码生成器插入 | ✅ | 第 10 轮 | fill-e2e iframe 内提交保存提示、动态表单生成 16 位强密码同步确认框；browser-e2e [5b] |
| I | 深色模式、字体放大、TalkBack | ◐ | 第 34 轮 | 扩展 content 浮层+options 深色适配 browser-e2e 2 断言（f0ec735）；16384 night yes + font 1.3 解锁/首页/设置文本完整无 FATAL（r34-43..47）；TalkBack 无设备 第 21 轮 |
| I | 横竖屏/分屏/小窗、不同 DPI | ◐ | 第 35 轮 | 16384 v1.17.44：user_rotation 1 横屏（r35-36）+ wm density 420（r35-37）渲染正常无 FATAL，已恢复 320/0（r35-38）；分屏 blocked 第 21 轮；多 DPI 第 20 轮 |
| I | 真实 Chrome/短信/微信触发自动填充 | ◐ | 第 37 轮 | 16384 v1.17.46 Chromium 真机：登录页点密码框→选择 PassVault 密码→picker 搜索 r37-bom-otp→填充 username r37u1/掩码/otp 208854（r37-14..18）；短信/微信缺 App |
| I | 低 API 级别模拟器抽查 | ⬜ | — | 第 26 轮 blocked：本机仅 MuMu Android 15（无低 API 模拟器） |
| J 发布产物验收 | zip/apk digest + 签名 + 版本号 | ✅ | 第 39 轮 | ext-v0.4.44 zip 247975B c5983b9b… 一致、17 文件、雨见 0.4.44 16/16、CI 52980124930 ✓；v1.17.48 APK 10443251B 1df75c21… 签名 a071dacd… 16384/126 第 38 轮 |
| J | 解压清单无多余文件、雨见目录与 dist 字节一致 | ✅ | 第 39 轮 | ext-v0.4.44 zip 17 文件与 dist diff 无差异、雨见 16 文件 cmp 一致（manifest 0.4.44 + exclude_matches + runtime 0.4.44，crx-shim/.crx_storage_patch 保留） |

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
| Android 单测 | 454 | 2026-12-31 | v1.17.48 / versionCode 126（未改代码；v1.17.47 BwImportFlowTest +1，314aa7b） |
| 浏览器扩展 | 942（9 套件：fields 80 / vault-ops 137 / favicon 35 / update 32 / kdbx-roundtrip 103 / webdav 56 / edge-cases 140 / service-worker 280 / browser-e2e 79） | 2026-12-31 | ext-v0.4.44（kdbx-roundtrip +3 [14]，6737712） |

## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2026-12-31 | 6737712(E) | ext-v0.4.44 | ext 52980124930 ✓ | ext zip 247975B c5983b9b… 一致、17 文件、雨见 0.4.44 16/16（备份 0.4.43）；Android 无新包（v1.17.48/126）；16384 G：r38-e2e/-a39 + r37-steam-nbsp b39 合并各取所改、r37-bom-otp createdAt=0、r39b 往返幂等 true；扩展 942/Android 454；round-20261231-2211/ |
| 2026-12-31 | 4c0ee2b(E+A) | ext-v0.4.43、v1.17.48 | release 52976631697 ✓ | APK 10443251B 1df75c21… 一致、签名 a071dacd…、16384 v1.17.48/126：install -r 保留 41 项、force-stop 解锁 41、再导出 10349B 与 r38b 一致；ext zip 247936B 46e704f1… 雨见 0.4.43 16/16；扩展 939/Android 454；round-20261231-2127/ |
| 2026-12-31 | 314aa7b(A) | v1.17.47 | release 52973864762 ✓ | APK 10443251B 2d358583… 一致、签名 a071dacd…、16384 v1.17.47/125：r38-e2e 端到端 41 项、KDBX 往返幂等、force-stop、logcat 0 FATAL；扩展 zip 247935B 806ade56…；Android 454；round-20261231-2127/ |
| 2026-12-31 | 3c7443c(A) | v1.17.46 | release 52967437229 ✓ | APK 10443251B b031861d… 一致、签名 a071dacd…、16384 v1.17.46/124：r37-json 4 条→40 项（Steam 码 GV6R6）→导出 JSON 48 条 5/5；503/不可达→本地模式；Chromium 填充 otp 208854；logcat 0 FATAL；扩展无新包（0.4.42，921）；Android 453；round-20261231-2042/ |
| 2026-12-31 | 5d1bd66(A) | v1.17.45 | release 52963598335 ✓ | APK 10443251B ac2ff036… 一致、签名 a071dacd…、16384 v1.17.45/123：r36-json 5 条→36 项（BOM 标题跳过）→JSON 44 条 6/6、CSV 44 行、.pvault 14973B 扩展解密；解锁双击；自动同步持久化；logcat 0 FATAL；扩展无新包（0.4.42，921）；Android 450；round-20261231-2012/ |
| 2026-12-31 | a8fab0c(A) | v1.17.44 | release 52959078905 ✓ | APK 10443247B fe2a591f… 一致、签名 a071dacd…、16384 v1.17.44/122：ext-r35 导入 27 项→r35-e2e 填充 otp 782143→导出 8445B 36 条 decode 8/8；r35-json BOM picker 3 项验证；只读 EACCES→恢复保存；横屏+density420 无 FATAL；扩展无新包（0.4.42，921）；Android 441；round-20261231-2010/ |
| 2026-12-31 | f0ec735(E) | ext-v0.4.42 | ext 52954221908 ✓ | ext zip 247935B d5c6b1d6… 一致、17 文件、雨见 16/16（备份 0.4.41）；Android 无新包（v1.17.42/120）；扩展 916/Android 440；round-20261231-1901/ |
| 2026-12-31 | 9fbb941(A) | v1.17.43 | 52954591521 ✓ | APK 10443247B 07338867… 一致、签名 a071dacd…、16384 v1.17.43/121：导入 23 项弱密码 21 含 emojiweak、r34-e2e 端到端+导出 7421B 31 条 decode 8/8、503/不可达、锁定后仅解锁候选、night+font1.3 无 FATAL；round-20261231-1901/ |
| 2026-12-31 | d8a5b09(E+A) | ext-v0.4.41、v1.17.42 | ext 52949517659 ✓；APK 52949889575 ✓ | ext zip 247523B 6eda8631… 一致、雨见 16/16；APK 10443251B 70a8f2ff… 一致、签名 a071dacd…、16384 v1.17.42/120：ext-r33b 导入 21 项 steamlabel2 6 位 228147、导出 6557B 27 条 decode 9/9；扩展 907/Android 439；round-20261231-1807/ |


> 更早记录见 `docs/ledger-archive/2026-Q4.md`（第 1–8 轮覆盖记录、第 1–17 轮已排查无问题已归档）。
