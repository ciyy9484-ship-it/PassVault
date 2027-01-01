package com.passvault.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.App
import com.passvault.app.data.JsText
import com.passvault.app.data.VaultItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class TypeMeta(val type: String, val label: String, val emoji: String, val color: Color)

object TypeDefs {
    val all = listOf(
        TypeMeta("password", "密码", "🔑", Color(0xFF3482FF)),
        TypeMeta("card", "银行卡", "💳", Color(0xFF1677C8)),
        TypeMeta("bank", "银行账户", "🏦", Color(0xFF1B8A70)),
        TypeMeta("identity", "证件", "🪪", Color(0xFF8B5CF6)),
        TypeMeta("panel", "面板", "🖥️", Color(0xFF34C759)),
        TypeMeta("vps", "VPS", "🖧", Color(0xFFAF52DE)),
        TypeMeta("domain", "域名", "🌐", Color(0xFFFF9500)),
        TypeMeta("cert", "证书", "🛡️", Color(0xFF5856D6)),
        TypeMeta("note", "笔记", "📝", Color(0xFF8E8E93)),
        TypeMeta("custom", "自定义", "📦", Color(0xFFFF2D55)),
    )

    fun of(type: String): TypeMeta =
        all.find { it.type == type } ?: all.last()
}

private fun maskedLastFour(value: String?): String? {
    // 分隔符不算号码长度，避免短号码带空格时完整显示。
    val number = value?.filter { it.isLetterOrDigit() }?.takeIf { it.isNotEmpty() } ?: return null
    return if (number.length <= 4) "••••" else "•••• ${number.takeLast(4)}"
}

/**
 * 删除确认等弹窗显示的标题（对齐扩展 types.dialogTitle，共享向量 interop/dialog-title-cases.json）：
 * 空回退「未命名」，超过 max（默认 40）截断加省略号，避免超长标题把对话框撑满屏幕、按钮被挤出不可见。
 */
fun dialogTitle(raw: String?, max: Int = 40): String {
    val s = if (raw.isNullOrEmpty()) "未命名" else raw
    return if (s.length > max) s.take(max) + "…" else s
}

fun itemSummary(it: VaultItem): String {
    val f = it.fields
    // 与扩展 types.js itemSummary 同口径：判空走 JS trim（JsText），join 保留原值不 trim
    fun join(parts: List<String?>): String =
        parts.filterNotNull().filter { !JsText.isBlank(it) }.joinToString(" · ")
    return when (it.type) {
        // 等价 JS `String(f.username || '').trim() || f.url || ''`：返回 trim 后的 username，空则回退原值 url
        "password" -> JsText.trim(f["username"] ?: "").ifEmpty { f["url"] ?: "" }
        "card" -> join(listOf(f["bank"], maskedLastFour(f["cardNumber"])))
        "bank" -> join(listOf(f["bank"], f["accountName"]))
        "identity" -> join(listOf(f["documentType"], f["fullName"]))
        // 等价 JS `String(f.url || '').trim() || f.username || ''`
        "panel" -> JsText.trim(f["url"] ?: "").ifEmpty { f["username"] ?: "" }
        // 到期拼接同扩展 `f.expiresAt ? '到期 ' + f.expiresAt : ''`：仅非空串才拼（空串不拼 "到期 "）
        "vps" -> join(listOf(f["host"], f["provider"], f["expiresAt"]?.takeIf { it.isNotEmpty() }?.let { "到期 $it" }))
        "domain" -> join(listOf(f["domain"], f["registrar"], f["expiresAt"]?.takeIf { it.isNotEmpty() }?.let { "到期 $it" }))
        "cert" -> join(listOf(f["domain"], f["issuer"], f["expiresAt"]?.takeIf { it.isNotEmpty() }?.let { "到期 $it" }))
        "note" -> (f["content"] ?: "").take(60)
        // 等价 JS `.map(e => e.key).filter(Boolean)`：只排除空串，空白/BOM key 原样保留
        "custom" -> it.entries.map { it.key }.filter { it.isNotEmpty() }.joinToString(" / ")
        else -> f.values.joinToString(" · ").take(60)
    }
}

/** 笔记页卡片上的字段预览行（「键: 值」，超长截断；笔记类型显示 Markdown 去标记后的正文） */
fun previewLines(it: VaultItem): List<String> {
    val f = it.fields
    fun cut(v: String): String = if (v.length > 26) v.take(26) + "…" else v
    fun line(label: String, value: String?): String? {
        // 等价扩展 line()：v.trim() 判空（JS 空白集），显示原值不 trim
        val v = value?.takeIf { !JsText.isBlank(it) } ?: return null
        return "$label: ${cut(v)}"
    }
    return when (it.type) {
        "password" -> listOfNotNull(
            line("用户名", f["username"]),
            // 列表卡片不展示密码明文：面板/密码卡片会出现在笔记页/列表中，明文等于把密码摊在屏幕上
            // 掩码行同扩展 `f.password ? ...`：非空即显示（纯空白密码也算有密码）
            f["password"]?.takeIf { it.isNotEmpty() }?.let { "密码: ••••••" },
            line("网址", f["url"]),
        )
        "card" -> listOfNotNull(
            line("银行", f["bank"]),
            line("卡号", maskedLastFour(f["cardNumber"])),
            line("持卡人", f["cardholder"]),
            line("有效期", f["expiry"]),
        )
        "bank" -> listOfNotNull(
            line("银行", f["bank"]),
            line("账户", f["accountName"]),
            line("账号", maskedLastFour(f["accountNumber"])),
        )
        "identity" -> listOfNotNull(
            line("证件", f["documentType"]),
            line("姓名", f["fullName"]),
            line("号码", maskedLastFour(f["documentNumber"])),
            line("有效期", f["expiresAt"]),
        )
        "panel" -> listOfNotNull(
            line("网址", f["url"]),
            line("用户名", f["username"]),
            // 面板卡片在笔记页直接可见：密码只显示掩码，防止明文摊在列表上
            f["password"]?.takeIf { it.isNotEmpty() }?.let { "密码: ••••••" },
        )
        "vps" -> listOfNotNull(
            line("主机", f["host"]),
            line("用户名", f["username"]),
            line("端口", f["port"]),
            line("到期", f["expiresAt"]),
            line("服务商", f["provider"]),
        )
        "domain" -> listOfNotNull(
            line("域名", f["domain"]),
            line("注册商", f["registrar"]),
            line("到期", f["expiresAt"]),
            line("DNS", f["dnsProvider"]),
        )
        "cert" -> listOfNotNull(
            line("域名", f["domain"]),
            line("签发", f["issuer"]),
            line("到期", f["expiresAt"]),
        )
        "note" -> Md.plain(f["content"] ?: "").lines().take(6)
        "custom" -> it.entries.filter { e -> !JsText.isBlank(e.key) }.map { e ->
            "${e.key}: ${if (e.secret) "••••••" else cut(e.value)}"
        }
        else -> emptyList()
    }
}

fun daysLeft(dateStr: String): Int? = try {
    val d = java.time.LocalDate.parse(dateStr)
    java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), d).toInt()
} catch (_: Exception) {
    null
}

internal fun typeGlyph(type: String): VaultIcon = when (type) {
    "password" -> VaultIcon.Key
    "card" -> VaultIcon.Card
    "bank" -> VaultIcon.Bank
    "identity" -> VaultIcon.Id
    "panel" -> VaultIcon.Screen
    "vps" -> VaultIcon.Server
    "domain" -> VaultIcon.Globe
    "cert" -> VaultIcon.Shield
    "note" -> VaultIcon.Note
    else -> VaultIcon.Box
}

@Composable
fun TypeBadge(meta: TypeMeta, size: Dp = 42.dp) {
    VaultBadge(typeGlyph(meta.type), tint = meta.color, size = size)
}

@Composable
fun EmptyView(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        VaultBadge(VaultIcon.Note, size = 58.dp)
        Text(
            text,
            fontSize = 14.sp,
            color = vaultPalette().muted,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}

/**
 * 全局共享的 TOTP 秒级心跳：全应用只有一个协程在跳，避免列表里 N 个 chip 各自
 * 起每秒协程导致滑动掉帧。tick = 当前窗口剩余秒数。
 */
object TotpTicker {
    var tick by androidx.compose.runtime.mutableIntStateOf(-1)
        private set

    /** @param onTick 由 App 启动的唯一心跳协程 */
    fun start(scope: kotlinx.coroutines.CoroutineScope) {
        if (tick >= 0) return
        tick = com.passvault.app.crypto.Totp.secondsRemaining()
        scope.launch {
            while (true) {
                kotlinx.coroutines.delay(1000)
                tick = com.passvault.app.crypto.Totp.secondsRemaining()
            }
        }
    }
}

/** 列表卡片上的 TOTP 动态验证码角标（共享心跳刷新；点击即复制验证码） */
@Composable
fun TotpChip(secret: String, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // 30s 窗口内 code 只依赖窗口序号：每个窗口只重算一次
    val window = remember(secret) { androidx.compose.runtime.mutableLongStateOf(-1L) }
    val codeState = remember(secret) { androidx.compose.runtime.mutableStateOf("······") }
    androidx.compose.runtime.LaunchedEffect(secret) {
        while (true) {
            val w = (System.currentTimeMillis() / 1000) / 30
            if (w != window.longValue || codeState.value == "······") {
                window.longValue = w
                codeState.value = com.passvault.app.crypto.Totp.code(secret) ?: "无效密钥"
            }
            // 对齐到下一秒边界再查窗口，避免整点轮询
            kotlinx.coroutines.delay(1000L - (System.currentTimeMillis() % 1000) + 50)
        }
    }
    top.yukonga.miuix.kmp.basic.Surface(
        modifier = modifier.clickable {
            val code = codeState.value
            if (code.isNotBlank() && code != "······" && code != "无效密钥") {
                copySensitive(context, code)
                App.toast("已复制验证码 $code")
            } else {
                App.toast("验证码还没就绪")
            }
        },
        shape = RoundedCornerShape(50),
        color = MiuixTheme.colorScheme.primaryContainer,
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VaultGlyph(VaultIcon.Clock, vaultPalette().accent, Modifier.size(16.dp))
            Text(
                codeState.value,
                fontSize = 12.5.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = MiuixTheme.colorScheme.onPrimaryContainer,
            )
            // 倒计时数字单独隔离成小组件：每秒只有它重组，Surface/码文本不动
            TotpCountdownText()
        }
    }
}

/** 只读 TotpTicker.tick 的最小重组单元 */
@Composable
private fun TotpCountdownText() {
    val tick = TotpTicker.tick
    if (tick >= 0) {
        Text(
            "${tick}s",
            fontSize = 10.5.sp,
            color = MiuixTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.alpha(0.7f),
        )
    }
}

private val clipHandler = android.os.Handler(android.os.Looper.getMainLooper())
private var clipClearTask: Runnable? = null
private const val CLIP_ALARM_REQUEST = 0x50435601

/**
 * 清掉自己写入的剪贴板内容。clearPrimaryClip 要 API 28（minSdk 26）：
 * 低版本用一个空 ClipData 覆盖，效果一样且不崩。只清 label 匹配的内容，
 * 用户复制了别的东西时不覆盖用户的剪贴板。
 */
internal fun clearOwnClipboard(cm: android.content.ClipboardManager): Boolean {
    if (!com.passvault.app.data.ClipClear.shouldClear(cm.primaryClip?.description?.label)) return false
    if (android.os.Build.VERSION.SDK_INT >= 28) {
        cm.clearPrimaryClip()
    } else {
        @Suppress("DEPRECATION")
        cm.setPrimaryClip(android.content.ClipData.newPlainText("", ""))
    }
    return true
}

private fun clipAlarmPendingIntent(context: android.content.Context): android.app.PendingIntent {
    val app = context.applicationContext
    val intent = android.content.Intent(app, ClipboardClearReceiver::class.java)
        .setAction(ClipboardClearReceiver.ACTION_CLEAR)
    return android.app.PendingIntent.getBroadcast(
        app,
        CLIP_ALARM_REQUEST,
        intent,
        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
    )
}

/** AlarmManager 兜底：进程被杀/设备休眠时主线程 Handler 不会执行，按单调时钟触发广播清除 */
private fun scheduleClipAlarm(context: android.content.Context, delayMs: Long) {
    runCatching {
        val am = context.getSystemService(android.app.AlarmManager::class.java) ?: return
        val at = android.os.SystemClock.elapsedRealtime() + delayMs
        am.setAndAllowWhileIdle(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, at, clipAlarmPendingIntent(context))
    }
}

private fun cancelClipAlarm(context: android.content.Context) {
    runCatching {
        val am = context.getSystemService(android.app.AlarmManager::class.java) ?: return
        am.cancel(clipAlarmPendingIntent(context))
    }
}

/**
 * 复制敏感内容（密码 / 验证码 / 私钥）：
 * 标记 EXTRA_IS_SENSITIVE，并在 45 秒后自动清空（只清自己写入的内容）。
 */
fun copySensitive(context: android.content.Context, text: String): Boolean = try {
    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
    if (cm == null) false else {
        val clip = android.content.ClipData.newPlainText(com.passvault.app.data.ClipClear.LABEL, text)
        // 敏感标记会让 Android 13+ 输入法（CJ 输入法等）不立即把内容放进剪贴板面板：默认关，可在设置里开启。
        // 个别 ROM 上写 extras 会抛异常，不能因此让整次复制失败
        if (com.passvault.app.data.Prefs.clipSensitiveTag(context)) {
            runCatching {
                clip.description.extras = android.os.PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
            }
        }
        cm.setPrimaryClip(clip)
        clipClearTask?.let { clipHandler.removeCallbacks(it) }
        val delayMs = com.passvault.app.data.ClipClear.clearSec(com.passvault.app.data.Prefs.clipClearSec(context)) * 1000L
        val appCtx = context.applicationContext
        // 记下应清除的单调时钟时刻：force-stop 会取消 AlarmManager，回前台时据此兜底清除
        com.passvault.app.data.Prefs.setClipPendingUntil(appCtx, android.os.SystemClock.elapsedRealtime() + delayMs)
        val task = Runnable {
            cancelClipAlarm(appCtx)
            runCatching { clearOwnClipboard(cm) }
            com.passvault.app.data.Prefs.setClipPendingUntil(appCtx, 0)
        }
        clipClearTask = task
        // 清除时间可在「设置 → 安全 → 剪贴板」里调整（默认 45 秒）；Handler 前台准时清除，AlarmManager 兜底进程被杀/休眠
        clipHandler.postDelayed(task, delayMs)
        scheduleClipAlarm(appCtx, delayMs)
        true
    }
} catch (_: Exception) {
    false
}

/** 锁库 / 清空数据时立刻清掉剪贴板里的敏感内容 */
fun clearSensitiveClipboard(context: android.content.Context) {
    clipClearTask?.let { clipHandler.removeCallbacks(it) }
    clipClearTask = null
    cancelClipAlarm(context.applicationContext)
    com.passvault.app.data.Prefs.setClipPendingUntil(context.applicationContext, 0)
    runCatching {
        val cm = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
        clearOwnClipboard(cm)
    }
}

/**
 * 回前台兜底：复制敏感内容后若在「设置 → 强行停止」里停掉 App，系统会取消 AlarmManager
 * 且进程不再运行，剪贴板明文不会被清除。每次回前台按记录的触发时刻处理：
 * 已到期立即清除；未到期重新排程 Handler + Alarm（只清 label 为 PassVault 的内容）。
 */
fun resumePendingClipClear(context: android.content.Context) {
    val appCtx = context.applicationContext
    val until = com.passvault.app.data.Prefs.clipPendingUntil(appCtx)
    val now = android.os.SystemClock.elapsedRealtime()
    runCatching {
        val cm = appCtx.getSystemService(android.content.ClipboardManager::class.java) ?: return
        // onStart 时窗口往往还没焦点，系统拒绝读剪贴板（primaryClip=null）：必须保留记录等解锁后再试
        val clip = runCatching { cm.primaryClip }.getOrNull()
        val hasClip = clip != null
        val labelMatches = hasClip && com.passvault.app.data.ClipClear.shouldClear(clip?.description?.label)
        when (com.passvault.app.data.ClipClear.pendingDecision(until, now, hasClip, labelMatches)) {
            com.passvault.app.data.ClipClear.ClipPendingDecision.NONE -> return
            com.passvault.app.data.ClipClear.ClipPendingDecision.WAIT -> return
            com.passvault.app.data.ClipClear.ClipPendingDecision.CLEAR -> {
                clearOwnClipboard(cm)
                com.passvault.app.data.Prefs.setClipPendingUntil(appCtx, 0)
            }
            com.passvault.app.data.ClipClear.ClipPendingDecision.DROP -> {
                com.passvault.app.data.Prefs.setClipPendingUntil(appCtx, 0)
            }
            com.passvault.app.data.ClipClear.ClipPendingDecision.REARM -> {
                val remain = until - now
                clipClearTask?.let { clipHandler.removeCallbacks(it) }
                val task = Runnable {
                    cancelClipAlarm(appCtx)
                    runCatching { clearOwnClipboard(cm) }
                    com.passvault.app.data.Prefs.setClipPendingUntil(appCtx, 0)
                }
                clipClearTask = task
                clipHandler.postDelayed(task, remain)
                scheduleClipAlarm(appCtx, remain)
            }
        }
    }
}

/** onStart 时窗口还没焦点（系统拒绝读剪贴板），稍后再做回前台兜底；解锁成功时也会立即再试一次 */
fun scheduleResumePendingClipClear(context: android.content.Context) {
    val appCtx = context.applicationContext
    clipHandler.postDelayed({ resumePendingClipClear(appCtx) }, 800)
}
