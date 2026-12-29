package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 笔记图片压缩的纯逻辑部分（真实 PNG→WebP 转码依赖 Android Bitmap，在真机/模拟器验证） */
class ImageCompressTest {

    private val pngMagic = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    @Test
    fun `png magic is recognized`() {
        assertTrue(ImageCompress.isPng(pngMagic + ByteArray(16)))
        assertTrue(ImageCompress.isPng(pngMagic + byteArrayOf(0, 0, 0, 13)))
    }

    @Test
    fun `non png data is rejected`() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 16)
        val webp = "RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray()
        assertFalse(ImageCompress.isPng(jpeg))
        assertFalse(ImageCompress.isPng(webp))
        assertFalse(ImageCompress.isPng(ByteArray(0)))
        assertFalse(ImageCompress.isPng(pngMagic.copyOf(4)))
        assertFalse(ImageCompress.isPng("not an image at all".toByteArray()))
    }

    @Test
    fun `only png file names switch to webp`() {
        assertEquals("photo.webp", ImageCompress.compressedName("photo.png"))
        assertEquals("PHOTO.webp", ImageCompress.compressedName("PHOTO.PNG"))
        assertEquals("a.b.webp", ImageCompress.compressedName("a.b.png"))
        assertEquals("photo.jpg", ImageCompress.compressedName("photo.jpg"))
        assertEquals("photo.webp", ImageCompress.compressedName("photo.webp"))
        assertEquals("noext", ImageCompress.compressedName("noext"))
        assertEquals("", ImageCompress.compressedName(""))
    }

    @Test
    fun `non png and undecodable data are left untouched`() {
        assertNull(ImageCompress.pngToWebp("plain text".toByteArray()))
        // 只有 PNG 魔数、没有真实图像数据：解码失败 → 返回 null，调用方保留原字节
        assertNull(ImageCompress.pngToWebp(pngMagic + ByteArray(32)))
        assertNull(ImageCompress.compressImage(byteArrayOf(1, 2, 3, 4)))
    }
}
