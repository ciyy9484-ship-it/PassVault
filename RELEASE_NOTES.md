# PassVault v1.17.104

第 125 轮：KDBX 3.1 的 TransformRounds 安全上限检查修复（与扩展 0.4.80 同改）。

## 修复

- **KDBX 3.1 的 TransformRounds 无安全上限检查（第 125 轮，跨端对比 + 共享向量发现，两端同修）**：`KdbxVault.assertSafeKdf` 的 KDBX 3.x 分支只匹配旧签名 `0xb54bfb66/0xb54bfb65` 且按头部字段 5 读取 rounds——但 KDBX 3.1 与 KDBX4 同签名 `0xb54bfb67`（major=3）走不到 KDBX4 分支（要求 major>=4），且字段 5 是 32 字节 TransformSeed（字段 6 才是 8 字节 TransformRounds）。恶意 KDBX 3.1 设 TransformRounds=10,000,001 不被拒绝而实际迭代（Android 777ms 后报「KDBX 主密码不正确」），10^15 级别会卡死打开/导入/同步。修复：KDBX 3.x 分支匹配 `0xb54bfb67 && major in 2..3`（及旧签名 fb66/fb65），改按字段 6 读取 TransformRounds 并与 10,000,000 上限比较。
- 共享向量新增 `interop/corrupt-kdbx3.json`（4 样本：正常 KDBX3.1 成功、rounds=10,000,001 / 高位负数拒绝且 KDF 上限提示、rounds=0 拒绝），两端同读。

## 测试

- CorruptKdbxTest +1 用例：`kdbx3 transform rounds over limit rejected quickly`；修前红 `kdbx31-rounds-10000001 应给出 KDF 上限提示：KDBX 主密码不正确`；反向验证回退再红；修后 Android 全量 549 → 550 项 0 失败。
- 扩展 kdbx-roundtrip 376 → 386 项（step23 同读共享向量）；修前红 `kdbx31-rounds-10000001 应给出 KDF 上限提示：保险库密码错误`；扩展全量 2106 项 0 失败（ext-v0.4.80）。

# PassVault v0.4.80

第 125 轮：KDBX 3.1 的 TransformRounds 安全上限检查修复（两端同改，恶意 KDBX3.1 不再绕过 KDF 上限）。

## 修复

- **KDBX 3.1 的 TransformRounds 无安全上限检查（第 125 轮，跨端对比 + 共享向量发现，两端同修）**：`assertSafeKdf` 的 KDBX 3.x 分支只匹配旧签名 `0xb54bfb66/0xb54bfb65` 且按头部字段 5 读取 rounds——但 KDBX 3.1 与 KDBX4 同签名 `0xb54bfb67`（major=3）走不到 KDBX4 分支（要求 major>=4），且字段 5 是 32 字节 TransformSeed（字段 6 才是 8 字节 TransformRounds）。结果恶意 KDBX 3.1 设 TransformRounds=10,000,001 不被拒绝而实际迭代（扩展 443ms 后报「保险库密码错误」、Android 777ms 后报「KDBX 主密码不正确」），设为 10^15 级别会卡死打开/导入/同步。修复：KDBX 3.x 分支匹配 `0xb54bfb67 && major in 2..3`（及旧签名 fb66/fb65），改按字段 6 读取 TransformRounds 并与 10,000,000 上限比较（Android 端 KdbxVault.kt 同步修改）。
- 共享向量新增 `interop/corrupt-kdbx3.json`（4 样本：正常 KDBX3.1 成功、rounds=10,000,001 / 高位负数拒绝且 KDF 上限提示、rounds=0 拒绝），两端同读。

## 测试

- kdbx-roundtrip 376 → 386 项：新增 step23（KDBX3.1 TransformRounds 上限 4 样本 10 断言）；修前红：`kdbx31-rounds-10000001 应给出 KDF 上限提示：保险库密码错误`（397ms）；反向验证回退修复再红；修后绿 386 通过 0 失败。
- Android CorruptKdbxTest +1 用例（全量 550 项）：修前红 `kdbx31-rounds-10000001 应给出 KDF 上限提示：KDBX 主密码不正确`；反向验证回退再红；修后绿。

# PassVault v1.17.103

第 124 轮：自动填充域名匹配对齐浏览器 WHATWG URL 解析（IPv4 简写 / 反斜杠前导 / 控制字符，共享向量 78 → 114）。

## 修复

- **Android normalizeDomain 与浏览器/扩展不一致（第 124 轮，跨端对比发现）**：`AutofillMatcher.normalizeDomain` 未按 WHATWG URL 解析处理主机名——① IPv4 简写（`127.1`、`0x7f.1`、`2130706433`、`0177.0.0.1`、`127.000.000.001`）扩展/浏览器解析为 `127.0.0.1`，Android 原样保留（`2130706433` 直接丢弃），保存 URL 为简写的条目在 Chromium（webDomain 上报 `127.0.0.1`）匹配不到；② 无 scheme/特殊 scheme 下开头反斜杠（`\example.com`）扩展解析为 `example.com`，Android 丢弃；③ 主机名中 C0/C1 控制字符扩展按解析失败返回 null，Android 原样保留（`exa\u0001mple.com`）。修复：复刻 WHATWG IPv4 parser（十进制/八进制/0x 十六进制、末尾段覆盖剩余字节、`ends in a number` 非法数字串判无效）与两次 ends-in-a-number 检查（IDN 映射前后）；解析前剥离末尾 C0 控制符/空格；特殊 scheme 下开头的 `/` 与 `\` 都当分隔符跳过；主机名控制符（C0/C1/DEL）与 IDN 后 forbidden domain code point（含 `%`）判无效。IDN 差异（`faß.de` → 扩展 `xn--fa-hia.de` vs Android `fass.de`、emoji 域名）需 UTS46 映射，仍记未修候选。

## 测试

- 共享向量 `interop/match-cases.json` normalize 78 → 114 条（新增 36 条：IPv4 简写/进制/越界、反斜杠前导、控制字符、NBSP 等），两端同读；修前红：`normalizeDomain("127.1") expected:<127.[0.0.]1> but was:<127.[]1>`（AutofillLogicTest 失败）；反向验证回退修复再红；修后 Android 全量 549 项 0 失败、扩展 edge-cases 347 项 0 失败。

# PassVault v0.4.79

第 122 轮：扩展解锁失败冷却对齐 Android（连续 5 次主密码错误冷却 30 秒，解锁成功清零）。

## 修复

- **扩展解锁无失败次数限制/冷却（第 122 轮，跨端对比发现）**：Android `UnlockCooldown` 在连续 5 次主密码错误后进入 30 秒冷却（提示 `密码错误次数过多，已冷却 30 秒`，冷却期提示 `尝试次数过多，请 N 秒后再试`）；扩展 `unlock()` 可无限尝试（探针 10 次错误均立即返回 `保险库密码错误`，无计数/无冷却）。修复：`unlock` 外层加失败计数与冷却——只对主密码错误计数（网络失败/文件损坏/空密码不计，对齐 Android 仅 `BadPasswordException` 计数），第 5 次失败写入 30 秒冷却并清零计数，冷却期拒绝解锁，解锁成功清除；计数与截止时间存 `storage.local`（`pvUnlockFails`/`pvUnlockUntil`，扩展重载后仍生效）；超过 60 秒的损坏冷却值按 Android `Prefs.unlockUntil` 同口径作废。

## 测试

- service-worker 334 → 352 项：新增 [12c] 18 条断言（4 次失败不冷却、空密码不计数、第 5 次冷却 30 秒、冷却期正确密码被拒、重载后仍冷却、损坏超长冷却值丢弃、解锁成功清零、到期解锁）；修前红 10 失败（342 通过），修后 352 通过 0 失败；反向验证回退冷却包装再红 10。
- 全量 2042 → 2060 项 0 失败。

# PassVault v0.4.78

第 121 轮：旧配置/畸形 pvPrefs 字段类型容错对齐 Android（错误类型回退默认值，不采用 truthy 误判）。

## 修复

- **畸形/旧配置 pvPrefs 字段类型未校验（第 121 轮，跨端对比发现）**：`getPrefs` 直接 `{...DEFAULT_PREFS, ...pvPrefs}`，字段类型错误时原样采用——`autoSync:"false"`/`onlineIcons:"false"`/`keepUnlocked:"false"` 字符串是 truthy 被当作开启，`theme:123`、`autoLockMin:"abc"` 也不回退默认；Android `Prefs.sStr/sBool/sInt` 捕获 ClassCastException 回退默认值（第 102 轮收口）。修复：`getPrefs` 逐字段校验类型——theme 仅接受 system/light/dark 否则 system；autoLockMin 非有限数字或负数回退 0（上限 240）；autoSync/onlineIcons/keepUnlocked 非布尔回退默认（true/false/true）；非对象/数组 pvPrefs 回退默认。

## 测试

- service-worker 328 → 334 项：新增 [12b] 6 条断言（theme 123、autoLockMin "abc"、autoSync/onlineIcons/keepUnlocked 字符串 "false"、非对象 pvPrefs）；修前红 5 失败（329 通过），修后 334 通过 0 失败；反向验证回退 getPrefs 再红 5。
- 全量 2036 → 2042 项 0 失败。

# PassVault v1.17.102

第 120 轮：KDBX 正文损坏/篡改不再误报「主密码不正确」，改为解析失败提示（对齐扩展）。

## 修复

- **损坏/篡改 KDBX 被误报为主密码不正确（第 120 轮，跨端对比发现）**：`KdbxVault.decodeResultInner` 用 message 关键词分类异常，`FormatError$InvalidContent: HMAC for block 0 does not match.` 含子串 `MAC` 命中 `contains("MAC")` → 抛 `KdbxBadPassword`（「KDBX 主密码不正确」）。同一份正文翻转样本（interop/corrupt-kdbx.json flip-body）扩展报文件损坏，Android 却提示密码错误——用户输对密码也被提示主密码不正确（连续 5 次触发冷却锁定）。修复：按 kotpass 异常类型分类——`FormatError`（格式/内容损坏）一律「KDBX 解析失败：…」；`CryptoError`（InvalidKey 等密钥错误）与关键词兜底仍归「KDBX 主密码不正确」。错密码（KDBX4/KDBX3）仍报主密码不正确。

## 测试

- CorruptKdbxTest +1 用例：12 损坏/KDF 样本全部不得归类为主密码不正确（损坏类须「KDBX 解析失败」、KDF 类保留上限提示）+ KDBX4/KDBX3 错密码仍 KdbxBadPassword；修前红：`flip-body 是损坏/格式错误，不应提示主密码不正确：KDBX 主密码不正确`；反向验证回退 FormatError 分支再红；修后绿。
- Android 单测 548 → 549 项 0 失败。

# PassVault v0.4.77

第 120 轮：损坏/截断 KDBX 打开失败给出中文损坏提示（对齐 Android 解析失败分类），共享损坏向量接入扩展测试。

## 修复

- **损坏/截断 KDBX 错误提示透出英文底层信息（第 120 轮，跨端对比发现）**：kdbxweb 对空文件/截断/坏魔数/正文篡改/坏版本抛英文内部错误（`Error FileCorrupt: not enough data`、`Offset is outside the bounds of the DataView`、`Error BadSignature`、`Error InvalidVersion` 等），offscreen `friendlyError` 仅把含 password/key/mac… 的映射为「保险库密码错误」，其余原样展示；Android `KdbxVault` 统一「KDBX 解析失败：…」。修复：`kdbx.decode`/`collectBinaries` 的 `Kdbx.load` 错误统一经 `mapLoadError` 映射——密码类（`InvalidKey`）→「保险库密码错误」，格式/损坏类 →「KDBX 文件损坏或格式不正确」，KDF 超限提示保持原样。

## 测试

- kdbx-roundtrip 338 → 376 项：新增 step22 读共享向量 `interop/corrupt-kdbx.json`（12 样本，此前仅 Android 读取）：12/12 拒绝且损坏类中文提示、KDF 3 样本保留上限提示、错密码仍提示「保险库密码错误」；修前红：`empty 损坏类应提示中文损坏文案：Error FileCorrupt: not enough data`；反向验证回退映射后再红；修后绿。
- 全量 1998 → 2036 项 0 失败。

# PassVault v0.4.76

第 119 轮：本地缓存写入失败时明确提示「本地保存失败」（对齐 Android），不再谎称已保存到本地缓存。

## 修复

- **本地模式/关闭自动同步 + 本机存储写失败时静默丢数据（第 119 轮，跨端对比发现）**：`setCache` 在 storage.local 写入失败（配额不足/只读）时返回 false 被调用方忽略，`mutateVault`（保存条目/删除/恢复等）与 `saveLogin` 仍返回 `ok:true` 且 warning 写「变更只保存在本地缓存」——实际缓存未更新，浏览器重启/扩展重载后修改丢失（探针实测 3 条 → 重启后回到 2 条）。Android 端在本地缓存写失败时会明确 toast「本地保存失败：修改未写入本机存储（…）」+ 首页横幅（`LOCAL_SAVE_FAIL_PREFIX`，第 114 轮真机 files 555 只读验证）。扩展对齐：`setCache` 失败时 warning 改为 `本地保存失败：修改未写入本机存储（存储空间不足或只读），重启后将丢失`（popup 以 error 样式 toast 展示）；上传失败降级路径同样拼接该提示。

## 测试

- service-worker 324 → 328 项：本地模式配额不足保存条目/保存登录、关闭自动同步配额不足保存、上传失败+本地缓存失败 4 条断言；修前 324 通过 4 失败，修后 328 通过 0 失败。
- 全量 1994 → 1998 项 0 失败。

# PassVault v0.4.75

第 118 轮：自动填充域名匹配对齐 Android（URL 路径/查询里带 `://` 不再解析失败）。

## 修复

- **条目 URL 的路径/查询里含 `://` 时扩展不匹配站点（第 118 轮，跨端对比发现）**：`normalizeDomain` 原来用 `text.includes('://')` 判断是否带协议，`example.com/login?next=https://foo.com` 这类裸地址会被整串交给 `new URL()` 解析失败返回 null，扩展不弹填充候选；Android `normalizeDomain` 只在开头是合法 scheme 时才按完整 URL 解析，同样输入解析出 `example.com`。改为只认开头的合法 scheme（`/^[a-zA-Z][a-zA-Z0-9+.-]*:\/\//`），与 Android 及浏览器地址栏口径一致。

## 测试

- 共享向量 `interop/match-cases.json` normalize 73 → 78 条（新增 `example.com/login?next=https://foo.com`、`example.com/path://x`、`example.com?x=://y`、`example.com#://`、`example.com/a://b`，两端同读）；修前 edge-cases 342 通过 5 失败，修后 347 通过 0 失败（反向回退再红 5）。
- 全量 1989 → 1994 项 0 失败。

# PassVault v0.4.74

用户反馈修复：保存密码不再等云端同步（3 秒+ → 即时反馈）；设置全部在 popup 悬浮窗内完成。

## 改进

- **保存密码从 3 秒+ 降到即时反馈（用户反馈）**：`pv:save-login` 改为本地优先——先在本地会话应用登录并立即返回（`syncing: true`），WebDAV 合并/上传交给后台写队列（`scheduleSaveSync`：先把本地修改写入加密缓存兜底，再执行完整同步；失败时标记离线并保留本地缓存）。此前每次保存都要同步等「GET 远端 → 解密 → 合并 → 重新加密 → COPY 备份 + PUT 临时文件 → PROPFIND 复核 → MOVE → 回读校验」5 次网络往返 + 两次 Argon2 密钥派生，在真实云盘上普遍 3 秒以上。
- **设置不再打开独立页面（用户反馈）**：popup 顶部「设置」按钮与底部「设置 / 本地导入」链接改为在悬浮窗内操作——已解锁时切到设置 tab；未解锁（首次使用）时打开悬浮窗内「设置」子页，可直接配置 WebDAV（服务器地址/账号/密码/目录 + 测试连接 + 保存配置）、本地导入（.kdbx/.pvault 导入并解锁）与检查更新。options 页面保留（扩展管理页入口不变）。

## 测试

- service-worker 320 → 324 项：离线保存断言改为「立即返回 syncing:true + 后台同步失败保留本地 + 队列排空后远端合并结果」；新增后台同步等待断言。
- browser-e2e 115 → 119 项：未解锁时 popup 内设置子页（WebDAV/本地导入/不打开新页面/返回锁屏）、已解锁顶部设置按钮切到设置 tab。
- 全量 1981 → 1989 项 0 失败。

# PassVault v1.17.101

第 117 轮：导出改为直接写系统下载目录（修复 SAF 0 字节占位文件；v1.17.100 的清理方案真机复测无效）。

## 修复

- **SAF 导出在 Download 目录残留 0 字节占位文件（第 117 轮，替代 v1.17.100 的 cleanup 方案）**：真机复测 v1.17.100 发现 MuMu Android 15 的 DocumentsUI 创建的是 DownloadStorageProvider 文档（`content://com.android.providers.downloads.documents/document/N`），系统 UriGrantsManagerService 拒绝给该 URI 发 grant（`For security reasons, the system cannot issue a Uri permission grant`），App 打开输出流与 `contentResolver.delete(uri)` 都抛 SecurityException（需要 `MANAGE_DOCUMENTS` 或 `grantUriPermission()`），因此 cleanup 删不掉占位文件。改为导出不再走 SAF `CreateDocument` 选择器：`exportDirect` 直接写 `MediaStore.Downloads`（`passvault-<时间戳>.<ext>`），toast 提示文件名与下载目录；JSON/CSV 的明文确认对话框保留。`ExportSink.write` 的 cleanup 参数保留（无调用方）。

## 测试

- 真机 16384：v1.17.100 导出 JSON 新增 `(14).json` 0B 占位 + `passvault-20270102-221539.json` 1089077B；v1.17.101 导出 JSON 只新增 `passvault-20270102-<ts>.json`（无 0B 文件）。
- Android 全量 548 项 0 失败。

# PassVault v1.17.100

第 117 轮：SAF 导出回退下载目录后删除 0 字节占位文档。

## 修复

- **SAF 导出在 Download 目录残留 0 字节占位文件（第 117 轮）**：部分 ROM（MuMu Android 15）的 DocumentsUI 在 CreateDocument 后先创建 0 字节文档，App 打开输出流失败或写入不完整时回退 MediaStore.Downloads 写正式文件，但 SAF 留下的 0 字节占位文件仍留在 Download 目录（`passvault-*.pvault/.json/.csv` 各一份）。`ExportSink.write` 新增可选 `cleanup` 回调（主目标失败后无论回退成败都调用，回调异常吞掉不影响结果），`runExport` 传入 `contentResolver.delete(uri, null, null)` 删除占位文档；主目标写成功时不清理。

## 测试

- 新增 `ExportSinkTest` 3 项：回退后清理占位文档、主目标成功不清理、cleanup 异常不掩盖回退失败；Android 全量 545 → 548 项 0 失败。
- 反向验证：先加 `cleanup` 参数不调用 → 2 项 FAILED（`AssertionError`），补上调用后全绿。

# PassVault v1.17.99

第 114 轮：WebDAV retry=false 调用点网络异常不再重试（与扩展对齐）。

## 修复

- **WebDAV retry=false 调用点连接中断仍重试一次（第 114 轮，跨端不一致）**：`WebDavClient.execute` 的 `retry=false` 只跳过 5xx 重试，`IOException` 仍走 `repeat(2)` 重试一次；扩展 `webdav.js request` 在 `opts.retry === false` 时 `attempts = 1` 不重试任何错误。临时文件 PUT / MOVE / COPY / DELETE / 新建 PUT 等非幂等或一次性调用在弱网瞬断时两端行为不一致（Android 重试、扩展直接失败）。改为 `if (attempt == 1 || !retry) throw lastError`。

## 测试

- 新增 `WebDavClientTest` 1 项：临时文件 PUT 首次连接中断（DISCONNECT_AFTER_REQUEST）不重试、抛「网络错误」且请求 1 次；Android 全量 544 → 545 项 0 失败。
- 反向验证：临时去掉 `|| !retry` → 该项 FAILED（`AssertionError`），恢复后全绿。

# PassVault v1.17.98

第 110 轮：WebDAV 连接配置变化/清除时同步基线未失效导致 P0 数据丢失修复（Android；扩展 0.4.73 同轮对齐）。

## 修复

- **清除/更换 WebDAV 配置后残留同步基线，重配指向另一个库时把本地未改条目整批删掉（第 110 轮，P0 数据丢失）**：`clearDavConfig()`（App.kt）只清 Prefs 不删 `sync_base.json`；设置页 `saveDav()` 直接覆盖 `Prefs.setDav` 也不清基线。重配到新库（与旧基线恰有 1 个同 id 条目）时 `mergeVaults` 沿用旧基线，本地未改条目因「远端没有」被判远端删除——真机 16384 v1.17.97 复现本地 1339 项清到 1 项。新增 `VaultStore.clearBaseHashes`；`App.setDavConfig` 在连接目标（地址/账号/目录）变化时清空基线，`clearDavConfig` 清除配置时清空基线；设置页保存配置与从 WebDAV 恢复统一走 `App.setDavConfig`。

## 测试

- 新增 `DavConfigBaselineTest`（4 项）：清除配置删基线、改地址删旧基线、相同目标重存保留基线、配置变更后同 id 远端按首次合并保留本地条目；Android 全量 540 → 544 项 0 失败。
- 反向验证：临时去掉 `clearDavConfig`/`setDavConfig` 的清基线调用 → 3 项 FAILED（`AssertionError`），恢复后全绿。

# PassVault v0.4.73

第 110 轮：WebDAV 连接目标变化时清空同步基线（扩展与 Android v1.17.98 对齐）。

## 修复

- **保存 WebDAV 配置时连接目标变化未清空同步基线（第 110 轮，与 Android 对齐）**：`saveConfig`（service-worker.js）保存配置后，若地址/账号/目录与旧配置不同，调用 `clearBaseHashes()` 删除 `pvBaseHashes`；相同目标重存（如仅改密码）保留基线。与 Android `App.setDavConfig` 同一语义。

## 测试

- `service-worker` 套件新增 [16c]（4 断言）：相同目标保留基线、地址/目录/账号变化清空基线；service-worker 316 → 320，全量 1977 → 1981 项 0 失败。
- 反向验证：临时去掉 `saveConfig` 的清基线调用 → [16c] 3 项 ❌（317 通过 3 失败），恢复后全绿。

# PassVault v1.17.97

第 107 轮：vault.bin 不可读（权限 000）时启动崩溃修复（Android，类别 6 存储与权限异常）。

## 修复

- **vault.bin 权限 000 时 App 启动即崩溃（第 107 轮，B 类别 6 存储与权限异常 + D 存储只读/写满）**：真机 16384 v1.17.96 两次复现：`chmod 000 /data/data/com.passvault.app/files/vault.bin` 后冷启动 → 锁屏组合期 `App.hasLocalCache()`（LockScreen.kt:57）→ `VaultStore.readCache`（VaultStore.kt:23）直接 `readBytes()` 抛 `FileNotFoundException: open failed: EACCES (Permission denied)` → `FATAL EXCEPTION: main`，系统弹「“密码保险库”屡次停止运行」，无法进入 App。`VaultStore.readCache` 抽出 `readCacheFile` 并捕获读异常按「无本地缓存」返回 null（与 `readBaseHashes` 既有的 try-catch 兜底一致）；锁屏可正常打开（无缓存时显示「从 WebDAV 恢复」），权限恢复后解锁 1339 项正常。

## 测试

- 新增 `VaultStoreTest`（3 项）：正常文件读取、空/缺失返回 null、注入 EACCES 读异常返回 null（真机 chmod 000 等价）、目录返回 null；Android 全量 537 → 540 项 0 失败。
- 反向验证：临时去掉 `readCacheFile` 的 try-catch → `readCacheFile_returnsNullWhenReadFails` FAILED（`java.io.FileNotFoundException`）；恢复后全绿。
- 真机 16384：v1.17.96 `chmod 000 vault.bin` → FATAL（`VaultStore.readCache(VaultStore.kt:23) ← App.hasLocalCache(App.kt:339) ← LockScreen(LockScreen.kt:57)`）；v1.17.97 复测不崩、锁屏可见、恢复 600 后解锁 1339 项 0 FATAL。

# PassVault v1.17.96

第 106 轮：自动填充空白凭据判定两端对齐（Android 修复；扩展 0.4.72 同轮对齐，新增共享向量回归）。

## 修复

- **自动填充：空白用户名/密码/TOTP 的判空口径两端不一致（第 106 轮，A 跨端对比 I 真实自动填充触发）**：Android `CredentialFieldPlan.build` 用 Kotlin `isNotBlank()`（不把 BOM 当空白、却把 U+001C–1F 当空白），扩展 `content.js` 用 JS truthy（只把空串当空）→ 纯空格密码扩展会填入空格、Android 不填；BOM-only 密码 Android 会填入 BOM；U+001C-only 密码 Android 不填而扩展填。两端统一按 JS `String.prototype.trim() === ''` 判空（Android `JsText.isBlank`、扩展新增 `fields.fillValue`），非空值原样填入（不 trim）。

## 测试

- 新增共享向量 `interop/fill-value-cases.json`（17 条：普通空格/NBSP/BOM/U+202F/U+3000/U+001C/CRLF/空白 TOTP 等）；扩展 `edge-cases` 与 Android `AutofillLogicTest.credentialFieldPlan_sharedFillValueVectors` 同读。
- Android 全量 536 → 537 项 0 失败；扩展全量 1917 → 1977 项 0 失败（edge-cases 288→342、browser-e2e 109→115）。
- 反向验证：临时回退 `InlinePresentationFactory.kt` 到 `isNotBlank` → `credentialFieldPlan_sharedFillValueVectors` 失败（37 tests, 1 failed）；恢复后全绿。
- 真机 16384 v1.17.95：Chromium 登录页候选含 R106-NBSP/R106-SPACEPW/R106-NORMAL，选空白密码条目只填账号、密码框空（Android 不填）；扩展 0.4.71（修前，Edge headless 真实扩展）选同条目把 NBSP/空格填入密码框（`{"u":"nbspuser","p":" "}`、`{"u":"spaceuser","p":"   "}`），修后两端均不填。

# PassVault v0.4.72

第 106 轮：自动填充空白凭据判定与 Android 对齐（纯空格/NBSP/BOM 不填，共享向量 fill-value-cases 17 条）。

## 修复

- **自动填充：空白用户名/密码/TOTP 判定与 Android 不一致（第 106 轮，A 跨端对比 I 真实自动填充触发）**：`content.js fillFromItem/fillTotp` 用 JS truthy（`cred.password` 非空串即填），纯空格密码（`"   "`）会被填入密码框，Android `CredentialFieldPlan.build` 判空不填 → 两端行为不一致。新增 `fields.fillValue`（按 JS `String.prototype.trim()` 判空，非空原样返回），`fillFromItem` 用户名/密码与 `fillTotp` 验证码均经它判空；TOTP 码为空白时报「获取 TOTP 失败」不填。

## 测试

- 新增共享向量 `interop/fill-value-cases.json`（17 条，与 Android `AutofillLogicTest` 同读）：`edge-cases` 288 → 342；`browser-e2e` 新增 [4c] 空白密码条目不填（109 → 115）；全量 1917 → 1977 项 0 失败。
- 反向验证：临时回退 `fillValue` 为旧 truthy 语义 → `edge-cases` 13 失败、`browser-e2e` [4c] 2 失败（`{"u":"nbspuser","p":" "}`、`{"u":"spaceuser","p":"   "}`）；恢复后全绿。

# PassVault v1.17.95

第 102 轮：旧配置类型异常不再导致 App 启动闪退（Android 修复）＋ 外部 KDBX 条目 id 跨端对齐（扩展 0.4.71 修复，新增共享向量回归）。

## 修复

- **旧配置/损坏配置类型不匹配导致 App 启动闪退（第 102 轮，B 类别 6 存储与权限异常 + E 旧配置字段缺失默认值）**：真机 16384 v1.17.94 复现（两次）：`pv_prefs.xml` 中 `theme_color` 存成 int 时 `App.init` → `Prefs.themeColor` 的 `getString` 抛 `ClassCastException: Integer cannot be cast to String`，`MainActivity.onCreate` 直接 FATAL 闪退、无法进入 App（logcat：`Prefs.themeColor(Prefs.kt:268) ← App.init(App.kt:208) ← MainActivity.onCreate(MainActivity.kt:40)`）。`Prefs` 读取层新增 `sStr`/`sStrOrNull`/`sBool`/`sInt`/`sLong` 统一捕获 `ClassCastException` 回退默认值，31 处 `getXxx` 读取全部收口（含 `clipSensitiveTagFrom`）。

## 测试

- 新增共享向量 `interop/kdbx-id-uuid-cases.json`（21 条，期望来自 JDK 21 实测）、`interop/kdbx-id-cases.kdbx` + `kdbx-id-expected.json`、`interop/kdbx-id-bin.kdbx` + `kdbx-id-bin-expected.json`；扩展 `kdbx-roundtrip` [21] 与 Android `CrossEndKdbxIdTest`（2 项）同读。
- 新增 `PrefsTypeSafeTest`（2 项）：类型不匹配全部回退默认值、正常类型仍正确读取；Android 全量 532 → 536 项 0 失败；扩展 `kdbx-roundtrip` 303 → 338、全量 1882 → 1917 项 0 失败。
- 反向验证：回退 `Prefs.kt` → `PrefsTypeSafeTest` 抛 `ClassCastException: Integer cannot be cast to String`；恢复后全绿。

# PassVault v0.4.71

第 102 轮：外部 KDBX 条目 id 跨端对齐（无 PV_Id 外部条目二进制映射、空白 PV_Id、item.id→uuid 映射）。

## 修复

- **无 PV_Id 外部条目的二进制映射 key 仍为 base64（第 102 轮，A 跨端对比 E 外部 KeePass 库 id 对齐）**：`collectBinariesFromDb` 的 `customData(entry, FIELD_ID) || String(entry.uuid)` 在无 PV_Id 时得到 kdbxweb 的 base64 UUID，与 decode 的 `item.id`（小写 hex UUID）不一致 → `readBinaries` 取不到（popup 显示图片未找到二进制）、`encode(baseKdbx)` 重编码时 `sourceBinaries.get(item.id)` 不命中，外部库笔记的图片/附件二进制全部丢失（Android 端保留）；现 decode 与二进制映射共用 `entryId(entry)`。
- **空白 PV_Id 回退与 Android 对齐（同子项）**：`entryId` 用 `kotlinBlank` 判定，纯空白 PV_Id 回退小写 hex UUID（与 Android `pv(FIELD_ID).ifBlank { entry.uuid.toString() }` 一致）。
- **item.id → entry uuid 复刻 Android `UUID.fromString`（同子项）**：`uuidForItemId` 去掉 `trim()`，按 Android 15 targetSdk≥34 的 `fromStringCurrentJava` 解析（严格 36 字符 / 宽松 len≤36 恰 4 个 `-` 分段，如 `1-1-1-1-1` → `00000001-0001-0001-0001-000000000001`），失败才 MD5（`javaUtf8Bytes` 对齐 Java UTF-8 孤立代理 → `?`）。

## 测试

- `kdbx-roundtrip` 新增 [21] 共享向量（读 `interop/kdbx-id-*`）：uuid 映射 21 条 + decode id 3 条 + 无 PV_Id note 二进制（readBinaries 按 item.id 命中、重编码保留 `img-img1`/`att-att1:file.txt`）；303 → 338 项、全量 1882 → 1917 项 0 失败。
- 反向验证：临时回退 `src/lib/kdbx.js` → `uuidForItemId("1-1-1-1-1")` 断言失败（实际 `cabc94a3-…` ≠ `00000001-0001-0001-0001-000000000001`）；恢复后全绿。

# PassVault v1.17.94

第 101 轮：清空本机数据与在途同步/偏好写入并发两端对齐 —— 清空后不再被在途同步/导入/改同步密码写回同步库密码，清空同步落盘且不残留剪贴板记录（Android 修复；扩展清空时取消剪贴板清除 alarm，行为对齐）。

## 修复

- **清空本机数据后仍被在途操作写回配置/偏好（第 101 轮，A 跨端对比 C 配置/偏好保存×清空并发）**：扩展 `pv:config-save`/`pv:prefs-save`/`pv:clear-local`/`pv:sync` 都经 `withVaultWriteLock` 串行，`clearLocalData` 递增 `sessionEpoch` 并 `await storage.local.clear()`/`storage.session.clear()`，在途同步经 `setSessionChecked` 核对代数后不写回（`service-worker.mjs` [8.5][8.6] 覆盖）；Android `App.wipeLocal()` 只加了 `stateGeneration++`/`bwSessionEpoch++` 与 `lock()`（`authGeneration++`），但 `syncNow`（旧版主密码迁移、远端无库初始化同步库密码两处）、`importRemoteWithPassword`、`changeSyncPassword`（三处）在会话检查之前就 `Prefs.setSyncPass(...)` → 慢 WebDAV 请求挂起期间点「清空本机数据」后，请求返回仍把同步库密码写回已清空的 `passvault_prefs.xml`（且 `KeystoreBox.wipe()` 之后 `wrap` 会重新生成 `pv_wrap_key` 密钥，同步库密码可被本机解出）。现新增 `wipeEpoch`（`wipeLocal()` 递增）与 `wipeMayWritePrefs(epoch, current)`，6 处写回前核对；锁定但未清空时仍记住远端新密码。
- **清空落盘与残留（第 101 轮，同子项）**：`Prefs.wipe` 由 `clear().apply()` 改为 `clear().commit()`（清空返回即落盘，进程立刻被杀旧设置不复活）；`wipeLocal()` 把 `lock()` 移到 `Prefs.wipe()` 之前，`lock()` 里 `clearSensitiveClipboard` 写的 `clip_pending_until=0` 不会再留在清空后的 Prefs 里。
- **扩展清空本机数据取消剪贴板清除 alarm（第 101 轮，同子项）**：`clearLocalData()` 增加 `chrome.alarms.clear(CLIPBOARD_ALARM)`，与 Android 清空后不残留剪贴板定时任务对称；[8.6] 增加「清空后不残留 `pvClipboardPending`、取消 `pv-clipboard-clear` alarm」断言。

## 测试

- 扩展 `service-worker` 313 → 316 项、全量 1879 → 1882 项 0 失败；Android `testDebugUnitTest` 531 → 532 项 0 失败。
- 反向验证：Android `wipeMayWritePrefs` 临时改 `true` → `AppSyncTest` 11 项 1 失败（`late sync or import cannot write sync pass back after local wipe`）；扩展临时不取消 alarm → service-worker [8.6] 1 断言失败（`并发清空后取消剪贴板清除 alarm`）；恢复后全绿。

# PassVault v0.4.70

第 101 轮：清空本机数据时取消剪贴板清除 alarm（与 Android 清空后不残留剪贴板定时记录对称）。

## 修复

- **清空本机数据后残留剪贴板清除 alarm（第 101 轮，A 跨端对比 C 配置/偏好保存×清空并发）**：`clearLocalData()` 只清 `storage.local`/`storage.session`，之前调度的 `pv-clipboard-clear` alarm 仍保留并会到期唤醒 `clearPendingClipboard()`；现清空时一并 `chrome.alarms.clear(CLIPBOARD_ALARM)`。

## 测试

- `test/service-worker.mjs` [8.6] 增加：并发清空前调度剪贴板清除（`pv:clipboard-clear-later`）→ 清空后不残留 `pvClipboardPending`、`pv-clipboard-clear` alarm 已取消（mock `chrome.alarms` 增加 `clear`）；`service-worker` 313 → 316 项、全量 1879 → 1882 项 0 失败。
- 反向验证：临时注释 alarm 清除 → [8.6] 1 断言失败；恢复后通过。

# PassVault v1.17.93

第 100 轮：WebDAV 上传后回读校验口径两端对齐（扩展 0.4.69 修复；Android 行为不变，新增共享向量回归）。

## 修复

- **上传后回读校验两端判定不一致（第 100 轮，A 跨端对比共享向量）**：`verifyUploaded` 在 Android 为 `KdbxVault.isKdbx(bytes) && bytes.size > 64`（>64 字节且前 4 字节为 KDBX 魔数 03 D9 A2 9A），扩展 `isKdbx` 只要求 ≥64 字节且额外接受 gzip 头（1f 8b，注释称 KDBX4 可能 gzip 压缩——实际 KDBX4 压缩在加密层内，文件头仍是 KDBX 魔数）→ 远端校验响应恰好 64 字节或为 gzip 头（≥64 字节）时扩展判上传成功不回滚、Android 判校验失败并回滚（`上传后校验失败，已回滚…`）；现扩展统一为 `> 64 字节 + 仅认 KDBX 魔数`（`readPrefix` 读前 65 字节，`isKdbx` 去 gzip 分支），与 Android 同口径。

## 测试

- 共享向量 `interop/upload-verify-cases.json` 11 条（合法 65/128 字节、64/63/8/4 字节边界、gzip 64/80、全零、错魔数）：扩展 `webdav` 套件（真实 HTTP 服务模拟校验响应）与 Android `WebDavClientTest.uploadVerify_sharedVectorsMatchExtension` 同读；扩展 `webdav` 145 → 157 项、全量 1867 → 1879 项 0 失败；Android `testDebugUnitTest` 全量 530 → 531 项 0 失败。
- 反向验证：修前扩展 `isKdbx`（≥64 + gzip 接受）→ `upload-verify 共享 kdbx-64-exact => pass` 失败（gzip-80/gzip-64 同）；修复后 11/11 通过。

# PassVault v0.4.69

第 100 轮：WebDAV 上传后回读校验口径对齐 Android —— 校验响应必须 > 64 字节且前 4 字节为 KDBX 魔数，不再接受 64 字节边界与 gzip 头。

## 修复

- **上传后回读校验两端判定不一致（第 100 轮，A 跨端对比共享向量）**：`webdav.js verifyUploaded` 用 `isKdbx(readPrefix(resp, 64))`，`isKdbx` 要求 `length >= 64` 且把 gzip 头（1f 8b）当作正常 KDBX 头放行；Android `WebDavClient.verifyUploaded` 要求 `KdbxVault.isKdbx(bytes) && bytes.size > 64`（只认 KDBX 魔数）。→ 校验响应恰好 64 字节或为 gzip 头（≥64 字节）时扩展不回滚、Android 回滚。现 `isKdbx` 改为 `length > 64` 且只认 KDBX 魔数（删除 gzip 分支），`verifyUploaded` 读前 65 字节（不下载整个 KDBX）。

## 测试

- 共享向量 `interop/upload-verify-cases.json` 11 条：扩展 `test/webdav.mjs` [15]（自造 HTTP 服务返回各向量字节，`putKdbx` 校验 pass/fail）与 Android `WebDavClientTest` 同读；`webdav` 145 → 157 项、全量 1867 → 1879 项 0 失败。
- 反向验证：修前 `isKdbx` 回退 → `kdbx-64-exact`、`gzip-80`、`gzip-64` 失败（r100-red-ext-webdav.log）；修复后 11/11 通过（r100-green-ext-webdav.log）。

# PassVault v1.17.92

第 99 轮：登录保存提示决策与扩展对齐 —— 纯空白密码（含 NBSP / U+3000 / BOM 等 JS 空白）不再提供保存，与扩展同一判定。

## 修复

- **空白密码保存判定两端不一致（第 99 轮，A 跨端对比共享向量）**：`BrowserLogin.from` 用 Kotlin `isBlank()`（不认 NBSP / U+2007 / U+202F / BOM），扩展 `decideLogin` 只判空串（`if (!password)`）→ 同一串空白密码 Android 拒绝保存、扩展保存为密码；现两端统一按 JS trim 空白集判空（Android `JsText.isBlank`，扩展 `password.trim()`），清洗后纯空白视为空密码不保存；密码前后空白仍原样保留；共享向量 `interop/login-save-cases.json` 19 条两端同读。

## 测试

- 共享向量 `interop/login-save-cases.json` 19 条：Android `BrowserLoginTest.loginSave_sharedVectorsMatchExtension` 同读（create/update/unchanged/ambiguous/blocked 与保存后字段/标签/历史）；`testDebugUnitTest` 全量 529 → 530 项 0 失败。
- 反向验证：修前 `BrowserLogin.from` 用 `isBlank()` → 共享向量 `create-blank-password-bom` 失败（1 failed）；改 `JsText.isBlank` 后 26 项通过、全量 530 通过。
- 扩展 `vault-ops` 套件同读向量（415 项 0 失败，全量 1847 → 1867 项）；反向验证：修复前 10 例失败（7 空白密码 + 3 更新补标签）。

# PassVault v0.4.68

第 99 轮：浏览器登录保存决策抽成 `lib/login-save.js` 并与 Android 对齐 —— 纯空白密码不再弹保存条；更新已有条目时把来源浏览器补进标签。

## 修复

- **空白密码保存判定两端不一致（第 99 轮，A 跨端对比共享向量）**：`decideLogin` 只判空串（`if (!password)`），密码为空格 / 制表 / 全角空格 / NBSP / BOM 等纯空白时仍显示保存条并创建或更新条目；Android `BrowserLogin.from` 拒绝纯空白密码。现 `decideLogin` 按 JS trim 空白集判空（`!password || !password.trim()`），与 Android `JsText.isBlank` 同口径；密码前后空白仍原样保留。
- **更新已有登录时未补来源浏览器标签（第 99 轮，A 跨端对比共享向量）**：Android `BrowserLogin.prepare` 更新时把 `browser` 追加到 `tags`（已存在不重复），扩展 `applyLogin` 更新分支不改 `tags` → 同一条目经 Android 更新后带 Chrome 标签、经扩展更新不带；现扩展更新分支同样补标签（保留原有标签顺序、已存在不重复）。

## 测试

- 共享向量 `interop/login-save-cases.json` 19 条：扩展 `vault-ops` 套件加载 `src/lib/login-save.js` 同读；`vault-ops` 395 → 415 项、全量 1847 → 1867 项 0 失败。
- 反向验证：修复前 `decideLogin` / `applyLogin` 回退 → 10 例失败（7 空白密码 + 3 更新补标签）；恢复后 415 通过。

# PassVault v1.17.91

第 98 轮：自动填充字段配对对齐扩展 —— 同页多组登录表单（无 `<form>` 的 SPA）只填聚焦字段所在的那一组，不再把账号密码填进页面所有登录框。

## 修复

- **同页无 `<form>` 多组登录表单：Android 把凭据填进页面所有登录框（第 98 轮，A 跨端对比 + 16384 真机 Chromium 复现）**：`AutofillParser` 解析出的全部 `usernameIds` / `passwordIds` / `otpIds` 被 `CredentialFieldPlan.build` 全部写进 dataset；真机 `multi-noform.html`（两组账号+密码、无 `<form>`）聚焦第二组密码并选条目后 4 个输入框全被填（logcat `probe pkg=com.android.chromium domain=127.0.0.1 user=2 pw=2 otp=0`），扩展只填第二组（browser-e2e [5c] 已锁）。现按扩展 `formScope` + `nearestField` 口径：`FillScopeResolver` 求分组（最近 `<form>` → 6 层内含 ≥2 个输入的祖先 → 文档根），`AutofillFieldPairing.select` 在聚焦字段分组内配对（聚焦账号→账号自身+下方最近可填密码；聚焦可填密码→密码自身+上方最近账号；聚焦验证码→只填验证码），`ParsedForm.fillUsernameIds/fillPasswordIds/fillOtpIds` 供 dataset 使用；日志与 `allFieldIds` 仍保留全页解析结果。

## 测试

- 共享向量 `interop/autofill-pairing-cases.json` 20 条：Android `AutofillLogicTest.fillPairing_sharedVectorsMatchExtension` 同读；新增 `fillScopeResolver_matchesExtensionFormScopeRules` 覆盖 form 优先/容器 ≥2/6 层回落/嵌套规则；`testDebugUnitTest` 全量 527 → 529 项 0 失败。
- 反向验证：`AutofillFieldPairing.select` 回退为填全部分组字段 → `fillPairing_sharedVectorsMatchExtension` 失败；恢复后 529 通过。
- 真机 16384 修复版复测：`multi-noform.html` 聚焦第二组密码 → 只填第二组账号+密码（第一组保持空），`multi.html`（两个 `<form>`）、单表单登录页与验证码页不受影响。

# PassVault v0.4.67

第 98 轮：自动填充字段配对抽成共享契约（`fields.js planFillFields`），与 Android 端同读 `interop/autofill-pairing-cases.json`；扩展行为不变，修复 Android 同页多组登录表单把凭据填进另一组。

## 修复

- **同页无 `<form>` 多组登录表单：Android 把账号密码填进页面所有登录框（第 98 轮，A 跨端对比 + 16384 真机 Chromium 复现）**：扩展只填与当前聚焦字段配对的那一组（`formScope` + `nearestField`，browser-e2e [5c] 已锁），Android `CredentialFieldPlan.build` 把解析出的全部 `usernameIds` / `passwordIds` / `otpIds` 都写入 dataset —— 真机 multi-noform.html 聚焦第二组密码后 4 个输入框全被填（logcat `probe ... user=2 pw=2`）。扩展侧把配对规则收拢为 `fields.js planFillFields`（`content.js` 的 `fillFromItem` / `fillTotp` / 自动填充改用同一函数，行为不变），供两端共享向量验证；Android 按同规则修复。

## 测试

- 共享向量 `interop/autofill-pairing-cases.json` 20 条：扩展 `fields` 套件与 Android `AutofillLogicTest` 同读；扩展 `fields` 175 → 196 项、全量 1826 → 1847 项 0 失败。
- 反向验证：`planFillFields` 回退为不取聚焦框自身 → `fields` 12 失败；恢复后 196 通过。

# PassVault v1.17.90

第 96 轮：换库同步保护 —— WebDAV 换成与同步基线无交集的新库时，不再把本地未改条目当「远端删除」清掉。

## 修复

- **换 WebDAV 服务器 / 目录或远端库被重置后同步清空本地条目（第 96 轮，B 真机 mock WebDAV 复现）**：本机存有上次同步基线（sync_base.json，旧库 96 条指纹），远端换成只有 1 条全新条目的新库时，`mergeVaults` 把「远端没有、本地未改」的 78 条判成「远端删除 → 跟随删除」，本地 79 项被清成 2 项并上传覆盖远端（app.log：`合并完成：local=2 remote=2 merged=2 needPut=false`）。现 `mergeVaults` 在 `base` 非空、远端非空且远端条目 id 与 `base` 完全无交集时按首次合并处理（忽略旧基线：本地条目全部保留 + 远端条目并入）；远端为空（另一设备真实全删）仍按原逻辑跟随删除。Android / 扩展同一规则。

## 测试

- Android `SyncConflictTest` 新增 2 用例（换库保留全部本地条目；远端只剩全新 id 时按换库处理），`testDebugUnitTest` 全量 525 → 527 项 0 失败；`assembleRelease` 通过。
- 扩展 `service-worker` 新增 [16b] 换库同步 5 断言（42 → 43 条），全量 1826 项 0 失败。
- 真机 16384 修复版复测：配置 mock 新库（1 条 R96-Mock）→ 保存同步库密码 → 本地 79 + 1 = 80 项（修前 2 项），远端上传 80 条 KDBX；随后恢复 79 项基线并清 WebDAV 配置回本地模式。

# PassVault v0.4.66

第 96 轮：换库同步保护 —— WebDAV 换成与同步基线无交集的新库时，不再把本地未改条目当「远端删除」清掉。

## 修复

- **换 WebDAV 服务器 / 目录或远端库被重置后同步清空本地条目（第 96 轮，B 真机 mock WebDAV 复现）**：本机存有上次同步基线（旧库条目指纹），远端换成只有 1 条全新条目的新库时，`mergeVaults` 把「远端没有、本地未改」的 79 条判成「远端删除 → 跟随删除」，本地 79 项被清成 2 项并上传覆盖远端（Android app.log：`合并完成：local=2 remote=2 merged=2`）。现 `mergeVaults` 在 `base` 非空、远端非空且远端条目 id 与 `base` 完全无交集时按首次合并处理（忽略旧基线：本地条目全部保留 + 远端条目并入）；远端为空（另一设备真实全删）仍按原逻辑跟随删除。Android / 扩展同一规则。

## 测试

- 扩展 `service-worker` 新增 [16b] 换库同步断言（本地 42 条全保留 + 远端新库条目并入 = 43 条），全量 1826 项 0 失败。
- Android `SyncConflictTest` 新增 2 用例（换库保留全部本地条目；远端只剩全新 id 时按换库处理）。
- 真机 16384 修复版复测：配置 mock 新库（1 条 R96-Mock）→ 保存同步库密码 → 本地 79 + 1 = 80 项（修前 2 项），远端上传 80 条 KDBX；随后恢复 79 项基线并清 WebDAV 配置回本地模式。

# PassVault v1.17.89

第 95 轮：锁屏小窗 / 分屏 / 大 DPI 紧凑布局 —— 逻辑高度 < 480dp 时压缩间距，首屏直接显示「解锁」按钮。

## 修复

- **小窗 / 分屏 / 大 DPI 下锁屏首屏看不到解锁按钮（第 95 轮，A 跨端对比 + 16384 真机二次复现）**：480x800 + density 420（逻辑 183x305dp）时锁屏 UI 树只有标题/副标题/输入框，「解锁」按钮在滚动区下方（滑动后才出现）；对照 900x1600@480 与 480x800@320 均正常。现 `LockScreen` 在 `screenHeightDp < 480` 时使用紧凑间距（padding 24→12、徽标 70→44、标题 30→22sp、卡片间距 22→10 / 16→12 / 12→8）。

## 测试

- Android 525 项 0 失败；真机 16384（167）实测 480x800@420 锁屏首屏含「解锁」按钮、900x1600@320 布局不变、解锁 79 项。

# PassVault v0.4.65

第 95 轮：扩展浮层窄视口自适应 —— 小窗 / 大缩放（视口 < 336px）时浮层不再溢出右边界。

## 修复

- **浮层在窄视口溢出视口（第 95 轮，A 跨端对比 + Edge 真实扩展复现）**：`.pv-panel` 固定 `width: 320px`、`max-height: 380px`，`positionPanel` 只把 `left` clamp 到 >= 8px 且按 320px 计算：视口 320x600 时面板 `left=8 right=328 > 320`（右侧被裁剪）；对比 Android `DetailScreen widthIn(max=640.dp).fillMaxWidth()` / 底部弹窗 `screenHeightDp * 0.82` 自适应。现 CSS 改 `width: min(320px, calc(100vw - 16px))`、`max-height: min(380px, calc(100vh - 16px))`；`positionPanel` 用同一宽度计算并 clamp `top` 使面板整体留在视口内。

## 测试

- 扩展 1819 → 1821 项 0 失败（`browser-e2e` 新增 [4b] 2 断言：CDP 视口 320x600，真实点击密码框后浮层 rect 完全在视口内）。
- 反向验证：回退 `content.js` 宽度/高度自适应 → `[4b]` 失败（`right:328 > 320`）；恢复后绿。
- 复现脚本：`r95-narrow-panel.mjs` 320x600 修前 overflowRight=true、修后 false；280x240 修后无溢出。

# PassVault v0.4.64

第 94 轮：扩展网页自动填充阈值对齐 Android —— 同注册域子域唯一匹配（score 84）也自动填充。

## 修复

- **自动填充唯一匹配阈值两端不一致（第 94 轮，A 跨端对比 + 真实 Edge 扩展复现）**：Android `AutofillMatcher.shouldAutoFill` 唯一匹配 `score >= 80` 即自动回填（`AutofillLogicTest.autoFill_anyAppWithUniqueHighScoreMatch` 锁定），扩展 `match.js` 的 `shouldAutoFill` 也是 80 但 `content.js` 自动填充分支硬编码 `score >= 100`：条目 `http://pvtest.test` 在 `http://login.pvtest.test` 唯一匹配（score 84）时只弹候选面板不自动填。现 `content.js` 引入 `lib/match.js` 并改用 `PV.match.shouldAutoFill(state.matches)`（唯一匹配且 >=80），与 Android 同一口径。

## 测试

- 扩展 1817 → 1819 项 0 失败（`browser-e2e` 新增 [6c] 2 断言：Edge 加 `--host-resolver-rules=MAP * 127.0.0.1 --no-proxy-server`，子域唯一匹配自动填充 subuser/subpass）。
- 反向验证：`content.js` 改回 `score >= 100` → `[6c]` 失败（等待超时：子域唯一匹配自动填充）；恢复后绿。
- 真机（16384）v1.17.88（166）install -r 保留 79 项；类别 6 存储只读（chmod 555 files → 保存失败横幅 EACCES 不崩 → 755 恢复保存成功）；类别 8 导出 JSON 40162B 96 items 落 /sdcard/Download 权限 777；0 FATAL。

# PassVault v1.17.88

第 93 轮：WebDAV 同步错误处理对齐扩展 —— 5xx/网络异常自动重试 1 次、错误文案空格与临时文件动作口径统一，共享向量 `interop/dav-error-cases.json` 新增 12 条。

## 修复

- **WebDAV 错误文案与扩展不一致（第 93 轮，A 跨端对比 + 共享向量复现）**：Android `WebDavClient.friendly` 生成 `"$action 失败：…"`（带空格），扩展为 `"下载失败：…"`（无空格）；临时文件 PUT 失败 Android 动作名为「上传」而扩展为「上传临时文件」。现 Android 改为 `${action}失败：…`、临时文件动作改「上传临时文件」；`friendly` 改为 `internal` 供单测直接读共享向量断言。共享向量 `interop/dav-error-cases.json` 新增 12 条（401/403/404/409/412/423/507/500/503/599/418 + 临时文件 500）两端同读。

## 测试

- Android 524 → 525 项 0 失败（`WebDavClientTest > friendly error messages match shared vectors` 读 12 条向量）；扩展 1798 → 1817 项 0 失败（webdav 126 → 145：新增 [15] 重试 7 断言 + 12 条向量）。
- 反向验证：回退 `WebDavClient.kt` 的 friendly 空格 → `friendly error messages match shared vectors FAILED`；恢复后绿。扩展回退 `webdav.js` 重试 → `[15]` 红；恢复后绿。
- 真机（16384）：设备 offline（`adb devices` 显示 `127.0.0.1:16384 offline` / `emulator-5554 offline`，MuMuManager 重启/重连多次无效）→ 真机安装实测 blocked 顺延下轮（CI 产物 digest/签名已验证）。

# PassVault v0.4.63

第 93 轮：WebDAV 同步错误处理对齐 Android —— 5xx/网络异常自动重试 1 次（非幂等操作不重试）、导出 `friendly` 供共享向量校验。

## 修复

- **WebDAV 5xx/网络异常无重试（第 93 轮，A 跨端对比）**：Android `WebDavClient.execute` 对 5xx 和 IOException 重试 1 次（临时文件 PUT/COPY 备份/MOVE/DELETE/新建 PUT 传 `retry=false`），扩展 `request()` 无任何重试。现扩展 `request()` 拆为 `requestOnce` + 重试包装：默认 attempts=2（5xx 消费 body 后重试、fetch 异常重试 1 次），`putBytes`/`backupBestEffort` COPY/`restoreFromBackup` COPY/`safeMove` MOVE/`deleteQuiet` DELETE/`createOnly` PUT 传 `{ retry: false }`。
- **错误文案空格与临时文件动作口径不一致（第 93 轮，A 跨端对比 + 共享向量复现）**：扩展为 `"下载失败：…"`、临时文件 PUT 为「上传临时文件失败」，Android 为 `"下载 失败：…"` / 「上传 失败」。以扩展为准，Android 对齐（见 v1.17.88）；扩展导出 `friendly` 读共享向量 `interop/dav-error-cases.json` 12 条断言。

## 测试

- 扩展 1798 → 1817 项 0 失败（`test/webdav.mjs` 新增 [15] 段 7 断言 + 12 条共享向量）；Android 525 项 0 失败。
- 反向验证：修前 `[15]` 红（`❌ 下载失败：服务器错误（503）`）、`friendly` 向量修前红；修复后绿。
- 真实扩展（Edge headless + dist）类别 9 暴力第 2 次：popup 开关 ×10、主题 dark/light/system ×10、reload ×5、WebDAV 首次 GET 503 自动重试实测通过。

# PassVault v1.17.87

第 92 轮：自动填充域名归一化（normalizeDomain）端口上限校验对齐扩展 —— 共享向量新增 9 条端口边界样本。

## 修复

- **端口超出 0..65535 仍被当成合法域名（第 92 轮，A 跨端对比 + 共享向量复现）**：`AutofillMatcher.normalizeDomain` 只检查端口为纯数字、未检查范围：`https://example.com:99999/`、`https://example.com:65536/` 返回 `example.com`（扩展 `new URL()` 抛错返回 null，浏览器 WHATWG URL 口径同样视为无效 URL）。现增加 0..65535 范围检查（空端口允许，前导 0 如 `:080` 合法），超出范围返回 null。共享向量 `interop/match-cases.json` 新增 9 条端口边界样本两端同读。

## 测试

- Android 524 项 0 失败（`AutofillLogicTest > matchCases_sharedVectorsMatchExtension` 读共享向量 73+17 条）；扩展 1789 → 1798 项 0 失败（edge-cases 279 → 288，同轮扩展修复）。
- 反向验证：回退 `AutofillMatcher.kt` → `AutofillLogicTest > matchCases_sharedVectorsMatchExtension FAILED`（`normalizeDomain("https://example.com:99999/") expected:<null> but was:<example.com>`）；恢复后全绿。
- 真机（16384）：本轮设备在类别 5 断网测试（`svc data disable`）时模拟器 adb 失联，重启/重连多次仍 offline → 真机安装实测 blocked 顺延下轮补做（CI 产物 digest/签名已验证）。

# PassVault v0.4.62

第 92 轮重发（0.4.61 tag CI 失败后下一个 patch 版本）：内容与 0.4.61 相同（normalizeDomain 非法端口口径对齐 Android + 共享向量 +9），并包含同轮 Android 修复（AutofillMatcher.kt 端口范围检查），使 tag 树完整、CI 通过。

## 说明

- ext-v0.4.61 的 CI（run 53199268374）在 Android 单测 `AutofillLogicTest > matchCases_sharedVectorsMatchExtension` 失败：该 tag 的提交先加入了共享向量 `match-cases.json`（+9 条），而 Android `AutofillMatcher.kt` 的修复在后续提交里，tag 树上新向量跑旧代码失败。按规则不重打 0.4.61，改发 0.4.62。

## 修复

- **无 scheme 的非法端口被扩展当成域名（第 92 轮，A 跨端对比 + 共享向量复现）**：`normalizeDomain("example.com:abc")` / `"example.com:abc/path"` / `"192.168.1.1:abc"` / `"example.com:abc?x=1"` 在扩展走 `new URL()` 解析失败后的兜底 `split(':')[0]` 返回 `example.com`，Android 返回 null。现扩展解析失败直接返回 null（与 Android 及浏览器 WHATWG URL 口径一致）。
- **Android 未校验端口上限（第 92 轮，A 跨端对比 + 共享向量复现）**：`https://example.com:99999/`、`https://example.com:65536/` 在 Android 返回 `example.com`，扩展返回 null。现 Android 增加 0..65535 范围检查（空端口允许，`:080` 合法）。
- 共享向量 `interop/match-cases.json` 新增 9 条端口边界样本（非法端口 4 + 超范围 2 + 合法边界 3），两端同读。

## 测试

- 扩展 1789 → 1798 项 0 失败（edge-cases 279 → 288）；Android 524 项 0 失败。
- 反向验证：回退 `match.js` → edge-cases 4 失败；回退 `AutofillMatcher.kt` → `AutofillLogicTest > matchCases_sharedVectorsMatchExtension FAILED`（`normalizeDomain("https://example.com:99999/") expected:<null> but was:<example.com>`）；恢复后全绿。

# PassVault v1.17.87

第 92 轮：自动填充域名归一化（normalizeDomain）端口上限校验对齐扩展 —— 共享向量新增 9 条端口边界样本。

## 修复

- **端口超出 0..65535 仍被当成合法域名（第 92 轮，A 跨端对比 + 共享向量复现）**：`AutofillMatcher.normalizeDomain` 只检查端口为纯数字、未检查范围：`https://example.com:99999/`、`https://example.com:65536/` 返回 `example.com`（扩展 `new URL()` 抛错返回 null，浏览器 WHATWG URL 口径同样视为无效 URL）。现增加 0..65535 范围检查（空端口允许，前导 0 如 `:080` 合法），超出范围返回 null。共享向量 `interop/match-cases.json` 新增 9 条端口边界样本两端同读。

## 测试

- Android 524 项 0 失败（`AutofillLogicTest > matchCases_sharedVectorsMatchExtension` 读共享向量 73+17 条）；扩展 1789 → 1798 项 0 失败（edge-cases 279 → 288，同轮扩展修复）。
- 反向验证：回退 `AutofillMatcher.kt` → `AutofillLogicTest > matchCases_sharedVectorsMatchExtension FAILED`（`normalizeDomain("https://example.com:99999/") expected:<null> but was:<example.com>`）；恢复后全绿。
- 真机（16384）：本轮设备在类别 5 断网测试（`svc data disable`）时模拟器 adb 失联，重启/重连多次仍 offline → 真机安装实测 blocked 顺延下轮补做（CI 产物 digest/签名已验证）。

# PassVault v0.4.61

第 92 轮：自动填充域名归一化（normalizeDomain）非法端口口径两端对齐 —— 共享向量新增 9 条端口边界样本。

## 修复

- **无 scheme 的非法端口被扩展当成域名（第 92 轮，A 跨端对比 + 共享向量复现）**：`normalizeDomain("example.com:abc")` / `"example.com:abc/path"` / `"192.168.1.1:abc"` / `"example.com:abc?x=1"` 在扩展走 `new URL()` 解析失败后的兜底 `split(':')[0]`，返回 `example.com`（当作合法站点），而 Android `AutofillMatcher.normalizeDomain` 对非数字端口返回 null。现扩展解析失败直接返回 null（与 Android 及浏览器 WHATWG URL 口径一致），不再按冒号切分兜底。
- **Android 未校验端口上限（第 92 轮，A 跨端对比 + 共享向量复现）**：`https://example.com:99999/`、`https://example.com:65536/` 在 Android 只检查端口纯数字、未检查 0..65535，返回 `example.com`；扩展（`new URL()` 抛错）返回 null。现 Android 增加端口范围检查（空端口允许，0..65535 合法，含前导 0 的 `080` 合法），两端统一按浏览器口径视为无效 URL。
- 共享向量 `android/app/src/test/resources/interop/match-cases.json` 新增 9 条端口边界样本（非法端口 4 条 + 超范围 2 条 + 合法边界 3 条：`:65535`、`:8080/path`、`:0/path`），扩展 `edge-cases` 与 Android `AutofillLogicTest` 同读。

## 测试

- 扩展 1789 → 1798 项 0 失败（edge-cases 279 → 288，新增 9 条共享向量样本）；Android 524 项 0 失败（同轮 Android 修复）。
- 反向验证：回退 `match.js` → edge-cases 4 失败（`example.com:abc/path`、`example.com:abc`、`192.168.1.1:abc`、`example.com:abc?x=1`）；回退 `AutofillMatcher.kt` → `AutofillLogicTest > matchCases_sharedVectorsMatchExtension FAILED`（`normalizeDomain("https://example.com:99999/") expected:<null> but was:<example.com>`）；恢复后全绿。

# PassVault v0.4.60

第 91 轮：主题（深色模式）跟随用户「外观与主题」偏好 —— options 设置页与网页注入浮层对齐 Android 全局 ThemeMode。

## 修复

- **options 设置页不跟随「外观与主题」设置（第 91 轮，A 跨端对比 + 浏览器 e2e 复现）**：popup 支持 跟随系统/浅色/深色（`prefs.theme`）并即时应用，但 options 页只有 `@media (prefers-color-scheme: dark)`、不读用户偏好 → 用户选「深色」而系统浅色时 options 仍浅色（选「浅色」系统深色时仍深色）；Android 的深浅模式（`App.themeMode`）全应用生效。现 options 页启动时 `pv:prefs-get` 取偏好设 `html[data-theme]`，并监听 `chrome.storage.onChanged` 实时跟随；CSS 深色块改 `:root:not([data-theme="light"])` + `:root[data-theme="dark"]`。
- **网页注入浮层（候选面板/保存条/强度条）不跟随「外观与主题」设置（第 91 轮，A 跨端对比 + e2e 复现）**：content script 的 closed shadow DOM 样式只用 `@media (prefers-color-scheme: dark)`、不读 `prefs.theme` → 用户强制深色时浮层仍白色，强制浅色而系统深色时浮层仍深色。现 content script 启动时 `pv:prefs-get` 取偏好并监听 `chrome.storage.onChanged` 与 `matchMedia` 变化，host 设 `data-theme`，深色规则改 `:host([data-theme="dark"]) …`。

## 测试

- 扩展 1778 → 1789 项 0 失败（browser-e2e 94 → 105：新增 [7b] 主题一致性 11 断言，覆盖 options 页与网页浮层在 系统浅色+用户深色 / 系统深色+用户浅色 / 跟随系统深浅 下的配色）。
- 反向验证：回退 content.js / options.html / options.js 三个文件 → browser-e2e [7b] 4 失败（options 页与浮层不跟随用户强制深浅色）；恢复后 105 项全绿。

# PassVault v1.17.86

第 90 轮：动态码分类空白 TOTP 密钥口径对齐扩展（Android）。

## 修复

- **空白 TOTP 密钥条目出现在「动态码」分类但无动态码（第 90 轮，A 跨端对比发现，16384 真机复现）**：`HomeScreen` 的动态码分类过滤用 Kotlin `isNullOrBlank()`（BOM U+FEFF 不算空白、NBSP 算空白），与扩展 `vaultops.hasTotp`（JS `trim`）以及本应用 `DetailScreen` / `SecurityAudit` / `AutofillMatcher`（`JsText.isBlank`）口径不一致 → 导入含 `totpSecret = U+FEFF` 的条目后，动态码分类会列出该条目（无动态码可显示），而详情页不显示动态密码行、安全体检也按「未开启两步验证」统计。现新增 `VaultItem.hasTotp()`（`!JsText.isBlank(fields["totpSecret"])`，JS trim 空白集）供动态码分类使用，与扩展同一口径；共享向量 `interop/totp-blank-cases.json`（14 条）两端同读。

## 测试

- Android 523 → 524 项 0 失败（`CrossEndTotpTest.hasTotp uses js trim whitespace like extension vaultops hasTotp`）；扩展 1759 → 1778 项 0 失败（同轮扩展修复）。
- 反向验证：把 `hasTotp()` 临时回退为 `!fields["totpSecret"].isNullOrBlank()` → `CrossEndTotpTest > hasTotp uses js trim whitespace... FAILED`；恢复后全绿。
- 真机（16384）：导入含 `r90-nbsp`（NBSP）、`r90-bom`（BOM）、`r90-ok`（正常）的 `.pvault` → 修前动态码分类搜 r90 命中 2 项（r90-bom、r90-ok，r90-bom 无码）、r90-bom 详情无动态密码行；修后（v1.17.86）动态码分类搜 r90 仅 r90-ok 1 项。

# PassVault v0.4.59

第 90 轮：OTP 聚焦只列带 TOTP 的条目 + 空白 TOTP 密钥口径对齐 Android（扩展）。

## 修复

- **OTP 输入框聚焦仍列出无 TOTP 的密码条目 / 无 TOTP 也弹空面板（第 90 轮，A 跨端对比发现）**：Android v1.17.85 已把验证码框聚焦过滤为只留带 TOTP 的条目（`AutofillMatcher.fillCandidates`）、无候选不弹、锁定态不弹；扩展 `content.js` 的 OTP 聚焦仍把站点匹配的全部条目列进面板、匹配为空时还弹空面板、锁定时弹解锁面板，搜索也不按 TOTP 过滤。现扩展 OTP 聚焦只保留 `hasTotp` 条目、无候选/锁定态不弹面板、搜索同样只列带 TOTP 条目（对齐 Android）。
- **OTP 面板收藏徽标被动态码覆盖（第 90 轮，读码 + 真机 e2e 复现）**：`refreshTotpBadges` 用 `.pv-badge` 顺序取徽标，收藏条目的 ★ 徽标（同样 `.pv-badge`）占位后，后面条目的动态码被写进前一条的收藏徽标、自己的 TOTP 徽标一直停在「TOTP」。现 TOTP 徽标带独立类 `pv-totp` + `data-id`，按条目 id 更新。
- **空白 TOTP 密钥口径两端不一致（第 90 轮，共享向量 `interop/totp-blank-cases.json` 14 条）**：扩展搜索 `hasTotp` 用 `!!fields.totpSecret`、详情 `if (secret)`、`getTotp` 用 `if (!secret)`（BOM/NBSP-only 当有 TOTP，显示 2FA 徽标/「无效密钥」行、报「TOTP 密钥无效」）；Android `HomeScreen` 动态码分类用 Kotlin `isNullOrBlank()`（BOM-only 进动态码列表但无码、NBSP 当空白）。现两端统一按 JS `String.trim` 判空：扩展新增 `vaultops.hasTotp`（搜索/详情/`getTotp` 共用），Android 新增 `VaultItem.hasTotp()`（动态码分类用，与详情/体检/自动填充同口径）；共享向量两端同读。

## 测试

- 扩展 1759 → 1778 项 0 失败（edge-cases 277 → 279、service-worker 305 → 308、browser-e2e 80 → 94）；Android 523 → 524 项 0 失败（`CrossEndTotpTest.hasTotp uses js trim whitespace like extension vaultops hasTotp`）。
- 反向验证：回退扩展 4 个源码文件 → edge-cases `vaultops.hasTotp is not a function`、service-worker 2 失败、browser-e2e 7 失败；Android 把 `hasTotp()` 回退为 `!isNullOrBlank()` → `CrossEndTotpTest > hasTotp uses js trim whitespace... FAILED`；恢复后全绿。
- 真机（16384 v1.17.85）：导入含 `r90-bom`（totpSecret=U+FEFF）的 `.pvault` → 动态码分类出现 r90-bom 且无动态码、详情无动态密码行（修前）；`.pvault` 导入走 `parsePvaultJson` 保留 BOM，共享向量覆盖。

# PassVault v1.17.85

用户反馈（第 89 轮后）：验证码输入框不再弹密码填充。

## 修复

- **验证码输入框聚焦时弹出密码自动填充（用户反馈）**：短信/一次性验证码输入框被 `AutofillParser` 识别为 OTP 字段后，`isOtpFocused` 只把带 TOTP 的条目排前、没有过滤掉无 TOTP 的密码条目，且无匹配时仍返回「更多密码」picker chip → 在验证码框也弹 PassVault 填充候选（16384 Chromium `otp.html` 复现：`probe ... otp=1` → `unlocked fill ... matches=1` 弹出无 TOTP 的 r21-login）。现 OTP 聚焦时只保留带 `totpSecret` 的条目（`AutofillMatcher.fillCandidates`），没有就不弹（`callback.onSuccess(null)`）；OTP 场景不显示「更多密码」picker chip；保险库锁定时 OTP 聚焦也不再弹「解锁 PassVault」。

## 测试

- Android 522 → 523 项 0 失败（新增 `AutofillLogicTest.fillCandidates_otpFocusedOnlyKeepsTotpItems`）；扩展 1759 项 0 失败（无改动）。
- 反向验证：把 `fillCandidates` 的过滤回退为原样返回 → `fillCandidates_otpFocusedOnlyKeepsTotpItems FAILED`；恢复后全绿。
- 真机（16384 v1.17.85）：Chromium otp.html 验证码框聚焦 → logcat `otp focus: no totp match, skip fill` 无弹窗；给 r21-login 加 TOTP 后聚焦 → 只弹 r21-login（无「更多密码」）且点选后验证码框填入 6 位 TOTP；login.html 密码框照常弹。

# PassVault v0.4.58

第 87 轮：KDBX 解码外部修改/回收站时间戳对齐 Android（扩展）。

## 修复

- **KDBX 解码 `updatedAt` 外部时间推断缺失（第 87 轮，A 跨端对比发现）**：外部 KeePass 客户端修改条目（`lastModTime` 变新）或把条目移入回收站（`locationChanged` 变新、无 `PV_Deleted`）后，Android `KdbxVault` 取较大的 KDBX 时间并用同秒外部变化 +1 区分编辑与删除先后（`recycledAt` / `kdbxUpdatedAt` / `externalTrashMove` / `externalOtpChange`），扩展 `kdbx.js` 只用 `PV_UpdatedAt` → 同一 KDBX 两端解码 `updatedAt` 不同（2000000/3000000 vs 1000000），合并时胜负判断不一致。现扩展 `kdbx.js` 的 `walk`/`entryToItem` 镜像 Android 逻辑（回收站组/子组 `locationChanged`、`PV_*` 时间按 `toLongOrNull` 严格十进制解析）；共享向量 `interop/kdbx-decode-meta-cases.kdbx` + `kdbx-decode-meta-expected.json`（6 条）扩展 `kdbx-roundtrip` step20 读取。
- 已知限制（记台账未修候选）：Android 端 kotpass 0.13.0 解析 KDBX XML 时对字段值做 Kotlin `trim()`（前后空白/纯空白被裁剪），扩展 kdbxweb 保留原样；kotpass 最新版仍为 0.13.0，需上游修复或更换解析器，本轮未改。

## 测试

- 扩展 1728 → 1759 项 0 失败（kdbx-roundtrip 272 → 303，step20 读共享向量 6 条）；Android 522 项 0 失败（无改动）。
- 反向验证：禁用 `kdbxUpdatedAt > passVaultUpdatedAt` 分支 → kdbx-roundtrip step20 失败 `decode meta updatedAt meta-ext-edit => 1000000`（期望 2000000）；恢复后全绿。

# PassVault v1.17.84

第 82 轮：详情页超长文本显示截断（防 1MB 备注卡死/内存暴涨，两端对齐）。

## 修复

- **详情页渲染超长字段/笔记正文卡死（第 82 轮，B 类别3 真机暴力发现）**：16384 导入 1MB 备注条目后点进详情，Compose 对 1MB 字符串做文本布局 → native 内存从 10MB 暴涨到 546MB、主线程卡死触发 ANR（`Input dispatching timed out`，22:39:02，二次复现 22:40:19 native 546MB）。现两端详情页显示文本统一截断：超过 2000 个 Unicode 码点只显示前 2000 个 + `…`（`types.detailDisplay` / `DetailScreen.detailDisplay`），复制/复制全文仍用完整原值；共享向量 `interop/detail-display-cases.json`（8 条）扩展 edge-cases 与 Android DetailDisplayTest 同读。

## 测试

- Android 520 → 522 项 0 失败（DetailDisplayTest 读共享向量 8 条 + 代理对用例）；扩展 1717 → 1728 项 0 失败（edge-cases 266 → 277）。
- 反向验证：回退 detailDisplay 截断 → Android DetailDisplayTest 2 失败；扩展 edge-cases 3 失败（274/3）；恢复后全绿。

# PassVault v0.4.57

第 82 轮：详情页超长文本显示截断（防 1MB 备注卡死/内存暴涨，两端对齐）。

## 修复

- **详情页渲染超长字段/笔记正文卡死（第 82 轮，B 类别3 真机暴力发现）**：16384 导入 1MB 备注条目后点进详情，Android Compose 对 1MB 字符串做文本布局 → native 内存从 10MB 暴涨到 546MB、主线程卡死触发 ANR（Input dispatching timed out，22:39:02）。现两端详情页显示文本统一截断：超过 2000 个 Unicode 码点只显示前 2000 个 + `…`（`types.detailDisplay` / `DetailScreen.detailDisplay`），复制/复制全文仍用完整原值；共享向量 `interop/detail-display-cases.json`（8 条）扩展 edge-cases 与 Android DetailDisplayTest 同读。

## 测试

- 扩展 1717 → 1728 项 0 失败（edge-cases 266 → 277）；Android 520 → 522 项 0 失败（DetailDisplayTest 读共享向量 8 条 + 代理对用例）。
- 反向验证：回退 detailDisplay 截断 → 扩展 edge-cases 3 失败（274/3）；Android DetailDisplayTest 2 失败；恢复后全绿。

# PassVault v0.4.56

第 81 轮：KDBX 往返保留 `isMarkdown` 字段（扩展 encode 对齐 Android）。

## 修复

- **KDBX 往返丢失 `isMarkdown` 字段（第 81 轮，A 跨端对比发现）**：扩展 `kdbx.js` encode 组装 `PV_Data` 时跳过 `isMarkdown`，Android `KdbxVault.encode` 保留（extra 只排除标准字段、`_pvNoteOrder`、`_pvEntries` 与空串值）。非 note 条目（password/custom）带 `isMarkdown` 字段时，扩展再保存一次会丢字段（Android 保留）。现扩展只跳过标准字段与空串值，`isMarkdown` 等未知字段一律保留（note 类型读回仍固定 `isMarkdown=1`）；共享向量 `interop/kdbx-ismarkdown-cases.json`（4 条）扩展 kdbx-roundtrip step19 与 Android KdbxVaultTest 同读。

## 测试

- 扩展 1707 → 1717 项 0 失败（kdbx-roundtrip 262 → 272）；Android 519 → 520 项 0 失败（KdbxVaultTest 新用例读共享向量 4 条）。
- 反向验证：回退 `kdbx.js` 过滤（恢复跳过 `isMarkdown`）→ kdbx-roundtrip FAIL `password-isMarkdown-1 fields.isMarkdown 期望 "1" 实际 null`（EXIT=1）；恢复后全绿。

# PassVault v1.17.83

第 79 轮：Bitwarden JSON 导出跨端对齐（整秒时间戳格式、空串 tag 不算 folder）。

## 修复

- **Bitwarden JSON 导出整秒时间戳两端不一致（第 79 轮，A 跨端对比）**：`exportBitwardenJson` 的 `creationDate`/`revisionDate`，扩展用 JS `toISOString()` 固定输出 3 位毫秒（`2023-11-14T22:13:20.000Z`），Android 用 `Instant.toString()` 整秒时省略小数（`2023-11-14T22:13:20Z`）。现 Android 改为固定 `yyyy-MM-dd'T'HH:mm:ss.SSS'Z'`（UTC），与扩展一致；共享向量 `interop/bw-export-cases.json`（3 条）两端同读。
- **空串 tag 的 folders/folderId 两端不一致（第 79 轮，A 跨端对比）**：`tags` 首项为空串时 Android 导出 folders 含空名 folder、folderId 输出 `""`，扩展跳过空串（folders 不含、folderId 为 null）。现 Android 忽略空串 tag 对齐扩展。

## 测试

- Android 518 → 519 项 0 失败（BwExportTest 读共享向量 3 条）；扩展 1700 → 1707 项 0 失败（edge-cases 读同一份向量 +7）。
- 反向验证：iso 回退 `Instant.toString()` → BwExportTest FAILED；空串 tag 回退 → BwExportTest FAILED；恢复后全绿。

# PassVault v1.17.82

第 78 轮：删除确认对话框被超长标题撑满修复（真机实测发现）+ 自定义字段校验共享向量（跨端对比）。

## 修复

- **删除确认对话框被超长标题撑满（第 78 轮，B 类别 3 真机实测发现）**：5000 字符标题的条目在详情页点「删除条目」，确认框正文拼接完整标题（5019 字符）占满屏幕 (112,106,788,1560)，取消/删除按钮被挤出不可见，滑动/返回只关闭对话框、删不掉条目（二次复现一致）。新增 `Ui.dialogTitle`：空标题回退「未命名」，超过 40 字符截断加省略号，DetailScreen 删除确认改用（与扩展 `types.dialogTitle` 同规则，共享向量 `interop/dialog-title-cases.json` 两端同读）。
- **自定义字段保存校验抽成共享纯函数（第 78 轮，A 跨端对比）**：Android EditScreen 的空白字段名/保留字段名/重名校验原写在 UI 函数内，扩展端缺失导致 KDBX 往返后字段静默改名（Password → Password (2)）。现抽为 `Models.validateEntries`（行为不变），与扩展 `types.validateEntries` 共用向量 `interop/entries-validate-cases.json` 两端同读。

## 测试

- Android 516 → 518 项 0 失败（EntriesValidateTest 11 条向量、DialogTitleTest 7 条向量）；扩展 1680 → 1700 项 0 失败。
- 反向验证：validateEntries 回退 return null → EntriesValidateTest FAILED；dialogTitle 回退不截断 → DialogTitleTest FAILED；恢复后全绿。

# PassVault v0.4.55

第 78 轮：删除确认框超长标题截断防撑爆 + 扩展自定义字段保存校验对齐 Android。

## 修复

- **删除确认/永久删除对话框被超长标题撑满（第 78 轮，B 类别 3 真机实测发现）**：两端删除确认框此前直接拼接完整条目标题；5000 字符标题把确认框正文撑满整屏（Android 16384 实测正文 bounds (112,106,788,1560)，取消/删除按钮被挤出不可见，滑动/返回只会关掉对话框、删不掉条目）。两端统一加 `dialogTitle`：空标题回退「未命名」，超过 40 字符截断加省略号（Android `Ui.dialogTitle`、扩展 `types.dialogTitle`，共享向量 `interop/dialog-title-cases.json` 两端同读）。
- **扩展端自定义字段保存缺少校验（第 78 轮，A 跨端对比发现）**：Android 编辑页对空白字段名/保留字段名（Password、PV_Data、Title 等）/重名报错拒绝保存；扩展端直接保存，KDBX 往返后字段被静默改名（Password → Password (2)、dup → dup (2)）。扩展 popup 保存前调用 `types.validateEntries`（与 Android `Models.validateEntries` 同规则同文案），共享向量 `interop/entries-validate-cases.json` 两端同读。

## 测试

- 扩展 1680 → 1700 项 0 失败（edge-cases 239 → 259：读两份共享向量 +20）；Android 516 → 518 项 0 失败（EntriesValidateTest、DialogTitleTest）。
- 反向验证：validateEntries 回退 `return null` → edge-cases 252 通过 7 失败；dialogTitle 回退不截断 → edge-cases 257 通过 2 失败；Android 对应回退 → EntriesValidateTest / DialogTitleTest FAILED；恢复后全绿。

# PassVault v1.17.81

修复：保险库锁定时从键盘候选栏点「解锁 PassVault」，解锁后选择账号/密码不回填到应用（用户反馈）。

## 修复

- **锁定态自动填充改用 dataset 级认证（用户反馈）**：锁定态响应此前用 FillResponse 级认证（setAuthentication），认证 Activity 返回的 Dataset 会被系统按 invalid index (65535) for authentication id 丢弃，解锁后点账号/密码不上屏。现改为与「选择 PassVault 密码」相同的 dataset 级认证（buildAuthActionDataset + addDataset），解锁后返回的 Dataset 走 autoFill 正常回填；删除不再使用的 response 级认证构建代码。

## 测试

- Android 516 项 0 失败；16384 v1.17.81 实测：force-stop 锁定 → Chromium 登录页点密码框 → CJIME 候选栏「解锁 PassVault」→ 解锁 → 选择条目 → 用户名/密码回填成功，logcat 无 invalid index；扩展 1680 项 0 失败（未改扩展源码）。

# PassVault v1.17.80

绑定应用合并提示收窄为「同名且账号相同/一方为空」（用户反馈修正 v1.17.79）：同一应用的多个账号（标题或账号不同）不再提示合并。

## 修复

- **合并提示不再按应用绑定判定（用户反馈）**：v1.17.79 选择绑定应用时，同绑定包名或同名都会提示合并，同一应用的多个账号会被误提示。现改为仅当「标题同名（忽略大小写，JS trim）且账号相同或一方为空」才提示；弹窗显示已有条目的账号与网址，并注明「同一应用的多个账号请点不合并」。v1.17.79 的保存应用名（androidAppName）与合并逻辑保持不变。

## 测试

- Android 516 项 0 失败（AppBindingsTest 合并候选用例改为新语义：同名+同账号/无账号命中、同应用不同标题/不同账号不命中）；扩展 1680 项 0 失败（未改扩展源码）。

# PassVault v1.17.79

绑定本地应用：已有同名/同应用条目时提示合并（用户反馈）；绑定时保存应用名，同步到没装该应用的手机也能显示绑定名称。

## 新增与修复

- **绑定应用时提示合并重复条目（用户反馈）**：新建/编辑条目选择绑定应用后，若已有同名（忽略大小写，JS trim）或绑定同一应用的条目，弹出「合并到已有条目？」确认：合并后保留已有条目的网址、备注、Bitwarden 关联与收藏，把当前填写的非空账号/密码等字段写入（当前空字段不覆盖已有值），自定义字段与标签去重合并，绑定字段以当前选择为准，并删除当前重复条目（编辑已有条目时移入回收站）。选「不合并」则保持原样。
- **未安装该应用的设备也显示绑定（用户反馈）**：绑定应用时把系统应用名保存到 `androidAppName` 字段（随 KDBX 同步/导出保留）；详情页/编辑页显示优先取本机已安装应用名，未安装回退保存的应用名，再回退包名（旧条目无保存名时同旧行为）。

## 测试

- Android 512 → 516 项 0 失败（AppBindingsTest +4：displayLabel 回退、mergeCandidates 同名/同包名/排除自身与回收站、mergeInto 字段合并/备注拼接/bwId 继承）；扩展 1680 项 0 失败（未改扩展源码）。

# PassVault v1.17.78

本地保存失败横幅在后续成功保存后清除（第 77 轮，D 实测发现）：存储只读/写满导致首页留下「本地保存失败：…」后，即使存储恢复、后续保存成功，横幅仍一直显示，误导用户以为数据没保存。

## 修复

- **保存失败横幅不随成功保存清除（第 77 轮，D 实测发现）**：`App.persist` 只在 catch 里把 `syncStatus` 设为「本地保存失败：…」，成功路径从未重置；16384 实测 chmod 555 新建 r77-ro 失败留横幅 → chmod 755 编辑保存成功（vault.bin 31734B 落盘、详情备注 ro-ok）后首页仍显示「本地保存失败：…」。修复：新增 `syncStatusAfterLocalSave(current, idle)` 与 `App.idleSyncStatus()`（解锁/清除 WebDAV/恢复成功共用），成功保存时若当前是失败横幅则恢复常规状态（不覆盖同步中/已同步/同步失败）；`LOCAL_SAVE_FAIL_PREFIX` 统一前缀。

## 测试

- Android 511 → 512 项 0 失败（AppLocalSaveFailureTest +1）；扩展 1680 项 0 失败（未改扩展源码）。
- 修前红：`AppLocalSaveFailureTest.local save failure banner clears after a later successful save` 失败（旧实现原样返回失败文案）；反向验证回退后同测试再红；修后绿。

# PassVault v1.17.77

Bitwarden API 拉取的字段清洗口径对齐 JSON 导入/扩展（第 77 轮，A/B 对齐）：`BwImport.mapSync` 的条目附加字段、信用卡有效期、文件夹名改用 `JsText.isBlank` / 非空串判定，修复同一份 Bitwarden 数据「API 拉取」与「JSON 导入」在 BOM-only / U+001C-only 字段上产出不同（entries 多 BOM 值、有效期丢月份、U+001C 文件夹名被丢）。

## 修复

- **Bitwarden API 拉取字段清洗与 JSON 导入不一致（第 77 轮，A/B 对齐）**：`BwImport.kt` 用 Kotlin `isNullOrBlank()`（不剥 BOM、却把 U+001C–U+001F 当空白），`Interop.importBitwardenJson` / 扩展 `interop.js parseBwJsonItem` 用 `JsText.isBlank`（剥 BOM、不剥 U+001C）与「只丢空串」的文件夹名判定。例：信用卡 `expYear` 为 BOM-only、`expMonth` 为 U+001C-only：JSON 导入得有效期 U+001C，API 拉取得 BOM；身份/自定义字段值为 BOM-only：JSON 导入丢弃、API 拉取保留；文件夹名为 U+001C：JSON 导入保留为 tag、API 拉取丢弃。修复：`addEntry`/有效期 `filter` 改 `JsText.isBlank`；文件夹名收集与 tag 改 `isNullOrEmpty` / 非空（对齐 Interop `name.isEmpty()`、扩展 `id && name`）；`folderId` 判空改 `isNotEmpty`。`BwImportMappingTest` 新增同数据双路径一致断言（含 JSON 导入对照）。

## 测试

- Android 510 → 511 项 0 失败（BwImportMappingTest +1）；扩展 1680 项 0 失败（未改扩展源码）。
- 修前红：`BwImportMappingTest.blank-like fields follow JsText rules like the json import` 失败 `expected:<{有效期=, 安全码=}> but was:<{持卡人=BOM, 有效期=BOM}>`；反向验证回退 `BwImport.kt` 后再红 1 项；修后绿。

# PassVault v1.17.76

浏览器登录保存账号/密码清洗口径对齐扩展（第 76 轮，G/A）：`BrowserLogin` 改走 `sanitizeXmlText` + `JsText.trim`，修复 BOM/控制字符账号在两端匹配与保存结果不同（Android 重复新建条目、保存带 BOM/控制字符账号；密码控制字符保存原文）。

## 修复

- **登录保存账号/密码清洗口径两端不一致（第 76 轮，G/A 对齐）**：`BrowserLogin.kt` 的 `from`/`decide`/`prepare` 用 Kotlin `trim()`（不剥 BOM、把 U+001C–U+001F 当空白）且不做 `sanitizeText`，扩展 `service-worker.js` 的 `decideLogin` 用 `sanitizeText(String(username)).trim()`（剥 C0 非法控制字符与 U+FFFE/U+FFFF，再 JS trim）。例：账号 `\uFEFFalice@example.com`（已有 `alice@example.com` 条目）扩展判定更新、Android 新建重复条目；账号 `al\u0000ice` 扩展保存 `alice`、Android 判 `MissingAccount`；密码 `pa\u0007ss` 扩展保存 `pass`、Android 保存原文且 `Unchanged` 误判为更新。修复：新增 `loginAccount(raw) = JsText.trim(sanitizeXmlText(raw))`（账号归一化，对齐扩展），`from` 密码先 `sanitizeXmlText` 再存（剥完为空视为空密码），匹配已有条目改 `JsText.trim`（对齐扩展 `String(...).trim()`），`validAccount` 只留长度上限（1..320 单端防御）；新增共享向量 `interop/login-account-cases.json`（36 条，含 BOM/NBSP/U+001C/控制字符/C1/代理对边界）两端同读。

## 测试

- Android 507 → 510 项 0 失败（BrowserLoginTest 新增 login_normalizesAccountAndPasswordLikeExtension / decision_matchesAccountsWithExtensionWhitespaceRules / account_sharedVectorsMatchExtension）；扩展 1643 → 1680（fields 138 → 175：共享向量 36 条 + 存在断言）。
- 修前红：`BrowserLoginTest.account_sharedVectorsMatchExtension` 失败 `loginAccount(pad-bom) expected:<alice> but was:<\\uFEFFalice>`，`decision_matchesAccountsWithExtensionWhitespaceRules` 失败 `expected:<Update(id=1, ...)> but was:<Create>`；反向验证回退 `loginAccount` 后再红 5 项；修后绿。

# PassVault v1.17.75

浏览器登录 origin 归一化空白口径对齐扩展（第 75 轮，G/A）：`loginOrigin` 改 `JsText.trim` + JS 控制字符集，修复 BOM/U+001C 前后缀的 URL 两端结果不同（扩展剥 BOM、拒绝 U+001C；Android 相反）。

## 修复

- **登录 origin 空白口径两端不一致（第 75 轮，G/A 对齐）**：`BrowserLogin.kt` 的 `loginOrigin` 用 Kotlin `trim()`（不剥 BOM、却把 U+001C–U+001F 当空白）与 `isISOControl()`（额外拒绝 U+0080–U+009F），扩展 `fields.js` 用 JS `trim()` 与 `c < 0x20 || c === 0x7f`。例：`\uFEFFgithub.com` 扩展得 `https://github.com`、Android 得 null；`\u001cgithub.com` 扩展拒绝 null、Android 得 `https://github.com`；`https://github.com/\u0085x`（stored）扩展得 origin、Android 拒绝。修复：改走 `JsText.trim` + `it.code < 0x20 || it.code == 0x7f`；新增共享向量 `interop/login-origin-cases.json`（28 条，含 BOM/NBSP/U+001C/C1/制表符/换行边界）两端同读。

## 测试

- Android 506 → 507 项 0 失败（BrowserLoginTest 新增 origin_sharedVectorsMatchExtension 读共享向量 28 条）；扩展 1614 → 1643（fields 109 → 138：共享向量 28 条 + 存在断言）。
- 修前红：`BrowserLoginTest.origin_sharedVectorsMatchExtension` 失败 `loginOrigin(u001c-prefix) expected:<null> but was:<https://github.com>`；反向验证回退修复后再红；修后绿。

# PassVault v1.17.74

自动填充字段分类空白口径对齐扩展（第 74 轮，G/A）：网页表单字段识别 `classifyField` 改用 `JsText` 的 JS 空白集（NBSP/BOM/U+001C 等）与 JS 正则空白集，修复同一表单扩展识别为密码/用户名/验证码、Android 识别为 null（或相反）的两端不一致。

## 修复

- **自动填充字段分类空白口径两端不一致（第 74 轮，G/A 对齐）**：`AutofillParser.classifyField` 的 compactSignals/compactDeclared 用 Java 正则 `\s`（仅 ASCII 空白，不剥 NBSP/BOM）、tokenizedSignals/htmlType/autofillHints 用 Kotlin `trim()`（不剥 BOM、却把 U+001C–U+001F 当空白）、htmlAutocomplete 只按空格/TAB 拆词；扩展 `fields.js` 用 JS `\s` 与 JS `trim()`。同一表单在扩展被识别为 otp/username/password，Android 返回 null（或相反）。修复：全部改走 `JsText.JS_WS` 正则与 `JsText.trim`；新增共享向量 `interop/field-classify-cases.json`（28 条，含 NBSP/BOM/U+001C/换行边界）两端同读。

## 测试

- Android 505 → 506 项 0 失败（AutofillLogicTest 新增 classifyField_sharedVectorsMatchExtension 读共享向量 28 条）；扩展 9 套件 1585 → 1614（fields 80 → 109：共享向量 28 条 + 1 项存在断言）。
- 修前红：`AutofillLogicTest.classifyField_sharedVectorsMatchExtension` 失败 `classifyField(autocomplete-nbsp-split) expected:<otp> but was:<null>`；反向验证回退修复后再红；修后绿。

# PassVault v0.4.54

浏览器扩展笔记图片显示修复（第 71/72 轮，用户反馈）：笔记图片 id 含点号等字符时不再被过滤，data-img-id 原样保留（与 KDBX 二进制名 `img-<id>` 对应），修复扩展里笔记图片显示「未找到二进制」；`.pvault` 导入 items 数组元素丢弃对齐 Android。

## 修复

- **笔记图片显示「未找到二进制」（第 72 轮，用户反馈）**：`markdown.js` 渲染 `![](monica-image://<id>)` 时用 `replace(/[^A-Za-z0-9_-]/g, '')` 过滤 id，含点号的 id（如 Android 端 `img.1`，二进制名 `img-img.1`）被改成 `img1`，popup 按 `img-<data-img-id>` 找不到 KDBX 二进制 → 显示「（图片 xxx 未找到二进制）」。修复：id 原样保留（`inline()` 输入已整体 HTML 转义，放进属性值安全），data-img-id 与二进制名一一对应；edge-cases 断言改为「id 保留 + HTML 转义」并新增点号 id 断言，browser-e2e 图片笔记用例加带点号图片 id `dot.img2` 端到端加载 KDBX 二进制。
- **`.pvault` 导入 items 数组元素两端不一致（第 71 轮，G）**：扩展 `normalizeVault` filter 用 `typeof it === 'object'` 判断条目，数组元素 `[1,2]`/`[]` 被当成条目保留（多 2 条空标题条目），Android `parsePvaultJson` 丢弃。修复：filter 加 `!Array.isArray(it)`；共享向量 `interop/pvault-weird.json` items 追加 `[1,2]`、`[]`（两端仍 6 条）；Android `InteropPvaultTest` 加断言。

## 测试

- 扩展 9 套件 1583 → 1585（service-worker 305、edge-cases 238→239、browser-e2e 79→80）；Android 505 项 0 失败（InteropPvaultTest 加数组元素断言，仍 505）。
- 修前红：`service-worker.mjs` 304 通过 1 失败（count=8）；`edge-cases.mjs` 237 通过 2 失败（图片 id 过滤）；`browser-e2e.mjs` 笔记详情 `miss:true` + 两张图片等待超时。修后绿：305 / 239 / 80 全通过。

# PassVault v1.17.73

复制密码后 CJ 输入法等立即显示剪贴板内容 + 条目可绑定应用并显示应用图标（第 70 轮用户需求）；合并第 68/69 轮 KDBX 跨端语义对齐修复（类型判定 / 图片 id / 顶层数字 / PV_Data 非字符串 / 旧版 _pvEntries）。

## 新功能

- **条目绑定应用 + 应用图标（第 70 轮）**：编辑条目新增「绑定应用」卡片，从已安装应用列表（图标 + 名称 + 包名，支持搜索）选择应用；绑定后详情页显示应用图标与名称（点击打开应用）、密码列表左侧显示应用图标。包名存 `fields["androidPackage"]`，与自动填充的严格包绑定同一字段——自动填充选择页「已绑定到此应用」分组与解锁后唯一匹配自动填充直接生效；随 KDBX `PV_Data` 跨端同步（扩展端保留字段）。

## 修复

- **复制密码后输入法剪贴板不立即显示（第 70 轮用户反馈）**：`copySensitive` 给剪贴板打了 `EXTRA_IS_SENSITIVE` 敏感标记，Android 13+ 输入法（CJ 输入法等）默认不把敏感剪贴板内容放进剪贴板面板/历史，要过一会才出现。修复：默认不再标记敏感内容（输入法立即显示），45 秒自动清除不变；「设置 → 安全 → 剪贴板」新增「复制时标记为敏感内容」开关（默认关），需要隐藏系统剪贴板预览时可手动开启。
- **KDBX 类型判定 / 图片 id / pvault 顶层数字两端不一致（第 68 轮）**：无 `PV_Type` 时 Android 类型判定补 UserName 空条件；笔记图片 id 提取改 `JsText.JS_WS` + `JsText.trim`；`.pvault` 顶层数字改 `JsText.trim`（共享向量 kdbx-type 7 条 / note-image 13 条 / pvault-top 41 条）。
- **KDBX PV_Data 非字符串 / 顶层非对象两端不一致（第 69 轮）**：Android `KdbxVault.parsePvData` 改 JsonElement 宽容解析（对齐扩展 `JSON.parse || {}` + JS `String(v)`；数组/字符串按 JS Object.keys 索引键、null 跳过、数字走 JS Number::toString），`_pvNoteOrder` 改 JS Number + trunc；扩展 decode 值统一 `String(v)`。
- **旧版 PV_Data._pvEntries 自定义字段扩展 decode 未迁移（第 69 轮）**：扩展 `parseLegacyEntries` 对齐 Android `List<FieldEntry>` 解码规则；Android legacy key 空白判定改 `JsText.isBlank`。

## 测试

- Android 单测 505 项 0 失败（+7：KdbxVaultTest 共享向量 kdbx-pvdata 33 条、AppBindingsTest 4 项、ClipSensitiveTagTest 2 项）；扩展 1583 项 0 失败（kdbx-roundtrip 262，共享向量 kdbx-pvdata 33 条两端同读）。
- 反向验证：Android 回退 KdbxVault.kt → `shared kdbx pvdata vector FAILED 1`；扩展回退 kdbx.js → step18 断言失败。

# PassVault v1.17.72

WebDAV 服务器地址校验对齐扩展对首尾 C0 控制字符的处理（第 67 轮，G/A）：`UrlPolicy.error` 在校验前剥离首尾 C0 控制字符（U+0000–U+0020），与扩展 `new URL()`（WHATWG 解析前剥离 leading/trailing C0 control or space）一致；`UrlPolicy.normalize` 仍保留原样（与扩展 `WebDavClient` 一致）。

## 修复

- **URL 解析器 C0 控制字符差异（第 67 轮，G/A）**：扩展 `validateServerUrl` 先 JS `trim` 再 `new URL()`（WHATWG 解析前剥离首尾 C0 控制字符 U+0000–U+0020）→ `"\u001Chttps://dav.example.com"`、`"https://dav.example.com\u001C"`、`"\u0000https://..."` 扩展接受且 normalize 保留原样；Android `UrlPolicy.error` 只 `JsText.trim` 后直接 `toHttpUrlOrNull()`，okhttp 拒绝含控制字符的 URL → 报「地址格式不正确」；host 中间的控制字符两端都拒绝。修复：`UrlPolicy.error` 在校验/解析前用 `text.trim { it <= ' ' }` 剥离首尾 C0（判空仍在剥离前，`"\u001C"` 仍报格式不正确），`normalize` 不变。

## 测试

- 共享向量 `android/app/src/test/resources/interop/url-cases.json` 27 → 35 条（新增 U+001C 前缀/尾部、U+0000 前缀、host 中间 U+001C 拒绝、空格夹 C0、U+001F 包裹、尾斜杠后 U+001C、多 C0 前缀；期望由扩展 `validateServerUrl`/`WebDavClient` 生成，两端同读）：扩展 `webdav` 111 → 126（9 套件 1401 → 1416）；Android `UrlPolicyTest` 共享向量断言 +8（496 项，0 失败 0 跳过）。
- 反向验证：修前 `UrlPolicyTest` `shared url vector` FAILED（`U+001C 前缀（WHATWG 剥离 C0） error expected:<null> but was:<地址格式不正确…>`，android-url-before-red.log）；修后全绿（android-url-after-green.log）。

# PassVault v1.17.71

剩余 Kotlin trim 共享点对齐扩展（第 66 轮，G/A）：`UrlPolicy`（服务器地址校验/规范化）、`Prefs.setDav`/`tagOrder`、`App.removeTag`、`FaviconCache` 全部改走 `JsText`（JS trim 空白集）；WebDAV 非 http(s) 协议提示、IDN 域名转 punycode、DAV 认证头判空与扩展一致。

## 修复

- **剩余 Kotlin trim 共享点与扩展不一致（第 66 轮，G/A）**：① `UrlPolicy.error`/`normalize` 用 Kotlin `trim`/`isBlank`（BOM U+FEFF、NBSP U+00A0、全角空格不算空白；U+001C–1F 算空白），扩展 `webdav.validateServerUrl`/`WebDavClient` 用 JS `trim` → `"﻿https://dav.example.com"` 扩展接受、Android 报地址格式不正确；`""` 扩展报格式不正确、Android 报请填写服务器地址；`ftp://` 扩展提示「只支持 http(s) 地址」、Android okhttp 只认 http(s) 误报格式错误。② `Prefs.setDav`/`tagOrder`/`setTagOrder` 与 `App.removeTag` 用 Kotlin trim/isBlank → BOM/NBSP 包裹的 user/dir/标签保存或删除结果与扩展不同（扩展 `storeConfig`/`removeTagInVault` 用 JS trim）。③ `FaviconCache.domainFromUrl`/`normalizeDomain` 用 Kotlin trim/isBlank → `"﻿https://www.example.com"`、`" example.com "` 扩展能提取域名、Android 返回 null；IDN 域名 `https://例え.jp` 扩展转 punycode `xn--r8jz45g.jp`、Android `URI.host` 返回 null。④ `WebDavClient` 构造不做 url/user/dir 空白清洗与目录去斜杠回退，认证头用 Kotlin isBlank。修复：`UrlPolicy`、`Prefs`（新增 `davFields`/`cleanTagOrder`）、`TagOrder.normalizeTag`、`App.removeTag`、`FaviconCache`（新增 `hostOf` 回退取 authority + `IDN.toASCII`）、`WebDavClient`（新增 `normalizeDavConfig`）全部改走 `JsText`；`UrlPolicy.error` 先按 `java.net.URI` scheme 判非 http(s)；扩展 `WebDavClient`/`storeConfig` 对 `davUser` 做 JS `trim`（同轮 ext-v0.4.53）。

## 测试

- 新增共享向量（两端同读）：`interop/url-cases.json` 27 条、`interop/dav-cases.json` 10 条、`interop/favicon-cases.json` 29 条（20 domainFor + 9 normalizeDomain）、`interop/tag-remove-cases.json` 11 条。扩展 9 套件 1302 → 1401（vault-ops 376、favicon 66、webdav 111、service-worker 305）；Android 单测 489 → 496（UrlPolicyTest +1、FaviconTest 新增 2、DavConfigTest 新增 2、TagOrderTest +2），0 失败 0 跳过。
- 反向验证：修前（旧 Kotlin trim 实现）`UrlPolicyTest`/`FaviconTest`/`DavConfigTest`/`TagOrderTest` 7 项 FAILED（android-before-red.log）；修后 18 项全绿（android-after-green.log）。扩展修前 `webdav` `dav 共享 空白包裹三字段` FAILED（user 为 `" alice "`）；修后 111 项全绿。

# PassVault v0.4.53

WebDAV 配置空白口径对齐 Android（第 66 轮，G/D）：`WebDavClient` 构造与 `storeConfig` 保存时对 `davUser` 做 JS `trim`（与 Android `Prefs.setDav` 一致）；新增共享向量 `url-cases.json` / `dav-cases.json` 两端同读，服务器地址校验/规范化与 DAV 配置清洗（BOM/NBSP/全角空格/U+001C）两端一致。

## 修复

- **DAV 用户名保存未 trim（第 66 轮，G）**：Android `Prefs.setDav` 对 url/user/dir 做 trim，扩展 `storeConfig` 保存 `davUser` 原样、`WebDavClient` 构造也不 trim → `" alice "` Android 存 `alice`、扩展存 ` alice `（`"﻿alice﻿"` 扩展还保留 BOM，Basic 认证用户名带 BOM）。修复：`service-worker.js` `storeConfig` 与 `webdav.js` `WebDavClient` 构造对 `davUser` 做 JS `trim()`，与 Android 对齐。

## 测试

- 新增共享向量 `android/app/src/test/resources/interop/url-cases.json` 27 条、`dav-cases.json` 10 条（BOM/NBSP/全角空格/U+2028/U+2029/U+2003/U+001C/非 http(s) 协议/IDN/尾斜杠等，期望由扩展实现生成、两端同读）：扩展 `webdav` +55（56 → 111）、`service-worker` +1（304 → 305），9 套件 1302 → 1401 全通过。
- 反向验证：修前 `webdav` 共享向量 `dav 共享 空白包裹三字段` FAILED（user 为 `" alice "`）；修后 111 项全绿。

# PassVault v1.17.70

密码修改历史解析改为逐条宽容，对齐扩展 `parseHistory`（第 65 轮，G/B）：`History.parse` 不再用 kotlinx 严格整段解码，改为逐条解析（坏元素跳过或按 JS `Number`/`String` 规则转换），一条畸形记录不再让整段历史被丢弃/清空。

## 修复

- **密码修改历史解析一端严格一端宽容（第 65 轮，G/B）**：扩展 `vaultops.parseHistory` 逐条宽容（`h && h.a === '修改密码'` 过滤，`t = Number(h.t) || 0`，`old != null` 时 `String(h.old)`），Android `History.parse` 用 kotlinx 严格解码整个 `List<HistoryEntry>`——`fields.history` 里只要有一条畸形元素（`t` 为字符串 `"7"`/`"bad"`、缺 `t`、元素为 `null`/字符串、`a` 非字符串、`old` 为数字/布尔），Android 整段解析失败返回空列表，详情页不显示历史，且 `History.stripNonPassword` 会把整段 `history` 键删掉（保存/同步后历史数据永久丢失）；扩展同一条目仍保留好记录。修复：`History.parse` 改为 `Json.parseToJsonElement` 逐条解析（Models.kt），按扩展规则过滤/转换：`a` 必须是字符串 `"修改密码"`；`t` 按 JS `Number(v) || 0`（字符串按 JS StringToNumber：JS trim 后空串 0、`0x`/`0b`/`0o` 前缀、十进制含指数、`Infinity`，其余 NaN→0；布尔 true→1；缺省/null→0）；`old` 非 null 时按 JS `String(v)`（字符串原样、布尔字面量、数字取原文）。

## 测试

- 共享向量 `android/app/src/test/resources/interop/history-cases.json` 10 → 25 条（新增 15 条畸形元素用例：坏 `t` 字符串不拖垮整段、`t` 数字字符串/带空格/科学计数法/十六进制/空串/布尔/负数、缺 `t`、`null` 元素、字符串元素、`a` 非字符串、`old` 数字/布尔/null/空串混合；期望由扩展 `parseHistory` 生成，两端同读）：扩展 `vault-ops` +15（349 → 364，9 套件 1287 → 1302）；Android `HistoryTest` 新增 `malformed history entries are skipped leniently like extension`（488 → 489，0 失败 0 跳过）。
- 反向验证：修前（严格解码）`HistoryTest` 2 项 FAILED（新用例 + 共享向量，history-red.log）；修后全绿（history-green.log）。

# PassVault v1.17.69

笔记 Markdown 渲染/预览空白口径对齐扩展（第 64 轮，B/A）：`Md.plain`/`Md.build`/`MdRich` 行 trim 与判空改用 `JsText`（JS trim：BOM/NBSP/全角空格算空白、U+001C–1F 不算），正则里的 `\s` 改用 JS 空白集字符类 `JS_WS`（Java `\s` 只含 ASCII 空白），与扩展 `markdown.js` 一致。

## 修复

- **笔记 Markdown 渲染/预览空白口径两端不一致（第 64 轮，B/A）**：Android `Md.plain`/`Md.build` 用 Kotlin `trim`/`isBlank` 与 Java 正则 `\s`（只含 ASCII 空白、不把 BOM 当空白、把 U+001C–1F 当空白），扩展 `markdown.js` 用 JS `trim` 与 JS `\s`（含 NBSP/BOM/全角空格/U+2028/2029）→ 行首 BOM 标题 `"﻿# 标题"` 扩展预览 `标题`、Android 保留 `﻿# 标题`；`"#\u00A0标题"`（NBSP）/`"-\u3000项"`（全角空格）扩展识别为标题/列表、Android 原样保留；BOM-only 行扩展跳过、Android 保留 BOM；U+001C-only 行相反。修复：`JsText` 新增 `trimEnd`；`Markdown.kt` 的 `plain`/`build`/`MdRich` 全部改走 `JsText.trim`/`isBlank`/`trimEnd`，所有正则 `\s` 换成与 JS `\s` 等价的 `JS_WS` 字符类。

## 测试

- 共享向量 `android/app/src/test/resources/interop/note-markdown-cases.json` 10 → 25 条（新增行首 BOM 标题/列表、NBSP 标题/列表/引用/任务、全角空格、em space、U+2028、U+001C 前后缀、BOM-only、U+001C-only、尾部 BOM 与混合多行；期望由扩展 `md.plain`/`extractImageIds` 生成，两端同读）：扩展 `vault-ops` +26（323 → 349，9 套件 1261 → 1287）；Android `MarkdownTest` 新增 `build uses JS whitespace like extension render`（487 → 488，0 失败 0 跳过）。
- 反向验证：临时还原 `Markdown.kt`/`JsText.kt` → `MarkdownTest` 2 项 FAILED（共享向量 + build JS whitespace，md-red.log）；恢复后 8 项全绿（md-green.log）。

# PassVault v1.17.68

保存条目字段清洗对齐扩展（第 63 轮，G/A）：Android 保存条目改用 `sanitizedForSave()`（删除空串字段、丢弃空 key 自定义字段、空标题回退「未命名」），编辑页标题/自定义字段校验改用 `JsText.isBlank`（JS trim 空白集），与扩展 `saveItemIntoVault`/`cleanFields`/popup 校验一致。

## 修复

- **保存条目清洗两端不一致（第 63 轮，G/A）**：Android `App.putItem` 用 `sanitizeInPlace()`（对齐导入 `normalizeVault`：保留空串字段、空 key 自定义字段回退「自定义字段」、清洗后空标题留空串），扩展保存走 `saveItemIntoVault`/`cleanFields`（删除空串字段、丢弃空 key 自定义字段、空标题回退「未命名」）→ 用户在 Android 清空用户名/密码保存后条目仍带空串字段（`fields["username"]=""`），扩展同操作删除该字段；空 key 自定义字段 Android 变「自定义字段」、扩展丢弃；标题仅 BOM 时 Android 编辑页放行（Kotlin `isBlank` 不把 BOM 当空白）保存出空标题、扩展提示「请填写标题」。修复：新增 `VaultItem.sanitizedForSave()`/`sanitizeForSaveInPlace()`（Models.kt，在 `sanitized()` 基础上删空串字段、丢空 key 自定义字段、空标题回退「未命名」），`App.putItem` 改调用；`EditScreen` 标题与自定义字段校验改用 `JsText.isBlank`（与扩展 popup `String(...).trim()` 同空白集）。

## 测试

- 新增共享向量 `android/app/src/test/resources/interop/save-cases.json` 14 条（基本 trim/空串字段删除/纯空白 plain 字段/BOM·NBSP·全角空格/BOM 与空格 key 自定义字段丢弃/非密空白 trim 成空串/密字段保留空白/BOM 与 U+001C-only 标题回退未命名/控制字符/tags 清洗，两端同读）：扩展 `vault-ops` +15（308 → 323，9 套件 1246 → 1261）；Android `SaveCleanTest` 读同一向量（486 → 487，0 失败 0 跳过）。
- 反向验证：临时把 `sanitizedForSave()` 回退为 `sanitized()` → `SaveCleanTest` FAILED（AssertionError at SaveCleanTest.kt:55）；恢复后 487 全绿。

# PassVault v1.17.67

搜索关键词 trim/判空口径对齐扩展（第 62 轮，G/A）：Android 列表搜索、笔记搜索与自动填充选择器搜索改用 `JsText.trim`/`JsText.isBlank`（JS trim：BOM/NBSP 算空白，U+001C–1F 不算），与扩展 `listItems`/`matchQuery`/`runSearch` 的 `String(query||'').trim()` 一致。

## 修复

- **搜索关键词空白集两端不一致（第 62 轮，G/A）**：Android `HomeScreen` 密码/笔记列表与 `AutofillPickerModel` 用 Kotlin `trim`/`isBlank`（BOM 不算空白、U+001C–1F 算空白），扩展 `vaultops.listItems`/`matchQuery`、`content.js` `runSearch` 用 JS `trim`（BOM/NBSP 算空白）→ 搜 `"﻿"`（BOM-only）扩展当空查询返回全部、Android 当非空搜索无结果；搜 `"﻿r35"` 扩展命中 r35、Android 无结果；搜 `"r35"` 相反（Android 命中、扩展不命中）。修复：新增 `searchQuery(raw) = JsText.trim(raw).lowercase()` 与 `passwordMatchesQuery(item, q)`（HomeScreen.kt，与 `noteMatchesQuery` 同口径），密码/笔记搜索入口与 `AutofillPickerModel.buildView` 的 `query.trim()` 改走 `JsText`。

## 测试

- 新增共享向量 `android/app/src/test/resources/interop/search-cases.json` 19 条（BOM-only/BOM 前后缀/NBSP/全角空格/U+001C 前后缀/标签/用户名/网址/笔记正文，两端同读）：扩展 `vault-ops` +20（288 → 308，9 套件 1226 → 1246）；Android `SearchQueryTest` 读同一向量（+1）与 `AutofillPickerModelTest` 新增 2 项（486，0 失败 0 跳过）。
- 反向验证：回退 `JsText` 改动 → 3 项 FAILED（`BOM-only 查询按 JS trim 归空返回全部 expected:<true> but was:<false>` 等）；恢复后 486 全绿。

# PassVault v1.17.66

标签输入/标签排序空白口径对齐扩展（第 61 轮，G/A）：`TagOrder.parseInput`/`ordered` 改用 `JsText.trim`/`JsText.isBlank`（BOM U+FEFF 按 JS 语义算空白），编辑页 4 处标签文本解析改用 `TagOrder.parseInput`，与扩展 `vaultops.parseTagInput` 同分隔符/同 trim/同去重。

## 修复

- **标签输入清洗与排序空白口径两端不一致（第 61 轮，G/A）**：Android `TagOrder.parseInput`/`ordered` 用 Kotlin `trim`/`isNotBlank`（BOM 不算空白、U+001C–1F 算空白），扩展 `popup.js` `parseTagInput` 与 `listAllTags` 用 JS `trim`（BOM 算空白）→ 输入 `"﻿tag﻿"` 扩展得 `tag`、Android 保留 BOM；BOM-only 标签扩展过滤、Android 保留。修复：`TagOrder.parseInput`/`ordered` 改 `JsText.trim`/`JsText.isBlank`；`EditScreen` 4 处 `tags.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }`（含 `.distinct()`）改用 `TagOrder.parseInput(tags)`（与扩展 `parseTags` 同分隔符集合 `,，;；:：`、同 JS trim、同去重）。

## 测试

- 共享向量 `android/app/src/test/resources/interop/tag-cases.json` 13 条（BOM/NBSP/全角空格/U+001C/分号冒号/去重等，扩展 `vault-ops.mjs` 同读）：Android `TagOrderTest` 新增 `shared tag vector matches extension parseTagInput`（482 → 483，0 失败 0 跳过）。
- 反向验证：回退 `TagOrder.kt` → 新测试 FAILED（BOM 包裹用例 `expected:<[tag]> but was:<[﻿tag﻿]>`）；恢复后 483 全绿。

# PassVault v0.4.52

标签输入清洗对齐 Android（第 61 轮，G/A）：`parseTagInput` 抽到 `vaultops` 导出作为单一实现（popup 委托调用），拆分/去控制字符/JS trim/去空/去重口径与 Android `TagOrder.parseInput` 一致，两端同读共享向量。

## 修复

- **标签输入清洗空白口径两端不一致（第 61 轮，G/A）**：Android `TagOrder.parseInput` 用 Kotlin `trim`（BOM U+FEFF 不算空白），扩展 `popup.js` `parseTagInput` 用 JS `trim`（BOM 算空白）→ 同一输入 `"﻿tag﻿"` 扩展得 `tag`、Android 保留 BOM；`TagOrder.ordered` 的 `isNotBlank` 对 BOM-only 标签也保留而扩展 `listAllTags` 过滤。修复：`parseTagInput(raw)` 移到 `vaultops.js` 导出（去控制字符 → 按 `[,，;；:：]` 拆分 → JS trim → 去空 → 去重），`popup.js` 的 `parseTagInput` 改为委托 `PV.vaultops.parseTagInput`；Android `TagOrder.parseInput`/`ordered` 改用 `JsText.trim`/`JsText.isBlank`，`EditScreen` 4 处标签文本解析改用 `TagOrder.parseInput(tags)`（与扩展同分隔符/同 trim/同去重）。

## 测试

- 新增共享向量 `android/app/src/test/resources/interop/tag-cases.json` 13 条（BOM/NBSP/全角空格/U+001C/分号冒号/去重等，两端同读）：扩展 `vault-ops` +14（274 → 288），9 套件 1212 → 1226 全通过；Android `TagOrderTest` 新增 `shared tag vector matches extension parseTagInput`（482 → 483）。
- 反向验证：回退 `TagOrder.kt` → 新测试 FAILED（BOM 包裹用例 `expected:<[tag]> but was:<[﻿tag﻿]>`）；恢复后 483 全绿。

# PassVault v0.4.51

密码修改历史两端对齐（对齐 Android）：旧密码为空的条目首次设置密码不再写「修改密码」历史；`old` 为 null 时序列化省略该键，与 Android `History.encode` 一致。

## 修复

- **旧密码为空的条目经浏览器保存条更新密码时扩展写入 `old:null` 历史（第 60 轮，G/A）**：扩展 `service-worker.js` `applyLogin` update 分支无条件 `recordPasswordHistory(item.fields, item.fields.password || '')`；Android `BrowserLogin.prepare` 走 `History.shouldRecordPasswordChange`（旧密码非空才记，`BrowserLoginHistoryTest` 已覆盖「首次设置密码不记 history」），扩展自身 `vaultops.saveItemIntoVault` 也要求 `oldPw` 非空。修复：`applyLogin` 仅在旧密码非空时记录，并委托 `vaultops.recordPasswordHistory`。
- **history 序列化 `old:null` 两端不同（第 60 轮，G）**：Android `History.encode`（kotlinx `encodeDefaults=false`）省略 `old=null`，扩展 `vaultops.parseHistory`/`recordPasswordHistory` 写出 `"old":null`；同一份 history 在两端指纹不同（`itemFingerprint`），冲突副本 strip 后再次记录密码时两端 JSON 分叉。修复：`parseHistory`/`recordPasswordHistory` 在 `old == null` 时省略该键（`old=""` 保留）；`stripNonPasswordHistory` 委托 `vaultops.parseHistory`，SW 里删除第二份 `recordPasswordHistory` 实现。

## 测试

- 新增共享向量 `android/app/src/test/resources/interop/history-cases.json` 10 条（两端同读）：扩展 `vault-ops` +14（260 → 274）、`service-worker` +4（300 → 304，含 [3b] 旧密码为空不记 history）；Android `HistoryTest` 新增 `shared history vector matches extension parse and encode`（481 → 482）。
- 反向验证：回退 `vaultops.js`/`service-worker.js` → `vault-ops` 5 条红、`service-worker` 2 条红（[3b] 与 [4c2] 冲突副本 history）；恢复后 274/304 全绿。
- 扩展 9 套件 1194 → 1212 项全通过。

# PassVault v1.17.65

Android 列表摘要/预览/详情行与标题回退对齐扩展：判空统一走 JS `trim` 空白集（JsText），password/panel 摘要返回 trim 后的值，空白密码显示掩码行，标题仅空串回退「未命名」。

## 修复

- **列表摘要/预览/详情行判空两端不同（第 59 轮，A/G）**：扩展 `types.js` `itemSummary`/`previewLines` 与 `popup.js` `detailRows` 用 JS `String.prototype.trim` 判空，Android `Ui.kt`/`DetailScreen.kt`/`HomeScreen.kt` 用 Kotlin `isBlank`/`ifBlank`（不把 BOM U+FEFF 当空白，却把 U+001C–U+001F 当空白）→ 同一份 KDBX 两端显示不同：
  - `username=" alice "`：扩展摘要 `alice`（返回 trim 后值），Android 留原值 ` alice `；`panel` 的 `url` 同理。
  - BOM-only 的 `username`/`bank`/`host` 等：扩展判空跳过并回退（如 password 回退 url），Android 显示 BOM 空行；U+001C-only 相反（扩展显示、Android 跳过）。
  - `password=" "`/`""`：扩展 `f.password ? ...` 为真显示「密码: ••••••」掩码行，Android `isNotBlank` 判空不显示。
  - custom 摘要：扩展 `.filter(Boolean)` 只排除空串（空白/BOM key 保留），Android 用 `isNotBlank` 过滤；custom 预览行则两端都按 trim 过滤。
  - `vps`/`domain`/`cert` 的 `expiresAt=""`：扩展不拼「到期 」，Android 旧代码拼出「到期 」被 `isNotBlank` 巧合过滤，改用 JsText 后暴露。
  - 列表副标题：扩展固定 `itemSummary`（password 已含 trim 后的 username 优先），Android `AccountRow` 另取未 trim 的 `username`；标题回退扩展 `item.title || '未命名'`（仅空串），Android `ifBlank` 把空白/控制字符标题也换成「未命名」。
  修复：`Ui.kt` `itemSummary`/`previewLines` 改用 `JsText.isBlank`/`JsText.trim` 并对齐 JS 真值/非空判断；`DetailScreen.kt` `detailRows`、`hasTotp`、标题与删除确认、`HomeScreen.kt` 副标题/标题/TOTP 显示门、`SettingsScreen.kt` 回收站标题同步。

## 测试

- 新增共享向量 `android/app/src/test/resources/interop/ui-summary-cases.json` 28 条（由扩展 `types.js` 生成，含带空格/BOM/NBSP/U+001C/U+202F 的 username、url、password、custom key、各类型字段）；扩展 `vault-ops.mjs` 读同一份向量断言（203 → 260，总 1137 → 1194），Android `ItemPresentationTest` 读同一份向量断言（479 → 481）并加 `detailRows` JS trim 断言。
- 反向验证：未修 Android 时 `ItemPresentationTest` 新测试 2 条 FAILED（`pw-username-spaces` 摘要 ` alice ` vs `alice`、`detailRows` 含 BOM 银行行/缺 U+001C 持卡人行）；修复后 481 全绿。
- 设备级验证（16384 v1.17.65）：见证据 round-20270101-0834/。

# PassVault v1.17.64

TOTP 普通 secret 归一化对齐扩展：Bitwarden JSON/CSV/KDBX 导入与扫码的 `otpauthToSecret` 保留内部空白（只 trim 两端），不再去掉 ASCII 空格。

## 修复

- **TOTP 普通 secret 归一化两端不同（第 58 轮，B/G）**：扩展 `totp.js` `otpauthToSecret` 第 71 行对非 otpauth/非 steam 的普通 secret `return t`（只 trim 两端，内部空白原样保留）；Android `Totp.normalizeSecret` 原第 120 行 `return t.replace(" ", "")` 去掉所有 ASCII 空格 → `login.totp = "JBSW Y3DP EHPK 3PXP"` 经 Bitwarden JSON/CSV 导入后扩展存 `"JBSW Y3DP EHPK 3PXP"`、Android 存 `"JBSWY3DPEHPK3PXP"`（KDBX 的 PV_Totp 解码与扫码路径同）。改 `return t`；`code()` 内部 `base32Decode` 仍去空白，动态码不变。

## 测试

- 共享向量 `android/app/src/test/resources/interop/totp-cases.json` 新增 `normalized` 13 条（由扩展 totp.js 生成，含带空格/制表/NBSP/首尾空白/steam/otpauth/非法编码）；Android `CrossEndTotpTest` 新增 `normalized secret keeps inner spaces like extension otpauthToSecret`（478 → 479，含 Bitwarden JSON/CSV 导入断言），扩展 `edge-cases [6e]` +3（235 → 238，总 1134 → 1137）。
- 反向验证：回退 `Totp.kt` → 新测试 FAILED（3 条带空格 secret 不一致）；恢复后 479 全绿。
- 设备级验证（16384 v1.17.64）：见证据 round-20270101-0804/。

# PassVault v1.17.63

TOTP 两端边界对齐扩展：1970 前负时间戳的窗口取整与非法 UTF-8 百分号编码（`%FF` 等）的 secret 解码不再与扩展分叉。

## 修复

- **TOTP 负时间戳窗口两端不同（第 57 轮，F/G）**：Android `atSeconds / PERIOD` 向零截断（-1 → 窗口 0），扩展 `Math.floor(nowSec / 30)`（-1 → 窗口 -1），1970 前的系统时间下两端动态码不同。改 `Math.floorDiv(atSeconds, PERIOD.toLong())`。
- **TOTP 非法 UTF-8 百分号编码两端解码不同（第 57 轮，B/G/F）**：`otpauth://...?secret=%FFJBSW...` 扩展 `decodeURIComponent` 抛 URIError 保留原文（base32 跳过 `%` 得 `FFJBSW...`），Android `URLDecoder.decode` 不抛异常而是替换 U+FFFD（得 `JBSW...`）→ 同一 URI 两端动态码不同（`%FF` 单独时 Android 为 null）。新增 `Totp.decodeParam` 等价 JS：`+`→空格、连续 `%XX` 段严格 UTF-8 解码（REPORT），非法则返回未替换 `+` 的原文；secret 与 label 解码统一走它。

## 测试

- 共享向量 `android/app/src/test/resources/interop/totp-cases.json` 142 → 162 条（+7 负时间、+13 非法/特殊百分号编码），remaining 9 → 15 条；Android `CrossEndTotpTest` 同读（478 项不变），扩展 `edge-cases` [6e] 新增 3 项读同一份向量（232 → 235，总 1131 → 1134，9 套件全绿）。
- 反向验证：回退 `Totp.kt` → `CrossEndTotpTest` FAILED（新向量不一致 ≥10 条）；恢复后 478 全绿。
- 设备级验证（16384 v1.17.63）：见证据 round-20270101-0734/。

# PassVault v1.17.62

`.pvault` item 级字段类型规范化对齐扩展：畸形 `favorite`/`deleted`/`createdAt`/`updatedAt`/`noteOrder` 两端解析一致（含 1e400/"Infinity" 边界）。

## 修复

- **item 级畸形类型两端不一致（第 55 轮候选，P2）**：扩展 `normalizeVault` 保留原值，Android `parsePvaultJson` 强类型；且 Android `pvaultLong` 对 `1e400`/`"Infinity"` 得 `Long.MAX_VALUE`（时间戳溢出），与扩展回退 0 不同。`createdAt`/`updatedAt`/`noteOrder` 改用 `pvaultTopNumber`（只认有限数字或十进制数字字符串，JS trim 后匹配、`Math.trunc`，其他 0），删除不再使用的 `pvaultLong`；`favorite`/`deleted` 维持 `pvaultTruthy`。
- 扩展 `ext-v0.4.50` 配套：新增 `vaultops.normalizeVaultItemTop`，`normalizeVault` 逐条调用。

## 测试

- 共享向量 `android/app/src/test/resources/interop/pvault-item-cases.json`（28 条，两端同读）：Android 新增 `InteropPvaultTest.itemLevelTypesMatchExtensionNormalize` 1 项（477 → 478）；扩展 `vault-ops` +29（174 → 203）、`service-worker` +2（298 → 300）。
- 反向验证：回退 `Interop.kt` → `itemLevelTypesMatchExtensionNormalize` FAILED（Infinity 2 条）；恢复后 478 全绿。
- 设备级验证（16384 v1.17.62）：见证据 round-20270101-0704/。

# PassVault v0.4.50

`.pvault` item 级字段类型规范化（对齐 Android）：`favorite`/`deleted`/`createdAt`/`updatedAt`/`noteOrder` 为字符串/数组/对象等畸形类型时两端解析一致。

## 修复

- **扩展 `normalizeVault` 不规范化 item 级 `favorite`/`deleted`/`createdAt`/`updatedAt`/`noteOrder`（保留原值），Android `parsePvaultJson` 用 `pvaultTruthy`/`pvaultLong` 强类型 → 两端不一致（第 55 轮候选，P2）**：畸形 `.pvault` 的 `favorite:"false"`/`createdAt:"1798800000000"` 在扩展里保持字符串，`new Date(item.createdAt)` 等展示/比较与 Android 不同。新增 `vaultops.normalizeVaultItemTop`（与 Android `pvaultTruthy`/`pvaultTopNumber` 同一规则）：`favorite`/`deleted` → JS `!!`（Boolean）；`createdAt`/`updatedAt` → `topNumber`（有限数字或十进制数字字符串 trunc，缺省 0）；`noteOrder` 缺失/null → null，否则 `topNumber`。`normalizeVault` 逐条调用。

## 测试

- 共享向量 `android/app/src/test/resources/interop/pvault-item-cases.json`（28 条，两端同读）：扩展 `vault-ops` +29 项（174 → 203）、`service-worker` +2 项（298 → 300）；Android `InteropPvaultTest.itemLevelTypesMatchExtensionNormalize` 1 项（477 → 478）。
- 反向验证：扩展 `normalizeVaultItemTop` 改回 `return item` → 27 条红；Android 回退 `Interop.kt` → 新测试 FAILED（Infinity 2 条）。
- 扩展 9 套件 1100 → 1131 项全通过。

# PassVault v1.17.61

`.pvault` 顶层字段类型规范化对齐扩展：畸形顶层 `app`/`format`/`rev`/`updatedAt` 两端解析一致（含 Infinity/NaN 边界）。

## 修复

- **`.pvault` 顶层字段类型两端不一致（第 51 轮候选，P2）**：扩展 `normalizeVault` 保留原值（字符串/布尔/数组/对象），Android `parsePvaultJson` 强类型规范化；且 Android `pvaultLong` 对 `1e400`/`"Infinity"` 会转成 `Long.MAX_VALUE` 再截断成 `-1`（format/rev 变 -1、updatedAt 变 9223372036854775807），与扩展回退默认值不同。新增 `pvaultTopNumber`（只认有限数字或十进制数字字符串，JS trim 后匹配、`Math.trunc`），`app` 分支数字加有限检查；与扩展 `vaultops.normalizeVaultTop` 同一规则。
- 扩展 `ext-v0.4.49` 配套：新增 `vaultops.normalizeVaultTop`，`normalizeVault` 顶层改调用。

## 测试

- 共享向量 `android/app/src/test/resources/interop/pvault-top-cases.json`（36 条，两端同读）：Android 新增 `InteropPvaultTest.topLevelTypesMatchExtensionNormalize` 1 项（476 → 477）；扩展 `vault-ops` +37 项（1063 → 1100）。
- 反向验证：回退 `Interop.kt` → `topLevelTypesMatchExtensionNormalize` FAILED（Infinity 4 条）；恢复后 477 全绿。
- 设备级验证（16384 v1.17.61）：见证据 round-20270101-0634/。

# PassVault v0.4.49

`.pvault` 顶层字段类型规范化（对齐 Android）：`app`/`format`/`rev`/`updatedAt` 为字符串/布尔/数组/对象时两端解析一致。

## 修复

- **扩展 `normalizeVault` 顶层字段保留原值（畸形类型），Android `parsePvaultJson` 强类型规范化 → 两端不一致（第 51 轮候选，P2）**：`app` 为数组/对象/数字、`format`/`rev` 为字符串/布尔、`updatedAt` 为字符串/数组时，扩展保留原值（`v.app = v.app || 'passvault'`），Android 解析为 String/Int/Long。新增 `vaultops.normalizeVaultTop`（与 Android `Interop.pvaultTopNumber`/app 分支同一规则）：`app` 只认非空字符串/非零有限数字（JS `String(number)`）/`true`，其余回退 `passvault`；`format`/`rev`/`updatedAt` 只认有限数字或十进制数字字符串（JS trim 后匹配、`Math.trunc`），`format`/`rev` 为 0 回退 1、`updatedAt` 为 0 回退当前时间；Infinity/NaN/0x/布尔/数组/对象回退默认值。`normalizeVault` 改为调用该函数。

## 测试

- 共享向量 `android/app/src/test/resources/interop/pvault-top-cases.json`（36 条，两端同读）：扩展 `vault-ops` 新增 37 项断言（137 → 174）、Android `InteropPvaultTest.topLevelTypesMatchExtensionNormalize` 1 项（476 → 477）。
- 反向验证：扩展 `normalizeVaultTop` 改回旧逻辑 → 24 条红；Android 回退 `Interop.kt` → 新测试 FAILED（Infinity 4 条）。
- 扩展 9 套件 1063 → 1100 项全通过。

# PassVault v1.17.60

Android KDBX 导出不再丢弃未知 `type` 的条目：导入畸形/自定义类型条目后导出、同步均保留，归入「其他」组（对齐扩展）。

## 修复

- **`KdbxVault.encodeInner` 分组只认白名单 type**：密码组仅 `password/card/bank/identity`、笔记组 `note`、其他组仅 `panel/vps/domain/cert/custom`；不在白名单的 type（如畸形 `.pvault` 条目的 `type:"__proto__"` / `"constructor"`）`filter { it.type in types }` 全部落空 → **条目未写入任何分组，导出 KDBX 静默丢失**；扩展 `kdbx.js` 把非密码/笔记/删除的条目一律归「其他」组保留，两端不一致。改为谓词分组：`passwordTypes` 集合进密码组、`note` 进笔记组、其余非删除条目进「其他」组。
- 与扩展 `ext-v0.4.48` 配套：扩展 `PROTECTED_TYPE_FIELDS` 改无原型对象（type 为原型属性名时不再抛 `not iterable` 导致导出失败/解码丢条目）、`putOwn` 保留 `fields["__proto__"]` 键。

## 测试

- Android 单测 475 → 476 项全通过（新增 `ProtoTypeKeyTest` 1 项，读共享样本 `interop/kdbx-proto-type.kdbx`：解码保留 2 条 → 再编码 → 再解码仍 2 条且 type/`__proto__` 字段保留）；修前红：`ProtoTypeKeyTest.kt:38 expected:<2> but was:<0>`。
- 扩展 9 套件 1054 → 1063 项全通过（`kdbx-roundtrip` step16 7 项、`service-worker` 2 项；反向验证：回退修复后 `object is not iterable` / 2 项红）。
- 设备级验证（16384 v1.17.60）：见证据 round-20270101-0604/。

# PassVault v0.4.48

浏览器扩展 KDBX 编解码修复：条目 `type` 为 `__proto__`/`constructor`/`toString` 等原型属性名，或自定义字段键为 `__proto__` 时，不再导出失败、丢条目。

## 修复

- **`kdbx.js` 用普通对象按 `type` 查内置敏感字段（`PROTECTED_TYPE_FIELDS[type]`）**：`type` 来自导入数据（`.pvault`/KDBX customData），为 `__proto__`/`constructor`/`toString`/`hasOwnProperty` 等原型链属性名时取到非可迭代对象，`for...of` 抛 `TypeError: ... is not iterable`——导出 KDBX 直接失败（含 `.pvault` 导入时编码缓存失败），解码时整条被跳过丢数据；Android 端用 Map 查找保留条目，两端不一致。改为无原型对象（`Object.assign(Object.create(null), ...)`），三处查找（encode/decode/isProtectedMapped）同时生效。
- **`fields["__proto__"]` 自定义字段键被普通对象赋值吞掉**：`vaultops.js` 的 `trimPlainFields`/`cleanFields`、`itemDetail`（`Object.assign`）与 `kdbx.js` 的 encode `extra[k]` / decode `fields[k]` 会把 `__proto__` 键当原型赋值而不是自有属性，字段丢失（Android LinkedHashMap 保留）。新增 `putOwn` 用 `Object.defineProperty` 写自有属性，`itemDetail` 改对象展开。

## 测试

- 扩展 9 套件 1054 → 1063 项全通过（`kdbx-roundtrip` step16 7 项、`service-worker` 2 项）；Android 单测 475 → 476 项全通过（新增 `ProtoTypeKeyTest` 1 项，读共享样本 `interop/kdbx-proto-type.kdbx`）。
- 反向验证：回退 `kdbx.js`/`vaultops.js` 修复后 `kdbx-roundtrip` 抛 `object is not iterable`、`service-worker` 2 项失败，恢复后全绿（证据 round-20270101-0604/reverse-verification.txt）。

# PassVault v1.17.59

Android KDBX 编码导出路径补 OOM 防护：大库导出/同步/改主密码编码内存不足时提示错误，不再闪退。

## 修复

- **Android 大库编码/导出 OOM 未防护（第 19 轮遗留候选）**：`KdbxVault.encode` 的调用方（导出 KDBX、WebDAV 同步上传、改主密码重加密）只 catch `Exception`；库过大编码时 kotpass 分配内存失败抛 `OutOfMemoryError` 会冒到主线程 FATAL EXCEPTION 闪退（解码路径第 18 轮已加 `guardKdbxDecodeMemory`）。
  - 新增 `guardKdbxEncodeMemory`，`encode` 改为 `guardKdbxEncodeMemory { encodeInner(...) }`，OOM 转成 `KdbxException("KDBX 内容过大，编码导出时超出本机可用内存，已拒绝导出")`；`KdbxOomGuardTest` 新增 2 项（修后 4 项；反向验证：去掉 OOM 捕获 → 红、恢复绿）。

## 测试

- Android 单测 473 → 475 项全通过（新增 KdbxOomGuardTest 2 项）；扩展 9 套件 1054 项全通过（本轮无扩展改动）。
- 设备级验证（16384 v1.17.59）：见证据 round-20270101-0534/。

# PassVault v1.17.58

Android 设置「同步与自动锁定」新增「清除 WebDAV 配置」入口：配置过 WebDAV 后可一键回到纯本地模式。

## 修复

- **Android 设置里没有「清除 WebDAV 配置」入口（第 22 轮遗留候选）**：保存过 WebDAV 地址后 `davConfigured()` 恒为 true，无法回到纯本地模式（只能改地址或清空全部本机数据）。
  - 设置 → 同步与自动锁定 → WebDAV 卡片底部新增「清除 WebDAV 配置」按钮，确认后清除 `dav_url` / `dav_user` / `dav_pass` / `dav_dir` / `sync_pass`（其它设置保留），取消待触发的自动同步，同步状态回到「本地模式（未配置 WebDAV）」，表单清空；WebDAV 远端数据不受影响。
  - 新增 `Prefs.clearDavFrom(SharedPreferences)` 与 `DavClearTest` 2 项（反向验证：去掉 `remove(K_SYNC_PASS)` 后测试红、恢复绿）。

## 测试

- Android 单测 471 → 473 项全通过（新增 DavClearTest 2 项）；扩展 9 套件 1054 项全通过（本轮无扩展改动）。
- 设备级验证（16384 v1.17.58）：见证据 round-20270101-0504/。

# PassVault v1.17.57

.pvault 畸形字段解析补齐（数字/数组 fields/entries 内嵌数组/app falsy）+ 密码生成器长度边界 `gen(0)` 对齐扩展。

## 修复

- **Android `.pvault` 解析与扩展 `normalizeVault` 仍有边界差异**：
  - 数字字段按 JSON 原文转字符串（`1.0`→`"1.0"`、`1e2`→`"1e2"`、`1.50`→`"1.50"`），扩展按 JS `String(number)` 输出 `"1"`/`"100"`/`"1.5"`（大整数 `123456789012345678901`→`"123456789012345680000"`、`-0`→`"0"`、超范围 `Infinity`/`0`）；新增 `jsNumberString` 复刻 ECMAScript Number::toString（IEEE754 double 最短往返 + JS 阈值 `1e-6..1e21`）。
  - `fields` 为非空数组时扩展按 `Object.keys` 索引展开成 `{"0":...}`，Android 直接丢弃；`entries` 内嵌数组元素扩展按 `typeof === 'object'` 保留为空条目，Android 跳过；顶层 `app` 为 `0`/`false` 时扩展回退 `passvault`，Android 输出 `"0"`/`"false"`。
- **`PwGen.gen(0)` 两端不一致**：扩展 `pwgen.js` `Math.max(1, Math.min(256, Math.floor(Number(len) || 16)))` 回退 16 位，Android `len.coerceIn(1, 256)` 得 1 位；改为 `if (len == 0) 16 else len.coerceIn(1, 256)`。
- 共享向量 `interop/pvault-weird.json` 扩至 6 条（数字字段/数组 fields/字符串 fields）、新增 `interop/pwgen-cases.json`；`InteropPvaultTest` 5 项（修前红 3）、`PwGenTest` 8 项（修前红 1）；扩展 `service-worker` 296 / `edge-cases` 232 同跑。

## 测试

- Android 单测 468 → 471 项全通过（新增 InteropPvaultTest 2 项、PwGenTest 1 项）；扩展 9 套件 1041 → 1054 项全通过（service-worker +5、edge-cases +8 断言）。
- 设备级验证（16384 v1.17.57）：见证据 round-20270101-0432/。

# PassVault v1.17.56

.pvault 导入容错对齐扩展端：畸形 .pvault（null 条目、非字符串字段、缺失/重复 id）不再整文件导入失败。

## 修复

- **Android `.pvault` 导入用严格 `vaultJson.decodeFromString` 解析**：扩展端 `.pvault` 导入（`service-worker.js` `importLocalInner` → `normalizeVault`）对畸形 JSON 做了兜底（丢弃 null/非对象条目、缺失或重复 id 生成新 UUID、非字符串字段转字符串、`tags` 非数组归空并清洗、`entries` 非数组归空）；Android `App.importBytes` 直接 `vaultJson.decodeFromString<Vault>`，同一份畸形 `.pvault`（`items:[null,...]`、缺 `id`、`fields` 值非字符串）抛 `JsonDecodingException` 整文件导入失败，扩展端导入成功 3 条。
  - 新增 `Interop.parsePvaultJson`（对齐扩展 `normalizeVault` 口径：丢弃 null/非对象条目、id 缺失/重复生成 UUID、`type` 缺失默认 `password`、`title`/`fields`/`entries`/`tags` 按扩展 `sanitizeText`/`trimPlainFields`/`cleanTags` 清洗），`App.importBytes` 的 `.pvault` 分支改用它；非法 JSON 仍抛异常（同扩展 `JSON.parse`）。
- 共享跨端向量 `android/app/src/test/resources/interop/pvault-weird.json`（扩展 `service-worker.mjs` 的畸形 `.pvault` 样本改为读同一份）；Android 新增 `InteropPvaultTest` 3 项（修前红 2：`JsonDecodingException`）与扩展 service-worker 291 项同跑。

## 测试

- Android 单测 465 → 468 项全过；扩展 9 套件 1041 项全过（service-worker 291 改用共享向量样本）。
- 设备级红（16384 v1.17.55）：导入 `weird-r50.pvault` → toast 导入失败、对话框保持、条目 59 项不变；装 v1.17.56 后同一文件导入成功 3 条（见证据 round-20270101-0401/）。

## 已知限制

- **密码/笔记「按名称」排序在中英混合标题时两端顺序不同**：Android 用 `java.text.Collator(Locale.CHINA)`（拉丁在前），扩展用 `Intl.Collator('zh-CN')`（中文在前）；纯中文/纯英文一致，仅混排相对顺序不同，不影响数据（第 27 轮发现，第 50 轮评估：平台 Collator 无统一实现、自实现拼音排序需引入拼音数据，降级为已知限制并关闭候选）。

# PassVault v1.17.55

自动填充域名解析对齐浏览器（WHATWG URL）口径：全角句号中文域名、反斜杠路径、协议相对 URL 等条目不再匹配不到。

## 修复

- **`AutofillMatcher.normalizeDomain` 与扩展端 `match.normalizeDomain`（WHATWG `new URL()`）在边界输入上结果不一致**：
  - 全角句号域名（`例子。测试` / `example。com`）在 Android 端返回 null（先查 ASCII `.` 再 IDNA 转码）→ 条目完全不参与匹配；改为先 `IDN.toASCII`（IDNA 映射 `。`/`．`/`｡` 为 `.`）再去尾点/小写/去 `www.`。
  - 特殊 scheme（http/https/ws/wss/ftp/file）下反斜杠与正斜杠同义（`https://example.com\path` 取 `example.com`）；原先 Android 返回 `example.com\path`。
  - 协议相对 URL（`//example.com`）去前导斜杠取主机；原先 Android 返回 null。
  - 非法端口（`https://example.com:abc`）按浏览器口径视为解析失败返回 null；原先 Android 取 `example.com`。
  - 主机名按 WHATWG 口径百分号解码（`exa%6dple.com` → `example.com`），解码后含禁用字符（空格、`/`、`\` 等）或编码非法时返回 null；原先 `https://exa mple.com` 返回含空格的「域名」。
  - 解析前去掉 ASCII 制表符/换行（浏览器同款预处理）。
- **`AutofillMatcher.isIpv4` 用 `Char.isDigit()`（Unicode 数字）**：`١.١.١.١` 等被当作 IPv4 整串比较，扩展 `/^\d+$/` 只认 ASCII → 改为 `in '0'..'9'`，`baseDomain('١.١.١.١')` 两端都返回 `١.١`。

## 测试

- 新增共享跨端向量 `android/app/src/test/resources/interop/match-cases.json`（64 条 normalizeDomain + 17 条 baseDomain，期望值与扩展 `match.js` 逐条核对）：`AutofillLogicTest.matchCases_sharedVectorsMatchExtension`（修前红 1：`例子。测试` expected punycode but was null）与扩展 `edge-cases.mjs` 同一份向量断言（82 项）。
- Android 单测 464 → 465 项全过；扩展 9 套件 959 → 1041 项全过（edge-cases 142 → 224）。
- 临时探测脚本对比 58 条边界输入：修前 11 处两端差异 → 修后 0 处。

## 已知限制

- **Android 端 KDBX 文本节点首尾空白被第三方库 kotpass 0.13.0 trim**：Notes 末尾换行（`"abc\n"` → `"abc"`）与 NBSP-only 标题/用户名（导入后变空）经 Android 打开保存即丢失，扩展端 kdbxweb 保留（跨端不一致）。kotpass 0.13.0 已是 Maven Central 最新版（2025-09-28，无上游修复），KdbxVault 层无法在不破坏跨端格式的前提下恢复（第 19/35 轮发现，第 49 轮评估关闭候选）。

# PassVault v1.17.54

同步上传判定对齐 KDBX 解码/编码口径：NBSP/纯空格密码等非空字段不再被当作「无变化」漏传。

## 修复

- **`App.comparableItems` 用 Kotlin `isNotBlank()` 过滤字段**：第 46 轮把 `KdbxVault` 解码空字段清理改成 `isNullOrEmpty()`（只删空串、保留 BOM/NBSP-only 字段），encode 的 extra/password 也保留非空串；但同步 `needPut` 比较投影仍把 NBSP-only/纯空格字段当空白过滤 → 本地把已有条目密码改成 NBSP/纯空格后 `needPut=false` 不上传，下次同步又按基线判定远端已改而取回远端，本地密码丢失。改为 `isNotEmpty()`（只忽略空串，对齐 decode/encode）。
- **`totpSecret` 比较口径对齐 encode**：encode 用 `JsText.isBlank(totpSecret)` 跳过空白密钥（BOM/NBSP 算空白），`comparableItems` 原先用 Kotlin `isNotBlank` 保留 BOM-only `totpSecret` → 本地有、远端无，每次同步都误判有改动而重传；改为 `JsText.isBlank` 判空移除。

## 测试

- Android 单测 461 → 464 项全过：`AppSyncTest` 新增 `whitespace-only password change still counts as a change`、`blank totp secret is ignored like encode skips it`（修前红 2 项）、`bom-only password is a real change`（回归保护）；修前红 `red-r48-appsync.log` 2 failed → 修后绿 `green-r48-appsync.log` 0 failed。

# PassVault v1.17.53

Bitwarden 推送保留条目文件夹归属（不再恒写 `folderId:null`）。

## 修复

- **`BwImport.buildCipherJson` 恒写 `"folderId":null`**：拉取时文件夹名进 `tags`、文件夹 id 没保存，本地修改已关联 Bitwarden 的条目后 PUT 更新会把远端文件夹清掉（第 30 轮遗留候选）。拉取 `buildItem` 把 `c.folderId` 记入 `fields["bwFolderId"]`（与 `bwId`/`bwDirty` 同类的记账字段），`buildCipherJson` 输出该 id（仅接受字母数字/`-`/`_`，非法则 null）；`BwMerge.BOOKKEEPING` 加入 `bwFolderId`（回声不判内容变化）。
- **共享字段清洗同步**：`Interop.BW_MAPPED_FIELDS` 与扩展 `interop.js` 的 `BW_MAPPED_FIELDS` 同步加入 `bwFolderId`，Bitwarden JSON/CSV 导出不把它当业务自定义字段。

## 测试

- Android 单测 459 → 461 项全过：`BwImportFlowTest` 新增 `pushed cipher keeps its bitwarden folder id and echoes without diff`（+ loginPull/update PUT 断言 `bwFolderId`/`"folderId":"f1"`）、`InteropEmptyFieldsTest.bitwarden folder bookkeeping field is not exported`；修前红 4 项 → 修后绿 461。
- 扩展 9 套件 959 项全过：`edge-cases [6c]` 新增 2 条断言（修前红 2 → 修后绿）；同步发布 ext-v0.4.47。

# PassVault v0.4.47

导出 Bitwarden JSON/CSV 排除 `bwFolderId` 记账字段（对齐 Android `Interop`）。

## 修复

- **`interop.js` 内部字段排除列表缺 `bwFolderId`**：Android 拉取 Bitwarden 时把文件夹 id 记在条目 `fields["bwFolderId"]` 并在推送 PUT 时带回（避免恒写 `folderId:null` 清掉远端文件夹）；扩展导出 Bitwarden JSON/CSV 时会把该内部字段当业务自定义字段带出 → `BW_MAPPED_FIELDS` 加入 `bwFolderId`，与 Android `Interop.BW_MAPPED_FIELDS` 一致。

## 测试

- 扩展 9 套件 959 项全过：`edge-cases [6c]` 新增 2 条断言（导出 JSON `fields` 为 null、CSV 不含 `bwFolderId`；修前红 2 项 → 修后绿）。

# PassVault v1.17.52

KDBX 解码/编码空字段清理对齐扩展 kdbx.js：BOM/NBSP-only 非空字段保留、空串删除，跨端往返一致。

## 修复

- **`KdbxVault.decodeResultInner` 空字段清理用 `isNullOrBlank`/`JsText.isBlank` 删除 BOM/NBSP-only 字段**：扩展 `kdbx.js` decode 只删 `null`/空串（`fields[k] == null || fields[k] === ''`），BOM-only 密码/自定义字段在扩展端解码与再保存都保留（kdbx-roundtrip [15] r43-bom-protected）→ Android 删掉 BOM-only 密码会让两端不一致并丢失密码。改为 `isNullOrEmpty()`（只删空串），`notes`/`totpSecret` 非空判定对齐扩展 `if (notes)`/`if (totpField)`。
- **`KdbxVault` encode 的 `extra` 用 `filterValues { it.isNotBlank() }`**：Kotlin 把 NBSP/BOM-only 自定义字段当空白丢掉，扩展 encode 只跳过空串（`String(f[k]) === ''`）→ 改为 `isNotEmpty()`；`totpSecret.isNotBlank()` 改 `!JsText.isBlank(totpSecret)` 对齐扩展 `totpSecret.trim()`（BOM/NBSP 算空白不写 otp）。

## 测试

- Android 单测 459 项全过：`InteropJsWhitespaceTest.kdbxDecodeEmptyFieldCleanupMatchesExtensionDecode`（BOM/NBSP-only 字段与 BOM-only 密码保留、空串删除；修前红 1 项；修后绿）。原 1dfe240 的 `kdbxDecodeEmptyFieldCleanupFollowsJsTrim` 断言方向与扩展 decode 行为相反，已改为 `...MatchesExtensionDecode` 并说明理由。

# PassVault v1.17.51

Bitwarden 临时密钥副本用完清零：避免明文 enc/mac 密钥在堆上残留。

## 修复

- **`BwImport` 把 64B 用户密钥用 `copyOfRange` 拆成 enc/mac 32B 副本后从未清零**（`pushNew`、`updateCiphers`、`mapSync` 及 `mapSync` 解出的条目密钥、`unwrapUserKey` 的 `stretchKey` 副本、`loginPull`/`requestEmailCode` 派生的主密钥）：GC 前明文密钥驻留堆。新增 `withUserKeyParts(userKey) { enc, mac -> … }`（`finally` 里 `fill(0)`，异常路径同样清零），上述路径全部改走它；`mapSync` 条目密钥临时 64B 明文拆完即清零。原 userKey 不清零（仍用于会话保存）。

## 测试

- Android 单测 456 → 458 项全过：新增 `BwImportKeyZeroizeTest`（2 项）：`withUserKeyParts` 正常/异常路径 enc/mac 副本清零且原 userKey 不受影响（修前红：`Unresolved reference 'withUserKeyParts'`；修后绿）。

# PassVault v0.4.46

扩展自动锁定与在途慢同步/慢保存并发：锁定后会话不再被写回复活。

## 修复

- **自动锁定（`maybeAutoLock`）不在写锁内，慢同步/慢保存进行中触发自动锁定后，在途请求完成时把进入时读到的旧会话 `setSession(…session)` 写回**：`pv:status` 已返回已锁定，但同步/保存完成后 `pvSession`、`pvSessionMeta` 与本地加密副本 `pvSessionPersist` 又被写回（浏览器重启也能恢复解锁）。新增会话代数 `sessionEpoch`（`setSession(null)` / 清空本机数据时递增），`syncNowInner` / `saveLoginInner` / `mutateVaultInner` / `changePasswordInner` 写回前用 `setSessionChecked(epoch, …)` 核对：已锁定则不写回并返回「保险库已锁定，请先解锁」（写回中途被锁定则再清一次），锁定优先。

## 测试

- 扩展 946 → 957 项全过：`service-worker` 新增 [8.10] 自动锁定 × 在途慢同步/慢保存（修前红：慢同步完成后 `locked=false`、`pvSession`/`pvSessionPersist` 残留；修后绿：返回 locked、会话与持久副本不残留）。

# PassVault v0.4.45

扩展 kdbx.decode 保留 ProtectedValue 明文前导 BOM（U+FEFF），与 Android 端一致。

## 修复

- **扩展 kdbx.decode 的 text() 直接调用 kdbxweb `ProtectedValue.getText()`**：kdbxweb 用默认 `TextDecoder` 解码会剥掉明文前导 BOM（U+FEFF），而 Android（kotpass）与 .pvault 保留原值 → Android 导出的 KDBX 里 BOM-only 密码（r35-json-bompw）扩展解码变空、再保存会丢失。改读 `getBinary()` 并用 `TextDecoder('utf-8', { ignoreBOM: true })` 解码，密码 / otp / secret 自定义字段两端一致。

## 测试

- 扩展 942 → 943 项全过：`kdbx-roundtrip` 新增 step15（修前红：`BOM-only 密码解码保留（实际 len=0）`；修后绿：len=1、secret 保留、再保存幂等）。

# PassVault v1.17.50

条目规范化 trim 对齐扩展 normalizeVault（JS trim）：BOM（U+FEFF）两端不再漂移。

## 修复

- **条目规范化 `sanitized()` 的 title/tags/纯文本字段/自定义字段用 Kotlin `trim`**：BOM（U+FEFF）不被当空白保留，而扩展导入/保存用 JS `trim` 删 BOM → 同一份 .pvault/KDBX 跨端导入后 BOM-only 用户名/标题 Android 保留、扩展变空（r35-json-bomuser 等）。改用 `JsText.trim`，与扩展 `normalizeVault` 口径一致；密码/2FA/自定义字段 secret 值不 trim 保持两端一致。

## 测试

- Android 单测 455 → 456 项全过：`ControlCharTest` 新增 `sanitized trims BOM like extension normalizeVault JS trim`（修前红：`ComparisonFailure expected:<[]> but was:<[]> ControlCharTest.kt:133`；修后绿）。

# PassVault v1.17.49

Bitwarden 推送/拉取的空白判定对齐 Interop/扩展导出（JS trim）：BOM 算空白、U+001C–U+001F 不算空白。

## 修复

- **Bitwarden 推送 `buildCipherJson` 空白判定仍用 Kotlin `isNotBlank`/`ifBlank`**：Interop/扩展导出对 username/password/notes/title 用非空串判断（BOM、U+001C 保留）、url/totp 用 JS trim（BOM 算空白不写、U+001C 不算空白写）；推送用 Kotlin `isNotBlank`/`ifBlank`（U+001C–U+001F 算空白、BOM 不算）恰好相反：U+001C-only 用户名/密码/备注/自定义字段键漏推、U+001C-only 标题被改成「未命名」、BOM-only url 却推送。现在 `buildCipherJson` 改走 `isNotEmpty`/`ifEmpty`（username/password/notes/title/entries）与 `JsText.isBlank`（url/totp）。
- **Bitwarden 拉取 `mapSync` 空白判定仍用 Kotlin `isBlank`/`trim`**：自定义字段键、卡片/身份备注、身份姓名与地址拼接的空白判断与扩展 `parseBwJsonItem` 的 JS trim 相反（U+001C-only 键被丢弃、BOM-only 备注保留）。现在改走 `JsText.isBlank`/`JsText.trim`。

## 测试

- Android 单测 454 → 455 项全过：`BwImportFlowTest` 新增 `pushed field whitespace follows export rules`（修前红：`ComparisonFailure` BwImportFlowTest.kt:309「U+001C 标题应原样推送」；修后绿，11/11）。
- 扩展测试 942 项不变（扩展代码未改）。

# PassVault v0.4.44

扩展读取 KDBX 时严格解析 `PV_CreatedAt`/`PV_UpdatedAt`（含 `"0"`），编辑过的导入条目 `createdAt=0` 不再被改成 `updatedAt`。

## 修复

- **扩展 decode 把 `PV_CreatedAt="0"` 当缺失回退到 KDBX times**：Android 导出对 `createdAt=0` 的条目（JSON 导入后编辑过、`updatedAt>0`）写 `PV_CreatedAt="0"` 且 `creationTime=updatedAt`（秒精度）；扩展 `kdbx.decode` 用 `Number(customData(...)) || times.creationTime` 把 `"0"` 当缺失，解码后 `createdAt` 变成 `updatedAt`。Android 导出 → 扩展保存 → 回 Android 导入后，编辑过的导入条目 `createdAt` 从 0 变成 `updatedAt`（跨端往返不幂等）。现在 `decode` 改用 `tsOr` 严格解析：`PV_*` 存在且为有限数字（含 `"0"`）就采用，缺失/空/非数字才回退 KDBX times；`encode` 的 `??`（v0.4.43）保持不变。

## 测试

- 扩展 `kdbx-roundtrip` 新增 [14]（3 项：Android 导出形态 `PV_CreatedAt="0"`/`PV_UpdatedAt=T`/`creationTime=updatedAt` 解码保持 `0/T`、再保存往返仍 `0/T`；修前红：实际 `1798726423000/1798726423911`；修后绿，100 → 103）；扩展全量 9/9 套件 942 项全过。
- Android 单测 454 项不变（Android 代码未改）；16384 v1.17.48 真机导出（编辑 r37-bom-otp 备注后）验证修复后 decode `createdAt=0`。

# PassVault v1.17.48

扩展保存 KDBX 时保留无时间条目（createdAt/updatedAt=0）的 0 时间，不再补当前时间，跨端往返时间字段幂等。

## 修复

- **扩展重新保存 KDBX 把无时间条目的 0 时间改写成当前时间**：Bitwarden JSON 导入的条目两端 createdAt/updatedAt 均为 0，Android 导出 KDBX 写 `PV.createdAt="0"` 与 1970-01-01 时间；扩展 `kdbx.encode` 用 `item.createdAt || now.getTime()` 把 0 当成缺失，重新保存后写成当前时间。Android 导出 → 扩展保存 → 回 Android 导入后，11 条导入条目的创建/修改时间从 0 变为保存时刻（往返不幂等）。现在 `browser-ext/src/lib/kdbx.js` 改为 `??`（仅 null/undefined 补当前时间，0 保留），零时间条目往返保持 0。

## 测试

- 扩展 `kdbx-roundtrip` 新增 [13]（4 项：零时间条目往返 0/0、二次保存仍 0、内容保留；修前红：实际 1798725010344/1798725010344；修后绿，96 → 100）；扩展全量 9/9 套件 939 项全过。
- Android 单测 454 项不变（Android 代码未改，含 v1.17.47 的 Bitwarden 推送 totpSecret 修复）。

# PassVault v1.17.47

Bitwarden 推送的 totpSecret 判空对齐导出/扩展 JS `trim()`（BOM 算空白、U+001C–U+001F 不算空白）。

## 修复

- **Bitwarden 推送的 totpSecret 空白口径仍用 Kotlin isNotBlank**：上一版把 Interop 导出与 KdbxVault.totpToOtpauth 的空白判定改走 JsText（对齐扩展 JS trim）后，`BwImport.buildCipherJson` 仍用 Kotlin `isNotBlank()`：仅 BOM(U+FEFF) 的 totpSecret 会被 `totpToOtpauth` 拼成 `otpauth://totp/<标题>?secret=` 空密钥 URI 推到 Bitwarden（导出 JSON/CSV/KDBX 已不写）；仅 U+001C–U+001F 的 totpSecret 导出仍写、推送却漏掉。现在 `buildCipherJson` 的 totpSecret 判空改走 `JsText.isBlank`（与 Interop/KdbxVault 同口径）。

## 测试

- Android 单测 453 → 454 项全过：`BwImportFlowTest` 新增 `pushed totp secret whitespace follows js trim`（修前红：`AssertionError`；修后绿）。
- 扩展测试 921 项不变（扩展无 Bitwarden 推送；本轮未改扩展）。

# PassVault v1.17.46

TOTP 归一化/出码与 otpauth 拼装的空白判定对齐扩展 JS `trim()`/`\s`（BOM 与 NBSP 算空白、U+001C–U+001F 不算空白）。

## 修复

- **TOTP 归一化与 otpauth 拼装空白口径与扩展不一致**：扩展 `totp.js`/`interop.js` 用 JS `trim()`/`\s`（BOM、NBSP、Zs 空格算空白，U+001C–U+001F 不算），Android `Totp.normalizeSecret`/`base32Decode`/`code` 与 `KdbxVault.totpToOtpauth` 用 Kotlin `trim()`/`\s`（BOM 不算空白、U+001C–U+001F 算空白）：
  - BOM 前导的 `otpauth://...`：扩展仍按 otpauth 解析出密钥并出码，Android 当裸密钥返回原文（出垃圾码）；BOM 前导的 `steam://` 同理。
  - `secret` 含 NBSP/BOM（如 `?secret= JBS...`）：扩展去掉后归一化，Android 保留在返回值里（导出 otpauth 会带 NBSP）；仅 NBSP 的 secret 扩展得空串、Android 返回 NBSP。
  - label 为 `steam` + NBSP（如 `steam user`）：扩展按 Steam 令牌（5 位 Steam 码），Android 不识别；`steam` + U+001C 两端都不按 Steam。
  - `totpToOtpauth`：NBSP-only 标题扩展不回退（label `%C2%A0`）、Android `ifBlank` 回退 `PassVault`；secret 两端空白/NBSP 扩展清掉、Android 只去空格。
  - 现在 `Totp.kt` 的 `normalizeSecret`/`base32Decode`/`code` 与 `KdbxVault.totpToOtpauth` 全部改用 `data.JsText`（`trim`/`removeWhitespace`/`isWhitespace`，与 JS 空白集一致），Steam label 判定改为 `isSteamLabel`（等价扩展 `/^steam([:\s]|$)/i`）。

## 测试

- Android 单测 450 → 453 项全过：新增 `TotpJsWhitespaceTest`（3 项，期望值取自扩展实测 `probe-totp-ext.txt`/`probe-totp-otpauth-ext.txt`；修前红：3 tests completed, 3 failed；修后绿）。
- 扩展 `edge-cases` 132 → 140，新增 [6d] 8 项锁定 TOTP 空白基准。

# PassVault v1.17.45

导入/导出（Bitwarden JSON/CSV）与格式探测的空白判定对齐扩展 JS `trim()`（BOM U+FEFF 算空白、U+001C–U+001F 不算空白），与扩展端逐条一致。

## 修复

- **导入导出的空白判定与扩展不一致（BOM / U+001C–U+001F）**：扩展 `interop.js` 用 JS `trim()` 判空（BOM 算空白、U+001C–U+001F 不算空白），Android `Interop.kt` 用 Kotlin `isBlank()`/`trim()`（不把 BOM 当空白、却把 U+001C–U+001F 当空白）：
  - JSON 导入：标题仅 BOM 的条目 Android 保留（扩展跳过）、标题仅 U+001C 的条目 Android 跳过（扩展保留）；BOM-only 用户名字段 Android 保留在模型里（扩展清理掉）；自定义字段 key 仅 BOM 时 Android 保留（扩展丢弃）、仅 U+001C 时 Android 丢弃（扩展保留）；folders 空白 id/name 判定也不一致。
  - JSON/CSV 导出：仅 BOM 的自定义字段值/totpSecret/url Android 仍导出（扩展不导出）、仅 U+001C 的 Android 不导出（扩展导出）；CSV `encodeCsvFields` 的字段名边界空白（BOM 不判歧义、U+001C 判歧义）与扩展相反。
  - CSV 导入与解析：标题仅 BOM 的行 Android 保留（扩展跳过）、仅 U+001C 的行 Android 跳过（扩展保留）；全 BOM 的空白行 Android 保留（扩展丢弃）；`looksLikeJson`/`looksLikeCsv` 前导 U+001C Android 当空白跳过（扩展不当空白）。
  - 现在新增 `data/JsText.kt`（与 JS `trim`/`trimStart` 同空白集：TAB/LF/VT/FF/CR/空格、NBSP、BOM、U+2028、U+2029、Zs 空格），`Interop.kt` 的导入/导出/CSV/格式探测全部改走 `JsText`，`AutofillMatcher.isJsBlank/jsTrim` 委托同一实现（行为不变）。`type` 回退 `ifBlank`→`ifEmpty`、JSON fields key 回退 `ifBlank`→`ifEmpty`（对齐扩展 `||` 空串回退）。

## 测试

- Android 单测 441 → 450 项全过：新增 `InteropJsWhitespaceTest`（9 项，期望值取自扩展实测 `probe-interop-ext.txt`；修前红：9 tests completed, 9 failed；修后绿）。
- 扩展 `edge-cases` 126 → 132，新增 [6c] 6 项锁定 interop 空白基准（BOM 标题跳过/SEP 标题保留、BOM-only 字段/2FA/url 导出不写、SEP-only 保留、CSV 行判空）。

# PassVault v1.17.44

自动填充匹配的空白判定对齐扩展 JS `trim()`（NBSP U+00A0、BOM U+FEFF、Zs 空格都算空白）：标题/用户名/密码/2FA 的空白回退、可填充判定与域名归一化两端一致。

## 修复

- **NBSP/BOM 空白在自动填充匹配两端不一致**：扩展 `match.js` 用 JS `trim()` 判空（NBSP、BOM 算空白），Android `AutofillMatcher` 用 Kotlin `isBlank()`/`trim()`（Java 空白集不含 NBSP/BOM）：标题为 NBSP 的条目扩展显示 username、Android 显示 NBSP；用户名为 NBSP 时扩展副标题回退 url 域名、Android 显示 NBSP；仅 NBSP 密码或仅 BOM totpSecret 的条目扩展不可填充（不出现）、Android 可填充并出现在候选列表；`normalizeDomain(" example.com")` 扩展得 `example.com`、Android 保留 NBSP。现在 `AutofillMatcher` 新增与 JS `trim()` 同口径的 `isJsBlank`/`jsTrim`（NBSP/BOM/Zs/行终止符），用于 `isFillable`、`displayTitle`/`displaySubtitle` 回退、`normalizeDomain`/`baseDomain`/`isMultiTenantHost`、`scoreItem` 的候选 trim 与 entry key 归一化。

## 测试

- Android 单测 440 → 441 项全过：`AutofillLogicTest` 新增 `nbspAndBomWhitespaceFollowsJsTrimLikeExtension`（修前红：`AssertionError`；修后绿）。
- 扩展 `edge-cases` 121 → 126，新增 5 项锁定同一口径（NBSP 标题/用户名回退、仅 NBSP 密码/BOM 2FA 不可填充、normalizeDomain 去 NBSP）。

# PassVault v1.17.43

安全体检弱密码判定按 Unicode 码点对齐扩展（emoji / CJK 扩展 B 等代理对算一个字符），空白判定对齐 JS `trim()`（NBSP、BOM 算空白）。

## 修复

- **含 emoji 的混合密码两端弱密码判定不一致**：扩展 `audit.js` 的 `isWeak` 用 `new Set(p)`（按 Unicode 码点，`😀😀😀😀a` 只有 2 种字符 → 判弱），Android `SecurityAudit.isWeak` 用 `password.toSet()`（按 UTF-16 Char，代理对拆成高低两个 Char → 3 种 → 不判弱）；`😀😀😀😀a`、`😀😀😀😀1`、`𠀀𠀀𠀀𠀀a` 扩展判弱、Android 判不弱。现在 Android 按 `codePoints()` 判定字符类别（`Character.getType == LOWERCASE_LETTER / UPPERCASE_LETTER`，与扩展 `\p{Ll}`/`\p{Lu}` 一致；数字/非字母数字同口径）并按码点去重，与扩展逐字对齐。
- **NBSP / BOM 空白判定两端不一致**：扩展重复密码分组与「未绑定 2FA」用 `String.prototype.trim()` 判空（NBSP U+00A0、BOM U+FEFF、Zs 空格都算空白），Android 用 `isNullOrBlank()`（Java `Character.isWhitespace` 不含 NBSP/BOM）：密码为 NBSP 的条目在 Android 被分进重复组、totpSecret 为 BOM 的条目在 Android 不算缺 2FA。现在 `SecurityAudit` 用与 JS `trim()` 同口径的 `isJsBlank`。

## 测试

- Android 单测 439 → 440 项全过：`SecurityAuditTest` 新增 `weak password counts unicode code points like the extension`（修前红：`AssertionError`；修后绿）。
- 跨端样本 `audit-cases.json` 23 → 29 条（新增 `emoji-mixed-a`/`emoji-mixed-1`/`emoji-cjk`/`nbsp-reuse-a`/`nbsp-reuse-b`/`bom-totp`），`SecurityAuditTest` 共享样本断言与扩展 `edge-cases` 读取同一份样本两端一致（修前红：共享样本断言失败；修后绿）。

# PassVault v0.4.42

扩展深色模式适配补齐：系统/浏览器处于深色模式（`prefers-color-scheme: dark`）时，页面里的填充浮层、保存提示条、密码强度条与设置页（options）跟随深色配色，与 popup 已有的深色主题一致；浅色配色不变。

## 修复

- **深色模式下页面浮层与设置页仍是白底**：popup 已有 `data-theme="dark"` 深色主题，但内容脚本 `content.js` 的 `CSS_TEXT`（closed shadow DOM 里的 `.pv-panel` / `.pv-savebar` / `.pv-strength` 等）与 `options.html` 全部硬编码浅色、没有 `@media (prefers-color-scheme: dark)` 适配；深色网页/系统深色模式下浮层为白底黑字，与 popup 外观不一致。现在 `content.js` 增加深色媒体查询（面板/保存条 `#1e1e1e`、文字 `#f2f2f2`、输入框与按钮 `#2a2a2a`、徽章 `#173326/#3ddc97` 等），`options.html` 改为 CSS 变量并在深色下切换 `#121212/#1e1e1e/#f2f2f2` 等配色；浅色下取值与之前逐项一致。

## 测试

- 扩展 907 → 916 项全过（9 套件）：`browser-e2e` 77 → 79，新增 2 项（Edge headless 用 CDP `Emulation.setEmulatedMedia` 切 `prefers-color-scheme: dark`，断言 options 页 `body/.card/文字` 计算样式为 `rgb(18,18,18)/rgb(30,30,30)/rgb(242,242,242)`、页面 closed shadow DOM 浮层 `.pv-panel` 为 `rgb(30,30,30)/rgb(242,242,242)`；修前红：2 失败，options 仍 `rgb(247,247,247)`、浮层仍 `rgb(255,255,255)`；修后绿：79 通过/0 失败）；`edge-cases` 114 → 121，新增 7 项读取共享跨端样本 `audit-cases.json`，断言弱密码/重复/过期/无 2FA 判定与 Android 一致。

# PassVault v1.17.42

TOTP 标题含 `steam` 子串的普通条目不再被误判为 Steam 令牌（与扩展 0.4.41 对齐）：`Totp.normalizeSecret` 的 label 判定从「包含 Steam」收紧为「以 `Steam:` / `Steam ` 开头或恰为 `Steam`」，`issuer=Steam` 不变。

## 修复

- **标题含 `steam` 子串的普通 TOTP 条目导出→导入后变 Steam 5 位码**：`Totp.normalizeSecret` 用 `label.contains("Steam", true)` 判断 Steam 令牌，而导出 KDBX 时 `totpToOtpauth` 用条目标题做 label（`otpauth://totp/<标题>?secret=...`）；标题如 `r33-ext-steamlabel`、`My Steam notes` 的普通 6 位 TOTP 条目经导出→再导入后被归一化成 `steam://`，生成 5 位 Steam 字母码（16384 实测：导入显示 6 位数字码，导出后扩展 decode 变 5 位码）。现在仅 `issuer=Steam` 或 label 以 `Steam:`/`Steam ` 开头（或恰为 `Steam`）才按 Steam 令牌处理，与扩展 0.4.41 的 `/^steam([:\s]|$)/i` 逐字对齐。

## 测试

- Android 单测 438 → 439 项全过：`TotpSteamTest` 新增 `title containing steam substring is not a steam token`（修前红：`ComparisonFailure`；修后绿）。
- 跨端样本 `totp-cases.json` 138 → 142 条（新增 `r33-ext-steamlabel`、`My Steam:alice`、`Steam Guard:alice`、`Steam` 四条），`CrossEndTotpTest` 142 条逐条一致。

# PassVault v0.4.41

TOTP 畸形 otpauth URI 与 Steam Base64 解析对齐 Android，且标题含 `steam` 子串的普通条目不误判 Steam：扩展 `totp.js` 改手工解析 query/label（不再依赖 `new URL`），`code()` 对畸形密钥不再抛异常；Steam Base64 严格按标准字母表解码。

## 修复

- **畸形 `otpauth://` URI 两端解析不一致**：`otpauth://Steam:user?secret=...`（无 `/` 路径、label 在 authority 位）扩展 `new URL` 抛异常后走 catch 分支按整串含 `steam` 判成 Steam 令牌（5 位字母码），Android 只看 issuer 与 `/` 后的 label（6 位数字码）；`#` 在 `?` 前（`otpauth://totp/label#frag?secret=...`）扩展把 `?secret=` 当 fragment 得空密钥，Android 仍取到 secret；`secret=%ZZ` 等非法百分号编码扩展 `decodeURIComponent` 抛 `URIError`（`code()` reject，popup 无响应），Android 保留原文继续生成码。现在 `otpauthToSecret` 逐条对齐 Android `Totp.normalizeSecret`：query 取 `?` 后 `#` 前、按 `&` 拆且 key 小写后者覆盖、非法编码保留原文、label 取 `?`/`#` 前去 `otpauth://` 后第一个 `/` 之后（无 `/` 为空）、`steam://` 只去空格。
- **Steam Base64 解码口径不一致**：扩展 `base64Decode` 把 `-`/`_` 映射为 `+`/`/` 并去空白，Android `java.util.Base64.getDecoder()` 只接受标准字母表（`steam://abc-def_ghij` 扩展出码、Android null；内部 tab 同理）。现在扩展先按 `^[A-Za-z0-9+/]*={0,2}$` 校验再 `atob`。
- **标题含 `steam` 子串的普通 TOTP 条目被误判为 Steam 令牌**：`otpauthToSecret` 用 `/steam/i.test(label)` 判断 Steam 令牌，而导出 KDBX 时 `toOtpauth` 用条目标题做 label；标题如 `r33-ext-steamlabel`、`My Steam notes` 的普通 6 位 TOTP 条目导出→再导入后被归一化成 `steam://`，生成 5 位 Steam 字母码（16384 实测：导入显示 6 位数字码 `483668`，导出后扩展 decode 变 5 位 `2KM2P`）。现在仅 `issuer=Steam` 或 label 以 `Steam:`/`Steam ` 开头（或恰为 `Steam`）才按 Steam 处理（`/^steam([:\s]|$)/i`），与 Android v1.17.42 对齐。

## 测试

- 扩展 895 → 907 项全过（9 套件）：`vault-ops` 125 → 137，新增 12 项断言（重复 secret 后者覆盖、百分号编码去空白、无 `/` 路径不按 Steam、`#` 在 `?` 前取 secret、`secret=%ZZ` 返回 6 位码不抛、URL-safe Base64 与内部 tab 返回 null、标题含 steam 子串不按 Steam、label 中间含 Steam 不按 Steam、label 恰为 Steam 仍按 Steam）。修前红：第一批 6 失败（127 通过/6 失败）、第二批 3 失败（134 通过/3 失败）；修后绿：137 通过/0 失败。
- 跨端样本 `totp-cases.json` 126 → 142 条（新增畸形 URI/URL-safe Base64/内部空白/Steam label 边界 16 条，由扩展 0.4.41 生成），Android `CrossEndTotpTest` 142 条逐条一致，Android 单测 439 项全过。

# PassVault v0.4.40

空标题条目的 TOTP URI label 对齐 Android：导出 KDBX 的 `otp`/`TOTP` 字段用 `PassVault`（此前为小写 `passvault`）。

## 修复

- **空标题条目导出 KDBX 时 TOTP URI label 为小写 `passvault`**：`kdbx.js` 的 `addEntry` 把 `item.title` 传给 `totp.toOtpauth`，空标题走兜底 `'passvault'`；Android `KdbxVault.totpToOtpauth` 与扩展 `interop.js`（Bitwarden JSON/CSV 导出）都是 `PassVault`——同一条目（无标题 + TOTP）两端导出的 `otpauth://totp/...?secret=` 不一致。现在 `totp.js` 与 `kdbx.js` 兜底统一为 `PassVault`。

## 测试

- 扩展 891 → 895 项全过（9 套件）：`kdbx-roundtrip` 92 → 96，新增 4 项断言（空标题条目已写入、`otp`/`TOTP` 字段均为 `otpauth://totp/PassVault?secret=JBSWY3DPEHPK3PXP`、TOTP 密钥往返保留）。修前红：1 失败（实际 `otpauth://totp/passvault?secret=JBSWY3DPEHPK3PXP`）。

# PassVault v1.17.41

Bitwarden API 拉取映射对齐扩展 / Bitwarden JSON 导入：卡片有效期只拼存在的年月、布尔自定义字段保留原值。

## 修复

- **Bitwarden 拉取的卡片「有效期」拼接未过滤空值**：`BwImport.buildItem` 用 `"${y.orEmpty()}/${m.orEmpty()}"`，只有年得 `2027/`、只有月得 `/12`；扩展 `parseBwJsonItem` 与 Android `Interop` 导入 Bitwarden JSON 都是过滤空值后 `join("/")`（`2027` / `12`）——同一条目经 API 拉取与 JSON 导入/扩展结果不一致。现在按同一口径拼接。
- **Bitwarden 拉取的布尔自定义字段（type=2）被强制转小写**：`v.equals("true", true).toString()` 把 `TRUE` 改成 `true`，而扩展/Interop 导入 Bitwarden JSON 原样保留 value。现在原样保留（secret=false）。

## 测试

- Android 436 → 438 项全过：`BwImportMappingTest` 新增 2 项（只有年/只有月/年月三种有效期；`TRUE` 布尔字段原样保留）。修前红：2 失败（`card expiry joins only the present year and month like the json import`、`boolean custom field keeps its value like the json import`）。

# PassVault v1.17.40

推送条目到 Bitwarden 时，空/空白 TOTP 密钥不再写成空密钥 `otpauth://...?secret=`。

## 修复

- **`BwImport.buildCipherJson` 未对 `totpSecret` 判空**：空串或纯空白密钥（`""`/`"   "`）经 `KdbxVault.totpToOtpauth` 生成 `otpauth://totp/<标题>?secret=` 非空 URI 并加密写进 `login.totp`/顶层 `totp` 推到 Bitwarden（Bitwarden 端会显示空密钥 TOTP）；导出 JSON/CSV（`Interop`）与 KDBX（`KdbxVault`）同口径已按 `isNotBlank` 判空，推送路径漏了。现在与导出一致：trim 后为空不写 `totp`。

## 测试

- Android 435 → 436 项全过：`BwImportFlowTest` 新增 1 项（空串/空白/制表符+空格 totpSecret 推送 JSON 无 `totp` 键、`login.totp == null`；有效密钥仍写 `totp`）。修前红：1 失败（`pushed item with blank totp secret omits totp field` AssertionError）。

# PassVault v0.4.39

空白 TOTP 密钥导出 KDBX 时不再写入垃圾 `otpauth://...?secret=` 字段（与 Android 端一致）。

## 修复

- **空白 TOTP 密钥写入 KDBX 的 `otp`/`TOTP` 字段成空密钥 URI**：`kdbx.js` 的 `addEntry` 用真值判断 `totpSecret`，纯空白密钥（`"   "`，保存时只删空串不删空白串）被当成有效密钥包成 `otpauth://totp/<标题>?secret=` 同时写进 `otp` 与 `TOTP` 字段（并记 `PV_OtpSource=otp`）——KeePass/KeePassXC 打开会看到空密钥 TOTP；Android 端导出同一条目不写（`isNotBlank()`），两端导出的 KDBX 不一致。现在 trim 后为空就不写（对齐 Android 与上轮 interop 修复口径）。

## 测试

- 扩展 887 → 891 项全过（9 套件）：`kdbx-roundtrip` 88 → 92，新增 4 项断言（空白 TOTP 条目写入后 `otp`/`TOTP` 字段均为空、decode 往返模型无 `totpSecret` 字段、无空串残留）。修前红：1 失败（`otp`/`TOTP` 均为 `otpauth://totp/%E7%A9%BA%E7%99%BD%20TOTP?secret=`）。

# PassVault v1.17.39

Bitwarden JSON/CSV 导出空字段与密码修改历史记录条件对齐扩展端（与扩展 0.4.38 同步）。

## 修复

- **空/空白 TOTP 密钥导出成垃圾 `otpauth://...?secret=` URI**：`Interop.exportBitwardenJson` / `exportCsv` 直接 `totpToOtpauth(f["totpSecret"], ...)`，编辑条目清空 TOTP 字段后 `fields["totpSecret"]` 留着空串，导出 Bitwarden JSON/CSV 就得到 `otpauth://totp/<标题>?secret=`，导入 Bitwarden 会变成空密钥 TOTP。现在与 KDBX 导出/扩展一致：`isNotBlank()` 才导出（空串/空白不导出）。
- **空串标准字段导出 JSON 口径与扩展不一致**：`username`/`password`/`notes` 为空串时导出 `""`（扩展 `f.x || null` 导出 `null`），note 缺 `content` 导出 `null`（扩展 `''`）。现在统一：空串导出 `null`、note 缺 content 导出 `""`。
- **密码修改历史记录条件两端不一致**：扩展只在「密码类型 + 旧密码非空 + 新密码非空且不同」时记「修改密码」历史；Android 在编辑页（`pwChanged` 仅比较新旧值）和浏览器保存登录（`BrowserLogin.prepare`）时，首次设置密码（旧空）、清空密码（新空）、非密码类型也记历史（产生 `old=null`/`old=""` 或无意义记录）。现在新增 `History.shouldRecordPasswordChange(type, old, new)` 统一两端规则，编辑页与浏览器保存都按它判断。

## 测试

- Android 单测 427 → 435 项全过：`InteropEmptyFieldsTest`（空/空白 totpSecret 不导出垃圾 URI、空串标准字段导出 null 与扩展一致）、`CrossEndHistoryRuleTest`（历史记录条件 4 组）、`BrowserLoginHistoryTest`（首次设密码不记历史、改密码仍记旧值）。修前红：`InteropEmptyFieldsTest` 2 项 + `CrossEndHistoryRuleTest` 3 项失败。
- 扩展 881 → 887 项全过（9 套件），`ext-v0.4.38` 已先发。

# PassVault v0.4.38

Bitwarden JSON/CSV 导出导入的空字段口径与 Android 端对齐（同一份库两端导出/导入结果一致）。

## 修复

- **空白 TOTP 密钥导出成垃圾 `otpauth://...?secret=` URI**：`exportBitwardenJson` / `exportCsv` 只判真值，纯空白密钥（`"   "`）被当成有效密钥包成 `otpauth://totp/<标题>?secret=`，导入 Bitwarden 会得到空密钥 TOTP。现在 trim 后为空就不导出（JSON 为 `null`、CSV 为空列），与 Android 一致。
- **导入 Bitwarden JSON 时纯空白字段留在模型里**：字段清理只删空串，`"   "` / `"\t"` 的 username/password/url 被保留，而 Android `isNullOrBlank()` 会删除——同一份 JSON 两端导入后字段集/指纹不同。现在同样 trim 判空删除。
- **空白条目 id 被原样保留**：`id: "   "` 时把纯空白当条目 id，Android `ifBlank` 生成 UUID；现在 trim 后为空同样生成 UUID。

## 测试

- 扩展 881 → 887 项全过（9 套件）：`vault-ops` 119 → 125，新增 6 项断言（空白 totpSecret 导出 JSON `totp=null`、空串 username/password/notes 导出 `null`、空白 url 导出 `uris=null`、空白 totpSecret 导出 CSV 无 `otpauth://`/`?secret=`、导入 JSON 纯空白字段全丢弃、导入 JSON 空白 id 生成 UUID）。修前红：4 失败（空白 totpSecret 导出 JSON/CSV 含 `?secret=`、导入保留 `{"username":"   ","password":"\t","url":"  "}`、空白 id 保留 `"   "`）。

# PassVault v0.4.37

自动填充匹配列表的排序与显示标题与 Android 端逐项对齐（同一库同一站点，两端候选顺序和标题一致）。

## 修复

- **自动填充匹配列表同分条目排序与 Android 不一致**：`matchByDomain` 在分数/收藏/更新时间都相同时用 `displayTitle(...).localeCompare(...)` 兜底——依赖运行环境 locale（Node 与浏览器结果不同），且与 Android `AutofillMatcher.match` 的 `thenBy { it.displayTitle.lowercase(Locale.ROOT) }` 码点序不同（中文标题排在拉丁前、中文按拼音；Android 为码点序：拉丁在前）。现在扩展改用同样的 UTF-16 码点序（`compareTitle`），同一组中英混合条目两端顺序逐项一致。
- **显示标题/副标题回退规则与 Android 不一致**：`displayTitle` 用 `title || username || normalizeDomain(url) || 'passvault'`——空白标题（`"   "`）不回退、回退 url 时取域名而非原始值、全空回退小写 `passvault`；Android `MatchedCredential.displayTitle` 是 `title.ifBlank { username.ifBlank { url.ifBlank { "PassVault" } } }`（返回原始值不 trim）。`subtitle` 同样用 `||` 未判空白。现在扩展按 Android 规则逐项回退（空白标题 → 原始 username → 原始 url → `PassVault`；空白 username 的 subtitle 回退域名）。

## 测试

- 扩展 874 → 881 项全过（9 套件）：`edge-cases` 107 → 114，新增 7 项断言（中英混合同分条目码点序 `Apple,apple,Zebra,中文,测试,香蕉`、空白标题回退原始 url、全空回退 PassVault、空白标题回退原始 username、正常标题原样、空白 username 的 subtitle 回退域名、matchByDomain 标题）。修前红：5 失败（`测试,香蕉,中文,Apple,apple,Zebra` 等）。
- Android 单测 425 → 427 项全过：`AutofillLogicTest` 新增 `matcher_tieBreaksByTitleCodepointOrderLikeExtension`（同组 6 条中英混合条目顺序与扩展一致）与 `displayTitleAndSubtitleFallBackLikeExtension`（空白标题/用户名/url 回退与扩展一致，作为跨端口径锚点）。

# PassVault v0.4.36

CSV 导入/导出与 Bitwarden JSON 时间戳解析的三处边界修复，与 Android 端逐项对齐。

## 修复

- **CSV 未加引号字段里的裸引号吞掉后续行**：`parseCsv` 在任何位置的 `"` 都进入引用模式，字段值含裸 `"`（如 `a"b`）时后面的逗号/换行全被当成字段内容，一条记录吞掉后续所有行。现在只有字段开头的 `"` 才开启引用（RFC 4180），裸引号按字面保留。
- **CSV 标题/备注里的裸 `\r` 导出后被拆成两条记录**：`csvEscape` 只归一 `\r\n` 为 `\n`，裸 `\r` 不加引号直接写出，再导入被 `parseCsv` 当成换行（标题 `a\rb` 变 `a` 并多出一条垃圾记录）。现在导出时把剩余 `\r` 也归一为 `\n`。
- **Bitwarden JSON 时间戳解析口径与 Android 不一致**：`parseIsoMillis` 用 `Date.parse` 宽松解析，无时区（`2024-01-01T00:00:00`）、仅日期（`2024-01-01`）、非 ISO（`2024/01/01`）都按本机时区/UTC 算出时间戳，而 Android（`OffsetDateTime`/`Instant`）返回 0；`+08` 偏移扩展解析成 NaN 而 Android 接受。现在逐项镜像 java.time 口径：只收带显式时区的 ISO 8601（`Z`/`+HH`/`+HH:MM`，±18:00 内，大小写 T/Z 均可，`24:00:00` 视为次日 00:00，`+0800` 与溢出日期拒绝），两端同一份 JSON 导入出同一时间戳。

## 测试

- 扩展 852 → 874 项全过（9 套件）：`edge-cases` 85 → 107，新增 22 项断言（裸引号 2 条不吞行、裸 `\r` 归一往返 1 条、ISO 时间戳 19 项两端口径镜像）。修前红：15 失败（裸引号吞行、导出含裸 `\r`、`+08`/`+0800`/`+18`/无时区/仅日期/溢出日期/超范围偏移等）。
- Android 单测 422 → 425 项全过：`CrossEndCsvTest` 新增 2 项（裸引号不吞行、裸 `\r` 归一往返），`InteropFolderTest` 新增 1 项（`iso timestamps require an explicit offset like the extension`，与扩展同一组断言）。修前红：`CrossEndCsvTest` 2 项 + `InteropFolderTest` 1 项（`+0800`）失败。

# PassVault v1.17.38

CSV 导入/导出两处边界修复（与扩展 0.4.36 同步）：未加引号字段里的裸引号不再吞掉后续行；标题/备注里的裸 `\r` 导出时归一为 `\n`，往返不再拆成两条记录。

## 修复

- **CSV 未加引号字段里的裸引号吞掉后续行**：`parseCsv` 在任何位置的 `"` 都进入引用模式，字段值含裸 `"` 时后续行被吞进同一字段（2 条记录导入后只剩 1 条）。现在只有字段开头的 `"` 才开启引用（RFC 4180）。
- **CSV 字段里的裸 `\r` 导出后破坏行结构**：`csvEscape` 只归一 `\r\n`，裸 `\r` 不加引号写出，再导入被当成换行（标题 `a\rb` → `a` + 一条垃圾记录）。现在导出时剩余 `\r` 也归一为 `\n`（与 `parseCsv` 一致）。

## 测试

- Android 单测 422 → 425 项全过：`CrossEndCsvTest` 新增 `bare quote in unquoted csv field stays literal and does not swallow rows`、`bare carriage return in exported csv field is normalized and round trips`；`InteropFolderTest` 新增 `iso timestamps require an explicit offset like the extension`。修前红：3 项失败（`expected:<2> but was:<1>`、导出含裸 `\r`、`+0800` 断言）。
- 扩展 0.4.36 同步修复同一批 CSV 边界（`edge-cases` 新增 22 项断言）。

# PassVault v0.4.35

CSV 导入（Bitwarden 格式）时纯空白字段（如 `login_username` 只有空格）现在会像 Android 端一样被丢弃，不再作为空白字段残留在条目里。

## 修复

- **CSV 导入后纯空白字段残留（与 Android 端不一致）**：`importCsv` 清理字段只删 `=== ''` 的值，纯空白串（空格/制表符/NBSP 等）会留在 `fields.username` / `fields.password` 等字段；Android `Interop.importCsv` 用 `isNullOrBlank()` 删除全部空白值，同一 CSV 两端导入结果不一致。现在扩展用 `String(v).trim() === ''` 判定，两端导入结果一致。

## 测试

- 扩展 849 → 851 项全过（9 套件）：`edge-cases` 83 → 85，新增 3 项断言（空白 CSV 导入 2 条；空白 username 删除；空白 password 删除）。修前红：2 失败（空白 username / password 字段被删除（与 Android 一致））。
- Android `CrossEndCsvTest` 新增 `blank csv fields are dropped like extension`（空白字段删除后 fields 与扩展一致），Android 单测 421 → 422 项全过。

# PassVault v1.17.37

笔记图片/附件 id 含点、空格等字符（外部 KDBX / 其他客户端写入，如 `img-img.1`、`att-file.1:doc.pdf`）时，保存或同步触发的媒体回收不再把它们误当孤儿删掉。

## 修复

- **笔记媒体回收误删 id 含特殊字符的图片/附件**：落盘文件名把 id 中非 `[A-Za-z0-9_-]` 字符替换成 `_`（`img.1` → `img_1.png`、`file.1` → `att-file_1`），但 `orphanNoteFiles` 拿清洗后的文件名和未清洗的原始 id 比较，导致仍被笔记引用的媒体被判为孤儿，保存/同步后被删除（图片坏图、附件打不开）。现在 `NoteFiles.safeId` 统一清洗规则，`NoteImages.fileFor` 与 `orphanNoteFiles` 的引用集（含草稿）都按同一规则清洗后再比。

## 测试

- Android 单测 420 → 421 项全过：`NoteMediaGcTest` 新增 1 项（图片 id `img.1`/`img.2`、附件 id `file.1`/`att 2` 的媒体保留，仅真正孤儿 `orphan.png`/`att-orphan` 删除）。修前红：`expected:<[orphan.png, att-orphan]> but was:<[img_1.png, img_2.png, att-file_1, att-att_2, orphan.png, att-orphan]>`。
- 16384 实测：导入含 `img-img.1` / `att-file.1:doc.pdf` 的 KDBX（v1.17.36 未修复：导入保存后 `notes/` 下 `img_1.png`、`att-file_1` 被删）→ 装 v1.17.37 重新导入：文件保留。

# PassVault v0.4.34

设置里「浏览器重启后保持解锁」在解锁状态下关掉再打开后立即生效：重新开启时立刻把当前会话写回本地加密副本，不必再手动解锁一次。

## 修复

- **解锁状态下关闭再重新开启「浏览器重启后保持解锁」，开关显示已开启但重启浏览器仍需重输主密码**：`setPrefs` 在 `keepUnlocked=false` 时清除本地会话副本（`pvSessionPersist`），但重新开启时只更新偏好、不写回当前会话，重启浏览器后 `loadPersistedSession()` 得到 null 回到锁定页。现在 `keepUnlocked` 由 false→true 且 `storage.session` 有当前会话时立即 `savePersistedSession(session)`。

## 测试

- 扩展 845 → 849 项全过（9 套件）：`service-worker` 276 → 280，新增 4 项断言（解锁状态下关闭开关立即清除副本；重新开启开关立即写回当前会话副本；模拟浏览器重启仍保持解锁并可读取条目）。修前红：3 失败（重新开启后 locked=true、读取条目 0）。
- Edge headless + 真实 dist 扩展 popup 设置项点测 33/33：自动锁定/自动同步/keepUnlocked 关→开即时写回/测试连接/保存配置/主题深色浅色跟随系统/在线图标/检查更新/KDBX 导出/修改同步库密码（新密码可解 WebDAV 上 KDBX）/清空本机数据无残留。

# PassVault v1.17.36

修正 v1.17.35 的剪贴板兜底时序：`onStart` 时窗口还没焦点，系统拒绝读剪贴板（`primaryClip=null`），原实现把待清除记录清零导致 force-stop 场景实际未清除（16384 实测重启后粘贴仍是 6 位验证码）。

## 修复

- **回前台兜底在无焦点时误清待清除记录**：`onStart → App.onAppForeground` 执行 `resumePendingClipClear` 时 Activity 尚未获得焦点，Android 15 `ClipboardService` 拒绝访问（logcat：`Denying clipboard access to com.passvault.app, application is not in focus`），`primaryClip` 返回 null；原逻辑把它当「无需清除」并清零 `clip_pending_until`。现在 `ClipClear.pendingDecision` 区分：读不到剪贴板（`hasClip=false`）→ WAIT 保留记录；到期且 label=PassVault → CLEAR；用户已换内容 → DROP；未到期 → REARM。`onAppForeground` 改为延迟 800ms 执行（`scheduleResumePendingClipClear`），解锁成功（`App.enter`）时再立即试一次。

## 测试

- Android 单测 419 → 420 项全过：`ClipClearTest` 新增 1 项（`pendingDecision`：无记录 NONE / 未到期 REARM / 到期但读不到剪贴板 WAIT 保留记录 / 到期且 PassVault 内容 CLEAR / 用户换内容 DROP）。修前红：`Unresolved reference 'ClipPendingDecision'` 编译失败。
- 16384 实测：v1.17.36 复制动态码 → `am force-stop` → 等 47 秒 → 重启解锁 → 搜索框粘贴为空（v1.17.35 实测粘贴出 6 位码）。

# PassVault v1.17.35

修复 Android 复制敏感内容（密码/验证码/私钥）后在「设置 → 强行停止」里停掉 App 时剪贴板明文不再被清除（AlarmManager 被系统取消，进程也不再运行）。

## 修复

- **强行停止后剪贴板明文残留**：`copySensitive` 只靠主线程 Handler + AlarmManager 清除；force-stop 进入 stopped state 后系统取消 alarm，45 秒后剪贴板仍保留验证码/密码明文（16384 实测：复制动态码 374915 → `am force-stop` → 等 47 秒 → 重启解锁粘贴仍是 374915）。现在复制时把应清除的单调时钟时刻记到 `Prefs.clip_pending_until`，每次回前台 `resumePendingClipClear`：已到期立即清（只清 label=PassVault 的内容），未到期重新排程 Handler + Alarm；清除路径（Handler / 广播 / 锁库清空）都会清掉记录。

## 测试

- Android 单测 418 → 419 项全过：`ClipClearTest` 新增 1 项（`pendingAction`：无记录 -1、到期 0、未到期返回剩余毫秒、重启回绕/异常大值 0）。修前红：`Unresolved reference 'pendingAction'` 编译失败。
- 16384 实测：复制动态码 → `am force-stop` → 等 47 秒 → 重启解锁 → 搜索框粘贴为空（修复前粘贴出 374915）。

# PassVault v1.17.34

修复三处 Android 问题：本机存储写失败（只读/写满）时保存无明确提示、压缩炸弹 KDBX 导入 OOM 闪退、Bitwarden 两步验证码输错提示误导。

## 修复

- **本机存储写入失败时静默丢数据**：`files/` 不可写（只读/写满）时，编辑页仍 toast「已添加/已保存」并返回首页，落盘失败只在首页顶部留一行被截断的灰色小字，重启后条目丢失。现在 `persist()` 落盘失败额外 toast「保存失败：修改未写入本机存储（原因），请检查存储空间或权限」并记入运行日志（`localSaveFailureMessage`）。
- **200MB 压缩炸弹 KDBX 导入 OOM 闪退**：206KB 文件解压出 200MB XML，kotpass 解码分配 206MB 字符数组失败抛 `OutOfMemoryError`，`decodeResult` 只 catch `Exception`，OOM 冒到主线程 FATAL EXCEPTION（16384 实测闪退）。现在 `decodeResult` 外层 `guardKdbxDecodeMemory` 把 OOM 转成 `KdbxException`（「KDBX 内容过大，解压后超出本机可用内存，已拒绝打开」），导入/同步路径按普通错误提示，不再崩溃。
- **Bitwarden 两步验证码输错提示误导**：服务端对错误验证码返回 `Invalid two factor token.`（含 "two factor"），被 `parseTokenResponse` 判成 `BwTwoFactorRequired`，弹窗提示「该账户开启了两步验证，请填入验证码后重试」——用户明明已填 6 位验证码。现在先判 `Invalid two factor` / `Invalid TOTP` → 提示「两步验证码错误或已过期，请重新输入」。

## 测试

- Android 单测 413 → 418 项全过：新增 `AppLocalSaveFailureTest` 2 项、`KdbxOomGuardTest` 2 项、`BwTokenExpiryTest` +1 项。修前红：`Unresolved reference 'localSaveFailureMessage'` / `Unresolved reference 'guardKdbxDecodeMemory'` 编译失败、BwTokenExpiryTest 8 项中 1 失败（AssertionError：错误验证码被当成需要两步验证）。
- 16384 实测：只读 files 目录保存条目 → toast「保存失败…」；导入 bomb200.kdbx（200MB 解压）→ 不闪退、提示内容过大；Bitwarden 2FA 错误码 → 提示「两步验证码错误或已过期，请重新输入」。

# PassVault v1.17.33

笔记页「按标题」排序改用中文 Collator（与密码页「按名称」同口径），中文/英文/数字混排不再按 UTF-16 码点排；笔记搜索改为「标题 + 摘要 + 标签 + 正文纯文本」，不再搜 isMarkdown/atts 等内部字段与正文 Markdown 原文，与扩展端 matchQuery 一致。

## 修复

- **笔记「按标题」排序未用中文 Collator**：`NoteSort.Title -> compareBy { it.title }` 走 String.compareTo（UTF-16 码点），中文标题按码点排（中文 < 测试）而非拼音（测试 < 中文），且与密码页（`passwordSortComparator` 用 `Collator.getInstance(Locale.CHINA)`）和扩展端（`Intl.Collator('zh-CN')`）顺序不一致。现在 `NoteSort.Title` 同样用中文 Collator，再按 id 兜底。
- **笔记搜索搜到内部字段与 Markdown 原文**：Android 笔记搜索用 `it.fields.values`（包含 `isMarkdown=1`、`atts` JSON 与 content 原文的 `#`/`**` 等标记），搜「1」会命中所有笔记、搜 Markdown 标记也会命中；扩展 `matchQuery` 搜「标题 + 摘要（正文前 60 字原文）+ 标签 + md.plain(正文)」。现在抽出 `noteMatchesQuery` 与扩展同口径。

## 测试

- Android 单测 411 → 413 项全过：新增 `NoteSearchSortTest` 2 项（笔记按标题排序 == 中文 Collator 排序；笔记搜索 7 个查询与扩展 r17-probe 输出逐条一致）。修前红：排序断言失败（expected `[10 条, Alpha, 测试, 中文]` but was `[10 条, Alpha, 中文, 测试]`）。

# PassVault v1.17.32

手动锁定保险库时一并清除打开附件写到 cache/notes_share 的解密明文副本（之前只在回前台/启动/清空数据时清，手动锁定后明文仍留在 cache 目录）。

## 修复

- **手动锁定后 cache/notes_share 的解密附件明文残留**：`App.lock()` 未调用 `clearShareCache()`（只有 `onAppForeground()`、`init()`、`wipeLocal()` 调用），打开附件后在前台手动锁定，明文副本仍留在 cache 目录直到下次回前台或重启。现在 `lock()` 一并清掉；清理逻辑抽成 `clearShareCacheDir(cacheDir)` 便于单测。

## 测试

- Android 单测 409 → 411 项全过：新增 `AppLockShareCacheTest` 2 项（notes_share 目录与明文文件被删除、cache 下其它文件不受影响；目录/cache 不存在时不抛异常）。修前红：`Unresolved reference 'clearShareCacheDir'` 编译失败。

# PassVault v0.4.33

锁定 / 清空本机数据时通知 offscreen 文档释放最近一次 KDBX 解码缓存（主密码明文 + 解密后的附件二进制 + 最近 KDBX 密文），编码用完即清，不再长期驻留内存。

## 修复

- **锁定/清空本机数据后 offscreen 文档仍持有主密码明文与附件二进制**：`offscreen.js` 的 `lastDecodeBinaries` 缓存 `{ key, password, binaries }` 供 decode→encode 复用二进制池，但没有任何清除路径——手动锁定、自动锁定、清空本机数据后缓存仍在（offscreen 文档常驻）。现在新增 `offscreen:clear` 消息，`setSession(null)`（锁定）与 `clearLocalData()`（清空本机数据）都会通知 offscreen 清缓存（offscreen 未创建时不新建）；`offscreen:encode-kdbx` 取用缓存后立即清空（一次性缓存，用完即清）。

## 测试

- 扩展 833 → 845 项全过（9 套件）：`service-worker` 264 → 276，新增 [17] 12 项（解锁解码后探针 cleared:true；锁定后 cleared:false；重新解锁→保存条目触发编码后 cleared:false；清空本机数据后 cleared:false）。修前红：5 失败（`未知 offscreen 消息：offscreen:clear`）。

# PassVault v1.17.31

重复 UUID 的 KDBX（外部工具/手工构造的库可能让两个条目共用同一个 uuid）解码时不再互相覆盖：后出现的条目按确定性规则拿新 id「原 id#2」（与扩展端一致、重复导入幂等），合并（mergeVaults）不再静默丢条目；重编码重开 id 不漂移。

## 修复

- **重复 UUID 的 KDBX 条目在导入合并时被静默丢弃**：`KdbxVault.decodeResult` 用 `entry.uuid.toString()` 当条目 id，两个条目同 uuid 时 id 相同；`App.mergeVaults` 用 `associateBy { it.id }` 建索引，后者覆盖前者，导入这种库会丢一条（实测 3 条合并后只剩 2 条）。现在解码时维护已用 id 集合，重复的按 `#2`、`#3`… 顺序分配确定性新 id（先出现的保留原 id）；导出时重复条目的 uuid 由新 id 重新派生，库恢复合法。

## 测试

- Android 单测 408 → 409 项全过：新增 `CrossEndDupUuidTest` 1 项（样本 `dup-uuid.kdbx` 由 kdbxweb 直接构造两个同 uuid 条目：解码 3 条 id 互不相同、后出现的为 `原 id#2`、字段各自保留、`mergeVaults` 3 条不丢、重编码重开 id 不漂移、两次解码一致）。修前探针：`mergeVaults` 合并后 `items=2`（丢「重复 A」）。

# PassVault v0.4.32

重复 UUID 的 KDBX（外部工具/手工构造的库可能让两个条目共用同一个 uuid）解码时不再互相覆盖：后出现的条目按确定性规则拿新 id「原 id#2」（两端一致、重复导入幂等），合并（mergeVaults）不再静默丢条目；重编码重开 id 不漂移。

## 修复

- **重复 UUID 的 KDBX 条目被静默丢弃**：`kdbx.js` 解码把 `entry.uuid` 直接当条目 id，两个条目同 uuid 时 id 相同；`mergeVaults` 用 `Map(items.map([id, item]))` 建索引，后者覆盖前者，导入这种库会丢一条。现在解码时维护已用 id 集合，重复的按 `#2`、`#3`… 顺序分配确定性新 id（先出现的保留原 id）。

## 测试

- 扩展 825 → 833 项全过（9 套件）：`kdbx-roundtrip` 80 → 88，新增 [10] 重复 UUID 8 项（kdbxweb 直接构造两个同 uuid 条目：3 条全部保留、id 互不相同、后出现的为 `原 id#2`、字段各自保留、重编码重开 id 不漂移、两次解码一致）。修前红：`3 条 id 互不相同` 断言失败（同 id 出现两次）。

# PassVault v0.4.31

浏览器扩展 WebDAV 请求增加 60 秒单请求总超时（对齐 Android 端 readTimeout 60s / callTimeout 120s）：服务器接受连接不响应或响应头后不发完 body 时不再无限等待，抛「网络请求超时（方法）：N 秒无响应」。此前同步在全局写锁内做网络请求且 fetch 无超时，服务器挂起会让锁定/解锁/清空/保存/编辑等所有写操作永久卡死（popup 60 秒只报「后台响应超时」，后台锁不释放）。

## 修复

- **WebDAV 服务器挂起导致扩展全部写操作卡死**：`webdav.js` 的 `request()` 只做 fetch，无 AbortController/超时；`syncNow()` 在 `withVaultWriteLock` 内调用它。现在每个请求带 `AbortController` + 单请求 60 秒定时器（`config.timeoutMs` 可覆盖，默认 60000），超时 abort 并抛「网络请求超时（PROPFIND）：60 秒无响应」；响应体读取（`arrayBuffer`/`text`/`json`/`blob`/`readPrefix` 的 reader）同样受该定时器约束并统一转成超时错误，读取结束即清理定时器。

## 测试

- 扩展 820 → 825 项全过（9 套件）：`webdav` 51 → 56，新增 [14] 请求超时 5 项（服务器接受连接不响应 → PROPFIND/GET/PUT 上传路径均在 300ms 超时后报错不挂起；响应头后挂起 body → 读取响应体同样超时报错；默认超时 60 秒）。修前复现：`repro-webdav-hang.mjs` 三个场景全部挂起 10 秒无返回（HANG），修后 300–322ms 报「网络请求超时（…）：300 毫秒无响应」。

# PassVault v1.17.30

Android 端修复两处跨端/健壮性问题：TOTP 的 otpauth label 编码改用与扩展（Bitwarden 官方 JS 实现）一致的 encodeURIComponent 规则（空格→%20 而非 +，不再过度编码 ! ' ( ) ~），CSV/KDBX/Bitwarden 推送的 otpauth URI 两端逐字节一致；KDBX 解码前校验 KDF 参数上限，拒绝 Argon2 迭代 10^9 / 内存 1GB 等极端参数（恶意库会卡死/OOM）。

## 修复

- **otpauth label 编码两端不一致**：`KdbxVault.totpToOtpauth` 用 `URLEncoder`（表单编码：空格→`+`、`! ' ( ) ~` 被编码），扩展 `encodeURIComponent` 输出 `%20` 且保留 `! ' ( ) ~`；同一 title 含空格时 Android 导出的 CSV/KDBX/推送 URI 与扩展不同（实测 CSV：`...%2C+%E4%B8%BB...` vs `...%2C%20%E4%B8%BB...`）。现在 label 编码后把 `+`→`%20`、`%21`→`!`、`%27`→`'`、`%28`→`(`、`%29`→`)`、`%7E`→`~`，与扩展逐字节一致。
- **KDBX 极端 KDF 参数导致打开卡死/OOM**：`decodeResult` 直接交给 kotpass 按 header 参数计算 KDF；新增 `assertSafeKdf`（KDBX4 VariantDictionary：Argon2 I≤200、M≤512MB、P≤16、R≤10,000,000；KDBX3/2 TransformRounds≤10,000,000），超限立即抛「KDBX 的 KDF 参数超出安全上限（…）」，正常库不受影响。

## 测试

- Android 单测 398 → 406 项全过：新增 `CrossEndCsvTest` 2 项（G/A/B：扩展生成的 CSV 边界样本含逗号/引号/换行/公式前缀/自定义字段 ~PVCSV1~/emoji/RTL/零宽/空字段/已删除条目不导出 → Android 导入逐字段一致，再导出与扩展导出逐字节一致 890 字节；修前 `%20` vs `+` 失败）、`CorruptKdbxTest` 1 项（9 个损坏/截断样本 + 3 个 KDF 极端样本全部 2 秒内拒绝）、`WebDavClientTest` +5 项（D：5xx 重试一次后报「服务器错误（500）」、503 后重试成功、507 报「网盘空间不足（507）」不重试、断连重试一次后成功、持续断连报「网络错误」）。
- 扩展端同步修复并发布 ext-v0.4.30（820 项全过）。

# PassVault ext-v0.4.30

浏览器扩展 v0.4.30：修复 KDBX 的 KDF 参数没有上限——恶意/损坏的 KDBX 把 Argon2 迭代设成 10^9 时打开会卡死（实测 >6 秒不返回），现在解码前校验 KDF 参数并在超限时立即拒绝。

## 修复

- **KDBX 极端 KDF 参数导致打开卡死/OOM**：`decode` 直接交给 kdbxweb 按文件头里的 KDF 参数计算，Argon2 `I=10^9` 实测 >6 秒不返回（子进程超时被杀），`M=1GB` 耗时 2.5 秒。现在新增 `assertSafeKdf`：KDBX4 解析 header 的 KdfParameters（VariantDictionary），Argon2 限制 I≤200、M≤512MB（字节）、P≤16，PBKDF2/AES-KDF 限制 R≤10,000,000；KDBX3/2 限制 TransformRounds≤10,000,000；超限直接抛「KDBX 的 KDF 参数超出安全上限（…），已拒绝打开」，正常库（Argon2 64MB/I=2~10、PBKDF2 600000）不受影响。Android 端 `KdbxVault.assertSafeKdf` 同步实现（v1.17.30）。

## 测试

- 扩展 9 套件 807 → 820 项全过：`kdbx-roundtrip` 67 → 80（新增 [9] 13 项：Argon2 迭代 10^9 / 内存 1GB / 并行度 1000 均在 2 秒内被拒绝且提示 KDF 上限、正常 KDF 库仍可打开；修前 I=10^9 实测 >6s 超时、M=1GB 2.5s）。
- 损坏/截断 KDBX 回归（证据 `round-20261231-0026/interop/corrupt-result.txt`）：空文件/随机字节/坏魔数/截断 10B·100B·一半·尾部去 32B/正文翻转/坏版本 均 8–49ms 报错不崩溃；KDF I/M/P=0 快速报错。
- Android 端同步修复并新增 `CorruptKdbxTest`（12 个样本全部快速拒绝）。

# PassVault ext-v0.4.29

浏览器扩展 v0.4.29：修复无 `<form>` 的同页多表单（SPA 常见）自动填充字段配对错误——点第二组的账号框/密码框会把已存密码或账号误填进第一组输入框，提交按钮保存也会配对到第一组；并补充同源 iframe / 动态渲染 / 锁定后不填充真机实测。

## 修复

- **无 `<form>` 同页多表单自动填充错配**：`formScope` 在无 `<form>` 时向上取「含 ≥2 个输入框的容器」，同层 4 个输入框（两组登录表单）会返回整个容器，`fillFromItem` / `onFieldFocus` 自动填充取 `usernames[0]` / `fillable[0]`，点第二组密码框会把第一组账号填成 alice、点第二组账号框会把第一组密码填进第一组密码框（Edge 实测 v0.4.28：`{"u1":"alice","p1":"","u2":"","p2":"secret123"}` / `{"u1":"","p1":"secret123","u2":"alice","p2":""}`）。现在新增 `nearestField`（按 `compareDocumentPosition` 文档顺序配对：账号优先取上方最近的用户名框、密码/验证码优先取下方最近的密码框），`pickFillUsername` / `pickFillPassword` / `fillTotp` / 自动填充与 `collectLoginFromScope`（提交保存时按提交按钮/输入框定位最近一组）统一使用；有 `<form>` 的表单与注册/改密（new/confirm/current 角色）行为不变。

## 测试

- 扩展 9 套件 804 → 807 项全过：`browser-e2e` 74 → 77（新增 [5c] 3 项：无 `<form>` 第二组账号框只填第二组、第二组密码框只填第二组、第二组提交按钮保存的账号来自第二组；修前 2 项失败、修后通过）。
- 真机实测（Edge headless + 真实扩展 dist/，`round-20261230-2357/fill-e2e.mjs`）：13/13 通过——同页多表单（有 form）、无 form 同层多表单（修前 2 项失败 → 修后通过）、同源 iframe 自动填充 + 浮层 + 提交保存提示、动态渲染表单自动填充 + 生成强密码同步确认框、锁定后不自动填充 + 浮层「已锁定」+ 凭据/匹配接口拒绝。
- Android 端无改动（v1.17.29 不变）。

# PassVault v1.17.29

Android 端修复敏感剪贴板定时清除在进程被杀/设备休眠后不执行的问题（剪贴板保留明文密码/验证码），改由 AlarmManager 按单调时钟兜底触发广播清除。

## 修复

- **进程被杀/休眠后敏感剪贴板 45 秒清除失效**：`copySensitive` 只靠主线程 `Handler.postDelayed` 定时清空，复制密码/验证码后强杀 App 或设备休眠时回调丢失，剪贴板保留明文（16384 实测 v1.17.28：复制 TOTP → force-stop → 等 46 秒 → 剪贴板仍可粘贴出验证码）。现在复制时额外用 `AlarmManager.setAndAllowWhileIdle(ELAPSED_REALTIME_WAKEUP, …)` 按单调时钟（`SystemClock.elapsedRealtime()`，不受系统墙钟调整影响）设定兜底闹钟，到点由新增的 `ClipboardClearReceiver`（manifest 注册、`exported=false`）清除自己写入的剪贴板内容；主线程 Handler 保留负责前台准时清除并在执行时取消闹钟，锁库/清空数据（`clearSensitiveClipboard`）同样取消闹钟并立即清除。只清 label 为 `PassVault` 的内容，用户后来复制了别的内容不覆盖（纯逻辑抽到 `ClipClear`：`triggerAt` / `clearSec` / `shouldClear`）。

## 测试

- Android 单测 384 → 389 项全过：新增 `ClipClearTest` 4 项（触发时刻按单调时钟 + 各档秒数、非法秒数回落 45、只清 PassVault label 的内容、不依赖墙钟）；`CrossEndInteropTest` 新增 Unicode 跨端样本 1 项（`unicode-cases.kdbx`：emoji ZWJ 组合/旗帜/肤色、零宽 ZWSP/ZWNJ/ZWJ/BOM、RTL RLO/阿拉伯/希伯来、组合字符 e+U+0301——扩展生成 KDBX → Android 解码逐字符一致 → Android 重编码重开一致 → 扩展 decode Android 产物 0 diff，G 往返幂等 + B 字符子项）。
- 扩展端无改动（ext-v0.4.28 不变）。
- 16384 模拟器实测（CI 正式包 v1.17.29 / versionCode 107）：修复前复现与修复后 force-stop 清除、前台清除、用户剪贴板保护见 TEST_LEDGER.md 与证据 `round-20261230-2326/`。

# PassVault ext-v0.4.28

浏览器扩展 v0.4.28：修复两端同时修改同一条目产生冲突副本时，扩展与 Android 对副本 `history` 字段处理不一致（扩展保留旧版遗留的非密码历史记录与未知字段，Android 只保留「修改密码」记录），并补充远端 5xx/断网弱网同步回归与 17 组跨端合并共享样本。

## 修复

- **冲突副本 `fields.history` 两端不一致**：Android 端 `History.stripNonPassword` 在生成冲突副本时只保留 `a="修改密码"` 的历史记录、忽略未知字段并在 `old` 为空时省略；扩展 `addConflictCopy` 原样复制败者的 `history`（含旧版遗留的「同步覆盖」等动作、`old:null`、未知字段）。同一冲突两端生成的副本指纹不同，跨端同步可能反复冲突/漂移。现在扩展新增 `stripNonPasswordHistory`，在 `addConflictCopy` 中与 Android 逐字节对齐（17 组跨端合并样本修复前 1 组不一致，修复后 17/17 一致）。

## 测试

- 扩展 9 套件 787 → 804 项全过：`service-worker` 247 → 267（新增 [4c2] 3 项：冲突副本 history 只保留「修改密码」并省略 old=null/未知字段，修前 1 项失败；新增 [8.9] 14 项：远端 503 / 断网 / 上传 503 时 `pv:sync` 明确失败且会话未损坏、本地修改保留，网络恢复后同步成功并 up-to-date）。
- Android 单测 382 → 384 项全过：新增 `MergeCrossEndTest`（读取 `interop/merge-cases.json` 17 组 base/local/remote 样本跑 `App.mergeVaults`，归一化结果与 `merge-expected.json`（两端一致结果）逐字段相等）；`SyncConflictTest` 新增冲突副本 history 清理断言。Android 产品代码无改动（v1.17.28 不变）。
- 跨端样本与对比结果见证据目录 `round-20261230-2255/interop/`。

# PassVault ext-v0.4.27

浏览器扩展 v0.4.27：优化「没一会就要输入主密码」——新增「浏览器重启后保持解锁」（默认开启，可在设置里关闭）：解锁会话在本地加密保存，浏览器/雨见重启或扩展重载后自动恢复解锁，无需重新输入主密码。

## 优化

- **浏览器重启/扩展重载后不再要求重新输入主密码**：解锁会话此前只存在 `chrome.storage.session`（仅浏览器会话内存），浏览器或雨见重启、扩展重载后即清空，popup 打开就是解锁页，用户体感「没一会就要输入主密码」（默认自动锁定是关闭的，并非超时锁定导致）。现在 `setSession` 会把会话用扩展 id 经 PBKDF2 派生的密钥做 AES-GCM 加密后存 `storage.local`（`pvSessionPersist = {v:1,n,c}`，不含明文主密码/条目内容）；`getSession` 在 `storage.session` 为空时从该副本恢复会话并写回 `pvSession` / `pvSessionMeta`，恢复时按恢复时刻重算 `unlockedAt`（重启不触发自动锁定，之后仍按 `autoLockMin` 正常计时）。`getConfig` / `saveConfig` 改为走 `getSession` 判断解锁态，重启后 WebDAV 密码可自动解密恢复，无需重配。
- **可关闭 + 所有锁定/清空路径都清除本地副本**：设置页「同步与自动锁定」新增「浏览器重启后保持解锁」开关（默认开启；关闭后解锁不再写副本并立即清除已有副本，重启需重新解锁）。手动锁定、自动锁定超时、清空本机数据都会删除 `pvSessionPersist`；副本损坏/被篡改时解密失败按未解锁处理，不崩溃。

## 测试

- 扩展 9 套件 768 → 787 项全过：`service-worker` 228 → 247，新增 [8.8] 浏览器重启后保持解锁 19 项断言（默认开启、副本加密不含明文主密码/条目、清空 session 模拟重启后 `pv:status` 未锁定且 `pv:list` 可读、写回 `pvSessionMeta`、手动锁定/关闭开关后重启需重新解锁、关闭开关不写副本、副本损坏回到锁定不崩溃、清空本机数据无残留）。
- Android 端无改动（v1.17.28 不变）。
- 发版产物验收与雨见浏览器实测见 TEST_LEDGER.md。

# PassVault v1.17.28

Android 端修复解锁失败冷却按系统墙钟计时（改系统时间可绕过或延长冷却）的问题，并新增 .pvault 备份跨端互操作回归。

## 修复

- **解锁失败冷却被系统时间调整绕过/延长**：`Prefs.unlockUntil` 存的是 `System.currentTimeMillis()` 墙钟截止时间，把系统时间往后拨会立刻结束 30 秒冷却（可绕过），往前拨会把冷却延长到不可用。现在冷却截止时间改用单调时钟 `SystemClock.elapsedRealtime()`（新增 `UnlockCooldown` 纯函数：`untilAfterFail` / `remaining` / `migrateLegacy`），`App.unlockWithPassword` 与 `registerUnlockFailure` 全部按单调时钟比较；升级前旧版按墙钟存的截止时间在读取时迁移：剩余 1..60 秒的转成单调时钟（升级后冷却仍生效），其余（墙钟被调过/已过期/损坏）丢弃，不会变成超长冷却。

## 测试

- Android 单测 376 → 381 项全过：新增 `UnlockCooldownTest`（4 项：30 秒冷却按单调时钟计数、剩余时长夹紧上限、旧墙钟值迁移（正常/前拨/后拨/过期/损坏）、冷却中墙钟前后拨 1 小时不能绕过或延长；修前 2 项失败）；`CrossEndInteropTest` 新增扩展 `.pvault` 备份解密往返（`ext-export.pvault`：登录+笔记字段/entries/标签/时间戳，Android 再导出 `.pvault` 用扩展 `pvlt.js` 解回一致）。
- 扩展端无改动（ext-v0.4.26 仍是最新）。
- 发版产物验收与真机（MuMu 模拟器）实测见 TEST_LEDGER.md。

# PassVault ext-v0.4.26

浏览器扩展 v0.4.26：修复外部 KeePass KDBX 旧库（KDBX 3.1/4.0，无 PV_* 元数据）导入后条目 id 与 Android 不一致（扩展用 base64、Android 用小写 hex UUID），以及保存 WebDAV 配置/偏好与清空本机数据并发时配置残留的问题。

## 修复

- **外部 KeePass 旧库（KDBX 3.1/4.0）导入后条目 id 两端不一致、导出往返漂移**：`kdbx.js` 对没有 `PV_Id` 的外部条目用 `String(entry.uuid)`（kdbxweb 返回 base64），而 Android 端 `entry.uuid.toString()` 是小写 hex UUID（如 `9491492f-c53f-b97e-a281-b1216cea36ec`）。同一份 KDBX 两端导入后 id 不同，同步合并会把同一条目当成两个；而且 base64 id 再导出时 `uuidForItemId` 走 MD5 派生新 UUID，导入-导出往返 id 每次都漂移。现在扩展也输出小写 hex UUID（`uuidBytesToText(entry.uuid.bytes)`），与 Android 逐字节一致，往返 id 不再漂移。
- **保存 WebDAV 配置/偏好与清空本机数据并发时，清空后仍残留 `pvConfig` / `pvPrefs`**：`pv:config-save`、`pv:prefs-save`、`pv:pending-save`、`pv:clear-pending-save`、`pv:clipboard-clear-later/done` 不在 `withVaultWriteLock` 写锁里，与 `pv:clear-local` 并发时会在 `storage.local.clear()` 之后把配置/偏好写回（实测清空后 `["pvPrefs","pvConfig"]` 残留）。现在这些写操作都进写锁，与同步/解锁/清空串行。

## 测试

- 扩展 9 套件 739 → 756 项全过（`kdbx-roundtrip` 55 → 67：新增 KDBX 3.1 / 4.0 外部库导入 id 为 hex UUID、字段/时间还原、导入-导出往返 id 不漂移断言，修前 2 项失败；`service-worker` 211 → 216：新增配置/偏好保存与清空并发不残留断言，修前 2 项失败）。
- Android 端新增跨端样本回归（`CrossEndInteropTest` 3 项：扩展生成的 KDBX 3.1、KDBX 4.0、外部 KeePass 3.1 样本，373 → 376 项全过），与扩展端对同一外部样本输出 id 逐字节一致；Android 产品代码无改动（v1.17.27 不变）。
- 发版产物验收与真机（MuMu 模拟器）实测见 TEST_LEDGER.md。

# PassVault v1.17.27

Android 端修复笔记 Markdown / 图片引用提取在未闭合引用文本上的 O(n²) 回溯（420KB 笔记卡 72 秒），并为 SAF 导出被系统拒绝（0 字节文件）加系统下载目录兜底。

## 修复

- **未闭合的 `![alt](monica-image://x` / `[a](https://x` 重复文本让保存/同步编码和笔记渲染卡死**：`KdbxVault.extractImageIds`、`Markdown.kt` 的链接正则与 `Md.plain` 去标记正则用 `[^)\s]+` / `[^)]*`，能越过下一个 `![` / `[` 一路扫到串尾 → O(n²)。实测 420KB 的 `![a](monica-image://x` 重复文本 `extractImageIds`（每次保存/同步编码笔记都会调用）卡 72 秒，`Md.plain`（笔记卡片预览）与 `Md.build` 同样受影响。现在图片 id 与链接 URL 都排除 `[ ] )` 与空白（`[` 作为停止符把每次匹配限制在一段内），同样输入降到 88ms 内；非法图片 id 字符的清洗行为不变。
- **SAF 导出得到 0 字节文件（系统拒绝 URI grant）**：部分 ROM（MuMu 模拟器 Android 15 实测）拒绝给 DocumentsUI 创建的 URI 发 grant，导出时文件已被选择器创建成 0 字节但写入抛 `SecurityException`。现在导出先写 SAF 目标并核对落盘字节数，失败或字节数不符时回退用 `MediaStore.Downloads` 直接写系统下载目录（API 29+ 无需存储权限，文件名 `passvault-<yyyyMMdd-HHmmss>.<ext>`），并 toast 提示已改存下载目录。

## 测试

- Android 单测 365 → 373 项全过：`MarkdownTest` 新增未闭合引用线性耗时回归（修前 72 秒，修后 0.09 秒）与跨端笔记样本一致性（与扩展 `md.plain` / `extractImageIds` 同一份 `interop/note-markdown-cases.json`）；新增 `ExportSinkTest`（6 项：主目标成功 / 短写回退 / 异常回退 / 无兜底抛错 / 兜底失败传播 / 兜底文件名）。
- 扩展端改动见 ext-v0.4.25 条目（9 套件 739 项全过）。
- 发版产物验收与真机（MuMu 模拟器）实测见 TEST_LEDGER.md。

# PassVault ext-v0.4.25

浏览器扩展 v0.4.25：修复笔记 Markdown 渲染与图片引用提取在未闭合引用文本上的 O(n²) 回溯（420KB 笔记卡 7 秒+），并在笔记编辑移除图片时用同样的线性正则。

## 修复

- **未闭合的 `![alt](monica-image://x` / `[a](https://x` 重复文本让渲染和保存卡死**：`markdown.js` 的 `IMAGE_RE` / `LINK_RE` 与 `plain()` 去标记正则、`types.js` 的 `IMAGE_REF_RE` 用的是 `[^)\s]+` / `[^)]*`，能越过下一个 `![` / `[` 一路扫到串尾：每个起点都扫一遍 → O(n²)。实测 420KB 的 `![a](monica-image://x` 重复文本 `md.render` 卡 7.3 秒、`extractImageIds`（保存/同步编码每次调用）卡 7.5 秒、`[a](https://x` 重复文本 `md.render` 卡 4.5 秒。现在图片 id 与链接 URL 都排除 `[ ] )` 与空白（`[` 作为停止符把每次匹配限制在一段内），同样输入降到 1~4ms；非法图片 id 字符仍由 `safeId` 过滤（既有渲染行为不变）；`extractImageIds` 去重改用 Set（5000 个不同 id 45ms → 2ms）；popup 移除图片引用时的动态正则同样排除 `[`。

## 测试

- 扩展 9 套件 733 → 739 项全过（`vault-ops` 113 → 119：新增未闭合图片/链接引用的线性耗时断言，修前 7.3s / 4.5s / 3.2s / 7.3s 四项失败，修后 1~4ms）。
- Android 端本轮改动见 v1.17.27 条目。
- 发版产物验收与真机（MuMu 模拟器）实测见 TEST_LEDGER.md。

# PassVault v1.17.26

Android 端修复 Bitwarden JSON 导入对畸形字段过于严格（整条被丢或整个导入失败）与 otpauth TOTP URI 的 `#fragment` / 百分号编码 label 处理错误，两处都与扩展端对齐。

## 修复

- **Bitwarden JSON 导入：单个字段类型不对会丢掉整条甚至整个导入失败**：`Interop.parseBwJsonItem` 对 `login`/`card`/`identity`/`fields`/`uris` 直接取 `jsonObject`/`jsonArray`，类型不对就抛异常整条跳过（扩展端只忽略该字段、保留条目）；根级 `encrypted`/`folders`/`items` 类型不对会抛异常让整个导入失败（扩展端照常导入）。例如 `"uris": [null]`、`"login": "oops"`、`"card": "oops"`、`"fields": {}`、`"folders": {}` 在 Android 上都会丢数据。现在与扩展端一致：非对象/非数组字段按空值忽略、单条照常保留，根级畸形容器按空处理；`skipped` 口径也统一为「所有未导入条目都计数」（空 `name` 条目与扩展端一样计入 skipped）。`opt()` 对 null/对象/数组返回空串。
- **otpauth TOTP URI 的 `#fragment` 被并进密钥 / 编码的 Steam label 识别不了**：`Totp.normalizeSecret` 直接取 `?` 之后整段当查询串，`otpauth://totp/Site?secret=JBSWY3DPEHPK3PXP#frag` 的 `#frag` 字母会变成密钥一部分，算出的动态码错误（扩展端 `new URL().searchParams` 会丢弃 fragment）；label 也未做 URL 解码，`%53team%3Auser` 这类编码的 Steam 标签识别不成 steam://（扩展端 `decodeURIComponent` 后能识别）。现在查询串先截断 `#`、label 做 URL 解码（非法编码保留原文），与扩展端 `otpauthToSecret` 一致。

## 测试

- Android 单测 362 → 365 项全过：`InteropFolderTest` 新增畸形 Bitwarden JSON 容错回归（与扩展 `test/fixtures/bw-malformed.json` 同一份样本，+2 项；既有 skipped 断言按统一口径 1 → 2）、`TotpSteamTest` 新增 fragment / 百分号编码 label 与 issuer 回归（+1 项）。
- 扩展端改动见 ext-v0.4.24 条目（9 套件 733 项全过）。
- 发版产物验收与真机（MuMu 模拟器）实测见 TEST_LEDGER.md。

# PassVault ext-v0.4.24

浏览器扩展 v0.4.24：修复「清空本机数据」与进行中的同步/保存/解锁并发时数据被写回（会话与缓存复活）的竞态，并让 Bitwarden JSON 导入的畸形字段容错与 skipped 口径和 Android 端一致。

## 修复

- **同步进行中点「清空本机数据」，清空后会话与缓存又被写回**：`pv:clear-local` 不在 `withVaultWriteLock` 写锁里。慢 WebDAV 下同步/保存请求还在途时清空本地数据，请求完成后 `setSession` / `setCache` / `setBaseHashes` 又把解锁会话（含主密码）和缓存写回 storage，清空等于没清；`pv:unlock` 同样未进写锁，解锁途中清空也会被解锁结果写回。现在 `pv:clear-local` 与 `pv:unlock` 都进写锁，排队到进行中的写操作之后再执行。
- **Bitwarden JSON 导入：畸形字段容错与 skipped 口径对齐 Android 端**：`opt()` 对对象/数组值返回 `"[object Object]"`（如 `"name": {"x":1}` 会导入名为 `[object Object]` 的条目），根为数组时返回空而不是报错，`folders` 里空 id/name 仍被映射。现在非原始值按空值忽略（`name` 为对象/数组的条目计入 skipped）、根不是 JSON 对象统一报「不是有效的 Bitwarden JSON」、`folders` 只映射 id 与 name 都非空的项。

## 测试

- 扩展 9 套件 715 → 733 项全过（`vault-ops` 99 → 113：畸形 Bitwarden JSON 样本 `test/fixtures/bw-malformed.json` 与 Android 共用；`service-worker` 207 → 211：慢 WebDAV 下 `pv:sync` 与 `pv:clear-local` 并发后 storage 无会话/缓存残留）。
- Android 端本轮改动见 v1.17.26 条目。
- 发版产物验收与真机（MuMu 模拟器）实测见 TEST_LEDGER.md。

# PassVault v1.17.25

Android 端修复 Bitwarden JSON / CSV 导入残留空字段（与扩展端、KDBX 读回形态不一致）的问题，并补充跨端互操作回归测试。

## 修复

- **Bitwarden JSON / CSV 导入留下空字段**：`Interop.parseBwJsonItem` 与 `Interop.importCsv` 会把空字符串写进 `fields`（例如 `login.username` 为 null 的登录条目留下 `username: ""`，CSV 的空列留下 `url: ""` / `password: ""`），而扩展端导入会删掉空字段、KDBX 读回也会过滤空值。结果同一份导出在 Android 导入后条目指纹与扩展/再读回的 KDBX 不一致：CSV 导入后在收敛前编辑该条目再同步，会被三方合并误判成「双方都改了」而复制出多余的冲突副本。现在两端导入都清理空字段（与扩展 `importBitwardenJson` / `importCsv` 行为一致）。

## 测试

- Android 单测 357 → 362 项全过：`InteropFolderTest` 新增 JSON/CSV 导入空字段清理回归；新增 `CrossEndInteropTest`（4 项）用扩展 0.4.22 实际导出的 Bitwarden JSON / CSV / KDBX 样本验证跨端互操作与「保存-重开-再保存」幂等。
- 扩展端改动见 ext-v0.4.23 条目（9 套件 715 项全过）。
- 发版产物验收与真机（MuMu 模拟器）实测见 TEST_LEDGER.md。

# PassVault ext-v0.4.23

浏览器扩展 v0.4.23：修复 popup「备份与导入导出」自动识别 KDBX 文件失败（文件头魔数写错）与不支持 MOVE 的 WebDAV 服务器每次上传残留临时文件两处问题。

## 修复

- **popup 导入 KDBX 文件（自动识别）必然失败**：`service-worker.js` 的 `isKdbxBytes` 检查的是 `03 9F 02 00`，不是 KDBX 魔数 `03 D9 A2 9A`，真正的 `.kdbx` 文件会被当成 `.pvault` 去解密，报「不是 passvault 文件（缺少 PVLT 标识）」。现在按 KDBX 魔数识别（与 `webdav.js` 的 `isKdbx` 一致），popup 与设置页都能导入 KDBX。
- **不支持 MOVE 的 WebDAV 服务器每次上传残留临时文件**：`putKdbx` 在 MOVE 失败回退直接 PUT（或读不到校验值改走条件 PUT）成功后没有删除 `passvault.kdbx.upload-*` 临时文件，会在网盘目录里不断堆积。现在两条直接 PUT 路径成功后都清理临时文件（与 Android 端 WebDavClient 一致）。

## 测试

- 扩展 9 套件 712 → 715 项全过（`service-worker` 新增 KDBX 自动识别导入回归；`webdav` 新增 MOVE 不可用回退 PUT 后无残留临时文件断言）。
- Android 端本轮改动见 v1.17.25 条目。
- 发版产物验收与真机（MuMu 模拟器）实测见 TEST_LEDGER.md。

# PassVault v1.17.24

Android 端修复「清空数据」后在途 Bitwarden 请求仍把凭据写回已清空 Prefs 的问题（复用 1.17.23 的退出代次机制）。

## 修复

- **清空数据后在途 Bitwarden 请求把 refresh token / userKey 写回**：`wipeLocal()`（设置 → 安全 → 清空数据）只推进了 `stateGeneration` 并清空 Prefs / Keystore，没有作废在途的 Bitwarden 请求；1.17.23 新增的 `bwSessionEpoch` 只在 `bwLogout` 递增。清空数据时若有进行中的登录 / 重新拉取 / 推送，完成后 `applyBwResult` 仍会把轮换后的 refresh token 与 userKey 写回 Prefs（锁库失效分支保留 token 的逻辑），在已清空的本机留下 Bitwarden 会话材料。现在 `wipeLocal()` 与 `bwLogout()` 一样递增 `bwSessionEpoch`，在途请求完成后直接丢弃，不写 Prefs、不合并、不挂回 2FA 暂存。

## 测试

- Android 单测 357 项全过（`AppSyncTest` 的 `bwSessionMayBeWritten` 用例覆盖代次判定；wipeLocal 只是推进代次）。
- 扩展端本轮无改动（0.4.22，9 套件 712 项全过）。
- 真机（MuMu 模拟器）实测安装 1.17.24 正式包并验证。

# PassVault v1.17.23

Android 端修复 Bitwarden 退出登录的竞态：在途的拉取 / 登录 / 推送请求完成后不会再把会话写回或合并条目；退出时清零两步验证暂存的主密钥。

## 修复

- **退出 Bitwarden 登录后在途请求把会话写回**：点「退出 Bitwarden 登录」时只清除了本地会话，正在进行的 `bwPullAgain` / `bwLogin` / `bwSubmitTwoFactor` / `bwPushChanges` 完成后仍会写回 refresh token / userKey 并合并条目，设置页又变回已登录状态（退出后还会继续把条目推到 Bitwarden 账户）。现新增 Bitwarden 退出代次 `bwSessionEpoch`（`bwLogout` 递增，纯函数 `bwSessionMayBeWritten` 判定）：在途请求完成后若代次已变，不再写回 refresh token / userKey / 账号，也不合并拉取结果；推送各步中止并回报「已退出 Bitwarden，推送结果未写回本地」；两步验证待验证状态在退出后不再被挂回（不会留下可提交的 `pendingTwoFactor`）。`bwSubmitTwoFactor` 成功时只清空自己捕获的那份 `pendingTwoFactor`，避免把退出后重新登录产生的新状态清掉。
- **退出登录未清零两步验证暂存的主密钥**：`bwLogout` 直接把 `BwLogin.pendingTwoFactor` 置空，没有像 `lock()` 那样先 `masterKey.fill(0)`；现补上清零，并清掉待补推标记 `bwPushPending`。

## 测试

- Android 单测 356 → 357 项全过（新增 `AppSyncTest`：`bwSessionMayBeWritten` 同代次允许、退出后代次递增则拒绝）。
- 扩展端本轮无改动（0.4.22，9 套件 712 项全过）。
- 真机（MuMu 模拟器）实测安装 1.17.23 正式包并验证。

# PassVault v1.17.22

Android 端两处小修复：笔记任务行 `- [ ]` 的完成状态不再被正文里的 `[x]` 误判；笔记只有附件没有正文时不再误显示「此条目暂无内容」。

## 修复

- **任务行完成状态被正文 `[x]` 误判**：`Md.build` 原来用 `trimmed.contains("[x]", true)` 判断任务是否完成，正文里出现 `[x]`（如 `- [ ] 看 [x] 文件`）会被渲染成已勾选 ☑。现在只看行首复选框标记 `[-*] [ ] / [x] / [X]`（与浏览器扩展 `markdown.js` 的 `task[1].toLowerCase() === 'x'` 一致）。
- **笔记只有附件时误显示「此条目暂无内容」**：`DetailScreen` 空状态判断原来只排除了 TOTP 与笔记正文，笔记有附件但正文为空时上方已渲染附件列表，下面仍出现「此条目暂无内容」。现在把附件非空也排除。

## 测试

- Android 单测 355 → 356 项全过（新增 `MarkdownTest`：`- [ ] 看 [x] 文件` 渲染为 ☐、`- [x]` / `- [X]` 渲染为 ☑）。
- 扩展端本轮改动见 ext-v0.4.22 条目（9 套件 712 项全过）。
- 真机（MuMu 模拟器）实测安装 1.17.22 正式包并验证。

# PassVault ext-v0.4.22

浏览器扩展 v0.4.22：修复平板布局检测内联脚本被 MV3 CSP 阻止（0.4.21 平板优化实际从未生效）与非触屏桌面被误判为平板两处问题；编辑页已选标签 chips 可直接点击打开「关联标签」面板；保存 / 改主密码上传后复用校验响应头元数据，进一步减少一次 PROPFIND。

## 修复

- **平板布局检测被 CSP 阻止（0.4.21 平板优化实际未生效）**：0.4.21 在 `popup.html` 头部用内联 `<script>` 检测 `screen` 并给 `<html>` 加 `tablet` 类，但 MV3 扩展页 CSP（`script-src 'self'`）禁止内联脚本，脚本被浏览器直接拦截，`html.tablet` 永远不会加，440×600 平板 popup 与放大控件从未生效。现将检测移到外部脚本 `popup/tablet.js`（`build.mjs` 加入静态文件列表），`popup.html` 改为 `<script src="tablet.js"></script>`。
- **非触屏桌面误触发平板布局**：原判定只看屏幕短边 ≥ 600px，1080p 无触屏桌面也会被套上 440×600 平板布局。现在要求 `navigator.maxTouchPoints > 0` 且屏幕短边 ≥ 600px 才启用（手机 / 平板触屏生效，普通桌面保持 360×580）。
- **编辑页已选标签 chips 可直接点开标签面板**：点已选 chips 即打开「关联标签」底部面板（对齐 Android 1.17.21 行为），不再只能点右侧「选择标签 / 编辑」按钮。

## 优化

- **上传后元数据复用**：`putKdbx` 返回 `{ etag, lastModified }`（来自回读校验 GET 响应头，拿不到才 PROPFIND），改主密码（`changePasswordInner`）与保存登录 / 编辑保存都直接复用，省掉一次 PROPFIND。
- **「目录已存在」缓存失效重试**：`createOnly` 首次上传遇到 404/409 时清掉目录缓存、重新 `MKCOL` 后重试一次（目录被外部删除的场景）。

## 测试

- 扩展端 `browser-e2e` 71 → 74 项（新增：CDP 注入 `maxTouchPoints = 0` 模拟 1920×1080 非触屏桌面 → 不启用平板、保持 360×580；触屏 + 800×1280 → 启用平板 440×600；点击已选 chips 重新打开面板 + 点遮罩关闭），9 套件共 712 项全部通过（fields 80、vault-ops 99、favicon 35、update 32、kdbx-roundtrip 55、webdav 50、edge-cases 82、service-worker 205、browser-e2e 74）。

# PassVault ext-v0.4.21

浏览器扩展 v0.4.21：编辑页改为与 Android 1.17.21 一致的「关联标签」底部选择面板；保存密码链路提速（省一次重复解密、回读校验只读文件头、备份与上传并行、复用校验响应头元数据、缓存已确认目录）；扩展图标换成 APK 当前的「湖青 · 密码卡片」图标；平板端 popup 与设置页显示优化。

## 新增 / 优化

- **编辑页「关联标签」底部面板（对齐 Android TagPickerSheet）**：编辑页原来的「标签（逗号分隔）」输入框改为标签区——已选标签以 chips 展示，点「选择标签 / 编辑」按钮弹出底部「关联标签」面板：列出全库未删除条目的已有标签（含笔记等所有类型，中文排序），点击即可选中 / 取消；右上「添加」展开新标签输入（支持逗号 / 分号 / 冒号中英文分隔一次输入多个，自动清洗控制字符、trim、去重并自动选中），空输入提示「请输入标签名」；底部「保存」回写编辑页，再随条目一起保存。面板逻辑与 Android `TagOrder.parseInput` 清洗规则一致；后台新增 `pv:tags` 消息返回全库标签。
- **保存密码等待很久的修复**：保存登录 / 编辑保存每次都要「下载远端 KDBX → 解密 → 三方合并 → 重新加密 → 备份 COPY → 上传临时文件 → PROPFIND 复核 → MOVE → 回读校验 → 再 PROPFIND」，串行 8 个请求且其中 3 次全量传输、2 次 Argon2 解密（Android 端写入的 KDBX 用 Argon2d 32MiB×8 参数，浏览器里每次解密要 1–3 秒）。本次优化：① `decode` 时顺手收集条目二进制，随后的 `encode` 直接复用（`offscreen` 缓存最近一次 decode），不再为收集二进制把 baseKdbx 再解密一遍（省一次 Argon2，Android 写入的库最明显）；② 上传后校验 `verifyUploaded` 只流式读取文件头 64 字节并立即取消下载（原来每次保存都回读整个 KDBX）；③ 服务端备份 `COPY` 与上传临时文件 `PUT` 并行（省一个往返）；④ 复用校验 GET 响应头的 ETag / Last-Modified 作为上传后的元数据，拿不到才回退 PROPFIND（省一次 PROPFIND）；⑤ 已确认存在的同步目录缓存起来，后续保存不再重复 MKCOL（目录被外部删除时 404/409 会清缓存重试一次）。网络往返 8 → 约 5 次、全量传输 3 → 2 次、Argon2 解密 2 → 1 次。编辑页保存按钮等待期间显示「保存中…」。
- **扩展图标与 APK 一致**：`icons/icon-16/32/48/128.png` 换成 APK 默认图标「湖青 · 密码卡片」（青色渐变背景 + 两张斜叠卡片 + 头像圆 / 账号行 / 密码点，取自 Android `ic_launcher_bg_cards` + `ic_launcher_fg_cards` 矢量，按桌面遮罩中心 72×72 可视区渲染，与手机桌面观感一致）。
- **平板端显示优化**：屏幕短边 ≥ 600px 时（`html.tablet`，由 popup 头部脚本检测 `screen`）popup 从 360×580 加宽到 440×600，列表图标 / 标题 / 分类 chips / 底部导航 / 设置项 / 标签选项等触控目标放大；设置页（options）在 ≥ 760px 宽屏下页面加宽居中到 720px，卡片、输入框、按钮与字号放大。

## 测试

- 扩展端 `kdbx-roundtrip` 53 → 55 项（decode 第 3 参数收集二进制、encode 传预收集二进制时不再解密 baseKdbx 也能保留二进制），`webdav` 44 → 50 项（上传校验返回 ETag/Last-Modified、已确认目录不再重复 MKCOL、保留 COPY/PUT/MOVE 流程、`readPrefix` 只读文件头），`service-worker` 199 → 205 项（`pv:tags` 含密码与笔记标签、去重、中文排序、已删除条目标签不出现），`browser-e2e` 70 → 71 项（编辑页打开「关联标签」面板 → 添加「e2e, 测试」按分隔符拆分并自动选中 → 保存回写 chips → 保存条目），9 套件共 709 项全部通过（fields 80、vault-ops 99、favicon 35、update 32、kdbx-roundtrip 55、webdav 50、edge-cases 82、service-worker 205、browser-e2e 71）。
- Android 端本轮无改动（1.17.21），单元测试 355 项全过。

# PassVault ext-v0.4.20

浏览器扩展 v0.4.20：修复改主密码后笔记图片/附件二进制全部丢失（并立即上传覆盖远端）、内置敏感字段覆盖同名自定义字段两处数据丢失问题。

## 修复

- **修改主密码后笔记图片/附件丢失**：`changePasswordInner` 用新密码重编码 KDBX 时，`baseKdbx`（本地缓存的 KDBX 或刚从 WebDAV 下载的远端文件）仍是旧密码加密的；`kdbx.encode` 里的 `collectBinaries(baseKdbx, password)` 拿新密码去解旧库必然失败，异常被 `try/catch` 吞掉后 `sourceBinaries = null`，新 KDBX 里所有笔记图片/附件二进制全部丢失，随后立即 `PUT` 上传覆盖远端，Android 等其他设备同步后图片/附件也一起消失。现在 `kdbx.encode` 增加第 5 个参数 `basePassword`（缺省沿用 `password`），`offscreen` 的 `offscreen:encode-kdbx` 与 `service-worker` 的 `encodeKdbx` 透传，改主密码时传入旧密码解 `baseKdbx` 收集二进制；新 KDBX 仍用新密码加密，已有图片/附件原样保留。
- **内置敏感字段覆盖同名自定义字段**：`addEntry` 写 card / bank / identity 的内置敏感字段（`cardNumber` / `cvv` / `pin` / `accountNumber` / `documentNumber`）时直接 `entry.fields.set(key, ProtectedValue)`，如果条目 `entries` 里本来就有同名的自定义字段（循环里已按该名字写入 KDBX），会被静默覆盖丢失。现在对齐 Android 端 `putField`：内置字段与已有 KDBX 字段重名时加后缀写入（如 `cvv (2)`），并在 customData `PV_Protected_cvv` 记录实际键名；同名自定义字段保留在 `cvv` 字段里，解码后 `fields.cvv` 仍是内置值、`entries` 里的自定义 `cvv` 完整还原，两端读写一致。

## 测试

- 扩展端 `kdbx-roundtrip` 套件 45 → 53 项（新增：card 条目内置敏感字段与同名自定义字段 `cvv` 冲突时两者都保留、`PV_Protected_cvv` 映射到 `cvv (2)`、第三方视角字段内容正确、`encode` 第 5 参数传旧密码后新密码 KDBX 保留旧库图片二进制），`service-worker` 套件 187 → 199 项（新增 [15] 改主密码端到端：新建带图片笔记 → `pv:change-password` → 远端 KDBX 可用新密码解码且保留图片二进制 → 新密码重新从远端解锁并读回二进制 → 改回原主密码后二进制仍在），9 套件共 694 项全部通过（fields 80、vault-ops 99、favicon 35、update 32、kdbx-roundtrip 53、webdav 44、edge-cases 82、service-worker 199、browser-e2e 70）。
- Android 端本轮无改动（1.17.21），单元测试 355 项全过。

# PassVault v1.17.21

Android 端两项体验优化：编辑页标签改为「关联标签」底部面板（点选已有标签 / 添加新标签），平板与宽屏布局优化（左侧竖向导航栏 + 内容居中限宽 + 底部弹层限宽）。

## 新增 / 优化

- **标签选择面板（照「账号本子」）**：编辑页原来的「标签（逗号分隔）」输入框改为标签区——已选标签以 chips 展示，点 chips 或「选择标签 / 编辑」按钮弹出底部「关联标签」面板：面板列出全库已有标签（按用户自定义标签顺序，选中浅色高亮），点击即可选中 / 取消；右上「添加」展开新标签输入（支持一次输入多个，用逗号 / 分号 / 冒号分隔，自动清洗控制字符、trim、去重并选中），新标签立即出现在面板里；底部「保存」回写编辑页，再随条目一起保存。输入清洗逻辑抽成 `TagOrder.parseInput` 并补单测。
- **平板 / 宽屏体验**：屏幕宽度 ≥ 600dp（平板、折叠屏展开、横屏）时主导航从底部改为左侧竖向导航栏（品牌标记 + 密码 / 笔记 / 设置竖排，选中高亮），内容区居中限宽 820dp，列表、搜索、字母索引不再被拉满整屏；设置页根菜单与二级页居中限宽 760dp；编辑页表单居中限宽 720dp；详情底部弹层限宽 640dp、密码生成器与关联标签弹层限宽 560dp，宽屏上不再横向拉满。窄屏手机布局保持不变。

## 测试

- Android 单元测试 354 → 355 项全过（`TagOrderTest` 新增 `parseInput` 拆分逗号/分号/冒号、去重、去控制字符、空白输入用例）。
- MuMu 模拟器实测：编辑页标签区显示「未添加标签 / 选择标签」→ 打开「关联标签」面板（标题、右上添加、保存）→ 添加「工作」→ 一次添加「游戏,银行」→ 取消选中「游戏」→ 保存后编辑页只显示「工作」「银行」；新建第二条目打开面板能看到已有「工作」「银行」并点选成功；保存条目后主页标签筛选行出现「工作」「银行」。横屏（800dp 宽）与大平板（1280dp 宽）实测：左侧竖向导航栏出现、底部导航隐藏、列表 / 设置内容居中限宽（820dp / 760dp）、详情弹层 640dp 居中；恢复竖屏后手机布局不变；全程无 FATAL。

# PassVault ext-v0.4.19

浏览器扩展 v0.4.19：WebDAV 客户端对齐 Android 端 `WebDavClient`——PROPFIND 解析支持 XML 实体与按 href 识别目标文件、ETag/Last-Modified 比较归一化、有校验值但读不到时不再无条件 MOVE、无校验值服务器替换前按内容摘要复核、回滚只用本次刚做的备份。

## 修复

- **PROPFIND 的 ETag 解析误报 412**：`parseMultistatusMeta` 只取第一个 `<response>` 且只解码 `&amp; &lt; &gt;`，也不看 `propstat` 状态：① Nextcloud / sabre 风格把 getetag 里的引号写成 `&quot;` 时解析出 `&quot;v1&quot;`，与 GET 头的 `"v1"` 比较不等；② 服务器忽略 `Depth:0` 返回整个目录列表时拿到的是目录（或别的文件）的 ETag。两种都会导致上传时误判「文件已被其他设备更新（412）」而同步失败。现在按 href（含绝对地址、URL 编码）认出请求的那个文件、只认 200 的 propstat、解码 XML 实体（含 `&quot;`/`&apos;`/数字实体，单遍替换避免双重解码）、拒绝带 DOCTYPE 的响应；认不出目标时返回 null（宁可不校验也不拿别人的 ETag）；`metaOf` 在响应体取不到时用响应头兜底。
- **ETag / Last-Modified 写法差异误报 412**：`sameEtag` 只做原文比较，GET 头带引号而 PROPFIND 返回裸值（或反之，坚果云等）时判定不一致；Last-Modified 同样只做原文比较。现在 `sameEtag` 忽略带引号/裸写差异，`Last-Modified` 按 HTTP 日期解析到秒比较（`sameHttpDate`）；`strongEtag` 忽略大小写 `W/` 前缀并拒绝 `*`、带空格等非法值（对齐 Android `strongEtag`/`sameEtag`/`sameHttpDate`）。
- **有校验值但读不到时无条件覆盖**：下载时拿到了 ETag / Last-Modified，上传前 PROPFIND 读不到对应值（网关劫持、临时失败）时旧逻辑会直接 MOVE 覆盖正式文件；现在改为 fail-safe：放弃 MOVE，改走带条件头的直接 PUT 让服务器判定（对齐 Android `skipMove`）。
- **无校验值服务器缺少内容复核（123 云盘这类 GET 跳 CDN 的服务器）**：`getKdbx` 现在返回内容 `sha256`，`putKdbx` 支持 `expectedSha256`：没有任何条件头可用时，替换前重新读取正式文件比较摘要，内容变了抛 412 不覆盖（读不到时不拦着上传）；有校验值但读不到时也先复核再走条件 PUT；`service-worker` 两处上传（保存同步 / 改密码）都传入下载时的摘要。
- **回滚可能拿旧备份覆盖远端**：上传后回读校验失败时，旧逻辑无论本次 `COPY .bak` 是否成功都会执行恢复——备份失败而远端残留旧 `.bak` 时会把很旧的备份覆盖回去；现在只在本次备份确实成功时才允许回滚，`restoreFromBackup` 改为直接 `COPY .bak → passvault.kdbx`（MOVE 不可用的服务器也能回滚）；上传失败时统一清理临时文件。
- **响应大小限制提前拒绝**：`readBody` 先检查 `Content-Length`，超限不再把响应体读进内存。

## 测试

- 扩展端 `webdav` 套件 22 → 44 项（新增单元：`&quot;` 实体解码、多 response 按 href 选目标、找不到目标返回 null、404 propstat 空属性不取、DOCTYPE 拒绝、`strongEtag` 弱 ETag/非法值、`sameEtag` 引号归一化、`sameHttpDate` 日期比较、`sha256Hex` 标准值；新增 4 组 mock 服务器端到端场景：`DAV_PROPFIND_ENTITY`、`DAV_PROPFIND_LIST_ALL`、`DAV_BARE_GET_ETAG`、`DAV_NO_VALIDATORS` 内容复核 412 与通过），9 套件共 674 项全部通过（fields 80、vault-ops 99、favicon 35、update 32、kdbx-roundtrip 45、webdav 44、edge-cases 82、service-worker 187、browser-e2e 70）。
- `tools/dav_mock_server.py` 新增 `DAV_PROPFIND_ENTITY` / `DAV_PROPFIND_LIST_ALL` / `DAV_BARE_GET_ETAG` 环境变量开关，模拟上述网盘差异（默认行为不变）。
- Android 端本轮无改动（1.17.20），单元测试 354 项全过。

# PassVault ext-v0.4.18

浏览器扩展 v0.4.18：安全体检 `isWeak` 的字符类别判定改用 Unicode 类别，与 Android 端 `SecurityAudit` 对齐（中文等非 ASCII 字母不再被误算成「符号」类）；重复密码分组跳过纯空白密码。

## 修复

- **含中文的短密码两端体检结论相反**：`audit.js` 的 `isWeak` 用 ASCII 正则 `/[a-z]/`、`/[A-Z]/`、`/[0-9]/`、`/[^A-Za-z0-9]/` 统计字符类别，中文等非 ASCII 字母被算进「符号」类，导致「密码密码密码ab」（8 位，Android 端 `Char.isLetterOrDigit` 视汉字为字母 → 只有 1 类 → 弱密码）在扩展端算出 2 类被判为不弱；Android 端（`SecurityAudit.kt`）才是基准。现在改用 Unicode 属性转义 `/\p{Ll}/u`、`/\p{Lu}/u`、`/\p{Nd}/u`、`/[^\p{L}\p{Nd}]/u`，与 Android `Char.isLowerCase / isUpperCase / isDigit / !isLetterOrDigit` 的字符分类一致（如「密码密码密码ab」「密码密码密码AB」判弱，「密码密码ab12」不弱）。
- **纯空白密码被当作重复密码分组**：Android 端 `isNullOrBlank()` 跳过空白密码，扩展端 `if (!pw)` 只跳过空串，两条密码都是空格时会被算成一组重复密码；现在按 `trim() === ''` 跳过，与 Android 对齐。

## 测试

- 扩展端 `edge-cases` 套件 78 → 82 项（新增：中文+小写 / 中文+大写 8 位判弱、中文+小写+数字不弱、纯空白密码不进重复分组），9 套件共 652 项全部通过（fields 80、vault-ops 99、favicon 35、update 32、kdbx-roundtrip 45、webdav 22、edge-cases 82、service-worker 187、browser-e2e 70）。
- Android 端本轮无改动（1.17.20），单元测试 354 项全过。

# PassVault v1.17.20

Android 端修复设置 → 同步与自动锁定里服务器地址为空或非法时，点「测试连接 / 立即同步 / 保存同步库密码 / 从 WebDAV 导入」仍会继续执行的问题：空地址点「测试连接」会先把已保存的 WebDAV 地址清成空串，再用空 URL 抛出英文异常；地址改错时则用旧配置跑出误导结果。

## 修复

- **WebDAV 地址校验失败后未中止后续操作**：`SettingsScreen` 的 `saveDav()` 在地址为空或不符合 `UrlPolicy` 时只弹 toast 就返回，但四个入口的 `onClick` 没有检查结果——地址为空时 `Prefs.setDav` 会把已保存的 WebDAV 地址写成空串（悄悄清掉同步配置），随后「测试连接」用空 URL 构造请求抛 `IllegalArgumentException`（英文报错覆盖掉中文提示）；地址改错时则用旧配置测试得到「连接成功 ✓」误导用户。现在 `saveDav()` 返回 `Boolean`，校验失败（含地址为空）时不写 Prefs 并让调用方直接中止；「测试连接」按钮在地址为空时禁用（与「立即同步」「从 WebDAV 导入」一致）。

## 测试

- Android 单元测试 353 → 354 项全过（`UrlPolicyTest` 新增：空串与纯空白地址返回「请填写服务器地址」）。
- MuMu 模拟器实测（本地构建 1.17.20）：空地址时「保存同步库密码 / 测试连接 / 立即同步 / 从 WebDAV 导入」按钮均为禁用态；填合法地址 `http://127.0.0.1:8080` 点「测试连接」「立即同步」日志正常记录 PROPFIND 与开始同步；改成非法地址 `dav.example.com` 后点「测试连接」「立即同步」日志无任何新增请求（修复前会用旧地址继续发起）；清空地址点「测试连接」后强制重启并重新解锁，服务器地址仍保留 `http://127.0.0.1:8080`（修复前会被清空）；全程无 FATAL。

# PassVault v1.17.19

Android 端修复 TOTP 解析带空格 label / issuer 或大写参数名的 otpauth:// URI 时生成错误验证码的问题；浏览器扩展同步发布 v0.4.17（otpauth 参数名大小写不敏感）。

## 修复

- **带空格 label / issuer 的 otpauth 链接生成错误验证码**：`Totp.normalizeSecret` 用 `java.net.URI(t)` 解析 `otpauth://` 链接，label 或 issuer 里含空格（如 `otpauth://totp/My Site:alice?secret=...`、`issuer=My Issuer`）时 URI 构造抛异常，catch 分支把整串 URI 原样返回，`base32Decode` 把 URI 里的字母当成 Base32 密钥解出一串垃圾码（不报错）。现在改为手动解析 query：参数名大小写不敏感（`SECRET=` 也认）、`URLDecoder` 解码值并去掉密钥里的空白，Steam 判定（`issuer=Steam` 或 label 含 Steam）保持不变。
- **扩展端对齐**：`totp.js` 的 `otpauthToSecret` 改为大小写不敏感读取 `secret` / `issuer` 参数（之前 `?SECRET=` 会返回空串显示无效密钥）。

## 测试

- Android 单元测试 352 → 353 项全过（`TotpSteamTest` 新增：label 带空格、issuer 带空格、大写 `SECRET=`、URL 编码空白密钥、Steam label 判定）。
- 扩展端 `vault-ops` 97 → 99 项（新增 `SECRET=` 大小写、label 带空格两条断言），9 套件共 648 项全部通过。

# PassVault ext-v0.4.17

浏览器扩展 v0.4.17：otpauth:// URI 参数名大小写不敏感（`?SECRET=` / `?Issuer=` 也能识别），与 Android 端 TOTP 解析对齐。

## 修复

- **大写参数名的 otpauth 链接被当成无效密钥**：`totp.js` 的 `otpauthToSecret` 用 `url.searchParams.get('secret')` 区分大小写读取参数，`otpauth://totp/alice?SECRET=...` 会返回空串、动态码显示无效。现在遍历参数名转小写匹配 `secret` / `issuer`，与 `interop.js` 及 Android 端一致。

## 测试

- 扩展端 `vault-ops` 套件 97 → 99 项（新增 `SECRET=` 大小写、label 带空格两条断言），9 套件共 648 项全部通过（fields 80、vault-ops 99、favicon 35、update 32、kdbx-roundtrip 45、webdav 22、edge-cases 78、service-worker 187、browser-e2e 70）。
- Android 端同步修复 TOTP 带空格 otpauth URI（v1.17.19，单元测试 353 项全过）。

# PassVault ext-v0.4.16

浏览器扩展 v0.4.16：锁定 / 清空本机数据 / 切换 tab / 保存或删除条目后清理笔记图片与附件的内存缓存（`state.binaries`），锁定后不再残留明文二进制。

## 修复

- **锁定后笔记二进制缓存残留在内存**：`popup.js` 锁定（`btn-lock` 与 `render()` 锁定分支）和「清空本机数据」时清掉了 `state.detail` / `state.edit` / `state.list`，但 `state.binaries`（笔记图片 / 附件明文 base64，按条目 id 缓存）没有清，与 Android 端锁定清 `NoteImages.clearMemory()` 不一致。现在锁定、清空本机数据、切换 tab 时清空 `state.binaries`，保存编辑后清掉该条目的旧缓存（避免已移除的图片继续显示旧数据）、删除条目后清掉对应缓存。

## 测试

- 扩展端 `browser-e2e` 套件 69 → 70 项（新增：带图笔记详情加载图片后锁定 → 重新解锁 → 重新打开该笔记，图片仍从 KDBX 正常加载），9 套件共 646 项全部通过（fields 80、vault-ops 97、favicon 35、update 32、kdbx-roundtrip 45、webdav 22、edge-cases 78、service-worker 187、browser-e2e 70）。
- Android 端本轮无改动（1.17.18），单元测试 352 项全过。

# PassVault v1.17.18

Android 端修复笔记页「筛选分类」弹窗里「全部」计数包含密码条目的问题（列表只显示笔记类型，计数却把所有未删除条目都算进去）。

## 修复

- **笔记筛选「全部」计数偏大**：`HomeScreen.kt` 的 `NotesTab` 筛选弹窗用 `!it.deleted && (cat == "all" || it.type == cat)` 统计，`cat == "all"` 时把所有未删除条目（密码 / 银行卡 / 银行账户 / 证件等非笔记类型）都算进去，而 `NoteGrid` 的「全部」只列 `NOTES_TYPES`（面板 / VPS / 域名 / 证书 / 笔记 / 自定义），数字与网格实际条目数不符。现在抽出 `noteCategoryCount(items, cat)`：`all` 只统计笔记类型，其余按类型统计，与列表过滤保持一致。

## 测试

- Android 单元测试 350 → 352 项全过（新增 `NoteCategoryCountTest`：`all` 只数笔记类型并排除回收站条目；各笔记分类按类型计数）。

# PassVault ext-v0.4.15

浏览器扩展 v0.4.15：修复注册/改密页的「确认密码 / 新密码」框被自动填充或手动填充进已存登录密码的问题，与 Android 端 passwordRole 行为对齐（new / confirm 不参与已存密码填充）。

## 修复

- **确认密码 / 新密码框被填入已存登录密码**：`content.js` 的 `onFieldFocus` 自动填充（唯一精确匹配 + 用户手势）与 `fillFromItem`（popup「填充当前页」/浮层点选条目）只按 DOM 顺序取密码框，没有区分 `fields.passwordRole` 的 `new` / `confirm` 角色：真实点击注册页的确认密码框会同时把账号和已存登录密码填进去，改密页聚焦新密码 / 确认密码框同理（与 Android 端「CONFIRM 不参与已存密码填充」不一致）。现在新增 `pickFillPassword`：已存密码只填 `password` / `current` 角色的密码框，自动填充也只在聚焦 `password` / `current` 密码框或账号框时触发；新密码强度浮层的「生成强密码」同步填确认密码框保持不变。

## 测试

- 扩展端 `browser-e2e` 套件 66 → 69 项（新增：真实点击注册页确认密码框不自动填充、点击新密码框不自动填充、改密页当前密码框自动填充而新密码 / 确认密码框不填），9 套件共 645 项全部通过（fields 80、vault-ops 97、favicon 35、update 32、kdbx-roundtrip 45、webdav 22、edge-cases 78、service-worker 187、browser-e2e 69）。
- Android 端本轮无改动（1.17.17），单元测试 350 项全过。

# PassVault ext-v0.4.14

浏览器扩展 v0.4.14：修复本地未同步修改（离线保存的条目）在恢复在线后被 `save-login` 或无变化操作覆盖丢失的问题，以及离线时保存登录失败却谎报「已保存到本地缓存」。

## 修复

- **离线保存的条目在恢复在线后保存登录时丢失**：`saveLoginInner` 的 WebDAV 分支直接基于远端 KDBX 应用登录修改（`baseVault || session.vault`），没有像 `mutateVault` / `syncNow` 那样先做三方合并；离线保存到本地缓存的条目在恢复在线后触发一次「保存登录」就会被远端内容覆盖并丢失。现在先 `mergeVaults(session.vault, baseVault, base)` 再应用登录，合并结果与远端不同时也会上传（避免「登录未变化」时丢弃本地未同步修改）。
- **无变化操作（changed=false）丢失本地未同步修改**：`mutateVaultInner` 的 `changed` 只看本次操作是否修改，合并后的本地未同步修改不会触发上传，随后 `uploadVaultWithRetry` 用远端字节刷新缓存并把远端版本写回会话，离线保存的条目在下次同步时被当作「未改动的本地内容」跟随删除。现在合并结果与远端有差异即上传；`uploadVaultWithRetry` 未变化分支返回合并后的 vault。
- **离线时保存登录失败却返回成功**：`uploadVaultWithRetry` 的离线分支忽略 `buildVault(null)` 的 `error`，`saveLoginInner` 看到带 `vault` 的失败结果仍走「已保存到本地缓存」返回 `ok:true`（例如同 origin 同账号多条条目 ambiguous 时离线保存登录谎报成功、实际未保存）。现在离线构建出错直接返回错误。

## 测试

- 扩展端 `service-worker` 套件 175 → 187 项（新增 `[4f]` 离线保存 → 恢复在线后 `save-login` / 无变化操作均保留本地未同步修改并上传；`[4g]` 离线 ambiguous 返回失败），9 套件共 642 项全部通过（fields 80、vault-ops 97、favicon 35、update 32、kdbx-roundtrip 45、webdav 22、edge-cases 78、service-worker 187、browser-e2e 66）。

# PassVault v1.17.17

Android 端补齐「确认密码」字段识别（重复密码 / retype / reenter / again / password2 等写法），避免自动填充把已存登录密码填进注册或改密页的确认密码框。浏览器扩展同步发布 v0.4.13。

## 修复

- **确认密码框被当成普通密码框**：`AutofillParser.passwordRole` 只识别 `confirm`/`repeat`/`确认`/`再次输入`，遇到中文「重复密码」「请再次输入密码」或英文 `retype_password`、`password_again`、`password2` 等常见写法会返回普通 `PASSWORD` 角色，被收进 `passwordIds`，自动填充时把已存登录密码填进注册/改密页的确认密码框。现在补充这些确认密码关键词，统一归为 `CONFIRM`（不再参与已存密码填充，与扩展端同步修复）。

## 测试

- Android 单元测试 350 项全过（`BrowserLoginTest` 新增 `重复密码`、`请再次输入密码`、`retype_password`、`password_again`、`password2` 均识别为 `CONFIRM` 断言）。
- 扩展端 `fields` 75 → 80 项（9 套件共 630 项全过），与 Android 端同步修复。

# PassVault ext-v0.4.13

浏览器扩展 v0.4.13：补齐「确认密码」字段识别（重复密码 / retype / reenter / again / password2 等写法），避免把已存登录密码填进注册或改密页的确认密码框。Android 端同步发布 v1.17.17。

## 修复

- **确认密码框被当成普通密码框**：`fields.passwordRole` 只识别 `confirm`/`repeat`/`确认`/`再次输入`，遇到中文「重复密码」「请再次输入密码」或英文 `retype_password`、`password_again`、`password2` 等常见写法会返回普通 `password` 角色，自动填充时把已存登录密码填进注册/改密页的确认密码框。现在补充这些确认密码关键词，统一归为 `confirm`（与 Android 端同步修复）。

## 测试

- 扩展单测：`npm test`（fields 80、vault-ops 97、favicon 35、update 32、kdbx-roundtrip 45、webdav 22、edge-cases 78、service-worker 175 项）；`node test/browser-e2e.mjs` 66 项；`npm run test:auto` 9 个套件共 630 项全部通过。
- fields 新增 5 项：`重复密码`、`请再次输入密码`、`retype_password`、`password_again`、`password2` 均识别为 confirm。

# PassVault v1.17.16

Android 端修复 TOTP 的两个问题：动态码生成不解析 otpauth:// URI（粘贴 otpauth 链接保存后显示错误验证码），以及导出/推送 Steam 令牌时被包成错误的 otpauth URI。

## 修复

- **otpauth:// URI 直接保存后生成错误验证码**：编辑页粘贴 `otpauth://totp/...?secret=XXX` 保存后，`Totp.code` 直接把整串 URI 当 Base32 解码（`otpauth`/`secret` 等字母都在 Base32 字母表内），生成看似正常却错误的动态码，直到重启解锁/KDBX 读回才恢复。现在 `Totp.normalizeSecret` 统一归一化 otpauth URI、steam:// 前缀与带空格密钥，`Totp.code` 开头先归一化（与扩展端 `totp.code` 一致）；`KdbxVault.otpauthToSecret` 改为委托同一实现，消除重复逻辑。
- **Steam 令牌导出/推送被包成 otpauth URI**：`KdbxVault.totpToOtpauth` 只对 `otpauth://` 原样返回，对 `steam://XXX` 会生成 `otpauth://totp/title?secret=STEAM://XXX`，导致导出的 Bitwarden JSON/CSV 与推送给 Bitwarden 的 Steam 令牌格式错误（扩展端 `totp.toOtpauth` 对 steam 原样保留）。现在 `steam://` 同样原样返回。

## 测试

- Android 单元测试 350 项全过（`TotpSteamTest` 新增 otpauth URI 归一化断言：普通/Steam/中文标签/无 secret 返回 null；`KdbxVaultTest` 新增 `totpToOtpauth("steam://...")` 原样保留断言）。
- 扩展端 9 套件 625 项基线全过（扩展端 `totp.code`/`totp.toOtpauth` 行为本来就正确，无需改动）。

# PassVault v1.17.15

Android 端修复 Bitwarden 数据互通的两处问题：明文 JSON 自定义字段用错字段名（`key` 而非官方 `name`）导致导入/导出丢字段，以及从 Bitwarden API 拉取银行卡/证件条目时丢失备注。浏览器扩展同步发布 v0.4.12。

## 修复

- **Bitwarden 明文 JSON 自定义字段字段名**：官方导出 `fields` 每项是 `{name, value, type}`，`Interop` 导出写 `key`（官方导入器读 `name`，自定义字段在 Bitwarden 侧丢失）、导入只读 `key`（真实 Bitwarden 导出的自定义字段全部被跳过）。现在导出按官方格式写 `name`（`BwFieldEntry` 加 `@SerialName("name")`），导入优先读 `name` 并兼容旧版 PassVault 导出的 `key`。
- **API 拉取银行卡/证件条目丢失备注**：`BwImport.buildItem` 对 Bitwarden 类型 3（Card）/ 4（Identity）只映射卡号、证件号等字段，`notes` 被丢弃；本地 JSON 导入与扩展端都保留了备注。现在同样写入 `fields["notes"]`。

## 测试

- Android 单元测试 349 项全过（`InteropFolderTest` 新增官方 `name` 字段导入与旧 `key` 兼容断言、导出断言改为 `name`；`BwImportMappingTest` 新增卡片/证件备注保留断言）。
- 扩展端 `vault-ops` 94 → 97 项（9 套件共 625 项全过），与 Android 端同步修复。

# PassVault ext-v0.4.12

浏览器扩展 v0.4.12：修复 Bitwarden 明文 JSON 导入/导出时自定义字段用错字段名（`key` 而非官方的 `name`），导致与 Bitwarden 官方数据互通时自定义字段丢失的问题。Android 端同步发布 v1.17.15。

## 修复

- **导入 Bitwarden 官方明文 JSON 时自定义字段全部丢失**：官方导出 `fields` 每项是 `{name, value, type}`，扩展 `interop.parseBwJsonItem` 只读 `f.key`，真实 Bitwarden 导出的自定义字段（含隐藏字段）全部被跳过。现在优先读 `name`，同时兼容旧版 PassVault 导出的 `key`。
- **导出的 Bitwarden JSON 自定义字段不被官方导入器识别**：`exportBitwardenJson` 把字段名写成 `key`，Bitwarden 官方导入器读 `name`，导出的自定义字段在 Bitwarden 侧丢失。现在按官方格式输出 `name`。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 97、favicon 35、update 32、kdbx-roundtrip 45、webdav 22、edge-cases 78、service-worker 175 项）；`node test/browser-e2e.mjs` 66 项；`npm run test:auto` 9 个套件共 625 项全部通过。
- vault-ops 新增 3 项：导入官方 `name` 隐藏/文本自定义字段、兼容旧版 `key` 字段导出。

# PassVault v1.17.14

Android 端修复中文域名（IDN）条目无法匹配浏览器自动填充的问题，域名归一化与扩展端完全对齐。

## 修复

- **中文域名（IDN）匹配失败**：`AutofillMatcher.normalizeDomain` 依赖 `java.net.URI` 解析，非 ASCII 主机返回 null 后回退原文小写、不做 punycode 转换：条目存 `例子.测试` 或 `https://例子.测试` 时归一化成中文原文或 `null`，而浏览器上报的 `webDomain` 是 punycode `xn--fsqu00a.xn--0zwm56d`，两端对不上导致无法自动填充。现在统一转 punycode（`java.net.IDN.toASCII`，非法主机名如下划线保持原文），与扩展端 `match.normalizeDomain` 及 `BrowserLogin.loginOrigin` 口径一致。
- **带空格路径 / 空 userinfo 的 URL**：`https://example.com/a b` 与 `https://@example.com` 之前返回 `null`，现在与扩展端一样提取出 `example.com`。

## 测试

- Android 单元测试 347 项全过（`AutofillLogicTest` 新增中文域名 punycode、带 scheme 中文 URL、带空格路径、空 userinfo、下划线主机名与中文条目匹配 punycode `webDomain` 断言）。
- 扩展端 `edge-cases` 补 4 条中文域名/一致性断言（74 → 78 项全过）；两端对 40 个域名样例的 `normalizeDomain`/`baseDomain` 输出逐条一致。
- 模拟器实测：release APK 安装 MuMu VM0，启动、解锁、查看/新建中文域名条目正常，无崩溃日志。

# PassVault ext-v0.4.11

浏览器扩展 v0.4.11：修复更新检查把 GitHub 预发布版（prerelease）当成新版本推荐给用户的问题。仅更新浏览器扩展，Android 端本版无改动。

## 修复

- **更新检查推荐预发布版**：`update.pickLatestExtension` 只跳过 `draft`，没有跳过 `prerelease`；GitHub Releases 列表接口会返回预发布版，一旦仓库里有带扩展 zip 的预发布 Release，就会提示用户「发现新版本」并给出预发布包。现在同时忽略 `draft` 与 `prerelease`，只推荐正式版。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 94、favicon 35、update 32、kdbx-roundtrip 45、webdav 22、edge-cases 74、service-worker 175 项）；`node test/browser-e2e.mjs` 66 项；`npm run test:auto` 9 个套件共 618 项全部通过。
- 新增 update 1 项：releases 含 `prerelease: true` 的 9.9.8 时仍挑出正式版 0.1.3。

# PassVault v1.17.13

Android 端修复无 secret 参数的 otpauth URI 被当成 Base32 密钥生成垃圾验证码的问题，并补齐 Steam 令牌 otpauth 转换回归测试（实现此前已正确，与扩展 v0.4.10 对齐）。

## 修复

- **无 secret 的 otpauth URI**：`KdbxVault.otpauthToSecret` 在 URI 无 query（如 `otpauth://totp/x`）时 `uri.query.split` 抛空指针被 catch 吞掉并返回整串 URI；后续 `Totp.code` 把 URI 里的字母当 Base32 解码，生成看似正常的错误验证码。现在无 query 或无 secret 参数一律返回空串（`Totp.code` 返回 null）。

## 测试

- Android 单元测试 346 项全过（`KdbxVaultTest` 新增 Steam otpauth 转换与 5 位 Steam 字母码、无 secret 返回空串等断言）。
- 浏览器扩展 v0.4.10 同步修复 Steam otpauth 令牌生成 6 位数字码的问题，扩展 9 套件 617 项全过。

# PassVault ext-v0.4.10

浏览器扩展 v0.4.10：修复 Steam 令牌以 otpauth URI 形式导入/保存时被当成普通 TOTP（生成 6 位数字码而非 5 位 Steam 字母码）的问题，以及无 secret 参数的 otpauth URI 被当成 Base32 密钥生成垃圾码。Android 端同步发布 v1.17.13 对齐。

## 修复

- **Steam 令牌 otpauth URI 生成错误验证码**：`totp.otpauthToSecret` 此前只识别 `steam://` 前缀，`otpauth://totp/Steam:xxx?issuer=Steam&secret=...`（Bitwarden / KeePassXC 导出的 Steam 令牌）会返回裸 Base32，`code()` 按普通 6 位数字码计算。现在与 Android 端一致：`issuer=Steam`（忽略大小写）或标签路径含 `Steam` 的 otpauth URI 转为 `steam://<secret>`，`code()` 基于转换后的值判断 Steam 并输出 5 位 Steam 字母码；`interop.js`/`kdbx.js` 的 fallback 同步更新。
- **无 secret 的 otpauth URI**：返回空串（`code()` 返回 null），不再把整串 URI 当 Base32 解码出随机字节生成错误码。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 94、favicon 35、update 31、kdbx-roundtrip 45、webdav 22、edge-cases 74、service-worker 175 项）；`node test/browser-e2e.mjs` 66 项；`npm run test:auto` 9 个套件共 617 项全部通过。
- 新增 vault-ops 7 项：Steam otpauth（issuer=Steam / Steam: 标签 / 编码空格）转 steam://、普通 otpauth 与 issuer=Steam Guard 不误判、无 secret 返回空串、Steam otpauth 生成 5 位 Steam 字母码。

# PassVault v1.17.12

Android 端修复标签含 `;` `,` `:` 或首尾空白时写入 KDBX 后被拆分、纯文本字段首尾空白保存后丢失（内存与磁盘/同步不一致）的问题。浏览器扩展同步发布 v0.4.9 对齐同一规则。

## 修复

- **标签被拆分**：kotpass 写 KDBX 时按 `;` `,` `:` 拆分标签，内存里的 `a;b`、`c,d`、`e:f` 往返后变成多个标签。`VaultItem.sanitized()` 现在把分隔符换成空格、trim、过滤空并去重，与扩展端 `cleanTags` 规则一致，KDBX 往返与内存完全一致。
- **纯文本字段首尾空白丢失**：kotpass 写 XML 会 trim 纯文本元素两端空白（标题、用户名、网址、备注/正文、非密自定义字段、标签），而密码、TOTP 密钥与密自定义字段是加密值不受影响。`sanitized()` 现在对纯文本字段同样 trim，内存与磁盘一致；空白自定义字段键回退为「自定义字段」。

## 测试

- Android 单元测试 346 项全过（新增 2 项：纯文本字段 trim 与密字段保留空白往返一致、标签分隔符替换与去重往返一致）。
- 浏览器扩展 v0.4.9 同步对齐（`cleanTags`/`trimPlainFields`），扩展 9 套件 610 项全过。

# PassVault ext-v0.4.9

浏览器扩展 v0.4.9：修复标签含 `;` `,` `:` 或首尾空白时保存后与 KDBX 不一致、纯文本字段首尾空白与 Android 端不一致的问题。仅更新浏览器扩展，Android 端改动随 v1.17.12 一起发布。

## 修复

- **标签保存后变样**：`saveItemIntoVault` 与 `normalizeVault` 的标签只做 trim，而写入 KDBX 时（`addEntry`）会把 `;` `,` `:` 换成空格并按 `;` 拆分——扩展内存里的 `a;b` 同步/重启后变成 `a b`。现在 `cleanTags` 在保存与规范化时就替换分隔符、trim、过滤空并去重，内存与磁盘一致。
- **纯文本字段首尾空白跨端不一致**：Android 端 kotpass 写 XML 会 trim 纯文本字段两端空白，扩展端保存时同样 trim `username` / `url` / `notes` / `content` 与非密自定义字段值（`cleanFields`、`trimPlainFields`、`normalizeVault`）；密码、TOTP 密钥与密自定义字段保留原样（加密值不受 XML trim 影响）。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 87、favicon 35、update 31、kdbx-roundtrip 45、webdav 22、edge-cases 74、service-worker 175 项）；`node test/browser-e2e.mjs` 66 项；`npm run test:auto` 9 个套件共 610 项全部通过。
- 新增测试：vault-ops 8 项（标签分隔符替换/去重、纯文本字段 trim、密码与 TOTP 保留空白、密自定义字段保留空白、cleanTags/trimPlainFields）；kdbx-roundtrip step6 5 项（保存后的内存条目 encode → decode 与往返完全一致）。

# PassVault v1.17.11

Android 端修复含 XML 1.0 非法控制字符的字段保存后从 KDBX 静默丢失、内存与磁盘/同步不一致的问题。仅更新 Android，浏览器扩展版本未变。

## 修复

- **控制字符导致内存与磁盘不一致**：标题、用户名、网址、备注、自定义字段、标签、自定义数据里的 C0 控制字符（保留 \t \n \r）与 U+FFFE/U+FFFF 在写入 KDBX 时会被 kotpass 静默丢弃，而内存仍保留原值，保存/同步/重启后字符消失。新增 `sanitizeXmlText` 与 `VaultItem.sanitized()/sanitizeInPlace()`，在 KDBX 编码（标题、标准字段、自定义字段键值、标签、entry customData、图片/附件二进制名）与保存条目、解锁、WebDAV 恢复、导入四个入口统一清洗，内存与磁盘保持一致；`encode` 不修改调用方传入的 Vault。
- 密码等加密字段同样清洗（KDBX 加密值虽能保留控制字符，但其他客户端/扩展端无法保存这类字符，统一后跨端一致）。

## 测试

- Android 单元测试 344 项全过（新增 `ControlCharTest` 4 项：清洗行为与保留空白/emoji、干净条目返回同一实例、KDBX 往返与清洗后内存一致、encode 不修改调用方对象）。

# PassVault v1.17.10

Android 端修复笔记 Markdown 预览与图片引用提取在极端输入下的 ReDoS（卡顿/ANR）及大量行内标记时的深递归风险。仅更新 Android，浏览器扩展版本未变。

## 修复

- **笔记预览 ReDoS**：`Md.plain`（卡片预览/列表摘要）的图片、链接正则在字符类里排除 `[` `]`，并且文本不含 `](` 时跳过替换；10 万 `[` 的笔记从 O(n²) 回溯降到毫秒级。
- **行内链接 ReDoS**：`Md.inline` 的链接正则改为 `[^\[\]]+`，避免大量 `[` 时回溯。
- **图片引用提取 ReDoS**：`KdbxVault.extractImageIds` 与 `MdRich` 的图片行正则同样排除 `[` `]`；5 万 `![` 的正文提取降到 13ms。
- **大量行内标记卡顿/栈溢出**：`Md.inline` 对命中标记后的剩余文本由递归改为循环，正则模式提为对象常量（此前每次递归重新编译 5 个 Regex）；`Md.build` 的行匹配正则同样提为常量。3000 个 `**a**` 的单行 1.4s 完成渲染，不再有栈溢出风险。

## 测试

- Android 单元测试 340 项全过（新增 `MarkdownTest` 4 项：10 万 `[` / 5 万 `![` 的 ReDoS 回归耗时断言、正常 Markdown 与图片 id 提取断言、3000 个行内标记渲染不溢出）。

# PassVault ext-v0.4.8

浏览器扩展 v0.4.8：修复详情页 TOTP 动态码不显示、复制 TOTP 复制出 `[object Promise]` 的问题。仅更新浏览器扩展，Android 版本号未变。

## 修复

- **详情页 TOTP 动态码不显示**：`PV.totp.code()` 是异步函数（返回 Promise），popup 详情页没有 `await`，`code.slice(...)` 对 Promise 抛 TypeError，动态码一直显示 `------` 且每秒定时器报错。现在 `update()` 改为 async 并防重入，动态码与剩余秒数正常刷新。
- **复制 TOTP 复制出 `[object Promise]`**：详情页底部「复制 TOTP」同样没有 `await`，把 Promise 当字符串复制进剪贴板。现在复制的是 6 位动态码。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 79、favicon 35、update 31、kdbx-roundtrip 40、webdav 22、edge-cases 74、service-worker 175 项）；`node test/browser-e2e.mjs` 66 项；`npm run test:auto` 9 个套件共 597 项全部通过。
- 新增 e2e：新建带 TOTP 的条目 → 详情页显示 6 位动态码 → 两个复制按钮写入的剪贴板内容都是 6 位码（不是 `[object Promise]`）。

# PassVault ext-v0.4.7

浏览器扩展 v0.4.7：继续极限测试修复——笔记预览/图片提取的 ReDoS 与图片 id 提取错误、畸形导入崩溃、本地导入不写缓存、编辑页生成器「使用此密码」退出编辑页、密文被篡改时误报密码错误等。仅更新浏览器扩展，Android 版本号未变。

## 修复

- **笔记预览与图片引用提取卡顿**：`md.plain`（列表摘要/搜索/预览）的图片与链接正则字符类排除 `[` `]` 且仅含 `](` 时匹配；`types.extractImageIds` 同样排除 `[` `]`。1MB 全是 `[` 的笔记 `md.plain` 从 6 秒+ 降到 1ms 内，`extractImageIds` 1MB 约 10ms。
- **图片 id 提取错误**：`extractImageIds` 的正则改为非捕获组后，`![](monica-image://id)` 与带 alt 的引用都能正确提取 id（此前重构中曾把 alt 当 id）。
- **畸形数据导入导致列表/搜索崩溃**：`normalizeVault` 统一规范化导入的 `.pvault` / JSON / KDBX 条目——丢弃 null 条目、字段值与自定义字段转字符串、过滤 null 自定义字段、缺失或重复 id 自动补新 UUID，列表/搜索/导出不再抛 TypeError；畸形 `.pvault` 导入后条目不再丢失。
- **本地导入不写缓存**：从文件导入并解锁（`pv:import-local`）后写入本地缓存（KDBX 原文件保留图片/附件二进制，`.pvault` 重新编码），锁定或重启后可重新从缓存解锁，不再丢失刚导入的数据。
- **保存登录 / 导入的控制字符清洗**：`saveLogin`、`importVault` 与 `normalizeVault` 同样清洗 XML 1.0 非法控制字符，内存与 KDBX 保持一致。
- **被篡改的 WebDAV 密码密文**：有效 PVLT 密文但解不开时，先用本地缓存验证主密码——主密码正确则忽略损坏密文、降级本地缓存解锁并提示重新保存 WebDAV 密码；主密码错误仍报「保险库密码错误」。
- **编辑页生成器「使用此密码」**：点击后回到编辑页并填入密码字段（之前会直接关闭编辑页，生成的密码丢失）。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 79、favicon 35、update 31、kdbx-roundtrip 40、webdav 22、edge-cases 74、service-worker 175 项）；`node test/browser-e2e.mjs` 61 项；`npm run test:auto` 9 个套件共 592 项全部通过。
- 新增测试：1MB `[` / `![` 输入的 ReDoS 回归断言、图片 id 提取、畸形 `.pvault` 导入（null/非字符串/重复 id）、本地导入写缓存、保存登录与 CSV 导入控制字符清洗、篡改密文降级解锁与错误密码仍报错、编辑页生成器使用此密码回填。

# PassVault ext-v0.4.6

浏览器扩展 v0.4.6：修复并发保存丢更新、控制字符写入 KDBX 后丢失导致内存与磁盘不一致、Markdown 渲染极端输入卡顿，以及 WebDAV 密码密文损坏时解锁误报「保险库密码错误」。仅更新浏览器扩展，Android 版本号未变。

## 修复

- **并发保存丢更新**：后台写操作（条目保存/删除/恢复/清空回收站、保存登录、立即同步、修改同步库密码、本地导入、锁定）统一进入串行队列执行，读-改-写不再互相覆盖；本地缓存模式下同时保存两条新条目实测两条都保留。
- **控制字符统一清洗**：XML 1.0 不允许的 C0 控制字符（`\u0000`–`\u001F` 除 `\t` `\n` `\r`，以及 `\uFFFE` `\uFFFF`）写入 KDBX 时会被静默丢弃，之前内存里的值还带着控制字符、写盘后却消失。现在保存条目（标题、字段、自定义字段、标签）与 KDBX 编码前统一清洗，内存与 KDBX 内容一致；换行等合法空白保留。
- **Markdown 渲染性能**：图片/链接正则的字符类排除 `[` `]`，且仅当文本包含 `](` 时才执行匹配；1MB 全是 `[` 的笔记渲染从约 12.8 秒降到约 5 毫秒，正常链接与图片引用渲染不变。
- **损坏的 WebDAV 密码密文不再挡住解锁**：`pvConfig.davPassEnc` 不是有效 PVLT / base64 时，解锁不再误报「保险库密码错误」，而是忽略密文（不删除，重新保存 WebDAV 密码会覆盖）、跳过 WebDAV 直接用本地缓存解锁，并提示「已保存的 WebDAV 密码密文已损坏，已忽略；请在设置里重新填写并保存 WebDAV 密码」；有效密文但主密码不对仍报「保险库密码错误」。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 79、favicon 35、update 31、kdbx-roundtrip 40、webdav 22、edge-cases 74、service-worker 160 项）；`node test/browser-e2e.mjs` 60 项；`npm run test:auto` 9 个套件共 576 项全部通过。
- 新增测试：并发保存两条都保留、控制字符清洗（标题/密码/用户名/备注/标签）及重新解锁后与 KDBX 一致、损坏 davPassEnc 降级解锁且有效密文密码错误仍报错、1MB `[` 输入渲染耗时回归断言。

# PassVault ext-v0.4.5

浏览器扩展 v0.4.5：修复 WebDAV 地址带尾斜杠时状态行显示成两条斜杠（`https://dav.jianguoyun.com/dav/ / passvault`）。仅更新浏览器扩展，Android 版本号未变。

## 修复

- options 状态行、popup 解锁页提示、popup 底部状态栏与设置摘要显示 WebDAV 地址时去掉尾部斜杠，再拼 ` / 目录名`；连接实际使用的地址本来就会去尾斜杠，功能不受影响。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 79、favicon 35、update 31、kdbx-roundtrip 5、webdav、service-worker 141 项）；`node test/browser-e2e.mjs` 60 项（新增：地址带尾斜杠时状态行不出现两条斜杠）。

# PassVault ext-v0.4.4

浏览器扩展 v0.4.4：安全加固——WebDAV 应用密码加密存储、复制敏感内容 30 秒自动清空剪贴板、显示密码 30 秒自动隐藏。仅更新浏览器扩展，Android 版本号未变。

## 安全加固

- **WebDAV 密码加密存储**：之前 `pvConfig.davPass` 以明文存在扩展本地存储（`chrome.storage.local`）里，读到 LevelDB 即可拿到坚果云应用密码。现在用主密码（PVLT：PBKDF2-HMAC-SHA256 310000 次 + AES-256-GCM）加密后存为 `davPassEnc`，`storage.local` 不再保存明文；解锁后明文只放 `chrome.storage.session`（内存），锁定即清除。
  - 已解锁时保存配置立即加密写入；未解锁时保存的新密码先暂存在 `storage.session`（内存），解锁后加密落盘（提示「解锁后加密保存 WebDAV 密码」）。
  - 未解锁时配置表单不回填密码，显示占位「已保存（留空保持不变）」；留空保存保留原密码；测试连接时留空会使用已保存的密码（未解锁会提示先解锁）。
  - 旧版明文配置在解锁后自动迁移为密文并删除明文。
  - 修改同步库密码（主密码）时用新主密码重新加密已保存的 WebDAV 密码。
- **剪贴板 30 秒自动清空**：复制密码 / TOTP / 敏感字段后调度 30 秒清除（`clipboardRead` + `clipboardWrite` 权限）。后台 alarm 到期先尝试 offscreen 清空（多数浏览器里 offscreen 不是聚焦文档写不了剪贴板，会保留待清除记录）；popup 仍打开时 30 秒定时清，或下次打开 popup / 点「锁定」时校验剪贴板内容仍是复制的那段文本后清空（内容已被替换则不动）。
- **显示密码 30 秒自动隐藏**：详情页点「显示」查看密码/敏感字段，明文 30 秒后自动隐藏回掩码。
- 锁定时同时清除 `storage.session` 里的 WebDAV 明文密码与待清除剪贴板记录。

## 权限变更

- 新增 `clipboardRead`（校验剪贴板内容未变后再清空）与 `clipboardWrite`（清空剪贴板）。更新后需在扩展页点「重新加载」（雨见浏览器重启生效），再重新解锁一次。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 79、favicon 35、update 31、kdbx-roundtrip 5、webdav、service-worker 141 项，新增 28 项：WebDAV 密码只存密文、未解锁暂存/解锁加密、旧明文迁移、剪贴板调度与清理）；`node test/browser-e2e.mjs` 59 项（新增：显示密码 30 秒自动隐藏、复制密码调度剪贴板清除、打开 popup 清理过期剪贴板）。

# PassVault ext-v0.4.3

浏览器扩展 v0.4.3：修复删除标签等确认操作弹出原生对话框导致整个界面卡住。仅更新浏览器扩展，Android 版本号未变。

## 修复

- 删除标签、删除条目、清空回收站、彻底删除、修改同步库密码、清空本机数据不再调用浏览器原生 `window.confirm`，改为 popup 内确认弹层（取消 / 确定按钮，Esc 或点遮罩取消）。
- 根因：雨见浏览器（Electron）的扩展弹窗在 webview 失焦时立即隐藏，右键标签触发 `window.confirm` 弹出原生对话框会让弹窗失焦被隐藏 / 卡住，操作没有执行、界面像卡死。页内弹层不离开 popup 焦点，取消后界面仍可正常操作。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 79、favicon 35、update 31、kdbx-roundtrip 5、webdav、service-worker 113 项）；`node test/browser-e2e.mjs` 54 项（新增：右键标签弹出页内确认弹层、不调用原生 window.confirm、点取消不删除且界面仍可操作、确认后标签从分类栏与 WebDAV KDBX 移除）。

# PassVault ext-v0.4.2

浏览器扩展 v0.4.2：修复自动填充后点密码框又弹一次候选面板。仅更新浏览器扩展，Android 版本号未变。

## 修复

- 登录页点击账号框自动填充（账号 + 密码）后，再点密码框 / 账号框不再弹出「点击填充」候选面板：同表单里被一起填充的账号、密码框都记为已自动填充，已有值时聚焦不再弹面板；清空输入框后再聚焦仍会弹出候选，可切换条目。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 79、favicon 35、update 31、kdbx-roundtrip 5、webdav、service-worker 113 项）；`node test/browser-e2e.mjs` 47 项（新增：已自动填充的账号框 / 密码框聚焦不再弹面板）。

# PassVault ext-v0.4.1

浏览器扩展 v0.4.1：修复大保险库本地缓存写不进去导致的附件「缺少二进制」、保存报错与界面卡死。仅更新浏览器扩展，Android 版本号未变。

## 修复

- **本地缓存配额**：manifest 增加 `unlimitedStorage` 权限。之前 `chrome.storage.local` 只有 10MB 配额，KDBX 超过约 7.5MB 时（base64 后 >10MB）`pvCache` 写入失败：本地缓存停留在旧的/空的，笔记附件显示「缺少二进制」，保存 / 同步返回配额错误，点开像卡死。
- `setCache` 加容错：缓存写入失败不再抛错，解锁 / 保存 / 同步不会被中断。
- popup 的 `send()` 加 60 秒超时：后台长时间无响应时返回「后台响应超时，请重试」，不再一直等待。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 79、favicon 35、update 31、kdbx-roundtrip 5、webdav、service-worker 113 项，新增：storage.local 配额不足时解锁与保存仍成功）；`node test/browser-e2e.mjs` 45 项。

## 更新提示

本版新增 `unlimitedStorage` 权限：更新后在扩展页点「重新加载」，再重新解锁一次，本地缓存会写入最新的 passvault.kdbx，笔记图片/附件即可正常读取。

# PassVault ext-v0.4.0

浏览器扩展 v0.4.0：网页注册 / 改密时弹出密码强度提示与「生成强密码」，并修复受保护二进制读取。仅更新浏览器扩展，Android 版本号未变。

## 新密码强度提示 + 生成强密码（网页内联）

- 在注册 / 改密页的新密码框聚焦时，输入框下方弹出浮层：4 段强度条 + 文案（弱 / 中 / 强 / 很强），随输入实时更新（长度、字符种类、常见弱密码与重复/连续字符惩罚）。
- 「生成强密码」按钮：生成 16 位含大小写字母、数字、符号的密码（移植 Android 端 PwGen 规则），填入新密码框并同步填到确认密码框，触发 input/change 事件。
- 只在新密码场景出现：`autocomplete=new-password`、字段名/占位含「新密码 / new password」、同表单 ≥ 2 个密码框（注册 / 改密），或同表单没有账号框的单密码框；登录密码框、当前密码框、确认密码框不弹。
- 浮层与填充候选面板重叠时自动错开，滚动 / 缩放时跟随输入框。

## 修复

- 读取 KDBX 里受保护的二进制（ProtectedValue，如其他客户端写入的受保护图片/附件）时先还原明文，之前会返回 XOR 混淆的乱码。
- 笔记附件查找在 `att-<id>:<文件名>` 不完全一致时，按同 id 前缀或同文件名后缀兜底匹配（其他端改过扩展名 / 旧格式）。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 79、favicon 35、update 31、kdbx-roundtrip 5、webdav、service-worker 111 项，新增受保护二进制读取）；`node test/browser-e2e.mjs` 45 项（新增：注册表单新密码框弹强度浮层、弱密码显示「弱」、生成 16 位强密码并同步确认框、登录密码框不弹）。

# PassVault ext-v0.3.0

浏览器扩展 v0.3.0：补上 APK 的「在线网站图标」，并验证笔记图片显示。仅更新浏览器扩展，Android 版本号未变。

## 在线网站图标（对齐 Android 端 Favicon.kt）

- 密码列表条目有网址 / 主机时，按域名显示网站 favicon（圆形白底图标）；取不到图标时保留类型 emoji。
- 域名提取规则与 Android 端一致：从 `url` / `address` / `host` 依次取首个可用域名，去掉 `www.` 前缀、转小写，排除 IPv4/IPv6 字面量与 `localhost` 等无点主机（内网地址不会发给第三方图标服务）。
- 图标源按序回退：`icons.bitwarden.net` → Google S2 → DuckDuckGo；5 秒超时、512KB 上限，校验图片字节头（PNG / JPEG / GIF / WebP / ICO / BMP）。
- 本地缓存：`chrome.storage.local` 最多 200 条（超出按时间淘汰），内存缓存 60 条，失败负缓存 10 分钟。
- **默认关闭**：在「设置 → 外观与主题」里打开「在线网站图标」后才会向第三方图标服务查询域名；关闭时只用本地缓存。

## 笔记图片

- 笔记详情里的 `![](monica-image://<id>)` 图片从 KDBX `entry.binaries` 的 `img-<id>` 二进制加载为 data URL 显示（Android 端写入的图片直接可见）；e2e 新增带图片笔记的显示验证（`naturalWidth > 0`、无「未找到二进制」）。
- 提示：旧版扩展（1.9.1 及之前）不支持笔记图片渲染与在线网站图标，需要更新到本版；首次从旧版切换需在扩展页删除旧条目、重新加载目录（扩展 ID `ohepbpdjokaepbigedianeoagfmalmej`）并重填一次 WebDAV。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 79、favicon 35、update 31、kdbx-roundtrip 5、webdav、service-worker 110 项）；`node test/browser-e2e.mjs` 38 项（新增：带图片笔记详情显示 KDBX 图片、在线网站图标开关默认关闭与保存）。

# PassVault ext-v0.2.1

浏览器扩展 v0.2.1：界面小修，仅更新浏览器扩展，Android 版本号未变。

## 改动

- popup 打开时的「正在检查解锁状态…」、安全体检「正在体检…」、回收站「读取中…」提示加上旋转加载图标。
- popup 左上角 logo 换成与扩展一致的蓝色锁图标（原来显示字母 P）。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 79、update 31、kdbx-roundtrip 5、webdav、service-worker 96 项）；`node test/browser-e2e.mjs` 33 项。

# PassVault ext-v0.2.0

浏览器扩展 v0.2.0：按 APK 的功能与结构重做界面，popup 分为「密码 / 笔记 / 设置」三个 tab。本版只更新浏览器扩展，Android 版本号未变。

## 密码 tab

- 搜索、分类（全部 / 收藏 / 动态码 / 标签，标签右键可删除）、排序（按名称 / 最近更新 / 收藏优先）、按首字母分组、类型图标与 2FA / 收藏标记。
- 条目详情：账号、密码（默认掩码，可显示/复制）、网址（可打开）、TOTP 实时码 + 倒计时（可复制）、密码修改历史（最近 8 条）、自定义字段；底部可「填充当前页」、复制账号/密码/TOTP。
- 新建 / 编辑 / 删除 10 种类型条目（密码、银行卡、银行账户、证件、面板、VPS、域名、证书、笔记、自定义），按类型渲染字段表单、自定义字段（可标敏感）、标签、收藏；改密码时记录旧密码历史。
- 密码生成器（长度 1–256、大小写/数字/符号、易混字符开关、每类至少一个）；安全体检（弱密码 / 重复密码组 / 超过 180 天未改 / 未开 2FA，可点条目跳详情）。

## 笔记 tab

- 分类（全部 / 面板 / VPS / 域名 / 证书 / 笔记 / 自定义）、搜索、排序（手动排序 / 最近更新 / 创建时间 / 按标题）、网格卡片（类型、预览行、标签、收藏）。
- 笔记详情：Markdown 渲染（标题、粗体/斜体/删除线/行内代码/链接、代码块、列表、任务列表、引用）、图片（`monica-image://` 引用从 KDBX 二进制加载）、附件下载/查看、复制全文、上移/下移手动排序。
- 笔记编辑：Markdown 正文、插入图片（压缩为 WebP q90、最长边 1080）、添加附件（≤25MB）、移除图片/附件（同步清理 KDBX 二进制）；图片/附件二进制与 Android 端 `img-*` / `att-*` 格式互通，附件元数据 `fields.atts` 保留。

## 设置 tab

- 同步与自动锁定：WebDAV 配置 / 测试连接 / 立即同步、自动同步开关（关闭时只写本地缓存，下次同步上传）、自动锁定（关闭 / 1 / 5 / 15 / 30 分钟）。
- 外观与主题：跟随系统 / 浅色 / 深色。
- 备份与导入导出：导出 KDBX / .pvault / Bitwarden JSON / CSV；导入自动识别 KDBX / .pvault / Bitwarden JSON / CSV（含图片/附件二进制）。
- 回收站：恢复 / 彻底删除 / 清空；修改同步库密码（重新加密 KDBX 并上传，Android 端需用新密码解锁）；清空本机数据；关于与更新（检查更新）。

## 修复 / 兼容

- 扩展重新编码 KDBX 时保留笔记附件元数据 `fields.atts`（之前会被丢掉）；新增/删除图片附件会正确写入/移除 KDBX `entry.binaries`。
- 与 Android 端共用同一套类型、字段、摘要、排序、生成器、体检、导入导出规则。

## 测试

- 扩展单测：`npm test`（fields 75、vault-ops 79、update 31、kdbx-roundtrip 5、webdav、service-worker 96 项）；`node test/browser-e2e.mjs` 33 项（新增三 tab、新建条目、详情掩码、生成器、体检、新建笔记与 Markdown 渲染、设置页/关于页）。

# PassVault v1.17.9

本版给浏览器扩展（v0.1.2）加了「固定扩展 ID + 检查更新」，解决未打包扩展每次更新都变成新扩展、要重新配置和解锁的问题。Android 端本版无功能改动（版本号随扩展一起发布）。

## 浏览器扩展 v0.1.2

- **固定扩展 ID**：`manifest.json` 写入固定公钥（`key`），扩展 ID 恒为 `ohepbpdjokaepbigedianeoagfmalmej`，与解压目录无关。以后更新把新版解压覆盖到同一个扩展目录（或任意新目录）再加载，Edge/Chrome 都认作同一个扩展，WebDAV 配置、本地缓存、同步基线都会保留，不再「每次新建一个」。
- **检查更新**：service worker 在安装/启动时以及每 12 小时（`chrome.alarms`）检查 GitHub Releases 里最新的 `PassVault-BrowserExt-v*.zip`，与当前版本比较；有新版本时 popup 顶部显示「发现新版本 vX.Y.Z」+「下载新版」按钮，设置页「版本与更新」显示当前版本并提供「检查更新」按钮与下载链接。断网 / API 限流静默忽略，不影响使用。
- **一键更新脚本**：新增 `tools/update-browser-ext.ps1`：下载最新扩展 zip 并清空覆盖到固定扩展目录（默认 `%USERPROFILE%\PassVault-Extension`，`-Dir` 可改、`-Zip` 可离线），覆盖后到扩展页点「重新加载」即可。
- 说明：未打包（加载解压缩目录）扩展浏览器本身不支持自动升级（只有商店安装或企业策略安装的扩展才会自动更新）；需要真正全自动更新时再考虑上架 Edge 加载项商店 / Chrome 网上应用店。
- 从旧版（1.9.1 等非本项目扩展）首次切换过来时扩展 ID 会变，需要删除旧条目、重新加载一次并重新填一次 WebDAV 配置；之后更新都保持同一 ID。

## 测试

- 扩展测试：`npm test`（新增 `test/update.mjs` 31 项：版本号比较、Release 附件解析、mock GitHub API 的成功/无更新/无 zip/HTTP 错误/网络异常；`service-worker.mjs` 56 项新增自动检查、定时器、断网不覆盖结果、status 更新信息）+ `browser-e2e.mjs` 21 项（新增：扩展 ID 由 manifest.key 固定、复制到不同目录加载 ID 不变、options 版本显示、popup 新版本提示）。
- 更新脚本实测：本地 zip 覆盖旧目录（清空残留文件、检测旧版本、解压 0.1.2）；网络模式从 GitHub Release 下载最新 zip 并覆盖。
- Android 本版无功能改动（1.17.9 / versionCode 87），单元测试 336 项全过。

# PassVault v1.17.8

本版给笔记图片 / 图片附件加了压缩：新插入图片、上传写入 KDBX、从 WebDAV 下载落盘三个环节都会把 PNG 转成 WebP（质量 90，保持原分辨率），明显减小 KDBX 体积与同步流量。

## 笔记图片 / 附件压缩

- **新插入的图片**：笔记编辑里插入图片改用 WebP（q90）编码保存（原来存 PNG）；图片附件导入时 PNG 同样转 WebP，文件名扩展名同步改为 `.webp`。
- **上传（写入 KDBX）**：编码 KDBX 时把旧数据里的 PNG 内嵌图片转成 WebP 并写回本机，避免每次同步重复压缩。
- **下载（从 KDBX 落盘）**：同步解码时把远端 PNG 图片 / 图片附件转成 WebP 后落盘，附件名同步改为 `.webp`；再次上传后远端也变成压缩版。
- **质量**：WebP 质量 90、保持原分辨率不缩放（插入图片仍沿用最长边 1080 的上限），肉眼几乎无差；JPEG / WebP 附件不重新编码，避免二次损失。
- **实测**（MuMu 模拟器 qa1228）：2.2MB PNG 照片 → 310KB（-86%）、99.6KB PNG → 44.6KB（-55%）、42KB PNG 截图 → 16.8KB（-60%）；含未压缩 PNG 的远端 KDBX 由 2.3MB 降到 372KB；旧 PNG 笔记同步落盘转 WebP，再次上传后远端二进制也变为 WebP。

## 测试

- 单元测试 336 项全过（新增 `ImageCompressTest` 4 项：PNG 魔数识别、非 PNG 拒绝、文件名 `.png → .webp`、损坏/非 PNG 数据不处理）。

# PassVault v1.17.7

## 任何应用都能自动填充

- 取消浏览器三档分层：任何应用（浏览器或普通 App）的网页域名都参与匹配，不再要求调用方是浏览器。
- 唯一高分匹配（>= 80）时自动回填，不再限制只有可信浏览器才能自动回填；多条匹配仍交给用户手选。
- 输入法内联候选对所有应用开放（只要输入法支持内联），锁定态的「解锁 PassVault」内联卡也不再按浏览器档位限制。
- 去掉下拉菜单里的「非系统浏览器 · 确认页面可信后再选」风险提示。

## 设置页简化

- 删除设置 → 安全 →「浏览器自动填充」自检卡（浏览器列表、三步引导、「以后自动填充 / 撤销信任」按钮和信任确认对话框）。
- 保留「系统自动填充服务」入口和「启用自动填充」「输入法内联建议」「网页登录后提示保存」「密码变更时提示更新」开关。

## 测试

- 更新相关单元测试以匹配新行为（332 项全过），并在 MuMu 模拟器上实测：DynBrowser（Tier 2）聚焦登录页出现内联候选「127.0.0.1 Qauser」，点击后账号密码填入；锁定态出现内联「解锁 PassVault」卡，解锁后自动回填；设置页自检卡已消失。

# PassVault v1.17.6

本版修复 v1.17.5 代码审查发现的问题，并已在 MuMu 模拟器（Android 15）上实测验证。

## 自动填充与安全修复

- **IP 地址不再按末两段互相误匹配**：`baseDomain` 对 IPv4 返回完整 IP，`192.168.1.1` 与 `172.16.1.1` 不再共享 `1.1` 而互相命中；`normalizeDomain` 拒绝 `user@example.com` 这类带 userinfo 的地址。
- **动态发现的新浏览器保存不再失败**：`BrowserSave.submitted` 改用与填充相同的动态浏览器判定，不在静态名单里的浏览器（Via、X 浏览器、Alook、Firefox Fenix、Edge Beta 等）提交登录后能正常进入核对页保存，不再提示「未能确认网站或密码」。
- **OTP 字段识别下划线/空格写法**：`one_time_code`、`one time code`、`sms_code` 等写法都能识别为验证码字段。
- **解锁成功后重置失败计数**：本地缓存、KDBX、旧 `vault.bin`、新建保险库以及远端恢复成功后都会清零失败计数与冷却；输错 4 次再输对，下次输错不会再立刻触发 30 秒冷却（连续输错 5 次仍会冷却）。
- **锁定后选择页拒绝填充**：选择页停留期间自动锁定后，不再把之前渲染的条目填出去。
- **内网 IP 不再发给第三方图标服务**：`Favicon` 拒绝 IPv4/IPv6 字面量。
- **补齐常见双段后缀**：`co.kr`、`com.mx`、`co.in`、`com.tr`、`com.vn`、`co.th`、`com.my`、`com.ph`、`co.za`、`com.ua` 等，`foo.co.kr` 与 `bar.co.kr` 不再互相匹配。
- **用户名关键词改为 token 边界匹配**：`hotel`、`automobile`、`research` 不再被误判为用户名输入框，`emailAddress` / `mobileNumber` 仍能识别。

## 同步与数据修复

- **删除标签同步 Bitwarden**：`removeTag` 给关联条目打待更新标记并在有变化时推送，下次拉取时 Bitwarden 文件夹名不会再被加回来。
- **保存浏览器条目并发删除不再越界**：条目已被同步删除时改为插入，不再抛 `IndexOutOfBoundsException`。
- **Bitwarden 主密钥清零**：`bwLogin` 的主密钥在成功/失败/取消/锁屏路径都会清零（交给两步验证暂存的除外）；`bwSubmitTwoFactor` 成功后清零暂存的主密钥。
- **`PartialPushException` 先保存新 refreshToken 再判会话**，锁定后不再改旧 `v.items`。
- **首次登录期间锁屏不再丢 `userKey`**：锁定丢弃拉取结果时仍保存 `userKey`，下次重新拉取不会报「没有已保存的会话」。

## 界面修复

- **自定义条目显示备注**：详情页对 custom 条目也显示 `notes`。
- **扫码返回不再覆盖最后输入**：点扫码按钮时同步更新编辑草稿。
- 清理 `queryFlags` 相同的 if/else 分支、`lock()` 里重复的 `pendingTwoFactor` 清理。

## 回归测试

- 新增 5 项单元测试：IP 不共享 baseDomain、`normalizeDomain` 拒绝邮箱/userinfo、双段后缀、OTP 下划线与空格写法、用户名关键词边界；共 332 项单元测试全过。

# PassVault v1.17.5

## 选择页不再平铺全库，目标行不再裸露包名

- 凭据选择页「目标」行分三态：有域名显示「目标：yuque.com」；浏览器没交出网址时显示应用名 + 「未读取到网页地址 · 只能按应用匹配」；非浏览器显示「应用：微信」。主副行不再出现 `com.xxx` 包名。
- 浏览器没交出网址或非浏览器时，不再把整个保险库摊开：只列出绑定到这个应用的条目，其他条目必须主动搜索才会出现；搜索结果顶部标明「搜索结果（不属于 X）」。
- 长按目标行可复制诊断信息（包名只出现在诊断文本里）。

## 自检卡支持「信任此浏览器」（Tier 2 → Tier 1）

- 设置 → 自动填充的浏览器自检卡里，Tier 2 未信任行和签名不一致行新增「以后自动填充」按钮，二次确认后才会信任；已信任行显示「已由你信任 · 可撤销」并可一键撤销。
- 信任绑定浏览器签名证书集合（包名 → 签名 SHA-256 集合，必须完全相等）；卸载重装或签名不一致会自动失效并回到「需要重新确认」，读不到签名一律不信任。
- 没检测到可用浏览器时自检卡显示空态提示和「重新检测」，不再整块消失。
- 三步引导第 1 步改为确认浏览器允许第三方填充，并删除「使用其他服务自动填充 / 使用其他自动填充服务 / 打开浏览器设置页」这类在 Edge 上走不通的引导。

# PassVault v1.17.4

## 安全修复：三档分层的四处缺口

本版修复 v1.17.3 验收中发现的四个发版阻断问题，全部与「非系统浏览器不该自动填充」的安全分层有关：

- **保险库锁定时，非系统浏览器不再拿到内联「解锁 PassVault」卡**。此前 Tier 2 浏览器在锁屏状态可以直接从输入法候选条点到解锁卡，两步就完成解锁+填充，绕过三档模型。现在锁定卡、凭据卡、「更多密码」三处内联候选统一由同一个门控控制，只有可信浏览器才出现。
- **内联开关的判定逻辑抽成生产代码里的公共函数**，单测直接调用它。以前单测里自己复制了一份判定逻辑，即使生产代码被改回「无条件内联」测试仍会通过——这种自证陷阱已经消除。已做反向验证：把生产逻辑改错，单测会变红。
- **「非系统浏览器 · 确认页面可信后再选」这句警示不会再被长用户名挤掉**。此前警示和用户名拼在同一行再截断，用户名超过 43 字时警示会被截掉；现在有警示时副标题只显示警示句。
- **只支持 http 的系统 App 不会被误判为可信浏览器**。此前 http/https 查询结果混在同一个集合，「能否打开 https」的判定被污染，只会 http 的预装 App 可能被当成 Tier 1 自动回填；现在两个集合分开存放。

## 随本版一起发出的既有修复

- 自检卡不再出现「Android 系统」假行（`resolveActivity` 返回的系统 ResolverActivity 被过滤）。
- 无法检测第三方自动填充开关的 Chromium，文案改为「这个浏览器不支持自检，请直接打开网页试一次」。

# PassVault v1.17.3

## 不再依赖浏览器白名单：任何浏览器都能匹配网页

- 浏览器识别改为运行时动态发现：用 PackageManager 查询所有能打开 http/https 网页的 App，不再靠手工枚举包名。此前不在名单里的浏览器（系统 Chromium、UC、夸克、小米、华为、OPPO 等）现在都能按网页域名匹配到条目。
- 新装了浏览器也不用等 App 更新，下一次查询自动包含。

## 安全分层：分成三档，防止假浏览器骗密码

- **可直接自动填充**：系统预装浏览器、系统更新过的浏览器，或已知可信浏览器（Chrome / Edge / Brave / Firefox / Opera / 三星 / Kiwi / Vivaldi / DuckDuckGo / Ecosia / 小米 / 华为 / OPPO / 夸克 / UC / 腾讯 TT 等）。
- **只出候选，必须你自己点**：其他能打开网页的 App。候选里会标一行「非系统浏览器 · 确认页面可信后再选」，且不会出现在输入法内联候选条里，避免一键误填。
- **不参与网页匹配**：不能打开网页的普通 App，仍只支持按包名绑定。

## 浏览器自动填充自检改进

- 自检卡改成自动枚举已安装浏览器，不再写死 Edge / Brave 两行；新装浏览器会自动出现。
- 引导改成三步，每一步都能原地「重新检测」，不再要求你去点一个可能点不动的开关。

# PassVault v1.17.2

## 真实站点不弹候选：补齐浏览器白名单

- 系统内置 Chromium 浏览器（`com.android.chromium`）、系统 WebView（`com.android.webview`、`com.google.android.webview`）现在能按网页域名匹配条目。此前这些包名不在白名单里，网页域名会被清空，导致所有按网址保存的条目都匹配不到（表现为「字段认出来了，但一条候选都没有」）。
- UC 浏览器真实包名 `com.UCMobile` 补进白名单（大小写敏感），原来的 `com.ucmobile` 拼写永远命中不了。

## 新增：浏览器自动填充绑定自检

- 设置页新增「浏览器自动填充」卡片，逐个显示 Edge / Brave / Chrome 的绑定状态：已连接 / 浏览器未使用系统自动填充 / 系统未绑定 PassVault / 无法自检 / 未安装。
- 提供一键跳转到浏览器的「自动填充服务」设置页；跳不过去时降级显示分步文字引导。
- Edge 的选项名是「使用其他服务自动填充」，Brave 是「使用其他自动填充服务」，两家文案分开渲染。
- 说明：自检只承诺「配置层已连接」，不承诺某个具体网站一定会弹候选。

# PassVault v1.17.1

## 修复自动填充：相似站点能匹配到但不回填密码

- 同主域的子域（如存了 `github.com`，在 `gist.github.com` 登录）命中后，现在账号和密码都会填进页面；此前只出候选、密码永远进不了框。
- 只有密码框的两步登录页也能正常填充密码，不再因为页面上没有账号框就把整条候选丢掉。
- 认密码框更准了：支持「登录密码」「密 码」「Pass word」「userPwd」这类中文、带空格、驼峰写法的字段名；`支付密码`、`安全码`、`bypass code`、`compass` 不会被误当成登录密码。

## 修复自动填充的安全隐患：多租户域名不再互相串

- `alice.github.io`、`bob.github.io`、`cname.vercel.app`、`other.netlify.app` 这类共用后缀的独立站点，现在各自独立，不会再互相冒出候选。此前可能把你存在 A 站的密码填到 B 站。
- 覆盖 `github.io`、`vercel.app`、`netlify.app`、`pages.dev`、`herokuapp.com`、`blogspot.com`、`web.app`、`firebaseapp.com` 等常见多租户后缀。
- 同主域子域命中的排序仍然低于精确域名命中。

## 自动填充诊断日志更完整

- 自动填充服务在「页面上没认出任何可填字段」时也会记录一条日志（包名、域名、识别到的账号/密码/验证码框数量），方便区分「服务没被调用」和「字段没认出来」。
- 应用日志同时镜像到 Android 系统日志，排查时 `adb logcat -s autofill` 与设置页的日志都能用。

验证：283 项 Android 单元测试通过（31 个测试类，0 失败 / 0 错误 / 0 跳过）。MuMu Android 15 实机（Brave + CJIME 输入法）核对：系统下拉菜单出现候选，点选后账号和密码两个字段都写入（`Dataset[fieldValues=[[type=1, value=20_chars], [type=1, value=13_chars]]]`）；CJIME 内联候选条正常出现（`maxSuggestionCount=9, hostPackageName=com.onlyjco.cjime` → `Send inline response: 2`）。

# PassVault v1.17.0

## 网页登录保存自动带上来源浏览器标签

- 在浏览器里保存新登录信息时，条目自动带上来源浏览器标签（如「Brave」「Firefox」「Chrome」「Edge」「小米浏览器」「夸克」等）；更新已有条目的密码时，也会把来源浏览器追加进标签，已有同名标签不重复添加。
- 来源取自发起保存请求的浏览器包名（Android 自动填充的 `AssistStructure.activityComponent.packageName`），只认可信浏览器白名单；不在映射表里的浏览器直接显示包名。
- 保存 / 更新核对页在网站下方显示「来源：浏览器名」，确认前就能看到这条记录来自哪个浏览器。
- 标签随条目一起保存到 KDBX 保险库。

验证：266 项 Android 单元测试通过（`BrowserLoginTest` 21 项，新增 5 项：浏览器包名映射与兜底、白名单内每个浏览器都能映射为可读名称、新增条目打标签、更新条目追加标签且不重复、无浏览器信息时不改标签）。

# PassVault v1.16.2

## 修复「复制全文」可能没进剪贴板

- 「复制全文」和字段复制现在会检查写入结果：复制失败时提示「复制失败，请重试」，不再显示「已复制」却什么都没复制。
- 敏感内容标记（IS_SENSITIVE）写入失败不再导致整次复制失败：个别系统上写这个标记会抛异常，现在只跳过标记，内容照常写入剪贴板。

验证：261 项 Android 单元测试通过。MuMu Android 15 独立测试包（`com.passvault.app.icontest`，未动正式包）实测：笔记详情点「复制全文」后，在搜索框粘贴出笔记内容。

# PassVault v1.16.1

## 图片查看器细节调整

- 笔记图片附件查看器：点空白处也能关闭，不一定要点右上角的叉；标题和关闭按钮下移避开状态栏，关闭按钮更容易点到。

验证：261 项 Android 单元测试通过。MuMu Android 15 独立测试包（`com.passvault.app.icontest`，未动正式包）实测：标题与关闭按钮位于状态栏下方（标题 y=132、按钮 y=84，状态栏高 72），点空白处关闭、点关闭按钮关闭、拖动不误关闭、返回键退出均正常。

# PassVault v1.16.0

## 设置里可切换应用图标

- 「设置 → 外观与主题 → 应用图标」新增 4 个图标选项：湖青 · 密码卡片（默认）、暖橙 · 钥匙、柠檬绿 · 拼图块、栗棕 · 密码本，点击立即切换，桌面图标会短暂刷新，重启后保持所选图标。
- 每个图标都是自适应图标（矢量前景 + 渐变背景），适配圆形、圆角方形等启动器遮罩，并提供单色主题图标（Android 13+ 主题图标）。
- 切换通过启用对应的桌面入口（activity-alias）实现，只启用选中的那一个；清空数据后恢复默认图标。

## 笔记图片附件应用内查看

- 笔记详情页的图片附件（png / jpg / jpeg / webp）点击后在应用内全屏查看，不再跳转外部应用；支持双指缩放、拖动，点右上角关闭或按返回键退出。
- 非图片附件（PDF、文本等）保持原来的外部应用打开方式。

验证：261 项 Android 单元测试通过（新增 4 项 `LauncherIconsTest` 与 1 项 `NoteFilesTest` 图片扩展名判定）。MuMu Android 15 独立测试包（`com.passvault.app.icontest`，未动正式包）实测：设置 → 外观与主题 → 应用图标 依次点击 4 个选项，组件状态与桌面图标均切换为对应图标（截图核对）；笔记添加 png 附件后点击进入应用内全屏查看器（前台 Activity 不变、全屏显示、拖动、关闭按钮与返回键退出），XML 附件点击仍跳系统外部应用选择器。

# PassVault v1.15.1

## 全新应用图标「湖青 · 密码卡片」

- 应用图标换成青蓝渐变的「密码卡片」：两张斜叠的条目卡，前排卡片带头像、账号行和密码点，后排卡片露出上缘。
- 图标为 Android 自适应图标（矢量前景 + 渐变背景），适配圆形、圆角方形等启动器遮罩，符号收在安全区内；同时提供单色主题图标（Android 13+ 主题图标）。
- 原有 6 套备选图标资源保留不变。

验证：256 项 Android 单元测试通过；MuMu Android 15 独立测试包（`com.passvault.app.icontest`，未动正式包）实测桌面图标显示为新的「密码卡片」；单色主题图标按同一几何渲染核对。

# PassVault v1.15.0

## 新增：网页登录后提示保存密码

- 「设置 → 安全 → 自动填充」新增两个开关，默认关闭，升级后原有行为不变：**网页登录后提示保存**（在浏览器里登录新账号后弹出系统提示，确认后新增一条密码）和**密码变更时提示更新**（同一网站、同一账号换了密码时提示更新，原密码保留在「密码修改记录」里）。
- 保存前必须经过 PassVault 的核对页：显示网站、账号（可修改）和打码的密码，点「保存到 PassVault / 确认更新」才会写入，取消则什么都不留；页面不依赖通知权限。网站无法确认或两次输入的新密码不一致时会打开说明页交代原因，不会悄悄关闭。
- 严格限定来源：只采用可信浏览器名单内应用提供的站点信息；网站按协议 + 域名 + 端口记录（保留子域，不含路径），只接受 HTTPS 或本机回环地址。更新只匹配同一网站且账号相同的唯一条目，有多个同名条目时不自动更新。
- 只保存登录密码：注册、改密页取新密码；验证码、卡号、CVV、支付密码不会被当成密码保存。
- 保险库锁定时先解锁再核对；停留期间触发自动锁定，核对页会一并关闭，未确认的内容不会写入。
- 网页保存先加密落盘、成功后才更新内存，落盘失败时提示且不改动保险库。

使用前提：在 Android 系统设置中把自动填充服务设为 PassVault。Brave 等 Chromium 系浏览器还需在其「设置 → 自动填充和密码 → 自动填充服务」中选择「使用其他自动填充服务」并重启浏览器；Firefox 可直接使用，但它仍会弹出自带的保存密码提示，两者互不影响，不需要时在 Firefox「设置 → 密码 → 保存密码」改为「永不保存」。

验证：256 项 Android 单元测试通过（新增 16 项 `BrowserLoginTest`，覆盖网站归一化与不安全来源拒绝、密码角色识别、新增 / 更新 / 多条同名 / 未开开关等判定、确认失效时拒绝写入、修改记录写入且原条目不变）。MuMu Android 15 独立测试包（`com.passvault.app.webqa115`，未使用正式包和真实保险库）用本机测试页实测：Brave 1.101 通过系统提示出现、「不用了」与核对页取消均不写入、锁库时先解锁再核对、新增后无重复条目并可从键盘候选栏回填、密码未变时按钮不可用、更新后原密码保留在修改记录、缺少账号时要求补填、两次新密码不一致时显示「未能保存」说明页、验证码不被保存、改密页取新密码、未开对应开关时说明原因且不可保存、只开「更新」时无已存条目的站点不弹提示；Firefox 162 通过新增、更新（保留原密码）以及浅色 / 深色核对页显示；停留超过自动锁定时间后核对页自行关闭且未写入。未覆盖：Android 8 的无 IntentSender 回退路径、Chrome / Edge 等其他浏览器和真实网站表单、开启 WebDAV / Bitwarden 同步后的保存推送。

# PassVault v1.14.2

## 修复 6 项审计问题

- **回收站笔记媒体**：删除笔记进回收站后不再立刻删除它的图片和附件，从回收站恢复可完整还原；媒体只在清空回收站（彻底删除）后才回收。
- **自动填充域名信任**：只有白名单内的浏览器包提供的 `webDomain` 才用于域名匹配；其他应用只按包名 / `androidapp://` 绑定匹配，解锁后需手动选择凭据，不再自动回填。
- **导出丢字段**：Bitwarden JSON / CSV 导出补上银行卡、银行账户、证件、VPS 等未映射的业务字段（卡号、CVV、取款密码、账号、证件号、SSH 私钥、host/port、到期日等），敏感字段标记为隐藏，内部元数据不导出。
- **CSV 回导**：多行文本、含 `: ` 的字段值、CRLF 与旧格式字段往返不再丢数据。
- **412 重试基线**：冲突重试改用上一轮实际拉取的远端快照作为临时合并基线，避免远端连续修改被误判为「双方都改」而多出冲突副本。
- **Bitwarden 串行化**：登录、两步验证、拉取、推送统一串行，避免并发刷新一次性 refresh token 导致 `invalid_grant` 与推送中断；锁屏时先保存服务端已轮换的 refresh token，再丢弃未提交的拉取结果。

验证：240 项 Android 单元测试通过（含 18 项新增回归用例）。

# PassVault v1.14.1

## 改动历史只保留密码修改

- 详情页的「密码修改记录」只保留“修改密码”及其原密码，不再显示或写入 Bitwarden 同步覆盖、保留本地版本、认领、推送记账和同步冲突副本等非密码记录。
- 条目里已经存在的上述同步类旧记录会在读取与展示时过滤；保存条目或改密码时也会从本地历史字段中清除，不会再次被写回。

验证：222 项 Android 单元测试通过；MuMu Android 15 独立测试包实测：注入旧 Bitwarden 同步/冲突记录后只显示「修改密码」，仅含同步噪音的条目不显示历史区块，改密码后缓存仅保留该条密码修改记录，只改标题不产生新记录。

# PassVault v1.14.0

## 全应用统一清透 iOS 风格

- 将密码首页的清透分组设计扩展到设置、锁屏、编辑、详情、笔记、Bitwarden 登录、自动填充、密码生成器和扫码等自绘页面。
- 提取统一的背景、卡片、圆角、字号、间距、线稿图标、输入框、按钮、开关、弹窗和危险态组件，适配现有颜色主题与浅色/深色模式。
- 保留密码、笔记、银行卡、银行账户和证件条目的选择、字段保存、敏感字段遮蔽、搜索、同步、自动填充、加密存储和防截屏行为；系统自动填充候选卡片也补齐日夜配色。

验证：222 项 Android 单元测试通过（含主题对比度、条目图标和既有数据/密码生成测试）；Android 1.14.0/70 Debug 构建成功。MuMu Android 15 独立测试包完成创建保险库、密码/银行卡/银行账户保存后重新打开并遮蔽、证件类型选择与字段检查、笔记、设置子页、浅色/深色主题和工具入口冒烟；未使用正式包或真实保险库。

# PassVault v1.13.2

## 密码首页焕新：原生清透风格

- 首页改为轻盈浅灰背景、白色账号卡片与克制的系统蓝强调色，整理标题、搜索、分类筛选和最近使用条目的层级。
- 更新品牌标记、账号图标、收藏状态和底部导航，让常用入口更清晰；保留搜索、排序、标签筛选、动态密码、安全体检、同步和新增等现有功能。
- 首页兼容密码、银行卡、银行账户和证件条目，保留敏感号码遮蔽与既有 KDBX 兼容处理。

验证：220 项 Android 单元测试通过；Android Debug 与正式签名 CI 构建通过，发布证书指纹校验通过。

# PassVault v1.13.1

## 新增条目类型与折叠式类型选择

- 新建条目时类型选择默认收起，点击当前类型卡片展开，选择后自动收起；重复点击当前类型只收起选择器，不清空已填写内容。
- 新增银行卡、银行账户和证件条目，支持对应字段；卡号、CVV、取款密码、银行账号和证件号码默认遮蔽。
- 修复新类型在 KDBX 导出与恢复时的兼容性，敏感字段以 KDBX 受保护字符串保存，避免从备份中丢失。

验证：220 项 Android 单元测试通过；正式签名 CI 构建及证书指纹校验通过。

# PassVault v1.13.0

## 新增：系统自动填充与输入法内联建议（适配 CJIME 等第三方输入法）

- 新增 Android 系统自动填充服务（`PassVaultAutofillService`），在支持内联建议的第三方输入法（Android 11+，如 CJIME）候选栏中直接显示自动填充卡片，同时保留旧系统 / 不支持内联输入法的下拉菜单兜底。
- 声明 `android:supportsInlineSuggestions="true"`，兼容 `androidx.autofill.inline` v1 协议；按输入法提供的 `maxSuggestionCount` 预留末尾「更多密码」操作槽位（如 CJIME 的 9 槽位支持最多 8 条匹配凭据 + 1 条「更多密码」）。
- **锁定状态**：候选栏显示「解锁 PassVault」，点击拉起 `AutofillAuthActivity`（支持生物识别或主密码解锁；若仅有一条高置信度匹配则直接回填，否则进入可搜索的凭据选择页）。
- **已解锁状态**：自动识别用户名 / 密码 / 2FA 验证码输入框（支持 `autofillHints`、HTML `autocomplete`/`type`、`inputType` 及中英文关键词），按 `androidapp://` 包名、域名（含 `.com.cn` 等双段后缀）及关键词匹配排序并直出卡片，点击一键同时填充账号和密码。
- **设置入口**：在「设置 → 安全 → 自动填充」中新增系统自动填充服务状态与快捷开启入口、自动填充总开关及输入法内联建议开关（均默认开启）。

验证：216 项 Android 单元测试通过（新增 5 项 `AutofillLogicTest` 覆盖字段分类、域名/包名匹配排序、槽位预算与标签截断）；Android 15 模拟器 + CJIME V2.4（独立测试包）实测通过：锁库显示「解锁 PassVault」并可拉起解锁页，已解锁直出匹配凭据与「更多密码」，点击自动同时填入账号和密码。

# PassVault v1.12.1

## 左侧标签栏：长按直接拖动排序；长按不动松手删除标签

- 长按标签后可直接上下拖动排序（与笔记页拖动排序同一套手势），松手保存顺序；不再弹「上移 / 下移」按钮菜单。
- 长按标签不拖动、直接松手 → 弹「删除标签」确认：只把所有条目上的这个标签去掉（条目标签变「无」），不删除条目；取消后不改变当前筛选。
- 修复：删除标签后左侧栏还残留该标签（条目的 tags 是原地修改，侧栏 `remember(allItems)` 比对同一批 VaultItem 引用时判不出变化）；现在 `dataVersion` 变化即重算侧栏，删掉标签立刻消失，正在筛选该标签时回到「全部账号」。
- 长按用于拖动/删除后，松手不再顺带切换筛选；单击标签仍照常筛选。

验证：211 项 Android 单元测试通过；MuMu 模拟器（独立测试包）逐项实测：
- 长按拖动 pay 从末位移到首位，顺序保存，强杀重启解锁后仍保持；再拖动 main 到首位同样生效；
- 长按 pay 不移动松手 → 删除确认；确认后侧栏立即去掉 pay，条目 B 保留（详情里标签为空），A/C/D 条目完好；
- 取消删除后筛选不变（仍是「全部账号」）；单击标签筛选正常；长按拖动后单击标签仍正常。

# PassVault v1.12.0

## 左侧标签栏：长按排序与删除

- 密码页左侧的标签（主用、支付、邮箱…）支持**长按**：弹出操作面板，可「上移 / 下移」调整标签顺序；顺序保存在本机，新出现的标签按中文排序排在后面。
- 长按可「删除标签」：把**所有条目**（含笔记和回收站里的）上的这个标签一并移除，并把该标签从自定义顺序里清掉；如果正筛选着这个标签，自动回到「全部账号」。
- 标签顺序只影响左侧显示顺序，不改条目内容；删除标签会更新受影响条目的修改时间，随同步（WebDAV / KDBX）传到其他设备。

验证：212 项 Android 单元测试通过（新增 4 项：自定义顺序优先与新标签追加、去重去空、上移/下移与越界处理）。真机/模拟器 UI 未实测（当前没有在线设备）。

# PassVault v1.11.3

## 修复：复查 v1.11.2 后收尾的三处 WebDAV 问题

- 回退直接 PUT（MOVE 不可用或上传前读不到元数据时）不再因为 PROPFIND 恰好返回了 ETag，就给「下载时本来没有 ETag」的服务器（如 123 云盘）额外加上 If-Match 条件头；下载时有 ETag 的照旧使用，同一版本只是写法不同（带引号 / 裸值）时用 PROPFIND 给出的原文。
- 上传前读不到元数据、改走条件 PUT 时，替换前仍按内容复核一次正式文件（下载时的 SHA-256）：服务器若根本不认 If-Match，也能发现另一台设备刚写入的修改并 412 重新合并，不再可能静默覆盖。
- `strongEtag` 拒绝把通配符 `*` 当成版本值；修正两处过时注释（`exists` 的兜底说明、`test` 的流程说明）。

验证：208 项 Android 单元测试通过（新增 3 项：PROPFIND 不可读时按内容复核拦截并发写、下载无 ETag 时保留 If-Unmodified-Since 回退、通配符不当 ETag）。

# PassVault v1.11.2

## 修复：坚果云 WebDAV 推不上去

- 坚果云返回的 ETag 是不带引号的裸值（22 位版本号），而它会拒绝带引号的 `If-Match`（412）。之前只认带引号的强 ETag，把坚果云的 ETag 全丢了，上传只剩 Last-Modified 一条校验；PROPFIND 读不到或对不上时直接 412 放弃，重试三次后整次同步失败，表现就是「能拉取、推不上去」。
  - 现在裸 ETag 原样接受、原样用于 `If-Match`（不加引号）；带引号与裸写只是编码不同时按同一版本比较。
- 上传前 PROPFIND 元数据读不到时不再直接判 412：改为跳过 MOVE，用下载时的 ETag / Last-Modified 走带条件头的直接 PUT，由服务器原子判定有没有被别的设备改过（回到注释里原本写的设计）。
- Last-Modified 改为解析成时间戳再比较（兼容 RFC 1123 / ISO 8601），格式不同但同一时刻不再误判为「已被其他设备更新」。
- 新建远端库前先 PROPFIND 探测：坚果云会忽略 `If-None-Match: *` 并静默覆盖已有文件，探测到已存在就停手（412 重新拉取合并）。
- 上传后回读校验、412 重新拉取合并后重试、不支持 MOVE 的服务器回退直接 PUT 等既有行为不变。

验证：205 项 Android 单元测试通过（新增 6 项、改写 4 项：裸 ETag 原样发送与解析、带引号/裸写法比较、Last-Modified 格式归一、PROPFIND 无/弱元数据回退条件 PUT、新建探测防覆盖）。真实坚果云账号端到端未验证（本机没有账号凭据），用真实账号点「立即同步」看日志即可确认。

# PassVault v1.11.1

## 修复：登录 Bitwarden 后整个界面点什么都慢

- 原因：`bwHasSession()` 每次调用都要经 Keystore 解密两份会话凭据，而列表每一行的「🔗 已关联 Bitwarden」标记组合时都会问一次。登录过 Bitwarden 之后，每次界面重组都在主线程反复解密（安全硬件上一次要几十毫秒，可见的关联条目越多越慢）——所以清空应用数据（会话没了）就恢复，一登录又慢。
- `bwHasSession()` 的结果缓存到内存，登录成功 / 退出 / 清空数据时失效重算；列表、详情、设置页不再重复做 Keystore 解密。
- 设置页「同步库密码（已保存，留空不修改）」标签原来也在每次重组时解密同步库密码，改为只看是否保存过（`Prefs.hasSyncPass`），不解密。
- 顺带修复：退出 Bitwarden 登录后，设置 → Bitwarden 页的「重新拉取 / 退出登录」两行现在立即消失，不用退出重进。

验证：199 项单元测试通过；模拟器用本地 mock 服务器登录 Bitwarden 实测：修复前登录后切「密码」页 73ms（未登录时 25–30ms）；修复后登录状态 5 轮「笔记↔密码」切换 90 分位 34ms / 99 分位 48ms，与未登录（40ms / 53ms）相当。

# PassVault v1.11.0

## 设置 → 关于：检查更新

- 「关于」页新增「检查更新」入口：从 GitHub Releases 查询最新正式版，与当前版本号比较。
- 有新版时弹窗显示版本号、发布日期和该版本的更新说明（Markdown 渲染）；点「下载安装包」用浏览器打开 PassVault-<版本>.apk 直链（没有 APK 资产时改为打开 Release 页面）。
- 已是最新版本时提示「已是最新版本 ✓」，也可以打开 Release 页面查看。
- 检查失败（断网、GitHub API 限流 HTTP 403 等）会显示中文原因并可重试；只打开 https 链接。
- 版本号按数字逐段比较（1.10 比 1.9 新）；同号时正式版比预发布版新。
- 只在手动点击时查询一次，不做后台轮询（GitHub 公开 API 未登录限 60 次/小时）。

验证：199 项单元测试通过（新增 12 项：版本号比较、Release JSON 解析、请求头/404/403）；模拟器实测「已是最新版本」与「发现新版本 v1.10.1」两种弹窗，下载按钮能唤起浏览器下载 PassVault-v1.10.1.apk。

# PassVault v1.10.1

- 退出 Bitwarden 登录后，列表里的 🔗 标记不再显示；详情页改为「Bitwarden 未登录（此条曾关联，重新登录后恢复同步）」。bwId 仍保留在条目里，重新登录后继续认这条。
- 确认 bwId / bwDirty / bwDeleted 这些 Bitwarden 记账字段只写进 KDBX 的 PV_Data（条目 customData），不占标准字段或自定义字段：在 KeePassXC / KeePassDX 等客户端里，条目显示的信息完全不受影响（补了单元测试覆盖）。

验证：187 项单元测试通过。

# PassVault v1.10.0

## Bitwarden 修改同步

- 本地修改带 bwId 的密码 / 笔记（编辑内容、切换收藏）后，会自动 PUT /api/ciphers/{id} 把改动推回 Bitwarden；之前只有新增 / 删除 / 恢复会推。
- 改动会在条目的 bwDirty 字段记一个时间戳：推送成功才清掉；推送过程中又改了同一条，标记会变，下一轮会再推一次，不会漏。
- 修改只针对 password（Login）和 note（SecureNote）——这两种在 Bitwarden 那边类型明确；其它类型（自定义等）的改动仍只保存在本机。
- 新增 / 删除 / 恢复 / 修改共用同一把 token 刷新锁；失败会保留标记，下次保存或点主页 ⟳ 重试。

## 怎么看出哪条和 Bitwarden 关联（带 bwId）

- 密码列表、笔记卡片的标题旁会出现 🔗：有它 = 这条带 bwId（Bitwarden 上有关联条目）；没有 = 只在 PassVault 本机。
- 详情页新增「Bitwarden」一栏：显示 未关联（只在 PassVault 本机）/ 🔗 已关联 Bitwarden / 已关联 · 有修改待推送到 Bitwarden / 已关联 · Bitwarden 侧还在回收站。

验证：186 项单元测试通过（新增 PUT 更新、bwDirty 记账字段等用例）。

# PassVault v1.9.5

本版把本地删除 / 恢复也同步到 Bitwarden。

## Bitwarden 删除与恢复

- 之前只有新增会推到 Bitwarden，本地删除不会影响 Bitwarden。现在：删除带 bwId 的本地条目时，会同步调 DELETE /api/ciphers/{id} 把 Bitwarden 上的同一条目移入它的回收站（和官方客户端删除行为一致）。
- 删除失败（网络错误等）会保留待删状态，下次保存或点主页 ⟳ 时自动重试。
- 从回收站恢复这类条目时，会调 PUT /api/ciphers/{id}/restore 把 Bitwarden 侧也恢复出来。
- 新增、删除、恢复共用同一把 token 刷新锁，不会并发互相顶掉。
- 没有 bwId 的条目（面板 / VPS / 域名 / 证书 / 自定义类型，以及从未推到 Bitwarden 的条目）本地删除不会动 Bitwarden。
- 说明：Bitwarden 侧是移入它的回收站（软删除），要彻底清除请到 Bitwarden 里清空回收站。

验证：184 项单元测试通过（新增删除 / 恢复的 MockWebServer 用例）。

# PassVault v1.9.4

本版修复 Bitwarden 笔记同步的问题，并让新增的密码 / 笔记自动推送。

## Bitwarden 同步

- 修复笔记被重复拉取：原来只有登录条目会和本地已有条目认领，笔记每次拉取都会多出一份「带 bwId 的副本」。现在同标题 + 同正文（忽略换行符与末尾空白差异）的笔记会认领本地那一条，不再新增重复。
- 已经存在的重复（本地原件 + 带 bwId 的拉取副本）会在下次拉取时自动合并成一份：保留带 bwId 的那条，把本地副本独有的字段 / 标签 / 自定义字段并过去，副本移进回收站；状态栏会显示「合并重复 N」。
- 笔记现在也会推送到 Bitwarden（SecureNote，type 2，带上正文、收藏与自定义字段）；之前只有登录条目会推送。
- 新增密码或笔记并保存后，如果已登录 Bitwarden，会把还没有 bwId 的条目自动推到 Bitwarden，不必再手动点主页 ⟳；推送与拉取不会并发刷新 token，推送期间新增的条目会在当前请求结束后补推。

验证：182 项单元测试通过（新增笔记认领 / 合并重复 / 笔记推送往返等 5 个用例）。

# PassVault v1.9.3

- 设置二级页（同步与自动锁定、安全、外观与主题、回收站等）的标题栏改为固定在顶部，不再随内容一起滚动；只有下面的内容区滚动。

# PassVault v1.9.2

本版修正导出兼容性，并把应用图标里的钥匙缩小了一点。

## 导出兼容性

- Bitwarden JSON 导出补齐 type / favorite / folders / encrypted 等字段：之前登录条目的 type 被省略，Bitwarden 官方导入器读到 undefined 会导致 login 字段不映射；笔记条目的 secureNote 也补上 type。
- 修复导入 Bitwarden JSON 时把显式 null（如 "notes": null）当成字符串 "null" 的问题。
- CSV 导出的 favorite 列改为 1 / 0（Bitwarden 的 CSV 导入器按「不是 0 就算收藏」判断，原来写 "false" 会被误当成收藏）。

## 图标

- 钥匙图形缩小到原来的 82% 并重新居中，不再贴着圆形遮罩的边缘。

## 验证

- 177 项单元测试通过（新增 Bitwarden JSON 必需字段、CSV favorite 等用例）。
- Android 17 模拟器上用 KeePassDX 4.6.2 实测：导出的 KDBX 可直接打开，30 个条目分组正确（密码 29 + 笔记 1），密码字段受保护可显示，笔记正文、自定义字段和附件（884 B）均正常；JSON / CSV 里的笔记正文与自定义字段完整。

# PassVault v1.9.1

- 密码页 / 笔记页的顶部标题栏往下挪了一点，和状态栏之间留出空隙，不再紧贴着屏幕顶边。

# PassVault v1.9.0

本版加入代码审查后提出的几项功能与细节优化。

## 新增

- **安全体检**：密码页顶部新增「🛡️ 安全体检」入口。离线统计弱密码、重复使用的密码、超过 180 天未修改、未开启两步验证的条目，点条目可直接打开详情。
- **回收站恢复**：设置 → 数据 → 回收站 可查看已删除的条目，逐条恢复或清空（恢复会同步到其他设备）。
- **密码页排序**：右上角「⇅」可切换 按名称 / 最近更新 / 收藏优先，选择会保存；按名称以外的排序不显示 A-Z 索引。
- **剪贴板自动清除时间可调**：设置 → 安全 → 剪贴板，可选 15 / 30 / 45（默认）/ 90 秒。

## 改进

- CSV 导出会写入自定义字段（fields 列，每行「字段名: 值」，与 Bitwarden CSV 格式一致），重新导入可还原；CSV 导入支持 Bitwarden 的 card / identity 行，映射为自定义条目而不是空密码条目。
- 密码生成器：四个字符类别开关至少保留一种（关掉最后一个会提示），并且保证每类至少出现一个字符。
- 保存时整库 JSON 编码移到后台线程，大库保存不再卡主线程。
- 「从 WebDAV 恢复」里手填的地址现在走和设置页一致的地址校验（只允许 https，本机回环可 http）。

验证：175 项单元测试通过（新增安全体检、排序、CSV 字段往返等用例）；Android 17 模拟器实测安全体检弹窗、排序切换与回顶、回收站恢复、剪贴板清除时间设置均正常。

# PassVault v1.8.2

本版修复代码审查中发现的几处逻辑与交互问题：

- 密码生成器：勾选的字符类别（大写 / 小写 / 数字 / 符号）保证每类至少出现一个字符；洗牌改用安全随机数。
- Bitwarden 登录：账户不需要两步验证时，登录成功后自动返回主页（和验证码登录成功的路径一致），不再停在登录页。
- 解锁：解锁途中发生会话变更（例如同时从 WebDAV 恢复）时，不再把「解锁中…」卡死，而是提示重试。
- 新建保险库：先把本机缓存落盘再进入主页，避免和刚触发的首次同步抢写、把合并回来的数据覆盖回空库。
- 「清空本机数据」后立刻恢复「禁止截图和录屏」的窗口标志，无需重启应用。

验证：165 项单元测试通过。

# PassVault v1.8.1

- 应用图标换新：青蓝渐变底 + 白色钥匙的自适应图标，圆形 / 圆角遮罩都适配，Android 13+ 支持主题图标取色。
- 仓库里同时备有 6 套候选图标（盾牌锁 / 保险箱转盘 / 钥匙 / 钥匙孔徽章 / 挂锁 2.0 / 字母 P），当前启用「钥匙」。

# PassVault v1.8.0

本版新增多套颜色主题，并重做了密码页右侧的 A-Z 索引条。

## 颜色主题

- 新增「设置 → 外观与主题」：提供 8 套颜色主题（经典蓝、薄荷绿、海洋青、罗兰紫、樱花粉、琥珀橙、玫瑰红、石墨灰），点击色块立即生效，重启后保留。
- 新增深浅模式：跟随系统 / 浅色 / 深色；强制模式与系统设置无关，状态栏图标颜色同步适配。
- 默认「经典蓝」配色与旧版本完全一致；其他主题只替换主色相关的配色，背景、卡片和文字保持原样。

## 密码页 A-Z 索引条

- 索引条按可用高度均分给 27 个字母，每个字母都是独立的触控行；加宽了触摸区域，按下即可跳转。
- 按住后直接上下滑动就能连续定位，不再需要先长按；字母变化时有震动反馈。
- 选中字母时在索引条左侧弹出气泡提示，抬手后短暂停留再收起。
- 索引条底部为右下角悬浮按钮让出空间，末尾几个字母不再被挡住点不到。
- 字号随索引条高度自适应，小屏上不会挤在一起。

## 验证

- 163 项单元测试通过（新增主题定义与索引命中算法用例）。
- Android 17 模拟器实测：主题切换（浅色 / 深色）与重启后保留；索引条点击、按住滑动定位与气泡提示正常。

# PassVault v1.7.31

本版把自定义字段改成标准 KDBX 格式，其他 KeePass 客户端可以直接读写。

- 所有条目类型（密码、面板、VPS、域名、证书、笔记）在编辑页都能添加自定义字段，支持多个字段的增删改。
- 自定义字段以 KDBX 标准字符串写入，KeePassXC、KeePassDX、PyKeePass 等客户端能按原字段名显示。
- 勾选「密」的字段写成 KDBX 受保护字段，其他客户端默认遮挡，需要手动显示。
- 其他客户端新增、修改、删除的自定义字段，同步回来后在 PassVault 里同样可以编辑，保护状态保留。
- 兼容旧版数据：旧库里存在 PassVault 私有数据中的字段会自动迁移；和系统字段重名或彼此重名的旧字段会加后缀保留，不会覆盖密码等原有内容。
- 保存时检查字段名：和系统字段（Title / UserName / Password / URL / Notes / otp / TOTP 等）重名、或同一页面内重名会提示改名；完全空白的字段行自动忽略。
- 详情页在原有内容下方展示自定义字段，勾选「密」的默认隐藏，点眼睛查看。

# PassVault v1.7.30

- 在「设置 → 安全」新增「禁止截图和录屏」开关，默认开启。切换后立即生效，重启后保留设置。关闭后，截图、录屏和最近任务预览可能显示密码。
- 编辑已有条目时，密码框直接显示明文。新建条目和查看详情时，密码仍默认隐藏。

# PassVault v1.7.29

本版处理一批界面与输入校验的收尾问题。

## 列表与详情

- 笔记页的「面板」卡片不再显示密码明文，只显示掩码（此前卡片预览会直接展示面板密码）。
- 详情页打开链接只允许 http / https：httpevil:// 这类自定义 scheme 不再被当成网址放行。

## 扫码

- 2FA 扫码增加密钥有效性校验：必须是 otpauth/steam 或至少 16 位合法 Base32，扫到普通二维码文本不会再被当成密钥保存（否则会得到一个看起来正常但永远错误的验证码）。

## 导入

- 带 BOM 的 JSON / CSV 导出文件可正常识别与导入（此前 JSON 解析失败、CSV 丢文件夹列）。

## 内存与日志

- 锁库时清空笔记图片的解密位图内存缓存。
- 「清空本机数据」同时清空内存日志；日志目录被删除后会自动重建，运行日志不会静默失效。

## 验证

- 150 项单元测试通过（新增扫码密钥校验用例）。
- MuMu 实测：解锁、同步、编辑主流程正常。

# PassVault v1.7.28

本版加固导入/导出的边界处理，并给下载与解锁加防护。

## 导入 / 导出

- Bitwarden JSON 导入：Card / Identity 类型不再被丢成空密码条目，改为映射成「自定义」条目（卡号/安全码、证件号等按隐藏字段保存）。
- Bitwarden JSON 里单条畸形不再让整个导入失败：逐条跳过并提示「有 N 条损坏条目被跳过」。
- 密码保护的加密导出（encrypted=true）会明确提示「请改为导出明文 JSON」，不再解析出一批乱码条目。
- CSV 导出防公式注入：以 = + - @ 开头的单元格前置单引号（Excel/LibreOffice 打开不会执行公式），本应用导入时自动还原。
- 导入文件限制 50MB、WebDAV 下载响应限制 100MB：误选大文件或服务器返回超大响应时给出错误提示，而不是耗尽内存。

## 解锁

- 没有本地缓存、直接从 WebDAV 解锁的路径也计入密码失败次数并触发 30 秒冷却（此前只有本地缓存路径有冷却）。

## 验证

- 149 项单元测试通过（新增卡片/身份导入、加密导出拒绝、畸形条目跳过、CSV 公式往返用例）。
- MuMu 实测：加密 JSON 导入被拒且不产生垃圾条目；解锁、同步、编辑主流程正常。

# PassVault v1.7.27

本版加固网络与文件路径边界，并修正自动锁定的计时来源。

## 安全加固

- Bitwarden 客户端禁用重定向：登录请求体含主密码哈希，307/308 不再把请求体重放到跳转目标域（与 WebDAV 客户端一致）。
- 附件分享文件名净化：附件 id 来自 KDBX 引用名（文件内容可控），此前未净化就拼进 cache 路径，恶意文件可借 ../ 写到分享目录之外。现在与附件存储使用同一套净化规则。

## 同步

- 同步会话失效（锁定/清空数据）时不再写「同步基线」：避免本地缓存未提交这份快照却把远端状态记成基线，下次解锁把未改条目误判为本地修改回传。

## 自动锁定

- 无操作计时改用单调时钟（SystemClock.elapsedRealtime）：手动回拨系统时间不再延长解锁状态；10 秒轮询加异常保护，一次异常不会让自动锁定永久失效。

## 验证

- 145 项单元测试通过（新增重定向不跟随、分享文件名净化用例）。
- MuMu 实测：自动锁定设为 1 分钟后息屏/无操作到点锁定；解锁、同步、编辑等主流程正常。

# PassVault v1.7.26

本版修复编辑草稿在旋转屏幕时丢失、以及密码显示状态跨条目泄漏两个界面问题。

## 编辑器

- 旋转屏幕 / 切换深色模式（Activity 重建）不再丢失未保存的输入：编辑中的标题、用户名、密码、备注、2FA、标签、收藏和笔记正文会在每次输入时写入内存草稿快照，重建后自动恢复。保存或放弃编辑时草稿清空；锁库时同样清空（不落盘）。

## 详情页

- 修复「显示密码」状态跨条目泄漏：看完 A 条目的明文密码后直接打开 B 条目，B 的密码行不再直接明文显示（以条目 id + 字段标签为状态 key）。

## 验证

- 142 项单元测试通过。
- MuMu 实测：编辑标题输入 XYZ → 旋转屏幕 → 输入保留；A 条目显示密码后切到 B 条目，密码行保持掩码。

# PassVault v1.7.25

本版收敛 Bitwarden 集成的一致性问题：删除不再复活、认领不再丢字段、导入旧备份不再覆盖新数据。

## Bitwarden

- 本地删除的条目不再被下一次拉取复活（墓碑按条目 id 参与匹配；状态栏会显示「本地已删除 N」）。
- 首次连接时「认领」本地同标题+账号+密码的条目：现在会把 Bitwarden 侧的 TOTP、备注、URL、收藏、文件夹（标签）、自定义字段补进本地，且不再把本地时间刷成现在——此后 Bitwarden 的更新能正常合并进来。
- 冲突判定加入 60 秒时钟偏移容忍：设备时钟比服务器快几秒时，远端更新不再被永久判为「本地较新」而合不进来。

## 导入 / 导出

- 导入 Bitwarden JSON / CSV 不再把文件的修改时间刷成「现在」：JSON 沿用文件里的 creationDate / revisionDate（导出的 JSON 也会带上），CSV 置为无时间——旧备份只会补回本地缺少的条目，不会覆盖较新的本地修改。
- Bitwarden 条目任何字段解密失败（MAC 不匹配等）时整条跳过并计入「解密失败 N」，不再生成空密码的半份条目去覆盖本地。

## 锁定时的内存安全

- 锁定/切换会话期间完成的 Bitwarden 拉取、推送、导入结果一律丢弃，不再把解密后的保险库重新挂回内存。

## 验证

- 142 项 Android 单元测试通过（新增删除复活、认领补字段、时钟偏移、导入时间戳、解密失败跳过等 10 项）。
- MuMu 模拟器实测：认领后 TestSite 补全 URL/TOTP/备注/收藏/#生产环境 且无重复条目；删除后再拉取保持删除（本地已删除 1、新增 0）；本地发布签名包覆盖安装数据完好。

# PassVault v1.7.24

本版修复代码审查发现的三条高危路径和一处 Android 8.x 崩溃，并给 CI 加上单元测试门禁。

## Bitwarden

- 修正 KDF 类型判断：官方协议里 kdf=1 是 Argon2id（此前被当成不存在的「PBKDF2-SHA512」）。Argon2id 账户（官方云端新账户默认）现在会在登录前得到明确提示「暂不支持，请改为 PBKDF2」，而不是报「KDF 迭代数异常」或误导性的「邮箱或主密码错误」。

## WebDAV 同步

- 远端 KDBX 里个别条目解析失败（如附件落盘失败）不再被当成「远端已删除」：本地对应条目和附件原样保留，同步状态栏会提示远端有损坏条目；导入 KDBX 遇到损坏条目也会明确告知跳过几条。
- 上传前的版本校验改为 fail-safe：下载时拿到过 ETag / Last-Modified，替换前却读不到（网关劫持、超时等）时放弃覆盖并走重新合并，不再无条件 MOVE 盖掉其他设备的写入。本来就没有校验值的服务器（123 云盘这类）行为不变，仍走替换前按内容复核。

## 剪贴板（Android 8.x 崩溃修复）

- 45 秒自动清除和锁库清剪贴板用的 clearPrimaryClip 需要 Android 9：8.x 设备上会直接崩溃。现在 8.x 用空内容覆盖剪贴板，9+ 行为不变。

## 构建 / CI

- GitHub Actions 新增单元测试门禁：测试不过不出包、不发版（此前 132 项测试全靠本地手工执行）。

## 验证

- 132 项 Android 单元测试通过（新增 KDF 拒绝、损坏条目保护、条件写入 fail-safe 用例）。
- MuMu 模拟器（Android 15）实测：Argon2id 拒绝提示、PBKDF2 登录拉取、远端删除传播、无校验值服务器的新建 / 拉取 / 内容复核替换全链路正常。

# PassVault v1.7.23

本版把代码回退到 v1.7.20：功能与 v1.7.20 完全相同，只是版本号更高，方便直接覆盖安装。

## 回退了什么

- 撤销 v1.7.21 的「↑ 只推送（不拉取）」按钮（设置 → Bitwarden）。Bitwarden 同步恢复为：⟳ 先拉取再推送，设置页只有「⟳ 重新拉取」。
- 撤销 v1.7.22 的「笔记推送为 Bitwarden 安全笔记」。推送重新只处理密码条目，笔记不会出现在 Bitwarden。
- v1.7.21 / v1.7.22 的 tag 与 GitHub Release 已删除，仓库 main 回到 v1.7.20 的提交。已安装这两个版本的手机会提示升级到本版（versionCode 41 > 40），数据格式未变，可直接覆盖安装。

## 保留的内容（v1.7.20 的修复）

- WebDAV：拿不到 ETag 的服务器（如 123 云盘）替换前按内容复核，并发写入走 412 重新合并。
- Bitwarden：推送带备注 / 收藏 / 自定义字段；本地非密码编辑不被远端旧值覆盖；空字段、派生字段、记账字段不算改动；本地标签与修改历史保留。
- 生物识别兼容模式、MOVE 失败回退直接 PUT 等 v1.7.19 及更早的修复不变。

## 验证

- 126 项 Android 单元测试通过（v1.7.21 / v1.7.22 新增的 4 项测试随代码一并撤销）。
- `:app:assembleRelease` 构建通过；CI 核对签名证书与发布密钥一致。

# PassVault v1.7.20

本版修正同步里几处会悄悄覆盖或丢掉内容的地方，并把「⟳ 一键双拉」的行为写清楚。

## WebDAV 同步

- 123 云盘这类下载会跳 CDN、拿不到 ETag / Last-Modified 的服务器：替换正式文件前把远端重新读一遍，内容和自己下载时不一致（另一台设备刚写过）就放弃本次上传并重新拉取合并（412），不再直接盖掉别人的修改。条件写入仍然优先；复核读不到（网络抖动）时不拦着上传。
- 竞态窗口从「下载 → 替换」缩小到「复核 → 替换」，仍不是原子操作。要完全避免并发覆盖，请换支持 ETag 与 COPY/MOVE 的 WebDAV（坚果云、Nextcloud 等）。

## Bitwarden 同步

- 推送新密码时一并带上备注、收藏和自定义字段。之前只推用户名 / 密码，下一次 ⟳ 拉回来的副本会把本地的备注、收藏、自定义字段盖掉。
- 判断「本地是不是改过」改用条目最后修改时间，不再只看「修改密码」历史：只改了用户名 / 网址 / 备注的本地编辑，之前会被远端旧值直接覆盖。
- 比较内容时忽略「空字段 vs 缺字段」和 PassVault 自己的记账字段（`history`、`bwId`），不再每按一次 ⟳ 就多一条「被 Bitwarden 更新覆盖」历史。
- Bitwarden 没有文件夹时不拿空标签盖掉本地标签；被远端更新覆盖时保留本地的修改历史（仍会记下被覆盖前的密码）。
- 笔记的 `isMarkdown` 是 KDBX 解码补出来的派生字段，Bitwarden 里没有，不再被当成内容差异：之前每拉取一次都会给笔记加一条「被 Bitwarden 更新覆盖」。
- 真的发生覆盖时，应用日志记下条目和原因（字段 / 标题 / 收藏 / 自定义字段），便于排查。

## 开发工具

- `tools/dav_mock_server.py` 新增 `DAV_NO_VALIDATORS=1`，模拟拿不到 ETag / Last-Modified 的服务器。

## 验证

- 126 项 Android 单元测试通过，新增 17 项：WebDAV 无校验值时按内容复核 5 项，Bitwarden 往返与合并规则 12 项。每处行为修复都单独撤回验证过对应用例会失败。
- MuMu 模拟器（Android 15）+ 本地模拟服务回归：
  - 123 云盘形态（`DAV_NO_VALIDATORS=1` + COPY / MOVE 回 500）：新建保险库、自动上传成功；日志依次为 `COPY 500 → 临时文件 201 → PROPFIND 207 → 复核 GET 200 → MOVE 500 → 直接 PUT 204 → 回读 200`，远端 KDBX 可解密。
  - Bitwarden（本地模拟服务）：推送 SiteAlpha 时服务端收到 `favorite=true notes="bw-note-keep"`；连续两次 ⟳ 都是「更新 0 · 不变 4」，收藏、备注、标签都保留。修复前那条带 TOTP 的笔记每拉一次就多一条「被 Bitwarden 更新覆盖」，本版不再出现。
- 未在真机验证：两台设备几乎同时上传的竞争（用单元测试的确定性竞态覆盖）、真实 123 云盘（无账号凭据）。

# PassVault v1.7.19

本版修复部分设备（尤其 root / 解锁引导后）无法开启生物识别解锁的问题。

## 生物识别

- 创建「绑定 BIOMETRIC_STRONG」的密钥失败时（典型报错 `KeyStoreException: Keystore key generation failed`，root 或解锁引导的设备上 TEE 可能拒绝），自动降级为兼容模式：密钥仍由 Android Keystore 保管，但不再绑定生物识别，指纹 / 人脸只作为打开保险库的界面门禁。设置页会标注「兼容模式：本机密钥未绑定生物识别，安全性较低」。
- 设备没有可用的生物识别（没有传感器或未录入）时，直接提示「请先在系统设置里录入指纹或人脸」，不再抛出 Keystore 内部错误。
- 创建密钥失败时把完整异常链写进应用日志（设置 → 日志），便于定位设备侧原因。
- 录入新指纹 / 重置锁屏导致旧密钥作废时，自动删掉重建，不再一直卡在「无法创建生物识别密钥」。
- 凭据格式新增 PVB4（兼容模式）；已开启的 PVB2 凭据继续有效。

## 验证

- 109 项 Android 单元测试通过，新增 5 项 BioBlob 格式测试（两种模式打包 / 解析、旧 PVB2 兼容、非法数据拒绝）。
- MuMu 模拟器（无指纹硬件）：点开关现在提示「设备没有可用的生物识别」，应用日志记录同样的原因；修复前这里是 Keystore 内部错误。
- 未在 root 手机上实测兼容模式的完整解锁流程（没有对应设备）：代码路径为「创建普通 Keystore 密钥 + 生物识别通过后解密」，与 WebDAV 密码使用的是同一套 Keystore API。

# PassVault v1.7.18

本版修复 123 云盘等网盘上无法上传（同步一直失败）的问题。

## 同步

- 上传改为：MOVE 只要没成功就回退为直接条件 PUT 覆盖正式文件。之前只把 405 / 501 当作「服务器不支持 MOVE」，而 123 云盘对 MOVE 和 COPY 都返回 500，导致每次上传都停在「替换正式文件 失败：服务器错误（500）」，本地修改永远同步不上去。
- 回退时仍带 `If-Match` / `If-Unmodified-Since`（拿到远端 ETag 时）：并发写入会得到 412，走重新拉取合并，不会静默覆盖。MOVE 若其实已经生效，条件头不匹配同样会得到 412，不会丢数据。
- COPY 备份失败（123 云盘也回 500）仍只记日志，不影响上传；这类服务器上传时没有 `.bak` 可回滚，回读校验失败会提示手动检查。

## 开发工具

- `tools/dav_mock_server.py` 新增 `DAV_COPY_STATUS` / `DAV_MOVE_STATUS`，用来模拟 123 云盘这类对 COPY / MOVE 回 500 的服务器。

## 验证

- 104 项 Android 单元测试通过，新增 3 项：MOVE 回 500 时回退 PUT、回退时遇到并发写入报 412、MOVE 因其他原因失败时报上传错误。这 3 项在修复前的实现上确认会失败。
- MuMu 模拟器 + 本地模拟服务（COPY / MOVE 都回 500）：首次同步（新建）成功；修改后上传依次为 `COPY 500 → 临时文件 201 → PROPFIND 207 → MOVE 500 → 直接 PUT 204 → 回读 200`，远端 KDBX 用同步库密码可解密；连续两次修改都成功，远端没有残留临时文件。
- 未在真实 123 云盘上验证（没有账号凭据）：客户端走的就是日志里失败的那条路径，装本版后重新同步即可确认。

# PassVault v1.7.17

本版只改发布签名，功能和数据格式与 v1.7.16 完全相同。

## 发布与签名

- 从本版起，Release 的 APK 用固定的发布密钥签名，证书 SHA-256 为 `a071dacd4d539424a4e8302c33220c6048e96d4291d2fa2bf508a051ae36c049`，之后的版本可以直接覆盖安装。
- v1.7.16 及更早的版本每次发布用的都是临时生成的 debug 密钥，彼此不同，所以**无法直接升级到本版**：请先导出备份或确认 WebDAV 已同步，卸载旧版，再安装本版。这是唯一一次需要重装。
- CI 出包后核对证书指纹，不是发布密钥就让发布失败。顺手修了「Build Android APK」工作流：之前构建命令接了 `tee`，Gradle 失败时退出码被吞掉，工作流照样变绿。

## 验证

- 101 项 Android 单元测试通过。
- 本机分别验证三种情况：不配置密钥时退回 debug 签名；配置完整时用发布密钥签名（v2 + v3）；只配置一部分时报错，不会悄悄退回。
- GitHub Actions 构建出的 APK 经 `apksigner` 核对，签名证书为上面的指纹；工作流里的核对步骤在 CI 上通过。
- MuMu 模拟器实测：v1.7.14 上覆盖安装本版报 `INSTALL_FAILED_UPDATE_INCOMPATIBLE`（即签名不一致的现象）；卸载重装本版后，再用同一密钥签名的包覆盖安装成功，保险库数据保留。

# PassVault v1.7.16

本版修复 v1.7.15 真机回归时发现的一个同步问题，没有新增功能。

## 同步与数据安全

- 修复「上传时另一台设备刚好也写了远端」会被静默覆盖：MOVE 前的校验只从 PROPFIND 的响应头里读 ETag / Last-Modified，而标准 WebDAV 把这两个值放在 multistatus 响应体里，所以这段校验在真实服务器上从未生效——本次上传期间别的设备写入的内容会被直接盖掉，也不会触发 412 重试。现在解析响应体取 `getetag` / `getlastmodified`，个别把它们放在响应头里的服务器仍用响应头兜底。
- 上面的解析按 `href` 认出请求的那个文件：服务器若不看 `Depth: 0` 把整个目录都列出来，不会误拿别的资源的 ETag（否则会误判 412、同步一直失败）；认不出来就跳过校验。响应体最多读 256KB，XML 按不可信输入处理（拒绝 DOCTYPE、不展开外部实体）。
- MOVE 前校验未通过时，日志会写明「正式文件的 ETag / Last-Modified 已变，放弃本次替换」，便于排查。

## 开发工具

- `tools/dav_mock_server.py` 补齐 DELETE / COPY / MOVE、强 ETag 与条件写入（If-Match / If-None-Match / If-Unmodified-Since），PROPFIND 按 RFC 4918 在响应体里返回属性。之前的极简版本不支持 COPY / MOVE，本地测试一直走的是「回退直接 PUT」路径，测不到线上实际使用的上传流程。新增 `DAV_NO_MOVE=1` 用来专门测试回退路径。

## 验证

- 101 项 Android 单元测试通过，新增 11 项（标准 multistatus 解析、上传期间远端被写的保护、按 href 定位文件、响应头兜底、弱 ETag、Last-Modified 比较、响应体过大或不可解析时跳过校验、DOCTYPE 拒绝）。其中 3 项在修复前的实现上确认会失败。
- MuMu 模拟器（Android 15）双测试副本 + 本地 WebDAV 模拟服务回归：
  - v1.7.15 的改动：启动 / 建库 / 新增编辑、扫码往返与相机释放；首次同步、更新路径（COPY 备份 → 临时文件 → MOVE → 回读）、中文带空格目录；修改主密码、自动锁定；第二台设备从 WebDAV 恢复并上传。
  - 并发写入：修复前复现了覆盖（远端丢了另一台设备刚上传的条目）；修复后 MOVE 前校验识别到 ETag 变化 → 清理临时文件 → 412 重新拉取合并 → 重试成功，远端包含两台设备的全部条目，`.bak` 等于上传前那一版，两台设备收敛到同一份列表。
  - 修改同步库密码：远端重新加密（旧密码打不开，条目一条不少）；仍用旧密码的设备同步时提示「同步库密码不正确」且本地数据完好；更新密码后同步恢复。
  - 升级后的 `tools/dav_mock_server.py` 在真机上跑通正常上传路径和 `DAV_NO_MOVE=1` 回退路径；`tools/simulate_other_device.mjs` 对它读写旧格式 `vault.bin` 正常。
- 未在真机验证：真实网盘服务、生物识别、Bitwarden 同步、导入导出、笔记图片 / 附件（这几项只有单元测试覆盖）。

# PassVault v1.7.15

本版修复一次全量代码审查发现的问题，没有新增功能。

## 同步与数据安全

- 修复 WebDAV 上传前备份方向写反：之前是把 `.bak` 拷回正式文件，现在是把正式文件备份成 `.bak`。上传后回读校验失败时只恢复本次刚做的备份（没有备份就不动远端）；新建时回滚为删除不完整的新文件。
- WebDAV 目录名含中文或空格时上传必然失败：COPY / MOVE 的 `Destination` 现在按 URL 编码后再发。
- 导入备份（KDBX / Bitwarden JSON / CSV / .pvault）不再拿「上次同步基线」做三方合并。之前导入旧备份时，本地只要没再改过的条目会被整条覆盖成旧版本并同步出去；现在按修改时间取新，旧备份只补回本地缺少的条目。
- 修改同步库密码时，上传期间的用户编辑不再被上传前的旧快照覆盖。
- 修改主密码改为先用新密码把缓存写盘、确认成功后再切换。写盘失败不会再出现「提示成功但新密码打不开」。
- 冲突副本去重：上传失败后重试、或遇到 412 重新合并时，同一份内容不再重复生成「冲突副本」。
- 锁库时清掉 Bitwarden 两步验证的内存暂存（主密钥与登录哈希）。
- 从远端解锁后立即写入合并基线；恢复、从 WebDAV 导入、修改同步库密码在会话失效（期间锁定）时也会回调，弹窗不再卡在「恢复中 / 导入中」。

## 笔记与界面

- 修复编辑笔记时刚插入、还没保存的图片/附件会被另一次保存或同步触发的清理删掉（保存后变成坏图）。
- 图片解码、附件读取（先检查大小再读，仍是 25MB 上限）、打开附件时的解密都移到 IO 线程，大文件不再卡住界面。
- 扫码页离开时解绑相机（之前离开后摄像头一直开着）；扫到无效二维码时留在扫码页继续扫，不再被踢回编辑页；去扫码再返回时保留已填的标签、收藏和类型。
- 导出改为在主线程取快照、IO 线程只写文件，避免和编辑并发时读到不一致的数据。
- 打开附件留在缓存里的明文副本，回到前台和下次启动时清掉。
- 图片文件缺失时提示「不存在」，不再一直显示「加载中」。
- FileProvider authority 改用 `${applicationId}`，方便安装独立包名的测试副本（正式包解析结果不变）。

## 验证

- 90 项 Android 单元测试通过，新增 18 项：WebDAV 备份 / 编码 / 回滚 6 项、三方合并与导入 4 项、笔记媒体清理 4 项、附件限量读取 4 项。新的 WebDAV 用例在修复前的代码上确认会失败。
- `:app:assembleRelease` 构建通过。本版未做真机回归。

# PassVault v1.7.14

## 移除通行密钥

- 整块移除 Credential Manager 提供方、通行密钥创建/断言界面与相关测试。旧保险库里的通行密钥条目不会删除，会按「自定义」条目保留字段。

## 同步与数据安全

- 上传编码改为先冻结快照再在 IO 线程编码，避免编辑期间并发修改导致上传残缺条目。
- WebDAV 上传改为「临时文件 + MOVE 覆盖」；覆盖前保留 `.bak`，上传后回读校验文件头，失败自动尝试从备份恢复。
- ETag 缺失时退化用 `If-Unmodified-Since`；遇到 412 自动重新拉取、合并后重试（最多 2 次）。
- 合并改为基于上次同步基线的三方合并：双方都改过的条目保留「冲突副本」，不再按设备墙钟静默覆盖；删除与编辑冲突时编辑优先。
- Bitwarden 拉取按 `revisionDate` 与本地修改历史判断，本地修改更晚时保留本地并记录历史，不再被远端旧值覆盖。
- 缓存写入改为 fsync + 原子替换，失败保留旧缓存；缓存损坏与密码错误分开提示。
- 新增前台定时拉取（15 分钟）和回前台补偿同步，减少用旧数据覆盖远端。
- 清空回收站入口；笔记附件 25MB 导入上限，WebDAV 增加 120 秒总超时。

## 安全加固

- 禁止明文 HTTP（仅 localhost/127.0.0.1 例外），保存 WebDAV / Bitwarden 地址时校验 scheme。
- 主窗口加 `FLAG_SECURE`；复制的敏感内容 45 秒后自动清除，锁库立即清除。
- 笔记图片与附件改用 Keystore AES-GCM 加密落盘，分享时解密到 cache 临时文件。
- 生物识别解锁改用绑定 `BIOMETRIC_STRONG` 的 Keystore 密钥 + CryptoObject，录入新指纹后自动失效。
- 主密码改用 CharArray 持有，锁库清零；PBKDF2 不再把调用方数组交给 PBEKeySpec。
- 主密码连续错误 5 次冷却 30 秒。
- 在线网站图标默认关闭，开启后才向第三方图标服务查询域名。

## 验证

- 72 项 Android 单元测试通过（新增三方合并冲突 6 项、URL 策略 5 项，重写 WebDAV 上传测试 4 项）。
- `:app:assembleRelease` 构建通过。本版未做真机回归。

# PassVault v1.7.13

## KDBX 导出整洁度

- PassVault 元数据（`PV_Id`/`PV_Type`/`PV_Data` 等）改用 KDBX 4.1 的条目 CustomData 存储，不再写进自定义字段。导出到 KeePassXC、Monica 等其他应用后，「自定义字段」里不会再出现多余的 `PV_*` 条目。
- 读取端向下兼容：旧版 PassVault 写在字符串字段里的 `PV_*` 元数据仍能正常导入，重新同步后自动迁移到 CustomData。
- 标准字段保持不变：Title / UserName / Password / URL / Notes / TOTP / otp（otp 为 KeePass 生态通行的验证码字段，予以保留）。

## 验证

- 76 项 Android 单元测试通过，新增「元数据进 CustomData 且字段干净」与「旧版字符串字段兼容」两项。
- 用独立实现 kdbxweb 2.1.1 打开导出文件复核：KDBX 4.1，条目字段仅剩标准字段，`PV_*` 全部位于 CustomData。

# PassVault v1.7.12

## 笔记附件与插图

- 编辑笔记时新加的附件和插图先作为草稿暂存：放弃编辑只删除本次新增的文件，原有条目的媒体不受影响。
- 保存后只清理不再被任何未删除笔记引用的媒体，并且在新缓存写盘成功之后才删除，写盘失败不会留下悬空引用。

## 会话与同步

- 锁定会立即使当前会话失效：在途的解锁、同步、导入结果不会再写回内存或本机缓存。
- 缓存写入统一经过数据代次和会话代次双重校验，旧快照无法覆盖新缓存。

## 兼容与导入

- 安全笔记的自定义字段在导出 Bitwarden JSON 时保留。
- 批量推送到 Bitwarden 中途失败时，已成功的条目会记录 `bwId` 并提示部分成功。
- 解析 PVLT 本机缓存前校验 PBKDF2 迭代数与盐长度，损坏的头部按格式错误处理。

## 验证

- 74 项 Android 单元测试通过，新增 3 项笔记媒体草稿用例和 1 项安全笔记字段往返用例。
- `:app:assembleRelease` 与 main 分支 CI 构建通过。本版未做真机回归。

# PassVault v1.7.11

## KDBX 兼容性

- 标准 TOTP 写入 KeePassXC 识别的受保护 `otp` 字段，同时兼容旧版 PassVault 的 `TOTP` 字段与 Steam 令牌。
- 同步采用 KDBX 的修改和移动时间。外部修改验证码、移除新格式的验证码，或将条目和子组移入回收站后，Android 能合并这些变化。
- 回收站按 KDBX 记录的分组 UUID 识别。回收站可以改名，普通同名分组里的条目仍按各自的删除标记处理。

## 验证

- 70 项 Android 单元测试通过，其中 13 项为 KDBX 相关用例。
- 在 MuMu 与独立 KDBX 实现 kdbxweb 之间，使用合成数据和本地 WebDAV 验证双向同步。
