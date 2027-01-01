package com.passvault.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.passvault.app.data.JsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/**
 * 网站图标缓存（交互与缓存结构照抄 Monica FaviconCache）：
 * 内存 LruCache → 磁盘 cacheDir/favicons → 网络。
 * 网络源按序回退：Bitwarden 图标服务器（国内可达）→ Google S2 → DuckDuckGo。
 */
object FaviconCache {
    private const val TAG = "PvFavicon"
    private const val CACHE_DIR_NAME = "favicons"
    private const val CACHE_VERSION = "v1"
    private const val MAX_MEMORY_CACHE_SIZE = 60

    private val memoryCache = LruCache<String, ImageBitmap>(MAX_MEMORY_CACHE_SIZE)
    /** 失败负缓存：10 分钟内不再对同一域名发起三轮请求 */
    private val failures = HashMap<String, Long>()
    private const val FAIL_TTL_MS = 10 * 60 * 1000L

    private fun failedRecently(key: String): Boolean = synchronized(failures) {
        val at = failures[key] ?: return false
        if (System.currentTimeMillis() - at < FAIL_TTL_MS) return true
        failures.remove(key)
        false
    }

    private fun markOk(key: String) = synchronized(failures) { failures.remove(key) }

    private fun markFailed(key: String) = synchronized(failures) { failures[key] = System.currentTimeMillis() }

    /** 由条目任意字段内容中提取首个可用域名（url / address / 自定义含 http 的值） */
    fun domainFor(vararg candidates: String?): String? {
        for (raw in candidates) {
            val domain = domainFromUrl(raw ?: continue)
            if (domain != null) return domain
        }
        return null
    }

    private fun domainFromUrl(rawIn: String): String? {
        val raw = JsText.trim(rawIn)
        if (JsText.isBlank(raw)) return null
        // 已经是纯域名（如 example.com 或 www.example.com）
        // 只有“纯域名”才直接使用；example.com/login、host:port 交给 URI 解析
        if (raw.matches(Regex("^[A-Za-z0-9.-]+$")) && raw.contains(".") && !raw.startsWith(".")) {
            return normalizeDomain(raw).takeIf { it.isNotBlank() && !isIpLiteral(it) }
        }
        return try {
            val withScheme = if (raw.startsWith("http", ignoreCase = true)) raw else "https://$raw"
            val host = hostOf(java.net.URI(withScheme))
            host?.let(::normalizeDomain)?.takeIf { !JsText.isBlank(it) && !isIpLiteral(it) }
        } catch (_: Exception) {
            null
        }
    }

    /** URI.host 对非 ASCII 域名返回 null（扩展 new URL 会转 punycode）：回退取 authority 主机段并转 ASCII */
    private fun hostOf(uri: java.net.URI): String? {
        uri.host?.let { return it }
        val authority = uri.rawAuthority ?: return null
        val hostPort = authority.substringAfterLast('@')
        val h = if (hostPort.startsWith("[")) hostPort.substringBefore(']') + "]" else hostPort.substringBefore(':')
        if (h.isEmpty()) return null
        return try {
            java.net.IDN.toASCII(h)
        } catch (_: Exception) {
            null
        }
    }

    /** IP 字面量（IPv4 / IPv6）不是域名：不能把内网地址拼进第三方图标服务 URL */
    private fun isIpLiteral(host: String): Boolean =
        host.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")) || host.contains(':')

    internal fun normalizeDomain(domain: String): String =
        JsText.trim(domain).trimEnd('.').lowercase(Locale.ROOT).removePrefix("www.")

    private fun cacheKey(domain: String): String =
        MessageDigest.getInstance("MD5").digest("$CACHE_VERSION:$domain".toByteArray())
            .joinToString("") { "%02x".format(it) }

    suspend fun getIcon(context: Context, domain: String): ImageBitmap? {
        if (JsText.isBlank(domain)) return null
        val key = cacheKey(domain)
        memoryCache.get(key)?.let { return it }
        if (failedRecently(key)) return null
        return withContext(Dispatchers.IO) {
            val cacheDir = File(context.cacheDir, CACHE_DIR_NAME)
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val cacheFile = File(cacheDir, "$key.png")
            if (cacheFile.exists()) {
                BitmapFactory.decodeFile(cacheFile.absolutePath)?.let {
                    val bmp = it.asImageBitmap()
                    memoryCache.put(key, bmp)
                    markOk(key)
                    return@withContext bmp
                }
            }
            // 未开启在线图标时只用本地缓存，不把条目域名发给第三方
            if (!com.passvault.app.data.Prefs.onlineIcons(context)) return@withContext null
            for (source in sourcesFor(domain)) {
                val bmp = fetch(source) ?: continue
                try {
                    FileOutputStream(cacheFile).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
                } catch (e: Exception) {
                    Log.w(TAG, "favicon cache write failed: ${e.message}")
                }
                val image = bmp.asImageBitmap()
                memoryCache.put(key, image)
                markOk(key)
                return@withContext image
            }
            markFailed(key)
            null
        }
    }

    private fun sourcesFor(domain: String): List<String> = listOf(
        "https://icons.bitwarden.net/$domain/icon.png",
        "https://www.google.com/s2/favicons?domain=$domain&sz=64",
        "https://icons.duckduckgo.com/ip3/$domain.ico",
    )

    private fun fetch(url: String): Bitmap? = try {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 5000
        conn.readTimeout = 5000
        conn.instanceFollowRedirects = true
        try {
            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                conn.inputStream.use { BitmapFactory.decodeStream(it) }
            } else null
        } finally {
            conn.disconnect()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "favicon fetch skipped: ${e.javaClass.simpleName}")
        null
    }
}

/** 列表/详情用：有域名就异步取图标（IO 线程加载，不阻塞滚动帧），取不到回退占位 */
@Composable
fun rememberFavicon(vararg candidates: String?): ImageBitmap? {
    val context = LocalContext.current
    val domain = remember(*candidates) { FaviconCache.domainFor(*candidates) }
    var icon by remember(domain) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(domain) {
        if (domain.isNullOrBlank()) return@LaunchedEffect
        if (icon != null) return@LaunchedEffect
        repeat(2) { attempt ->
            val loaded = FaviconCache.getIcon(context, domain)
            if (loaded != null) {
                icon = loaded
                return@LaunchedEffect
            }
            if (attempt == 0) delay(800)
        }
    }
    return icon
}

/** 圆形网站图标；icon 为空时显示 [placeholder]（一般是类型 emoji） */
@Composable
fun SiteIcon(icon: ImageBitmap?, size: Dp, placeholder: @Composable () -> Unit) {
    if (icon != null) {
        Box(
            modifier = Modifier.size(size).clip(CircleShape).background(androidx.compose.ui.graphics.Color.White),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = icon,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(size - 4.dp).clip(CircleShape),
            )
        }
    } else {
        placeholder()
    }
}
