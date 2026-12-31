# PassVault 测试台账

更新时间：2027-01-01 03:56 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 40KB / 400 行**：超过就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账只保留最近 20 轮 / 30 条。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2027-01-01 03:32–03:56 | 第 49 轮 | 按第 48 轮建议：A 自动填充匹配对齐 WHATWG（7be2e62 v1.17.55：全角句号/反斜杠/协议相对/非法端口/百分号编码/forbidden host/tab 换行/isIpv4 ASCII，共享向量 81 项）；G 导出→导入→再导出 69 items gOk=true；C 三连点；I Edge 13/13+Chrome 096809；超期 B/F/E/G；J 产物 | 修 1（v1.17.55）；round-20270101-0332/ |
| 2027-01-01 02:51–03:35 | 第 48 轮 | 按第 47 轮建议：A 同步投影对齐 decode/encode（0534ee2 v1.17.54）；G 两端改不同条目合并 mergeOk=true+扩展向量 17/17；D 503/停 mock/回本地；I 横屏/DPI420+Chrome 填充；超期回归 E 旧库/A 搜索生成器/F 剪贴板/H 基准；A r48-e2e；J 产物 | 修 1（v1.17.54）；round-20270101-0400/ |
| 2027-01-01 02:21–03:50 | 第 47 轮 | 按第 46 轮建议+清遗留：A Bitwarden 推送保留 folderId（bwFolderId 记账，BwImport/BwMerge/Interop+扩展 interop 排除，ext-v0.4.47+v1.17.53）；G 同条目冲突回归（MergeCrossEndTest 17 组全量 461、两端 mergeVaults 核对）；D 存储只读（555→755）；I 深色+字体 1.5；E install -r 56 项；J 产物 | 修 1（两端发版）；round-20270101-0221/ |
| 2027-01-01 01:46–02:10 | 第 46 轮 | G/F/C/A/E/J（按第 45 轮建议）：G 字节级往返+BOM/NBSP-only 字段跨端一致（修正 1dfe240：decode 只删空串、encode extra 只跳空串、totpSecret JsText 判空，7291e30 v1.17.52）；C 扩展重载/冷启动回归；F 导出落盘 rwxrwxrwx；A r46-e2e；E install -r；J 产物 | 修 1（v1.17.52）；round-20270101-0146/ |
| 2027-01-01 01:00–01:40 | 第 45 轮 | G/F/C/A/E/J（按第 44 轮建议）：G 导出→导入→再导出（扩展 KDBX 3 条含 TOTP/附件/emoji→导入 51 项→再导出 60 items，字段/时间戳/附件哈希一致）；F BwImport 密钥副本清零（7dc3757）；C 慢同步×清空回归+扩展自动锁定×在途慢同步不复活（d53cf3e）；A r45-e2e；E install -r；J 产物验收 | 修 2（ext-v0.4.46/v1.17.51）；round-20270101-0100/ |
| 2027-01-01 00:44–01:00 | 第 44 轮 | G/D/I（回归轮，无新 bug 不发版）：G 两端同时改不同条目合并（第 39 轮回归）：16384 v1.17.50 本地改 r40-e2e 备注 r44-local-a + 扩展 0.4.45 改 r40-bom-notes 备注 r44-ext-b→导入合并 56 items 各取所改（仅 2 条变化）；D 断网/5xx（第 37 轮回归）：mock503→503→停 mock 网络错误→清 dav_ 回本地模式；I Edge 自动填充（第 31 轮回归）：fill-e2e 0.4.45 13/13 |
| 2027-01-01 00:13–00:40 | 第 43 轮 | G/C/I：G 字节级往返（第 39 轮回归）：v1.17.50 导出 KDBX 56 items→扩展 decode 发现 ProtectedValue 前导 BOM 被剥→修 kdbx.js text() 用 getBinary+ignoreBOM（红 1→绿 946）；encode 幂等、导回再导出 fieldsSame=true。C 解锁三连点（第 36 轮回归）。I Chrome 填充 r40u/111370（第 37 轮回归） |
| 2026-12-31 23:42–00:12 | 第 42 轮 | G .pvault 扩展↔Android 解密往返（第 36 轮回归）：18237B 56 items 扩展解密一致+修 BOM trim 跨端差异（红→绿 456/942）；D 搜狗键盘解锁；I 横屏+DPI 420 |
| 2026-12-31 23:12–23:22 | 第 41 轮 | G/D/I（回归轮，无新 bug 不发版）：G 畸形数据两端解析一致（16384 导入 dup-uuid.kdbx 48 项→重复 B id #2 与扩展一致；500B 截断样本导入报错不崩）；D 系统时间跳变（输错 5 次冷却 30 秒→改时间 +1h 仍「请 14 秒后再试」→恢复自动时间解锁 48 项）；I 深色+字体 1.5 文本完整无 FATAL | 无发版；扩展 942/Android 455；round-20261231-2312/ |

## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| 自动填充 normalizeDomain 两端不一致：例子。测试→null、example.com\path 含\、//example.com→null、:abc 取主机、%6d 未解码、空格 host 原文、tab/换行；isIpv4 认 Unicode | 手工解析未按 WHATWG；补 scheme/特殊 scheme 反斜杠/前导 ///端口/percentDecode/forbidden/IDN 去尾点 www 含点；isIpv4 改 ASCII；共享向量 match-cases 64+17，红 1→绿、edge 142→224 | 7be2e62 | v1.17.55 |
| 同步比较投影口径与 KDBX decode/encode 不一致：两端 updatedAt 相同（同毫秒收敛/导入）且本地多 NBSP-only/纯空白字段时 needPut=false 不上传→下次同步取回远端丢字段；BOM-only totpSecret 反致重传 | App.comparableItems 用 Kotlin isNotBlank（NBSP/空格算空白、BOM 不算）；改 isNotEmpty + totpSecret JsText.isBlank；AppSyncTest 3 项红 2→绿 464 | 0534ee2 | v1.17.54 |
| 扩展 interop 导出 Bitwarden JSON/CSV 缺 bwFolderId 排除：Android 记账字段会被当业务自定义字段带出 | interop.js BW_MAPPED_FIELDS 加 bwFolderId（edge-cases [6c] +2 断言，红 2→绿 142） | f7d3857 | ext-v0.4.47 |
| Bitwarden 推送恒写 folderId:null：PUT 修改已关联条目会清掉远端文件夹（第 30 轮遗留候选） | 拉取 buildItem 存 fields["bwFolderId"]；buildCipherJson 带回（只收字母数字/-/_）；BwMerge.BOOKKEEPING 加 bwFolderId；Interop/扩展 BW_MAPPED_FIELDS 排除 | 35735ff | v1.17.53 |
| **1dfe240 方向错**：decode 用 JsText.isBlank 删 BOM/NBSP-only 字段（BOM-only 密码丢），扩展只删空串、[15] 断言保留；encode extra isNotBlank 丢 NBSP-only、totpSecret 判空与扩展 trim 反 | decode 改 isNullOrEmpty/isNotEmpty；encode extra isNotEmpty、totpSecret !JsText.isBlank；测试改 MatchesExtensionDecode；红1→绿459 | 7291e30 | v1.17.52 |
| **KDBX 解码空字段清理两端口径不一致**：`KdbxVault` 用 `isNullOrBlank` 会删掉 BOM/NBSP-only 字段，扩展 `kdbx.js` decode 只删 null/空串（非空全空白**保留**） | 对齐扩展改 `isNullOrEmpty()`（7291e30）；测试断言 BOM/NBSP-only 保留、空串删除。⚠️ 早期 `1dfe240` 曾误改 `JsText.isBlank`（方向错），已被 7291e30 纠正 | 7291e30 | v1.17.52 |
| 扩展自动锁定（maybeAutoLock 不在写锁内）× 在途慢同步/慢保存：pv:status 已返回已锁定，同步/保存完成后旧会话又被写回（pvSession/pvSessionMeta/pvSessionPersist 复活，重启也能解锁） | setSession 写回无会话代数校验；新增 sessionEpoch + setSessionChecked（sync/saveLogin/mutate/changePassword） | d53cf3e | ext-v0.4.46 |
| Android BwImport 用 copyOfRange 拆 64B 用户密钥为 32B enc/mac 临时副本后未清零（pushNew/updateCiphers/mapSync/条目密钥/unwrapUserKey stretchKey/loginPull masterKey），明文密钥驻留堆 | 无清零路径；新增 withUserKeyParts（finally fill(0)），mapSync 条目密钥拆完清零 | 7dc3757 | v1.17.51 |

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2027-01-01 | G 往返+C 三连点+I Edge/Chrome+F 自动锁定+E 卸载重装+B/G 畸形 | 16384 v1.17.55/133：扩展 3 条→导入 69 items→导出 13629B gOk=true；三连点解锁 59 项；fill-e2e 0.4.47 13/13、Chrome 096809；lock_min=1 后台 81s 锁屏；卸载重装建库 0→导入备份 59 项；500B 截断样本报错不崩；0 FATAL | round-20270101-0332/ |
| 2027-01-01 | G 合并+D 5xx+I 横屏/DPI+Chrome 填充+E 旧库+A 搜索/生成器+F 剪贴板+H 性能+A e2e | 16384 v1.17.53→54：G mergeOk=true（仅 2 条变）；扩展向量 17/17；503→停 mock→本地 56 项；density 420 正常 0 FATAL；Chrome 填充 589262；旧库 3.1/4.0/ext 一致；剪贴板 47s 清空；bench encode 340.5ms/冷启动 340ms；r48-e2e e2eOk=true | round-20270101-0400/ |
| 2027-01-01 | G 同条目冲突+D 存储只读+I 深色/字体+E 覆盖安装 | 16384：MergeCrossEndTest 17 组全量 461 通过、两端 mergeVaults 同条目冲突核对一致；chmod 555 保存→logcat「本地缓存写入失败 vault.bin.tmp EACCES」vault.bin 未变→755 再存 21713B（r47-09/10）；night yes+font 1.5 锁屏/首页 56 项完整（r47-11/12）；install -r 保留 56 项；0 FATAL | round-20270101-0221/ |
| 2027-01-01 | G BOM/NBSP 往返+C 重载+A e2e+F 导出 | 16384：修前 12477B 丢 password/nbsp（verify-r46-pre.txt）→修后 r46b 12781B password=NBSP/bomField=BOM/nbspField=NBSP、blankOk=true（verify-r46b-blank.txt）；r46-e2e 56→55→56、TOTP 475977/084722；sw 291 含 [8.8]；logcat 0 FATAL | round-20270101-0146/ |
| 2027-01-01 | G 导出→导入→再导出+F 密钥清零+C 慢同步×清空回归+A 端到端 | 16384 v1.17.51：扩展 KDBX 3 条→导入 51 项→导出 12141B 60 items，fieldsSame/timeSame/附件 sha256 1754f34b 一致（verify-r45-g.txt）；r45-e2e 49→48→恢复 49；[8.5][8.6] 291 通过；logcat 0 FATAL | round-20270101-0100/ |
| 2027-01-01 | **跨端耦合审计（人工）** | 扫描两端共享语义实现：`Interop.kt` 全走 JsText(33处)、`Totp.kt` 全走 JsText(6处)；发现并修复 `KdbxVault.kt:479` 漏用 JsText（见已修问题）。其余 120 处原生 `trim()/isNullOrBlank()` 经逐一核对均为**单端内部判空**（bwId/BW_DIRTY 等仅 Android 使用的字段、包名/输入类型解析、UI 查询串），不参与跨端数据契约 | 全仓 grep 分类核对 + 全量 459 项 0 失败；结论写入台账 |
| 2027-01-01 | G 合并+D 断网/5xx+I Edge 自动填充 | 16384 v1.17.50：合并仅 r40-e2e/r40-bom-notes 变化 fieldsSame（verify-r44-merge.txt）；dav 日志 503→网络异常（r44-24/25），dav_ 已清回本地模式 48 项（r44-26）；fill-e2e 0.4.45 13/13（fill-e2e-r44.log）；logcat 0 FATAL | round-20270101-0044/ |
## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
| 2026-12-31 | BwImport.buildCipherJson 其他字段空白口径仍用 Kotlin：enc2 isNotBlank、title.ifBlank、entry.key 判空与导出 isNotEmpty 口径不同（BOM/U+001C 边界） | 推送 BOM-only 用户名/标题等字段观察生成 JSON | 已修（v1.17.49，f4d5dca）：buildCipherJson enc2/ifBlank/entries filter + mapSync 改 JsText（第 40 轮） |
| 2026-12-31 | BwImport 4 处 userKey.copyOfRange 临时 32B 密钥副本（pushNew/delete/restore/mapSync/unwrapUserKey）未 fill(0) 清零，GC 前驻留堆 | BwImport.kt:100/101/185/186/264/265/304/305 | 已修（v1.17.51，7dc3757）：withUserKeyParts 清零 + mapSync 条目密钥/stretchKey/masterKey 清零；BwImportKeyZeroizeTest 2 项 |
| 2026-12-31 | Android 推送 Bitwarden 的 buildCipherJson 恒写 folderId:null：更新带文件夹的条目（PUT）会清掉远端文件夹，本地 tags 仍在 | 推送带 tags 条目后 mapSync 回来 tags 为空 | 已修（v1.17.53，35735ff；扩展排除 f7d3857 ext-v0.4.47）：拉取存 fields["bwFolderId"]、buildCipherJson 带回、BwMerge.BOOKKEEPING/Interop/扩展排除（第 47 轮） |
| 2026-12-31 | 密码生成器边界 gen(0)：扩展回退 16 位（有测试断言），Android coerceIn(1,256) 得 1 位（UI 滑块 6..64 不可达，仅纯函数边界） | node -e "require('./src/lib/pwgen.js').gen(0).length" vs PwGen.gen(0, Opt()).length | 未修（P2，最早可修轮次第 50 轮；UI 不可达，低优先；第 28 轮对比发现） |
| 2026-12-31 | 密码/笔记「按名称」排序中英混合标题两端不一致：Java Collator(Locale.CHINA) 拉丁在前，扩展 Intl.Collator('zh-CN') 中文在前（纯中文/纯英文一致） | node collprobe2.cjs / java CollProbe2.cpp | 未修（P1，最早可修轮次第 50 轮）：平台 Collator 实现差异，需统一自实现排序键；第 27 轮发现 |
| 2026-12-31 | Android 设置→同步与自动锁定无「清除 WebDAV 配置」入口：配置过 WebDAV 后无法回纯本地模式（只能改地址或清空数据） | 设置里保存任意 http://127.0.0.1 地址后想恢复本地模式 | 未修（P2，最早可修轮次第 50 轮；UX 缺口，第 22 轮发现；第 34 轮 root 删 pv_prefs dav_url 恢复本地模式） |
| 2026-12-31 | Android 大库编码/导出 OOM 未防护：encode 路径未包 OOM（导入已修） | 库中导入超长备注后导出 KDBX | 未修（P2，最早可修轮次第 50 轮；第 19 轮评估：200MB 导入已被拒，难复现，暂不修） |
| 2026-12-31 | Android（kotpass 0.13.0）解析/写入 KDBX 时 trim 文本节点首尾空白：Notes 末尾换行经 Android 打开保存即丢失（"abc
"→"abc"），扩展保留→跨端不一致 | gen-long-cases.mjs 原始样本 notes 末尾换行期望 693000 实得 692999 | 已关闭（已知限制，第 49 轮评估写 RELEASE_NOTES；kotpass 0.13.0 最新无修复） |
| 2026-12-30 | Android 剪贴板定时清除靠主线程 Handler.postDelayed：复制密码后进程被杀/设备休眠时 45 秒清除不执行（剪贴板保留明文） | 复制密码后杀进程等 45 秒看剪贴板 | 已修（v1.17.29，e6266a3）：AlarmManager setAndAllowWhileIdle + ClipboardClearReceiver；16384 am kill 46s 后剪贴板已清 |
| 2026-12-30 | Android 设置里强行停止（am force-stop）后系统取消应用 alarm 与广播，剪贴板兜底清除不触发（Android stopped state 机制） | 复制→force-stop→等 45s 剪贴板仍在 | 已修（v1.17.36，67edd98）：Prefs.clip_pending_until + pendingDecision（无焦点保留记录）+ 延迟/解锁重试；16384 force-stop 47s 后重启粘贴为空 |
| 2026-12-30 | 扩展 `pv:config-save`（切换/修改 WebDAV 配置）不在写锁里，与在途同步/解锁并发时可能以旧配置写回 | 慢 WebDAV 下改配置并同步 | 已修（ext-v0.4.26，6ec6cda）：本地写 handler 全进写锁，并发清空不残留 pvConfig/pvPrefs |
| 2026-12-30 | Android 解锁失败冷却用墙钟 `Prefs.unlockUntil`，改系统时间可绕过或延长 | 解锁页多次输错后改系统时间 | 已修（v1.17.28，1db20e0）：单调时钟 + 旧墙钟值迁移；16384 实测改时间 ±1h 不绕过/不延长 |
| 2026-12-31 | Android KDBX 导入经 kotpass trim 把 NBSP 标题变空→「未命名」、NBSP 用户名变空（扩展保留 NBSP） | ext-r35.kdbx 导入 16384 后 picker 显示 未命名/r35nbspu；verify-android-export-r35.txt knownDiffs | 已关闭（已知限制，同 kotpass trim 类，第 49 轮评估写 RELEASE_NOTES） |
| 2026-12-31 | Totp.normalizeSecret 仍用 Kotlin trim：BOM 前导 otpauth 不识别、U+001C 前导被 trim（JSON 导入 SEP-only totp Android 丢 totpSecret 扩展保留） | Interop 的 totp 判定已走 JsText，但 normalizeSecret 内部 raw.trim()/\s+ 未对齐 JS trim | 已修（v1.17.46，3c7443c）：Totp/KdbxVault 改走 JsText（第 37 轮） |
| 2026-12-31 | 导入后 sanitizeInPlace→sanitizeXmlText 删 C0 控制字符（U+001C 等）：SEP 标题/字段值变空串，扩展保留 SEP；Android 导出空名条目扩展导入跳过 | r36-json.json SEP 条目导出 name=""、ext import skipped（verify-r36-export.txt knownDiffs） | 未修（P2，最早可修轮次第 50 轮）：XML 1.0 设计（ControlCharTest），跨端差异记录 |
| 2026-12-31 | BwImport 推送 Bitwarden 的 totpSecret 判空仍用 Kotlin isNotBlank：BOM-only totpSecret 经 totpToOtpauth 生成空密钥 otpauth://totp/<title>?secret= | BwImport.kt:225 totpSecret?.takeIf { it.isNotBlank() } | 已修（v1.17.47，314aa7b）：改 JsText.isBlank（第 38 轮） |

## 下轮建议（每轮开场必看，最新的在最上面）
> 每轮结束把「下轮建议主攻维度 + 具体候选」写在这里，并删掉上一轮那行（只保留最近 1~2 条建议，避免堆积）。
> **开场第 1 步除了读台账，必须读这一节并优先按它执行**；如果本轮换了方向，要在覆盖记录里写明原因。
| 轮次 | 建议主攻 | 具体候选 / 理由 |
|---|---|---|
| 第 49 轮 → 第 50 轮 | 必选 G×1 + C/D×1 + 回归超 6 轮子项 | 候选：G .pvault 往返（第 42 轮）、G 两端改不同条目合并（第 44 轮）、D 令牌过期/存储只读（第 47 轮）、C 解锁重复提交（第 45 轮）；回归超期：A 设置项生效（第 36 轮）、A 安全体检（第 34 轮）、D 系统时间跳变（第 41 轮）、F 锁定后自动填充立即失效（第 34 轮）、H 批量导入 500 条/大附件（第 19 轮）、H UI jank（第 19 轮）、I 保存提示条/密码生成器插入（第 10 轮） |
| 第 49 轮 → 第 50 轮 | 自选 ◐ 最久未碰 | F 内存残留/TOTP 窗口（◐ 第 46 轮）、F 导出文件权限（◐ 第 46 轮）、D 令牌过期/存储只读（◐ 第 47 轮）、I 深色/字体（◐ 第 47 轮）、D 断网/弱网/写满（◐ 第 48 轮）、I 横竖屏/DPI（◐ 第 48 轮）；⬜ 低 API 模拟器（blocked：本机仅 MuMu Android 15） |

## 索引（子项级覆盖地图；永不归档）
> 这张表**永不归档**，是判断「哪些做过、哪些没做」的唯一依据。
> **关键规则：不能因为某个大维度做过一次就打成「已覆盖」**——每个维度拆成子项，逐项写状态和最后轮次。
> 状态取值只有三种：`✅ 已验证`（有证据）/ `◐ 部分`（只做了部分子项）/ `⬜ 未覆盖`。
> **选向时看的是子项**：优先挑 `⬜` 和 `◐` 里最久没碰的那种，而不是看大维度。
> **重复检测**：即使某子项标 `✅`，也要写「最后轮次」；超过 6 轮没复测的，下轮应安排一次回归（防回归/防长期未测）。

| 维度 | 子项 | 状态 | 最后轮次 | 证据 / 备注 |
|---|---|---|---|---|
| A 功能正确性与边界 | 条目/分组 CRUD、回收站恢复 | ✅ | 第 48 轮 | 回归 16384 v1.17.54 r48-e2e 新建 57→编辑 r48u-ed/r48note-ed→TOTP 462891/711743→删除 56→回收站恢复 57→导出 66 items e2eOk=true（verify-r48-e2e.txt）；第 46/45/38 轮 |
| A | 搜索排序、密码生成器 | ✅ | 第 48 轮 | 回归：扩展 pwgen 长度/字符集/易混/上下限 + match.search（标题/用户名/tag/排除 note/空查询 updatedAt 倒序）ALL OK（r48-oldlib-pwgen-search.txt）；Android PasswordSortTest/NoteSearchSortTest 随全量 464；中英 Collator/gen(0) 见未修候选 |
| A | 自动填充匹配规则 | ✅ | 第 49 轮 | normalizeDomain/isIpv4 对齐 WHATWG/扩展（7be2e62 v1.17.55）：全角句号/反斜杠/协议相对/非法端口/百分号编码/forbidden host/tab 换行/isIpv4 ASCII；共享向量 interop/match-cases.json 64+17 条（AutofillLogicTest + edge-cases 224）；16384 Chrome 填充 r40u/••••••••/096809 一致；第 35 轮 isJsBlank/jsTrim |
| A | TOTP 生成与倒计时 | ✅ | 第 48 轮 | 回归 16384 v1.17.54：r48-e2e 详情 462891/711743 与扩展 totp.js 同窗口一致（r48-64/67）；r40-e2e Chrome 填充 589262 一致；第 46/45 轮；142 样本第 33 轮 |
| A | 导入导出（KDBX/JSON/CSV） | ✅ | 第 48 轮 | 回归 16384 v1.17.54：r48-e2e 导出 13277B 66 items（pw 57/note 9）r48-e2e 字段 username=r48u-ed/password=r48p2026/totp/notes 一致（verify-r48-e2e.txt）；G 合并导出 13053B；第 46/45/40 轮 |
| A | Bitwarden 登录/两步验证/拉取/推送/退出 | ✅ | 第 47 轮 | folderId 保留：拉取存 bwFolderId、buildCipherJson 带回、Interop/扩展排除（BwImportFlowTest 3 项+InteropEmptyFieldsTest 1 项红 4→绿 461，35735ff v1.17.53 / f7d3857 ext-v0.4.47）；空白口径第 40 轮；2FA 真机第 18 轮 |
| A | 安全体检各项判定 | ✅ | 第 34 轮 | isWeak 按 Unicode 码点+JS trim 空白对齐（9fbb941）；16384 导入 23 项弱密码 21 含 r34-ext-emojiweak（r34-11）；共享样本 29 条两端一致（edge-cases 121 + SecurityAuditTest） |
| A | 设置项生效与持久化 | ✅ | 第 36 轮 | 16384 v1.17.45：自动同步关→force-stop→重启解锁→仍关→恢复开（r36-20/22/23）；popup 设置项 33/33 第 21 轮 |
| B 畸形与恶意输入 | 畸形 JSON / Bitwarden 导入 | ✅ | 第 49 轮 | 回归：全量 465 绿含 CrossEndCsvTest/InteropFolderTest（CSV 裸引号/裸 \r/ISO 24 条两端镜像）+ edge-cases 224 fuzz 300；16384 500B 截断 KDBX 导入 toast 报错不崩 59 项不变；bw-malformed.json 第 2 轮 |
| B | Markdown/图片引用 O(n²) fuzz | ✅ | 第 3 轮 | 修前 7.3s/72s → 1~4ms |
| B | 损坏/截断 KDBX、KDF 极端值 | ✅ | 第 41 轮 | 16384 v1.17.49 导入 500B 截断样本 toast 报错不崩、条目仍 48（r41-13/14）；CorruptKdbxTest 全量 455；kdbx-roundtrip [9]；KDF 上限第 24 轮 |
| B | 压缩炸弹、重复 UUID、超长字符串 | ✅ | 第 18 轮 | 炸弹 200MB：扩展 10.4s/1102MB 不崩、Android OOM 修复（r18）；50MB 第 13 轮；重复 UUID 第 15 轮；超长第 12 轮 |
| B | emoji/零宽/RTL/组合字符 | ✅ | 第 34 轮 | audit-cases 新增 emoji-mixed-a/1、emoji-cjk 代理对弱密码判定两端一致（9fbb941/f0ec735）；unicode-cases.kdbx 跨端逐字符一致 第 9 轮 |
| B | 畸形 TOTP secret / base32 填充 | ✅ | 第 37 轮 | TotpJsWhitespaceTest 3 项（BOM 前导 otpauth/steam、secret NBSP/BOM、steam+NBSP label、NBSP-only；红 3→绿）+ edge-cases [6d] 8 项；totp-cases 126 条第 10 轮 |
| C | 慢 WebDAV 同步 × 清空本机数据 | ✅ | 第 45 轮 | 回归 service-worker 291 通过：[8.5] 同步中清空 [8.6] 配置/偏好×清空（ext-full-post-fix2.log / green-autolock-sw2.log）；6ec6cda 第 4 轮 |
| C | 配置/偏好保存 × 清空并发 | ✅ | 第 4 轮 | 6ec6cda |
| C | 解锁中重复提交、锁定/切换库 | ✅ | 第 49 轮 | 回归 16384 v1.17.55：解锁页三连点解锁仅进一次首页 59 项、logcat 0 FATAL（r49-15）；扩展自动锁定×慢同步 [8.10] d53cf3e 第 45 轮；三连点第 43 轮 |
| C | 扩展重载/浏览器重启状态恢复 | ✅ | 第 46 轮 | 回归：service-worker 291 通过含 [8.8] 19 项（ext-baseline.log）；第 39 轮 280+browser-e2e 79、雨见热覆盖；[8.8] 第 19 轮 |
| C | Android 切后台被系统杀掉再回来 | ✅ | 第 48 轮 | 回归 16384 v1.17.54：多次 force-stop 冷启动→锁屏（r48-50）→解锁 57 项（r48-51）；am start -W TotalTime 478/340ms；第 46/45 轮 |
| C | 双端同时改同一条目/分组 | ✅ | 第 47 轮 | 回归：MergeCrossEndTest 17 组样本随全量 461 通过（same-item-local/remote-newer、history-legacy、existing-conflict-copy-retry），两端 mergeVaults 同条目冲突逻辑核对一致；第 40 轮文件导入双向；第 8 轮冲突副本 |
| D 环境与异常 | WebDAV MOVE 不可用回退 | ✅ | 第 1 轮 | ext-v0.4.23 临时文件清理回归 |
| D | 未配置 WebDAV 点同步 | ✅ | 第 1 轮 | toast 不崩溃 |
| D | SAF 导出权限（0 字节） | ✅ | 第 5 轮 | MediaStore 兜底；KDBX 2861B / .pvault 3050B 实测 |
| D | 断网/弱网/超时/远端 5xx | ◐ | 第 48 轮 | 回归 16384 v1.17.53：mock503 测试连接「服务器错误（503）」→停 mock「网络错误：unexpected end of stream」→root 删 dav_* 回本地 56 项（r48-20..23、logcat dav）；第 44 轮；写满未测 |
| D | 令牌过期、存储只读/写满 | ◐ | 第 47 轮 | 回归 16384 v1.17.52：chmod 555 files 保存→logcat「本地缓存写入失败 vault.bin.tmp EACCES」vault.bin 未变→755 再存 21713B 成功（r47-09/10）；第 35 轮；写满未测（/data 余 116GB） |
| D | 系统时间跳变、跨时区 | ✅ | 第 41 轮 | 回归 16384 v1.17.49：输错 5 次冷却 30 秒→改时间 +1h 仍「请 14 秒后再试」不绕过→恢复 auto_time 到期解锁 48 项（r41-19..21）；第 33 轮 ±1h 不延长 |
| D | 输入法遮挡、软键盘切换 | ✅ | 第 42 轮 | 回归 16384 v1.17.50：搜狗键盘 mInputShown=true 解锁按钮上移 1046 可点解锁 48 项（r42-21..23）；第 32 轮；xime 全屏键盘回车解锁第 16 轮；仅模拟器两种输入法 |
| E 升级与迁移 | KDBX 3.1/4.0 旧库两端读取 | ✅ | 第 48 轮 | 回归：扩展 kdbx.decode kdbx31/kdbx40/kdbx31-external 与 Android CrossEndInteropTest 期望逐项一致（r48-oldlib-pwgen-search.txt ALL OK）；全量 464 通过；第 24 轮 |
| E | 外部 KeePass 库 id 对齐 | ✅ | 第 4 轮 | 6ec6cda |
| E | 旧配置字段缺失默认值 | ✅ | 第 4 轮 | getConfig/getPrefs 核对 |
| E | 覆盖安装保留数据（install -r） | ✅ | 第 49 轮 | 回归 16384 v1.17.54/132→v1.17.55/133 install -r 保留 59 项、冷启动解锁 59 项（r49-27/28）；第 48 轮 57 项；第 47 轮 56 项 |
| E | 扩展目录原地热覆盖后状态不丢 | ✅ | 第 47 轮 | 雨见 0.4.46→0.4.47 覆盖 16 文件 cmp 一致（备份 0.4.46，exclude_matches/crx-shim/.crx_storage_patch 保留，runtime 0.4.47）；0.4.43→0.4.44 第 39 轮 |
| E | 卸载重装清数据后首启 | ✅ | 第 49 轮 | 回归 16384：卸载清 /data/data→重装 v1.17.55→首启欢迎/解锁页→创建新库→空库 0 项→导入备份 69 items 恢复 59 项（r49-35..41）；autofill_service 恢复；第 20 轮 |
| E | 降级安装行为 | ✅ | 第 19 轮 | 16384 install -d v1.17.34→v1.17.33 保留 3 项数据解锁正常、升回 1.17.34（r19-ui-03/04、downgrade-install.txt） |
| E | 旧版数据目录多版本连续升级 | ✅ | 第 20 轮 | 16384 卸载重装 v1.17.24→建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步解锁 1 项 fatal 0（r20-v117*-home.xml） |
| F 安全与隐私 | 清空数据后会话不复活 | ✅ | 第 2 轮 | service-worker 216 项并发清空用例 |
| F | 剪贴板定时清除 | ✅ | 第 48 轮 | 回归 16384 v1.17.53：详情复制密码→粘贴对照 r40p2026（r48-54）→47s 后粘贴为空（r48-55）；force-stop 55s 冷启动后粘贴为空（r48-50..52）；第 19/9 轮 |
| F | 切后台/锁屏自动锁定 | ✅ | 第 49 轮 | 回归 16384 v1.17.55：lock_min=1→Home 后台 81s→回前台锁屏页（r49-17）；第 33 轮 v1.17.42 81s；第 6 轮 70s |
| F | 锁定后自动填充立即失效 | ✅ | 第 34 轮 | 16384 force-stop 后 Chromium 点密码框仅「解锁 PassVault」候选+locked fill 日志，点击进解锁页非填充（r34-32/33）；fill-e2e 第 10 轮 |
| F | 日志/崩溃不吐明文密钥 | ✅ | 第 5 轮 | AppLog 调用点扫描无明文密钥 |
| F | 导出文件权限与落盘位置 | ◐ | 第 49 轮 | 回归 16384 v1.17.55：导出 passvault-20270101-034512.kdbx 13629B rwxrwxrwx（SAF 目标 0B 同第 46 轮）；第 46 轮 4 文件；第 40 轮 JSON；权限位不可深测 |
| F | FLAG_SECURE 生效 | ✅ | 第 5 轮 | MainActivity/两个 Activity 按 blockCapture 设置 |
| F | 内存残留密钥、TOTP 窗口容错 | ◐ | 第 46 轮 | TOTP 同窗口一致 r46-17/19（475977/084722）；BwImport copyOfRange/stretchKey/masterKey 清零 7dc3757 第 45 轮（BwImportKeyZeroizeTest 2 项）；concatToString/String 残留不可清零第 33 轮 |
| F | 解锁会话持久化副本安全（加密/清除） | ✅ | 第 7 轮 | [8.8]：副本加密不含明文、锁定/超时/清空/关闭均清除、损坏不崩溃 |
| G | 导出→导入→再导出字段一致 | ✅ | 第 49 轮 | 回归：扩展 3 条（全角域名/反斜杠 URL/emoji/附件）→16384 v1.17.55 导入 69 items→导出 13629B→verify gOk=true（fieldsSame/timeSame/附件 sha256 fd6f80e5 一致，verify-r49-g.txt）；第 45 轮；JSON 第 40 轮 |
| G | 畸形数据两端解析一致 | ✅ | 第 49 轮 | 回归：16384 导入 500B 截断样本 toast 报错不崩、59 项不变（r49-23..26）；CrossEndDupUuidTest 全量 465；第 41 轮 dup-uuid 48 项两端一致 |
| G | 两端同时改不同条目后合并 | ✅ | 第 48 轮 | 回归 16384 v1.17.53：本地改 r40-e2e 备注 r48-local-a + 扩展 0.4.47 改 r40-bom-notes 备注 r48-ext-b→导入合并 65 items 仅 2 条变化 mergeOk=true（verify-r48-merge.txt）；扩展 mergeVaults 17 组共享向量 ALL MATCH；第 44/39 轮 |
| G | 两端同时改同一条目冲突处理 | ✅ | 第 47 轮 | 回归：MergeCrossEndTest 17 组样本全量 461 通过（same-item-local/remote-newer、history-legacy、existing-conflict-copy-retry）；两端 mergeVaults 冲突副本/重复检测/stripNonPassword 核对一致；第 40 轮 16384 文件导入按 updatedAt 双向 |
| G | 字节级往返 + 保存-重开-再保存幂等 | ✅ | 第 46 轮 | 16384 v1.17.52：r46b 导出 12781B decode BOM/NBSP-only 字段与 BOM-only 密码保留、encode 幂等 blankOk=true（verify-r46b-blank.txt）；修前 12477B 丢失（verify-r46-pre.txt）；第 43 轮 11229B；第 39 轮；第 38 轮零时间 0 |
| G | .pvault 扩展↔Android 解密往返 | ✅ | 第 42 轮 | 16384 v1.17.49→v1.17.50：.pvault 18237B 56 items 扩展 pvlt.decrypt 一致；修 BOM 后导入再导出 18231B r35-json-bomuser 用户名→"" 与扩展一致（verify-r42-pvault-final.txt）；第 36 轮 44 items；第 21 轮 761B |
| H 规模与性能 | 2000 条库两端性能基准 | ✅ | 第 48 轮 | 回归：扩展 2000 条 bench 不劣于第 3 轮基线（kdbx encode 340.5ms/decode 400.6ms、listItems 6.3ms/audit 7.8ms/match 15.9ms，bench-ext-result.txt）；见性能基线 |
| H | 批量导入 500 条、大附件 | ✅ | 第 19 轮 | 12MB 附件跨端往返 sha256 704821f4 一致（att-ext/att-verify.txt）；500 条批量导入第 13 轮（BulkImportTest） |
| H | APK 冷启动、常驻内存峰值 | ✅ | 第 49 轮 | 回归 16384 v1.17.55：安装后首次冷启动 TotalTime 861ms（r49-27）；第 48 轮 478/340ms；第 13 轮 1220ms/PSS 68.7MB |
| H | UI 卡顿（jank）观察 | ✅ | 第 19 轮 | 16384 gfxinfo 137 帧 janky 6(4.38%)、50th 5ms/90th 17ms/95th 34ms/99th 450ms（gfxinfo.txt） |
| I 兼容性与手工 | Android 自动填充服务识别 | ✅ | 第 1 轮 | dumpsys autofill |
| I | 真实 Edge/Chrome/雨见自动填充（iframe/多表单/动态渲染） | ◐ | 第 49 轮 | 回归 fill-e2e Edge headless 真实扩展 0.4.47 13/13（同源 iframe/多表单隔离/动态渲染/强密码生成/锁定拒绝/浮层已锁定，fill-e2e-r49.log）；第 44 轮 0.4.45；Chrome/雨见真机未点测 |
| I | 保存提示条、密码生成器插入 | ✅ | 第 10 轮 | fill-e2e iframe 内提交保存提示、动态表单生成 16 位强密码同步确认框；browser-e2e [5b] |
| I | 深色模式、字体放大、TalkBack | ◐ | 第 47 轮 | 回归 16384 v1.17.52：night yes + font_scale 1.5 锁屏/首页 56 项文本完整无 FATAL（r47-11/12）→恢复 night no/1.0；扩展深色 f0ec735 第 34 轮；TalkBack 无设备 |
| I | 横竖屏/分屏/小窗、不同 DPI | ◐ | 第 48 轮 | 回归 16384 v1.17.53：wm size 1600x900+density 420+rotation 1 锁屏/首页 57 项完整 0 FATAL（r48-30/31）已恢复 900x1600/320；分屏 blocked 第 21 轮；多 DPI 第 20 轮 |
| I | 真实 Chrome/短信/微信触发自动填充 | ◐ | 第 49 轮 | 回归 16384 v1.17.55 Chromium：点密码框→选择 PassVault 密码→picker 搜 r40-e2e→填充 r40u/••••••••/096809 与扩展 totp.js 当前窗口一致（r49-30..34）；短信/微信缺 App |
| I | 低 API 级别模拟器抽查 | ⬜ | — | 第 26 轮 blocked：本机仅 MuMu Android 15（无低 API 模拟器） |
| J 发布产物验收 | zip/apk digest + 签名 + 版本号 | ✅ | 第 49 轮 | APK 10443251B ceed6b2f… digest 一致、签名 a071dacd…、16384 v1.17.55/133 install -r 保留 59 项；ext zip 248201B 79c67060…（CI 重建）；release 53027197570 ✓ |
| J | 解压清单无多余文件、雨见目录与 dist 字节一致 | ✅ | 第 47 轮 | ext-v0.4.47 zip 17 文件解压覆盖雨见 16 文件 cmp 一致（manifest 仅多 exclude_matches，runtime 0.4.47，crx-shim/.crx_storage_patch 保留；备份 0.4.46） |

**覆盖率速查（每轮更新）**：✅ 已验证 54 项 / ◐ 部分 8 项 / ⬜ 未覆盖 1 项（共 63 子项）；未覆盖率 2%，优先补 ⬜。

## flaky 用例
| 用例 | 现象 | 处理 |
|---|---|---|

## 性能基线
| 指标 | 值 | 设备/版本 | 日期 |
|---|---|---|---|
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
| Android 单测 | 465 | 2027-01-01 | v1.17.55 / versionCode 133（+1：AutofillLogicTest.matchCases_sharedVectorsMatchExtension） |
| 浏览器扩展 | 1041（9 套件：fields 80 / vault-ops 137 / favicon 35 / update 32 / kdbx-roundtrip 107 / webdav 56 / edge-cases 224 / service-worker 291 / browser-e2e 79） | 2027-01-01 | ext-v0.4.47（仅测试新增共享向量断言，产品未改） |

## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2027-01-01 | 7be2e62(A) | v1.17.55 | release 53027197570 ✓ | APK 10443251B ceed6b2f… digest 一致、签名 a071dacd…、16384 v1.17.55/133 install -r 保留 59 项、卸载重装恢复 59 项、Chrome 填充 096809、G 69 items gOk=true、logcat 0 FATAL |
| 2027-01-01 | 0534ee2(A) | v1.17.54 | release 53024709497 ✓ | APK 10443247B a812bc38… digest 一致、签名 a071dacd…、16384 v1.17.54/132 install -r；红：v53 导入同毫秒样本 needPut=false 再同步 mig24 zz 丢失；绿：v54 needPut=true 上传远端 zz=NBSP；logcat 0 FATAL |
| 2027-01-01 | f7d3857(E)+35735ff(A) | ext-v0.4.47 / v1.17.53 | ext 53017398106 ✓ / release 53017903851 ✓ | ext zip 248201B 478fe25c… 一致、雨见 0.47 16 文件 cmp 一致（备份 0.46）；APK 10443251B fa3693ca… 一致、签名 a071dacd…、16384 v1.17.53/131 install -r 保留 56 项、D 555→755、I 深色+1.5、logcat 0 FATAL |
| 2027-01-01 | 1dfe240+7291e30(A) | v1.17.52 | release 53012326156 ✓ | APK 10443251B 5d338807… 一致、签名 a071dacd…、16384 v1.17.52/130 install -r 保留 53 项、G r46b 字段保留 blankOk=true、e2e r46-e2e、logcat 0 FATAL |
| 2027-01-01 | d53cf3e(E)+7dc3757(A) | ext-v0.4.46 / v1.17.51 | ext 53006028034 ✓ / release 53006398709 ✓ | ext zip 248194B f82bdc7e… 一致、雨见 0.4.46 16 文件 cmp 一致（备份 0.4.45）；APK 10443251B a4b92416… 一致、签名 a071dacd…、16384 v1.17.51/129 install -r 保留 48 项、e2e r45-e2e、G 60 items gOk=true、logcat 0 FATAL |
| 2026-12-31 | d8b99bc(E) | ext-v0.4.45 | ext 52998394269 ✓ | ext zip 248032B f11f5c72… 一致、16 文件、雨见 0.4.45 16 文件 cmp 一致（备份 0.4.44）；16384 v1.17.50 G 往返 fieldsSame=true（r35-json-bompw 密码 len 1）、C 三连点解锁 48 项、I Chrome 填充 r40u/••••••••/111370；logcat 0 FATAL |
| 2026-12-31 | 544de44(A) | v1.17.50 | release 52993892910 ✓ | APK 10443251B 579a4efc… 一致、签名 a071dacd…；16384 v1.17.50/128：install -r 保留 48 项、搜狗键盘解锁、导入 .pvault 再导出 18231B BOM 已清（r35-json-bomuser 用户名 ""）；扩展 zip 247975B 75b43e7d…；logcat 0 FATAL |


> 更早记录见 `docs/ledger-archive/2026-Q4.md`、`docs/ledger-archive/2027-Q1.md`
