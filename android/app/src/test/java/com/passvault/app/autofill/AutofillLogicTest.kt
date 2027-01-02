package com.passvault.app.autofill

import com.passvault.app.data.FieldEntry
import com.passvault.app.data.VaultItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
    fun matcher_usesWebDomainFromAnyPackage() {
        val github = item("1", "GitHub", url = "https://github.com")
        // 任何应用（浏览器或普通 App）的 webDomain 都参与匹配
        assertEquals(
            listOf("1"),
            AutofillMatcher.match(listOf(github), packageName = "com.evil.app", webDomain = "github.com")
                .map { it.item.id },
        )
        assertEquals(
            listOf("1"),
            AutofillMatcher.match(listOf(github), packageName = "com.android.chrome", webDomain = "github.com")
                .map { it.item.id },
        )
    }

    @Test
    fun matcher_acceptsAnyPackageForWebDomain() {
        val site = item("site", "Portal", url = "https://sso.example.com")
        val packages = listOf(null, "", " ", "com.android.chrome.extra", "other.com.android.chrome",
            "com.android.Chrome", " com.android.chrome ", "com.example.reader")
        for (pkg in packages) {
            assertEquals(
                "packageName=$pkg",
                listOf("site"),
                AutofillMatcher.match(listOf(site), pkg, "example.com").map { it.item.id },
            )
        }
        assertEquals("site", AutofillMatcher.match(listOf(site), "org.mozilla.firefox", "example.com").single().item.id)
    }

    @Test
    fun matcher_recognizesAospChromiumAndUcMobileCaseSensitive() {
        val site = item("site", "Portal", url = "https://5sim.net/login")
        // AOSP / 系统内置 Chromium 浏览器必须按网页域名匹配（真实站点不弹候选的直接根因）
        for (browser in listOf("com.android.chromium", "com.android.webview", "com.google.android.webview")) {
            assertEquals(
                "browser=$browser",
                listOf("site"),
                AutofillMatcher.match(listOf(site), browser, "5sim.net").map { it.item.id },
            )
        }
        // UC 浏览器真实包名是 com.UCMobile（大小写敏感）；com.ucmobile 是历史拼写，两者都要认
        assertEquals(listOf("site"), AutofillMatcher.match(listOf(site), "com.UCMobile", "5sim.net").map { it.item.id })
        assertEquals(listOf("site"), AutofillMatcher.match(listOf(site), "com.ucmobile", "5sim.net").map { it.item.id })
    }

    @Test
    fun matcher_nonBrowserMatchesDomainAndPackageBinding() {
        val pkg = "com.example.reader"
        val items = listOf(
            item("site", "Portal", url = "https://example.com"),
            item("title", "Reader"),
            item("other", "Other", url = "androidapp://com.example.reader.beta"),
            item("case", "Other case", url = "androidapp://com.example.Reader"),
            item("uri", "Bound", url = "androidapp://$pkg", updatedAt = 2),
            item("bare", "App", entries = listOf(FieldEntry(key = "package", value = pkg))),
        )
        // 无域名：只按包名绑定匹配
        assertEquals(listOf("uri", "bare"), AutofillMatcher.match(items, pkg, null).map { it.item.id })
        // 有域名：域名匹配与包名绑定都参与
        for (domain in listOf("example.com", "login.example.com")) {
            val matches = AutofillMatcher.match(items, pkg, domain)
            assertEquals(setOf("site", "uri", "bare"), matches.map { it.item.id }.toSet())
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
    fun parser_keepsWebDomainForAnyPackage() {
        assertEquals(
            "github.com",
            AutofillParser.effectiveWebDomain("com.android.chrome", "https://www.github.com/login"),
        )
        assertEquals("github.com", AutofillParser.effectiveWebDomain("com.evil.app", "github.com"))
        assertEquals("github.com", AutofillParser.effectiveWebDomain("com.android.Chrome", "github.com"))
        assertEquals("github.com", AutofillParser.effectiveWebDomain("com.android.chrome.extra", "github.com"))
        assertEquals("github.com", AutofillParser.effectiveWebDomain(null, "github.com"))
        assertEquals("github.com", AutofillParser.effectiveWebDomain("", "github.com"))
        assertNull(AutofillParser.effectiveWebDomain("com.android.chrome", null))
    }

    @Test
    fun autoFill_anyAppWithUniqueHighScoreMatch() {
        val browser = "com.android.chrome"
        val exact = MatchedCredential(item("1", "GitHub", url = "https://github.com"), 104)
        val sub = MatchedCredential(item("2", "GitHub Auth", url = "https://auth.github.com"), 84)

        assertTrue(AutofillMatcher.shouldAutoFill(browser, "github.com", listOf(exact)))
        assertTrue(AutofillMatcher.shouldAutoFill(browser, "https://www.github.com/login", listOf(sub)))
        // 多条匹配不自动回填，交给用户手选
        assertFalse(AutofillMatcher.shouldAutoFill(browser, "github.com", listOf(exact, sub)))
        // 低分不自动回填
        assertFalse(
            AutofillMatcher.shouldAutoFill(
                browser,
                "github.com",
                listOf(MatchedCredential(item("3", "Other", url = "https://other.com"), 50)),
            ),
        )
        // 非浏览器 / 非可信浏览器同样按唯一高分匹配自动回填
        val bound = MatchedCredential(item("4", "Reader", url = "androidapp://com.example.reader"), 104)
        assertTrue(AutofillMatcher.shouldAutoFill("com.example.reader", null, listOf(bound)))
        assertTrue(AutofillMatcher.shouldAutoFill("com.example.reader", "example.com", listOf(bound)))
        assertTrue(AutofillMatcher.shouldAutoFill("com.android.Chrome", "github.com", listOf(exact)))
        // 没有匹配不自动回填
        assertFalse(AutofillMatcher.shouldAutoFill(browser, null, emptyList()))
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

    @Test
    fun tier2Notice_staysWholeEvenWithVeryLongUsername() {
        // 复现旧缺陷：以前 subtitle(长用户名) + " · " + notice 拼成一行再 clamp(64)，
        // 用户名 > 43 字时整句警示会被截掉。现在 notice 有最高优先级且独占副标题。
        val longUsername = "a".repeat(60) + "@example.com" // 远超过 43 字
        val notice = PassVaultAutofillService.TIER2_NOTICE

        val resolved = MenuSubtitle.resolve(subtitle = longUsername, securityNotice = notice)
        assertNotNull("Tier2 必须有副标题", resolved)
        val (text, limit) = resolved!!
        assertEquals("副标题必须只显示警示句，不含用户名", notice, text)
        assertEquals("警示句按 96 字上限渲染", MenuSubtitle.NOTICE_MAX_CHARS, limit)
        assertEquals("整句必须完整输出", notice, InlineSlotBudget.clampLabel(text, limit))
        assertFalse("不要出现用户名拼接", InlineSlotBudget.clampLabel(text, limit).contains("@example.com"))

        // 普通场景（Tier1/无警示）：副标题仍显示用户名，按 64 字上限
        val normal = MenuSubtitle.resolve(subtitle = "alice@example.com", securityNotice = null)!!
        assertEquals("alice@example.com", normal.first)
        assertEquals(MenuSubtitle.NORMAL_MAX_CHARS, normal.second)

        // 两者都为空：不显示副标题
        assertNull(MenuSubtitle.resolve(subtitle = "  ", securityNotice = null))
    }

    @Test
    fun matcher_multiTenantSuffixesNeverCrossMatch() {
        // 多租户托管平台：每个子域是独立站点，绝不能按 base 域互相匹配
        val ai = item("ai", "Alice Pages", url = "https://alice.github.io")
        assertEquals(
            emptyList<String>(),
            AutofillMatcher.match(listOf(ai), packageName = "com.microsoft.emmx", webDomain = "bob.github.io")
                .map { it.item.id },
        )
        // 相邻的多租户后缀同样互不命中
        val otherIo = item("o", "Foo", url = "https://foo.github.io")
        assertEquals(
            emptyList<String>(),
            AutofillMatcher.match(listOf(otherIo), packageName = "com.microsoft.emmx", webDomain = "bar.github.io")
                .map { it.item.id },
        )
        val vercel = item("v", "CNAME", url = "https://cname.vercel.app")
        assertEquals(
            emptyList<String>(),
            AutofillMatcher.match(listOf(vercel), packageName = "com.microsoft.emmx", webDomain = "other.vercel.app")
                .map { it.item.id },
        )
        // netlify.app / pages.dev / herokuapp.com / blogspot.com 各至少一条反例
        listOf(
            "https://site-a.netlify.app" to "site-b.netlify.app",
            "https://proj-a.pages.dev" to "proj-b.pages.dev",
            "https://app-a.herokuapp.com" to "app-b.herokuapp.com",
            "https://a-part.blogspot.com" to "b-part.blogspot.com",
        ).forEach { (saved, target) ->
            val savedItem = item("s", "Saved", url = saved)
            assertEquals(
                "应为空: $saved vs $target",
                emptyList<String>(),
                AutofillMatcher.match(listOf(savedItem), packageName = "com.microsoft.emmx", webDomain = target)
                    .map { it.item.id },
            )
        }
    }

    @Test
    fun matcher_multiTenantSameHostStillMatchesAndRanksAboveSubdomain() {
        // 多租户站点的同一主机名仍需命中
        val sameHost = item("same", "Alice Pages", url = "https://alice.github.io/login")
        assertEquals(
            listOf("same"),
            AutofillMatcher.match(listOf(sameHost), packageName = "com.microsoft.emmx", webDomain = "alice.github.io")
                .map { it.item.id },
        )
        // 正例：同注册域子域可低分命中，但必须排在精确命中之后。
        // 目标页 gist.github.com：条目存 gist.github.com 是精确命中(100+)，
        // 条目存 github.com 只是 base 域相近(80+)，排序必须让精确命中在前。
        val exact = item("exact", "GitHub Gist", url = "https://gist.github.com", updatedAt = 10)
        val base = item("base", "GitHub", url = "https://github.com", updatedAt = 20)
        val matches = AutofillMatcher.match(
            items = listOf(base, exact),
            packageName = "com.microsoft.emmx",
            webDomain = "gist.github.com",
        )
        assertEquals(listOf("exact", "base"), matches.map { it.item.id })
        assertTrue(matches[0].score > matches[1].score)
        assertTrue(matches[1].score >= 80)
    }

    @Test
    fun matcher_similarDomainReturnsBothWithPasswordAndExactFirst() {
        val gist = item("gist", "GitHub Gist", username = "", password = "gist-pw", url = "https://gist.github.com")
        val exact = item("exact", "GitHub", password = "exact-pw", url = "https://github.com")
        val matches = AutofillMatcher.match(
            items = listOf(gist, exact),
            packageName = "com.microsoft.emmx",
            webDomain = "github.com",
        )
        assertEquals(listOf("exact", "gist"), matches.map { it.item.id })
        assertEquals("exact-pw", matches[0].password)
        assertEquals("gist-pw", matches[1].password)
        assertTrue(matches.all { it.password.isNotBlank() })
    }

    @Test
    fun credentialFieldPlan_mapsAllPasswordIdsWhenPasswordPresent() {
        val plan = CredentialFieldPlan.build(
            usernameIds = listOf("u1"),
            passwordIds = listOf("p1", "p2"),
            otpIds = emptyList(),
            username = "alice@example.com",
            password = "pw123",
            otpCode = null,
        )
        assertEquals(mapOf("u1" to "alice@example.com", "p1" to "pw123", "p2" to "pw123"), plan)
    }

    @Test
    fun credentialFieldPlan_keepsPasswordOnlyDatasetWhenUsernameEmpty() {
        // 相似域命中的条目即使只解析出密码框（username 为空），dataset 也不能被丢弃
        val gist = item("gist", "GitHub Gist", username = "", password = "gist-pw", url = "https://gist.github.com")
        val match = AutofillMatcher.match(
            items = listOf(gist),
            packageName = "com.microsoft.emmx",
            webDomain = "github.com",
        ).single()
        val plan = CredentialFieldPlan.build(
            usernameIds = listOf("u1"),
            passwordIds = listOf("p1"),
            otpIds = emptyList(),
            username = match.username,
            password = match.password,
            otpCode = null,
        )
        assertEquals(mapOf("p1" to "gist-pw"), plan)
    }

    @Test
    fun credentialFieldPlan_returnsNullWhenNothingToFill() {
        assertNull(
            CredentialFieldPlan.build(
                usernameIds = listOf("u1"),
                passwordIds = listOf("p1"),
                otpIds = listOf("o1"),
                username = "",
                password = "   ",
                otpCode = null,
            ),
        )
    }

    @Test
    fun credentialFieldPlan_sharedFillValueVectors() {
        // 共享向量（扩展 edge-cases.mjs 同读）：填充值判空按 JS trim 空白集（NBSP/BOM/U+3000/普通空白不填，非空原样填）
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/fill-value-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/fill-value-cases.json")
        val cases = Json.parseToJsonElement(raw).jsonArray
        assertTrue("cases=" + cases.size, cases.size >= 12)
        fun text(el: JsonElement?): String? =
            if (el == null || el is JsonNull) null else el.jsonPrimitive.content
        for (entry in cases) {
            val obj = entry.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            val expect = obj.getValue("expect").jsonObject
            val expUser = text(expect["username"])
            val expPass = text(expect["password"])
            val expOtp = text(expect["otp"])
            val want = LinkedHashMap<String, String>()
            if (expUser != null) want["u"] = expUser
            if (expPass != null) want["p"] = expPass
            if (expOtp != null) want["o"] = expOtp
            val plan = CredentialFieldPlan.build(
                usernameIds = listOf("u"),
                passwordIds = listOf("p"),
                otpIds = listOf("o"),
                username = text(obj["username"]) ?: "",
                password = text(obj["password"]) ?: "",
                otpCode = text(obj["otpCode"]),
            )
            assertEquals("fillValue $name", want.takeIf { it.isNotEmpty() }, plan)
        }
    }

    @Test
    fun classifyField_recognizesSpacedCamelCaseAndPrefixedPasswordSignals() {
        listOf("密 码", "登录密码", "Pass word", "userPwd").forEach { signal ->
            assertEquals(
                "signal=$signal",
                AutofillFieldKind.PASSWORD,
                AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf(signal)),
            )
        }
        assertFalse(
            AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf("bypass code")) ==
                AutofillFieldKind.PASSWORD,
        )
        assertFalse(
            AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf("compass")) ==
                AutofillFieldKind.PASSWORD,
        )
        assertNull(AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf("支付密码")))
        assertNull(AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf("安全码")))
    }

    @Test
    fun passwordRole_keepsNewAndConfirmExclusion() {
        assertEquals(PasswordRole.NEW, AutofillParser.passwordRole(listOf("new-password")))
        assertEquals(PasswordRole.CONFIRM, AutofillParser.passwordRole(listOf("confirm-password")))
        assertEquals(PasswordRole.CURRENT, AutofillParser.passwordRole(listOf("current-password")))
        assertEquals(PasswordRole.PASSWORD, AutofillParser.passwordRole(listOf("password")))
    }

    @Test
    fun matcher_multiTenantBaseDomainKeepsFullHost() {
        assertEquals("alice.github.io", AutofillMatcher.baseDomain("alice.github.io"))
        assertEquals("cname.vercel.app", AutofillMatcher.baseDomain("cname.vercel.app"))
        // 普通域名行为不受影响
        assertEquals("example.com.cn", AutofillMatcher.baseDomain("login.example.com.cn"))
        assertEquals("example.com", AutofillMatcher.baseDomain("www.example.com"))
    }

    @Test
    fun matcher_ipAddressesDoNotShareBaseDomain() {
        assertEquals("192.168.1.1", AutofillMatcher.baseDomain("192.168.1.1"))
        assertEquals("172.16.1.1", AutofillMatcher.baseDomain("172.16.1.1"))
        // 不同 IP 不能按最后两段误匹配
        val items = listOf(item("a", "Router", url = "192.168.1.1"))
        assertTrue(AutofillMatcher.match(items, "com.android.chrome", "172.16.1.1").isEmpty())
        assertEquals(listOf("a"), AutofillMatcher.match(items, "com.android.chrome", "192.168.1.1").map { it.item.id })
    }

    @Test
    fun matcher_normalizeDomainRejectsEmailAndUserInfo() {
        assertNull(AutofillMatcher.normalizeDomain("user@example.com"))
        assertNull(AutofillMatcher.normalizeDomain("https://user:pass@example.com"))
        assertEquals("example.com", AutofillMatcher.normalizeDomain("https://example.com/login"))
    }

    @Test
    fun matcher_normalizeDomainPunycodesIdnAndMatchesBrowserHost() {
        // 中文域名统一转 punycode，与浏览器上报的 webDomain、扩展端保存值一致
        assertEquals("xn--fsqu00a.xn--0zwm56d", AutofillMatcher.normalizeDomain("例子.测试"))
        assertEquals("xn--fsqu00a.xn--0zwm56d", AutofillMatcher.normalizeDomain("https://例子.测试/login"))
        assertEquals("sub.xn--fsqu00a.xn--0zwm56d", AutofillMatcher.normalizeDomain("sub.例子.测试"))
        assertEquals("xn--fsqu00a.xn--0zwm56d", AutofillMatcher.normalizeDomain("xn--fsqu00a.xn--0zwm56d"))
        assertEquals("example.com", AutofillMatcher.normalizeDomain("https://example.com/a b"))
        assertEquals("example.com", AutofillMatcher.normalizeDomain("https://@example.com"))
        assertEquals("example.com", AutofillMatcher.normalizeDomain("https://example.com:8080/x"))
        // 非法主机名（下划线等）保持原文，不能因为转 punycode 抛异常丢掉整个站点
        assertEquals("a_b.example.com", AutofillMatcher.normalizeDomain("a_b.example.com"))
        // 条目存中文原文或带 scheme 的中文 URL，都能匹配浏览器上报的 punycode 域名
        val items = listOf(
            item("cn1", "中文站1", url = "https://例子.测试"),
            item("cn2", "中文站2", url = "例子.测试"),
        )
        val matched = AutofillMatcher.match(items, "com.android.chrome", "xn--fsqu00a.xn--0zwm56d")
        assertEquals(setOf("cn1", "cn2"), matched.map { it.item.id }.toSet())
    }

    @Test
    fun matcher_multiPartTldsCoverCommonRegions() {
        assertEquals("example.co.kr", AutofillMatcher.baseDomain("login.example.co.kr"))
        assertEquals("example.com.mx", AutofillMatcher.baseDomain("www.example.com.mx"))
    }

    @Test
    fun classifyField_recognizesUnderscoreAndSpacedOtpNames() {
        listOf("one_time_code", "one time code", "sms_code", "sms-code").forEach { signal ->
            assertEquals(
                "signal=$signal",
                AutofillFieldKind.OTP,
                AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf(signal)),
            )
        }
    }

    @Test
    fun classifyField_usernameKeywordsDoNotMatchInsideOtherWords() {
        // hotel 含 tel、automobile 含 mobile，都不应被当成用户名
        assertNull(AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf("hotel")))
        assertNull(AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf("automobile")))
        // emailaddress / mobilenumber 这类复合词仍要识别
        assertEquals(
            AutofillFieldKind.USERNAME,
            AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf("emailAddress")),
        )
        assertEquals(
            AutofillFieldKind.USERNAME,
            AutofillParser.classifyField(autofillHints = emptyList(), signals = listOf("mobileNumber")),
        )
    }

    @Test
    fun matcher_tieBreaksByTitleCodepointOrderLikeExtension() {
        // 同分/同收藏/同更新时间时按标题 UTF-16 码点序（小写后）；扩展 0.4.37 matchByDomain 已对齐（不再用依赖运行环境的 localeCompare）
        val items = listOf(
            item("1", "测试", url = "https://example.com"),
            item("2", "中文", url = "https://example.com"),
            item("3", "Apple", url = "https://example.com"),
            item("4", "apple", url = "https://example.com"),
            item("5", "香蕉", url = "https://example.com"),
            item("6", "Zebra", url = "https://example.com"),
        )
        val titles = AutofillMatcher.match(items, packageName = "com.android.chrome", webDomain = "example.com").map { it.displayTitle }
        assertEquals(listOf("Apple", "apple", "Zebra", "中文", "测试", "香蕉"), titles)
    }

    @Test
    fun displayTitleAndSubtitleFallBackLikeExtension() {
        val blankTitle = item("b", "   ", username = "   ", password = "p", url = "https://example.com/login")
        assertEquals("https://example.com/login", MatchedCredential(blankTitle, 100).displayTitle)
        assertEquals("example.com", MatchedCredential(blankTitle, 100).displaySubtitle)
        val allBlank = item("e", "  ", username = " ", password = "p")
        assertEquals("PassVault", MatchedCredential(allBlank, 100).displayTitle)
        val blankWithUser = item("u", "  ", username = " bob ", password = "p")
        assertEquals(" bob ", MatchedCredential(blankWithUser, 100).displayTitle)
        assertEquals(" bob ", MatchedCredential(blankWithUser, 100).displaySubtitle)
    }

    @Test
    fun nbspAndBomWhitespaceFollowsJsTrimLikeExtension() {
        val nbsp = "\u00A0"
        val bom = "\uFEFF"
        // 标题只有 NBSP/BOM：扩展 String.trim() 视为空白并回退 username，Android 不能把 NBSP 当标题
        val nbspTitle = item("t1", nbsp, username = "alice", password = "pw", url = "https://example.com")
        assertEquals("alice", MatchedCredential(nbspTitle, 100).displayTitle)
        val bomTitle = item("t2", bom, username = "bob", password = "pw", url = "https://example.com")
        assertEquals("bob", MatchedCredential(bomTitle, 100).displayTitle)
        // 用户名只有 NBSP：副标题回退 url 域名（与扩展 matchByDomain subtitle 一致）
        val nbspUser = item("u1", "u1", username = nbsp, password = "pw", url = "https://example.com")
        assertEquals("example.com", MatchedCredential(nbspUser, 100).displaySubtitle)
        // 只有 NBSP 密码 / BOM totpSecret 的条目：扩展 isEmpty 用 trim 视为空 → 不可填充
        assertFalse(AutofillMatcher.isFillable(item("p1", "p1", username = "", password = nbsp)))
        assertFalse(AutofillMatcher.isFillable(item("o1", "o1", username = "", password = "", totpSecret = bom)))
        // normalizeDomain 用 JS trim 口径去掉前导 NBSP（裸主机名）
        assertEquals("example.com", AutofillMatcher.normalizeDomain(nbsp + "example.com"))
    }

    @Test
    fun classifyField_sharedVectorsMatchExtension() {
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/field-classify-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/field-classify-cases.json")
        val root = Json.parseToJsonElement(raw).jsonObject
        fun text(el: JsonElement?): String? =
            if (el == null || el is JsonNull) null else el.jsonPrimitive.content
        fun kindName(k: AutofillFieldKind?): String? = when (k) {
            AutofillFieldKind.USERNAME -> "username"
            AutofillFieldKind.PASSWORD -> "password"
            AutofillFieldKind.OTP -> "otp"
            null -> null
        }
        for (entry in root.getValue("cases").jsonArray) {
            val obj = entry.jsonObject
            val input = obj.getValue("input").jsonObject
            val hints = (input["autofillHints"] as? JsonArray)?.map { it.jsonPrimitive.content } ?: emptyList()
            val signals = (input["signals"] as? JsonArray)?.map { it.jsonPrimitive.content } ?: emptyList()
            val actual = kindName(
                AutofillParser.classifyField(
                    autofillHints = hints,
                    htmlInputType = text(input["htmlInputType"]),
                    htmlAutocomplete = text(input["htmlAutocomplete"]),
                    isPasswordInputType = input["isPasswordInputType"]?.jsonPrimitive?.content == "true",
                    isEmailInputType = input["isEmailInputType"]?.jsonPrimitive?.content == "true",
                    signals = signals,
                ),
            )
            assertEquals("classifyField(${obj.getValue("name").jsonPrimitive.content})", text(obj["expected"]), actual)
        }
    }

    @Test
    fun matchCases_sharedVectorsMatchExtension() {
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/match-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/match-cases.json")
        val root = Json.parseToJsonElement(raw).jsonObject
        fun text(el: JsonElement?): String? =
            if (el == null || el is JsonNull) null else el.jsonPrimitive.content
        for (entry in root.getValue("normalize").jsonArray) {
            val obj = entry.jsonObject
            val input = text(obj["input"])
            val expected = text(obj["expected"])
            assertEquals("normalizeDomain(${obj["input"]})", expected, AutofillMatcher.normalizeDomain(input))
        }
        for (entry in root.getValue("baseDomain").jsonArray) {
            val obj = entry.jsonObject
            val input = obj.getValue("input").jsonPrimitive.content
            val expected = obj.getValue("expected").jsonPrimitive.content
            assertEquals("baseDomain($input)", expected, AutofillMatcher.baseDomain(input))
        }
    }

    @Test
    fun fillCandidates_otpFocusedOnlyKeepsTotpItems() {
        val withTotp = MatchedCredential(item("1", "Discord", totpSecret = "JBSWY3DPEHPK3PXP"), 104)
        val noTotp = MatchedCredential(item("2", "r21-login", username = "bob@example.com"), 104)
        val blankTotp = MatchedCredential(item("3", "Blank", totpSecret = " \u00a0 "), 104)

        // 验证码框聚焦：无 TOTP（含仅空白）的密码条目填不了验证码，必须被过滤掉
        assertEquals(
            listOf("1"),
            AutofillMatcher.fillCandidates(listOf(noTotp, blankTotp, withTotp), isOtpFocused = true).map { it.item.id },
        )
        // 没有任何带 TOTP 的条目 → 空列表（调用方据此不弹填充建议）
        assertTrue(AutofillMatcher.fillCandidates(listOf(noTotp, blankTotp), isOtpFocused = true).isEmpty())
        // 普通输入框（非验证码）：候选原样保留
        assertEquals(
            listOf("2", "3", "1"),
            AutofillMatcher.fillCandidates(listOf(noTotp, blankTotp, withTotp), isOtpFocused = false).map { it.item.id },
        )
    }

    @Test
    fun fillPairing_sharedVectorsMatchExtension() {
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/autofill-pairing-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/autofill-pairing-cases.json")
        val root = Json.parseToJsonElement(raw).jsonObject
        fun text(el: JsonElement?): String? =
            if (el == null || el is JsonNull) null else el.jsonPrimitive.content
        var checked = 0
        for (entry in root.getValue("cases").jsonArray) {
            val obj = entry.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            val fields = obj.getValue("fields").jsonArray.mapIndexed { idx, el ->
                val f = el.jsonObject
                val kind = when (text(f["kind"])) {
                    "username" -> AutofillFieldKind.USERNAME
                    "password" -> AutofillFieldKind.PASSWORD
                    "otp" -> AutofillFieldKind.OTP
                    else -> error("bad kind in $name")
                }
                val role = text(f["role"])
                val fillable = kind != AutofillFieldKind.PASSWORD || role == null || role == "password" || role == "current"
                FillField(idx, kind, fillable)
            }
            val active = obj.getValue("active").jsonPrimitive.content.toInt()
            val sel = AutofillFieldPairing.select(fields, active)
            val exp = obj.getValue("expect").jsonObject
            assertEquals("$name username", exp.getValue("username").jsonPrimitive.content.toInt(), sel.usernames.singleOrNull() ?: -1)
            assertEquals("$name password", exp.getValue("password").jsonPrimitive.content.toInt(), sel.passwords.singleOrNull() ?: -1)
            assertEquals("$name otp", exp.getValue("otp").jsonPrimitive.content.toInt(), sel.otps.singleOrNull() ?: -1)
            checked++
        }
        assertTrue("pairing vectors checked=$checked", checked >= 20)
    }

    @Test
    fun fillScopeResolver_matchesExtensionFormScopeRules() {
        // 无 form 同页两组：最近「后代输入框 >= 2」的祖先作为分组
        val chains = listOf(
            listOf("root", "g1"), listOf("root", "g1"),
            listOf("root", "g2"), listOf("root", "g2"),
        )
        assertEquals(listOf("g1", "g1", "g2", "g2"), FillScopeResolver.resolve(chains, isForm = { false }))
        // 有 <form> 祖先时优先用最近的 form，即使外层容器输入更多
        val formChains = listOf(
            listOf("root", "outer", "form1"), listOf("root", "outer", "form1"),
            listOf("root", "outer", "form2"), listOf("root", "outer", "form2"),
        )
        assertEquals(
            listOf("form1", "form1", "form2", "form2"),
            FillScopeResolver.resolve(formChains, isForm = { it.startsWith("form") }),
        )
        // 祖先链都不满足（每层 < 2 个输入）时回落到文档根
        assertEquals(listOf("root"), FillScopeResolver.resolve(listOf(listOf("root", "a")), isForm = { false }))
        // 只向上看 6 层：6 层内每层都只有 1 个输入 → 回落文档根
        val deep = listOf("root", "x", "a1", "a2", "a3", "a4", "a5", "a6")
        assertEquals(
            listOf("root", "root"),
            FillScopeResolver.resolve(listOf(deep, listOf("root", "y")), isForm = { false }),
        )
        // 嵌套：内层容器 >= 2 输入优先于外层
        val nested = listOf(
            listOf("root", "outer", "inner1"), listOf("root", "outer", "inner1"),
            listOf("root", "outer"),
        )
        assertEquals(listOf("inner1", "inner1", "outer"), FillScopeResolver.resolve(nested, isForm = { false }))
    }
}
