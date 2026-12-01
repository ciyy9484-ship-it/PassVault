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

Web 端改了之后，重新拆一次这三个文件即可（CSS 末尾的「Chrome 扩展弹窗」段落要保留）。

## 权限说明

| 权限 | 用途 |
|---|---|
| `storage` | 保存 WebDAV 配置等设置 |
| `activeTab` / `tabs` | 读取当前标签域名，找匹配的条目 |
| `scripting` | 只在你点「填充」时注入 `content.js` |
| `clipboardWrite` | 复制密码 / 验证码 |
| `<all_urls>` | WebDAV 请求不受站点 CORS 限制；填充需要访问当前页面 |

## 安全说明

- 保险库密文存在扩展自己的 `localStorage` 里，主密码只在内存/会话中，不写盘
- 私钥数据不会发给任何第三方；WebDAV 只连你配置的地址
- 银行、支付等页面可能禁止脚本注入，填充会失败——手动复制更安全

## 版本

与 Android 端同步：v1.7.1
