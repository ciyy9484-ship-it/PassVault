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

/** 条目改动历史（存 fields["history"] JSON，随 KDBX PV_Data 同步） */
@Serializable
data class HistoryEntry(
    val t: Long,
    val a: String,
    val old: String? = null,
)

object History {
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    const val MAX = 20

    fun parse(raw: String?): List<HistoryEntry> = try {
        if (raw.isNullOrBlank()) emptyList() else json.decodeFromString<List<HistoryEntry>>(raw)
    } catch (_: Exception) {
        emptyList()
    }

    fun encode(list: List<HistoryEntry>): String = json.encodeToString(list)

    /** 追加一条记录（最新在前，最多保留 MAX 条），写回 fields["history"] */
    fun record(fields: MutableMap<String, String>, action: String, old: String? = null) {
        val list = parse(fields["history"]).toMutableList()
        list.add(0, HistoryEntry(System.currentTimeMillis(), action, old))
        fields["history"] = encode(list.take(MAX))
    }
}

val vaultJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}
