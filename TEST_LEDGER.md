# PassVault 测试台账

更新时间：2027-01-02 21:05 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 60KB / 500 行**：超过 48KB 软阈值就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账保留最近 30 轮 / 45 条。索引固定约 16KB 永不归档。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2027-01-02 20:39–21:04 | 第 115 轮 | A:I 真实自动填充 iframe/多表单/动态渲染 两端读码+真机 Chromium（只填配对组 0 不一致）｜B:类别8 E KDBX 3.1/4.0 旧库真机导入 3 样本 + 类别4 损坏/KDF 极端 6 样本（偏离上轮建议类别1 monkey：按 --next 第 3–4 项 E 旧库+B 损坏） | 无新 bug（无发版）；R4,R5,R7；U1,U4；round-20270102-2040/ |
| 2027-01-02 20:09–20:37 | 第 114 轮 | A:D 断网/弱网/超时/5xx 两端读码（5xx 重试/超时/上限/文案；修 retry=false 连接中断不一致）｜B:类别6 files 555 只读保存失败横幅不崩+恢复 1341｜类别8 回归 vault.bin 000/theme_color int/sync_base 损坏 + F 三格式导出落盘 777（偏离上轮建议：按 --next 前 4 项） | 修 1（v1.17.99）；R1,R5,R8；U1；round-20270102-2009/ |
| 2027-01-02 19:39–20:00 | 第 113 轮 | A:I 深色模式/字体放大/TalkBack（字体单位 px vs sp、fontScale 1.5/2.0 真机 1339 项、Edge 字号/缩放/TalkBack aria 0/emoji 7）｜B:类别4 异常 URL/300 字符密码自动填充匹配（EVIL/JS 不匹配、LONGPW 300 字符填充）+ 类别5/6 输入法切换/软键盘（按 --next #2/#3/#4，上轮建议 E 外部库未做） | 无新 bug（无发版）；R4,R6,R8；U2；round-20270102-1940/ |
| 2027-01-02 19:09–19:24 | 第 112 轮 | A:H UI 卡顿（jank）观察两端读码+测量（Android 524 帧 janky 1.34%/搜索 2.71s/冷启动/PSS 113.9MB；扩展 1206 项渲染 787ms/开关 ×15/搜索 151ms）｜B:类别9 扩展专属暴力（popup×15/主题×4/DPI 1-3/搜索边界 7 种）+ 类别5/6 D 500/502/slow8/slow20/恢复/清除配置 | 无新 bug（无发版）；R4,R6,R7；U1,U4；round-20270102-1910/ |
| 2027-01-02 18:35–19:06 | 第 111 轮 | A:I 真实 Chrome/短信/微信触发自动填充两端读码+真机 Chromium（候选/填充/TOTP；保存提示默认开关差异=设计；缺短信微信 App）｜B:类别1 monkey 2000 + 类别8 回归（vault.bin 000/theme_color int）+ 端到端（新建→编辑→TOTP→自动填充→删除→回收站恢复→导出） | 无新 bug（无发版）；R5,R7,R8；U1,U3；round-20270102-1836/ |
| 2027-01-02 17:54–18:33 | 第 110 轮 | A:E KDBX 3.1/4.0 旧库两端读取（0 不一致）｜B:类别9 扩展专属暴力 + 类别5/6 500/502/慢4s/sync_base 损坏/000/切后台；P0 修复 v1.17.98+0.4.73 | R1,R4,R5,R7,R8；U1,U4；round-20270102-1754/ |
| 2027-01-02 17:24–17:44 | 第 109 轮 | A:I 真实自动填充预填值覆盖+input/change 事件两端对比（0 不一致；雨见 Electron 注入/无会话 blocked）｜B:类别6 401/403 令牌过期 + P0 残留基线致合并删本地 1339→1（真机复现 1 次，未修） | R4,R7,R8；U1,U4；发现 P0 已恢复 1339；round-20270102-1724/ |
| 2027-01-02 16:54–17:11 | 第 108 轮 | A:I 深色/字体/TalkBack 两端对比（扩展 popup/options/content prefs.theme 三态；Android ThemeMode 强制深色持久化+night yes/no 0 FATAL；TalkBack 语义 Android 全覆盖/扩展 emoji 观察；低 API MuMu 15.0 blocked）｜B:类别8 导出三格式 777 + 类别5 切后台/锁屏/5xx mock 恢复 | 无新 bug；收敛趋势 99–108 补齐；round-20270102-1654/ |
| 2027-01-02 16:23–16:54 | 第 107 轮 | A:I 横竖屏/小窗/DPI 布局两端对比（小窗 480x800@420 锁屏/主页 compact 品牌行隐藏同步内联；横屏 1600x900@320 不 compact 1339 项；键盘态 typing 仅 compact 触发；0 不一致）｜B:类别6 vault.bin 000 启动崩溃修复 + 类别5 输入法 xime↔搜狗切换/回车解锁/键盘弹出收起×3 | 修 1（v1.17.97）；round-20270102-1623/ |
| 2027-01-02 15:38–16:22 | 第 106 轮 | A:I 自动填充空白凭据判空两端对比（统一 JS trim；向量 fill-value-cases 17，反向红 1/13+2；真机 R106-KBOM 修前填 BOM）｜B:类别4 KDF 极端 rounds-max/zero 2 样本（失败弹窗库 1339 项 0 FATAL）+ E 多版本连升 v1.17.24→40→60→80→95 每级 1339 项 0 FATAL | 修 1（ext-v0.4.72 + v1.17.96）；round-20270102-1538/ |
| 2027-01-02 14:35–15:02 | 第 105 轮 | A:E 旧版数据/旧配置迁移两端读码（Prefs 兜底/unlock_until 墙钟迁移/PVLT v1 10k–2M/KdfLimits vs DEFAULT_PREFS 合并/theme 白名单/旧明文 davPass 迁移，0 不一致）｜B:类别4 KDBX 异常导入 4 样本（empty/trunc/random/badmagic 失败弹窗保持不崩）；用户换 1339 项真实规模库致 KDF 极端+类别5 blocked | 无新 bug（无发版）；round-20270102-1435/ |
| 2027-01-02 14:05–14:25 | 第 104 轮 | A:F FLAG_SECURE 两端对比（Android 3 Activity 默认 true 即时生效持久化，16384 截图全黑/开关 4 轮 300ms/重启保持；扩展无等价 API 仅锁定清缓存）｜B:类别6 存储副本（vault.bin 熵 7.99 0 明文、sync_base 损坏、vault 截断、files 只读失败不崩）+ 类别5（解锁/编辑切后台、后台 68s 自动锁定、横屏旋转） | 无新 bug（无发版）；round-20270102-1405/ |
| 2027-01-02 13:35–13:50 | 第 103 轮 | A:F 日志/崩溃不吐明文密钥（两端读码 57 处 AppLog+扩展 0 console；16384 敏感操作 logcat 416KB/app.log 160KB/crash.log 0 命中；Edge 探针 0 事件）｜B:类别4 异常输入（910 字符标题、异常 JSON 3 条导入 emoji/零宽/RTL/BOM/NBSP/SQL/script/10K 备注）+ 类别8 回归（v1.17.89 小窗解锁按钮、v1.17.95 配置类型） | 无新 bug（无发版）；round-20270102-1335/ |
| 2027-01-02 12:57–13:34 | 第 102 轮 | A:E 外部 KeePass 库 id 对齐（无 PV_Id 二进制映射 base64→hex 丢图片附件、空白 PV_Id、uuidForItemId vs Android UUID.fromString，向量 kdbx-id-*）｜B:类别6 prefs 缺失/非法/类型错误→闪退修/只读 + SAF 0B 导出回退 + 类别1 monkey 2000 | 修 2（ext-v0.4.71+v1.17.95）；round-20270102-1257/ |
## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| WebDAV retry=false 调用点连接中断两端不一致：Android execute 的 retry=false 只跳过 5xx，IOException 仍重试一次（临时 PUT 首断重试后成功）；扩展 webdav.js attempts=1 不重试 | execute catch 改 attempt==1 或 !retry 抛错；WebDavClientTest +1（DISCONNECT_AFTER_REQUEST 断言 1 次+网络错误），反向红 1 | 155cc58 | v1.17.99 |
| P0 数据丢失：清除/更换 WebDAV 配置后 sync_base.json 残留，重配指向同 id 远端库时 mergeVaults 判本地未改条目「远端删除」，真机 1339→1 项 | clearDavConfig/saveDav 不清基线；换库保护仅「无任何 id 交集」；扩展 saveConfig 同缺陷 | 5b43e21 | ext-v0.4.73 / v1.17.98 |
| vault.bin 权限 000 时 App 启动即崩溃：真机 16384 v1.17.96 两次复现 chmod 000 后冷启动 FATAL（FileNotFoundException EACCES，VaultStore.readCache:23 ← hasLocalCache:339 ← LockScreen:57），弹「屡次停止运行」无法进入 | readCache 抽出 readCacheFile 捕获读异常返回 null（同 readBaseHashes）；VaultStoreTest 3 项；反向验证去 catch 红 | ba41cdc | v1.17.97 |
| 自动填充空白凭据判定两端不一致：Android isNotBlank（BOM 填、U+001C 不填）vs 扩展 JS truthy（空格/NBSP/BOM 都填）；真机 v1.17.95 R106-KBOM 填 BOM「•」、扩展 0.4.71 填 NBSP/空格 | 两端统一 JS trim 判空（JsText.isBlank / fields.fillValue），非空原样填；共享向量 fill-value-cases 17 条；browser-e2e [4c] | 296c77c | ext-v0.4.72 / v1.17.96 |
| 旧配置类型不匹配致启动闪退：pv_prefs.xml theme_color 存成 int 时 App.init→Prefs.themeColor getString 抛 ClassCastException（Prefs.kt:268←App.kt:208），16384 复现 2 次 | Prefs 读取层加 sStr/sStrOrNull/sBool/sInt/sLong 捕获 ClassCastException 回退默认，31 处 getXxx 收口；PrefsTypeSafeTest 2 项反向红 1 | 4c8fbcd | v1.17.95 |
| 外部 KDBX 无 PV_Id 条目二进制在扩展丢失（collectBinariesFromDb base64 key vs item.id hex→重编码丢 img-/att-、readBinaries 取不到）；空白 PV_Id vs ifBlank；uuidForItemId vs UUID.fromString | 共用 entryId（kotlinBlank）；复刻 fromStringCurrentJava+UTF-8 MD5；kdbx-roundtrip 303→338 反向红 1 | 4c8fbcd | ext-v0.4.71 |
| 清空本机数据后被在途同步/导入/改同步密码写回 sync_pass（Android）：6 处 Prefs.setSyncPass 在会话检查前执行，慢 WebDAV 挂起时清空→返回写回已清空 prefs 并重建 pv_wrap_key；wipe apply 未落盘；lock 后残留 clip_pending=0 | 新增 wipeEpoch+wipeMayWritePrefs 6 处核对；wipe 改 commit()；wipeLocal 先 lock 再 wipe；AppSyncTest +1 反向红 1；扩展 [8.5][8.6] | c391be9 | v1.17.94 |
| 清空本机数据后残留剪贴板清除 alarm（扩展）：clearLocalData 只清 storage.local/session，pv-clipboard-clear alarm 仍保留到期唤醒 clearPendingClipboard | clearLocalData 加 chrome.alarms.clear(CLIPBOARD_ALARM)；mock alarms 加 clear；[8.6] +3 断言（清空后不残留 pvClipboardPending/取消 alarm）；反向红 1；service-worker 313→316 | 4de60a9 | ext-v0.4.70 |
| WebDAV 上传后回读校验两端不一致：扩展 isKdbx 要求 ≥64 字节且接受 gzip 头，Android 要求 >64 字节且仅认 KDBX 魔数 → 校验响应 64 字节或 gzip 头时扩展不回滚、Android 回滚 | 扩展 isKdbx 改 >64 字节并删 gzip 分支、verifyUploaded 读前 65 字节；共享向量 upload-verify 11 条两端同读；修前红 1（kdbx-64-exact，gzip 2 条同因）、修后绿 157/531 | d020cba/370683f | ext-v0.4.69 / v1.17.93 |
## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2027-01-02 | A | I 真实自动填充 iframe/多表单/动态渲染 两端读码+真机（0 不一致） | 扩展 formScope 最近 form→6 层内 input≥2 祖先→document（content.js:136）≡ Android FillScopeResolver；真机 16384 v1.17.99 Chromium 18382：B-PASS 填 65538/65539、动态 D-PASS 填 131076/131077、iframe F-PASS 填 196608/196609 均只填配对组 A 组空；扩展 [5c] 过；r115-a-* |
| 2027-01-02 | B | 类别8 E KDBX 3.1/4.0 旧库导入 + 类别4 损坏/KDF 极端 6 样本（16384 v1.17.99） | kdbx31 +1 条详情字段/标签/TOTP/PIN 全对；kdbx40 同 id 合并 1340 保留本地备注；kdbx31-external +外部登录+外部笔记（导出 JSON 确认 type2）；6 坏样本失败弹窗保持 20.0–20.4s 0 FATAL；清理回 1339；r115-old*/bad-*/export-check.json |
| 2027-01-02 | A | D 断网/弱网/超时/远端 5xx 两端读码对照（除已修 1 项外 0 不一致） | 5xx 重试一次两端一致（retry=false 不重试 5xx）；超时 Android connect15/read60/write60/call120 vs 扩展单请求总 60s；下载上限 Android 100MB vs 扩展 64MB（阈值差异记代码线索）；friendly 12 条共享向量；retry=false 网络异常不一致已修（r114-a-red/green-webdav-test.xml） |
| 2027-01-02 | B | 类别6 只读 + 类别8 回归 + F 导出落盘（16384 v1.17.98） | files 555 只读新建保存：横幅本地保存失败 EACCES 不崩 vault.bin 未变→恢复 755 保存 1341→重启 1341→删 2 条回 1339；vault.bin 000/theme_color int/sync_base 损坏冷启动不崩解锁 1339；导出 .pvault 944743B PVLT v1/JSON 1088722B/CSV 470283B 9789 行 777（r114-b6/b8/export-*） |
| 2027-01-02 | A | I 深色模式/字体放大/TalkBack 两端读码+测量（0 不一致） | 字体单位：扩展 popup.css 93 处 px 固定+setFontSizes24 不变+缩放1.5 视口649/974 无错乱 vs Android sp 随 fontScale；真机 fontScale 1.5/2.0 锁屏/主页 1339 项/编辑页完整 0 FATAL；TalkBack 扩展 buttons84/aria0/role0/emoji7 vs Android contentDescription HomeScreen7 处；深色第 108 轮一致 |
| 2027-01-02 | B | 类别4 异常 URL/超长密码自动填充 + 类别5/6 输入法软键盘（16384 v1.17.98） | 6 条异常（PATH/UPPER/EVIL/JS/LONG/LONGPW，300 字符密码）：Chromium 127.0.0.1:18381 候选 r21-login+R113-LONGPW+R113-URL-LONG、EVIL/JS 不匹配（baseDomain）、pick LONGPW 填 u6/300 字符 0 FATAL；搜狗回车不解锁→按钮解锁 1339、xime 回车解锁 1339、编辑页键盘 0 FATAL（r113-b4/b56）|
| 2027-01-02 | A | H UI 卡顿（jank）观察两端读码+测量（0 不一致） | 读码：扩展 renderPasswordList 全量 DOM 重建（7372 节点）+120ms debounce+字母分组+favicon 批量；Android LazyColumn key=id 虚拟化+filtered 内存派生+AlphabetIndex；真机 900x1600：滚动 524 帧 janky 1.34%、搜索 2.71s、冷启动 401–1060ms、PSS 113.9MB；扩展渲染 787ms/搜索 151ms/开关 ×15 253–421ms；无退化 |
| 2027-01-02 | B | 类别9 扩展专属暴力 + 类别5/6 D 断网弱网5xx（16384 v1.17.98） | 扩展 18/18 过（popup×15/主题×4/DPI 1-3/搜索边界 7 种无注入/1339 项渲染 787ms）；真机 mock 代理 18594→18593：首次同步 2854ms 上传 311789B、500/502 失败不崩 0 FATAL、slow8 10357ms、slow20 22349ms、恢复 2391ms、清除配置 sync_base 删除 1339 项（r112-b-*.out.txt）|
| 2027-01-02 | A | I 真实 Chrome/短信/微信触发自动填充两端读码+真机 Chromium（0 不一致） | 触发/可填充/评分/排序/自动填充条件/OTP/锁定态读码一致；保存提示默认开关差异（Android 关 vs 扩展开无开关）=设计差异；真机候选 r21-login/bob@example.com/R111-E2E-ED→填 r111e2e/9 位 input u=1 logcat autofilled；browser_save 开 offer save 提交不弹保存（atLeastOneChanged=false）；缺短信/微信 App |
| 2027-01-02 | B | 类别1 monkey 2000 + 类别8 回归 + 端到端（16384 v1.17.98） | monkey 2000 事件 RC=0 0 CRASH/ANR/FATAL，1339 项；vault.bin 000 冷启动不崩恢复解锁 1339；theme_color int 冷启动不崩恢复解锁 1339；端到端新建→TOTP 093376→编辑→Chromium 填 r111e2e/9 位→删除 1339→回收站恢复 1340→导出 .pvault 941713B 777→删除恢复 1339；r111-monkey2.log/r111-e2e-* |
| 2027-01-02 | A | E KDBX 3.1/4.0 旧库两端读取（0 不一致） | 两端读码 12 检查点一致；共享样本 kdbx31/kdbx40/kdbx31-external 扩展 r110-kdbx-oldlib.out.txt 与 Android CrossEndInteropTest 逐字段一致（external 2 条 id）；r110-kdbx-oldlib.mjs |
| 2027-01-02 | B | 类别9 扩展专属暴力（Edge 真实扩展 0.4.73） | popup×20 20/20、主题×10 10/10、reload×10 10/10、首次 503 重试成功、断网 502 明确报错不崩恢复成功、改地址清 pvBaseHashes 1→0（r110-bf-ext.log 14/14） |
| 2027-01-02 | B | 类别5/6 D 断网弱网5xx+存储（16384 v1.17.98） | mock 代理 18594→18593：500/502 失败提示不崩、slow 4s 成功 6171ms、恢复 200 成功 2185ms、同步中 Home 后台完成 2405ms；sync_base 损坏 11B→合并成功 2312ms、chmod 000→2318ms 不崩；0 FATAL（r110-c56-*.out.txt） |
| 2027-01-02 | A | I 真实自动填充预填值覆盖+事件两端对比（0 不一致） | 扩展 setNativeValue 覆盖+dispatch input/change（content.js:197-205）；真机 16384 v1.17.97 Chromium 预填 prefill-user/prefill-old → 候选 r21-login → bob@example.com/8 位密码/input=2 change=2（r109-a*.xml）；雨见扩展注入见 r109-rainsee.log |
| 2027-01-02 | B | 类别6 D 令牌过期 401/403（16384 v1.17.97） | mock 代理 18590/18591：保存同步库密码 GET 401 → 立即同步 403 → app.log「[sync] 失败：下载失败：服务器拒绝访问（403）」不崩 → 恢复 200 时缺同步密码提示不崩 → 清除配置回本地（r109-proxy.log、r109-b5c-*.xml） |
| 2027-01-02 | A | I 深色模式/字体放大/TalkBack 两端对比（0 不一致） | 读码：扩展 popup/options/content 三处 prefs.theme system/light/dark 默认 system + prefers-color-scheme + storage.onChanged(pvPrefs)；Android ThemeMode 默认 System + isSystemInDarkTheme；真机 16384 强制深色重启保留、跟随系统 night yes/no 0 FATAL（a108-*.xml） |
| 2027-01-02 | B | 类别8 F 导出文件权限与落盘位置回归（16384 v1.17.97） | .pvault 940742B PVLT v1 / JSON 1088654B 2085 items 45 folders / CSV 470324B 2085 行，均落 /sdcard/Download 777 root:root；0B SAF 占位已知；b108-*.xml、r108 证据 |
| 2027-01-02 | B | 类别5 导出切后台/锁屏 + D 断网/弱网/5xx（16384 v1.17.97） | 导出 CSV 保存后 Home、.pvault 保存后 POWER 锁屏均完成不丢；mock 代理 18590/18591：500→慢 4s 200、上传校验 200、502×2 失败不崩、恢复合并 2086 成功 2479ms、清除配置回本地 1339 项（r108-proxy.log、r108-b5c-*.xml） |
| 2027-01-02 | A | I 横竖屏/小窗/DPI 布局两端对比（0 不一致） | 读码：扩展 .pv-panel min(380,100vh-16) 8px clamp、width min(320,vw-16)；Android LockScreen compact<480dp、Home compact<420dp/typing、Detail sheet 82%；真机 16384 小窗 480x800@420 compact、横屏 1600x900@320 不 compact 1339 项、键盘态 typing 仅 compact；0 FATAL（r107-a*.log） |
| 2027-01-02 | B | 类别5 输入法切换与软键盘（16384 v1.17.96） | xime 全屏键盘：锁屏输入 12 位→回车直接解锁 1339 项；切回搜狗解锁 1339 项、搜索框键盘弹出/收起 ×3 后输入 github→30 项；0 FATAL（r107-b5-ime.log） |
| 2027-01-02 | B | 类别6 vault.bin 000 修复后恢复（16384 v1.17.96 修前/v1.17.97 修后） | 修前 chmod 000 冷启动 FATAL；恢复 600 后重启解锁 1339 项 0 FATAL（r107-b6a2.log、r107-b6a2-logcat.txt） |
| 2027-01-02 | A | I 自动填充空白凭据判定两端对比（修复后一致） | 两端读码+共享向量 fill-value-cases 17 条（Android AutofillLogicTest 37 通过、扩展 edge-cases 342）；真机 16384 v1.17.95 Chromium R106-KBOM 修前填 BOM、v1.17.96 不填；JSON/KDBX 导入空白字段两端均删（Interop.kt:259）；r106-a-kbom-*、r106-e2e-green.log |
| 2027-01-02 | B | 类别4 KDF 极端值 rounds-max/zero 真机导入（16384 v1.17.95，1339 项库） | 两样本导入失败弹窗保持 19.9s/20.3s、取消不崩、vault.bin cf6105df 940742B 未变、0 App FATAL；类别4 6/6 样本完成（r106-b4-max/zero.out.txt） |
| 2027-01-02 | B | E 旧版数据目录多版本连续升级（16384 v1.17.24→95） | 数据目录备份 r106-datadir-backup.tar；install -r -d 24(102)→40(118)→60(138)→80(158)→95(173) 每级解锁 1339 项 0 FATAL（r106-upgrade3.log、r106-up*-*.xml） |
| 2027-01-02 | A | E 旧版数据/旧配置迁移两端读码对比（0 不一致） | Android：Prefs sBool/sInt/sLong try-catch 默认、unlockUntil 墙钟→单调时钟迁移、主题/模式未知回退、VaultCrypto PVLT v1（非 v1 拒绝/迭代 10k–2M）、KdfLimits 拒恶意 KDF；扩展：getPrefs DEFAULT_PREFS 合并、theme 白名单、autoLockMin 0–240 夹取、旧明文 davPass 解锁迁移密文、pvlt.js 同 PVLT v1/10k–2M；r105 读码 |
| 2027-01-02 | B | 类别4 损坏/截断 KDBX 真机导入 4 样本（16384 v1.17.95，1339 项库） | empty 0B / trunc 800B / random 500B / badmagic 全部导入失败弹窗保持（19–20s）、点取消不崩、库不变 1339 项、vault.bin 940742B 未变、0 App FATAL；rounds-max/rounds-zero 因设备被占用未跑（blocked）；r105-b4-*.out.txt |
## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
| 2027-01-02 | P0 数据丢失：清除 WebDAV 配置不清 sync_base.json，重配 WebDAV（远端 id 与旧基线有交集）保存同步库密码时 mergeVaults 判远端删除删本地 1339→1（App.kt:1418/1465/1885） | b109-dav.py | 已修 v1.17.98/0.4.73（5b43e21）：清除/改目标清基线，两端同改；真机 16384 复测清除后 sync_base 删除、重配同 id 远端 1340 项不删本地（r110-b-*.out.txt） |
| 2027-01-02 | KDBX 外部库字段值前后空白 Android 被裁剪：kotpass 0.13.0 解析 XML 对字段值 Kotlin trim（Title/Notes/UserName/自定义/明文密码/PV_Id customData）；扩展 kdbxweb 保留（第 102 轮带空格 PV_Id Android 丢空格） | r87-probe-kdbx.mjs；r102 CrossEndKdbxIdTest | P2，阻塞：上游 kotpass 0.13.0 无修复、换解析器超单轮（第 89–108 轮评估仍不可修）；最早可修轮次：待上游发版 |
| 2027-01-02 | SAF 导出在 Download 留 0B 占位文件（passvault-20270102 (4).pvault/(12).json/(2).csv），App 回退 MediaStore 写正式文件（真机 114 轮三格式复现） | r114-export-*.xml | P2，第 115 轮评估：根因 SAF 先建 0B 文档再回退 MediaStore；修复=导出直接 MediaStore（去 SAF）或完成后删占位；未修（排 116 轮） |

## 下轮建议（每轮开场必看，最新在最上面）
> 每轮结束把「下轮建议主攻维度 + 具体候选」写在这里，并删掉上一轮那行（只保留最近 1~2 条建议，避免堆积）。
> **开场第 1 步除了读台账，必须读这一节并优先按它执行**；如果本轮换了方向，要在覆盖记录里写明原因。
| 轮次 | 建议主攻 | 具体候选 / 理由 |
|---|---|---|
| 第 115 轮后 → 第 116 轮 | 按 --next 重排（I 真实自动填充已收口 ✅；E 旧库/B 损坏已复测；低 API blocked 已豁免置顶）→ 主线 A 选 I 真实 Chrome/短信/微信触发自动填充 或 I 横竖屏/DPI；主线 B 类别 1 monkey 2000 + 类别 6 存储权限（轮换） | 下轮建议：类别 1 monkey + 类别 6 写满/权限；评估未修候选 SAF 0B 占位是否修 |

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
| A | 自动填充匹配规则 | ✅ | 第 113 轮 | 第 113 轮 16384 v1.17.98 异常输入：6 条异常 URL/300 字符密码（PATH/UPPER/EVIL/JS/LONG/LONGPW）→ Chromium 127.0.0.1:18381 候选 r21-login+R113-LONGPW+R113-URL-LONG、matches=5、EVIL/JS 不匹配（baseDomain）、pick 300 字符密码填 65537 300_chars 0 FATAL（r113-b4-*.out.txt）；第 106 轮填充值判空两端对齐；第 99/98/94 轮 |
| A | TOTP 生成与倒计时 | ✅ | 第 58 轮 | 回归 479 全量：CrossEndTotpTest 162 条+normalized 13 条；16384 v1.17.64 解锁首页 78 项（r58 3 条带空格 secret 入库）；第 57 轮；第 55 轮 |
| A | 导入导出（KDBX/JSON/CSV） | ✅ | 第 87 轮 | 第 87 轮 KDBX 解码 updatedAt 外部时间/PV 时间解析对齐 Android（kdbx-decode-meta 共享向量 6 条 step20，ext-v0.4.58）；第 82 轮 CSV 导入 14 检查点两端对比一致；第 79 轮 Bitwarden JSON 导出整秒时间戳/空串 tag 对齐（v1.17.83）；第 73 轮往返；第 70 轮 |
| A | Bitwarden 登录/两步验证/拉取/推送/退出 | ✅ | 第 77 轮 | 第 77 轮 API 拉取字段清洗对齐 JSON 导入/扩展（BwImport JsText.isBlank + 文件夹非空串，BwImportMappingTest 双路径一致，反向红 1）；超期回归 BwTokenExpiryTest 随全量 512 通过；第 55 轮；folderId 第 47 轮 |
| A | 安全体检各项判定 | ✅ | 第 86 轮 | 第 86 轮 audit.js vs SecurityAudit.kt 15 检查点一致+16384 弹窗 79/62/1/15/37/78 = 扩展 audit 解 vault.bin 一致（round-20270102-0043/）；第 59 轮 超期回归 481 全量：audit 共享样本随全量通过；第 50 轮 16384 v1.17.56 安全体检页面正常（r50-03）；第 34 轮 isWeak 对齐 9fbb941 |
| A | 列表摘要/预览/详情行/标题回退两端一致 | ✅ | 第 82 轮 | 第 82 轮 detailDisplay 详情超长文本截断 2000 码点共享向量 detail-display-cases 8 条两端同读（1MB 备注 ANR 修复）；第 78 轮 dialogTitle 截断；第 72 轮 markdown 图片 id；第 70 轮绑定应用 |
| A | 设置项生效与持久化 | ✅ | 第 70 轮 | 16384 v1.17.73：安全页显示「复制时标记为敏感内容」开关默认关（prefs 无 clip_sensitive_tag）；第 67 轮 dav_url 清洗；第 66 轮；第 52 轮 |
| B 畸形与恶意输入 | 畸形 JSON / Bitwarden 导入 | ✅ | 第 56 轮 | .pvault item 级畸形类型 28 条共享向量两端同读（扩展 vault-ops 203 + sw 300、Android InteropPvaultTest 7）；顶层类型第 55 轮；原型键第 54 轮 |
| B | Markdown/图片引用 O(n²) fuzz | ✅ | 第 64 轮 | 回归 488 全量：MarkdownTest O(n²) 线性用例过；共享向量 note-markdown 10→25 条（BOM/NBSP/全角空格/U+001C/U+2028）两端同读，Md.plain/build 空白口径对齐扩展；第 3 轮 |
| B | 损坏/截断 KDBX、KDF 极端值 | ✅ | 第 115 轮 | 第 115 轮真机 6/6 复测（empty/trunc/random/badmagic/rounds-max/rounds-zero）失败弹窗保持 20.0–20.4s 0 FATAL（r115-bad-all.out.txt）；第 106/105 轮 6/6；第 41 轮；CorruptKdbxTest；KDF 上限第 24 轮 |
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
| D | 断网/弱网/超时/远端 5xx | ✅ | 第 114 轮 | 第 114 轮两端读码对照（5xx 重试/超时/上限/文案）+修 retry=false 连接中断不一致 v1.17.99（r114-a-red/green-webdav-test.xml）；第 112 轮 mock 500/502/slow8/slow20 真机；第 110/108/99/96/93 轮 |
| D | 令牌过期、存储只读/写满 | ✅ | 第 114 轮 | 第 114 轮 16384 files 555 只读新建保存失败横幅 EACCES 不崩→恢复 755 保存 1341→重启 1341 0 FATAL（r114-b6-*）；第 111 轮 vault.bin 000；第 109 轮 401/403；第 90/91 轮写满；第 98/94 轮只读 |
| D | 系统时间跳变、跨时区 | ✅ | 第 51 轮 | 回归 16384 v1.17.57：输错 5 次冷却→改时间 +1h 仍「请 18 秒后再试」→auto_time 恢复后到期解锁 63 项（r51-40..42）；第 41 轮 ±1h 不绕过/不延长 |
| D | 输入法遮挡、软键盘切换 | ✅ | 第 113 轮 | 第 113 轮 16384 v1.17.98：搜狗锁屏回车不解锁→按钮解锁 1339、ime set xime 回车解锁 1339、切回搜狗编辑页键盘输入 R113-IME 保存可达→back 退出 1339 0 FATAL（r113-b56.out.txt）；xime 下主页搜索输入未进搜索框（疑似全屏键盘/脚本交互，观察）；第 107 轮 xime 回车/搜狗键盘×3；第 42/32/16 轮 |
| E 升级与迁移 | KDBX 3.1/4.0 旧库两端读取 | ✅ | 第 115 轮 | 第 115 轮真机 16384 导入 kdbx31（+1 详情字段/TOTP/PIN/标签全对）/kdbx40（同 id 合并）/kdbx31-external（+外部登录+外部笔记 JSON 确认）0 FATAL（r115-old*）；第 110 轮两端读码+单测；第 48/24 轮 |
| E | 外部 KeePass 库 id 对齐 | ✅ | 第 102 轮 | 第 102 轮修 3 项：无 PV_Id 二进制映射 entryId（readBinaries/encode 保留 img-/att-）、空白 PV_Id 回退 hex（kotlinBlank）、uuidForItemId 复刻 Java UUID.fromString 严格/宽松；共享向量 kdbx-id-* 21+3+2 两端同读（kdbx-roundtrip 338、CrossEndKdbxIdTest 2）；带空格 PV_Id kotpass trim 阻塞（未修候选） |
| E | 旧配置字段缺失默认值 | ✅ | 第 102 轮 | 第 102 轮真机 16384：删 prefs/非法值/类型错误/只读 4 变体；theme_color int 启动闪退修复（Prefs sStr/sBool/sInt/sLong 31 处收口，PrefsTypeSafeTest 2 反向红 1）；r102-b6*.out.txt |
| E | 覆盖安装保留数据（install -r） | ✅ | 第 113 轮 | 第 113 轮 16384 v1.17.98：install -r -d v1.17.97（175）解锁 1339 项 prefs 保留 0 FATAL → install -r v1.17.98（176）解锁 1339 项 0 FATAL（r113-u2.out.txt）；第 101 轮 v1.17.93→94 保留 79 项；第 67/66 轮 |
| E | 扩展目录原地热覆盖后状态不丢 | ✅ | 第 61 轮 | 雨见 0.4.51→0.4.52 覆盖 16 文件 cmp 一致（备份 0.4.51，exclude_matches/crx-shim/.crx_storage_patch 保留，runtime 0.4.52）；第 56 轮；第 55 轮 |
| E | 卸载重装清数据后首启 | ✅ | 第 60 轮 | 16384 v1.17.65：主密码未知→pm clear→首启建库(<主密码>)→导入 r56 备份 90 items（73 密码）；基线变更：丢失 r57-r59 12 条测试条目；第 57 轮；第 49 轮 |
| E | 降级安装行为 | ✅ | 第 113 轮 | 第 113 轮 16384：v1.17.98/176 → install -r -d v1.17.97/175 成功→解锁保留 1339 项按名称本地模式、prefs（theme_color/browser_save/password_sort/autofill_enabled）保留 0 FATAL→install -r 升回 v1.17.98/176 1339 项（r113-u2.out.txt）；第 52 轮 v1.17.58→57 保留 67 项；第 19 轮 |
| E | 旧版数据目录多版本连续升级 | ✅ | 第 106 轮 | 第 106 轮 16384 v1.17.24(102)→40→60→80→95(173) 每级解锁 1339 项 0 FATAL（r106-upgrade3.log）；第 20 轮 v1.17.24→36 每步 1 项 fatal 0（r20-v117*-home.xml） |
| F | 清空数据后会话不复活 | ✅ | 第 101 轮 | 第 101 轮回归：wipeLocal 加 wipeEpoch+先 lock 再 wipe+Prefs.wipe commit（c391be9），扩展 [8.5] 并发清空 316 通过；第 97 轮两端读码 0 不一致；第 2 轮并发清空 |
| F | 剪贴板定时清除 | ✅ | 第 70 轮 | 16384 v1.17.73：默认不打敏感标记（prefs 无 clip_sensitive_tag）复制 r70pass 粘贴成功（ClipSensitiveTagTest 2）；第 65 轮 59s 清空；force-stop 第 48 轮 |
| F | 切后台/锁屏自动锁定 | ✅ | 第 68 轮 | 回归 16384 v1.17.72：注入 lock_min=1→HOME 后台 81s（13:32:34→13:33:55）→回前台锁屏 4 文本（r68-relock.xml）；第 49 轮 |
| F | 锁定后自动填充立即失效 | ✅ | 第 67 轮 | 回归 16384 v1.17.72：force-stop 后 Chromium 点密码框仅「解锁 PassVault/点击解锁」→ 点击进解锁页（r67-autofill-locked/unlock-auth.xml）；第 50 轮 |
| F | 日志/崩溃不吐明文密钥 | ✅ | 第 103 轮 | 第 103 轮两端读码+真机：扩展 src 无 console/log、Edge 探针 4 步敏感操作 0 事件 0 命中；Android 57 处 AppLog 仅计数/域名/id/错误，16384 敏感操作后 logcat 416KB/app.log 160KB/crash.log 780B 0 命中（r103-a*.txt、r103-ext-console.out.json）；第 5 轮 AppLog 扫描 |
| F | 导出文件权限与落盘位置 | ✅ | 第 114 轮 | 第 114 轮 16384 三格式导出落 /sdcard/Download 777 root:root：.pvault 944743B PVLT v1、JSON 1088722B、CSV 470283B 9789 行、0 FATAL（r114-export-*）；0B SAF 占位记未修候选；第 108/111 轮；第 98/94/77 轮 |
| F | FLAG_SECURE 生效 | ✅ | 第 104 轮 | 第 104 轮两端对比+16384 真机：MainActivity/AutofillAuthActivity/BrowserSaveActivity onCreate applyCaptureProtection 默认 true，设置开关 4 轮 300ms 内生效、重启保持（截图全黑 9087B / 可见 231846B）；扩展无等价 API 仅锁定清缓存；r104-a-*.png；第 5 轮 |
| F | 内存残留密钥、TOTP 窗口容错 | ✅ | 第 90 轮 | 第 90 轮 TOTP 两端对比：code/remaining/normalize 共享向量 162+15+13 一致；hasTotp 空白口径两端对齐（totp-blank-cases 14 条，反向红 2/1）；OTP 聚焦过滤/徽标映射对齐（browser-e2e [6b]，反向红 7）；16384 动态码 830580→939907；内存残留密钥：JS/JVM 字符串不可清零（第 33 轮已知限制） |
| F | 解锁会话持久化副本安全（加密/清除） | ✅ | 第 104 轮 | 第 104 轮 16384 全扫：vault.bin 熵 7.99 头 PVLT 01 0 明文、sync_base 仅 hash、prefs 无敏感、logs 0 命中；sync_base 损坏/vault 截断/files 只读均不崩，恢复后 79 项；锁定不持久化（force-stop 需重解锁）；r104-b6-*.out.txt；第 7 轮 [8.8] |
| G | 导出→导入→再导出字段一致 | ✅ | 第 88 轮 | 第 88 轮 KDBX 导出→扩展 decode/encode→导入→再导出 DIFF=0 96 items（round-20270102-0156/）；第 79 轮 Bitwarden JSON 整秒时间戳 .000Z+空串 tag 对齐（bw-export-cases.json）；第 73 轮 94 items 往返 fieldsDiffs=0；第 69 轮；第 66 轮 |
| G | 畸形数据两端解析一致 | ✅ | 第 84 轮 | 第 84 轮 Bitwarden JSON 导入两端对比（interop.js 129–257 vs Interop.kt 142–266）一致：BOM/encrypted/items 非数组拒绝、type 1–4 字段与 secret 映射、parseIsoMillis、skipped（round-20270101-2342/）；第 78 轮 entries-validate 11 条+dialog-title 7 条共享向量；第 71 轮 pvault-weird |
| G | 两端同时改不同条目后合并 | ✅ | 第 88 轮 | 第 88 轮真实 WebDAV 双端并发新增不同条目：Android r88-android-new × 扩展 r88-ext-new→合并 local=98 remote=97 merged=98 PUT 17725B 远端 98 items 无冲突副本（round-20270102-0156/）；第 84 轮 412 并发 PUT；第 77 轮；第 67 轮；第 60 轮 |
| G | 两端同时改同一条目冲突处理 | ✅ | 第 101 轮 | 第 101 轮真实 WebDAV 同条目并发：Android 改密码 B7Pass1!×扩展改标题 R101-B7-EXT→远端 98 items 主条目(B7Pass0!)+冲突副本 1 条(B7Pass1!)，密码修改记录保留；第 85 轮 merge-cases 17 组共享向量；第 83 轮同时删除同一条目；第 82 轮删除 vs 编辑 |
| G | 字节级往返 + 保存-重开-再保存幂等 | ✅ | 第 87 轮 | 第 87 轮 KDBX 解码 updatedAt 外部修改/回收站时间对齐 Android（kdbx-decode-meta 6 条，反向红 1，ext-v0.4.58）；第 81 轮 isMarkdown 往返对齐（b27c3a0）；16384 v1.17.75 导出 KDBX 17101B→扩展往返 idem=true→再导出 diffs=0 二进制保留（verify-r75-rt*.txt） |
| G | .pvault 扩展↔Android 解密往返 | ✅ | 第 89 轮 | 第 89 轮 32188B 96 items 往返 DIFF=0 rev/updatedAt 一致（round-20270102-0226/）；第 80 轮两端对比+32034B 往返 79 项（r80-mainA-pvault）；第 74 轮 31455B 94 items idem（verify-r74-pvault）；第 71 轮 |
| H 规模与性能 | 2000 条库两端性能基准 | ✅ | 第 112 轮 | 第 112 轮 @900x1600：Android 1339 项滚动 524 帧 janky 1.34%/搜索 2.71s/冷启动 401–1060ms/PSS 113.9MB；扩展 1339 项库（1206 密码）渲染 787ms/搜索 151ms/开关 ×15 253–421ms（r112-a-perf*.out.txt、r112-ext-popup.out.txt）；第 110 轮 @1080x2400 559ms/92.4MB/0.57%/3.33s；第 68 轮 bench-ext |
| H | 批量导入 500 条、大附件 | ✅ | 第 86 轮 | 第 86 轮 1000 条批量导入 252335B 约 4.05s→1079 项、搜索/体检/滚动正常、PSS 129MB(1.6×)、无 FATAL（round-20270102-0043/）；第 82 轮 1MB 备注导入 80 项成功；详情渲染 ANR 已修 detailDisplay 截断（Native 546MB→10.4MB，v1.17.84）；12MB 附件跨端往返 sha256 704821f4 第 19 轮；500 条批量导入第 13 轮 |
| H | APK 冷启动、常驻内存峰值 | ✅ | 第 112 轮 | 第 112 轮 @900x1600 1339 项 v1.17.98：冷启动 1060/1042/401ms、PSS 113.9MB（Java 5.8/Native 24.6）；第 110 轮 @1080x2400 559ms/92.4MB；第 111 轮 monkey 后 PSS 241.9MB；第 50 轮 729ms；第 13 轮 1220ms/68.7MB |
| H | UI 卡顿（jank）观察 | ✅ | 第 112 轮 | 第 112 轮 16384 v1.17.98 @900x1600：滚动 15 次 524 帧 janky 7(1.34%)、50th 19/90th 24/95th 29/99th 40ms（r112-a-perf3.out.txt）；扩展 1206 项 popup 渲染 787ms/开关 ×15 253–421ms（r112-ext-popup.out.txt）；第 50 轮 121 帧 4.13%；第 19 轮 6(4.38%) |
| I 兼容性与手工 | Android 自动填充服务识别 | ✅ | 第 100 轮 | 第 100 轮 dumpsys autofill defaultService=com.passvault.app/.autofill.PassVaultAutofillService、Service Label=PassVault 自动填充；第 1 轮 dumpsys autofill |
| I | 真实 Edge/Chrome/雨见自动填充（iframe/多表单/动态渲染） | ✅ | 第 115 轮 | 第 115 轮两端读码+真机 16384 Chromium 18382：无form多表单 B-PASS 填 65538/65539、动态渲染 D-PASS 填 131076/131077、iframe F-PASS 填 196608/196609 均只填配对组 0 不一致（r115-a-*）；第 109 轮预填值覆盖+事件；第 98 轮；雨见 hidden/无会话 blocked |
| I | 保存提示条、密码生成器插入 | ✅ | 第 99 轮 | 第 99 轮 登录保存决策跨端对比：空白密码（NBSP/U+2007/U+202F/BOM）两端统一 JS trim 判空、更新补浏览器标签对齐（login-save 19 条，反向红 10/1）；第 98 轮 多表单配对（[5c]）；第 52 轮 fill-e2e 保存提示条/生成器插入；第 10 轮 [5b] |
| I | 深色模式、字体放大、TalkBack | ◐ | 第 113 轮 | 第 113 轮 字体单位扩展 popup.css 93 处 px 固定 vs Android sp；fontScale 1.5/2.0 真机锁屏/主页 1339 项/编辑页字段完整 0 FATAL；Edge setPageScaleFactor 1.5 视口 649/974 无错乱；TalkBack 扩展 buttons84/aria0/role0/emoji7 vs Android contentDescription HomeScreen7 处；第 108 轮深色一致；第 96 轮 fontScale |
| I | 横竖屏/分屏/小窗、不同 DPI | ◐ | 第 112 轮 | 第 112 轮扩展侧（Edge headless）：tablet 判定 maxTouchPoints>0 && min(screen)≥600 → 440x600、DPI 1/2/3 渲染 1206 项正常、emulatedMedia dark/light ×4 跟随（r112-ext-popup.out.txt）；第 107 轮 Android 小窗 480x800@420 compact、横屏 1600x900@320 1339 项；第 95 轮窄视口修 0.4.65；分屏 blocked |
| I | 真实 Chrome/短信/微信触发自动填充 | ◐ | 第 111 轮 | 第 111 轮两端读码对照 0 不一致（触发/可填充/评分/排序/自动填充条件/OTP/锁定态；保存提示默认 Android 关 vs 扩展开=设计差异）+真机 Chromium 候选 r21-login/bob@example.com/R111-E2E-ED→填 r111e2e/9 位/input u=1/logcat autofilled；browser_save 开 offer save 提交不弹保存（平台观察）；缺短信/微信 App；第 106 轮空白凭据；第 94 轮阈值；第 98 轮多表单 |
| I | 低 API 级别模拟器抽查 | ⬜ | — | blocked: 第 114 轮复核 MuMu VM0/VM1 均 Android 15.0、sdk 35，无低 API 模拟器（第 26/91/94/103/106/107/108/109/110/111/112/113/114 轮复核）；第 92 轮 offline |
| J 发布产物验收 | zip/apk digest + 签名 + 版本号 | ✅ | 第 101 轮 | ext-v0.4.70 zip 257033B c67f0309… = Release digest；v1.17.94 APK 10476035B 6811bf24… = Release digest、签名 a071dacd…；CI 53249110853/53249110673 success；16384 171→172 保留 79 项 |
| J | 解压清单无多余文件、雨见目录与 dist 字节一致 | ✅ | 第 101 轮 | 雨见 0.4.70：发布包 16 文件覆盖后 16/16 非 manifest 字节一致、manifest 0.4.70 保留 exclude_matches/key(392)、crx-shim.js/.crx_storage_patch 保留、runtime 0.4.70（备份 0.4.69）、解压 vs dist 17/17（rainsee-0.4.70.txt） |

**覆盖率速查（每轮更新）**：✅ 已验证 60 项 / ◐ 部分 3 项 / ⬜ 未覆盖 1 项（共 64 子项）；**加权未覆盖率 3.9%**（⬜ 计 1、◐ 计 0.5），上限 25%。优先补 ⬜（1 项 blocked），其次把 ◐ 的 3 项补成 ✅。

## 代码线索（待真机验证，不算 bug）
> 只有读代码产生的猜想（还没真机复现的）**只能写这里**，不许写进「已修问题」。
> 状态：待设计 / 已设计待跑 / 跑过无异常 / 已验证为 bug（转已修问题）

| 日期 | 来源 | 线索 | 转成的场景 | 状态 |
|---|---|---|---|---|
| 2027-01-02 | 读码（两端对比） | 同页多 <form> 保存路径：扩展 collectLoginFromScope 取提交表单最近组（[5c] 已锁），Android BrowserFields.add 遇不同 form group 置 invalid→build() 返回 null 不提供保存（BrowserLogin.kt:99-111）；Chromium onSaveRequest 结构是否含多 form 未验证 | 真机两 form 页提交第二组看是否弹保存提示 | 待设计 |
| 2027-01-02 | 读码+共享向量 | 扩展测试套件未读 interop/merge-cases.json（MergeCrossEndTest 注释称两端同跑，browser-ext/test 无引用）；临时脚本 r85-merge-ext.mjs 跑扩展 mergeVaults 17/17 一致；skippedRemoteIds 扩展无对应（entryToItem 不抛，未触发） | 扩展 test 补 merge 共享向量回归（防漂移） | 待设计 |
| 2027-01-02 | 读码（两端对比） | 下载响应上限 Android MAX_DOWNLOAD_BYTES=100MB vs 扩展 readBody 默认 64MB；超时 Android connect15/read60/write60/call120 vs 扩展单请求总 60s（含连接+读 body）；超时/网络异常文案不同（扩展「网络请求超时/失败」vs Android「网络错误：...」） | 弱网/大响应场景真机对比 | 待设计 |
| 2027-01-02 | 读码+单测 | 扩展 webdav.mjs [15] 只测临时文件 PUT 500 不重试，未测连接中断 retry=false 不重试（Android 本轮已加单测锁定） | 扩展 webdav.mjs 补 retry=false 连接中断断言 | 待设计 |
| 2027-01-02 | 读码（两端对比） | 字段过滤：扩展 classifyInput 跳过 disabled/readOnly/不可见（content.js:120-121）；Android traverse 只判 visibility==VISIBLE + isEditable，不显式排除 disabled（Chrome 是否报告 disabled input 未验证） | 真机 disabled 输入框自动填充对比 | 待设计 |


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
| 第 106 轮 | 无 flaky（扩展 1977 首跑即绿、Android 537 全绿） | — |
| 第 107 轮 | 无 flaky（Android 540 全绿；扩展 1977 基线首跑全绿） | — |
| 第 108 轮 | 扩展全量首跑 4/9 套件红（kdbx-roundtrip/webdav/edge-cases/service-worker/browser-e2e 0 通过 1 失败 0.1s，与 Android gradle 并发启动时），复跑 9/9 1977 全绿；2 次跑 1 红 1 绿，疑似并发资源竞争，下轮观察 | — |
| 第 109 轮 | 无 flaky（扩展 1977 首跑即绿、Android 540 全绿；本轮串行跑验证并发假设） | — |
| 第 114 轮 | 无 flaky（扩展 1981 首跑全绿、Android 544→545 全绿） | — |
| 第 115 轮 | 无 flaky（扩展 1981 首跑全绿、Android 545 全绿） | — |

## 性能基线
| 指标 | 值 | 设备/版本 | 日期 |
|---|---|---|---|
| **第 112 轮 · UI 卡顿复测 @900x1600** | Android 1339 项：滚动 524 帧 janky 7(1.34%) 95th 29ms；搜索 github 2.71s→30 项；冷启动 1060/1042/401ms；PSS 113.9MB；扩展 1206 项渲染 787ms/DOM 7497/搜索 151ms/开关 ×15 253–421ms；分辨率第 111 轮重启回默认 900x1600@320（第 110 轮 @1080x2400 不可直比） | v1.17.98/ext 0.4.73/16384 | 2027-01-02 |
| **第 111 轮 · monkey 2000 压测** | 18:54:06–18:55:34 事件 2000 RC=0 0 CRASH/ANR/FATAL；压测结束 App 前台 PSS 241.9MB（RSS 353.5MB）；重启解锁后 PSS 73.5MB（第 110 轮 92.4MB）；vault.bin 941336→941384→941712B | v1.17.98 / 16384 | 2027-01-02 |
| **第 110 轮 · 1339 项真实规模库复测** | 冷启动首启 998ms/二次 COLD 559ms（基线 413ms +35%）；解锁后 PSS 92.4MB（Java 8.4/Native 24.0，基线 98.5MB）；滚动 15 次 526 帧 janky 3(0.57%) 50th 18/90th 19/95th 20/99th 26ms；搜索 github 3.33s→30 项（基线 2.63s）；文件夹快捷标签「二级-01」39 项；同步合并 2087 条 2.3s | v1.17.98 / 16384 | 2027-01-02 |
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
| Android 单测 | 545 | 2027-01-02 | v1.17.99 / versionCode 177（新增 WebDavClientTest retry=false 连接中断 1 项；545 全绿） |
| 浏览器扩展 | 1981（9 套件：fields 196 / vault-ops 415 / favicon 66 / update 32 / kdbx-roundtrip 338 / webdav 157 / edge-cases 342 / service-worker 320 / browser-e2e 115） | 2027-01-02 | ext-v0.4.73（本轮未改扩展；1981 首跑全绿） |

## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2027-01-02 | tools 修复（无发版） | 无发版 | — | 基线扩展 1981 全绿 / Android 545 全绿；A I 自动填充 iframe/多表单/动态渲染 两端读码+真机 Chromium（0 不一致）；B 类别8 E KDBX 3.1/4.0 旧库真机导入 3 样本 + 类别4 损坏/KDF 极端 6 样本；16384 v1.17.99 1339 项 0 FATAL |
| 2027-01-02 | 155cc58(A) | v1.17.99 | release 53296943792 ✓ | APK 10476039B 5f1df868… = Release digest、签名 a071dacd…；16384 176→177 install -r 保留 1339 项 0 FATAL；Android 545 全绿；扩展 1981 |
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线扩展 1981 全绿 / Android 544 全绿；A I 深色/字体放大/TalkBack 两端读码+测量（fontScale 1.5/2.0 真机 1339 项、扩展 px 固定/aria 0/emoji 7）；B 类别4 异常 URL/300 字符密码自动填充 + 类别5/6 输入法切换；U2 降级 1.17.97→升回 1.17.98 保留 1339 项；0 FATAL |
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线扩展 1981 全绿 / Android 544 全绿；A H UI 卡顿（jank）两端读码+测量（Android 524 帧 janky 1.34%/搜索 2.71s/冷启动 401–1060ms/PSS 113.9MB；扩展 1206 项渲染 787ms/搜索 151ms）；B 类别9 扩展暴力 + 类别5/6 真机 500/502/slow8/slow20/恢复/清除；0 FATAL |
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线扩展 1981 全绿 / Android 544 全绿；A I 真实 Chrome 自动填充读码+真机 Chromium（候选/填充/TOTP；保存提示设计差异）；B 类别1 monkey 2000（0 CRASH/ANR/FATAL）+ 类别8 回归（vault.bin 000/theme_color int）+ 端到端（新建→编辑→TOTP→自动填充→删除→回收站恢复→导出）；16384 v1.17.98 1339 项 0 FATAL |
| 2027-01-02 | 5b43e21(A) | v1.17.98 | release 53282783327 ✓ | APK 10476035B 380e1ed5… = Release digest、签名 a071dacd…；16384 175→176 install -r 保留 1339 项；清除配置 sync_base 删除、重配同 id 远端 1340 项不删本地（修前 1339→1）、0 FATAL；Android 544 全绿；扩展 1981 |
| 2027-01-02 | 5b43e21(E) | ext-v0.4.73 | release 53282517085 ✓ | zip 258096 1a653261… = Release digest；雨见 0.4.73 覆盖 16 文件 16/16 非 manifest 字节一致、key(392)/exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.73（备份 0.4.72）；扩展 1981 全绿（service-worker 320）；Android 544 全绿 |
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线扩展 1977 全绿 / Android 540 全绿；A 自动填充预填值/事件两端 0 不一致+雨见注入；B 401/403 + 发现 P0 数据丢失（残留基线删本地 1339→1，已恢复 1339） |
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线扩展 1977 全绿 / Android 540 全绿；A I 深色模式两端对比+真机 0 不一致；B 类别8 导出三格式 777 + 类别5 切后台/锁屏/5xx mock 恢复；收敛趋势 99–108 补齐 |
| 2027-01-02 | ba41cdc(A) | v1.17.97 | release 53273148429 ✓ | APK 10476039 4b34b088… = Release digest、签名 a071dacd…；16384 174→175 install -r 保留 1339 项；chmod 000 vault.bin 冷启动不崩（修前 FATAL）→ 恢复 600 解锁 1339 项 0 FATAL；Android 540 全绿；扩展 1977 |
| 2027-01-02 | 296c77c(E) | ext-v0.4.72 | release 53269416889 ✓ | zip 258026B 779e0776… = Release digest；雨见 0.4.72 覆盖 16 文件 16/16 与 dist 字节一致、exclude_matches/key(392)/crx-shim/.crx_storage_patch 保留、runtime 0.4.72（备份 0.4.71）；扩展 1977 全绿（edge-cases 342、browser-e2e 115）；Android 537 全绿 |
| 2027-01-02 | 296c77c(A) | v1.17.96 | release 53269867680 ✓ | APK 10476039B 6374e614… = Release digest、签名 a071dacd…；16384 173→174 install -r 保留 1345 项；复测 R106-KBOM 不填 BOM（修前填 •）；Android 537 全绿；扩展 1977 全绿 |
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线扩展 1917 全绿 / Android 536 全绿；A E 旧数据/旧配置迁移两端读码 0 不一致；B 类别4 KDBX 异常导入 4 样本（empty/trunc/random/badmagic 失败弹窗保持不崩库不变 1339 项 0 App FATAL）；设备被用户占用（rv2000 导入 79→1339 项）致 KDF 极端 2 样本+类别5 blocked；16384 v1.17.95 |
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线扩展 1917 全绿 / Android 536 全绿；A F FLAG_SECURE 两端对比 0 不一致（16384 截图全黑/开关 300ms 生效/重启保持，扩展无等价 API）；B 类别6 存储副本安全（vault.bin 熵 7.99 0 明文、损坏/截断/只读不崩）+ 类别5 生命周期（切后台保留、后台 68s 自动锁定、横屏旋转）；16384 v1.17.95 79 项 0 FATAL |
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线扩展 1917 全绿 / Android 536 全绿；A F 日志不吐密钥两端 0 命中（16384 logcat 416KB/app.log 160KB/crash.log + Edge 探针 0 事件）；B 类别4 异常输入（910 字符标题、异常 JSON 3 条导入逐字符保留）+ 类别8 回归（小窗 480x800@420 解锁按钮、配置类型不匹配、超长截断）；16384 v1.17.95 79 项 0 FATAL |
| 2027-01-02 | 4c8fbcd(E) | ext-v0.4.71 | release 53253306702 ✓ | zip 257904B 29f06dcd… = Release digest；雨见 0.4.71 覆盖 16 文件 16/16 非 manifest 字节一致、exclude_matches/key(392)/crx-shim/.crx_storage_patch 保留、runtime 0.4.71（备份 0.4.70）、解压 vs dist 17/17；扩展 1917 全绿（kdbx-roundtrip 338）；Android 536 全绿 |
| 2027-01-02 | 4c8fbcd(A) | v1.17.95 | release 53253577371 ✓ | APK 10476039B 65da9115… = Release digest、签名 a071dacd…；16384 172→173 install -r 保留 79 项；6c 复测 theme_color int 冷启动正常到锁屏解锁 79 项 0 FATAL；Android 536 全绿；扩展 1917 全绿 |
| 2027-01-02 | 4de60a9(E) | ext-v0.4.70 | release 53249110853 ✓ | zip 257033B c67f0309… = Release digest；雨见 0.4.70 覆盖 16 文件 16/16 非 manifest 字节一致、exclude_matches/key(392)/crx-shim/.crx_storage_patch 保留、runtime 0.4.70（备份 0.4.69）、解压 vs dist 17/17；扩展 1882 全绿（service-worker 316）；Android 532 全绿 |
## 收敛趋势

> 每 10 轮统计一次（本节独立表格，不塞进覆盖记录）。第 74 轮补统计第 60–73 轮（14 轮，2027-01-01）。

| 统计区间 | 新发现 bug 数 | 其中「对齐」类 | 对齐占比 | P0 级问题数 | 判读 |
|---|---|---|---|---|---|
| 第 60–73 轮（14 轮） | 15（60:1 61:1 62:1 63:1 64:1 65:1 66:1 67:1 68:3 69:2 70:1 71:1 72:1 73:0） | 13 | 87% | 0 | 对齐占比 > 30%：优先语义契约层迁移（P0 欠债 49→46）；新 bug ≥5/10 轮，未进入收敛期 |
| 第 74–80 轮（7 轮） | 7（74:1 77:2 78:2 79:2 80:0） | 5 | 71% | 0 | 对齐占比 71% > 30%：继续语义契约层迁移；约 1 bug/轮未达 ≤2/10 轮收敛期 |
| 第 81–89 轮（9 轮） | 3（81:1 82:1 87:1，其余 6 轮 0） | 3 | 100% | 0 | 折算 3.3 个/10 轮，已接近 ≤2/10 轮收敛线；但「对齐」占比仍 100%，说明语义契约层（P0 欠债 37 处）未清完，新 bug 只是被压住不是消失 |
| 第 90–98 轮（9 轮） | 11（90:3 91:1 92:1 93:1 94:1 95:2 96:1 97:0 98:1） | 7 | 64% | 1 | 对齐占比 64% > 30%：优先语义契约层迁移（P0 欠债 36 处，本轮 37→36）；折算 12.2 个/10 轮高于 ≤2/10 轮收敛线，未进入收敛期（上一周期 81–89 为 3 条/9 轮、P0=0） |
| 99–108 轮（10 轮） | 9（99:2 100:1 101:2 102:2 103:0 104:0 105:0 106:1 107:1 108:0） | 0 | 0% | 4 | 新 bug 9/10 轮 ≥5 且 P0=4 → 未进入收敛期、不提降档；字面对齐 0% 但两端不一致语义类 5/9=56%，语义契约层仍需收拢；继续按矩阵深挖 |

> 更早记录见 docs/ledger-archive/2027-Q1.md
