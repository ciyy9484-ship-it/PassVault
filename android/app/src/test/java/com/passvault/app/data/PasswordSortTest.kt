package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PasswordSortTest {

    private fun item(id: String, title: String, updatedAt: Long = 0, favorite: Boolean = false) =
        VaultItem(id = id, type = "password", title = title, updatedAt = updatedAt, favorite = favorite)

    @Test
    fun `title sort is alphabetical`() {
        val list = listOf(item("1", "Banana"), item("2", "apple"), item("3", "Cherry"))
        val sorted = list.sortedWith(passwordSortComparator(PasswordSort.Title))
        assertEquals(listOf("apple", "Banana", "Cherry"), sorted.map { it.title })
    }

    @Test
    fun `updated sort puts newest first and ties by title`() {
        val list = listOf(
            item("1", "B", updatedAt = 10),
            item("2", "A", updatedAt = 30),
            item("3", "C", updatedAt = 30),
        )
        val sorted = list.sortedWith(passwordSortComparator(PasswordSort.Updated))
        assertEquals(listOf("A", "C", "B"), sorted.map { it.title })
    }

    @Test
    fun `favorite sort puts favorites first then title`() {
        val list = listOf(
            item("1", "B"),
            item("2", "Z", favorite = true),
            item("3", "A", favorite = true),
        )
        val sorted = list.sortedWith(passwordSortComparator(PasswordSort.Favorite))
        assertEquals(listOf("A", "Z", "B"), sorted.map { it.title })
    }
}
