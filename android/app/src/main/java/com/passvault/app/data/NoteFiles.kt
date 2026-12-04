package com.passvault.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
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

    /** 从系统选择器导入：返回 (id, 原文件名) */
    fun save(ctx: Context, uri: Uri): Pair<String, String>? {
        return try {
            val name = queryName(ctx, uri) ?: "file"
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            if (bytes.size > MAX_ATTACHMENT_BYTES) return null
            val id = newId()
            fileFor(ctx, id).writeBytes(MediaCrypto.encrypt(bytes))
            id to name
        } catch (_: Exception) {
            null
        }
    }

    fun fileFor(ctx: Context, id: String): File {
        val safe = id.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(dir(ctx), "$PREFIX$safe")
    }

    fun read(ctx: Context, id: String): ByteArray? = try {
        fileFor(ctx, id).takeIf { it.exists() }?.let { MediaCrypto.decrypt(it.readBytes()) }
    } catch (_: Exception) {
        null
    }

    fun write(ctx: Context, id: String, bytes: ByteArray) {
        // 同步导入路径不限大小（KDBX 里已有的附件不能因为上限被丢弃）；用户新增走 save() 的 25MB 限制
        fileFor(ctx, id).writeBytes(MediaCrypto.encrypt(bytes))
    }

    fun remove(ctx: Context, id: String) {
        try { fileFor(ctx, id).delete() } catch (_: Exception) {}
    }

    /** 打开/分享用：先把密文解密到 cache 目录，再返回 FileProvider Uri */
    fun providerUri(ctx: Context, id: String, name: String): Uri {
        val bytes = read(ctx, id) ?: throw IllegalStateException("附件不存在")
        val shareDir = File(ctx.cacheDir, "notes_share").apply { mkdirs() }
        val safeName = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80).ifBlank { "file" }
        val out = File(shareDir, "${id.take(12)}-$safeName")
        out.writeBytes(bytes)
        return androidx.core.content.FileProvider.getUriForFile(
            ctx,
            ctx.packageName + ".files",
            out,
        )
    }

    private const val MAX_ATTACHMENT_BYTES = 25 * 1024 * 1024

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

    private fun newId(): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
        val rnd = SecureRandom()
        return buildString { repeat(16) { append(alphabet[rnd.nextInt(alphabet.length)]) } }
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
