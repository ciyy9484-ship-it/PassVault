package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportSinkTest {

    @Test
    fun `primary success does not touch fallback`() {
        var fallbackCalls = 0
        val ok = ExportSink.write(ByteArray(12), primary = { 12 }, fallback = { fallbackCalls++ })
        assertTrue(ok)
        assertEquals(0, fallbackCalls)
    }

    @Test
    fun `short write falls back to downloads`() {
        // 模拟只创建了 0 字节文件的 ROM：写入字节数与内容不符 → 回退
        var fallbackCalls = 0
        val ok = ExportSink.write(ByteArray(12), primary = { 0 }, fallback = { fallbackCalls++ })
        assertFalse(ok)
        assertEquals(1, fallbackCalls)
    }

    @Test
    fun `primary exception falls back to downloads`() {
        var fallbackCalls = 0
        val ok = ExportSink.write(ByteArray(12), primary = { throw SecurityException("Permission Denial") }, fallback = { fallbackCalls++ })
        assertFalse(ok)
        assertEquals(1, fallbackCalls)
    }

    @Test
    fun `without fallback primary error is thrown`() {
        try {
            ExportSink.write(ByteArray(4), primary = { throw SecurityException("denied") }, fallback = null)
            throw IllegalStateException("必须抛出主目标错误")
        } catch (e: SecurityException) {
            assertTrue(e.message!!.contains("denied"))
        }
    }

    @Test
    fun `fallback failure propagates`() {
        try {
            ExportSink.write(ByteArray(4), primary = { 0 }, fallback = { throw Exception("下载目录也不可写") })
            throw IllegalStateException("必须抛出兜底错误")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("下载目录也不可写"))
        }
    }

    @Test
    fun `fallback cleans up empty primary document`() {
        // 部分 ROM 的 DocumentsUI 先创建 0 字节 SAF 文档再拒绝写入：回退下载目录后必须删掉占位文件
        var fallbackCalls = 0
        var cleanupCalls = 0
        val ok = ExportSink.write(ByteArray(12), primary = { 0 }, fallback = { fallbackCalls++ }, cleanup = { cleanupCalls++ })
        assertFalse(ok)
        assertEquals(1, fallbackCalls)
        assertEquals(1, cleanupCalls)
    }

    @Test
    fun `primary success keeps primary document`() {
        var cleanupCalls = 0
        val ok = ExportSink.write(ByteArray(12), primary = { 12 }, fallback = {}, cleanup = { cleanupCalls++ })
        assertTrue(ok)
        assertEquals(0, cleanupCalls)
    }

    @Test
    fun `cleanup failure does not mask fallback failure`() {
        var cleanupCalls = 0
        try {
            ExportSink.write(
                ByteArray(4),
                primary = { 0 },
                fallback = { throw Exception("下载目录也不可写") },
                cleanup = { cleanupCalls++; throw IllegalStateException("delete failed") },
            )
            throw IllegalStateException("必须抛出兜底错误")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("下载目录也不可写"))
        }
        assertEquals(1, cleanupCalls)
    }

    @Test
    fun `fallback name carries timestamp and extension`() {
        assertTrue(Regex("^passvault-\\d{8}-\\d{6}\\.json$").matches(ExportSink.fallbackName(ExportSink.Kind.JSON, 1798722330000L)))
        assertTrue(Regex("^passvault-\\d{8}-\\d{6}\\.kdbx$").matches(ExportSink.fallbackName(ExportSink.Kind.KDBX, 1798722330000L)))
        assertEquals("application/x-kdbx", ExportSink.Kind.KDBX.mime)
        assertEquals("text/csv", ExportSink.Kind.CSV.mime)
    }
}
