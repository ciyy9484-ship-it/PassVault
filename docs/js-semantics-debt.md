# JsText 语义欠债清单

> 生成方式：`python tools/check_js_semantics.py --json`
> 生成时间：2027-01-01 13:45 (+08:00)

## 为什么要收拢

浏览器扩展调用的是 **JS 原生 `String.prototype.trim()`**，空白集 = WhiteSpace + LineTerminator：
`TAB LF VT FF CR SPACE`、`NBSP(U+00A0)`、`BOM(U+FEFF)`、`U+2028`、`U+2029` 以及 Zs 类空格。

Android/Kotlin 的 `trim()` / `isBlank()` / `isNullOrBlank()` 用的是
`Character.isWhitespace ∪ isSpaceChar`，两者**恰好相反**：

| 字符 | JS `trim()` | Kotlin `isBlank()` |
|---|---|---|
| `BOM (U+FEFF)` | **空白** | 非空白 |
| `NBSP (U+00A0)` | 空白 | 空白（isSpaceChar） |
| `U+001C–U+001F` | **非空白** | 空白 |

**历史事故**：`KdbxVault` 的空字段清理曾用 `isNullOrBlank()`，导致同一份 KDBX 在两端解码后
`fields` 集合不同、跨端往返不幂等（后来用 `isNullOrEmpty()` 对齐扩展 `kdbx.js` 的
`if (fields[k] == null || fields[k] === '') delete` 才修好）。

**根因**：`JsText.kt` 已有正确实现，但业务代码从未系统性迁移，各写各的。
因此 Capy 每轮只能发现一处不一致、修一处 —— 形成「对齐 → 又发现不对齐」的无限循环
（实测「对齐」类 commit 占全部 commit 的 31%，68/217）。

## 分类口径

- **P0（必须走 JsText）**：参与跨端数据契约 —— 导入导出、KDBX 编解码、Bitwarden 互操作、
  自动填充解析/匹配、TOTP、字段清洗、标签排序。口径不一致会导致「同一份数据两端结果不同」。
- **P2（白名单，不改）**：单端内部逻辑 —— UI 展示、Prefs、WebDAV 地址拼接、URL 策略、
  更新检查、`App.kt` 主逻辑。不参与跨端契约，改了只增加风险，因此明确不迁移。

## 当前欠债

| 类别 | 文件数 | 处数 |
|---|---|---|
| **P0 跨端契约** | 13 | **49** |
| P2 单端内部（不改） | 13 | 56 |

### P0 明细（按处数排序）

| 文件 | 处数 | 说明 |
|---|---|---|
| `bitwarden/BwImport.kt` | 8 | Bitwarden JSON 导入字段清洗 |
| `autofill/AutofillParser.kt` | 7 | 自动填充字段类型判定（OTP/密码/用户名） |
| `autofill/BrowserLogin.kt` | 7 | 浏览器登录表单识别与匹配 |
| `bitwarden/BwMerge.kt` | 7 | Bitwarden 合并去重 |
| `autofill/InlinePresentationFactory.kt` | 5 | 内联建议文案截断 |
| `bitwarden/BwClient.kt` | 4 | Bitwarden 请求参数 |
| `autofill/AutofillAuthActivity.kt` | 2 | 解锁页输入判定 |
| `autofill/AutofillMatcher.kt` | 2 | 包名匹配 |
| `autofill/BrowserPackageClassifier.kt` | 2 | 浏览器包名分类 |
| `bitwarden/BwCrypto.kt` | 2 | Bitwarden 加解密参数 |
| `autofill/BrowserAutofillBinding.kt` | 1 | 绑定域名清洗 |
| `data/KdbxVault.kt` | 1 | 同一秒 OTP updatedAt 判定（Android 独有，扩展无对应） |
| `data/NoteFiles.kt` | 1 | 笔记文件路径（Android 本地附件元数据，扩展无对应） |

## 迁移顺序建议

1. **第一批（已完成，第 68 轮）**：`data/*` 的 Interop / Models 清零、`KdbxVault` 5→1（KDBX 类型判定 /
   图片 id / pvault 顶层数字迁移，共享向量 kdbx-type 7 条 / note-image 13 条 / pvault-top 41 条两端同读）。
   余 `KdbxVault` 1 处（同一秒 OTP updatedAt 判定）与 `NoteFiles` 1 处（Android 本地附件元数据）为 Android 独有逻辑，扩展无对应，豁免候选。
2. **第二批**：`bitwarden/*` 21 处。有 `bw-malformed.json` 等样本。
3. **第三批**：`autofill/*` 26 处。这一块最复杂（依赖 Android AssistStructure 语义），
   需要先确认「Android 传入的 webDomain 本身是否已经过系统规范化」，否则可能过度清洗。

## 如何使用这个脚本

```bash
# 报告模式（默认，只看不改，exit 0）
python tools/check_js_semantics.py

# 列出 P2 白名单明细
python tools/check_js_semantics.py --list-p2

# 阻断模式：P0 还有违规就 exit 1（用于 CI / 发版前门禁）
python tools/check_js_semantics.py --strict

# 机器可读
python tools/check_js_semantics.py --json
```

**豁免写法**：确实是单端内部、但文件被误归到 P0 的行，可在该行或上一行加注释：

```kotlin
// js-semantics-ok: 单端内部逻辑，不参与跨端契约
val x = foo.trim()
```

## 当前策略

- **只做静态检查 + 欠债清单，不改业务代码**（用户 2027-01-01 决定）。
- P2 的 56 处**明确不迁移**（收益为零、风险不低）。
- P0 的 49 处作为「欠债」记录在案，后续可在 Capy 空闲时按批次迁移。
- 本清单不是「必须立刻修完」的任务，而是**让问题可见、可量化、可追踪**，
  避免继续在不知情的情况下产生新的不一致。
