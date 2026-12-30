package com.passvault.app.ui

import com.passvault.app.data.VaultItem
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test

class NoteCategoryCountTest {

    private fun item(type: String, deleted: Boolean = false) = VaultItem(id = UUID.randomUUID().toString(), type = type).apply {
        this.deleted = deleted
    }

    @Test
    fun `all counts only note types`() {
        val items = listOf(
            item("password"),
            item("card"),
            item("bank"),
            item("identity"),
            item("note"),
            item("vps"),
            item("domain"),
            item("note", deleted = true),
            item("vps", deleted = true),
        )
        assertEquals(3, noteCategoryCount(items, "all"))
    }

    @Test
    fun `specific category counts by type`() {
        val items = listOf(
            item("note"),
            item("note"),
            item("vps"),
            item("domain"),
            item("cert"),
            item("panel"),
            item("custom"),
            item("password"),
            item("note", deleted = true),
        )
        assertEquals(2, noteCategoryCount(items, "note"))
        assertEquals(1, noteCategoryCount(items, "vps"))
        assertEquals(1, noteCategoryCount(items, "domain"))
        assertEquals(1, noteCategoryCount(items, "cert"))
        assertEquals(1, noteCategoryCount(items, "panel"))
        assertEquals(1, noteCategoryCount(items, "custom"))
        assertEquals(0, noteCategoryCount(items, "bank"))
    }
}
