# PassVault 浏览器插件（Chrome / Edge，Manifest V3）

把 PassVault 的 Web 端装进浏览器：点工具栏图标就能解锁保险库、复制密码、看 TOTP，并在当前网站一键填充。

## 安装

1. 打开 `chrome://extensions`（Edge 是 `edge://extensions`）
2. 开启右上角「开发者模式」
3. 点「加载已解压的扩展程序」，选择本目录（`extension/`）
4. 工具栏固定 PassVault 图标，点开即可用

不需要联网安装依赖，插件是纯静态文件。

## 使用

- **首次**：输入主密码。可以
  - 用本机加密缓存（与 Web 端同一浏览器配置），或
  - 在设置里填 WebDAV 地址 / 账号 / 密码，直接从网盘拉取（与 Android 端同一个 `passvault.kdbx` 或 `.pvault` 文件，格式完全一致）
- **密码页**：搜索、分类、点条目看详情并编辑（✏️）、复制用户名/密码，TOTP 自动倒计时
- **内联填充菜单**：点到账号 / 密码输入框时，输入框右端出现蓝色 🔐 图标、下方弹出该站点的凭据列表，点一条直接填充（对齐 Bitwarden 的 inline menu，Shadow DOM 注入，不影响页面样式）；保险库锁定时菜单里给「解锁 PassVault」入口
- **当前网站**：插件弹窗里也会显示与当前标签域名匹配的条目
- **登录捕获**：在网页上提交登录表单后，插件角标会出现数字；点开插件会看到「待保存的登录信息」，确认后才写入保险库（可保存、可忽略；同站点同账号会问你是否更新密码）
- **设置**：WebDAV 同步、主题、自动锁定等（与 Web 端一致）

## 与 Web 端的关系

`popup.html` / `style.css` / `app.js` 由 `web/index.html` 拆出，**逻辑完全复用**：同一套 `docs/vault-format.md` 加密格式（PBKDF2-HMAC-SHA256 310000 + AES-256-GCM）、同一套 TOTP、同一套 WebDAV 同步。`extension.js` / `content.js` 是插件特有的「当前网站匹配 + 填充」层。

Web 端改了之后，重新拆一次这三个文件即可。**两处扩展专属补丁要保留**：`style.css` 末尾的「Chrome 扩展弹窗」段落；`app.js` 的 `loadCfg()` 里 `rememberSess` 默认为 `false`（Web 端默认是 `true`）。另外 `popup.html` 的 `<head>` 里要有 `<link rel="stylesheet" href="style.css">`。

## 页面脚本没反应？

弹窗顶部有状态条：

- `✅ 页面脚本已连接`：内容脚本正常，点输入框应出现 🔐 和填充菜单
- `⚠ 页面脚本未运行`：下面会显示具体原因，并提供「重试」按钮；如果是站点访问权限被限制，到 `edge://extensions` → PassVault → 详情 → 「站点访问权限」改成「在所有网站上」

## 权限说明

| 权限 | 用途 |
|---|---|
| `storage` | 保存 WebDAV 配置等设置 |
| `activeTab` / `tabs` | 读取当前标签域名，找匹配的条目 |
| `content_scripts`（http/https） | 登录捕获要监听页面表单提交，所以在所有 http(s) 页面常驻一个只读脚本；它不读页面其它内容 |
| `scripting` | 点「填充」时把凭据写进页面 |
| `clipboardWrite` | 复制密码 / 验证码 |
| `<all_urls>` | WebDAV 请求不受站点 CORS 限制；填充需要访问当前页面 |

## v1.8.0：按 Bitwarden 结构重写填充层

弹窗保留原 Google 风格 UI；运行时结构改成 Bitwarden 浏览器插件的模式：

- 内容脚本 `content/autofill.js` 在 `document_start` 全站注入（`all_frames: true`）
- 填充菜单不再用 Shadow DOM，而是 `web_accessible_resources` 里的独立扩展页面 `overlay/menu.html`，以 iframe 形式贴在输入框旁边
- overlay 页面直接向后台 Service Worker 要凭据，选中后通过 `postMessage` 让内容脚本填值
- 后台作为数据中枢：解密保险库、去重、登录捕获、角标；内容脚本只做页面探测和 DOM 填值
- v1.8.1：如果 Edge 拦截扩展 iframe，1.4 秒内收不到菜单的 `pv-ready`，自动降级为内容脚本内的 Shadow DOM 菜单；页面加 `?pvFallback=1` 可强制走降级路径用于诊断

保留 PassVault 自己的 KDBX/WebDAV 格式——Bitwarden 的云端 API / 组织 / 文件夹同步不适用于本项目。

## 安全说明（按威胁模型说清楚）

**网页 / 其他扩展读不到你的保险库。** 扩展页面跑在 `chrome-extension://<固定ID>` 这个独立源里，网站 JS 和内容脚本都碰不到它的 `localStorage` 和保险库内存；manifest 里没有 `externally_connectable`、`web_accessible_resources`，没有对网页开放的消息入口。内容脚本只在两种时机动数据：你点「填充」时收到那一条条目的账号密码；你提交登录表单时把这一组账号密码交给后台待保存队列——页面始终拿不到整个保险库。

**本机层面要注意的点：**

- 保险库缓存是**密文**（PBKDF2-HMAC-SHA256 310000 + AES-256-GCM），拿到浏览器配置目录也没有主密码就解不开
- **WebDAV 密码也用主密码加密后保存**（`passwordEnc`），解锁时才解密到内存，锁定即清空；老版本的明文配置会在下次解锁时自动迁移
- **解锁后到浏览器关闭前免输主密码**：会话密码存在 `chrome.storage.session`（内存，进程退出即清空），关掉插件弹窗不会掉登录态；关浏览器/手动锁定/自动锁定才需要重输。可在设置里关掉这个选项
- 登录捕获的**待保存记录是临时明文**：存在扩展的 `chrome.storage.local`，最多 1 小时，保存或忽略后立即删除。它只在你提交登录表单时写入，后台不会自动加进保险库
- 背景脚本只接受**本扩展内容脚本、顶层 http(s) 页面**发来的捕获消息；扩展页面伪造的消息会被拒绝
- 剪贴板复制是浏览器行为，粘贴到哪由你决定；银行/支付页常禁止脚本注入，填充失败就手动复制

简单说：网站读不到保险库；本机的明文残留只剩「待保存队列」这一处，且有 1 小时上限，你点保存/忽略就没了。

## 版本

插件 v1.8.1（保险库格式与 Android 端 v1.7.1 完全一致）
