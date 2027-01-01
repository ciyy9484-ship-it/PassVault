package com.passvault.app.ui

import com.passvault.app.data.VaultItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchQueryTest {
    @Test
    fun `shared search vector matches extension listItems`() {
        // 共享向量（扩展 vault-ops.mjs 同读）：搜索关键词 JS trim 口径 + 空查询判空两端一致
        val text = javaClass.classLoader!!.getResourceAsStream("interop/search-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource interop/search-cases.json")
        val cases = Json.parseToJsonElement(text) as JsonArray
        assertTrue("cases=" + cases.size, cases.size >= 18)
        for (c in cases) {
            val o = c as JsonObject
            fun str(k: String) = (o[k] as? JsonPrimitive)?.content ?: ""
            val name = str("name")
            val tab = str("tab")
            val query = str("query")
            val item = VaultItem(
                id = "c",
                type = if (tab == "note") "note" else "password",
                title = str("title"),
                tags = (o["tags"] as? JsonArray)?.map { (it as JsonPrimitive).content } ?: emptyList(),
                fields = mutableMapOf(
                    "username" to str("username"),
                    "url" to str("url"),
                    "content" to str("content"),
                ),
            )
            val expected = (o["match"] as JsonPrimitive).content.toBoolean()
            val q = searchQuery(query)
            val got = if (tab == "note") noteMatchesQuery(item, q) else passwordMatchesQuery(item, q)
            assertEquals(name, expected, got)
        }
    }
}
