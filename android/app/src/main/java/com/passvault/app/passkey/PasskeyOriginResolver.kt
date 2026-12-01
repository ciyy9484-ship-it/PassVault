package com.passvault.app.passkey

import androidx.credentials.provider.CallingAppInfo
import org.json.JSONObject
import java.net.IDN
import java.util.Locale

/**
 * WebAuthn origin 解析（对齐 Monica / Bitwarden 的处理顺序）。
 *
 * 1. 请求 JSON 里显式带的 origin（浏览器中介）
 * 2. 特权浏览器调用的 origin（需 Google 的 passkey_privileged_apps.json 白名单）
 * 3. 调用方签名证书 -> android:apk-key-hash:<base64url(sha256)>
 * 4. rpId 兜底 -> https://<rpId>
 */
object PasskeyOriginResolver {

    enum class Source { REQUEST_JSON, PRIVILEGED_BROWSER, APK_SIGNATURE, RP_ID_FALLBACK }

    data class Resolved(val origin: String, val source: Source)

    /** 从真实请求里取参数，再交给纯函数解析（纯函数可单测） */
    fun resolve(
        requestJson: String,
        callingAppInfo: CallingAppInfo?,
        rpIdFallback: String?,
        privilegedAppsJson: String?,
    ): Resolved {
        val requestOrigin = runCatching {
            JSONObject(requestJson).optString("origin").takeIf { it.isNotBlank() }
        }.getOrNull()

        val browserOrigin = if (
            callingAppInfo != null && callingAppInfo.isOriginPopulated() &&
            !privilegedAppsJson.isNullOrBlank()
        ) {
            runCatching { callingAppInfo.getOrigin(privilegedAppsJson) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
        } else {
            null
        }

        val certBytes = callingAppInfo?.signingInfo?.apkContentsSigners
            ?.firstOrNull()?.toByteArray()

        return resolvePure(requestOrigin, browserOrigin, certBytes, rpIdFallback)
    }

    fun resolvePure(
        requestOrigin: String?,
        browserOrigin: String?,
        certBytes: ByteArray?,
        rpIdFallback: String?,
    ): Resolved {
        if (!requestOrigin.isNullOrBlank()) return Resolved(requestOrigin, Source.REQUEST_JSON)
        if (!browserOrigin.isNullOrBlank()) return Resolved(browserOrigin, Source.PRIVILEGED_BROWSER)
        if (certBytes != null && certBytes.isNotEmpty()) {
            return Resolved(PasskeyCrypto.originOf(certBytes), Source.APK_SIGNATURE)
        }
        val normalized = normalizeRpId(rpIdFallback)
        if (normalized != null) return Resolved("https://$normalized", Source.RP_ID_FALLBACK)
        return Resolved("https://invalid.local", Source.RP_ID_FALLBACK)
    }

    /** 大小写 / 尾部点 / IDN 归一，保守处理，不做跨域别名 */
    fun normalizeRpId(rpId: String?): String? {
        val trimmed = rpId?.trim().orEmpty().trimEnd('.').ifBlank { return null }
        val lower = trimmed.lowercase(Locale.ROOT)
        return runCatching { IDN.toASCII(lower, IDN.USE_STD3_ASCII_RULES) }.getOrDefault(lower)
    }
}
