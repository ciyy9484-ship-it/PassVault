package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlPolicyTest {

    @Test
    fun `https is accepted`() {
        assertNull(UrlPolicy.error("https://dav.example.com/passvault"))
    }

    @Test
    fun `public http is rejected`() {
        assertNotNull(UrlPolicy.error("http://dav.example.com"))
    }

    @Test
    fun `loopback http is allowed for local testing`() {
        assertNull(UrlPolicy.error("http://127.0.0.1:8080"))
        assertNull(UrlPolicy.error("http://localhost:8080"))
    }

    @Test
    fun `garbage is rejected`() {
        assertNotNull(UrlPolicy.error("not a url"))
    }

    @Test
    fun `blank url is rejected with a hint to fill it in`() {
        assertEquals("请填写服务器地址", UrlPolicy.error(""))
        assertEquals("请填写服务器地址", UrlPolicy.error("   "))
    }

    @Test
    fun `normalize trims trailing slash`() {
        assertEquals("https://dav.example.com", UrlPolicy.normalize(" https://dav.example.com/ "))
    }

    @Test
    fun `shared url vector matches extension validateServerUrl and normalize`() {
        // 共享向量（扩展 test/webdav.mjs 同读）：服务器地址校验与规范化空白口径两端一致
        val text = javaClass.classLoader!!.getResourceAsStream("interop/url-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource interop/url-cases.json")
        val cases = kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonArray
        assertTrue("cases=" + cases.size, cases.size >= 35)
        for (c in cases) {
            val o = c as kotlinx.serialization.json.JsonObject
            val name = (o["name"] as kotlinx.serialization.json.JsonPrimitive).content
            val raw = (o["raw"] as kotlinx.serialization.json.JsonPrimitive).content
            val errEl = o["error"]
            val expectedError = if (errEl is kotlinx.serialization.json.JsonNull) null
                else (errEl as kotlinx.serialization.json.JsonPrimitive).content
            assertEquals(name + " error", expectedError, UrlPolicy.error(raw))
            if (expectedError == null) {
                val normEl = o["normalize"]
                val expectedNorm = if (normEl is kotlinx.serialization.json.JsonNull) null
                    else (normEl as kotlinx.serialization.json.JsonPrimitive).content
                assertEquals(name + " normalize", expectedNorm, UrlPolicy.normalize(raw))
            }
        }
    }
}
