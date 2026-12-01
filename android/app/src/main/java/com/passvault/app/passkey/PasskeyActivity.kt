package com.passvault.app.passkey

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CallingAppInfo
import androidx.credentials.provider.PendingIntentHandler
import androidx.credentials.provider.ProviderCreateCredentialRequest
import androidx.credentials.provider.ProviderGetCredentialRequest
import com.passvault.app.App
import com.passvault.app.data.VaultItem
import org.json.JSONArray
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme
import java.security.interfaces.ECPublicKey

/**
 * 通行密钥的确认界面：系统选择器点了某条目后，通过 PendingIntent 拉起本 Activity。
 * 在这里完成解锁校验、用户确认、密钥生成/签名，并把结果回填给系统。
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class PasskeyActivity : ComponentActivity() {

    companion object {
        const val EXTRA_CRED_ID = "pk_cred_id"
    }

    private enum class Phase { CONFIRM, LOCKED, ERROR }

    private var createReq: ProviderCreateCredentialRequest? = null
    private var getReq: ProviderGetCredentialRequest? = null
    private var credId: String? = null
    private var rpLabel by mutableStateOf("")
    private var userLabel by mutableStateOf("")
    private var phase by mutableStateOf(Phase.CONFIRM)
    private var errorText by mutableStateOf("")
    private var busy by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        App.init(this)
        createReq = runCatching {
            PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
        }.getOrNull()
        getReq = runCatching {
            PendingIntentHandler.retrieveProviderGetCredentialRequest(intent)
        }.getOrNull()
        credId = intent.getStringExtra(EXTRA_CRED_ID)

        if (createReq == null && getReq == null) {
            finish()
            return
        }
        readLabels()
        phase = if (App.unlocked && App.vault != null) Phase.CONFIRM else Phase.LOCKED
        setContent {
            val dark = isSystemInDarkTheme()
            MiuixTheme(colors = if (dark) darkColorScheme() else lightColorScheme()) {
                ConsentUi()
            }
        }
    }

    // ---------- 请求信息 ----------

    private fun requestJson(): String? {
        val create = createReq?.callingRequest as? CreatePublicKeyCredentialRequest
        if (create != null) return create.requestJson
        return getReq?.credentialOptions
            ?.filterIsInstance<GetPublicKeyCredentialOption>()
            ?.firstOrNull()
            ?.requestJson
    }

    private fun readLabels() {
        val raw = requestJson() ?: return
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return
        if (createReq != null) {
            val rp = json.optJSONObject("rp")
            rpLabel = rp?.optString("name").orEmpty().ifBlank { rp?.optString("id").orEmpty() }
            userLabel = json.optJSONObject("user")?.optString("name").orEmpty()
        } else {
            rpLabel = json.optString("rpId")
            userLabel = credId?.let { PasskeyRepo.byCredId(it) }
                ?.fields?.get(PasskeyFields.USER_NAME).orEmpty()
        }
    }

    /** Google 的浏览器签名白名单（AndroidX 1.6 起解析特权 origin 必须显式提供） */
    private fun privilegedAppsJson(): String? = try {
        assets.open("passkey_privileged_apps.json").bufferedReader().use { it.readText() }
    } catch (_: Exception) {
        null
    }

    private fun resolveOrigin(
        requestJson: String,
        info: CallingAppInfo?,
        rpId: String,
    ): String = PasskeyOriginResolver.resolve(
        requestJson = requestJson,
        callingAppInfo = info,
        rpIdFallback = rpId,
        privilegedAppsJson = privilegedAppsJson(),
    ).origin

    // ---------- 完成 / 取消 ----------

    private fun completeCreate(json: String) {
        val out = android.content.Intent()
        PendingIntentHandler.setCreateCredentialResponse(
            out,
            CreatePublicKeyCredentialResponse(json),
        )
        setResult(RESULT_OK, out)
        finish()
    }

    private fun completeGet(json: String) {
        val out = android.content.Intent()
        PendingIntentHandler.setGetCredentialResponse(
            out,
            GetCredentialResponse(PublicKeyCredential(json)),
        )
        setResult(RESULT_OK, out)
        finish()
    }

    private fun cancelFlow() {
        val out = android.content.Intent()
        if (createReq != null) {
            PendingIntentHandler.setCreateCredentialException(
                out,
                CreateCredentialCancellationException(),
            )
        } else {
            PendingIntentHandler.setGetCredentialException(
                out,
                GetCredentialCancellationException(),
            )
        }
        setResult(RESULT_OK, out)
        finish()
    }

    private fun fail(message: String) {
        busy = false
        errorText = message
        phase = Phase.ERROR
    }

    // ---------- 创建 ----------

    private fun doCreate() {
        val req = createReq ?: return
        val calling = req.callingRequest as? CreatePublicKeyCredentialRequest
            ?: return fail("不支持的创建请求")
        val json = runCatching { JSONObject(calling.requestJson) }.getOrNull()
            ?: return fail("请求参数不是合法 JSON")
        val rp = json.optJSONObject("rp") ?: return fail("请求缺少 rp")
        val user = json.optJSONObject("user") ?: return fail("请求缺少 user")
        val rpId = rp.optString("id")
        if (rpId.isBlank()) return fail("请求缺少 rp.id")
        val rpName = rp.optString("name").ifBlank { rpId }
        val challenge = json.optString("challenge")
        if (challenge.isBlank()) return fail("请求缺少 challenge")
        val userId = PasskeyCrypto.b64uDecode(user.optString("id"))
        val userName = user.optString("name")
        val userDisplay = user.optString("displayName").ifBlank { userName }
        val uvRequired = json.optJSONObject("authenticatorSelection")
            ?.optString("userVerification") == "required"
        val packageName = req.callingAppInfo.packageName
        val origin = resolveOrigin(calling.requestJson, req.callingAppInfo, rpId)

        val keyPair = PasskeyCrypto.generateKey()
        val credIdBytes = PasskeyCrypto.randomBytes(32)
        val cose = PasskeyCrypto.coseKey(keyPair.public as ECPublicKey)
        val aaguid = ByteArray(16)

        var flags = 0x41 or 0x08 or 0x10 // UP | AT | BE | BS
        if (uvRequired) flags = flags or 0x04
        val authData = PasskeyCrypto.authenticatorData(
            rpId = rpId,
            flags = flags,
            signCount = 0,
            aaguid = aaguid,
            credId = credIdBytes,
            cose = cose,
        )
        val attestationObject = PasskeyCrypto.attestationObject(authData)
        val clientData = PasskeyCrypto.clientDataJson("webauthn.create", challenge, origin, packageName)

        val response = JSONObject().apply {
            put("id", PasskeyCrypto.b64u(credIdBytes))
            put("rawId", PasskeyCrypto.b64u(credIdBytes))
            put("type", "public-key")
            put("authenticatorAttachment", "platform")
            put("response", JSONObject().apply {
                put("clientDataJSON", PasskeyCrypto.b64u(clientData))
                put("attestationObject", PasskeyCrypto.b64u(attestationObject))
                put("transports", JSONArray().put("internal"))
            })
            put("clientExtensionResults", JSONObject().apply {
                put("credProps", JSONObject().put("rk", true))
            })
        }

        val record = PasskeyRecord(
            credId = PasskeyCrypto.b64u(credIdBytes),
            priv = PasskeyCrypto.b64(keyPair.private.encoded),
            pub = PasskeyCrypto.b64(cose),
            rpId = rpId,
            rpName = rpName,
            userId = PasskeyCrypto.b64u(userId),
            userName = userName,
            userDisplay = userDisplay,
            signCount = 0,
            aaguid = PasskeyCrypto.b64(aaguid),
            uv = uvRequired,
        )
        PasskeyRepo.save(record)
        completeCreate(response.toString())
    }

    // ---------- 断言 ----------

    private fun doGet() {
        val req = getReq ?: return
        val option = req.credentialOptions
            .filterIsInstance<GetPublicKeyCredentialOption>()
            .firstOrNull() ?: return fail("请求缺少通行密钥参数")
        val json = runCatching { JSONObject(option.requestJson) }.getOrNull()
            ?: return fail("请求参数不是合法 JSON")
        val rpId = json.optString("rpId")
        val challenge = json.optString("challenge")
        if (rpId.isBlank() || challenge.isBlank()) return fail("请求缺少 rpId / challenge")
        val uvRequired = json.optString("userVerification") == "required"

        val id = credId ?: return fail("没有选中通行密钥")
        val item = PasskeyRepo.byCredId(id) ?: return fail("保险库里找不到这条通行密钥")
        val record = PasskeyRecord.from(item) ?: return fail("通行密钥数据不完整")
        if (record.rpId != rpId) return fail("通行密钥与请求的站点不匹配")

        val privateKey = PasskeyCrypto.privateKeyFromPkcs8(record.privateKeyBytes)
        val newCount = record.signCount + 1
        var flags = 0x01 or 0x08 or 0x10 // UP | BE | BS
        if (uvRequired || record.uv) flags = flags or 0x04
        val authData = PasskeyCrypto.authenticatorData(rpId, flags, newCount)

        // 浏览器中介时系统给的是浏览器那份 clientDataJSON 的哈希：签名必须用它，
        // 且返回的 clientDataJSON 不能塞 androidPackageName / crossOrigin（否则 RP 验签对不上）
        val providedHash = option.clientDataHash
        val isBrowserFlow = providedHash != null && providedHash.isNotEmpty()
        val origin = resolveOrigin(option.requestJson, req.callingAppInfo, rpId)
        val clientData = PasskeyCrypto.clientDataJson(
            type = "webauthn.get",
            challengeB64 = challenge,
            origin = origin,
            packageName = if (isBrowserFlow) null else req.callingAppInfo.packageName,
            includeCrossOrigin = !isBrowserFlow,
        )
        val clientDataHash = providedHash?.takeIf { it.isNotEmpty() }
            ?: PasskeyCrypto.sha256(clientData)
        val signed = authData + clientDataHash
        val signature = PasskeyCrypto.sign(privateKey, signed)

        val response = JSONObject().apply {
            put("id", record.credId)
            put("rawId", record.credId)
            put("type", "public-key")
            put("authenticatorAttachment", "platform")
            put("response", JSONObject().apply {
                put("clientDataJSON", PasskeyCrypto.b64u(clientData))
                put("authenticatorData", PasskeyCrypto.b64u(authData))
                put("signature", PasskeyCrypto.b64u(signature))
                if (record.userId.isNotBlank()) put("userHandle", record.userId)
            })
            put("clientExtensionResults", JSONObject())
        }
        PasskeyRepo.touch(item, newCount)
        completeGet(response.toString())
    }

    // ---------- UI ----------

    @Composable
    private fun ConsentUi() {
        var pw by remember { mutableStateOf("") }
        var msg by remember { mutableStateOf("") }
        var unlocking by remember { mutableStateOf(false) }
        val isCreate = createReq != null

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("🔑", fontSize = 46.sp)
                Text(
                    if (isCreate) "创建通行密钥" else "使用通行密钥",
                    fontSize = 20.sp,
                    color = MiuixTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 6.dp),
                )
                if (rpLabel.isNotBlank()) {
                    Text(
                        rpLabel,
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onBackgroundVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (phase) {
                            Phase.LOCKED -> {
                                Text(
                                    "PassVault 已锁定，先输入主密码解锁",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onBackground,
                                )
                                TextField(
                                    value = pw,
                                    onValueChange = { pw = it },
                                    label = "主密码",
                                    useLabelAsPlaceholder = true,
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    keyboardActions = KeyboardActions(onDone = {
                                        if (pw.isNotBlank() && !unlocking) {
                                            unlocking = true
                                            msg = ""
                                            App.unlockWithPassword(pw) { err ->
                                                unlocking = false
                                                if (err == null) {
                                                    phase = Phase.CONFIRM
                                                } else {
                                                    msg = if (err == "EMPTY") "还没有保险库，请先打开 PassVault 创建" else err
                                                }
                                            }
                                        }
                                    }),
                                )
                                if (msg.isNotBlank()) {
                                    Text(msg, fontSize = 13.sp, color = MiuixTheme.colorScheme.error)
                                }
                                Button(
                                    onClick = {
                                        if (pw.isNotBlank() && !unlocking) {
                                            unlocking = true
                                            msg = ""
                                            App.unlockWithPassword(pw) { err ->
                                                unlocking = false
                                                if (err == null) {
                                                    phase = Phase.CONFIRM
                                                } else {
                                                    msg = if (err == "EMPTY") "还没有保险库，请先打开 PassVault 创建" else err
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !unlocking,
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                ) {
                                    Text(if (unlocking) "解锁中…" else "解锁")
                                }
                            }

                            Phase.ERROR -> {
                                Text(
                                    errorText.ifBlank { "处理失败" },
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.error,
                                )
                                Button(
                                    onClick = { cancelFlow() },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                ) {
                                    Text("关闭")
                                }
                            }

                            Phase.CONFIRM -> {
                                Text(
                                    if (isCreate) {
                                        "将为" + (userLabel.ifBlank { "该账号" }) + "创建一条通行密钥，并保存在 PassVault 保险库。"
                                    } else {
                                        "使用" + (userLabel.ifBlank { "PassVault 中的账号" }) + "的通行密钥继续登录。"
                                    },
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onBackground,
                                )
                                Text(
                                    "签名在本机完成，私钥不会离开保险库",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                                )
                                Button(
                                    onClick = {
                                        if (busy) return@Button
                                        busy = true
                                        try {
                                            if (isCreate) doCreate() else doGet()
                                        } catch (e: Exception) {
                                            fail(e.message ?: "处理失败")
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                ) {
                                    Text(if (busy) "处理中…" else if (isCreate) "创建并保存" else "确认使用")
                                }
                                TextButton(
                                    text = "取消",
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { if (!busy) cancelFlow() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
