package com.passvault.app.autofill

import com.passvault.app.data.FieldEntry
import com.passvault.app.data.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillLogicTest {

    private fun item(
        id: String,
        title: String,
        type: String = "password",
        username: String = "alice@example.com",
        password: String = "pw123",
        url: String = "",
        totpSecret: String = "",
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
            if (totpSecret.isNotEmpty()) put("totpSecret", totpSecret)
        }.toMutableMap(),
        entries = entries.toMutableList(),
    )

    @Test
    fun classifyField_hintsAndHtmlAttributes() {
        assertEquals(
            AutofillFieldKind.USERNAME,
            AutofillParser.classifyField(autofillHints = listOf("username")),
        )
        assertEquals(
            AutofillFieldKind.PASSWORD,
            AutofillParser.classifyField(autofillHints = listOf("current-password")),
        )
        assertEquals(
            AutofillFieldKind.OTP,
            AutofillParser.classifyField(autofillHints = emptyList(), htmlAutocomplete = "one-time-code"),
        )
        assertEquals(
            AutofillFieldKind.PASSWORD,
            AutofillParser.classifyField(autofillHints = emptyList(), isPasswordInputType = true),
        )
        assertEquals(
            AutofillFieldKind.USERNAME,
            AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf("请输入账号/邮箱")),
        )
        assertEquals(
            AutofillFieldKind.PASSWORD,
            AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf("登录密码")),
        )
        assertEquals(
            AutofillFieldKind.OTP,
            AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf("动态验证码")),
        )
        assertNull(
            AutofillParser.classifyField(autofillHints = emptyList(), htmlInputType = "search", signals = listOf("搜索用户")),
        )
        assertNull(
            AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf("search_account")),
        )
    }

    @Test
    fun matcher_ranksExactDomainAboveSubdomainAndToken() {
        val exact = item("1", "GitHub Exact", url = "https://www.github.com/login", updatedAt = 10)
        val sub = item("2", "GitHub Auth", url = "https://auth.github.com", updatedAt = 20)
        val other = item("3", "Example", url = "https://example.com", updatedAt = 30)
        val deleted = item("4", "GitHub Deleted", url = "https://github.com", deleted = true)
        val note = item("5", "GitHub Note", type = "note", url = "https://github.com")

        val matches = AutofillMatcher.match(
            items = listOf(other, sub, exact, deleted, note),
            packageName = "com.android.chrome",
            webDomain = "github.com",
        )
        assertEquals(listOf("1", "2"), matches.map { it.item.id })
        assertTrue(matches[0].score > matches[1].score)
    }

    @Test
    fun matcher_supportsAndroidAppUriAndMultiPartTld() {
        val appItem = item("app", "MyApp", url = "androidapp://com.demo.secure")
        val cnSub = item("cn1", "Portal", url = "https://sso.example.com.cn/login")
        val cnOther = item("cn2", "Other CN", url = "https://other.com.cn")

        assertEquals(
            listOf("app"),
            AutofillMatcher.match(listOf(appItem, cnOther), packageName = "com.demo.secure", webDomain = null)
                .map { it.item.id },
        )
        assertEquals(
            listOf("cn1"),
            AutofillMatcher.match(listOf(cnSub, cnOther), packageName = "com.android.chrome", webDomain = "login.example.com.cn")
                .map { it.item.id },
        )
    }

    @Test
    fun matcher_ignoresWebDomainFromNonBrowserPackage() {
        val github = item("1", "GitHub", url = "https://github.com")
        // 非浏览器 App 的 WebView 也能提供 webDomain：不得凭它匹配到 GitHub 凭据
        assertEquals(
            emptyList<String>(),
            AutofillMatcher.match(listOf(github), packageName = "com.evil.app", webDomain = "github.com")
                .map { it.item.id },
        )
        // 浏览器包仍可按域名匹配
        assertEquals(
            listOf("1"),
            AutofillMatcher.match(listOf(github), packageName = "com.android.chrome", webDomain = "github.com")
                .map { it.item.id },
        )
    }

    @Test
    fun matcher_requiresExactBrowserPackageForWebDomain() {
        val site = item("site", "Portal", url = "https://sso.example.com")
        val unknown = listOf(null, "", " ", "com.android.chrome.extra", "other.com.android.chrome",
            "com.android.Chrome", " com.android.chrome ")
        for (pkg in unknown) {
            assertTrue("packageName=$pkg", AutofillMatcher.match(listOf(site), pkg, "example.com").isEmpty())
        }
        assertEquals("site", AutofillMatcher.match(listOf(site), "org.mozilla.firefox", "example.com").single().item.id)
    }

    @Test
    fun matcher_nonBrowserRequiresExplicitPackageBinding() {
        val pkg = "com.example.reader"
        val items = listOf(
            item("site", "Portal", url = "https://example.com"),
            item("title", "Reader"),
            item("other", "Other", url = "androidapp://com.example.reader.beta"),
            item("case", "Other case", url = "androidapp://com.example.Reader"),
            item("uri", "Bound", url = "androidapp://$pkg", updatedAt = 2),
            item("bare", "App", entries = listOf(FieldEntry(key = "package", value = pkg))),
        )
        for (domain in listOf(null, "example.com", "login.example.com")) {
            val matches = AutofillMatcher.match(items, pkg, domain)
            assertEquals(listOf("uri", "bare"), matches.map { it.item.id })
        }
    }

    @Test
    fun matcher_matchesPackageTokenAgainstTitleAndRespectsFavorite() {
        val guessed = item("guess", "GitHub", favorite = true, updatedAt = 1)
        assertTrue(AutofillMatcher.match(listOf(guessed), "com.github.android", null).isEmpty())
    }

    @Test
    fun matcher_respectsFavoriteAmongExplicitPackageBindings() {
        val fav = item("1", "GitHub Work", favorite = true, updatedAt = 1, url = "androidapp://com.github.android")
        val nonFav = item("2", "GitHub Personal", favorite = false, updatedAt = 100, url = "androidapp://com.github.android")
        val matches = AutofillMatcher.match(
            items = listOf(nonFav, fav),
            packageName = "com.github.android",
            webDomain = null,
        )
        assertEquals(listOf("1", "2"), matches.map { it.item.id })
        assertEquals(matches[0].score, matches[1].score)
    }

    @Test
    fun parser_onlyKeepsWebDomainForExactBrowserPackage() {
        assertEquals(
            "github.com",
            AutofillParser.effectiveWebDomain("com.android.chrome", "https://www.github.com/login"),
        )
        assertNull(AutofillParser.effectiveWebDomain("com.evil.app", "github.com"))
        assertNull(AutofillParser.effectiveWebDomain("com.android.Chrome", "github.com"))
        assertNull(AutofillParser.effectiveWebDomain("com.android.chrome.extra", "github.com"))
        assertNull(AutofillParser.effectiveWebDomain(null, "github.com"))
        assertNull(AutofillParser.effectiveWebDomain("", "github.com"))
        assertNull(AutofillParser.effectiveWebDomain("com.android.chrome", null))
    }

    @Test
    fun autoFill_onlyForWhitelistedBrowserWithValidDomainAndUniqueHighScoreMatch() {
        val browser = "com.android.chrome"
        val exact = MatchedCredential(item("1", "GitHub", url = "https://github.com"), 104)
        val sub = MatchedCredential(item("2", "GitHub Auth", url = "https://auth.github.com"), 84)

        assertTrue(AutofillMatcher.shouldAutoFill(browser, "github.com", listOf(exact)))
        assertTrue(AutofillMatcher.shouldAutoFill(browser, "https://www.github.com/login", listOf(sub)))
        // 多条匹配不自动回填，交给用户手选
        assertFalse(AutofillMatcher.shouldAutoFill(browser, "github.com", listOf(exact, sub)))
        // 缺少有效域名不自动回填
        assertFalse(AutofillMatcher.shouldAutoFill(browser, null, listOf(exact)))
        assertFalse(AutofillMatcher.shouldAutoFill(browser, "not-a-domain", listOf(exact)))
        // 低分不自动回填
        assertFalse(
            AutofillMatcher.shouldAutoFill(
                browser,
                "github.com",
                listOf(MatchedCredential(item("3", "Other", url = "https://other.com"), 50)),
            ),
        )
        // 非浏览器即使唯一精确包绑定匹配也须手选
        val bound = MatchedCredential(item("4", "Reader", url = "androidapp://com.example.reader"), 104)
        assertFalse(AutofillMatcher.shouldAutoFill("com.example.reader", null, listOf(bound)))
        assertFalse(AutofillMatcher.shouldAutoFill("com.example.reader", "example.com", listOf(bound)))
        assertFalse(AutofillMatcher.shouldAutoFill("com.android.Chrome", "github.com", listOf(exact)))
    }

    @Test
    fun inlineSlotBudget_reservesSlotForActionChipAndClampsLabel() {
        assertEquals(8, InlineSlotBudget.maxCredentials(maxSuggestionCount = 9, hasActionChip = true))
        assertEquals(9, InlineSlotBudget.maxCredentials(maxSuggestionCount = 9, hasActionChip = false))
        assertEquals(0, InlineSlotBudget.maxCredentials(maxSuggestionCount = 1, hasActionChip = true))
        assertEquals(0, InlineSlotBudget.maxCredentials(maxSuggestionCount = 0, hasActionChip = false))

        assertEquals("短标题", InlineSlotBudget.clampLabel("短标题\n", maxChars = 10))
        val long = "这是一个非常非常长的网站标题用于测试候选栏截断"
        val clamped = InlineSlotBudget.clampLabel(long, maxChars = 8)
        assertEquals(8, clamped.length)
        assertTrue(clamped.endsWith("…"))
    }
}
