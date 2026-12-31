# PassVault 测试台账

更新时间：2027-01-01 02:12 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 40KB / 400 行**：超过就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账只保留最近 20 轮 / 30 条。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2027-01-01 01:46–02:10 | 第 46 轮 | G/F/C/A/E/J（按第 45 轮建议）：G 字节级往返+BOM/NBSP-only 字段跨端一致（修正 1dfe240：decode 只删空串、encode extra 只跳空串、totpSecret JsText 判空，7291e30 v1.17.52）；C 扩展重载/冷启动回归；F 导出落盘 rwxrwxrwx；A r46-e2e；E install -r；J 产物 | 修 1（v1.17.52）；round-20270101-0146/ |
| 2027-01-01 01:00–01:40 | 第 45 轮 | G/F/C/A/E/J（按第 44 轮建议）：G 导出→导入→再导出（扩展 KDBX 3 条含 TOTP/附件/emoji→导入 51 项→再导出 60 items，字段/时间戳/附件哈希一致）；F BwImport 密钥副本清零（7dc3757）；C 慢同步×清空回归+扩展自动锁定×在途慢同步不复活（d53cf3e）；A r45-e2e；E install -r；J 产物验收 | 修 2（ext-v0.4.46/v1.17.51）；round-20270101-0100/ |
| 2027-01-01 00:44–01:00 | 第 44 轮 | G/D/I（回归轮，无新 bug 不发版）：G 两端同时改不同条目合并（第 39 轮回归）：16384 v1.17.50 本地改 r40-e2e 备注 r44-local-a + 扩展 0.4.45 改 r40-bom-notes 备注 r44-ext-b→导入合并 56 items 各取所改（仅 2 条变化）；D 断网/5xx（第 37 轮回归）：mock503→503→停 mock 网络错误→清 dav_ 回本地模式；I Edge 自动填充（第 31 轮回归）：fill-e2e 0.4.45 13/13 |
| 2027-01-01 00:13–00:40 | 第 43 轮 | G/C/I：G 字节级往返（第 39 轮回归）：v1.17.50 导出 KDBX 56 items→扩展 decode 发现 ProtectedValue 前导 BOM 被剥→修 kdbx.js text() 用 getBinary+ignoreBOM（红 1→绿 946）；encode 幂等、导回再导出 fieldsSame=true。C 解锁三连点（第 36 轮回归）。I Chrome 填充 r40u/111370（第 37 轮回归） |
| 2026-12-31 23:42–00:12 | 第 42 轮 | G .pvault 扩展↔Android 解密往返（第 36 轮回归）：18237B 56 items 扩展解密一致+修 BOM trim 跨端差异（红→绿 456/942）；D 搜狗键盘解锁；I 横屏+DPI 420 |
| 2026-12-31 23:12–23:22 | 第 41 轮 | G/D/I（回归轮，无新 bug 不发版）：G 畸形数据两端解析一致（16384 导入 dup-uuid.kdbx 48 项→重复 B id #2 与扩展一致；500B 截断样本导入报错不崩）；D 系统时间跳变（输错 5 次冷却 30 秒→改时间 +1h 仍「请 14 秒后再试」→恢复自动时间解锁 48 项）；I 深色+字体 1.5 文本完整无 FATAL | 无发版；扩展 942/Android 455；round-20261231-2312/ |
| 2026-12-31 22:42–23:00 | 第 40 轮 | A/G/C/F：A Bitwarden 推送/拉取空白口径对齐导出 JS trim（buildCipherJson isNotEmpty/ifEmpty/JsText + mapSync JsText，f4d5dca v1.17.49）。G：两端同时改同一条目冲突（文件导入 updatedAt 取新双向）。C：冲突回归。F：导出确认弹窗/落盘。Android 455/扩展 942 | 修 1（v1.17.49）；round-20261231-2242/ |
| 2026-12-31 22:11–22:28 | 第 39 轮 | G/C/E/J：G 两端改不同条目合并（16384 本地改 r38-e2e -a39 + 扩展改 r37-steam-nbsp b39→合并各取所改）；修扩展 decode PV_CreatedAt="0" 当缺失（第 38 轮 encode 残余，ext-v0.4.44）。C：扩展重载回归。E：雨见 0.43→0.44 热覆盖。J：ext zip 247975B c5983b9b… 一致。扩展 942/Android 454 | 修 1（ext-v0.4.44）；round-20261231-2211/ |
| 2026-12-31 21:27–22:10 | 第 38 轮 | A/F/G/C：BwImport 推送 totpSecret 判空对齐 JsText；kdbx.encode 零时间条目保留 0（?? 取代 ||，ext 0.4.43）。G：导出 10333B 49 条→往返幂等 true→导入 41→再导出 10349B fieldsSame=true。C：force-stop 冷启动 41。F：lock() 复核+copyOfRange 候选。扩展 939/Android 454 | 修 2（v1.17.47/v1.17.48）；round-20261231-2127/ |
| 2026-12-31 20:42–21:35 | 第 37 轮 | A/G/D/I：TOTP 归一化/otpauth 空白口径对齐扩展 JS trim（JsText）。G：r37-json 4 条→导入 36→40 项→详情 Steam 码 GV6R6→导出 JSON 48 条 decode 5/5。D：503 mock「服务器错误（503）」+ 不可达「网络错误」→root 恢复本地模式。I：Chromium 真机填充 r37-bom-otp（otp 208854） | 修 1（v1.17.46）；扩展 921/Android 453；round-20261231-2042/ |

## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| **1dfe240 方向错**：decode 用 JsText.isBlank 删 BOM/NBSP-only 字段（BOM-only 密码丢），扩展只删空串、[15] 断言保留；encode extra isNotBlank 丢 NBSP-only、totpSecret 判空与扩展 trim 反 | decode 改 isNullOrEmpty/isNotEmpty；encode extra isNotEmpty、totpSecret !JsText.isBlank；测试改 MatchesExtensionDecode；红1→绿459 | 7291e30 | v1.17.52 |
| **KDBX 解码空字段清理两端口径不一致**：`KdbxVault` 用 Kotlin `isNullOrBlank`——BOM 在 JS trim 是空白、Kotlin 不是；U+001C-1F 相反 → 两端 fields 集合不同、往返不幂等 | 改走 `JsText.isBlank`（JS trim 语义）；新增 `kdbxDecodeEmptyFieldCleanupFollowsJsTrim`，修前红 1 项 → 修后全量 459 项 0 失败 | 1dfe240 | v1.17.52（待发） |
| 扩展自动锁定（maybeAutoLock 不在写锁内）× 在途慢同步/慢保存：pv:status 已返回已锁定，同步/保存完成后旧会话又被写回（pvSession/pvSessionMeta/pvSessionPersist 复活，重启也能解锁） | setSession 写回无会话代数校验；新增 sessionEpoch + setSessionChecked（sync/saveLogin/mutate/changePassword） | d53cf3e | ext-v0.4.46 |
| Android BwImport 用 copyOfRange 拆 64B 用户密钥为 32B enc/mac 临时副本后未清零（pushNew/updateCiphers/mapSync/条目密钥/unwrapUserKey stretchKey/loginPull masterKey），明文密钥驻留堆 | 无清零路径；新增 withUserKeyParts（finally fill(0)），mapSync 条目密钥拆完清零 | 7dc3757 | v1.17.51 |
| **KDBX 解码空字段清理两端口径不一致**：`KdbxVault` 用 Kotlin `isNullOrBlank`——BOM 在 JS trim 是空白、Kotlin 不是；U+001C-1F 相反 → 两端 fields 集合不同、往返不幂等 | 改走 `JsText.isBlank`（JS trim 语义）；新增 `kdbxDecodeEmptyFieldCleanupFollowsJsTrim`，修前红 1 项 → 修后全量 459 项 0 失败 | 1dfe240 | v1.17.52（待发） |
| 扩展 kdbx.decode 用 kdbxweb ProtectedValue.getText()（默认 TextDecoder）剥掉明文前导 BOM（U+FEFF）：Android 导出的 KDBX 里 BOM-only 密码（r35-json-bompw）扩展解码变空、再保存丢失 | kdbx.js text() 未用 ignoreBOM；Android kotpass/.pvault 保留原值 | d8b99bc | ext-v0.4.45 |
| Android sanitized() 用 Kotlin trim 保留 BOM，扩展 normalizeVault JS trim 删 BOM → r35-json-bomuser 用户名两端不一致 | Models.kt:154-166 未走 JsText | 544de44 | v1.17.50 |
| Bitwarden 推送 buildCipherJson 空白判定用 Kotlin isNotBlank/ifBlank、拉取 mapSync 用 isBlank/trim：与 Interop/扩展导出 JS trim 相反（U+001C-only 字段漏推、标题改「未命名」、BOM-only url 却推送；拉取 U+001C 键丢弃） | buildCipherJson enc2/ifBlank/entries filter 与 mapSync notes/key/姓名/地址未走 JsText | f4d5dca | v1.17.49 |
| 扩展 decode 把 PV_CreatedAt="0" 当缺失回退 times.creationTime：Android 导出编辑过的导入条目（createdAt=0、updatedAt>0、creationTime=updatedAt）经扩展解码后 createdAt 变 updatedAt，跨端往返不幂等 | kdbx.decode 用 Number(customData) 逻辑或 times 回退把 "0" 当缺失（第 38 轮只修了 encode） | 6737712 | ext-v0.4.44 |
| Bitwarden 推送 totpSecret 判空仍用 Kotlin isNotBlank：BOM-only totpSecret 经 totpToOtpauth 拼成空密钥 otpauth 推到 Bitwarden（导出已不写）；U+001C-only 导出仍写推送漏掉 | BwImport.kt:225 判空与 Interop/KdbxVault 的 JsText 口径相反 | 314aa7b | v1.17.47 |
| 扩展保存 KDBX 把零时间条目（createdAt/updatedAt=0，JSON 导入条目）改写成当前时间：Android 导出→扩展 encode→回 Android 导入后 11 条导入条目时间 0→now，跨端往返不幂等 | browser-ext/src/lib/kdbx.js encode 用 item.createdAt || now（0 当缺失），与 Android 导出写 PV.createdAt="0"+1970 不一致 | 4c0ee2b | ext-v0.4.43 / v1.17.48 |

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2027-01-01 | G BOM/NBSP 往返+C 重载+A e2e+F 导出 | 16384：修前 12477B 丢 password/nbsp（verify-r46-pre.txt）→修后 r46b 12781B password=NBSP/bomField=BOM/nbspField=NBSP、blankOk=true（verify-r46b-blank.txt）；r46-e2e 56→55→56、TOTP 475977/084722；sw 291 含 [8.8]；logcat 0 FATAL | round-20270101-0146/ |
| 2027-01-01 | G 导出→导入→再导出+F 密钥清零+C 慢同步×清空回归+A 端到端 | 16384 v1.17.51：扩展 KDBX 3 条→导入 51 项→导出 12141B 60 items，fieldsSame/timeSame/附件 sha256 1754f34b 一致（verify-r45-g.txt）；r45-e2e 49→48→恢复 49；[8.5][8.6] 291 通过；logcat 0 FATAL | round-20270101-0100/ |
| 2027-01-01 | **跨端耦合审计（人工）** | 扫描两端共享语义实现：`Interop.kt` 全走 JsText(33处)、`Totp.kt` 全走 JsText(6处)；发现并修复 `KdbxVault.kt:479` 漏用 JsText（见已修问题）。其余 120 处原生 `trim()/isNullOrBlank()` 经逐一核对均为**单端内部判空**（bwId/BW_DIRTY 等仅 Android 使用的字段、包名/输入类型解析、UI 查询串），不参与跨端数据契约 | 全仓 grep 分类核对 + 全量 459 项 0 失败；结论写入台账 |
| 2027-01-01 | G 合并+D 断网/5xx+I Edge 自动填充 | 16384 v1.17.50：合并仅 r40-e2e/r40-bom-notes 变化 fieldsSame（verify-r44-merge.txt）；dav 日志 503→网络异常（r44-24/25），dav_ 已清回本地模式 48 项（r44-26）；fill-e2e 0.4.45 13/13（fill-e2e-r44.log）；logcat 0 FATAL | round-20270101-0044/ |
| 2027-01-01 | G 字节级往返+C 解锁三连点+I Chrome 填充 | 16384 v1.17.50：KDBX 往返 fieldsSame=true（56 items，BOM 密码 len 1，verify-r43-roundtrip.txt）；三连点解锁按钮只解锁一次 48 项（r43-20..22）；Chromium 登录页填充 r40u/••••••••/111370（r43-30..34）；logcat 0 FATAL | round-20270101-0013/ |
| 2027-01-01 | G .pvault 往返+I 横屏/DPI+D 输入法 | 16384 v1.17.50：.pvault 56 items 扩展解密一致、BOM 修复后 r35-json-bomuser 用户名 ""（verify-r42-pvault-final.txt）；横屏 1600x900+DPI 420 无 FATAL；搜狗键盘解锁按钮上移 1046 解锁 48 项 | round-20261231-2342/ |
| 2026-12-31 | G 畸形数据两端解析+D 时间跳变+I 深色/字体 1.5 | 无新 bug 不发版；16384 v1.17.49：dup-uuid.kdbx 导入 48 项（重复 B id 原值#2 与扩展一致，verify-r41-dup.txt）；500B 截断样本报错对话框保留、条目仍 48；冷却 30 秒改时间 +1h「请 14 秒后再试」→恢复自动时间解锁 48；night yes+font 1.5 文本完整；logcat 0 FATAL | round-20261231-2312/（verify-r41-dup.txt、r41-*.xml） |
| 2026-12-31 | A Bitwarden 空白+G 同条目冲突+C 冲突回归+F 导出权限 | 红 1→绿 455/942；16384 v1.17.48：r40-json 4 条导入 44 项（BOM 标题跳过、BOM url/notes 丢弃）；同条目冲突双向（远端新胜 ext-g40-newer/远端旧本地胜）；导出 JSON 52 条扩展 49 条（3 条空/BOM 标题跳过，已知差异）；logcat 0 FATAL | round-20261231-2242/（verify-r40-export.txt、r40-*.xml） |
| 2026-12-31 | G 两端同时改不同条目合并+C 扩展重载+E 雨见热覆盖+J 产物 | 红 1→绿 454/942；16384 v1.17.48：r38-e2e 本地备注 -a39 + 扩展 r37-steam-nbsp b39→导入合并 41 项各取所改（r39-12..15）；r37-bom-otp createdAt=0 保持；r39b 导出 10477B 往返幂等 true（verify-r39.txt）；雨见 0.44 16/16；logcat 0 FATAL | round-20261231-2211/（verify-r39.txt、r39-*.xml） |
| 2026-12-31 | A 端到端+Bitwarden 判空+F 内存残留+G 往返幂等+C 冷启动 | 红 1→绿 454/939；16384 v1.17.47/48：r38-e2e 新建/编辑/动态码 959751 与扩展 totp.js 一致/删除 40→恢复 41；KDBX 10333B 49 条→往返幂等 true→导入 41→再导出 10349B fieldsSame=true；force-stop 解锁 41；logcat 0 FATAL | round-20261231-2127/（verify-r38-roundtrip.txt、r38-*.xml） |
| 2026-12-31 | A TOTP 空白+G 跨端+D 5xx/不可达+I Chromium 自动填充 | 红 3→绿 453/921；16384 v1.17.46：r37-json 4 条→40 项（Steam 码 GV6R6 等）→导出 JSON 48 条 crossEndOk 5/5；503「服务器错误（503）」/不可达「网络错误」→恢复本地模式；Chromium 填充 otp 208854；logcat 0 FATAL | round-20261231-2042/（verify-r37-export.txt、r37-*.xml） |
| 2026-12-31 | A 导入导出空白+G 跨端+C 解锁双击+F 导出落盘+A 设置持久化 | 红 9→绿 450/921；16384 v1.17.45：r36-json 5 条→36 项（BOM 标题跳过；SEP 标题经 sanitizeXmlText 清空）→JSON 44 条 6/6、CSV 44 行、.pvault 14973B 扩展解密；解锁双击防重入；自动同步 force-stop 持久化；logcat 0 FATAL | round-20261231-2012/（verify-r36-export/csv/pvault.txt、r36-*.xml） |
## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
| 2026-12-31 | BwImport.buildCipherJson 其他字段空白口径仍用 Kotlin：enc2 isNotBlank、title.ifBlank、entry.key 判空与导出 isNotEmpty 口径不同（BOM/U+001C 边界） | 推送 BOM-only 用户名/标题等字段观察生成 JSON | 已修（v1.17.49，f4d5dca）：buildCipherJson enc2/ifBlank/entries filter + mapSync 改 JsText（第 40 轮） |
| 2026-12-31 | BwImport 4 处 userKey.copyOfRange 临时 32B 密钥副本（pushNew/delete/restore/mapSync/unwrapUserKey）未 fill(0) 清零，GC 前驻留堆 | BwImport.kt:100/101/185/186/264/265/304/305 | 已修（v1.17.51，7dc3757）：withUserKeyParts 清零 + mapSync 条目密钥/stretchKey/masterKey 清零；BwImportKeyZeroizeTest 2 项 |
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
| 第 46 轮 → 第 47 轮 | 必选 G×1 + C/D×1 + 自选 ◐ 最久未碰 | 候选：I 真机雨见填充（◐ 第 31 轮）、D 存储写满（需小分区）、F 导出文件权限（◐ 第 40 轮）、I 深色/字体（◐ 第 41 轮）、I 横竖屏（◐ 第 42 轮）、I 真实 Chrome 自动填充（◐ 第 43 轮）、G 同条目冲突（第 40 轮） |
## 索引（子项级覆盖地图；永不归档）
> 这张表**永不归档**，是判断「哪些做过、哪些没做」的唯一依据。
> **关键规则：不能因为某个大维度做过一次就打成「已覆盖」**——每个维度拆成子项，逐项写状态和最后轮次。
> 状态取值只有三种：`✅ 已验证`（有证据）/ `◐ 部分`（只做了部分子项）/ `⬜ 未覆盖`。
> **选向时看的是子项**：优先挑 `⬜` 和 `◐` 里最久没碰的那种，而不是看大维度。
> **重复检测**：即使某子项标 `✅`，也要写「最后轮次」；超过 6 轮没复测的，下轮应安排一次回归（防回归/防长期未测）。

| 维度 | 子项 | 状态 | 最后轮次 | 证据 / 备注 |
|---|---|---|---|---|
| A 功能正确性与边界 | 条目/分组 CRUD、回收站恢复 | ✅ | 第 46 轮 | 回归 16384 v1.17.52 r46-e2e 新建 56→编辑 r46u-ed/r46note-ed→TOTP 475977/084722→删除 55→回收站恢复 56（r46-14..23）；第 45 轮；第 38 轮 r38-e2e；密码修改历史 83172b9 第 28 轮 |
| A | 搜索排序、密码生成器 | ✅ | 第 28 轮 | 两端 PwGen 一致；笔记按标题排序 Android 用中文 Collator、笔记搜索 7 查询与扩展一致（NoteSearchSortTest）；中英混合 Collator 与 gen(0) 边界差异见未修候选（第 27/28 轮） |
| A | 自动填充匹配规则 | ✅ | 第 35 轮 | AutofillMatcher isJsBlank/jsTrim 对齐 JS trim（BOM/U+001C-1F，a8fab0c，v1.17.44）；16384 r35-json BOM 标题回退用户名/用户名副标题回退域名/仅 BOM 密码不可填充（r35-28/29）；AutofillLogicTest 31 项 + edge-cases 126；第 27 轮 tie-break/回退 |
| A | TOTP 生成与倒计时 | ✅ | 第 46 轮 | 回归 16384 v1.17.52：r46-e2e 详情 475977/084722 与扩展 totp.js 同窗口一致（r46-17/19）；第 45 轮 695037；第 37 轮 JsText；142 样本第 33 轮 |
| A | 导入导出（KDBX/JSON/CSV） | ✅ | 第 46 轮 | 16384 v1.17.52 导入 r46b-blank.kdbx→导出 12781B：BOM/NBSP-only 字段与 BOM-only 密码保留、空串删除（verify-r46b-blank.txt）；第 45 轮 60 items；第 40 轮 r40-json |
| A | Bitwarden 登录/两步验证/拉取/推送/退出 | ✅ | 第 40 轮 | BwImportFlowTest pushed field whitespace follows export rules（红 1→绿 11/11，f4d5dca v1.17.49）；pushed totp secret whitespace 314aa7b 第 38 轮；2FA 真机第 18 轮 |
| A | 安全体检各项判定 | ✅ | 第 34 轮 | isWeak 按 Unicode 码点+JS trim 空白对齐（9fbb941）；16384 导入 23 项弱密码 21 含 r34-ext-emojiweak（r34-11）；共享样本 29 条两端一致（edge-cases 121 + SecurityAuditTest） |
| A | 设置项生效与持久化 | ✅ | 第 36 轮 | 16384 v1.17.45：自动同步关→force-stop→重启解锁→仍关→恢复开（r36-20/22/23）；popup 设置项 33/33 第 21 轮 |
| B 畸形与恶意输入 | 畸形 JSON / Bitwarden 导入 | ✅ | 第 26 轮 | CSV 裸引号不吞行、裸 \r 归一、ISO 时间 24 条断言两端镜像（CrossEndCsvTest/InteropFolderTest + edge-cases 107）；fuzz 300 次、bw-malformed.json 第 2 轮 |
| B | Markdown/图片引用 O(n²) fuzz | ✅ | 第 3 轮 | 修前 7.3s/72s → 1~4ms |
| B | 损坏/截断 KDBX、KDF 极端值 | ✅ | 第 41 轮 | 16384 v1.17.49 导入 500B 截断样本 toast 报错不崩、条目仍 48（r41-13/14）；CorruptKdbxTest 全量 455；kdbx-roundtrip [9]；KDF 上限第 24 轮 |
| B | 压缩炸弹、重复 UUID、超长字符串 | ✅ | 第 18 轮 | 炸弹 200MB：扩展 10.4s/1102MB 不崩、Android OOM 修复（r18）；50MB 第 13 轮；重复 UUID 第 15 轮；超长第 12 轮 |
| B | emoji/零宽/RTL/组合字符 | ✅ | 第 34 轮 | audit-cases 新增 emoji-mixed-a/1、emoji-cjk 代理对弱密码判定两端一致（9fbb941/f0ec735）；unicode-cases.kdbx 跨端逐字符一致 第 9 轮 |
| B | 畸形 TOTP secret / base32 填充 | ✅ | 第 37 轮 | TotpJsWhitespaceTest 3 项（BOM 前导 otpauth/steam、secret NBSP/BOM、steam+NBSP label、NBSP-only；红 3→绿）+ edge-cases [6d] 8 项；totp-cases 126 条第 10 轮 |
| C | 慢 WebDAV 同步 × 清空本机数据 | ✅ | 第 45 轮 | 回归 service-worker 291 通过：[8.5] 同步中清空 [8.6] 配置/偏好×清空（ext-full-post-fix2.log / green-autolock-sw2.log）；6ec6cda 第 4 轮 |
| C | 配置/偏好保存 × 清空并发 | ✅ | 第 4 轮 | 6ec6cda |
| C | 解锁中重复提交、锁定/切换库 | ✅ | 第 45 轮 | 扩展自动锁定×在途慢同步/慢保存不复活会话 [8.10]（红 4→绿 291，d53cf3e）；16384 三连点第 43 轮；双击第 36 轮；编辑页双击保存第 28 轮 |
| C | 扩展重载/浏览器重启状态恢复 | ✅ | 第 46 轮 | 回归：service-worker 291 通过含 [8.8] 19 项（ext-baseline.log）；第 39 轮 280+browser-e2e 79、雨见热覆盖；[8.8] 第 19 轮 |
| C | Android 切后台被系统杀掉再回来 | ✅ | 第 46 轮 | 回归 16384 v1.17.52 force-stop 冷启动锁屏（r46-08）→解锁保留 53 项（r46-09）；第 45 轮 48 项；第 38 轮 41 项 |
| C | 双端同时改同一条目/分组 | ✅ | 第 40 轮 | 回归：MergeCrossEndTest/SyncConflictTest 随全量 455 通过；16384 文件导入同条目冲突按 updatedAt 取新双向（r40-12/15）；冲突副本 history 对齐 f81bc56 第 8 轮 |
| D 环境与异常 | WebDAV MOVE 不可用回退 | ✅ | 第 1 轮 | ext-v0.4.23 临时文件清理回归 |
| D | 未配置 WebDAV 点同步 | ✅ | 第 1 轮 | toast 不崩溃 |
| D | SAF 导出权限（0 字节） | ✅ | 第 5 轮 | MediaStore 兜底；KDBX 2861B / .pvault 3050B 实测 |
| D | 断网/弱网/超时/远端 5xx | ◐ | 第 44 轮 | 回归 16384 v1.17.50：mock503 测试连接 503「服务器错误（503）」→停 mock「网络异常」→root 删 dav_* 回本地模式 48 项（r44-22..26、logcat dav）；第 37 轮；写满未测 |
| D | 令牌过期、存储只读/写满 | ◐ | 第 35 轮 | 16384 v1.17.44：chmod 555 files→「本地保存失败 vault.bin.tmp EACCES」横幅（r35-31）→755 保存成功 vault.bin 13876B（r35-35）；BwTokenExpiryTest 441 全绿；写满未测（/data 余 116GB） |
| D | 系统时间跳变、跨时区 | ✅ | 第 41 轮 | 回归 16384 v1.17.49：输错 5 次冷却 30 秒→改时间 +1h 仍「请 14 秒后再试」不绕过→恢复 auto_time 到期解锁 48 项（r41-19..21）；第 33 轮 ±1h 不延长 |
| D | 输入法遮挡、软键盘切换 | ✅ | 第 42 轮 | 回归 16384 v1.17.50：搜狗键盘 mInputShown=true 解锁按钮上移 1046 可点解锁 48 项（r42-21..23）；第 32 轮；xime 全屏键盘回车解锁第 16 轮；仅模拟器两种输入法 |
| E 升级与迁移 | KDBX 3.1/4.0 旧库两端读取 | ✅ | 第 24 轮 | 回归：CrossEndInteropTest 全绿（421 项）+ 扩展 kdbx-roundtrip 88；cross-end 376 项第 4 轮 |
| E | 外部 KeePass 库 id 对齐 | ✅ | 第 4 轮 | 6ec6cda |
| E | 旧配置字段缺失默认值 | ✅ | 第 4 轮 | getConfig/getPrefs 核对 |
| E | 覆盖安装保留数据（install -r） | ✅ | 第 46 轮 | 回归 16384 v1.17.51/129→v1.17.52/130 install -r 保留 53 项（r46-08/09），导入后 55 项；第 45 轮 48 项；第 40 轮；第 38/37 轮 |
| E | 扩展目录原地热覆盖后状态不丢 | ✅ | 第 39 轮 | 雨见 0.4.43→0.4.44 覆盖 16 文件 cmp 一致（备份 0.4.43，exclude_matches/crx-shim/.crx_storage_patch 保留，runtime 0.4.44）；0.4.42→0.4.43 第 38 轮 |
| E | 卸载重装清数据后首启 | ✅ | 第 20 轮 | 16384 uninstall+install v1.17.24→首启解锁页→创建新库 pv-test-2026→空库首页→建 mig24（r20-ui-01/02）；v1.17.30 第 14 轮 |
| E | 降级安装行为 | ✅ | 第 19 轮 | 16384 install -d v1.17.34→v1.17.33 保留 3 项数据解锁正常、升回 1.17.34（r19-ui-03/04、downgrade-install.txt） |
| E | 旧版数据目录多版本连续升级 | ✅ | 第 20 轮 | 16384 卸载重装 v1.17.24→建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步解锁 1 项 fatal 0（r20-v117*-home.xml） |
| F 安全与隐私 | 清空数据后会话不复活 | ✅ | 第 2 轮 | service-worker 216 项并发清空用例 |
| F | 剪贴板定时清除 | ✅ | 第 19 轮 | v1.17.36：force-stop 后回前台按 clip_pending_until 兜底（无焦点保留记录、解锁重试），16384 重启粘贴为空（r19-ui-18）；AlarmManager 第 9 轮 |
| F | 切后台/锁屏自动锁定 | ✅ | 第 33 轮 | 回归：16384 v1.17.42 自动锁定 1 分钟→后台 81s 回前台锁屏页（r33-73/74）；第 6 轮 70s |
| F | 锁定后自动填充立即失效 | ✅ | 第 34 轮 | 16384 force-stop 后 Chromium 点密码框仅「解锁 PassVault」候选+locked fill 日志，点击进解锁页非填充（r34-32/33）；fill-e2e 第 10 轮 |
| F | 日志/崩溃不吐明文密钥 | ✅ | 第 5 轮 | AppLog 调用点扫描无明文密钥 |
| F | 导出文件权限与落盘位置 | ◐ | 第 46 轮 | 16384 v1.17.52 导出 KDBX 4 个文件 12477/12509/12781/13021B 均 rwxrwxrwx、SAF 目标 0B；第 40 轮 JSON 20899B；第 36 轮；权限位不可深测 |
| F | FLAG_SECURE 生效 | ✅ | 第 5 轮 | MainActivity/两个 Activity 按 blockCapture 设置 |
| F | 内存残留密钥、TOTP 窗口容错 | ◐ | 第 46 轮 | TOTP 同窗口一致 r46-17/19（475977/084722）；BwImport copyOfRange/stretchKey/masterKey 清零 7dc3757 第 45 轮（BwImportKeyZeroizeTest 2 项）；concatToString/String 残留不可清零第 33 轮 |
| F | 解锁会话持久化副本安全（加密/清除） | ✅ | 第 7 轮 | [8.8]：副本加密不含明文、锁定/超时/清空/关闭均清除、损坏不崩溃 |
| G | 导出→导入→再导出字段一致 | ✅ | 第 45 轮 | 扩展 0.4.46 导出 KDBX 3 条（TOTP/附件/emoji）→16384 v1.17.51 导入 51 项→再导出 12141B 60 items：fieldsSame/timeSame true、附件 sha256 1754f34b 一致（verify-r45-g.txt）；JSON 第 40 轮 |
| G | 畸形数据两端解析一致 | ✅ | 第 41 轮 | 16384 v1.17.49 导入 dup-uuid.kdbx 48 项：重复 B id 原值#2 与扩展 decode 一致、字段 ua/pa ub/pb（verify-r41-dup.txt）；损坏样本报错不崩；CrossEndDupUuidTest 全量 455 |
| G | 两端同时改不同条目后合并 | ✅ | 第 44 轮 | 16384 v1.17.50：本地改 r40-e2e 备注 r44-local-a + 扩展 0.4.45 改 r40-bom-notes 备注 r44-ext-b→导入合并 56 items 各取所改、仅 2 条变化（verify-r44-merge.txt、r44-13/15）；第 39 轮 r38-e2e/-a39；MergeCrossEndTest 第 35 轮 |
| G | 两端同时改同一条目冲突处理 | ✅ | 第 40 轮 | 16384 v1.17.48 文件导入按 updatedAt 取新双向：远端新胜 ext-g40-newer（r40-12）、远端旧本地胜（r40-15）；有 base 冲突副本 MergeCrossEndTest 全量 455；样本 f81bc56 第 8 轮 |
| G | 字节级往返 + 保存-重开-再保存幂等 | ✅ | 第 46 轮 | 16384 v1.17.52：r46b 导出 12781B decode BOM/NBSP-only 字段与 BOM-only 密码保留、encode 幂等 blankOk=true（verify-r46b-blank.txt）；修前 12477B 丢失（verify-r46-pre.txt）；第 43 轮 11229B；第 39 轮；第 38 轮零时间 0 |
| G | .pvault 扩展↔Android 解密往返 | ✅ | 第 42 轮 | 16384 v1.17.49→v1.17.50：.pvault 18237B 56 items 扩展 pvlt.decrypt 一致；修 BOM 后导入再导出 18231B r35-json-bomuser 用户名→"" 与扩展一致（verify-r42-pvault-final.txt）；第 36 轮 44 items；第 21 轮 761B |
| H 规模与性能 | 2000 条库两端性能基准 | ✅ | 第 3 轮 | 见性能基线 |
| H | 批量导入 500 条、大附件 | ✅ | 第 19 轮 | 12MB 附件跨端往返 sha256 704821f4 一致（att-ext/att-verify.txt）；500 条批量导入第 13 轮（BulkImportTest） |
| H | APK 冷启动、常驻内存峰值 | ✅ | 第 13 轮 | 16384 冷启动 1220ms、PSS 68.7MB（device-evidence.txt） |
| H | UI 卡顿（jank）观察 | ✅ | 第 19 轮 | 16384 gfxinfo 137 帧 janky 6(4.38%)、50th 5ms/90th 17ms/95th 34ms/99th 450ms（gfxinfo.txt） |
| I 兼容性与手工 | Android 自动填充服务识别 | ✅ | 第 1 轮 | dumpsys autofill |
| I | 真实 Edge/Chrome/雨见自动填充（iframe/多表单/动态渲染） | ◐ | 第 44 轮 | 回归 fill-e2e Edge headless 真实扩展 0.4.45 13/13（同源 iframe/多表单隔离/动态渲染/强密码生成/锁定拒绝/浮层已锁定，fill-e2e-r44.log）；第 31 轮 0.4.39；Chrome/雨见真机未点测 |
| I | 保存提示条、密码生成器插入 | ✅ | 第 10 轮 | fill-e2e iframe 内提交保存提示、动态表单生成 16 位强密码同步确认框；browser-e2e [5b] |
| I | 深色模式、字体放大、TalkBack | ◐ | 第 41 轮 | 回归 16384 v1.17.49：night yes + font_scale 1.5 锁屏/首页 48 项/设置文本完整无 FATAL（r41-22..24）→恢复 night no/1.0（r41-25）；扩展深色 f0ec735 第 34 轮；TalkBack 无设备 |
| I | 横竖屏/分屏/小窗、不同 DPI | ◐ | 第 42 轮 | 回归 16384 v1.17.49：横屏 1600x900 + wm density 420 渲染正常无 FATAL（r42-10/11），已恢复 320/0；第 35 轮 r35-36..38；分屏 blocked 第 21 轮；多 DPI 第 20 轮 |
| I | 真实 Chrome/短信/微信触发自动填充 | ◐ | 第 43 轮 | 回归 16384 v1.17.50 Chromium：登录页点密码框→选择 PassVault 密码→picker 搜索 r40-e2e→填充 username r40u/密码掩码/otp 111370（r43-30..34）；第 37 轮 r37-bom-otp；短信/微信缺 App |
| I | 低 API 级别模拟器抽查 | ⬜ | — | 第 26 轮 blocked：本机仅 MuMu Android 15（无低 API 模拟器） |
| J 发布产物验收 | zip/apk digest + 签名 + 版本号 | ✅ | 第 46 轮 | APK 10443251B 5d338807… digest 一致、签名 a071dacd…、16384 v1.17.52/130；release 53012326156 ✓；ext zip 248194B d2d3ae5d… CI 重建、ext CI 53006028034 ✓ 第 45 轮 |
| J | 解压清单无多余文件、雨见目录与 dist 字节一致 | ✅ | 第 45 轮 | ext-v0.4.46 zip 17 文件解压覆盖雨见 16 文件 cmp 一致（manifest 仅多 exclude_matches，runtime 0.4.46，crx-shim/.crx_storage_patch 保留；备份 0.4.45） |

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
| Android 单测 | 459 | 2027-01-01 | v1.17.52 / versionCode 130（1dfe240 +1，7291e30 修正 InteropJsWhitespaceTest 断言） |
| 浏览器扩展 | 957（9 套件：fields 80 / vault-ops 137 / favicon 35 / update 32 / kdbx-roundtrip 107 / webdav 56 / edge-cases 140 / service-worker 291 / browser-e2e 79） | 2027-01-01 | ext-v0.4.46（service-worker +11 [8.10] 自动锁定并发） |

## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2027-01-01 | 1dfe240+7291e30(A) | v1.17.52 | release 53012326156 ✓ | APK 10443251B 5d338807… 一致、签名 a071dacd…、16384 v1.17.52/130 install -r 保留 53 项、G r46b 字段保留 blankOk=true、e2e r46-e2e、logcat 0 FATAL |
| 2027-01-01 | d53cf3e(E)+7dc3757(A) | ext-v0.4.46 / v1.17.51 | ext 53006028034 ✓ / release 53006398709 ✓ | ext zip 248194B f82bdc7e… 一致、雨见 0.4.46 16 文件 cmp 一致（备份 0.4.45）；APK 10443251B a4b92416… 一致、签名 a071dacd…、16384 v1.17.51/129 install -r 保留 48 项、e2e r45-e2e、G 60 items gOk=true、logcat 0 FATAL |
| 2026-12-31 | d8b99bc(E) | ext-v0.4.45 | ext 52998394269 ✓ | ext zip 248032B f11f5c72… 一致、16 文件、雨见 0.4.45 16 文件 cmp 一致（备份 0.4.44）；16384 v1.17.50 G 往返 fieldsSame=true（r35-json-bompw 密码 len 1）、C 三连点解锁 48 项、I Chrome 填充 r40u/••••••••/111370；logcat 0 FATAL |
| 2026-12-31 | 544de44(A) | v1.17.50 | release 52993892910 ✓ | APK 10443251B 579a4efc… 一致、签名 a071dacd…；16384 v1.17.50/128：install -r 保留 48 项、搜狗键盘解锁、导入 .pvault 再导出 18231B BOM 已清（r35-json-bomuser 用户名 ""）；扩展 zip 247975B 75b43e7d…；logcat 0 FATAL |


> 更早记录见 `docs/ledger-archive/2026-Q4.md`（第 1–8 轮覆盖记录、第 1–17 轮已排查无问题已归档）。
