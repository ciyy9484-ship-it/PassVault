package com.passvault.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 跨端导入/导出空白判定对齐扩展 interop.js（JS String.prototype.trim）：
 * BOM(U+FEFF) 在 JS 里是空白（Kotlin isBlank/trim 不视为空白）；
 * U+001C–U+001F 在 JS 里不是空白（Kotlin isBlank/trim 视为空白）。
 * 期望值来自 probe-interop-ext.txt（扩展实测输出）。
 */
class InteropJsWhitespaceTest {

    private val bom = "\uFEFF"
    private val sep = "\u001C"
    private val NBSP_STR = "\u00A0"
    private val json = Json { ignoreUnknownKeys = true }

    private fun item(fields: Map<String, String>, title: String = "t") = VaultItem(
        id = "w1",
        type = "password",
        title = title,
        fields = LinkedHashMap(fields),
    )

    private fun exportJson(v: VaultItem): JsonObject =
        json.parseToJsonElement(Interop.exportBitwardenJson(Vault(items = mutableListOf(v)))).jsonObject

    private fun exportJsonItem(v: VaultItem): JsonObject =
        exportJson(v)["items"]!!.jsonArray[0].jsonObject

    private fun csvRow(v: VaultItem): List<String> =
        Interop.parseCsv(Interop.exportCsv(Vault(items = mutableListOf(v))))[1]

    @Test
    fun jsonImportBomTitleSkippedAndSepTitleKept() {
        val text = """{"items":[""" +
            """{"type":1,"name":"$bom","login":{"username":"u","password":"p"}},""" +
            """{"type":1,"name":"$sep","login":{"username":"u","password":"p"}}]}"""
        val r = Interop.importBitwardenJsonExt(text)
        assertEquals(1, r.skipped)
        assertEquals(listOf(sep), r.items.map { it.title })
    }

    @Test
    fun jsonImportFieldCleanupAndEntriesFollowJsTrim() {
        val text = """{"items":[{"type":1,"name":"n","login":{"username":"$bom","password":"p"},""" +
            """"fields":[{"name":"$bom","value":"v","type":0},{"name":"$sep","value":"v","type":0}]}]}"""
        val parsed = Interop.importBitwardenJson(text).single()
        assertFalse(parsed.fields.containsKey("username"))
        assertEquals(listOf(sep), parsed.entries.map { it.key })
    }

    @Test
    fun jsonExportDropsBomOnlyFieldsAndKeepsSepOnly() {
        val fields = exportJsonItem(
            item(mapOf("username" to "u", "password" to "p", "custom" to bom, "sep" to sep)),
        )["fields"]!!.jsonArray
        assertEquals(1, fields.size)
        assertEquals("sep", fields[0].jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(sep, fields[0].jsonObject["value"]!!.jsonPrimitive.content)
    }

    @Test
    fun jsonExportTotpAndUrlFollowJsTrim() {
        val bomLogin = exportJsonItem(
            item(mapOf("username" to "u", "password" to "p", "totpSecret" to bom, "url" to bom)),
        )["login"]!!.jsonObject
        assertEquals(JsonNull, bomLogin["totp"])
        assertEquals(JsonNull, bomLogin["uris"])
        val sepLogin = exportJsonItem(
            item(mapOf("username" to "u", "password" to "p", "totpSecret" to sep, "url" to sep)),
        )["login"]!!.jsonObject
        assertEquals("otpauth://totp/t?secret=$sep", sepLogin["totp"]!!.jsonPrimitive.content)
        assertEquals(sep, sepLogin["uris"]!!.jsonArray[0].jsonObject["uri"]!!.jsonPrimitive.content)
    }

    @Test
    fun csvExportTotpAndFieldsFollowJsTrim() {
        val bomRow = csvRow(item(mapOf("username" to "u", "password" to "p", "totpSecret" to bom, "custom" to bom)))
        assertEquals("", bomRow[5])
        assertEquals("", bomRow[10])
        val sepRow = csvRow(item(mapOf("username" to "u", "password" to "p", "totpSecret" to sep, "custom" to sep)))
        assertEquals("custom: $sep", sepRow[5])
        assertEquals("otpauth://totp/t?secret=$sep", sepRow[10])
    }

    @Test
    fun encodeCsvFieldsAmbiguityAndKeyFilterFollowJsTrim() {
        val bomEdge = Interop.encodeCsvFields(listOf(FieldEntry("${bom}k", "v", false)))
        assertTrue(bomEdge.startsWith("~PVCSV1~"))
        val sepEdge = Interop.encodeCsvFields(listOf(FieldEntry("${sep}k", "v", false)))
        assertEquals("${sep}k: v", sepEdge)
        assertEquals("$sep: v", Interop.encodeCsvFields(listOf(FieldEntry(sep, "v", false))))
    }

    @Test
    fun csvImportRowsAndNamesFollowJsTrim() {
        val csv = "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n" +
            ",0,login,$bom,,0,,u,p,\n" +
            ",0,login,$sep,,0,,u,p,\n"
        val items = Interop.importCsv(csv)
        assertEquals(listOf(sep), items.map { it.title })
        val rows = Interop.parseCsv("$bom\n$sep\n")
        assertEquals(listOf(listOf(sep)), rows)
    }

    @Test
    fun looksLikeJsonTrimsJsWhitespaceOnly() {
        val body = "{\"items\":[],\"name\":\"x\"}"
        assertTrue(Interop.looksLikeJson("$bom$body".toByteArray(Charsets.UTF_8)))
        assertFalse(Interop.looksLikeJson("$sep$body".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun csvImportEmptyFieldCleanupFollowsJsTrim() {
        val csv = "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n" +
            ",0,login,keep,$bom,,0,,u,p,\n" +
            ",0,login,keep2,$sep,,0,,u,p,\n"
        val items = Interop.importCsv(csv)
        assertEquals(2, items.size)
        assertFalse(items[0].fields.containsKey("notes"))
        assertEquals(sep, items[1].fields["notes"])
    }
    /**
     * KDBX 解码后的空字段清理必须对齐扩展 kdbx.decode：
     * 扩展 kdbx.js decode 只删 `null` / 空串（`fields[k] == null || fields[k] === ''`），
     * BOM-only / NBSP-only 等非空字段保留（kdbx-roundtrip [15] r43-bom-protected：BOM-only 密码解码保留、再保存幂等）；
     * plain 字段（username/url/notes/content）的 JS trim 由 sanitized() 与扩展 normalizeVault 负责，不在 decode 里做。
     */
    @Test
    fun kdbxDecodeEmptyFieldCleanupMatchesExtensionDecode() {
        val src = Vault(rev = 1, updatedAt = 1700000000000, items = mutableListOf(
            VaultItem(id = "22222222-2222-2222-2222-222222222222").apply {
                type = "password"
                title = "blank-cleanup"
                fields["bomOnly"] = bom          // 非空 → 扩展 decode 保留
                fields["nbspOnly"] = NBSP_STR    // 非空 → 扩展 decode 保留
                fields["empty"] = ""             // 空串 → 扩展 decode 删除
                fields["password"] = bom         // BOM-only 密码 → 扩展 decode 保留（r43-bom-protected）
                fields["keep"] = "v"
                createdAt = 1700000000000
                updatedAt = 1700000000000
            }
        ))
        val back = KdbxVault.decode(KdbxVault.encode(src, "pw"), "pw")
        val f = back.items.first().fields
        assertEquals("BOM-only 字段应对齐扩展 decode 保留", bom, f["bomOnly"])
        assertEquals("NBSP-only 字段应对齐扩展 decode 保留", NBSP_STR, f["nbspOnly"])
        assertEquals("BOM-only 密码应对齐扩展 decode 保留", bom, f["password"])
        assertFalse("空串字段应删除（对齐扩展 decode）", f.containsKey("empty"))
        assertEquals("v", f["keep"])
    }
}
