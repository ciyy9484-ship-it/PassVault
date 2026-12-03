package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InteropFolderTest {

    private fun vault() = Vault(items = mutableListOf(
        VaultItem(
            id = "1", title = "示例", tags = listOf("工作"),
            fields = mutableMapOf("username" to "u", "password" to "p"),
        )
    ))

    @Test
    fun `json export carries folder and import restores tag`() {
        val json = Interop.exportBitwardenJson(vault())
        assertTrue(json.contains("\"folderId\":\"工作\""))
        val back = Interop.importBitwardenJson(json)
        assertEquals(listOf("工作"), back.first().tags)
    }

    @Test
    fun `secure-note custom fields survive Bitwarden JSON round trip`() {
        val note = VaultItem(id = "2", type = "note", title = "Secure note")
        note.fields["content"] = "note body"
        note.entries += FieldEntry("reference", "https://example.com", secret = false)
        note.entries += FieldEntry("recovery code", "sensitive-code", secret = true)

        val json = Interop.exportBitwardenJson(Vault(items = mutableListOf(note)))
        val exported = Interop.importBitwardenJson(json).single()

        assertEquals("note", exported.type)
        assertEquals("note body", exported.fields["content"])
        assertEquals(note.entries, exported.entries)
    }

    @Test
    fun `csv export carries folder and import restores tag`() {
        val csv = Interop.exportCsv(vault())
        assertTrue(csv.lineSequence().drop(1).first().startsWith("工作,"))
        val back = Interop.importCsv(csv)
        assertEquals(listOf("工作"), back.first().tags)
    }
}
