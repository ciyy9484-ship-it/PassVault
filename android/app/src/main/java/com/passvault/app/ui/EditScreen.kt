package com.passvault.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.extra.SuperSwitch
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
    "note" to listOf(
        FieldDef("content", "内容", Kind.MULTILINE),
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

    var showGen by remember { mutableStateOf(false) }
    var genTarget by remember { mutableStateOf<String?>(null) }

    fun goBack() {
        App.screen = if (!isNew && App.detailId != null) Screen.DETAIL else Screen.HOME
    }

    fun save() {
        if (title.isBlank()) {
            App.toast("请填写名称")
            return
        }
        item.type = type
        item.title = title
        item.fields.clear()
        item.fields.putAll(fields)
        if (type == "custom") {
            item.entries.clear()
            item.entries.addAll(entries.filter { it.key.isNotBlank() })
        }
        item.tags = tags.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
        item.favorite = fav
        App.saveItem(item, isNew)
        App.screen = if (!isNew) Screen.DETAIL else Screen.HOME
        App.toast(if (isNew) "已添加" else "已保存")
    }

    BackHandler(enabled = true) { goBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = if (isNew) "新增条目" else "编辑条目",
                navigationIcon = {
                    IconButton(onClick = { goBack() }) { Text("←", fontSize = 20.sp) }
                },
                actions = {
                    TextButton(text = "保存", onClick = { save() })
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            if (isNew) {
                SmallTitle(text = "选择类型")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TypeDefs.all) { m ->
                        val on = type == m.type
                        Surface(
                            onClick = {
                                type = m.type
                                fields.clear()
                                entries.clear()
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (on) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surface,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(m.emoji, fontSize = 15.sp)
                                Text(
                                    m.label,
                                    fontSize = 13.sp,
                                    color = if (on) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                SmallTitle(text = "类型：${TypeDefs.of(item.type).label}")
            }

            TextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                label = "名称（必填）",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )

            if (type == "custom") {
                SmallTitle(text = "键值对（勾选「密」的值在详情页默认隐藏）")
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
                                visualTransformation = if (entries[i].secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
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
                    text = "＋ 添加键值对",
                    onClick = { entries.add(FieldEntry()) },
                    modifier = Modifier.padding(vertical = 4.dp),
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
                        visualTransformation = if (isPw) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                        keyboardOptions = if (def.kind == Kind.DATE) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                        trailingIcon = if (isPw) {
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
                        } else null,
                    )
                }
            }

            Text("标签（逗号分隔）", fontSize = 13.sp, color = MiuixTheme.colorScheme.onBackgroundVariant, modifier = Modifier.padding(top = 12.dp))
            TextField(
                value = tags,
                onValueChange = { tags = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                label = "工作, 生产环境",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )

            Card(modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp)
            ) {
                SuperSwitch(
                    title = "收藏",
                    summary = "收藏的条目排在最前",
                    checked = fav,
                    onCheckedChange = { fav = it },
                )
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
