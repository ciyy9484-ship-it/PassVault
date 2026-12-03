# PassVault v1.7.13

## KDBX 导出整洁度

- PassVault 元数据（`PV_Id`/`PV_Type`/`PV_Data` 等）改用 KDBX 4.1 的条目 CustomData 存储，不再写进自定义字段。导出到 KeePassXC、Monica 等其他应用后，「自定义字段」里不会再出现多余的 `PV_*` 条目。
- 读取端向下兼容：旧版 PassVault 写在字符串字段里的 `PV_*` 元数据仍能正常导入，重新同步后自动迁移到 CustomData。
- 标准字段保持不变：Title / UserName / Password / URL / Notes / TOTP / otp（otp 为 KeePass 生态通行的验证码字段，予以保留）。

## 验证

- 76 项 Android 单元测试通过，新增「元数据进 CustomData 且字段干净」与「旧版字符串字段兼容」两项。
- 用独立实现 kdbxweb 2.1.1 打开导出文件复核：KDBX 4.1，条目字段仅剩标准字段，`PV_*` 全部位于 CustomData。

# PassVault v1.7.12

## 笔记附件与插图

- 编辑笔记时新加的附件和插图先作为草稿暂存：放弃编辑只删除本次新增的文件，原有条目的媒体不受影响。
- 保存后只清理不再被任何未删除笔记引用的媒体，并且在新缓存写盘成功之后才删除，写盘失败不会留下悬空引用。

## 会话与同步

- 锁定会立即使当前会话失效：在途的解锁、同步、导入结果不会再写回内存或本机缓存。
- 缓存写入统一经过数据代次和会话代次双重校验，旧快照无法覆盖新缓存。

## 兼容与导入

- 安全笔记的自定义字段在导出 Bitwarden JSON 时保留。
- 批量推送到 Bitwarden 中途失败时，已成功的条目会记录 `bwId` 并提示部分成功。
- 解析 PVLT 本机缓存前校验 PBKDF2 迭代数与盐长度，损坏的头部按格式错误处理。

## 验证

- 74 项 Android 单元测试通过，新增 3 项笔记媒体草稿用例和 1 项安全笔记字段往返用例。
- `:app:assembleRelease` 与 main 分支 CI 构建通过。本版未做真机回归。

# PassVault v1.7.11

## KDBX 兼容性

- 标准 TOTP 写入 KeePassXC 识别的受保护 `otp` 字段，同时兼容旧版 PassVault 的 `TOTP` 字段与 Steam 令牌。
- 同步采用 KDBX 的修改和移动时间。外部修改验证码、移除新格式的验证码，或将条目和子组移入回收站后，Android 能合并这些变化。
- 回收站按 KDBX 记录的分组 UUID 识别。回收站可以改名，普通同名分组里的条目仍按各自的删除标记处理。

## 验证

- 70 项 Android 单元测试通过，其中 13 项为 KDBX 相关用例。
- 在 MuMu 与独立 KDBX 实现 kdbxweb 之间，使用合成数据和本地 WebDAV 验证双向同步。
