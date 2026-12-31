# PassVault 测试台账

更新时间：2027-01-01 08:35 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 40KB / 400 行**：超过就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账只保留最近 20 轮 / 30 条。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2027-01-01 07:04–08:35 | 第 56 轮 | 按建议+清候选：.pvault item 级字段类型两端规范化（662ba9b ext-v0.4.50 / 3f2497b v1.17.62，共享向量 pvault-item 28 条+反向红 27/1）；G 同条目冲突（无基线导入按 updatedAt 远端胜 r56-ext+扩展 [4c]/MergeCrossEndTest）；C force-stop 冷启动解锁 73 项；超期 I 深色+字体 1.5；J 产物 | 修 1（两端发版）；round-20270101-0704/ |
| 2027-01-01 06:34–08:05 | 第 55 轮 | 按建议+清候选：.pvault 顶层字段类型两端规范化（79e9065 ext-v0.4.49 / 1c72341 v1.17.61，共享向量 pvault-top 36 条+反向红 24/1）；G 两端改不同条目合并 mergeOk=true；C 解锁三连点 72 项；A e2e 新建→TOTP→删→恢复→导出 90 items；J 产物 | 修 1（两端发版）；round-20270101-0634/ |
| 2027-01-01 06:04–07:40 | 第 54 轮 | 按建议+清候选：B 畸形 type 扩展 kdbx 抛 not iterable + Android 导出未知 type 丢条目（3f335cb ext-v0.4.48 / 9d65d9a v1.17.60，共享样本两端+反向红）；G 往返 88 items gOk/idem=true；C 慢同步/D 断网 service-worker 298+webdav 56；D 令牌 BwTokenExpiryTest；J 产物 | 修 2（两端发版）；round-20270101-0604/ |
| 2027-01-01 05:34–05:50 | 第 53 轮 | 按建议+清最老候选：Android KDBX 编码导出补 OOM 防护（ce339db v1.17.59，KdbxOomGuardTest 2 项反向红）；G 往返 r53 3 条 85 items gOk=true idem=true；C 扩展重载 [8.8] 22 项+service-worker 296；I 横屏 1600x900/DPI420 解锁 68 项；超期 H 2000 基准、A Bitwarden 全量；J 产物 | 修 1（v1.17.59）；round-20270101-0534/ |
| 2027-01-01 05:04–05:45 | 第 52 轮 | 按建议+清最老候选：设置「清除 WebDAV 配置」入口（823b49d v1.17.58，DavClearTest 2 项反向红）；G 往返 82 items gOk=true idem=true；D 503→停 mock 断网→清除回本地；C 三连点 67 项；I 深色+字体 1.5、fill-e2e 13/13、Chrome 填充 460470；超期 E 降级→67 项→升回、I 保存提示条/生成器；A r52-e2e 全流程；J 产物 | 修 1（v1.17.58）；round-20270101-0504/ |

## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| .pvault item 级畸形类型两端不一致：扩展 normalizeVault 保留 favorite/deleted/createdAt/updatedAt/noteOrder 原值，Android 强类型；pvaultLong 对 1e400/"Infinity" 得 Long.MAX | 扩展 normalizeVaultItemTop（!!/topNumber）+ Android pvaultTopNumber 替代 pvaultLong；共享向量 28 条两端；反向红 27/1 | 662ba9b/3f2497b | ext-v0.4.50/v1.17.62 |
| .pvault 顶层类型两端不一致：扩展 normalizeVault 保留原值（数组/对象/字符串/布尔），Android 强类型；pvaultLong 对 1e400/"Infinity" 得 Long.MAX→-1 | 扩展 vaultops.normalizeVaultTop + Android pvaultTopNumber 同规则（app 仅非空串/非零有限数字/true；数字仅有限数字或十进制串 trunc；0 回退）；共享向量 36 条两端；反向红 24/1 | 79e9065/1c72341 | ext-v0.4.49/v1.17.61 |
| 扩展 KDBX 编解码 type 为 __proto__/constructor/toString 时 PROTECTED_TYPE_FIELDS[type] 取原型链对象，for...of 抛 TypeError：导出失败（含 .pvault 导入缓存编码）、解码跳过；fields["__proto__"] 键被普通赋值吞掉 | 改无原型对象 + putOwn(defineProperty)，itemDetail 改展开；kdbx-roundtrip step16 7 项 + service-worker 2 项（反向红 2） | 3f335cb | ext-v0.4.48 |
| Android KdbxVault.encodeInner 分组只认白名单 type：未知 type（__proto__/constructor）filter 落空未写入任何分组，导出 KDBX 静默丢条目（扩展归其他组保留） | 改谓词分组：passwordTypes/note/其余进「其他」；共享样本 kdbx-proto-type.kdbx + ProtoTypeKeyTest 1 项（修前红 back items=0→绿 476） | 9d65d9a | v1.17.60 |

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2027-01-01 | G 同条目冲突+C force-stop 冷启动+I 深色字体 1.5+J 产物 | 16384 v1.17.62/140：本地改 r54-密码备注 r56-local+扩展改同条目 notes r56-ext→导入（无基线）按 updatedAt 远端胜 main=r56-ext（同扩展无基线 merge）；冲突副本扩展 [4c]+MergeCrossEndTest 随 478；force-stop 冷启动解锁 73 项；night+1.5 锁屏 4 文本/首页 73 项已恢复；0 FATAL | round-20270101-0704/ |
| 2027-01-01 | G 两端改不同条目合并+C 解锁三连点+A e2e+B 畸形顶层 .pvault | 16384 v1.17.61/139：本地改 r54-密码备注 r55-local+扩展改 r54-笔记 r55-ext→导入合并→导出 16141B 90 items mergeOk=true；畸形顶层 .pvault 导入保留；三连点仅进一次首页 72 项；r55-e2e 新建→TOTP 927920→删 0 项→恢复→导出 90 items；0 FATAL | round-20270101-0634/ |
| 2027-01-01 | B/G 畸形 type 与原型键字段 + C 慢同步/D 断网 + A 导入导出/J 产物 | 16384 v1.17.60/138：扩展 r54 kdbx 3 条（type=__proto__+fields["__proto__"]）导入→导出 15773B 88 items r54-proto-类型 type/字段/时间一致 gOk=true idem=true（v1.17.59 修前导出 87 items 丢该条）；service-worker 298（含慢同步/清空）；webdav 56；0 FATAL | round-20270101-0604/ |
|---|---|---|---|
|---|---|---|---|
## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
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
| 2026-12-31 | 导入后 sanitizeInPlace→sanitizeXmlText 删 C0 控制字符（U+001C 等）：SEP 标题/字段值变空串，扩展保留 SEP；Android 导出空名条目扩展导入跳过 | r36-json.json SEP 条目导出 name=""、ext import skipped | 已关闭（第 54 轮复核：两端 sanitize 正则一致 [\u0000-\u0008\u000B\u000C\u000E-\u001F\uFFFE\uFFFF]，扩展 sanitizeText(SEP)=ab 与 Android 同，两端已一致） |
| 2026-12-31 | BwImport 推送 Bitwarden 的 totpSecret 判空仍用 Kotlin isNotBlank：BOM-only totpSecret 经 totpToOtpauth 生成空密钥 otpauth://totp/<title>?secret= | BwImport.kt:225 totpSecret?.takeIf { it.isNotBlank() } | 已修（v1.17.47，314aa7b）：改 JsText.isBlank（第 38 轮） |

## 下轮建议（每轮开场必看，最新的在最上面）
> 每轮结束把「下轮建议主攻维度 + 具体候选」写在这里，并删掉上一轮那行（只保留最近 1~2 条建议，避免堆积）。
> **开场第 1 步除了读台账，必须读这一节并优先按它执行**；如果本轮换了方向，要在覆盖记录里写明原因。
| 轮次 | 建议主攻 | 具体候选 / 理由 |
|---|---|---|
| 第 56 轮 → 第 57 轮 | 必选 G×1 + C/D×1 + 超期回归 | 候选：G .pvault 往返（第 51 轮）、G 两端改不同条目合并（第 55 轮）、C 解锁重复提交（第 55 轮）、D 断网/弱网/5xx（第 54 轮）、D 令牌过期/存储只读（第 54 轮）；超期回归：F 内存残留/TOTP 窗口（第 50 轮）、I 横竖屏/DPI（第 53 轮） |
| 第 56 轮 → 第 57 轮 | 自选 ◐ 最久未碰 + 补做 | 自选：F 内存残留/TOTP 窗口（◐ 第 50 轮）、I 横竖屏/DPI（◐ 第 53 轮）、F 导出权限（◐ 第 55 轮）；补做：Chrome 真机填充、UI e2e 自动填充段；台账约 32KB 写前先归档；⬜ 低 API（blocked） |

## 索引（子项级覆盖地图；永不归档）
> 这张表**永不归档**，是判断「哪些做过、哪些没做」的唯一依据。
> **关键规则：不能因为某个大维度做过一次就打成「已覆盖」**——每个维度拆成子项，逐项写状态和最后轮次。
> 状态取值只有三种：`✅ 已验证`（有证据）/ `◐ 部分`（只做了部分子项）/ `⬜ 未覆盖`。
> **选向时看的是子项**：优先挑 `⬜` 和 `◐` 里最久没碰的那种，而不是看大维度。
> **重复检测**：即使某子项标 `✅`，也要写「最后轮次」；超过 6 轮没复测的，下轮应安排一次回归（防回归/防长期未测）。

| 维度 | 子项 | 状态 | 最后轮次 | 证据 / 备注 |
|---|---|---|---|---|
| A 功能正确性与边界 | 条目/分组 CRUD、回收站恢复 | ✅ | 第 55 轮 | 回归 16384 v1.17.61 r55-e2e 新建 73→TOTP 927920→删除 0 项→回收站恢复 73→导出 16141B 90 items（verify-r55-merge.txt）；第 52 轮；第 48 轮 |
| A | 搜索排序、密码生成器 | ✅ | 第 51 轮 | PwGen gen(0) 对齐扩展（96a0d4d：len=0→16，pwgen-cases.json 7 条共享向量，PwGenTest 红 1→绿）；扩展 pwgen 边界 + match.search 回归（第 48 轮）；中英 Collator 见未修候选 |
| A | 自动填充匹配规则 | ✅ | 第 49 轮 | normalizeDomain/isIpv4 对齐 WHATWG/扩展（7be2e62 v1.17.55）：全角句号/反斜杠/协议相对/非法端口/百分号编码/forbidden host/tab 换行/isIpv4 ASCII；共享向量 interop/match-cases.json 64+17 条（AutofillLogicTest + edge-cases 224）；16384 Chrome 填充 r40u/••••••••/096809 一致；第 35 轮 isJsBlank/jsTrim |
| A | TOTP 生成与倒计时 | ✅ | 第 55 轮 | 回归 16384 v1.17.61：r55-e2e 详情动态码 927920 30s 倒计时；第 52 轮 460012；第 48 轮 462891 |
| A | 导入导出（KDBX/JSON/CSV） | ✅ | 第 56 轮 | 16384 v1.17.62：导入 kdbx-r56-conflict-ext 合并（远端 notes r56-ext 胜）→导出 16125B 90 items；第 55 轮；第 54 轮 |
| A | Bitwarden 登录/两步验证/拉取/推送/退出 | ✅ | 第 55 轮 | 超期回归（第 47 轮）：BwImportFlowTest/BwTokenExpiryTest/BwMerge 等随 Android 全量 477 通过；folderId 保留第 47 轮；空白口径第 40 轮 |
| A | 安全体检各项判定 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：安全体检「共 59 条密码/弱密码（49）」正常显示（r50-03）；audit 共享样本随全量 468 + edge-cases 224；第 34 轮 isWeak 对齐 9fbb941 |
| A | 设置项生效与持久化 | ✅ | 第 52 轮 | 回归 16384 v1.17.58：清除 WebDAV 配置→表单清空+syncStatus 本地模式→force-stop 重启仍本地模式 67 项、清除按钮禁用（r52-20..22）；第 50 轮自动同步持久化；第 36 轮 |
| B 畸形与恶意输入 | 畸形 JSON / Bitwarden 导入 | ✅ | 第 56 轮 | .pvault item 级畸形类型 28 条共享向量两端同读（扩展 vault-ops 203 + sw 300、Android InteropPvaultTest 7）；顶层类型第 55 轮；原型键第 54 轮 |
| B | Markdown/图片引用 O(n²) fuzz | ✅ | 第 3 轮 | 修前 7.3s/72s → 1~4ms |
| B | 损坏/截断 KDBX、KDF 极端值 | ✅ | 第 41 轮 | 16384 v1.17.49 导入 500B 截断样本 toast 报错不崩、条目仍 48（r41-13/14）；CorruptKdbxTest 全量 455；kdbx-roundtrip [9]；KDF 上限第 24 轮 |
| B | 压缩炸弹、重复 UUID、超长字符串 | ✅ | 第 18 轮 | 炸弹 200MB：扩展 10.4s/1102MB 不崩、Android OOM 修复（r18）；50MB 第 13 轮；重复 UUID 第 15 轮；超长第 12 轮 |
| B | emoji/零宽/RTL/组合字符 | ✅ | 第 34 轮 | audit-cases 新增 emoji-mixed-a/1、emoji-cjk 代理对弱密码判定两端一致（9fbb941/f0ec735）；unicode-cases.kdbx 跨端逐字符一致 第 9 轮 |
| B | 畸形 TOTP secret / base32 填充 | ✅ | 第 37 轮 | TotpJsWhitespaceTest 3 项（BOM 前导 otpauth/steam、secret NBSP/BOM、steam+NBSP label、NBSP-only；红 3→绿）+ edge-cases [6d] 8 项；totp-cases 126 条第 10 轮 |
| C | 慢 WebDAV 同步 × 清空本机数据 | ✅ | 第 54 轮 | 回归 service-worker 298 项全通过：[8.5] 同步中清空 [8.6] 配置/偏好×清空；第 45 轮；6ec6cda 第 4 轮 |
| C | 配置/偏好保存 × 清空并发 | ✅ | 第 4 轮 | 6ec6cda |
| C | 解锁中重复提交、锁定/切换库 | ✅ | 第 55 轮 | 回归 16384 v1.17.61：force-stop 冷启动→输主密码→解锁三连点→仅进一次首页 72 项、0 FATAL；第 52 轮；第 49 轮 |
| C | 扩展重载/浏览器重启状态恢复 | ✅ | 第 53 轮 | 回归 service-worker 296 项全通过：[8.8] 22 项（本地加密会话副本不含明文/重启恢复解锁/手动锁定清除/损坏回锁定/开关切换），ext-service-worker-r53.log；第 46 轮；第 39 轮 |
| C | Android 切后台被系统杀掉再回来 | ✅ | 第 56 轮 | 回归 16384 v1.17.62：force-stop 冷启动→锁屏 4 文本→输主密码解锁 73 项、0 FATAL；第 48 轮；第 46/45 轮 |
| C | 双端同时改同一条目/分组 | ✅ | 第 47 轮 | 回归：MergeCrossEndTest 17 组样本随全量 461 通过（same-item-local/remote-newer、history-legacy、existing-conflict-copy-retry），两端 mergeVaults 同条目冲突逻辑核对一致；第 40 轮文件导入双向；第 8 轮冲突副本 |
| D 环境与异常 | WebDAV MOVE 不可用回退 | ✅ | 第 1 轮 | ext-v0.4.23 临时文件清理回归 |
| D | 未配置 WebDAV 点同步 | ✅ | 第 1 轮 | toast 不崩溃 |
| D | SAF 导出权限（0 字节） | ✅ | 第 5 轮 | MediaStore 兜底；KDBX 2861B / .pvault 3050B 实测 |
| D | 断网/弱网/超时/远端 5xx | ◐ | 第 54 轮 | 回归：webdav 套件 56 项 + service-worker 298（含 mock 断网/5xx/412 重试）全过；16384 v1.17.58 503→断网→回本地第 52 轮；写满未测 |
| D | 令牌过期、存储只读/写满 | ◐ | 第 54 轮 | 回归：BwTokenExpiryTest 8 项随 Android 全量 476 通过；第 50 轮；16384 chmod 555 第 47 轮；写满未测 |
| D | 系统时间跳变、跨时区 | ✅ | 第 51 轮 | 回归 16384 v1.17.57：输错 5 次冷却→改时间 +1h 仍「请 18 秒后再试」→auto_time 恢复后到期解锁 63 项（r51-40..42）；第 41 轮 ±1h 不绕过/不延长 |
| D | 输入法遮挡、软键盘切换 | ✅ | 第 42 轮 | 回归 16384 v1.17.50：搜狗键盘 mInputShown=true 解锁按钮上移 1046 可点解锁 48 项（r42-21..23）；第 32 轮；xime 全屏键盘回车解锁第 16 轮；仅模拟器两种输入法 |
| E 升级与迁移 | KDBX 3.1/4.0 旧库两端读取 | ✅ | 第 48 轮 | 回归：扩展 kdbx.decode kdbx31/kdbx40/kdbx31-external 与 Android CrossEndInteropTest 期望逐项一致（r48-oldlib-pwgen-search.txt ALL OK）；全量 464 通过；第 24 轮 |
| E | 外部 KeePass 库 id 对齐 | ✅ | 第 4 轮 | 6ec6cda |
| E | 旧配置字段缺失默认值 | ✅ | 第 4 轮 | getConfig/getPrefs 核对 |
| E | 覆盖安装保留数据（install -r） | ✅ | 第 56 轮 | 回归 16384：v1.17.61/139→v1.17.62/140 install -r 保留 73 项（含 r54/r55 条目与本地编辑）；第 55 轮；第 54 轮 |
| E | 扩展目录原地热覆盖后状态不丢 | ✅ | 第 56 轮 | 雨见 0.4.49→0.4.50 覆盖 16 文件 cmp 一致（备份 0.4.49，exclude_matches/crx-shim/.crx_storage_patch 保留，runtime 0.4.50）；第 55 轮 |
| E | 卸载重装清数据后首启 | ✅ | 第 49 轮 | 回归 16384：卸载清 /data/data→重装 v1.17.55→首启欢迎/解锁页→创建新库→空库 0 项→导入备份 69 items 恢复 59 项（r49-35..41）；autofill_service 恢复；第 20 轮 |
| E | 降级安装行为 | ✅ | 第 52 轮 | 回归 16384：v1.17.58/136 → install -d v1.17.57/135 成功→解锁保留 67 项本地模式 0 FATAL（r52-30）→install -r 升回 v1.17.58/136；第 19 轮 v1.17.34→33 |
| E | 旧版数据目录多版本连续升级 | ✅ | 第 20 轮 | 16384 卸载重装 v1.17.24→建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步解锁 1 项 fatal 0（r20-v117*-home.xml） |
| F 安全与隐私 | 清空数据后会话不复活 | ✅ | 第 2 轮 | service-worker 216 项并发清空用例 |
| F | 剪贴板定时清除 | ✅ | 第 48 轮 | 回归 16384 v1.17.53：详情复制密码→粘贴对照 r40p2026（r48-54）→47s 后粘贴为空（r48-55）；force-stop 55s 冷启动后粘贴为空（r48-50..52）；第 19/9 轮 |
| F | 切后台/锁屏自动锁定 | ✅ | 第 49 轮 | 回归 16384 v1.17.55：lock_min=1→Home 后台 81s→回前台锁屏页（r49-17）；第 33 轮 v1.17.42 81s；第 6 轮 70s |
| F | 锁定后自动填充立即失效 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：force-stop 后 Chrome 点密码框仅「解锁 PassVault/点击解锁」（r50-10）→点击进 PassVault 解锁页非填充（r50-11）；第 34 轮 r34-32/33 |
| F | 日志/崩溃不吐明文密钥 | ✅ | 第 5 轮 | AppLog 调用点扫描无明文密钥 |
| F | 导出文件权限与落盘位置 | ◐ | 第 56 轮 | 回归 16384 v1.17.62：导出 KDBX 16125B rwxrwxrwx（SAF 0B 回退 Downloads passvault-20270101-071633.kdbx）；第 55 轮；权限位不可深测、写满未测 |
| F | FLAG_SECURE 生效 | ✅ | 第 5 轮 | MainActivity/两个 Activity 按 blockCapture 设置 |
| F | 内存残留密钥、TOTP 窗口容错 | ◐ | 第 50 轮 | 回归：totp-cases 126 条窗口边界随全量 468；16384 v1.17.56 详情 503730 与扩展 totp.js 当前窗口一致（verify-r50-totp）；BwImportKeyZeroizeTest 2 项；concatToString 残留不可清零第 33 轮 |
| F | 解锁会话持久化副本安全（加密/清除） | ✅ | 第 7 轮 | [8.8]：副本加密不含明文、锁定/超时/清空/关闭均清除、损坏不崩溃 |
| G | 导出→导入→再导出字段一致 | ✅ | 第 55 轮 | 16384 v1.17.61：导入 r55-merge-ext 合并→导出 16141B 90 items，r54/r55 条目字段一致（verify-r55-merge.txt）；第 54 轮；第 53 轮 |
| G | 畸形数据两端解析一致 | ✅ | 第 54 轮 | 原型属性名 type（__proto__/constructor/toString）与 "__proto__" 字段键：共享样本 interop/kdbx-proto-type.kdbx 两端同读（扩展 kdbx-roundtrip step16、Android ProtoTypeKeyTest）；.pvault 畸形数字/数组（第 51 轮）；第 49 轮 |
| G | 两端同时改不同条目后合并 | ✅ | 第 55 轮 | 回归 16384 v1.17.61：本地改 r54-密码备注 r55-local + 扩展改 r54-笔记 content r55-ext→导入合并→导出 90 items 两条各取所改 mergeOk=true（verify-r55-merge.txt）；第 48 轮；第 44 轮 |
| G | 两端同时改同一条目冲突处理 | ✅ | 第 56 轮 | 16384 v1.17.62：本地改 r54-密码备注 r56-local + 扩展改同条目 notes r56-ext→导入（无基线）按 updatedAt 远端胜 main=r56-ext（与扩展无基线 merge 同规则）；冲突副本路径扩展 [4c] 1 副本+Android MergeCrossEndTest/SyncConflictTest 随 478；第 47 轮 |
| G | 字节级往返 + 保存-重开-再保存幂等 | ✅ | 第 54 轮 | 16384 v1.17.60：Android 导出 15773B 88 items → 扩展 encode→decode 幂等 idem=true（verify-r54-rt.txt）；第 53 轮；第 51 轮 |
| G | .pvault 扩展↔Android 解密往返 | ✅ | 第 55 轮 | 16384 v1.17.61 导入 r55-top-weird.pvault（app 数组/format "7"/rev "3"/updatedAt "0"）保留 r55-top-畸形顶层；顶层规则共享向量 36 条两端；第 51 轮；第 50 轮 |
| H 规模与性能 | 2000 条库两端性能基准 | ✅ | 第 53 轮 | 复测 bench-ext.mjs（bench-ext-r53-idle.txt）：listItems 7.1ms/查询 6.1ms/audit 7.8ms/match 25.8ms/JSON 18.1/26.3ms/CSV 11.3/37.6ms/kdbx encode 470.5ms/decode 519.4ms；与第 48 轮同量级；见性能基线 |
| H | 批量导入 500 条、大附件 | ✅ | 第 50 轮 | 回归：BulkImportTest 随全量 468 通过；12MB 附件跨端往返 sha256 704821f4 第 19 轮（att-ext/att-verify.txt）；500 条批量导入第 13 轮 |
| H | APK 冷启动、常驻内存峰值 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：冷启动 TotalTime 729ms（r50-15）；第 49 轮 861ms；第 48 轮 478/340ms；第 13 轮 1220ms/PSS 68.7MB |
| H | UI 卡顿（jank）观察 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：gfxinfo 121 帧 janky 5(4.13%)、50th 17ms/90th 18ms/95th 29ms/99th 93ms、Missed Vsync 1（r50-gfxinfo.txt）；第 19 轮 137 帧 6(4.38%) |
| I 兼容性与手工 | Android 自动填充服务识别 | ✅ | 第 1 轮 | dumpsys autofill |
| I | 真实 Edge/Chrome/雨见自动填充（iframe/多表单/动态渲染） | ◐ | 第 55 轮 | 回归 browser-e2e 79 项（Edge headless 真实扩展 0.4.49）随全量 1100 通过；第 52 轮 fill-e2e 13/13；雨见真机未点测 |
| I | 保存提示条、密码生成器插入 | ✅ | 第 52 轮 | 回归 fill-e2e 0.4.47：iframe 内提交保存提示条存在、动态表单新密码框生成 16 位强密码同步确认框（fill-e2e-r52.log 13/13）；第 10 轮 browser-e2e [5b] |
| I | 深色模式、字体放大、TalkBack | ◐ | 第 56 轮 | 回归 16384 v1.17.62：ui_night_mode yes + font_scale 1.5 锁屏 4 文本完整/解锁首页 73 项 0 FATAL→恢复 no/1.0（r56-10/11）；第 52 轮；TalkBack 无设备 |
| I | 横竖屏/分屏/小窗、不同 DPI | ◐ | 第 53 轮 | 回归 16384 v1.17.59：wm size 1600x900 + density 420 + rotation 1 锁屏/首页 68 项文本完整 0 FATAL（r53-10/11）已恢复 900x1600/320；分屏 blocked 第 21 轮；多 DPI 第 20 轮 |
| I | 真实 Chrome/短信/微信触发自动填充 | ◐ | 第 52 轮 | 回归 16384 v1.17.58 Chromium：点密码框→「选择 PassVault 密码」→picker 搜 r52-e2e→填充用户名 r52u、密码 ••••••••、验证码 460470（r52-50）；第 49 轮 r40u/096809；短信/微信缺 App |
| I | 低 API 级别模拟器抽查 | ⬜ | — | 第 26 轮 blocked：本机仅 MuMu Android 15（无低 API 模拟器） |
| J 发布产物验收 | zip/apk digest + 签名 + 版本号 | ✅ | 第 56 轮 | APK v1.17.62 10443251B sha256 a7951791… 与 digest 一致、签名 a071dacd…；ext zip 0.4.50 248682B 94740624…；Android Release 带 zip 9503acf5…（CI 重建）；16384 v1.17.62/140 |
| J | 解压清单无多余文件、雨见目录与 dist 字节一致 | ✅ | 第 56 轮 | ext-v0.4.50 zip 17 文件覆盖雨见 16 文件 cmp 一致（manifest 仅多 exclude_matches，runtime 0.4.50，crx-shim/.crx_storage_patch 保留，备份 0.4.49） |

**覆盖率速查（每轮更新）**：✅ 已验证 54 项 / ◐ 部分 8 项 / ⬜ 未覆盖 1 项（共 63 子项）；未覆盖率 2%，优先补 ⬜。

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
| Android 单测 | 478 | 2027-01-01 | v1.17.62 / versionCode 140（+1：InteropPvaultTest.itemLevelTypesMatchExtensionNormalize 28 条共享向量） |
| 浏览器扩展 | 1131（9 套件：fields 80 / vault-ops 203 / favicon 35 / update 32 / kdbx-roundtrip 114 / webdav 56 / edge-cases 232 / service-worker 300 / browser-e2e 79） | 2027-01-01 | ext-v0.4.50（+31：vault-ops 29 + service-worker 2） |

## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2027-01-01 | 662ba9b(E) | ext-v0.4.50 | release 53053157597 ✓ | zip 248682B 94740624… digest 一致；雨见 0.4.49→0.4.50 16 文件 cmp 一致、exclude_matches/crx-shim/runtime 0.4.50、备份 0.4.49；扩展 1131 项（vault-ops +29、sw +2，反向红 27）；Android Release 带 zip 9503acf5…（CI 重建） |
| 2027-01-01 | 3f2497b(A) | v1.17.62 | release 53053514297 ✓ | APK 10443251B a7951791… digest 一致、签名 a071dacd…；16384 v1.17.61/139→v1.17.62/140 install -r 保留 73 项；G 同条目无基线导入远端胜 r56-ext；force-stop 冷启动解锁 73 项；深色+1.5 锁屏/首页 73 项；导出 16125B 90 items；0 FATAL |
| 2027-01-01 | 79e9065(E) | ext-v0.4.49 | release 53050057790 ✓ | zip 248616B 0828d1f9… digest 一致；雨见 0.4.48→0.4.49 16 文件 cmp 一致、exclude_matches/crx-shim/runtime 0.4.49、备份 0.4.48；扩展 1100 项（vault-ops +37，反向红 24）；Android Release 带 zip 3c03cfc5…（CI 重建） |
| 2027-01-01 | 1c72341(A) | v1.17.61 | release 53050388560 ✓ | APK 10443247B a10f662d… digest 一致、签名 a071dacd…；16384 v1.17.60/138→v1.17.61/139 install -r 保留 71 项；G 合并 mergeOk=true 90 items；畸形顶层 .pvault 保留；e2e 新建→TOTP 927920→删→恢复→导出 16141B 90 items；0 FATAL |
| 2027-01-01 | 3f335cb(E) | ext-v0.4.48 | release 53046805397 ✓ | zip 248371B 874853e2… digest 一致；雨见 0.4.47→0.4.48 16 文件 cmp 一致、exclude_matches/crx-shim/runtime 0.4.48、备份 0.4.47；扩展 1063 项（反向红 2）；Android Release 带 zip e776229b…（CI 重建） |
| 2027-01-01 | 9d65d9a(A) | v1.17.60 | release 53047160640 ✓ | APK 10443247B dacffb65… digest 一致、签名 a071dacd…；16384 v1.17.59/137→v1.17.60/138 install -r 保留 71 项；导出 15773B 88 items r54-proto-类型 type=__proto__/fields["__proto__"] 保留 gOk=true idem=true（v1.17.59 修前导出 87 丢该条）；0 FATAL |
| 2027-01-01 | ce339db(A) | v1.17.59 | release 53042384297 ✓ | APK 10443251B 824a0f95… digest 一致、签名 a071dacd…、16384 v1.17.59/137 install -r 68 项、G r53 往返 85 items gOk=true idem=true、导出 15245B、扩展重载 296、横屏 DPI420 68 项、bench encode 470.5ms、0 FATAL |
| 2027-01-01 | 823b49d(A) | v1.17.58 | release 53039518285 ✓ | APK 10443251B 0e97ea4c… digest 一致、签名 a071dacd…、16384 v1.17.58/136 install -r 67 项、清除 WebDAV 配置→重启仍本地、503→断网→清除、G 往返 82 items gOk=true idem=true、三连点 67 项、深色1.5、降级 1.17.57 67 项→升回、Chrome 填充 r52u/460470、r52-e2e 新建→编辑→TOTP→删→恢复→导出、0 FATAL |
| 2027-01-01 | 96a0d4d(A) | v1.17.57 | release 53035398998 ✓ | APK 10443247B 7353e130… digest 一致、签名 a071dacd…、16384 v1.17.57/135 install -r 保留 61 项→导入 kdbx 3 条+数字 .pvault；G 往返 gOk=true idem=true、导出 14429B rwxrwxrwx、时间 +1h 冷却不绕过、0 FATAL |
| 2027-01-01 | d1a7a0c(A) | v1.17.56 | release 53030729707 ✓ | APK 10443251B 51835d5d… digest 一致、签名 a071dacd…、16384 v1.17.56/134 install -r 保留 59 项、畸形 .pvault 导入 3 条（密码 60、'12345' 可搜）、TOTP 503730、logcat 0 FATAL |
| 2027-01-01 | 7be2e62(A) | v1.17.55 | release 53027197570 ✓ | APK 10443251B ceed6b2f… digest 一致、签名 a071dacd…、16384 v1.17.55/133 install -r 保留 59 项、卸载重装恢复 59 项、Chrome 填充 096809、G 69 items gOk=true、logcat 0 FATAL |


> 更早记录见 `docs/ledger-archive/2026-Q4.md`、`docs/ledger-archive/2027-Q1.md`
