package com.passvault.app.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tier 判定必须是纯函数：这里只注入假数据，绝不调用真实 PackageManager。 */
class BrowserPackageClassifierTest {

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
        entries: List<com.passvault.app.data.FieldEntry> = emptyList(),
    ) = com.passvault.app.data.VaultItem(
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
    fun classify_tier1ForSystemOrTrustedBrowser() {
        // 系统预装浏览器 → Tier 1
        assertEquals(
            BrowserTier.TRUSTED,
            BrowserPackageClassifier.classify(
                isInstalled = true, handlesHttps = true,
                isSystemApp = true, isUpdatedSystemApp = false, hitsKnownTrusted = false,
            ),
        )
        // 通过系统更新上来的浏览器（如预装 Chrome 升级）→ Tier 1
        assertEquals(
            BrowserTier.TRUSTED,
            BrowserPackageClassifier.classify(
                isInstalled = true, handlesHttps = true,
                isSystemApp = false, isUpdatedSystemApp = true, hitsKnownTrusted = false,
            ),
        )
        // 命中已知可信列表的第三方浏览器（Edge / Brave）→ Tier 1
        assertEquals(
            BrowserTier.TRUSTED,
            BrowserPackageClassifier.classify(
                isInstalled = true, handlesHttps = true,
                isSystemApp = false, isUpdatedSystemApp = false, hitsKnownTrusted = true,
            ),
        )
    }

    @Test
    fun classify_tier2ForUnknownAppThatOnlyHandlesHttps() {
        // 恶意 App 自己声明能开 https、自称浏览器，也不在可信列表 → 只能 Tier 2
        assertEquals(
            BrowserTier.UNTRUSTED,
            BrowserPackageClassifier.classify(
                isInstalled = true, handlesHttps = true,
                isSystemApp = false, isUpdatedSystemApp = false, hitsKnownTrusted = false,
            ),
        )
    }

    @Test
    fun classify_tier3WhenCannotOpenHttpsOrNotInstalled() {
        assertEquals(
            BrowserTier.NOT_A_BROWSER,
            BrowserPackageClassifier.classify(
                isInstalled = true, handlesHttps = false,
                isSystemApp = true, isUpdatedSystemApp = true, hitsKnownTrusted = true,
            ),
        )
        assertEquals(
            BrowserTier.NOT_A_BROWSER,
            BrowserPackageClassifier.classify(
                isInstalled = false, handlesHttps = true,
                isSystemApp = false, isUpdatedSystemApp = false, hitsKnownTrusted = true,
            ),
        )
    }

    @Test
    fun forgedBrowserApp_getsCandidatesButNeverAutoFill() {
        // Tier 2 = 参与域名匹配（能出候选），但绝不自动回填
        val forged = "com.evil.fakebrowser"
        val tier: BrowserTier = BrowserTier.UNTRUSTED
        assertTrue("Tier2 必须参与域名匹配", tier != BrowserTier.NOT_A_BROWSER)
        assertFalse("Tier2 绝不能自动回填", tier == BrowserTier.TRUSTED)

        val site = item("site", "Portal", url = "https://5sim.net/login")
        val matches = AutofillMatcher.match(
            items = listOf(site),
            packageName = forged,
            webDomain = "5sim.net",
            tierResolver = { tier },
        )
        assertEquals(listOf("site"), matches.map { it.item.id })
        assertFalse(
            AutofillMatcher.shouldAutoFill(forged, "5sim.net", matches, tierResolver = { tier }),
        )
    }

    @Test
    fun trustedBrowser_canAutoFillOnlyWithUniqueHighScoreMatch() {
        val site = item("site", "Portal", url = "https://5sim.net/login")
        val matches = AutofillMatcher.match(
            items = listOf(site), packageName = "com.android.chromium", webDomain = "5sim.net",
            tierResolver = { BrowserTier.TRUSTED },
        )
        assertTrue(AutofillMatcher.shouldAutoFill("com.android.chromium", "5sim.net", matches) { BrowserTier.TRUSTED })
        // 两条匹配时不允许自动回填
        val dup = listOf(site, item("site2", "Portal2", url = "https://5sim.net"))
        val many = AutofillMatcher.match(
            items = dup, packageName = "com.android.chromium", webDomain = "5sim.net",
            tierResolver = { BrowserTier.TRUSTED },
        )
        assertFalse(AutofillMatcher.shouldAutoFill("com.android.chromium", "5sim.net", many) { BrowserTier.TRUSTED })
    }

    @Test
    fun notABrowser_neverGetsDomainMatches() {
        val site = item("site", "Portal", url = "https://5sim.net/login")
        val matches = AutofillMatcher.match(
            items = listOf(site), packageName = "com.evil.reader", webDomain = "5sim.net",
            tierResolver = { BrowserTier.NOT_A_BROWSER },
        )
        assertTrue(matches.isEmpty())
    }

    @Test
    fun knownTrustedList_coversOldWhitelistAndNewBrowsers() {
        for (pkg in listOf(
            "com.android.chrome", "com.microsoft.emmx", "com.brave.browser",
            "com.android.chromium", "com.UCMobile", "com.quark.browser",
            "com.miui.browser", "com.huawei.browser", "com.heytap.browser", "com.tencent.mtt",
        )) {
            assertTrue("已知可信列表缺少 $pkg", BrowserPackageClassifier.isKnownTrustedForTest(pkg))
        }
    }

    @Test
    fun tier2_noticeTextIsStable() {
        // Tier 2 在下拉菜单里显示的固定风险提示，改动需同步验收口径
        assertEquals("非系统浏览器 · 确认页面可信后再选", PassVaultAutofillService.TIER2_NOTICE)
    }

    @Test
    fun tier2_blocksInlineButTier1Allows() {
        // 直接调用生产代码里的 InlineGate，绝不在这里复制一份判定逻辑：
        // 若有人把生产代码改回「无条件内联」，本用例必须变红，否则就是自证陷阱。
        assertTrue(InlineGate.allowInline(true, BrowserTier.TRUSTED))
        assertFalse("Tier2 绝不允许内联", InlineGate.allowInline(true, BrowserTier.UNTRUSTED))
        assertFalse(InlineGate.allowInline(true, BrowserTier.NOT_A_BROWSER))
        assertFalse(InlineGate.allowInline(false, BrowserTier.TRUSTED))
    }

    @Test
    fun httpOnlySystemApp_mustNotBeTrustedTier() {
        // 反例：一个系统预装 App 只出现在 http 集合、不在 https 集合 —— 绝不能进 Tier 1（可自动回填）。
        // 直接走生产代码 tierOf 使用的同一个判定函数，验证「只看 httpsBrowsers」。
        val pkg = "com.vendor.httpapp"
        assertEquals(
            BrowserTier.NOT_A_BROWSER,
            BrowserPackageClassifier.classifyFromDiscovery(
                pkg = pkg,
                httpsBrowsers = emptySet(),
                httpBrowsers = setOf(pkg),
                isInstalled = true,
                isSystemApp = true,
                isUpdatedSystemApp = false,
                hitsKnownTrusted = false,
            ),
        )
        // 对照：同一个包若真能开 https（在 https 集合），系统预装才会升 Tier 1
        assertEquals(
            BrowserTier.TRUSTED,
            BrowserPackageClassifier.classifyFromDiscovery(
                pkg = pkg,
                httpsBrowsers = setOf(pkg),
                httpBrowsers = setOf(pkg),
                isInstalled = true,
                isSystemApp = true,
                isUpdatedSystemApp = false,
                hitsKnownTrusted = false,
            ),
        )
    }

    @Test
    fun sdkBranch_28_29_doNotRequireQueries_30AndAboveDo() {
        assertFalse(BrowserPackageClassifier.requiresQueriesDeclaration(28))
        assertFalse(BrowserPackageClassifier.requiresQueriesDeclaration(29))
        assertTrue(BrowserPackageClassifier.requiresQueriesDeclaration(30))
        assertTrue(BrowserPackageClassifier.requiresQueriesDeclaration(33))
    }

    @Test
    fun queryFlags_isAlwaysPureMatchAllAcrossSdkBranches() {
        // 三个分支都必须返回纯 MATCH_ALL；用反射读出常量，避免硬编码数值写错
        val matchAll = android.content.pm.PackageManager.MATCH_ALL
        for (sdk in listOf(28, 29, 30)) {
            assertEquals("sdk=$sdk", matchAll, BrowserPackageClassifier.queryFlags(sdk))
        }
        // 明确断言不是 0 / MATCH_DEFAULT_ONLY
        for (sdk in listOf(28, 29, 30)) {
            val f = BrowserPackageClassifier.queryFlags(sdk)
            assertTrue("sdk=$sdk 不能是 0", f != 0)
            assertTrue("sdk=$sdk 不能是 MATCH_DEFAULT_ONLY", f != android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        }
    }
}
