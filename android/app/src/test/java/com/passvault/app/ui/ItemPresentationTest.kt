package com.passvault.app.ui

import com.passvault.app.data.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Test

class ItemPresentationTest {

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
