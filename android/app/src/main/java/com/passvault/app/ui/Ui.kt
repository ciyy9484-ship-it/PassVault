package com.passvault.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.data.Vault
import com.passvault.app.data.VaultItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class TypeMeta(val type: String, val label: String, val emoji: String, val color: Color)

object TypeDefs {
    val all = listOf(
        TypeMeta("password", "密码", "🔑", Color(0xFF3482FF)),
        TypeMeta("panel", "面板", "🖥️", Color(0xFF34C759)),
        TypeMeta("vps", "VPS", "🖧", Color(0xFFAF52DE)),
        TypeMeta("domain", "域名", "🌐", Color(0xFFFF9500)),
        TypeMeta("cert", "证书", "🛡️", Color(0xFF5856D6)),
        TypeMeta("note", "笔记", "📝", Color(0xFF8E8E93)),
        TypeMeta("custom", "自定义", "📦", Color(0xFFFF2D55)),
    )

    fun of(type: String): TypeMeta = all.find { it.type == type } ?: all.last()
}

fun itemSummary(it: VaultItem): String {
    val f = it.fields
    return when (it.type) {
        "password" -> (f["username"] ?: "").ifBlank { f["url"] ?: "" }
        "panel" -> (f["url"] ?: "").ifBlank { f["username"] ?: "" }
        "vps" -> listOf(f["host"], f["provider"], f["expiresAt"]?.let { "到期 $it" })
            .filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")
        "domain" -> listOf(f["domain"], f["registrar"], f["expiresAt"]?.let { "到期 $it" })
            .filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")
        "cert" -> listOf(f["domain"], f["issuer"], f["expiresAt"]?.let { "到期 $it" })
            .filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")
        "note" -> (f["content"] ?: "").take(60)
        "custom" -> it.entries.map { it.key }.filter { it.isNotBlank() }.joinToString(" / ")
        else -> f.values.joinToString(" · ").take(60)
    }
}

/** 笔记页卡片上的字段预览行（「键: 值」，超长截断；笔记类型显示 Markdown 去标记后的正文） */
fun previewLines(it: VaultItem): List<String> {
    val f = it.fields
    fun cut(v: String): String = if (v.length > 26) v.take(26) + "…" else v
    fun line(label: String, value: String?): String? {
        val v = value?.takeIf { it.isNotBlank() } ?: return null
        return "$label: ${cut(v)}"
    }
    return when (it.type) {
        "password" -> listOfNotNull(
            line("用户名", f["username"]),
            line("密码", f["password"]),
            line("网址", f["url"]),
        )
        "panel" -> listOfNotNull(
            line("网址", f["url"]),
            line("用户名", f["username"]),
            line("密码", f["password"]),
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
        "custom" -> it.entries.filter { e -> e.key.isNotBlank() }.map { e ->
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

@Composable
fun TypeBadge(meta: TypeMeta, size: Dp = 42.dp, fontSize: Int = 17) {
    Box(
        modifier = Modifier
            .size(size)
            .background(meta.color, RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(meta.emoji, fontSize = fontSize.sp)
    }
}

@Composable
fun EmptyView(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("🗃️", fontSize = 44.sp)
        Text(
            text,
            fontSize = 14.sp,
            color = MiuixTheme.colorScheme.onBackgroundVariant,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}

/** 列表卡片上的 TOTP 动态验证码角标（每秒刷新） */
@Composable
fun TotpChip(secret: String, modifier: Modifier = Modifier) {
    val codeState = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("······") }
    val cdState = androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(secret) {
        while (true) {
            codeState.value = com.passvault.app.crypto.Totp.code(secret) ?: "无效密钥"
            cdState.intValue = com.passvault.app.crypto.Totp.secondsRemaining()
            kotlinx.coroutines.delay(1000)
        }
    }
    top.yukonga.miuix.kmp.basic.Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MiuixTheme.colorScheme.primaryContainer,
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("⏱", fontSize = 11.sp)
            Text(
                codeState.value,
                fontSize = 12.5.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = MiuixTheme.colorScheme.onPrimaryContainer,
            )
            Text("${cdState.intValue}s", fontSize = 10.5.sp, color = MiuixTheme.colorScheme.onPrimaryContainer, modifier = Modifier.alpha(0.7f))
        }
    }
}
