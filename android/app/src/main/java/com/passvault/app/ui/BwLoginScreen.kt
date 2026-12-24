package com.passvault.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.App
import com.passvault.app.Screen
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text

/**
 * Bitwarden 登录页（交互模型照抄 Monica BitwardenLoginScreen）：
 * 主密码登录 → 服务器返回 TwoFactorRequired → 弹 TwoFactorDialog（选择方式 / 发码 / 提交验证码）。
 */
@Composable
fun BwLoginScreen() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val serverInitial = androidx.compose.runtime.remember {
        com.passvault.app.data.Prefs.bwServer(ctx).ifBlank { "https://vault.bitwarden.com" }
    }
    val emailInitial = androidx.compose.runtime.remember { com.passvault.app.data.Prefs.bwEmail(ctx) }

    var server by remember { mutableStateOf(serverInitial) }
    var email by remember { mutableStateOf(emailInitial) }
    var masterPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showServerDialog by remember { mutableStateOf(false) }

    // 两步验证对话框状态（Monica: showTwoFactorDialog / twoFactorCode / statusMessage）
    var showTwoFactor by remember { mutableStateOf(false) }
    var twoFactorCode by remember { mutableStateOf("") }
    var twoFactorStatus by remember { mutableStateOf<String?>(null) }
    var sendingEmail by remember { mutableStateOf(false) }

    fun goBack() { App.screen = Screen.HOME }

    fun submitPrimary() {
        if (masterPassword.isBlank() || email.isBlank() || server.isBlank()) return
        App.bwLogin(server, email, masterPassword) { err ->
            // 以 App.BwLogin.pendingTwoFactor 为准弹验证码对话框；不需要两步验证则和验证码成功路径一样回到主页
            if (App.BwLogin.pendingTwoFactor != null) {
                showTwoFactor = true
                twoFactorCode = ""
                twoFactorStatus = null
            } else if (err == null) {
                masterPassword = ""
                App.screen = Screen.HOME
                App.toast("拉取完成")
            }
        }
    }

    fun sendEmailCode() {
        if (sendingEmail) return
        sendingEmail = true
        twoFactorStatus = "正在发送…"
        App.bwSendEmailCode { err ->
            sendingEmail = false
            twoFactorStatus = if (err == null) "验证码已发送到 ${App.BwLogin.pendingTwoFactor?.email.orEmpty()}，请查收" else err
        }
    }

    fun submitTwoFactor() {
        if (twoFactorCode.isBlank()) return
        App.bwSubmitTwoFactor(twoFactorCode) { err ->
            if (err == null) {
                showTwoFactor = false
                twoFactorCode = ""
                masterPassword = ""
                App.screen = Screen.HOME
                App.toast("拉取完成")
            } else {
                twoFactorStatus = err
            }
        }
    }

    BackHandlerEnabled { goBack() }

    Scaffold(
        topBar = {
            VaultHeader(
                title = "连接 Bitwarden",
                navigationIcon = {
                    VaultAction(VaultIcon.Back, "返回") { goBack() }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize().background(vaultPalette().background)
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(16.dp))
            VaultBadge(VaultIcon.Shield, size = 68.dp)
            Text(
                "连接 Bitwarden 账户",
                fontSize = 18.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                "主密码仅用于本次登录，不会保存；验证码登录后可随时免密重新拉取。",
                fontSize = 12.5.sp,
                color = vaultPalette().muted,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(20.dp))

            VaultTextField(
                value = email,
                onValueChange = { email = it },
                modifier = Modifier.fillMaxWidth(),
                label = "邮箱",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            Spacer(Modifier.height(12.dp))
            VaultTextField(
                value = masterPassword,
                onValueChange = { masterPassword = it },
                modifier = Modifier.fillMaxWidth(),
                label = "Bitwarden 主密码",
                useLabelAsPlaceholder = true,
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    VaultAction(VaultIcon.Eye, if (showPassword) "隐藏" else "显示") { showPassword = !showPassword }
                },
            )
            Spacer(Modifier.height(12.dp))
            // 服务器入口（Monica: BitwardenSettingRow + ServerConfigurationDialog）
            VaultCard(modifier = Modifier.fillMaxWidth(), onClick = { /* server 输入对话框 */ showServerDialog = true }) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VaultBadge(VaultIcon.Cloud)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("服务器", fontSize = 14.sp, color = vaultPalette().text)
                        Text(server, fontSize = 11.5.sp, color = vaultPalette().muted)
                    }
                    VaultGlyph(VaultIcon.Next, vaultPalette().muted)
                }
            }
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { submitPrimary() },
                enabled = !App.bwPulling && email.isNotBlank() && masterPassword.isNotBlank() && server.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
            ) {
                Text(if (App.bwPulling) "登录中…" else "登录")
            }
            if (App.bwStatus.startsWith("已同步") || App.bwStatus.startsWith("需要") || App.bwStatus.startsWith("失败") || App.bwStatus.startsWith("已发送")) {
                Text(
                    App.bwStatus,
                    fontSize = 12.5.sp,
                    color = vaultPalette().accent,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (App.BwLogin.pendingTwoFactor != null) {
                Button(
                    onClick = {
                        showTwoFactor = true
                        twoFactorCode = ""
                        twoFactorStatus = null
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
                ) { Text("输入两步验证码 →") }
            }
            Spacer(Modifier.height(16.dp))
            VaultCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                    VaultBadge(VaultIcon.Lock)
                    Column(Modifier.padding(start = 10.dp)) {
                        Text("端到端加密", fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        Text(
                            "主密码在本地派生密钥解密 Bitwarden 数据，明文不出本机；拉取后条目并入 PassVault 保险库并经 WebDAV 同步。",
                            fontSize = 11.5.sp,
                            color = vaultPalette().muted,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(30.dp))
        }

        // 服务器地址编辑（Monica BitwardenServerConfigurationDialog 简化版）
        // 注意：SuperDialog 必须位于 Scaffold 组合内——对话框注册进本 Scaffold 的弹层列表、
        // 由 MiuixPopupHost 渲染；放在 Scaffold 外会注册进无人渲染的全局列表，永不显示。
        VaultDialog(show = showServerDialog, title = "服务器地址", onDismissRequest = { showServerDialog = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                VaultTextField(
                    value = server,
                    onValueChange = { server = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = "官方 https://vault.bitwarden.com 或自建 Vaultwarden",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { showServerDialog = false }, modifier = Modifier.weight(1f)) { Text("取消") }
                    Button(
                        onClick = { showServerDialog = false },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
                    ) { Text("确定") }
                }
            }
        }

    // 两步验证对话框（Monica TwoFactorDialog：提示 + 发码按钮 + 验证码 + 提交）
    VaultDialog(show = showTwoFactor, title = "两步验证（邮箱验证码）", onDismissRequest = {
        showTwoFactor = false
        twoFactorCode = ""
        twoFactorStatus = null
    }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "验证码已/将发送到 ${App.BwLogin.pendingTwoFactor?.email.orEmpty()}，请查收 Bitwarden 邮件。",
                    fontSize = 13.sp,
                    color = vaultPalette().text,
                )
                VaultButton(
                    text = if (sendingEmail) "正在发送…" else "📧 发送验证码到邮箱",
                    enabled = !sendingEmail && !App.bwPulling,
                    onClick = { sendEmailCode() },
                    modifier = Modifier.fillMaxWidth(),
                )
                VaultTextField(
                    value = twoFactorCode,
                    onValueChange = { twoFactorCode = it.filter { c -> c.isDigit() }.take(6) },
                    modifier = Modifier.fillMaxWidth(),
                    label = "6 位邮箱验证码",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                )
                if (!twoFactorStatus.isNullOrBlank()) {
                    Text(twoFactorStatus ?: "", fontSize = 12.sp, color = vaultPalette().muted)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            showTwoFactor = false
                            twoFactorCode = ""
                            twoFactorStatus = null
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("取消") }
                    Button(
                        onClick = { submitTwoFactor() },
                        enabled = !App.bwPulling && twoFactorCode.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
                    ) { Text("验证") }
                }
            }
        }
    }
}

/** 本文件内的返回键处理（避免重复导入 BackHandler） */
@Composable
private fun BackHandlerEnabled(onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(enabled = true, onBack = onBack)
}
