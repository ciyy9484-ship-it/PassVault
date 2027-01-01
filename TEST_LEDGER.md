# PassVault 测试台账

更新时间：2027-01-02 05:30 (+08:00)

> 说明：2026-12-30 19:20 建立。此前轮次没有台账，历史修复见 RELEASE_NOTES.md。
> **本台账是累积记录**：每轮在对应表里追加新行，不删除、不覆盖历史行。
> **体积上限 60KB / 500 行**：超过 48KB 软阈值就把最旧记录归档到 `docs/ledger-archive/`（详见 capy_prompt.md），台账保留最近 30 轮 / 45 条。索引固定约 16KB 永不归档。
> 单行 ≤300 字符；长日志、复现细节只写证据目录路径，不贴原文。

## 覆盖记录（最近在前）
| 日期时间 | 轮次 | 覆盖维度 | 结果 |
|---|---|---|---|
| 2027-01-02 05:16–05:30 | 第 93 轮 | A:D 断网/弱网/超时/远端 5xx（WebDAV 5xx/网络异常重试 + 错误文案空格/临时文件动作两端对比 + 共享向量 dav-error-cases +12）｜B:类别9 扩展专属暴力第 2 次（popup×10/主题×10/reload×5/真实扩展 503 重试）｜真机类别 1–8 16384 offline blocked | 修 1（ext-v0.4.63 + v1.17.88）；round-20270102-0516/ |
| 2027-01-02 04:46–05:15 | 第 92 轮 | A:I 真实自动填充（normalizeDomain 端口边界两端对比 + 共享向量 +9）｜B:类别1 monkey 1000 事件（首次）｜类别5 后台杀/熄屏锁屏（断网 svc data 挂起致 16384 offline blocked） | 修 1（ext-v0.4.62 + v1.17.87；0.4.61 CI 失败改发 0.4.62）；round-20270102-0446/ |
| 2027-01-02 04:18–04:43 | 第 91 轮 | A:I 深色模式/主题两端对比（扩展 options 页+浮层不跟随 prefs.theme；Android 全局生效）｜B:类别6 下载目录写满 8K 导出失败｜类别8 回归 3 条（横幅/时间戳/TOTP）｜类别4 异常输入（200 字符搜索/309 字符标题/删除截断） | 修 1（ext-v0.4.60）；round-20270102-0416/ |
| 2027-01-02 03:31–04:17 | 第 90 轮 | A:F 内存残留密钥、TOTP 窗口容错两端对比（hasTotp 空白口径/OTP 聚焦过滤/徽标映射）｜B:类别6 写满 tmpfs 16K ENOSPC｜类别9 扩展 popup×20+reload×10+3标签并发+断网｜I 横竖屏/DPI | 修 3（ext-v0.4.59 + v1.17.86）；round-20270102-0326/ |
| 2027-01-02 03:05–03:30 | 用户反馈（第 89 轮后） | 验证码输入框弹密码自动填充：OTP 聚焦只排序不过滤（无 TOTP 条目仍候选）且无匹配仍弹 picker chip；修 AutofillMatcher.fillCandidates 只留带 totpSecret 条目+空则不弹+OTP 无 picker chip+锁定态 OTP 不弹 | 修 1（v1.17.85）；round-20270102-0305/ |
| 2027-01-02 02:26–02:36 | 第 89 轮 | A:G .pvault 往返回归（两端读码+pvlt 32188B 96 items 导出→扩展解密/再加密→导入→再导出 DIFF=0）｜B:类别2 连点安全体检×20｜类别3 2000 条批量导入+性能｜e2e 新建TOTP→编辑→删除→恢复→导出 | 无新 bug（无发版）；round-20270102-0226/ |
| 2027-01-02 01:56–02:16 | 第 88 轮 | A:G KDBX 导出→扩展 decode/encode→Android 导入→再导出两端对比（96 items DIFF=0）｜B:类别2 连点编辑条目×20｜类别7 真实 WebDAV 双端并发新增不同条目｜e2e 新建TOTP→编辑→删除→恢复→导出 | 无新 bug（无发版）；round-20270102-0156/ |
| 2027-01-02 01:26–01:51 | 第 87 轮 | A:KDBX 解码元数据（updatedAt 外部时间/PV 时间解析）两端对比｜B:类别2 连点删除条目按钮×20｜类别8 回归暴力（5000 字符标题确认框+1MB 备注详情） | 修 1（ext-v0.4.58）；round-20270102-0126/ |
| 2027-01-02 00:43–01:02 | 第 86 轮 | A:安全体检 audit 判定两端对比+真机统计一致｜B:类别3 1000条批量导入+性能｜类别2 连点删除确认×20、连点清空回收站×20 | 无新 bug（无发版）；round-20270102-0043/ |
| 2027-01-02 00:13–00:24 | 第 85 轮 | A:合并算法 mergeVaults/指纹/冲突副本两端对比+merge-cases 17 组共享向量｜B:类别2 连点保存×20｜类别5 保存中按 Home 切后台 | 无新 bug（无发版）；round-20270102-0013/ |
| 2027-01-01 23:42–23:51 | 第 84 轮 | A:Bitwarden JSON 导入两端对比｜B:类别7 真实 WebDAV 412 并发 PUT｜类别2 回收站恢复连点×20 | 无新 bug（无发版）；round-20270101-2342/ |
| 2027-01-01 23:12–23:24 | 第 83 轮 | A:WebDAV 客户端（putKdbx/412重试/错误处理）两端对比｜B:类别2 连点导入×20｜类别7 真实 WebDAV 同时删除同一条目 | 无新 bug（无发版）；round-20270101-2312/ |
| 2027-01-01 22:23–23:11 | 第 82 轮 | A:排序/手动排序+CSV 导入两端对比（一致）｜B:类别7 真实 WebDAV 删除vs编辑｜类别3 1MB 备注导入+详情渲染 | 修 1 两端（ext-v0.4.57 + v1.17.84）；round-20270101-2223/ |
| 2027-01-01 21:52–22:11 | 第 81 轮 | A:KDBX 编解码 isMarkdown 字段两端对比（扩展丢/Android 保留）+字节级往返｜B:类别2 连点立即同步×10｜类别5 同步中断网/恢复 | 修 1（ext-v0.4.56）；round-20270101-2152/ |
| 2027-01-01 21:27–21:48 | 第 80 轮 | A:.pvault 两端加解密/明文 JSON 对比+真机导出往返｜B:类别7 真实 WebDAV 双端并发（扩展改密码×Android 改标题）｜类别3 100KB 备注+5000 字符标题导入 | 无新 bug；类别7 冲突副本 1 条两端一致；round-20270101-2127/ |

## 已修问题
| 现象 | 根因 | commit | 版本 |
|---|---|---|---|
| WebDAV 5xx/网络异常扩展不重试（Android 重试 1 次）；错误文案 Android「下载 失败：…」带空格、临时文件动作「上传」与扩展「下载失败：…」「上传临时文件」不一致 | 扩展 request 拆 requestOnce+重试包装（默认 attempts=2，6 处非幂等 retry:false）；Android friendly 去空格+临时文件动作改「上传临时文件」+internal；共享向量 dav-error-cases 12 条两端同读；修前红 1/1，反向红 1/1 | f282ed1 | ext-v0.4.63 / v1.17.88 |
| 自动填充域名归一化端口口径两端不一致：扩展对无 scheme 非法端口（example.com:abc 等 4 例）兜底返回域名、Android 对端口超范围（:99999/:65536）不校验返回域名 | 扩展 new URL 失败后 split(':')[0] 兜底 → 解析失败返回 null；Android 只查纯数字未查 0..65535 → 增加 0..65535 校验；共享向量 match-cases +9；修前红 4/1，反向红 4/1 | 178b244 | ext-v0.4.62 / v1.17.87 |
| 扩展 options 页与网页注入浮层不跟随「外观与主题」prefs.theme：强制深色仍浅色、强制浅色而系统深色仍深色（Android 全局生效） | options 只 @media 不读偏好、content CSS 只 @media 不读 prefs → options 页 pv:prefs-get+storage.onChanged+data-theme；content host data-theme+matchMedia/storage 监听；browser-e2e [7b] +11；反向红 4 | 5ce6607 | ext-v0.4.60 |
| 扩展 OTP 聚焦仍列无 TOTP 条目/空匹配弹空面板/锁定弹解锁面板（Android v1.17.85 已修，扩展未对齐） | content.js onFieldFocus/runSearch 未按 hasTotp 过滤（e2e 复现列 NoTotp Login、无 TOTP 站点弹面板）；OTP 只留 hasTotp 条目+空/锁定不弹+搜索过滤，browser-e2e [6b] +14；反向红 7 | 36c0c38 | ext-v0.4.59 |
| OTP 面板收藏条目 ★ 徽标被动态码覆盖、后条目 TOTP 徽标停在「TOTP」 | refreshTotpBadges 按 .pv-badge 顺序取（★ 同用 pv-badge）→ 索引串位；TOTP 徽标改 pv-totp+data-id 按 id 更新；browser-e2e 断言 ★ 保持（反向红） | 36c0c38 | ext-v0.4.59 |
| 空白 TOTP 密钥口径两端不一致：扩展搜索/详情/getTotp 把 BOM-only 当有 TOTP；Android 动态码分类 isNullOrBlank 把 BOM-only 列入（无码） | 统一 JS trim：扩展 vaultops.hasTotp（搜索/详情/getTotp 共用）、Android VaultItem.hasTotp()（HomeScreen 动态码分类）；共享向量 totp-blank-cases 14 条两端同读；16384 复现 r90-bom；反向红 2/1 | 36c0c38/5eb73a0 | ext-v0.4.59 / v1.17.86 |
| 验证码输入框聚焦也弹 PassVault 密码填充：OTP 聚焦只排序不过滤，无 TOTP 条目仍进候选、无匹配仍弹 picker chip、锁定态弹解锁卡（16384 Chromium otp.html 复现 matches=1 弹 r21-login） | isOtpFocused 未过滤；改 AutofillMatcher.fillCandidates 只留带 totpSecret 条目、空则 onSuccess(null)、OTP 不显示 picker chip、锁定态 OTP 不弹；AutofillLogicTest +1 | 2b056cd | v1.17.85 |
| KDBX 解码 updatedAt 外部时间两端不一致：外部 KeePass 改条目或移入回收站后 Android 取较大 KDBX 时间+同秒 +1，扩展只用 PV_UpdatedAt → 两端 2000000/3000000 vs 1000000 | 扩展 kdbx.js 镜像 Android（recycledAt/kdbxUpdatedAt/externalTrashMove/externalOtpChange、toLongOrNull）；共享向量 kdbx-decode-meta 6 条 step20；反向红 1 | bd2bdf7 | ext-v0.4.58 |
| 1MB 备注条目点详情卡死：Android Native Heap 10MB→546MB、主线程阻塞 ANR（Waited 25001ms for MotionEvent）；Compose Text 对完整 1MB 字符串做文本布局（maxLines 不减少布局量） | 详情显示层未截断；两端加 detailDisplay 超 2000 码点截断+…（标题/字段/笔记正文，复制仍完整）；共享向量 detail-display-cases.json 8 条两端同读；反向红 2/3 | 956bd2b/ad7e50c | ext-v0.4.57 / v1.17.84 |
| KDBX 往返丢失 isMarkdown 字段：扩展 kdbx.js encode 跳过 isMarkdown 不写 PV_Data，Android KdbxVault.encode 保留 → 非 note 条目带 isMarkdown 字段扩展再保存丢字段 | 扩展 kdbx.js extra 过滤只跳过标准字段与空串（对齐 KdbxVault.kt:155）；共享向量 kdbx-ismarkdown-cases.json 4 条两端同读（kdbx-roundtrip step19 / KdbxVaultTest）；反向红 1 | b27c3a0 | ext-v0.4.56 |
| Bitwarden JSON 导出整秒时间戳两端不一致：扩展 toISOString 固定 3 位毫秒（...20.000Z），Android Instant.toString 整秒省略小数（...20Z） | Android exportBitwardenJson iso 改固定 yyyy-MM-dd'T'HH:mm:ss.SSS'Z'（UTC）对齐扩展；共享向量 bw-export-cases.json 3 条两端同读；反向红 1 | f59d36e | v1.17.83 |
| 空串 tag 导出 folders/folderId 两端不一致：Android folders 含空名 folder、folderId=""，扩展跳过（folders 不含、folderId=null） | Android exportBitwardenJson folderNames/folderId 忽略空串 tag 对齐扩展；共享向量同读；反向红 1 | f59d36e | v1.17.83 |
| 扩展保存自定义字段无校验：保留字段名 Password/PV_Data、重名 dup、空白 key 直接保存，KDBX 往返后静默改名（Password→Password (2)、dup→dup (2)）；Android 编辑页同输入报错拒绝 | 扩展 popup saveEdit 缺校验；新增 types.validateEntries 对齐 Android Models.validateEntries（同规则同文案），共享向量 entries-validate-cases.json 两端同读；反向红 7 | 9fe4ce6 | ext-v0.4.55 |
| 5000 字符标题条目点删除：确认框正文 5019 字符占满屏幕 (112,106,788,1560)，取消/删除按钮不可见、删不掉（16384 二次复现） | 删除确认直接拼完整标题；两端加 dialogTitle（空回退未命名、>40 截断加 …），共享向量 dialog-title-cases.json 两端同读；反向红 2/1 | 9fe4ce6/10217a3 | ext-v0.4.55 / v1.17.82 |
| 保险库锁定时从键盘候选栏点「解锁 PassVault」，解锁后点账号/密码不回填（用户反馈） | 锁定态响应用 FillResponse 级 setAuthentication，认证 Activity 返回 Dataset 被 AutofillSession 按 invalid index (65535) 丢弃（response 级需返回 FillResponse）；改 dataset 级认证 buildAuthActionDataset+addDataset（同「选择 PassVault 密码」），删 setResponseAuth | 21e4cb2 | v1.17.81 |
| 绑定应用合并提示按同包名/同名判定，同一应用多个账号被误提示合并（用户纠正） | mergeCandidates 去掉 pkg 条件，仅同名（忽略大小写、JS trim）且账号相同或一方为空才候选；弹窗显示已有账号/网址并注明同应用多账号点「不合并」；AppBindingsTest 改新语义 516 全绿 | 1f550af | v1.17.80 |
| 绑定本地应用后列表出现两条重复条目（旧「Discord」带网址+新绑定条目无网址）；同步到未装该应用的手机不显示绑定（用户反馈） | AppBindings 加 FIELD_LABEL=androidAppName、displayLabel/labelOf 回退（已安装名→保存名→包名）、mergeCandidates/mergeInto；EditScreen 选应用后查重弹「合并到已有条目？」保留网址/备注/Bitwarden 写入当前字段；DetailScreen labelOf 传 saved；AppBindingsTest +4 | a6d6745 | v1.17.79 |
| Bitwarden API 拉取与 JSON 导入清洗不一致：BOM-only 身份/字段 API 保留 JSON 丢弃；expYear BOM/expMonth U+001C API 有效期 BOM；U+001C 文件夹名 API 丢弃 JSON 留 tag | BwImport 用 Kotlin isNullOrBlank（不剥 BOM 剥 U+001C）；改 JsText.isBlank+文件夹 isNullOrEmpty/非空 tag+folderId isNotEmpty；BwImportMappingTest 双路径一致，反向红 1 | 7b43038 | v1.17.77 |
| 本地保存失败横幅不随成功保存清除：chmod 555 新建失败后横幅一直显示，chmod 755 编辑保存成功仍显示「本地保存失败：…」误导用户 | App.persist 只在 catch 设 syncStatus、成功路径不重置；新增 syncStatusAfterLocalSave + App.idleSyncStatus()（解锁/清除 WebDAV/恢复成功共用），成功保存恢复常规状态；反向红 1 | 75c5d79 | v1.17.78 |
| 登录保存账号/密码清洗两端不一致：BOM 账号同名扩展判更新、Android 新建重复；NUL 账号扩展存剥后值、Android MissingAccount；密码控制字符 Android 存原文、Unchanged 误判 Update | BrowserLogin 用 Kotlin trim 无 sanitizeText；改 loginAccount=JsText.trim(sanitizeXmlText)+密码按 JsText.trim 匹配+去 ISO；向量 login-account 36 条同读，反向红 1 | 3280b9c | v1.17.76 |
| 登录 origin 空白口径两端不一致：BOM 前后缀 URL 扩展得 origin、Android null；U+001C 前后缀扩展 null、Android 得 origin；stored 路径含 C1 控制字符扩展接受、Android 拒绝 | loginOrigin 用 Kotlin trim（不剥 BOM、剥 U+001C–1F）+ isISOControl（含 U+0080–9F）；改 JsText.trim + it.code<0x20/0x7f；共享向量 login-origin 28 条两端同读，反向红 1 | d0dd9ae | v1.17.75 |
| 自动填充字段分类空白口径两端不一致：signals/autocomplete/inputType 含 NBSP/BOM/U+001C 时扩展识别为 otp/username/password、Android 返回 null | classifyField 用 Java \s（仅 ASCII）+ Kotlin trim（不剥 BOM、把 U+001C–1F 当空白）+ 只按空格/TAB 拆 autocomplete；改 JsText.JS_WS/JsText.trim；共享向量 field-classify 28 条两端同读，反向红 1 | 5aacf69 | v1.17.74 |
| 浏览器扩展笔记图片显示「（图片 xxx 未找到二进制）」（用户反馈） | markdown.js 渲染 ![](monica-image://<id>) 用 replace(/[^A-Za-z0-9_-]/g,'') 过滤 id：Android 端图片 id 含点号（img.1，二进制 img-img.1）被改成 img1 → popup 按 img-<data-img-id> 找不到二进制；改 id 原样保留（inline 已整体 HTML 转义）+edge-cases/browser-e2e 断言 | b220643 | ext-v0.4.54 |
| .pvault 导入 items 含数组元素（[1,2]/[]）两端不一致：扩展 normalizeVault filter typeof==='object' 把数组当条目保留（多 2 条），Android parsePvaultJson as? JsonObject 丢弃 | normalizeVault filter 加 !Array.isArray(it)；向量 pvault-weird.json items 加 [1,2]/[]（两端仍 6 条）；InteropPvaultTest 加断言；扩展 304→305 绿 | 8af2b61 | 未发版（第 71 轮，1/3） |

## 已排查无问题
| 日期 | 维度 | 方向 | 方法/证据 |
|---|---|---|---|
| 2027-01-02 | B 类别9 扩展专属暴力（第 2 次） | Edge headless+dist 0.4.63+mock WebDAV+503 注入代理：popup 开关 ×10 10/10、主题 dark/light/system ×10 10/10（options 可读 dark）、reload ×5 5/5 主题 dark 保持、首次 GET 503 自动重试 kdbx GET 2 次 pv:sync ok up-to-date、远端 KDBX 可解密；7 断言全过 | r93-bf-ext.log |
| 2027-01-02 | B 真机类别 1–8 | 16384 offline blocked（adb devices 127.0.0.1:16384/emulator-5554 offline；MuMuManager start_finished；adb connect/shell 无响应；第 92 轮 restart×2/shutdown+launch/kill-server 未恢复）；install -r 尝试 → device offline；本轮 0 次新增重启 | r93-install-attempt.log |
| 2027-01-02 | B 类别1 monkey 随机乱点（首次） | 16384 v1.17.86：monkey -p com.passvault.app --pct-syskeys 0 --pct-appswitch 0 --throttle 80 1000 事件（25.8s，flips=3）→ 0 FATAL/ANR、vault.bin sha256 未变、App 进新建编辑页未保存、force-stop 重启解锁 79 项 | r92-b1-monkey.log / r92-b1-logcat.txt |
| 2027-01-02 | B 类别5 生命周期打断（部分） | 16384 v1.17.86：HOME 后台 am kill（pid 20911→空）重启 → 锁屏要求主密码；熄屏亮屏 → 锁屏页；断网 svc data disable 挂起 30s 致模拟器 adb offline，多次重连/重启 VM 未恢复 → 断网场景 blocked | r92-b5-*.xml / evidence.md |
| 2027-01-02 | B 类别6 导出落盘与写满 | 16384 v1.17.86：导出 KDBX/JSON/CSV 落 /sdcard/Download 17437/40162/9014B（777，SAF 0B 占位回退）；tmpfs 8K 挂 Download 后导出 → toast「导出失败：所选位置不可写，回退下载目录也失败」不崩无伪造文件；umount 后导出 17469B；0 FATAL | r91-b6a~e、r91-b6d-shot*.png |
| 2027-01-02 | B 类别8 回归暴力 3 条 | 16384 v1.17.86：chmod 555 保存失败横幅→755 编辑保存成功横幅消失（v1.17.78）；JSON 导出 82/82 日期 .SSSZ（v1.17.83）；导入 r90-nbsp.pvault 动态码搜 r90 仅 r90-ok 有码（v1.17.86）；0 FATAL | r91-reg1/reg1b/reg2-* |
| 2027-01-02 | B 类别4 异常输入 | 16384 v1.17.86：搜索 200 字符→0 项空态；309 字符标题新建保存 80 项、详情全文 309 正常；删除确认框截断 40+…（v1.17.82 回归）→回收站清空回 79 项；0 FATAL | r91-b4*.py/xml |
| 2027-01-02 | A F TOTP 两端对比 | totp.js vs Totp.kt：code/normalize/remaining 共享向量 162+15+13 条一致；hasTotp 空白口径、OTP 聚焦过滤、徽标映射差异已修（见已修问题）；详情刷新等价；内存残留密钥 JS/JVM 字符串不可清零（已知限制） | round-20270102-0326/ |
| 2027-01-02 | B 类别6 存储与权限异常 | 16384 v1.17.85：无存储权限声明（revoke 不适用）；tmpfs 16k 覆盖 files 目录模拟写满 → 新增保存横幅「本地保存失败：write failed: ENOSPC」、80 项不崩、0 FATAL；umount 后 vault.bin sha256 未损、编辑保存 32390B 落盘；回 79 项 | round-20270102-0326/ |
| 2027-01-02 | B 类别9 扩展专属暴力 | Edge headless+dist 0.4.59+mock WebDAV：popup 开关 ×20 全解锁 4486ms；reload ×10 全恢复；3 标签并发填充 3/3；断网 sync/config-test 明确错误不崩、恢复后 sync ok；远端 KDBX 有效 | round-20270102-0326/ |
| 2027-01-02 | I 横竖屏/DPI 回归 | 16384 v1.17.85：wm size 1600x900+density 420+rotation 1 首页 79 项正常 → 恢复 900x1600/320/0 79 项；0 FATAL | r90-rot-land/r90-rot-restored.xml |
| 2027-01-02 | 端到端界面脚本 | 16384 v1.17.85：新建 R90-E2E(TOTP)→动态码 830580(8s)→编辑 R90-E2E-ED→939907(23s)→删除 79 项→回收站恢复 80 项→导出 Bitwarden JSON 40573B→清理 79 项 | round-20270102-0326/ |
| 2027-01-02 | A G .pvault 往返回归 | 两端 pvlt 一致（魔数/ver1/salt16/iters u32BE 10000-2000000 默认310000/nonce12/AES-256-GCM 无AAD）；16384 导出 32188B 96 items rev148→扩展 decrypt/encrypt 32188B re-decrypt DIFF=0→真机导入 6.67s 79 项→再导出 32188B→扩展 decrypt 对比 DIFF=0 rev/updatedAt 一致 | round-20270102-0226/ |
| 2027-01-02 | B 类别2 连点安全体检×20 | 16384 v1.17.84：主页「安全体检」(652,521) 连点 20 次 3.77s→只开 1 个体检弹窗（共 79 条密码/弱密码 62）无叠加无崩溃；关闭回主页 79 项 0 FATAL/ANR | round-20270102-0226/ |
| 2027-01-02 | B 类别3 2000 条批量导入+性能 | 16384 v1.17.84：导入 r89-bulk2000.json 420935B 5.54s→主页 2079 项；搜索 R89BULK-1000 1 项；15 次滑动 4.82s；体检弹窗 2079 条正常；PSS 104537→107521KB(+2.9%) 0 FATAL；还原 vault.bin 79 项 | round-20270102-0226/ |
| 2027-01-02 | 端到端界面脚本 | 16384 v1.17.84：新建 R89-E2E(TOTP)→动态码 651953/141203→编辑标题 R89-E2E-ED→删除→回收站恢复 80 项→导出 Bitwarden JSON 40612B 97 items 含 otpauth totp→清理 79 项 | round-20270102-0226/ |
| 2027-01-02 | A G KDBX 导出→导入→再导出往返 | 16384 v1.17.84 导出 17469B 96 items→扩展 decode/encode 15973B re-decode DIFF=0→Android 导入 6.08s 79 项→再导出 17453B→扩展 decode 对比 base DIFF=0（96 items 79 密码/15 笔记/1 自定义） | round-20270102-0156/ |
| 2027-01-02 | B 类别2 连点编辑条目×20 | 16384 v1.17.84：笔记 r54-笔记 详情「编辑条目」(632,554) 连点 20 次 3.58s→只开 1 个编辑页无叠加（EditText 2 个）；back 3 次退出→重开主页 79 项 0 FATAL/ANR | round-20270102-0156/ |
| 2027-01-02 | B 类别7 真实 WebDAV 双端并发新增不同条目 | 16384 v1.17.84 mock 18520：Android 02:07:27.603 保存 r88-android-new × 扩展 18:07:29.130 新增 r88-ext-new→Android 同步 GET 16389B 合并 local=98 remote=97 merged=98 PUT 17725B→扩展 sync#2 98；远端 98 items 两条均在 0 冲突副本、两端 81 项 0 FATAL | round-20270102-0156/ |
| 2027-01-02 | 端到端界面脚本 | 16384 v1.17.84：新建 R88-E2E(TOTP)→动态码 186770/466827+倒计时→编辑标题 R88-E2E-ED→删除→回收站恢复 80 项→导出 Bitwarden JSON 40612B 97 items 含 otpauth totp→清理 79 项 | round-20270102-0156/ |
| 2027-01-02 | A KDBX 解码元数据两端对比 | updatedAt 外部时间已修（见已修问题）；另查 Android kotpass 0.13.0 解析 XML 时 Kotlin trim() 所有字段值（"  a  "→"a"、"   "→""），扩展 kdbxweb 保留原样；kotpass 最新 0.13.0 无新版可升级 → 未修候选 P2；ifBlank/ifEmpty 在 kotpass trim 后等价未改（r87-probe2/3.log） | round-20270102-0126/ |
| 2027-01-02 | B 类别2 连点删除条目按钮×20 | 16384 v1.17.84：R87-DEL 详情「删除条目」(812,887) 连点 20 次 4.22s→确认框开合、条目仍在详情、无崩溃；0 FATAL/ANR；删除+清空回收站回 79 项（r87-b2-deltap2.out.txt、r87-cleanup2.out.txt） | round-20270102-0126/ |
| 2027-01-02 | B 类别8 回归暴力 | 16384 v1.17.84：①5000 字符标题 R87-LONG 删除确认框截断 60 字符(40+…)、取消/删除按钮可见；②1MB 备注 R87-MB 详情 2001 字符截断显示、Native 17.4MB、无 ANR；0 FATAL；清理回 79 项（r87-b8-part1/2/3.out.txt） | round-20270102-0126/ |
| 2027-01-02 | A 安全体检 audit 两端对比 | audit.js 全 65 行 vs SecurityAudit.kt 全 80 行 15 检查点一致（长度/类别/码点去重/常见口令/空白口径/分组排序/stale 边界/no2fa/todoCount）；16384 体检弹窗 79/62/1/15/37/78 = 扩展 audit 解 vault.bin 一致（r86-audit-compare.out.txt） | round-20270102-0043/ |
| 2027-01-02 | B 类别3 1000 条批量导入 | 16384 v1.17.84：导入 r86-bulk1000.json 252335B 约 4.05s→主页 1079 项；搜索 R86BULK-0500 1 项；体检弹窗 1079 密码正常；滚动 15 次 6s；PSS 80.9→129.1MB(1.6×<3×)；无 FATAL/ANR；还原 vault.bin 79 项 | round-20270102-0043/ |
| 2027-01-02 | B 类别2 连点删除确认×20 | 16384 v1.17.84：R86-E2E 详情删除确认「删除」(624,868) 连点 20 次 3.65s→只删 1 条（主页 79 项、搜索 0 项、回收站 1 条）；余点穿透打开 r35nbspu 详情（UI 副作用无数据错误/误删）；恢复 80 项；0 FATAL | round-20270102-0043/ |
| 2027-01-02 | B 类别2 连点清空回收站×20 | 16384 v1.17.84：删 R86-PURGE→回收站 1 条→清空确认「永久删除」(644,963) 连点 20 次 3.87s→已删除条目 0、回收站空、主页 79 项、无重复删除/崩溃 0 FATAL | round-20270102-0043/ |
| 2027-01-02 | 端到端界面脚本 | 16384 v1.17.84：新建 R86-E2E(TOTP)→动态码 154527/735993(6s)→编辑备注 e2e-note-r86→删除→回收站恢复 80 项→导出 Bitwarden JSON 40611B 97 items 含 totp/notes→清理 79 项 | round-20270102-0043/ |
| 2027-01-02 | A 合并算法两端对比 | mergeVaults（service-worker.js 570–673 vs App.kt 1400–1497）一致：itemFingerprint/conflictBodyHash/冲突副本去重/删除vs编辑/rev/排序；merge-cases 17 组扩展 17/17 同 merge-expected（r85-merge-ext.out.txt）；差异 2 设计：skippedRemoteIds 扩展无、comparableItems 投影等价 | round-20270102-0013/ |
| 2027-01-02 | B 类别2 连点保存×20 | 16384 v1.17.84：编辑 r54-密码条目 备注+r85-save→保存(830,104)连点 20 次 3.12s→首点保存成功回主页、余下穿透点主页「同步」按钮→本地模式状态「同步失败：未配置 WebDAV」；79 项 r54-密码条目 1 条无重复 0 FATAL | round-20270102-0013/ |
| 2027-01-02 | B 类别5 保存中按 Home 切后台 | 16384 v1.17.84：编辑备注+r85-bg→点保存后 0.23s 内按 Home→后台 3s→monkey 回前台仍在详情页、备注含 r85-save r85-bg 完整、列表 79 项 0 FATAL；重启解锁本地模式 79 项 | round-20270102-0013/ |
| 2027-01-01 | A Bitwarden JSON 导入两端对比 | importBitwardenJson/parseBwJsonItem（interop.js 129–257 vs Interop.kt 142–266）一致：BOM/encrypted=true/items 非数组拒绝、type 1–4 字段与 secret 映射、folderId→tags、parseIsoMillis、skipped 计数 | round-20270101-2342/ |
| 2027-01-01 | B 类别7 真实 WebDAV 412 并发 PUT | 16384 v1.17.84 mock 18510：Android 23:45:26 改 r54-笔记 标题 × 扩展 28.087 改 r54-密码 备注→Android MOVE 前 ETag 已变 30.515 412→重拉合并重试 32.257 成功；远端 17453B 两端修改均在无冲突副本 0 FATAL | round-20270101-2342/ |
| 2027-01-01 | B 类别2 回收站恢复连点×20 | 16384 v1.17.84：删 r54-笔记→回收站 1 条→「恢复」连点 20 次 3.07s→回收站 0 条、主页 79 项、笔记列表 r54-笔记 仅 1 条无重复、app 0 FATAL/ANR | round-20270101-2342/ |
| 2027-01-01 | A WebDAV 客户端两端对比 | putKdbx（COPY .bak/临时文件/If-Match/MOVE 前复核/无校验值回退直接 PUT/回滚/校验回读/412 重试 3 次/错误文案）一致；差异 3（设计非 bug）：5xx 仅 Android execute 重试 1 次、verifyUploaded Android 读全量扩展读 64B 头、超时扩展 60s 总 vs Android call 120s | round-20270101-2312/ |
| 2027-01-01 | B 类别2 连点导入×20 | 16384 v1.17.84：导入对话框「导入」连点 20 次（2.25s）→ 仅导入 1 条 R83-DUP（主页 80 项、搜索 1 项）无重复导入无崩溃；删除+清空回收站回 79 项 | round-20270101-2312/ |
| 2027-01-01 | B 类别7 真实 WebDAV 同时删除同一条目 | 16384 v1.17.84 mock 18500：Android 23:17:50.249 删 r54-密码条目 × 扩展 23:17:50.261 item-delete（上传 16261B）；Android 51.773 同步 GET 16261B merged=96 needPut=true 上传 17485B；远端 deleted=true 无冲突副本、两端 0 项一致；恢复→远端 deleted=false 79 项 | round-20270101-2312/ |
| 2027-01-01 | 端到端界面脚本 | 16384 v1.17.84：新增 R83-E2E（账号/TOTP 密钥）→详情动态密码 140600/560982+倒计时→编辑备注 e2e-note→删除→回收站恢复（80 项）→导出 Bitwarden JSON 40607B 97 items 含 totp/notes→清理 79 项 | round-20270101-2312/ |
| 2027-01-01 | A 排序/手动排序两端对比 | PasswordSort/NoteSort 比较器、moveNote 排名/重排步长/touch 一致；差异 1：Android moveNote 原位 return false 扩展无 guard（扩展 UI 仅上移/下移无原位调用，不可达）；pwgen/audit 对比一致 | round-20270101-2223/ |
## 未修候选
| 日期 | 现象 | 复现脚本 | 状态 |
|---|---|---|---|
| 2027-01-02 | KDBX 外部库字段值前后空白 Android 被裁剪：kotpass 0.13.0 解析 XML 对字段值 Kotlin trim（Title/Notes/UserName/自定义/明文密码），扩展 kdbxweb 保留；外部 KeePass 库含前后空白字段时 Android 导入丢空白 | r87-probe-kdbx.mjs（r87-probe.kdbx 两端 decode） | P2，阻塞：上游 kotpass 最新 0.13.0 无修复、换解析器超单轮范围（第 89–92 轮评估仍不可修）；最早可修轮次：待上游发版 |

## 下轮建议（每轮开场必看，最新在最上面）
> 每轮结束把「下轮建议主攻维度 + 具体候选」写在这里，并删掉上一轮那行（只保留最近 1~2 条建议，避免堆积）。
> **开场第 1 步除了读台账，必须读这一节并优先按它执行**；如果本轮换了方向，要在覆盖记录里写明原因。
| 轮次 | 建议主攻 | 具体候选 / 理由 |
|---|---|---|
| 第 93 轮后 → 第 94 轮 | 先恢复 16384 并补做 v1.17.87/v1.17.88 真机实测 + 类别5 断网 | 16384 连续两轮 offline：恢复后 install -r v1.17.88（166）验 79 项 + 非法端口 URL 条目自动填充不匹配 + 断网（svc wifi disable 或 mock WebDAV 503）；真机类别 1–8 需补 |
| 第 93 轮后 → 第 94 轮 | 按 --next 前 2 项做主线 A + 3–4 项选类做主线 B | --next 欠账：I 低 API ⬜（blocked）；D 断网/弱网 ◐（第 81/92/93）；I 真实 Chrome/短信/微信 ◐（第 89 后）；D 令牌过期/只读写满 ◐（第 91）；F 导出文件权限 ◐（第 91）；类别 9 已 2 次、类别 1 仅 1 次 → 下轮优先类别 1 第 2 次 |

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
| A | 自动填充匹配规则 | ✅ | 第 76 轮 | 第 76 轮 登录保存账号/密码清洗对齐扩展 decideLogin（loginAccount=JsText.trim(sanitizeXmlText)，共享向量 login-account 36 条，反向红 1）；第 75 轮 loginOrigin（login-origin 28 条）；第 74 轮 classifyField（field-classify 28 条）；第 59 轮 match-cases |
| A | TOTP 生成与倒计时 | ✅ | 第 58 轮 | 回归 479 全量：CrossEndTotpTest 162 条+normalized 13 条；16384 v1.17.64 解锁首页 78 项（r58 3 条带空格 secret 入库）；第 57 轮；第 55 轮 |
| A | 导入导出（KDBX/JSON/CSV） | ✅ | 第 87 轮 | 第 87 轮 KDBX 解码 updatedAt 外部时间/PV 时间解析对齐 Android（kdbx-decode-meta 共享向量 6 条 step20，ext-v0.4.58）；第 82 轮 CSV 导入 14 检查点两端对比一致；第 79 轮 Bitwarden JSON 导出整秒时间戳/空串 tag 对齐（v1.17.83）；第 73 轮往返；第 70 轮 |
| A | Bitwarden 登录/两步验证/拉取/推送/退出 | ✅ | 第 77 轮 | 第 77 轮 API 拉取字段清洗对齐 JSON 导入/扩展（BwImport JsText.isBlank + 文件夹非空串，BwImportMappingTest 双路径一致，反向红 1）；超期回归 BwTokenExpiryTest 随全量 512 通过；第 55 轮；folderId 第 47 轮 |
| A | 安全体检各项判定 | ✅ | 第 86 轮 | 第 86 轮 audit.js vs SecurityAudit.kt 15 检查点一致+16384 弹窗 79/62/1/15/37/78 = 扩展 audit 解 vault.bin 一致（round-20270102-0043/）；第 59 轮 超期回归 481 全量：audit 共享样本随全量通过；第 50 轮 16384 v1.17.56 安全体检页面正常（r50-03）；第 34 轮 isWeak 对齐 9fbb941 |
| A | 列表摘要/预览/详情行/标题回退两端一致 | ✅ | 第 82 轮 | 第 82 轮 detailDisplay 详情超长文本截断 2000 码点共享向量 detail-display-cases 8 条两端同读（1MB 备注 ANR 修复）；第 78 轮 dialogTitle 截断；第 72 轮 markdown 图片 id；第 70 轮绑定应用 |
| A | 设置项生效与持久化 | ✅ | 第 70 轮 | 16384 v1.17.73：安全页显示「复制时标记为敏感内容」开关默认关（prefs 无 clip_sensitive_tag）；第 67 轮 dav_url 清洗；第 66 轮；第 52 轮 |
| B 畸形与恶意输入 | 畸形 JSON / Bitwarden 导入 | ✅ | 第 56 轮 | .pvault item 级畸形类型 28 条共享向量两端同读（扩展 vault-ops 203 + sw 300、Android InteropPvaultTest 7）；顶层类型第 55 轮；原型键第 54 轮 |
| B | Markdown/图片引用 O(n²) fuzz | ✅ | 第 64 轮 | 回归 488 全量：MarkdownTest O(n²) 线性用例过；共享向量 note-markdown 10→25 条（BOM/NBSP/全角空格/U+001C/U+2028）两端同读，Md.plain/build 空白口径对齐扩展；第 3 轮 |
| B | 损坏/截断 KDBX、KDF 极端值 | ✅ | 第 41 轮 | 16384 v1.17.49 导入 500B 截断样本 toast 报错不崩、条目仍 48（r41-13/14）；CorruptKdbxTest 全量 455；kdbx-roundtrip [9]；KDF 上限第 24 轮 |
| B | 压缩炸弹、重复 UUID、超长字符串 | ✅ | 第 18 轮 | 炸弹 200MB：扩展 10.4s/1102MB 不崩、Android OOM 修复（r18）；50MB 第 13 轮；重复 UUID 第 15 轮；超长第 12 轮 |
| B | emoji/零宽/RTL/组合字符 | ✅ | 第 34 轮 | audit-cases 新增 emoji-mixed-a/1、emoji-cjk 代理对弱密码判定两端一致（9fbb941/f0ec735）；unicode-cases.kdbx 跨端逐字符一致 第 9 轮 |
| B | 畸形 TOTP secret / base32 填充 | ✅ | 第 58 轮 | 带空格普通 secret 归一化两端同规则（normalized 13 条共享向量两端同读，反向红 3）；Steam Base64 无 padding 10 条两端一致；%FF/负时间第 57 轮；第 37 轮 |
| C | 慢 WebDAV 同步 × 清空本机数据 | ✅ | 第 54 轮 | 回归 service-worker 298 项全通过：[8.5] 同步中清空 [8.6] 配置/偏好×清空；第 45 轮；6ec6cda 第 4 轮 |
| C | 配置/偏好保存 × 清空并发 | ✅ | 第 4 轮 | 6ec6cda |
| C | 解锁中重复提交、锁定/切换库 | ✅ | 第 75 轮 | 回归 16384 v1.17.75：force-stop 冷启动→输主密码→解锁连点 3 次→仅进一次首页 77 项 0 FATAL（r75-triple-home.xml）；第 68 轮；第 64 轮 |
| C | 扩展重载/浏览器重启状态恢复 | ✅ | 第 73 轮 | 回归扩展全量 1585（service-worker 305 含 [8.8] 会话持久化：不含明文/重启恢复/锁定清除/损坏回锁定）；browser-e2e 80 锁定→解锁图片仍加载；第 69 轮；第 66 轮 |
| C | Android 切后台被系统杀掉再回来 | ✅ | 第 76 轮 | 回归 16384 v1.17.76：force-stop 冷启动锁屏 4 文本 → 解锁首页 77 项 0 FATAL（r76-cold-lock/r76-cold-home.xml）；第 69 轮；第 67 轮 |
| C | 双端同时改同一条目/分组 | ✅ | 第 83 轮 | 第 83 轮真实 WebDAV 同时删除同一条目：两端 deleted=true 无冲突副本 0 项一致（round-20270101-2312/）；第 82 轮删除 vs 编辑；第 80 轮同条目并发冲突副本 1 条 |
| D 环境与异常 | WebDAV MOVE 不可用回退 | ✅ | 第 1 轮 | ext-v0.4.23 临时文件清理回归 |
| D | 未配置 WebDAV 点同步 | ✅ | 第 1 轮 | toast 不崩溃 |
| D | SAF 导出权限（0 字节） | ✅ | 第 5 轮 | MediaStore 兜底；KDBX 2861B / .pvault 3050B 实测 |
| D | 断网/弱网/超时/远端 5xx | ◐ | 第 93 轮 | 第 93 轮跨端对比 WebDAV 错误处理：扩展 request 5xx/网络异常重试 1 次对齐 Android（6 处非幂等 retry:false，共享向量 dav-error 12 条，反向红 1/1，ext-v0.4.63/v1.17.88）；真实扩展 503 注入重试实测 kdbx GET 2 次 sync ok；第 81 轮 16384 mock 18580 停 mock 失败→恢复 PUT 17485B；第 92 轮断网 blocked（svc data disable 挂起致 offline） |
| D | 令牌过期、存储只读/写满 | ◐ | 第 91 轮 | 第 91 轮类别6：tmpfs 8K 挂 Download 写满 → 导出 KDBX toast「导出失败：所选位置不可写，回退下载目录也失败」不崩无伪造文件、umount 后导出 17469B（r91-b6d-shot*.png）；第 90 轮 files 写满 ENOSPC 横幅；只读 chmod 555 第 77/78/91 轮；令牌过期随全量 524 |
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
| F | 导出文件权限与落盘位置 | ◐ | 第 91 轮 | 16384 v1.17.86：导出 KDBX/JSON/CSV 落 /sdcard/Download 17437/40162/9014B（777，SAF 0B 占位回退下载目录）；写满时明确错误 toast 不崩；JSON 82/82 日期 .SSSZ；第 77 轮 SAF；权限位不可深测 |
| F | FLAG_SECURE 生效 | ✅ | 第 5 轮 | MainActivity/两个 Activity 按 blockCapture 设置 |
| F | 内存残留密钥、TOTP 窗口容错 | ✅ | 第 90 轮 | 第 90 轮 TOTP 两端对比：code/remaining/normalize 共享向量 162+15+13 一致；hasTotp 空白口径两端对齐（totp-blank-cases 14 条，反向红 2/1）；OTP 聚焦过滤/徽标映射对齐（browser-e2e [6b]，反向红 7）；16384 动态码 830580→939907；内存残留密钥：JS/JVM 字符串不可清零（第 33 轮已知限制） |
| F | 解锁会话持久化副本安全（加密/清除） | ✅ | 第 7 轮 | [8.8]：副本加密不含明文、锁定/超时/清空/关闭均清除、损坏不崩溃 |
| G | 导出→导入→再导出字段一致 | ✅ | 第 88 轮 | 第 88 轮 KDBX 导出→扩展 decode/encode→导入→再导出 DIFF=0 96 items（round-20270102-0156/）；第 79 轮 Bitwarden JSON 整秒时间戳 .000Z+空串 tag 对齐（bw-export-cases.json）；第 73 轮 94 items 往返 fieldsDiffs=0；第 69 轮；第 66 轮 |
| G | 畸形数据两端解析一致 | ✅ | 第 84 轮 | 第 84 轮 Bitwarden JSON 导入两端对比（interop.js 129–257 vs Interop.kt 142–266）一致：BOM/encrypted/items 非数组拒绝、type 1–4 字段与 secret 映射、parseIsoMillis、skipped（round-20270101-2342/）；第 78 轮 entries-validate 11 条+dialog-title 7 条共享向量；第 71 轮 pvault-weird |
| G | 两端同时改不同条目后合并 | ✅ | 第 88 轮 | 第 88 轮真实 WebDAV 双端并发新增不同条目：Android r88-android-new × 扩展 r88-ext-new→合并 local=98 remote=97 merged=98 PUT 17725B 远端 98 items 无冲突副本（round-20270102-0156/）；第 84 轮 412 并发 PUT；第 77 轮；第 67 轮；第 60 轮 |
| G | 两端同时改同一条目冲突处理 | ✅ | 第 85 轮 | 第 85 轮 merge-cases 17 组共享向量扩展 mergeVaults 17/17 同 merge-expected（same-item-local/remote-newer、history 清理、note entries 冲突、已有冲突副本重试不重复，r85-merge-ext.out.txt）；第 83 轮真实 WebDAV 同时删除同一条目；第 82 轮删除 vs 编辑 |
| G | 字节级往返 + 保存-重开-再保存幂等 | ✅ | 第 87 轮 | 第 87 轮 KDBX 解码 updatedAt 外部修改/回收站时间对齐 Android（kdbx-decode-meta 6 条，反向红 1，ext-v0.4.58）；第 81 轮 isMarkdown 往返对齐（b27c3a0）；16384 v1.17.75 导出 KDBX 17101B→扩展往返 idem=true→再导出 diffs=0 二进制保留（verify-r75-rt*.txt） |
| G | .pvault 扩展↔Android 解密往返 | ✅ | 第 89 轮 | 第 89 轮 32188B 96 items 往返 DIFF=0 rev/updatedAt 一致（round-20270102-0226/）；第 80 轮两端对比+32034B 往返 79 项（r80-mainA-pvault）；第 74 轮 31455B 94 items idem（verify-r74-pvault）；第 71 轮 |
| H 规模与性能 | 2000 条库两端性能基准 | ✅ | 第 68 轮 | 复测 bench-ext.mjs（bench-ext-r68.txt）：listItems 8.9ms/查询 4.8ms/audit 8.4ms/match 25.1ms/JSON 19.4/27.1ms/CSV 13.6/40.8ms/kdbx encode 480.8ms/decode 621.0ms；与第 53 轮同量级；见性能基线 |
| H | 批量导入 500 条、大附件 | ✅ | 第 86 轮 | 第 86 轮 1000 条批量导入 252335B 约 4.05s→1079 项、搜索/体检/滚动正常、PSS 129MB(1.6×)、无 FATAL（round-20270102-0043/）；第 82 轮 1MB 备注导入 80 项成功；详情渲染 ANR 已修 detailDisplay 截断（Native 546MB→10.4MB，v1.17.84）；12MB 附件跨端往返 sha256 704821f4 第 19 轮；500 条批量导入第 13 轮 |
| H | APK 冷启动、常驻内存峰值 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：冷启动 TotalTime 729ms（r50-15）；第 49 轮 861ms；第 48 轮 478/340ms；第 13 轮 1220ms/PSS 68.7MB |
| H | UI 卡顿（jank）观察 | ✅ | 第 50 轮 | 回归 16384 v1.17.56：gfxinfo 121 帧 janky 5(4.13%)、50th 17ms/90th 18ms/95th 29ms/99th 93ms、Missed Vsync 1（r50-gfxinfo.txt）；第 19 轮 137 帧 6(4.38%) |
| I 兼容性与手工 | Android 自动填充服务识别 | ✅ | 第 1 轮 | dumpsys autofill |
| I | 真实 Edge/Chrome/雨见自动填充（iframe/多表单/动态渲染） | ◐ | 第 92 轮 | 第 92 轮 A 跨端对比 normalizeDomain 端口边界（共享向量 +9，修前红 4/1，反向红 4/1，ext-v0.4.62/v1.17.87）；browser-e2e 105 回归（iframe/多表单/OTP）；16384 Chromium 第 76 轮；雨见真机未点测；第 92 轮 16384 offline 未做真机填充 |
| I | 保存提示条、密码生成器插入 | ✅ | 第 52 轮 | 回归 fill-e2e 0.4.47：iframe 内提交保存提示条存在、动态表单新密码框生成 16 位强密码同步确认框（fill-e2e-r52.log 13/13）；第 10 轮 browser-e2e [5b] |
| I | 深色模式、字体放大、TalkBack | ◐ | 第 91 轮 | 第 91 轮跨端对比：Android ThemeMode 全局生效；扩展 options 页+网页浮层不跟随 prefs.theme → 修（ext-v0.4.60，browser-e2e [7b] +11，反向红 4）；字体放大 Android fontScale>1.35 窄布局/扩展固定 px（平台差异）；TalkBack 无设备（Android contentDescription 14 vs 扩展 aria-label 3）；第 74 轮 night+1.5 回归 |
| I | 横竖屏/分屏/小窗、不同 DPI | ◐ | 第 90 轮 | 回归 16384 v1.17.85：wm size 1600x900 + density 420 + rotation 1 首页 79 项正常 → 恢复 900x1600/320/0（r90-rot-land/r90-rot-restored.xml）；分屏 blocked 第 21 轮；第 73 轮 |
| I | 真实 Chrome/短信/微信触发自动填充 | ◐ | 第 89 轮后 | 16384 v1.17.85 Chromium otp.html 验证码框：无 TOTP 不弹（fillCandidates）、r21-login+TOTP 只弹它填入 300875；第 77 轮后 锁定态内联解锁回填+picker（r81-after-unlock/r81-filled-multi.xml）；第 76 轮；短信/微信缺 App |
| I | 低 API 级别模拟器抽查 | ⬜ | — | 第 26 轮 blocked：本机仅 MuMu Android 15；第 91 轮复核 MuMuManager 仅 VM0/VM1 均 Android 15（r91-mumu-info.txt）；第 92 轮设备 offline 未复核，仍 blocked |
| J 发布产物验收 | zip/apk digest + 签名 + 版本号 | ✅ | 第 93 轮 | ext-v0.4.63 zip 254107B eff8b7c2… = Release digest、发布包解压 browser-e2e 105 绿（r93-ext-release-test.log）；v1.17.88 APK 10459655B 77545982… = Release digest、签名 a071dacd…；两 CI success 53201893746/53201894357 |
| J | 解压清单无多余文件、雨见目录与 dist 字节一致 | ✅ | 第 93 轮 | 雨见 0.4.63：发布包 17 文件覆盖后 16/16 非 manifest 字节一致（manifest 仅差 exclude_matches 已恢复）、crx-shim.js/.crx_storage_patch 保留、runtime 0.4.63（备份 0.4.62） |

**覆盖率速查（每轮更新）**：✅ 已验证 56 项 / ◐ 部分 7 项 / ⬜ 未覆盖 1 项（共 64 子项）；**加权未覆盖率 7.0%**（⬜ 计 1、◐ 计 0.5），上限 25%。优先补 ⬜（1 项），其次把 ◐ 的 7 项补成 ✅。

## 代码线索（待真机验证，不算 bug）
> 只有读代码产生的猜想（还没真机复现的）**只能写这里**，不许写进「已修问题」。
> 状态：待设计 / 已设计待跑 / 跑过无异常 / 已验证为 bug（转已修问题）

| 日期 | 来源 | 线索 | 转成的场景 | 状态 |
|---|---|---|---|---|
| 2027-01-02 | 读码+共享向量 | 扩展测试套件未读 interop/merge-cases.json（MergeCrossEndTest 注释称两端同跑，browser-ext/test 无引用）；临时脚本 r85-merge-ext.mjs 跑扩展 mergeVaults 17/17 一致；skippedRemoteIds 扩展无对应（entryToItem 不抛，未触发） | 扩展 test 补 merge 共享向量回归（防漂移） | 待设计 |


## flaky 用例
| 用例 | 现象 | 处理 |
|---|---|---|
| 第 90 轮 browser-e2e [6b] 新断言 | 新加断言首跑因 focusin/autoSync 时序重试（非产品 flaky；改真实鼠标点击+[6b] 期间 autoSync=false 后稳定） | 测试已改稳定；第 91 轮全量 3 次首跑即绿 |
| 第 91 轮 | 无 flaky（扩展 1789 全绿 3 次首跑、Android 524 全绿） | — |
| 第 92 轮 | 无 flaky（扩展全量 4 次首跑即绿 1789/1798、Android 524 全绿；ext-v0.4.61 CI 失败为提交顺序非 flaky） | — |
| 第 93 轮 | 无 flaky（扩展全量 1798→1817 多次首跑即绿、Android 524→525 全绿）；类别 9 脚本首跑 9a 断言写法 bug（JSON.parse().then）非产品问题，修正后 7/7 | — |

## 性能基线
| 指标 | 值 | 设备/版本 | 日期 |
|---|---|---|---|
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
| Android 单测 | 525 | 2027-01-02 | v1.17.88 / versionCode 166（+1 WebDavClientTest friendly 共享向量 dav-error 12 条） |
| 浏览器扩展 | 1817（9 套件：fields 175 / vault-ops 395 / favicon 66 / update 32 / kdbx-roundtrip 303 / webdav 145 / edge-cases 288 / service-worker 308 / browser-e2e 105） | 2027-01-02 | ext-v0.4.63（+19：webdav [15] 重试 7 断言 + dav-error 向量 12 条） |

## 轮次记录
| 日期 | commit | tag | CI | 产物验收 / 实测 |
|---|---|---|---|---|
| 2027-01-02 | f282ed1(E+A) | ext-v0.4.63 | release 53201893746 ✓ | zip 254107B eff8b7c2… digest 一致、发布包解压 browser-e2e 105 绿、WebDAV 重试+friendly 修复版；雨见 0.4.63 覆盖 17 文件 16/16 字节一致、exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.63（备份 0.4.62）；扩展 1817 全绿；Android 525 全绿 |
| 2027-01-02 | f282ed1(E+A) | v1.17.88 | release 53201894357 ✓ | APK 10459655B 77545982… = Release digest、签名 a071dacd…；16384 install -r 实测 blocked（设备 offline，adb device offline）顺延下轮；Android 525 全绿（共享向量 dav-error 12 条）；扩展 1817 全绿；main Build Android APK 53201893769 ✓ |
| 2027-01-02 | 178b244(E+A) | ext-v0.4.62 | release 53199766783 ✓ | zip 253777B 8530f343… digest 一致、发布包解压 browser-e2e 105 绿、normalizeDomain 修复版；雨见 0.4.62 覆盖 17 文件字节一致、exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.62（备份 0.4.60）；扩展 1798 全绿；Android 524 全绿 |
| 2027-01-02 | 178b244(E+A) | v1.17.87 | release 53199775410 ✓ | APK 10459651B 2857492d… = Release digest、签名 a071dacd…；16384 install -r 实测 blocked（设备 offline，svc data disable 挂起后）顺延下轮；Android 524 全绿（共享向量 73+17）；扩展 1798 全绿 |
| 2027-01-02 | 5c512a1(E) | ext-v0.4.61 | release 53199268374 ✗ | CI 失败：AutofillLogicTest.matchCases_sharedVectorsMatchExtension FAILED（共享向量先于 Android 修复提交，tag 树不完整）；不重打，改发 0.4.62 |
| 2027-01-02 | 5ce6607(E) | ext-v0.4.60 | release 53196212397 ✓ | zip 253804B 1c09c47f… digest 一致、发布包解压跑 browser-e2e 105 绿；雨见 0.4.60 覆盖 17 文件与发布包字节一致、exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.60（备份 0.4.59）；扩展 1789 全绿（browser-e2e 105）；Android 524 全绿 |
| 2027-01-02 | 5eb73a0(A) | v1.17.86 | release 53192639965 ✓ | APK 10459651B f23af467… digest 一致、签名 a071dacd…；16384 163→164 install -r 保留 79 项；导入 r90-nbsp.pvault 后动态码分类搜 r90 仅 r90-ok 1 项（修前 2 项含 r90-bom）；还原 79 项 0 FATAL；Android 524 全绿；扩展 1778 全绿 |
| 2027-01-02 | 36c0c38(E) | ext-v0.4.59 | release 53192262543 ✓ | zip 253197B 9ecec99f… digest 一致；雨见 0.4.59 覆盖 16 文件与 dist cmp 一致、exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.59（备份 0.4.58）；扩展 1778 全绿（edge-cases 279/service-worker 308/browser-e2e 94）；Android 524 全绿 |
| 2027-01-02 | 2b056cd(A) | v1.17.85 | release 53186444810 ✓ | APK 10476039B c293e4a2… digest 一致、签名 a071dacd…；16384 162→163 install -r 保留 79 项；otp.html 无 TOTP 不弹（no totp match skip）；r21-login+TOTP 只弹它无「更多密码」填入 300875；login.html 密码框照常弹；Android 523 全绿；扩展 1759 全绿 |
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线 Android 522 全绿（UP-TO-DATE）/ 扩展 1759 9 套件全绿；主线 A .pvault 往返 DIFF=0；类别2 连点安全体检、类别3 2000 条导入、e2e 全过；设备回 79 项本地模式 |
| 2027-01-02 | 无（无代码改动） | 无发版 | — | 基线 Android 522 全绿（UP-TO-DATE）/ 扩展 1759 9 套件全绿；主线 A KDBX 往返 DIFF=0；类别2 连点编辑条目、类别7 双端并发新增、e2e 全过；设备回 79 项本地模式 |
| 2027-01-02 | bd2bdf7(E) | ext-v0.4.58 | release 53175434590 ✓ | zip 253073B 1a351d23… digest 一致；雨见 0.4.58 覆盖 16 文件与 dist cmp 一致、exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.58（备份 0.4.57）；扩展 1759 全绿（kdbx-roundtrip 303）；Android 522 全绿 |
| 2027-01-01 | 956bd2b(E) | ext-v0.4.57 | release 53153933782 ✓ | zip 252630B f616ed8b… digest 一致；雨见 0.4.57 覆盖 JS 与 dist cmp 一致、exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.57（备份 0.4.56）；扩展 1728 全绿（edge-cases 277）；Android 522 全绿 |
| 2027-01-01 | ad7e50c(A) | v1.17.84 | release 53154370580 ✓ | APK 10459651B a222bb11… digest 一致、签名 a071dacd…；16384 161→162 install -r 保留 80 项；1MB 备注详情正常（截断显示 Native 10.4MB 无 ANR）→删除清空回收站 79 项；Android 522 全绿；扩展 1728 全绿 |
| 2027-01-01 | b27c3a0(E) | ext-v0.4.56 | release 53149518437 ✓ | zip 252467B 109d2183… digest 一致；雨见 0.4.56 覆盖 JS 与 dist cmp 一致、exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.56（备份 0.4.55）；扩展 1717 全绿（kdbx-roundtrip 272）；Android 520 全绿 |
| 2027-01-01 | f59d36e(A) | v1.17.83 | release 53142917856 ✓ | APK 10476039B bfc1d834… digest 一致、签名 a071dacd…；16384 160→161 install -r 保留 79 项；导出 JSON 96 items 161 日期全 .SSSZ（含整秒 .000Z）；Android 519 全绿；扩展 1707 全绿 |
| 2027-01-01 | 10217a3(A) | v1.17.82 | release 53138877279 ✓ | APK 10476039B f5011ea5… digest 一致、签名 a071dacd…；16384 159→160 install -r 保留 81 项；r78-long 删除确认框截断 40+… 按钮可见删除成功；Android 518 全绿；扩展 1700 全绿 |
| 2027-01-01 | 9fe4ce6(E) | ext-v0.4.55 | release 53138546005 ✓ | zip 252473B c5eb7606… digest 一致；雨见 0.4.55 覆盖 16 文件与 dist cmp 一致、exclude_matches/crx-shim/.crx_storage_patch 保留、runtime 0.4.55（备份 0.4.54）；扩展 1700 全绿；Android 518 全绿 |
| 2027-01-01 | 21e4cb2(A) | v1.17.81 | release 53128623730 ✓ | APK 10476035B d193ef8b… digest 一致、签名 a071dacd…；16384 158→159 install -r 保留 79 项；内联解锁自动回填 bob@example.com/8 位与 picker 选 R81-multi 回填 Bob2@example.com/3 位，invalid index 0；Android 516 全绿；扩展 1680 全绿 |
| 2027-01-01 | 1f550af(A) | v1.17.80 | release 53124121389 ✓ | APK 10476035B 87b48acf… digest 一致、签名 a071dacd…；16384 156→158 install -r 保留 79 项；r21-login 同名同账号选 Chromium 弹合并→79 项不变字段保留；同名不同账号/不同标题不弹窗；导出 17437B 96 items androidPackage+androidAppName bindOk=true；Android 516 全绿；扩展 1680 全绿 |
| 2027-01-01 | a6d6745(A) | v1.17.79 | release 53123153829 ✓ | APK 10476039B 19a75e00… digest 一致、签名 a071dacd…（未下载安装）；Android 516 全绿（AppBindingsTest +4）；扩展 1680 全绿；用户反馈：合并同名/同应用条目+保存 androidAppName 供未装应用设备显示 |
| 2027-01-01 | 75c5d79(A) | v1.17.78 | release 53121179664 ✓ | APK 10459651B 2e27d087… digest 一致、签名 a071dacd…；16384 155→156 install -r 保留 78 项；chmod 555 新建 r77-ro2 失败横幅 → chmod 755 保存成功后横幅消失恢复「本地模式（未配置 WebDAV）」；Android 512 全绿；扩展 1680 全绿 |
| 2027-01-01 | 7b43038(A) | v1.17.77 | release 53119369060 ✓ | APK 10459655B d58b1110… digest 一致、签名 a071dacd…；16384 154→155 保留 77 项；r54 备注 +r77-local 与扩展 r54-笔记 +r77-ext 合并 mergeOk=true（94 items）；chmod 555 新建 r77-ro 失败横幅 → 755 保存成功落盘 31734B；Android 511 全绿；扩展 1680 全绿 |


> 更早记录见 `docs/ledger-archive/2026-Q4.md`、`docs/ledger-archive/2027-Q1.md`

## 收敛趋势

> 每 10 轮统计一次（本节独立表格，不塞进覆盖记录）。第 74 轮补统计第 60–73 轮（14 轮，2027-01-01）。

| 统计区间 | 新发现 bug 数 | 其中「对齐」类 | 对齐占比 | P0 级问题数 | 判读 |
|---|---|---|---|---|---|
| 第 60–73 轮（14 轮） | 15（60:1 61:1 62:1 63:1 64:1 65:1 66:1 67:1 68:3 69:2 70:1 71:1 72:1 73:0） | 13 | 87% | 0 | 对齐占比 > 30%：优先语义契约层迁移（P0 欠债 49→46）；新 bug ≥5/10 轮，未进入收敛期 |
| 第 74–80 轮（7 轮） | 7（74:1 77:2 78:2 79:2 80:0） | 5 | 71% | 0 | 对齐占比 71% > 30%：继续语义契约层迁移；约 1 bug/轮未达 ≤2/10 轮收敛期 |
| 第 81–89 轮（9 轮） | 3（81:1 82:1 87:1，其余 6 轮 0） | 3 | 100% | 0 | 折算 3.3 个/10 轮，已接近 ≤2/10 轮收敛线；但「对齐」占比仍 100%，说明语义契约层（P0 欠债 37 处）未清完，新 bug 只是被压住不是消失 |

