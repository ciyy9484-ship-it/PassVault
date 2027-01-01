package com.passvault.app.bitwarden

import com.passvault.app.data.FieldEntry
import com.passvault.app.data.VaultItem
import java.util.UUID

/**
 * Bitwarden 拉取编排：登录 → /api/sync → 解密 → 映射为 PassVault 条目。
 *
 * 映射约定（与 docs/vault-format.md 的 Bitwarden 扩展一致）：
 * - Login → password；SecureNote → note（content=notes）；Card / Identity → custom（entries）
 * - Bitwarden 自定义字段 → entries（Hidden 字段勾「密」）；文件夹名 → 标签
 * - fields["bwId"] 记录 Bitwarden 条目 id，重复拉取时据此增量更新，不重复建条
 */
object BwImport {

    open class BwImportException(message: String) : Exception(message)

    /**
     * 把 64B 用户密钥拆成 enc/mac 两份 32B 临时副本；回调结束（含异常）后清零副本。
     * copyOfRange 出来的明文密钥副本在 GC 前会驻留堆，用 fill(0) 及时擦掉。
     */
    internal inline fun <T> withUserKeyParts(userKey: ByteArray, block: (ByteArray, ByteArray) -> T): T {
        val enc = userKey.copyOfRange(0, 32)
        val mac = userKey.copyOfRange(32, 64)
        try {
            return block(enc, mac)
        } finally {
            enc.fill(0)
            mac.fill(0)
        }
    }

    /**
     * prelogin 返回的 KDF 类型必须是我们支持的 PBKDF2（官方 KdfType：0=PBKDF2_SHA256，
     * 1=Argon2id）。任何非 0 值都在派生密钥之前拒绝，不能落到默认分支算出错误密钥再报
     * 「邮箱或主密码错误」误导用户。
     */
    fun requirePbkdf2(kdf: Int) {
        if (kdf != 0) {
            throw BwImportException(
                "该账户使用 Argon2id KDF（kdf=$kdf），暂不支持；请到 Bitwarden「设置 → 安全 → 密钥」把 KDF 算法改为 PBKDF2 后重试",
            )
        }
    }

    data class BwPullResult(
        val mapped: List<VaultItem>,
        val skippedOrg: Int,
        val skippedTrash: Int,
        val skippedErr: Int,
        val userKey: ByteArray?,      // 登录路径返回（64B），供保存会话
        val refreshToken: String?,    // 登录路径返回
        val revisions: Map<String, Long> = emptyMap(), // cipherId → 服务端 revisionDate（毫秒）
    )

    /** 首次登录并拉取（需要主密码，可选 2FA 验证码） */
    fun loginPull(server: String, email: String, password: String, totp: String?, deviceId: String): BwPullResult {
        val client = BwClient(server)
        val pre = client.prelogin(email)
        requirePbkdf2(pre.kdf)
        if (pre.kdfIterations < 1000 || pre.kdfIterations > 10_000_000) {
            throw BwImportException("KDF 迭代数异常：${pre.kdfIterations}")
        }
        val masterKey = BwCrypto.deriveMasterKey(password, email, pre.kdfIterations, pre.kdf)
        try {
            val hash = BwCrypto.masterPasswordHash(masterKey, password, pre.kdf)
            val (token, refresh) = client.tokenPassword(email, hash, deviceId, totp)
            val sync = client.sync(token)
            val userKey = unwrapUserKey(sync.profile.key, masterKey)
            return mapSync(sync, userKey, refresh)
        } finally {
            masterKey.fill(0)
        }
    }

    /** 触发向账户邮箱发送两步验证码（供无验证器 App 的用户走邮箱验证） */
    fun requestEmailCode(server: String, email: String, password: String, deviceId: String) {
        val client = BwClient(server)
        val pre = client.prelogin(email)
        requirePbkdf2(pre.kdf)
        val masterKey = BwCrypto.deriveMasterKey(password, email, pre.kdfIterations, pre.kdf)
        try {
            val hash = BwCrypto.masterPasswordHash(masterKey, password, pre.kdf)
            client.requestEmailTwoFactorCode(email, hash, deviceId)
        } finally {
            masterKey.fill(0)
        }
    }
    /** 用已保存的用户密钥 + refresh_token 重新拉取（免主密码） */
    fun refreshPull(server: String, deviceId: String, userKey: ByteArray, refreshToken: String): BwPullResult {
        if (userKey.size != 64) throw BwImportException("本地会话数据失效，请重新登录")
        val client = BwClient(server)
        val (token, newRefresh) = client.tokenRefresh(refreshToken, deviceId)
        val sync = client.sync(token)
        return mapSync(sync, userKey, newRefresh ?: refreshToken)
    }

    // ---------- 推送新条目到 Bitwarden ----------

    data class PushResult(val pushedIds: Map<String, String>, val newRefresh: String?)
    class PartialPushException(
        val result: PushResult,
        cause: Exception,
    ) : BwImportException("已推送 ${result.pushedIds.size} 条，后续条目失败：${cause.message}") {
        init { initCause(cause) }
    }

    /**
     * 把本地无 bwId 的密码 / 笔记条目推送到 Bitwarden（POST /api/ciphers）。
     * 返回 itemId -> 服务端 cipherId 映射与新的 refreshToken。
     */
    fun pushNew(
        server: String,
        deviceId: String,
        userKey: ByteArray,
        refreshToken: String,
        items: List<VaultItem>,
    ): PushResult {
        if (userKey.size != 64) throw BwImportException("本地会话数据失效，请重新登录")
        val client = BwClient(server)
        val (token, newRefresh) = client.tokenRefresh(refreshToken, deviceId)
        return withUserKeyParts(userKey) { enc, mac ->
            val ids = mutableMapOf<String, String>()
            for (item in items) {
                try {
                    val body = buildCipherJson(item, enc, mac)
                    val resp = client.createCipher(token, body)
                    val cipherId = bwJson.decodeFromString(
                    kotlinx.serialization.json.JsonObject.serializer(), resp
                )["id"]?.let { (it as kotlinx.serialization.json.JsonPrimitive).content }
                    ?: throw BwImportException("服务端响应缺少条目 id")
                    ids[item.id] = cipherId
                } catch (e: Exception) {
                    throw PartialPushException(PushResult(ids.toMap(), newRefresh), e)
                }
            }
            PushResult(ids, newRefresh)
        }
    }

    /** 批量删除的结果：成功的 cipherId、失败的 cipherId → 原因、新的 refreshToken */
    data class DeleteResult(
        val deletedIds: Set<String>,
        val failed: Map<String, String> = emptyMap(),
        val newRefresh: String? = null,
    )

    /**
     * 把本地已删除的条目移入 Bitwarden 回收站（DELETE /api/ciphers/{id}）。
     * 单条失败不影响其它条目；失败原因返回给调用方（下次同步可重试）。
     */
    fun deleteCiphers(server: String, deviceId: String, refreshToken: String, cipherIds: List<String>): DeleteResult {
        val client = BwClient(server)
        val (token, newRefresh) = client.tokenRefresh(refreshToken, deviceId)
        val done = mutableSetOf<String>()
        val failed = mutableMapOf<String, String>()
        for (id in cipherIds) {
            try {
                client.deleteCipher(token, id)
                done += id
            } catch (e: Exception) {
                failed[id] = e.message ?: e.javaClass.simpleName
            }
        }
        return DeleteResult(done, failed, newRefresh)
    }

    /** 批量恢复的结果：成功恢复的 cipherId、失败的 cipherId → 原因 */
    data class RestoreResult(
        val restoredIds: Set<String>,
        val failed: Map<String, String> = emptyMap(),
        val newRefresh: String? = null,
    )

    /** 把本地从回收站恢复的条目在 Bitwarden 侧也恢复出来（PUT /api/ciphers/{id}/restore） */
    fun restoreCiphers(server: String, deviceId: String, refreshToken: String, cipherIds: List<String>): RestoreResult {
        val client = BwClient(server)
        val (token, newRefresh) = client.tokenRefresh(refreshToken, deviceId)
        val done = mutableSetOf<String>()
        val failed = mutableMapOf<String, String>()
        for (id in cipherIds) {
            try {
                client.restoreCipher(token, id)
                done += id
            } catch (e: Exception) {
                failed[id] = e.message ?: e.javaClass.simpleName
            }
        }
        return RestoreResult(done, failed, newRefresh)
    }

    /** 批量更新的结果：成功更新的 cipherId、失败的 cipherId → 原因 */
    data class UpdateResult(
        val updatedIds: Set<String>,
        val failed: Map<String, String> = emptyMap(),
        val newRefresh: String? = null,
    )

    /**
     * 把本地修改过的条目推回 Bitwarden（PUT /api/ciphers/{id}）。
     * 请求体与新建相同（[buildCipherJson]，登录 → Login，笔记 → SecureNote），逐条更新，单条失败不影响其它。
     */
    fun updateCiphers(server: String, deviceId: String, userKey: ByteArray, refreshToken: String, items: List<VaultItem>): UpdateResult {
        if (userKey.size != 64) throw BwImportException("本地会话数据失效，请重新登录")
        val client = BwClient(server)
        val (token, newRefresh) = client.tokenRefresh(refreshToken, deviceId)
        return withUserKeyParts(userKey) { enc, mac ->
            val done = mutableSetOf<String>()
            val failed = mutableMapOf<String, String>()
            for (item in items) {
                val id = item.fields["bwId"] ?: continue
                try {
                    client.updateCipher(token, id, buildCipherJson(item, enc, mac))
                    done += id
                } catch (e: Exception) {
                    failed[id] = e.message ?: e.javaClass.simpleName
                }
            }
            UpdateResult(done, failed, newRefresh)
        }
    }

    /**
     * 本地条目 → Bitwarden cipher 请求 JSON（POST /api/ciphers 的 body）：
     * - password → Login（type 1，顶层 + login 双写，兼容各服务端版本）
     * - note → SecureNote（type 2，正文放顶层 notes，类型细节 secureNote:{"type":0}）
     * 备注、收藏、自定义字段一并推送：只推一半的话，下一次拉取会拿这份「缺字段的副本」把本地覆盖掉。
     */
    fun buildCipherJson(item: VaultItem, enc: ByteArray, mac: ByteArray): String {
        // 空白口径对齐 Interop/扩展导出：username/password/notes/title 非空串即写（BOM、U+001C 保留），
        // url/totp 按 JsText 判空（BOM 算空白不写、U+001C 不算空白写）；Kotlin isNotBlank/ifBlank 恰好相反
        fun enc2(v: String?) = v?.takeIf { it.isNotEmpty() }?.let {
            "\"" + BwCrypto.encryptToString(it, enc, mac) + "\""
        }
        val name = enc2(item.title.ifEmpty { "未命名" })
        // 0=文本 1=隐藏（密）；拉取时按同样的规则还原 secret 标记
        val fieldsJson = item.entries.filter { it.key.isNotEmpty() }.joinToString(",", "[", "]") { entry ->
            val n = enc2(entry.key) ?: "\"\""
            val v = enc2(entry.value) ?: "\"\""
            "{\"type\":${if (entry.secret) 1 else 0},\"name\":$n,\"value\":$v}"
        }
        // 保留条目原有的 Bitwarden 文件夹归属（拉取时记在 bwFolderId）：恒写 folderId:null 会把 PUT 更新的条目移出远端文件夹
        val folderId = item.fields["bwFolderId"]?.takeIf { v -> v.isNotEmpty() && v.all { it.isLetterOrDigit() || it == '-' || it == '_' } }
        val folderJson = if (folderId != null) "\"$folderId\"" else "null"
        if (item.type == "note") {
            val content = enc2(item.fields["content"])
            return """{"type":2,"name":$name,"folderId":$folderJson,"organizationId":null,"favorite":${item.favorite},"reprompt":0,"notes":${content ?: "null"},"fields":$fieldsJson,"secureNote":{"type":0}}"""
        }
        val username = enc2(item.fields["username"])
        val password = enc2(item.fields["password"])
        // 空/空白 totpSecret 不写 totp（与 Interop 导出、KdbxVault 导出同口径 JsText/JS trim：BOM 算空白、U+001C–1F 不算）：否则会生成空密钥 otpauth 推到 Bitwarden
        val totp = enc2(item.fields["totpSecret"]?.takeIf { !com.passvault.app.data.JsText.isBlank(it) }?.let { com.passvault.app.data.KdbxVault.totpToOtpauth(it, item.title) })
        val uri = enc2(item.fields["url"]?.takeIf { !com.passvault.app.data.JsText.isBlank(it) })
        val notes = enc2(item.fields["notes"])
        val loginObj = buildString {
            append("{")
            username?.let { append("\"username\":$it,") }
            password?.let { append("\"password\":$it,") }
            totp?.let { append("\"totp\":$it,") }
            uri?.let { append("\"uris\":[{\"uri\":$it,\"match\":null}],") }
            append("\"passwordDate\":null,\"createdDate\":null}")
        }
        return """{"type":1,"name":$name,${username?.let { "\"username\":$it," } ?: ""}${password?.let { "\"password\":$it," } ?: ""}${totp?.let { "\"totp\":$it," } ?: ""}"folderId":$folderJson,"organizationId":null,"favorite":${item.favorite},"reprompt":0,"notes":${notes ?: "null"},"fields":$fieldsJson,"login":$loginObj}""".replace(",{}", "")
    }

    // ---------- 用户密钥解包 ----------

    fun unwrapUserKey(keyCipher: String?, masterKey: ByteArray): ByteArray {
        if (keyCipher.isNullOrBlank()) throw BwImportException("账户缺少用户密钥（profile.key）")
        val cs = BwCrypto.parseCipherString(keyCipher)
        val out = try {
            when (cs.type) {
                2 -> {
                    val (enc, mac) = BwCrypto.stretchKey(masterKey)
                    try {
                        BwCrypto.decrypt(cs, enc, mac)
                    } finally {
                        enc.fill(0)
                        mac.fill(0)
                    }
                }
                0, 1 -> BwCrypto.decrypt(cs, masterKey, null)
                else -> throw BwImportException("不支持的用户密钥格式 ${cs.type}")
            }
        } catch (e: BwCrypto.BwCryptoException) {
            throw BwImportException("解包用户密钥失败：${e.message}")
        }
        if (out.size != 64) throw BwImportException("用户密钥长度异常（${out.size}B）")
        return out
    }

    // ---------- 条目解密与映射 ----------

    /** sync 响应 → 映射为 PassVault 条目（登录路径与刷新路径共用）；uEnc/uMac 与条目密钥临时副本用完即清零 */
    fun mapSync(sync: BwSync, userKey: ByteArray, refresh: String?): BwPullResult =
        withUserKeyParts(userKey) { uEnc, uMac ->
            // 非空密文解密失败必须抛异常：静默置空会把「密码变空」的副本当成远端更新，
            // 在 revisionDate 较新时覆盖本地真实密码。调用方按条目整体跳过并计数。
            fun ds(csText: String?, enc: ByteArray = uEnc, mac: ByteArray = uMac): String? {
                if (csText.isNullOrBlank()) return null
                return BwCrypto.decryptToString(BwCrypto.parseCipherString(csText), enc, mac)
            }

            val folderNames = mutableMapOf<String, String>()
            var err = 0
            for (f in sync.folders) {
                val id = f.id ?: continue
                val name = try {
                    ds(f.name)
                } catch (_: Exception) {
                    err++
                    null
                }
                // 与 Interop.importBitwardenJson / 扩展 parseBwJsonItem 同口径：文件夹名只丢弃空串（BOM/空白名照留）
                if (!name.isNullOrEmpty()) folderNames[id] = name
            }

            val mapped = mutableListOf<VaultItem>()
            val revisions = mutableMapOf<String, Long>()
            var org = 0
            var trash = 0

            for (c in sync.ciphers) {
                if (c.organizationId != null) { org++; continue }
                if (c.deletedDate != null) { trash++; continue }
                val id = c.id ?: continue

                // 条目密钥：未单独提供时使用用户密钥；单独提供的解出来是临时 64B 明文，拆完清零
                var kEnc = uEnc
                var kMac = uMac
                var ownKey = false
                if (!c.key.isNullOrBlank()) {
                    try {
                        val bytes = BwCrypto.decrypt(BwCrypto.parseCipherString(c.key), uEnc, uMac)
                        if (bytes.size != 64) throw BwCrypto.BwCryptoException("条目密钥长度异常")
                        kEnc = bytes.copyOfRange(0, 32)
                        kMac = bytes.copyOfRange(32, 64)
                        bytes.fill(0)
                        ownKey = true
                    } catch (_: Exception) {
                        err++; continue
                    }
                }
                try {
                    // 整个条目任何字段解密失败都按「跳过该条」计数，不产出半空条目
                    val item = try {
                        val name = ds(c.name, kEnc, kMac)
                        if (name == null) {
                            err++
                            continue
                        }
                        buildItem(c, name, id, kEnc, kMac, folderNames)
                    } catch (_: Exception) {
                        err++
                        continue
                    }
                    mapped.add(item)
                    parseRevision(c.revisionDate)?.let { revisions[id] = it }
                } finally {
                    if (ownKey) {
                        kEnc.fill(0)
                        kMac.fill(0)
                    }
                }
            }

            BwPullResult(
                mapped = mapped,
                skippedOrg = org, skippedTrash = trash, skippedErr = err,
                userKey = userKey, refreshToken = refresh,
                revisions = revisions,
            )
        }

    /** 单个 cipher → VaultItem。字段解密失败会抛异常，由 mapSync 统一跳过并计数 */
    private fun buildItem(
        c: BwCipher,
        name: String,
        id: String,
        kEnc: ByteArray,
        kMac: ByteArray,
        folderNames: Map<String, String>,
    ): VaultItem {
        fun ds(csText: String?): String? {
            if (csText.isNullOrBlank()) return null
            return BwCrypto.decryptToString(BwCrypto.parseCipherString(csText), kEnc, kMac)
        }

        val item = VaultItem(id = UUID.randomUUID().toString())
        item.type = when (c.type) {
            2 -> "note"
            3, 4 -> "custom"
            else -> "password"
        }
        item.title = name
        item.favorite = c.favorite
        item.createdAt = System.currentTimeMillis()
        item.updatedAt = System.currentTimeMillis()
        item.fields["bwId"] = id

        when (c.type) {
            1 -> {
                val l = c.login
                item.fields["username"] = ds(l?.username).orEmpty()
                item.fields["password"] = ds(l?.password).orEmpty()
                item.fields["url"] = l?.uris?.firstNotNullOfOrNull { ds(it.uri) } ?: ""
                val totp = ds(l?.totp)
                item.fields["totpSecret"] = totp?.let { BwCrypto.extractTotpSecret(it) } ?: ""
                item.fields["notes"] = ds(c.notes).orEmpty()
            }
            2 -> {
                item.fields["content"] = ds(c.notes).orEmpty()
            }
            3 -> {
                val card = c.card
                addEntry(item, "持卡人", ds(card?.cardholderName), false)
                addEntry(item, "卡组织", ds(card?.brand), false)
                addEntry(item, "卡号", ds(card?.number), true)
                val y = ds(card?.expYear)
                val m = ds(card?.expMonth)
                // 与扩展 parseBwJsonItem / Interop 导入同口径：只拼存在的年月（只有年→"2027"、只有月→"12"）
                val exp = listOf(y, m).filter { !com.passvault.app.data.JsText.isBlank(it) }
                if (exp.isNotEmpty()) {
                    item.entries.add(FieldEntry("有效期", exp.joinToString("/"), false))
                }
                addEntry(item, "安全码", ds(card?.code), true)
                ds(c.notes)?.takeIf { !com.passvault.app.data.JsText.isBlank(it) }?.let { item.fields["notes"] = it }
            }
            4 -> {
                val idn = c.identity
                val first = ds(idn?.firstName).orEmpty()
                val last = ds(idn?.lastName).orEmpty()
                addEntry(item, "姓名", com.passvault.app.data.JsText.trim(first + " " + last), false)
                addEntry(item, "邮箱", ds(idn?.email), false)
                addEntry(item, "电话", ds(idn?.phone), false)
                addEntry(item, "公司", ds(idn?.company), false)
                val addr = listOfNotNull(
                    ds(idn?.address1),
                    ds(idn?.address2),
                    ds(idn?.address3),
                    ds(idn?.city),
                    ds(idn?.state),
                    ds(idn?.postalCode),
                    ds(idn?.country),
                ).filter { !com.passvault.app.data.JsText.isBlank(it) }.joinToString(" ")
                addEntry(item, "地址", addr, false)
                addEntry(item, "证件号", ds(idn?.ssn), true)
                addEntry(item, "护照号", ds(idn?.passportNumber), true)
                addEntry(item, "执照号", ds(idn?.licenseNumber), true)
                ds(c.notes)?.takeIf { !com.passvault.app.data.JsText.isBlank(it) }?.let { item.fields["notes"] = it }
            }
        }

        // Bitwarden 自定义字段 → entries（0=文本 1=隐藏 2=布尔）
        for (f in c.fields) {
            val k = com.passvault.app.data.JsText.trim(ds(f.name).orEmpty())
            if (com.passvault.app.data.JsText.isBlank(k)) continue
            val v = ds(f.value).orEmpty()
            when (f.type) {
                1 -> item.entries.add(FieldEntry(k, v, true))
                2 -> item.entries.add(FieldEntry(k, v, false))
                else -> item.entries.add(FieldEntry(k, v, false))
            }
        }

        c.folderId?.takeIf { it.isNotEmpty() }?.let { item.fields["bwFolderId"] = it }
        // 与 JSON 导入一致：folderNames 里只有非空名，命中即作 tag（不再按 Kotlin isBlank 丢 U+001C 名）
        val folder = folderNames[c.folderId]
        if (folder != null) item.tags = listOf(folder)

        return item
    }

    /** Bitwarden revisionDate（ISO 8601，可能带小数秒）→ 毫秒 */
    private fun parseRevision(raw: String?): Long? = com.passvault.app.data.parseIsoMillis(raw)

    private fun addEntry(item: VaultItem, key: String, value: String?, secret: Boolean) {
        if (value == null || com.passvault.app.data.JsText.isBlank(value)) return
        item.entries.add(FieldEntry(key, value, secret))
    }
}
