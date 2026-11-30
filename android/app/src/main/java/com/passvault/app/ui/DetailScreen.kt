package com.passvault.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.App
import com.passvault.app.Screen
import com.passvault.app.data.VaultItem
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

private data class DetailRow(val label: String, val value: String, val secret: Boolean, val url: Boolean, val date: Boolean)

@Composable
fun DetailScreen() {
    val item: VaultItem? = App.vault?.items?.find { it.id == App.detailId && !it.deleted }

    LaunchedEffect(item) {
        if (item == null) App.screen = Screen.HOME
    }

    var showDelete by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    fun copy(text: String) {
        clipboard.setText(AnnotatedString(text))
        App.toast("已复制")
    }

    if (item == null) return

    val rows: List<DetailRow> = if (item.type == "custom") {
        item.entries.map { DetailRow(it.key, it.value, it.secret, url = false, date = false) }
    } else {
        val labels = mapOf(
            "username" to "账号", "password" to "密码", "totpSecret" to "2FA 密钥", "url" to "网址",
            "host" to "主机", "port" to "端口", "key" to "SSH 私钥", "provider" to "服务商",
            "expiresAt" to "到期", "domain" to "域名", "registrar" to "注册商",
            "dnsProvider" to "DNS", "issuer" to "签发机构", "content" to "内容", "notes" to "备注",
        )
        val fieldRows = item.fields
            .filter { it.value.isNotBlank() && it.key != "totpSecret" }
            // 笔记正文单独按 Markdown 渲染
            .filter { !(item.type == "note" && it.key == "content") }
            .map { (k, v) ->
                DetailRow(
                    label = labels[k] ?: k,
                    value = v,
                    secret = k == "password" || k == "key",
                    url = k == "url",
                    date = k == "expiresAt",
                )
            }
        // Bitwarden 导入的自定义字段（保存在 entries）
        val entryRows = item.entries
            .filter { it.key.isNotBlank() }
            .map { DetailRow(it.key, it.value, it.secret, url = false, date = false) }
        fieldRows + entryRows
    }
    val totpSecret = item.fields["totpSecret"]
    val dl = rows.firstOrNull { it.date && daysLeft(it.value) != null }?.let { daysLeft(it.value) }

    BackHandler(enabled = true) { App.screen = Screen.HOME }

    Scaffold(
        topBar = {
            TopAppBar(
                title = item.title,
                navigationIcon = {
                    IconButton(onClick = { App.screen = Screen.HOME }) { Text("←", fontSize = 20.sp) }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .overScrollVertical(),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            if (!totpSecret.isNullOrBlank()) {
                item("totp") {
                    var code by remember(item.id) { mutableStateOf("······") }
                    var cd by remember(item.id) { mutableStateOf(0) }
                    LaunchedEffect(item.id) {
                        while (true) {
                            code = com.passvault.app.crypto.Totp.code(totpSecret!!) ?: "无效密钥"
                            cd = com.passvault.app.crypto.Totp.secondsRemaining()
                            kotlinx.coroutines.delay(1000)
                        }
                    }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("2FA 动态验证码", fontSize = 12.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        code,
                                        fontSize = 22.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = MiuixTheme.colorScheme.primary,
                                        modifier = Modifier.padding(vertical = 4.dp),
                                    )
                                    Text("${cd}s", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 8.dp))
                                }
                            }
                            IconButton(onClick = { copy(totpSecret) }) { Text("🗝", fontSize = 15.sp) }
                            IconButton(onClick = { if (code.isNotBlank()) copy(code) }) { Text("📋", fontSize = 15.sp) }
                        }
                    }
                }
            }
            if (item.type == "note" && !item.fields["content"].isNullOrBlank()) {
                item("md") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        MdRich(
                            item.fields["content"]!!,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }
            item("head") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SmallTitle(
                        text = "${TypeDefs.of(item.type).label} · 更新于 ${App.fmtTime(item.updatedAt)}" +
                            if (item.tags.isNotEmpty()) " · " + item.tags.joinToString(" ") { "#$it" } else ""
                    )
                    if (dl != null && dl <= 30) {
                        Text(
                            if (dl < 0) "⚠ 已过期 ${-dl} 天" else "⚠ ${dl} 天后到期",
                            color = Color(0xFFE64A19),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
            }
            items(rows.size, key = { rows[it].label + it }) { i ->
                val r = rows[i]
                FieldRow(
                    label = r.label,
                    value = r.value,
                    secret = r.secret,
                    url = r.url,
                    onCopy = { copy(r.value) },
                )
            }
            if (rows.isEmpty()) {
                item("empty") { EmptyView("此条目暂无内容") }
            }
            item("actions") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { App.toggleFavorite(item.id) },
                            modifier = Modifier.weight(1f),
                        ) { Text(if (item.favorite) "★ 取消收藏" else "☆ 收藏") }
                        Button(
                            onClick = {
                                App.editingItem = item
                                App.editingIsNew = false
                                App.screen = Screen.EDIT
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("✏️ 编辑") }
                        Button(
                            onClick = { showDelete = true },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                color = Color(0xFFFA5151),
                                contentColor = Color.White,
                            ),
                        ) { Text("🗑 删除") }
                    }
                }
            }
        }
    }

    SuperDialog(
        show = showDelete,
        title = "删除条目",
        onDismissRequest = { showDelete = false },
    ) {
        Column {
            Text("确定删除「${item.title}」吗？删除会同步到其他设备。")
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                Button(onClick = { showDelete = false }, modifier = Modifier.weight(1f)) { Text("取消") }
                Button(
                    onClick = {
                        showDelete = false
                        App.deleteItem(item.id)
                        App.screen = Screen.HOME
                        App.toast("已删除")
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(color = Color(0xFFFA5151), contentColor = Color.White),
                ) { Text("删除") }
            }
        }
    }
}

@Composable
private fun FieldRow(label: String, value: String, secret: Boolean, url: Boolean, onCopy: () -> Unit) {
    var revealed by remember(label) { mutableStateOf(false) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                fontSize = 12.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(end = 10.dp),
            )
            Text(
                if (secret && !revealed) "••••••••••" else value,
                fontSize = 14.sp,
                fontFamily = if (secret) FontFamily.Monospace else FontFamily.Default,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 6.dp),
                maxLines = if (secret) 1 else 4,
                overflow = TextOverflow.Ellipsis,
            )
            if (url) {
                IconButton(onClick = {
                    val u = if (!value.startsWith("http")) "https://$value" else value
                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u)).let {
                        try {
                            it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            App.appContext.startActivity(it)
                        } catch (_: Exception) {
                            App.toast("无法打开链接")
                        }
                    }
                }) { Text("↗", fontSize = 15.sp) }
            }
            if (secret) {
                IconButton(onClick = { revealed = !revealed }) {
                    Text(if (revealed) "🙈" else "👁", fontSize = 15.sp)
                }
            }
            IconButton(onClick = onCopy) { Text("📋", fontSize = 15.sp) }
        }
    }
}
