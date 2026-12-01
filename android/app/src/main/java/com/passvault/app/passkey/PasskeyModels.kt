package com.passvault.app.passkey

import com.passvault.app.App
import com.passvault.app.data.VaultItem
import java.util.UUID

/** 通行密钥条目在 VaultItem.fields 里的字段名（随 KDBX PV_Data 一起同步） */
object PasskeyFields {
    const val TYPE = "passkey"
    const val CRED_ID = "pkCredId"
    const val PRIV = "pkPriv"
    const val PUB = "pkPub"
    const val RP_ID = "pkRpId"
    const val RP_NAME = "pkRpName"
    const val USER_ID = "pkUserId"
    const val USER_NAME = "pkUserName"
    const val USER_DISPLAY = "pkUserDisplay"
    const val SIGN_COUNT = "pkSignCount"
    const val AAGUID = "pkAaguid"
    const val UV = "pkUv"
    const val LAST_USED = "pkLastUsed"
    const val CREATED = "pkCreated"
}

/** 一条通行密钥的可读模型，字节全部用 base64 / base64url 字符串保存 */
data class PasskeyRecord(
    val credId: String,
    val priv: String,
    val pub: String,
    val rpId: String,
    val rpName: String,
    val userId: String,
    val userName: String,
    val userDisplay: String,
    val signCount: Long,
    val aaguid: String,
    val uv: Boolean,
    val lastUsed: Long = 0L,
) {
    val privateKeyBytes: ByteArray get() = PasskeyCrypto.b64Decode(priv)
    val publicKeyBytes: ByteArray get() = PasskeyCrypto.b64Decode(pub)
    val credIdBytes: ByteArray get() = PasskeyCrypto.b64uDecode(credId)
    val userIdBytes: ByteArray get() = PasskeyCrypto.b64uDecode(userId)
    val aaguidBytes: ByteArray get() = PasskeyCrypto.b64Decode(aaguid)

    fun applyTo(item: VaultItem) {
        item.type = PasskeyFields.TYPE
        item.title = rpName.ifBlank { rpId }
        item.fields[PasskeyFields.CRED_ID] = credId
        item.fields[PasskeyFields.PRIV] = priv
        item.fields[PasskeyFields.PUB] = pub
        item.fields[PasskeyFields.RP_ID] = rpId
        item.fields[PasskeyFields.RP_NAME] = rpName
        item.fields[PasskeyFields.USER_ID] = userId
        item.fields[PasskeyFields.USER_NAME] = userName
        item.fields[PasskeyFields.USER_DISPLAY] = userDisplay
        item.fields[PasskeyFields.SIGN_COUNT] = signCount.toString()
        item.fields[PasskeyFields.AAGUID] = aaguid
        item.fields[PasskeyFields.UV] = if (uv) "1" else "0"
        item.fields[PasskeyFields.LAST_USED] = lastUsed.toString()
        if (item.fields[PasskeyFields.CREATED].isNullOrBlank()) {
            item.fields[PasskeyFields.CREATED] = System.currentTimeMillis().toString()
        }
    }

    companion object {
        fun from(item: VaultItem): PasskeyRecord? {
            if (item.type != PasskeyFields.TYPE) return null
            val f = item.fields
            val credId = f[PasskeyFields.CRED_ID].orEmpty()
            val priv = f[PasskeyFields.PRIV].orEmpty()
            val pub = f[PasskeyFields.PUB].orEmpty()
            if (credId.isBlank() || priv.isBlank() || pub.isBlank()) return null
            return PasskeyRecord(
                credId = credId,
                priv = priv,
                pub = pub,
                rpId = f[PasskeyFields.RP_ID].orEmpty(),
                rpName = f[PasskeyFields.RP_NAME].orEmpty(),
                userId = f[PasskeyFields.USER_ID].orEmpty(),
                userName = f[PasskeyFields.USER_NAME].orEmpty(),
                userDisplay = f[PasskeyFields.USER_DISPLAY].orEmpty(),
                signCount = f[PasskeyFields.SIGN_COUNT]?.toLongOrNull() ?: 0L,
                aaguid = f[PasskeyFields.AAGUID].orEmpty(),
                uv = f[PasskeyFields.UV] == "1",
                lastUsed = f[PasskeyFields.LAST_USED]?.toLongOrNull() ?: 0L,
            )
        }
    }
}

/** 通行密钥的读取/保存，全部走 App.vault（因此天然参与 KDBX 同步） */
object PasskeyRepo {

    fun all(): List<VaultItem> =
        App.vault?.items?.filter { !it.deleted && it.type == PasskeyFields.TYPE }.orEmpty()

    fun byCredId(credId: String): VaultItem? =
        all().firstOrNull { it.fields[PasskeyFields.CRED_ID] == credId }

    fun byRp(rpId: String): List<VaultItem> =
        all().filter { it.fields[PasskeyFields.RP_ID] == rpId }

    fun save(record: PasskeyRecord): VaultItem {
        val item = VaultItem(id = UUID.randomUUID().toString()).apply {
            createdAt = System.currentTimeMillis()
            touch()
        }
        record.applyTo(item)
        App.saveItem(item, true)
        return item
    }

    fun touch(item: VaultItem, signCount: Long) {
        item.fields[PasskeyFields.SIGN_COUNT] = signCount.toString()
        item.fields[PasskeyFields.LAST_USED] = System.currentTimeMillis().toString()
        App.saveItem(item, false)
    }

    fun delete(item: VaultItem) {
        App.deleteItem(item.id)
    }
}
