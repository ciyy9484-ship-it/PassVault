# PassVault 测试台账

更新时间：2027-01-01 16:28 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 40KB / 400 行**：超过就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账只保留最近 20 轮 / 30 条。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2027-01-01 15:46–16:28 | 第 74 轮 | 按建议 G/D+自选 ◐ I：A/G 自动填充字段分类空白口径对齐扩展（JsText.JS_WS/trim + 共享向量 field-classify 28 条，反向红 1）；G .pvault 31455B 94 items 往返 idem=true；D mock 断网/恢复 2448ms/503/清除回本地；I 深色+字体 1.5 77 项→恢复；J v1.17.74 | 修 1（v1.17.74）；round-20270101-1546/ |
| 2027-01-01 15:15–15:50 | 第 73 轮 | 按建议 G/C+自选 ◐ I：G 导出→导入→再导出字段一致（设备 17069B 94 items→扩展 15621B idem→推回导入→再导出 17069B fieldsIdentical=true 二进制/androidPackage 保留）；C 扩展全量 1585（[8.8] 重载恢复）；I 横屏 1600x900/420 77 项→恢复；J 无修复不发版 | 无新 bug；round-20270101-1535/ |
| 2027-01-01 15:03–15:25 | 第 72 轮 | 用户反馈 扩展笔记图片未找到二进制（markdown.js safeId 删点号→data-img-id=img1 与二进制 img-img.1 不匹配；id 原样保留+edge-cases/browser-e2e 断言）；KDBX r23-gc-note img.1 验证 match=true；合并 71 轮 .pvault 数组修复发 ext-v0.4.54（b220643/CI 53105128294/雨见 16 文件 cmp 一致） | 修 1（ext-v0.4.54）；round-20270101-1442/ |
| 2027-01-01 14:36–14:55 | 第 71 轮 | 按建议 G/D+自选 ◐ F：.pvault 导入 items 数组元素扩展保留/Android 丢弃两端不一致（扩展 filter 排除数组，向量 pvault-weird 加 [1,2]/[]）；G 设备导出 .pvault 31455B 94 items→扩展 pvlt 解密 androidPackage 保留→加密推回导入；D mock 断网/恢复/503/清除；F TOTP 243664=扩展；J 不发版（1/3） | 修 1（未发版）；round-20270101-1442/ |
| 2027-01-01 14:05–14:50 | 第 70 轮 | 用户需求：①复制密码后 CJ 输入法剪贴板不立即显示（根因 EXTRA_IS_SENSITIVE → 默认不打标记+设置开关，单测 2）；②新功能绑定应用显示图标（AppBindings/AppPicker，编辑/详情/首页，单测 4）；r70-app 绑定设置 94 items 往返 idem=true；J v1.17.73 | 修 1+新功能 1（v1.17.73）；round-20270101-1417/ |
| 2027-01-01 13:50–14:30 | 第 69 轮 | 按建议 G/C+自选 ◐ I：PV_Data 非字符串/顶层非对象/_pvNoteOrder 解析两端对齐（Android parsePvData+扩展 String(v)；共享向量 kdbx-pvdata 33 条，反向红 1/1）；旧版 _pvEntries 扩展迁移；G 设备导出 93 items 往返 idem=true；C 冷启动 76 项；I Chromium 填充 r63u；J 不发版（2/3） | 修 2（未发版）；round-20270101-1350/ |
| 2027-01-01 13:17–13:40 | 第 68 轮 | 按建议 G/C+超期回归 F/H+自选 ◐ I：KDBX 类型判定/图片 id/pvault 顶层数字语义契约迁移对齐扩展（共享向量 kdbx-type 7 条/note-image 13 条/pvault-top 36→41，反向红 3）；G 同条目冲突远端胜 mergeOk=true；C 解锁连点 3 次 76 项；F lock_min=1 后台 81s 锁屏；I 深色+字体 1.5；H 2000 条基准同量级；J 不发版（累积 1/3） | 修 3（未发版）；round-20270101-1317/ |
| 2027-01-01 12:47–13:06 | 第 67 轮 | 按建议 G/C+自选 ◐ I+候选评估：URL 校验剥离首尾 C0 对齐扩展 new URL（url-cases 27→35 两端同读，反向红 1）；G 两端同时改不同条目合并 mergeOk=true；C 切后台被杀冷启动 76 项；F 锁定后自动填充仅解锁提示；I 横屏 1600x900/420 76 项；E 150 保留 76；J v1.17.72 | 修 1（v1.17.72）；round-20270101-1248/ |

## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| 自动填充字段分类空白口径两端不一致：signals/autocomplete/inputType 含 NBSP/BOM/U+001C 时扩展识别为 otp/username/password、Android 返回 null | classifyField 用 Java \s（仅 ASCII）+ Kotlin trim（不剥 BOM、把 U+001C–1F 当空白）+ 只按空格/TAB 拆 autocomplete；改 JsText.JS_WS/JsText.trim；共享向量 field-classify 28 条两端同读，反向红 1 | 5aacf69 | v1.17.74 |
| 浏览器扩展笔记图片显示「（图片 xxx 未找到二进制）」（用户反馈） | markdown.js 渲染 ![](monica-image://<id>) 用 replace(/[^A-Za-z0-9_-]/g,'') 过滤 id：Android 端图片 id 含点号（img.1，二进制 img-img.1）被改成 img1 → popup 按 img-<data-img-id> 找不到二进制；改 id 原样保留（inline 已整体 HTML 转义）+edge-cases/browser-e2e 断言 | b220643 | ext-v0.4.54 |
| .pvault 导入 items 含数组元素（[1,2]/[]）两端不一致：扩展 normalizeVault filter typeof==='object' 把数组当条目保留（多 2 条），Android parsePvaultJson as? JsonObject 丢弃 | normalizeVault filter 加 !Array.isArray(it)；向量 pvault-weird.json items 加 [1,2]/[]（两端仍 6 条）；InteropPvaultTest 加断言；扩展 304→305 绿 | 8af2b61 | 未发版（第 71 轮，1/3） |
| 复制密码后 CJ 输入法剪贴板不立即显示（要过一会才出现） | Ui.copySensitive 无条件打 EXTRA_IS_SENSITIVE，Android 13+ 输入法默认不把敏感剪贴板内容放进面板/历史；改默认不打标记+设置「复制时标记为敏感内容」开关默认关（Prefs.clipSensitiveTag）；ClipSensitiveTagTest 2 项 | d53e250 | v1.17.73 |
| KDBX PV_Data 非字符串/顶层非对象两端不同：Android 严格 Map<String,String> 遇非字符串值整段丢，扩展逐键 String(v) 保留 | KdbxVault.parsePvData 改 JsonElement 宽容解析（数组/字符串索引键、null 跳过、jsString）；_pvNoteOrder 改 JS Number+trunc（JsText.stringToNumber）；扩展 decode 值 String(v)；kdbx-pvdata 向量 33 条两端同读；反向红 1/1 | aefb015 | 未发版（69 轮 2/3） |
| 旧版 PV_Data._pvEntries 自定义字段扩展 decode 未迁移（Android 解析合并，扩展跳过 → 旧库导入扩展丢自定义字段） | kdbx.js parseLegacyEntries 对齐 Android List<FieldEntry> 规则（整段作废/缺失默认/同名跳过）；Android legacy key isNotBlank→JsText.isBlank；共享向量 entries-legacy 7 条两端同读 | aefb015 | 未发版（第 69 轮，2/3） |
| KDBX 条目类型判定两端不同：无 PV_Type 时 Android 只判 notes 非空且 password 空→note，扩展 kdbx.js 还要求 UserName 空 → 带用户名+备注无密码条目 Android 判 note 扩展判 password | KdbxVault type 改 pv(PV_Type).ifEmpty{ notes 非空 && Password 空 && UserName 空 -> note }；kdbx-type-cases.kdbx 7 条两端同读；反向红 1 | ee63553 | 未发版（第 68 轮，1/3） |
| 笔记图片 id 空白集两端不同：Android extractImageIds 正则 Java \s 不含 NBSP/BOM/全角空格且 Kotlin trim → 尾部 NBSP 等被保留，扩展 types.js 用 JS \s + JS trim 排除 | 正则改 JsText.JS_WS（单一权威，Markdown.kt 复用）+ JsText.trim；note-image-cases.json 13 条两端同读；反向红 1 | ee63553 | 未发版（第 68 轮，1/3） |
| .pvault 顶层数字字符串 trim 两端不同：Android pvaultTopNumber 用 Kotlin trim（BOM 不剥）→ BOM+"7" 得 1，扩展 JS trim 得 7 | Interop pvaultTopNumber 改 JsText.trim；pvault-top-cases 36→41 两端同读；反向红 1 | ee63553 | 未发版（第 68 轮，1/3） |

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2027-01-01 | G .pvault 往返+D 断网/5xx+I 深色字体+J 产物 | 16384 v1.17.74/152：install -r 保留 77 项；导出 .pvault 31455B 94 items→扩展 pvlt 解密 androidPackage 保留 normalizeIdem=true→再加密推回导入 77 项不变；WebDAV mock PUT 17117B/断网重试 1 次失败/恢复 2448ms 94=94/503 重试失败/清除回本地；深色+font1.5 77 项→恢复；0 FATAL | round-20270101-1546/ |
| 2027-01-01 | G 导出→导入→再导出+C 扩展重载+I 横屏 | 16384 v1.17.73/151：导出 17069B 94 items→扩展 decode/encode 15621B idem=true→推回导入 77 项→再导出 17069B fieldsDiffs=0 二进制 img-img.1/att 保留 androidPackage 保留（verify-r73-roundtrip*.txt）；扩展 1585 全绿；横屏 1600x900/420 77 项→恢复；0 FATAL | round-20270101-1535/ |
| 2027-01-01 | 用户反馈 笔记图片二进制+J 扩展产物 | 真实设备 KDBX r23-gc-note：content monica-image://img.1→md.render data-img-id=img.1→bins['img-img.1'] 存在 match=true（verify-r72-image.txt）；扩展 9 套件 1585 全绿；zip 251884B 7f0446f3… digest 一致；雨见 0.4.54 16 文件 cmp 一致 | round-20270101-1442/ |
| 2027-01-01 | G .pvault 往返+D 断网/5xx+F TOTP | 16384 v1.17.73/151：导出 .pvault 31455B 94 items→扩展 pvlt 解密 r70-app androidPackage 保留 normalizeIdem=true→扩展加密 31455B 推回导入 77 项不变 r70-app 仍显示「设置」；WebDAV mock 18362 首次 1893ms 断网重试失败/恢复 1567ms/503 重试失败/清除回本地；TOTP 243664=扩展；0 FATAL | round-20270101-1442/ |
| 2027-01-01 | 剪贴板+绑定应用+G 导出+I 设置页+J 产物 | 16384 v1.17.73/151：install -r 保留 76 项 0 FATAL；r70-app 绑定 com.android.settings 编辑/详情图标+名称；导出 17133B 94 items→扩展 decode androidPackage 往返 idem=true；复制 r70pass 粘贴成功、prefs 无 clip_sensitive_tag；安全页有开关；APK 10459651B fd6cd34d… 签名 a071dacd… | round-20270101-1417/ |
| 2027-01-01 | G 导出往返+C 冷启动+I Chrome 填充 | 16384 v1.17.72/150（未发版）：设备导出 16909B 93 items→扩展新代码 decode→encode 15461B→decode idem=true；force-stop 冷启动 4 文本→解锁 76 项 0 FATAL；Chromium 点密码框→「选择 PassVault 密码」→picker 搜 r63-e2e→填充 r63u/• | round-20270101-1350/ |
| 2027-01-01 | G 同条目冲突+C 解锁连点+F 锁屏自锁+I 深色/字体+H 性能基准 | 16384 v1.17.72/150（未发版）：r54-密码备注+r68-local，扩展同条目+r68-ext updatedAt 晚 60s→导入→导出 16941B 93 items remoteWins=true；冷启动连点解锁 3 次→76 项 0 FATAL；lock_min=1 后台 81s 锁屏；night+font1.5 锁屏/首页 76 项→恢复；2000 条 bench 同量级；prefs 3 键 | round-20270101-1317/ |
| 2027-01-01 | G 不同条目合并+C 切后台+F 自动填充+I 横屏+J 产物 | 16384 v1.17.72/150：install -r 保留 76 项 0 FATAL；注入 U+001C dav_url 修前保存被拒/修后通过 normalize 去尾斜杠；合并 r67-local+r67-ext mergeOk=true；force-stop 冷启动 4 文本→76 项；Chromium 锁定点密码框仅解锁提示→解锁页；1600x900/420 76 项→恢复；APK 33cfff6a… 签名 a071dacd… | round-20270101-1248/ |
| 2027-01-01 | G 向量+往返+C 重载+F TOTP+E 安装+J 产物 | 16384 v1.17.71/149：install -r 保留 76 项 0 FATAL；BOM/NBSP dav prefs 修前保存被拒/修后清洗 url/user/dir→清除回基线；导出 16893B 93 items 扩展 idem=true；TOTP 470395=扩展；service-worker 305 [8.8]；APK 24721a94… 签名 a071dacd…；雨见 16 文件一致 | round-20270101-1220/ |
## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|

## 下轮建议（每轮开场必看，最新在最上面）
> 每轮结束把「下轮建议主攻维度 + 具体候选」写在这里，并删掉上一轮那行（只保留最近 1~2 条建议，避免堆积）。
> **开场第 1 步除了读台账，必须读这一节并优先按它执行**；如果本轮换了方向，要在覆盖记录里写明原因。
| 轮次 | 建议主攻 | 具体候选 / 理由 |
|---|---|---|
| 第 74 轮 → 第 75 轮 | 必选 G×1 + C/D×1（新一轮 2/3） | 第 74 轮发 v1.17.74：必选 G 字节级往返（第 69 轮）/畸形数据两端解析（第 71 轮）/同一条目冲突（第 68 轮）；C 解锁中重复提交（第 68 轮）/Android 切后台被杀（第 69 轮）/D 令牌过期只读（第 60 轮 ◐） |
| 第 74 轮 → 第 75 轮 | 自选 ◐ + 候选评估 | ◐ 最久未碰：I 雨见真机填充（第 55 轮）、I 真实 Chrome/短信/微信（第 69 轮）、I 横竖屏（第 73 轮）；候选评估：无积压未修候选；P0 欠债 46 处可继续迁移；台账接近 32KB，下轮先归档再写 |

## 索引（子项级覆盖地图；永不归档）
> 这张表**永不归档**，是判断「哪些做过、哪些没做」的唯一依据。
> **关键规则：不能因为某个大维度做过一次就打成「已覆盖」**——每个维度拆成子项，逐项写状态和最后轮次。
> 状态取值只有三种：`✅ 已验证`（有证据）/ `◐ 部分`（只做了部分子项）/ `⬜ 未覆盖`。
> **选向时看的是子项**：优先挑 `⬜` 和 `◐` 里最久没碰的那种，而不是看大维度。
> **重复检测**：即使某子项标 `✅`，也要写「最后轮次」；超过 6 轮没复测的，下轮应安排一次回归（防回归/防长期未测）。

| 维度 | 子项 | 状态 | 最后轮次 | 证据 / 备注 |
|---|---|---|---|---|
| A 功能正确性与边界 | 条目/分组 CRUD、回收站恢复 | ✅ | 第 70 轮 | 16384 v1.17.73：绑定应用新功能 r70-app 绑定 com.android.settings 编辑/详情/首页显示图标+名称（AppBindings/AppPicker，fields androidPackage，AppBindingsTest 4）；第 63 轮 CRUD/回收站；第 55 轮 |
| A | 搜索排序、密码生成器 | ✅ | 第 62 轮 | 搜索关键词 JS trim 口径对齐（0e4c8ab v1.17.67）：HomeScreen/noteMatchesQuery/passwordMatchesQuery/AutofillPickerModel 改 JsText，共享向量 search-cases 19 条两端同读（扩展 vault-ops 308、Android 486），反向红 3；PwGen gen(0) 对齐扩展（96a0d4d，第 51 轮）；中英 Collator 见未修候选 |
| A | 自动填充匹配规则 | ✅ | 第 74 轮 | 第 74 轮 classifyField 空白口径对齐扩展（AutofillParser 改 JsText.JS_WS/trim，共享向量 field-classify 28 条两端同读，反向红 1）；第 59 轮 match-cases 64+17；第 49 轮 normalizeDomain/isIpv4（7be2e62 v1.17.55）；第 35 轮 isJsBlank/jsTrim |
| A | TOTP 生成与倒计时 | ✅ | 第 58 轮 | 回归 479 全量：CrossEndTotpTest 162 条+normalized 13 条；16384 v1.17.64 解锁首页 78 项（r58 3 条带空格 secret 入库）；第 57 轮；第 55 轮 |
| A | 导入导出（KDBX/JSON/CSV） | ✅ | 第 70 轮 | 16384 v1.17.73：导出 17133B 94 items→扩展 decode r70-app fields 含 androidPackage 往返 idem=true（verify-r70-app.txt）；第 69 轮；第 60 轮 |
| A | Bitwarden 登录/两步验证/拉取/推送/退出 | ✅ | 第 55 轮 | 超期回归（第 47 轮）：BwImportFlowTest/BwTokenExpiryTest/BwMerge 等随 Android 全量 477 通过；folderId 保留第 47 轮；空白口径第 40 轮 |
| A | 安全体检各项判定 | ✅ | 第 59 轮 | 超期回归 481 全量：audit 共享样本随全量通过；第 50 轮 16384 v1.17.56 安全体检页面正常（r50-03）；第 34 轮 isWeak 对齐 9fbb941 |
| A | 列表摘要/预览/详情行/标题回退两端一致 | ✅ | 第 72 轮 | 第 72 轮扩展 markdown 图片 id 原样保留（data-img-id 与 KDBX 二进制 img-<id> 匹配，r23-gc-note img.1 验证）；第 70 轮绑定应用图标+名称；第 64 轮 Markdown 空白口径；第 59 轮 |
| A | 设置项生效与持久化 | ✅ | 第 70 轮 | 16384 v1.17.73：安全页显示「复制时标记为敏感内容」开关默认关（prefs 无 clip_sensitive_tag）；第 67 轮 dav_url 清洗；第 66 轮；第 52 轮 |
| B 畸形与恶意输入 | 畸形 JSON / Bitwarden 导入 | ✅ | 第 56 轮 | .pvault item 级畸形类型 28 条共享向量两端同读（扩展 vault-ops 203 + sw 300、Android InteropPvaultTest 7）；顶层类型第 55 轮；原型键第 54 轮 |
| B | Markdown/图片引用 O(n²) fuzz | ✅ | 第 64 轮 | 回归 488 全量：MarkdownTest O(n²) 线性用例过；共享向量 note-markdown 10→25 条（BOM/NBSP/全角空格/U+001C/U+2028）两端同读，Md.plain/build 空白口径对齐扩展；第 3 轮 |
| B | 损坏/截断 KDBX、KDF 极端值 | ✅ | 第 41 轮 | 16384 v1.17.49 导入 500B 截断样本 toast 报错不崩、条目仍 48（r41-13/14）；CorruptKdbxTest 全量 455；kdbx-roundtrip [9]；KDF 上限第 24 轮 |
| B | 压缩炸弹、重复 UUID、超长字符串 | ✅ | 第 18 轮 | 炸弹 200MB：扩展 10.4s/1102MB 不崩、Android OOM 修复（r18）；50MB 第 13 轮；重复 UUID 第 15 轮；超长第 12 轮 |
| B | emoji/零宽/RTL/组合字符 | ✅ | 第 34 轮 | audit-cases 新增 emoji-mixed-a/1、emoji-cjk 代理对弱密码判定两端一致（9fbb941/f0ec735）；unicode-cases.kdbx 跨端逐字符一致 第 9 轮 |
| B | 畸形 TOTP secret / base32 填充 | ✅ | 第 58 轮 | 带空格普通 secret 归一化两端同规则（normalized 13 条共享向量两端同读，反向红 3）；Steam Base64 无 padding 10 条两端一致；%FF/负时间第 57 轮；第 37 轮 |
| C | 慢 WebDAV 同步 × 清空本机数据 | ✅ | 第 54 轮 | 回归 service-worker 298 项全通过：[8.5] 同步中清空 [8.6] 配置/偏好×清空；第 45 轮；6ec6cda 第 4 轮 |
| C | 配置/偏好保存 × 清空并发 | ✅ | 第 4 轮 | 6ec6cda |
| C | 解锁中重复提交、锁定/切换库 | ✅ | 第 68 轮 | 回归 16384 v1.17.72：force-stop 冷启动→输主密码→解锁连点 3 次→仅进一次首页 76 项 0 FATAL（r68-triple-home.xml）；第 64 轮 |
| C | 扩展重载/浏览器重启状态恢复 | ✅ | 第 73 轮 | 回归扩展全量 1585（service-worker 305 含 [8.8] 会话持久化：不含明文/重启恢复/锁定清除/损坏回锁定）；browser-e2e 80 锁定→解锁图片仍加载；第 69 轮；第 66 轮 |
| C | Android 切后台被系统杀掉再回来 | ✅ | 第 69 轮 | 回归 16384 v1.17.72：force-stop → 冷启动锁屏 4 文本 → 解锁首页 76 项 0 FATAL（r69-cold-lock/home.xml）；第 67 轮；第 63 轮 |
| C | 双端同时改同一条目/分组 | ✅ | 第 65 轮 | 16384 v1.17.70：本地改 r54-密码备注 +r65-local → 扩展改同条目 notes=r65-ext（updatedAt 晚 5s）→ 导入远端胜 r65-ext（r65-r54-detail3.xml）+ MergeCrossEndTest 随全量 489；第 47 轮 |
| D 环境与异常 | WebDAV MOVE 不可用回退 | ✅ | 第 1 轮 | ext-v0.4.23 临时文件清理回归 |
| D | 未配置 WebDAV 点同步 | ✅ | 第 1 轮 | toast 不崩溃 |
| D | SAF 导出权限（0 字节） | ✅ | 第 5 轮 | MediaStore 兜底；KDBX 2861B / .pvault 3050B 实测 |
| D | 断网/弱网/超时/远端 5xx | ◐ | 第 74 轮 | 16384 v1.17.74 WebDAV mock 18362：首次 PUT 17117B；断网 GET 重试 1 次失败（2023/2018ms）；恢复 2448ms local=94 remote=94 needPut=false；503 重试 1 次失败；清除回本地（r74-*-logcat.txt）；写满未测 |
| D | 令牌过期、存储只读/写满 | ◐ | 第 60 轮 | 回归：BwTokenExpiryTest 随 Android 全量 482 通过；第 59 轮；16384 chmod 555 第 47 轮；写满未测 |
| D | 系统时间跳变、跨时区 | ✅ | 第 51 轮 | 回归 16384 v1.17.57：输错 5 次冷却→改时间 +1h 仍「请 18 秒后再试」→auto_time 恢复后到期解锁 63 项（r51-40..42）；第 41 轮 ±1h 不绕过/不延长 |
| D | 输入法遮挡、软键盘切换 | ✅ | 第 42 轮 | 回归 16384 v1.17.50：搜狗键盘 mInputShown=true 解锁按钮上移 1046 可点解锁 48 项（r42-21..23）；第 32 轮；xime 全屏键盘回车解锁第 16 轮；仅模拟器两种输入法 |
| E 升级与迁移 | KDBX 3.1/4.0 旧库两端读取 | ✅ | 第 48 轮 | 回归：扩展 kdbx.decode kdbx31/kdbx40/kdbx31-external 与 Android CrossEndInteropTest 期望逐项一致（r48-oldlib-pwgen-search.txt ALL OK）；全量 464 通过；第 24 轮 |
| E | 外部 KeePass 库 id 对齐 | ✅ | 第 4 轮 | 6ec6cda |
| E | 旧配置字段缺失默认值 | ✅ | 第 4 轮 | getConfig/getPrefs 核对 |
| E | 覆盖安装保留数据（install -r） | ✅ | 第 67 轮 | 回归 16384：v1.17.71/149→v1.17.72/150 install -r 保留 76 项解锁 0 FATAL（r67-post-home.xml）；第 66 轮 |
| E | 扩展目录原地热覆盖后状态不丢 | ✅ | 第 61 轮 | 雨见 0.4.51→0.4.52 覆盖 16 文件 cmp 一致（备份 0.4.51，exclude_matches/crx-shim/.crx_storage_patch 保留，runtime 0.4.52）；第 56 轮；第 55 轮 |
| E | 卸载重装清数据后首启 | ✅ | 第 60 轮 | 16384 v1.17.65：主密码未知→pm clear→首启建库(<主密码>)→导入 r56 备份 90 items（73 密码）；基线变更：丢失 r57-r59 12 条测试条目；第 57 轮；第 49 轮 |
| E | 降级安装行为 | ✅ | 第 52 轮 | 回归 16384：v1.17.58/136 → install -d v1.17.57/135 成功→解锁保留 67 项本地模式 0 FATAL（r52-30）→install -r 升回 v1.17.58/136；第 19 轮 v1.17.34→33 |
| E | 旧版数据目录多版本连续升级 | ✅ | 第 20 轮 | 16384 卸载重装 v1.17.24→建库 mig24→逐级 install -r 1.17.28/30/32/34/36 每步解锁 1 项 fatal 0（r20-v117*-home.xml） |
| F 安全与隐私 | 清空数据后会话不复活 | ✅ | 第 2 轮 | service-worker 216 项并发清空用例 |
| F | 剪贴板定时清除 | ✅ | 第 70 轮 | 16384 v1.17.73：默认不打敏感标记（prefs 无 clip_sensitive_tag）复制 r70pass 粘贴成功（ClipSensitiveTagTest 2）；第 65 轮 59s 清空；force-stop 第 48 轮 |
| F | 切后台/锁屏自动锁定 | ✅ | 第 68 轮 | 回归 16384 v1.17.72：注入 lock_min=1→HOME 后台 81s（13:32:34→13:33:55）→回前台锁屏 4 文本（r68-relock.xml）；第 49 轮 |
| F | 锁定后自动填充立即失效 | ✅ | 第 67 轮 | 回归 16384 v1.17.72：force-stop 后 Chromium 点密码框仅「解锁 PassVault/点击解锁」→ 点击进解锁页（r67-autofill-locked/unlock-auth.xml）；第 50 轮 |
| F | 日志/崩溃不吐明文密钥 | ✅ | 第 5 轮 | AppLog 调用点扫描无明文密钥 |
| F | 导出文件权限与落盘位置 | ◐ | 第 65 轮 | 16384 v1.17.70 导出 KDBX 落盘 Downloads passvault-20270101-120313.kdbx 16861B 权限 777（非 0 字节）；第 60 轮；权限位不可深测、写满未测 |
| F | FLAG_SECURE 生效 | ✅ | 第 5 轮 | MainActivity/两个 Activity 按 blockCapture 设置 |
| F | 内存残留密钥、TOTP 窗口容错 | ◐ | 第 71 轮 | 16384 v1.17.73 r63-e2e 详情码 243664 = 扩展 totp.code 同窗口（verify-r71-totp.txt）；CrossEndTotpTest 162 随 505；concatToString 残留不可清零第 33 轮 |
| F | 解锁会话持久化副本安全（加密/清除） | ✅ | 第 7 轮 | [8.8]：副本加密不含明文、锁定/超时/清空/关闭均清除、损坏不崩溃 |
| G | 导出→导入→再导出字段一致 | ✅ | 第 73 轮 | 16384 v1.17.73：设备导出 17069B 94 items→扩展 encode 15621B idem=true→推回导入→再导出 17069B fieldsDiffs=0 二进制/androidPackage 保留（verify-r73-roundtrip*.txt）；第 69 轮；第 66 轮 |
| G | 畸形数据两端解析一致 | ✅ | 第 71 轮 | 共享向量 pvault-weird 加 items 数组元素 [1,2]/[] 两端丢弃对齐（扩展 304→305 绿，第 71 轮）；kdbx-pvdata 33 条第 69 轮；url 27+dav 10+favicon 29+tag-remove 11+kdbx-type 7+note-image 13+pvault-top 41 两端同读；第 68 轮 |
| G | 两端同时改不同条目后合并 | ✅ | 第 67 轮 | 16384 v1.17.72：设备改 r54-密码条目 notes r67-local + 扩展改 r54-笔记 content r67-ext→导入→导出 16925B 93 items mergeOk=true（verify-r67-merge.txt）；第 60 轮 |
| G | 两端同时改同一条目冲突处理 | ✅ | 第 68 轮 | 16384 v1.17.72：设备改 r54-密码备注 +r68-local，扩展改同条目 +r68-ext updatedAt 晚 60s→导入→导出 16941B 93 items remoteWins=true mergeOk=true（verify-r68-conflict.txt）；第 56 轮 |
| G | 字节级往返 + 保存-重开-再保存幂等 | ✅ | 第 69 轮 | 16384 v1.17.72：扩展新代码 decode 设备 KDBX 93 items→encode→decode idem=true （verify-r69-rt.txt）；第 64 轮；第 54 轮 |
| G | .pvault 扩展↔Android 解密往返 | ✅ | 第 74 轮 | 16384 v1.17.74：导出 .pvault 31455B 94 items→扩展 pvlt 解密 androidPackage 保留 normalizeIdem=true→再加密 31455B 推回导入 77 项不变（verify-r74-pvault.txt）；第 71 轮；第 63 轮 |
| H 规模与性能 | 2000 条库两端性能基准 | ✅ | 第 68 轮 | 复测 bench-ext.mjs（bench-ext-r68.txt）：listItems 8.9ms/查询 4.8ms/audit 8.4ms/match 25.1ms/JSON 19.4/27.1ms/CSV 13.6/40.8ms/kdbx encode 480.8ms/decode 621.0ms；与第 53 轮同量级；见性能基线 |
| H | 批量导入 500 条、大附件 | ✅ | 第 50 轮 | 回归：BulkImportTest 随全量 468 通过；12MB 附件跨端往返 sha256 704821f4 第 19 轮（att-ext/att-verify.txt）；500 条批量导入第 13 轮 |
| H | APK 冷启动、常驻内存峰值 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：冷启动 TotalTime 729ms（r50-15）；第 49 轮 861ms；第 48 轮 478/340ms；第 13 轮 1220ms/PSS 68.7MB |
| H | UI 卡顿（jank）观察 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：gfxinfo 121 帧 janky 5(4.13%)、50th 17ms/90th 18ms/95th 29ms/99th 93ms、Missed Vsync 1（r50-gfxinfo.txt）；第 19 轮 137 帧 6(4.38%) |
| I 兼容性与手工 | Android 自动填充服务识别 | ✅ | 第 1 轮 | dumpsys autofill |
| I | 真实 Edge/Chrome/雨见自动填充（iframe/多表单/动态渲染） | ◐ | 第 55 轮 | 回归 browser-e2e 79 项（Edge headless 真实扩展 0.4.49）随全量 1100 通过；第 52 轮 fill-e2e 13/13；雨见真机未点测 |
| I | 保存提示条、密码生成器插入 | ✅ | 第 52 轮 | 回归 fill-e2e 0.4.47：iframe 内提交保存提示条存在、动态表单新密码框生成 16 位强密码同步确认框（fill-e2e-r52.log 13/13）；第 10 轮 browser-e2e [5b] |
| I | 深色模式、字体放大、TalkBack | ◐ | 第 74 轮 | 回归 16384 v1.17.74：night yes + font_scale 1.5 锁屏 4 文本/解锁首页 77 项 0 FATAL→恢复 no/1.0（r74-night-*/r74-restored-*.xml）；TalkBack 无设备 |
| I | 横竖屏/分屏/小窗、不同 DPI | ◐ | 第 73 轮 | 回归 16384 v1.17.73：wm size 1600x900 + density 420 + rotation 1 首页 77 项正常 → 恢复 900x1600/320（r73-land-home/r73-restored.xml）；分屏 blocked 第 21 轮；第 67 轮 |
| I | 真实 Chrome/短信/微信触发自动填充 | ◐ | 第 69 轮 | 16384 v1.17.72 Chromium：点密码框→「选择 PassVault 密码」→picker 搜 r63-e2e→填充用户名 r63u、密码 •（r69-chrome-filled.xml）；短信/微信缺 App |
| I | 低 API 级别模拟器抽查 | ⬜ | — | 第 26 轮 blocked：本机仅 MuMu Android 15（无低 API 模拟器） |
| J 发布产物验收 | zip/apk digest + 签名 + 版本号 | ✅ | 第 74 轮 | APK v1.17.74 10459651B a5bb5d1c… digest 一致、签名 a071dacd…；ext zip v0.4.54 251884B a1a350e2… 一致（雨见 0.4.54 第 72 轮）；第 70 轮 |
| J | 解压清单无多余文件、雨见目录与 dist 字节一致 | ✅ | 第 72 轮 | 雨见 0.4.54：zip 17 文件覆盖后 16 文件与 dist cmp 一致（manifest 仅差 exclude_matches 已恢复）、crx-shim.js/.crx_storage_patch 保留、runtime 0.4.54（备份 0.4.53）；第 66 轮 |

**覆盖率速查（每轮更新）**：✅ 已验证 55 项 / ◐ 部分 8 项 / ⬜ 未覆盖 1 项（共 64 子项）；未覆盖率 2%，优先补 ⬜。

## flaky 用例
| 用例 | 现象 | 处理 |
|---|---|---|
| 本周期 | 无 flaky（全量测试首跑即绿） | — |

## 性能基线
| 指标 | 值 | 设备/版本 | 日期 |
|---|---|---|---|
| 扩展 2000 条库复测（第 68 轮）：listItems 8.9ms/搜索 4.8ms/audit 8.4ms/match 25.1ms/JSON 导出 19.4ms/导入 27.1ms/CSV 13.6/40.8ms/kdbx encode 480.8ms/decode 621.0ms | 扩展 0.4.53 / v1.17.72 / 16384 | 2027-01-01 |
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
| Android 单测 | 506 | 2027-01-01 | v1.17.74 / versionCode 152（+1：AutofillLogicTest classifyField_sharedVectorsMatchExtension 读共享向量 28 条） |
| 浏览器扩展 | 1614（9 套件：fields 109 / vault-ops 395 / favicon 66 / update 32 / kdbx-roundtrip 262 / webdav 126 / edge-cases 239 / service-worker 305 / browser-e2e 80） | 2027-01-01 | ext-v0.4.54（未改扩展源码；fields 80→109：共享向量 field-classify 28 条 + 存在断言） |

## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2027-01-01 | 5aacf69(A) | v1.17.74 | release 53109902780 ✓ | APK 10459651B a5bb5d1c… digest 一致、签名 a071dacd…；16384 151→152 install -r 保留 77 项 0 FATAL；导出 .pvault 31455B 往返 idem=true 导入 77 项不变；WebDAV mock 断网/恢复 2448ms/503/清除；深色+字体 1.5 77 项→恢复；Android 506 全绿；扩展 1614 全绿 |
| 2027-01-01 | —（无代码改动） | 未发版（无修复） | — | 16384 v1.17.73/151 + ext-v0.4.54：G 导出→导入→再导出 fieldsIdentical=true（94 items，二进制/androidPackage 保留）；C 扩展 1585 全绿；I 横屏 1600x900/420 77 项；0 FATAL；Android 505 全绿 |
| 2027-01-01 | b220643(A) | ext-v0.4.54 | release 53105128294 ✓ | 扩展 zip 251884B 7f0446f3… digest 一致；雨见 0.4.53→0.4.54 16 文件 cmp 一致（exclude_matches/crx-shim/.crx_storage_patch 保留）；真实 KDBX r23-gc-note img.1 data-img-id 匹配 img-img.1；扩展 1585 全绿；Android 505 全绿（未改） |
| 2027-01-01 | 8af2b61(A) | 未发版（累积 1/3） | — | 16384 v1.17.73/151：G .pvault 31455B 94 items 扩展 pvlt 解密往返 idem=true 推回导入 77 项不变；D mock 断网/恢复 1567ms/503/清除回本地；F TOTP 243664=扩展；Android 505 全绿；扩展 1583 全绿（service-worker 305） |
| 2027-01-01 | d53e250(A) | v1.17.73 | release 53099529721 ✓ | APK 10459651B fd6cd34d… 一致、签名 a071dacd…；16384 150→151 保留 76 项；r70-app 绑定 com.android.settings 编辑/详情图标+名称；导出 17133B 94 items 扩展 decode androidPackage 往返 idem=true；剪贴板粘贴 r70pass；Android 505 全绿；扩展 1583 全绿（未改） |


> 更早记录见 `docs/ledger-archive/2026-Q4.md`、`docs/ledger-archive/2027-Q1.md`

## 收敛趋势

> 每 10 轮统计一次（本节独立表格，不塞进覆盖记录）。第 74 轮补统计第 60–73 轮（14 轮，2027-01-01）。

| 统计区间 | 新发现 bug 数 | 其中「对齐」类 | 对齐占比 | P0 级问题数 | 判读 |
|---|---|---|---|---|---|
| 第 60–73 轮（14 轮） | 15（60:1 61:1 62:1 63:1 64:1 65:1 66:1 67:1 68:3 69:2 70:1 71:1 72:1 73:0） | 13 | 87% | 0 | 对齐占比 > 30%：优先语义契约层迁移（P0 欠债 49→46）；新 bug ≥5/10 轮，未进入收敛期 |

