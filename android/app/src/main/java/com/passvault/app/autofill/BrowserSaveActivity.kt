package com.passvault.app.autofill

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.passvault.app.App
import com.passvault.app.applyCaptureProtection
import com.passvault.app.data.Prefs
import com.passvault.app.ui.VaultBadge
import com.passvault.app.ui.VaultButton
import com.passvault.app.ui.VaultCard
import com.passvault.app.ui.VaultHeader
import com.passvault.app.ui.VaultIcon
import com.passvault.app.ui.VaultTextField
import com.passvault.app.ui.vaultPalette
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import java.util.UUID

/** 提交后待确认的请求：要么是可以核对的登录，要么是「无法确认」的原因。Intent 和重建状态都不带账号、网址或密码。 */
internal class PendingSave(val login: BrowserLogin?, val reason: String?)

/** 仅保留最近一次系统请求；用户已点过「继续」，所以结果一定用一个页面交代，不依赖可能被关闭的通知权限。 */
internal object PendingBrowserSave {
    private const val TIMEOUT = 120_000L
    private var token by mutableStateOf<String?>(null)
    private var draft: PendingSave? = null
    private var deadline = 0L

    private fun offer(pending: PendingSave): String {
        clear()
        val id = UUID.randomUUID().toString()
        draft = pending
        deadline = SystemClock.elapsedRealtime() + TIMEOUT
        token = id
        Handler(Looper.getMainLooper()).postDelayed({ clear(id) }, TIMEOUT)
        return id
    }

    fun review(login: BrowserLogin): String = offer(PendingSave(login, null))
    fun reject(): String = offer(PendingSave(null, UNVERIFIED))

    fun get(id: String): PendingSave? =
        if (id == token && SystemClock.elapsedRealtime() < deadline) draft else null

    fun clear(id: String? = token) {
        if (token != id) return
        draft?.login?.clear()
        draft = null
        token = null
    }

    const val UNVERIFIED = "未能确认网站或密码（例如两次输入的新密码不一致），本次没有保存。可以回到 PassVault 手动添加。"
}

class BrowserSaveActivity : FragmentActivity() {
    private lateinit var id: String
    private var saving by mutableStateOf(false)

    companion object {
        internal fun intentSender(context: Context, pending: PendingSave): IntentSender {
            val token = when {
                pending.login != null -> PendingBrowserSave.review(pending.login)
                else -> PendingBrowserSave.reject()
            }
            val intent = Intent(context, BrowserSaveActivity::class.java).apply {
                action = token
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return PendingIntent.getActivity(
                context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
            ).intentSender
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        applyCaptureProtection(Prefs.blockCapture(this))
        App.init(this)
        id = intent.action.orEmpty()
        val pending = PendingBrowserSave.get(id)
        // 「无法确认」的说明页不依赖保险库和开关状态，其余请求必须仍然处于开启的保存设置下
        if (pending == null || (pending.login != null && !browserSaveOptions(this).enabled)) {
            App.toast("保存请求已失效，请重新提交")
            cancel()
            return
        }
        setContent {
            AutofillTheme {
                val pendingNow = PendingBrowserSave.get(id)
                val login = pendingNow?.login
                when {
                    pendingNow == null -> LaunchedEffect(Unit) { cancel() }
                    login == null -> Unverified(pendingNow.reason ?: PendingBrowserSave.UNVERIFIED, ::cancel)
                    !App.unlocked || App.vault == null -> AutofillUnlockContent(
                        activity = this,
                        explanation = "解锁后核对网站和账号，确认前不会写入保险库。",
                        onUnlocked = {},
                        onCancel = ::cancel,
                    )
                    else -> Review(login)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        App.onAppForeground()
    }

    override fun onStop() {
        // 不在这里作废请求：生物识别回退到系统锁屏时本页会短暂进入后台，回来还要继续确认。
        // 请求本身有 120 秒超时，离开再久也会被清除。
        if (!isChangingConfigurations) App.onAppBackground()
        super.onStop()
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) PendingBrowserSave.clear(id)
        super.onDestroy()
    }

    private fun cancel() {
        setResult(Activity.RESULT_CANCELED)
        finish()
    }

    private fun save(login: BrowserLogin, account: String, decision: LoginDecision) {
        if (saving) return
        val vault = App.vault
        if (!App.unlocked || vault == null || PendingBrowserSave.get(id)?.login !== login) {
            App.toast("请求已失效，未保存")
            cancel()
            return
        }
        App.markActivity()
        val item = login.prepare(vault.items, account, browserSaveOptions(this), decision) { App.newItem("password") }
        if (item == null) {
            App.toast("账号或设置已变化，请重新核对")
            return
        }
        saving = true
        val create = decision == LoginDecision.Create
        App.saveBrowserItem(item, create) { success ->
            App.toast(when {
                !success -> "未能确认本地保存，请检查保险库后重试"
                create -> "已保存到 PassVault"
                else -> "已更新密码"
            })
            if (success) setResult(Activity.RESULT_OK)
            PendingBrowserSave.clear(id)
            finish()
        }
    }

    /** 用户已点过系统的「继续」，这里必须把「为什么没存」说清楚，而不是悄悄关闭。 */
    @Composable
    private fun Unverified(reason: String, onDone: () -> Unit) {
        val colors = vaultPalette()
        Scaffold(topBar = { VaultHeader(title = "未能保存") }) { padding ->
            Box(Modifier.fillMaxSize().background(colors.background).padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    VaultBadge(VaultIcon.Info, size = 44.dp)
                    Text(reason, color = colors.text, fontSize = 15.sp)
                    Button(
                        onClick = onDone,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(color = colors.accent, contentColor = colors.onAccent),
                    ) { Text("知道了") }
                }
            }
        }
    }

    @Composable
    private fun Review(login: BrowserLogin) {
        var account by remember(login) { mutableStateOf(login.username) }
        val vault = App.vault ?: return
        val options = browserSaveOptions(this)
        val decision = remember(login, account, vault, App.dataVersion, options) {
            login.decide(vault.items, account, options)
        }
        val update = decision is LoginDecision.Update
        val allowed = decision == LoginDecision.Create || update
        val colors = vaultPalette()
        val explanation = when (decision) {
            LoginDecision.Create -> "将新增一条密码。请先确认网站和账号正确。"
            is LoginDecision.Update -> "将更新「${decision.title}」，原密码会保留在密码修改记录中。"
            LoginDecision.Ambiguous -> "有多个同名条目，请在保险库中手动更新。"
            LoginDecision.Unchanged -> "已保存相同密码，无需重复保存。"
            LoginDecision.MissingAccount -> "请补充账号，以便区分同一网站的不同登录。"
            LoginDecision.CreateBlocked -> "这是新账号，但未开启「网页登录后提示保存」，本次不会保存。"
            LoginDecision.UpdateBlocked -> "密码已变更，但未开启「密码变更时提示更新」，本次不会更新。"
            LoginDecision.Disabled -> "此操作未开启。可在设置 → 安全 → 自动填充中调整。"
        }
        BackHandler(enabled = saving) { }
        Scaffold(topBar = {
            VaultHeader(title = if (update) "更新密码" else "保存登录信息", navigationIcon = {
                VaultButton("取消", enabled = !saving, onClick = ::cancel)
            })
        }) { padding ->
            Box(Modifier.fillMaxSize().background(colors.background).padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        VaultBadge(VaultIcon.Globe, size = 44.dp)
                        Column(Modifier.weight(1f)) {
                            Text("网站", color = colors.muted, fontSize = 13.sp)
                            Text(login.origin, color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            login.browser?.let { browser ->
                                Text("来源：$browser", color = colors.muted, fontSize = 13.sp)
                            }
                        }
                    }
                    VaultCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            VaultTextField(account, { if (!saving && it.length <= 320) account = it }, label = "账号 / 邮箱")
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(if (update) "新密码" else "密码", color = colors.muted, fontSize = 15.sp)
                                Text("••••••••", color = colors.text, fontSize = 16.sp)
                            }
                        }
                    }
                    Text(explanation, color = colors.muted, fontSize = 14.sp)
                    if (allowed && (App.bwHasSession() || App.davConfigured())) {
                        Text("保存后将遵循现有的同步设置。", color = colors.muted, fontSize = 13.sp)
                    }
                    Button(
                        onClick = { save(login, account, decision) },
                        enabled = allowed && !saving,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(color = colors.accent, contentColor = colors.onAccent),
                    ) {
                        Text(if (saving) "保存中…" else if (update) "确认更新" else "保存到 PassVault")
                    }
                }
            }
        }
    }
}
