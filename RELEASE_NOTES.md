# PassVault v1.7.1

## 改进：通行密钥对齐 Monica / WebAuthn 规范

- **浏览器中介流**：系统给了 `clientDataHash` 时，直接用它签名，返回的 `clientDataJSON` 不再塞 `androidPackageName` / `crossOrigin`——修复 Microsoft 等站点「密钥登录失败」的验签不匹配问题
- **origin 解析链**：请求 JSON 的 `origin` → 特权浏览器 origin（Google 浏览器签名白名单）→ 调用方签名证书 `android:apk-key-hash` → `https://rpId` 兜底
- **clientDataJSON 补齐 `crossOrigin:false`**（原生 App 流），符合 WebAuthn L2
- 新增 6 个单元测试，单测总数 46/46 通过

## 验证

- MuMu（Android 15 / API 35）端到端自检：创建 → 断言 → 签名验证 → userHandle 一致，全链路通过
- 对照 Monica-Pass/Monica 的 `passkey` 模块实现逐项核对（origin 解析、clientDataHash、crossOrigin）

## 说明

- 仍需 Android 14+ 且启用 PassVault 为通行密钥提供方；AOSP 模拟器的启用方式见设置页提示
- 暂不支持硬件安全密钥（CTAP2）、PRF 扩展、RS256
