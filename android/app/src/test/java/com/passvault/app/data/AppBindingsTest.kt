package com.passvault.app.data

import com.passvault.app.autofill.AutofillMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 条目绑定应用：包名规范化 + 与自动填充严格包绑定（fields["androidPackage"]）打通 */
class AppBindingsTest {

    @Test
    fun `normalize accepts valid package names and strips JS whitespace`() {
        assertEquals("com.tencent.mm", AppBindings.normalize("com.tencent.mm"))
        assertEquals("com.tencent.mm", AppBindings.normalize("\uFEFF com.tencent.mm\u00A0"))
        assertEquals("com.example.App_1", AppBindings.normalize("com.example.App_1"))
        assertEquals("a.b", AppBindings.normalize("a.b"))
    }

    @Test
    fun `normalize rejects malformed package names`() {
        assertNull(AppBindings.normalize(null))
        assertNull(AppBindings.normalize(""))
        assertNull(AppBindings.normalize("   "))
        assertNull(AppBindings.normalize("com"))
        assertNull(AppBindings.normalize("com..app"))
        assertNull(AppBindings.normalize("1com.app"))
        assertNull(AppBindings.normalize("com.1app"))
        assertNull(AppBindings.normalize("com.tencent mm"))
        assertNull(AppBindings.normalize("com.tencent.mm/evil"))
        // U+001C：Kotlin trim 会当空白剥掉、JS trim 不会——必须按 JS 口径判非法
        assertNull(AppBindings.normalize("com.tencent.mm\u001C"))
    }

    @Test
    fun `packageOf reads fields and ignores invalid bindings`() {
        val bound = VaultItem(id = "a", fields = mutableMapOf("androidPackage" to " com.tencent.mm "))
        assertEquals("com.tencent.mm", AppBindings.packageOf(bound))
        val bad = VaultItem(id = "b", fields = mutableMapOf("androidPackage" to "not a package"))
        assertNull(AppBindings.packageOf(bad))
        val none = VaultItem(id = "c")
        assertNull(AppBindings.packageOf(none))
    }

    @Test
    fun `bound item matches autofill strict package binding`() {
        val item = VaultItem(
            id = "bound",
            type = "password",
            title = "微信",
            fields = mutableMapOf("username" to "u", "password" to "p", "androidPackage" to "com.tencent.mm"),
        )
        val other = VaultItem(id = "other", type = "password", title = "其他", fields = mutableMapOf("username" to "x", "password" to "y"))
        val bound = AutofillMatcher.boundToPackage(listOf(item, other), "com.tencent.mm")
        assertEquals(listOf("bound"), bound.map { it.item.id })
        assertTrue(bound.single().score >= 100)
        // 包名大小写敏感、不 trim（与 AutofillMatcher 口径一致）
        assertTrue(AutofillMatcher.boundToPackage(listOf(item), " com.tencent.mm ").isEmpty())
    }
}
