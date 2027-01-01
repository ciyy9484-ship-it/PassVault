package com.passvault.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.App
import com.passvault.app.data.AppBindings
import com.passvault.app.data.JsText
import com.passvault.app.data.VaultItem
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 详情页行类型 */
internal enum class RowKind { TEXT, SECRET, URL, DATE }

/** 照「账号本子」：标签在上值在下，行序 账号→密码→网址→…→备注→动态密码→标签→最后修改日期 */
internal data class DetailRow(val label: String, val value: String, val kind: RowKind)

/**
 * 底部弹层详情（照「账号本子」）：列表压暗垫底，圆角面板从底部滑出。
 * 在 MainScreen 最上层渲染；点遮罩/返回键/删除后关闭。
 */
@Composable
fun DetailSheet(itemId: String, onDismiss: () -> Unit) {
    val item: VaultItem? = App.vault?.items?.find { it.id == itemId && !it.deleted }

    var shown by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var previewAtt by remember { mutableStateOf<com.passvault.app.data.NoteAtts.Att?>(null) }
    LaunchedEffect(Unit) { shown = true }
    fun close() {
        if (!closing) {
            closing = true
            shown = false
        }
    }
    LaunchedEffect(closing) {
        if (closing) {
            delay(240)
            onDismiss()
        }
    }
    LaunchedEffect(item) {
        if (item == null) close() // 条目被外部删除等场景
    }

    BackHandler(enabled = !closing) { close() }

    Box(Modifier.fillMaxSize()) {
        // 遮罩
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.matchParentSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .clickable(indication = null, interactionSource = remember {
                        androidx.compose.foundation.interaction.MutableInteractionSource()
                    }) { close() },
            )
        }
        // 底部圆角面板（宽屏限宽居中，平板上不拉满整屏）
        AnimatedVisibility(
            visible = shown,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 640.dp),
        ) {
            if (item != null) {
                SheetContent(
                    item = item,
                    onDismiss = { close() },
                    onRequestDelete = { showDelete = true },
                    onPreviewImage = { previewAtt = it },
                )
            }
        }
        // 删除确认（手写层：弹层 Box 在 miuix Scaffold 之外，SuperDialog 不会渲染）
        if (showDelete && item != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x88000000))
                    .clickable(indication = null, interactionSource = remember {
                        androidx.compose.foundation.interaction.MutableInteractionSource()
                    }) { showDelete = false },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(vaultPalette().card)
                        .padding(20.dp),
                ) {
                    Text("删除条目", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "确定删除「${dialogTitle(item.title)}」吗？删除会同步到其他设备。",
                        fontSize = 13.5.sp,
                        color = vaultPalette().muted,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 16.dp)) {
                        Button(
                            onClick = { showDelete = false },
                            modifier = Modifier.weight(1f),
                        ) { Text("取消") }
                        Button(
                            onClick = {
                                showDelete = false
                                close()
                                App.deleteItem(item.id)
                                App.toast("已删除")
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(color = vaultPalette().danger, contentColor = vaultContrastForeground(vaultPalette().danger)),
                        ) { Text("删除") }
                    }
                }
            }
        }
        // 图片附件：应用内全屏查看，不跳外部应用
        previewAtt?.let { att ->
            NoteAttachmentViewer(att = att, onDismiss = { previewAtt = null })
        }
    }
}

/** 笔记图片附件的应用内查看器：全屏黑底，支持双指缩放/拖动，点空白处、关闭按钮或返回键退出 */
@Composable
private fun NoteAttachmentViewer(att: com.passvault.app.data.NoteAtts.Att, onDismiss: () -> Unit) {
    var bmp by remember(att.id) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var failed by remember(att.id) { mutableStateOf(false) }
    var scale by remember(att.id) { mutableFloatStateOf(1f) }
    var offset by remember(att.id) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(att.id) {
        val loaded = withContext(Dispatchers.IO) {
            com.passvault.app.data.NoteFiles.read(App.appContext, att.id)?.let { bytes ->
                runCatching {
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            }
        }
        bmp = loaded
        failed = loaded == null
    }
    BackHandler { onDismiss() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF2000000))
            .pointerInput(att.id) {
                detectTapGestures(onTap = { onDismiss() })
            }
            .pointerInput(att.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 5f)
                    offset = if (scale > 1f) offset + pan else Offset.Zero
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bmp
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = att.name,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                contentScale = ContentScale.Fit,
            )
        } else {
            Text(
                if (failed) "无法打开这张图片" else "图片加载中…",
                color = Color.White,
                fontSize = 14.sp,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                att.name,
                color = Color.White,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                VaultGlyph(VaultIcon.Clear, Color.White)
            }
        }
    }
}

internal fun detailRows(item: VaultItem): List<DetailRow> {
    return buildList {
        val f = item.fields
        fun add(label: String, key: String, kind: RowKind = RowKind.TEXT) {
            val v = f[key] ?: return
            // 判空同扩展 detailRows：String(v).trim() === ''（JS 空白集）
            if (JsText.isBlank(v)) return
            add(DetailRow(label, v, kind))
        }
        if (item.type != "custom") {
            when (item.type) {
                "card" -> {
                    add("发卡银行", "bank")
                    add("卡号", "cardNumber", RowKind.SECRET)
                    add("持卡人", "cardholder")
                    add("有效期", "expiry")
                    add("安全码（CVV）", "cvv", RowKind.SECRET)
                    add("取款密码", "pin", RowKind.SECRET)
                }
                "bank" -> {
                    add("银行", "bank")
                    add("账户名称", "accountName")
                    add("账号", "accountNumber", RowKind.SECRET)
                    add("开户网点", "branch")
                }
                "identity" -> {
                    add("证件类型", "documentType")
                    add("姓名", "fullName")
                    add("证件号码", "documentNumber", RowKind.SECRET)
                    add("签发机构", "issuedBy")
                }
            }
            add("账号", "username")
            add("密码", "password", RowKind.SECRET)
            add("网址", "url", RowKind.URL)
            add("主机", "host")
            add("端口", "port")
            add("服务商", "provider")
            add("域名", "domain")
            add("注册商", "registrar")
            add("DNS", "dnsProvider")
            add("签发机构", "issuer")
            add("SSH 私钥", "key", RowKind.SECRET)
            add("到期", "expiresAt", RowKind.DATE)
            if (item.type != "note") add("备注", "notes")
        } else {
            // 自定义条目（含导入的银行卡/身份信息）也可能带备注
            add("备注", "notes")
        }
        item.entries.filter { !JsText.isBlank(it.key) }.forEach {
            add(DetailRow(it.key, it.value, if (it.secret) RowKind.SECRET else RowKind.TEXT))
        }
    }
}

@Composable
private fun SheetContent(
    item: VaultItem,
    onDismiss: () -> Unit,
    onRequestDelete: () -> Unit,
    onPreviewImage: (com.passvault.app.data.NoteAtts.Att) -> Unit,
) {
    val dataVersion = App.dataVersion // 收藏切换后驱动 ❤️/🤍 刷新
    val clipboard = LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current

    fun copy(text: String, sensitive: Boolean = false) {
        val ok = if (sensitive) copySensitive(context, text) else {
            runCatching { clipboard.setText(AnnotatedString(text)) }.isSuccess
        }
        App.toast(if (ok) "已复制" else "复制失败，请重试")
    }

    val rows = detailRows(item)
    val hasTotp = !JsText.isBlank(item.fields["totpSecret"])
    val dl = rows.firstOrNull { it.kind == RowKind.DATE && daysLeft(it.value) != null }?.let { daysLeft(it.value) }

    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.82f).dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxSheetHeight)
            .clip(VaultStyle.sheet)
            .background(vaultPalette().card)
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        // 抓手条
        Box(
            modifier = Modifier
                .padding(top = 8.dp, bottom = 4.dp)
                .align(Alignment.CenterHorizontally)
                .background(vaultPalette().muted.copy(alpha = 0.25f))
                .padding(horizontal = 18.dp, vertical = 2.dp)
                .align(Alignment.CenterHorizontally),
        ) {}
        // 标题 + 编辑/收藏/删除 同一行
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 6.dp),
        ) {
            Text(
                detailDisplay(item.title).ifEmpty { "未命名" },
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = vaultPalette().text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            VaultAction(VaultIcon.Edit, "编辑条目", onClick = {
                App.editingItem = item.copy(
                    fields = item.fields.toMutableMap(),
                    entries = item.entries.toMutableList(),
                    tags = item.tags.toList(),
                )
                App.editingIsNew = false
                App.beginNoteEdit(App.editingItem!!)
                App.screen = com.passvault.app.Screen.EDIT
            })
            IconButton(onClick = {
                App.toggleFavorite(item.id)
                App.toast(if (item.favorite) "已收藏" else "已取消收藏")
            }) {
                Text(
                    if (item.favorite) "❤️" else "🤍",
                    fontSize = 16.sp,
                )
            }
            VaultAction(VaultIcon.Trash, "删除条目", tint = vaultPalette().danger, onClick = onRequestDelete)
        }
        // 绑定应用：图标 + 应用名（点击打开应用）
        AppBindings.packageOf(item)?.let { pkg ->
            val appCtx = androidx.compose.ui.platform.LocalContext.current
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) {
                        if (!AppBindings.launch(appCtx, pkg)) App.toast("无法打开应用")
                    }
                    .padding(vertical = 6.dp, horizontal = 2.dp),
            ) {
                BoundAppIcon(pkg, size = 26.dp)
                Text(
                    AppBindings.labelOf(appCtx, pkg, item.fields[AppBindings.FIELD_LABEL]),
                    fontSize = 14.sp,
                    color = vaultPalette().accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                VaultGlyph(VaultIcon.Next, vaultPalette().muted, Modifier.size(14.dp))
            }
        }
        // 字段行
        rows.forEach { r ->
            DetailFieldRow(
                itemId = item.id,
                row = r,
                onCopy = { copy(r.value, sensitive = r.kind == RowKind.SECRET) },
                onOpenUrl = {
                    // 只允许 http/https：startsWith("http") 会把 httpevil:// 这类自定义 scheme
                    // 也放过去，命中已安装应用的 scheme 过滤器
                    val raw = r.value
                    val isWeb = raw.startsWith("http://", true) || raw.startsWith("https://", true)
                    val u = if (isWeb) raw else "https://$raw"
                    runCatching {
                        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            .let { App.appContext.startActivity(it) }
                    }.onFailure { App.toast("无法打开链接") }
                },
            )
        }
        // 附件（文件/图片/文档）
        val atts = com.passvault.app.data.NoteAtts.parse(item.fields["atts"])
        if (atts.isNotEmpty()) {
            DetailLabel("附件")
            atts.forEach { att ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (com.passvault.app.data.NoteFiles.isImage(att.name)) {
                                // 图片附件在应用内全屏查看，不跳外部应用
                                onPreviewImage(att)
                            } else {
                                // 解密要读整个附件：放 IO 线程，大文件不会卡住点击
                                App.scope.launch {
                                    val intent = withContext(Dispatchers.IO) {
                                        runCatching {
                                            android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                                                setDataAndType(
                                                    com.passvault.app.data.NoteFiles.providerUri(App.appContext, att.id, att.name),
                                                    com.passvault.app.data.NoteFiles.mimeOf(att.name),
                                                )
                                                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                        }.getOrNull()
                                    }
                                    val opened = intent != null && runCatching { App.appContext.startActivity(intent) }.isSuccess
                                    if (!opened) App.toast("无法打开此附件")
                                }
                            }
                        }
                        .padding(vertical = 6.dp),
                ) {
                    VaultGlyph(VaultIcon.Attach, vaultPalette().accent)
                    Text(
                        att.name,
                        fontSize = 14.sp,
                        color = vaultPalette().accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                }
            }
        }
        if (item.type == "note" && !item.fields["content"].isNullOrBlank()) {
            DetailLabel("备注")
            VaultCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            ) {
                // SelectionContainer：长按可选择文本（系统复制菜单）
                androidx.compose.foundation.text.selection.SelectionContainer {
                    MdRich(
                        detailDisplay(item.fields["content"]!!),
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val ok = copySensitive(context, item.fields["content"]!!)
                        App.toast(
                            if (ok) "全文已复制（${com.passvault.app.data.Prefs.clipClearSec(context)} 秒后自动清除）"
                            else "复制失败，请重试"
                        )
                    }
                    .padding(vertical = 6.dp),
            ) {
                VaultGlyph(VaultIcon.Copy, vaultPalette().accent)
                Text(
                    "复制全文",
                    fontSize = 13.sp,
                    color = vaultPalette().accent,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        // 动态密码（绿色、点击复制）
        if (hasTotp) {
            TotpDetailRow(secret = item.fields["totpSecret"]!!, onCopy = { code ->
                copySensitive(context, code)
                App.toast("已复制验证码 $code")
            })
        }
        // 标签
        if (item.tags.isNotEmpty()) {
            DetailLabel("标签")
            Text(
                item.tags.joinToString("  ") { "#$it" },
                fontSize = 15.sp,
                color = vaultPalette().accent,
                modifier = Modifier.padding(top = 3.dp, bottom = 8.dp),
            )
        }
        // Bitwarden 关联状态：带 bwId 的才是和 Bitwarden 关联的那一条（重复时认这条）
        DetailLabel("Bitwarden")
        val bwId = item.fields["bwId"]
        val bwSession = App.bwHasSession()
        Text(
            when {
                bwId.isNullOrBlank() -> "未关联（只在 PassVault 本机）"
                !bwSession -> "Bitwarden 未登录（此条曾关联，重新登录后恢复同步）"
                item.fields["bwDeleted"] == "1" -> "已关联 · Bitwarden 侧还在回收站"
                !item.fields["bwDirty"].isNullOrBlank() -> "已关联 · 有修改待推送到 Bitwarden"
                else -> "🔗 已关联 Bitwarden"
            },
            fontSize = 13.5.sp,
            color = if (bwId.isNullOrBlank() || !bwSession) vaultPalette().muted
            else vaultPalette().accent,
            modifier = Modifier.padding(top = 3.dp),
        )
        if (dl != null && dl <= 30) {
            Text(
                if (dl < 0) "⚠ 已过期 ${-dl} 天" else "⚠ ${dl} 天后到期",
                color = Color(0xFFE64A19),
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
        if (rows.isEmpty() && !hasTotp && atts.isEmpty() && !(item.type == "note" && !item.fields["content"].isNullOrBlank())) {
            EmptyView("此条目暂无内容")
        }
        // 最后修改日期
        DetailLabel("最后修改日期")
        Text(
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                .format(java.util.Date(item.updatedAt)),
            fontSize = 15.sp,
            color = vaultPalette().text,
            modifier = Modifier.padding(top = 3.dp),
        )
        // 密码修改历史（最近 8 条，只展示修改密码）
        val hist = com.passvault.app.data.History.parse(item.fields["history"])
        if (hist.isNotEmpty()) {
            DetailLabel("密码修改记录")
            Column(Modifier.padding(top = 3.dp)) {
                hist.take(8).forEach { h ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 2.dp),
                    ) {
                        Text(
                            java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
                                .format(java.util.Date(h.t)),
                            fontSize = 12.sp,
                            color = vaultPalette().muted,
                            fontFamily = FontFamily.Monospace,
                        )
                        Text(
                            "  " + h.a + (h.old?.let { "（原：$it）" } ?: ""),
                            fontSize = 13.sp,
                            color = vaultPalette().text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        SpacerHeight(12.dp)
    }

}

@Composable
private fun SpacerHeight(dp: androidx.compose.ui.unit.Dp) {
    androidx.compose.foundation.layout.Spacer(Modifier.height(dp))
}

@Composable
private fun DetailLabel(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = vaultPalette().muted,
        modifier = Modifier.padding(top = 14.dp),
    )
}

/**
 * 详情页显示文本上限（Unicode 码点，对齐扩展 types.detailDisplay，共享向量 interop/detail-display-cases.json）：
 * 超长字段/笔记正文只显示前 [DETAIL_MAX_CHARS] 个字符 + …，避免 Compose 对 1MB 字符串做文本布局时
 * 主线程卡死（ANR）和 native 内存暴涨；复制仍使用完整原值。
 */
internal const val DETAIL_MAX_CHARS = 2000

internal fun detailDisplay(value: String): String {
    if (value.isEmpty()) return value
    val cps = value.codePoints().toArray()
    if (cps.size <= DETAIL_MAX_CHARS) return value
    return String(cps, 0, DETAIL_MAX_CHARS) + "…"
}

/** 普通字段行：标签在上、值在下；点值复制；网址行可打开浏览器 */
@Composable
private fun DetailFieldRow(itemId: String, row: DetailRow, onCopy: () -> Unit, onOpenUrl: () -> Unit) {
    // 切换条目或字段值变化时重新隐藏，不沿用先前的明文显示状态。
    var revealed by remember(itemId, row.label, row.value) { mutableStateOf(false) }
    DetailLabel(row.label)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                when (row.kind) {
                    RowKind.URL -> onOpenUrl()
                    else -> if (row.kind == RowKind.SECRET && !revealed) {
                        // 未显示的密码先点一下展示，再点复制
                        revealed = true
                    } else onCopy()
                }
            }
            .padding(top = 3.dp, bottom = 2.dp),
    ) {
        Text(
            if (row.kind == RowKind.SECRET && !revealed) "••••••" else detailDisplay(row.value),
            fontSize = 15.5.sp,
            fontFamily = if (row.kind == RowKind.SECRET) FontFamily.Monospace else FontFamily.Default,
            color = if (row.kind == RowKind.URL) vaultPalette().accent else vaultPalette().text,
            maxLines = if (row.kind == RowKind.SECRET) 1 else 6,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(vertical = 4.dp),
        )
        if (row.kind == RowKind.SECRET) {
            VaultAction(VaultIcon.Eye, if (revealed) "隐藏" else "显示") { revealed = !revealed }
        }
        if (row.kind == RowKind.URL) {
            VaultAction(VaultIcon.Copy, "复制", onClick = onCopy)
        }
    }
}

/** 动态密码行：绿色实时验证码 + 倒计时，点击复制 */
@Composable
private fun TotpDetailRow(secret: String, onCopy: (String) -> Unit) {
    val tick = TotpTicker.tick
    val window = remember(secret) { mutableStateOf(-1L) }
    var code by remember { mutableStateOf("······") }
    LaunchedEffect(secret, tick) {
        if (tick < 0) return@LaunchedEffect
        val w = (System.currentTimeMillis() / 1000) / 30
        if (w != window.value || code == "······") {
            window.value = w
            code = com.passvault.app.crypto.Totp.code(secret) ?: "无效密钥"
        }
    }
    DetailLabel("动态密码")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = code.isNotBlank() && code != "······" && code != "无效密钥") { onCopy(code) }
            .padding(top = 3.dp),
    ) {
        Text(
            code,
            fontSize = 20.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF2E9E5B),
            modifier = Modifier.weight(1f).padding(vertical = 4.dp),
        )
        Text(
            "${tick}s",
            fontSize = 12.sp,
            color = vaultPalette().muted,
        )
    }
}
