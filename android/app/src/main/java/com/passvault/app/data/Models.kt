package com.passvault.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Vault(
    val app: String = "passvault",
    val format: Int = 1,
    var rev: Int = 1,
    var updatedAt: Long = 0,
    var items: MutableList<VaultItem> = mutableListOf(),
)

@Serializable
data class VaultItem(
    val id: String,
    var type: String = "password",
    var title: String = "",
    var favorite: Boolean = false,
    var tags: List<String> = emptyList(),
    var deleted: Boolean = false,
    var createdAt: Long = 0,
    var updatedAt: Long = 0,
    var fields: MutableMap<String, String> = mutableMapOf(),
    var entries: MutableList<FieldEntry> = mutableListOf(),
) {
    fun touch() {
        updatedAt = System.currentTimeMillis()
    }
}

@Serializable
data class FieldEntry(
    var key: String = "",
    var value: String = "",
    var secret: Boolean = false,
)

val vaultJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}
