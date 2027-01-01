package com.passvault.app.ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 详情页超长文本显示截断（G 跨端）：与扩展 types.detailDisplay 同一份共享向量——
 * 超过 2000 个 Unicode 码点只显示前 2000 个 + …（1MB 备注直接渲染会导致 ANR / native 内存暴涨），
 * 复制仍使用完整原值。
 */
class DetailDisplayTest {

    @Test
    fun `shared detail display vector matches extension detailDisplay`() {
        val text = javaClass.classLoader!!.getResourceAsStream("interop/detail-display-cases.json")!!
            .bufferedReader().readText()
        val arr = Json.parseToJsonElement(text) as JsonArray
        assertEquals(8, arr.size)
        for (el in arr) {
            val o = el as JsonObject
            val name = (o["name"] as JsonPrimitive).content
            val value = (o["value"] as JsonPrimitive).content
            val expect = (o["expect"] as JsonPrimitive).content
            assertEquals("case=" + name, expect, detailDisplay(value))
        }
    }

    @Test
    fun `long value truncated to 2000 code points without splitting surrogate pair`() {
        val s = "\uD83D\uDE00".repeat(2001)
        val out = detailDisplay(s)
        assertEquals(2001, out.codePointCount(0, out.length))
        assertEquals(2000, out.codePoints().limit(2000).count())
        assertEquals("…", out.substring(out.length - 1))
    }
}
