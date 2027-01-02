package com.passvault.app.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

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

    /** RFC 4918 风格的 PROPFIND 应答：getetag / getlastmodified 在 multistatus 响应体里，响应头不带 */
    private fun multiStatus(etag: String? = "\"v1\"", lastModified: String? = "Sun, 06 Nov 1994 08:49:37 GMT"): MockResponse {
        val props = (etag?.let { "<D:getetag>$it</D:getetag>" } ?: "") +
            (lastModified?.let { "<D:getlastmodified>$it</D:getlastmodified>" } ?: "")
        return MockResponse().setResponseCode(207).setBody(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<D:multistatus xmlns:D=\"DAV:\"><D:response><D:href>/dav/passvault.kdbx</D:href>" +
                "<D:propstat><D:prop>$props</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat>" +
                "</D:response></D:multistatus>",
        )
    }

    /** 常规 WebDAV：COPY / MOVE / PUT / DELETE 都支持，PROPFIND 回 multistatus（ETag 在响应体里），GET 回 get() */
    private fun recording(
        etag: String? = "\"v1\"",
        get: (RecordedRequest) -> MockResponse = stub,
        lastModified: String? = "Sun, 06 Nov 1994 08:49:37 GMT",
    ): Recording = Recording { request ->
        when (request.method) {
            "MKCOL", "COPY", "MOVE", "PUT" -> MockResponse().setResponseCode(201)
            "PROPFIND" -> multiStatus(etag, lastModified)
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
        // 新建前会 PROPFIND 探测，此时文件还不存在
        val base = recording(get = truncated)
        val d = Recording { request ->
            if (request.method == "PROPFIND") MockResponse().setResponseCode(404) else base.dispatch(request)
        }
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
    fun `a write that lands during the upload is not overwritten`() {
        // 标准 WebDAV 的 ETag 只在 PROPFIND 的 multistatus 响应体里，响应头没有；
        // 另一台设备在「下载之后、MOVE 之前」写了远端，这次上传必须放弃
        var remote = "\"v1\""
        val d = Recording { request ->
            when (request.method) {
                "MKCOL", "COPY" -> MockResponse().setResponseCode(201)
                "PUT" -> { remote = "\"v2\""; MockResponse().setResponseCode(201) } // 临时文件传完的瞬间，别的设备写入
                "PROPFIND" -> multiStatus(etag = remote)
                "MOVE" -> { remote = "\"v3\""; MockResponse().setResponseCode(204) }
                "GET" -> stub(request).addHeader("ETag", remote)
                "DELETE" -> MockResponse().setResponseCode(204)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.dispatcher = d
        val got = client().getKdbx()!!
        assertEquals("\"v1\"", got.etag)
        try {
            client().putKdbx(byteArrayOf(1), ifMatch = got.etag)
            fail("expected 412")
        } catch (e: DavException) {
            assertEquals(412, e.code)
        }
        assertEquals("\"v2\"", remote) // 远端保持另一台设备写的内容
        assertTrue(d.seen.none { it.method == "MOVE" })
        val methods = d.seen.map { it.method }
        assertTrue(methods.indexOf("PROPFIND") < methods.indexOf("DELETE"))
    }

    @Test
    fun `multistatus is parsed regardless of namespace prefix or escaping`() {
        val expected = RemoteMeta("\"v1\"", "Sun, 06 Nov 1994 08:49:37 GMT")
        assertEquals(expected, parseMultiStatus(
            "<?xml version=\"1.0\"?><D:multistatus xmlns:D=\"DAV:\"><D:response><D:href>/dav/passvault.kdbx</D:href>" +
                "<D:propstat><D:prop><D:getetag>\"v1\"</D:getetag>" +
                "<D:getlastmodified>Sun, 06 Nov 1994 08:49:37 GMT</D:getlastmodified></D:prop>" +
                "<D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response></D:multistatus>",
        ))
        // 默认命名空间 + 实体转义
        assertEquals(expected, parseMultiStatus(
            "<?xml version=\"1.0\"?><multistatus xmlns=\"DAV:\"><response><propstat><prop>" +
                "<getetag>&quot;v1&quot;</getetag>" +
                "<getlastmodified>Sun, 06 Nov 1994 08:49:37 GMT</getlastmodified>" +
                "</prop><status>HTTP/1.1 200 OK</status></propstat></response></multistatus>",
        ))
        // 小写前缀
        assertEquals(expected, parseMultiStatus(
            "<?xml version=\"1.0\"?><d:multistatus xmlns:d=\"DAV:\"><d:response><d:propstat><d:prop>" +
                "<d:getetag>\"v1\"</d:getetag>" +
                "<d:getlastmodified>Sun, 06 Nov 1994 08:49:37 GMT</d:getlastmodified>" +
                "</d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response></d:multistatus>",
        ))
        // Nextcloud / sabre/dav 风格：带换行缩进、多个命名空间、一堆别的属性，ETag 用实体转义
        assertEquals(expected, parseMultiStatus(
                """<?xml version="1.0"?>
<d:multistatus xmlns:d="DAV:" xmlns:s="http://sabredav.org/ns" xmlns:oc="http://owncloud.org/ns">
 <d:response>
  <d:href>/remote.php/dav/files/alice/%E5%AF%86%E7%A0%81%20%E5%BA%93/passvault.kdbx</d:href>
  <d:propstat>
   <d:prop>
    <d:getlastmodified>Sun, 06 Nov 1994 08:49:37 GMT</d:getlastmodified>
    <d:getcontentlength>1901</d:getcontentlength>
    <d:resourcetype/>
    <d:quota-used-bytes>1901</d:quota-used-bytes>
    <d:getetag>&quot;v1&quot;</d:getetag>
    <oc:fileid>123</oc:fileid>
   </d:prop>
   <d:status>HTTP/1.1 200 OK</d:status>
  </d:propstat>
 </d:response>
</d:multistatus>""",
        ))
    }

    @Test
    fun `missing properties come back as null`() {
        // 服务器不支持的属性会单列一个 404 的 propstat，不能当成取到了值
        assertEquals(RemoteMeta(null, null), parseMultiStatus(
            "<?xml version=\"1.0\"?><D:multistatus xmlns:D=\"DAV:\"><D:response>" +
                "<D:propstat><D:prop/><D:status>HTTP/1.1 200 OK</D:status></D:propstat>" +
                "<D:propstat><D:prop><D:getetag/><D:getlastmodified/></D:prop>" +
                "<D:status>HTTP/1.1 404 Not Found</D:status></D:propstat></D:response></D:multistatus>",
        ))
    }

    /** 直接构造一个 PROPFIND 应答，用来单测响应体的解析（不起服务器） */
    private fun propfindResponse(
        body: String,
        url: String = "http://localhost/dav/passvault.kdbx",
        headers: Map<String, String> = emptyMap(),
    ): Response = Response.Builder()
        .request(Request.Builder().url(url).build())
        .protocol(Protocol.HTTP_1_1)
        .code(207)
        .message("Multi-Status")
        .body(body.toResponseBody("application/xml".toMediaType()))
        .apply { headers.forEach { (k, v) -> header(k, v) } }
        .build()

    private fun listed(href: String, etag: String) =
        "<D:response><D:href>$href</D:href><D:propstat><D:prop><D:getetag>$etag</D:getetag></D:prop>" +
            "<D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>"

    @Test
    fun `a directory listing is narrowed to the requested file by href`() {
        // 个别服务器不看 Depth:0，把整个目录都列出来：必须认出请求的那个文件，别的资源的 ETag 不能用
        val body = "<?xml version=\"1.0\"?><D:multistatus xmlns:D=\"DAV:\">" +
            listed("/dav/", "\"dir\"") +
            listed("/dav/other.kdbx", "\"other\"") +
            // href 可能是绝对地址，编码方式也可能和请求不一样
            listed("http://localhost:8080/dav/%70assvault.kdbx", "\"v1\"") +
            "</D:multistatus>"
        assertEquals(RemoteMeta("\"v1\"", null), remoteMetaOf(propfindResponse(body)))
    }

    @Test
    fun `a listing without the requested file yields no metadata`() {
        val body = "<?xml version=\"1.0\"?><D:multistatus xmlns:D=\"DAV:\">" +
            listed("/dav/", "\"dir\"") + listed("/dav/other.kdbx", "\"other\"") + "</D:multistatus>"
        // 认不出来就不校验，绝不拿别人的 ETag 去比；响应头里有再用响应头
        assertEquals(RemoteMeta(null, null), remoteMetaOf(propfindResponse(body)))
        assertEquals(RemoteMeta("\"h\"", null), remoteMetaOf(propfindResponse(body, headers = mapOf("ETag" to "\"h\""))))
    }

    @Test
    fun `an oversized propfind body is not parsed`() {
        // 超过读取上限的响应体被截断（注释都没闭合），XML 解析失败，按没取到值处理
        val body = "<?xml version=\"1.0\"?><!--" + "a".repeat(300 * 1024) + "-->" +
            "<D:multistatus xmlns:D=\"DAV:\">" + listed("/dav/passvault.kdbx", "\"v2\"") + "</D:multistatus>"
        assertEquals(RemoteMeta(null, null), remoteMetaOf(propfindResponse(body)))
        assertEquals(RemoteMeta("\"h\"", null), remoteMetaOf(propfindResponse(body, headers = mapOf("ETag" to "\"h\""))))
    }

    @Test
    fun `doctype in a propfind response is rejected`() {
        // 响应体来自网盘，按不可信输入处理
        val parsed = runCatching {
            parseMultiStatus(
                "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e \"x\">]>" +
                    "<D:multistatus xmlns:D=\"DAV:\"><D:response/></D:multistatus>",
            )
        }
        assertTrue(parsed.isFailure)
    }

    @Test
    fun `weak etag in the propfind body falls back to a conditional put`() {
        // 下载时拿到的强 ETag "v1"，上传前 PROPFIND 只回弱 ETag：拿不到可比较的强 ETag，
        // 不能无条件 MOVE，改走带 If-Match 的直接 PUT，由服务器原子判定
        val d = recording(etag = "W/\"v2\"")
        server.dispatcher = d
        client().putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")
        val direct = d.seen.single { it.method == "PUT" && it.path == "/dav/passvault.kdbx" }
        assertEquals("\"v1\"", direct.getHeader("If-Match"))
        assertTrue(d.seen.none { it.method == "MOVE" })
    }

    @Test
    fun `etag response header is the fallback when the body has none`() {
        val d = Recording { request ->
            when (request.method) {
                "MKCOL", "COPY", "MOVE", "PUT" -> MockResponse().setResponseCode(201)
                // 个别服务器把 ETag 放在响应头里
                "PROPFIND" -> MockResponse().setResponseCode(207).addHeader("ETag", "\"v2\"")
                "DELETE" -> MockResponse().setResponseCode(204)
                "GET" -> stub(request)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.dispatcher = d
        try {
            client().putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")
            fail("expected 412")
        } catch (e: DavException) {
            assertEquals(412, e.code)
        }
        assertTrue(d.seen.none { it.method == "MOVE" })
    }

    @Test
    fun `last-modified mismatch surfaces 412 when there is no etag`() {
        val d = recording(etag = null, lastModified = "Mon, 07 Nov 1994 08:49:37 GMT")
        server.dispatcher = d
        try {
            client().putKdbx(byteArrayOf(1), ifUnmodifiedSince = "Sun, 06 Nov 1994 08:49:37 GMT")
            fail("expected 412")
        } catch (e: DavException) {
            assertEquals(412, e.code)
        }
        assertTrue(d.seen.none { it.method == "MOVE" })
    }

    @Test
    fun `unparseable propfind body falls back to a conditional put`() {
        // PROPFIND 被网关劫持回 HTML / 截断时拿不到 ETag：下载时明明有校验值，
        // 现在读不到就不能无条件 MOVE，改走带 If-Match 的直接 PUT，不能把其他设备的写入盖掉
        val d = Recording { request ->
            when (request.method) {
                "MKCOL", "COPY", "MOVE", "PUT" -> MockResponse().setResponseCode(201)
                "PROPFIND" -> MockResponse().setResponseCode(207).setBody("not xml")
                "GET" -> stub(request)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.dispatcher = d
        client().putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")
        val direct = d.seen.single { it.method == "PUT" && it.path == "/dav/passvault.kdbx" }
        assertEquals("\"v1\"", direct.getHeader("If-Match"))
        assertTrue(d.seen.none { it.method == "MOVE" })
    }

    @Test
    fun `without any downloaded validators the plain move is still allowed`() {
        // 123 云盘这类 GET 跳 CDN 的服务器下载时就没有 ETag / Last-Modified：
        // 上传前读不读得到元数据都无所谓（本来就没承诺过），按内容复核路径照常走
        val d = Recording { request ->
            when (request.method) {
                "MKCOL", "COPY", "MOVE", "PUT" -> MockResponse().setResponseCode(201)
                "PROPFIND" -> MockResponse().setResponseCode(207).setBody("not xml")
                "GET" -> stub(request)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.dispatcher = d
        client().putKdbx(byteArrayOf(1))
        assertTrue(d.seen.any { it.method == "MOVE" })
    }

    @Test
    fun `create uses if-none-match`() {
        // 新建前先 PROPFIND 确认文件不存在
        val base = recording()
        val d = Recording { request ->
            if (request.method == "PROPFIND") MockResponse().setResponseCode(404) else base.dispatch(request)
        }
        server.dispatcher = d
        client().putKdbx(byteArrayOf(1), createOnly = true)
        val put = d.seen.single { it.method == "PUT" }
        assertEquals("/dav/passvault.kdbx", put.path)
        assertEquals("*", put.getHeader("If-None-Match"))
        assertNull(put.getHeader("If-Match"))
        val methods = d.seen.map { it.method }
        assertTrue(methods.indexOf("PROPFIND") < methods.indexOf("PUT"))
    }

    @Test
    fun `create refuses to overwrite when the remote file already exists`() {
        // 坚果云会忽略 If-None-Match: * 并静默覆盖，必须先探测到已有文件就停手
        val d = recording() // PROPFIND 207 表示文件存在
        server.dispatcher = d
        try {
            client().putKdbx(byteArrayOf(1), createOnly = true)
            fail("expected 412")
        } catch (e: DavException) {
            assertEquals(412, e.code)
        }
        assertTrue(d.seen.none { it.method == "PUT" })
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

    @Test
    fun `move failing with 500 falls back to a direct put`() {
        // 123 云盘这类网盘对 MOVE 回 500 而不是 405：按状态码判断会永远上传不上去
        val d = Recording { request ->
            when (request.method) {
                "MKCOL", "COPY", "PUT" -> MockResponse().setResponseCode(201)
                "PROPFIND" -> multiStatus()
                "MOVE" -> MockResponse().setResponseCode(500).setBody("server error")
                "DELETE" -> MockResponse().setResponseCode(204)
                "GET" -> stub(request)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.dispatcher = d
        client().putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")

        val direct = d.seen.filter { it.method == "PUT" }.single { it.path == "/dav/passvault.kdbx" }
        assertEquals("\"v1\"", direct.getHeader("If-Match"))
        assertTrue(d.seen.any { it.method == "DELETE" }) // 临时文件清理掉
        assertTrue(d.seen.last().method == "GET") // 回读校验照常执行
    }

    @Test
    fun `move failing with 500 and a concurrent write surfaces 412`() {
        val d = Recording { request ->
            when (request.method) {
                "MKCOL", "COPY" -> MockResponse().setResponseCode(201)
                "PUT" -> if (request.path == "/dav/passvault.kdbx") MockResponse().setResponseCode(412)
                         else MockResponse().setResponseCode(201)
                "PROPFIND" -> multiStatus()
                "MOVE" -> MockResponse().setResponseCode(500)
                "DELETE" -> MockResponse().setResponseCode(204)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.dispatcher = d
        try {
            client().putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")
            fail("expected 412")
        } catch (e: DavException) {
            assertEquals(412, e.code)
        }
    }

    @Test
    fun `move failing for another reason still reports the upload error`() {
        // 403 之类的问题在回退 PUT 上同样会失败，报出来的是更准确的「上传失败：服务器拒绝访问」
        val d = Recording { request ->
            when (request.method) {
                "MKCOL", "COPY" -> MockResponse().setResponseCode(201)
                "PUT" -> if (request.path == "/dav/passvault.kdbx") MockResponse().setResponseCode(403)
                         else MockResponse().setResponseCode(201)
                "PROPFIND" -> multiStatus()
                "MOVE" -> MockResponse().setResponseCode(403)
                "DELETE" -> MockResponse().setResponseCode(204)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.dispatcher = d
        try {
            client().putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")
            fail("expected 403")
        } catch (e: DavException) {
            assertEquals(403, e.code)
            assertTrue(e.message.orEmpty().contains("上传"))
        }
    }

    /** 没有 ETag 也没有 Last-Modified 的服务器（123 云盘：GET 跳 CDN），PROPFIND 里什么都不给，MOVE 回 500 */
    private fun noValidator(get: (RecordedRequest) -> MockResponse): Recording = Recording { request ->
        when (request.method) {
            "MKCOL", "COPY", "PUT" -> MockResponse().setResponseCode(201)
            "PROPFIND" -> MockResponse().setResponseCode(207).setBody(
                "<?xml version=\"1.0\"?><D:multistatus xmlns:D=\"DAV:\"><D:response>" +
                    "<D:href>/dav/passvault.kdbx</D:href><D:propstat><D:prop/>" +
                    "<D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response></D:multistatus>",
            )
            "MOVE" -> MockResponse().setResponseCode(500)
            "DELETE" -> MockResponse().setResponseCode(204)
            "GET" -> get(request)
            else -> MockResponse().setResponseCode(404)
        }
    }

    @Test
    fun `sha256 of downloaded bytes`() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256Hex("abc".toByteArray()))
    }

    @Test
    fun `without a validator a write that lands during the upload surfaces 412`() {
        // 123 云盘的 GET 跳到 CDN，ETag / Last-Modified 都拿不到，条件头无从谈起：
        // 别的设备在「下载之后、替换之前」写了远端，只能靠按内容复核发现
        var remote = kdbxStub()
        val other = kdbxStub().also { it[50] = 7 }
        val d = noValidator { MockResponse().setResponseCode(200).setBody(Buffer().write(remote)) }
        server.dispatcher = d
        val got = client().getKdbx()!!
        assertNull(got.etag)
        assertNull(got.lastModified)

        // 临时文件传完的瞬间，另一台设备写入
        val swap = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "PUT") remote = other
                return d.dispatch(request)
            }
        }
        server.dispatcher = swap
        try {
            client().putKdbx(byteArrayOf(1), expectedSha256 = sha256Hex(got.bytes))
            fail("expected 412")
        } catch (e: DavException) {
            assertEquals(412, e.code)
        }
        // 正式文件没被覆盖：没有 MOVE，也没有直接 PUT；临时文件清掉
        assertTrue(d.seen.none { it.method == "MOVE" })
        assertTrue(d.seen.none { it.method == "PUT" && it.path == "/dav/passvault.kdbx" })
        assertTrue(d.seen.single { it.method == "DELETE" }.path.orEmpty().startsWith("/dav/passvault.kdbx.upload-"))
        val methods = d.seen.map { it.method }
        assertTrue(methods.indexOf("PUT") < methods.lastIndexOf("GET")) // 复核发生在临时文件传完之后
    }

    @Test
    fun `without a validator an unchanged file is replaced`() {
        val d = noValidator { MockResponse().setResponseCode(200).setBody(Buffer().write(kdbxStub())) }
        server.dispatcher = d
        client().putKdbx(byteArrayOf(1), expectedSha256 = sha256Hex(kdbxStub()))

        val direct = d.seen.single { it.method == "PUT" && it.path == "/dav/passvault.kdbx" }
        assertNull(direct.getHeader("If-Match"))
        assertNull(direct.getHeader("If-Unmodified-Since"))
        val methods = d.seen.map { it.method }
        assertTrue(methods.indexOf("PUT") < methods.indexOf("GET")) // 先复核再替换
    }

    @Test
    fun `without a validator a failed re-read does not block the upload`() {
        // 复核读不到（网络抖动、文件被删）时不比条件写入原子，但也别因此传不上去
        var gets = 0
        val d = noValidator {
            gets++
            if (gets == 1) MockResponse().setResponseCode(500) else stub(it)
        }
        server.dispatcher = d
        client().putKdbx(byteArrayOf(1), expectedSha256 = sha256Hex(kdbxStub()))
        assertTrue(d.seen.any { it.method == "PUT" && it.path == "/dav/passvault.kdbx" })
    }

    @Test
    fun `validators make the content re-read unnecessary`() {
        // 下载时有 Last-Modified，上传前 PROPFIND 也正常回它：可比对，MOVE 照常，无需内容复核
        val d = recording(etag = null, lastModified = "Sun, 06 Nov 1994 08:49:37 GMT")
        server.dispatcher = d
        client().putKdbx(byteArrayOf(1), ifUnmodifiedSince = "Sun, 06 Nov 1994 08:49:37 GMT", expectedSha256 = sha256Hex(kdbxStub()))
        // 只有上传后的回读，没有替换前的复核
        assertEquals(1, d.seen.count { it.method == "GET" })
    }

    @Test
    fun `a downloaded last-modified that propfind no longer reports falls back to a conditional put`() {
        // 下载时有 Last-Modified，上传前 PROPFIND 却什么都没回（劫持/网关行为）：
        // 校验不可比 → 放弃 MOVE，改走带 If-Unmodified-Since 的直接 PUT，不能盲替换
        val d = recording(etag = null, lastModified = null)
        server.dispatcher = d
        client().putKdbx(byteArrayOf(1), ifUnmodifiedSince = "Sun, 06 Nov 1994 08:49:37 GMT")
        val direct = d.seen.single { it.method == "PUT" && it.path == "/dav/passvault.kdbx" }
        assertEquals("Sun, 06 Nov 1994 08:49:37 GMT", direct.getHeader("If-Unmodified-Since"))
        assertTrue(d.seen.none { it.method == "MOVE" })
    }

    // ---- 坚果云（Nutstore）兼容：裸 ETag / 日期格式 / If-None-Match 被忽略 ----

    @Test
    fun `bare etag from the server is kept as-is and sent verbatim in if-match`() {
        // 坚果云的 ETag 是不带引号的裸值；带引号的 If-Match 会被它拒绝（412）
        val bare = "b7c2f0a1d9e84c6f8a3b5d7e"
        val d = Recording { request ->
            when (request.method) {
                "MKCOL", "COPY", "PUT" -> MockResponse().setResponseCode(201)
                "PROPFIND" -> multiStatus(etag = bare, lastModified = null)
                "MOVE" -> MockResponse().setResponseCode(500) // 走直接条件 PUT 的回退路径
                "DELETE" -> MockResponse().setResponseCode(204)
                "GET" -> stub(request).addHeader("ETag", bare)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.dispatcher = d
        val got = client().getKdbx()!!
        assertEquals(bare, got.etag)
        client().putKdbx(kdbxStub(), ifMatch = got.etag)

        val direct = d.seen.single { it.method == "PUT" && it.path == "/dav/passvault.kdbx" }
        assertEquals(bare, direct.getHeader("If-Match"))
        // 必须原样裸着发，不能加引号
        assertTrue(direct.getHeader("If-Match")!!.all { it != '"' })
    }

    @Test
    fun `bare etag in the propfind body is parsed as a strong validator`() {
        val bare = "b7c2f0a1d9e84c6f8a3b5d7e"
        assertEquals(
            RemoteMeta(bare, null),
            parseMultiStatus(
                "<?xml version=\"1.0\"?><D:multistatus xmlns:D=\"DAV:\"><D:response><D:href>/dav/passvault.kdbx</D:href>" +
                    "<D:propstat><D:prop><D:getetag>$bare</D:getetag></D:prop>" +
                    "<D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response></D:multistatus>",
            ),
        )
    }

    @Test
    fun `etag quoting differences compare equal`() {
        assertTrue(sameEtag("\"v1\"", "v1"))
        assertTrue(sameEtag("v1", "\"v1\""))
        assertFalse(sameEtag("\"v1\"", "\"v2\""))
        assertFalse(sameEtag("v1", "v2"))
    }

    @Test
    fun `last-modified dates in different formats at the same instant compare equal`() {
        assertTrue(sameHttpDate("Sun, 06 Nov 1994 08:49:37 GMT", "1994-11-06T08:49:37Z"))
        assertTrue(sameHttpDate("Sun, 06 Nov 1994 08:49:37 GMT", "Sun, 06 Nov 1994 08:49:37 GMT"))
        assertFalse(sameHttpDate("Sun, 06 Nov 1994 08:49:37 GMT", "Sun, 06 Nov 1994 08:49:38 GMT"))
    }

    @Test
    fun `wildcard is not accepted as an etag validator`() {
        assertNull(strongEtag("*"))
        assertNull(strongEtag("W/\"v1\""))
        assertEquals("v1", strongEtag("v1"))
    }

    @Test
    fun `unreadable propfind still re-checks remote content before the conditional put`() {
        // PROPFIND 读不到元数据时不能只靠 If-Match：不认 If-Match 的服务器会静默覆盖。
        // 替换前按内容复核，发现别的设备已写入（内容变了）就 412 放弃。
        val other = kdbxStub().also { it[50] = 7 }
        var gets = 0
        val d = Recording { request ->
            when (request.method) {
                "MKCOL", "COPY", "PUT" -> MockResponse().setResponseCode(201)
                "PROPFIND" -> MockResponse().setResponseCode(207).setBody("not xml")
                "DELETE" -> MockResponse().setResponseCode(204)
                "GET" -> {
                    gets++
                    if (gets == 1) stub(request).addHeader("ETag", "\"v1\"")
                    else MockResponse().setResponseCode(200).setBody(Buffer().write(other))
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.dispatcher = d
        val got = client().getKdbx()!!
        try {
            client().putKdbx(byteArrayOf(1), ifMatch = got.etag, expectedSha256 = sha256Hex(got.bytes))
            fail("expected 412")
        } catch (e: DavException) {
            assertEquals(412, e.code)
        }
        assertTrue(d.seen.none { it.method == "PUT" && it.path == "/dav/passvault.kdbx" })
        assertTrue(d.seen.none { it.method == "MOVE" })
    }

    @Test
    fun `without a downloaded etag the last-modified condition is kept even if propfind reports one`() {
        // 下载时没有 ETag 的服务器（GET 跳 CDN 等）：回退 PUT 只带下载时的 Last-Modified，
        // 不能因为 PROPFIND 恰好带了个 ETag 就改用 If-Match
        val lm = "Sun, 06 Nov 1994 08:49:37 GMT"
        val d = Recording { request ->
            when (request.method) {
                "MKCOL", "COPY", "PUT" -> MockResponse().setResponseCode(201)
                "PROPFIND" -> multiStatus(etag = "\"v9\"", lastModified = null)
                "DELETE" -> MockResponse().setResponseCode(204)
                "GET" -> stub(request).addHeader("Last-Modified", lm)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.dispatcher = d
        val got = client().getKdbx()!!
        assertNull(got.etag)
        assertEquals(lm, got.lastModified)
        client().putKdbx(kdbxStub(), ifUnmodifiedSince = got.lastModified, expectedSha256 = sha256Hex(got.bytes))
        val direct = d.seen.single { it.method == "PUT" && it.path == "/dav/passvault.kdbx" }
        assertEquals(lm, direct.getHeader("If-Unmodified-Since"))
        assertNull(direct.getHeader("If-Match"))
        assertTrue(d.seen.none { it.method == "MOVE" })
    }

    @Test
    fun `matching propfind etag is used verbatim in the conditional put fallback`() {
        // PROPFIND 拿得到 ETag（裸值）时直接条件 PUT 用它的原文；下载时 GET 头即使带引号也归一化比较
        val bare = "b7c2f0a1d9e84c6f8a3b5d7e"
        val d = Recording { request ->
            when (request.method) {
                "MKCOL", "COPY", "PUT" -> MockResponse().setResponseCode(201)
                "PROPFIND" -> multiStatus(etag = bare, lastModified = null)
                "MOVE" -> MockResponse().setResponseCode(500)
                "DELETE" -> MockResponse().setResponseCode(204)
                "GET" -> stub(request).addHeader("ETag", "\"$bare\"")
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.dispatcher = d
        val got = client().getKdbx()!!
        assertEquals("\"$bare\"", got.etag)
        client().putKdbx(kdbxStub(), ifMatch = got.etag)
        val direct = d.seen.single { it.method == "PUT" && it.path == "/dav/passvault.kdbx" }
        assertEquals(bare, direct.getHeader("If-Match"))
    }

    @Test
    fun `server 500 is retried once then surfaces friendly server error`() {
        val seen = java.util.concurrent.atomic.AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen.incrementAndGet()
                return MockResponse().setResponseCode(500)
            }
        }
        try {
            client().get()
            fail("500 应当抛出")
        } catch (e: DavException) {
            assertEquals(500, e.code)
            assertTrue(e.message.contains("服务器错误（500）"))
        }
        assertEquals("5xx 应重试一次（共 2 次请求）", 2, seen.get())
    }

    @Test
    fun `transient 503 succeeds on retry`() {
        val seen = java.util.concurrent.atomic.AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (seen.incrementAndGet() == 1) MockResponse().setResponseCode(503)
                else MockResponse().setResponseCode(200).setBody("recovered")
        }
        assertEquals("recovered", String(client().get()!!))
        assertEquals(2, seen.get())
    }

    @Test
    fun `storage full 507 surfaces friendly message without retry`() {
        val seen = java.util.concurrent.atomic.AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen.incrementAndGet()
                return MockResponse().setResponseCode(507)
            }
        }
        try {
            client().put(ByteArray(10))
            fail("507 应当抛出")
        } catch (e: DavException) {
            assertEquals(507, e.code)
            assertTrue(e.message.contains("网盘空间不足（507）"))
        }
        assertEquals("旧格式 PUT 不重试", 1, seen.get())
    }

    @Test
    fun `connection drop is retried once then succeeds`() {
        val seen = java.util.concurrent.atomic.AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (seen.incrementAndGet() == 1) MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST)
                else MockResponse().setResponseCode(200).setBody("ok")
        }
        assertEquals("ok", String(client().get()!!))
        assertEquals(2, seen.get())
    }

    @Test
    fun `persistent connection drop surfaces network error after retry`() {
        val seen = java.util.concurrent.atomic.AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen.incrementAndGet()
                return MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST)
            }
        }
        try {
            client().get()
            fail("持续断连应当抛出")
        } catch (e: Exception) {
            assertTrue("消息应含网络错误：${e.message}", (e.message ?: "").contains("网络错误"))
        }
        assertEquals(2, seen.get())
    }

    @Test
    fun `a connection drop on a non-retryable temporary put is not retried`() {
        val tmpPuts = java.util.concurrent.atomic.AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.method) {
                "MKCOL", "COPY", "MOVE" -> MockResponse().setResponseCode(201)
                "PROPFIND" -> multiStatus("\"v1\"")
                "PUT" -> if (request.path.orEmpty().contains(".upload-")) {
                    if (tmpPuts.incrementAndGet() == 1) {
                        MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST)
                    } else {
                        MockResponse().setResponseCode(201)
                    }
                } else {
                    MockResponse().setResponseCode(201)
                }
                "GET" -> stub(request)
                "DELETE" -> MockResponse().setResponseCode(204)
                else -> MockResponse().setResponseCode(404)
            }
        }
        try {
            client().putKdbx(kdbxStub(), ifMatch = "\"v1\"")
            fail("临时文件 PUT 连接中断应直接抛出，不重试（对齐扩展 retry=false）")
        } catch (e: Exception) {
            assertTrue("消息应含网络错误：${e.message}", (e.message ?: "").contains("网络错误"))
        }
        assertEquals("临时文件 PUT 连接中断不重试", 1, tmpPuts.get())
    }

    @Test
    fun `friendly error messages match shared vectors`() {
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/dav-error-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/dav-error-cases.json")
        val arr = Json.parseToJsonElement(raw).jsonArray
        assertTrue("dav-error 向量条数 ${arr.size}", arr.size >= 12)
        val c = client()
        for (entry in arr) {
            val obj = entry.jsonObject
            val code = obj.getValue("code").jsonPrimitive.int
            val action = obj.getValue("action").jsonPrimitive.content
            val expected = obj.getValue("message").jsonPrimitive.content
            assertEquals("friendly($code, $action)", expected, c.friendly(code, action))
        }
    }

    @Test
    fun uploadVerify_sharedVectorsMatchExtension() {
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/upload-verify-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/upload-verify-cases.json")
        val root = Json.parseToJsonElement(raw).jsonObject
        for (entry in root.getValue("cases").jsonArray) {
            val obj = entry.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            val hex = obj.getValue("hex").jsonPrimitive.content
            val expected = obj.getValue("expect").jsonPrimitive.content
            val bytes = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            val d = recording(get = { _ -> MockResponse().setResponseCode(200).setBody(Buffer().write(bytes)) })
            server.dispatcher = d
            var got = "pass"
            try {
                client().putKdbx(byteArrayOf(1), ifMatch = "\"v1\"")
            } catch (e: Exception) {
                got = if (e.message.orEmpty().contains("上传后校验失败")) "fail" else "error:" + e.message
            }
            assertEquals("upload-verify 共享 $name", expected, got)
        }
    }

}
