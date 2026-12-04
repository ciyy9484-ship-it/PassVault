package com.passvault.app

import com.passvault.app.data.Vault
import com.passvault.app.data.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncConflictTest {

    private val id = "11111111-1111-1111-1111-111111111111"

    private fun item(
        updatedAt: Long = 1000,
        deleted: Boolean = false,
        username: String = "old-user",
        password: String = "old-pass",
    ) = VaultItem(
        id = id,
        type = "password",
        title = "站点",
        updatedAt = updatedAt,
        createdAt = 1000,
        deleted = deleted,
        fields = mutableMapOf("username" to username, "password" to password),
    )

    private fun baseOf(item: VaultItem): Map<String, String> =
        App.baseHashes(Vault(items = mutableListOf(item)))

    @Test
    fun `both sides edited same item keeps a conflict copy`() {
        val base = item()
        val local = item(updatedAt = 2000, password = "local-pass")
        val remote = item(updatedAt = 3000, username = "remote-user")
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(local)),
            Vault(items = mutableListOf(remote)),
            baseOf(base),
        ).first
        assertEquals(2, merged.items.size)
        val winner = merged.items.first { it.fields["username"] == "remote-user" }
        assertEquals("old-pass", winner.fields["password"])
        val copy = merged.items.first { it.title.contains("冲突副本") }
        assertEquals(id, copy.fields["conflictOf"])
        assertEquals("local-pass", copy.fields["password"])
    }

    @Test
    fun `only remote edit is applied without a copy`() {
        val base = item()
        val local = item()
        val remote = item(updatedAt = 2000, username = "remote-user")
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(local)),
            Vault(items = mutableListOf(remote)),
            baseOf(base),
        ).first
        assertEquals(1, merged.items.size)
        assertEquals("remote-user", merged.items.single().fields["username"])
    }

    @Test
    fun `remote delete removes an unchanged local item`() {
        val base = item()
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(item())),
            Vault(items = mutableListOf()),
            baseOf(base),
        ).first
        assertEquals(0, merged.items.size)
    }

    @Test
    fun `remote delete does not lose a locally edited item`() {
        val base = item()
        val local = item(updatedAt = 2000, password = "new-pass")
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(local)),
            Vault(items = mutableListOf()),
            baseOf(base),
        ).first
        assertEquals(1, merged.items.size)
        assertEquals("new-pass", merged.items.single().fields["password"])
    }

    @Test
    fun `local delete propagates when remote is unchanged`() {
        val base = item()
        val tombstone = item(updatedAt = 2000, deleted = true)
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(tombstone)),
            Vault(items = mutableListOf(item())),
            baseOf(base),
        ).first
        assertEquals(1, merged.items.size)
        assertTrue(merged.items.single().deleted)
    }

    @Test
    fun `remote edit wins over local delete`() {
        val base = item()
        val tombstone = item(updatedAt = 2000, deleted = true)
        val remote = item(updatedAt = 3000, password = "remote-new")
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(tombstone)),
            Vault(items = mutableListOf(remote)),
            baseOf(base),
        ).first
        assertEquals(1, merged.items.size)
        assertEquals("remote-new", merged.items.single().fields["password"])
        assertTrue(!merged.items.single().deleted)
    }
}
