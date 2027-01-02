package com.passvault.app.data

import app.keemobile.kotpass.constants.BasicField
import app.keemobile.kotpass.constants.PredefinedIcon
import app.keemobile.kotpass.database.Credentials
import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.decode
import app.keemobile.kotpass.database.encode
import app.keemobile.kotpass.database.modifiers.binaries
import app.keemobile.kotpass.database.modifiers.modifyBinaries
import app.keemobile.kotpass.database.modifiers.modifyContent
import app.keemobile.kotpass.cryptography.EncryptedValue
import app.keemobile.kotpass.models.BinaryData
import app.keemobile.kotpass.models.BinaryReference
import app.keemobile.kotpass.models.CustomDataValue
import app.keemobile.kotpass.models.Entry
import app.keemobile.kotpass.models.EntryFields
import app.keemobile.kotpass.models.EntryValue
import app.keemobile.kotpass.models.Group
import app.keemobile.kotpass.models.Meta
import app.keemobile.kotpass.models.TimeData
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.time.Instant
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okio.ByteString
import okio.ByteString.Companion.toByteString

/**
 * 压缩炸弹 KDBX（206KB 文件解压出 200MB XML）解码时，kotpass 分配解压字符串失败抛 OutOfMemoryError。
 * decodeResult 只 catch Exception，OOM 会冒到主线程 FATAL EXCEPTION 闪退（导入/同步/解锁路径都会）。
 * 这里把 OOM 转成 KdbxException，让既有 catch (e: Exception) 提示错误而不是崩溃。
 */
internal inline fun <T> guardKdbxDecodeMemory(block: () -> T): T = try {
    block()
} catch (e: OutOfMemoryError) {
    throw KdbxVault.KdbxException("KDBX 内容过大，解压后超出本机可用内存，已拒绝打开", e)
}

/**
 * 大库编码导出/同步上传时 kotpass 分配内存失败抛 OutOfMemoryError；encode 调用方只 catch Exception，
 * OOM 会冒到主线程 FATAL EXCEPTION 闪退（导出、同步、改主密码路径都会）。
 * 同样转成 KdbxException，让既有 catch (e: Exception) 提示错误而不是崩溃。
 */
internal inline fun <T> guardKdbxEncodeMemory(block: () -> T): T = try {
    block()
} catch (e: OutOfMemoryError) {
    throw KdbxVault.KdbxException("KDBX 内容过大，编码导出时超出本机可用内存，已拒绝导出", e)
}

/**
 * Vault ↔ KDBX（KeePass 2.x / KDBX4 + Argon2d）双向转换。
 *
 * 字段约定（对齐 Monica/Keyguard 的兼容思路）：
 * - 标准字段：Title / UserName / Password(加密) / URL / Notes / otp(加密的 otpauth:// URI)
 * - 兼容旧版 PassVault 的 TOTP 字段，Steam 保留 steam:// 表示
 * - 保留字段：PV_* 元数据写入 entry customData（KDBX 4.1），不占自定义字段；
 *   读取兼容旧版写在字符串字段的 PV_*
 * - 笔记图片：正文 ![](monica-image://<id>) 引用，图片本体作为 KDBX 附件（img-<id>）随文件同步
 * - 分组：根组 PassVault 下按类型分 密码 / 笔记 / 其他
 */
object KdbxVault {

    const val FIELD_ID = "PV_Id"
    const val FIELD_TYPE = "PV_Type"
    const val FIELD_FAVORITE = "PV_Favorite"
    const val FIELD_CREATED_AT = "PV_CreatedAt"
    const val FIELD_UPDATED_AT = "PV_UpdatedAt"
    const val FIELD_DATA = "PV_Data"
    private const val DATA_NOTE_ORDER = "_pvNoteOrder"
    private const val DATA_ENTRIES = "_pvEntries"
    const val FIELD_DELETED = "PV_Deleted"
    const val TRASH_GROUP = "回收站"
    const val FIELD_TOTP = "TOTP"
    private const val FIELD_OTP = "otp"
    private const val FIELD_PV_OTP_SOURCE = "PV_OtpSource"
    const val ROOT_GROUP = "PassVault"
    const val IMAGE_REF_PREFIX = "monica-image://"
    const val IMAGE_BINARY_PREFIX = "img-"
    const val ATT_BINARY_PREFIX = "att-"

    // 元数据仅记录内置敏感字段实际使用的 KDBX 键名，不保存值。
    private const val PROTECTED_KEY_PREFIX = "PV_Protected_"
    private val protectedTypeFields = mapOf(
        "card" to listOf("cardNumber", "cvv", "pin"),
        "bank" to listOf("accountNumber"),
        "identity" to listOf("documentNumber"),
    )
    private val passwordTypes = setOf("password", "card", "bank", "identity")

    private val reservedKeys = setOf(
        basicKey(BasicField.Title), basicKey(BasicField.UserName), basicKey(BasicField.Password),
        basicKey(BasicField.Url), basicKey(BasicField.Notes), FIELD_OTP, FIELD_TOTP,
        FIELD_ID, FIELD_TYPE, FIELD_FAVORITE, FIELD_CREATED_AT, FIELD_UPDATED_AT, FIELD_DATA,
        FIELD_DELETED, FIELD_PV_OTP_SOURCE,
    )

    fun isReservedField(key: String) = key in reservedKeys

    /** KDBX 文件头：03 D9 A2 9A + 版本号 */
    fun isKdbx(bytes: ByteArray): Boolean =
        bytes.size > 8 && bytes[0] == 0x03.toByte() && bytes[1] == 0xD9.toByte() &&
            bytes[2] == 0xA2.toByte() && bytes[3] == 0x9A.toByte()

    open class KdbxException(message: String, cause: Throwable? = null) : Exception(message, cause)
    class KdbxBadPassword(message: String = "KDBX 主密码不正确") : KdbxException(message)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun basicKey(f: BasicField): String = f()

    // ---------- 导出：Vault → KDBX ----------

    fun encode(vault: Vault, password: String): ByteArray = guardKdbxEncodeMemory { encodeInner(vault, password) }

    private fun encodeInner(vault: Vault, password: String): ByteArray {
        val creds = Credentials.from(EncryptedValue.fromString(password))
        val db = KeePassDatabase.Ver4x.create(
            rootName = ROOT_GROUP,
            meta = Meta(),
            credentials = creds,
        )

        val binaries = linkedMapOf<ByteString, BinaryData>()
        val imgStore = NoteImages

        fun entryUuid(item: VaultItem): UUID = try {
            UUID.fromString(item.id)
        } catch (_: Exception) {
            UUID.nameUUIDFromBytes(item.id.toByteArray())
        }

        fun buildEntryFor(raw: VaultItem): Entry {
            // KDBX 写入会静默丢弃 XML 1.0 非法控制字符：编码前统一清洗，保证输出合法且与内存一致
            val item = raw.sanitized()
            val f = item.fields
            val notes = if (item.type == "note") f["content"].orEmpty() else f["notes"].orEmpty()
            // PassVault 元数据：写进 entry customData（KDBX 4.1），其他客户端的自定义字段列表看不到
            val entryMeta = linkedMapOf<String, CustomDataValue>()
            fun putMeta(key: String, value: String) {
                entryMeta[sanitizeXmlText(key)] = CustomDataValue(sanitizeXmlText(value), Instant.ofEpochMilli(item.updatedAt))
            }
            val standard = setOf("username", "password", "url", "notes", "content", "totpSecret")
            // 对齐扩展 kdbx.js encode 的 extra 过滤（只跳过 null/空串）：NBSP/BOM-only 自定义字段保留
            val extra = f.filterKeys { it !in standard && it != DATA_NOTE_ORDER && it != DATA_ENTRIES }
                .filterValues { it.isNotEmpty() }.toMutableMap()
            item.noteOrder?.let { extra[DATA_NOTE_ORDER] = it.toString() }
            val totpSecret = f["totpSecret"].orEmpty()

            val imageRefs = mutableListOf<BinaryReference>()
            if (item.type == "note") {
                for (imageId in extractImageIds(notes)) {
                    val bytes = imgStore.read(imageId) ?: continue
                    // 上传前把旧数据里的 PNG 转成 WebP（q90，更小），并写回本机避免每次同步重复压缩
                    val compressed = ImageCompress.pngToWebp(bytes)
                    val finalBytes = if (compressed != null) {
                        runCatching { imgStore.write(imageId, compressed) }
                        compressed
                    } else {
                        bytes
                    }
                    val bs = finalBytes.toByteString()
                    binaries[bs] = BinaryData.Uncompressed(memoryProtection = false, rawContent = finalBytes)
                    imageRefs += BinaryReference(bs, "$IMAGE_BINARY_PREFIX${sanitizeXmlText(imageId)}")
                }
                // 附件（文件/文档）：att-<id>:<文件名>（导入/下载时已把 PNG 图片附件转成 WebP）
                for (att in NoteAtts.parse(f["atts"])) {
                    val bytes = NoteFiles.read(com.passvault.app.App.appContext, att.id) ?: continue
                    val bs = bytes.toByteString()
                    binaries[bs] = BinaryData.Uncompressed(memoryProtection = false, rawContent = bytes)
                    imageRefs += BinaryReference(bs, "$ATT_BINARY_PREFIX${att.id}:${sanitizeXmlText(att.name)}")
                }
            }

            val fields = linkedMapOf<String, EntryValue>()
            fields[basicKey(BasicField.Title)] = EntryValue.Plain(item.title)
            fields[basicKey(BasicField.UserName)] = EntryValue.Plain(f["username"].orEmpty())
            fields[basicKey(BasicField.Password)] = EntryValue.Encrypted(EncryptedValue.fromString(f["password"].orEmpty()))
            fields[basicKey(BasicField.Url)] = EntryValue.Plain(f["url"].orEmpty())
            fields[basicKey(BasicField.Notes)] = EntryValue.Plain(notes)
            // 对齐扩展 kdbx.js encode：`if (totpSecret.trim())`（JS trim：BOM/NBSP 算空白，U+001C–1F 不算）
            if (!JsText.isBlank(totpSecret)) {
                val isSteam = totpSecret.startsWith("steam://", true)
                val value = if (isSteam) totpSecret else totpToOtpauth(totpSecret, item.title)
                val protectedOtp = EntryValue.Encrypted(EncryptedValue.fromString(value))
                fields[FIELD_TOTP] = protectedOtp
                if (!isSteam) {
                    fields[FIELD_OTP] = protectedOtp
                    putMeta(FIELD_PV_OTP_SOURCE, FIELD_OTP)
                }
            }
            // 直接写入 KDBX String。旧库可能包含重名或保留名，分配后缀以免覆盖原值。
            fun putField(base: String, value: String, secret: Boolean): String {
                var key = base
                var suffix = 2
                while (isReservedField(key) || key in fields) key = "$base (${suffix++})"
                fields[key] = if (secret) EntryValue.Encrypted(EncryptedValue.fromString(value))
                    else EntryValue.Plain(value)
                return key
            }
            for (field in item.entries) {
                putField(field.key.ifBlank { "自定义字段" }, field.value, field.secret)
            }
            // 先保留同名自定义字段；内置值只写一次受保护字符串，不再放进 PV_Data。
            for (key in protectedTypeFields[item.type].orEmpty()) {
                val value = extra.remove(key) ?: continue
                putMeta("$PROTECTED_KEY_PREFIX$key", putField(key, value, secret = true))
            }
            // PassVault 元数据全部放 entry customData（KDBX 4.1），不占自定义字段——
            // 其他 KeePass 客户端的「自定义字段」界面不会出现这些 PV_* 键。
            putMeta(FIELD_ID, item.id)
            putMeta(FIELD_TYPE, item.type)
            putMeta(FIELD_FAVORITE, if (item.favorite) "1" else "0")
            if (item.deleted) putMeta(FIELD_DELETED, "1")
            putMeta(FIELD_CREATED_AT, item.createdAt.toString())
            putMeta(FIELD_UPDATED_AT, item.updatedAt.toString())
            if (extra.isNotEmpty()) putMeta(FIELD_DATA, json.encodeToString(extra))

            return Entry(
                uuid = entryUuid(item),
                icon = if (item.type == "note") PredefinedIcon.Note else PredefinedIcon.Key,
                times = TimeData(
                    creationTime = Instant.ofEpochMilli(if (item.createdAt > 0) item.createdAt else item.updatedAt),
                    lastModificationTime = Instant.ofEpochMilli(item.updatedAt),
                    lastAccessTime = Instant.ofEpochMilli(item.updatedAt),
                    locationChanged = Instant.ofEpochMilli(item.updatedAt),
                    expiryTime = null,
                ),
                fields = EntryFields(fields),
                tags = item.tags,
                binaries = imageRefs,
                customData = entryMeta,
            )
        }

        fun groupOf(name: String, icon: PredefinedIcon, pick: (VaultItem) -> Boolean): Group {
            val entries = vault.items.filter { !it.deleted && pick(it) }.map { buildEntryFor(it) }
            return Group(
                uuid = UUID.randomUUID(),
                name = name,
                icon = icon,
                entries = entries,
            )
        }

        // 保留 PV_Deleted 以便旧版 PassVault 也能同步删除。
        val trash = Group(
            uuid = UUID.randomUUID(),
            name = TRASH_GROUP,
            icon = PredefinedIcon.TrashBin,
            entries = vault.items.filter { it.deleted }.map { buildEntryFor(it) },
        )
        val root = Group(
            uuid = UUID.randomUUID(),
            name = ROOT_GROUP,
            icon = PredefinedIcon.Archive,
            groups = listOf(
                // 未知 type 归入「其他」组（对齐扩展 kdbx.js：非密码/笔记/删除的条目一律进其他组，不能丢）
                groupOf("密码", PredefinedIcon.Key) { it.type in passwordTypes },
                groupOf("笔记", PredefinedIcon.Note) { it.type == "note" },
                groupOf("其他", PredefinedIcon.Package) { it.type !in passwordTypes && it.type != "note" },
                trash,
            ),
        )

        var modified = db.modifyContent {
            copy(group = root, meta = meta.copy(recycleBinEnabled = true, recycleBinUuid = trash.uuid))
        }
        if (binaries.isNotEmpty()) {
            modified = modified.modifyBinaries { current ->
                val merged = linkedMapOf<ByteString, BinaryData>()
                merged.putAll(current)
                merged.putAll(binaries)
                merged
            }
        }
        val out = ByteArrayOutputStream()
        modified.encode(out)
        return out.toByteArray()
    }

    // ---------- 导入：KDBX → Vault ----------

    /** KDF 参数安全上限：防恶意 KDBX 用极端参数让打开者卡死/吃满内存（Argon2 I=10^9 实测扩展 >6s 不返回） */
    internal object KdfLimits {
        const val ARGON2_ITERATIONS = 200L
        const val ARGON2_MEMORY_BYTES = 512L * 1024 * 1024
        const val ARGON2_PARALLELISM = 16L
        const val ROUNDS = 10_000_000L
    }

    internal fun assertSafeKdf(bytes: ByteArray) {
        if (bytes.size < 12) return
        val bb = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        if (bb.getInt(0) != 0x9aa2d903.toInt()) return
        val sig2 = bb.getInt(4)
        val major = bb.getShort(10).toInt() and 0xffff
        if (sig2 == 0xb54bfb67.toInt() && major >= 4) {
            var pos = 12
            while (pos + 5 <= bytes.size) {
                val id = bytes[pos].toInt() and 0xff
                val size = bb.getInt(pos + 1)
                if (size < 0) return
                val start = pos + 5
                val endL = start.toLong() + size
                if (endL > bytes.size) return
                if (id == 11) {
                    checkVariantDict(bytes, bb, start, endL.toInt())
                    return
                }
                if (id == 0) return
                pos = endL.toInt()
            }
            return
        }
        // KDBX 3.x（含 3.1：与 KDBX4 同签名 0xb54bfb67 但 major=3）：头部字段 6 = TransformRounds（8 字节），
        // 字段 5 是 32 字节 TransformSeed——旧检查按字段 5 且只匹配 fb66/fb65 会漏掉 KDBX3.1 的 rounds 上限
        val isKdbx3 = sig2 == 0xb54bfb66.toInt() || sig2 == 0xb54bfb65.toInt() ||
            (sig2 == 0xb54bfb67.toInt() && major in 2..3)
        if (isKdbx3 && major >= 2) {
            var pos = 12
            while (pos + 3 <= bytes.size) {
                val id = bytes[pos].toInt() and 0xff
                val size = bb.getShort(pos + 1).toInt() and 0xffff
                val start = pos + 3
                val end = start + size
                if (end > bytes.size) return
                if (id == 6 && size >= 8) {
                    val rounds = bb.getLong(start)
                    if (rounds < 0 || rounds > KdfLimits.ROUNDS) {
                        throw KdbxException("KDBX 的 KDF 参数超出安全上限（TransformRounds=$rounds），已拒绝打开")
                    }
                    return
                }
                if (id == 0) return
                pos = end
            }
        }
    }

    private fun checkVariantDict(bytes: ByteArray, bb: java.nio.ByteBuffer, start: Int, end: Int) {
        var p = start + 2
        while (p + 1 <= end) {
            val type = bytes[p].toInt() and 0xff
            p += 1
            if (type == 0) break
            if (p + 4 > end) break
            val keyLen = bb.getInt(p)
            p += 4
            if (keyLen < 0 || p + keyLen > end) break
            val key = String(bytes, p, keyLen, Charsets.UTF_8)
            p += keyLen
            if (p + 4 > end) break
            val valLen = bb.getInt(p)
            p += 4
            if (valLen < 0 || p + valLen > end) break
            val valStart = p
            p += valLen
            if (valLen == 8 && type == 5) {
                val v = bb.getLong(valStart)
                if (v < 0) throw KdbxException("KDBX 的 KDF 参数超出安全上限（$key=$v），已拒绝打开")
                when (key) {
                    "I" -> if (v > KdfLimits.ARGON2_ITERATIONS) throw KdbxException("KDBX 的 KDF 参数超出安全上限（Argon2 迭代 $v），已拒绝打开")
                    "M" -> if (v > KdfLimits.ARGON2_MEMORY_BYTES) throw KdbxException("KDBX 的 KDF 参数超出安全上限（Argon2 内存 $v 字节），已拒绝打开")
                    "R" -> if (v > KdfLimits.ROUNDS) throw KdbxException("KDBX 的 KDF 参数超出安全上限（PBKDF2 迭代 $v），已拒绝打开")
                }
            }
            if (valLen == 4 && type == 4 && key == "P") {
                val v = bb.getInt(valStart).toLong() and 0xffffffffL
                if (v > KdfLimits.ARGON2_PARALLELISM) throw KdbxException("KDBX 的 KDF 参数超出安全上限（Argon2 并行度 $v），已拒绝打开")
            }
        }
    }


    /** 重复 UUID 的条目（异常/手工构造的 KDBX）不能互相覆盖：后出现的按 #2、#3 顺序拿确定性新 id（与扩展端一致、重复导入幂等） */
    internal fun uniqueId(base: String, used: MutableSet<String>): String {
        if (used.add(base)) return base
        var n = 2
        while (!used.add("$base#$n")) n++
        return "$base#$n"
    }

    /** decode 的结果：条目列表 + 因损坏/落盘失败被跳过的条目 id（对同步而言这些 id 未知，绝不能当「远端已删除」） */
    class DecodeResult(val vault: Vault, val skippedIds: Set<String>)

    fun decode(bytes: ByteArray, password: String): Vault = decodeResult(bytes, password).vault

    fun decodeResult(bytes: ByteArray, password: String): DecodeResult =
        guardKdbxDecodeMemory { decodeResultInner(bytes, password) }

    private fun decodeResultInner(bytes: ByteArray, password: String): DecodeResult {
        assertSafeKdf(bytes)
        val db = try {
            KeePassDatabase.decode(ByteArrayInputStream(bytes), Credentials.from(EncryptedValue.fromString(password)))
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            val cls = e.javaClass.name
            // 按 kotpass 异常类型分类：FormatError=文件格式/内容损坏（如正文篡改 HMAC 校验失败），
            // 不能只靠 message 关键词——"HMAC for block 0 does not match" 含 "MAC" 会被误判为主密码错误
            if (cls.startsWith("app.keemobile.kotpass.errors.FormatError")) {
                throw KdbxException("KDBX 解析失败：$msg", e)
            }
            if (cls.startsWith("app.keemobile.kotpass.errors.CryptoError") ||
                msg.contains("password", true) || msg.contains("credentials", true) ||
                msg.contains("MAC", true) || msg.contains("cipher", true) ||
                msg.contains("integrity", true) || msg.contains("padding", true) || msg.contains("key", true)
            ) {
                throw KdbxBadPassword()
            }
            throw KdbxException("KDBX 解析失败：$msg", e)
        }
        val allBinaries = db.binaries
        val items = mutableListOf<VaultItem>()
        val skippedIds = mutableSetOf<String>()
        val usedIds = mutableSetOf<String>()

        val meta = db.content.meta
        val trashUuid = meta.recycleBinUuid?.takeIf { meta.recycleBinEnabled && it != UUID(0, 0) }

        fun walk(group: Group, inTrash: Boolean, parentTrashMovedAt: Long?) {
            val trash = inTrash || group.uuid == trashUuid
            // 子组的移动时间可代表整组删除，回收站本身的创建时间与条目无关。
            val trashMovedAt = if (inTrash) {
                listOfNotNull(parentTrashMovedAt, group.times?.locationChanged?.toEpochMilli()).maxOrNull()
            } else null
            for (entry in group.entries) {
                try {
                    val item = entryToItem(entry, allBinaries, trash, trashMovedAt)
                    val uid = uniqueId(item.id, usedIds)
                    items += if (uid == item.id) item else item.copy(id = uid)
                } catch (e: Exception) {
                    // 单条损坏不阻塞整体，但必须把它的 id 带回去：同步合并时这个 id 是「远端未知」，
                    // 不能当成「远端已删除」把本地对应条目连带附件清掉。
                    val id = entry.customData[FIELD_ID]?.value ?: entry.fields[FIELD_ID]?.content.orEmpty()
                    (id.ifBlank { entry.uuid.toString() }).let { skippedIds += it }
                    AppLog.log("kdbx", "跳过无法解析的条目 ${entry.uuid}: ${e.message}")
                }
            }
            for (child in group.groups) walk(child, trash, trashMovedAt)
        }
        walk(db.content.group, false, null)

        return DecodeResult(Vault(rev = 1, updatedAt = System.currentTimeMillis(), items = items.toMutableList()), skippedIds)
    }

    private fun entryToItem(
        entry: Entry,
        binaries: Map<ByteString, BinaryData>,
        inTrash: Boolean,
        trashMovedAt: Long?,
    ): VaultItem {
        fun text(key: String): String = entry.fields[key]?.content.orEmpty()

        // PassVault 元数据：新版写在 entry customData；旧版 PassVault 写的是字符串字段，保留兜底。
        fun pv(key: String): String =
            entry.customData[key]?.value ?: entry.fields[key]?.content.orEmpty()

        val id = pv(FIELD_ID).ifBlank { entry.uuid.toString() }
        val title = text(basicKey(BasicField.Title))
        val notes = text(basicKey(BasicField.Notes))
        // 对齐扩展 kdbx.js entryToItem：customData(PV_Type) || ((notes && !password && !UserName) ? 'note' : 'password')
        // 只用空串判断（JS falsy），不做空白判定
        val rawType = pv(FIELD_TYPE).ifEmpty {
            when {
                notes.isNotEmpty() && text(basicKey(BasicField.Password)).isEmpty() &&
                    text(basicKey(BasicField.UserName)).isEmpty() -> "note"
                else -> "password"
            }
        }
        // 通行密钥功能已移除：旧条目保留数据，按自定义条目展示
        val type = if (rawType == "passkey") "custom" else rawType
        // 对齐扩展 kdbx.js entryToItem：JSON.parse(raw) || {}，逐键 JS String(v)、null 跳过；_pvNoteOrder 取 JS Number
        val pvData = try {
            parsePvData(pv(FIELD_DATA))
        } catch (_: Exception) {
            PvData(emptyMap(), null)
        }
        val dataExtra: Map<String, String> = pvData.fields

        val fields = linkedMapOf<String, String>()
        fields["username"] = text(basicKey(BasicField.UserName))
        fields["password"] = text(basicKey(BasicField.Password))
        fields["url"] = text(basicKey(BasicField.Url))
        if (type == "note") {
            fields["content"] = notes
            fields["isMarkdown"] = "1"
        } else if (notes.isNotEmpty()) {
            fields["notes"] = notes
        }
        val otp = text(FIELD_OTP)
        val legacyOtp = text(FIELD_TOTP)
        val hasPairedOtp = pv(FIELD_PV_OTP_SOURCE) == FIELD_OTP
        // 对于本应用写出两份字段的条目，外部删除 otp 应同时忽略旧版兼容值。
        val totpField = if (hasPairedOtp) otp else otp.ifBlank { legacyOtp }
        if (totpField.isNotEmpty()) fields["totpSecret"] = otpauthToSecret(totpField)
        val legacyEntries: List<FieldEntry> = try {
            val raw = dataExtra[DATA_ENTRIES]
            if (raw != null && raw.isNotEmpty()) json.decodeFromString<List<FieldEntry>>(raw) else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        for ((k, v) in dataExtra) {
            if (k != DATA_NOTE_ORDER && k != DATA_ENTRIES) fields[k] = v
        }
        for (k in fields.keys.toList()) {
            // 对齐扩展 kdbx.js decode：只删 null/空串（`fields[k] == null || fields[k] === ''`）；
            // BOM/NBSP-only 等非空字段保留（扩展 kdbx-roundtrip [15] r43-bom-protected：BOM-only 密码解码保留、再保存幂等）。
            // plain 字段（username/url/notes/content）的 JS trim 由 sanitized() 与扩展 normalizeVault 负责，不在 decode 里做。
            if (fields[k].isNullOrEmpty()) fields.remove(k)
        }

        // 笔记图片/附件落盘（正文 monica-image:// 引用本地文件渲染；附件记入 fields["atts"]）
        if (type == "note") {
            val attList = mutableListOf<NoteAtts.Att>()
            for (ref in entry.binaries) {
                when {
                    ref.name.startsWith(IMAGE_BINARY_PREFIX) -> {
                        val imageId = ref.name.removePrefix(IMAGE_BINARY_PREFIX)
                        binaries[ref.hash]?.let { data ->
                            val raw = data.getContent()
                            // 下载落盘时也把 PNG 转 WebP（q90，本机存储更小，下次上传也是压缩后的）
                            NoteImages.write(imageId, ImageCompress.pngToWebp(raw) ?: raw)
                        }
                    }
                    ref.name.startsWith(ATT_BINARY_PREFIX) -> {
                        val body = ref.name.removePrefix(ATT_BINARY_PREFIX)
                        val sep = body.indexOf(':')
                        if (sep > 0) {
                            val attId = body.substring(0, sep)
                            val attName = body.substring(sep + 1)
                            binaries[ref.hash]?.let { data ->
                                val raw = data.getContent()
                                val compressed = ImageCompress.pngToWebp(raw)
                                NoteFiles.write(com.passvault.app.App.appContext, attId, compressed ?: raw)
                                attList += NoteAtts.Att(
                                    attId,
                                    if (compressed != null) ImageCompress.compressedName(attName) else attName,
                                )
                            }
                        }
                    }
                }
            }
            if (attList.isNotEmpty()) {
                fields["atts"] = NoteAtts.encode(attList)
            }
        }

        val item = VaultItem(id = id)
        item.type = type
        item.title = title.ifBlank { "未命名" }
        item.favorite = pv(FIELD_FAVORITE) == "1"
        val markedDeleted = pv(FIELD_DELETED) == "1"
        item.deleted = markedDeleted || inTrash
        item.tags = entry.tags
        item.createdAt = pv(FIELD_CREATED_AT).toLongOrNull()
            ?: (entry.times?.creationTime?.toEpochMilli() ?: System.currentTimeMillis())
        val passVaultUpdatedAt = pv(FIELD_UPDATED_AT).toLongOrNull()
        val recycledAt = if (inTrash) {
            listOfNotNull(entry.times?.locationChanged?.toEpochMilli(), trashMovedAt).maxOrNull()
        } else null
        val kdbxUpdatedAt = listOfNotNull(entry.times?.lastModificationTime?.toEpochMilli(), recycledAt).maxOrNull()
        val externalOtpChange = hasPairedOtp && (otp.isBlank() || legacyOtp.isNotBlank() && otp != legacyOtp)
        val externalTrashMove = inTrash && !markedDeleted && recycledAt != null
        item.updatedAt = when {
            passVaultUpdatedAt == null -> kdbxUpdatedAt ?: System.currentTimeMillis()
            kdbxUpdatedAt != null && kdbxUpdatedAt > passVaultUpdatedAt -> kdbxUpdatedAt
            // 用外部字段变化区分同一秒内先后发生的编辑和删除。
            (externalOtpChange || externalTrashMove) && kdbxUpdatedAt != null &&
                Math.floorDiv(kdbxUpdatedAt, 1000L) == Math.floorDiv(passVaultUpdatedAt, 1000L) &&
                passVaultUpdatedAt < Long.MAX_VALUE -> passVaultUpdatedAt + 1
            else -> passVaultUpdatedAt
        }
        item.noteOrder = pvData.noteOrder
        // 外部客户端的字段和保护状态优先。旧版只在 PV_Data 内存放 _pvEntries。
        val customKeys = entry.fields.keys.filterNot(::isReservedField).toMutableSet()
        // 只还原带映射的内置字段；旧库 PV_Data 和第三方同名自定义字段仍走原逻辑。
        for (key in protectedTypeFields[type].orEmpty()) {
            val actualKey = entry.customData["$PROTECTED_KEY_PREFIX$key"]?.value ?: continue
            if (customKeys.remove(actualKey)) fields[key] = text(actualKey)
        }
        for (key in customKeys) {
            val value = entry.fields[key] ?: continue
            item.entries.add(FieldEntry(key, value.content, value is EntryValue.Encrypted))
        }
        // 对齐扩展：legacy key 的空白判定走 JS trim（JsText.isBlank）
        item.entries.addAll(legacyEntries.filter { !JsText.isBlank(it.key) && it.key !in customKeys })
        item.fields.putAll(fields)
        return item
    }

    private data class PvData(val fields: Map<String, String>, val noteOrder: Long?)

    /**
     * 解析 PV_Data（对齐扩展 kdbx.js entryToItem：`JSON.parse(raw) || {}`）：
     * 对象逐键取值；数组/字符串按 JS Object.keys 的索引键（"0","1"…）；null 值跳过；值按 JS String(v) 转字符串；
     * `_pvNoteOrder` 按 JS Number(v) 取整（扩展 normalizeVaultItemTop 的 Math.trunc）。
     */
    private fun parsePvData(raw: String): PvData {
        if (raw.isEmpty()) return PvData(emptyMap(), null)
        val el = try {
            Json.parseToJsonElement(raw)
        } catch (_: Exception) {
            return PvData(emptyMap(), null)
        }
        val fields = LinkedHashMap<String, String>()
        var noteOrder: Long? = null
        fun put(k: String, v: JsonElement) {
            if (v is JsonNull) return
            if (k == DATA_NOTE_ORDER) {
                noteOrder = jsNoteOrder(v)
                return
            }
            fields[k] = Interop.jsString(v)
        }
        when (el) {
            is JsonObject -> for ((k, v) in el) put(k, v)
            is JsonArray -> el.forEachIndexed { i, v -> put(i.toString(), v) }
            is JsonPrimitive -> if (el.isString) el.content.forEachIndexed { i, c -> fields[i.toString()] = c.toString() }
            else -> {}
        }
        return PvData(fields, noteOrder)
    }

    /** 扩展 decode 的 `const n = Number(noteOrder); Number.isFinite(n)` + normalizeVaultItemTop 的 Math.trunc */
    private fun jsNoteOrder(v: JsonElement): Long? {
        if (v is JsonNull) return null
        if (v is JsonPrimitive && v.isString && v.content.isEmpty()) return null
        val n = when (v) {
            is JsonPrimitive -> when {
                v.isString -> JsText.stringToNumber(v.content)
                v.booleanOrNull != null -> if (v.booleanOrNull == true) 1.0 else 0.0
                else -> v.content.toDoubleOrNull() ?: Double.NaN
            }
            is JsonArray -> JsText.stringToNumber(Interop.jsString(v))
            else -> Double.NaN
        }
        if (!n.isFinite()) return null
        return n.toLong()
    }

    // ---------- TOTP 互转：PassVault 存裸 Base32 种子，KeePass 惯例 otpauth:// URI ----------

    fun totpToOtpauth(secret: String, title: String): String {
        // 与扩展 totp.toOtpauth 一致：先 JS trim 再判断是否已是 otpauth/steam（BOM 算空白、U+001C–1F 不算）
        val sec = JsText.trim(secret)
        if (sec.startsWith("otpauth://", true) || sec.startsWith("steam://", true)) return sec
        // label 编码与扩展端 encodeURIComponent（Bitwarden 官方 JS 实现）逐字节一致：
        // URLEncoder 是表单编码（空格→+、! ' ( ) ~ 被编码），其他客户端按 URI 解码会看到字面 + 或过度编码
        val label = java.net.URLEncoder.encode(title.ifEmpty { "PassVault" }, "UTF-8")
            .replace("+", "%20")
            .replace("%21", "!")
            .replace("%27", "'")
            .replace("%28", "(")
            .replace("%29", ")")
            .replace("%7E", "~")
        return "otpauth://totp/$label?secret=${JsText.removeWhitespace(sec).uppercase(Locale.ROOT)}"
    }

    fun otpauthToSecret(v: String): String = com.passvault.app.crypto.Totp.normalizeSecret(v)

    /** 扫码/粘贴的 2FA 密钥是否像 TOTP 密钥：Steam 令牌或纯 Base32（至少 8 位）。
     *  任意二维码文本不能直接当密钥——不然扫错码会得到一个「看起来正常」的错误验证码。 */
    fun isPlausibleTotpSecret(secret: String): Boolean {
        val s = JsText.trim(secret)
        if (s.startsWith("steam://", true)) return s.length > "steam://".length + 6
        val clean = s.uppercase().replace(" ", "").replace("=", "")
        // 16 位 Base32 是常见 TOTP 密钥的最小长度（80bit）；太短的多半是扫到了普通文本
        return clean.length >= 16 && clean.all { it in "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567" }
    }

    /** 笔记正文里的图片引用 id */
    fun extractImageIds(content: String): List<String> =
        // 字符类排除 [ 和 ]，图片 id 也排除 [ ]：未闭合的 `![a](monica-image://x` 重复出现时，
        // `[^)\s]+` 能越过下一个 `![` 一路扫到串尾 → O(n²)（420KB 卡 72 秒）；`[` 作为停止符把匹配限制在一段内
        Regex("!\\[[^\\[\\]]*\\]\\($IMAGE_REF_PREFIX([^\\)${JsText.JS_WS}\\[\\]]+)\\)").findAll(content)
            .mapNotNull { it.groupValues.getOrNull(1) }
            .map { JsText.trim(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
}
