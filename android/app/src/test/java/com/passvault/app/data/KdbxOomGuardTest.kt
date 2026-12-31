package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 压缩炸弹 KDBX（206KB 文件解压出 200MB 备注）在 16384 上导入时，kotpass 解码阶段分配 206MB
 * 字符数组失败抛 OutOfMemoryError；decodeResult 只 catch Exception，OOM 冒到主线程 FATAL EXCEPTION 闪退。
 * decodeResult 必须把 OOM 转成可处理的 KdbxException（导入/同步路径已有 catch Exception 会提示错误）。
 */
class KdbxOomGuardTest {

    @Test
    fun `out of memory during decode becomes kdbx exception`() {
        try {
            guardKdbxDecodeMemory { throw OutOfMemoryError("Failed to allocate a 206438416 byte allocation") }
            fail("应抛出 KdbxException 而不是让 OOM 冒到主线程")
        } catch (e: KdbxVault.KdbxException) {
            val msg = e.message.orEmpty()
            assertTrue("应说明内容过大：" + msg, msg.contains("过大"))
            assertTrue("应说明内存不足：" + msg, msg.contains("内存"))
            assertTrue("应保留 OOM 作为 cause", e.cause is OutOfMemoryError)
        }
    }

    @Test
    fun `out of memory during encode becomes kdbx exception`() {
        try {
            guardKdbxEncodeMemory { throw OutOfMemoryError("Failed to allocate a 104857600 byte allocation") }
            fail("应抛出 KdbxException 而不是让 OOM 冒到主线程")
        } catch (e: KdbxVault.KdbxException) {
            val msg = e.message.orEmpty()
            assertTrue("应说明内容过大：" + msg, msg.contains("过大"))
            assertTrue("应说明内存不足：" + msg, msg.contains("内存"))
            assertTrue("应保留 OOM 作为 cause", e.cause is OutOfMemoryError)
        }
    }

    @Test
    fun `encode guard passes normal values through`() {
        assertEquals(7, guardKdbxEncodeMemory { 7 })
        try {
            guardKdbxEncodeMemory { throw IllegalArgumentException("boom-encode") }
            fail("普通异常不应被吞或改写")
        } catch (e: IllegalArgumentException) {
            assertEquals("boom-encode", e.message)
        }
    }

    @Test
    fun `normal exceptions and values pass through unchanged`() {
        assertEquals(42, guardKdbxDecodeMemory { 42 })
        try {
            guardKdbxDecodeMemory { throw IllegalArgumentException("boom") }
            fail("普通异常不应被吞或改写")
        } catch (e: IllegalArgumentException) {
            assertEquals("boom", e.message)
        }
    }
}
