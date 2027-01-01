package com.passvault.app.data

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** 服务器地址策略：默认只允许 https；本机回环地址允许 http（adb reverse / 本机测试）。 */
object UrlPolicy {

    fun error(raw: String): String? {
        val text = JsText.trim(raw)
        if (JsText.isBlank(text)) return "请填写服务器地址"
        // WHATWG URL 解析前剥离首尾 C0 控制字符（U+0000–U+0020），对齐扩展 new URL；normalize 仍保留原样
        val forUrl = text.trim { it <= ' ' }
        // 非 http(s) 协议：JS new URL 能解析出协议并走到「只支持 http(s) 地址」，okhttp 只认 http(s) 会误报格式错误
        val scheme = runCatching { java.net.URI(forUrl).scheme?.lowercase() }.getOrNull()
        if (scheme != null && scheme != "http" && scheme != "https") return "只支持 http(s) 地址"
        val url = forUrl.toHttpUrlOrNull() ?: return "地址格式不正确（需要完整 URL，例如 https://dav.example.com）"
        return when {
            url.scheme == "https" -> null
            url.scheme == "http" && isLoopback(url.host) -> null
            url.scheme == "http" -> "只允许 https://（本机 localhost / 127.0.0.1 可用 http）"
            else -> "只支持 http(s) 地址"
        }
    }

    fun normalize(raw: String): String = JsText.trim(raw).trimEnd('/')

    private fun isLoopback(host: String): Boolean =
        host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]"
}
