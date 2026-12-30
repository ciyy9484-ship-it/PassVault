# PassVault 测试台账

更新时间：2026-12-30 21:12 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> 从 2026-12-30 19:30 这一轮开始，每轮按提示词要求更新本文件并单独 commit。
> **本台账是累积记录：每轮在对应表里追加新行，不删除、不覆盖历史行。**

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2026-12-30 20:39–21:12 | 第 3 轮 | H 规模与性能（自选主攻）：2000 条库两端性能基准（扩展 listItems 7.6ms / 搜索 4.4ms / audit 9.9ms / match 25ms / 导出 JSON 17.5ms / 导入 18.4ms / CSV 导出 10.8ms / 导入 39.3ms / 指纹+SHA256 17ms / kdbx encode 447ms / decode 532ms）；畸形 Markdown/图片引用 fuzz 发现 O(n²) 回溯（420KB 未闭合 `![a](monica-image://x` 重复：扩展 render 7.3s、extractImageIds 7.5s、`[a](https://x` render 4.5s；Android extractImageIds 72s、Md.plain/Md.build 同受影响）并修复到 1~4ms / 0.09s。G 跨端互操作（必选）：两端 `Md.plain` / `extractImageIds` 对 10 个共享笔记样本（图片引用、未闭合畸形、非法 id、emoji、去重）输出逐条一致（`interop/note-markdown-cases.json`）；合并规则（mergeVaults 扩展 vs Android）源码对比一致。D 环境与异常（必选，清遗留）：SAF 导出被 MuMu ROM 拒绝 URI grant 生成 0 字节文件 → 1.17.27 核对落盘字节数失败后回退 MediaStore.Downloads 写下载目录，模拟器实测 JSON 3273 字节 / 11 条、CSV 596 字节成功。B 畸形输入（附带）：markdown 各类畸形串（`[`、`*`、`**`、`~~`、反引号、表格、标题、列表 200KB 级）均线性。 | 修 2 个问题（ext-v0.4.25：笔记 markdown/图片引用 O(n²) 正则；v1.17.27：Android 同类 O(n²) + SAF 导出下载目录兜底）；两端全量绿（扩展 739、Android 373）；SAF 0 字节系统层遗留已兜底 |
| 2026-12-30 19:32–20:06 | 第 1 轮（建账后首轮） | G 跨端互操作（必选）：扩展 0.4.22 导出 JSON/CSV/KDBX → Android 导入 → 再导出 → 扩展导入；KDBX 保存-重开-再保存幂等。D 环境与异常（必选）：WebDAV MOVE 不可用回退、未配置同步、SAF 导出权限、覆盖安装保留数据。A 功能边界：导入导出、TOTP、编辑/删除/回收站恢复、Android 模拟器 UI 端到端（新建→编辑→TOTP→删除→恢复→导出尝试） | 修 3 个问题（ext-v0.4.23 ×2、v1.17.25 ×1）；两端全量绿（扩展 715、Android 362）；发现模拟器 SAF 导出 0 字节问题记未修候选 |
| 2026-12-30 20:09–20:40 | 第 2 轮 | G 跨端互操作（必选）：同一份畸形 Bitwarden JSON（`bw-malformed.json`，10 条含 8 类字段类型错误）两端解析逐条一致（9 条保留 / skipped 1 / 字段一致）；Android 1.17.26 导入后 App 缓存 10 条与扩展输出一致；otpauth `#fragment` 动态码两端一致（195289 / 406507）。C 并发（必选）：慢 WebDAV 下 `pv:sync` 与 `pv:clear-local` 并发，清空后会话/缓存/基线不被写回。B 畸形与恶意输入（自选主攻）：畸形 JSON 字段类型（`uris:[null]`、`login`/`card`/`identity` 非对象、`fields` 非数组/对象、`name`/`favorite` 非原始值、`folderId` 数字、根级 `encrypted`/`folders`/`items` 类型错、根为数组/字符串/null）、otpauth URI `#fragment` 与百分号编码 label/issuer；另核对自动填充域名匹配两端规则、KDBX 解码健壮性（未发现问题）。F 安全隐私（附带）：清空数据后主密码会话不复活 | 修 3 个问题（ext-v0.4.24 ×2：并发清空竞态、畸形 JSON 口径；v1.17.26 ×2：畸形 JSON 容错、TOTP fragment）；两端全量绿（扩展 733、Android 365）；SAF 导出 0 字节遗留复测仍复现（MuMu 系统层） |

## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| 历史修复（台账建立前） | 见 RELEASE_NOTES.md（v1.17.22–v1.17.24、ext-v0.4.22 及之前） | — | — |
| 扩展 popup「备份与导入导出」自动识别导入 KDBX 必然失败（报「不是 passvault 文件（缺少 PVLT 标识）」） | service-worker.js `isKdbxBytes` 检查的是 `03 9F 02 00` 而非 KDBX 魔数 `03 D9 A2 9A`，.kdbx 被当成 .pvault 解密 | e1d1288 | ext-v0.4.23 |
| 不支持 MOVE 的 WebDAV 服务器每次上传都残留 `passvault.kdbx.upload-*` 临时文件 | webdav.js `putKdbx` 在 MOVE 失败回退直接 PUT（及读不到校验值改走条件 PUT）成功后未删除临时文件（Android 端会删） | e1d1288 | ext-v0.4.23 |
| Android 导入 Bitwarden JSON/CSV 后 `fields` 残留空字符串（`username:""`/`url:""` 等），与扩展导入、KDBX 读回形态不一致，收敛前编辑再同步可能误判「双方都改」复制冲突副本 | `Interop.parseBwJsonItem` 与 `Interop.importCsv` 未清理空字段（扩展端会清理） | 8e5759f | v1.17.25 |
| 扩展：慢 WebDAV 同步进行中点「清空本机数据」，清空后解锁会话（含主密码）/缓存/同步基线又被写回（等于没清）；解锁途中清空同样被解锁结果写回 | `service-worker.js` 的 `pv:clear-local` / `pv:unlock` 不在 `withVaultWriteLock` 写锁里，在途同步/解锁完成后 `setSession`/`setCache`/`setBaseHashes` 又写回 storage | c56b854 | ext-v0.4.24 |
| Bitwarden JSON 导入：单条里 `login`/`card`/`identity`/`fields`/`uris` 类型不对会丢掉整条（如 `"uris":[null]`、`"login":"oops"`、`"fields":{}`），根级 `encrypted`/`folders`/`items` 类型不对会让整个导入失败（扩展端只忽略该字段/照常导入）；扩展 `opt()` 对对象/数组返回 `"[object Object]"`（导入垃圾标题条目）、根为数组返回空、skipped 不含空 name 条目 | Android `Interop.parseBwJsonItem`/`importBitwardenJsonExt` 直接 `jsonObject`/`jsonArray` 抛异常；扩展 `interop.js` `opt()`/`importBitwardenJson` 口径与 Android 不一致 | b2d4e43（Android）、c56b854（扩展） | v1.17.26 / ext-v0.4.24 |
| Android otpauth TOTP URI 的 `#fragment` 被并进密钥算出错误动态码（`?secret=JBSWY3DPEHPK3PXP#frag` → 密钥多出 FRAG）；百分号编码的 Steam label（`%53team:user`）识别不成 `steam://`（与扩展不一致） | `Totp.normalizeSecret` 取 `?` 后整段当查询串未截断 `#`；label 未做 URL 解码 | b2d4e43 | v1.17.26 |
| 笔记 Markdown / 图片引用在未闭合引用文本上 O(n²) 回溯卡死：420KB `![a](monica-image://x` 重复文本扩展 `md.render` 7.3s、`extractImageIds`（每次保存/同步编码调用）7.5s、`[a](https://x` 重复 `md.render` 4.5s；Android `extractImageIds` 72s，`Md.plain`（笔记卡片预览）/`Md.build` 同受影响 | `markdown.js` IMAGE_RE/LINK_RE/plain、`types.js` IMAGE_REF_RE、`KdbxVault.extractImageIds`、`Markdown.kt` 链接与 plain 正则用 `[^)\s]+` / `[^)]*`，能越过下一个 `![` / `[` 一路扫到串尾，每个起点都扫一遍；popup 移除图片引用正则未排除 `[` | 01f9cf6（扩展）、24c9109（Android） | ext-v0.4.25 / v1.17.27 |
| Android SAF 导出被系统拒绝 URI grant 时得到 0 字节文件（MuMu Android 15 实测：DocumentsUI 创建的 URI 写入抛 SecurityException） | 系统层拒绝 grant，App 直接 toast 导出失败，用户拿不到文件 | 24c9109（`ExportSink` 核对落盘字节数失败后回退 MediaStore.Downloads 写下载目录，API 29+ 无需权限） | v1.17.27 |

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2026-12-30 | G 跨端互操作 | 扩展导出 Bitwarden JSON/CSV/KDBX → Android 导入 → 再导出 → 扩展导入：条目数/字段/自定义字段/受保护字段/TOTP/tags/收藏/时间戳一致；KDBX「保存-重开-再保存」字段/entries/标签/删除标记不漂移 | `CrossEndInteropTest` 4 项全过（样本在 `android/app/src/test/resources/interop/`，由扩展 interop.js/kdbx.js 生成）；证据 `~/.capy/work/passvault-test-evidence/round-20261230-1932/interop/`（gen-ext-samples.mjs / verify-ext-imports-android.mjs / android-* 文件） |
| 2026-12-30 | A/F 功能与安全 | TOTP 跨端输出一致：JBSWY3DPEHPK3PXP 同一 30s 窗口 Android 详情页 071321 == 扩展 totp.js 071321；Android UI 端到端新建→编辑（备注 edited-by-e2e）→删除→回收站恢复→主页恢复，重启后数据仍在 | `ui-05..ui-17.xml`、`ui-24-home.xml`（127.0.0.1:16384，2026-12-30 19:56–20:05） |
| 2026-12-30 | D 环境异常 | 未配置 WebDAV 点同步 → toast「同步失败：未配置 WebDAV」（不崩溃）；覆盖安装 1.17.24→1.17.25 保留数据（pv_prefs.xml 仍在、原库可解锁） | `device-evidence.txt`、`ui-04-newmenu.xml`、`pre-install-ui.xml` |
| 2026-12-30 | I 兼容性/手工 | Android 自动填充服务 `com.passvault.app/.autofill.PassVaultAutofillService` 启用后被系统识别为 defaultService（dumpsys autofill：Service Label「PassVault 自动填充」） | `device-evidence.txt`（20:05） |
| 2026-12-30 | B/A 自动填充匹配 | 扩展 `match.js` normalizeDomain/baseDomain/scoreItem 与 Android `AutofillMatcher.kt` 逐条对比：多租户后缀、双段 TLD、IPv4 整串、punycode 中文域名、`@` 邮箱、尾点、端口、`androidapp://` 规则一致（未发现分歧） | 源码对比 `match.js` / `AutofillMatcher.kt` / `UrlPolicy.kt` |
| 2026-12-30 | B 畸形 KDBX/缓存 | `KdbxVault.decodeResult` 单条损坏只跳过并记 skippedIds（同步保留本地对应条目）；`PV_Data` 非法 JSON 回退空；时间戳 `toLongOrNull` 回退 KDBX 时间；`VaultCrypto.decrypt` 校验长度/魔数/版本/迭代数（10000..2000000），异常映射 BadPassword/Format | 源码核对 `VaultCrypto.kt` / `KdbxVault.kt`；全量 365 通过 |
| 2026-12-30 | C 并发 Android | `syncNow` 的 `session/authGeneration` 校验、`SyncMergeSession` 412 重试基线、`bwPushChanges` 的 `bwRequestMutex`/`bwSessionEpoch`、`writeCache` 的 generation+mutex 原子替换均已在既有轮次加固，本轮未发现新竞态 | 源码核对 `App.kt` / `VaultStore.kt`；全量 365 通过 |
| 2026-12-30 | G 跨端互操作 | 两端 `Md.plain` / `extractImageIds` 对 10 个共享笔记样本（图片引用、未闭合畸形、非法 id `bad!id`、空 id、emoji、多图去重、标题/列表/引用/代码块）输出逐条一致；`mergeVaults`（扩展 service-worker vs Android App）冲突副本/删除优先/基线判定源码逐分支一致 | 样本 `android/app/src/test/resources/interop/note-markdown-cases.json`（生成器 `round-20261230-2039/interop/gen-md-cases.mjs`）；`MarkdownTest` 跨端断言通过 |
| 2026-12-30 | H/B 畸形 Markdown fuzz | 扩展 markdown 对 `[`×100k、`![`×50k、`*`×100k、`**a`×50k、`~~a`×50k、反引号×100k、`[a](`×50k、表格 10k 行、标题 50k、列表 50k、纯文本 200KB 均线性（1~163ms）；Android 既有 `build renders inline markers and survives many of them` 通过 | `round-20261230-2039/bench/bench-markdown-fuzz-result.txt` / `-after.txt` |

## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
| 2026-12-30 | Android 设置→备份与导入导出→导出 KDBX/JSON/CSV 到 SAF（下载目录）得到 0 字节文件（上轮 19:32/19:34 的 0 字节文件同因）；logcat：`UriGrantsManagerService: For security reasons, the system cannot issue a Uri permission grant to content://com.android.providers.downloads.documents/document/N [user 0]; use startActivityAsCaller() instead` + `DownloadStorageProvider ... requires android.permission.MANAGE_DOCUMENTS, or grantUriPermission()`；重启模拟器后仍复现，dumpsys activity permissions 为空（系统未 grant）。**第 2 轮（v1.17.26）复测仍复现**：20:37 导出 JSON 生成 `passvault-20261230 (1).json` 0 字节，logcat 同样 UriGrantsManagerService + DownloadStorageProvider SecurityException（document/6） | 证据 `round-20261230-1932/device-evidence.txt`、`ui-20-saf.xml`、`ui-25-saf2.xml`、`round-20261230-2009/device-evidence.txt`、`ui-18..ui-20`；复现步骤：设置→备份与导入导出→导出 CSV/JSON→仍要导出→保存→`ls -la /sdcard/Download/passvault-*` 全 0 字节 | 已兜底（v1.17.27，24c9109）：根因在 MuMu Android 15 系统层（UriGrantsManagerService 拒绝 system uid 来源的 URI grant），App 现在核对落盘字节数失败后回退 `MediaStore.Downloads` 写下载目录并 toast 提示；模拟器实测 21:07 JSON 兜底文件 3273 字节 / 11 条、21:08 CSV 596 字节，SAF 目标文件仍 0 字节（系统层）；KDBX/.pvault 走同一 runExport 路径未单独实测 |
| 2026-12-30 | Android 解锁失败冷却用墙钟 `Prefs.unlockUntil`（`System.currentTimeMillis`），手动修改系统时间可绕过或延长冷却 | 解锁页多次输错密码后把系统时间往后/往前调；源码 `Prefs.unlockUntil` / `App.unlockWithPassword` | 未修：需系统时间修改权限，低概率；下轮 D/F 候选 |
| 2026-12-30 | 扩展 `pv:config-save`（切换/修改 WebDAV 配置）不在写锁里，与在途同步/解锁并发时可能以旧配置完成写回 | `service-worker.js` HANDLERS['pv:config-save'] → `saveConfig`；慢 WebDAV 下改配置并同步 | 未修：需慢网+多窗口操作，下轮 C 候选 |

## flaky 用例
| 用例 | 现象 | 处理 |
|---|---|---|

## 性能基线
| 指标 | 值 | 设备/版本 | 日期 |
|---|---|---|---|
| 扩展 2000 条库：listItems（全部/按标题）、搜索、audit.audit、matchByDomain、导出 JSON、导入 JSON、导出 CSV、导入 CSV、JSON clone、saveItemIntoVault、指纹+SHA256×2000、kdbx.encode、kdbx.decode | 7.6ms / 4.4ms / 9.9ms / 25.1ms / 17.5ms / 18.4ms / 10.8ms / 39.3ms / 13.4ms / 0.6ms / 17.0ms / 447ms / 532ms（Node 22，2000 条 password，约 1KB/条） | 扩展 0.4.25 源码（Node bench） | 2026-12-30 |
| 扩展 markdown 畸形串（420KB `![a](monica-image://x` 重复 / 260KB `[a](https://x` 重复）render、plain、extractImageIds | 修前 7335ms / 4556ms / 3233ms / 7451ms → 修后 2.2ms / 1.3ms / 1.3ms / 0.7ms | 扩展 0.4.25 | 2026-12-30 |
| Android MarkdownTest 未闭合引用用例（420KB 图片引用 + 260KB 链接引用，extractImageIds/Md.plain/Md.build） | 修前 72136ms → 修后 88ms（整用例） | Android v1.17.27（JVM 单测） | 2026-12-30 |

## 两端测试总数基线
| 端 | 总数 | 日期 | 版本 |
|---|---|---|---|
| Android 单测 | 362 | 2026-12-30 | v1.17.25 / versionCode 103 |
| 浏览器扩展 | 715（9 套件：fields 80 / vault-ops 99 / favicon 35 / update 32 / kdbx-roundtrip 55 / webdav 51 / edge-cases 82 / service-worker 207 / browser-e2e 74） | 2026-12-30 | 0.4.23 |
| Android 单测 | 365 | 2026-12-30 | v1.17.26 / versionCode 104 |
| 浏览器扩展 | 733（9 套件：fields 80 / vault-ops 113 / favicon 35 / update 32 / kdbx-roundtrip 55 / webdav 51 / edge-cases 82 / service-worker 211 / browser-e2e 74） | 2026-12-30 | 0.4.24 |
| Android 单测 | 373 | 2026-12-30 | v1.17.27 / versionCode 105 |
| 浏览器扩展 | 739（9 套件：fields 80 / vault-ops 119 / favicon 35 / update 32 / kdbx-roundtrip 55 / webdav 51 / edge-cases 82 / service-worker 211 / browser-e2e 74） | 2026-12-30 | 0.4.25 |

## 轮次记录
| 日期 | commit | tag | CI（release.yml） | 产物验收 / 实测 |
|---|---|---|---|---|
| 2026-12-30 | e1d1288（扩展）、8e5759f（Android）、本轮台账另 commit | ext-v0.4.23、v1.17.25 | ext-v0.4.23 run 52743069501 success；v1.17.25 run 52743568910 success | ext zip digest sha256:4157e27fc0080c8cd37bf167be228d7c67978424f5279b726dc90945cd1362c2 一致，manifest 0.4.23；雨见目录 16 文件与 dist 字节一致（备份 ~/.capy/work/rainsee-ext-backup-0.4.22，exclude_matches/crx-shim.js/.crx_storage_patch/runtime version 0.4.23 已恢复）；APK digest sha256:0d2b23b1a92be57f93aa55311726c16d7808dee27c786afcd3531c4861c90584 一致，apksigner SHA-256 a071dacd4d539424a4e8302c33220c6048e96d4291d2fa2bf508a051ae36c049，16384 安装后 versionName 1.17.25/versionCode 103，无 FATAL/ANR |
| 2026-12-30 | c56b854（扩展）、b2d4e43（Android）、本轮台账另 commit | ext-v0.4.24、v1.17.26 | ext-v0.4.24 run 52748605700 success；v1.17.26 run 52749148875 success | ext zip digest sha256:8912771fe9e8ae3ae70ca78df5985bb6748cdbc7a082881c8180b71b257ca45e 一致，manifest 0.4.24；雨见目录 16 文件与 dist 字节一致（备份 ~/.capy/work/rainsee-ext-backup-0.4.23，exclude_matches/crx-shim.js/.crx_storage_patch/runtime version 0.4.24 已恢复）；APK digest sha256:cf3b22e5cad362d8cfdb8cfb8de45c05b459317adf4dbd1007eb73c5a048c64d 一致，apksigner SHA-256 a071dacd4d539424a4e8302c33220c6048e96d4291d2fa2bf508a051ae36c049，16384 安装后 versionName 1.17.26/versionCode 104；UI 实测：导入 bw-malformed.json 后 App 缓存 10 条与扩展输出逐条一致、TotpFrag 动态码 195289/406507 与扩展一致、SAF 导出 0 字节仍复现、无 FATAL/ANR；证据 ~/.capy/work/passvault-test-evidence/round-20261230-2009/ |
| 2026-12-30 | 01f9cf6（扩展）、24c9109（Android）、本轮台账另 commit | ext-v0.4.25、v1.17.27 | ext-v0.4.25 run 52753940843 success；v1.17.27 run 52754551595 success | ext zip digest sha256:f7eb47ff6ba61d9928ef87dd7ec3395ba1743cf7b4cdf3c4150ad8c4e218951e 一致，manifest 0.4.25；雨见目录 16 文件与 dist 字节一致（备份 ~/.capy/work/rainsee-ext-backup-0.4.24，exclude_matches/crx-shim.js/.crx_storage_patch/runtime version 0.4.25 已恢复）；v1.17.27 Release 同时含 APK 与扩展 zip（zip digest 607a6846…a5e88，与 dist 17/17 一致，digest 与 ext-v0.4.25 不同只因 zip 时间戳）；APK digest sha256:82a9da30392ef094277737036725288293c35e492f728b9746461f5cd93b3298 一致，apksigner SHA-256 a071dacd4d539424a4e8302c33220c6048e96d4291d2fa2bf508a051ae36c049，16384 安装后 versionName 1.17.27/versionCode 105；UI 实测：SAF 导出 JSON 兜底文件 passvault-20261230-210739.json 3273 字节 / 11 条、CSV 兜底 596 字节，SAF 目标 0 字节（MuMu 系统层），无 FATAL/ANR；证据 ~/.capy/work/passvault-test-evidence/round-20261230-2039/ |
