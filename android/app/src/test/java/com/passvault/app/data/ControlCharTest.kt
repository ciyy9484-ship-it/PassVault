package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ControlCharTest {

    private fun item(): VaultItem = VaultItem(id = "11111111-1111-1111-1111-111111111111").apply {
        type = "password"
        title = "标\u0001题"
        tags = listOf("t\u0004ag", "work")
        fields["username"] = "us\u0001er"
        fields["password"] = "pw\u0001x"
        fields["url"] = "https://a.b/\u0002"
        fields["notes"] = "备\u000B注\t行"
        entries += FieldEntry("自定义\u0003", "val\u0002ue")
        createdAt = 1700000000000
        updatedAt = 1700000000000
    }

    @Test
    fun `sanitizeInPlace strips illegal xml chars and keeps whitespace`() {
        val it = item().sanitizeInPlace()
        assertEquals("标题", it.title)
        assertEquals("user", it.fields["username"])
        assertEquals("pwx", it.fields["password"])
        assertEquals("https://a.b/", it.fields["url"])
        assertEquals("备注\t行", it.fields["notes"])
        assertEquals("自定义", it.entries.single().key)
        assertEquals("value", it.entries.single().value)
        assertEquals(listOf("tag", "work"), it.tags)
        assertEquals("a\tb\nc\rd 中文 😀", sanitizeXmlText("a\tb\nc\rd 中文 😀"))
        assertEquals("x", sanitizeXmlText("\u0000\u0008\u000B\u000C\u000E\u001F\uFFFE\uFFFFx"))
    }

    @Test
    fun `sanitized keeps the same instance when nothing changes`() {
        val clean = item().sanitizeInPlace()
        assertSame(clean, clean.sanitized())
        assertEquals(clean, clean.sanitizeInPlace())
    }

    @Test
    fun `kdbx round trip matches sanitized memory`() {
        val src = Vault(rev = 1, updatedAt = 1700000000000, items = mutableListOf(item()))
        val back = KdbxVault.decode(KdbxVault.encode(src, "pw"), "pw")
        val got = back.items.first()
        val mem = item().sanitizeInPlace()
        assertEquals(mem.title, got.title)
        assertEquals(mem.fields["username"], got.fields["username"])
        assertEquals(mem.fields["password"], got.fields["password"])
        assertEquals(mem.fields["notes"], got.fields["notes"])
        assertEquals(mem.entries.single().key, got.entries.single().key)
        assertEquals(mem.entries.single().value, got.entries.single().value)
        assertEquals(mem.tags, got.tags)
    }

    @Test
    fun `encode does not mutate the caller's vault`() {
        val src = Vault(rev = 1, updatedAt = 1700000000000, items = mutableListOf(item()))
        KdbxVault.encode(src, "pw")
        assertEquals("标\u0001题", src.items.first().title)
    }

    @Test
    fun `plain text fields trim to match kdbx and keep secret whitespace`() {
        val it = VaultItem(id = "11111111-1111-1111-1111-111111111111").apply {
            type = "password"
            title = " 标题 "
            tags = listOf(" tag ", " ", "a b")
            fields["username"] = "\nuser\n"
            fields["password"] = " pw "
            fields["url"] = " https://a.b "
            fields["notes"] = "\n行1\n行2\n"
            entries += FieldEntry(" k1 ", " v1 ")
            entries += FieldEntry("k2", " v2 ", secret = true)
            entries += FieldEntry("   ", "v3")
            createdAt = 1700000000000
            updatedAt = 1700000000000
        }.sanitizeInPlace()
        assertEquals("标题", it.title)
        assertEquals(listOf("tag", "a b"), it.tags)
        assertEquals("user", it.fields["username"])
        assertEquals(" pw ", it.fields["password"])
        assertEquals("https://a.b", it.fields["url"])
        assertEquals("行1\n行2", it.fields["notes"])
        assertEquals("k1", it.entries[0].key)
        assertEquals("v1", it.entries[0].value)
        assertEquals(" v2 ", it.entries[1].value)
        assertEquals("自定义字段", it.entries[2].key)

        val src = Vault(rev = 1, updatedAt = 1700000000000, items = mutableListOf(it))
        val got = KdbxVault.decode(KdbxVault.encode(src, "pw"), "pw").items.first()
        assertEquals(it.title, got.title)
        assertEquals(it.tags, got.tags)
        assertEquals(it.fields["username"], got.fields["username"])
        assertEquals(it.fields["password"], got.fields["password"])
        assertEquals(it.fields["url"], got.fields["url"])
        assertEquals(it.fields["notes"], got.fields["notes"])
        assertEquals(it.entries.map { e -> e.key to e.value }, got.entries.map { e -> e.key to e.value })
    }

    @Test
    fun `tags with kdbx separators are replaced and deduped to match round trip`() {
        val sep = VaultItem(id = "22222222-2222-2222-2222-222222222222").apply {
            type = "password"
            tags = listOf("a;b", "c,d", "e:f", "a b", " a b ", ";;")
            createdAt = 1700000000000
            updatedAt = 1700000000000
        }.sanitizeInPlace()
        assertEquals(listOf("a b", "c d", "e f"), sep.tags)
        val src = Vault(rev = 1, updatedAt = 1700000000000, items = mutableListOf(sep))
        val got = KdbxVault.decode(KdbxVault.encode(src, "pw"), "pw").items.first()
        assertEquals(sep.tags, got.tags)
    }

    @Test
    fun `sanitized trims BOM like extension normalizeVault JS trim`() {
        val it = VaultItem(id = "33333333-3333-3333-3333-333333333333").apply {
            type = "password"
            title = "\uFEFF"
            tags = listOf("\uFEFF", "ok\uFEFF")
            fields["username"] = "\uFEFF"
            fields["url"] = "https://a.b/\uFEFF"
            fields["notes"] = "\uFEFFnote\uFEFF"
            fields["password"] = "\uFEFF"
            entries += FieldEntry("key", " v\uFEFF")
            entries += FieldEntry("secret", "\uFEFF", secret = true)
            createdAt = 1700000000000
            updatedAt = 1700000000000
        }.sanitizeInPlace()
        assertEquals("", it.title)
        assertEquals(listOf("ok"), it.tags)
        assertEquals("", it.fields["username"])
        assertEquals("https://a.b/", it.fields["url"])
        assertEquals("note", it.fields["notes"])
        assertEquals("\uFEFF", it.fields["password"])
        assertEquals("v", it.entries[0].value)
        assertEquals("\uFEFF", it.entries[1].value)
    }
}
