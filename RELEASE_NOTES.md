# PassVault v1.5.0

## 新功能
- **Steam 令牌**：动态密码支持 Steam Guard（steam:// 密钥 / issuer=Steam 的 otpauth 码自动识别），列表与详情显示 5 位字母码，点击复制
- **改动历史**：详情弹层新增「改动历史」——创建/编辑（含修改了哪些字段）/收藏/删除/Bitwarden 拉取 全部留痕，随 KDBX 同步

## 修复
- 无（本轮为功能版本）

## 路线图说明：通行密钥（Passkey）
- 存储型通行密钥条目（RP/用户名/凭据 ID/私钥备份）规划中
- 真正作为系统凭据提供者（Bitwarden 同款浏览器/应用内登录体验）需要 Android 14+ Credential Manager 的 CredentialProviderService 集成 + CTAP2 协议实现，为独立大版本立项
