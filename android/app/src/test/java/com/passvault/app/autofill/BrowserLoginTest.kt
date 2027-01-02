package com.passvault.app.autofill

import com.passvault.app.data.History
import com.passvault.app.data.VaultItem
import kotlinx.serialization.json.Json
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

class BrowserLoginTest {

    private val both = BrowserSaveOptions(create = true, update = true)
    private val createOnly = BrowserSaveOptions(create = true, update = false)
    private val updateOnly = BrowserSaveOptions(create = false, update = true)

    private fun item(
        id: String,
        url: String,
        username: String = "alice@example.com",
        password: String = "old-secret",
        type: String = "password",
        deleted: Boolean = false,
        updatedAt: Long = 5L,
    ) = VaultItem(
        id = id, type = type, title = "Site $id", deleted = deleted, updatedAt = updatedAt,
        fields = mutableMapOf("url" to url, "username" to username, "password" to password),
    )

    private fun login(
        origin: String = "https://github.com",
        password: String = "new-secret",
        username: String? = "alice@example.com",
    ): BrowserLogin = requireNotNull(BrowserLogin.from(origin, username, listOf(password, password))) { "测试登录数据不合法" }

    @Test
    fun origin_isExactAndNeverGuessesTheRegistrableDomain() {
        assertEquals("https://github.com", loginOrigin("github.com"))
        assertEquals("https://github.com", loginOrigin("GitHub.COM"))
        assertEquals("https://github.com", loginOrigin("https://github.com/login", stored = true))
        assertEquals("https://www.github.com", loginOrigin("www.github.com"))
        assertEquals("https://login.github.com", loginOrigin("login.github.com"))
        assertEquals("https://github.com:8443", loginOrigin("github.com:8443"))
        assertEquals("https://github.com:8443", loginOrigin("https://github.com:8443", stored = true))
        assertEquals("http://127.0.0.1", loginOrigin("127.0.0.1", scheme = "http"))
        assertEquals("http://localhost", loginOrigin("localhost", scheme = "http"))
        assertEquals("https://localhost", loginOrigin("localhost"))
    }

    @Test
    fun origin_rejectsAmbiguousOrUnsafeInput() {
        assertNull(loginOrigin(null))
        assertNull(loginOrigin(""))
        assertNull(loginOrigin("   "))
        // 浏览器只提供域名；带路径或凭据的域名不可信
        assertNull(loginOrigin("github.com/login"))
        assertNull(loginOrigin("github.com?x=1"))
        assertNull(loginOrigin("user:pass@github.com"))
        assertNull(loginOrigin("github.com\u0000.evil.com"))
        assertNull(loginOrigin("github.com\\@evil.com"))
        // 协议与浏览器声明不一致
        assertNull(loginOrigin("https://github.com", scheme = "http"))
        // 明文网页只允许本机回环地址
        assertNull(loginOrigin("example.com", scheme = "http"))
        assertNull(loginOrigin("http://example.com", stored = true))
        assertNull(loginOrigin("not a domain"))
        assertNull(loginOrigin("github..com"))
        assertNull(loginOrigin("-github.com"))
        assertNull(loginOrigin("a".repeat(64) + ".com"))
        assertNull(loginOrigin("a".repeat(5000)))
    }

    @Test
    fun origin_keepsStoredPathAndQueryOutOfTheComparison() {
        assertEquals("https://github.com", loginOrigin("https://github.com/login?next=%2F#top", stored = true))
        assertEquals("https://github.com", loginOrigin("https://github.com/", stored = true))
        assertNull(loginOrigin("https://user@github.com", stored = true))
    }

    @Test
    fun passwordRoles_comeFromPageSemantics() {
        assertEquals(PasswordRole.PASSWORD, AutofillParser.passwordRole(listOf("password")))
        assertEquals(PasswordRole.NEW, AutofillParser.passwordRole(listOf("new-password")))
        assertEquals(PasswordRole.NEW, AutofillParser.passwordRole(listOf("新密码")))
        assertEquals(PasswordRole.NEW, AutofillParser.passwordRole(listOf("new_pwd")))
        assertEquals(PasswordRole.CONFIRM, AutofillParser.passwordRole(listOf("confirm_password")))
        assertEquals(PasswordRole.CONFIRM, AutofillParser.passwordRole(listOf("确认密码")))
        assertEquals(PasswordRole.CONFIRM, AutofillParser.passwordRole(listOf("Repeat password")))
        assertEquals(PasswordRole.CONFIRM, AutofillParser.passwordRole(listOf("重复密码")))
        assertEquals(PasswordRole.CONFIRM, AutofillParser.passwordRole(listOf("请再次输入密码")))
        assertEquals(PasswordRole.CONFIRM, AutofillParser.passwordRole(listOf("retype_password")))
        assertEquals(PasswordRole.CONFIRM, AutofillParser.passwordRole(listOf("password_again")))
        assertEquals(PasswordRole.CONFIRM, AutofillParser.passwordRole(listOf("password2")))
        assertEquals(PasswordRole.CURRENT, AutofillParser.passwordRole(listOf("current-password")))
        assertEquals(PasswordRole.CURRENT, AutofillParser.passwordRole(listOf("原密码")))
        assertEquals(PasswordRole.PASSWORD, AutofillParser.passwordRole(emptyList()))
    }

    @Test
    fun passwordSelection_requiresNewAndConfirmToPairUp() {
        fun ids(vararg roles: PasswordRole) = roles.withIndex().associate { it.index.toString() to it.value }
        assertEquals(listOf("0"), selectPasswordFields(ids(PasswordRole.PASSWORD)))
        assertEquals(listOf("0"), selectPasswordFields(ids(PasswordRole.CURRENT)))
        assertEquals(listOf("0", "1"), selectPasswordFields(ids(PasswordRole.NEW, PasswordRole.CONFIRM)))
        // 改密表单：保存新密码，旧密码框不参与
        assertEquals(listOf("1", "2"), selectPasswordFields(ids(PasswordRole.CURRENT, PasswordRole.NEW, PasswordRole.CONFIRM)))
        assertEquals(listOf("0", "1"), selectPasswordFields(ids(PasswordRole.PASSWORD, PasswordRole.CONFIRM)))
        assertEquals(listOf("0", "1"), selectPasswordFields(ids(PasswordRole.NEW, PasswordRole.NEW)))
        // 旧密码 + 新密码混在一个表单却分不清哪个是要保存的，一律不存
        assertTrue(selectPasswordFields(ids(PasswordRole.CURRENT, PasswordRole.PASSWORD)).isEmpty())
        assertTrue(selectPasswordFields(ids(PasswordRole.CURRENT, PasswordRole.CURRENT)).isEmpty())
        assertTrue(selectPasswordFields(ids(PasswordRole.CONFIRM, PasswordRole.CONFIRM)).isEmpty())
        assertTrue(selectPasswordFields(ids(PasswordRole.NEW, PasswordRole.CONFIRM, PasswordRole.PASSWORD)).isEmpty())
        assertTrue(selectPasswordFields(emptyMap<String, PasswordRole>()).isEmpty())
    }

    @Test
    fun login_rejectsMismatchedOrMissingPasswords() {
        assertNotNull(BrowserLogin.from("https://github.com", "alice", listOf("pw", "pw")))
        assertNull(BrowserLogin.from("https://github.com", "alice", listOf("pw", "other")))
        assertNull(BrowserLogin.from("https://github.com", "alice", listOf("pw", null)))
        assertNull(BrowserLogin.from("https://github.com", "alice", listOf("pw", "pw", "pw")))
        assertNull(BrowserLogin.from("https://github.com", "alice", emptyList()))
        assertNull(BrowserLogin.from("https://github.com", "alice", listOf("", "")))
        assertNull(BrowserLogin.from("https://github.com", "alice", listOf("   ", "   ")))
        assertNull(BrowserLogin.from("https://github.com", "alice", listOf("x".repeat(4097), "x".repeat(4097))))
        // 账号缺失时交给确认页让用户补填，而不是拒绝保存
        assertEquals("", login(username = null).username)
        assertEquals("", login(username = "   ").username)
        assertEquals("ab", login(username = "a\u0000b").username)
        assertEquals("alice", login(username = "  alice  ").username)
    }

    @Test
    fun decision_createsOnlyForUnknownAccounts() {
        val items = listOf(item("1", "https://github.com"))
        assertEquals(LoginDecision.Create, login("https://gitlab.com").decide(items, "bob@example.com", both))
        assertEquals(LoginDecision.Create, login("https://github.com").decide(items, "bob@example.com", both))
        // 同一主域下的子域、www 与裸域都是不同网站
        assertEquals(LoginDecision.Create, login("https://www.github.com").decide(items, "alice@example.com", both))
        assertEquals(LoginDecision.Create, login("https://login.github.com").decide(items, "alice@example.com", both))
        // 回收站里的条目不算已有账号
        assertEquals(
            LoginDecision.Create,
            login("https://github.com").decide(listOf(item("1", "https://github.com", deleted = true)), "alice@example.com", both),
        )
        assertEquals(
            LoginDecision.Create,
            login("https://github.com").decide(listOf(item("1", "https://github.com", type = "panel")), "alice@example.com", both),
        )
    }

    @Test
    fun decision_updatesOnlyTheSameSiteAndAccountWithANewPassword() {
        val items = listOf(item("1", "https://github.com/", password = "old-secret"))
        assertEquals(LoginDecision.Update("1", 5L, "Site 1"), login("https://github.com").decide(items, "alice@example.com", both))
        assertEquals(LoginDecision.Unchanged, login(password = "old-secret").decide(items, "alice@example.com", both))
        assertEquals(LoginDecision.UpdateBlocked, login().decide(items, "alice@example.com", createOnly))
        assertEquals(LoginDecision.CreateBlocked, login("https://gitlab.com").decide(items, "alice@example.com", updateOnly))
    }

    @Test
    fun offering_onlyNeededWhenSomethingCouldBeSaved() {
        fun form(origin: String) = BrowserForm<String>(origin, "user", listOf("pw"))
        val items = listOf(item("1", "https://github.com"), item("2", "https://gitlab.com", deleted = true))
        // 开了「新增」：任何登录表单都提供
        assertTrue(worthOffering(form("https://example.com"), items, both))
        // 只开「更新」：网站上没有可更新的条目就不打扰；锁定时无法判断，照常提供
        assertTrue(worthOffering(form("https://github.com"), items, updateOnly))
        assertFalse(worthOffering(form("https://www.github.com"), items, updateOnly))
        assertFalse(worthOffering(form("https://gitlab.com"), items, updateOnly))
        assertTrue(worthOffering(form("https://gitlab.com"), null, updateOnly))
    }

    @Test
    fun decision_refusesToGuessBetweenAmbiguousEntries() {
        val items = listOf(item("1", "https://github.com"), item("2", "https://github.com", password = "other"))
        assertEquals(LoginDecision.Ambiguous, login().decide(items, "alice@example.com", both))
        // 账号大小写、首尾空白都按原样精确比较，只做 trim
        assertEquals(LoginDecision.Create, login().decide(items, "Alice@example.com", both))
        assertEquals(LoginDecision.Create, login().decide(items, "bob@example.com", both))
    }

    @Test
    fun decision_needsAnAccountAndEnabledOptions() {
        val items = listOf(item("1", "https://github.com"))
        assertEquals(LoginDecision.MissingAccount, login(username = null).decide(items, "", both))
        assertEquals(LoginDecision.MissingAccount, login(username = null).decide(items, "\u0000\u0007", both))
        assertEquals(LoginDecision.Create, login(username = null).decide(items, "a\u0000b", both))
        assertEquals(LoginDecision.Disabled, login().decide(items, "alice@example.com", BrowserSaveOptions(false, false)))
        val cleared = login()
        cleared.clear()
        assertEquals(LoginDecision.Disabled, cleared.decide(items, "alice@example.com", both))
    }

    @Test
    fun prepare_createsACompleteLoginEntry() {
        val login = login("https://github.com", "pw-new", "bob@example.com")
        val decision = login.decide(emptyList(), "bob@example.com", both)
        val item = login.prepare(emptyList(), "bob@example.com", both, decision) { VaultItem(id = "new", type = "password") }
        assertNotNull(item)
        assertEquals("github.com", item!!.title)
        assertEquals("https://github.com", item.fields["url"])
        assertEquals("bob@example.com", item.fields["username"])
        assertEquals("pw-new", item.fields["password"])
        assertNull(item.fields["history"])
    }

    @Test
    fun prepare_updatesPasswordAndKeepsTheOldOneInHistoryWithoutTouchingTheOriginal() {
        val original = item("1", "https://github.com", password = "old-secret")
        original.fields["totpSecret"] = "JBSWY3DPEHPK3PXP"
        val login = login("https://github.com", "pw-new")
        val items = listOf(original)
        val decision = login.decide(items, "alice@example.com", both)
        val updated = login.prepare(items, "alice@example.com", both, decision) { error("must not create") }
        assertNotNull(updated)
        assertEquals("1", updated!!.id)
        assertEquals("pw-new", updated.fields["password"])
        assertEquals("JBSWY3DPEHPK3PXP", updated.fields["totpSecret"])
        assertEquals("https://github.com", updated.fields["url"])
        val history = History.parse(updated.fields["history"])
        assertEquals(listOf(History.PASSWORD_ACTION), history.map { it.a })
        assertEquals("old-secret", history.single().old)
        // 原对象保持不变，确认页取消时不会留下半截修改
        assertEquals("old-secret", original.fields["password"])
        assertNull(original.fields["history"])
    }

    @Test
    fun browserTag_mapsKnownBrowsersAndFallsBackToPackageName() {
        assertEquals("Brave", browserTag("com.brave.browser"))
        assertEquals("Firefox", browserTag("org.mozilla.firefox"))
        assertEquals("Chrome", browserTag("com.android.chrome"))
        assertEquals("Edge", browserTag("com.microsoft.emmx"))
        assertEquals("Samsung Internet", browserTag("com.sec.android.app.sbrowser"))
        assertEquals("Kiwi", browserTag("com.kiwibrowser.browser"))
        assertEquals("Vivaldi", browserTag("com.vivaldi.browser"))
        assertEquals("Opera", browserTag("com.opera.browser"))
        assertEquals("DuckDuckGo", browserTag("com.duckduckgo.mobile.android"))
        assertEquals("Ecosia", browserTag("com.ecosia.android"))
        assertEquals("小米浏览器", browserTag("com.miui.browser"))
        assertEquals("华为浏览器", browserTag("com.huawei.browser"))
        assertEquals("OPPO 浏览器", browserTag("com.heytap.browser"))
        assertEquals("QQ 浏览器", browserTag("com.tencent.mtt"))
        assertEquals("UC 浏览器", browserTag("com.ucmobile"))
        assertEquals("夸克", browserTag("com.quark.browser"))
        assertEquals("浏览器", browserTag("com.android.browser"))
        assertEquals("com.example.browser", browserTag("com.example.browser"))
        assertNull(browserTag(null))
        assertNull(browserTag("  "))
    }

    @Test
    fun browserTag_coversEveryTrustedBrowserPackage() {
        val trusted = listOf(
            "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
            "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.focus",
            "com.microsoft.emmx", "com.brave.browser", "com.opera.browser",
            "com.sec.android.app.sbrowser", "com.android.browser", "com.kiwibrowser.browser",
            "com.vivaldi.browser", "com.duckduckgo.mobile.android", "com.ecosia.android",
            "com.tencent.mtt", "com.ucmobile", "com.quark.browser",
            "com.miui.browser", "com.huawei.browser", "com.heytap.browser",
        )
        for (pkg in trusted) {
            assertTrue("白名单缺少 $pkg", AutofillMatcher.isBrowserPackage(pkg))
            val tag = browserTag(pkg)
            assertNotNull(tag)
            assertTrue("$pkg 应映射为可读名称而不是包名", tag != pkg)
        }
    }

    @Test
    fun prepare_tagsNewEntryWithSourceBrowser() {
        val login = requireNotNull(
            BrowserLogin.from("https://github.com", "bob@example.com", listOf("pw-new", "pw-new"), "Brave"),
        )
        val decision = login.decide(emptyList(), "bob@example.com", both)
        val item = login.prepare(emptyList(), "bob@example.com", both, decision) { VaultItem(id = "new", type = "password") }
        assertEquals(listOf("Brave"), item!!.tags)
    }

    @Test
    fun prepare_addsBrowserTagOnUpdateWithoutDuplicating() {
        val original = item("1", "https://github.com", password = "old-secret")
        original.tags = listOf("工作")
        val login = requireNotNull(
            BrowserLogin.from("https://github.com", "alice@example.com", listOf("pw-new", "pw-new"), "Firefox"),
        )
        val items = listOf(original)
        val decision = login.decide(items, "alice@example.com", both)
        val updated = login.prepare(items, "alice@example.com", both, decision) { error("must not create") }
        assertEquals(listOf("工作", "Firefox"), updated!!.tags)
        // 已有同一浏览器标签时不重复添加
        original.tags = listOf("Firefox")
        val again = login.prepare(listOf(original), "alice@example.com", both, decision) { error("must not create") }
        assertEquals(listOf("Firefox"), again!!.tags)
    }

    @Test
    fun prepare_withoutBrowserLeavesTagsUnchanged() {
        val original = item("1", "https://github.com", password = "old-secret")
        original.tags = listOf("工作")
        val login = login("https://github.com", "pw-new")
        val items = listOf(original)
        val decision = login.decide(items, "alice@example.com", both)
        val updated = login.prepare(items, "alice@example.com", both, decision) { error("must not create") }
        assertEquals(listOf("工作"), updated!!.tags)
        val created = login.prepare(
            emptyList(), "bob@example.com", both, login.decide(emptyList(), "bob@example.com", both),
        ) { VaultItem(id = "new", type = "password") }
        assertEquals(emptyList<String>(), created!!.tags)
    }

    @Test
    fun prepare_rejectsAConfirmationThatNoLongerMatchesTheVault() {
        val original = item("1", "https://github.com", password = "old-secret")
        val login = login("https://github.com", "pw-new")
        val confirmed = login.decide(listOf(original), "alice@example.com", both)
        // 确认期间条目被删、被改或开关被关：不能把「更新」降级成「新增」
        assertNull(login.prepare(emptyList(), "alice@example.com", both, confirmed) { VaultItem(id = "x") })
        assertNull(login.prepare(listOf(original), "alice@example.com", createOnly, confirmed) { VaultItem(id = "x") })
        assertNull(login.prepare(listOf(original, item("2", "https://github.com")), "alice@example.com", both, confirmed) { VaultItem(id = "x") })
        assertNull(login.prepare(listOf(original), "bob@example.com", both, confirmed) { VaultItem(id = "x") })
        val create = login.decide(emptyList(), "alice@example.com", both)
        assertNull(login.prepare(listOf(original), "alice@example.com", both, create) { VaultItem(id = "x") })
    }

    @Test
    fun form_collectorRejectsMixedSitesAccountsAndForms() {
        fun single(vararg domain: String): BrowserForm<String>? {
            val f = BrowserFields<String>()
            domain.forEach { f.site(it, "https") }
            f.add("user", null, "form")
            f.add("pw", PasswordRole.PASSWORD, "form")
            return f.build()
        }
        val form = single("github.com", "github.com")
        assertNotNull(form)
        assertEquals("https://github.com", form!!.origin)
        assertEquals("user", form.username)
        assertEquals(listOf("pw"), form.passwords)
        assertNull(single("github.com", "gitlab.com"))
        assertNull(single("github.com", "bad domain"))

        val twoAccounts = BrowserFields<String>().apply {
            site("github.com", "https"); add("a", null, "f"); add("b", null, "f"); add("pw", PasswordRole.PASSWORD, "f")
        }.build()
        assertNull(twoAccounts!!.username)

        val twoForms = BrowserFields<String>().apply {
            site("github.com", "https"); add("a", null, "f1"); add("pw", PasswordRole.PASSWORD, "f2")
        }.build()
        assertNull(twoForms)

        val overlap = BrowserFields<String>().apply {
            site("github.com", "https"); add("a", null, "f"); add("a", PasswordRole.PASSWORD, "f")
        }.build()
        assertNull(overlap)

        val change = BrowserFields<String>().apply {
            site("github.com", "https")
            add("cur", PasswordRole.CURRENT, "f"); add("n", PasswordRole.NEW, "f"); add("c", PasswordRole.CONFIRM, "f")
        }.build()
        assertEquals(listOf("n", "c"), change!!.passwords)

        val mismatch = BrowserFields<String>().apply {
            site("github.com", "https"); add("n", PasswordRole.NEW, "f"); add("c", PasswordRole.CONFIRM, "f")
        }.build()
        assertNull(mismatch!!.read(mapOf("n" to "one", "c" to "two")::get))
        assertNotNull(mismatch.read(mapOf("n" to "one", "c" to "one")::get))
    }

    @Test
    fun classifier_excludesOneTimeCodesAndPaymentSecrets() {
        assertEquals(AutofillFieldKind.OTP, AutofillParser.classifyField(listOf("password"), htmlAutocomplete = "one-time-code"))
        assertEquals(AutofillFieldKind.OTP, AutofillParser.classifyField(emptyList(), isPasswordInputType = true, signals = listOf("短信验证码")))
        assertNull(AutofillParser.classifyField(listOf("password"), isPasswordInputType = true, htmlAutocomplete = "cc-csc"))
        assertNull(AutofillParser.classifyField(emptyList(), isPasswordInputType = true, signals = listOf("支付密码")))
        // 普通登录密码不受影响
        assertEquals(AutofillFieldKind.PASSWORD, AutofillParser.classifyField(emptyList(), isPasswordInputType = true, signals = listOf("登录密码")))
        assertEquals(PasswordRole.CONFIRM, AutofillParser.passwordRole(listOf("id", "password_confirm")))
    }

    @Test
    fun login_normalizesAccountAndPasswordLikeExtension() {
        // 账号：sanitizeText 剥非法控制字符 + JS trim（剥 BOM/NBSP），对齐扩展 service-worker.js decideLogin 的 clean(String(username)).trim()
        assertEquals("alice", login(username = "\uFEFFalice").username)
        assertEquals("alice", login(username = "\u001Calice\u0007").username)
        assertEquals("alice", login(username = "\u00A0alice\u00A0").username)
        // 密码：剥非法控制字符后保存；只剩控制字符时视为空密码拒绝
        assertNull(BrowserLogin.from("https://github.com", "alice", listOf("\u0007", "\u0007")))
        val login = requireNotNull(BrowserLogin.from("https://github.com", "alice", listOf("pa\u0007ss", "pa\u0007ss")))
        val created = login.prepare(emptyList(), "alice", both, LoginDecision.Create) { VaultItem(id = "new", type = "password") }
        assertEquals("pass", created!!.fields["password"])
        val items = listOf(item("1", "https://github.com", username = "alice", password = "pass"))
        assertEquals(LoginDecision.Unchanged, login.decide(items, "alice", both))
    }

    @Test
    fun decision_matchesAccountsWithExtensionWhitespaceRules() {
        val items = listOf(item("1", "https://github.com"))
        // BOM 前缀 / 控制字符账号：扩展 clean+trim 后与已存 alice@example.com 匹配 → 更新而非重复新建
        assertEquals(LoginDecision.Update("1", 5L, "Site 1"), login().decide(items, "\uFEFFalice@example.com", both))
        assertEquals(LoginDecision.Update("1", 5L, "Site 1"), login().decide(items, "alice@example.com\u0007", both))
        assertEquals(LoginDecision.Update("1", 5L, "Site 1"), login().decide(items, "al\u001Cice@example.com", both))
        // 旧条目账号带 BOM：扩展比较时 String(...).trim() 剥 BOM，仍匹配
        val legacy = listOf(item("1", "https://github.com", username = "\uFEFFalice@example.com"))
        assertEquals(LoginDecision.Update("1", 5L, "Site 1"), login().decide(legacy, "alice@example.com", both))
        // 新账号创建时写入归一化后的账号
        val login = login(username = "\uFEFFbob@example.com")
        val decision = login.decide(emptyList(), "\uFEFFbob@example.com", both)
        assertEquals(LoginDecision.Create, decision)
        val item = login.prepare(emptyList(), "\uFEFFbob@example.com", both, decision) { VaultItem(id = "new", type = "password") }
        assertEquals("bob@example.com", item!!.fields["username"])
    }

    @Test
    fun account_sharedVectorsMatchExtension() {
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/login-account-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/login-account-cases.json")
        val root = Json.parseToJsonElement(raw).jsonObject
        for (entry in root.getValue("cases").jsonArray) {
            val obj = entry.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            val rawText = obj.getValue("raw").jsonPrimitive.content
            val expected = obj.getValue("expected").jsonPrimitive.content
            assertEquals("loginAccount($name)", expected, loginAccount(rawText))
        }
    }

    @Test
    fun origin_sharedVectorsMatchExtension() {
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/login-origin-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/login-origin-cases.json")
        val root = Json.parseToJsonElement(raw).jsonObject
        fun text(el: JsonElement?): String? =
            if (el == null || el is JsonNull) null else el.jsonPrimitive.content
        for (entry in root.getValue("cases").jsonArray) {
            val obj = entry.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            val expected = text(obj["expected"])
            val actual = loginOrigin(
                text(obj["raw"]),
                scheme = text(obj["scheme"]),
                stored = obj["stored"]?.jsonPrimitive?.content == "true",
            )
            assertEquals("loginOrigin($name)", expected, actual)
        }
    }

    @Test
    fun loginSave_sharedVectorsMatchExtension() {
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/login-save-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/login-save-cases.json")
        val root = Json.parseToJsonElement(raw).jsonObject
        fun text(el: JsonElement?): String? = if (el == null || el is JsonNull) null else el.jsonPrimitive.content
        for (entry in root.getValue("cases").jsonArray) {
            val obj = entry.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            val origin = obj.getValue("origin").jsonPrimitive.content
            val username = obj.getValue("username").jsonPrimitive.content
            val password = obj.getValue("password").jsonPrimitive.content
            val browser = text(obj["browser"])
            val items = obj.getValue("items").jsonArray.map { it.jsonObject }.map { o ->
                VaultItem(
                    id = o.getValue("id").jsonPrimitive.content,
                    type = "password",
                    title = o.getValue("title").jsonPrimitive.content,
                    tags = o["tags"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                    fields = mutableMapOf(
                        "url" to o.getValue("url").jsonPrimitive.content,
                        "username" to o.getValue("username").jsonPrimitive.content,
                        "password" to o.getValue("password").jsonPrimitive.content,
                    ),
                )
            }
            val exp = obj.getValue("expect").jsonObject
            val expectedDecision = exp.getValue("decision").jsonPrimitive.content
            val login = BrowserLogin.from(origin, username, listOf(password), browser)
            if (login == null) {
                assertEquals("$name decision", "blocked", expectedDecision)
                continue
            }
            val decision = login.decide(items, login.username, both)
            val actualDecision = when (decision) {
                LoginDecision.Create -> "create"
                is LoginDecision.Update -> "update"
                LoginDecision.Unchanged -> "unchanged"
                LoginDecision.Ambiguous -> "ambiguous"
                else -> decision.toString()
            }
            assertEquals("$name decision", expectedDecision, actualDecision)
            if (expectedDecision != "create" && expectedDecision != "update") continue
            val saved = login.prepare(items, login.username, both, decision) { VaultItem(id = "new", type = "password") }
            assertNotNull("$name saved", saved)
            val item = saved!!
            exp["itemId"]?.let { e -> assertEquals("$name itemId", e.jsonPrimitive.content, item.id) }
            exp["title"]?.let { e -> assertEquals("$name title", e.jsonPrimitive.content, item.title) }
            assertEquals("$name url", exp.getValue("url").jsonPrimitive.content, item.fields["url"])
            assertEquals("$name username", exp.getValue("username").jsonPrimitive.content, item.fields["username"])
            assertEquals("$name password", exp.getValue("password").jsonPrimitive.content, item.fields["password"])
            assertEquals("$name tags", exp.getValue("tags").jsonArray.map { it.jsonPrimitive.content }, item.tags)
            val history = History.parse(item.fields["history"])
            assertEquals("$name historyCount", exp.getValue("historyCount").jsonPrimitive.content.toInt(), history.size)
            exp["historyOld"]?.let { e -> assertEquals("$name historyOld", e.jsonPrimitive.content, history[0].old) }
        }
    }

}
