package com.passvault.app.ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 删除确认等弹窗标题截断（G 跨端）：与扩展 types.dialogTitle 同一份共享向量——
 * 空串/null 回退「未命名」，超过 40 字符截断加省略号（避免 5000 字符标题把确认框撑满、按钮不可见）。
 */
class DialogTitleTest {

    @Test
    fun `shared dialog title vector matches extension dialogTitle`() {
        val text = javaClass.classLoader!!.getResourceAsStream("interop/dialog-title-cases.json")!!
            .bufferedReader().readText()
        val arr = Json.parseToJsonElement(text) as JsonArray
        assertEquals(7, arr.size)
        for (el in arr) {
            val o = el as JsonObject
            val rawEl = o["raw"]
            val raw = if (rawEl == null || rawEl is JsonNull) null else (rawEl as JsonPrimitive).content
            val expect = (o["expect"] as JsonPrimitive).content
            assertEquals("raw=" + (raw ?: "null"), expect, dialogTitle(raw))
        }
    }
}
