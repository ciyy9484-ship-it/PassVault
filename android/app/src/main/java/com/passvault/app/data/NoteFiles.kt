package com.passvault.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.SecureRandom

/**
 * 笔记附件（文件/图片/文档）本地存储：
 * 字节存 filesDir/notes/att-<id>，元数据（id+文件名）存在条目 fields["atts"] JSON；
 * KDBX 同步时以附件 att-<id>:<文件名> 随文件走。
 */
object NoteFiles {

    private const val PREFIX = "att-"

    fun dir(ctx: Context): File {
        val d = File(ctx.filesDir, "notes")
        if (!d.exists()) d.mkdirs()
        return d
    }

    /** 媒体文件名的 id 段：非 [A-Za-z0-9_-] 字符替换成 _（NoteImages 同规则）；GC 比较引用时也要用同一规则 */
    internal fun safeId(id: String): String = id.replace(Regex("[^A-Za-z0-9_-]"), "_")

    fun fileFor(ctx: Context, id: String): File {
        return File(dir(ctx), "$PREFIX${safeId(id)}")
    }

    /** 分享文件名里的 id 段：不能带路径分隔符（id 来自 KDBX 引用名，恶意文件可控） */
    internal fun safeShareId(id: String): String =
        id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(12).ifBlank { "att" }

    /** 新附件的本地 id；先登记进编辑草稿再落盘，见 App.importNoteAttachment */
    fun newId(): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
        val rnd = SecureRandom()
        return buildString { repeat(16) { append(alphabet[rnd.nextInt(alphabet.length)]) } }
    }

    fun read(ctx: Context, id: String): ByteArray? = try {
        fileFor(ctx, id).takeIf { it.exists() }?.let { MediaCrypto.decrypt(it.readBytes()) }
    } catch (_: Exception) {
        null
    }

    fun write(ctx: Context, id: String, bytes: ByteArray) {
        // 同步导入路径不限大小（KDBX 里已有的附件不能因为上限被丢弃）；用户新增走 readForImport() 的 25MB 限制
        fileFor(ctx, id).writeBytes(MediaCrypto.encrypt(bytes))
    }

    fun remove(ctx: Context, id: String) {
        try { fileFor(ctx, id).delete() } catch (_: Exception) {}
    }

    /**
     * 打开/分享用：先把密文解密到 cache 目录，再返回 FileProvider Uri。
     * 解密要读整个文件，调用方放 IO 线程；明文副本在回到前台/启动时由 App.clearShareCache 清掉。
     */
    fun providerUri(ctx: Context, id: String, name: String): Uri {
        val bytes = read(ctx, id) ?: throw IllegalStateException("附件不存在")
        val shareDir = File(ctx.cacheDir, "notes_share").apply { mkdirs() }
        val safeName = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80).ifBlank { "file" }
        val out = File(shareDir, "${safeShareId(id)}-$safeName")
        out.writeBytes(bytes)
        return androidx.core.content.FileProvider.getUriForFile(
            ctx,
            ctx.packageName + ".files",
            out,
        )
    }

    private const val MAX_ATTACHMENT_BYTES = 25 * 1024 * 1024

    /**
     * 从系统选择器读附件：返回 (原文件名, 内容)。
     * 超过 25MB、空文件或读取失败返回 null。会阻塞读盘，调用方放 IO 线程。
     */
    fun readForImport(ctx: Context, uri: Uri): Pair<String, ByteArray>? {
        return try {
            val name = queryName(ctx, uri) ?: "file"
            // 先问大小再读内容：选到超大文件时不要先把整个文件读进内存
            val declared = runCatching {
                ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            }.getOrDefault(-1L)
            if (declared > MAX_ATTACHMENT_BYTES) return null
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { readUpTo(it, MAX_ATTACHMENT_BYTES) }
                ?: return null
            if (bytes.isEmpty() || bytes.size > MAX_ATTACHMENT_BYTES) return null
            // 图片附件（PNG）转 WebP（q90，保持原分辨率）：体积更小，文件名扩展名同步改成 .webp
            if (isImage(name) && ImageCompress.isPng(bytes)) {
                val compressed = ImageCompress.pngToWebp(bytes)
                if (compressed != null) return ImageCompress.compressedName(name) to compressed
            }
            name to bytes
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 最多读到 max + 一个缓冲区为止：多读出来的部分只用来判断是否超限，
     * 这样不需要先把整个大文件读完才发现超限。
     */
    internal fun readUpTo(input: InputStream, max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (out.size() <= max) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** 按扩展名判断附件是否为图片（与 mimeOf 的图片分支一致） */
    fun isImage(name: String): Boolean = mimeOf(name).startsWith("image/")

    fun mimeOf(name: String): String = when {
        name.endsWith(".pdf", true) -> "application/pdf"
        name.endsWith(".txt", true) -> "text/plain"
        name.endsWith(".md", true) -> "text/plain"
        name.endsWith(".png", true) -> "image/png"
        name.endsWith(".jpg", true) || name.endsWith(".jpeg", true) -> "image/jpeg"
        name.endsWith(".webp", true) -> "image/webp"
        name.endsWith(".zip", true) -> "application/zip"
        name.endsWith(".doc", true) || name.endsWith(".docx", true) ->
            "application/msword"
        name.endsWith(".xls", true) || name.endsWith(".xlsx", true) ->
            "application/vnd.ms-excel"
        else -> "application/octet-stream"
    }

    private fun queryName(ctx: Context, uri: Uri): String? = try {
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/')
    } catch (_: Exception) {
        null
    }
}

/** 条目 fields["atts"] 的 JSON 结构与操作 */
object NoteAtts {
    @kotlinx.serialization.Serializable
    data class Att(val id: String, val name: String)

    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    fun parse(json: String?): List<Att> = try {
        if (json.isNullOrBlank()) emptyList() else this.json.decodeFromString<List<Att>>(json)
    } catch (_: Exception) {
        emptyList()
    }

    fun encode(list: List<Att>): String = json.encodeToString(list)

    fun add(current: String?, att: Att): String = encode(parse(current) + att)

    fun remove(current: String?, id: String): String = encode(parse(current).filterNot { it.id == id })

}
