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
    fun `csv export carries folder and import restores tag`() {
        val csv = Interop.exportCsv(vault())
        assertTrue(csv.lineSequence().drop(1).first().startsWith("工作,"))
        val back = Interop.importCsv(csv)
        assertEquals(listOf("工作"), back.first().tags)
    }
}
