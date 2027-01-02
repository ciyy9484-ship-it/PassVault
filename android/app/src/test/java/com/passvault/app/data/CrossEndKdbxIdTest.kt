package com.passvault.app.data

import app.keemobile.kotpass.cryptography.EncryptedValue
import app.keemobile.kotpass.database.Credentials
import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.decode
import app.keemobile.kotpass.models.Entry
import app.keemobile.kotpass.models.Group
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

/**
 * 外部 KDBX 条目 id 跨端共享向量（E 外部 KeePass 库 id 对齐）：
 * 扩展 kdbx.js（kdbx-roundtrip [21]）与本测试同读 interop/kdbx-id-*：
 *  - PV_Id 非空白用 PV_Id，否则小写 hex UUID（Kotlin ifBlank）
 *  - item.id → entry uuid：Java UUID.fromString（严格 36 / 宽松 len<=36 恰 4 个 '-'）失败用 nameUUIDFromBytes
 */
class CrossEndKdbxIdTest {

    private fun res(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream("interop/$name")?.use { it.readBytes() }
            ?: error("missing resource interop/$name")

    private fun findEntry(g: Group): Entry? {
        g.entries.firstOrNull()?.let { return it }
        for (c in g.groups) findEntry(c)?.let { return it }
        return null
    }

    @Test
    fun `external kdbx id cases match extension shared vector`() {
        val exp = Json.parseToJsonElement(String(res("kdbx-id-expected.json"), Charsets.UTF_8)).jsonObject
        val password = exp.getValue("password").jsonPrimitive.content
        val kdbxName = exp.getValue("kdbx").jsonPrimitive.content
        val cases = exp.getValue("cases").jsonArray
        val decoded = KdbxVault.decodeResult(res(kdbxName), password)
        assertTrue(decoded.skippedIds.isEmpty())
        assertEquals(cases.size, decoded.vault.items.size)
        val byTitle = decoded.vault.items.associateBy { it.title }
        for (c in cases) {
            val o = c.jsonObject
            val title = o.getValue("title").jsonPrimitive.content
            val id = o.getValue("id").jsonPrimitive.content
            assertEquals("decode id 规则 $title", id, byTitle.getValue(title).id)
        }
    }

    @Test
    fun `item id to entry uuid matches extension shared vector`() {
        val cases = Json.parseToJsonElement(String(res("kdbx-id-uuid-cases.json"), Charsets.UTF_8))
            .jsonObject.getValue("cases").jsonArray
        assertTrue(cases.size >= 20)
        val pw = "id-uuid-vector-pw"
        val creds = Credentials.from(EncryptedValue.fromString(pw))
        for (c in cases) {
            val o = c.jsonObject
            val id = o.getValue("id").jsonPrimitive.content
            val expected = o.getValue("uuid").jsonPrimitive.content.removePrefix("MD5:")
            val vault = Vault(items = mutableListOf(VaultItem(id = id, type = "password", title = "t")))
            val bytes = KdbxVault.encode(vault, pw)
            val db = KeePassDatabase.decode(ByteArrayInputStream(bytes), creds)
            val e = findEntry(db.content.group)!!
            assertEquals("item.id ${id} → entry uuid", expected, e.uuid.toString())
        }
    }
}
