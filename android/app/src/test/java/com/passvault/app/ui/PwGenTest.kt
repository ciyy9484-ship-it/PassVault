package com.passvault.app.ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PwGenTest {

    private fun many(opt: PwGen.Opt, rounds: Int = 120, len: Int = 32): String =
        buildString { repeat(rounds) { append(PwGen.gen(len, opt)) } }

    @Test
    fun `default excludes confusable characters`() {
        val out = many(PwGen.Opt())
        assertTrue(out.none { it in "01IOlo" })
    }

    @Test
    fun `confusable toggle allows 0 1 I O l o`() {
        val out = many(PwGen.Opt(includeConfusable = true))
        assertTrue(out.any { it in "01IOlo" })
    }

    @Test
    fun `symbols pool matches generator set`() {
        val out = many(PwGen.Opt(upper = false, lower = false, digits = false, symbols = true))
        assertTrue(out.all { it in PwGen.SYMBOLS })
    }

    @Test
    fun `digits use 2 to 9 by default`() {
        val out = many(PwGen.Opt(upper = false, lower = false, digits = true))
        assertTrue(out.all { it in "23456789" })
        assertEquals(32 * 120, out.length)
    }

    @Test
    fun `length is honoured`() {
        assertEquals(10, PwGen.gen(10, PwGen.Opt()).length)
    }

    @Test
    fun `each enabled class appears at least once`() {
        val all = PwGen.Opt(upper = true, lower = true, digits = true, symbols = true)
        repeat(200) {
            val pw = PwGen.gen(8, all)
            assertEquals(8, pw.length)
            assertTrue("缺少大写：" + pw, pw.any { it.isUpperCase() })
            assertTrue("缺少小写：" + pw, pw.any { it.isLowerCase() })
            assertTrue("缺少数字：" + pw, pw.any { it.isDigit() })
            assertTrue("缺少符号：" + pw, pw.any { it in PwGen.SYMBOLS })
        }
    }

    @Test
    fun `length edge cases match extension shared vector`() {
        // 共享向量 interop/pwgen-cases.json：扩展 edge-cases.mjs 读同一份
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/pwgen-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource interop/pwgen-cases.json")
        val cases = Json.parseToJsonElement(raw).jsonArray
        for (el in cases) {
            val o = el.jsonObject
            val len = o.getValue("len").jsonPrimitive.int
            val expect = o.getValue("expect").jsonPrimitive.int
            assertEquals("gen($len) 长度与扩展一致", expect, PwGen.gen(len, PwGen.Opt()).length)
        }
    }

    @Test
    fun `length shorter than class count still works`() {
        // 长度 1 时只能保证取到一个类别，但不能越界/报错
        val pw = PwGen.gen(1, PwGen.Opt(upper = true, lower = true, digits = true, symbols = true))
        assertEquals(1, pw.length)
    }
}