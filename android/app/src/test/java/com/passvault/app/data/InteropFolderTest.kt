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

    @Test
    fun `imported timestamps come from the file, so an old backup cannot overwrite newer local data`() {
        // 官方 Bitwarden JSON 带 creationDate/revisionDate。导入必须沿用它；
        // 若像以前那样刷成「现在」，再导入旧备份会把较新的本地修改静默盖掉。
        val json = """
            {"encrypted":false,"folders":[],"items":[
              {"id":"x","type":1,"name":"站点","favorite":false,
               "login":{"username":"u","password":"old-pw"},
               "creationDate":"2024-01-01T00:00:00Z",
               "revisionDate":"2024-01-02T00:00:00Z"}
            ]}
        """.trimIndent()
        val imported = Interop.importBitwardenJson(json).single()
        assertEquals(1704153600000L, imported.updatedAt) // 2024-01-02T00:00:00Z
        assertEquals(1704067200000L, imported.createdAt) // 2024-01-01T00:00:00Z

        // 本地同 id 且更新（2024-01-11）→ 导入旧文件不能覆盖
        val localItem = VaultItem(
            id = "x", title = "站点", updatedAt = 1704931200000,
            fields = mutableMapOf("username" to "u", "password" to "new-pw"),
        )
        val merged = com.passvault.app.App.mergeVaults(
            Vault(items = mutableListOf(localItem)),
            Vault(items = mutableListOf(imported)),
        ).first
        assertEquals("new-pw", merged.items.single().fields["password"])
    }

    @Test
    fun `bitwarden export carries timestamps for round trip`() {
        val item = VaultItem(
            id = "x", title = "站点", createdAt = 1704067200000, updatedAt = 1704153600000,
            fields = mutableMapOf("username" to "u", "password" to "p"),
        )
        val json = Interop.exportBitwardenJson(Vault(items = mutableListOf(item)))
        assertTrue(json.contains("2024-01-01T00:00:00Z"))
        assertTrue(json.contains("2024-01-02T00:00:00Z"))
        val back = Interop.importBitwardenJson(json).single()
        assertEquals(1704153600000L, back.updatedAt)
    }

    @Test
    fun `csv import has no timestamps and only fills missing entries`() {
        // CSV 没有时间来源：置 0，重复导入不会把导入时刻当成最新修改
        val csv = Interop.exportCsv(vault())
        val back = Interop.importCsv(csv)
        assertTrue(back.isNotEmpty())
        assertTrue(back.all { it.updatedAt == 0L && it.createdAt == 0L })
    }

    @Test
    fun `bitwarden json card and identity are imported as custom entries`() {
        val json = """
            {"encrypted":false,"items":[
              {"id":"card","type":3,"name":"银行卡","card":{"cardholderName":"张三","brand":"Visa","number":"4111","expMonth":"01","expYear":"2030","code":"123"}},
              {"id":"idn","type":4,"name":"身份","identity":{"firstName":"San","lastName":"Zhang","email":"a@b.c","ssn":"111222"}}
            ]}
        """.trimIndent()
        val items = Interop.importBitwardenJson(json)
        val card = items.first { it.title == "银行卡" }
        assertEquals("custom", card.type)
        assertTrue(card.entries.any { it.key == "卡号" && it.value == "4111" && it.secret })
        assertTrue(card.entries.any { it.key == "安全码" && it.secret })
        val idn = items.first { it.title == "身份" }
        assertEquals("custom", idn.type)
        assertTrue(idn.entries.any { it.key == "姓名" && it.value == "San Zhang" })
        assertTrue(idn.entries.any { it.key == "证件号" && it.value == "111222" && it.secret })
    }

    @Test
    fun `encrypted bitwarden export is rejected instead of imported as garbage`() {
        try {
            Interop.importBitwardenJsonExt("""{"encrypted":true,"data":"cipher"}""")
            throw IllegalStateException("加密导出必须被拒绝")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("encrypted"))
        }
    }

    @Test
    fun `a malformed item does not abort the whole json import`() {
        val json = """
            {"encrypted":false,"items":[
              {"id":"ok","type":1,"name":"好条目","login":{"username":"u","password":"p"}},
              {"type":1,"name":""},
              123
            ]}
        """.trimIndent()
        val result = Interop.importBitwardenJsonExt(json)
        assertEquals(1, result.items.size)
        assertEquals("好条目", result.items.single().title)
        assertEquals(1, result.skipped)
    }

    @Test
    fun `csv export neutralizes formula cells and import restores them`() {
        // Excel 会把 = 开头的单元格当公式：导出前置 '，导入还原，保证应用内往返不变
        val item = VaultItem(
            id = "f", title = "=cmd|' /C calc'!A0",
            fields = mutableMapOf("username" to "u", "password" to "=1+2"),
        )
        val csv = Interop.exportCsv(Vault(items = mutableListOf(item)))
        assertTrue(csv.contains("'=cmd"))
        assertTrue(csv.contains("'=1+2"))
        val back = Interop.importCsv(csv).single()
        assertEquals("=cmd|' /C calc'!A0", back.title)
        assertEquals("=1+2", back.fields["password"])
    }
}
