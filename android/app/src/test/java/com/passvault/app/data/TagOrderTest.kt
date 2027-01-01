package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TagOrderTest {
    @Test
    fun `saved order wins and unknown tags are appended`() {
        val present = listOf("支付", "主用", "邮箱", "银行")
        val saved = listOf("主用", "邮箱", "已经删掉的标签")
        val out = TagOrder.ordered(present, saved)
        assertEquals(listOf("主用", "邮箱"), out.take(2))
        assertEquals(setOf("支付", "银行"), out.drop(2).toSet())
        assertEquals(4, out.size)
    }

    @Test
    fun `without saved order tags are sorted by collation`() {
        assertEquals(listOf("a", "b", "c"), TagOrder.ordered(listOf("b", "a", "c"), emptyList()))
    }

    @Test
    fun `duplicates and blanks are dropped`() {
        assertEquals(listOf("a", "b"), TagOrder.ordered(listOf("a", " ", "b", "a"), emptyList()))
        assertEquals(listOf("a", "b"), TagOrder.ordered(listOf("a", "b"), listOf("a", "a", " ")))
    }

    @Test
    fun `parseInput splits separators and trims`() {
        assertEquals(listOf("工作", "游戏"), TagOrder.parseInput(" 工作 , 游戏 "))
        assertEquals(listOf("a", "b", "c"), TagOrder.parseInput("a，b；c"))
        assertEquals(listOf("x"), TagOrder.parseInput("x,, ,x"))
        assertEquals(emptyList<String>(), TagOrder.parseInput("   "))
        assertEquals(listOf("ab"), TagOrder.parseInput("a\u0000b"))
        assertEquals(listOf("标签"), TagOrder.parseInput("标签:标签"))
    }

    @Test
    fun `shared tag vector matches extension parseTagInput`() {
        // 共享向量（扩展 vault-ops.mjs 同读）：标签输入清洗（拆分/JS trim/去控制字符/去重）两端一致
        val text = javaClass.classLoader!!.getResourceAsStream("interop/tag-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource interop/tag-cases.json")
        val cases = kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonArray
        assertTrue("cases=" + cases.size, cases.size >= 12)
        for (c in cases) {
            val o = c as kotlinx.serialization.json.JsonObject
            val name = (o["name"] as kotlinx.serialization.json.JsonPrimitive).content
            val raw = (o["raw"] as kotlinx.serialization.json.JsonPrimitive).content
            val expected = (o["tags"] as kotlinx.serialization.json.JsonArray).map {
                (it as kotlinx.serialization.json.JsonPrimitive).content
            }
            assertEquals(name, expected, TagOrder.parseInput(raw))
        }
    }
}
