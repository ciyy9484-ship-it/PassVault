package com.passvault.app.ui

import com.passvault.app.data.FieldEntry
import com.passvault.app.data.VaultItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemPresentationTest {

    @Test
    fun `shared ui summary vectors match extension`() {
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/ui-summary-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource interop/ui-summary-cases.json")
        val cases = Json.parseToJsonElement(raw).jsonObject["cases"]!!.jsonArray
        assertTrue("ui-summary-cases 条数：${cases.size}", cases.size >= 25)
        for (c in cases) {
            val o = c.jsonObject
            val name = o["name"]!!.jsonPrimitive.content
            val src = o["item"]!!.jsonObject
            val item = VaultItem(id = name, type = src["type"]!!.jsonPrimitive.content)
            src["fields"]?.jsonObject?.forEach { (k, v) -> item.fields[k] = v.jsonPrimitive.content }
            src["entries"]?.jsonArray?.forEach { e ->
                val eo = e.jsonObject
                item.entries.add(
                    FieldEntry(
                        key = eo["key"]?.jsonPrimitive?.content ?: "",
                        value = eo["value"]?.jsonPrimitive?.content ?: "",
                        secret = eo["secret"]?.jsonPrimitive?.boolean ?: false,
                    ),
                )
            }
            assertEquals("$name 摘要", o["summary"]!!.jsonPrimitive.content, itemSummary(item))
            assertEquals("$name 预览", o["preview"]!!.jsonArray.map { it.jsonPrimitive.content }, previewLines(item))
        }
    }

    @Test
    fun `detail rows follow js trim like extension detailRows`() {
        val card = VaultItem(id = "d", type = "card", fields = mutableMapOf(
            "bank" to "\uFEFF", "cardNumber" to "1234", "cardholder" to "\u001C", "expiry" to " 12/29 ",
        ))
        assertEquals(
            listOf("卡号" to "1234", "持卡人" to "\u001C", "有效期" to " 12/29 "),
            detailRows(card).map { it.label to it.value },
        )
        val custom = VaultItem(id = "e", type = "custom", fields = mutableMapOf("notes" to "\u00A0"), entries = mutableListOf(
            FieldEntry(key = "\uFEFF", value = "v"),
            FieldEntry(key = "\u001C", value = "v2"),
            FieldEntry(key = "k ", value = "v3"),
            FieldEntry(key = "", value = "v4"),
        ))
        assertEquals(listOf("\u001C" to "v2", "k " to "v3"), detailRows(custom).map { it.label to it.value })
    }

    @Test
    fun `list summaries and previews never expose whole short numbers`() {
        for ((type, key, label) in listOf(
            Triple("card", "cardNumber", "卡号"),
            Triple("bank", "accountNumber", "账号"),
            Triple("identity", "documentNumber", "号码"),
        )) {
            val item = VaultItem(id = type, type = type)
            assertEquals(emptyList<String>(), previewLines(item))
            for ((input, mask) in listOf(
                " " to "", "7" to "••••", "012" to "••••", "1234" to "••••",
                " 1234" to "••••", "12-34" to "••••", "12345" to "•••• 2345", "00 12-34X" to "•••• 234X",
            )) {
                item.fields[key] = input
                assertEquals(type, if (type == "card") mask else "", itemSummary(item))
                assertEquals(type, if (mask.isEmpty()) emptyList() else listOf("$label: $mask"), previewLines(item))
            }
        }
    }

    @Test
    fun `details mark numbers and codes secret and show identity expiry once`() {
        val card = VaultItem(id = "c", type = "card", fields = mutableMapOf(
            "cardNumber" to "00001234", "cvv" to "073", "pin" to "0021",
        ))
        val bank = VaultItem(id = "b", type = "bank", fields = mutableMapOf("accountNumber" to "001"))
        val id = VaultItem(id = "i", type = "identity", fields = mutableMapOf(
            "documentNumber" to "0001X", "expiresAt" to "2030-12-31",
        ))
        fun secrets(item: VaultItem) = detailRows(item).filter { it.kind == RowKind.SECRET }.map { it.value }
        assertEquals(listOf("00001234", "073", "0021"), secrets(card))
        assertEquals(listOf("001"), secrets(bank))
        assertEquals(listOf("0001X"), secrets(id))
        assertEquals("•••• 1234", itemSummary(card))
        assertEquals(listOf("卡号: •••• 1234"), previewLines(card))
        assertEquals(RowKind.DATE, detailRows(id).single { it.value == "2030-12-31" }.kind)
    }
}
