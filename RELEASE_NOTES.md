# PassVault v1.7.2

## 修复

- **WebDAV 设置闪退**：点「测试连接」时 `App.toast` 在 IO 线程直接调用 Toast，Android 抛
  `NullPointerException: Can't toast on a thread that has not called Looper.prepare()` 导致闪退。
  Toast 现在统一切回主线程；测试连接的 UI 状态也改回主线程更新。
- **WebDAV 输入框**加 `heightIn(min = 48.dp)`，避免键盘弹出/空间不足时被压成 0 高度触发
  miuix TextField 绘制崩溃。

## 验证

- MuMu（Android 15）实测：进入 设置 → 同步与自动锁定 → 输入 WebDAV 地址/账号/密码 → 点「测试连接」，
  不再闪退，结果以 Toast 正常提示。
- 123pan WebDAV（https://webdav.123pan.cn/webdav）端点连通性验证：PROPFIND 207 / MKCOL 201。
