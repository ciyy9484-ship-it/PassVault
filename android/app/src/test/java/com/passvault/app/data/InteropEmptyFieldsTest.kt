package com.passvault.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 导出 Bitwarden JSON/CSV 的空字段口径（G 跨端，对齐扩展端 interop.js）：
 * 空/空白 totpSecret 不能变成 otpauth://...?secret= 垃圾 URI；
 * 空串 username/password/notes 导出 JSON 为 null（扩展 `f.x || null`）；note 缺 content 导出空串。
 */
class InteropEmptyFieldsTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun item(fields: Map<String, String>, type: String = "password") = VaultItem(
        id = "e1",
        type = type,
        title = "空字段",
        fields = LinkedHashMap(fields),
    )

    private fun exportJson(item: VaultItem): JsonObject {
        val root = json.parseToJsonElement(Interop.exportBitwardenJson(Vault(items = mutableListOf(item)))).jsonObject
        return root["items"]!!.jsonArray.single().jsonObject
    }

    @Test
    fun `empty or blank totp secret never exports a garbage otpauth uri`() {
        for (secret in listOf("", "   ", "\t")) {
            val vault = Vault(items = mutableListOf(item(mapOf("username" to "u", "password" to "p", "totpSecret" to secret))))
            val login = exportJson(vault.items.single())["login"]!!.jsonObject
            val totp = login["totp"]?.jsonPrimitive?.contentOrNull
            assertEquals("totpSecret=[$secret] 不应导出 otpauth URI", null, totp)
            val csv = Interop.exportCsv(vault)
            assertFalse("totpSecret=[$secret] 导出 CSV 不应含 otpauth：$csv", csv.contains("otpauth://"))
            assertFalse("totpSecret=[$secret] 导出 CSV 不应含 ?secret=", csv.contains("?secret="))
        }
    }

    @Test
    fun `bitwarden folder bookkeeping field is not exported`() {
        val item = item(mapOf("username" to "u", "password" to "p", "bwId" to "c1", "bwFolderId" to "f1", "bwDirty" to "1"))
        val out = exportJson(item)
        assertEquals("bwFolderId 是内部记账字段，不应进导出自定义字段", "null", out["fields"]?.toString() ?: "null")
        val csv = Interop.exportCsv(Vault(items = mutableListOf(item)))
        assertFalse("CSV 导出不应含 bwFolderId：$csv", csv.contains("bwFolderId"))
    }

    @Test
    fun `empty string standard fields export as null like the extension`() {
        val loginItem = exportJson(item(mapOf("username" to "", "password" to "", "notes" to "", "url" to "")))
        val login = loginItem["login"]!!.jsonObject
        assertEquals(null, login["username"]?.jsonPrimitive?.contentOrNull)
        assertEquals(null, login["password"]?.jsonPrimitive?.contentOrNull)
        assertEquals(null, loginItem["notes"]?.jsonPrimitive?.contentOrNull)
        assertEquals(null, login["uris"]?.jsonPrimitive?.contentOrNull)
        val note = exportJson(item(mapOf("isMarkdown" to "1"), type = "note"))
        assertEquals("", note["notes"]?.jsonPrimitive?.contentOrNull)
    }
}
