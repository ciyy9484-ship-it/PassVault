package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KdbxVaultTest {

    private fun sampleVault(): Vault {
        val pw = VaultItem(id = "11111111-1111-1111-1111-111111111111").apply {
            type = "password"
            title = "测试网站"
            fields["username"] = "root"
            fields["password"] = "pw!123"
            fields["url"] = "https://example.com"
            fields["totpSecret"] = "JBSWY3DPEHPK3PXP"
            tags = listOf("work")
            favorite = true
            createdAt = 1700000000000
            updatedAt = 1700000100000
        }
        val note = VaultItem(id = "22222222-2222-2222-2222-222222222222").apply {
            type = "note"
            title = "服务器笔记"
            fields["content"] = "# 标题\n- 条目一\n![](https://should-not-match)"
            createdAt = 1700000000000
            updatedAt = 1700000200000
        }
        return Vault(rev = 3, updatedAt = 1700000200000, items = mutableListOf(pw, note))
    }

    @Test
    fun `round trip preserves fields`() {
        val src = sampleVault()
        val bytes = KdbxVault.encode(src, "master-pw")
        assertTrue(KdbxVault.isKdbx(bytes))
        assertFalse(Interop.looksLikeJson(bytes))

        val back = KdbxVault.decode(bytes, "master-pw")
        assertEquals(2, back.items.size)

        val backPw = back.items.first { it.title == "测试网站" }
        assertEquals("root", backPw.fields["username"])
        assertEquals("pw!123", backPw.fields["password"])
        assertEquals("https://example.com", backPw.fields["url"])
        assertEquals("JBSWY3DPEHPK3PXP", backPw.fields["totpSecret"])
        assertEquals("work", backPw.tags.firstOrNull())
        assertTrue(backPw.favorite)
        assertEquals("11111111-1111-1111-1111-111111111111", backPw.id)

        val backNote = back.items.first { it.title == "服务器笔记" }
        assertEquals("note", backNote.type)
        assertEquals("# 标题\n- 条目一\n![](https://should-not-match)", backNote.fields["content"])
        assertFalse(backNote.favorite)
    }

    @Test
    fun `manual note order survives kdbx round trip`() {
        val src = sampleVault()
        val note = src.items.single { it.type == "note" }
        val other = VaultItem(id = "33333333-3333-3333-3333-333333333333", type = "note", title = "另一条笔记")
        src.items.add(other)
        assertTrue(moveNote(listOf(note, other), other.id, note.id, afterTarget = false, NoteSort.Updated))
        val back = KdbxVault.decode(KdbxVault.encode(src, "fixture-key"), "fixture-key")
        val sorted = back.items.filter { it.type == "note" }.sortedWith(NoteSort.Manual.comparator(true))
        assertEquals(listOf(other.id, note.id), sorted.map { it.id })
        assertTrue(sorted.all { it.noteOrder != null })
        assertEquals(note.fields["content"], sorted.last().fields["content"])
    }

    @Test
    fun `deleted items propagate through kdbx`() {
        val src = sampleVault()
        val del = VaultItem(id = "33333333-3333-3333-3333-333333333333").apply {
            type = "password"
            title = "被删条目"
            fields["username"] = "gone"
            deleted = true
            updatedAt = 1700000300000
        }
        src.items += del
        val bytes = KdbxVault.encode(src, "master-pw")
        val back = KdbxVault.decode(bytes, "master-pw")
        assertEquals(3, back.items.size)
        val backDel = back.items.first { it.id == "33333333-3333-3333-3333-333333333333" }
        assertTrue(backDel.deleted)
        assertEquals("gone", backDel.fields["username"])
    }

    @Test
    fun `wrong password is rejected`() {
        val bytes = KdbxVault.encode(sampleVault(), "master-pw")
        var threw = false
        try {
            KdbxVault.decode(bytes, "wrong-pw")
        } catch (e: KdbxVault.KdbxBadPassword) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun `totp conversion round trip`() {
        val uri = KdbxVault.totpToOtpauth("jbswy3dpehpk3pxp", "Example")
        assertTrue(uri.startsWith("otpauth://totp/"))
        assertTrue(uri.contains("secret=JBSWY3DPEHPK3PXP"))
        assertEquals("JBSWY3DPEHPK3PXP", KdbxVault.otpauthToSecret(uri))
        // 已是 otpauth 的输入原样保留
        assertEquals("otpauth://totp/x?secret=ABC", KdbxVault.totpToOtpauth("otpauth://totp/x?secret=ABC", "t"))
    }

    @Test
    fun `bitwarden json export import round trip`() {
        val src = sampleVault()
        val jsonText = Interop.exportBitwardenJson(src)
        assertTrue(Interop.looksLikeJson(jsonText.toByteArray()))
        val items = Interop.importBitwardenJson(jsonText)
        assertEquals(2, items.size)
        val login = items.first { it.title == "测试网站" }
        assertEquals("root", login.fields["username"])
        assertEquals("pw!123", login.fields["password"])
        assertEquals("https://example.com", login.fields["url"])
        assertTrue(login.fields["totpSecret"].orEmpty().isNotBlank())
        val note = items.first { it.title == "服务器笔记" }
        assertEquals("note", note.type)
        assertEquals("# 标题\n- 条目一\n![](https://should-not-match)", note.fields["content"])
    }

    @Test
    fun `csv export import round trip`() {
        val src = sampleVault()
        val csv = Interop.exportCsv(src)
        assertTrue(Interop.looksLikeCsv(csv.toByteArray()))
        val items = Interop.importCsv(csv)
        assertEquals(2, items.size)
        val login = items.first { it.title == "测试网站" }
        assertEquals("root", login.fields["username"])
        assertEquals("pw!123", login.fields["password"])
        assertTrue(login.fields["totpSecret"].orEmpty().isNotBlank())
        val note = items.first { it.title == "服务器笔记" }
        assertEquals("note", note.type)
    }

    @Test
    fun `custom entries survive kdbx round trip`() {
        val src = sampleVault()
        val custom = VaultItem(id = "44444444-4444-4444-8444-444444444444", type = "custom", title = "自定义")
        custom.entries.add(FieldEntry("卡号", "1234", secret = true))
        custom.entries.add(FieldEntry("备注", "hello", secret = false))
        src.items.add(custom)
        val back = KdbxVault.decode(KdbxVault.encode(src, "master-pw"), "master-pw")
        val got = back.items.first { it.id == custom.id }
        assertEquals(2, got.entries.size)
        assertEquals("1234", got.entries.first { it.key == "卡号" }.value)
        assertTrue(got.entries.first { it.key == "卡号" }.secret)
    }

}
