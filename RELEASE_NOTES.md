# PassVault v1.4.4

## 新功能
- 密码页照账号本子重做：左侧分类栏（动态密码/全部账号/我的收藏/自定义标签）+ 右侧扁平列表 + A-Z 字母索引条
- 点条目弹出底部详情层（不再整页跳转），动态密码绿色大字点击即复制
- 2FA 支持扫码获取密钥（CameraX + ZXing 本地解码）
- 笔记编辑器照 Monica 放大：大标题 + 正文区 + 标签底部；支持附件（文件/图片/文档，随 KDBX 同步）与正文内嵌图片
- 密码生成器并入密码页顶部（可折叠），底部导航精简为 密码/笔记/设置
- 多格式导入导出：KDBX（KeePass 兼容）/ Bitwarden JSON / CSV / .pvault，导入自动识别

## 修复
- 删除/收藏延迟：原地修改数据后列表即时刷新（dataVersion 驱动）
- 笔记编辑器闪退：键盘弹出时正文框被压成负高度导致 miuix TextField 绘制崩溃
- KDBX 删除跨设备传播：删除条目进回收站组带标记，不再复活
- Bitwarden 登录：请求指纹对齐 Monica/Keyguard，2FA 邮箱验证码流程可用

## 说明
- WebDAV 同步文件为标准 KDBX4（KeePass 兼容），旧 vault.bin 自动迁移
- 仅支持 PBKDF2 KDF 的 Bitwarden 账户（Argon2id 暂不支持）
