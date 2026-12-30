package com.passvault.app.data

import com.passvault.app.App
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 跨端合并回归（G 维度）：interop/merge-cases.json 的 17 组 base/local/remote 样本分别由
 * 扩展端 service-worker mergeVaults 与 Android App.mergeVaults 跑一遍，逐字段结果一致。
 * merge-expected.json 是两端归一化后的共同结果（冲突副本随机 id / 当前时间戳归一化）。
 * 覆盖：双方改不同条目、双方改同一条目（本地/远端较新）、冲突副本 history 清理（对齐
 * History.stripNonPassword）、删除 vs 编辑、双方删除、删除传播、无基线取新/同毫秒收敛、
 * 笔记 entries 冲突、已有冲突副本重试不重复、tags/favorite、空字符串字段。
 */
class MergeCrossEndTest {
    private fun res(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("interop/$name")?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource interop/$name")

    private fun normItem(item: VaultItem): JsonObject {
        val fields = item.fields.toMutableMap()
        val conflictOf = fields.remove("conflictOf")
        val isCopy = conflictOf != null
        var title = item.title
        if (isCopy) title = title.replace(Regex(" \\(冲突副本 [^)]*\\)$"), " (冲突副本 <ts>)")
        return buildJsonObject {
            put("id", JsonPrimitive(if (isCopy) "<copy>" else item.id))
            put("conflictOf", if (conflictOf == null) JsonNull else JsonPrimitive(conflictOf))
            put("title", JsonPrimitive(title))
            put("type", JsonPrimitive(item.type))
            put("favorite", JsonPrimitive(item.favorite))
            put("deleted", JsonPrimitive(item.deleted))
            put("noteOrder", if (item.noteOrder == null) JsonNull else JsonPrimitive(item.noteOrder))
            put("createdAt", if (isCopy) JsonPrimitive("<now>") else JsonPrimitive(item.createdAt))
            put("updatedAt", if (isCopy) JsonPrimitive("<now>") else JsonPrimitive(item.updatedAt))
            put("tags", buildJsonArray { item.tags.forEach { add(JsonPrimitive(it)) } })
            put("fields", buildJsonObject { fields.toSortedMap().forEach { (k, v) -> put(k, JsonPrimitive(v)) } })
            put("entries", buildJsonArray {
                item.entries.forEach { e ->
                    add(buildJsonObject {
                        put("key", JsonPrimitive(e.key))
                        put("value", JsonPrimitive(e.value))
                        put("secret", JsonPrimitive(e.secret))
                    })
                }
            })
        }
    }

    private fun sortKey(j: JsonObject): String {
        val cf = j["conflictOf"]
        return if (cf != null && cf !is JsonNull) "~copy|" + cf.jsonPrimitive.content + "|" + j["title"]!!.jsonPrimitive.content
        else j["id"]!!.jsonPrimitive.content
    }

    @Test
    fun `android merge matches extension on all shared cross-end cases`() {
        val cases = Json.parseToJsonElement(res("merge-cases.json")).jsonObject.getValue("cases").jsonArray
        val expected = Json.parseToJsonElement(res("merge-expected.json")).jsonObject.getValue("cases").jsonArray
        assertEquals(17, cases.size)
        assertEquals(cases.size, expected.size)
        for (i in cases.indices) {
            val o = cases[i].jsonObject
            val name = o.getValue("name").jsonPrimitive.content
            assertEquals("case order " + name, name, expected[i].jsonObject.getValue("name").jsonPrimitive.content)
            val base = vaultJson.decodeFromString<List<VaultItem>>(o.getValue("base").toString())
            val local = vaultJson.decodeFromString<List<VaultItem>>(o.getValue("local").toString())
            val remote = vaultJson.decodeFromString<List<VaultItem>>(o.getValue("remote").toString())
            val merged = App.mergeVaults(
                Vault(items = local.toMutableList()),
                Vault(items = remote.toMutableList()),
                App.baseHashes(Vault(items = base.toMutableList())),
            ).first
            val norm = buildJsonArray { merged.items.map { normItem(it) }.sortedBy { sortKey(it) }.forEach { add(it) } }
            val exp = expected[i].jsonObject.getValue("items").jsonArray
            assertEquals("case " + name, exp, norm)
        }
    }
}
