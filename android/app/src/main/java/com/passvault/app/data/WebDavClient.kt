package com.passvault.app.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

data class DavConfig(
    val url: String,
    val user: String,
    val pass: String,
    val dir: String,
)

/** WebDAV 错误：带 HTTP 状态码和给用户看的中文说明 */
class DavException(val code: Int, override val message: String) : Exception(message)

/** 远端 KDBX 内容 + 可用于 If-Match 的强 ETag / If-Unmodified-Since 的 Last-Modified（同源时才保留） */
data class DavFile(val bytes: ByteArray, val etag: String?, val lastModified: String? = null)

/** 内容的 SHA-256（十六进制）。没有 ETag 的服务器靠它做「替换前按内容复核」 */
internal fun sha256Hex(bytes: ByteArray): String =
    java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** 下载体积上限：恶意/异常服务器返回超大响应时不能直接 bytes() 读爆内存 */
private const val MAX_DOWNLOAD_BYTES = 100L * 1024 * 1024

private fun readLimitedBody(resp: Response, action: String): ByteArray? {
    val body = resp.body ?: return null
    val declared = body.contentLength()
    if (declared > MAX_DOWNLOAD_BYTES) {
        throw Exception("$action 失败：响应过大（${declared / 1024 / 1024}MB）")
    }
    val source = body.source()
    val out = okio.Buffer()
    var total = 0L
    while (true) {
        val read = source.read(out, 64 * 1024)
        if (read == -1L) break
        total += read
        if (total > MAX_DOWNLOAD_BYTES) throw Exception("$action 失败：响应超过 ${MAX_DOWNLOAD_BYTES / 1024 / 1024}MB 上限")
    }
    return out.readByteArray()
}

/** 远端文件的当前元数据：etag 是强 ETag，lastModified 是 HTTP-date 原文 */
internal data class RemoteMeta(val etag: String?, val lastModified: String?)

/**
 * 可用的强 ETag：标准的带引号 ETag，或部分 WebDAV 服务器（坚果云等）返回的裸 ETag（不带引号）。
 * 弱 ETag（W/）和格式不对的都当没有。
 * 返回值必须原样保留并在 If-Match 里原样发出：坚果云按原文比较，给裸值加上引号会被 412 拒绝。
 */
internal fun strongEtag(raw: String?): String? {
    val value = raw?.trim() ?: return null
    if (value.startsWith("W/", ignoreCase = true)) return null
    val quoted = value.length > 2 && value.startsWith("\"") && value.endsWith("\"") &&
        value.substring(1, value.length - 1).indexOf('"') < 0
    if (quoted) return value
    // 裸 ETag：不含空白、引号、逗号、反斜杠的可见 ASCII（例如坚果云的 22 位版本号）；通配符 * 不是版本
    val bare = value.length in 1..128 && value != "*" &&
        value.all { it.code in 0x21..0x7E && it != '"' && it != ',' && it != '\\' }
    return if (bare) value else null
}

/** 两个 ETag 是否同一个版本：只忽略「带引号 / 裸写」的写法差异（GET 头与 PROPFIND 可能不一致） */
internal fun sameEtag(a: String, b: String): Boolean {
    if (a.trim() == b.trim()) return true
    fun bare(v: String) = v.trim().removeSurrounding("\"")
    return bare(a) == bare(b)
}

/** 两个 HTTP 日期是否同一时刻；格式不同但时间相同不算变化，解析失败时退回字符串比较 */
internal fun sameHttpDate(a: String, b: String): Boolean {
    if (a.trim() == b.trim()) return true
    fun parse(v: String): java.time.Instant? {
        val s = v.trim()
        return runCatching { java.time.ZonedDateTime.parse(s, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant() }
            .getOrNull()
            ?: runCatching { java.time.OffsetDateTime.parse(s).toInstant() }.getOrNull()
            ?: runCatching { java.time.Instant.parse(s) }.getOrNull()
    }
    val ta = parse(a) ?: return false
    val tb = parse(b) ?: return false
    return ta.epochSecond == tb.epochSecond
}

/**
 * 从 PROPFIND 的 multistatus 响应体里取 getetag / getlastmodified。
 * RFC 4918 里这两个是 live 属性，放在响应体的 <prop> 里；207 响应本身没有 ETag / Last-Modified 头，
 * 只读响应头的话在标准 WebDAV 上永远拿不到值。前缀各家写法不一（D: / d: / 默认命名空间），所以只认本地名。
 *
 * Depth:0 正常只回一个 response。个别服务器不看 Depth、把整个目录都列出来，这时要按 href 认出请求的那个文件：
 * 拿别的资源的 ETag 去比会误判 412，同步一直失败。认不出来就当没取到值，宁可不校验也不乱校验。
 */
internal fun parseMultiStatus(body: String, requestUrl: HttpUrl? = null): RemoteMeta {
    val factory = DocumentBuilderFactory.newInstance()
    factory.isNamespaceAware = true
    // 响应来自网盘，按不可信输入处理：不展开实体、不加载外部 DTD
    factory.isExpandEntityReferences = false
    listOf(
        "http://apache.org/xml/features/disallow-doctype-decl",
        "http://xml.org/sax/features/external-general-entities",
        "http://xml.org/sax/features/external-parameter-entities",
    ).forEach { feature -> runCatching { factory.setFeature(feature, true) } }
    val doc = factory.newDocumentBuilder().parse(body.byteInputStream())

    fun List<Node>.elements(name: String): List<Element> = filterIsInstance<Element>()
        .filter { it.localName.equals(name, ignoreCase = true) }

    fun all(name: String): List<Element> {
        val nodes = doc.getElementsByTagName("*")
        return (0 until nodes.length).map { nodes.item(it) }.elements(name)
    }

    fun children(parent: Element, name: String): List<Element> {
        val nodes = parent.childNodes
        return (0 until nodes.length).map { nodes.item(it) }.elements(name)
    }

    /** href 可能是绝对地址也可能是路径；统一解析成请求地址再比路径段（已解码） */
    fun pathOf(href: String): List<String>? {
        if (href.isBlank() || requestUrl == null) return null
        return requestUrl.resolve(href.trim())?.pathSegments?.filter { it.isNotEmpty() }
    }

    val responses = all("response").map { response ->
        var etag: String? = null
        var lastModified: String? = null
        for (propstat in children(response, "propstat")) {
            // 属性没取到时服务器会回 404 的 propstat，只认 200
            if (children(propstat, "status").none { it.textContent.orEmpty().contains(" 200") }) continue
            val prop = children(propstat, "prop").firstOrNull() ?: continue
            if (etag == null) etag = children(prop, "getetag").firstOrNull()?.textContent?.trim()
            if (lastModified == null) lastModified = children(prop, "getlastmodified").firstOrNull()?.textContent?.trim()
        }
        Triple(pathOf(children(response, "href").firstOrNull()?.textContent.orEmpty()), etag, lastModified)
    }
    val requestPath = requestUrl?.pathSegments?.filter { it.isNotEmpty() }
    val pick = when {
        responses.isEmpty() -> null
        responses.size == 1 -> responses[0]
        else -> responses.firstOrNull { (hrefPath, _, _) -> hrefPath != null && hrefPath == requestPath }
    }
    return RemoteMeta(pick?.second?.takeIf { it.isNotEmpty() }, pick?.third?.takeIf { it.isNotEmpty() })
}

/** Depth:0 的 multistatus 很小；服务器若不看 Depth 把整棵目录都回来，最多读这么多就停 */
private const val MAX_PROPFIND_BODY = 256 * 1024L

/** 从 PROPFIND 应答里取元数据：以 multistatus 响应体为准；个别服务器只放在响应头里，响应体取不到时再用响应头兜底 */
internal fun remoteMetaOf(resp: Response): RemoteMeta {
    val source = resp.body?.source()
    val body = if (source == null) "" else {
        // request 返回 false 表示响应体已经到末尾；截断的 XML 解析会失败，按没取到值处理
        val size = if (source.request(MAX_PROPFIND_BODY)) MAX_PROPFIND_BODY else source.buffer.size
        source.buffer.clone().readUtf8(size)
    }
    val fromBody = if (body.isBlank()) null else runCatching { parseMultiStatus(body, resp.request.url) }.getOrNull()
    return RemoteMeta(
        fromBody?.etag?.let(::strongEtag) ?: strongEtag(resp.header("ETag")),
        fromBody?.lastModified ?: resp.header("Last-Modified"),
    )
}

/**
 * WebDAV 客户端（OkHttp）。
 *
 * 上传策略：先 PUT 到临时文件，再 MOVE 覆盖正式文件（服务器不支持 MOVE 时回退为直接 PUT）。
 * 这样上传中断只会留下临时文件，不会把唯一的远端库截断。覆盖前尽力保留一份 .bak。
 */
class WebDavClient(private val cfg: DavConfig) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private fun base() = cfg.url.trimEnd('/')
    private fun dirUrl() = base() + "/" + cfg.dir.trim('/')
    private fun kdbxUrl() = dirUrl() + "/passvault.kdbx"
    private fun legacyUrl() = dirUrl() + "/vault.bin"
    private fun tmpUrl() = dirUrl() + "/passvault.kdbx.upload-" + UUID.randomUUID().toString().take(8)
    private fun backupUrl() = dirUrl() + "/passvault.kdbx.bak"

    private fun auth(): String? {
        if (cfg.user.isBlank() && cfg.pass.isBlank()) return null
        return okhttp3.Credentials.basic(cfg.user, cfg.pass, Charsets.UTF_8)
    }

    private fun req(
        url: String,
        method: String,
        body: RequestBody? = null,
        headers: List<Pair<String, String>> = emptyList(),
        withAuth: Boolean = true,
    ): Request {
        val b = Request.Builder()
            .url(url)
            .header("User-Agent", "PassVault/Android")
            .method(method, body)
        if (withAuth) auth()?.let { b.header("Authorization", it) }
        headers.forEach { (k, v) -> b.header(k, v) }
        return b.build()
    }

    private fun friendly(code: Int, action: String): String = when (code) {
        401 -> "$action 失败：账号或密码错误（401）"
        403 -> "$action 失败：服务器拒绝访问（403）"
        404 -> "$action 失败：文件或目录不存在（404）"
        409 -> "$action 失败：目录不存在（409）"
        412 -> "$action 失败：文件已被其他设备更新（412）"
        423 -> "$action 失败：文件被锁定（423）"
        507 -> "$action 失败：网盘空间不足（507）"
        in 500..599 -> "$action 失败：服务器错误（$code）"
        else -> "$action 失败：HTTP $code"
    }

    /** 日志里只保留路径，去掉 query、fragment 与 userinfo，避免凭据/签名写进日志 */
    private fun shortUrl(u: String): String {
        val path = u.toHttpUrlOrNull()?.encodedPath ?: return "/…"
        val clean = path.trimStart('/')
        return "/" + clean.take(80) + if (clean.length > 80) "…" else ""
    }

    /** 执行请求；网络异常或 5xx 重试一次，并记录耗时与状态码 */
    private fun execute(request: Request, action: String, retry: Boolean = true): Response {
        var lastError: Exception? = null
        repeat(2) { attempt ->
            val start = System.currentTimeMillis()
            try {
                val resp = client.newCall(request).execute()
                val cost = System.currentTimeMillis() - start
                AppLog.log("dav", "$action ${request.method} ${shortUrl(request.url.toString())} -> ${resp.code} (${cost}ms)")
                if (resp.code in 500..599 && attempt == 0 && retry) {
                    resp.close()
                    lastError = DavException(resp.code, friendly(resp.code, action))
                    return@repeat
                }
                return resp
            } catch (e: IOException) {
                val cost = System.currentTimeMillis() - start
                AppLog.log("dav", "$action ${request.method} ${shortUrl(request.url.toString())} 网络异常 (${cost}ms)", e)
                lastError = Exception("网络错误：${e.message ?: e.javaClass.simpleName}", e)
                if (attempt == 1) throw lastError
            }
        }
        throw lastError ?: Exception("$action 失败")
    }

    /** 返回远端文件字节；远端不存在返回 null */
    fun get(): ByteArray? {
        execute(req(legacyUrl(), "GET", headers = listOf("Accept" to "application/octet-stream")), "下载旧格式").use { resp ->
            return when {
                resp.code == 404 -> null
                resp.isSuccessful -> readLimitedBody(resp, "下载") ?: throw Exception("下载失败：响应为空")
                else -> throw DavException(resp.code, friendly(resp.code, "下载"))
            }
        }
    }

    fun put(bytes: ByteArray) {
        val body = bytes.toRequestBody("application/octet-stream".toMediaType())
        execute(req(legacyUrl(), "PUT", body), "上传旧格式", retry = false).use { resp ->
            if (!resp.isSuccessful) throw DavException(resp.code, friendly(resp.code, "上传"))
        }
    }

    /** 跟随 3xx 跳转（部分网盘 GET 会 302 到 CDN），最多 3 跳 */
    private fun follow(resp: Response, action: String): Response {
        var current = resp
        var hops = 0
        while (current.code in 300..399 && hops < 3) {
            val loc = current.header("Location")
            if (loc.isNullOrBlank()) break
            val from = current.request.url
            val nextUrl = from.resolve(loc)
            current.close()
            if (nextUrl == null) throw Exception("$action 失败：重定向地址无效")
            val sameOrigin = nextUrl.scheme == from.scheme && nextUrl.host == from.host && nextUrl.port == from.port
            val next = if (sameOrigin) {
                // 同源跳转（补斜杠、目录重写）需要保留 Authorization/Accept
                current.request.newBuilder().url(nextUrl).build()
            } else {
                // 跨源（如 302 到 CDN）必须剥离认证头
                Request.Builder()
                    .url(nextUrl)
                    .header("User-Agent", "PassVault/Android")
                    .get()
                    .build()
            }
            current = execute(next, "$action（跳转）")
            hops++
        }
        return current
    }

    /** 文件是否真的存在于服务器（用于区分「真没有」和「下载失败」） */
    private fun exists(): Boolean {
        return try {
            execute(req(kdbxUrl(), "PROPFIND", headers = listOf("Depth" to "0")), "探测").use { it.code == 207 || it.isSuccessful }
        } catch (e: Exception) {
            // 探测失败不当成“存在”：按不存在处理；真正新建前 putKdbx 还会再探测一次并带 If-None-Match 兜底
            AppLog.log("dav", "探测文件是否存在失败，按不存在处理", e)
            false
        }
    }

    /** KDBX 主格式：远端不存在返回 null；同源强 ETag / Last-Modified 一并带回用于条件写入 */
    fun getKdbx(): DavFile? {
        val target = kdbxUrl().toHttpUrl()
        val resp = follow(execute(req(kdbxUrl(), "GET", headers = listOf("Accept" to "application/octet-stream")), "下载"), "下载")
        resp.use {
            return when {
                it.code == 404 -> {
                    // 网盘可能把「文件存在但下载被拦截」也返回 404，先确认再决定
                    if (exists()) {
                        throw Exception("下载失败：文件存在但读取被拒绝（404），请稍后重试或检查网盘权限")
                    }
                    null
                }
                it.isSuccessful -> {
                    val bytes = readLimitedBody(it, "下载") ?: throw Exception("下载失败：响应为空")
                    // 302 跳到 CDN 后 ETag 属于别的源，不能拿去 If-Match
                    val finalUrl = it.request.url
                    val sameOrigin = finalUrl.scheme == target.scheme &&
                        finalUrl.host == target.host && finalUrl.port == target.port
                    val etag = if (sameOrigin) strongEtag(it.header("ETag")) else null
                    val lastModified = if (sameOrigin) it.header("Last-Modified") else null
                    DavFile(bytes, etag, lastModified)
                }
                else -> throw DavException(it.code, friendly(it.code, "下载"))
            }
        }
    }

    /** 读取正式文件的当前元数据；不存在返回 null，服务器不支持 PROPFIND 时返回 null */
    private fun metaOf(url: String): RemoteMeta? {
        return try {
            execute(req(url, "PROPFIND", headers = listOf("Depth" to "0")), "探测").use { resp ->
                when {
                    resp.code == 404 -> null
                    resp.code == 207 || resp.isSuccessful -> remoteMetaOf(resp)
                    else -> null
                }
            }
        } catch (e: Exception) {
            AppLog.log("dav", "读取文件元数据失败，跳过条件校验", e)
            null
        }
    }

    /**
     * COPY / MOVE 的 Destination 头必须是绝对 URI，且要和请求行用同一套编码：
     * 直接拼字符串的话，中文或带空格的目录名会以原始字符进请求头，OkHttp 直接拒绝。
     */
    private fun destination(url: String): String = url.toHttpUrl().toString()

    /** PUT 的一次性 body：避免 OkHttp 在连接层自动重发，造成假 412 */
    private fun oneShot(bytes: ByteArray, type: String): RequestBody =
        object : RequestBody() {
            override fun contentType() = type.toMediaType()
            override fun contentLength() = bytes.size.toLong()
            override fun writeTo(sink: okio.BufferedSink) {
                sink.write(bytes)
            }
            override fun isOneShot(): Boolean = true
        }

    /**
     * 上传 KDBX：临时文件 + MOVE 覆盖，成功后回读校验文件头。
     * - createOnly：远端必须不存在
     * - ifMatch / ifUnmodifiedSince：远端当前版本必须匹配，否则 412
     * - expectedSha256：两个条件头都没有时（123 云盘的 GET 跳 CDN，拿不到 ETag / Last-Modified），
     *   替换前把正式文件重新读一遍，内容必须还是下载时的 [DavFile.bytes]
     * MOVE 没成功（405/501 表示不支持，123 云盘这类直接回 500）时回退为直接条件 PUT。
     */
    fun putKdbx(
        bytes: ByteArray,
        ifMatch: String? = null,
        ifUnmodifiedSince: String? = null,
        createOnly: Boolean = false,
        expectedSha256: String? = null,
    ) {
        ensureDir()
        val type = "application/x-kdbx"
        // 新建：先探测一次再写。坚果云这类服务器会忽略 If-None-Match: * 并静默覆盖已有文件，
        // 光靠条件头不能防住「下载后、上传前」别的设备刚建好的文件。
        // 新建真的失败时删除这份可能不完整的新文件，下次同步会重建。
        if (createOnly) {
            if (metaOf(kdbxUrl()) != null) {
                throw DavException(412, "文件已被其他设备创建（412），本次未覆盖；请重新同步合并")
            }
            execute(
                req(kdbxUrl(), "PUT", oneShot(bytes, type), listOf("If-None-Match" to "*")),
                "上传",
                retry = false,
            ).use { resp ->
                if (resp.code == 412) throw DavException(412, "文件已被其他设备创建（412），本次未覆盖；请重新同步合并")
                if (!resp.isSuccessful) throw DavException(resp.code, friendly(resp.code, "上传"))
            }
            verifyUploaded {
                execute(req(kdbxUrl(), "DELETE"), "回滚新建文件", retry = false).use { it.isSuccessful }
            }
            return
        }
        // 先尽力留一份服务端备份（COPY 很快，不支持就算了）。
        // COPY 的请求 URI 是源文件，Destination 才是目标：把正式文件拷成 .bak，方向不能反。
        val backupMade = runCatching {
            execute(
                req(kdbxUrl(), "COPY", headers = listOf("Destination" to destination(backupUrl()), "Overwrite" to "T")),
                "备份",
                retry = false,
            ).use { it.isSuccessful }
        }.getOrDefault(false)
        if (!backupMade) AppLog.log("dav", "未能生成 .bak 备份，本次上传失败时无法回滚")

        val tmp = tmpUrl()
        try {
            execute(req(tmp, "PUT", oneShot(bytes, type)), "上传临时文件", retry = false).use { resp ->
                if (!resp.isSuccessful) throw DavException(resp.code, friendly(resp.code, "上传"))
            }

            // MOVE 前校验正式文件没被别人改过（缩小竞态窗口；MOVE 本身不带条件头）。
            // 校验必须 fail-safe：下载时拿到过校验值、现在却读不到或读到的不可比，
            // 绝不能无条件 MOVE 覆盖——改走带条件头的直接 PUT，让服务器原子判定；
            // 不匹配得 412 走重新合并。（元数据读不到不等于文件已变，不能一律判 412：
            // 个别网盘 PROPFIND 不稳，那样会让同步永远失败。）
            val meta = metaOf(kdbxUrl())
            val etagMismatch = ifMatch != null && meta?.etag != null && !sameEtag(meta.etag, ifMatch)
            val timeMismatch = ifMatch == null && ifUnmodifiedSince != null &&
                meta?.lastModified != null && !sameHttpDate(meta.lastModified, ifUnmodifiedSince)
            if (etagMismatch || timeMismatch) {
                AppLog.log("dav", "MOVE 前校验未通过：正式文件的 ${if (etagMismatch) "ETag" else "Last-Modified"} 已变，放弃本次替换")
                throw DavException(412, "文件已被其他设备更新（412），本次未覆盖；请重新同步合并")
            }
            // 下载时有哪些校验值、现在还拿不拿得到：拿不到就放弃 MOVE（见上）
            val hadValidators = ifMatch != null || ifUnmodifiedSince != null
            val canVerify = when {
                ifMatch != null -> meta?.etag != null
                ifUnmodifiedSince != null -> meta?.lastModified != null
                else -> false
            }
            val skipMove = hadValidators && !canVerify
            if (skipMove) {
                AppLog.log("dav", "上传前读不到正式文件的校验值（此前下载时有），跳过 MOVE，改走条件 PUT")
                // 服务器可能根本不认 If-Match：替换前按内容再复核一次，别把「下载之后、替换之前」别的设备的写入盖掉
                if (expectedSha256 != null) requireUnchangedContent(expectedSha256)
                putDirect(bytes, type, meta, ifMatch, ifUnmodifiedSince)
                runCatching { execute(req(tmp, "DELETE"), "清理临时文件").close() }
            } else {
                // 没有条件头可用的服务器，只能按内容复核正式文件。比不上条件写入原子，
                // 但把竞态窗口从「下载到替换」缩小到「复核到替换」；读不到时不拦着上传。
                if (ifMatch == null && ifUnmodifiedSince == null && expectedSha256 != null) {
                    requireUnchangedContent(expectedSha256)
                }

                val moved = execute(
                    req(tmp, "MOVE", headers = listOf("Destination" to destination(kdbxUrl()), "Overwrite" to "T")),
                    "替换正式文件",
                    retry = false,
                )
                val moveCode = moved.code
                moved.close()
                if (moveCode !in 200..299) {
                    // 不支持 MOVE 的服务器不止回 405/501：123 云盘直接回 500，按状态码判断会永远上传不上去。
                    // 一律回退为直接 PUT（仍带条件头）；MOVE 若其实已生效，条件头不匹配会得到 412，走重新合并，不会丢数据。
                    AppLog.log("dav", "MOVE 失败（$moveCode），回退为直接 PUT 覆盖正式文件")
                    putDirect(bytes, type, meta, ifMatch, ifUnmodifiedSince)
                    runCatching { execute(req(tmp, "DELETE"), "清理临时文件").close() }
                }
            }
            // 只恢复本次刚做的那份备份；没备份成功就不动远端，避免拿旧的 .bak 覆盖
            verifyUploaded {
                backupMade && execute(
                    req(backupUrl(), "COPY", headers = listOf("Destination" to destination(kdbxUrl()), "Overwrite" to "T")),
                    "恢复备份",
                    retry = false,
                ).use { it.isSuccessful }
            }
        } catch (e: Exception) {
            // 失败时清掉临时文件；正式文件保持原样
            runCatching { execute(req(tmp, "DELETE"), "清理临时文件", retry = false).close() }
            throw e
        }
    }

    /** 正式文件当前内容的摘要；下载失败（网络错误、文件被删）返回 null，由调用方决定怎么办 */
    private fun digestOf(url: String): String? = try {
        follow(execute(req(url, "GET", headers = listOf("Accept" to "application/octet-stream")), "复核"), "复核").use { resp ->
            if (!resp.isSuccessful) return@use null
            val source = resp.body?.source() ?: return@use null
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            source.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (e: Exception) {
        AppLog.log("dav", "替换前复核正式文件内容失败", e)
        null
    }

    /** 替换前按内容复核正式文件是否还是下载时的版本：变了抛 412，读不到时不拦着上传 */
    private fun requireUnchangedContent(expectedSha256: String) {
        val current = digestOf(kdbxUrl())
        when {
            current == null -> AppLog.log("dav", "替换前无法复核正式文件内容，继续上传")
            current != expectedSha256 -> {
                AppLog.log("dav", "替换前复核未通过：正式文件内容已变，放弃本次替换")
                throw DavException(412, "文件已被其他设备更新（412），本次未覆盖；请重新同步合并")
            }
        }
    }

    /**
     * 直接条件 PUT 覆盖正式文件（MOVE 不可用或上传前读不到元数据时）。
     * 有下载时的 ETag 就用它（若 PROPFIND 给了同一版本的不同写法，用服务器自己的原文——
     * 坚果云只认自己的裸 ETag 原样发回）；没有 ETag 才用 Last-Modified。
     * 没有下载时校验值的服务器（123 云盘这类）不会因为 PROPFIND 恰好带了 ETag 就多出条件头。
     */
    private fun putDirect(bytes: ByteArray, type: String, meta: RemoteMeta?, ifMatch: String?, ifUnmodifiedSince: String?) {
        val headers = buildList {
            val etag = if (ifMatch != null) (meta?.etag ?: ifMatch) else null
            if (etag != null) add("If-Match" to etag)
            else if (ifUnmodifiedSince != null) add("If-Unmodified-Since" to ifUnmodifiedSince)
        }
        execute(req(kdbxUrl(), "PUT", oneShot(bytes, type), headers), "上传", retry = false).use { resp ->
            if (resp.code == 412) throw DavException(412, "文件已被其他设备更新（412），本次未覆盖；请重新同步合并")
            if (!resp.isSuccessful) throw DavException(resp.code, friendly(resp.code, "上传"))
        }
    }

    /**
     * 上传后回读文件头，确认远端不是截断/空文件；失败时用 [rollback] 撤销这次上传。
     * rollback 返回 false 表示无法回滚（例如服务器不支持 COPY、没有备份可恢复）。
     */
    private fun verifyUploaded(rollback: () -> Boolean) {
        val ok = try {
            follow(execute(req(kdbxUrl(), "GET", headers = listOf("Accept" to "application/x-kdbx")), "校验上传"), "校验上传").use { resp ->
                if (!resp.isSuccessful) false else {
                    val bytes = readLimitedBody(resp, "校验上传") ?: return@use false
                    KdbxVault.isKdbx(bytes) && bytes.size > 64
                }
            }
        } catch (e: Exception) {
            AppLog.log("dav", "上传后校验失败", e)
            false
        }
        if (ok) return
        AppLog.log("dav", "上传校验失败，尝试回滚")
        val rolledBack = runCatching(rollback).getOrDefault(false)
        throw Exception(
            if (rolledBack) "上传后校验失败，已回滚到上传前的状态；请检查网盘状态后重试"
            else "上传后校验失败（远端文件可能不完整），且无法回滚；请手动检查 passvault.kdbx 与 .bak"
        )
    }

    /** 创建目录（支持多级 dir）；已存在等情况忽略。创建失败只记日志，由后续上传去报错 */
    fun mkcol() {
        ensureDir()
    }

    private fun ensureDir() {
        var acc = base()
        for (segment in cfg.dir.trim('/').split('/').filter { it.isNotBlank() }) {
            acc += "/" + segment
            try {
                execute(req(acc, "MKCOL"), "创建目录", retry = false).use { resp ->
                    when {
                        resp.code == 405 || resp.code == 301 || resp.code == 302 -> Unit // 已存在或已重定向
                        resp.code == 409 -> throw DavException(409, friendly(409, "创建目录"))
                        !resp.isSuccessful -> AppLog.log("dav", "创建目录 ${shortUrl(acc)} 返回 ${resp.code}")
                    }
                }
            } catch (e: Exception) {
                AppLog.log("dav", "创建目录失败（继续尝试上传）", e)
            }
        }
    }

    /** 测试连接：PROPFIND 目标目录（目录不存在 404 也视为服务器可达） */
    fun test() {
        execute(req(dirUrl(), "PROPFIND", headers = listOf("Depth" to "0")), "测试连接").use { resp ->
            when {
                resp.code == 207 || resp.isSuccessful -> return
                resp.code == 404 -> {
                    // 目录不存在也算服务器可达
                    AppLog.log("dav", "测试连接：目录不存在（404），视为可达")
                    return
                }
                else -> throw DavException(resp.code, friendly(resp.code, "测试连接"))
            }
        }
    }
}
