package com.passvault.app.data

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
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

    private fun kdbxStub(): ByteArray {
        val bytes = ByteArray(100)
        bytes[0] = 0x03
        bytes[1] = 0xD9.toByte()
        bytes[2] = 0xA2.toByte()
        bytes[3] = 0x9A.toByte()
        return bytes
    }

    private fun dispatcher(etag: String = "\"v1\""): Dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse = when (request.method) {
            "MKCOL" -> MockResponse().setResponseCode(201)
            "COPY" -> MockResponse().setResponseCode(201)
            "PUT" -> MockResponse().setResponseCode(201)
            "PROPFIND" -> MockResponse().setResponseCode(207).addHeader("ETag", etag)
            "MOVE" -> MockResponse().setResponseCode(201)
            "DELETE" -> MockResponse().setResponseCode(204)
            "GET" -> MockResponse().setResponseCode(200).setBody(okio.Buffer().write(kdbxStub()))
            else -> MockResponse().setResponseCode(404)
        }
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
    fun `put surfaces 412 when remote etag changed`() {
        server.dispatcher = dispatcher(etag = "\"v2\"")
        try {
            client.putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")
            fail("expected 412")
        } catch (e: DavException) {
            assertEquals(412, e.code)
        }
        // 更新路径：先备份、再传临时文件、再探测正式文件
        assertTrue(generateSequence { server.takeRequest() }.take(4).any { it.method == "PROPFIND" })
    }

    @Test
    fun `create uses if-none-match`() {
        server.dispatcher = dispatcher()
        client.putKdbx(byteArrayOf(1), createOnly = true)
        val put = generateSequence { server.takeRequest() }.take(4).first { it.method == "PUT" }
        assertEquals("*", put.getHeader("If-None-Match"))
        assertNull(put.getHeader("If-Match"))
    }
}
