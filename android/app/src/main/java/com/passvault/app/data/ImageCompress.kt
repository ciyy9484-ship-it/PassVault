package com.passvault.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import java.io.ByteArrayOutputStream

/**
 * 笔记图片/图片附件的压缩：PNG → WebP（有损 q90，保持原分辨率）。
 *
 * 实测 Android 自带的 WEBP_LOSSLESS 编码器输出反而比 PNG 大（截图 42KB→60KB、照片 2.2MB→2.4MB），
 * 无压缩价值；WEBP_LOSSY q90 在保持原分辨率下肉眼几乎无差，照片类体积约减 80%+、截图类约减 50%+。
 * JPEG/WebP 本身已是有损/高效压缩格式，不重新编码（避免二次损失与体积膨胀）。
 * 压缩结果不比原图小、解码失败或图片过大（防 OOM）时返回 null，调用方保留原字节。
 */
object ImageCompress {

    private val PNG_MAGIC = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    /** 超过该像素数不转换：ARGB_8888 解码约占 4 字节/像素，避免低端机 OOM */
    private const val MAX_PIXELS = 24_000_000L

    /** WebP 压缩质量：90 保持原分辨率下肉眼几乎无差 */
    const val WEBP_QUALITY = 90

    fun isPng(bytes: ByteArray): Boolean {
        if (bytes.size < PNG_MAGIC.size) return false
        for (i in PNG_MAGIC.indices) if (bytes[i] != PNG_MAGIC[i]) return false
        return true
    }

    /** PNG → WebP（q90，原分辨率）；不是 PNG、解码失败、过大或压缩后不变小时返回 null */
    fun pngToWebp(bytes: ByteArray): ByteArray? {
        if (!isPng(bytes)) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        } catch (_: Throwable) {
            return null
        }
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0 || w.toLong() * h.toLong() > MAX_PIXELS) return null
        val bitmap = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Throwable) {
            null
        } ?: return null
        val out = ByteArrayOutputStream(bytes.size)
        val ok = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, WEBP_QUALITY, out)
            } else {
                @Suppress("DEPRECATION")
                bitmap.compress(Bitmap.CompressFormat.WEBP, WEBP_QUALITY, out)
            }
        } catch (_: Throwable) {
            false
        } finally {
            bitmap.recycle()
        }
        if (!ok) return null
        val webp = out.toByteArray()
        return if (webp.isNotEmpty() && webp.size < bytes.size) webp else null
    }

    /** PNG 附件转 WebP 后的文件名（只改扩展名，保留主名与大小写风格） */
    fun compressedName(name: String): String =
        if (name.endsWith(".png", ignoreCase = true)) name.dropLast(4) + ".webp" else name

    /** 统一入口：压缩成功返回更小的字节，否则 null */
    fun compressImage(bytes: ByteArray): ByteArray? = pngToWebp(bytes)
}
