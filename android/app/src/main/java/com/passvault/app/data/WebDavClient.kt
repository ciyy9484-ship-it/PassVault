package com.passvault.app.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

data class DavConfig(
    val url: String,
    val user: String,
    val pass: String,
    val dir: String,
)

/** WebDAV 错误：带 HTTP 状态码和给用户看的中文说明 */
class DavException(val code: Int, override val message: String) : Exception(message)

/** 远端 KDBX 内容 + 可用于 If-Match 的强 ETag（同源时才保留） */
data class DavFile(val bytes: ByteArray, val etag: String?)

/**
 * WebDAV 客户端（OkHttp）。
 * 参考 Keyguard 的网络层做法：统一 User-Agent、失败重试一次、错误带类型和可读信息、全流程记日志。
 */
class WebDavClient(private val cfg: DavConfig) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private fun base() = cfg.url.trimEnd('/')
    private fun dirUrl() = base() + "/" + cfg.dir.trim('/')
    private fun kdbxUrl() = dirUrl() + "/passvault.kdbx"
    private fun legacyUrl() = dirUrl() + "/vault.bin"

    private fun auth(): String? {
        if (cfg.user.isBlank() && cfg.pass.isBlank()) return null
        return okhttp3.Credentials.basic(cfg.user, cfg.pass, Charsets.UTF_8)
    }

    private fun req(
        url: String,
        method: String,
        body: okhttp3.RequestBody? = null,
        headers: List<Pair<String, String>> = emptyList(),
    ): Request {
        val b = Request.Builder()
            .url(url)
            .header("User-Agent", "PassVault/Android")
            .method(method, body)
        auth()?.let { b.header("Authorization", it) }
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

    /** 日志里只保留短路径，避免把签名 URL 整个写进去 */
    private fun shortUrl(u: String): String {
        // 去掉 query/fragment，避免把签名 URL 的 token 写进可复制的日志
        val clean = u.substringBefore('?').substringBefore('#')
        val path = clean.substringAfter("://", clean).substringAfter("/", "")
        return "/" + path.take(80) + if (path.length > 80) "…" else ""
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
                if (attempt == 1) throw lastError!!
            }
        }
        throw lastError ?: Exception("$action 失败")
    }

    /** 返回远端文件字节；远端不存在返回 null */
    fun get(): ByteArray? {
        execute(req(legacyUrl(), "GET", headers = listOf("Accept" to "application/octet-stream")), "下载旧格式").use { resp ->
            return when {
                resp.code == 404 -> null
                resp.isSuccessful -> resp.body?.bytes() ?: throw Exception("下载失败：响应为空")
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
            // 探测失败不当成“存在”：按不存在处理，后续 PUT 用 If-None-Match 兜底；
            // 文件真的存在时服务器会返回 412，也不会覆盖。
            AppLog.log("dav", "探测文件是否存在失败，按不存在处理", e)
            false
        }
    }

    /** KDBX 主格式：远端不存在返回 null；同源强 ETag 一并带回用于 If-Match */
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
                    val bytes = it.body?.bytes() ?: throw Exception("下载失败：响应为空")
                    // 302 跳到 CDN 后 ETag 属于别的源，不能拿去 If-Match
                    val finalUrl = it.request.url
                    val sameOrigin = finalUrl.scheme == target.scheme &&
                        finalUrl.host == target.host && finalUrl.port == target.port
                    val raw = it.header("ETag")
                    val etag = raw?.takeIf { value ->
                        sameOrigin && !value.startsWith("W/", ignoreCase = true) &&
                            Regex("^\"[^\"]+\"$").matches(value)
                    }
                    DavFile(bytes, etag)
                }
                else -> throw DavException(it.code, friendly(it.code, "下载"))
            }
        }
    }

    /**
     * 上传 KDBX。
     * - createOnly：新建时带 If-None-Match: *，防止覆盖别人刚建的文件
     * - ifMatch：更新时带 If-Match，别的设备改过就返回 412，不覆盖
     */
    fun putKdbx(bytes: ByteArray, ifMatch: String? = null, createOnly: Boolean = false) {
        val body = bytes.toRequestBody("application/x-kdbx".toMediaType())
        val headers = buildList {
            if (createOnly) add("If-None-Match" to "*")
            if (ifMatch != null) add("If-Match" to ifMatch)
        }
        execute(req(kdbxUrl(), "PUT", body, headers), "上传", retry = false).use { resp ->
            if (resp.code == 412) {
                throw DavException(412, "文件已被其他设备更新（412），本次未覆盖；请重新同步合并")
            }
            if (!resp.isSuccessful) throw DavException(resp.code, friendly(resp.code, "上传"))
        }
    }

    /** 创建目录；已存在等情况忽略 */
    fun mkcol() {
        try {
            execute(req(dirUrl(), "MKCOL"), "创建目录").use { }
        } catch (e: Exception) {
            AppLog.log("dav", "创建目录失败（忽略）", e)
        }
    }

    /** 测试连接：先 PROPFIND 目录，再探测文件 */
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