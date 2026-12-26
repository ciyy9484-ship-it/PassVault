package com.passvault.app.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BrowserAutofillBindingTest {

    @Test
    fun parseState_mapsKnownValuesAndUnknown() {
        assertEquals(BrowserAutofillBindingStatus.ALLOWED, BrowserAutofillBinding.parseState(1))
        assertEquals(BrowserAutofillBindingStatus.BLOCKED, BrowserAutofillBinding.parseState(0))
        assertEquals(BrowserAutofillBindingStatus.UNKNOWN, BrowserAutofillBinding.parseState(null))
        assertEquals(BrowserAutofillBindingStatus.UNKNOWN, BrowserAutofillBinding.parseState(2))
    }

    @Test
    fun providerUriString_buildsCorrectUrisAndNullForMissingAuthority() {
        val edge = BrowserAutofillBinding.SUPPORTED_BROWSERS.first { it.packageName == "com.microsoft.emmx" }
        val brave = BrowserAutofillBinding.SUPPORTED_BROWSERS.first { it.packageName == "com.brave.browser" }
        val chrome = BrowserAutofillBinding.SUPPORTED_BROWSERS.first { it.packageName == "com.android.chrome" }

        assertEquals(
            "content://com.microsoft.emmx.AutofillThirdPartyModeContentProvider/autofill_third_party_mode",
            BrowserAutofillBinding.providerUriString(edge.providerAuthority),
        )
        assertEquals(
            "content://com.brave.browser.AutofillThirdPartyModeContentProvider/autofill_third_party_mode",
            BrowserAutofillBinding.providerUriString(brave.providerAuthority),
        )
        assertNull(BrowserAutofillBinding.providerUriString(chrome.providerAuthority))
    }

    @Test
    fun supportedBrowsers_includeEdgeWithGuideComponent() {
        val edge = BrowserAutofillBinding.SUPPORTED_BROWSERS.firstOrNull { it.packageName == "com.microsoft.emmx" }
        assertNotNull(edge)
        assertEquals("Edge", edge!!.label)
        assertNotNull(edge.guideComponent)
        assert(edge.providerAuthority == "com.microsoft.emmx.AutofillThirdPartyModeContentProvider")
        assert(BrowserAutofillBinding.SUPPORTED_BROWSERS.any { it.packageName == "com.brave.browser" })
        assert(BrowserAutofillBinding.SUPPORTED_BROWSERS.any { it.packageName == "com.android.chrome" })
    }
}
