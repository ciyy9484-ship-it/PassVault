package com.passvault.app.bitwarden

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 极简 Bitwarden API 客户端（OkHttp）。
 * 兼容官方云端与 Vaultwarden 等自建服务：{server}/identity/... 与 {server}/api/...
 */
class BwClient(serverBase: String) {

    class BwApiException(message: String) : Exception(message)
    class BwTwoFactorRequired : Exception("该账户开启了两步验证，请填入验证码后重试")
    class BwNewDeviceVerification : Exception("需要新设备验证：请到该邮箱里点击 Bitwarden 的「新设备登录」邮件，然后重试")
    class BwCaptchaRequired : Exception("服务器要求人机验证（hCaptcha），浏览器外无法完成；自建 Vaultwarden 可在服务端关闭")

    private val base = serverBase.trim().trimEnd('/')

    /**
     * 请求指纹逐行对齐 Monica/Keyguard（官方云端的 Cloudflare/风控按指纹放行）：
     * Chrome UA + Sec-Ch-Ua 系列 + Keyguard-Client + client desktop 2025.1.0
     */
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        // 登录请求体里有 masterPasswordHash：307/308 会把 body 原样重放到跳转目标域，
        // 服务器被劫持/反向代理误配时主密码哈希就泄出去了。WebDavClient 同样禁用重定向。
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor { chain ->
            val b = chain.request().newBuilder()
            b.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.140 Safari/537.36")
            b.header("Keyguard-Client", "1")
            b.header("Accept-Language", java.util.Locale.getDefault().toLanguageTag())
            b.header("Sec-Ch-Ua", """\"Not.A/Brand\";v=\"8\", \"Chromium\";v=\"131\"""")
            b.header("Sec-Ch-Ua-Mobile", "?0")
            b.header("Sec-Ch-Ua-Platform", "\"Linux\"")
            b.header("Bitwarden-Client-Name", "desktop")
            b.header("Bitwarden-Client-Version", "2025.1.0")
            chain.proceed(b.build())
        }
        .build()

    /** URL-safe Base64(邮箱)，参考 Keyguard/Monica 客户端 */
    private fun authEmailHeader(email: String): String =
        java.util.Base64.getUrlEncoder().encodeToString(email.toByteArray(Charsets.UTF_8))

    private fun identity(path: String) = "$base/identity$path"
    private fun api(path: String) = "$base/api$path"

    /** password grant 通用表单（与 Keyguard/Monica 一致：client_id=desktop, deviceType=8） */
    private fun passwordForm(email: String, masterHash: String, deviceId: String, totp: String?): FormBody {
        val form = FormBody.Builder()
            .add("grant_type", "password")
            .add("username", email.trim())
            .add("password", masterHash)
            .add("scope", "api offline_access")
            .add("client_id", "desktop")
            .add("deviceIdentifier", deviceId)
            .add("deviceType", "8")
            .add("deviceName", "linux")
        if (!totp.isNullOrBlank()) {
            form.add("twoFactorProvider", "1") // 1 = 邮箱验证码
            form.add("twoFactorToken", totp.trim())
            form.add("twoFactorRemember", "0")
        }
        return form.build()
    }

    private fun tokenRequest(email: String, masterHash: String, deviceId: String, totp: String?): Request =
        Request.Builder()
            .url(identity("/connect/token"))
            .header("Auth-Email", authEmailHeader(email))
            .header("device-type", "8")
            .header("cache-control", "no-store")
            .post(passwordForm(email, masterHash, deviceId, totp))
            .build()

    /** GET /identity/accounts/prelogin */
    fun prelogin(email: String): BwPrelogin {
        val body = """{"email":${kotlinx.serialization.json.JsonPrimitive(email).toString()}}"""
        val req = Request.Builder()
            .url(identity("/accounts/prelogin"))
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        exec(req).use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw BwApiException("prelogin 失败 HTTP ${resp.code}")
            return bwJson.decodeFromString(BwPrelogin.serializer(), text)
        }
    }

    /** POST /identity/connect/token（password grant）。totp 非空时随请求提交两步验证码。 */
    fun tokenPassword(email: String, masterHash: String, deviceId: String, totp: String?): Pair<String, String?> {
        return parseTokenResponse(exec(tokenRequest(email, masterHash, deviceId, totp)), "password")
    }

    /**
     * 触发邮箱两步验证码发送：POST {api}/two-factor/send-email-login，
     * JSON {email, deviceIdentifier, masterPasswordHash}（与官方客户端一致）。
     */
    fun requestEmailTwoFactorCode(email: String, masterHash: String, deviceId: String) {
        val body = """{"email":${kotlinx.serialization.json.JsonPrimitive(email).toString()},
            "deviceIdentifier":${kotlinx.serialization.json.JsonPrimitive(deviceId).toString()},
            "masterPasswordHash":${kotlinx.serialization.json.JsonPrimitive(masterHash).toString()}}"""
        val req = Request.Builder()
            .url(api("/two-factor/send-email-login"))
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        exec(req).use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw BwApiException("发送邮箱验证码失败 HTTP ${resp.code}${text.take(120)}")
        }
    }

    /** POST /identity/connect/token（refresh_token grant，desktop 参数与 Monica 一致） */
    fun tokenRefresh(refreshToken: String, deviceId: String): Pair<String, String?> {
        val form = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", "desktop")
            .add("deviceIdentifier", deviceId)
        val req = Request.Builder().url(identity("/connect/token"))
            .post(form.build()).build()
        return parseTokenResponse(exec(req), "refresh")
    }

    /** GET /api/sync */
    /** POST /api/ciphers：新建条目，返回服务端响应 JSON（含 id） */
    fun createCipher(accessToken: String, bodyJson: String): String {
        val req = Request.Builder()
            .url(api("/ciphers"))
            .header("Authorization", "Bearer $accessToken")
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        exec(req).use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code == 401) throw BwApiException("登录已过期，请重新登录")
            if (!resp.isSuccessful) throw BwApiException("推送失败 HTTP ${resp.code}")
            return text
        }
    }

    /** 把条目移入 Bitwarden 回收站（DELETE /api/ciphers/{id}，官方客户端删除条目用的同一个接口）。已经不存在（404）视为成功 */
    fun deleteCipher(accessToken: String, cipherId: String) {
        val req = Request.Builder()
            .url(api("/ciphers/$cipherId"))
            .header("Authorization", "Bearer $accessToken")
            .delete()
            .build()
        exec(req).use { resp ->
            if (resp.code == 404) return
            if (resp.code == 401) throw BwApiException("登录已过期，请重新登录")
            if (!resp.isSuccessful) throw BwApiException("删除失败 HTTP ${resp.code}")
        }
    }

    /** 从 Bitwarden 回收站恢复条目（PUT /api/ciphers/{id}/restore）；已经不存在（404）视为无需恢复 */
    fun restoreCipher(accessToken: String, cipherId: String) {
        val req = Request.Builder()
            .url(api("/ciphers/$cipherId/restore"))
            .header("Authorization", "Bearer $accessToken")
            .put(ByteArray(0).toRequestBody(null))
            .build()
        exec(req).use { resp ->
            if (resp.code == 404) return
            if (resp.code == 401) throw BwApiException("登录已过期，请重新登录")
            if (!resp.isSuccessful) throw BwApiException("恢复失败 HTTP ${resp.code}")
        }
    }

    /** PUT /api/ciphers/{id}：更新已有条目（body 和新建用的 cipher JSON 一样），返回服务端响应 JSON */
    fun updateCipher(accessToken: String, cipherId: String, bodyJson: String): String {
        val req = Request.Builder()
            .url(api("/ciphers/$cipherId"))
            .header("Authorization", "Bearer $accessToken")
            .header("Content-Type", "application/json")
            .put(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        exec(req).use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code == 401) throw BwApiException("登录已过期，请重新登录")
            if (resp.code == 404) throw BwApiException("Bitwarden 上找不到该条目（可能已被彻底删除）")
            if (!resp.isSuccessful) throw BwApiException("更新失败 HTTP ${resp.code}")
            return text
        }
    }

    fun sync(accessToken: String): BwSync {
        val req = Request.Builder()
            .url(api("/sync"))
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        exec(req).use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code == 401) throw BwApiException("登录已过期，请重新登录")
            if (!resp.isSuccessful) throw BwApiException("拉取失败 HTTP ${resp.code}")
            return bwJson.decodeFromString(BwSync.serializer(), text)
        }
    }

    private fun exec(req: Request): okhttp3.Response = try {
        client.newCall(req).execute()
    } catch (e: Exception) {
        throw BwApiException("网络请求失败：${e.message ?: e.javaClass.simpleName}（请检查服务器地址）")
    }

    /** 解析 token 响应：成功返回 (access_token, refresh_token)，失败按错误类型抛出 */
    private fun parseTokenResponse(resp: okhttp3.Response, grant: String): Pair<String, String?> {
        val text = resp.body?.string().orEmpty()
        val json = try {
            bwJson.parseToJsonElement(text).jsonObject
        } catch (_: Exception) {
            throw BwApiException("登录失败 HTTP ${resp.code}（响应不是 JSON，请确认地址指向 Bitwarden/Vaultwarden）")
        }
        if (resp.isSuccessful) {
            val token = json["access_token"]?.toString()?.trim('"')
                ?: throw BwApiException("登录响应缺少 access_token")
            val refresh = json["refresh_token"]?.toString()?.trim('"')
            return token to refresh
        }
        val err = json["error"]?.toString()?.trim('"').orEmpty()
        val desc = json["error_description"]?.toString()?.trim('"').orEmpty()
        val detail = json["ErrorModel"]?.let {
            try { it.jsonObject["Message"]?.toString()?.trim('"') } catch (_: Exception) { null }
        }.orEmpty()
        val msg = listOf(desc, detail).filter { it.isNotBlank() }.joinToString("；")
        throw when {
            // 验证码错误（"Invalid two factor token." / "Invalid TOTP."）也含 "two factor"，
            // 必须先于「需要两步验证」判断，否则会再次弹 2FA 弹窗提示「请填入验证码」误导用户
            desc.contains("Invalid two factor", ignoreCase = true) ||
                desc.contains("Invalid TOTP", ignoreCase = true) ||
                detail.contains("Invalid two factor", ignoreCase = true) ->
                BwApiException("两步验证码错误或已过期，请重新输入")
            desc.contains("Two factor", ignoreCase = true) || json.containsKey("TwoFactorProviders") ->
                BwTwoFactorRequired()
            desc.contains("captcha", ignoreCase = true) || err.contains("HCaptcha", ignoreCase = true) ->
                BwCaptchaRequired()
            desc.contains("new device", ignoreCase = true) || desc.contains("Device verification", ignoreCase = true) ->
                BwNewDeviceVerification()
            err == "invalid_grant" || err == "invalid_username_or_password" ->
                when (grant) {
                    "refresh" -> BwApiException("会话已失效，请重新登录")
                    else -> BwApiException("邮箱或主密码错误")
                }
            else -> BwApiException(msg.ifBlank { "登录失败 HTTP ${resp.code}（$err）" })
        }
    }
}
