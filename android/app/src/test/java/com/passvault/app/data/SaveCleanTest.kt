package com.passvault.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveCleanTest {

    private fun str(o: JsonObject, k: String) = (o[k] as? JsonPrimitive)?.content ?: ""

    private fun fieldsOf(o: JsonObject): LinkedHashMap<String, String> {
        val m = LinkedHashMap<String, String>()
        (o["fields"] as? JsonObject)?.forEach { (k, v) -> m[k] = (v as JsonPrimitive).content }
        return m
    }

    private fun entriesOf(o: JsonObject): List<FieldEntry> =
        (o["entries"] as? JsonArray)?.map { e ->
            val eo = e as JsonObject
            FieldEntry(str(eo, "key"), str(eo, "value"), (eo["secret"] as? JsonPrimitive)?.content == "true")
        } ?: emptyList()

    @Test
    fun `shared save vector matches extension saveItemIntoVault`() {
        // 共享向量（扩展 vault-ops.mjs 同读）：保存条目清洗（空串字段删除、plain 字段 JS trim、空 key 自定义字段丢弃、空标题回退未命名）
        val text = javaClass.classLoader!!.getResourceAsStream("interop/save-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource interop/save-cases.json")
        val cases = Json.parseToJsonElement(text) as JsonArray
        assertTrue("cases=" + cases.size, cases.size >= 12)
        for (c in cases) {
            val o = c as JsonObject
            val name = str(o, "name")
            val input = o["input"] as JsonObject
            val expect = o["expect"] as JsonObject
            val item = VaultItem(
                id = "c",
                type = str(input, "type"),
                title = str(input, "title"),
                tags = (input["tags"] as? JsonArray)?.map { (it as JsonPrimitive).content } ?: emptyList<String>(),
                fields = fieldsOf(input),
                entries = entriesOf(input).toMutableList(),
            )
            val got = item.sanitizedForSave()
            assertEquals("$name title", str(expect, "title"), got.title)
            assertEquals(
                "$name tags",
                (expect["tags"] as? JsonArray)?.map { (it as JsonPrimitive).content } ?: emptyList<String>(),
                got.tags,
            )
            assertEquals("$name fields", fieldsOf(expect), got.fields)
            assertEquals("$name entries", entriesOf(expect), got.entries)
            // 就地版与返回版结果一致
            val inPlace = VaultItem(
                id = "c",
                type = str(input, "type"),
                title = str(input, "title"),
                tags = (input["tags"] as? JsonArray)?.map { (it as JsonPrimitive).content } ?: emptyList<String>(),
                fields = fieldsOf(input),
                entries = entriesOf(input).toMutableList(),
            ).sanitizeForSaveInPlace()
            assertEquals("$name inPlace", got, inPlace)
        }
    }
}
