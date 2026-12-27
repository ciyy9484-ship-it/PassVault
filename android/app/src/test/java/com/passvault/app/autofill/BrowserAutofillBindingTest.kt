package com.passvault.app.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserAutofillBindingTest {

    private val self = "com.passvault.app"

    private fun edge(): BrowserAutofillBrowser =
        BrowserAutofillBinding.SUPPORTED_BROWSERS.first { it.packageName == "com.microsoft.emmx" }

    private fun brave(): BrowserAutofillBrowser =
        BrowserAutofillBinding.SUPPORTED_BROWSERS.first { it.packageName == "com.brave.browser" }

    @Test
    fun parseThirdPartyAllowed_mapsKnownValuesAndUnknown() {
        assertEquals(true, BrowserAutofillBinding.parseThirdPartyAllowed(1))
        assertEquals(false, BrowserAutofillBinding.parseThirdPartyAllowed(0))
        assertNull(BrowserAutofillBinding.parseThirdPartyAllowed(null))
        assertNull(BrowserAutofillBinding.parseThirdPartyAllowed(2))
    }

    @Test
    fun providerUriString_buildsCorrectUrisAndNullForMissingAuthority() {
        val chrome = BrowserAutofillBinding.SUPPORTED_BROWSERS.first { it.packageName == "com.android.chrome" }
        assertEquals(
            "content://com.microsoft.emmx.AutofillThirdPartyModeContentProvider/autofill_third_party_mode",
            BrowserAutofillBinding.providerUriString(edge().providerAuthority),
        )
        assertEquals(
            "content://com.brave.browser.AutofillThirdPartyModeContentProvider/autofill_third_party_mode",
            BrowserAutofillBinding.providerUriString(brave().providerAuthority),
        )
        assertNull(BrowserAutofillBinding.providerUriString(chrome.providerAuthority))
    }

    @Test
    fun supportedBrowsers_includeEdgeAndBraveWithoutLegacyOptionLabels() {
        // v4 起界面不再引导去浏览器设置里选旧版的第三方自动填充选项
        assertNull(edge().thirdPartyOptionLabel)
        assertNull(brave().thirdPartyOptionLabel)
        assertNotNull(edge().guideComponent)
        assertTrue(BrowserAutofillBinding.SUPPORTED_BROWSERS.any { it.packageName == "com.android.chrome" })
    }

    @Test
    fun evaluateBinding_coversAllStates() {
        // 1) 未安装
        assertEquals(
            BrowserBindingState.NotInstalled,
            BrowserAutofillBinding.evaluateBinding(false, 34, self, self, true),
        )
        // 2) SDK < 28
        assertEquals(
            BrowserBindingState.CannotCheck,
            BrowserAutofillBinding.evaluateBinding(true, 27, self, self, true),
        )
        // 3) 系统绑定不是自己
        assertEquals(
            BrowserBindingState.SystemNotBound("com.other.service"),
            BrowserAutofillBinding.evaluateBinding(true, 34, "com.other.service", self, true),
        )
        // 4) 浏览器 Provider 读不到
        assertEquals(
            BrowserBindingState.CannotCheck,
            BrowserAutofillBinding.evaluateBinding(true, 34, self, self, null),
        )
        // 5) 浏览器不允许第三方
        assertEquals(
            BrowserBindingState.BrowserNotUsingSystem,
            BrowserAutofillBinding.evaluateBinding(true, 34, self, self, false),
        )
        // 6) 已连接
        assertEquals(
            BrowserBindingState.Connected,
            BrowserAutofillBinding.evaluateBinding(true, 34, self, self, true),
        )
    }

    @Test
    fun evaluateBinding_notInstalledTakesPriorityOverSdkAndSystem() {
        assertEquals(
            BrowserBindingState.NotInstalled,
            BrowserAutofillBinding.evaluateBinding(
                installed = false,
                sdkInt = 26,
                systemPackage = "com.other.service",
                selfPackage = self,
                browserAllowsThirdParty = false,
            ),
        )
    }

    @Test
    fun evaluateBinding_systemMismatchTakesPriorityOverBrowserProvider() {
        // A != self 时即使 B 读不到或为 false，也必须报 SystemNotBound，避免误报浏览器问题
        assertEquals(
            BrowserBindingState.SystemNotBound(null),
            BrowserAutofillBinding.evaluateBinding(true, 34, null, self, null),
        )
        assertEquals(
            BrowserBindingState.SystemNotBound("com.other.service"),
            BrowserAutofillBinding.evaluateBinding(true, 34, "com.other.service", self, false),
        )
    }

    @Test
    fun guideIntentSpecs_ordersExplicitThenImplicitThenAppDetails() {
        val specs = BrowserAutofillBinding.guideIntentSpecs(edge())
        assertEquals(3, specs.size)

        val first = specs[0]
        assertEquals(GuideIntentKind.EXPLICIT_PREFERENCES, first.kind)
        assertEquals("com.microsoft.emmx", first.packageName)
        assertEquals("org.chromium.chrome.browser.AutofillOptionsLauncher", first.component)
        assertEquals("android.intent.action.APPLICATION_PREFERENCES", first.action)
        assertTrue(first.categories.contains("android.intent.category.DEFAULT"))

        val second = specs[1]
        assertEquals(GuideIntentKind.IMPLICIT_PREFERENCES, second.kind)
        assertEquals("com.microsoft.emmx", second.packageName)
        assertNull(second.component)
        assertTrue(second.categories.contains("android.intent.category.DEFAULT"))

        val third = specs[2]
        assertEquals(GuideIntentKind.APP_DETAILS, third.kind)
        assertEquals("android.settings.APPLICATION_DETAILS_SETTINGS", third.action)
    }

    @Test
    fun guideIntentSpecs_chromeSkipsExplicitComponent() {
        val chrome = BrowserAutofillBinding.SUPPORTED_BROWSERS.first { it.packageName == "com.android.chrome" }
        val specs = BrowserAutofillBinding.guideIntentSpecs(chrome)
        assertEquals(2, specs.size)
        assertEquals(GuideIntentKind.IMPLICIT_PREFERENCES, specs[0].kind)
        assertFalse(specs.any { it.kind == GuideIntentKind.EXPLICIT_PREFERENCES })
    }
}
