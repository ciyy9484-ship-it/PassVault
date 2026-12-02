package com.passvault.app.data

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class WebDavClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: WebDavClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = WebDavClient(DavConfig(server.url("/").toString(), "", "", "dav"))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `returns strong etag with bytes`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("abc").addHeader("ETag", "\"v1\""))
        val file = client.getKdbx()!!
        assertEquals("abc", String(file.bytes))
        assertEquals("\"v1\"", file.etag)
    }

    @Test
    fun `weak etag is ignored`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("abc").addHeader("ETag", "W/\"v1\""))
        assertNull(client.getKdbx()!!.etag)
    }

    @Test
    fun `put sends if-match and surfaces 412`() {
        server.enqueue(MockResponse().setResponseCode(412))
        try {
            client.putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")
            fail("expected 412")
        } catch (e: DavException) {
            assertEquals(412, e.code)
        }
        assertEquals("\"v1\"", server.takeRequest().getHeader("If-Match"))
    }

    @Test
    fun `create uses if-none-match`() {
        server.enqueue(MockResponse().setResponseCode(201))
        client.putKdbx(byteArrayOf(1), createOnly = true)
        val request = server.takeRequest()
        assertEquals("*", request.getHeader("If-None-Match"))
        assertTrue(request.getHeader("If-Match") == null)
    }
}
