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
    fun `non password actions are never recorded and legacy noise is filtered out`() {
        val fields = mutableMapOf<String, String>()
        History.record(fields, "创建")
        History.record(fields, "Bitwarden 远端有更新，但本地修改更晚，已保留本地版本")
        assertNull(fields["history"])

        fields["history"] = History.encode(
            listOf(
                HistoryEntry(3L, "修改密码", "KeepOld"),
                HistoryEntry(2L, "被 Bitwarden 更新覆盖", "noisy-old"),
                HistoryEntry(1L, "同步冲突副本"),
            )
        )
        val visible = History.parse(fields["history"])
        assertEquals(1, visible.size)
        assertEquals("修改密码", visible[0].a)
        assertEquals("KeepOld", visible[0].old)

        History.stripNonPassword(fields)
        assertEquals(1, History.parse(fields["history"]).size)

        fields["history"] = History.encode(listOf(HistoryEntry(1L, "从 Bitwarden 认领")))
        History.stripNonPassword(fields)
        assertNull(fields["history"])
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
    fun `discarding a note edit restores original attachments and removes newly staged files`() {
        val draft = NoteDraftFiles(originalAttachments = setOf("kept", "removed"), originalImages = setOf("old-image"))
        draft.stageAttachment("new")
        draft.stageImage("new-image")
        draft.removeAttachment("removed")
        draft.removeImage("old-image")

        val cleanup = draft.finish(
            saved = false,
            finalAttachments = emptySet(),
            finalImages = emptySet(),
        )

        assertEquals(setOf("new"), cleanup.attachmentIds)
        assertEquals(setOf("new-image"), cleanup.imageIds)
    }

    @Test
    fun `saving a note edit removes committed deletions but retains restored or shared files`() {
        val draft = NoteDraftFiles(originalAttachments = setOf("kept", "removed", "shared"), originalImages = setOf("old"))
        draft.stageAttachment("new")
        draft.stageImage("new-image")
        draft.removeAttachment("removed")
        draft.removeImage("old")

        val cleanup = draft.finish(
            saved = true,
            finalAttachments = setOf("kept", "removed", "new"),
            finalImages = setOf("old", "new-image"),
            sharedAttachments = setOf("shared"),
        )

        assertEquals(emptySet<String>(), cleanup.attachmentIds)
        assertEquals(emptySet<String>(), cleanup.imageIds)
    }

    @Test
    fun `saving removes deleted unshared note media`() {
        val draft = NoteDraftFiles(originalAttachments = setOf("kept", "removed"), originalImages = setOf("old"))
        val cleanup = draft.finish(
            saved = true,
            finalAttachments = setOf("kept"),
            finalImages = emptySet(),
        )

        assertEquals(setOf("removed"), cleanup.attachmentIds)
        assertEquals(setOf("old"), cleanup.imageIds)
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

    @Test
    fun `malformed history entries are skipped leniently like extension`() {
        // 扩展 parseHistory 逐条宽容：坏元素跳过或按 JS 规则转换，不因一条坏记录丢掉整段历史
        val raw = "[{\"t\":1,\"a\":\"修改密码\",\"old\":\"keep\"},{\"t\":\"bad\",\"a\":\"修改密码\",\"old\":\"x\"},null,{\"t\":2,\"a\":\"同步覆盖\"},{\"t\":\"7\",\"a\":\"修改密码\"}]"
        val list = History.parse(raw)
        assertEquals(3, list.size)
        assertEquals(1L, list[0].t)
        assertEquals("keep", list[0].old)
        assertEquals(0L, list[1].t)
        assertEquals("x", list[1].old)
        assertEquals(7L, list[2].t)
        assertNull(list[2].old)
        // stripNonPassword 不能因一条坏记录把整段历史清掉
        val fields = mutableMapOf<String, String>("history" to raw)
        History.stripNonPassword(fields)
        assertEquals(3, History.parse(fields["history"]).size)
    }

    @Test
    fun `shared history vector matches extension parse and encode`() {
        // 共享向量（扩展 vault-ops.mjs 同读）：解析过滤与序列化（old=null 省略）两端一致
        val text = javaClass.classLoader!!.getResourceAsStream("interop/history-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource interop/history-cases.json")
        val cases = kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonArray
        assertTrue("cases=" + cases.size, cases.size >= 25)
        for (c in cases) {
            val o = c as kotlinx.serialization.json.JsonObject
            val name = (o["name"] as kotlinx.serialization.json.JsonPrimitive).content
            val raw = (o["raw"] as kotlinx.serialization.json.JsonPrimitive).content
            val encoded = (o["encoded"] as kotlinx.serialization.json.JsonPrimitive).content
            assertEquals(name, encoded, History.encode(History.parse(raw)))
        }
    }
}
