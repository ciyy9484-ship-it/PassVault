# PassVault · 密码保险库

一款 Android 密码与资料保险库，支持通过自托管 **WebDAV 网盘加密同步**。

专门用来记那些散落各处的敏感信息：

- **密码页**：网站账号密码，支持 **2FA 动态验证码（TOTP）**——列表和详情实时显示 6 位码 + 倒计时，一键复制
- **笔记页**：记录 VPS（IP/SSH/密钥/到期）、宝塔 / 1Panel 面板、域名、证书、自由笔记与自定义键值对；＋ 号默认新建「笔记」
- **密码生成器**：底部弹层，可调长度与字符集；在编辑页一键「复制并填入」
- **安全加固**：禁截图/录屏、剪贴板 45 秒自动清除、笔记图片与附件加密落盘、WebDAV 强制 HTTPS（仅本机回环可用 http）
- **底部导航栏**包含密码、笔记和设置，密码生成器位于密码页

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

## 浏览器扩展（Chrome / Edge）

浏览器扩展（Manifest V3）与 Android 端共用同一份 `passvault.kdbx`，支持网页账号密码 / TOTP 填充与登录后保存提示。安装包在 [GitHub Releases](https://github.com/ciyy9484-ship-it/PassVault/releases) 页签下载（`PassVault-BrowserExt-vX.Y.Z.zip`，与 APK 一起挂在每个 Release 下）。

安装：解压 zip 到任意目录，打开 `chrome://extensions`（Edge 为 `edge://extensions`）→ 开启「开发者模式」→「加载已解压的扩展程序」→ 选择解压后包含 `manifest.json` 的目录。详细说明见 [`browser-ext/README.md`](browser-ext/README.md)。

## 目录结构

```
passvault/
├── android/                # Android 客户端（Kotlin + Compose + miuix）
├── browser-ext/            # 浏览器扩展（Manifest V3，Chrome / Edge）
├── releases/               # 发布产物（APK / 浏览器扩展 zip）
├── docs/vault-format.md    # 本机备份格式与 WebDAV 同步约定
├── tools/                  # 本地测试用：WebDAV 模拟服务器 / 跨端解密模拟脚本
└── .github/workflows/      # GitHub Actions 自动构建 APK
```

## 加密方案

- **Android 端 WebDAV 同步文件为标准 KDBX4（KeePass 兼容）**。文件名为 `passvault.kdbx`，加密使用 Argon2d + AES-256（已用独立实现 kdbxweb 实测互解）。条目使用 `Title`、`UserName`、`Password`、`URL`、`Notes` 等 KDBX 字段和 `PV_Id`、`PV_Type`、`PV_Favorite`、`PV_Data` 等保留字段。标准 TOTP 写入 KeePassXC 识别的受保护 `otp` 字段，同时保留旧版 PassVault 读取的 `TOTP` 字段。回收站由 KDBX 的分组 UUID 标识。旧 `vault.bin` 首次同步时迁移为 KDBX，原文件保留作备份。
- 本机缓存和 `.pvault` 备份使用 `PBKDF2-HMAC-SHA256`（310000 次）和 `AES-256-GCM` 加密。[备份格式与同步约定](docs/vault-format.md)
- **多格式导入导出（Android）**：KDBX / Bitwarden JSON / Bitwarden CSV（兼容 Chrome、Edge 导出）/ .pvault，导入自动识别格式

## 配置 WebDAV 同步

1. 解锁后打开「设置 → 同步与自动锁定」。
2. 填写服务器地址、账号、应用密码和目录。多台设备共用一份 KDBX 时，填写相同的「同步库密码」。
3. 点「测试连接」和「立即同步」。开启自动同步后，修改会自动同步。

常用服务地址示例：

| 服务 | 服务器地址 |
|---|---|
| 坚果云 | `https://dav.jianguoyun.com/dav/` |
| Alist | `http(s)://你的Alist地址/dav/` |
| Nextcloud | `http(s)://域名/remote.php/dav/files/用户名/` |
| InfiniCloud | `https://dav.infinitidespace.cloud/` |

## Android 端（APK）

UI 使用 Compose Multiplatform 和 miuix（小米 HyperOS 风格组件库）。[miuix 项目](https://github.com/miuix-kotlin-multiplatform/miuix)

### 方式一：GitHub Actions 云端构建（推荐，本机零环境）

1. 本仓库已带 workflow：推上 main 后自动构建；也可在 Actions 页手动 Run workflow；
2. 完成后在 Artifacts 下载 `PassVault-APK.zip`，得到 `app-release.apk`（debug 签名，可直接安装）。

### 方式二：本机构建

需要 JDK 21（miuix 0.8.8 的类文件是 Java 21 字节码，单测在宿主 JVM 上会加载主题类）和 Android SDK（platform 36 / build-tools 36），并把路径写进 `android/local.properties`：

```bash
cd android
gradle assembleRelease          # 或用 Android Studio 打开 android/ 目录
# 产物: app/build/outputs/apk/release/app-release.apk
```

### 功能说明

- 主密码解锁，可选 **生物识别（指纹/人脸）快速解锁**（密钥经 Android Keystore 加密保管）
- **底部导航栏**：密码、笔记和设置。密码生成器位于密码页
- **Bitwarden 登录拉取**：填官方云端或自建 Vaultwarden 地址 + 邮箱 + 主密码（可选 2FA 验证码），把 Bitwarden 条目解密后增量并入保险库（Login→密码、SecureNote→笔记、Card/Identity→自定义；文件夹名变标签；按条目 id 增量更新，可重复执行）。登录后保存会话（Keystore 包裹），之后可免主密码「重新拉取」；主密码永不落盘。仅支持 PBKDF2 KDF 账户（kdf=0；Argon2id 账户会在登录前明确提示暂不支持）。登录交互照抄 Monica：主密码登录 → 服务器要求两步验证 → 自动弹验证码对话框 → 一键发码
- **密码页**：顶部「全部 / 2FA」分类，2FA 视图一键平铺所有动态验证码；条目图标可按网址抓取网站 favicon（Bitwarden 图标服务器 → Google S2 → DuckDuckGo 三级回退，磁盘缓存）。默认关闭，在设置里开启「在线网站图标」后才会向第三方图标服务查询域名
- **笔记页**：双列瀑布流卡片支持长按拖动排序，也可按时间或标题排序。笔记编辑器支持 Markdown 预览和正文内嵌图片，图片随 KDBX 附件同步
- **TOTP 2FA**：密码与面板条目可绑定两步验证密钥，实时显示验证码
- **主页 ⟳ 一键双拉**：先 WebDAV 合并同步，再（有会话时）拉取 Bitwarden 增量，最后把本地还没有 `bwId` 的密码推到 Bitwarden
- WebDAV 账号密码用 **Android Keystore** 加密保存，不落明文
- 自动同步：修改后 1.5 秒自动推送（推送前先拉取合并，并用 ETag 条件写入避免并发覆盖）
- 自动锁定：无操作或退到后台超过 1/5/10/30 分钟后锁定（不再只是保存设置）
- **系统自动填充**：在 Android 中把自动填充服务设为 PassVault 后，浏览器和应用登录页的键盘候选栏可一键填入账号和密码（Android 8.0+；候选栏内联建议需 Android 11+）。「设置 → 安全 → 自动填充」里还可开启「网页登录后提示保存」和「密码变更时提示更新」（默认关闭）：登录后弹出系统提示，经 PassVault 核对页确认才会新增或更新密码，更新时原密码保留在密码修改记录中。Brave 等 Chromium 系浏览器需在其「自动填充服务」设置中选择「使用其他自动填充服务」并重启；Firefox 可直接使用，但它自带的保存密码提示仍会出现，两者互不影响
- **锁屏「从 WebDAV 恢复」**：新设备填 WebDAV 配置和同步库密码，即可拉取远端保险库并设置本机主密码
- **多格式导入导出**：KDBX（KeePass 通用）/ Bitwarden JSON / Bitwarden CSV（兼容 Chrome、Edge）/ .pvault，导入自动识别。导入按修改时间取新：旧备份只补回本地缺少的条目，不会把较新的条目改回旧版本

## 常见问题

**忘记主密码怎么办？**
无法找回。加密是真实的：没有主密码就等于没有数据。请把主密码记在只有你知道的地方。

**两台设备同时改会冲突吗？**
同步以上次成功同步时的内容为基线做三方合并，只有一边改过就采用改过的那边。两边都改了同一条目时保留较新的一份，并给另一份生成带「冲突副本」后缀的条目，不会静默丢数据；删除与编辑冲突时编辑优先。并发编辑的内容需要你自己对照冲突副本整理。

**改了主密码之后？**
主密码只加密本机缓存，改动只影响这台设备；WebDAV 上的 KDBX 由「同步库密码」加密，不受影响。改完后需要重新开启生物识别。

**手机 root / 解锁引导后，开启生物识别提示「无法创建生物识别密钥」？**
v1.7.19 起会自动降级为兼容模式：密钥仍由 Android Keystore 保管，但不再绑定生物识别，指纹 / 人脸只作为打开保险库的界面门禁，设置页会标注「兼容模式」。设备只是没录入指纹时，会提示先去系统设置录入。完整原因写在设置 → 日志里。

**按 ⟳ 会不会把密码盖掉？**

⟳ 先做 WebDAV 同步，再做 Bitwarden：WebDAV 以上次同步成功时的内容为基线做三方合并（只有一边改过就采用那边，两边都改同一条会保留较新的一份并生成「冲突副本」，编辑优先于删除）；Bitwarden 按条目的最后修改时间与服务器 `revisionDate` 比较，本地更晚就保留本地并记一条历史。已知的边界：

- 同一台设备上，同步进行中又在编辑页改了同一条：最后保存的版本生效（编辑器本身是后写覆盖）。
- 123 云盘这类拿不到 ETag 的服务器，两台设备几乎同时在几秒内上传时仍可能互相覆盖；现在上传前会按内容复核并把窗口缩到最小，但要彻底避免请换支持 ETag + COPY/MOVE 的 WebDAV。
- 本地对已同步条目的修改不会回写到 Bitwarden（只推送新条目），所以 Bitwarden 里可能一直是旧值；本地版本不会被它盖掉。

**导入旧备份会把新数据覆盖掉吗？**
不会。导入文件不是同步对端，合并时不使用同步基线，按条目修改时间取新。

**浏览器登录后没有出现 PassVault 的保存提示？**
需要同时满足：Android 系统设置里的自动填充服务是 PassVault；PassVault「设置 → 安全 → 自动填充」中打开了「网页登录后提示保存」（更新已有条目还需打开「密码变更时提示更新」）；浏览器在可信名单内，且把表单交给了系统自动填充。Brave 等 Chromium 系浏览器默认用自己的密码管理，要在它的「设置 → 自动填充和密码 → 自动填充服务」中改选「使用其他自动填充服务」并重启浏览器。只接受 HTTPS 站点（本机调试地址除外）；同一网站已有该账号时只提示更新，不会重复新增。Firefox 还会弹它自己的「要保存密码吗」，与 PassVault 的提示互不影响，不需要的话在 Firefox「设置 → 密码」里把「保存密码」改为「永不保存」。

## 本地开发 / 测试

```bash
# 起一个 WebDAV 模拟服务（MKCOL/GET/PUT/DELETE/COPY/MOVE/PROPFIND，带强 ETag 与条件写入）
python -I tools/dav_mock_server.py 8322
# 模拟不支持 COPY / MOVE 的服务器，测试回退到直接 PUT 的路径
DAV_NO_MOVE=1 python -I tools/dav_mock_server.py 8322
# 模拟 123 云盘这类对 COPY / MOVE 都回 500 的服务器
DAV_COPY_STATUS=500 DAV_MOVE_STATUS=500 python -I tools/dav_mock_server.py 8322
# 模拟下载跳 CDN、拿不到 ETag / Last-Modified 的服务器（测试「替换前按内容复核」）
DAV_NO_VALIDATORS=1 python -I tools/dav_mock_server.py 8322

# 模拟旧版 PVLT 同步库中的数据改动，供迁移测试
node tools/simulate_other_device.mjs http://127.0.0.1:8322/dav/passvault/vault.bin 主密码 "来自另一台设备的笔记"

# 起一个 Bitwarden 模拟服务（prelogin / token / sync，测试账号 test@example.com / pv-test-1234）
node tools/bw_mock_server.mjs 8331
# 或打印 Bitwarden 加密测试向量（单元测试用，密钥固定可复现）
node tools/bw_mock_server.mjs --vectors

# 跑 Android 单元测试（BwCrypto 向量对拍 + Bitwarden 拉取全流程，无需设备）
gradle -p android :app:testDebugUnitTest

# 重新生成某个版本的 Release 正文（安装包链接 + 该版本在 RELEASE_NOTES.md 里的说明）
python -I tools/release_body.py v1.7.17 > release-body.md
```

## 发布与签名

版本号规则：只改了哪一端就只升哪一端的版本号，没改的那端不升。

- 只改浏览器扩展：升 `browser-ext/src/manifest.json` 的 `version`，推 `ext-vX.Y.Z` tag → CI 只构建扩展 zip 并发布 Release（附件 `PassVault-BrowserExt-vX.Y.Z.zip`，不出 APK）。
- Android 有改动：升 `android/app/build.gradle.kts` 的 `versionCode` / `versionName`，推 `vX.Y.Z` tag → CI 构建 APK + 当前扩展 zip 一起发布。


Release 页的 APK 用固定的发布密钥签名，新版可以直接覆盖安装。证书 SHA-256：

```
a071dacd4d539424a4e8302c33220c6048e96d4291d2fa2bf508a051ae36c049
```

密钥库保存在仓库 Secrets 里，两个工作流构建时读取，出包后核对证书指纹，对不上就直接失败：

| Secret | 内容 |
| --- | --- |
| `PV_KEYSTORE_BASE64` | 密钥库文件的 Base64 |
| `PV_KEYSTORE_PASSWORD` | 密钥库密码 |
| `PV_KEY_ALIAS` | 密钥别名 |
| `PV_KEY_PASSWORD` | 密钥密码 |

密钥库原件由仓库所有者离线保管。丢了它，之后的版本只能换签名，所有设备都要卸载重装。轮换密钥时同步修改两个工作流里的 `RELEASE_SIGNER_SHA256`。

v1.7.16 及更早的版本每次发布用的都是临时生成的 debug 密钥，彼此不同，升到 v1.7.17 之后的版本需要卸载重装一次。

本机构建 release 包时，没有配置密钥就退回 debug 签名，只能自测，不能覆盖安装正式包。要用发布密钥签名，通过环境变量或 `~/.gradle/gradle.properties` 提供同名参数（`PV_KEYSTORE_FILE` / `PV_KEYSTORE_PASSWORD` / `PV_KEY_ALIAS` / `PV_KEY_PASSWORD`）；只配一部分会直接报错。

## 技术栈（尽量不造轮子）

| 部分 | 用了什么 |
|---|---|
| Android UI | [miuix](https://github.com/miuix-kotlin-multiplatform/miuix) 0.8.8 + Compose Multiplatform 1.10.3 |
| Android 网络 | OkHttp 4.12 |
| Android 序列化 | kotlinx-serialization-json |
| 生物识别 | androidx.biometric + Android Keystore |
