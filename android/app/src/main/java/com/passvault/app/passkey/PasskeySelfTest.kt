package com.passvault.app.passkey

import android.content.Context
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import org.json.JSONArray
import org.json.JSONObject

/**
 * 端到端自检：用 CredentialManager 客户端 API 走一遍「创建 → 断言」，
 * 并在本地验证 attestationObject / clientDataJSON / 签名，确认整条链路正确。
 * 需要用户先在系统设置里把 PassVault 启用为通行密钥提供方。
 */
object PasskeySelfTest {

    data class Report(val ok: Boolean, val lines: List<String>)

    private const val RP_ID = "passvault.local"
    private const val RP_NAME = "PassVault 自检"

    suspend fun run(ctx: Context): Report {
        val lines = mutableListOf<String>()
        var credIdForCleanup: String? = null
        try {
            val userBytes = PasskeyCrypto.randomBytes(16)
            val userName = "selftest@passvault.local"
            val createChallenge = PasskeyCrypto.b64u(PasskeyCrypto.randomBytes(32))

            val createJson = JSONObject().apply {
                put("rp", JSONObject().put("id", RP_ID).put("name", RP_NAME))
                put(
                    "user",
                    JSONObject()
                        .put("id", PasskeyCrypto.b64u(userBytes))
                        .put("name", userName)
                        .put("displayName", "PassVault 自检账号")
                )
                put("challenge", createChallenge)
                put(
                    "pubKeyCredParams",
                    JSONArray().put(JSONObject().put("type", "public-key").put("alg", -7))
                )
                put("timeout", 120000)
                put("attestation", "none")
                put(
                    "authenticatorSelection",
                    JSONObject().put("residentKey", "required").put("userVerification", "preferred")
                )
                put("excludeCredentials", JSONArray())
            }.toString()

            val cm = CredentialManager.create(ctx)
            lines += "① 请求创建通行密钥…"
            val createResponse = cm.createCredential(
                ctx,
                CreatePublicKeyCredentialRequest(createJson)
            )
            val registration = (createResponse as? CreatePublicKeyCredentialResponse)
                ?: return Report(false, lines + "❌ 返回类型不是 CreatePublicKeyCredentialResponse")
            val regJson = JSONObject(registration.registrationResponseJson)
            val credId = regJson.getString("id")
            credIdForCleanup = credId
            lines += "② 已创建：id=" + credId.take(16) + "…"

            // ---- 校验 attestationObject ----
            val regResp = regJson.getJSONObject("response")
            val attObj = PasskeyCrypto.b64uDecode(regResp.getString("attestationObject"))
            val cdj = PasskeyCrypto.b64uDecode(regResp.getString("clientDataJSON"))
            val attMap = Cbor.decode(attObj) as? Map<*, *>
                ?: return Report(false, lines + "❌ attestationObject 不是 CBOR map")
            val fmt = attMap["fmt"] as? String
            val authData = attMap["authData"] as? ByteArray
                ?: return Report(false, lines + "❌ attestationObject 缺少 authData")
            lines += "③ 格式 fmt=" + fmt + "，authData=" + authData.size + "B"

            val cdjJson = JSONObject(String(cdj, Charsets.UTF_8))
            val cdjOk = cdjJson.optString("challenge") == createChallenge &&
                cdjJson.optString("type") == "webauthn.create"
            lines += if (cdjOk) "④ clientDataJSON challenge/type 正确" else "❌ clientDataJSON 不匹配"
            if (!cdjOk) return Report(false, lines)

            val rpHashOk = authData.copyOfRange(0, 32)
                .contentEquals(PasskeyCrypto.sha256(RP_ID.toByteArray(Charsets.UTF_8)))
            val flags = authData[32].toInt() and 0xFF
            val hasAt = (flags and 0x40) != 0
            val hasUp = (flags and 0x01) != 0
            lines += "⑤ rpIdHash=" + (if (rpHashOk) "✓" else "✗") +
                " flags=0x" + Integer.toHexString(flags) +
                " UP=" + hasUp + " AT=" + hasAt
            if (!rpHashOk || !hasAt) return Report(false, lines)

            val credIdLen = ((authData[53].toInt() and 0xFF) shl 8) or (authData[54].toInt() and 0xFF)
            val attestedCredId = authData.copyOfRange(55, 55 + credIdLen)
            val cose = authData.copyOfRange(55 + credIdLen, authData.size)
            val pub = PasskeyCrypto.parseCoseKey(cose)
            lines += "⑥ COSE 公钥解析成功（P-256, " + cose.size + "B）"

            if (PasskeyCrypto.b64u(attestedCredId) != credId) {
                return Report(false, lines + "❌ 返回的 id 与 authData 里的 credId 不一致")
            }

            // ---- 断言 ----
            val getChallenge = PasskeyCrypto.b64u(PasskeyCrypto.randomBytes(32))
            val getJson = JSONObject().apply {
                put("rpId", RP_ID)
                put("challenge", getChallenge)
                put(
                    "allowCredentials",
                    JSONArray().put(JSONObject().put("type", "public-key").put("id", credId))
                )
                put("userVerification", "preferred")
                put("timeout", 120000)
            }.toString()

            lines += "⑦ 请求使用该通行密钥登录…"
            val getResponse = cm.getCredential(
                ctx,
                GetCredentialRequest.Builder()
                    .addCredentialOption(GetPublicKeyCredentialOption(getJson))
                    .build()
            )
            val assertion = (getResponse.credential as? PublicKeyCredential)
                ?: return Report(false, lines + "❌ 返回的不是 PublicKeyCredential")
            val asJson = JSONObject(assertion.authenticationResponseJson)
            val asResp = asJson.getJSONObject("response")
            val asAuthData = PasskeyCrypto.b64uDecode(asResp.getString("authenticatorData"))
            val asSig = PasskeyCrypto.b64uDecode(asResp.getString("signature"))
            val asCdj = PasskeyCrypto.b64uDecode(asResp.getString("clientDataJSON"))
            val asCdjJson = JSONObject(String(asCdj, Charsets.UTF_8))
            lines += "⑧ 断言 challenge=" + (asCdjJson.optString("challenge") == getChallenge) +
                "，签名 " + asSig.size + "B"

            val verifyData = asAuthData + PasskeyCrypto.sha256(asCdj)
            val sigOk = PasskeyCrypto.verify(pub, verifyData, asSig)
            lines += if (sigOk) "⑨ 签名验证通过 ✓" else "❌ 签名验证失败"

            val userHandleOk = asResp.optString("userHandle") == PasskeyCrypto.b64u(userBytes)
            lines += if (userHandleOk) "⑩ userHandle 一致 ✓" else "❌ userHandle 不一致"

            val ok = sigOk && userHandleOk
            return Report(ok, lines)
        } catch (e: Exception) {
            return Report(false, lines + "❌ " + (e.message ?: e.toString()))
        } finally {
            // 清掉自检产生的条目
            credIdForCleanup?.let { id ->
                PasskeyRepo.byCredId(id)?.let { PasskeyRepo.delete(it) }
            }
        }
    }
}
