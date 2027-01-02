# PassVault 测试台账

更新时间：2027-01-02 15:02 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 60KB / 500 行**：超过 48KB 软阈值就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账保留最近 30 轮 / 45 条。索引固定约 16KB 永不归档。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2027-01-02 14:35–15:02 | 第 105 轮 | A:E 旧版数据/旧配置迁移两端读码（Prefs 兜底/unlock_until 墙钟迁移/PVLT v1 10k–2M/KdfLimits vs DEFAULT_PREFS 合并/theme 白名单/旧明文 davPass 迁移，0 不一致）｜B:类别4 KDBX 异常导入 4 样本（empty/trunc/random/badmagic 失败弹窗保持不崩）；用户换 1339 项真实规模库致 KDF 极端+类别5 blocked | 无新 bug（无发版）；round-20270102-1435/ |
| 2027-01-02 14:05–14:25 | 第 104 轮 | A:F FLAG_SECURE 两端对比（Android 3 Activity 默认 true 即时生效持久化，16384 截图全黑/开关 4 轮 300ms/重启保持；扩展无等价 API 仅锁定清缓存）｜B:类别6 存储副本（vault.bin 熵 7.99 0 明文、sync_base 损坏、vault 截断、files 只读失败不崩）+ 类别5（解锁/编辑切后台、后台 68s 自动锁定、横屏旋转） | 无新 bug（无发版）；round-20270102-1405/ |
| 2027-01-02 13:35–13:50 | 第 103 轮 | A:F 日志/崩溃不吐明文密钥（两端读码 57 处 AppLog+扩展 0 console；16384 敏感操作 logcat 416KB/app.log 160KB/crash.log 0 命中；Edge 探针 0 事件）｜B:类别4 异常输入（910 字符标题、异常 JSON 3 条导入 emoji/零宽/RTL/BOM/NBSP/SQL/script/10K 备注）+ 类别8 回归（v1.17.89 小窗解锁按钮、v1.17.95 配置类型） | 无新 bug（无发版）；round-20270102-1335/ |
| 2027-01-02 12:57–13:34 | 第 102 轮 | A:E 外部 KeePass 库 id 对齐（无 PV_Id 二进制映射 base64→hex 丢图片附件、空白 PV_Id、uuidForItemId vs Android UUID.fromString，向量 kdbx-id-*）｜B:类别6 prefs 缺失/非法/类型错误→闪退修/只读 + SAF 0B 导出回退 + 类别1 monkey 2000 | 修 2（ext-v0.4.71+v1.17.95）；round-20270102-1257/ |
| 2027-01-02 12:25–12:55 | 第 101 轮 | A:C 配置/偏好保存×清空并发跨端对比（扩展写锁+sessionEpoch+await clear vs Android 6 处 setSyncPass 在会话检查前写回、wipe apply 未落盘、lock 后残留 clip_pending；反向红 1/1）｜B:类别7 真实 WebDAV 同条目改标题/改密码（冲突副本 1 数据不丢）+ 类别9 扩展暴力 7/7 + 类别8 E2E | 修 2（ext-v0.4.70+v1.17.94）；round-20270102-1225/ |
| 2027-01-02 11:55–12:14 | 第 100 轮 | A:D WebDAV MOVE 不可用回退/上传后回读校验跨端对比（扩展 ≥64 字节+gzip 头放行 vs Android >64+仅 KDBX 魔数；共享向量 upload-verify 11 条）｜B:类别2 连点保存×20 + 类别4 异常输入 200 字符 + 类别8 E2E + D 未配置 WebDAV 点同步 + I Android 自动填充服务识别 | 修 1（ext-v0.4.69 + v1.17.93）；round-20270102-1155/ |
| 2027-01-02 08:30–09:16 | 第 99 轮 | A:I 保存提示条/登录保存决策跨端对比（空白密码两端判定不一致、更新补浏览器标签；共享向量 login-save 19 条）｜B:类别9 扩展暴力 7/7 + 类别1 monkey 3000 + 类别5 断网/弱网/超时/远端 5xx（真机 mock 500/慢4s/502/恢复） | 修 2（ext-v0.4.68 + v1.17.92）；round-20270102-0830/ |
| 2027-01-02 07:47–08:31 | 第 98 轮 | A:I 真实自动填充跨端对比（无form多组 Android 全填 4 框 vs 扩展只填配对组，probe user=2 pw=2；multi/otp/iframe/动态渲染；共享向量 autofill-pairing 20 条）｜B:类别6 vault.bin 444/tmp 444/logs 555 只读变体 + 类别4 特殊字符导入导出逐字符一致 | 修 1（ext-v0.4.67 + v1.17.91）；round-20270102-0747/ |
| 2027-01-02 07:16–07:24 | 第 97 轮 | A:F 清空数据后会话不复活两端对比（clearLocalData+sessionEpoch vs wipeLocal+stateGeneration/authGeneration，0 不一致）｜B:类别2 连点保存×20（仅 1 条）+ 类别8 e2e 回归（TOTP→编辑→删→恢复→清空→导出 40162B） | 无新 bug（无发版）；round-20270102-0716/ |
| 2027-01-02 06:46–07:12 | 第 96 轮 | A:I 深色/字体放大两端对比（fontScale 1.5/2.0 真机 0 不一致；TalkBack 无设备）｜B:类别6 mock WebDAV 503 重试真机 + 换库同步 P0 数据丢失（79→2 项）修复｜类别4 异常输入（200 字符搜索 0 项） | 修 1（ext-v0.4.66 + v1.17.90）；round-20270102-0646/ |
| 2027-01-02 06:16–06:40 | 第 95 轮 | A:I 横竖屏/分屏/小窗/DPI 两端对比（浮层/弹窗尺寸约束：扩展 .pv-panel 固定 320px 窄视口 320 时溢出 right=328；Android 小窗 480x800@420 锁屏首屏无解锁按钮需滚动）｜B:类别1 monkey 2000 第 2 次 + 类别8 回归（e2e 新建TOTP→编辑→删→恢复→清空→导出 40162B；v1.17.89 小窗锁屏首屏解锁+正常布局对照） | 修 2（ext-v0.4.65 + v1.17.89）；round-20270102-0616/ |
| 2027-01-02 05:52–06:14 | 第 94 轮 | A:I 自动填充（网页匹配阈值两端对比：扩展 content.js score>=100 vs Android shouldAutoFill>=80；Edge 子域 score 84 修前不自动填）｜B:类别6 只读（chmod 555 保存失败 EACCES 不崩→755 重存成功）｜类别8 导出权限（JSON 40162B 96 items /sdcard/Download 777） | 修 1（ext-v0.4.64）；round-20270102-0552/ |
| 2027-01-02 05:16–05:30 | 第 93 轮 | A:D 断网/弱网/超时/远端 5xx（WebDAV 5xx/网络异常重试 + 错误文案空格/临时文件动作两端对比 + 共享向量 dav-error-cases +12）｜B:类别9 扩展专属暴力第 2 次（popup×10/主题×10/reload×5/真实扩展 503 重试）｜真机类别 1–8 16384 offline blocked | 修 1（ext-v0.4.63 + v1.17.88）；round-20270102-0516/ |
## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| 旧配置类型不匹配致启动闪退：pv_prefs.xml theme_color 存成 int 时 App.init→Prefs.themeColor getString 抛 ClassCastException（Prefs.kt:268←App.kt:208），16384 复现 2 次 | Prefs 读取层加 sStr/sStrOrNull/sBool/sInt/sLong 捕获 ClassCastException 回退默认，31 处 getXxx 收口；PrefsTypeSafeTest 2 项反向红 1 | 4c8fbcd | v1.17.95 |
| 外部 KDBX 无 PV_Id 条目二进制在扩展丢失（collectBinariesFromDb base64 key vs item.id hex→重编码丢 img-/att-、readBinaries 取不到）；空白 PV_Id vs ifBlank；uuidForItemId vs UUID.fromString | 共用 entryId（kotlinBlank）；复刻 fromStringCurrentJava+UTF-8 MD5；kdbx-roundtrip 303→338 反向红 1 | 4c8fbcd | ext-v0.4.71 |
| 清空本机数据后被在途同步/导入/改同步密码写回 sync_pass（Android）：6 处 Prefs.setSyncPass 在会话检查前执行，慢 WebDAV 挂起时清空→返回写回已清空 prefs 并重建 pv_wrap_key；wipe apply 未落盘；lock 后残留 clip_pending=0 | 新增 wipeEpoch+wipeMayWritePrefs 6 处核对；wipe 改 commit()；wipeLocal 先 lock 再 wipe；AppSyncTest +1 反向红 1；扩展 [8.5][8.6] | c391be9 | v1.17.94 |
| 清空本机数据后残留剪贴板清除 alarm（扩展）：clearLocalData 只清 storage.local/session，pv-clipboard-clear alarm 仍保留到期唤醒 clearPendingClipboard | clearLocalData 加 chrome.alarms.clear(CLIPBOARD_ALARM)；mock alarms 加 clear；[8.6] +3 断言（清空后不残留 pvClipboardPending/取消 alarm）；反向红 1；service-worker 313→316 | 4de60a9 | ext-v0.4.70 |
| WebDAV 上传后回读校验两端不一致：扩展 isKdbx 要求 ≥64 字节且接受 gzip 头，Android 要求 >64 字节且仅认 KDBX 魔数 → 校验响应 64 字节或 gzip 头时扩展不回滚、Android 回滚 | 扩展 isKdbx 改 >64 字节并删 gzip 分支、verifyUploaded 读前 65 字节；共享向量 upload-verify 11 条两端同读；修前红 1（kdbx-64-exact，gzip 2 条同因）、修后绿 157/531 | d020cba/370683f | ext-v0.4.69 / v1.17.93 |
| 登录保存空白密码两端不一致：Android BrowserLogin.from 用 Kotlin isBlank()（不认 NBSP/BOM 等）拒绝，扩展 decideLogin 只判空串保存空格/全角空格/NBSP/BOM | 两端统一按 JS trim 空白集判空（Android JsText.isBlank、扩展 password.trim() 为空），纯空白不保存、前后空白保留；共享向量 login-save 19 条；修前红 10/1、修后绿 415/530 | 306ec94/e6af559 | ext-v0.4.68 / v1.17.92 |
| 更新已有登录时扩展不补来源浏览器标签（Android `BrowserLogin.prepare` 更新追加 browser 到 tags、不重复，扩展 `applyLogin` 不改 tags） | 扩展抽 `lib/login-save.js`（service-worker 调用）并在更新分支追加 browser 标签（保留原顺序、不重复）；共享向量 update 3 条 | 306ec94 | ext-v0.4.68 |
| 同页无 <form> 多组登录表单：Android 填页面所有登录框（4 框全填 probe user=2 pw=2；扩展只填配对组） | AutofillParser 全页字段交 CredentialFieldPlan 全填；新增 FillScopeResolver（form→6层≥2输入祖先→根）+ AutofillFieldPairing 只填聚焦组配对，用 fill*Ids；扩展配对收拢 planFillFields；共享向量 autofill-pairing 20 条 | 015579a/cef4410 | ext-v0.4.67 / v1.17.91 |
| 换 WebDAV 服务器/目录或远端库被重置后同步清空本地条目：旧基线（96 条）+ 远端新库（1 条）合并时「远端没有、本地未改」78 条被判远端删除跟随删除，本地 79 项→2 项并上传覆盖远端（app.log 合并完成 local=2） | mergeVaults 加 effectiveBase：base 非空且远端非空且与 base 无交集→按首次合并（保本地全部+并入远端）；远端空仍跟随删除；Android/扩展同规则；真机修后 81 项 | 7280780/410a8a8 | ext-v0.4.66 / v1.17.90 |
| 锁屏小窗/分屏/大 DPI 首屏看不到解锁按钮：480x800+density420（逻辑 183x305dp）UI 树只有标题/输入框，解锁按钮在滚动区下方（滑动才出现）；900x1600@480 与 480x800@320 正常 | LockScreen screenHeightDp<480 紧凑间距（padding 24→12、徽标 70→44、标题 30→22sp、卡片 22→10/16→12/12→8）；16384 167 小窗首屏 has_unlock_btn=True 解锁 79 项 | 515d912 | v1.17.89 |
| 扩展浮层窄视口溢出：.pv-panel 固定 width:320px，positionPanel 按 320 算 left clamp → 视口 320x600 时 right=328 被裁剪（Android widthIn+fillMaxWidth 自适应） | CSS width:min(320px,calc(100vw-16px))、max-height:min(380px,calc(100vh-16px))；positionPanel 同宽计算+clamp top；browser-e2e [4b] 2 断言；修前红 1/修后绿 2 | 6baa6f7 | ext-v0.4.65 |
| 网页自动填充唯一匹配阈值两端不一致：扩展 content.js 硬编码 score>=100（子域唯一匹配 score 84 只弹面板不自动填），Android shouldAutoFill>=80 自动回填、match.js shouldAutoFill(80) 未调用 | content.js 引入 match.js 改用 PV.match.shouldAutoFill（唯一匹配且>=80）；browser-e2e [6c] 2 断言（子域页）；修前红 1/修后绿 2 | d118703 | ext-v0.4.64 |
| WebDAV 5xx/网络异常扩展不重试（Android 重试 1 次）；错误文案 Android「下载 失败：…」带空格、临时文件动作「上传」与扩展「下载失败：…」「上传临时文件」不一致 | 扩展 request 拆 requestOnce+重试包装（默认 attempts=2，6 处非幂等 retry:false）；Android friendly 去空格+临时文件动作改「上传临时文件」+internal；共享向量 dav-error-cases 12 条两端同读；修前红 1/1，反向红 1/1 | f282ed1 | ext-v0.4.63 / v1.17.88 |
| 自动填充域名归一化端口口径两端不一致：扩展对无 scheme 非法端口（example.com:abc 等 4 例）兜底返回域名、Android 对端口超范围（:99999/:65536）不校验返回域名 | 扩展 new URL 失败后 split(':')[0] 兜底 → 解析失败返回 null；Android 只查纯数字未查 0..65535 → 增加 0..65535 校验；共享向量 match-cases +9；修前红 4/1，反向红 4/1 | 178b244 | ext-v0.4.62 / v1.17.87 |
## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2027-01-02 | A | E 旧版数据/旧配置迁移两端读码对比（0 不一致） | Android：Prefs sBool/sInt/sLong try-catch 默认、unlockUntil 墙钟→单调时钟迁移、主题/模式未知回退、VaultCrypto PVLT v1（非 v1 拒绝/迭代 10k–2M）、KdfLimits 拒恶意 KDF；扩展：getPrefs DEFAULT_PREFS 合并、theme 白名单、autoLockMin 0–240 夹取、旧明文 davPass 解锁迁移密文、pvlt.js 同 PVLT v1/10k–2M；r105 读码 |
| 2027-01-02 | B | 类别4 损坏/截断 KDBX 真机导入 4 样本（16384 v1.17.95，1339 项库） | empty 0B / trunc 800B / random 500B / badmagic 全部导入失败弹窗保持（19–20s）、点取消不崩、库不变 1339 项、vault.bin 940742B 未变、0 App FATAL；rounds-max/rounds-zero 因设备被占用未跑（blocked）；r105-b4-*.out.txt |
| 2027-01-02 | B | 设备被用户自动化占用记录（外部干扰，非 bug） | 14:32–15:00 logcat：CREATE_DOCUMENT 导出 KDBX、OPEN_DOCUMENT 导入、uiautomator 每 2–3s 密集调用、rv2000.json 800KB 推送、vault.bin 32146B→940742B（79→1339 项）；8 次 FATAL 均为 UiAutomationService 冲突（非 App），Process: com.passvault.app 计数 0；r105-final-logcat.txt |
| 2027-01-02 | A | F FLAG_SECURE 生效两端对比+真机（0 不一致，平台差异） | Android 3 Activity onCreate applyCaptureProtection，blockCapture 默认 true，开关先 apply 再写 prefs，wipe 后加回；16384 截图全黑 9087B，开关 4 轮 300ms 生效，重启保持，解锁 79 项 0 FATAL；扩展无 FLAG_SECURE API（锁定清 clearOffscreenCache）；r104-a-*.png |
| 2027-01-02 | B | 类别6 解锁会话/持久化副本安全（16384 v1.17.95） | 数据目录全扫：vault.bin 32146B 头 PVLT 01 熵 7.99 0 明文命中、sync_base.json 仅 id→hash、pv_prefs 无主密码/davPass/bioBlob、app.log 161KB/crash.log 0 命中；files 目录权限 755→恢复 700；r104-b6-scan.out.txt |
| 2027-01-02 | B | 类别6 存储损坏/权限异常（16384 v1.17.95） | sync_base.json 写坏→解锁 79 项不崩；vault.bin 截断 100B→提示「主密码错误」锁屏 0 FATAL，恢复后 79 项；files chmod 555→新建保存横幅「本地保存失败…EACCES」内存 80 项 vault.bin 未变 0 FATAL，恢复 700 后落盘重启 80 项清理回 79；r104-b6-corrupt/ro.out.txt |
| 2027-01-02 | B | 类别5 生命周期打断（16384 v1.17.95） | 解锁输入中途 Home 回前台保留 12 位掩码解锁 79 项；编辑草稿 Home 回前台保留保存 80 项；lock_min=1 后台 68s 回前台自动锁定解锁 80 项草稿丢弃；锁屏横屏解锁 79 项恢复竖屏；均 0 FATAL；r104-b5a/b/c/d.out.txt |
| 2027-01-02 | A | F 日志/崩溃不吐明文密钥两端对比+真机（0 不一致） | 扩展 src 无 console/log，Edge 探针 4 步敏感操作 0 事件 0 命中；Android 57 处 AppLog 仅计数/域名/id/错误，16384 敏感操作（显示/复制/编辑/删除/恢复/清空+异常导入）后 logcat 416KB/app.log 160KB/crash.log 780B 搜主密码/条目密码/TOTP/备注全 0；r103-a*.txt、r103-ext-console.out.json |
| 2027-01-02 | B | 类别4 异常输入：超长标题 910 字符（16384 v1.17.95） | 新建标题 910 字符 + 保存/搜索/详情完整显示 910 字符、0 FATAL；删除清空回收站回 79 项；r103-b4a.out.txt |
| 2027-01-02 | B | 类别4 异常输入：异常 Bitwarden JSON 导入（16384 v1.17.95） | 3 条（emoji+RLO+ZWSP / SQL+<script>+RTL+NBSP+BOM / 10000 字符笔记 + 空条目）全导入：密码 79→81、笔记 +R103-LONG10K（详情截断 2006 字符）、详情逐字符保留、0 FATAL、日志 0 敏感；清理回 79 项；r103-b4b*.out.txt |
| 2027-01-02 | B | 类别8 回归暴力 3 条（16384 v1.17.95） | v1.17.89 小窗 480x800@420 锁屏解锁按钮 (64,592,416,724) 屏内可解锁；v1.17.95 坏配置 theme_color=int 冷启动到锁屏不闪退解锁 79 项；第 78/82 轮超长截断（910 标题/10K 备注 2006 字符）；均 0 FATAL，恢复 900x1600@320/prefs/79 项；r103-b8b*.out.txt、r103-b8c.out.txt |
| 2027-01-02 | B | 类别6 旧配置缺失/非法值/只读（16384 v1.17.94） | 删 pv_prefs.xml、theme_color=nonexistent+theme_mode/app_icon=bogus+lock_min=-5+clip_clear_sec=999、只读 444 冷启动均解锁 79 项 0 FATAL 主题回退默认；chmod 444 后切主题仍落盘（rename 替换）；r102-b6a/b/d*.out.txt |
| 2027-01-02 | B | 类别6 SAF 0 字节导出回退（16384 v1.17.94） | 导出 Bitwarden JSON：SAF 占位 passvault-20270102 (10).json 0B→回退 MediaStore passvault-20270102-131310.json 40162B 96 items（sha256 bbaf569d…）可解析、0 FATAL；r102-b6e*.out.txt |
| 2027-01-02 | B | 类别1 monkey 2000 第 4 次（16384 v1.17.94） | Events injected 2000/86.8s/EXIT=0、0 FATAL/ANR、回前台 79 项；vault.bin 被改写（5868a931→d8abba1b）→ 备份还原 5868a931 解锁 79 项；r102-b1-monkey.log、r102-b1-logcat.txt |
| 2027-01-02 | A | E 外部 KeePass 库 id 对齐（修复后两端语义一致） | 两端读码+共享向量：无 PV_Id→hex、空白 PV_Id→uuid（kotlinBlank=Kotlin ifBlank）、item.id→uuid Java UUID.fromString 宽松（JDK21 21 样本两端一致）；带空格 PV_Id 仍为 kotpass trim 阻塞（未修候选） |
| 2027-01-02 | A | C 配置/偏好保存×清空并发跨端对照（修复后语义一致） | 两端读码+测试：扩展 config-save/prefs-save/clear-local/sync 经 withVaultWriteLock 串行、await clear、setSessionChecked 代数核对（[8.5][8.6] service-worker 316 通过）；Android wipeLocal 加 wipeEpoch 6 处核对+commit+先 lock 再 wipe；锁定但未清空仍记住远端新密码 |
| 2027-01-02 | B | 类别7 真实 WebDAV 同条目改标题/改密码（16384 v1.17.93 + 扩展 0.4.70） | mock 18601：Android 12:36:09.702 保存改密码 B7Pass1! → 扩展 12:36:11.216 改标题 R101-B7-EXT → 扩展 sync up-to-date 97 → Android 12:36:11.799 合并 98 → PUT 98；远端主条目 R101-B7-EXT(B7Pass0!)+冲突副本(B7Pass1!)，数据不丢（r101-b7-a3/a4/ext.log） |
| 2027-01-02 | B | 类别9 扩展专属暴力第 4 次（dist 0.4.70 + Edge headless + mock WebDAV 代理） | popup 开关 ×10 10/10、主题 dark/light/system ×10 10/10、options 可读 dark、reload ×5 5/5、首次 GET 503 自动重试 pv:sync ok up-to-date（kdbxGet 2/503 1）、远端 KDBX 可解密含 Local Test；7/7 passed（r101-bf-ext.log） |
| 2027-01-02 | 端到端 | 类别8 界面脚本（新建 TOTP→动态码→编辑→删除→回收站恢复） | 16384 v1.17.93：R101-E2E（TOTP）新建 80 项→动态密码 381629/2s→改 R101-E2E-ED（489383/17s）→删除 79→回收站恢复 80 项→清理还原 79 项；0 FATAL（r101-e2e-*.xml、r101-e2e.log） |
| 2027-01-02 | A | D WebDAV MOVE 不可用回退跨端对照（除校验外一致） | 两端读码：COPY 备份→PUT tmp→PROPFIND 复核→MOVE→失败回退条件 PUT→DELETE tmp→校验回滚；412 文案/回滚文案/临时文件清理/备份失败不拿旧 .bak 一致（扩展 webdav [8] + Android WebDavClientTest 405/500 回退）；差异仅日志与并行/顺序（平台差异） |
| 2027-01-02 | B | 类别2 连点保存×20（16384 v1.17.92） | 新增 R100-DBL 后连点保存 20 次（0.12s 间隔）→ 主页 80 项、搜索 R100-DBL 仅 1 项；余击落同步按钮横幅「同步失败：未配置 WebDAV」不崩（r100-b2-*.xml） |
| 2027-01-02 | B | 类别4 异常输入（200 字符搜索，16384 v1.17.92） | 搜索框输入 200 个 a → 「0 项」不崩 → 清空回 80 项（r100-b4-1-long200.xml、r100-b4-2-clear.xml） |
| 2027-01-02 | B | D 未配置 WebDAV 点同步 + I Android 自动填充服务识别（16384 v1.17.92） | 本地模式点同步横幅「同步失败：未配置 WebDAV」不崩（r100-d3-sync.xml）；dumpsys autofill defaultService=com.passvault.app/.autofill.PassVaultAutofillService、Service Label=PassVault 自动填充 |
| 2027-01-02 | 端到端 | 类别8 界面脚本（新建 TOTP→动态码→编辑→删除→回收站恢复） | 16384 v1.17.93：R100-E2E（TOTP）新建 80 项→动态密码 539036/30s→改 R100-E2E-ED（539036/15s）→删除 79→回收站恢复 80 项→还原 79 项基线；0 FATAL（r100-e2e-*.xml、r100-e2e-logcat.txt） |
| 2027-01-02 | A | I 登录保存提示决策设计差异（不改） | 读码+共享向量：保存开关 Android browserSave/browserUpdate 默认 false（Disabled/CreateBlocked/UpdateBlocked）vs 扩展无开关总是弹条；空账号 Android MissingAccount 需确认页补填 vs 扩展保存条显示（未填写账号）并允许保存；账号 320/密码 4096 上限为 Android 单端防御；均属平台交互/单端防御差异（r99-red/green-*.log） |
| 2027-01-02 | B | 类别9 扩展专属暴力第 3 次（dist 0.4.68 + Edge headless + mock WebDAV 代理） | popup 开关 ×10 10/10、主题 dark/light/system ×10 10/10、options 可读 dark、reload ×5 5/5、首次 GET 503 自动重试 pv:sync ok up-to-date（kdbxGet 2/503 1）、远端 KDBX 可解密含 Local Test；7 断言全过（r99-bf-ext.log） |
| 2027-01-02 | B | 类别1 monkey 3000（第 3 次，16384 v1.17.91） | 首跑注入 EINVAL 失败 44 行已杀；重跑 Events injected 3000 / 46.76s / flips=5 / EXIT=0、logcat 0 FATAL/ANR、vault 被改写（3ffb0e75→0a5cee89）→ 备份还原 79 项本地模式（r99-b1-monkey3b.log、r99-b1-logcat.txt） |
## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
| 2027-01-02 | KDBX 外部库字段值前后空白 Android 被裁剪：kotpass 0.13.0 解析 XML 对字段值 Kotlin trim（Title/Notes/UserName/自定义/明文密码/PV_Id customData）；扩展 kdbxweb 保留（第 102 轮带空格 PV_Id Android 丢空格） | r87-probe-kdbx.mjs；r102 CrossEndKdbxIdTest | P2，阻塞：上游 kotpass 0.13.0 无修复、换解析器超单轮（第 89–105 轮评估仍不可修）；最早可修轮次：待上游发版 |

## 下轮建议（每轮开场必看，最新在最上面）
> 每轮结束把「下轮建议主攻维度 + 具体候选」写在这里，并删掉上一轮那行（只保留最近 1~2 条建议，避免堆积）。
> **开场第 1 步除了读台账，必须读这一节并优先按它执行**；如果本轮换了方向，要在覆盖记录里写明原因。
| 轮次 | 建议主攻 | 具体候选 / 理由 |
|---|---|---|
| 第 105 轮后 → 第 106 轮 | 主线 A：按 --next 重排（I 低 API ⬜ 仍 blocked；优先 E 旧版数据目录多版本连续升级、D 输入法遮挡/软键盘切换、B 损坏/截断 KDBX KDF 极端值） | 本轮 E 旧数据/旧配置迁移读码对比完成（0 不一致）；真机迁移/升级未做（设备被占用），下轮补 |
| 第 105 轮后 → 第 106 轮 | 类别 4 KDF 极端值（rounds-max/rounds-zero）+ 类别 5/D 输入法遮挡（本轮 blocked 续），设备空闲时先做 | 本轮类别 4 完成 4/6 样本；KDF 极端 2 样本 + 类别 5 因设备被用户占用未跑 |

## 索引（子项级覆盖地图；永不归档）
> 这张表**永不归档**，是判断「哪些做过、哪些没做」的唯一依据。
> **关键规则：不能因为某个大维度做过一次就打成「已覆盖」**——每个维度拆成子项，逐项写状态和最后轮次。
> 状态取值只有三种：`✅ 已验证`（有证据）/ `◐ 部分`（只做了部分子项）/ `⬜ 未覆盖`。
> **选向时看的是子项**：优先挑 `⬜` 和 `◐` 里最久没碰的那种，而不是看大维度。
> **重复检测**：即使某子项标 `✅`，也要写「最后轮次」；超过 6 轮没复测的，下轮应安排一次回归（防回归/防长期未测）。

| 维度 | 子项 | 状态 | 最后轮次 | 证据 / 备注 |
|---|---|---|---|---|
| A 功能正确性与边界 | 条目/分组 CRUD、回收站恢复 | ✅ | 第 78 轮 | 第 78 轮 删除确认框超长标题截断（5000→40+…按钮可见）、连点保存 20 次不重复、删除入回收站（round-20270101-2009/）；16384 v1.17.80：r21-login 绑定 Chromium 同名同账号弹合并→79 项不变字段保留；不同标题/账号不弹窗；导出 androidPackage+androidAppName 保留（round-20270101-1805/）；第 70 轮绑定应用图标+名称；第 63 轮 CRUD/回收站 |
| A | 搜索排序、密码生成器 | ✅ | 第 82 轮 | 第 82 轮排序/手动排序/pwgen/audit 两端对比一致（moveNote 原位 guard 差异 UI 不可达）；第 62 轮搜索关键词 JS trim 口径对齐（0e4c8ab v1.17.67，search-cases 19 条）；PwGen gen(0) 第 51 轮 |
| A | 自动填充匹配规则 | ✅ | 第 99 轮 | 第 99 轮 登录保存决策共享向量 login-save 19 条（空白密码/更新标签对齐，反向红 10/1）；第 98 轮 聚焦字段配对 autofill-pairing 20 条（反向红 12/1），无 form 多组只填配对组；第 94 轮 shouldAutoFill 阈值对齐（[6c] 反向红 1）；第 76 轮 login-account 36 条；第 75 轮 loginOrigin 28 条；第 74 轮 classifyField 28 条；第 59 轮 match-cases |
| A | TOTP 生成与倒计时 | ✅ | 第 58 轮 | 回归 479 全量：CrossEndTotpTest 162 条+normalized 13 条；16384 v1.17.64 解锁首页 78 项（r58 3 条带空格 secret 入库）；第 57 轮；第 55 轮 |
| A | 导入导出（KDBX/JSON/CSV） | ✅ | 第 87 轮 | 第 87 轮 KDBX 解码 updatedAt 外部时间/PV 时间解析对齐 Android（kdbx-decode-meta 共享向量 6 条 step20，ext-v0.4.58）；第 82 轮 CSV 导入 14 检查点两端对比一致；第 79 轮 Bitwarden JSON 导出整秒时间戳/空串 tag 对齐（v1.17.83）；第 73 轮往返；第 70 轮 |
| A | Bitwarden 登录/两步验证/拉取/推送/退出 | ✅ | 第 77 轮 | 第 77 轮 API 拉取字段清洗对齐 JSON 导入/扩展（BwImport JsText.isBlank + 文件夹非空串，BwImportMappingTest 双路径一致，反向红 1）；超期回归 BwTokenExpiryTest 随全量 512 通过；第 55 轮；folderId 第 47 轮 |
| A | 安全体检各项判定 | ✅ | 第 86 轮 | 第 86 轮 audit.js vs SecurityAudit.kt 15 检查点一致+16384 弹窗 79/62/1/15/37/78 = 扩展 audit 解 vault.bin 一致（round-20270102-0043/）；第 59 轮 超期回归 481 全量：audit 共享样本随全量通过；第 50 轮 16384 v1.17.56 安全体检页面正常（r50-03）；第 34 轮 isWeak 对齐 9fbb941 |
| A | 列表摘要/预览/详情行/标题回退两端一致 | ✅ | 第 82 轮 | 第 82 轮 detailDisplay 详情超长文本截断 2000 码点共享向量 detail-display-cases 8 条两端同读（1MB 备注 ANR 修复）；第 78 轮 dialogTitle 截断；第 72 轮 markdown 图片 id；第 70 轮绑定应用 |
| A | 设置项生效与持久化 | ✅ | 第 70 轮 | 16384 v1.17.73：安全页显示「复制时标记为敏感内容」开关默认关（prefs 无 clip_sensitive_tag）；第 67 轮 dav_url 清洗；第 66 轮；第 52 轮 |
| B 畸形与恶意输入 | 畸形 JSON / Bitwarden 导入 | ✅ | 第 56 轮 | .pvault item 级畸形类型 28 条共享向量两端同读（扩展 vault-ops 203 + sw 300、Android InteropPvaultTest 7）；顶层类型第 55 轮；原型键第 54 轮 |
| B | Markdown/图片引用 O(n²) fuzz | ✅ | 第 64 轮 | 回归 488 全量：MarkdownTest O(n²) 线性用例过；共享向量 note-markdown 10→25 条（BOM/NBSP/全角空格/U+001C/U+2028）两端同读，Md.plain/build 空白口径对齐扩展；第 3 轮 |
| B | 损坏/截断 KDBX、KDF 极端值 | ✅ | 第 41 轮 | 16384 v1.17.49 导入 500B 截断样本 toast 报错不崩、条目仍 48（r41-13/14）；CorruptKdbxTest 全量 455；kdbx-roundtrip [9]；KDF 上限第 24 轮 |
| B | 压缩炸弹、重复 UUID、超长字符串 | ✅ | 第 103 轮 | 第 103 轮真机 16384 v1.17.95：标题 910 字符保存/搜索/详情完整、异常 JSON 10000 字符笔记导入详情截断 2006 字符 0 FATAL（r103-b4a/b4b2）；dup-uuid/压缩炸弹随全量单测通过（CrossEndDupUuidTest、CorruptKdbxTest）；第 18 轮 |
| B | emoji/零宽/RTL/组合字符 | ✅ | 第 103 轮 | 第 103 轮异常 JSON 导入（emoji+U+202E+U+200B 标题、SQL+<script>、RTL+NBSP+BOM 备注、自定义字段 x\u200B）16384 详情逐字符保留 0 FATAL（r103-b4b3-weirddetail.txt）；第 34 轮 audit 弱密码 |
| B | 畸形 TOTP secret / base32 填充 | ✅ | 第 58 轮 | 带空格普通 secret 归一化两端同规则（normalized 13 条共享向量两端同读，反向红 3）；Steam Base64 无 padding 10 条两端一致；%FF/负时间第 57 轮；第 37 轮 |
| C | 慢 WebDAV 同步 × 清空本机数据 | ✅ | 第 101 轮 | 第 101 轮回归 service-worker 316 通过：[8.5] 同步中清空 [8.6] 配置/偏好×清空+剪贴板 alarm；第 54 轮；第 45 轮；6ec6cda 第 4 轮 |
| C | 配置/偏好保存 × 清空并发 | ✅ | 第 101 轮 | 第 101 轮两端对比修 Android 6 处 setSyncPass 写回+wipe commit+先 lock 再 wipe（c391be9）与扩展清空取消剪贴板 alarm（4de60a9），反向红 1/1；service-worker [8.6] 316 通过；第 4 轮 6ec6cda |
| C | 解锁中重复提交、锁定/切换库 | ✅ | 第 75 轮 | 回归 16384 v1.17.75：force-stop 冷启动→输主密码→解锁连点 3 次→仅进一次首页 77 项 0 FATAL（r75-triple-home.xml）；第 68 轮；第 64 轮 |
| C | 扩展重载/浏览器重启状态恢复 | ✅ | 第 73 轮 | 回归扩展全量 1585（service-worker 305 含 [8.8] 会话持久化：不含明文/重启恢复/锁定清除/损坏回锁定）；browser-e2e 80 锁定→解锁图片仍加载；第 69 轮；第 66 轮 |
| C | Android 切后台被系统杀掉再回来 | ✅ | 第 76 轮 | 回归 16384 v1.17.76：force-stop 冷启动锁屏 4 文本 → 解锁首页 77 项 0 FATAL（r76-cold-lock/r76-cold-home.xml）；第 69 轮；第 67 轮 |
| C | 双端同时改同一条目/分组 | ✅ | 第 101 轮 | 第 101 轮真实 WebDAV 同条目改标题/改密码：主条目 R101-B7-EXT+冲突副本 R101-B7 (冲突副本 01-02 12:36) 数据不丢（r101-b7-a4.log）；第 83 轮同时删除同一条目；第 82 轮删除 vs 编辑；第 80 轮冲突副本 1 条 |
| D 环境与异常 | WebDAV MOVE 不可用回退 | ✅ | 第 100 轮 | 第 100 轮 上传后回读校验共享向量 upload-verify 11 条两端同读（扩展 64 字节/gzip 头放行修 >64+仅魔数，反向红 1）；MOVE 失败回退条件 PUT/清理 tmp 两端读码一致；第 1 轮 ext-v0.4.23 临时文件清理回归 |
| D | 未配置 WebDAV 点同步 | ✅ | 第 100 轮 | 第 100 轮 16384 v1.17.92 本地模式点同步横幅「同步失败：未配置 WebDAV」不崩（r100-d3-sync.xml）；第 1 轮 toast 不崩溃 |
| D | SAF 导出权限（0 字节） | ✅ | 第 102 轮 | 第 102 轮 16384 v1.17.94：SAF 占位 0B（passvault-20270102 (10).json）→回退 MediaStore 40162B 96 items 可解析 0 FATAL（r102-b6e-export.json、r102-b6e2.out.txt）；第 5 轮 MediaStore 兜底 |
| D | 断网/弱网/超时/远端 5xx | ◐ | 第 99 轮 | 第 99 轮 16384 v1.17.92 mock 代理：首次 GET 500→重试、慢响应 4s 成功、持续 502 失败提示不崩、恢复同步成功（r99-proxy.log、r99-b5c-*.xml）；第 96 轮 503 重试（r96-proxy-run1.log）；第 93 轮扩展 5xx 重试（dav-error 12 条）；第 81 轮 mock 停→恢复 PUT |
| D | 令牌过期、存储只读/写满 | ◐ | 第 98 轮 | 第 98 轮类别6 只读变体：vault.bin 444 保存成功 81 项（rename 替换）、vault.bin.tmp 444 横幅 EACCES 不崩→删 tmp 重存成功、logs 555 正常（r98-b6*.py）；第 94 轮 chmod 555 files→EACCES→755 重存；第 91 轮 tmpfs 8K 写满；第 90 轮 files 写满 ENOSPC；令牌过期随全量 529 |
| D | 系统时间跳变、跨时区 | ✅ | 第 51 轮 | 回归 16384 v1.17.57：输错 5 次冷却→改时间 +1h 仍「请 18 秒后再试」→auto_time 恢复后到期解锁 63 项（r51-40..42）；第 41 轮 ±1h 不绕过/不延长 |
| D | 输入法遮挡、软键盘切换 | ✅ | 第 42 轮 | 回归 16384 v1.17.50：搜狗键盘 mInputShown=true 解锁按钮上移 1046 可点解锁 48 项（r42-21..23）；第 32 轮；xime 全屏键盘回车解锁第 16 轮；仅模拟器两种输入法 |
| E 升级与迁移 | KDBX 3.1/4.0 旧库两端读取 | ✅ | 第 48 轮 | 回归：扩展 kdbx.decode kdbx31/kdbx40/kdbx31-external 与 Android CrossEndInteropTest 期望逐项一致（r48-oldlib-pwgen-search.txt ALL OK）；全量 464 通过；第 24 轮 |
| E | 外部 KeePass 库 id 对齐 | ✅ | 第 102 轮 | 第 102 轮修 3 项：无 PV_Id 二进制映射 entryId（readBinaries/encode 保留 img-/att-）、空白 PV_Id 回退 hex（kotlinBlank）、uuidForItemId 复刻 Java UUID.fromString 严格/宽松；共享向量 kdbx-id-* 21+3+2 两端同读（kdbx-roundtrip 338、CrossEndKdbxIdTest 2）；带空格 PV_Id kotpass trim 阻塞（未修候选） |
| E | 旧配置字段缺失默认值 | ✅ | 第 102 轮 | 第 102 轮真机 16384：删 prefs/非法值/类型错误/只读 4 变体；theme_color int 启动闪退修复（Prefs sStr/sBool/sInt/sLong 31 处收口，PrefsTypeSafeTest 2 反向红 1）；r102-b6*.out.txt |
| E | 覆盖安装保留数据（install -r） | ✅ | 第 101 轮 | 第 101 轮回归 16384：v1.17.93/171→v1.17.94/172 install -r 保留 79 项解锁 0 FATAL；第 67 轮；第 66 轮 |
| E | 扩展目录原地热覆盖后状态不丢 | ✅ | 第 61 轮 | 雨见 0.4.51→0.4.52 覆盖 16 文件 cmp 一致（备份 0.4.51，exclude_matches/crx-shim/.crx_storage_patch 保留，runtime 0.4.52）；第 56 轮；第 55 轮 |
| E | 卸载重装清数据后首启 | ✅ | 第 60 轮 | 16384 v1.17.65：主密码未知→pm clear→首启建库(<主密码>)→导入 r56 备份 90 items（73 密码）；基线变更：丢失 r57-r59 12 条测试条目；第 57 轮；第 49 轮 |
| E | 降级安装行为 | ✅ | 第 52 轮 | 回归 16384：v1.17.58/136 → install -d v1.17.57/135 成功→解锁保留 67 项本地模式 0 FATAL（r52-30）→install -r 升回 v1.17.58/136；第 19 轮 v1.17.34→33 |
| E | 旧版数据目录多版本连续升级 | ✅ | 第 20 轮 | 16384 卸载重装 v1.17.24→建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步解锁 1 项 fatal 0（r20-v117*-home.xml） |
| F | 清空数据后会话不复活 | ✅ | 第 101 轮 | 第 101 轮回归：wipeLocal 加 wipeEpoch+先 lock 再 wipe+Prefs.wipe commit（c391be9），扩展 [8.5] 并发清空 316 通过；第 97 轮两端读码 0 不一致；第 2 轮并发清空 |
| F | 剪贴板定时清除 | ✅ | 第 70 轮 | 16384 v1.17.73：默认不打敏感标记（prefs 无 clip_sensitive_tag）复制 r70pass 粘贴成功（ClipSensitiveTagTest 2）；第 65 轮 59s 清空；force-stop 第 48 轮 |
| F | 切后台/锁屏自动锁定 | ✅ | 第 68 轮 | 回归 16384 v1.17.72：注入 lock_min=1→HOME 后台 81s（13:32:34→13:33:55）→回前台锁屏 4 文本（r68-relock.xml）；第 49 轮 |
| F | 锁定后自动填充立即失效 | ✅ | 第 67 轮 | 回归 16384 v1.17.72：force-stop 后 Chromium 点密码框仅「解锁 PassVault/点击解锁」→ 点击进解锁页（r67-autofill-locked/unlock-auth.xml）；第 50 轮 |
| F | 日志/崩溃不吐明文密钥 | ✅ | 第 103 轮 | 第 103 轮两端读码+真机：扩展 src 无 console/log、Edge 探针 4 步敏感操作 0 事件 0 命中；Android 57 处 AppLog 仅计数/域名/id/错误，16384 敏感操作后 logcat 416KB/app.log 160KB/crash.log 780B 0 命中（r103-a*.txt、r103-ext-console.out.json）；第 5 轮 AppLog 扫描 |
| F | 导出文件权限与落盘位置 | ◐ | 第 98 轮 | 第 98 轮导出 Bitwarden JSON 40674B/41114B 落 /sdcard/Download 777（r98-b4-export.json、r98-e2e-export.json，特殊字符逐字符一致）；第 94 轮 40162B 96 items 777 root:root（0B SAF 占位）；写满时明确错误 toast 不崩；第 77 轮 SAF；权限位不可深测 |
| F | FLAG_SECURE 生效 | ✅ | 第 104 轮 | 第 104 轮两端对比+16384 真机：MainActivity/AutofillAuthActivity/BrowserSaveActivity onCreate applyCaptureProtection 默认 true，设置开关 4 轮 300ms 内生效、重启保持（截图全黑 9087B / 可见 231846B）；扩展无等价 API 仅锁定清缓存；r104-a-*.png；第 5 轮 |
| F | 内存残留密钥、TOTP 窗口容错 | ✅ | 第 90 轮 | 第 90 轮 TOTP 两端对比：code/remaining/normalize 共享向量 162+15+13 一致；hasTotp 空白口径两端对齐（totp-blank-cases 14 条，反向红 2/1）；OTP 聚焦过滤/徽标映射对齐（browser-e2e [6b]，反向红 7）；16384 动态码 830580→939907；内存残留密钥：JS/JVM 字符串不可清零（第 33 轮已知限制） |
| F | 解锁会话持久化副本安全（加密/清除） | ✅ | 第 104 轮 | 第 104 轮 16384 全扫：vault.bin 熵 7.99 头 PVLT 01 0 明文、sync_base 仅 hash、prefs 无敏感、logs 0 命中；sync_base 损坏/vault 截断/files 只读均不崩，恢复后 79 项；锁定不持久化（force-stop 需重解锁）；r104-b6-*.out.txt；第 7 轮 [8.8] |
| G | 导出→导入→再导出字段一致 | ✅ | 第 88 轮 | 第 88 轮 KDBX 导出→扩展 decode/encode→导入→再导出 DIFF=0 96 items（round-20270102-0156/）；第 79 轮 Bitwarden JSON 整秒时间戳 .000Z+空串 tag 对齐（bw-export-cases.json）；第 73 轮 94 items 往返 fieldsDiffs=0；第 69 轮；第 66 轮 |
| G | 畸形数据两端解析一致 | ✅ | 第 84 轮 | 第 84 轮 Bitwarden JSON 导入两端对比（interop.js 129–257 vs Interop.kt 142–266）一致：BOM/encrypted/items 非数组拒绝、type 1–4 字段与 secret 映射、parseIsoMillis、skipped（round-20270101-2342/）；第 78 轮 entries-validate 11 条+dialog-title 7 条共享向量；第 71 轮 pvault-weird |
| G | 两端同时改不同条目后合并 | ✅ | 第 88 轮 | 第 88 轮真实 WebDAV 双端并发新增不同条目：Android r88-android-new × 扩展 r88-ext-new→合并 local=98 remote=97 merged=98 PUT 17725B 远端 98 items 无冲突副本（round-20270102-0156/）；第 84 轮 412 并发 PUT；第 77 轮；第 67 轮；第 60 轮 |
| G | 两端同时改同一条目冲突处理 | ✅ | 第 101 轮 | 第 101 轮真实 WebDAV 同条目并发：Android 改密码 B7Pass1!×扩展改标题 R101-B7-EXT→远端 98 items 主条目(B7Pass0!)+冲突副本 1 条(B7Pass1!)，密码修改记录保留；第 85 轮 merge-cases 17 组共享向量；第 83 轮同时删除同一条目；第 82 轮删除 vs 编辑 |
| G | 字节级往返 + 保存-重开-再保存幂等 | ✅ | 第 87 轮 | 第 87 轮 KDBX 解码 updatedAt 外部修改/回收站时间对齐 Android（kdbx-decode-meta 6 条，反向红 1，ext-v0.4.58）；第 81 轮 isMarkdown 往返对齐（b27c3a0）；16384 v1.17.75 导出 KDBX 17101B→扩展往返 idem=true→再导出 diffs=0 二进制保留（verify-r75-rt*.txt） |
| G | .pvault 扩展↔Android 解密往返 | ✅ | 第 89 轮 | 第 89 轮 32188B 96 items 往返 DIFF=0 rev/updatedAt 一致（round-20270102-0226/）；第 80 轮两端对比+32034B 往返 79 项（r80-mainA-pvault）；第 74 轮 31455B 94 items idem（verify-r74-pvault）；第 71 轮 |
| H 规模与性能 | 2000 条库两端性能基准 | ✅ | 第 68 轮 | 复测 bench-ext.mjs（bench-ext-r68.txt）：listItems 8.9ms/查询 4.8ms/audit 8.4ms/match 25.1ms/JSON 19.4/27.1ms/CSV 13.6/40.8ms/kdbx encode 480.8ms/decode 621.0ms；与第 53 轮同量级；见性能基线 |
| H | 批量导入 500 条、大附件 | ✅ | 第 86 轮 | 第 86 轮 1000 条批量导入 252335B 约 4.05s→1079 项、搜索/体检/滚动正常、PSS 129MB(1.6×)、无 FATAL（round-20270102-0043/）；第 82 轮 1MB 备注导入 80 项成功；详情渲染 ANR 已修 detailDisplay 截断（Native 546MB→10.4MB，v1.17.84）；12MB 附件跨端往返 sha256 704821f4 第 19 轮；500 条批量导入第 13 轮 |
| H | APK 冷启动、常驻内存峰值 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：冷启动 TotalTime 729ms（r50-15）；第 49 轮 861ms；第 48 轮 478/340ms；第 13 轮 1220ms/PSS 68.7MB |
| H | UI 卡顿（jank）观察 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：gfxinfo 121 帧 janky 5(4.13%)、50th 17ms/90th 18ms/95th 29ms/99th 93ms、Missed Vsync 1（r50-gfxinfo.txt）；第 19 轮 137 帧 6(4.38%) |
| I 兼容性与手工 | Android 自动填充服务识别 | ✅ | 第 100 轮 | 第 100 轮 dumpsys autofill defaultService=com.passvault.app/.autofill.PassVaultAutofillService、Service Label=PassVault 自动填充；第 1 轮 dumpsys autofill |
| I | 真实 Edge/Chrome/雨见自动填充（iframe/多表单/动态渲染） | ◐ | 第 98 轮 | 第 98 轮 两端读码+16384 Chromium 真机：无form多组修前 4 框全填→v1.17.91 只填第二组；两 form/单表单/验证码页回归通过；iframe all_frames 平台差异；动态渲染两端等价；雨见真机仍未点测（r98-nf*-filled.xml、r98-v91-*.xml）；第 92 轮 normalizeDomain 端口边界（向量+9） |
| I | 保存提示条、密码生成器插入 | ✅ | 第 99 轮 | 第 99 轮 登录保存决策跨端对比：空白密码（NBSP/U+2007/U+202F/BOM）两端统一 JS trim 判空、更新补浏览器标签对齐（login-save 19 条，反向红 10/1）；第 98 轮 多表单配对（[5c]）；第 52 轮 fill-e2e 保存提示条/生成器插入；第 10 轮 [5b] |
| I | 深色模式、字体放大、TalkBack | ◐ | 第 96 轮 | 第 96 轮 fontScale 1.5/2.0 真机：锁屏解锁按钮首屏可见、主页 79 项/搜索/详情/编辑无溢出，0 不一致（sp vs 固定 px 平台差异，r96-font*-lock.xml/r96-f20-*.xml）；TalkBack 模拟器无 app 未测；第 91 轮深色主题修 ext-v0.4.60 |
| I | 横竖屏/分屏/小窗、不同 DPI | ◐ | 第 95 轮 | 第 95 轮跨端对比：扩展窄视口 320x600 浮层溢出修 0.4.65（[4b] 反向红）；Android 480x800@420 锁屏首屏无解锁按钮修 v1.17.89（真机 True）；900x1600@480/480x800@320 对照；第 90 轮 1600x900 横屏（r90-rot-land）；分屏 blocked 第 21 轮 |
| I | 真实 Chrome/短信/微信触发自动填充 | ◐ | 第 94 轮 | 第 94 轮 网页自动填充阈值对比修（content.js 100→80，[6c] 反向红 1）；16384 v1.17.88 已装 79 项（Chrome/短信/微信未点测）；16384 v1.17.85 Chromium otp.html 验证码框：无 TOTP 不弹（fillCandidates）、r21-login+TOTP 只弹它填入 300875；第 77 轮后 锁定态内联解锁回填+picker（r81-after-unlock/r81-filled-multi.xml）；短信/微信缺 App |
| I | 低 API 级别模拟器抽查 | ⬜ | — | blocked：第 103 轮复核 MuMuManager VM0/VM1 均 Android 15.0，无低 API 模拟器（第 26/91/94/103 轮复核）；第 92 轮 offline |
| J 发布产物验收 | zip/apk digest + 签名 + 版本号 | ✅ | 第 101 轮 | ext-v0.4.70 zip 257033B c67f0309… = Release digest；v1.17.94 APK 10476035B 6811bf24… = Release digest、签名 a071dacd…；CI 53249110853/53249110673 success；16384 171→172 保留 79 项 |
| J | 解压清单无多余文件、雨见目录与 dist 字节一致 | ✅ | 第 101 轮 | 雨见 0.4.70：发布包 16 文件覆盖后 16/16 非 manifest 字节一致、manifest 0.4.70 保留 exclude_matches/key(392)、crx-shim.js/.crx_storage_patch 保留、runtime 0.4.70（备份 0.4.69）、解压 vs dist 17/17（rainsee-0.4.70.txt） |

**覆盖率速查（每轮更新）**：✅ 已验证 56 项 / ◐ 部分 7 项 / ⬜ 未覆盖 1 项（共 64 子项）；**加权未覆盖率 7.0%**（⬜ 计 1、◐ 计 0.5），上限 25%。优先补 ⬜（1 项），其次把 ◐ 的 7 项补成 ✅。

## 代码线索（待真机验证，不算 bug）
> 只有读代码产生的猜想（还没真机复现的）**只能写这里**，不许写进「已修问题」。
> 状态：待设计 / 已设计待跑 / 跑过无异常 / 已验证为 bug（转已修问题）

| 日期 | 来源 | 线索 | 转成的场景 | 状态 |
|---|---|---|---|---|
| 2027-01-02 | 读码（两端对比） | 同页多 <form> 保存路径：扩展 collectLoginFromScope 取提交表单最近组（[5c] 已锁），Android BrowserFields.add 遇不同 form group 置 invalid→build() 返回 null 不提供保存（BrowserLogin.kt:99-111）；Chromium onSaveRequest 结构是否含多 form 未验证 | 真机两 form 页提交第二组看是否弹保存提示 | 待设计 |
| 2027-01-02 | 读码+共享向量 | 扩展测试套件未读 interop/merge-cases.json（MergeCrossEndTest 注释称两端同跑，browser-ext/test 无引用）；临时脚本 r85-merge-ext.mjs 跑扩展 mergeVaults 17/17 一致；skippedRemoteIds 扩展无对应（entryToItem 不抛，未触发） | 扩展 test 补 merge 共享向量回归（防漂移） | 待设计 |


## flaky 用例
| 用例 | 现象 | 处理 |
|---|---|---|
| 第 90 轮 browser-e2e [6b] 新断言 | 新加断言首跑因 focusin/autoSync 时序重试（非产品 flaky；改真实鼠标点击+[6b] 期间 autoSync=false 后稳定） | 测试已改稳定；第 91 轮全量 3 次首跑即绿 |
| 第 91 轮 | 无 flaky（扩展 1789 全绿 3 次首跑、Android 524 全绿） | — |
| 第 92 轮 | 无 flaky（扩展全量 4 次首跑即绿 1789/1798、Android 524 全绿；ext-v0.4.61 CI 失败为提交顺序非 flaky） | — |
| 第 93 轮 | 无 flaky（扩展全量 1798→1817 多次首跑即绿、Android 524→525 全绿）；类别 9 脚本首跑 9a 断言写法 bug（JSON.parse().then）非产品问题，修正后 7/7 | — |
| 第 94 轮 | 无 flaky（扩展全量 1819 首跑即绿、Android 525 全绿） | — |
| 第 97 轮 | 无 flaky（扩展全量 1826 首跑即绿、Android 527 全绿） | — |
| 第 98 轮 | 无 flaky（扩展全量 1826→1847 多次首跑即绿、Android 527→529 全绿） | — |
| 第 99 轮 | 无 flaky（扩展全量 1867 首跑即绿、Android 530 全绿）；类别1 monkey 首跑注入 EINVAL 失败 44 行已杀重跑 3000 正常，非产品问题 | — |
| 第 100 轮 | 无 flaky（扩展全量 1879 首跑即绿、Android 531 全绿） | — |
| 第 101 轮 | 扩展 postfix 全量 browser-e2e 失败「等待超时：设置页显示版本」：bump manifest 0.4.69→0.4.70 与后台全量并发（dist 0.4.69 vs manifest 0.4.70）；重建 dist 后最终全量 1882 全绿（r101-final-ext.log）；非产品 flaky | — |
| 第 102 轮 | 无 flaky（扩展全量 1917 首跑即绿、Android 536 全绿） | — |
| 第 103 轮 | 无 flaky（扩展 1917 首跑即绿、Android 536 全绿） | — |
| 第 104 轮 | 无 flaky（扩展 1917 首跑即绿、Android 536 全绿） | — |
| 第 105 轮 | 无 flaky（扩展 1917 首跑即绿、Android 536 全绿） | — |

## 性能基线
| 指标 | 值 | 设备/版本 | 日期 |
|---|---|---|---|
| **第 104 轮 · 1339 项真实规模库基线（2027-01-02 首次建立）** | 冷启动 413ms（锁屏态）/ 解锁后 PSS 98.5MB（Java 11.0MB / Native 23.8MB）/ 搜索 github 2.63s→30 项 / 滚动 15 次 322 帧 janky 0（0.00%，legacy 49%）；库结构 30 文件夹三层嵌套，60% login/25% note/8% card/4% identity/3% custom | v1.17.95 / 16384 | 2027-01-02 |
| 2000 条导入耗时 | 6.9 秒（rv2000.json 782KB，79→1339 项，同名条目合并） | v1.17.95 / 16384 | 2027-01-02 |
| 1079 项库（第 86 轮 1000 条批量导入后） | 导入 4.05s / 主页 1079 项 / 搜索 1 项正常 / 体检弹窗 1079 密码正常 / 滚动 15 次 6s / PSS 80.9→129.1MB（Native 14.3→35.5MB） | v1.17.84 / 16384 | 2027-01-02 |
| 1MB 备注条目详情（第 82 轮） | 修复前 Native Heap 10MB→546MB / PSS 612MB + ANR（v1.17.83）；修复后 Native 10.4MB / PSS 87.4MB（v1.17.84） | v1.17.83→v1.17.84 / 16384 | 2027-01-01 |
| Android PSS 第 78 轮超长条目 | 基线 82.7MB → 5000 字符标题+2000 字符备注条目 124.8MB（RSS 218.8MB） | v1.17.81 / 16384 | 2027-01-01 |
| 扩展 2000 条库复测（第 68 轮） | listItems 8.9ms/搜索 4.8ms/audit 8.4ms/match 25.1ms/JSON 导出 19.4ms/导入 27.1ms/CSV 13.6/40.8ms/kdbx encode 480.8ms/decode 621.0ms | 扩展 0.4.53 / v1.17.72 / 16384 | 2027-01-01 |
| Android 冷启动（第 50 轮 v1.17.56） | TotalTime 729ms；UI gfxinfo 121 帧 janky 5 (4.13%)、50th 17/90th 18/95th 29/99th 93ms | v1.17.56 / 16384 | 2027-01-01 |
| Android 冷启动（第 49 轮 v1.17.55 安装后首次） | am start -W TotalTime 861ms | v1.17.55 / 16384 | 2027-01-01 |
| 扩展 2000 条库复测（第 48 轮） | listItems 6.3ms/搜索 4.5ms/audit 7.8ms/match 15.9ms/JSON 导出 15.4ms/导入 13.6ms/CSV 10.8/24.5ms/kdbx encode 340.5ms/decode 400.6ms；Android 冷启动 478/340ms | 扩展 0.4.47 / v1.17.54 / 16384 | 2027-01-01 |
| 12MB 笔记附件跨端 | 扩展 encode 687ms / decode 133ms；Android 导入 6.2s、导出 12590317B、PSS 79.8MB | 扩展 0.4.33 / Android v1.17.35 | 2026-12-31 |
| Android UI jank（16384 操作 137 帧） | janky 6 (4.38%)，50th 5ms / 90th 17ms / 95th 34ms / 99th 450ms，Missed Vsync 0 | v1.17.34 / 16384 | 2026-12-31 |

## 两端测试总数基线

| 端 | 总数 | 日期 | 版本 |
|---|---|---|---|
| Android 单测 | 536 | 2027-01-02 | v1.17.95 / versionCode 173（CrossEndKdbxIdTest 2 + PrefsTypeSafeTest 2；536 全绿） |
| 浏览器扩展 | 1917（9 套件：fields 196 / vault-ops 415 / favicon 66 / update 32 / kdbx-roundtrip 338 / webdav 157 / edge-cases 288 / service-worker 316 / browser-e2e 109） | 2027-01-02 | ext-v0.4.71（kdbx-roundtrip 303→338：共享向量 kdbx-id-*） |

## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线扩展 1917 全绿 / Android 536 全绿；A E 旧数据/旧配置迁移两端读码 0 不一致；B 类别4 KDBX 异常导入 4 样本（empty/trunc/random/badmagic 失败弹窗保持不崩库不变 1339 项 0 App FATAL）；设备被用户占用（rv2000 导入 79→1339 项）致 KDF 极端 2 样本+类别5 blocked；16384 v1.17.95 |
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线扩展 1917 全绿 / Android 536 全绿；A F FLAG_SECURE 两端对比 0 不一致（16384 截图全黑/开关 300ms 生效/重启保持，扩展无等价 API）；B 类别6 存储副本安全（vault.bin 熵 7.99 0 明文、损坏/截断/只读不崩）+ 类别5 生命周期（切后台保留、后台 68s 自动锁定、横屏旋转）；16384 v1.17.95 79 项 0 FATAL |
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线扩展 1917 全绿 / Android 536 全绿；A F 日志不吐密钥两端 0 命中（16384 logcat 416KB/app.log 160KB/crash.log + Edge 探针 0 事件）；B 类别4 异常输入（910 字符标题、异常 JSON 3 条导入逐字符保留）+ 类别8 回归（小窗 480x800@420 解锁按钮、配置类型不匹配、超长截断）；16384 v1.17.95 79 项 0 FATAL |
| 2027-01-02 | 4c8fbcd(E) | ext-v0.4.71 | release 53253306702 ✓ | zip 257904B 29f06dcd… = Release digest；雨见 0.4.71 覆盖 16 文件 16/16 非 manifest 字节一致、exclude_matches/key(392)/crx-shim/.crx_storage_patch 保留、runtime 0.4.71（备份 0.4.70）、解压 vs dist 17/17；扩展 1917 全绿（kdbx-roundtrip 338）；Android 536 全绿 |
| 2027-01-02 | 4c8fbcd(A) | v1.17.95 | release 53253577371 ✓ | APK 10476039B 65da9115… = Release digest、签名 a071dacd…；16384 172→173 install -r 保留 79 项；6c 复测 theme_color int 冷启动正常到锁屏解锁 79 项 0 FATAL；Android 536 全绿；扩展 1917 全绿 |
| 2027-01-02 | 4de60a9(E) | ext-v0.4.70 | release 53249110853 ✓ | zip 257033B c67f0309… = Release digest；雨见 0.4.70 覆盖 16 文件 16/16 非 manifest 字节一致、exclude_matches/key(392)/crx-shim/.crx_storage_patch 保留、runtime 0.4.70（备份 0.4.69）、解压 vs dist 17/17；扩展 1882 全绿（service-worker 316）；Android 532 全绿 |
| 2027-01-02 | c391be9(A) | v1.17.94 | release 53249110673 ✓ | APK 10476035B 6811bf24… = Release digest、签名 a071dacd…；16384 171→172 install -r 保留 79 项解锁 0 FATAL；类别7 同条目双端并发冲突副本 1 条数据不丢；类别8 E2E R101-E2E 新建→编辑→删除→恢复 80 项→还原 79 项；Android 532 全绿；扩展 1882 全绿 |
| 2027-01-02 | d020cba(E) | ext-v0.4.69 | release 53245495428 ✓ | zip 256992B a293b347… = Release digest；雨见 0.4.69 覆盖 16 文件 16/16 非 manifest 字节一致、exclude_matches/key/crx-shim/.crx_storage_patch 保留、runtime 0.4.69（备份 0.4.68）、解压 vs dist 16/16；扩展 1879 全绿（webdav 157）；Android 531 全绿 |
| 2027-01-02 | 370683f(A) | v1.17.93 | release 53245504891 ✓ | APK 10476039B 432f001e… = Release digest、签名 a071dacd…；16384 170→171 install -r 保留 79 项；类别8 E2E R100-E2E 新建→编辑→删除→恢复 80 项→还原 79 项；0 FATAL；Android 531 全绿；扩展 1879 全绿 |
| 2027-01-02 | 306ec94(E) | ext-v0.4.68 | release 53224517726 ✓ | zip 257047B 4b40a9ed… = Release digest；雨见 0.4.68 覆盖 16 文件 16/16 非 manifest 字节一致、exclude_matches/key/crx-shim/.crx_storage_patch 保留、runtime 0.4.68（备份 0.4.67）、解压 vs dist 16/16；扩展 1867 全绿（vault-ops 415）；Android 530 全绿 |
| 2027-01-02 | e6af559(A) | v1.17.92 | release 53224543208 ✓ | APK 10476039B 01314ae0… = Release digest、签名 a071dacd…；16384 169→170 install -r 保留 79 项；类别5 mock 500/慢4s/502 失败提示/恢复同步过；类别8 E2E R99-E2E 新建→编辑→删除→恢复 80 项→还原 79 项；0 FATAL；Android 530 全绿；扩展 1867 全绿 |
| 2027-01-02 | 015579a(E) | ext-v0.4.67 | release 53221764250 ✓ | zip 256907B 501d789c… = Release digest；雨见 0.4.67 覆盖 17 文件 16/16 非 manifest 字节一致、exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.67（备份 0.4.66）；扩展 1847 全绿（fields 196）；Android 529 全绿 |
| 2027-01-02 | cef4410(A) | v1.17.91 | release 53222121124 ✓ | APK 10476035B b18a0fea… = Release digest、签名 a071dacd…；16384 168→169 install -r 保留 79 项；multi-noform 复测只填第二组（第一组空）+ login/otp/multi 回归过；0 FATAL；Android 529 全绿；扩展 1847 全绿 |
| 2027-01-02 | 7280780(E) | ext-v0.4.66 | release 53213272574 ✓ | zip 256115B e8a5b5e5… digest 一致、雨见 0.4.66 覆盖 17 文件 16/16 字节一致（manifest 保留 exclude_matches）、crx-shim/.crx_storage_patch 保留、runtime 0.4.66（备份 0.4.65）；扩展 1826 全绿；Android 527 全绿 |
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线 Android 527 全绿（UP-TO-DATE）/ 扩展 1826 9 套件全绿；主线 A 清空数据两端对比 0 不一致；类别2 连点保存×20 仅 1 条、类别8 e2e 回归导出 40162B；16384 v1.17.90 79 项本地模式 0 FATAL |
| 2027-01-02 | 410a8a8(A) | v1.17.90 | release 53213435660 ✓ | APK 10459655B 3bbc80ec… = Release digest；16384 167→168 install -r 保留 79 项；真机换库同步复测：保存同步库密码上传 17357B（80 项，修前 2045B/2 项）→ 换库（1 条新库）立即同步 17405B 主页 81 项；恢复 79 项本地模式 0 FATAL；Android 527 全绿；扩展 1826 全绿 |
| 2027-01-02 | 515d912(E+A) | v1.17.89 | release 53209813482 ✓ | APK 10459651B a4dfa35f… = Release digest、签名 a071dacd…；16384 166→167 install -r 保留 79 项；小窗 480x800@420 锁屏首屏 has_unlock_btn=True 解锁 79 项、900x1600@320 正常布局对照；0 FATAL；Android 525 全绿；扩展 1821 全绿 |
| 2027-01-02 | 6baa6f7(E) | ext-v0.4.65 | release 53209241702 ✓ | zip 256066B d85fa35c… digest 一致、雨见 0.4.65 覆盖 16 文件字节一致（manifest 保留 exclude_matches）、crx-shim/.crx_storage_patch 保留、runtime 0.4.65（备份 0.4.64）；扩展 1821 全绿；Android 525 全绿 |
| 2027-01-02 | d118703(E) | ext-v0.4.64 | release 53206852192 ✓ | zip 256018B b2ec3046… digest 一致、雨见 0.4.64 覆盖 16 文件字节一致（manifest 保留 exclude_matches）、crx-shim/.crx_storage_patch 保留、runtime 0.4.64（备份 0.4.63）；扩展 1819 全绿；Android 525 全绿；16384 v1.17.88 79 项 |
| 2027-01-02 | f282ed1(E+A) | ext-v0.4.63 | release 53201893746 ✓ | zip 254107B eff8b7c2… digest 一致、发布包解压 browser-e2e 105 绿、WebDAV 重试+friendly 修复版；雨见 0.4.63 覆盖 17 文件 16/16 字节一致、exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.63（备份 0.4.62）；扩展 1817 全绿；Android 525 全绿 |
| 2027-01-02 | f282ed1(E+A) | v1.17.88 | release 53201894357 ✓ | APK 10459655B 77545982… = Release digest、签名 a071dacd…；16384 install -r 实测 blocked（设备 offline，adb device offline）顺延下轮；Android 525 全绿（共享向量 dav-error 12 条）；扩展 1817 全绿；main Build Android APK 53201893769 ✓ |
| 2027-01-02 | 178b244(E+A) | ext-v0.4.62 | release 53199766783 ✓ | zip 253777B 8530f343… digest 一致、发布包解压 browser-e2e 105 绿、normalizeDomain 修复版；雨见 0.4.62 覆盖 17 文件字节一致、exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.62（备份 0.4.60）；扩展 1798 全绿；Android 524 全绿 |
| 2027-01-02 | 178b244(E+A) | v1.17.87 | release 53199775410 ✓ | APK 10459651B 2857492d… = Release digest、签名 a071dacd…；16384 install -r 实测 blocked（设备 offline，svc data disable 挂起后）顺延下轮；Android 524 全绿（共享向量 73+17）；扩展 1798 全绿 |
| 2027-01-02 | 5c512a1(E) | ext-v0.4.61 | release 53199268374 ✗ | CI 失败：AutofillLogicTest.matchCases_sharedVectorsMatchExtension FAILED（共享向量先于 Android 修复提交，tag 树不完整）；不重打，改发 0.4.62 |
| 2027-01-02 | 5ce6607(E) | ext-v0.4.60 | release 53196212397 ✓ | zip 253804B 1c09c47f… digest 一致、发布包解压跑 browser-e2e 105 绿；雨见 0.4.60 覆盖 17 文件与发布包字节一致、exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.60（备份 0.4.59）；扩展 1789 全绿（browser-e2e 105）；Android 524 全绿 |
| 2027-01-02 | 5eb73a0(A) | v1.17.86 | release 53192639965 ✓ | APK 10459651B f23af467… digest 一致、签名 a071dacd…；16384 163→164 install -r 保留 79 项；导入 r90-nbsp.pvault 后动态码分类搜 r90 仅 r90-ok 1 项（修前 2 项含 r90-bom）；还原 79 项 0 FATAL；Android 524 全绿；扩展 1778 全绿 |
| 2027-01-02 | 36c0c38(E) | ext-v0.4.59 | release 53192262543 ✓ | zip 253197B 9ecec99f… digest 一致；雨见 0.4.59 覆盖 16 文件与 dist cmp 一致、exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.59（备份 0.4.58）；扩展 1778 全绿（edge-cases 279/service-worker 308/browser-e2e 94）；Android 524 全绿 |
| 2027-01-02 | 2b056cd(A) | v1.17.85 | release 53186444810 ✓ | APK 10476039B c293e4a2… digest 一致、签名 a071dacd…；16384 162→163 install -r 保留 79 项；otp.html 无 TOTP 不弹（no totp match skip）；r21-login+TOTP 只弹它无「更多密码」填入 300875；login.html 密码框照常弹；Android 523 全绿；扩展 1759 全绿 |
## 收敛趋势

> 每 10 轮统计一次（本节独立表格，不塞进覆盖记录）。第 74 轮补统计第 60–73 轮（14 轮，2027-01-01）。

| 统计区间 | 新发现 bug 数 | 其中「对齐」类 | 对齐占比 | P0 级问题数 | 判读 |
|---|---|---|---|---|---|
| 第 60–73 轮（14 轮） | 15（60:1 61:1 62:1 63:1 64:1 65:1 66:1 67:1 68:3 69:2 70:1 71:1 72:1 73:0） | 13 | 87% | 0 | 对齐占比 > 30%：优先语义契约层迁移（P0 欠债 49→46）；新 bug ≥5/10 轮，未进入收敛期 |
| 第 74–80 轮（7 轮） | 7（74:1 77:2 78:2 79:2 80:0） | 5 | 71% | 0 | 对齐占比 71% > 30%：继续语义契约层迁移；约 1 bug/轮未达 ≤2/10 轮收敛期 |
| 第 81–89 轮（9 轮） | 3（81:1 82:1 87:1，其余 6 轮 0） | 3 | 100% | 0 | 折算 3.3 个/10 轮，已接近 ≤2/10 轮收敛线；但「对齐」占比仍 100%，说明语义契约层（P0 欠债 37 处）未清完，新 bug 只是被压住不是消失 |
| 第 90–98 轮（9 轮） | 11（90:3 91:1 92:1 93:1 94:1 95:2 96:1 97:0 98:1） | 7 | 64% | 1 | 对齐占比 64% > 30%：优先语义契约层迁移（P0 欠债 36 处，本轮 37→36）；折算 12.2 个/10 轮高于 ≤2/10 轮收敛线，未进入收敛期（上一周期 81–89 为 3 条/9 轮、P0=0） |

