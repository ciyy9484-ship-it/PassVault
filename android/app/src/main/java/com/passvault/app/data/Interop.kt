package com.passvault.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Base64
import java.util.UUID

/**
 * 多格式导入导出（与主流密码管理器互通）：
 * - Bitwarden JSON（bitwarden export，encrypted=false）
 * - Bitwarden CSV（Chrome/Edge/Bitwarden 通用列格式）
 * - KDBX 见 KdbxVault
 */
object Interop {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    // ================= Bitwarden JSON =================

    @Serializable
    data class BwLogin(val username: String? = null, val password: String? = null, val totp: String? = null, val uris: List<BwUri>? = null)

    @Serializable
    data class BwUri(val match: Int? = null, val uri: String? = null)

    @Serializable
    data class BwItem(
        val id: String? = null,
        val organizationId: String? = null,
        val folderId: String? = null,
        val type: Int = 1,
        val name: String = "",
        val notes: String? = null,
        val favorite: Boolean = false,
        val login: BwLogin? = null,
        val secureNote: JsonObject? = null,
        val fields: List<BwFieldEntry>? = null,
        val collectionIds: List<String>? = null,
        // 官方导出带 ISO 8601 时间：导入时沿用，避免「旧备份 updatedAt 被刷成现在」覆盖较新的本地数据
        val creationDate: String? = null,
        val revisionDate: String? = null,
    )

    @Serializable
    data class BwFolder(val id: String, val name: String)

    @Serializable
    data class BwExport(
        val encrypted: Boolean = false,
        val folders: List<BwFolder> = emptyList(),
        val items: List<BwItem> = emptyList(),
    )

    @Serializable
    data class BwFieldEntry(val key: String, val value: String, val type: Int = 0)

    /** 导出 Bitwarden JSON（明文，encrypted=false 结构） */
    fun exportBitwardenJson(vault: Vault): String {
        fun iso(ms: Long): String? = if (ms > 0) java.time.Instant.ofEpochMilli(ms).toString() else null
        val folderNames = vault.items.mapNotNull { it.tags.firstOrNull() }.distinct()
        val folders = folderNames.map { BwFolder(it, it) }
        val items = vault.items.filter { !it.deleted }.map { item ->
            val f = item.fields
            val folderId = item.tags.firstOrNull()
            val creation = iso(item.createdAt)
            val revision = iso(item.updatedAt)
            when (item.type) {
                "note" -> BwItem(
                    id = item.id, type = 2, name = item.title, notes = f["content"],
                    favorite = item.favorite, folderId = folderId, secureNote = JsonObject(emptyMap()),
                    fields = item.entries.takeIf { it.isNotEmpty() }?.map { entry ->
                        BwFieldEntry(key = entry.key, value = entry.value, type = if (entry.secret) 1 else 0)
                    },
                    creationDate = creation, revisionDate = revision,
                )
                else -> BwItem(
                    id = item.id, type = 1, name = item.title,
                    notes = f["notes"], favorite = item.favorite, folderId = folderId,
                    login = BwLogin(
                        username = f["username"], password = f["password"],
                        totp = f["totpSecret"]?.let { KdbxVault.totpToOtpauth(it, item.title) },
                        uris = f["url"]?.takeIf { it.isNotBlank() }?.let { listOf(BwUri(uri = it)) },
                    ),
                    fields = item.entries.takeIf { it.isNotEmpty() }?.map { fe ->
                        BwFieldEntry(key = fe.key, value = fe.value, type = if (fe.secret) 1 else 0)
                    },
                    creationDate = creation, revisionDate = revision,
                )
            }
        }
        return json.encodeToString(BwExport(encrypted = false, folders = folders, items = items))
    }

    /** 导入 Bitwarden JSON → VaultItem 列表 */
    fun importBitwardenJson(text: String): List<VaultItem> {
        val root = json.parseToJsonElement(text).jsonObject
        val itemsEl = root["items"]?.jsonArray ?: return emptyList()
        val folderNames = root["folders"]?.jsonArray?.mapNotNull { f ->
            val obj = f.jsonObject
            val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            id to name
        }?.toMap().orEmpty()
        val out = mutableListOf<VaultItem>()
        for (el in itemsEl) {
            val obj = el.jsonObject
            val type = obj["type"]?.jsonPrimitive?.content ?: "1"
            val name = obj["name"]?.jsonPrimitive?.content.orEmpty()
            if (name.isBlank()) continue
            val notes = obj["notes"]?.jsonPrimitive?.content.orEmpty()
            val favorite = obj["favorite"]?.jsonPrimitive?.content == "true"
            val id = obj["id"]?.jsonPrimitive?.content ?: UUID.randomUUID().toString()

            val item = VaultItem(id = id)
            item.title = name
            item.favorite = favorite
            obj["folderId"]?.jsonPrimitive?.content?.let { folderNames[it] }?.let { item.tags = listOf(it) }
            if (type == "2") {
                item.type = "note"
                item.fields["content"] = notes
                item.fields["isMarkdown"] = "1"
            } else {
                item.type = "password"
                val login = obj["login"]?.jsonObject
                if (login != null) {
                    item.fields["username"] = login["username"]?.jsonPrimitive?.content.orEmpty()
                    item.fields["password"] = login["password"]?.jsonPrimitive?.content.orEmpty()
                    val totp = login["totp"]?.jsonPrimitive?.content.orEmpty()
                    if (totp.isNotBlank()) item.fields["totpSecret"] = KdbxVault.otpauthToSecret(totp)
                    val uris = login["uris"]?.jsonArray
                    if (uris != null && uris.isNotEmpty()) {
                        item.fields["url"] = uris.first().jsonObject["uri"]?.jsonPrimitive?.content.orEmpty()
                    }
                }
                if (notes.isNotBlank()) item.fields["notes"] = notes
            }
            obj["fields"]?.jsonArray?.forEach { f ->
                val o = f.jsonObject
                val key = o["key"]?.jsonPrimitive?.content.orEmpty()
                val value = o["value"]?.jsonPrimitive?.content.orEmpty()
                if (key.isNotBlank()) {
                    item.entries.add(
                        FieldEntry(key, value, o["type"]?.jsonPrimitive?.content == "1")
                    )
                }
            }
            // 时间戳沿用文件里的（官方导出带 creationDate/revisionDate）；没有就置 0，
            // 让合并按「只补回本地缺少的条目」处理——绝不把导入时刻当成最新修改覆盖本地。
            item.createdAt = parseIsoMillis(obj["creationDate"]?.jsonPrimitive?.content) ?: 0L
            item.updatedAt = parseIsoMillis(obj["revisionDate"]?.jsonPrimitive?.content) ?: 0L
            out += item
        }
        return out
    }

    // ================= Bitwarden CSV =================

    private val CSV_HEADER = listOf(
        "folder", "favorite", "type", "name", "notes", "fields", "reprompt",
        "login_uri", "login_username", "login_password", "login_totp",
    )

    /** 导出 Bitwarden CSV */
    fun exportCsv(vault: Vault): String {
        val sb = StringBuilder()
        sb.appendLine(CSV_HEADER.joinToString(","))
        for (item in vault.items.filter { !it.deleted }) {
            val f = item.fields
            val row = when (item.type) {
                "note" -> listOf(
                    item.tags.firstOrNull().orEmpty(), fav(item.favorite), "note", item.title, f["content"].orEmpty(), "", "0", "", "", "", "",
                )
                else -> listOf(
                    item.tags.firstOrNull().orEmpty(), fav(item.favorite), "login", item.title, f["notes"].orEmpty(), "", "0",
                    f["url"].orEmpty(), f["username"].orEmpty(), f["password"].orEmpty(),
                    f["totpSecret"]?.let { KdbxVault.totpToOtpauth(it, item.title) }.orEmpty(),
                )
            }
            sb.appendLine(row.joinToString(",") { csvEscape(it) })
        }
        return sb.toString()
    }

    /** 导入 Bitwarden CSV → VaultItem 列表 */
    fun importCsv(text: String): List<VaultItem> {
        val rows = parseCsv(text)
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { it.trim().lowercase() }
        fun col(row: List<String>, vararg names: String): String {
            for (name in names) {
                val i = header.indexOf(name)
                if (i >= 0 && i < row.size) return row[i]
            }
            return ""
        }
        val out = mutableListOf<VaultItem>()
        for (row in rows.drop(1)) {
            val name = col(row, "name")
            if (name.isBlank()) continue
            val type = col(row, "type").ifBlank { "login" }
            val item = VaultItem(id = UUID.randomUUID().toString())
            item.title = name
            item.favorite = col(row, "favorite") == "true" || col(row, "favorite") == "1"
            col(row, "folder").takeIf { it.isNotBlank() }?.let { item.tags = listOf(it) }
            if (type == "note") {
                item.type = "note"
                item.fields["content"] = col(row, "notes")
                item.fields["isMarkdown"] = "1"
            } else {
                item.type = "password"
                item.fields["url"] = col(row, "login_uri", "url")
                item.fields["username"] = col(row, "login_username", "username")
                item.fields["password"] = col(row, "login_password", "password")
                val totp = col(row, "login_totp")
                if (totp.isNotBlank()) item.fields["totpSecret"] = KdbxVault.otpauthToSecret(totp)
                val notes = col(row, "notes", "note")
                if (notes.isNotBlank()) item.fields["notes"] = notes
            }
            // CSV 没有时间来源：置 0，重复导入只补缺不覆盖本地较新的内容
            item.createdAt = 0L
            item.updatedAt = 0L
            out += item
        }
        return out
    }

    // ---------- helpers ----------

    /** Bitwarden JSON 探测（无需密码即可导入） */
    fun looksLikeJson(bytes: ByteArray): Boolean = try {
        val s = String(bytes, 0, minOf(bytes.size, 4096), Charsets.UTF_8).trimStart()
        s.startsWith("{") && s.contains("\"items\"") && s.contains("\"name\"")
    } catch (_: Exception) {
        false
    }

    /** Bitwarden/Chrome CSV 探测（无需密码即可导入） */
    fun looksLikeCsv(bytes: ByteArray): Boolean = try {
        val s = String(bytes, 0, minOf(bytes.size, 4096), Charsets.UTF_8).trimStart()
        val head = s.lineSequence().firstOrNull()?.lowercase().orEmpty()
        head.startsWith("folder,favorite") ||
            head.contains("login_username") ||
            (head.contains("name") && head.contains("url") && head.contains("username"))
    } catch (_: Exception) {
        false
    }

    private fun fav(f: Boolean) = if (f) "true" else "false"

    private fun csvEscape(v: String): String {
        val s = v.replace("\r\n", "\n")
        return if (s.contains(',') || s.contains('"') || s.contains('\n')) {
            "\"" + s.replace("\"", "\"\"") + "\""
        } else s
    }

    /** 简易 CSV 解析（处理引号包裹/转义/换行） */
    fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var cur = mutableListOf<String>()
        var field = StringBuilder()
        var inQuotes = false
        var i = 0
        val s = text.replace("\r\n", "\n").replace("\r", "\n")
        while (i < s.length) {
            val c = s[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < s.length && s[i + 1] == '"') { field.append('"'); i++ } else inQuotes = false
                    } else field.append(c)
                }
                c == '"' -> inQuotes = true
                c == ',' -> { cur += field.toString(); field = StringBuilder() }
                c == '\n' -> { cur += field.toString(); field = StringBuilder(); if (cur.any { it.isNotBlank() }) rows += cur; cur = mutableListOf() }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || cur.isNotEmpty()) {
            cur += field.toString()
            if (cur.any { it.isNotBlank() }) rows += cur
        }
        return rows
    }
}
