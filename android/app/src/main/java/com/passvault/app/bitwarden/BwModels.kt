package com.passvault.app.bitwarden

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Bitwarden /api/sync 响应 DTO。字段名与官方 API 保持一致；未知字段忽略。 */
val bwJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    isLenient = true
}

@Serializable
data class BwPrelogin(
    val kdf: Int = 0,          // 官方 KdfType：0=PBKDF2-SHA256, 1=Argon2id（本端仅支持 0）
    val kdfIterations: Int = 600000,
    val kdfMemory: Int? = null,
    val kdfParallelism: Int? = null,
)

@Serializable
data class BwSync(
    val profile: BwProfile = BwProfile(),
    val folders: List<BwFolder> = emptyList(),
    val ciphers: List<BwCipher> = emptyList(),
)

@Serializable
data class BwProfile(val key: String? = null)

@Serializable
data class BwFolder(val id: String? = null, val name: String? = null)

@Serializable
data class BwCipher(
    val id: String? = null,
    val organizationId: String? = null,
    val folderId: String? = null,
    val type: Int = 0,               // 1=Login 2=SecureNote 3=Card 4=Identity
    val name: String? = null,        // cipherstring（加密）
    val notes: String? = null,       // cipherstring（加密）
    val key: String? = null,         // 条目密钥 cipherstring（可选）
    val favorite: Boolean = false,
    val deletedDate: String? = null, // 非空表示在回收站
    val revisionDate: String? = null, // 服务端最后修改时间（ISO 8601），用于冲突保护
    val login: BwLogin? = null,
    val card: BwCard? = null,
    val identity: BwIdentity? = null,
    val fields: List<BwField> = emptyList(),
)

@Serializable
data class BwLogin(
    val username: String? = null,
    val password: String? = null,
    val totp: String? = null,
    val uris: List<BwUri>? = null,
)

@Serializable
data class BwUri(val uri: String? = null)

@Serializable
data class BwField(
    val type: Int = 0,               // 0=Text 1=Hidden 2=Boolean
    val name: String? = null,        // cipherstring
    val value: String? = null,       // cipherstring
)

@Serializable
data class BwCard(
    val cardholderName: String? = null,
    val brand: String? = null,
    val number: String? = null,
    val expMonth: String? = null,
    val expYear: String? = null,
    val code: String? = null,
)

@Serializable
data class BwIdentity(
    val firstName: String? = null,
    val lastName: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val company: String? = null,
    val address1: String? = null,
    val address2: String? = null,
    val address3: String? = null,
    val city: String? = null,
    val state: String? = null,
    val postalCode: String? = null,
    val country: String? = null,
    val ssn: String? = null,
    val passportNumber: String? = null,
    val licenseNumber: String? = null,
)
