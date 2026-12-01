# PassVault v1.7.0

## 新功能：通行密钥（Passkey）

PassVault 现在可以作为 Android 14+ 的**系统通行密钥提供方**（Credential Manager `CredentialProviderService`）：

- **创建**：支持通行密钥的应用注册时，系统弹窗里会出现「PassVault」，确认后把私钥存进保险库
- **登录**：使用通行密钥登录时，系统选择器列出保险库里匹配的条目（账号名 / 站点 / 最近使用时间）
- **未解锁**：系统选择器里显示「解锁 PassVault」动作，解锁后重试即可
- 设置 → 通行密钥：打开系统提供方设置、查看/删除已保存条目、**端到端自检**（创建 → 断言 → 本地验签）

## 技术实现

- ES256（P-256）密钥对 + 自实现极简 CBOR（COSE_Key / authenticatorData / attestationObject，`fmt=none`）
- clientDataJSON 采用 Android 原生应用约定：`origin = android:apk-key-hash:<base64url(sha256(签名证书))>`，附 `androidPackageName`
- authenticatorData 置 UP/AT/BE/BS 标志位，`userVerification=required` 时补 UV
- 通行密钥作为 `type=passkey` 的条目存进保险库，随 KDBX 同步（单独放「通行密钥」分组），私钥始终在加密保险库里
- 签名在本机完成，服务只做「条目 + PendingIntent」，真正操作在确认 Activity 里完成

## 验证

- 单元测试 **40/40 通过**（新增 9 个：COSE 往返、authData 布局、断言验签、CBOR 边界、PKCS8 往返等）
- MuMu（Android 15 / API 35）实测完整链路：
  - 系统选择器 → 创建条目 → PassVault 确认页 → 创建成功
  - 再次请求 → 选择条目 → 确认 → **签名验证通过、userHandle 一致**

## 已知限制

- 需要 Android 14+，且必须在系统设置里把 PassVault 设为通行密钥提供方
- 部分 AOSP 系统（如模拟器）不在「首选服务」列表里显示第三方通行密钥提供方，可用 adb 指定：
  `adb shell settings put secure credential_service com.passvault.app/com.passvault.app.passkey.PasskeyProviderService`
- 暂不支持跨设备条件创建（conditional create）与内嵌生物识别流程
