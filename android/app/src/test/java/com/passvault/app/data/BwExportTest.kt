package com.passvault.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Bitwarden JSON 导出跨端向量（G 跨端互操作，与扩展 edge-cases.mjs 同读）：
 * - creationDate/revisionDate 固定 3 位毫秒 UTC（对齐 JS toISOString，整秒也输出 .000Z）
 * - 空串 tag 不算 folder（folders 跳过、folderId 为 null）
 */
class BwExportTest {

    private fun str(o: JsonObject, k: String) = (o[k] as? JsonPrimitive)?.content ?: ""

    private fun optStr(o: JsonObject, k: String): String? {
        val v = o[k]
        return if (v == null || v is JsonNull) null else (v as JsonPrimitive).content
    }

    private fun itemOf(o: JsonObject): VaultItem {
        val fields = LinkedHashMap<String, String>()
        (o["fields"] as? JsonObject)?.forEach { (k, v) -> fields[k] = (v as JsonPrimitive).content }
        val entries = (o["entries"] as? JsonArray)?.map { e ->
            val eo = e as JsonObject
            FieldEntry(str(eo, "key"), str(eo, "value"), (eo["secret"] as? JsonPrimitive)?.content == "true")
        }?.toMutableList() ?: mutableListOf()
        return VaultItem(
            id = str(o, "id"),
            type = str(o, "type"),
            title = str(o, "title"),
            favorite = (o["favorite"] as? JsonPrimitive)?.content == "true",
            tags = (o["tags"] as JsonArray).map { (it as JsonPrimitive).content },
            deleted = (o["deleted"] as? JsonPrimitive)?.content == "true",
            createdAt = (o["createdAt"] as JsonPrimitive).content.toLong(),
            updatedAt = (o["updatedAt"] as JsonPrimitive).content.toLong(),
            fields = fields,
            entries = entries,
        )
    }

    @Test
    fun `shared bw export vector matches extension exportBitwardenJson`() {
        val text = javaClass.classLoader!!.getResourceAsStream("interop/bw-export-cases.json")!!
            .bufferedReader().readText()
        val cases = Json.parseToJsonElement(text) as JsonArray
        assertEquals(3, cases.size)
        for (el in cases) {
            val c = el as JsonObject
            val name = str(c, "name")
            val items = (c["items"] as JsonArray).map { itemOf(it as JsonObject) }.toMutableList()
            val out = Json.parseToJsonElement(Interop.exportBitwardenJson(Vault(items = items))) as JsonObject
            val folders = (out["folders"] as JsonArray).map { f ->
                val fo = f as JsonObject
                str(fo, "id") + "=" + str(fo, "name")
            }
            val expectFolders = (c["folders"] as JsonArray).map { f ->
                val fo = f as JsonObject
                str(fo, "id") + "=" + str(fo, "name")
            }
            assertEquals(name + " folders", expectFolders, folders)
            val outItems = (out["items"] as JsonArray).map { it as JsonObject }.associateBy { str(it, "id") }
            val expectItems = (c["expect"] as JsonArray).map { it as JsonObject }
            assertEquals(name + " count", expectItems.size, outItems.size)
            for (e in expectItems) {
                val id = str(e, "id")
                val oi = outItems[id]
                assertEquals(name + " has " + id, true, oi != null)
                if (oi != null) {
                    assertEquals(name + " " + id + " folderId", optStr(e, "folderId"), optStr(oi, "folderId"))
                    assertEquals(name + " " + id + " creationDate", optStr(e, "creationDate"), optStr(oi, "creationDate"))
                    assertEquals(name + " " + id + " revisionDate", optStr(e, "revisionDate"), optStr(oi, "revisionDate"))
                }
            }
        }
    }
}
