package com.passvault.app

import com.passvault.app.data.Vault
import com.passvault.app.data.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AppSyncTest {

    @Test
    fun `derived note fields do not look like a change`() {
        val local = Vault(items = mutableListOf(
            VaultItem(id = "1", type = "note", title = "n", fields = mutableMapOf("content" to "x"))
        ))
        val remote = Vault(items = mutableListOf(
            VaultItem(id = "1", type = "note", title = "n", fields = mutableMapOf("content" to "x", "isMarkdown" to "1"))
        ))
        assertEquals(App.comparableItems(local), App.comparableItems(remote))
    }

    @Test
    fun `blank fields are ignored but real changes are not`() {
        val local = Vault(items = mutableListOf(
            VaultItem(id = "1", title = "a", fields = mutableMapOf("username" to "u", "url" to ""))
        ))
        val remote = Vault(items = mutableListOf(
            VaultItem(id = "1", title = "a", fields = mutableMapOf("username" to "u"))
        ))
        assertEquals(App.comparableItems(local), App.comparableItems(remote))

        val changed = Vault(items = mutableListOf(
            VaultItem(id = "1", title = "a", fields = mutableMapOf("username" to "u2"))
        ))
        assertNotEquals(App.comparableItems(local), App.comparableItems(changed))
    }

    @Test
    fun `comparable items ignore list order`() {
        val a = VaultItem(id = "a", title = "A")
        val b = VaultItem(id = "b", title = "B")
        assertEquals(App.comparableItems(Vault(items = mutableListOf(a, b))), App.comparableItems(Vault(items = mutableListOf(b, a))))
    }

    @Test
    fun `serialized response may update vault only for its active session`() {
        assertEquals(true, bwResponseMayUpdateVault(7, 7))
        // lock and account switch each advance generation; the late response cannot restore vault data
        assertEquals(false, bwResponseMayUpdateVault(7, 8))
        assertEquals(false, bwResponseMayUpdateVault(7, 9))
    }

    @Test
    fun `rotated refresh token persists after lock but vault response does not`() {
        assertEquals(true, bwShouldPersistRefreshToken(true, "rotated-token"))
        assertEquals(false, bwShouldPersistRefreshToken(false, "rotated-token"))
        assertEquals(false, bwShouldPersistRefreshToken(true, null))
        assertEquals(false, bwResponseMayUpdateVault(12, 13))
    }

    @Test
    fun `late bitwarden response cannot restore a logged out session`() {
        assertEquals(true, bwSessionMayBeWritten(3, 3))
        // logout advances the epoch: a late login/pull/push response must not write session back
        assertEquals(false, bwSessionMayBeWritten(3, 4))
        assertEquals(false, bwSessionMayBeWritten(0, 1))
    }

    @Test
    fun `equal timestamps converge regardless of merge direction`() {
        val local = Vault(items = mutableListOf(VaultItem(id = "x", title = "A", updatedAt = 100)))
        val remote = Vault(items = mutableListOf(VaultItem(id = "x", title = "B", updatedAt = 100)))
        val one = App.mergeVaults(local, remote).first.items.single().title
        val two = App.mergeVaults(remote, local).first.items.single().title
        assertEquals(one, two)
    }

    @Test
    fun `whitespace-only password change still counts as a change`() {
        // 对齐 KdbxVault decode/encode：password 只跳过空串，NBSP/纯空格是有效内容，必须上传
        val remote = Vault(items = mutableListOf(
            VaultItem(id = "1", title = "a", fields = mutableMapOf("username" to "u"))
        ))
        val nbsp = Vault(items = mutableListOf(
            VaultItem(id = "1", title = "a", fields = mutableMapOf("username" to "u", "password" to "\u00A0"))
        ))
        val space = Vault(items = mutableListOf(
            VaultItem(id = "1", title = "a", fields = mutableMapOf("username" to "u", "password" to " "))
        ))
        assertNotEquals(App.comparableItems(remote), App.comparableItems(nbsp))
        assertNotEquals(App.comparableItems(remote), App.comparableItems(space))
    }

    @Test
    fun `blank totp secret is ignored like encode skips it`() {
        // KdbxVault encode 用 JsText.isBlank 跳过 totpSecret（BOM/NBSP 都算空白），比较投影须一致
        val remote = Vault(items = mutableListOf(
            VaultItem(id = "1", title = "a", fields = mutableMapOf("username" to "u"))
        ))
        val bom = Vault(items = mutableListOf(
            VaultItem(id = "1", title = "a", fields = mutableMapOf("username" to "u", "totpSecret" to "\uFEFF"))
        ))
        val nbsp = Vault(items = mutableListOf(
            VaultItem(id = "1", title = "a", fields = mutableMapOf("username" to "u", "totpSecret" to "\u00A0"))
        ))
        assertEquals(App.comparableItems(remote), App.comparableItems(bom))
        assertEquals(App.comparableItems(remote), App.comparableItems(nbsp))
    }

    @Test
    fun `bom-only password is a real change`() {
        val remote = Vault(items = mutableListOf(
            VaultItem(id = "1", title = "a", fields = mutableMapOf("username" to "u"))
        ))
        val bom = Vault(items = mutableListOf(
            VaultItem(id = "1", title = "a", fields = mutableMapOf("username" to "u", "password" to "\uFEFF"))
        ))
        assertNotEquals(App.comparableItems(remote), App.comparableItems(bom))
    }


    @Test
    fun `late sync or import cannot write sync pass back after local wipe`() {
        assertEquals(true, wipeMayWritePrefs(4, 4))
        // wipeLocal advances the wipe epoch: a late sync/import/change-sync-password response must not write Prefs back
        assertEquals(false, wipeMayWritePrefs(4, 5))
        assertEquals(false, wipeMayWritePrefs(0, 1))
    }
}
