# PassVault · 密码保险库

一个**自托管**的密码与资料保险库：Web 端 + Android 端（APK），通过你自己的 **WebDAV 网盘加密同步**。

专门用来记那些散落各处的敏感信息：

- **密码页**：网站账号密码，支持 **2FA 动态验证码（TOTP）**——列表和详情实时显示 6 位码 + 倒计时，一键复制
- **笔记页**：记录 VPS（IP/SSH/密钥/到期）、宝塔 / 1Panel 面板、域名、证书、自由笔记与自定义键值对；＋ 号默认新建「笔记」
- **生成器页**：随机密码生成（长度 / 字符集 / 去混淆）
- **通行密钥（Passkey）**：Android 14+ 可作为系统通行密钥提供方（Credential Manager），支持创建与登录，私钥随保险库同步
- 两端统一为**底部导航栏**布局（密码 / 笔记 / 生成器 / 设置）

> 数据加密后存放在**你自己**的 WebDAV 网盘（坚果云 / Alist / Nextcloud / InfiniCloud…），本项目没有服务器、没有账号体系，主密码不经过任何第三方。

## 界面预览

| 密码页（分类 + 索引） | 动态密码 | 详情弹层 |
|---|---|---|
| ![密码页](screenshots/password.png) | ![动态密码](screenshots/totp.png) | ![详情弹层](screenshots/detail.png) |

| 笔记编辑器 | 设置（二级菜单） |
|---|---|
| ![笔记编辑器](screenshots/note-editor.png) | ![设置](screenshots/settings.png) |

## 下载安装（Android）

最新 APK 在 [GitHub Releases](https://github.com/ciyy9484-ship-it/PassVault/releases) 页签下载（release 构建，debug 签名可直接安装）。

安装：下载后点开安装（需允许「安装未知应用」），或 `adb install PassVault-vX.Y.Z.apk`。每次发版推送 `vX.Y.Z` tag，由 GitHub Actions 自动构建并挂到 Release。

## 浏览器插件（Chrome / Edge）

`extension/` 是 Manifest V3 浏览器插件，复用 Web 端同一套加密 / TOTP / WebDAV 逻辑：
解锁保险库、搜索与复制密码、TOTP 倒计时、按当前网站匹配并一键填充。

安装：`chrome://extensions` → 开启「开发者模式」→「加载已解压的扩展程序」→ 选 `extension/` 目录。详细说明见 [extension/README.md](extension/README.md)。

## 目录结构

```
passvault/
├── web/index.html          # Web 端（单文件，零依赖，任意静态托管可用）
├── extension/              # Chrome / Edge Manifest V3 浏览器插件（复用 Web 端逻辑）
├── android/                # Android 端（Kotlin + Compose + miuix）
├── docs/vault-format.md    # 两端共用的加密格式与同步规范
├── tools/                  # 本地测试用：WebDAV 模拟服务器 / 跨端解密模拟脚本
└── .github/workflows/      # GitHub Actions 自动构建 APK
```

## 加密方案

- **Android 端 WebDAV 同步文件：标准 KDBX4（KeePass 兼容）**——`passvault.kdbx`，Argon2d + AES-256，KeePass / Monica / Strongbox / KeePassium 可直接打开（已用独立实现 kdbxweb 实测互解）。字段映射：Title/UserName/Password/URL/Notes/TOTP 标准字段 + PV_Id/PV_Type/PV_Favorite/PV_Data 保留字段；旧 `vault.bin` 首次同步自动迁移为 KDBX（旧文件保留作备份）
- 本机缓存与 Web 端仍用 `PBKDF2-HMAC-SHA256`（310000 次）+ `AES-256-GCM` 的自有格式（详细规范见 [docs/vault-format.md](docs/vault-format.md)）；Web 端 KDBX 同步在后续版本跟进
- **多格式导入导出（Android）**：KDBX / Bitwarden JSON / Bitwarden CSV（兼容 Chrome、Edge 导出）/ .pvault，导入自动识别格式

## Web 端使用

### 部署

`web/index.html` 是**零构建、零依赖的单文件**，三种用法：

1. **直接双击打开**（file:// 协议也支持 WebCrypto），仅本地使用时够用；
2. **放到宝塔面板**：网站 → 添加站点（纯静态）→ 把 `index.html` 传到站点根目录 → 访问 `http(s)://你的域名/index.html`；
3. 任何静态托管（GitHub Pages / Nginx / Alist 的本地挂载目录等）。

> 建议用方式 2 并且**走 HTTPS**，这样浏览器剪贴板 API 才可用（不支持时会自动降级）。

### 配置 WebDAV 同步

1. 解锁后进 **设置** 标签页；
2. 填写服务器地址、账号、密码（如坚果云请用「应用密码」）、目录名；
3. 点「测试连接」→「立即同步」；开启「自动同步」后每次修改会自动推送。

常用服务地址示例：

| 服务 | 服务器地址 |
|---|---|
| 坚果云 | `https://dav.jianguoyun.com/dav/` |
| Alist | `http(s)://你的Alist地址/dav/` |
| Nextcloud | `http(s)://域名/remote.php/dav/files/用户名/` |
| InfiniCloud | `https://dav.infinitidespace.cloud/` |

### 浏览器 CORS 说明（重要）

浏览器出于安全限制，跨域访问 WebDAV 需要服务器返回 CORS 头。若「测试连接」失败且控制台报 CORS：

- **最简单**：把 `index.html` 部署到与 WebDAV **同域名**下（如宝塔站点 + Alist 反代到同一域名不同路径）；
- 或给 WebDAV 路径加响应头（宝塔 Nginx 配置示例）：
  ```nginx
  location /dav/ {
      add_header Access-Control-Allow-Origin * always;
      add_header Access-Control-Allow-Methods 'GET, PUT, PROPFIND, MKCOL, OPTIONS' always;
      add_header Access-Control-Allow-Headers 'Authorization, Content-Type, Depth, Accept' always;
      proxy_pass http://127.0.0.1:5244/dav/;
  }
  ```
- 坚果云 / Alist 等部分服务本身已放开 CORS，直接用即可。

## Android 端（APK）

UI 使用 [miuix](https://github.com/miuix-kotlin-multiplatform/miuix)（Compose Multiplatform 小米 HyperOS 风格组件库），数据层与 Web 端完全同构。

### 方式一：GitHub Actions 云端构建（推荐，本机零环境）

1. 本仓库已带 workflow：推上 main 后自动构建；也可在 Actions 页手动 Run workflow；
2. 完成后在 Artifacts 下载 `PassVault-APK.zip`，得到 `app-release.apk`（debug 签名，可直接安装）。

### 方式二：本机构建

需要 JDK 17+ 和 Android SDK（platform 36 / build-tools 36），并把路径写进 `android/local.properties`：

```bash
cd android
gradle assembleRelease          # 或用 Android Studio 打开 android/ 目录
# 产物: app/build/outputs/apk/release/app-release.apk
```

### 功能说明

- 主密码解锁，可选 **生物识别（指纹/人脸）快速解锁**（密钥经 Android Keystore 加密保管）
- **底部导航栏**：密码 / 笔记 / 生成器 / 设置 四个标签
- **Bitwarden 登录拉取**：填官方云端或自建 Vaultwarden 地址 + 邮箱 + 主密码（可选 2FA 验证码），把 Bitwarden 条目解密后增量并入保险库（Login→密码、SecureNote→笔记、Card/Identity→自定义；文件夹名变标签；按条目 id 增量更新，可重复执行）。登录后保存会话（Keystore 包裹），之后可免主密码「重新拉取」；主密码永不落盘。仅支持 PBKDF2 KDF 账户（Argon2id 暂不支持）。登录交互照抄 Monica：主密码登录 → 服务器要求两步验证 → 自动弹验证码对话框 → 一键发码
- **密码页**：顶部「全部 / 2FA」分类，2FA 视图一键平铺所有动态验证码；条目图标自动按网址抓取网站 favicon（Bitwarden 图标服务器 → Google S2 → DuckDuckGo 三级回退，磁盘缓存）
- **笔记页**：双列瀑布流卡片（图标 + 字段预览 + 日期/收藏角标）、分类筛选 / 只看收藏 / 排序；笔记编辑页支持 **Markdown 编辑/预览**（列表、任务、粗体、斜体、删除线、代码、分隔线、链接）与 **正文内嵌图片**（📷 按钮插图，图片随 KDBX 附件同步）
- **TOTP 2FA**：密码与面板条目可绑定两步验证密钥，实时显示验证码
- **主页 ⟳ 一键双拉**：同时执行 WebDAV 同步与 Bitwarden 增量拉取
- WebDAV 账号密码用 **Android Keystore** 加密保存，不落明文
- 自动同步：修改后 1.5 秒自动推送（推送前先拉取合并，避免覆盖）
- 自动锁定：无操作 1/5/10/30 分钟后锁定
- **多格式导入导出**：KDBX（KeePass 通用）/ Bitwarden JSON / Bitwarden CSV（兼容 Chrome、Edge）/ .pvault，导入自动识别

## 常见问题

**忘记主密码怎么办？**
无法找回。加密是真实的：没有主密码就等于没有数据。请把主密码记在只有你知道的地方。

**两台设备同时改会冲突吗？**
同步按「条目级 updatedAt 新者胜」自动合并，常规使用不会丢数据；极短时间内的并发编辑以最后写入为准。

**改了主密码之后？**
新密码会随同步传播；其他设备下次同步会提示「WebDAV 上的文件主密码与本机不一致」，输入新主密码重新解锁即可。Android 端需重新开启生物识别。

**Web 端在浏览器里存了什么？**
只存加密后的保险库字节（localStorage）和 WebDAV 配置；主密码默认只在内存，勾选「本会话记住」也只进 sessionStorage（关标签页即清）。

## 本地开发 / 测试

```bash
# 起一个 WebDAV 模拟服务（PUT/GET/MKCOL/PROPFIND）
python -I tools/dav_mock_server.py 8322

# 起一个静态服务器跑 Web 端
python -m http.server 8321 --directory web

# 用 Node 模拟「另一台设备」拉取 → 解密 → 改动 → 上传，验证跨端兼容与合并
node tools/simulate_other_device.mjs http://127.0.0.1:8322/dav/passvault/vault.bin 主密码 "来自另一台设备的笔记"

# 起一个 Bitwarden 模拟服务（prelogin / token / sync，测试账号 test@example.com / pv-test-1234）
node tools/bw_mock_server.mjs 8331
# 或打印 Bitwarden 加密测试向量（单元测试用，密钥固定可复现）
node tools/bw_mock_server.mjs --vectors

# 跑 Android 单元测试（BwCrypto 向量对拍 + Bitwarden 拉取全流程，无需设备）
gradle -p android :app:testDebugUnitTest
```

## 技术栈（尽量不造轮子）

| 部分 | 用了什么 |
|---|---|
| Android UI | [miuix](https://github.com/miuix-kotlin-multiplatform/miuix) 0.8.8 + Compose Multiplatform 1.10.3 |
| Android 网络 | OkHttp 4.12 |
| Android 序列化 | kotlinx-serialization-json |
| 生物识别 | androidx.biometric + Android Keystore |
| Web 端 | 原生 WebCrypto / fetch / 单文件 HTML，零 npm 依赖 |
