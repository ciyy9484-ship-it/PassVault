package com.passvault.app.autofill

import com.passvault.app.data.FieldEntry
import com.passvault.app.data.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** AutofillMatcher.boundToPackage 的严格包绑定口径（设计 v4 B.3）。 */
class AutofillMatcherBoundTest {

    private fun item(
        id: String,
        title: String,
        type: String = "password",
        username: String = "alice@example.com",
        password: String = "pw123",
        url: String = "",
        favorite: Boolean = false,
        updatedAt: Long = 1L,
        deleted: Boolean = false,
        entries: List<FieldEntry> = emptyList(),
    ) = VaultItem(
        id = id,
        type = type,
        title = title,
        favorite = favorite,
        deleted = deleted,
        updatedAt = updatedAt,
        fields = buildMap {
            if (username.isNotEmpty()) put("username", username)
            if (password.isNotEmpty()) put("password", password)
            if (url.isNotEmpty()) put("url", url)
        }.toMutableMap(),
        entries = entries.toMutableList(),
    )

    @Test
    fun boundToPackage_onlyStrictPackageBindings() {
        val pkg = "com.example.reader"
        val items = listOf(
            item("uri", "Bound URI", url = "androidapp://$pkg"),
            item("entry", "Bound entry", entries = listOf(FieldEntry("包名", pkg))),
            item("entryPkg", "Bound entry package", entries = listOf(FieldEntry("package", pkg))),
            item("domain", "Site", url = "https://example.com"),
            item("other", "Other", url = "androidapp://com.example.reader.beta"),
            item("case", "Case", url = "androidapp://com.example.Reader"),
        )
        val bound = AutofillMatcher.boundToPackage(items, pkg)
        assertEquals(
            setOf("uri", "entry", "entryPkg"),
            bound.map { it.item.id }.toSet(),
        )
        assertTrue("严格包绑定必须 score >= 100", bound.all { it.score >= 100 })

        // 大小写敏感、不做 trim
        assertTrue(AutofillMatcher.boundToPackage(items, " $pkg ").isEmpty())
        assertEquals(listOf("case"), AutofillMatcher.boundToPackage(items, "com.example.Reader").map { it.item.id })
        assertTrue(AutofillMatcher.boundToPackage(items, null).isEmpty())
        assertTrue(AutofillMatcher.boundToPackage(items, "").isEmpty())
    }

    @Test
    fun boundToPackage_skipsDeletedAndNonFillable() {
        val pkg = "com.example.reader"
        val items = listOf(
            item("deleted", "Deleted", url = "androidapp://$pkg", deleted = true),
            item("note", "Note", type = "note", url = "androidapp://$pkg"),
            item("empty", "Empty", username = "", password = "", url = "androidapp://$pkg"),
            item("ok", "OK", url = "androidapp://$pkg"),
        )
        assertEquals(listOf("ok"), AutofillMatcher.boundToPackage(items, pkg).map { it.item.id })
    }

    @Test
    fun boundToPackage_sortsFavoriteFirst() {
        val pkg = "com.example.reader"
        val fav = item("fav", "Favorite", url = "androidapp://$pkg", favorite = true, updatedAt = 1L)
        val fresh = item("fresh", "Fresh", url = "androidapp://$pkg", updatedAt = 100L)
        assertEquals(
            listOf("fav", "fresh"),
            AutofillMatcher.boundToPackage(listOf(fresh, fav), pkg).map { it.item.id },
        )
    }
}
