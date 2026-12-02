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
}
