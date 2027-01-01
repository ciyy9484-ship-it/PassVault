package com.passvault.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.data.AppBindings
import com.passvault.app.data.JsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text

/** 绑定应用图标（圆角方形）；未安装/查不到图标时显示首字母占位 */
@Composable
fun BoundAppIcon(pkg: String, size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var icon by remember(pkg) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(pkg) {
        icon = withContext(Dispatchers.IO) { AppBindings.iconOf(ctx, pkg) }
    }
    val shape = RoundedCornerShape(size * 0.24f)
    val img = icon
    if (img != null) {
        Image(
            bitmap = img,
            contentDescription = "应用图标",
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(shape),
        )
    } else {
        Box(modifier.size(size).clip(shape).background(vaultPalette().soft), contentAlignment = Alignment.Center) {
            Text(
                pkg.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "A",
                fontSize = (size.value * 0.45f).sp,
                fontWeight = FontWeight.SemiBold,
                color = vaultPalette().accent,
            )
        }
    }
}

/** 绑定应用选择器：列出可启动应用（图标 + 名称 + 包名），搜索过滤，点击即绑定；可取消绑定 */
@Composable
fun AppPickerDialog(current: String?, onDismiss: () -> Unit, onPick: (String?, String?) -> Unit) {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf<List<AppBindings.InstalledApp>?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { AppBindings.listLaunchable(ctx) }
    }
    val c = vaultPalette()
    VaultDialog(show = true, title = "绑定应用", onDismissRequest = onDismiss) {
        VaultTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            label = "搜索应用名或包名",
            useLabelAsPlaceholder = true,
            singleLine = true,
        )
        if (current != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { onPick(null, null) }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
            ) {
                VaultGlyph(VaultIcon.Clear, c.muted, Modifier.size(16.dp))
                Text("取消绑定", fontSize = 14.sp, color = c.muted, modifier = Modifier.padding(start = 8.dp))
            }
        }
        val list = apps
        if (list == null) {
            Text("正在读取已安装应用…", fontSize = 13.sp, color = c.muted, modifier = Modifier.padding(vertical = 12.dp))
        } else {
            val q = JsText.trim(query).lowercase()
            val filtered = if (q.isEmpty()) list else list.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
            if (filtered.isEmpty()) {
                Text("没有匹配的应用", fontSize = 13.sp, color = c.muted, modifier = Modifier.padding(vertical = 12.dp))
            } else {
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    filtered.forEach { app ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) { onPick(app.packageName, app.label) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                        ) {
                            BoundAppIcon(app.packageName, size = 34.dp)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(app.label, fontSize = 14.sp, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.packageName, fontSize = 11.sp, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (app.packageName == current) VaultGlyph(VaultIcon.Check, c.accent, Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}
