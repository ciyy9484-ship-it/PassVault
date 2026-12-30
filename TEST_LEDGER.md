# PassVault 测试台账

更新时间：2026-12-30 20:06 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> 从 2026-12-30 19:30 这一轮开始，每轮按提示词要求更新本文件并单独 commit。
> **本台账是累积记录：每轮在对应表里追加新行，不删除、不覆盖历史行。**

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2026-12-30 19:32–20:06 | 第 1 轮（建账后首轮） | G 跨端互操作（必选）：扩展 0.4.22 导出 JSON/CSV/KDBX → Android 导入 → 再导出 → 扩展导入；KDBX 保存-重开-再保存幂等。D 环境与异常（必选）：WebDAV MOVE 不可用回退、未配置同步、SAF 导出权限、覆盖安装保留数据。A 功能边界：导入导出、TOTP、编辑/删除/回收站恢复、Android 模拟器 UI 端到端（新建→编辑→TOTP→删除→恢复→导出尝试） | 修 3 个问题（ext-v0.4.23 ×2、v1.17.25 ×1）；两端全量绿（扩展 715、Android 362）；发现模拟器 SAF 导出 0 字节问题记未修候选 |

## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| 历史修复（台账建立前） | 见 RELEASE_NOTES.md（v1.17.22–v1.17.24、ext-v0.4.22 及之前） | — | — |
| 扩展 popup「备份与导入导出」自动识别导入 KDBX 必然失败（报「不是 passvault 文件（缺少 PVLT 标识）」） | service-worker.js `isKdbxBytes` 检查的是 `03 9F 02 00` 而非 KDBX 魔数 `03 D9 A2 9A`，.kdbx 被当成 .pvault 解密 | e1d1288 | ext-v0.4.23 |
| 不支持 MOVE 的 WebDAV 服务器每次上传都残留 `passvault.kdbx.upload-*` 临时文件 | webdav.js `putKdbx` 在 MOVE 失败回退直接 PUT（及读不到校验值改走条件 PUT）成功后未删除临时文件（Android 端会删） | e1d1288 | ext-v0.4.23 |
| Android 导入 Bitwarden JSON/CSV 后 `fields` 残留空字符串（`username:""`/`url:""` 等），与扩展导入、KDBX 读回形态不一致，收敛前编辑再同步可能误判「双方都改」复制冲突副本 | `Interop.parseBwJsonItem` 与 `Interop.importCsv` 未清理空字段（扩展端会清理） | 8e5759f | v1.17.25 |

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2026-12-30 | G 跨端互操作 | 扩展导出 Bitwarden JSON/CSV/KDBX → Android 导入 → 再导出 → 扩展导入：条目数/字段/自定义字段/受保护字段/TOTP/tags/收藏/时间戳一致；KDBX「保存-重开-再保存」字段/entries/标签/删除标记不漂移 | `CrossEndInteropTest` 4 项全过（样本在 `android/app/src/test/resources/interop/`，由扩展 interop.js/kdbx.js 生成）；证据 `~/.capy/work/passvault-test-evidence/round-20261230-1932/interop/`（gen-ext-samples.mjs / verify-ext-imports-android.mjs / android-* 文件） |
| 2026-12-30 | A/F 功能与安全 | TOTP 跨端输出一致：JBSWY3DPEHPK3PXP 同一 30s 窗口 Android 详情页 071321 == 扩展 totp.js 071321；Android UI 端到端新建→编辑（备注 edited-by-e2e）→删除→回收站恢复→主页恢复，重启后数据仍在 | `ui-05..ui-17.xml`、`ui-24-home.xml`（127.0.0.1:16384，2026-12-30 19:56–20:05） |
| 2026-12-30 | D 环境异常 | 未配置 WebDAV 点同步 → toast「同步失败：未配置 WebDAV」（不崩溃）；覆盖安装 1.17.24→1.17.25 保留数据（pv_prefs.xml 仍在、原库可解锁） | `device-evidence.txt`、`ui-04-newmenu.xml`、`pre-install-ui.xml` |
| 2026-12-30 | I 兼容性/手工 | Android 自动填充服务 `com.passvault.app/.autofill.PassVaultAutofillService` 启用后被系统识别为 defaultService（dumpsys autofill：Service Label「PassVault 自动填充」） | `device-evidence.txt`（20:05） |

## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
| 2026-12-30 | Android 设置→备份与导入导出→导出 KDBX/JSON/CSV 到 SAF（下载目录）得到 0 字节文件（上轮 19:32/19:34 的 0 字节文件同因）；logcat：`UriGrantsManagerService: For security reasons, the system cannot issue a Uri permission grant to content://com.android.providers.downloads.documents/document/N [user 0]; use startActivityAsCaller() instead` + `DownloadStorageProvider ... requires android.permission.MANAGE_DOCUMENTS, or grantUriPermission()`；重启模拟器后仍复现，dumpsys activity permissions 为空（系统未 grant） | 证据 `round-20261230-1932/device-evidence.txt`、`ui-20-saf.xml`、`ui-25-saf2.xml`；复现步骤：设置→备份与导入导出→导出 CSV→仍要导出→保存→`ls -la /sdcard/Download/passvault-*` 全 0 字节 | 未修：根因在 MuMu Android 15 系统层（UriGrantsManagerService 拒绝 system uid 来源的 URI grant），非 App 代码；下轮评估 MediaStore Downloads 兜底方案或在真机验证 |

## flaky 用例
| 用例 | 现象 | 处理 |
|---|---|---|

## 性能基线
| 指标 | 值 | 设备/版本 | 日期 |
|---|---|---|---|

## 两端测试总数基线
| 端 | 总数 | 日期 | 版本 |
|---|---|---|---|
| Android 单测 | 362 | 2026-12-30 | v1.17.25 / versionCode 103 |
| 浏览器扩展 | 715（9 套件：fields 80 / vault-ops 99 / favicon 35 / update 32 / kdbx-roundtrip 55 / webdav 51 / edge-cases 82 / service-worker 207 / browser-e2e 74） | 2026-12-30 | 0.4.23 |

## 轮次记录
| 日期 | commit | tag | CI（release.yml） | 产物验收 / 实测 |
|---|---|---|---|---|
| 2026-12-30 | e1d1288（扩展）、8e5759f（Android）、本轮台账另 commit | ext-v0.4.23、v1.17.25 | ext-v0.4.23 run 52743069501 success；v1.17.25 run 52743568910 success | ext zip digest sha256:4157e27fc0080c8cd37bf167be228d7c67978424f5279b726dc90945cd1362c2 一致，manifest 0.4.23；雨见目录 16 文件与 dist 字节一致（备份 ~/.capy/work/rainsee-ext-backup-0.4.22，exclude_matches/crx-shim.js/.crx_storage_patch/runtime version 0.4.23 已恢复）；APK digest sha256:0d2b23b1a92be57f93aa55311726c16d7808dee27c786afcd3531c4861c90584 一致，apksigner SHA-256 a071dacd4d539424a4e8302c33220c6048e96d4291d2fa2bf508a051ae36c049，16384 安装后 versionName 1.17.25/versionCode 103，无 FATAL/ANR |
