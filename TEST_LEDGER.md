# PassVault 测试台账

更新时间：2026-12-30 21:05 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 40KB / 400 行**：超过就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账只保留最近 20 轮 / 30 条。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2026-12-30 20:09–20:40 | 第 2 轮 | G 跨端互操作（必选）：畸形 Bitwarden JSON 两端逐条一致；otpauth fragment 动态码一致。C 并发（必选）：慢 WebDAV 下同步与清空并发。B fuzz（主攻）：畸形 JSON 字段类型、otpauth 编码。F：清空数据后会话不复活 | 修 3 个问题（ext-v0.4.24 ×2、v1.17.26 ×2）；两端全绿（扩展 733、Android 365）；SAF 导出 0 字节仍复现（MuMu 系统层） |
| 2026-12-30 19:32–20:06 | 第 1 轮（建账后首轮） | G 跨端互操作（必选）：扩展↔Android 导入导出往返、KDBX 幂等。D 环境异常（必选）：WebDAV MOVE 回退、未配置同步、SAF 权限、覆盖安装保留数据。A：导入导出、TOTP、回收站、UI 端到端 | 修 3 个问题（ext-v0.4.23 ×2、v1.17.25 ×1）；两端全绿（扩展 715、Android 362）；发现 SAF 导出 0 字节 → 未修候选 |

## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| 历史修复（台账建立前） | 见 RELEASE_NOTES.md（v1.17.22–v1.17.24、ext-v0.4.22 及之前） | — | — |
| Android otpauth TOTP URI 的 `#fragment` 被并进密钥算出错误动态码；百分号编码 Steam label 识别不成 `steam://` | `Totp.normalizeSecret` 未截断 `#`；label 未做 URL 解码 | b2d4e43 | v1.17.26 |
| Bitwarden JSON 导入字段类型不对会丢整条或整个导入失败；扩展 `opt()` 对对象返回 `"[object Object]"` | Android `parseBwJsonItem` 直接抛异常；扩展 `opt()` 口径不一致 | b2d4e43（A）、c56b854（E） | v1.17.26 / ext-v0.4.24 |
| 扩展慢 WebDAV 同步中「清空本机数据」，清空后会话/缓存/同步基线又被写回；解锁途中清空同样被写回 | `pv:clear-local` / `pv:unlock` 不在 `withVaultWriteLock` 写锁里 | c56b854 | ext-v0.4.24 |
| Android 导入 Bitwarden JSON/CSV 后 `fields` 残留空字符串，与扩展不一致，可能误判「双方都改」产生冲突副本 | `Interop.parseBwJsonItem` / `importCsv` 未清理空字段 | 8e5759f | v1.17.25 |
| 不支持 MOVE 的 WebDAV 服务器每次上传残留 `passvault.kdbx.upload-*` 临时文件 | `putKdbx` MOVE 失败回退 PUT 成功后未删临时文件 | e1d1288 | ext-v0.4.23 |
| 扩展 popup「自动识别导入 KDBX」必然失败（报缺少 PVLT 标识） | `isKdbxBytes` 检查 `03 9F 02 00` 而非 KDBX 魔数 `03 D9 A2 9A` | e1d1288 | ext-v0.4.23 |

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2026-12-30 | C 并发 Android | `syncNow` 的 session/authGeneration、`SyncMergeSession` 412 重试基线、`bwRequestMutex`/`bwSessionEpoch`、`writeCache` 的 generation+mutex | 源码核对 App.kt / VaultStore.kt；全量 365 通过 |
| 2026-12-30 | B 畸形 KDBX/缓存 | `decodeResult` 单条损坏只跳过；`PV_Data` 非法 JSON 回退空；`VaultCrypto.decrypt` 校验长度/魔数/版本/迭代数 | 源码核对 VaultCrypto.kt / KdbxVault.kt；全量 365 通过 |
| 2026-12-30 | B/A 自动填充匹配 | 扩展 match.js 与 Android AutofillMatcher 逐条对比：多租户后缀、双段 TLD、IPv4、punycode、`@`、尾点、端口、`androidapp://` | 源码对比；未发现分歧 |
| 2026-12-30 | I 兼容性/手工 | Android 自动填充服务启用后被系统识别为 defaultService | device-evidence.txt（20:05） |
| 2026-12-30 | D 环境异常 | 未配置 WebDAV 点同步 → toast 不崩溃；覆盖安装 1.17.24→1.17.25 保留数据 | device-evidence.txt、ui-04-newmenu.xml、pre-install-ui.xml |
| 2026-12-30 | A/F 功能与安全 | TOTP 跨端输出一致；Android UI 端到端新建→编辑→删除→回收站恢复→重启后数据仍在 | ui-05..ui-17.xml、ui-24-home.xml（16384，19:56–20:05） |
| 2026-12-30 | G 跨端互操作 | 扩展导出 Bitwarden JSON/CSV/KDBX → Android 导入 → 再导出 → 扩展导入：条目数/字段/受保护字段/TOTP/tags/时间戳一致；KDBX 保存-重开-再保存不漂移 | CrossEndInteropTest 4 项全过；证据 round-20261230-1932/interop/ |

## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
| 2026-12-30 | 扩展 `pv:config-save`（切换/修改 WebDAV 配置）不在写锁里，与在途同步/解锁并发时可能以旧配置写回 | 慢 WebDAV 下改配置并同步 | 未修：需慢网+多窗口，下轮 C 候选 |
| 2026-12-30 | Android 解锁失败冷却用墙钟 `Prefs.unlockUntil`，改系统时间可绕过或延长 | 解锁页多次输错后改系统时间 | 未修：需改时间权限，低概率，下轮 D/F |
| 2026-12-30 | Android 导出 KDBX/JSON/CSV 到 SAF 得到 0 字节（两轮复现）；UriGrantsManagerService 拒绝 URI grant | round-20261230-1932/、round-20261230-2009/ 的 device-evidence.txt、ui-20-saf.xml | 未修：根因在 MuMu Android 15 系统层；下轮评估 MediaStore Downloads 兜底或真机验证 |

## flaky 用例
| 用例 | 现象 | 处理 |
|---|---|---|

## 性能基线
| 指标 | 值 | 设备/版本 | 日期 |
|---|---|---|---|

## 两端测试总数基线
| 端 | 总数 | 日期 | 版本 |
|---|---|---|---|
| Android 单测 | 365 | 2026-12-30 | v1.17.26 / versionCode 104 |
| 浏览器扩展 | 733（9 套件：fields 80 / vault-ops 113 / favicon 35 / update 32 / kdbx-roundtrip 55 / webdav 51 / edge-cases 82 / service-worker 211 / browser-e2e 74） | 2026-12-30 | 0.4.24 |

## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2026-12-30 | c56b854(E)、b2d4e43(A) | ext-v0.4.24、v1.17.26 | ext run 52748605700 ✓；v1.17.26 run 52749148875 ✓ | ext digest 8912771f… 一致、manifest 0.4.24、雨见 16 文件与 dist 一致；APK digest cf3b22e5… 一致、签名 a071dacd…、16384 versionName 1.17.26/104、无 FATAL/ANR；证据 round-20261230-2009/ |
| 2026-12-30 | e1d1288(E)、8e5759f(A) | ext-v0.4.23、v1.17.25 | ext run 52743069501 ✓；v1.17.25 run 52743568910 ✓ | ext digest 4157e27f… 一致、manifest 0.4.23；APK digest 0d2b23b1… 一致、签名 a071dacd…、16384 versionName 1.17.25/103、无 FATAL/ANR；证据 round-20261230-1932/ |

> 更早记录见 `docs/ledger-archive/`（本台账尚未触发归档，当前所有记录都在本文件内）。
