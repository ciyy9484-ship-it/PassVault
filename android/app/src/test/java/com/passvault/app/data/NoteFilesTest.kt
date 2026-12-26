package com.passvault.app.data

import java.io.ByteArrayInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 附件导入的限量读取：超限文件不要先整个读进内存才发现超限 */
class NoteFilesTest {

    private val chunk = 64 * 1024

    @Test
    fun `reads the whole stream when it fits`() {
        val data = ByteArray(200_000) { (it % 251).toByte() }
        assertArrayEquals(data, NoteFiles.readUpTo(ByteArrayInputStream(data), 1_000_000))
    }

    @Test
    fun `a file exactly at the limit is read completely`() {
        val data = ByteArray(200_000)
        assertEquals(200_000, NoteFiles.readUpTo(ByteArrayInputStream(data), 200_000).size)
    }

    @Test
    fun `oversized input stops right after the limit`() {
        val data = ByteArray(5_000_000)
        val out = NoteFiles.readUpTo(ByteArrayInputStream(data), 1_000_000)
        // 多读最多一个缓冲区，调用方据此判断超限；不会把 5MB 全部读完
        assertTrue(out.size > 1_000_000)
        assertTrue(out.size <= 1_000_000 + chunk)
    }

    @Test
    fun `empty and tiny streams are fine`() {
        assertEquals(0, NoteFiles.readUpTo(ByteArrayInputStream(ByteArray(0)), 10).size)
        assertEquals(3, NoteFiles.readUpTo(ByteArrayInputStream(byteArrayOf(1, 2, 3)), 10).size)
    }

    @Test
    fun `image attachments are detected by extension`() {
        assertTrue(NoteFiles.isImage("photo.png"))
        assertTrue(NoteFiles.isImage("PHOTO.JPG"))
        assertTrue(NoteFiles.isImage("scan.jpeg"))
        assertTrue(NoteFiles.isImage("shot.webp"))
        assertFalse(NoteFiles.isImage("report.pdf"))
        assertFalse(NoteFiles.isImage("notes.txt"))
        assertFalse(NoteFiles.isImage("archive.zip"))
        assertFalse(NoteFiles.isImage("noext"))
    }

    @Test
    fun `share file name id cannot traverse directories`() {
        // 附件 id 来自 KDBX 引用名，恶意文件可以写 ../../x：分享文件名里必须只剩安全字符
        assertEquals("______x", NoteFiles.safeShareId("../../x"))
        assertEquals("att", NoteFiles.safeShareId(""))
        assertEquals("abc_123", NoteFiles.safeShareId("abc_123"))
        val backslash = '\\'
        val evil = "..${backslash}..${backslash}evil"
        assertTrue(NoteFiles.safeShareId(evil).none { it == '/' || it == backslash || it == '.' })
    }
}
