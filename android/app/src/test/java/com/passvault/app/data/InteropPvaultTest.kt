package com.passvault.app.data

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
        // null 条目丢弃，保留 3 条有效条目（与扩展断言 impWeird.count === 3 一致）
        assertEquals(3, v.items.size)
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
        // id 全部非空且互不相同
        val ids = v.items.map { it.id }
        assertTrue(ids.all { it.isNotEmpty() })
        assertEquals(3, ids.toSet().size)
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
}
