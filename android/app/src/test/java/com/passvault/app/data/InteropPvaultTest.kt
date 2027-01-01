package com.passvault.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 畸形 .pvault 明文 JSON 的容错解析：与扩展 service-worker 的 normalizeVault 共用同一份共享向量
 * （interop/pvault-weird.json，扩展 service-worker.mjs 读同一份并断言导入成功 3 条）。
 */
class InteropPvaultTest {
    private fun weird(): String =
        javaClass.classLoader!!.getResourceAsStream("interop/pvault-weird.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource interop/pvault-weird.json")

    @Test
    fun weirdPvaultMatchesExtensionNormalize() {
        val v = Interop.parsePvaultJson(weird())
        // null 条目丢弃，保留 6 条有效条目（与扩展断言 impWeird.count === 6 一致）
        assertEquals(6, v.items.size)
        val first = v.items[0]
        assertEquals("dup-id", first.id)
        assertEquals("password", first.type)
        assertEquals("12345", first.title)
        assertEquals("678", first.fields["username"])
        assertEquals("[object Object]", first.fields["url"])
        assertFalse(first.fields.containsKey("password"))
        assertTrue(first.tags.isEmpty())
        assertEquals(1, first.entries.size)
        assertEquals("1", first.entries[0].key)
        assertEquals("2", first.entries[0].value)
        assertFalse(first.entries[0].secret)
        val second = v.items[1]
        assertNotEquals("dup-id", second.id)
        assertEquals("note", second.type)
        assertEquals("重复 id 笔记", second.title)
        assertEquals("999", second.fields["content"])
        assertEquals(listOf("1"), second.tags)
        assertTrue(second.entries.isEmpty())
        val third = v.items[2]
        assertEquals("custom", third.type)
        assertEquals("缺 id 自定义", third.title)
        assertTrue(third.fields.isEmpty())
        assertTrue(third.tags.isEmpty())
        assertTrue(third.entries.isEmpty())
        // 数字字段按 JS String(number) 规范化；entries 内嵌数组保留空条目；tags 数字转字符串
        val fourth = v.items[3]
        assertEquals("num-fields", fourth.id)
        assertEquals("password", fourth.type)
        assertEquals("数字字段", fourth.title)
        assertEquals("1", fourth.fields["n"])
        assertEquals("100", fourth.fields["e"])
        assertEquals("1.5", fourth.fields["small"])
        assertEquals("123456789012345680000", fourth.fields["big"])
        assertEquals("0", fourth.fields["neg"])
        assertEquals("true", fourth.fields["yes"])
        assertEquals(listOf("1", "ok"), fourth.tags)
        assertEquals(1, fourth.entries.size)
        assertEquals("", fourth.entries[0].key)
        assertEquals("", fourth.entries[0].value)
        assertFalse(fourth.entries[0].secret)
        // 字符串 fields 非对象归空（与扩展 normalizeVault 一致）
        val fifth = v.items[4]
        assertEquals("str-fields", fifth.id)
        assertEquals("note", fifth.type)
        assertEquals("字符串字段", fifth.title)
        assertTrue(fifth.fields.isEmpty())
        // 非空数组 fields 按索引展开跳过 null（JS Object.keys 口径）
        val sixth = v.items[5]
        assertEquals("arr-fields", sixth.id)
        assertEquals("数组字段", sixth.title)
        assertEquals("10", sixth.fields["0"])
        assertEquals("x", sixth.fields["1"])
        assertFalse(sixth.fields.containsKey("2"))
        // 向量 items 末尾还含数组元素 [1,2] 与 []：数组不是条目对象，丢弃（与扩展 normalizeVault filter 同口径，不产生空标题条目）
        assertTrue(v.items.none { it.title.isEmpty() })
        // id 全部非空且互不相同
        val ids = v.items.map { it.id }
        assertTrue(ids.all { it.isNotEmpty() })
        assertEquals(6, ids.toSet().size)
        // 顶层字段容错：app/format/rev/updatedAt 保留原值
        assertEquals("passvault", v.app)
        assertEquals(1, v.format)
        assertEquals(1, v.rev)
        assertEquals(1798800000000L, v.updatedAt)
    }

    @Test
    fun nonObjectRootAndMissingItemsYieldEmptyVault() {
        assertTrue(Interop.parsePvaultJson("[]").items.isEmpty())
        assertTrue(Interop.parsePvaultJson("\"x\"").items.isEmpty())
        assertTrue(Interop.parsePvaultJson("{}").items.isEmpty())
        assertTrue(Interop.parsePvaultJson("{\"items\":\"bad\"}").items.isEmpty())
        // 顶层缺 app/format/rev/updatedAt：默认值与扩展 normalizeVault 一致
        val v = Interop.parsePvaultJson("{}")
        assertEquals("passvault", v.app)
        assertEquals(1, v.format)
        assertEquals(1, v.rev)
        assertTrue(v.updatedAt > 0)
    }

    @Test
    fun numericFieldsStringifyLikeJsNumberToString() {
        // JS String(JSON.parse(raw)) 输出（node 生成，见证据 round-20270101-0432/js-number-cases.txt）
        val cases = listOf(
            "1.0" to "1", "1e2" to "100", "1.50" to "1.5", "123456789012345678901" to "123456789012345680000",
            "-0" to "0", "0" to "0", "-1.5" to "-1.5", "1e-7" to "1e-7", "1e-6" to "0.000001",
            "1e20" to "100000000000000000000", "1e21" to "1e+21", "1.23e21" to "1.23e+21",
            "0.0001" to "0.0001", "9007199254740993" to "9007199254740992", "1e400" to "Infinity",
            "1e-400" to "0", "123" to "123", "-123.4500" to "-123.45", "1E+2" to "100", "0.1" to "0.1", "100.0" to "100",
        )
        for ((raw, expect) in cases) {
            val v = Interop.parsePvaultJson("{\"items\":[{\"id\":\"n\",\"title\":\"t\",\"fields\":{\"x\":$raw}}]}")
            assertEquals("fields.x = $raw", expect, v.items[0].fields["x"])
        }
    }

    @Test
    fun appFalsyDefaultsToPassvault() {
        // 扩展 normalizeVault: v.app = v.app || 'passvault'（0/false/空串回退 passvault）
        assertEquals("passvault", Interop.parsePvaultJson("{\"app\":0}").app)
        assertEquals("passvault", Interop.parsePvaultJson("{\"app\":false}").app)
        assertEquals("passvault", Interop.parsePvaultJson("{\"app\":\"\"}").app)
        assertEquals("x", Interop.parsePvaultJson("{\"app\":\"x\"}").app)
        assertEquals("5", Interop.parsePvaultJson("{\"app\":5}").app)
        assertEquals("true", Interop.parsePvaultJson("{\"app\":true}").app)
    }

    @Test
    fun normalVaultRoundTrips() {
        val text = vaultJson.encodeToString(Vault.serializer(), Vault(items = mutableListOf(
            VaultItem(id = "id-1", type = "password", title = "t", fields = mutableMapOf("username" to "u", "password" to "p")),
        )))
        val v = Interop.parsePvaultJson(text)
        assertEquals(1, v.items.size)
        assertEquals("id-1", v.items[0].id)
        assertEquals("u", v.items[0].fields["username"])
        assertEquals("p", v.items[0].fields["password"])
    }

    @Test
    fun topLevelTypesMatchExtensionNormalize() {
        // 共享向量（扩展 vault-ops.mjs 同读）：畸形顶层 app/format/rev/updatedAt 两端规范化一致
        val text = javaClass.classLoader!!.getResourceAsStream("interop/pvault-top-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource interop/pvault-top-cases.json")
        val cases = Json.parseToJsonElement(text) as JsonArray
        assertTrue("cases=" + cases.size, cases.size >= 40)
        for (c in cases) {
            val o = c as JsonObject
            val name = (o["name"] as JsonPrimitive).content
            val json = (o["json"] as JsonPrimitive).content
            val before = System.currentTimeMillis()
            val v = Interop.parsePvaultJson(json)
            val after = System.currentTimeMillis()
            assertEquals("$name app", (o["app"] as JsonPrimitive).content, v.app)
            assertEquals("$name format", (o["format"] as JsonPrimitive).content.toInt(), v.format)
            assertEquals("$name rev", (o["rev"] as JsonPrimitive).content.toInt(), v.rev)
            val expU = o["updatedAt"] as JsonPrimitive
            if (expU.isString) {
                assertTrue("$name updatedAt now: " + v.updatedAt, v.updatedAt in before..after)
            } else {
                assertEquals("$name updatedAt", expU.content.toLong(), v.updatedAt)
            }
        }
    }

    @Test
    fun itemLevelTypesMatchExtensionNormalize() {
        // 共享向量（扩展 vault-ops.mjs 同读）：item 级畸形 favorite/deleted/createdAt/updatedAt/noteOrder 两端规范化一致
        val text = javaClass.classLoader!!.getResourceAsStream("interop/pvault-item-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource interop/pvault-item-cases.json")
        val cases = Json.parseToJsonElement(text) as JsonArray
        assertTrue("cases=" + cases.size, cases.size >= 25)
        for (c in cases) {
            val o = c as JsonObject
            val name = (o["name"] as JsonPrimitive).content
            val itemEl = o["item"]!!
            val v = Interop.parsePvaultJson("{\"items\":[" + itemEl.toString() + "]}")
            assertEquals("$name items", 1, v.items.size)
            val it = v.items[0]
            assertEquals("$name favorite", (o["favorite"] as JsonPrimitive).content == "true", it.favorite)
            assertEquals("$name deleted", (o["deleted"] as JsonPrimitive).content == "true", it.deleted)
            assertEquals("$name createdAt", (o["createdAt"] as JsonPrimitive).content.toLong(), it.createdAt)
            assertEquals("$name updatedAt", (o["updatedAt"] as JsonPrimitive).content.toLong(), it.updatedAt)
            val expNote = o["noteOrder"]
            if (expNote is kotlinx.serialization.json.JsonNull) {
                assertEquals("$name noteOrder", null, it.noteOrder)
            } else {
                assertEquals("$name noteOrder", (expNote as JsonPrimitive).content.toLong(), it.noteOrder)
            }
        }
    }
}
