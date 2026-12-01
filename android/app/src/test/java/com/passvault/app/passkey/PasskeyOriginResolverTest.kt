package com.passvault.app.passkey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasskeyOriginResolverTest {

    @Test
    fun `请求 JSON 的 origin 优先级最高`() {
        val r = PasskeyOriginResolver.resolvePure(
            requestOrigin = "https://rp.example",
            browserOrigin = "https://browser.example",
            certBytes = byteArrayOf(1, 2, 3),
            rpIdFallback = "other.example",
        )
        assertEquals("https://rp.example", r.origin)
        assertEquals(PasskeyOriginResolver.Source.REQUEST_JSON, r.source)
    }

    @Test
    fun `特权浏览器 origin 优先于签名证书`() {
        val r = PasskeyOriginResolver.resolvePure(
            requestOrigin = null,
            browserOrigin = "https://browser.example",
            certBytes = byteArrayOf(1, 2, 3),
            rpIdFallback = "other.example",
        )
        assertEquals("https://browser.example", r.origin)
        assertEquals(PasskeyOriginResolver.Source.PRIVILEGED_BROWSER, r.source)
    }

    @Test
    fun `无请求 origin 时回退到 apk-key-hash`() {
        val cert = byteArrayOf(9, 8, 7)
        val r = PasskeyOriginResolver.resolvePure(null, null, cert, "example.com")
        assertEquals(PasskeyCrypto.originOf(cert), r.origin)
        assertEquals(PasskeyOriginResolver.Source.APK_SIGNATURE, r.source)
    }

    @Test
    fun `无签名证书时用 rpId 兜底`() {
        val r = PasskeyOriginResolver.resolvePure(null, null, null, "EXAMPLE.com.")
        assertEquals("https://example.com", r.origin)
        assertEquals(PasskeyOriginResolver.Source.RP_ID_FALLBACK, r.source)

        val empty = PasskeyOriginResolver.resolvePure(null, null, null, null)
        assertEquals("https://invalid.local", empty.origin)
    }

    @Test
    fun `rpId 归一化处理大小写 尾部点 与 IDN`() {
        assertEquals("example.com", PasskeyOriginResolver.normalizeRpId(" EXAMPLE.Com. "))
        val punycode = PasskeyOriginResolver.normalizeRpId("例子.测试")
        assertTrue(punycode!!.startsWith("xn--"))
        assertEquals(null, PasskeyOriginResolver.normalizeRpId("   "))
    }
}
