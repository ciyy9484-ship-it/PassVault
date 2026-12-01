package com.passvault.app.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.App
import com.passvault.app.passkey.PasskeyFields
import com.passvault.app.passkey.PasskeyRepo
import com.passvault.app.passkey.PasskeySelfTest
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 设置 → 通行密钥：启用提供方、自检、查看/删除已保存的通行密钥 */
@Composable
fun PasskeySettingsSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<PasskeySelfTest.Report?>(null) }
    var version by remember { mutableIntStateOf(0) }
    val dataVersion = App.dataVersion
    val items = remember(version, dataVersion) { PasskeyRepo.all() }
    val supported = Build.VERSION.SDK_INT >= 34

    SmallTitle(text = "系统集成")
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                if (supported) {
                    "PassVault 可以作为 Android 的通行密钥提供方。启用后，支持通行密钥的应用会在系统弹窗里看到 PassVault。"
                } else {
                    "当前系统低于 Android 14，不支持 Credential Manager 提供方，只能查看已同步的通行密钥。"
                },
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onBackgroundVariant,
            )
            Button(
                onClick = {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_CREDENTIAL_PROVIDER))
                    } catch (_: Exception) {
                        try {
                            ctx.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                        } catch (_: Exception) {
                            App.toast("打不开系统设置")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = supported,
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text("打开系统通行密钥设置")
            }
            Text(
                "在系统设置里把「PassVault」设为通行密钥提供方（不同机型路径略有差异）。" +
                    "部分 AOSP 系统（如模拟器）不会在列表里显示第三方提供方，可用 adb 指定：\n" +
                    "settings put secure credential_service com.passvault.app/com.passvault.app.passkey.PasskeyProviderService",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onBackgroundVariant,
            )
        }
    }

    SmallTitle(text = "自检")
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "用系统 Credential Manager 走一遍「创建 → 断言」，并在本机验证签名。运行过程中会弹出系统确认框。",
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onBackgroundVariant,
            )
            Button(
                onClick = {
                    if (running) return@Button
                    running = true
                    report = null
                    scope.launch {
                        val r = PasskeySelfTest.run(ctx)
                        report = r
                        running = false
                        version++
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = supported && !running,
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(if (running) "自检中…（请在系统弹窗里确认）" else "运行端到端自检")
            }
            report?.let { r ->
                Text(
                    if (r.ok) "✅ 自检通过" else "❌ 自检未通过",
                    fontSize = 14.sp,
                    color = if (r.ok) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error,
                )
                for (line in r.lines) {
                    Text(line, fontSize = 12.sp, color = MiuixTheme.colorScheme.onBackgroundVariant)
                }
            }
        }
    }

    SmallTitle(text = "已保存的通行密钥（" + items.size + "）")
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (items.isEmpty()) {
                Text(
                    "还没有通行密钥。在支持通行密钥的应用里注册时会自动保存到这里。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                    modifier = Modifier.padding(14.dp),
                )
            }
            for (item in items) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, fontSize = 15.sp, color = MiuixTheme.colorScheme.onSurface)
                        Text(
                            listOf(
                                item.fields[PasskeyFields.USER_NAME].orEmpty(),
                                item.fields[PasskeyFields.RP_ID].orEmpty(),
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onBackgroundVariant,
                        )
                        val last = item.fields[PasskeyFields.LAST_USED]?.toLongOrNull() ?: 0L
                        if (last > 0) {
                            Text(
                                "最近使用 " + SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(last)),
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onBackgroundVariant,
                            )
                        }
                    }
                    TextButton(
                        text = "删除",
                        onClick = {
                            PasskeyRepo.delete(item)
                            version++
                            App.toast("已删除通行密钥")
                        },
                    )
                }
            }
        }
    }
}
