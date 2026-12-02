# PassVault v1.7.11

## KDBX 兼容性

- 标准 TOTP 写入 KeePassXC 识别的受保护 `otp` 字段，同时兼容旧版 PassVault 的 `TOTP` 字段与 Steam 令牌。
- 同步采用 KDBX 的修改和移动时间。外部修改验证码、移除新格式的验证码，或将条目和子组移入回收站后，Android 能合并这些变化。
- 回收站按 KDBX 记录的分组 UUID 识别。回收站可以改名，普通同名分组里的条目仍按各自的删除标记处理。

## 验证

- 70 项 Android 单元测试通过，其中 13 项为 KDBX 相关用例。
- 在 MuMu 与独立 KDBX 实现 kdbxweb 之间，使用合成数据和本地 WebDAV 验证双向同步。
