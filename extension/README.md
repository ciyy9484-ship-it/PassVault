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
- **密码页**：搜索、分类、点条目复制用户名/密码，TOTP 自动倒计时
- **当前网站**：插件顶部会显示与当前标签域名匹配的条目，点「填充」写进页面的用户名/密码框
- **设置**：WebDAV 同步、主题、自动锁定等（与 Web 端一致）

## 与 Web 端的关系

`popup.html` / `style.css` / `app.js` 由 `web/index.html` 拆出，**逻辑完全复用**：同一套 `docs/vault-format.md` 加密格式（PBKDF2-HMAC-SHA256 310000 + AES-256-GCM）、同一套 TOTP、同一套 WebDAV 同步。`extension.js` / `content.js` 是插件特有的「当前网站匹配 + 填充」层。

Web 端改了之后，重新拆一次这三个文件即可。**两处扩展专属补丁要保留**：`style.css` 末尾的「Chrome 扩展弹窗」段落；`app.js` 的 `loadCfg()` 里 `rememberSess` 默认为 `false`（Web 端默认是 `true`）。另外 `popup.html` 的 `<head>` 里要有 `<link rel="stylesheet" href="style.css">`。

## 权限说明

| 权限 | 用途 |
|---|---|
| `storage` | 保存 WebDAV 配置等设置 |
| `activeTab` / `tabs` | 读取当前标签域名，找匹配的条目 |
| `scripting` | 只在你点「填充」时注入 `content.js` |
| `clipboardWrite` | 复制密码 / 验证码 |
| `<all_urls>` | WebDAV 请求不受站点 CORS 限制；填充需要访问当前页面 |

## 安全说明（按威胁模型说清楚）

**网页 / 其他扩展读不到你的保险库。** 扩展页面跑在 `chrome-extension://<固定ID>` 这个独立源里，网站 JS 和内容脚本都碰不到它的 `localStorage`；manifest 里没有 `externally_connectable`、`web_accessible_resources`，也没有常驻后台监听外部消息。填充脚本只在你点「填充」时才注入，而且只收到那一条条目的账号密码——页面拿不到整个保险库。

**本机层面要注意的点：**

- 保险库缓存是**密文**（PBKDF2-HMAC-SHA256 310000 + AES-256-GCM），拿到浏览器配置目录也没有主密码就解不开
- 主密码默认**不**写进 `sessionStorage`；只有你手动勾「本次会话记住」才会存（扩展版已改默认，Web 端仍是默认记住）
- **WebDAV 账号密码目前以明文存在扩展配置里**（同样只有这个扩展源能读）。如果你电脑会被别人用、或者用共享浏览器配置，建议别在插件里保存 WebDAV 密码；这一项后续会改成用主密码加密
- 剪贴板复制是浏览器行为，粘贴到哪由你决定；银行/支付页常禁止脚本注入，填充失败就手动复制

简单说：防网站偷读是够的；防「能操作你电脑的人」还不够，主要是 WebDAV 密码那一项。

## 版本

与 Android 端同步：v1.7.1
