# PassVault 保险库文件格式

## WebDAV 与本机备份

- WebDAV 的默认同步路径为 `/passvault/passvault.kdbx`，目录可在设置中修改。文件使用标准 KDBX4，由同步库密码加密。PassVault 元数据（`PV_Id`/`PV_Type`/`PV_Data` 等）通过 KDBX 4.1 的条目 CustomData 写入，不占用自定义字段；读取时兼容旧版写在字符串字段的数据。
- 本机缓存和 `.pvault` 导出文件使用下文的 PVLT 格式，由本机主密码加密。远端尚未建立 KDBX 时，Android 仍可读取旧版 `vault.bin` 以迁移数据。

## PVLT 二进制结构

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

Android 使用 `javax.crypto` 提供的 `PBKDF2WithHmacSHA256` 和 `AES/GCM/NoPadding`。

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
- `updatedAt`：条目级时间戳（epoch 毫秒），没有合并基线时按它取新
- `deleted: true`：墓碑标记，参与同样的合并规则；删除与编辑冲突时编辑优先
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
**UI 分组约定**：「密码」页只显示 `password` 类型；「笔记」页显示 panel / vps / domain / cert / note / custom。

## Bitwarden 导入约定（Android 端）

Android 端「Bitwarden 登录拉取」把 Bitwarden / Vaultwarden 条目解密后按以下约定写入保险库，之后照常经 WebDAV 同步：

- `fields["bwId"]`：记录 Bitwarden 条目 id。重复拉取按它增量更新（内容一致跳过、变化就地更新），不会重复建条
- 本地已有同标题+账号+密码的登录（或同标题+同正文的笔记）且还没有 `bwId` 时，拉取会认领本地那一条而不是新建；和带 `bwId` 的条目内容相同的本地无主条目会在拉取时合并收起（进回收站）
- 推送：本地新增且无 `bwId` 的 `password` → Login、`note` → SecureNote（正文、收藏、自定义字段），在保存时（已登录 Bitwarden）或点主页 ⟳ 时经 POST /api/ciphers 推送，成功后写回 `bwId`
- 删除 / 恢复：本地删除带 `bwId` 的条目时会调 DELETE /api/ciphers/{id} 把 Bitwarden 上的同一条目移入其回收站（成功后在该条目上写 `bwDeleted=1`）；从回收站恢复这类条目时调 PUT /api/ciphers/{id}/restore 并清掉 `bwDeleted`。失败会保留待同步状态，下次同步重试
- 修改：本地编辑带 `bwId` 的 `password` / `note`（含切换收藏）会在条目上写 `bwDirty=<时间戳>`，随后 PUT /api/ciphers/{id}（请求体同新建）推回 Bitwarden，成功后清掉 `bwDirty`；推送期间又改过则保留标记下一轮再推。`bwDirty` / `bwDeleted` 属于本地记账字段，不参与内容比较
- 类型映射：Login → `password`；SecureNote → `note`（`content` = 解密后的备注）；Card / Identity → `custom`（用 `entries`）
- Bitwarden 自定义字段 → `entries`（Hidden 字段 `secret=true`；Boolean 字段存 `"true"`/`"false"`）。其他条目类型也可以在 `entries` 中保留从 Bitwarden 导入的自定义字段
- Bitwarden 文件夹名 → 条目 `tags`（单标签）
- 组织共享条目（organizationId 非空）与回收站条目跳过不导入；Bitwarden 侧的删除不会传播（已拉取的副本保留）
- 仅支持 PBKDF2 KDF 账户（kdf=0；官方 KdfType：0=PBKDF2_SHA256、1=Argon2id，Argon2id 暂不支持并在 prelogin 阶段明确拒绝）
- Bitwarden 协议实现对齐官方 Rust SDK：主密钥 PBKDF2(主密码, 邮箱小写, iterations, 256bit)；登录哈希 PBKDF2(主密钥, 主密码, 1 轮)；拉伸 HKDF-Expand-SHA256（仅 expand，info="enc"/"mac" 各 32B）；cipherstring type 2 为 AES-256-CBC + HMAC-SHA256（MAC 覆盖 iv‖ct），兼容旧式 type 0/1

## 合并与同步策略

1. 拉取远端 `passvault.kdbx` 并用同步库密码解密。确认 KDBX 尚未建立时，再检查旧版 `vault.bin`
2. 以上次成功同步后的条目指纹（`sync_base.json`）为基线做三方合并：只有一边改过的，采用改过的那边；两边都改过同一条目时保留 `updatedAt` 较新的一份，并给另一份生成带 `conflictOf` 标记的「冲突副本」条目；删除与编辑冲突时编辑优先。没有基线（首次同步、导入文件）时退回按 `updatedAt` 取新
3. 合并结果写入本地缓存；与远端不同才上传。上传先把正式文件 COPY 成 `passvault.kdbx.bak`，再 PUT 到临时文件并 MOVE 覆盖，最后回读校验文件头，失败则回滚。条件写入优先用强 ETag（`If-Match`），缺失时用 `If-Unmodified-Since`；遇到 412 自动重新拉取、合并后重试，最多 2 次。MOVE 之前用 PROPFIND 再核对一次正式文件的 ETag / Last-Modified（取自 multistatus 响应体），和下载时不一致就放弃本次替换，按 412 处理。MOVE 没成功时（405/501 表示不支持，123 云盘这类直接回 500）回退为直接条件 PUT 覆盖正式文件
4. 编辑保存：更新条目 `updatedAt` → 重新加密 → 写本地缓存 → 若开启自动同步则去抖推送（推送前先执行一次合并流程）

> 导入文件（KDBX / Bitwarden JSON / CSV / .pvault）不是同步对端，不使用同步基线：按 `updatedAt` 取新，旧备份只补回本地缺少的条目。

> 说明：这是“个人单用户”粒度的最终一致同步。冲突内容会保留为「冲突副本」而不会静默丢失，但两边都改过的条目需要用户自行对照整理。

## 安全边界

- 主密码在解锁后保存在内存中。启用生物识别时，应用使用 Android Keystore 加密保存解锁所需的数据
- 应用私有目录中的 `vault.bin` 缓存保存 PVLT 密文
- WebDAV 登录密码和同步库密码使用 Android Keystore 加密保存
