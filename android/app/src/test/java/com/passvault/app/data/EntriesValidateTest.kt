package com.passvault.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 自定义字段保存前校验（G 跨端）：与扩展 types.validateEntries 同一份共享向量——
 * 空白行忽略、空白 key / 保留字段名 / 重名分别报错（对应 v1.17.82 前扩展端缺失的校验）。
 */
class EntriesValidateTest {

    private fun str(o: JsonObject, k: String) = (o[k] as? JsonPrimitive)?.content ?: ""

    private fun errOf(o: JsonObject): String? {
        val e = o["error"]
        return if (e == null || e is JsonNull) null else (e as JsonPrimitive).content
    }

    private fun entriesOf(o: JsonObject): List<FieldEntry> =
        (o["entries"] as? JsonArray)?.map { e ->
            val eo = e as JsonObject
            FieldEntry(str(eo, "key"), str(eo, "value"), false)
        } ?: emptyList()

    @Test
    fun `shared entries validate vector matches extension validateEntries`() {
        val text = javaClass.classLoader!!.getResourceAsStream("interop/entries-validate-cases.json")!!
            .bufferedReader().readText()
        val arr = Json.parseToJsonElement(text) as JsonArray
        assertEquals(11, arr.size)
        for (el in arr) {
            val o = el as JsonObject
            assertEquals(str(o, "name"), errOf(o), validateEntries(entriesOf(o)))
        }
    }
}
