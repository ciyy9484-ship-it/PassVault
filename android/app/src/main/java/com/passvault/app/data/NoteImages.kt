package com.passvault.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.passvault.app.App
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom

/**
 * 笔记内嵌图片的本地存储（Monica 的 monica-image:// 方案）：
 * 图片按 id 存 filesDir/notes/<id>，正文里用 ![](monica-image://<id>) 引用；
 * KDBX 同步时以附件 img-<id> 随文件走。
 */
object NoteImages {

    private const val DIR = "notes"
    private val memory = LruCache<String, ImageBitmap>(24)

    /** 清空内存图片缓存（清空本机数据时调用） */
    fun clearMemory() {
        memory.evictAll()
    }

    /** 图片文件的规范化位置。 */
    private fun fileFor(ctx: android.content.Context, imageId: String): File =
        File(dir(ctx), "${imageId.replace(Regex("[^A-Za-z0-9_-]"), "_")}.png")

    /** 删除单张图片（条目被删除时，或元数据已保存后） */
    fun remove(imageId: String) {
        memory.remove(imageId)
        try {
            fileFor(App.appContext, imageId).delete()
        } catch (_: Exception) {
        }
    }

    fun dir(ctx: android.content.Context): File {
        val d = File(ctx.filesDir, DIR)
        if (!d.exists()) d.mkdirs()
        return d
    }

    /** 新图入库：压缩为 PNG，返回 imageId */
    fun save(ctx: android.content.Context, source: android.net.Uri): String? {
        return try {
            val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(ctx.contentResolver, source),
                ) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.isMutableRequired = false }
            } else {
                @Suppress("DEPRECATION")
                android.provider.MediaStore.Images.Media.getBitmap(ctx.contentResolver, source)
            } ?: return null
            val scaled = scaleDown(bitmap, 1080)
            val id = newId()
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.PNG, 88, out)
            write(id, out.toByteArray())
            id
        } catch (_: Exception) {
            null
        }
    }

    fun write(imageId: String, bytes: ByteArray) {
        val f = fileFor(App.appContext, imageId)
        f.parentFile?.mkdirs()
        f.writeBytes(MediaCrypto.encrypt(bytes))
        memory.remove(imageId)
    }

    fun read(imageId: String): ByteArray? = try {
        fileFor(App.appContext, imageId).takeIf { it.exists() }?.let { MediaCrypto.decrypt(it.readBytes()) }
    } catch (_: Exception) {
        null
    }

    fun load(imageId: String): ImageBitmap? {
        memory.get(imageId)?.let { return it }
        val bytes = read(imageId) ?: return null
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val img = bmp.asImageBitmap()
        memory.put(imageId, img)
        return img
    }

    private fun newId(): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
        val rnd = SecureRandom()
        return buildString { repeat(16) { append(alphabet[rnd.nextInt(alphabet.length)]) } }
    }

    private fun scaleDown(src: Bitmap, maxSide: Int): Bitmap {
        val w = src.width
        val h = src.height
        val scale = maxOf(w, h).coerceAtLeast(1).toFloat() / maxSide
        if (scale <= 1f) return src
        return Bitmap.createScaledBitmap(src, (w / scale).toInt().coerceAtLeast(1), (h / scale).toInt().coerceAtLeast(1), true)
    }
}
