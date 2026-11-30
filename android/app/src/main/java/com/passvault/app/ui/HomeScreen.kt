package com.passvault.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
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
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.extra.SuperSwitch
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
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = when (tab) {
                        0 -> "PassVault"
                        // 笔记页自带大标题，顶栏留空避免重复
                        1 -> ""
                        2 -> "生成器"
                        else -> "设置"
                    },
                    actions = {
                        if (tab == 0) {
                            TextButton(text = "＋ 新增", onClick = { openDefaultForTab() })
                        }
                        if (tab == 0 || tab == 1) {
                            TextButton(text = "⟳", enabled = !App.syncing && !App.bwPulling, onClick = { App.syncAll() })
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
        // 底部弹层详情（照账号本子）：压暗列表，圆角面板从底部滑出
        App.detailId?.let { id ->
            DetailSheet(itemId = id, onDismiss = { App.detailId = null })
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
    var only2fa by remember { mutableStateOf(false) }
    val v = App.vault
    val total = v?.items?.count { !it.deleted && it.type == "password" } ?: 0
    val totpCount = v?.items?.count { !it.deleted && it.type == "password" && !it.fields["totpSecret"].isNullOrBlank() } ?: 0
    Column(Modifier.padding(padding).fillMaxSize()) {
        TextField(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            label = "🔍 搜索 名称 / 账号 / 网址 / 备注",
            useLabelAsPlaceholder = true,
            singleLine = true,
        )
        // 分类：全部 / 2FA（动态验证码一键全览）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        ) {
            FilterChip2(label = "全部 · $total", selected = !only2fa, onClick = { only2fa = false })
            FilterChip2(label = "🔐 2FA · $totpCount", selected = only2fa, onClick = { only2fa = true })
        }
        SyncLine()
        ItemList(
            modifier = Modifier.weight(1f),
            types = listOf("password"),
            search = search,
            only2fa = only2fa,
            emptyText = if (only2fa) "还没有绑定两步验证的条目，编辑条目时可填入 2FA 密钥" else "还没有密码条目，点右上角 ＋ 新增",
        )
    }
}

@Composable
private fun FilterChip2(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surface,
        modifier = Modifier.clickable { onClick() },
    ) {
        Text(
            label,
            fontSize = 12.5.sp,
            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun NotesTab(padding: androidx.compose.foundation.layout.PaddingValues) {
    var searchOn by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var onlyFav by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(0) } // 0=最近更新 1=创建时间 2=标题
    var showFilterDialog by remember { mutableStateOf(false) }
    var showMoreDialog by remember { mutableStateOf(false) }
    val v = App.vault

    val titleText = when {
        onlyFav -> "收藏"
        filter != "all" -> CAT_LABEL[filter] ?: "全部"
        else -> "全部"
    }

    Column(Modifier.padding(padding).fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                titleText,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Surface(shape = RoundedCornerShape(50), color = MiuixTheme.colorScheme.surface) {
                Row(Modifier.padding(horizontal = 4.dp)) {
                    IconButton(onClick = { showFilterDialog = true }) { Text("📁", fontSize = 16.sp) }
                    IconButton(onClick = { searchOn = !searchOn; if (!searchOn) search = "" }) { Text("🔍", fontSize = 15.sp) }
                    IconButton(onClick = { showMoreDialog = true }) {
                        Text("⋮", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (searchOn) {
            TextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                label = "🔍 搜索 主机 / 域名 / 服务商 / 备注",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
        }
        SyncLine()
        NoteGrid(
            modifier = Modifier.weight(1f),
            filter = filter,
            search = search,
            onlyFav = onlyFav,
            sort = sort,
        )
    }

    // 分类筛选
    SuperDialog(show = showFilterDialog, title = "筛选分类", onDismissRequest = { showFilterDialog = false }) {
        Column {
            val cats = listOf("all") + NOTES_TYPES
            cats.forEach { cat ->
                val on = filter == cat && !onlyFav
                val count = v?.items?.count { !it.deleted && (cat == "all" || it.type == cat) } ?: 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            filter = cat
                            onlyFav = false
                            showFilterDialog = false
                        }
                        .padding(vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (cat == "all") "全部" else "${TypeDefs.of(cat).emoji} ${CAT_LABEL[cat]}",
                        fontSize = 15.sp,
                        color = if (on) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "$count",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    if (on) Text(" ✓", color = MiuixTheme.colorScheme.primary, fontSize = 14.sp)
                }
            }
        }
    }

    // 更多（只看收藏 / 排序）
    SuperDialog(show = showMoreDialog, title = "显示选项", onDismissRequest = { showMoreDialog = false }) {
        Column {
            SuperSwitch(
                title = "只看收藏",
                summary = "仅显示带 ★ 的条目",
                checked = onlyFav,
                onCheckedChange = { onlyFav = it },
            )
            Text(
                "排序方式",
                fontSize = 12.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
            )
            listOf("最近更新", "创建时间", "按标题").forEachIndexed { i, label ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { sort = i; showMoreDialog = false }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        label,
                        fontSize = 15.sp,
                        color = if (sort == i) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (sort == i) Text(" ✓", color = MiuixTheme.colorScheme.primary, fontSize = 14.sp)
                }
            }
        }
    }
}

/** 笔记页：双列瀑布流卡片 */
@Composable
private fun NoteGrid(
    modifier: Modifier,
    filter: String,
    search: String,
    onlyFav: Boolean,
    sort: Int,
) {
    val q = search.trim().lowercase()
    val types = if (filter == "all") NOTES_TYPES else listOf(filter)
    val list = (App.vault?.items ?: emptyList())
        .filter { !it.deleted && types.contains(it.type) }
        .filter { !onlyFav || it.favorite }
        .filter {
            q.isBlank() || listOf(
                it.title,
                itemSummary(it),
                it.tags.joinToString(" "),
                it.fields.values.joinToString(" "),
            ).joinToString(" ").lowercase().contains(q)
        }
        .sortedWith(
            when (sort) {
                1 -> compareByDescending<VaultItem> { it.createdAt }
                2 -> compareBy<VaultItem> { it.title }
                else -> compareByDescending<VaultItem> { it.favorite }.thenByDescending { it.updatedAt }
            }
        )
    if (list.isEmpty()) {
        Column(modifier.fillMaxWidth()) {
            EmptyView("这里记录 VPS / 面板 / 域名 / 证书等基础设施信息\n点右下角 ＋ 新增")
        }
        return
    }
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(2),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalItemSpacing = 10.dp,
    ) {
        items(list, key = { it.id }) { item ->
            NoteCard(item)
        }
    }
}

/** 参照截图的笔记卡片：图标 + 标题 + 字段预览 + 日期/收藏角标 */
@Composable
private fun NoteCard(item: VaultItem) {
    val meta = TypeDefs.of(item.type)
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            App.detailId = item.id
        },
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TypeBadge(meta, size = 30.dp, fontSize = 13)
                Text(
                    item.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 9.dp),
                )
            }
            val lines = previewLines(item)
            if (lines.isNotEmpty()) {
                Column(Modifier.padding(top = 8.dp)) {
                    lines.take(5).forEach { ln ->
                        Text(
                            ln,
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                    if (lines.size > 5) {
                        Text("…", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                        .format(java.util.Date(item.updatedAt)),
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Box(Modifier.weight(1f))
                if (item.favorite) {
                    Text("★", color = Color(0xFFF5A623), fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun ItemList(modifier: Modifier, types: List<String>, search: String, emptyText: String, only2fa: Boolean = false) {
    val clipboard = LocalClipboardManager.current
    fun copy(text: String?) {
        if (text.isNullOrBlank()) return
        clipboard.setText(AnnotatedString(text))
        App.toast("已复制")
    }
    val q = search.trim().lowercase()
    val list = (App.vault?.items ?: emptyList())
        .filter { !it.deleted && types.contains(it.type) }
        .filter { !only2fa || !it.fields["totpSecret"].isNullOrBlank() }
        .filter {
            q.isBlank() || listOf(it.title, itemSummary(it), it.tags.joinToString(" "), it.fields.values.joinToString(" "))
                .joinToString(" ").lowercase().contains(q)
        }
        .sortedWith(compareByDescending<VaultItem> { it.favorite }.thenByDescending { it.updatedAt })
    if (list.isEmpty()) {
        Column(modifier.fillMaxWidth()) { EmptyView(emptyText) }
        return
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scrolling = listState.isScrollInProgress
    LazyColumn(
        state = listState,
        modifier = modifier.overScrollVertical().fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
    ) {
        items(list, key = { it.id }) { item ->
            ItemCard(
                item,
                scrolling = scrolling,
                onCopyUser = { copy(item.fields["username"]) },
                onCopyPw = { copy(item.fields["password"]) },
            )
        }
    }
}

@Composable
private fun ItemCard(item: VaultItem, scrolling: Boolean, onCopyUser: () -> Unit, onCopyPw: () -> Unit) {
    val meta = TypeDefs.of(item.type)
    val summary = itemSummary(item)
    val favicon = rememberFavicon(item.fields["url"], item.fields["address"], item.fields["host"], enabled = !scrolling)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        onClick = {
            App.detailId = item.id
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SiteIcon(icon = favicon, size = 42.dp) { TypeBadge(meta) }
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
            IconButton(onClick = {
                App.toggleFavorite(item.id)
                App.toast(if (item.favorite) "已收藏，会排在最前" else "已取消收藏")
            }) {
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
