package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 改动历史：只记密码修改（带旧值）的逻辑验证 */
class HistoryTest {

    @Test
    fun `record password change with old value`() {
        val fields = mutableMapOf<String, String>("password" to "OldPw123")
        History.record(fields, "修改密码", "OldPw123")
        val list = History.parse(fields["history"])
        assertEquals(1, list.size)
        assertEquals("修改密码", list[0].a)
        assertEquals("OldPw123", list[0].old)
        assertTrue(list[0].t > 0)
    }

    @Test
    fun `record without old value has null old`() {
        val fields = mutableMapOf<String, String>()
        History.record(fields, "创建")
        val list = History.parse(fields["history"])
        assertEquals("创建", list[0].a)
        assertNull(list[0].old)
    }

    @Test
    fun `history caps at max entries newest first`() {
        val fields = mutableMapOf<String, String>()
        repeat(30) { i -> History.record(fields, "修改密码", "pw$i") }
        val list = History.parse(fields["history"])
        assertEquals(History.MAX, list.size)
        // 最新在前
        assertEquals("pw29", list[0].old)
        assertEquals("pw10", list[History.MAX - 1].old)
    }

    @Test
    fun `history survives json round trip via fields`() {
        val fields = mutableMapOf<String, String>()
        History.record(fields, "修改密码", "OldPw123")
        // 模拟 KDBX PV_Data 往返：JSON 字符串再解析
        val raw = fields["history"]!!
        val reparsed = History.parse(raw)
        assertEquals(1, reparsed.size)
        assertEquals("修改密码", reparsed[0].a)
        assertEquals("OldPw123", reparsed[0].old)
    }

    @Test
    fun `corrupted history json is ignored`() {
        val fields = mutableMapOf<String, String>("history" to "{not valid json")
        val list = History.parse(fields["history"])
        assertEquals(0, list.size)
        // 损坏的旧记录不影响新记录写入
        History.record(fields, "修改密码", "NewPw")
        assertEquals(1, History.parse(fields["history"]).size)
    }
}
