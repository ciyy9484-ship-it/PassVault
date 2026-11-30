# PassVault v1.5.1

## 修复
- 改动历史的字段清单在标题等场景下漏记（diff 时机在字段写入之后）——已修正为修改前计算

## 改进
- Steam 令牌兼容 Steam maFile 的 Base64 密钥（与 Monica 实现对齐， steam:// Base32 与 maFile Base64 双支持）
- 对照开源实现复核：Steam 码算法与 Monica 的 SteamTotp 逐位一致（同字母表/HMAC-SHA1/位移取模）
