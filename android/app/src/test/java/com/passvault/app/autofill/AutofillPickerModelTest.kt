package com.passvault.app.autofill

import com.passvault.app.data.FieldEntry
import com.passvault.app.data.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 选择页目标三态 / 无域名分组 / 跨目标搜索（设计 v4 A/B）。 */
class AutofillPickerModelTest {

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
    fun targetHeading_threeStates_neverExposePackageName() {
        // ① 有域名
        val domain = AutofillPickerModel.targetHeading("https://www.yuque.com/login", true, "Edge")
        assertEquals(PickerTargetKind.DOMAIN, domain.kind)
        assertEquals("目标：yuque.com", domain.primary)
        assertNull(domain.secondary)

        // ② 是浏览器但没域名：主行应用名 + 副行说明，不能写成「目标：Edge」
        val browserNoDomain = AutofillPickerModel.targetHeading(null, true, "Edge")
        assertEquals(PickerTargetKind.BROWSER_NO_DOMAIN, browserNoDomain.kind)
        assertEquals("Edge", browserNoDomain.primary)
        assertEquals("未读取到网页地址 · 只能按应用匹配", browserNoDomain.secondary)

        // ③ 非浏览器有 webDomain：同样按目标域名显示
        val appWithDomain = AutofillPickerModel.targetHeading("yuque.com", false, "微信")
        assertEquals(PickerTargetKind.DOMAIN, appWithDomain.kind)
        assertEquals("目标：yuque.com", appWithDomain.primary)
        assertNull(appWithDomain.secondary)

        // ④ 非浏览器没有 webDomain：显示应用名
        val app = AutofillPickerModel.targetHeading(null, false, "微信")
        assertEquals(PickerTargetKind.APP, app.kind)
        assertEquals("应用：微信", app.primary)
        assertNull(app.secondary)

        listOf(domain, browserNoDomain, appWithDomain, app).forEach { heading ->
            assertFalse("主行不得裸露包名: ${heading.primary}", heading.primary.contains("com."))
            assertFalse("副行不得裸露包名: ${heading.secondary}", heading.secondary.orEmpty().contains("com."))
        }
    }

    @Test
    fun searchPlaceholder_threeStates() {
        assertEquals(
            "搜索名称 / 用户名 / 网址",
            AutofillPickerModel.searchPlaceholder(hasDomain = true, appLabel = "Edge"),
        )
        assertEquals(
            "搜索其他条目（将填到 Edge 里的这个页面）",
            AutofillPickerModel.searchPlaceholder(hasDomain = false, appLabel = "Edge"),
        )
        assertEquals(
            "搜索其他条目（将填到 微信 里的这个页面）",
            AutofillPickerModel.searchPlaceholder(hasDomain = false, appLabel = "微信"),
        )
    }

    @Test
    fun noDomain_listsOnlyBoundItems_neverFlattensWholeVault() {
        val edge = "com.microsoft.emmx"
        val bound = item("bound", "语雀", url = "androidapp://$edge")
        val other = item("other", "支付宝", username = "alipay@example.com")
        val view = AutofillPickerModel.buildView(
            items = listOf(bound, other),
            packageName = edge,
            webDomain = null,
            isBrowser = true,
            appLabel = "Edge",
            query = "",
            matched = emptyList(),
        )
        assertEquals(listOf("bound"), view.sections.flatMap { it.credentials }.map { it.item.id })
        val section = view.sections.single()
        assertEquals(PickerSectionKind.BOUND, section.kind)
        assertEquals("已绑定到此应用", section.title)
        assertFalse(view.sections.any { it.title == "其他密码" || it.title == "全部密码" })
        assertNull(view.emptyTitle)
    }

    @Test
    fun noDomain_noBoundItems_showsBoundEmptyState() {
        val edge = "com.microsoft.emmx"
        val other = item("other", "支付宝", username = "alipay@example.com")
        val view = AutofillPickerModel.buildView(
            items = listOf(other),
            packageName = edge,
            webDomain = null,
            isBrowser = true,
            appLabel = "Edge",
            query = "",
            matched = emptyList(),
        )
        assertTrue(view.sections.isEmpty())
        assertEquals(PickerEmptyKind.BOUND, view.emptyKind)
        assertEquals("没有找到绑定到 Edge 的条目", view.emptyTitle)
        assertEquals(
            "可以先在 PassVault 里给条目填上这个应用的包名，或在下方搜索其他条目。",
            view.emptyHint,
        )
    }

    @Test
    fun noDomain_searchHitsMarkCrossTargetGroupTitle() {
        val edge = "com.microsoft.emmx"
        val bound = item("bound", "语雀", url = "androidapp://$edge")
        val other = item("other", "支付宝", username = "alipay@example.com")
        val view = AutofillPickerModel.buildView(
            items = listOf(bound, other),
            packageName = edge,
            webDomain = null,
            isBrowser = true,
            appLabel = "Edge",
            query = "支付",
            matched = emptyList(),
        )
        val section = view.sections.single()
        assertEquals(PickerSectionKind.SEARCH_OTHER, section.kind)
        assertEquals("搜索结果（不属于 Edge）", section.title)
        assertTrue(section.isSearchOther)
        assertEquals(listOf("other"), section.credentials.map { it.item.id })
    }

    @Test
    fun withDomain_keepsMatchedAndOthersGroups() {
        val chrome = "com.android.chrome"
        val matchedItem = item("m", "语雀", url = "https://www.yuque.com/login")
        val other = item("o", "支付宝", username = "alipay@example.com")
        val matched = AutofillMatcher.match(listOf(matchedItem, other), chrome, "yuque.com")
        val view = AutofillPickerModel.buildView(
            items = listOf(matchedItem, other),
            packageName = chrome,
            webDomain = "yuque.com",
            isBrowser = true,
            appLabel = "Chrome",
            query = "",
            matched = matched,
        )
        assertEquals(listOf("m", "o"), view.sections.flatMap { it.credentials }.map { it.item.id })
        assertEquals(PickerSectionKind.MATCHED, view.sections[0].kind)
        assertEquals("匹配 yuque.com", view.sections[0].title)
        assertEquals(PickerSectionKind.OTHERS, view.sections[1].kind)
        assertEquals("其他密码", view.sections[1].title)
    }

    @Test
    fun queryBomOnly_treatedAsEmpty_byJsTrim() {
        // 扩展 runSearch：`const q = (query || '').trim(); if (!q)` 按 JS trim，BOM-only 视为空 → 显示已绑定分组
        val edge = "com.microsoft.emmx"
        val bound = item("bound", "语雀", url = "androidapp://$edge")
        val other = item("other", "支付宝", username = "alipay@example.com")
        val view = AutofillPickerModel.buildView(
            items = listOf(bound, other),
            packageName = edge,
            webDomain = null,
            isBrowser = true,
            appLabel = "Edge",
            query = "\uFEFF",
            matched = emptyList(),
        )
        assertEquals(listOf("bound"), view.sections.flatMap { it.credentials }.map { it.item.id })
        assertEquals(PickerSectionKind.BOUND, view.sections.single().kind)
        assertEquals(PickerEmptyKind.NONE, view.emptyKind)
    }

    @Test
    fun queryU001COnly_keptNonEmpty_byJsTrim_filtersOut() {
        // JS trim 不删 U+001C：query 非空 → 搜索无命中（emptyKind SEARCH），不能当空查询显示全部
        val edge = "com.microsoft.emmx"
        val bound = item("bound", "语雀", url = "androidapp://$edge")
        val other = item("other", "支付宝", username = "alipay@example.com")
        val view = AutofillPickerModel.buildView(
            items = listOf(bound, other),
            packageName = edge,
            webDomain = null,
            isBrowser = true,
            appLabel = "Edge",
            query = "\u001C",
            matched = emptyList(),
        )
        assertTrue(view.sections.isEmpty())
        assertEquals(PickerEmptyKind.SEARCH, view.emptyKind)
    }
}
