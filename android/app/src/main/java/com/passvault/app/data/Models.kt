package com.passvault.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

@Serializable
data class Vault(
    val app: String = "passvault",
    val format: Int = 1,
    var rev: Int = 1,
    var updatedAt: Long = 0,
    var items: MutableList<VaultItem> = mutableListOf(),
)

/** 深拷贝：上传编码在 IO 线程进行，必须先冻结一份不可变快照，避免与主线程编辑竞争 */
fun Vault.snapshot(): Vault = Vault(
    app = app,
    format = format,
    rev = rev,
    updatedAt = updatedAt,
    items = items.map { item ->
        item.copy(
            tags = item.tags.toList(),
            fields = LinkedHashMap(item.fields),
            entries = item.entries.map { it.copy() }.toMutableList(),
        )
    }.toMutableList(),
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
    var noteOrder: Long? = null,
) {
    fun touch() {
        updatedAt = maxOf(System.currentTimeMillis(), updatedAt + 1)
    }
}

internal val NOTES_TYPES = listOf("panel", "vps", "domain", "cert", "note", "custom")

internal enum class NoteSort(val label: String) {
    Manual("手动排序"),
    Updated("最近更新"),
    Created("创建时间"),
    Title("按标题");

    fun comparator(hasManualOrder: Boolean): Comparator<VaultItem> {
        val updated = compareByDescending<VaultItem> { it.favorite }.thenByDescending { it.updatedAt }
        return when (this) {
            Manual -> if (hasManualOrder) {
                // New and imported items without a rank appear first, newest first.
                compareBy<VaultItem> { it.noteOrder != null }
                    .thenBy { it.noteOrder }
                    .thenByDescending { it.createdAt }
            } else updated
            Updated -> updated
            Created -> compareByDescending { it.createdAt }
            Title -> compareBy(java.text.Collator.getInstance(java.util.Locale.CHINA)) { it.title }
        }.thenBy { it.id }
    }
}

/** 密码页排序方式（标题用中文 Collator 排序，其他方式同分时按标题） */
internal enum class PasswordSort(val label: String) {
    Title("按名称"),
    Updated("最近更新"),
    Favorite("收藏优先");
}

internal fun passwordSortComparator(sort: PasswordSort): Comparator<VaultItem> {
    val byTitle: Comparator<VaultItem> = compareBy(java.text.Collator.getInstance(java.util.Locale.CHINA)) { it.title }
    return when (sort) {
        PasswordSort.Title -> byTitle
        PasswordSort.Updated -> compareByDescending<VaultItem> { it.updatedAt }.then(byTitle)
        PasswordSort.Favorite -> compareByDescending<VaultItem> { it.favorite }.then(byTitle)
    }
}

internal fun moveNote(
    notes: List<VaultItem>,
    sourceId: String,
    targetId: String,
    afterTarget: Boolean,
    displayedSort: NoteSort,
): Boolean {
    if (sourceId == targetId) return false
    val hasManualOrder = notes.any { it.noteOrder != null }
    val baseSort = if (hasManualOrder) NoteSort.Manual else displayedSort
    val ordered = notes.sortedWith(baseSort.comparator(hasManualOrder)).toMutableList()
    val source = ordered.firstOrNull { it.id == sourceId } ?: return false
    val target = ordered.firstOrNull { it.id == targetId } ?: return false
    val originalIndex = ordered.indexOf(source)
    ordered.removeAt(originalIndex)
    val destination = ordered.indexOf(target) + if (afterTarget) 1 else 0
    if (originalIndex == destination && hasManualOrder) return false
    ordered.add(destination, source)

    fun rank(item: VaultItem, value: Long) {
        // 只记录排序值，不刷新 updatedAt；否则首次拖动会把所有笔记变成“最近更新”
        if (item.noteOrder != value) item.noteOrder = value
    }

    val step = 1_000_000L
    // With an existing order only the moved card needs a new rank between its neighbors.
    // Seed the order (or restore gaps) when those neighbors cannot provide a rank.
    val before = ordered.getOrNull(destination - 1)
    val after = ordered.getOrNull(destination + 1)
    val lower = before?.noteOrder
    val upper = after?.noteOrder
    val newRank = when {
        lower != null && upper != null && upper > lower && upper - 1 > lower ->
            // Average without overflowing even if a downloaded rank is near a Long limit.
            (lower and upper) + ((lower xor upper) shr 1)
        upper != null && (before == null || lower == null) && upper >= Long.MIN_VALUE + step -> upper - step
        lower != null && after == null && lower <= Long.MAX_VALUE - step -> lower + step
        else -> null
    }
    if (newRank != null) rank(source, newRank)
    else ordered.forEachIndexed { index, item -> rank(item, index * step) }
    // 只有真正被拖动的条目需要更新时间，用于同步传播
    source.touch()
    return true
}

@Serializable
data class FieldEntry(
    var key: String = "",
    var value: String = "",
    var secret: Boolean = false,
)

/** XML 1.0 不允许的 C0 控制字符（保留 \t \n \r）与 U+FFFE/U+FFFF：写入 KDBX 时会被静默丢弃 */
private val XML_ILLEGAL_CHARS = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\uFFFE\\uFFFF]")

internal fun sanitizeXmlText(s: String): String = s.replace(XML_ILLEGAL_CHARS, "")

/** KDBX 里以纯文本 XML 元素写入的标准字段：kotpass 写 XML 时会 trim 两端空白，内存同步 trim 保持一致 */
private val PLAIN_TEXT_FIELDS = listOf("username", "url", "notes", "content")

private val TAG_SEPARATORS = Regex("[;,:]")

/** 清洗条目里所有会写进 KDBX XML 的文本，保持内存与磁盘一致（控制字符 + 纯文本字段两端空白 + 标签分隔符） */
internal fun VaultItem.sanitized(): VaultItem {
    val t = JsText.trim(sanitizeXmlText(title))
    // kotpass 写入 KDBX 时按 ";" "," ":" 拆分标签：保存前把分隔符换成空格并去重，内存与磁盘一致
    val tg = tags.map { JsText.trim(sanitizeXmlText(it).replace(TAG_SEPARATORS, " ")) }.filter { it.isNotEmpty() }.distinct()
    val f = LinkedHashMap<String, String>(fields.size)
    for ((k, v) in fields) f[sanitizeXmlText(k)] = sanitizeXmlText(v)
    for (key in PLAIN_TEXT_FIELDS) {
        val v = f[key] ?: continue
        if (v.isNotEmpty()) f[key] = JsText.trim(v)
    }
    val es = entries.map {
        val k = JsText.trim(sanitizeXmlText(it.key)).ifEmpty { "自定义字段" }
        val v = sanitizeXmlText(it.value)
        it.copy(key = k, value = if (it.secret) v else JsText.trim(v))
    }
    if (t == title && tg == tags && f == fields && es == entries) return this
    return copy(title = t, tags = tg, fields = f, entries = es.toMutableList())
}

internal fun VaultItem.sanitizeInPlace(): VaultItem {
    val clean = sanitized()
    if (clean !== this) {
        title = clean.title
        tags = clean.tags
        fields.clear()
        fields.putAll(clean.fields)
        entries.clear()
        entries.addAll(clean.entries)
    }
    return this
}

/**
 * 保存条目时的清洗（对齐扩展 vaultops.saveItemIntoVault / cleanFields，共享向量 interop/save-cases.json）：
 * 在 sanitized() 基础上删除空串字段、丢弃空 key 自定义字段、清洗后空标题回退「未命名」。
 * 导入/解码路径仍用 sanitized()（对齐扩展 normalizeVault，保留空串字段）。
 */
internal fun VaultItem.sanitizedForSave(): VaultItem {
    val kept = entries.filter { JsText.trim(sanitizeXmlText(it.key)).isNotEmpty() }
    val src = if (kept.size == entries.size) this else copy(entries = kept.toMutableList())
    val base = src.sanitized()
    val f = LinkedHashMap<String, String>(base.fields.size)
    for ((k, v) in base.fields) if (v.isNotEmpty()) f[k] = v
    val t = base.title.ifEmpty { "未命名" }
    if (f.size == base.fields.size && t == base.title) return base
    return base.copy(title = t, fields = f)
}

internal fun VaultItem.sanitizeForSaveInPlace(): VaultItem {
    val clean = sanitizedForSave()
    if (clean !== this) {
        title = clean.title
        tags = clean.tags
        fields.clear()
        fields.putAll(clean.fields)
        entries.clear()
        entries.addAll(clean.entries)
    }
    return this
}

/** 条目密码修改历史（存 fields["history"] JSON，随 KDBX PV_Data 同步）；只保留密码修改记录 */
@Serializable
data class HistoryEntry(
    val t: Long,
    val a: String,
    val old: String? = null,
)

object History {
    const val PASSWORD_ACTION = "修改密码"
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    const val MAX = 20

    /**
     * 只返回密码修改记录：同步覆盖、冲突副本、推送记账等旧记录一律忽略，不再展示。
     * 逐条宽容解析，对齐扩展 vaultops.parseHistory（共享向量 interop/history-cases.json）：
     * 顶层坏 JSON / 非数组 → 空；数组里坏元素跳过或按 JS Number/String 规则转换，一条坏记录不丢整段历史。
     */
    fun parse(raw: String?): List<HistoryEntry> {
        val s = raw ?: return emptyList()
        if (JsText.isBlank(s)) return emptyList()
        val arr = try {
            Json.parseToJsonElement(s)
        } catch (_: Exception) {
            return emptyList()
        }
        if (arr !is JsonArray) return emptyList()
        val out = ArrayList<HistoryEntry>(arr.size)
        for (el in arr) {
            val o = el as? JsonObject ?: continue
            val action = (o["a"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
            if (action != PASSWORD_ACTION) continue
            val old = when (val v = o["old"]) {
                null, is JsonNull -> null
                is JsonPrimitive -> jsHistoryString(v)
                else -> null
            }
            out.add(HistoryEntry(jsHistoryNumber(o["t"]), action, old))
        }
        return out
    }

    /** JS `String(v)`（扩展 parseHistory 的 `String(h.old)`）：字符串原样、布尔转字面量、数字取 JSON 原文 */
    private fun jsHistoryString(p: JsonPrimitive): String = when {
        p.isString -> p.content
        p.booleanOrNull != null -> p.booleanOrNull.toString()
        else -> p.content
    }

    /** JS `Number(v) || 0` 的 Long 版本（扩展 parseHistory 的 t）；浮点截断、对象/数组按 NaN→0 */
    private fun jsHistoryNumber(el: JsonElement?): Long {
        val n: Double = when (el) {
            null, is JsonNull -> 0.0
            is JsonPrimitive -> when {
                el.isString -> jsStringToNumber(el.content)
                el.booleanOrNull != null -> if (el.booleanOrNull == true) 1.0 else 0.0
                else -> el.content.toDoubleOrNull() ?: Double.NaN
            }
            else -> Double.NaN
        }
        if (n.isNaN() || n == 0.0) return 0L
        return n.toLong()
    }

    private val jsDecNumber = Regex("^[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?$")

    /** JS StringToNumber：JS trim 后空串 0、Infinity 字面量、0x/0b/0o 前缀、十进制（含指数），其余 NaN */
    private fun jsStringToNumber(raw: String): Double {
        val s = JsText.trim(raw)
        if (s.isEmpty()) return 0.0
        when (s) {
            "Infinity", "+Infinity" -> return Double.POSITIVE_INFINITY
            "-Infinity" -> return Double.NEGATIVE_INFINITY
        }
        if (s.length > 2 && s[0] == '0') {
            when (s[1]) {
                'x', 'X' -> return s.substring(2).toLongOrNull(16)?.toDouble() ?: Double.NaN
                'b', 'B' -> return s.substring(2).toLongOrNull(2)?.toDouble() ?: Double.NaN
                'o', 'O' -> return s.substring(2).toLongOrNull(8)?.toDouble() ?: Double.NaN
            }
        }
        if (!jsDecNumber.matches(s)) return Double.NaN
        return s.toDoubleOrNull() ?: Double.NaN
    }

    fun encode(list: List<HistoryEntry>): String = json.encodeToString(list)

    /** 与扩展端 saveItemIntoVault 一致：只有密码类型、旧密码非空、新密码非空且不同才记「修改密码」历史 */
    fun shouldRecordPasswordChange(type: String, oldPassword: String?, newPassword: String?): Boolean =
        type == "password" && !oldPassword.isNullOrEmpty() && !newPassword.isNullOrEmpty() && oldPassword != newPassword

    /** 只追加密码修改记录（最新在前，最多保留 MAX 条）；其它动作直接忽略 */
    fun record(fields: MutableMap<String, String>, action: String, old: String? = null) {
        if (action != PASSWORD_ACTION) return
        val list = parse(fields["history"]).toMutableList()
        list.add(0, HistoryEntry(System.currentTimeMillis(), action, old))
        fields["history"] = encode(list.take(MAX))
    }

    /** 把 fields["history"] 中遗留的非密码记录清掉，只留密码修改记录 */
    fun stripNonPassword(fields: MutableMap<String, String>) {
        val keep = parse(fields["history"])
        if (keep.isEmpty()) fields.remove("history") else fields["history"] = encode(keep)
    }
}

val vaultJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** ISO 8601（Bitwarden 导出/服务端的 creationDate、revisionDate 等）→ epoch 毫秒；解析失败返回 null */
internal fun parseIsoMillis(raw: String?): Long? {
    if (raw.isNullOrEmpty()) return null
    return try {
        java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli()
    } catch (_: Exception) {
        try {
            java.time.Instant.parse(raw).toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }
}
