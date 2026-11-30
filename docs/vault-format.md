# PassVault 保险库文件格式（Web 端 / Android 端通用规范）

两端共用同一个 WebDAV 文件实现同步，本文是两端的兼容契约。任何一端修改必须遵循本规范。

## 文件名

WebDAV 上的默认路径：`/passvault/vault.bin`（可在两端各自配置目录）。
导出文件扩展名：`.pvault`，内容与 `vault.bin` 完全一致。

## 二进制结构（加密层）

```
偏移  长度   字段
0     4      魔数 "PVLT"（0x50 0x56 0x4C 0x54）
4     1      格式版本，当前为 0x01
5     16     PBKDF2 盐（随机生成，每次保存时重新生成）
21    4      PBKDF2 迭代次数，u32 大端（默认 310000）
25    12     AES-GCM nonce（随机生成，每次保存时重新生成）
37    N      AES-256-GCM 密文（末尾含 16 字节 GCM tag）
```

- 主密码 → 密钥：`PBKDF2-HMAC-SHA256(主密码, salt, iterations, 256bit)`
- 加密：`AES-256-GCM`，密钥长度 256，tag 长度 128，无 AAD
- 明文：UTF-8 编码的 JSON
- 解密失败（tag 校验不过）即视为“主密码错误或文件损坏”

两端的兼容实现：
- Web 端：WebCrypto `crypto.subtle`（PBKDF2 / AES-GCM 原生支持）
- Android 端：`javax.crypto` 的 `PBKDF2WithHmacSHA256` + `AES/GCM/NoPadding`

## 明文 JSON 结构

```json
{
  "app": "passvault",
  "format": 1,
  "rev": 12,
  "updatedAt": 1735560000000,
  "items": [
    {
      "id": "uuid-v4",
      "type": "password | panel | vps | domain | cert | note | custom",
      "title": "显示名称",
      "favorite": false,
      "tags": ["标签"],
      "deleted": false,
      "createdAt": 1735560000000,
      "updatedAt": 1735560000000,
      "fields": { "键": "值", "...": "..." },
      "entries": [ { "key": "k", "value": "v", "secret": false } ]
    }
  ]
}
```

- `rev`：全局修订号，每次产生数据变更 +1（取本地与远端较大值），目前仅用于展示
- `updatedAt`：条目级时间戳（epoch 毫秒），是合并的依据
- `deleted: true`：墓碑标记，同步合并时按 `updatedAt` 判定胜负，墓碑也遵守同一规则
- `fields`：各类型的字段映射（字符串 → 字符串）；`entries` 仅 `custom` 类型使用

## 条目类型与字段约定

| type | fields 键 |
|------|-----------|
| `password` | `username` `password` `totpSecret`（2FA 密钥，Base32，可选） `url` `notes` |
| `panel` | `url` `username` `password` `totpSecret`（可选） `notes`（宝塔 / 1Panel 等面板） |
| `vps` | `host` `port` `username` `password` `key`（SSH 私钥） `provider` `expiresAt`（YYYY-MM-DD） `notes` |
| `domain` | `domain` `registrar` `expiresAt`（YYYY-MM-DD） `dnsProvider` `notes` |
| `cert` | `domain` `issuer` `expiresAt`（YYYY-MM-DD） `notes` |
| `note` | `content` |
| `custom` | 无固定字段，使用 `entries` |

未知 `type` 按原文展示并按 `custom` 处理；未知字段一律保留不丢弃（前向兼容）。

**TOTP 约定**：RFC 6238，HMAC-SHA1，周期 30s，6 位数字；`totpSecret` 为 Base32 编码（RFC 4648，无空格）。
**UI 分组约定**（两端一致）：「密码」页只显示 `password` 类型；「笔记」页显示 panel / vps / domain / cert / note / custom。

## Bitwarden 导入约定（Android 端）

Android 端「Bitwarden 登录拉取」把 Bitwarden / Vaultwarden 条目解密后按以下约定写入保险库，之后照常经 WebDAV 同步：

- `fields["bwId"]`：记录 Bitwarden 条目 id。重复拉取按它增量更新（内容一致跳过、变化就地更新），不会重复建条
- 类型映射：Login → `password`；SecureNote → `note`（`content` = 解密后的备注）；Card / Identity → `custom`（用 `entries`）
- Bitwarden 自定义字段 → `entries`（Hidden 字段 `secret=true`；Boolean 字段存 `"true"`/`"false"`）。注意：`entries` 规范上仅 `custom` 类型使用，其他类型写入 `entries` 属于前向兼容扩展——Web 端当前不展示这些字段（数据保留不丢），Android 详情页会展示
- Bitwarden 文件夹名 → 条目 `tags`（单标签）
- 组织共享条目（organizationId 非空）与回收站条目跳过不导入；Bitwarden 侧的删除不会传播（已拉取的副本保留）
- 仅支持 PBKDF2 KDF 账户（kdf=0/1）；Argon2id 暂不支持
- Bitwarden 协议实现对齐官方 Rust SDK：主密钥 PBKDF2(主密码, 邮箱小写, iterations, 256bit)；登录哈希 PBKDF2(主密钥, 主密码, 1 轮)；拉伸 HKDF-Expand-SHA256（仅 expand，info="enc"/"mac" 各 32B）；cipherstring type 2 为 AES-256-CBC + HMAC-SHA256（MAC 覆盖 iv‖ct），兼容旧式 type 0/1

## 合并与同步策略

1. 拉取远端 `vault.bin` → 用主密码解密
2. 本地与远端按 `id` 合并：同一 `id` 取 `updatedAt` 较大的一方；只有一方存在的直接纳入
3. 合并结果同时写入本地缓存与远端（若合并结果与远端不同才 PUT，避免无谓写入）
4. 编辑保存：更新条目 `updatedAt` → 重新加密 → 写本地缓存 → 若开启自动同步则去抖推送（推送前先执行一次合并流程）

> 说明：这是“个人单用户”粒度的最终一致同步，两台设备在极短时间内同时保存可能互相覆盖增量，
> 常规使用（改完等自动同步完成再关页面）不会丢数据。导入文件与修改主密码同样走合并流程。

## 安全边界

- 主密码只存在于内存（Web 端可选“本会话记住”，用 sessionStorage，关标签页即清除；Android 端可选用生物识别 + Android Keystore 包裹密钥）
- 本地缓存（Web 端 localStorage / Android filesDir）保存的都是加密后的 `vault.bin` 字节，不存明文
- Web 端 WebDAV 账号密码保存在浏览器 localStorage（base64 混淆，非强加密），Android 端用 Android Keystore 加密保存
