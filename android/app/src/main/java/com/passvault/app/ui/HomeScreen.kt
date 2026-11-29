package com.passvault.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.App
import com.passvault.app.data.VaultItem
import com.passvault.app.ui.PwGen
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
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import kotlin.math.roundToInt

private val NAV_ITEMS = listOf(
    Triple("🔑", "密码", 0),
    Triple("📝", "笔记", 1),
    Triple("🎲", "生成器", 2),
    Triple("⚙", "设置", 3),
)

/** 密码 tab 只显示 password 类型，其余归「笔记」tab */
val NOTES_TYPES = listOf("panel", "vps", "domain", "cert", "note", "custom")
val CAT_LABEL = mapOf("all" to "全部", "panel" to "面板", "vps" to "VPS", "domain" to "域名", "cert" to "证书", "note" to "笔记", "custom" to "自定义")

@Composable
fun MainScreen() {
    val tab = App.tab
    Scaffold(
        topBar = {
            TopAppBar(
                title = when (tab) {
                    0 -> "PassVault"
                    1 -> "笔记"
                    2 -> "生成器"
                    else -> "设置"
                },
                actions = {
                    if (tab == 0 || tab == 1) {
                        TextButton(text = "＋ 新增", onClick = { openDefaultForTab() })
                        TextButton(text = "⟳", enabled = !App.syncing, onClick = { App.syncNow(false) })
                    }
                },
            )
        },
        bottomBar = { BottomNav(current = tab, onSelect = { App.tab = it }) },
        floatingActionButton = {
            if (tab == 0 || tab == 1) {
                FloatingActionButton(onClick = { openDefaultForTab() }) {
                    Text("＋", color = MiuixTheme.colorScheme.onPrimary, fontSize = 22.sp)
                }
            }
        },
    ) { padding ->
        when (tab) {
            0 -> PasswordsTab(padding)
            1 -> NotesTab(padding)
            2 -> GeneratorTab(padding)
            else -> SettingsContent(padding)
        }
    }
}

fun openEdit(existing: VaultItem?, type: String = "password") {
    App.editingItem = existing ?: App.newItem(type)
    App.editingIsNew = existing == null
    App.screen = com.passvault.app.Screen.EDIT
}

/** 笔记页新增默认开「笔记」类型（可切其他类型）；密码页默认开「密码」 */
fun openDefaultForTab() {
    openEdit(null, if (App.tab == 1) "note" else "password")
}

@Composable
fun BottomNav(current: Int, onSelect: (Int) -> Unit) {
    Surface(color = MiuixTheme.colorScheme.surface) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(vertical = 5.dp)
        ) {
            NAV_ITEMS.forEach { (emoji, label, idx) ->
                val on = current == idx
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelect(idx) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        emoji,
                        fontSize = 21.sp,
                        modifier = Modifier.alpha(if (on) 1f else 0.45f),
                    )
                    Text(
                        label,
                        fontSize = 11.sp,
                        color = if (on) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncLine() {
    Text(
        App.syncStatus,
        fontSize = 11.5.sp,
        color = MiuixTheme.colorScheme.onBackgroundVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp),
    )
}

@Composable
private fun PasswordsTab(padding: androidx.compose.foundation.layout.PaddingValues) {
    var search by remember { mutableStateOf("") }
    Column(Modifier.padding(padding).fillMaxSize()) {
        TextField(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            label = "🔍 搜索 名称 / 账号 / 网址 / 备注",
            useLabelAsPlaceholder = true,
            singleLine = true,
        )
        SyncLine()
        ItemList(
            modifier = Modifier.weight(1f),
            types = listOf("password"),
            search = search,
            emptyText = "还没有密码条目，点右上角 ＋ 新增",
        )
    }
}

@Composable
private fun NotesTab(padding: androidx.compose.foundation.layout.PaddingValues) {
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    val v = App.vault
    Column(Modifier.padding(padding).fillMaxSize()) {
        TextField(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            label = "🔍 搜索 主机 / 域名 / 服务商 / 备注",
            useLabelAsPlaceholder = true,
            singleLine = true,
        )
        SyncLine()
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val cats = listOf("all") + NOTES_TYPES
            items(cats) { cat ->
                val on = filter == cat
                val count = v?.items?.count { !it.deleted && (cat == "all" || it.type == cat) } ?: 0
                Surface(
                    onClick = { filter = cat },
                    shape = RoundedCornerShape(50),
                    color = if (on) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surface,
                ) {
                    Text(
                        "${CAT_LABEL[cat]} $count",
                        fontSize = 13.sp,
                        color = if (on) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
        ItemList(
            modifier = Modifier.weight(1f),
            types = if (filter == "all") NOTES_TYPES else listOf(filter),
            search = search,
            emptyText = "这里记录 VPS / 面板 / 域名 / 证书等基础设施信息\n点右上角 ＋ 新增",
        )
    }
}

@Composable
private fun ItemList(modifier: Modifier, types: List<String>, search: String, emptyText: String) {
    val clipboard = LocalClipboardManager.current
    fun copy(text: String?) {
        if (text.isNullOrBlank()) return
        clipboard.setText(AnnotatedString(text))
        App.toast("已复制")
    }
    val q = search.trim().lowercase()
    val list = (App.vault?.items ?: emptyList())
        .filter { !it.deleted && types.contains(it.type) }
        .filter {
            q.isBlank() || listOf(it.title, itemSummary(it), it.tags.joinToString(" "), it.fields.values.joinToString(" "))
                .joinToString(" ").lowercase().contains(q)
        }
        .sortedWith(compareByDescending<VaultItem> { it.favorite }.thenByDescending { it.updatedAt })
    if (list.isEmpty()) {
        Column(modifier.fillMaxWidth()) { EmptyView(emptyText) }
        return
    }
    LazyColumn(
        modifier = modifier.overScrollVertical().fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
    ) {
        items(list, key = { it.id }) { item ->
            ItemCard(item, onCopyUser = { copy(item.fields["username"]) }, onCopyPw = { copy(item.fields["password"]) })
        }
    }
}

@Composable
private fun ItemCard(item: VaultItem, onCopyUser: () -> Unit, onCopyPw: () -> Unit) {
    val meta = TypeDefs.of(item.type)
    val summary = itemSummary(item)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        onClick = {
            App.detailId = item.id
            App.screen = com.passvault.app.Screen.DETAIL
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TypeBadge(meta)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.favorite) {
                        Text(" ★", color = Color(0xFFF5A623), fontSize = 14.sp)
                    }
                }
                if (summary.isNotBlank()) {
                    Text(
                        summary,
                        fontSize = 12.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (!item.fields["totpSecret"].isNullOrBlank()) {
                    TotpChip(secret = item.fields["totpSecret"]!!, modifier = Modifier.padding(top = 5.dp))
                }
            }
            if (!item.fields["username"].isNullOrBlank()) {
                IconButton(onClick = onCopyUser) { Text("👤", fontSize = 15.sp) }
            }
            if (!item.fields["password"].isNullOrBlank()) {
                IconButton(onClick = onCopyPw) { Text("🔑", fontSize = 15.sp) }
            }
            IconButton(onClick = { App.toggleFavorite(item.id) }) {
                Text(
                    if (item.favorite) "★" else "☆",
                    fontSize = 16.sp,
                    color = if (item.favorite) Color(0xFFF5A623) else MiuixTheme.colorScheme.onSurfaceVariantActions
                )
            }
        }
    }
}

@Composable
private fun GeneratorTab(padding: androidx.compose.foundation.layout.PaddingValues) {
    var len by remember { mutableIntStateOf(16) }
    var upper by remember { mutableStateOf(true) }
    var lower by remember { mutableStateOf(true) }
    var digits by remember { mutableStateOf(true) }
    var symbols by remember { mutableStateOf(false) }
    var exclude by remember { mutableStateOf(true) }
    var current by remember { mutableStateOf(PwGen.gen(16, PwGen.Opt())) }
    val clipboard = LocalClipboardManager.current

    fun regen() {
        current = PwGen.gen(len, PwGen.Opt(upper, lower, digits, symbols, exclude))
    }

    Column(
        modifier = Modifier
            .padding(padding)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Card(modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    current,
                    fontSize = 18.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MiuixTheme.colorScheme.primary,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 10.dp)
                ) {
                    Button(onClick = { regen() }, modifier = Modifier.weight(1f)) { Text("⟳ 重新生成") }
                    Button(
                        onClick = {
                            clipboard.setText(AnnotatedString(current))
                            App.toast("已复制")
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) { Text("📋 复制") }
                }
            }
        }
        Text("长度：$len", fontSize = 13.sp, color = MiuixTheme.colorScheme.onBackgroundVariant, modifier = Modifier.padding(top = 14.dp))
        Slider(
            value = len.toFloat(),
            onValueChange = { v ->
                len = v.roundToInt().coerceIn(6, 64)
                regen()
            },
            valueRange = 6f..64f,
            steps = 57,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 4.dp)) {
            GenOpt("大写 A-Z", upper) { upper = it; regen() }
            GenOpt("小写 a-z", lower) { lower = it; regen() }
            GenOpt("数字 0-9", digits) { digits = it; regen() }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 4.dp)) {
            GenOpt("符号 !@#$", symbols) { symbols = it; regen() }
            GenOpt("去掉易混淆", exclude) { exclude = it; regen() }
        }
    }
}

@Composable
private fun GenOpt(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(state = androidx.compose.ui.state.ToggleableState(checked), onClick = { onChange(!checked) })
        Text(label, fontSize = 12.5.sp, color = MiuixTheme.colorScheme.onSurface)
    }
}
