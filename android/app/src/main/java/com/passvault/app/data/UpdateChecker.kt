package com.passvault.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.TimeUnit

/** 一次更新检查的结果（GitHub Releases 上的最新正式版） */
data class UpdateInfo(
    /** 去掉前缀 v 的版本号，如 "1.10.1" */
    val version: String,
    /** 原始 tag，如 "v1.10.1" */
    val tagName: String,
    /** Release 页面地址 */
    val htmlUrl: String,
    /** PassVault-*.apk 资产的直链；本版没有 APK 时为 null */
    val apkUrl: String?,
    /** Release 正文（Markdown） */
    val notes: String,
    /** 发布时间（GitHub 的 ISO 8601 原文） */
    val publishedAt: String,
)

/**
 * 检查 GitHub 上的最新正式版。
 *
 * 用的是公开 API（未登录限 60 次/小时），所以只在用户手动点「检查更新」时调用，不做后台轮询。
 * 只认 releases/latest：草稿和预发布版不会出现在这里，避免把测试包推给普通用户。
 */
object UpdateChecker {

    private const val REPO = "ciyy9484-ship-it/PassVault"
    const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"

    /** Release 正文是普通 Markdown，正常几 KB；这个上限只防异常/恶意响应读爆内存 */
    private const val MAX_BODY_BYTES = 2L * 1024 * 1024
    private const val MAX_NOTES_CHARS = 20_000

    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        // 跟 WebDAV/Bitwarden 客户端保持一致：不让 30x 把请求带去别的域
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    /** 只在 IO 线程调用；失败时抛带中文说明的 Exception */
    fun fetchLatest(url: String = LATEST_URL): UpdateInfo {
        val request = Request.Builder()
            // GitHub API 要求带 User-Agent，否则直接 403
            .header("User-Agent", "PassVault-Android")
            .header("Accept", "application/vnd.github+json")
            .url(url)
            .get()
            .build()
        client.newCall(request).execute().use { resp ->
            if (resp.code == 404) throw Exception("还没有已发布的正式版本")
            if (resp.code == 403) throw Exception("GitHub API 访问受限（HTTP 403），请稍后再试")
            if (!resp.isSuccessful) throw Exception("GitHub 返回 HTTP ${resp.code}")
            return parseRelease(readLimited(resp))
        }
    }

    /** 解析 releases/latest 的 JSON；只有版本号缺失才算失败，其他字段缺了按空处理 */
    fun parseRelease(text: String): UpdateInfo {
        val root = json.parseToJsonElement(text).jsonObject
        val tag = root.str("tag_name")?.takeIf { it.isNotBlank() }
            ?: throw Exception("GitHub 响应缺少版本号")
        val version = normalizeVersion(tag)
        if (version.isEmpty()) throw Exception("无法识别版本号：$tag")

        val assets = runCatching { root["assets"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
        val apkUrl = assets.asSequence()
            .mapNotNull { it as? JsonObject }
            .firstOrNull { asset ->
                val name = asset.str("name").orEmpty()
                name.startsWith("PassVault-", ignoreCase = true) && name.endsWith(".apk", ignoreCase = true)
            }
            ?.str("browser_download_url")
            ?.takeIf { it.startsWith("https://", ignoreCase = true) }

        return UpdateInfo(
            version = version,
            tagName = tag,
            htmlUrl = root.str("html_url").orEmpty().takeIf { it.startsWith("https://", ignoreCase = true) }.orEmpty(),
            apkUrl = apkUrl,
            notes = root.str("body").orEmpty().take(MAX_NOTES_CHARS),
            publishedAt = root.str("published_at").orEmpty(),
        )
    }

    /** 比较两个版本号：a 比 b 新返回正数，相同返回 0，更旧返回负数。数字逐段比较，1.10 > 1.9 */
    fun compareVersions(a: String, b: String): Int {
        val (aNums, aPre) = splitVersion(a)
        val (bNums, bPre) = splitVersion(b)
        for (i in 0 until maxOf(aNums.size, bNums.size)) {
            val x = aNums.getOrElse(i) { 0 }
            val y = bNums.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        // 数字部分相同：正式版比同号预发布版新（1.10.1 > 1.10.1-beta）
        return when {
            aPre == null && bPre == null -> 0
            aPre == null -> 1
            bPre == null -> -1
            else -> aPre.compareTo(bPre)
        }
    }

    fun isNewer(latest: String, current: String): Boolean = compareVersions(latest, current) > 0

    /** "v1.10.1" -> "1.10.1"；前后夹了别的内容时只取第一段数字版本 */
    fun normalizeVersion(raw: String): String = splitVersion(raw).first.joinToString(".")

    /** 版本号拆成 [数字段, 预发布后缀]；"1.10.1-beta" -> ([1,10,1], "beta") */
    private fun splitVersion(raw: String): Pair<List<Int>, String?> {
        val s = raw.trim()
        val start = s.indexOfFirst { it.isDigit() }
        if (start < 0) return emptyList<Int>() to null
        var end = start
        while (end < s.length && (s[end].isDigit() || s[end] == '.')) end++
        val core = s.substring(start, end).trimEnd('.')
        if (core.isEmpty()) return emptyList<Int>() to null
        val nums = core.split('.').map { it.toIntOrNull() ?: 0 }
        val pre = s.substring(end).trim().trimStart('-', '+', '.', ' ').ifBlank { null }
        return nums to pre
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun readLimited(resp: Response): String {
        val body = resp.body ?: throw Exception("GitHub 返回空响应")
        val declared = body.contentLength()
        if (declared > MAX_BODY_BYTES) throw Exception("GitHub 响应过大")
        val source = body.source()
        val out = okio.Buffer()
        var total = 0L
        while (true) {
            val read = source.read(out, 64 * 1024)
            if (read == -1L) break
            total += read
            if (total > MAX_BODY_BYTES) throw Exception("GitHub 响应过大")
        }
        return out.readUtf8()
    }
}
