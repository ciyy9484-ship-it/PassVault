package com.passvault.app.data

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** 服务器地址策略：默认只允许 https；本机回环地址允许 http（adb reverse / 本机测试）。 */
object UrlPolicy {

    fun error(raw: String): String? {
        val text = raw.trim()
        if (text.isBlank()) return "请填写服务器地址"
        val url = text.toHttpUrlOrNull() ?: return "地址格式不正确（需要完整 URL，例如 https://dav.example.com）"
        return when {
            url.scheme == "https" -> null
            url.scheme == "http" && isLoopback(url.host) -> null
            url.scheme == "http" -> "只允许 https://（本机 localhost / 127.0.0.1 可用 http）"
            else -> "只支持 http(s) 地址"
        }
    }

    fun normalize(raw: String): String = raw.trim().trimEnd('/')

    private fun isLoopback(host: String): Boolean =
        host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]"
}
