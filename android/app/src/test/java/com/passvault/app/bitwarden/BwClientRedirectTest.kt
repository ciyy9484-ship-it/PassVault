package com.passvault.app.bitwarden

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 登录请求体里有 masterPasswordHash：307/308 若被跟随，body 会原样重放到跳转目标域。
 * BwClient 必须禁用重定向（与 WebDavClient 一致）。
 */
class BwClientRedirectTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `prelogin does not follow a 307 redirect`() {
        server.enqueue(MockResponse().setResponseCode(307).addHeader("Location", "/elsewhere"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"kdf":0,"kdfIterations":100000}"""))

        val client = BwClient(server.url("/").toString())
        try {
            client.prelogin("test@example.com")
            throw IllegalStateException("307 不应被跟随")
        } catch (e: BwClient.BwApiException) {
            assertTrue(e.message!!.contains("307"))
        }
        assertEquals(1, server.requestCount)
        assertEquals("/identity/accounts/prelogin", server.takeRequest().path)
    }

    @Test
    fun `token request does not follow a redirect cross host`() {
        server.enqueue(MockResponse().setResponseCode(308).addHeader("Location", "https://evil.example/steal"))
        val client = BwClient(server.url("/").toString())
        try {
            client.tokenPassword("test@example.com", "hash", "device", null)
            throw IllegalStateException("308 不应被跟随")
        } catch (e: BwClient.BwApiException) {
            assertTrue(e.message!!.contains("308") || e.message!!.contains("不是 JSON"))
        }
        assertEquals(1, server.requestCount)
    }
}
