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

    @Test
    fun `display label prefers installed name then saved name then package`() {
        assertEquals("Discord", AppBindings.displayLabel("Discord", "旧名", "com.discord"))
        assertEquals("Discord", AppBindings.displayLabel(null, "Discord", "com.discord"))
        assertEquals("Discord", AppBindings.displayLabel("  ", " Discord ", "com.discord"))
        assertEquals("com.discord", AppBindings.displayLabel(null, null, "com.discord"))
        // 保存名是 BOM-only 时按 JS trim 视作空，回退包名（同步到未安装设备不显示空白绑定名）
        assertEquals("com.discord", AppBindings.displayLabel(null, "\uFEFF", "com.discord"))
    }

    @Test
    fun `merge candidates only match same title with same or blank account`() {
        val items = listOf(
            VaultItem(id = "old", type = "password", title = "Discord", updatedAt = 10, fields = mutableMapOf("url" to "https://discord.com")),
            VaultItem(id = "same", type = "password", title = "discord", updatedAt = 20, fields = mutableMapOf("username" to "kimicalyx@gmail.com")),
            VaultItem(id = "other-acct", type = "password", title = "Discord", updatedAt = 30, fields = mutableMapOf("username" to "other@example.com")),
            VaultItem(id = "discord-main", type = "password", title = "Discord 主号", updatedAt = 40, fields = mutableMapOf("username" to "a@x.com", "androidPackage" to "com.discord")),
            VaultItem(id = "self", type = "password", title = "discord", updatedAt = 50, fields = mutableMapOf("username" to "kimicalyx@gmail.com", "androidPackage" to "com.discord")),
            VaultItem(id = "trash", type = "password", title = "Discord", updatedAt = 60, deleted = true),
            VaultItem(id = "note", type = "note", title = "Discord", updatedAt = 70),
        )
        // 同名 + 账号相同或一方为空才提示合并；同应用不同账号/不同标题（多账号）不提示
        val cands = AppBindings.mergeCandidates(items, "self", "password", "  discord ", "kimicalyx@gmail.com")
        assertEquals(listOf("same", "old"), cands.map { it.id })
        // 同一应用（已绑定 com.discord）的另一个账号：标题不同、账号不同 → 不是合并候选
        assertTrue(AppBindings.mergeCandidates(items, "self", "password", "Discord 小号", "b@x.com").isEmpty())
        // 同名但账号不同：只有未填账号的旧条目仍是候选（弹窗会显示账号让用户判断）
        assertEquals(listOf("old"), AppBindings.mergeCandidates(items, "self", "password", "Discord", "someone@example.com").map { it.id })
        // 当前账号为空：同名条目都作为候选
        assertEquals(listOf("other-acct", "same", "old"), AppBindings.mergeCandidates(items, "self", "password", "Discord", "").map { it.id })
    }

    @Test
    fun `merge keeps existing url and bitwarden link while writing current account and password`() {
        val dst = VaultItem(
            id = "old", type = "password", title = "Discord", updatedAt = 10,
            fields = mutableMapOf("url" to "https://discord.com", "bwId" to "bw-1", "password" to "oldpw", "notes" to "旧备注"),
            tags = listOf("Chrome"),
            entries = mutableListOf(FieldEntry("k", "v", false)),
        )
        val src = VaultItem(
            id = "new", type = "password", title = "discord",
            fields = mutableMapOf("username" to "kimicalyx@gmail.com", "password" to "newpw", "androidPackage" to "com.discord", "androidAppName" to "Discord"),
            tags = listOf("Chrome", "游戏"),
            entries = mutableListOf(FieldEntry("k", "v", false), FieldEntry("k2", "v2", true)),
            favorite = true,
        )
        val m = AppBindings.mergeInto(dst, src)
        assertEquals("old", m.id)
        assertEquals("Discord", m.title)
        assertEquals("https://discord.com", m.fields["url"])
        assertEquals("bw-1", m.fields["bwId"])
        assertEquals("kimicalyx@gmail.com", m.fields["username"])
        assertEquals("newpw", m.fields["password"])
        assertEquals("旧备注", m.fields["notes"])
        assertEquals("com.discord", m.fields["androidPackage"])
        assertEquals("Discord", m.fields["androidAppName"])
        assertEquals(listOf("Chrome", "游戏"), m.tags)
        assertEquals(listOf("k" to "v", "k2" to "v2"), m.entries.map { it.key to it.value })
        assertTrue(m.favorite)
    }

    @Test
    fun `merge appends differing notes and inherits bitwarden id when target has none`() {
        val dst = VaultItem(id = "old", type = "password", title = "Discord", fields = mutableMapOf("notes" to "旧备注"))
        val src = VaultItem(id = "new", type = "password", title = "discord", fields = mutableMapOf("notes" to "新备注", "bwId" to "bw-2"))
        val m = AppBindings.mergeInto(dst, src)
        assertEquals("旧备注\n\n新备注", m.fields["notes"])
        assertEquals("bw-2", m.fields["bwId"])
    }
}
