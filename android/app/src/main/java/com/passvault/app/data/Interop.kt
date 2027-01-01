package com.passvault.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.util.Base64
import java.util.UUID

/**
 * 多格式导入导出（与主流密码管理器互通）：
 * - Bitwarden JSON（bitwarden export，encrypted=false）
 * - Bitwarden CSV（Chrome/Edge/Bitwarden 通用列格式）
 * - KDBX 见 KdbxVault
 */
object Interop {

    // encodeDefaults=true：导出时把 type / favorite / encrypted / folders 等默认值也写出来。
    // Bitwarden 官方导入器（CipherExport.toView）直接读 JSON 的 type 再 switch，
    // 缺了 type 会得到 undefined、login 字段不会映射（所以登录条目的 "type":1 必须在）。
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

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
    data class BwFieldEntry(@SerialName("name") val key: String, val value: String, val type: Int = 0)

    /** 导出时已经单独映射到标准列的字段；其余业务字段（卡号/证件号/主机端口/到期日…）必须作为自定义字段带出去 */
    private val BW_MAPPED_FIELDS = setOf(
        "username", "password", "url", "notes", "content", "totpSecret",
        // 内部元数据，不是用户数据，不进导出
        "atts", "isMarkdown", "bwId", "bwDirty", "bwDeleted", "bwFolderId", "conflictOf", "history", "_pvNoteOrder",
    )

    /** 业务字段里按敏感处理的键：导出时标成 protected（type = 1） */
    private val BW_SECRET_FIELDS = setOf("cardNumber", "cvv", "pin", "accountNumber", "documentNumber", "key")

    /** 条目自带的 entries + 未映射的 fields：JSON / CSV 两种导出共用，避免非 note 类型的业务字段被静默丢掉 */
    internal fun exportFieldEntries(item: VaultItem): List<FieldEntry> {
        val extra = item.fields
            .filterKeys { it !in BW_MAPPED_FIELDS }
            .filterValues { !JsText.isBlank(it) }
            .map { (k, v) -> FieldEntry(k, v, secret = k in BW_SECRET_FIELDS) }
        return item.entries + extra
    }

    /** 导出 Bitwarden JSON（明文，encrypted=false 结构） */
    fun exportBitwardenJson(vault: Vault): String {
        // 对齐扩展 interop.js iso()：JS toISOString 固定 3 位毫秒（整秒也输出 .000Z），
        // 而 Instant.toString() 整秒会省略小数部分（...20Z），两端导出字符串会不一致
        fun iso(ms: Long): String? = if (ms > 0)
            java.time.Instant.ofEpochMilli(ms).atOffset(java.time.ZoneOffset.UTC)
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.ROOT))
        else null
        // 对齐扩展 exportBitwardenJson：空串 tag 不算 folder（扩展 if (t && ...) 跳过、folderId || null）
        val folderNames = vault.items.mapNotNull { it.tags.firstOrNull()?.takeIf { t -> t.isNotEmpty() } }.distinct()
        val folders = folderNames.map { BwFolder(it, it) }
        val items = vault.items.filter { !it.deleted }.map { item ->
            val f = item.fields
            val folderId = item.tags.firstOrNull()?.takeIf { it.isNotEmpty() }
            val creation = iso(item.createdAt)
            val revision = iso(item.updatedAt)
            when (item.type) {
                "note" -> BwItem(
                    id = item.id, type = 2, name = item.title, notes = f["content"].orEmpty(),
                    favorite = item.favorite, folderId = folderId,
                    // Bitwarden 的 SecureNoteExport 需要 type（Generic = 0）
                    secureNote = JsonObject(mapOf("type" to JsonPrimitive(0))),
                    fields = exportFieldEntries(item).takeIf { it.isNotEmpty() }?.map { entry ->
                        BwFieldEntry(key = entry.key, value = entry.value, type = if (entry.secret) 1 else 0)
                    },
                    creationDate = creation, revisionDate = revision,
                )
                else -> BwItem(
                    id = item.id, type = 1, name = item.title,
                    notes = f["notes"]?.takeIf { it.isNotEmpty() }, favorite = item.favorite, folderId = folderId,
                    login = BwLogin(
                        username = f["username"]?.takeIf { it.isNotEmpty() },
                        password = f["password"]?.takeIf { it.isNotEmpty() },
                        totp = f["totpSecret"]?.takeIf { !JsText.isBlank(it) }?.let { KdbxVault.totpToOtpauth(it, item.title) },
                        uris = f["url"]?.takeIf { !JsText.isBlank(it) }?.let { listOf(BwUri(uri = it)) },
                    ),
                    fields = exportFieldEntries(item).takeIf { it.isNotEmpty() }?.map { fe ->
                        BwFieldEntry(key = fe.key, value = fe.value, type = if (fe.secret) 1 else 0)
                    },
                    creationDate = creation, revisionDate = revision,
                )
            }
        }
        return json.encodeToString(BwExport(encrypted = false, folders = folders, items = items))
    }

    /** Bitwarden JSON 导入结果：条目 + 因畸形被跳过的条数 */
    data class BwJsonImport(val items: List<VaultItem>, val skipped: Int = 0)

    /** 导入 Bitwarden JSON → VaultItem 列表（保留旧签名；跳过畸形条目不阻断整体导入） */
    fun importBitwardenJson(text: String): List<VaultItem> = importBitwardenJsonExt(text).items

    fun importBitwardenJsonExt(text: String): BwJsonImport {
        // 根必须是 JSON 对象（数组/字符串/null 与扩展端同样拒绝）；对象里的畸形容器则按空处理
        val root = json.parseToJsonElement(text.removePrefix("﻿")) as? JsonObject
            ?: throw IllegalArgumentException("不是有效的 Bitwarden JSON")
        // 密码保护的官方导出结构是 {"encrypted":true,"data":...}：当成明文解析会产出整批乱码条目
        if (root.opt("encrypted") == "true") {
            throw IllegalArgumentException("这是 Bitwarden 加密导出（encrypted=true），请改为导出明文 JSON 再导入")
        }
        val itemsEl = root["items"] as? JsonArray ?: return BwJsonImport(emptyList())
        val folderNames = (root["folders"] as? JsonArray)?.mapNotNull { f ->
            val obj = f as? JsonObject ?: return@mapNotNull null
            val id = obj.opt("id")
            val name = obj.opt("name")
            if (id.isEmpty() || name.isEmpty()) return@mapNotNull null
            id to name
        }?.toMap().orEmpty()
        val out = mutableListOf<VaultItem>()
        var skipped = 0
        for (el in itemsEl) {
            try {
                val obj = el as? JsonObject ?: throw IllegalArgumentException("条目不是对象")
                val parsed = parseBwJsonItem(obj, folderNames)
                if (parsed != null) out += parsed else skipped++
            } catch (_: Exception) {
                // 单条畸形（缺字段/类型错）只跳过这一条，不再让整个导入失败
                skipped++
            }
        }
        return BwJsonImport(out, skipped)
    }

    private fun JsonObject.opt(key: String): String {
        val el = get(key) ?: return ""
        // null / 对象 / 数组都不是文本字段：与扩展端一致按空值忽略，不能因一个字段类型不对把整条丢掉
        if (el is JsonNull || el !is JsonPrimitive) return ""
        return el.content
    }

    private fun parseBwJsonItem(obj: JsonObject, folderNames: Map<String, String>): VaultItem? {
        val type = obj.opt("type").ifEmpty { "1" }
        val name = obj.opt("name")
        if (JsText.isBlank(name)) return null
        val notes = obj.opt("notes")
        val favorite = obj.opt("favorite") == "true"
        val rawId = obj.opt("id")
        val id = if (JsText.isBlank(rawId)) UUID.randomUUID().toString() else rawId

        val item = VaultItem(id = id)
        item.title = name
        item.favorite = favorite
        obj.opt("folderId").takeIf { it.isNotEmpty() }?.let { folderNames[it] }?.let { item.tags = listOf(it) }
        when (type) {
            "2" -> {
                item.type = "note"
                item.fields["content"] = notes
                item.fields["isMarkdown"] = "1"
            }
            "3" -> {
                // 银行卡 → 自定义条目（与 API 拉取的类型映射一致，不再静默丢数据）
                item.type = "custom"
                val card = obj["card"] as? JsonObject
                fun cardField(key: String) = card?.opt(key).orEmpty()
                addImportEntry(item, "持卡人", cardField("cardholderName"), false)
                addImportEntry(item, "卡组织", cardField("brand"), false)
                addImportEntry(item, "卡号", cardField("number"), true)
                val exp = listOf(cardField("expYear"), cardField("expMonth")).filter { !JsText.isBlank(it) }
                if (exp.isNotEmpty()) addImportEntry(item, "有效期", exp.joinToString("/"), false)
                addImportEntry(item, "安全码", cardField("code"), true)
                if (!JsText.isBlank(notes)) item.fields["notes"] = notes
            }
            "4" -> {
                // 身份信息 → 自定义条目
                item.type = "custom"
                val idn = obj["identity"] as? JsonObject
                fun idField(key: String) = idn?.opt(key).orEmpty()
                addImportEntry(item, "姓名", JsText.trim(idField("firstName") + " " + idField("lastName")), false)
                addImportEntry(item, "邮箱", idField("email"), false)
                addImportEntry(item, "电话", idField("phone"), false)
                addImportEntry(item, "公司", idField("company"), false)
                val addr = listOf("address1", "address2", "address3", "city", "state", "postalCode", "country")
                    .map { idField(it) }.filter { !JsText.isBlank(it) }.joinToString(" ")
                addImportEntry(item, "地址", addr, false)
                addImportEntry(item, "证件号", idField("ssn"), true)
                addImportEntry(item, "护照号", idField("passportNumber"), true)
                addImportEntry(item, "执照号", idField("licenseNumber"), true)
                if (!JsText.isBlank(notes)) item.fields["notes"] = notes
            }
            else -> {
                item.type = "password"
                val login = obj["login"] as? JsonObject
                if (login != null) {
                    item.fields["username"] = login.opt("username")
                    item.fields["password"] = login.opt("password")
                    val totp = login.opt("totp")
                    if (!JsText.isBlank(totp)) item.fields["totpSecret"] = KdbxVault.otpauthToSecret(totp)
                    val uris = login["uris"] as? JsonArray
                    if (uris != null && uris.isNotEmpty()) {
                        item.fields["url"] = (uris.first() as? JsonObject)?.opt("uri").orEmpty()
                    }
                }
                if (!JsText.isBlank(notes)) item.fields["notes"] = notes
            }
        }
        (obj["fields"] as? JsonArray)?.forEach { f ->
            val o = f as? JsonObject ?: return@forEach
            // Bitwarden 官方 JSON 用 name；兼容旧版 PassVault 导出的 key
            val key = o.opt("name").ifEmpty { o.opt("key") }
            val value = o.opt("value")
            if (!JsText.isBlank(key)) {
                item.entries.add(
                    FieldEntry(key, value, o.opt("type") == "1")
                )
            }
        }
        // 与扩展端 parseBwJsonItem 一致：显式 null / 空字符串字段不留在模型里，
        // 否则同一份导出在两端/再读回 KDBX 后指纹不同，合并时会被误判成双方都改了
        item.fields.keys.removeAll { JsText.isBlank(item.fields[it]) }
        // 时间戳沿用文件里的（官方导出带 creationDate/revisionDate）；没有就置 0，
        // 让合并按「只补回本地缺少的条目」处理——绝不把导入时刻当成最新修改覆盖本地。
        item.createdAt = parseIsoMillis(obj.opt("creationDate")) ?: 0L
        item.updatedAt = parseIsoMillis(obj.opt("revisionDate")) ?: 0L
        return item
    }

    private fun addImportEntry(item: VaultItem, key: String, value: String, secret: Boolean) {
        if (!JsText.isBlank(value)) item.entries.add(FieldEntry(key, value, secret))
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
            val fieldsCol = encodeCsvFields(exportFieldEntries(item))
            val row = when (item.type) {
                "note" -> listOf(
                    item.tags.firstOrNull().orEmpty(), fav(item.favorite), "note", item.title, f["content"].orEmpty(), fieldsCol, "0", "", "", "", "",
                )
                else -> listOf(
                    item.tags.firstOrNull().orEmpty(), fav(item.favorite), "login", item.title, f["notes"].orEmpty(), fieldsCol, "0",
                    f["url"].orEmpty(), f["username"].orEmpty(), f["password"].orEmpty(),
                    f["totpSecret"]?.takeIf { !JsText.isBlank(it) }?.let { KdbxVault.totpToOtpauth(it, item.title) }.orEmpty(),
                )
            }
            sb.appendLine(row.joinToString(",") { csvEscape(it) })
        }
        return sb.toString()
    }

    /** Version marker for fields that cannot be represented unambiguously as `key: value`. */
    private const val CSV_FIELD_MARKER = "~PVCSV1~"

    /**
     * Keep Bitwarden's readable `key: value` form for simple fields. Encode fields with line
     * breaks, delimiter ambiguity, edge whitespace, or the reserved marker so app round trips
     * retain every character. Other CSV consumers will see the marker for those uncommon fields.
     */
    internal fun encodeCsvFields(entries: List<FieldEntry>): String =
        entries.filter { !JsText.isBlank(it.key) }.joinToString("\n") { entry ->
            val key = entry.key
            val value = entry.value
            val ambiguous = unescapeFormula(key) != key || key != JsText.trim(key) || key.contains(": ") || key.contains('\r') || key.contains('\n') ||
                value.contains(": ") || value.contains('\r') || value.contains('\n') ||
                key.startsWith(CSV_FIELD_MARKER) || value.startsWith(CSV_FIELD_MARKER)
            if (ambiguous) {
                val payload = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("${key.length}:$key$value".toByteArray(Charsets.UTF_8))
                CSV_FIELD_MARKER + payload
            } else "$key: $value"
        }

    /** \u4EC5\u8BC6\u522B\u672C\u5E94\u7528\u751F\u6210\u7684\u5B8C\u6574\u6807\u8BB0\u884C\u3002\u65E7\u683C\u5F0F\u5373\u4F7F\u5B57\u6BB5\u540D\u4EE5\u6807\u8BB0\u5F00\u5934\uFF0C\u4E5F\u6309\u666E\u901A\u5B57\u6BB5\u89E3\u6790\u3002 */
    private fun decodeCsvField(line: String): Pair<String, String>? {
        if (!line.startsWith(CSV_FIELD_MARKER) || ':' in line) return null
        val payload = line.substring(CSV_FIELD_MARKER.length)
        val bytes = try {
            Base64.getUrlDecoder().decode(payload)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val text = String(bytes, Charsets.UTF_8)
        val sep = text.indexOf(':')
        if (sep !in 1..10) return null
        val length = text.substring(0, sep).toIntOrNull() ?: return null
        val start = sep + 1
        if (length !in 1..(text.length - start)) return null
        val key = text.substring(start, start + length)
        val value = text.substring(start + length)
        if (JsText.isBlank(key) || encodeCsvFields(listOf(FieldEntry(key, value))) != line) return null
        return key to value
    }

    /** CSV fields keep compatibility with the legacy `key: value` convention. */
    internal fun parseCsvFields(raw: String): List<Pair<String, String>> {
        if (JsText.isBlank(raw)) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            decodeCsvField(line)?.let { return@mapNotNull it }
            // Preserve old literal fields that happen to begin with the reserved marker.
            val i = line.lastIndexOf(": ")
            if (i <= 0) return@mapNotNull null
            val key = JsText.trim(line.substring(0, i))
            if (JsText.isBlank(key)) null else key to line.substring(i + 2)
        }
    }

    /** 导入 Bitwarden CSV → VaultItem 列表 */
    fun importCsv(text: String): List<VaultItem> {
        val rows = parseCsv(text.removePrefix("﻿"))
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { JsText.trim(it).lowercase() }
        fun col(row: List<String>, vararg names: String): String {
            for (name in names) {
                val i = header.indexOf(name)
                if (i >= 0 && i < row.size) return unescapeFormula(row[i])
            }
            return ""
        }
        val out = mutableListOf<VaultItem>()
        for (row in rows.drop(1)) {
            val name = col(row, "name")
            if (JsText.isBlank(name)) continue
            val type = col(row, "type").ifEmpty { "login" }.lowercase()
            val item = VaultItem(id = UUID.randomUUID().toString())
            item.title = name
            item.favorite = col(row, "favorite") == "true" || col(row, "favorite") == "1"
            col(row, "folder").takeIf { !JsText.isBlank(it) }?.let { item.tags = listOf(it) }
            when (type) {
                "note" -> {
                    item.type = "note"
                    item.fields["content"] = col(row, "notes")
                    item.fields["isMarkdown"] = "1"
                }
                "card", "identity" -> {
                    // 银行卡 / 身份信息：Bitwarden 的 CSV 只把明细放在 fields 列，映射成自定义条目而不是空密码
                    item.type = "custom"
                    val notes = col(row, "notes")
                    if (!JsText.isBlank(notes)) item.fields["notes"] = notes
                }
                else -> {
                    item.type = "password"
                    item.fields["url"] = col(row, "login_uri", "url")
                    item.fields["username"] = col(row, "login_username", "username")
                    item.fields["password"] = col(row, "login_password", "password")
                    val totp = col(row, "login_totp")
                    if (!JsText.isBlank(totp)) item.fields["totpSecret"] = KdbxVault.otpauthToSecret(totp)
                    val notes = col(row, "notes", "note")
                    if (!JsText.isBlank(notes)) item.fields["notes"] = notes
                }
            }
            // 自定义字段列（导出时由 encodeCsvFields 写入；Bitwarden 官方 CSV 也用这一列）
            parseCsvFields(col(row, "fields")).forEach { (k, v) ->
                item.entries.add(FieldEntry(k, v, false))
            }
            // 与扩展端 importCsv 一致：空列不留在 fields 里（url/username/password 等）
            item.fields.keys.removeAll { JsText.isBlank(item.fields[it]) }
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
        val s = JsText.trimStart(String(bytes, 0, minOf(bytes.size, 4096), Charsets.UTF_8).removePrefix("﻿"))
        s.startsWith("{") && s.contains("\"items\"") && s.contains("\"name\"")
    } catch (_: Exception) {
        false
    }

    /** Bitwarden/Chrome CSV 探测（无需密码即可导入） */
    fun looksLikeCsv(bytes: ByteArray): Boolean = try {
        val s = JsText.trimStart(String(bytes, 0, minOf(bytes.size, 4096), Charsets.UTF_8).removePrefix("﻿"))
        val head = s.lineSequence().firstOrNull()?.lowercase().orEmpty()
        head.startsWith("folder,favorite") ||
            head.contains("login_username") ||
            (head.contains("name") && head.contains("url") && head.contains("username"))
    } catch (_: Exception) {
        false
    }

    // ================= .pvault 明文 JSON =================

    private val PVAULT_PLAIN_TEXT_KEYS = setOf("username", "url", "notes", "content")
    private val PVAULT_TAG_SEPARATORS = Regex("[;,:]")

    /** JS String(number) 口径（ECMAScript Number::toString）：JSON 数字按 IEEE754 double 最短往返十进制输出 */
    private fun jsNumberString(content: String): String {
        val d = content.toDoubleOrNull() ?: return content
        if (d == 0.0) return "0"
        if (d.isNaN()) return "NaN"
        if (d.isInfinite()) return if (d > 0) "Infinity" else "-Infinity"
        val bd = BigDecimal(d.toString()).stripTrailingZeros()
        val exp = bd.precision() - bd.scale() - 1
        if (exp in -6..20) return bd.toPlainString()
        val digits = bd.unscaledValue().abs().toString()
        val mant = if (digits.length == 1) digits else digits[0] + "." + digits.substring(1)
        return (if (bd.signum() < 0) "-" else "") + mant + "e" + (if (exp >= 0) "+" else "") + exp
    }

    /** JS String(el) 口径：null → ""，对象 → "[object Object]"，数组 → 元素逗号连接，数字 → JS Number::toString */
    internal fun jsString(el: JsonElement?): String = when (el) {
        null, is JsonNull -> ""
        is JsonPrimitive -> if (el.isString) el.content else jsNumberString(el.content)
        is JsonObject -> "[object Object]"
        is JsonArray -> el.joinToString(",") { if (it is JsonNull) "" else jsString(it) }
    }

    /** JS !!el 口径：空串/0/false/null 为假，非空串/非零数字/对象/数组为真 */
    private fun pvaultTruthy(el: JsonElement?): Boolean = when (el) {
        null, is JsonNull -> false
        is JsonPrimitive -> if (el.isString) el.content.isNotEmpty() else el.content == "true" || (el.content.toDoubleOrNull()?.let { it != 0.0 } ?: false)
        else -> true
    }

    /**
     * .pvault 顶层数字规范化（与扩展 vaultops.normalizeVaultTop 同一规则，共享向量 interop/pvault-top-cases.json）：
     * 只认有限数字或十进制数字字符串（JS trim 后匹配十进制、Math.trunc 截断）；布尔/数组/对象/0x/Infinity/空串 → 0。
     */
    private val PV_TOP_NUMBER = Regex("^[+-]?(\\d+(\\.\\d*)?|\\.\\d+)([eE][+-]?\\d+)?$")

    private fun pvaultTopNumber(el: JsonElement?): Long {
        if (el == null || el is JsonNull) return 0L
        val p = el as? JsonPrimitive ?: return 0L
        val raw = if (p.isString) JsText.trim(p.content) else p.content
        if (p.isString && !PV_TOP_NUMBER.matches(raw)) return 0L
        val d = raw.toDoubleOrNull() ?: return 0L
        return if (d.isFinite()) d.toLong() else 0L
    }

    /**
     * 解析 .pvault 解密后的明文 JSON。容错口径对齐扩展 service-worker 的 normalizeVault：
     * 丢弃 null/非对象条目、缺失或重复 id 生成新 UUID、非字符串字段转字符串（null 跳过）、
     * tags 非数组归空并按扩展 cleanTags 清洗、entries 非数组归空。非法 JSON 抛异常（同扩展 JSON.parse）。
     */
    fun parsePvaultJson(text: String): Vault {
        val obj = Json.parseToJsonElement(text) as? JsonObject ?: return Vault()
        val seen = HashSet<String>()
        val items = ArrayList<VaultItem>()
        val rawItems = obj["items"] as? JsonArray ?: JsonArray(emptyList())
        for (el in rawItems) {
            val it = el as? JsonObject ?: continue
            var id = jsString(it["id"])
            if (id.isEmpty() || !seen.add(id)) {
                id = UUID.randomUUID().toString()
                seen.add(id)
            }
            val typeEl = it["type"]
            val type = if (typeEl == null || typeEl is JsonNull) "password" else jsString(typeEl)
            val title = JsText.trim(sanitizeXmlText(jsString(it["title"])))
            val fields = LinkedHashMap<String, String>()
            fun putField(k: String, v: JsonElement?) {
                if (v == null || v is JsonNull) return
                val key = sanitizeXmlText(k)
                var clean = sanitizeXmlText(jsString(v))
                if (key in PVAULT_PLAIN_TEXT_KEYS) clean = JsText.trim(clean)
                fields[key] = clean
            }
            // normalizeVault 只接受 typeof === 'object' 的 fields：对象按键、非空数组按索引展开（Object.keys），字符串/数字归空
            when (val fEl = it["fields"]) {
                is JsonObject -> fEl.forEach { (k, v) -> putField(k, v) }
                is JsonArray -> fEl.forEachIndexed { idx, v -> putField(idx.toString(), v) }
                else -> {}
            }
            val entries = ArrayList<FieldEntry>()
            (it["entries"] as? JsonArray)?.forEach { e ->
                when (e) {
                    is JsonObject -> {
                        val key = JsText.trim(sanitizeXmlText(jsString(e["key"])))
                        var value = sanitizeXmlText(jsString(e["value"]))
                        val secret = pvaultTruthy(e["secret"])
                        if (!secret) value = JsText.trim(value)
                        entries.add(FieldEntry(key, value, secret))
                    }
                    // JS filter `e && typeof e === 'object'`：内嵌数组也是对象，保留为空条目
                    is JsonArray -> entries.add(FieldEntry("", "", false))
                    else -> {}
                }
            }
            val tags = ArrayList<String>()
            (it["tags"] as? JsonArray)?.forEach { t ->
                val clean = JsText.trim(sanitizeXmlText(jsString(t)).replace(PVAULT_TAG_SEPARATORS, " "))
                if (clean.isNotEmpty() && clean !in tags) tags.add(clean)
            }
            val noteOrderEl = it["noteOrder"]
            items.add(
                VaultItem(
                    id = id,
                    type = type,
                    title = title,
                    favorite = pvaultTruthy(it["favorite"]),
                    tags = tags,
                    deleted = pvaultTruthy(it["deleted"]),
                    createdAt = pvaultTopNumber(it["createdAt"]),
                    updatedAt = pvaultTopNumber(it["updatedAt"]),
                    fields = fields,
                    entries = entries,
                    noteOrder = if (noteOrderEl == null || noteOrderEl is JsonNull) null else pvaultTopNumber(noteOrderEl),
                ),
            )
        }
        // 顶层 app/format/rev/updatedAt 规范化（与扩展 vaultops.normalizeVaultTop 同一规则，共享向量 interop/pvault-top-cases.json）
        val appEl = obj["app"]
        val app = when {
            appEl == null || appEl is JsonNull -> "passvault"
            appEl is JsonPrimitive && appEl.isString -> appEl.content.ifEmpty { "passvault" }
            appEl is JsonPrimitive && appEl.content == "true" -> "true"
            appEl is JsonPrimitive -> {
                val d = appEl.content.toDoubleOrNull()
                if (d != null && d.isFinite() && d != 0.0) jsNumberString(appEl.content) else "passvault"
            }
            else -> "passvault"
        }
        return Vault(
            app = app,
            format = pvaultTopNumber(obj["format"]).toInt().takeIf { it != 0 } ?: 1,
            rev = pvaultTopNumber(obj["rev"]).toInt().takeIf { it != 0 } ?: 1,
            updatedAt = pvaultTopNumber(obj["updatedAt"]).takeIf { it != 0L } ?: System.currentTimeMillis(),
            items = items,
        )
    }

    // Bitwarden CSV 的 favorite 列是 0/1（官方导入器按 !== "0" 判真，写 "false" 会被当成收藏）
    private fun fav(f: Boolean) = if (f) "1" else "0"

    private fun csvEscape(v: String): String {
        // parseCsv 会把所有 \r 归一成 \n；导出时先归一，裸 \r 不会破坏行结构
        val raw = v.replace("\r\n", "\n").replace("\r", "\n")
        // Excel / LibreOffice 会把以 = + - @ 开头的单元格当公式执行（CSV 注入）：
        // 前置一个 ' 中和；导入时再剥掉，保证本应用内往返数据不变
        val s = if (raw.isNotEmpty() && raw[0] in "=+-@") "'$raw" else raw
        return if (s.contains(',') || s.contains('"') || s.contains('\n')) {
            "\"" + s.replace("\"", "\"\"") + "\""
        } else s
    }

    /** 还原导出时为防公式注入加的 ' 前缀（仅当后面紧跟危险字符时） */
    private fun unescapeFormula(v: String): String =
        if (v.length >= 2 && v[0] == '\'' && v[1] in "=+-@") v.substring(1) else v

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
                // 只有字段开头的引号才是引用包裹；未加引号字段中间的裸引号按字面保留（RFC 4180）
                c == '"' && field.isEmpty() -> inQuotes = true
                c == ',' -> { cur += field.toString(); field = StringBuilder() }
                c == '\n' -> { cur += field.toString(); field = StringBuilder(); if (cur.any { !JsText.isBlank(it) }) rows += cur; cur = mutableListOf() }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || cur.isNotEmpty()) {
            cur += field.toString()
            if (cur.any { !JsText.isBlank(it) }) rows += cur
        }
        return rows
    }
}
