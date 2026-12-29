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
}
