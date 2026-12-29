# PassVault 浏览器扩展

PassVault 密码保险库的浏览器伴侣：在网页里安全填充账号密码与 TOTP，与 Android 端共用同一份 `passvault.kdbx`（KDBX4 · Argon2d · AES-256）。

## 目标浏览器与 Manifest 版本

- **Manifest V3**，最低 Chromium 116（`minimum_chrome_version: "116"`）
- 目标浏览器：**Chrome / Edge**（Chromium 内核，含 Brave、Vivaldi 等）
- 需要 `offscreen` API（Chrome 109+）与 `storage.session`（Chrome 102+）
- `unlimitedStorage`：大保险库（KDBX 超过约 7.5MB 时 base64 会超过 `storage.local` 的 10MB 默认配额）的本地缓存需要

## 功能范围与交互设计

| 模块 | 行为 |
| --- | --- |
| 解锁 | 主密码从 WebDAV 拉取并解密 `passvault.kdbx`；WebDAV 不可用时回退到本地加密缓存；主密码只存在 `chrome.storage.session`（浏览器会话内存，不落盘） |
| 网页填充 | 聚焦用户名 / 密码输入框时，按当前域名匹配条目并弹出浮层候选（closed shadow DOM）；唯一高匹配（score ≥ 80）自动填充；点击候选填充账号密码 |
| TOTP | 聚焦 OTP 输入框时浮层显示实时 6 位码与剩余秒数（每 30 秒刷新），点击条目填入验证码；支持 Steam Guard 字母表 |
| 保存提示 | 提交登录表单（含跨页面跳转）后，若密码与已保存的不同，在页面右上角提示「保存密码到 PassVault？」；按精确 origin + 同账号匹配更新，不拿主域/子域猜 |
| 新密码强度提示 | 注册 / 改密页的新密码框（`autocomplete=new-password`、同表单 ≥ 2 个密码框、或无账号框的单密码框）聚焦时弹出 4 段强度条（弱 / 中 / 强 / 很强）与「生成强密码」按钮：生成 16 位含大小写、数字、符号的密码填入新密码框并同步确认密码框；登录密码框、当前密码框、确认密码框不弹 |
| 本地导入 | 设置页可导入 `.kdbx` 或 `.pvault`（PVLT 格式）离线解锁；不会自动写回 WebDAV |
| 同步 | 写入前 `COPY` 备份 `.bak` → `PUT` 临时文件 → `MOVE` 覆盖，`MOVE` 前用 `PROPFIND` 复核 ETag，冲突（412）自动重试合并；不支持 `MOVE` 时回退条件 `PUT`。合并规则与 Android 端一致的三方合并（基线指纹）：只有一方改过的条目取改过方；同一条目双方都改过时保留 `updatedAt` 较新者为胜者，败者复制为「冲突副本」条目（`conflictOf` 指向胜者 id），不静默丢数据。WebDAV 暂不可用时保存登录会写入本地缓存，下次同步再合并上传 |
| 密码页 | 搜索 / 分类（全部、收藏、动态码、标签）/ 排序（按名称、最近更新、收藏优先）/ 字母分组 / 类型图标（有网址时按域名抓取网站 favicon：Bitwarden 图标服务器 → Google S2 → DuckDuckGo 三级回退，本地缓存 200 条、失败负缓存 10 分钟；默认关闭，在「设置 → 外观与主题」开启「在线网站图标」后才向第三方图标服务查询域名，未开启只用本地缓存）；详情显示账号、密码（默认掩码可显示）、网址（可打开）、TOTP 实时码、密码修改历史、自定义字段；支持填充当前页、复制账号/密码/TOTP |
| 笔记页 | 搜索 / 分类（全部、面板、VPS、域名、证书、笔记、自定义）/ 排序（手动排序、最近更新、创建时间、按标题）；卡片显示类型、预览行、标签；详情渲染 Markdown（标题、粗体/斜体/删除线/行内代码/链接、代码块、列表、任务列表、引用、图片引用），支持笔记图片查看与附件下载；编辑可插入图片（压缩为 WebP q90，最长边 1080）与添加附件（≤25MB），图片/附件二进制随 KDBX `entry.binaries`（`img-*` / `att-*`）与 Android 端同步 |
| 设置页 | 同步与自动锁定（WebDAV 配置、测试连接、立即同步、自动同步开关、自动锁定 1/5/15/30 分钟）、外观与主题（跟随系统/浅色/深色、在线网站图标开关）、备份与导入导出（导出 KDBX/.pvault/Bitwarden JSON/CSV；导入自动识别 KDBX/.pvault/JSON/CSV）、回收站（恢复/彻底删除/清空）、修改同步库密码、清空本机数据、关于与更新 |
| 条目管理 | 新建/编辑/删除 10 种类型条目（密码、银行卡、银行账户、证件、面板、VPS、域名、证书、笔记、自定义）；按类型渲染字段表单；自定义字段（可标敏感）；标签（逗号分隔）、收藏；删除进回收站（墓碑同步），可恢复或彻底删除；改密码时记录旧密码历史（与 Android 端一致） |
| 密码生成器 / 安全体检 | 生成器移植 Android `PwGen.kt`（长度 1–256、大小写/数字/符号、易混字符开关、每类至少一个）；安全体检移植 Android `SecurityAudit.kt`（弱密码、重复密码组、超过 180 天未改、未开 2FA），可点条目跳详情 |

字段识别规则移植自 Android 端 `AutofillParser.kt`：OTP > 密码 > 用户名；支付密码、安全码、CVV 不碰；英文关键词按 token 边界匹配（`hotel` 不会命中 `tel`）；改密表单只保存新密码 + 确认框且要求两者一致。

## 目录结构与关键文件

```
browser-ext/
├── build.mjs                     # esbuild 打包脚本：src/ → dist/
├── src/
│   ├── manifest.json             # MV3 清单
│   ├── lib/
│   │   ├── kdbx.js               # Vault ↔ KDBX4（PV_* customData 映射，对齐 Android 端 KdbxVault.kt）
│   │   ├── pvlt.js               # .pvault（PVLT）本地备份格式
│   │   ├── match.js              # 域名匹配（注册域 / 多租户后缀 / IPv4 整串比较）
│   │   ├── totp.js               # RFC 6238 TOTP + Steam Guard
│   │   ├── fields.js             # 网页字段分类 / 密码角色 / loginOrigin（移植自 AutofillParser.kt）
│   │   ├── webdav.js             # WebDAV 客户端（ETag 条件写入、412 重试、备份与回滚）
│   │   ├── update.js             # 检查 GitHub Releases 最新扩展 zip 版本（版本号比较）
│   │   ├── types.js              # 条目类型/字段定义、摘要、预览行、排序、笔记手动排序、图片附件命名
│   │   ├── vaultops.js           # 列表/分类/搜索/详情/保存/收藏/删除/回收站/标签/安全体检摘要
│   │   ├── audit.js              # 安全体检规则（移植 Android SecurityAudit.kt）
│   │   ├── pwgen.js              # 密码生成器（移植 Android PwGen.kt）
│   │   ├── markdown.js           # 笔记 Markdown 渲染（转义 + 图片引用占位）
│   │   ├── favicon.js            # 网站图标规则（域名提取 / 图标源，移植 Android Favicon.kt）
│   │   ├── interop.js            # Bitwarden JSON / CSV 导入导出（移植 Android Interop.kt）
│   │   └── argon2-impl.js        # hash-wasm Argon2d/Argon2id → kdbxweb 注入
│   ├── background/
│   │   ├── service-worker.js     # 解锁状态、WebDAV 同步、保存登录、消息路由
│   │   ├── offscreen.html/.js    # KDBX 编解码（kdbxweb 依赖 DOMParser/XMLSerializer）
│   │   └── offscreen-client.js   # SW ↔ offscreen 通道（base64 传二进制）
│   ├── content/
│   │   ├── content.js            # 字段识别、浮层候选、填充、TOTP、保存提示
│   │   └── content.css           # 占位（浮层样式在 closed shadow DOM 内）
│   ├── popup/popup.html/.css/.js # 工具栏弹窗：密码 / 笔记 / 设置 三 tab + 子页（详情、编辑、生成器、体检、回收站、设置）
│   ├── options/options.html/.js  # 设置页（WebDAV 配置、本地导入、同步/锁定）
│   └── icons/                    # 16/32/48/128 图标
├── test/
│   ├── fields.mjs                # 字段识别测试（移植 Android 端用例）
│   ├── update.mjs                # 更新检查测试（版本比较、Release 附件解析、mock GitHub API）
│   ├── vault-ops.mjs             # 条目规则纯函数测试（types/audit/pwgen/markdown/interop）
│   ├── kdbx-roundtrip.mjs        # KDBX 双向交叉验证（pykeepass 独立读回）
│   ├── webdav.mjs                # WebDAV 客户端测试（mock 服务器）
│   ├── service-worker.mjs        # SW 端到端测试（mock chrome + 真实 offscreen + mock WebDAV）
│   └── browser-e2e.mjs           # Edge headless 真实扩展实测
└── dist/                         # 构建产物（加载已解压扩展时选这个目录）
```

仓库根目录的 `tools/update-browser-ext.ps1` 是 Windows 一键更新脚本（下载最新扩展 zip 并覆盖固定扩展目录）。

## 加载、调试与运行方式

```bash
cd browser-ext
npm install          # 首次安装依赖（kdbxweb / hash-wasm / esbuild / jsdom）
npm run build        # 生成 dist/
```

1. 打开 Chrome / Edge 的 `chrome://extensions`（Edge 为 `edge://extensions`），开启「开发者模式」。
2. 点「加载已解压的扩展程序」，选择 `browser-ext/dist` 目录。
3. 点工具栏的 PassVault 图标 → 「设置」：
   - 填写 WebDAV 地址（仅 https，本机 `localhost` / `127.0.0.1` 可用 http）、账号、密码、同步目录（默认 `passvault`），先「测试连接」再「保存配置」。
   - 或直接选择本地 `.kdbx` / `.pvault` 文件 + 文件密码「导入并解锁」。
4. 回到弹窗输入主密码解锁；打开任意登录页，聚焦输入框即可看到浮层候选或自动填充。
5. 调试：`chrome://extensions` 里点扩展的「Service Worker」链接打开后台控制台；内容脚本在页面 DevTools 的 Sources → Content scripts 里；offscreen 文档可在 `chrome://inspect` 或扩展页面的「检查视图」里看到。

开发时可用 `npm run watch` 监听 `src/` 改动自动重建，然后在扩展页点刷新按钮。

## 更新扩展（不新建扩展 / 检查更新）

未打包（「加载已解压的扩展程序」）的扩展浏览器**不会自动升级**——只有从 Chrome 网上应用店 / Edge 加载项商店安装，或通过企业策略安装的扩展才会由浏览器自动更新。为了让手动更新不丢配置，扩展做了两件事：

- **固定扩展 ID**：`src/manifest.json` 里写了 `key`（RSA 公钥，私钥不在仓库里），扩展 ID 恒为 `ohepbpdjokaepbigedianeoagfmalmej`，与解压目录无关。无论把新版解压到原目录覆盖，还是解压到新目录再加载，Edge/Chrome 都认作同一个扩展，`chrome.storage.local` 里的 WebDAV 配置、本地缓存、同步基线都会保留（重新加载会清空 `chrome.storage.session`，需要再输一次主密码解锁）。
- **检查更新**：service worker 在安装/启动时以及每 12 小时（`chrome.alarms`，`pv-update-check`）请求 GitHub Releases，找出 `PassVault-BrowserExt-v*.zip` 里版本号最大的一个与当前 `manifest.version` 比较；有新版本时 popup 顶部显示「发现新版本 vX.Y.Z」+「下载新版」按钮，设置页「版本与更新」里有「检查更新」按钮和下载链接。检查失败（断网 / API 限流）静默忽略，不覆盖上次结果，不影响使用。

更新步骤（任选其一）：

1. **手动**：下载最新 `PassVault-BrowserExt-v*.zip` → 解压覆盖到扩展加载目录（建议固定一个目录，例如 `%USERPROFILE%\PassVault-Extension`，不要每次换新文件夹）→ 打开 `edge://extensions`（或 `chrome://extensions`）点 PassVault 的「重新加载」。
2. **脚本（Windows）**：

   ```powershell
   powershell -ExecutionPolicy Bypass -File tools\update-browser-ext.ps1
   ```

   脚本会查最新 Release、下载扩展 zip、清空并解压覆盖到 `%USERPROFILE%\PassVault-Extension`（可用 `-Dir` 指定其他目录，`-Zip` 用本地 zip 离线更新），然后提示去扩展页点「重新加载」。首次使用脚本时把扩展加载目录设成同一个目录即可。

> 首次从旧版（1.9.1 等非本项目的扩展）切换过来时扩展 ID 会变，需要删除旧扩展条目并重新加载一次、重新填一次 WebDAV 配置；之后所有更新都用同一 ID，不会再新建扩展。

## 测试

```bash
npm test             # 字段识别 + KDBX 交叉验证 + WebDAV + 边界探索 + service worker 端到端
npm run test:e2e     # Edge headless 加载真实扩展实测（需要本机 Edge 与 Python）
npm run test:auto    # 自动化入口：自动构建 dist，依次跑全部单测 + e2e，汇总并写 JSON 报告
```

`test/auto-test.mjs` 参数：`--rounds N` 多轮重复、`--only fields,browser-e2e` 只跑指定套件、`--skip-e2e` 跳过浏览器实测、`--retry N` 失败套件重试次数（默认 1，区分偶发失败）、`--report 文件` 报告路径（默认 `test/tmp/auto-test-report.json`）。失败时输出 ❌ 行与尾部日志，退出码非 0。

- `test/edge-cases.mjs`：纯函数模块的边界 / 安全探索测试（Markdown 注入转义、密码生成器极端长度与字符集、CSV / Bitwarden JSON 特殊字符往返与畸形输入、域名匹配边界、安全体检规则、PVLT 损坏密文、300 组固定种子随机输入 fuzz）。
- `test/kdbx-roundtrip.mjs` 需要 `pykeepass`（`pip install pykeepass`）做独立第三方读回。
- `test/webdav.mjs`、`test/service-worker.mjs`、`test/browser-e2e.mjs` 使用仓库里的 `tools/dav_mock_server.py` 作为本地 WebDAV 服务器。
- `test/browser-e2e.mjs` 覆盖：扩展加载、扩展 ID 由 `manifest.key` 固定（复制到不同目录加载 ID 不变）、options 配置与测试连接/版本显示、popup 解锁与重开保持解锁、popup 新版本提示、登录页自动填充、浮层候选、OTP 字段 TOTP 显示、注册表单新密码强度提示与生成强密码、提交新密码后跨页面保存提示、保存到 WebDAV 并校验 KDBX 更新与密码历史、popup 三 tab（密码分类/新建条目/详情掩码/生成器/安全体检、笔记分类/新建笔记/Markdown 渲染、带图片笔记详情显示 KDBX 二进制图片、设置页版本/在线网站图标开关/关于）。

## 与 Android 端的数据兼容

- 同步文件为标准 KDBX4（Argon2d + AES-256），条目字段与 `PV_*` customData 约定与 Android 端 `KdbxVault.kt` 一致：
  - 标准字段：`Title` / `UserName` / `Password`（受保护）/ `URL` / `Notes` / `otp`（受保护的 `otpauth://` URI）
  - 元数据：`PV_Id` / `PV_Type` / `PV_Favorite` / `PV_CreatedAt` / `PV_UpdatedAt` / `PV_Data` / `PV_Deleted` 等写入 KDBX 4.1 条目 CustomData
  - 分组：根组 `passvault` / `密码` / `笔记` / `其他` / `回收站`
- 保存登录只按精确 origin + 同账号匹配已有条目（与 Android 端 `BrowserLogin.decide` 一致），子域、`www` 与裸域视为不同站点；同 origin 同账号多条时拒绝自动覆盖。
- 密码修改会写入 `fields.history`（`a: "修改密码"`，保留旧密码，最多 20 条），与 Android 端历史格式一致。
- 扩展重新编码上传时会从远端 KDBX 原样保留各条目的二进制（笔记图片 `pvimg-*`、附件 `pvatt-*` 的 `entry.binaries`），不会抹掉 Android 端写入的图片/附件；WebDAV 请求带 `cache: no-store`，不会读到浏览器缓存的旧 KDBX。

## 安全说明与已知限制

- 主密码只保存在 `chrome.storage.session`（浏览器会话内存），关闭浏览器或点「锁定」即清除；本地缓存是加密后的 KDBX 字节（`chrome.storage.local`）。
- WebDAV 应用密码用主密码（PVLT：PBKDF2-HMAC-SHA256 310000 次 + AES-256-GCM）加密后存为 `pvConfig.davPassEnc`，`chrome.storage.local` 里不存明文；解锁后明文只放 `chrome.storage.session`（内存），锁定即清除。未解锁时保存的新密码先暂存在 `storage.session`，解锁后用主密码加密落盘；旧版明文配置在解锁时自动迁移为密文。
- 浮层与保存提示使用 closed shadow DOM，页面脚本无法读取其中的 DOM；但填充后的值会进入页面输入框，这是任何填充类扩展的固有边界。
- 弹窗「复制密码 / TOTP」等复制后会调度 30 秒后自动清空剪贴板（`clipboardRead` + `clipboardWrite`）：后台 alarm 到期先尝试 offscreen 清空（多数浏览器里 offscreen 不是聚焦文档写不了剪贴板，会保留待清除记录），popup 仍打开时 30 秒定时清，或在下次打开 popup / 点「锁定」时校验剪贴板内容仍是复制的那段文本后清空（内容已被替换则不动）。
- 详情页点「显示」查看密码/敏感字段后，明文 30 秒自动隐藏回掩码。
- 保存提示在提交登录表单时触发；若登录失败用户点「不保存」即可。跨页面跳转的待保存信息暂存在 `chrome.storage.session`，10 分钟过期。
- 图标为脚本生成的简易锁形图标，可在 `src/icons/` 替换为正式设计稿。
