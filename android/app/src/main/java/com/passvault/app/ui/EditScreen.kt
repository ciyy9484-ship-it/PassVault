package com.passvault.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.App
import com.passvault.app.Screen
import com.passvault.app.data.FieldEntry
import com.passvault.app.data.VaultItem
import com.passvault.app.ui.PwGen
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.FloatingActionButton
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class Kind { TEXT, MULTILINE, DATE, PASSWORD }

private data class FieldDef(val key: String, val label: String, val kind: Kind)

private val typeFields: Map<String, List<FieldDef>> = mapOf(
    "password" to listOf(
        FieldDef("username", "用户名 / 邮箱", Kind.TEXT),
        FieldDef("password", "密码", Kind.PASSWORD),
        FieldDef("totpSecret", "2FA 密钥（TOTP Base32，如 JBSWY3DPEHPK3PXP）", Kind.TEXT),
        FieldDef("url", "网址", Kind.TEXT),
        FieldDef("notes", "备注", Kind.MULTILINE),
    ),
    "panel" to listOf(
        FieldDef("url", "面板地址", Kind.TEXT),
        FieldDef("username", "用户名", Kind.TEXT),
        FieldDef("password", "密码", Kind.PASSWORD),
        FieldDef("totpSecret", "2FA 密钥（TOTP Base32）", Kind.TEXT),
        FieldDef("notes", "备注", Kind.MULTILINE),
    ),
    "vps" to listOf(
        FieldDef("host", "IP / 主机名", Kind.TEXT),
        FieldDef("port", "SSH 端口", Kind.TEXT),
        FieldDef("username", "用户名", Kind.TEXT),
        FieldDef("password", "密码", Kind.PASSWORD),
        FieldDef("key", "SSH 私钥", Kind.MULTILINE),
        FieldDef("provider", "服务商", Kind.TEXT),
        FieldDef("expiresAt", "到期日期（YYYY-MM-DD）", Kind.DATE),
        FieldDef("notes", "备注", Kind.MULTILINE),
    ),
    "domain" to listOf(
        FieldDef("domain", "域名", Kind.TEXT),
        FieldDef("registrar", "注册商", Kind.TEXT),
        FieldDef("expiresAt", "到期日期（YYYY-MM-DD）", Kind.DATE),
        FieldDef("dnsProvider", "DNS 服务商", Kind.TEXT),
        FieldDef("notes", "备注", Kind.MULTILINE),
    ),
    "cert" to listOf(
        FieldDef("domain", "证书域名", Kind.TEXT),
        FieldDef("issuer", "签发机构", Kind.TEXT),
        FieldDef("expiresAt", "到期日期（YYYY-MM-DD）", Kind.DATE),
        FieldDef("notes", "备注", Kind.MULTILINE),
    ),
)

@Composable
fun EditScreen() {
    val item: VaultItem = App.editingItem ?: run {
        App.screen = Screen.HOME
        return
    }
    val isNew = App.editingIsNew

    var type by remember { mutableStateOf(item.type) }
    var title by remember { mutableStateOf(item.title) }
    val fields = remember { mutableStateMapOf<String, String>().apply { putAll(item.fields) } }
    val entries = remember { mutableStateListOf<FieldEntry>().apply { addAll(item.entries) } }
    var tags by remember { mutableStateOf(item.tags.joinToString(", ")) }
    var fav by remember { mutableStateOf(item.favorite) }

    // 笔记正文（编辑/预览）与底部 Markdown 工具栏
    var mode by remember { mutableIntStateOf(0) } // 0=编辑 1=预览
    var content by remember { mutableStateOf(TextFieldValue(item.fields["content"] ?: "")) }

    var showGen by remember { mutableStateOf(false) }
    var genTarget by remember { mutableStateOf<String?>(null) }
    var showTypeDialog by remember { mutableStateOf(false) }

    fun goBack() {
        // 详情是底部弹层：回到主页时若 detailId 还在会自动重新弹出
        App.screen = Screen.HOME
    }

    fun save() {
        if (title.isBlank()) {
            App.toast("请填写名称")
            return
        }
        // 变更字段清单（必须在任何修改前计算，用于改动历史）
        val changedKeys = mutableListOf<String>()
        if (item.title != title) changedKeys.add("标题")
        fields.forEach { (k, v) ->
            if (item.fields[k] != v && k != "history") {
                changedKeys.add(typeFields[type]?.firstOrNull { it.key == k }?.label ?: k)
            }
        }
        if (type == "note" && item.fields["content"] != content.text) changedKeys.add("内容")
        if (item.tags.joinToString(",") != tags.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(",")) changedKeys.add("标签")

        // 敏感字段单独留痕（附旧值）
        val sensitive = mutableListOf<Pair<String, String?>>()
        if (fields["password"] != item.fields["password"]) sensitive += "修改密码" to item.fields["password"]
        if (fields["username"] != item.fields["username"]) sensitive += "修改账号" to item.fields["username"]
        if (fields["url"] != item.fields["url"]) sensitive += "修改网址" to item.fields["url"]
        if (fields["totpSecret"] != item.fields["totpSecret"]) sensitive += "修改动态密码" to item.fields["totpSecret"]
        if (changedKeys.remove("标签")) sensitive += "修改标签" to item.tags.joinToString("、")

        item.type = type
        item.title = title
        item.fields.clear()
        if (type == "note") {
            fields["content"] = content.text
        }
        item.fields.putAll(fields)
        if (type == "custom") {
            item.entries.clear()
            item.entries.addAll(entries.filter { it.key.isNotBlank() })
        }
        item.tags = tags.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
        item.favorite = fav
        val note = if (changedKeys.isEmpty()) null else "编辑（修改：" + changedKeys.distinct().joinToString("、") + "）"
        App.saveItem(item, isNew, note, sensitive)
        App.screen = Screen.HOME
        App.toast(if (isNew) "已添加" else "已保存")
    }

    /** 在光标处插入 Markdown 片段（有选区时包裹选区） */
    fun insert(before: String, after: String) {
        val start = minOf(content.selection.start, content.selection.end)
        val end = maxOf(content.selection.start, content.selection.end)
        val text = content.text
        val newText = StringBuilder(text)
            .insert(start, before)
            .insert(end + before.length, after)
            .toString()
        content = TextFieldValue(
            text = newText,
            selection = TextRange(start + before.length, end + before.length),
        )
        mode = 0
    }

    // 笔记附件：文件/图片/文档 → 存本地 → 记入 fields["atts"]（KDBX 同步时作为附件带走）
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val attPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val saved = com.passvault.app.data.NoteFiles.save(ctx, uri)
            if (saved == null) {
                App.toast("附件读取失败")
            } else {
                val (id, name) = saved
                fields["atts"] = com.passvault.app.data.NoteAtts.add(fields["atts"], com.passvault.app.data.NoteAtts.Att(id, name))
                App.toast("已添加附件 $name")
            }
        }
    }

    // 笔记插图：选图 → 存本地 → 光标处插入 monica-image:// 引用（KDBX 同步时作为附件带走）
    val imagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            val imageId = com.passvault.app.data.NoteImages.save(App.appContext, uri)
            if (imageId == null) {
                App.toast("图片读取失败")
            } else {
                insert("\n![](${com.passvault.app.data.KdbxVault.IMAGE_REF_PREFIX}$imageId)\n", "")
            }
        }
    }

    BackHandler(enabled = true) { goBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = (if (isNew) "新建" else "编辑") + TypeDefs.of(type).label,
                navigationIcon = {
                    IconButton(onClick = { goBack() }) { Text("←", fontSize = 20.sp) }
                },
                actions = {
                    IconButton(onClick = { fav = !fav }) {
                        Text(
                            if (fav) "♥" else "♡",
                            fontSize = 20.sp,
                            color = if (fav) Color(0xFFF5A623) else MiuixTheme.colorScheme.onSurfaceVariantActions,
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (type == "note" && mode == 0) {
                Surface(color = MiuixTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .imePadding()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        TextButton(text = "≡ 列表", onClick = { insert("- ", "") })
                        TextButton(text = "☑ 任务", onClick = { insert("- [ ] ", "") })
                        TextButton(text = "B", onClick = { insert("**", "**") })
                        TextButton(text = "I", onClick = { insert("*", "*") })
                        TextButton(text = "S̶", onClick = { insert("~~", "~~") })
                        TextButton(text = "` 代码", onClick = { insert("`", "`") })
                        TextButton(text = "― 分隔", onClick = { insert("---\n", "") })
                        TextButton(text = "🔗 链接", onClick = { insert("[文字](", "https://)") })
                        TextButton(
                            text = "📷 图片",
                            onClick = {
                                imagePicker.launch(
                                    androidx.activity.result.PickVisualMediaRequest(
                                        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                                    ),
                                )
                            },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { save() }) {
                Text("✓", color = MiuixTheme.colorScheme.onPrimary, fontSize = 20.sp)
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            // 类型选择胶囊（参照截图2顶部的数据库选择卡）
            Card(
                modifier = Modifier.fillMaxWidth(),
                onClick = if (isNew) { { showTypeDialog = true } } else null,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    TypeBadge(TypeDefs.of(type), size = 36.dp, fontSize = 15)
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp),
                    ) {
                        Text(
                            TypeDefs.of(type).label,
                            fontSize = 15.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            "PassVault · " + if (isNew) "点击切换类型" else "类型",
                            fontSize = 11.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(top = 1.dp),
                        )
                    }
                    if (isNew) {
                        Text("⇕", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            }

            TextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                label = "标题（必填）",
                useLabelAsPlaceholder = true,
                singleLine = true,
                textStyle = if (type == "note")
                    androidx.compose.ui.text.TextStyle(fontSize = 19.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                else androidx.compose.ui.text.TextStyle(fontSize = 15.sp),
            )

            if (type == "note") {
                // 编辑 / 预览 切换
                Row(
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("编辑" to 0, "预览" to 1).forEach { (label, m) ->
                        val on = mode == m
                        Surface(
                            onClick = { mode = m },
                            shape = RoundedCornerShape(50),
                            color = if (on) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surface,
                        ) {
                            Text(
                                label,
                                fontSize = 13.sp,
                                color = if (on) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
                if (mode == 0) {
                    TextField(
                        value = content,
                        onValueChange = { content = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp)
                            .padding(top = 4.dp),
                        label = "记点什么…（支持 Markdown）",
                        useLabelAsPlaceholder = true,
                        singleLine = false,
                    )
                } else {
                    Card(modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp)
                        .padding(top = 8.dp)
                    ) {
                        if (content.text.isBlank()) {
                            Text(
                                "暂无内容",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(14.dp),
                            )
                        } else {
                            MdRich(
                                content.text,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                }
                // 附件列表（文件/图片/文档）
                val atts = com.passvault.app.data.NoteAtts.parse(fields["atts"])
                if (atts.isNotEmpty()) {
                    atts.forEach { att ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                        ) {
                            Text("📄", fontSize = 14.sp)
                            Text(
                                att.name,
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(start = 8.dp),
                            )
                            IconButton(onClick = {
                                com.passvault.app.data.NoteFiles.remove(ctx, att.id)
                                fields["atts"] = com.passvault.app.data.NoteAtts.remove(fields["atts"], att.id)
                            }) { Text("✕", fontSize = 14.sp) }
                        }
                    }
                }
                TextButton(
                    text = "📎 添加附件",
                    onClick = { attPicker.launch("*/*") },
                    modifier = Modifier.padding(top = 6.dp),
                )
            } else {
                typeFields[type]?.forEach { def ->
                    val isPw = def.kind == Kind.PASSWORD
                    Text(def.label, fontSize = 13.sp, color = MiuixTheme.colorScheme.onBackgroundVariant, modifier = Modifier.padding(top = 10.dp))
                    TextField(
                        value = fields[def.key] ?: "",
                        onValueChange = { fields[def.key] = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        singleLine = def.kind != Kind.MULTILINE,
                        visualTransformation = if (isPw) PasswordVisualTransformation() else VisualTransformation.None,
                        keyboardOptions = if (def.kind == Kind.DATE) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                        trailingIcon = when {
                            isPw -> {
                                {
                                    Row {
                                        IconButton(onClick = { fields[def.key] = fields[def.key].orEmpty().ifBlank { PwGen.gen(16, PwGen.Opt()) } }) {
                                            Text("🎲", fontSize = 15.sp)
                                        }
                                        IconButton(onClick = { showGen = true; genTarget = def.key }) {
                                            Text("⚙", fontSize = 15.sp)
                                        }
                                    }
                                }
                            }
                            def.key == "totpSecret" -> {
                                {
                                    IconButton(onClick = {
                                        // 先把当前编辑暂存回 editingItem，扫码回来不丢
                                        item.title = title
                                        item.fields.clear()
                                        item.fields.putAll(fields)
                                        if (type == "note") item.fields["content"] = content.text
                                        App.screen = Screen.QR_SCAN
                                    }) { Text("📷", fontSize = 15.sp) }
                                }
                            }
                            else -> null
                        },
                    )
                }
            }

            if (type == "custom") {
                Text(
                    "自定义字段（勾选「密」的值在详情页默认隐藏）",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                    modifier = Modifier.padding(top = 14.dp),
                )
                entries.forEachIndexed { i, _ ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        Column(Modifier.weight(1f)) {
                            TextField(
                                value = entries[i].key,
                                onValueChange = { entries[i] = entries[i].copy(key = it) },
                                modifier = Modifier.fillMaxWidth(),
                                label = "键",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                            )
                            TextField(
                                value = entries[i].value,
                                onValueChange = { entries[i] = entries[i].copy(value = it) },
                                modifier = Modifier.fillMaxWidth(),
                                label = "值",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                visualTransformation = if (entries[i].secret) PasswordVisualTransformation() else VisualTransformation.None,
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(start = 6.dp)) {
                            Text("密", fontSize = 11.sp, color = MiuixTheme.colorScheme.onBackgroundVariant)
                            Checkbox(
                                state = ToggleableState(entries[i].secret),
                                onClick = { entries[i] = entries[i].copy(secret = !entries[i].secret) },
                            )
                        }
                        IconButton(onClick = { entries.removeAt(i) }) { Text("✕", fontSize = 15.sp) }
                    }
                }
                TextButton(
                    text = "＋ 添加自定义字段",
                    onClick = { entries.add(FieldEntry()) },
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }

            Text("标签（逗号分隔）", fontSize = 13.sp, color = MiuixTheme.colorScheme.onBackgroundVariant, modifier = Modifier.padding(top = 12.dp))
            TextField(
                value = tags,
                onValueChange = { tags = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 10.dp),
                label = "标签1, 标签2",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
        }
    }

    // 类型切换
    SuperDialog(show = showTypeDialog, title = "选择类型", onDismissRequest = { showTypeDialog = false }) {
        Column {
            TypeDefs.all.forEach { m ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (m.type != type) {
                                type = m.type
                                fields.clear()
                                entries.clear()
                                content = TextFieldValue("")
                                mode = 0
                            }
                            showTypeDialog = false
                        }
                        .padding(vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(m.emoji, fontSize = 16.sp)
                    Text(
                        m.label,
                        fontSize = 15.sp,
                        color = if (type == m.type) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp),
                    )
                    if (type == m.type) {
                        Text(" ✓", color = MiuixTheme.colorScheme.primary, fontSize = 14.sp)
                    }
                }
            }
        }
    }

    if (showGen && genTarget != null) {
        PasswordGeneratorDialog(
            show = showGen,
            onDismiss = { showGen = false },
            onUse = { pw ->
                fields[genTarget!!] = pw
                showGen = false
            },
        )
    }
}

@Composable
fun PasswordGeneratorDialog(show: Boolean, onDismiss: () -> Unit, onUse: (String) -> Unit) {
    var len by remember { mutableIntStateOf(16) }
    var upper by remember { mutableStateOf(true) }
    var lower by remember { mutableStateOf(true) }
    var digits by remember { mutableStateOf(true) }
    var symbols by remember { mutableStateOf(false) }
    var exclude by remember { mutableStateOf(true) }
    var current by remember { mutableStateOf(PwGen.gen(16, PwGen.Opt())) }

    fun regen() {
        current = PwGen.gen(len, PwGen.Opt(upper, lower, digits, symbols, exclude))
    }

    SuperDialog(show = show, title = "密码生成器", onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                current,
                fontSize = 16.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                color = MiuixTheme.colorScheme.primary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { regen() }, modifier = Modifier.weight(1f)) { Text("⟳ 重新生成") }
                Button(
                    onClick = { onUse(current) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) { Text("使用") }
            }
            Text("长度：$len", fontSize = 13.sp, color = MiuixTheme.colorScheme.onBackgroundVariant)
            Slider(
                value = len.toFloat(),
                onValueChange = { v ->
                    len = v.roundToInt().coerceIn(6, 64)
                    current = PwGen.gen(len, PwGen.Opt(upper, lower, digits, symbols, exclude))
                },
                valueRange = 6f..64f,
                steps = 57,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Option("大写 A-Z", upper) { upper = it; regen() }
                Option("小写 a-z", lower) { lower = it; regen() }
                Option("数字 0-9", digits) { digits = it; regen() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Option("符号 !@#$", symbols) { symbols = it; regen() }
                Option("去掉易混淆 0O1lI", exclude) { exclude = it; regen() }
            }
        }
    }
}

@Composable
private fun Option(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(state = ToggleableState(checked), onClick = { onChange(!checked) })
        Text(label, fontSize = 12.5.sp, color = MiuixTheme.colorScheme.onSurface)
    }
}
