package com.passvault.app.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 自检卡展示层纯逻辑测试：不依赖 Android Framework。 */
class BrowserSelfCheckTest {

    private val edgeSpec = BrowserAutofillBinding.SUPPORTED_BROWSERS.first { it.packageName == "com.microsoft.emmx" }
    private val braveSpec = BrowserAutofillBinding.SUPPORTED_BROWSERS.first { it.packageName == "com.brave.browser" }
    private val chromeSpec = BrowserAutofillBinding.SUPPORTED_BROWSERS.first { it.packageName == "com.android.chrome" }
    private val unknownSpec = BrowserAutofillBrowser(
        packageName = "com.example.browser",
        label = "Example 浏览器",
        providerAuthority = null,
        guideComponent = null,
        thirdPartyOptionLabel = null,
    )

    private fun result(spec: BrowserAutofillBrowser, state: BrowserBindingState) =
        BrowserBindingResult(spec, state)

    @Test
    fun toneMapping_coversThreeColorsWithoutExposingTier() {
        // 绿：配置层已连接且浏览器可信
        assertEquals(
            SelfCheckTone.GREEN,
            selfCheckTone(BrowserBindingState.Connected, BrowserTier.TRUSTED),
        )
        // 黄：浏览器未切到其他服务
        assertEquals(
            SelfCheckTone.YELLOW,
            selfCheckTone(BrowserBindingState.BrowserNotUsingSystem, BrowserTier.TRUSTED),
        )
        // 黄：系统绑定不是 PassVault
        assertEquals(
            SelfCheckTone.YELLOW,
            selfCheckTone(BrowserBindingState.SystemNotBound("com.other"), BrowserTier.TRUSTED),
        )
        // 灰：无法检测
        assertEquals(
            SelfCheckTone.GRAY,
            selfCheckTone(BrowserBindingState.CannotCheck, BrowserTier.TRUSTED),
        )
        // 黄：Tier 2 非可信浏览器能匹配但每次要手选
        assertEquals(
            SelfCheckTone.YELLOW,
            selfCheckTone(BrowserBindingState.CannotCheck, BrowserTier.UNTRUSTED),
        )
        // 灰：未安装不渲染，但映射也不应是绿
        assertEquals(
            SelfCheckTone.GRAY,
            selfCheckTone(BrowserBindingState.NotInstalled, BrowserTier.TRUSTED),
        )
    }

    @Test
    fun buildItems_filtersNotInstalledAndKeepsInstalledOnly() {
        val items = buildSelfCheckItems(
            results = listOf(
                result(edgeSpec, BrowserBindingState.Connected),
                result(braveSpec, BrowserBindingState.NotInstalled),
                result(chromeSpec, BrowserBindingState.CannotCheck),
            ),
            tierOf = { BrowserTier.TRUSTED },
        )
        assertEquals(listOf("com.android.chrome", "com.microsoft.emmx"), items.map { it.packageName })
        assertFalse(items.any { it.state is BrowserBindingState.NotInstalled })
    }

    @Test
    fun buildItems_displaysUnknownBrowserWithAppLabel() {
        val items = buildSelfCheckItems(
            results = listOf(
                result(unknownSpec, BrowserBindingState.CannotCheck),
            ),
            tierOf = { BrowserTier.UNTRUSTED },
            labelOf = { it.label.ifBlank { it.packageName } },
        )
        assertEquals(1, items.size)
        val unknown = items.single()
        assertEquals("Example 浏览器", unknown.label)
        assertEquals(SelfCheckTone.YELLOW, unknown.tone)
        assertFalse(unknown.needsGuide)
        assertEquals("能匹配，需手选", selfCheckItemSummary(unknown))
        assertEquals("能匹配，需手选", selfCheckItemStatus(unknown))
        assertEquals("这个浏览器无法确认安全，填充时需要你自己确认。", selfCheckItemDetail(unknown))
    }

    @Test
    fun buildItems_placesDisconnectedBeforeConnected() {
        val items = buildSelfCheckItems(
            results = listOf(
                result(edgeSpec, BrowserBindingState.Connected),
                result(braveSpec, BrowserBindingState.BrowserNotUsingSystem),
                result(chromeSpec, BrowserBindingState.CannotCheck),
            ),
            tierOf = { BrowserTier.TRUSTED },
        )
        assertEquals(
            listOf("com.brave.browser", "com.android.chrome", "com.microsoft.emmx"),
            items.map { it.packageName },
        )
        assertTrue(items.first().needsGuide)
        assertTrue(items.last().connected)
    }

    @Test
    fun recheck_refreshesStateAfterEachStep() {
        val tierOf: (String) -> BrowserTier = { BrowserTier.TRUSTED }
        // 初始：系统未绑定，黄色，需要第 1 步
        var state = SelfCheckState().recheck(
            results = listOf(result(edgeSpec, BrowserBindingState.SystemNotBound("com.other"))),
            tierOf = tierOf,
        )
        assertEquals(SelfCheckTone.YELLOW, state.items.single().tone)
        assertTrue(state.items.single().state is BrowserBindingState.SystemNotBound)

        // 第 1 步后重新检测：系统已绑定，但浏览器还在用自己的服务 → 仍黄，需要第 2 步
        state = state.recheck(
            results = listOf(result(edgeSpec, BrowserBindingState.BrowserNotUsingSystem)),
            tierOf = tierOf,
        )
        assertEquals(SelfCheckTone.YELLOW, state.items.single().tone)
        assertTrue(state.items.single().state is BrowserBindingState.BrowserNotUsingSystem)

        // 第 2 步后重新检测：配置层已连接 → 绿，整卡刷新
        state = state.recheck(
            results = listOf(result(edgeSpec, BrowserBindingState.Connected)),
            tierOf = tierOf,
        )
        assertEquals(SelfCheckTone.GREEN, state.items.single().tone)
        assertTrue(state.allConnected)
        assertEquals("Edge 已连接", selfCheckSummary(state.items))
    }

    @Test
    fun summaries_stateConfigurationOnlyAndNeverPromiseSiteBehavior() {
        val pending = buildSelfCheckItems(
            results = listOf(
                result(edgeSpec, BrowserBindingState.BrowserNotUsingSystem),
                result(braveSpec, BrowserBindingState.Connected),
            ),
            tierOf = { BrowserTier.TRUSTED },
        )
        val pendingSummary = selfCheckSummary(pending)
        assertEquals("Edge 还在用自己的自动填充", pendingSummary)
        assertFalse(pendingSummary.contains("网页登录不会弹"))
        assertFalse(pendingSummary.contains("一定"))

        val connected = buildSelfCheckItems(
            results = listOf(
                result(edgeSpec, BrowserBindingState.Connected),
                result(braveSpec, BrowserBindingState.Connected),
            ),
            tierOf = { BrowserTier.TRUSTED },
        )
        assertEquals("Edge、Brave 均已连接", selfCheckSummary(connected))
        assertEquals("配置层已连接，可直接自动填充", selfCheckItemSummary(connected.first()))

        // 灰态（CannotCheck）不混进「还在用自己的自动填充」的汇总里
        val mixed = buildSelfCheckItems(
            results = listOf(
                result(edgeSpec, BrowserBindingState.BrowserNotUsingSystem),
                result(braveSpec, BrowserBindingState.Connected),
                result(chromeSpec, BrowserBindingState.CannotCheck),
            ),
            tierOf = { BrowserTier.TRUSTED },
        )
        assertEquals("Edge 还在用自己的自动填充", selfCheckSummary(mixed))

        // 系统未绑定时优先提示系统绑定
        val system = buildSelfCheckItems(
            results = listOf(result(edgeSpec, BrowserBindingState.SystemNotBound("com.other"))),
            tierOf = { BrowserTier.TRUSTED },
        )
        assertEquals("系统自动填充服务还没绑定 PassVault", selfCheckSummary(system))
    }

    @Test
    fun cannotCheckKnownBrowserIsGrayAndNotExpandable() {
        val items = buildSelfCheckItems(
            results = listOf(result(chromeSpec, BrowserBindingState.CannotCheck)),
            tierOf = { BrowserTier.TRUSTED },
        )
        val item = items.single()
        assertEquals(SelfCheckTone.GRAY, item.tone)
        assertFalse(item.needsGuide)
        assertEquals("这个浏览器不支持自检，请直接打开网页试一次", selfCheckItemSummary(item))
    }

    @Test
    fun buildItems_hidesAndroidResolverPseudoBrowser() {
        val resolverSpec = BrowserAutofillBrowser(
            packageName = "android",
            label = "Android 系统",
            providerAuthority = null,
            guideComponent = null,
            thirdPartyOptionLabel = null,
        )
        val items = buildSelfCheckItems(
            results = listOf(
                result(resolverSpec, BrowserBindingState.CannotCheck),
                result(chromeSpec, BrowserBindingState.CannotCheck),
            ),
            tierOf = { BrowserTier.TRUSTED },
        )
        assertEquals(listOf("com.android.chrome"), items.map { it.packageName })
        assertFalse(items.any { it.packageName == "android" })
    }

    @Test
    fun tier2Untrusted_hasTrustActionAndV4Wording() {
        val items = buildSelfCheckItems(
            results = listOf(result(unknownSpec, BrowserBindingState.Connected)),
            tierOf = { BrowserTier.UNTRUSTED },
        )
        val item = items.single()
        assertEquals(SelfCheckTone.YELLOW, item.tone)
        assertEquals("能匹配，需手选", selfCheckItemStatus(item))
        assertEquals("能匹配，需手选", selfCheckItemSummary(item))
        assertEquals("这个浏览器无法确认安全，填充时需要你自己确认。", selfCheckItemDetail(item))
        assertTrue(item.canTrust)
        assertFalse(item.canRevokeTrust)
    }

    @Test
    fun trustedTier2_isGreenWithRevokeOnly() {
        val items = buildSelfCheckItems(
            results = listOf(result(unknownSpec, BrowserBindingState.Connected)),
            tierOf = { BrowserTier.TRUSTED },
            trustOf = { BrowserTrustState.TRUSTED },
        )
        val item = items.single()
        assertEquals(SelfCheckTone.GREEN, item.tone)
        assertEquals("可以自动填充", selfCheckItemStatus(item))
        assertEquals("已由你信任 · 可撤销", selfCheckItemSummary(item))
        assertFalse(item.canTrust)
        assertTrue(item.canRevokeTrust)
    }

    @Test
    fun signatureMismatch_needsReconfirmAndCanRetrust() {
        val items = buildSelfCheckItems(
            results = listOf(result(unknownSpec, BrowserBindingState.Connected)),
            tierOf = { BrowserTier.UNTRUSTED },
            trustOf = { BrowserTrustState.SIGNATURE_MISMATCH },
        )
        val item = items.single()
        assertEquals(SelfCheckTone.YELLOW, item.tone)
        assertEquals("需要重新确认", selfCheckItemStatus(item))
        assertEquals("浏览器已更新或重装，为安全起见需要重新信任。", selfCheckItemSummary(item))
        assertTrue(item.canTrust)
        assertFalse(item.canRevokeTrust)
    }

    @Test
    fun systemNotBound_hasNoTrustEntry() {
        val items = buildSelfCheckItems(
            results = listOf(result(unknownSpec, BrowserBindingState.SystemNotBound("com.other"))),
            tierOf = { BrowserTier.UNTRUSTED },
        )
        assertFalse(items.single().canTrust)
    }

    @Test
    fun signatureMismatch_sortsFirst() {
        val items = buildSelfCheckItems(
            results = listOf(
                result(edgeSpec, BrowserBindingState.Connected),
                result(unknownSpec, BrowserBindingState.Connected),
            ),
            tierOf = { BrowserTier.UNTRUSTED },
            trustOf = { pkg ->
                if (pkg == unknownSpec.packageName) BrowserTrustState.SIGNATURE_MISMATCH
                else BrowserTrustState.NOT_TRUSTED
            },
        )
        assertEquals(unknownSpec.packageName, items.first().packageName)
    }

    @Test
    fun emptyStateCopyMatchesV4() {
        assertEquals("暂时没检测到可用的浏览器", SELF_CHECK_EMPTY_TITLE)
        assertEquals(
            "点右上角「重新检测」再试一次；如果一直为空，看看是不是刚装完系统还没完成初始化。",
            SELF_CHECK_EMPTY_DESC,
        )
    }
}
