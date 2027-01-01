package com.passvault.app.ui

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.App
import com.passvault.app.rememberActivity
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text

@Composable
fun LockScreen() {
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var showRestore by remember { mutableStateOf(false) }
    var restoreUrl by remember { mutableStateOf("") }
    var restoreUser by remember { mutableStateOf("") }
    var restoreDavPass by remember { mutableStateOf("") }
    var restoreDir by remember { mutableStateOf("passvault") }
    var restoreRemotePw by remember { mutableStateOf("") }
    var restoreLocalPw by remember { mutableStateOf("") }
    var restoreLocalPw2 by remember { mutableStateOf("") }
    var restoreMsg by remember { mutableStateOf("") }
    var restoring by remember { mutableStateOf(false) }
    val hasCache = remember { App.hasLocalCache() }
    val davSet = remember { App.davConfigured() }
    val bioAvailable = remember { App.canBiometricUnlock() }
    val activity = rememberActivity()
    val ctx = androidx.compose.ui.platform.LocalContext.current

    fun doUnlock() {
        if (pw.isBlank() || loading) return
        loading = true
        msg = ""
        App.unlockWithPassword(pw) { err ->
            loading = false
            when (err) {
                null -> Unit
                "EMPTY" -> {
                    creating = true
                    msg = ""
                }
                else -> msg = err
            }
        }
    }

    fun doCreate() {
        if (loading) return
        if (pw.length < 6) {
            msg = "主密码至少 6 位"
            return
        }
        if (pw != pw2) {
            msg = "两次输入不一致"
            return
        }
        loading = true
        msg = ""
        App.createVault(pw) { err ->
            loading = false
            if (err != null) msg = err
        }
    }

    BackHandler(enabled = true) { /* 锁定界面屏蔽返回 */ }

    // 小窗 / 分屏 / 大 DPI 下逻辑高度不足时压缩间距，保证首屏能直接看到「解锁」按钮（无需滚动）
    val compact = LocalConfiguration.current.screenHeightDp < 480

    Scaffold { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .background(vaultPalette().background).imePadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(if (compact) 12.dp else 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                VaultBadge(VaultIcon.Lock, size = if (compact) 44.dp else 70.dp)
                Text(
                    "PassVault",
                    fontSize = if (compact) 22.sp else 30.sp, fontWeight = FontWeight.Bold,
                    color = vaultPalette().text,
                    modifier = Modifier.padding(top = if (compact) 4.dp else 8.dp)
                )
                Text(
                    if (!creating) "输入主密码以解锁保险库"
                    else "主密码用于加密全部数据，无法找回，请务必牢记",
                    fontSize = 14.sp, textAlign = TextAlign.Center,
                    color = vaultPalette().muted,
                    modifier = Modifier.padding(top = 4.dp)
                )
                VaultCard(modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (compact) 10.dp else 22.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(if (compact) 12.dp else 16.dp),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)
                    ) {
                        if (!creating) {
                            VaultTextField(
                                value = pw,
                                onValueChange = { pw = it },
                                label = "主密码",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                keyboardActions = KeyboardActions(onDone = { doUnlock() }),
                            )
                            if (bioAvailable) {
                                VaultButton(
                                    text = "生物识别解锁",
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        App.biometricUnlock(activity) { err ->
                                            if (err != null) msg = err
                                        }
                                    }
                                )
                            }
                            Button(
                                onClick = { doUnlock() },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !loading,
                                colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
                            ) {
                                Text(if (loading) "解锁中…" else "解锁")
                            }
                            if (msg.isNotBlank()) {
                                Text(msg, fontSize = 13.sp, color = vaultPalette().danger)
                            }
                            if (!hasCache) {
                                VaultButton(
                                    text = "从 WebDAV 恢复",
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        restoreMsg = ""
                                        showRestore = true
                                    }
                                )
                                VaultButton(
                                    text = "首次使用？创建新保险库",
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { creating = true; msg = "" }
                                )
                            }
                        } else {
                            VaultTextField(
                                value = pw,
                                onValueChange = { pw = it },
                                label = "设置主密码",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            )
                            VaultTextField(
                                value = pw2,
                                onValueChange = { pw2 = it },
                                label = "确认主密码",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                keyboardActions = KeyboardActions(onDone = { doCreate() }),
                            )
                            if (msg.isNotBlank()) {
                                Text(msg, fontSize = 13.sp, color = vaultPalette().danger)
                            }
                            Button(
                                onClick = { doCreate() },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !loading,
                                colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
                            ) {
                                Text(if (loading) "创建中…" else "创建保险库")
                            }
                            VaultButton(
                                text = "返回解锁",
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { creating = false; msg = "" }
                            )
                        }
                    }
                }
            }
            VaultDialog(
                show = showRestore,
                title = "从 WebDAV 恢复",
                onDismissRequest = { if (!restoring) showRestore = false },
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "用远端保险库的「同步库密码」解锁，再设置本机主密码。",
                        fontSize = 12.5.sp,
                        color = vaultPalette().muted,
                    )
                    if (!davSet) {
                        VaultTextField(
                            value = restoreUrl,
                            onValueChange = { restoreUrl = it },
                            label = "WebDAV 地址（如 https://dav.jianguoyun.com/dav/）",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                        )
                        VaultTextField(
                            value = restoreUser,
                            onValueChange = { restoreUser = it },
                            label = "WebDAV 账号",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                        )
                        VaultTextField(
                            value = restoreDavPass,
                            onValueChange = { restoreDavPass = it },
                            label = "WebDAV 密码 / 应用密码",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        )
                        VaultTextField(
                            value = restoreDir,
                            onValueChange = { restoreDir = it },
                            label = "目录名",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                        )
                    }
                    VaultTextField(
                        value = restoreRemotePw,
                        onValueChange = { restoreRemotePw = it },
                        label = "同步库密码（远端）",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    VaultTextField(
                        value = restoreLocalPw,
                        onValueChange = { restoreLocalPw = it },
                        label = "本机主密码（至少 6 位）",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    VaultTextField(
                        value = restoreLocalPw2,
                        onValueChange = { restoreLocalPw2 = it },
                        label = "确认本机主密码",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    if (restoreMsg.isNotBlank()) {
                        Text(restoreMsg, fontSize = 13.sp, color = vaultPalette().danger)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { showRestore = false },
                            modifier = Modifier.weight(1f),
                            enabled = !restoring,
                        ) { Text("取消") }
                        Button(
                            onClick = {
                                when {
                                    restoring -> Unit
                                    !davSet && restoreUrl.isBlank() -> restoreMsg = "请填写 WebDAV 地址"
                                    restoreLocalPw.length < 6 -> restoreMsg = "本机主密码至少 6 位"
                                    restoreLocalPw != restoreLocalPw2 -> restoreMsg = "两次输入不一致"
                                    else -> {
                                        restoring = true
                                        restoreMsg = ""
                                        val config = if (davSet) null else com.passvault.app.data.DavConfig(
                                            restoreUrl.trim(), restoreUser.trim(), restoreDavPass, restoreDir.trim().ifBlank { "passvault" },
                                        )
                                        App.restoreFromRemote(restoreRemotePw, restoreLocalPw, config) { err ->
                                            restoring = false
                                            if (err == null) {
                                                showRestore = false
                                                restoreRemotePw = ""
                                                restoreLocalPw = ""
                                                restoreLocalPw2 = ""
                                            } else {
                                                restoreMsg = err
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !restoring,
                            colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
                        ) { Text(if (restoring) "恢复中…" else "恢复") }
                    }
                }
            }
        }
    }
}
