package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityAuditTest {

    private fun pw(
        id: String,
        password: String,
        title: String = id,
        totp: String = "",
        updatedAt: Long = 1_000L,
    ) = VaultItem(id = id, type = "password", title = title, updatedAt = updatedAt).apply {
        fields["password"] = password
        if (totp.isNotBlank()) fields["totpSecret"] = totp
    }

    @Test
    fun `weak password rules`() {
        assertTrue(SecurityAudit.isWeak("1234"))            // 太短
        assertTrue(SecurityAudit.isWeak("abcdefgh"))        // 只有一种字符类型且不够长
        assertTrue(SecurityAudit.isWeak("aaaaaaaaaa"))      // 几乎同一种字符
        assertTrue(SecurityAudit.isWeak("password1"))       // 常见口令
        assertFalse(SecurityAudit.isWeak("Tr0ub4dor&3"))    // 足够强
        assertFalse(SecurityAudit.isWeak(""))               // 空密码不算弱密码
        assertFalse(SecurityAudit.isWeak("abcdefghijkl"))   // 12 位纯小写可接受
    }

    @Test
    fun `audit finds weak reused stale and no-2fa among password items only`() {
        val now = 1_000_000_000_000L
        val day = 24L * 3600 * 1000
        val totp = "JBSWY3DPEHPK3PXP"
        val items = listOf(
            pw("weak1", "123", updatedAt = now - 10 * day, totp = totp),
            pw("reuse1", "Str0ng!Passw0rd", title = "A", updatedAt = now, totp = totp),
            pw("reuse2", "Str0ng!Passw0rd", title = "B", updatedAt = now, totp = totp),
            pw("stale1", "An0ther!Str0ng#Pw", title = "Old", updatedAt = now - 200 * day, totp = totp),
            pw("fresh", "Y3tAn0ther!Strong", title = "New", updatedAt = now, totp = ""),
            // 非密码类型、已删除条目都不参与统计
            VaultItem(id = "note", type = "note", title = "n").apply { fields["password"] = "123" },
            VaultItem(id = "del", type = "password", title = "del", deleted = true).apply { fields["password"] = "123" },
        )
        val r = SecurityAudit.audit(items, now)
        assertEquals(5, r.total)
        assertEquals(listOf("weak1"), r.weak.map { it.id })
        assertEquals(1, r.reused.size)
        assertEquals(setOf("reuse1", "reuse2"), r.reused.single().map { it.id }.toSet())
        assertEquals(listOf("stale1"), r.stale.map { it.id })
        assertEquals(listOf("fresh"), r.no2fa.map { it.id })
        assertEquals(3, r.todoCount)
    }

    @Test
    fun `blank passwords are not grouped as reused`() {
        val items = listOf(pw("a", ""), pw("b", ""), pw("c", ""))
        val r = SecurityAudit.audit(items)
        assertTrue(r.weak.isEmpty())
        assertTrue(r.reused.isEmpty())
    }

    @Test
    fun `empty vault is clean`() {
        val r = SecurityAudit.audit(emptyList())
        assertEquals(0, r.total)
        assertEquals(0, r.todoCount)
    }
}
