package com.passvault.app.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class DavConfig(
    val url: String,
    val user: String,
    val pass: String,
    val dir: String,
)

/** 极简 WebDAV 客户端（OkHttp）：GET / PUT / MKCOL / PROPFIND，满足保险库同步所需 */
class WebDavClient(private val cfg: DavConfig) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun fileUrl() = cfg.url.trimEnd('/') + "/" + cfg.dir.trim('/') + "/vault.bin"
    private fun kdbxUrl() = cfg.url.trimEnd('/') + "/" + cfg.dir.trim('/') + "/passvault.kdbx"
    private fun dirUrl() = cfg.url.trimEnd('/') + "/" + cfg.dir.trim('/')

    private fun auth(): String? {
        if (cfg.user.isBlank() && cfg.pass.isBlank()) return null
        val cred = okhttp3.Credentials.basic(cfg.user, cfg.pass, Charsets.UTF_8)
        return cred
    }

    private fun req(url: String, method: String, body: okhttp3.RequestBody? = null, headers: List<Pair<String, String>> = emptyList()): Request {
        val b = Request.Builder().url(url).method(method, body)
        auth()?.let { b.header("Authorization", it) }
        headers.forEach { (k, v) -> b.header(k, v) }
        return b.build()
    }

    /** 返回远端文件字节；远端不存在返回 null */
    fun get(): ByteArray? {
        client.newCall(req(fileUrl(), "GET", headers = listOf("Accept" to "application/octet-stream"))).execute().use { resp ->
            when {
                resp.code == 404 -> return null
                resp.isSuccessful -> return resp.body?.bytes() ?: throw Exception("响应为空")
                else -> throw Exception("下载失败 HTTP ${resp.code}")
            }
        }
    }

    fun put(bytes: ByteArray) {
        val body = bytes.toRequestBody("application/octet-stream".toMediaType())
        client.newCall(req(fileUrl(), "PUT", body)).execute().use { resp ->
            if (!resp.isSuccessful) throw Exception("上传失败 HTTP ${resp.code}")
        }
    }

    /** KDBX 主格式：远端不存在返回 null */
    fun getKdbx(): ByteArray? {
        client.newCall(req(kdbxUrl(), "GET", headers = listOf("Accept" to "application/octet-stream"))).execute().use { resp ->
            when {
                resp.code == 404 -> return null
                resp.isSuccessful -> return resp.body?.bytes() ?: throw Exception("响应为空")
                else -> throw Exception("下载失败 HTTP ${resp.code}")
            }
        }
    }

    fun putKdbx(bytes: ByteArray) {
        val body = bytes.toRequestBody("application/x-kdbx".toMediaType())
        client.newCall(req(kdbxUrl(), "PUT", body)).execute().use { resp ->
            if (!resp.isSuccessful) throw Exception("上传失败 HTTP ${resp.code}")
        }
    }

    /** 创建目录；目录已存在等情况忽略错误 */
    fun mkcol() {
        try {
            client.newCall(req(dirUrl(), "MKCOL")).execute().use { }
        } catch (_: Exception) {
        }
    }

    /** 测试连接；成功返回，失败抛异常 */
    fun test() {
        client.newCall(req(fileUrl(), "PROPFIND", headers = listOf("Depth" to "0"))).execute().use { resp ->
            when {
                resp.code == 207 || resp.isSuccessful -> Unit
                resp.code == 401 -> throw Exception("WebDAV 账号或密码错误（HTTP 401）")
                resp.code == 404 -> Unit // 文件不存在但目录可达也算通（部分服务器如此返回）
                else -> throw Exception("连接失败 HTTP ${resp.code}，请检查地址是否为 WebDAV")
            }
        }
    }
}
