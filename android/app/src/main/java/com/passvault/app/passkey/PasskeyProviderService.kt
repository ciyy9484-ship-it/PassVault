package com.passvault.app.passkey

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.ClearCredentialUnsupportedException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.provider.AuthenticationAction
import androidx.credentials.provider.BeginCreateCredentialRequest
import androidx.credentials.provider.BeginCreateCredentialResponse
import androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import androidx.credentials.provider.PublicKeyCredentialEntry
import com.passvault.app.App
import com.passvault.app.MainActivity
import com.passvault.app.R
import com.passvault.app.data.VaultItem
import org.json.JSONObject
import java.time.Instant

/**
 * 系统凭据提供方：把 PassVault 里的通行密钥暴露给 Credential Manager。
 *
 * 查询阶段只返回「条目 + PendingIntent」，真正的签名在 [PasskeyActivity] 里完成。
 * 需要 API 34+（Android 14）。
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class PasskeyProviderService : CredentialProviderService() {

    override fun onCreate() {
        super.onCreate()
        App.init(applicationContext)
    }

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>,
    ) {
        try {
            val options = request.beginGetCredentialOptions
                .filterIsInstance<BeginGetPublicKeyCredentialOption>()
            if (options.isEmpty()) {
                callback.onResult(BeginGetCredentialResponse.Builder().build())
                return
            }

            // 锁定状态：只给一个「解锁」动作，解锁后用户重试即可
            if (!App.unlocked || App.vault == null) {
                callback.onResult(
                    BeginGetCredentialResponse.Builder()
                        .addAuthenticationAction(
                            AuthenticationAction("解锁 PassVault", unlockPendingIntent())
                        )
                        .build()
                )
                return
            }

            val entries = mutableListOf<PublicKeyCredentialEntry>()
            for (option in options) {
                val json = runCatching { JSONObject(option.requestJson) }.getOrNull() ?: continue
                val rpId = json.optString("rpId")
                if (rpId.isBlank()) continue

                val allowIds = mutableSetOf<String>()
                val allow = json.optJSONArray("allowCredentials")
                if (allow != null) {
                    for (i in 0 until allow.length()) {
                        val id = allow.optJSONObject(i)?.optString("id").orEmpty()
                        if (id.isNotBlank()) allowIds += id
                    }
                }

                for (item in PasskeyRepo.byRp(rpId)) {
                    val credId = item.fields[PasskeyFields.CRED_ID].orEmpty()
                    if (credId.isBlank()) continue
                    if (allowIds.isNotEmpty() && credId !in allowIds) continue
                    entries += buildEntry(item, option)
                }
            }
            callback.onResult(
                BeginGetCredentialResponse.Builder().setCredentialEntries(entries).build()
            )
        } catch (e: Exception) {
            callback.onError(GetCredentialUnknownException(e.message ?: "PassVault 读取通行密钥失败"))
        }
    }

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>,
    ) {
        if (request !is BeginCreatePublicKeyCredentialRequest) {
            callback.onError(CreateCredentialUnknownException("PassVault 只支持通行密钥"))
            return
        }
        try {
            val user = runCatching {
                JSONObject(request.requestJson).optJSONObject("user")?.optString("name")
            }.getOrNull()
            val entry = CreateEntry.Builder(
                user?.takeIf { it.isNotBlank() } ?: "PassVault",
                createPendingIntent()
            )
                .setDescription("保存到 PassVault 保险库")
                .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
                .build()
            callback.onResult(
                BeginCreateCredentialResponse.Builder().addCreateEntry(entry).build()
            )
        } catch (e: Exception) {
            callback.onError(CreateCredentialUnknownException(e.message ?: "PassVault 无法创建通行密钥"))
        }
    }

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>,
    ) {
        callback.onError(ClearCredentialUnsupportedException())
    }

    private fun buildEntry(
        item: VaultItem,
        option: BeginGetPublicKeyCredentialOption,
    ): PublicKeyCredentialEntry {
        val credId = item.fields[PasskeyFields.CRED_ID].orEmpty()
        val username = item.fields[PasskeyFields.USER_NAME].orEmpty().ifBlank { "PassVault" }
        val builder = PublicKeyCredentialEntry.Builder(
            this,
            username,
            entryPendingIntent(credId),
            option,
        )
            .setDisplayName(item.title)
            .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
        item.fields[PasskeyFields.LAST_USED]?.toLongOrNull()?.takeIf { it > 0 }?.let {
            builder.setLastUsedTime(Instant.ofEpochMilli(it))
        }
        return builder.build()
    }

    private fun entryPendingIntent(credId: String): PendingIntent {
        val intent = Intent(this, PasskeyActivity::class.java).apply {
            putExtra(PasskeyActivity.EXTRA_CRED_ID, credId)
        }
        return PendingIntent.getActivity(
            this,
            credId.hashCode(),
            intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun createPendingIntent(): PendingIntent {
        val intent = Intent(this, PasskeyActivity::class.java)
        return PendingIntent.getActivity(
            this,
            CREATE_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun unlockPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return PendingIntent.getActivity(
            this,
            UNLOCK_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private companion object {
        const val CREATE_REQUEST_CODE = 7101
        const val UNLOCK_REQUEST_CODE = 7102
    }
}
