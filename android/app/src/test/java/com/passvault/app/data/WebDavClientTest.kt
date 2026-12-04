package com.passvault.app.data

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

class WebDavClientTest {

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

    private fun kdbxStub(): ByteArray {
        val bytes = ByteArray(100)
        bytes[0] = 0x03
        bytes[1] = 0xD9.toByte()
        bytes[2] = 0xA2.toByte()
        bytes[3] = 0x9A.toByte()
        return bytes
    }

    private val stub: (RecordedRequest) -> MockResponse = {
        MockResponse().setResponseCode(200).setBody(Buffer().write(kdbxStub()))
    }

    private val truncated: (RecordedRequest) -> MockResponse = {
        MockResponse().setResponseCode(200).setBody("truncated")
    }

    /** 记录请求的 Dispatcher：answer 决定每个请求的响应 */
    private class Recording(val answer: (RecordedRequest) -> MockResponse) : Dispatcher() {
        val seen = CopyOnWriteArrayList<RecordedRequest>()
        override fun dispatch(request: RecordedRequest): MockResponse {
            seen += request
            return answer(request)
        }
    }

    /** 常规 WebDAV：COPY / MOVE / PUT / DELETE 都支持，PROPFIND 回给定 ETag，GET 回 get() */
    private fun recording(
        etag: String = "\"v1\"",
        get: (RecordedRequest) -> MockResponse = stub,
    ): Recording = Recording { request ->
        when (request.method) {
            "MKCOL", "COPY", "MOVE", "PUT" -> MockResponse().setResponseCode(201)
            "PROPFIND" -> MockResponse().setResponseCode(207).addHeader("ETag", etag)
            "DELETE" -> MockResponse().setResponseCode(204)
            "GET" -> get(request)
            else -> MockResponse().setResponseCode(404)
        }
    }

    private fun client(dir: String = "dav") =
        WebDavClient(DavConfig(server.url("/").toString(), "", "", dir))

    @Test
    fun `returns strong etag with bytes`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("abc").addHeader("ETag", "\"v1\""))
        val file = client().getKdbx()!!
        assertEquals("abc", String(file.bytes))
        assertEquals("\"v1\"", file.etag)
    }

    @Test
    fun `weak etag is ignored`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("abc").addHeader("ETag", "W/\"v1\""))
        assertNull(client().getKdbx()!!.etag)
    }

    @Test
    fun `update backs up the live file to bak before replacing it`() {
        val d = recording()
        server.dispatcher = d
        client().putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")

        // 只有一次 COPY：请求 URI 是正式文件（源），Destination 是 .bak（目标）
        val copy = d.seen.single { it.method == "COPY" }
        assertEquals("/dav/passvault.kdbx", copy.path)
        assertEquals(server.url("/dav/passvault.kdbx.bak").toString(), copy.getHeader("Destination"))

        val methods = d.seen.map { it.method }
        assertTrue(methods.indexOf("COPY") < methods.indexOf("PUT"))
        val move = d.seen.single { it.method == "MOVE" }
        assertEquals(server.url("/dav/passvault.kdbx").toString(), move.getHeader("Destination"))
        assertTrue(move.getHeader("Overwrite") == "T")
    }

    @Test
    fun `non-ascii directory names are percent encoded in destination headers`() {
        val d = recording()
        server.dispatcher = d
        client("密码 库").putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")

        val expected = server.url("/密码 库/passvault.kdbx").toString()
        assertTrue(expected, expected.contains("%E5%AF%86%E7%A0%81"))
        val copy = d.seen.single { it.method == "COPY" }
        assertEquals(server.url("/密码 库/passvault.kdbx").encodedPath, copy.path)
        assertEquals(server.url("/密码 库/passvault.kdbx.bak").toString(), copy.getHeader("Destination"))
        assertEquals(expected, d.seen.single { it.method == "MOVE" }.getHeader("Destination"))
        // 请求头里只能有 ASCII：原始中文字符会被 OkHttp 的请求头校验直接拒绝
        assertTrue(copy.getHeader("Destination")!!.all { it.code in 32..126 })
    }

    @Test
    fun `failed read-back restores the backup taken before the upload`() {
        val d = recording(get = truncated)
        server.dispatcher = d
        try {
            client().putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")
            fail("expected verification failure")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty().contains("已回滚"))
        }
        // 先 正式文件 → .bak 备份，校验失败后 .bak → 正式文件 恢复
        val copies = d.seen.filter { it.method == "COPY" }
        assertEquals(listOf("/dav/passvault.kdbx", "/dav/passvault.kdbx.bak"), copies.map { it.path })
        assertEquals(server.url("/dav/passvault.kdbx").toString(), copies[1].getHeader("Destination"))
    }

    @Test
    fun `failed read-back without a backup does not touch the remote`() {
        val d = recording(get = truncated)
        var copies = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.method == "COPY") { copies++; MockResponse().setResponseCode(405) } else d.dispatch(request)
        }
        try {
            client().putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")
            fail("expected verification failure")
        } catch (e: Exception) {
            // 没有 .bak 可恢复时不能再去拿（可能很旧的）备份覆盖远端
            assertTrue(e.message.orEmpty().contains("无法回滚"))
        }
        assertEquals(1, copies)
    }

    @Test
    fun `failed read-back after create deletes the new file`() {
        val d = recording(get = truncated)
        server.dispatcher = d
        try {
            client().putKdbx(byteArrayOf(1), createOnly = true)
            fail("expected verification failure")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty().contains("已回滚"))
        }
        assertTrue(d.seen.none { it.method == "COPY" })
        assertEquals("/dav/passvault.kdbx", d.seen.single { it.method == "DELETE" }.path)
    }

    @Test
    fun `put surfaces 412 when remote etag changed`() {
        val d = recording(etag = "\"v2\"")
        server.dispatcher = d
        try {
            client().putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")
            fail("expected 412")
        } catch (e: DavException) {
            assertEquals(412, e.code)
        }
        // 更新路径：先备份、再传临时文件、再探测正式文件；放弃后清掉临时文件
        val methods = d.seen.map { it.method }
        assertTrue(methods.containsAll(listOf("COPY", "PUT", "PROPFIND", "DELETE")))
        assertTrue(methods.indexOf("PROPFIND") < methods.indexOf("DELETE"))
        assertTrue(d.seen.none { it.method == "MOVE" })
    }

    @Test
    fun `create uses if-none-match`() {
        val d = recording()
        server.dispatcher = d
        client().putKdbx(byteArrayOf(1), createOnly = true)
        val put = d.seen.single { it.method == "PUT" }
        assertEquals("/dav/passvault.kdbx", put.path)
        assertEquals("*", put.getHeader("If-None-Match"))
        assertNull(put.getHeader("If-Match"))
    }

    @Test
    fun `servers without move fall back to a conditional put`() {
        val d = recording()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.method == "MOVE") MockResponse().setResponseCode(501) else d.dispatch(request)
        }
        client().putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")

        val puts = d.seen.filter { it.method == "PUT" }
        assertEquals(2, puts.size)
        val direct = puts.single { it.path == "/dav/passvault.kdbx" }
        assertEquals("\"v1\"", direct.getHeader("If-Match"))
        assertNull(direct.getHeader("If-None-Match"))
        // 回退后临时文件要删掉
        assertEquals(1, d.seen.count { it.method == "DELETE" })
    }
}
