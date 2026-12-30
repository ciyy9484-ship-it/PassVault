package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
}
