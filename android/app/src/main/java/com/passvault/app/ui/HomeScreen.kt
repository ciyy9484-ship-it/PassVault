package com.passvault.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.App
import com.passvault.app.data.NOTES_TYPES
import com.passvault.app.data.NoteSort
import com.passvault.app.data.Prefs
import com.passvault.app.data.VaultItem
import com.passvault.app.ui.PwGen
import kotlinx.coroutines.launch
import sh.calvin.reorderable.DragGestureDetector
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyStaggeredGridState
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
    Triple("⚙", "设置", 2),
)

val CAT_LABEL = mapOf("all" to "全部", "panel" to "面板", "vps" to "VPS", "domain" to "域名", "cert" to "证书", "note" to "笔记", "custom" to "自定义")

@Composable
fun MainScreen() {
    val tab = App.tab
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                if (tab == 2) TopAppBar(
                    largeTitle = "",
                    title = "设置",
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
    var category by remember { mutableStateOf(CAT_ALL) }
    var showGen by remember { mutableStateOf(false) }
    // 读取 dataVersion：原地修改（删除/收藏/保存）后立即重算
    val dataVersion = App.dataVersion
    val allItems = App.vault?.items?.filter { !it.deleted && it.type == "password" } ?: emptyList()
    val tagList = allItems
        .flatMap { it.tags }.filter { it.isNotBlank() }.distinct()
        .sortedWith(compareBy(java.text.Collator.getInstance(java.util.Locale.CHINA)) { it })
    val categories = buildList {
        add(CAT_2FA to "动态密码")
        add(CAT_ALL to "全部账号")
        add(CAT_FAV to "我的收藏")
        tagList.forEach { add("tag:$it" to it) }
    }

    val filtered = remember(allItems, category, search, dataVersion) {
        val base = when (category) {
            CAT_2FA -> allItems.filter { !it.fields["totpSecret"].isNullOrBlank() }
            CAT_FAV -> allItems.filter { it.favorite }
            else -> if (category.startsWith("tag:")) allItems.filter { category.removePrefix("tag:") in it.tags } else allItems
        }
        val q = search.trim().lowercase()
        (if (q.isBlank()) base else base.filter {
            listOf(it.title, itemSummary(it), it.tags.joinToString(" ")).joinToString(" ").lowercase().contains(q)
        }).sortedWith(compareBy(java.text.Collator.getInstance(java.util.Locale.CHINA)) { it.title })
    }
    // A-Z 索引：首字母 → 列表下标
    val indexMap = remember(filtered) {
        buildMap {
            filtered.forEachIndexed { i, item ->
                val c = item.title.trim().firstOrNull()?.uppercaseChar() ?: '#'
                val key = if (c in 'A'..'Z') c else '#'
                if (!containsKey(key)) put(key, i)
            }
        }
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Column(Modifier.padding(padding).fillMaxSize()) {
        // 顶行：PassVault + 新增/刷新（账号本子样式，横贯全宽）
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "PassVault",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            TextButton(text = "＋ 新增", onClick = { openDefaultForTab() })
            TextButton(
                text = "⟳",
                enabled = !App.syncing && !App.bwPulling,
                onClick = { App.syncAll() },
            )
        }
        Row(Modifier.weight(1f)) {
        // 左侧分类栏（账号本子样式）
        Column(
            Modifier
                .width(96.dp)
                .fillMaxHeight()
                .padding(start = 10.dp, top = 4.dp)
        ) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState())
            ) {
                categories.forEach { (id, label) ->
                    val selected = category == id
                    Text(
                        label,
                        fontSize = if (selected) 15.5.sp else 14.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { category = id }
                            .padding(vertical = 10.dp),
                    )
                }
            }
            IconButton(onClick = { App.tab = 2 }) {
                Text("⚙", fontSize = 18.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }
        // 右侧内容区
        Column(Modifier.weight(1f).fillMaxHeight()) {
            SyncLine()
            // 生成器入口（可折叠面板，原生成器 tab 集成至此）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showGen = !showGen }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
            ) {
                Text("🎲", fontSize = 15.sp)
                Text(
                    "密码生成器",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (showGen) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 8.dp),
                )
                Text(
                    if (showGen) "▾" else "▸",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            if (showGen) {
                GeneratorPanel()
            }
            TextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.padding(end = 22.dp, top = 2.dp, bottom = 4.dp),
                label = "🔍 搜索",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            if (category == CAT_2FA) {
                // TOTP 周期倒计时进度条（30s 窗口剩余比例）
                val tick = TotpTicker.tick
                val frac = if (tick in 1..30) tick / 30f else 1f
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(end = 22.dp, bottom = 4.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.15f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(frac.coerceIn(0f, 1f))
                            .clip(RoundedCornerShape(2.dp))
                            .background(MiuixTheme.colorScheme.primary),
                    )
                }
            }
            Box(Modifier.weight(1f)) {
                if (filtered.isEmpty()) {
                    EmptyView(
                        when (category) {
                            CAT_2FA -> "还没有绑定两步验证的条目，编辑条目时可填 2FA 密钥或扫码"
                            CAT_FAV -> "还没有收藏，点条目右侧的 ☆ 收藏"
                            else -> "还没有密码条目，点右上角 ＋ 新增"
                        }
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().overScrollVertical(),
                        contentPadding = PaddingValues(start = 0.dp, end = 24.dp, top = 2.dp, bottom = 12.dp),
                    ) {
                        items(filtered, key = { it.id }) { item ->
                            AccountRow(item, dataVersion = dataVersion)
                        }
                    }
                    // A-Z 字母索引条
                    AlphabetIndex(
                        indexMap = indexMap,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        onSelect = { i -> scope.launch { listState.scrollToItem(i) } },
                    )
                }
            }
        }
    }
}

}



private const val CAT_2FA = "2fa"
private const val CAT_ALL = "all"
private const val CAT_FAV = "fav"

/** A-Z 字母索引条（账号本子右侧那种）：点击跳转，长按后上下滑动连续定位 */
@Composable
private fun AlphabetIndex(
    indexMap: Map<Char, Int>,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#"
    var dragIdx by remember { mutableStateOf(-1) }
    var boxHeightPx by remember { mutableStateOf(0f) }

    fun letterAt(y: Float): Int {
        if (boxHeightPx <= 0f) return -1
        return ((y / boxHeightPx) * letters.length).toInt().coerceIn(0, letters.length - 1)
    }
    fun jump(i: Int) {
        if (i < 0) return
        indexMap[letters[i]]?.let(onSelect)
    }

    Column(
        modifier = modifier
            .background(MiuixTheme.colorScheme.surface.copy(alpha = 0.75f))
            .padding(horizontal = 5.dp, vertical = 8.dp)
            .onSizeChanged { boxHeightPx = it.height.toFloat() }
            .pointerInput(Unit) {
                // 点击跳转
                detectTapGestures { offset ->
                    jump(letterAt(offset.y))
                }
            }
            .pointerInput(Unit) {
                // 长按后上下滑动：连续定位
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        val i = letterAt(offset.y)
                        dragIdx = i
                        jump(i)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val i = letterAt(change.position.y)
                        if (i != dragIdx) {
                            dragIdx = i
                            jump(i)
                        }
                    },
                    onDragEnd = { dragIdx = -1 },
                    onDragCancel = { dragIdx = -1 },
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        letters.forEachIndexed { i, ch ->
            val active = indexMap.containsKey(ch)
            val dragging = dragIdx == i
            Text(
                ch.toString(),
                fontSize = if (dragging) 15.sp else 11.sp,
                lineHeight = if (dragging) 15.sp else 11.sp,
                fontWeight = if (active || dragging) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    dragging -> MiuixTheme.colorScheme.primary
                    active -> MiuixTheme.colorScheme.primary
                    else -> MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f)
                },
                modifier = Modifier.padding(vertical = 1.dp),
            )
        }
    }
}

/** 账号本子风格的扁平账号行：图标 + 标题/账号 + 绿色动态码 + 收藏星 */
@Composable
private fun AccountRow(item: VaultItem, dataVersion: Int) {
    val meta = TypeDefs.of(item.type)
    val favicon = rememberFavicon(item.fields["url"], item.fields["address"], item.fields["host"])
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { App.detailId = item.id }
            .padding(vertical = 9.dp),
    ) {
        SiteIcon(icon = favicon, size = 40.dp) { TypeBadge(meta) }
        Column(
            Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            Text(
                item.title,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = item.fields["username"]?.takeIf { it.isNotBlank() } ?: itemSummary(item)
            if (sub.isNotBlank()) {
                Text(
                    sub,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            if (!item.fields["totpSecret"].isNullOrBlank()) {
                TotpFlatCode(secret = item.fields["totpSecret"]!!)
            }
        }
        IconButton(onClick = {
            App.toggleFavorite(item.id)
            App.toast(if (item.favorite) "已收藏" else "已取消收藏")
        }) {
            Text(
                if (item.favorite) "★" else "☆",
                fontSize = 15.sp,
                color = if (item.favorite) Color(0xFFF5A623) else MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
        }
    }
}

/** 动态密码扁平展示（绿色、字间留空、点击复制）——账号本子动态密码页样式 */
@Composable
private fun TotpFlatCode(secret: String) {
    val clipboard = LocalClipboardManager.current
    val window = remember(secret) { mutableStateOf(-1L) }
    var code by remember(secret) { mutableStateOf("") }
    LaunchedEffect(secret) {
        while (true) {
            val w = (System.currentTimeMillis() / 1000) / 30
            if (w != window.value) {
                window.value = w
                code = com.passvault.app.crypto.Totp.code(secret) ?: ""
            }
            kotlinx.coroutines.delay(1000L - (System.currentTimeMillis() % 1000) + 50)
        }
    }
    if (code.isNotBlank()) {
        Text(
            code.chunked(1).joinToString(" "),
            fontSize = 14.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF2E9E5B),
            maxLines = 1,
            modifier = Modifier
                .padding(top = 4.dp)
                .clickable {
                    clipboard.setText(AnnotatedString(code))
                    App.toast("已复制验证码 $code")
                },
        )
    }
}

@Composable
private fun NotesTab(padding: androidx.compose.foundation.layout.PaddingValues) {
    var searchOn by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var onlyFav by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(Prefs.noteSort(App.appContext)) }
    fun selectSort(value: NoteSort) {
        if (sort == value) return
        sort = value
        Prefs.setNoteSort(App.appContext, value)
    }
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
            onManualSort = { selectSort(NoteSort.Manual) },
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
            NoteSort.entries.forEach { option ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectSort(option)
                            showMoreDialog = false
                        }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        option.label,
                        fontSize = 15.sp,
                        color = if (sort == option) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (sort == option) Text(" ✓", color = MiuixTheme.colorScheme.primary, fontSize = 14.sp)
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
    sort: NoteSort,
    onManualSort: () -> Unit,
) {
    val vault = App.vault
    val dataVersion = App.dataVersion
    val list = remember(vault, dataVersion, filter, search, onlyFav, sort) {
        val q = search.trim().lowercase()
        val notes = vault?.items.orEmpty().filter { !it.deleted && it.type in NOTES_TYPES }
        notes.filter { filter == "all" || it.type == filter }
            .filter { !onlyFav || it.favorite }
            .filter {
                q.isBlank() || listOf(
                    it.title,
                    itemSummary(it),
                    it.tags.joinToString(" "),
                    it.fields.values.joinToString(" "),
                ).joinToString(" ").lowercase().contains(q)
            }
            .sortedWith(sort.comparator(notes.any { it.noteOrder != null }))
    }
    if (list.isEmpty()) {
        Column(modifier.fillMaxWidth()) {
            EmptyView("这里记录 VPS / 面板 / 域名 / 证书等基础设施信息\n点右下角 ＋ 新增")
        }
        return
    }
    val gridState = rememberLazyStaggeredGridState()
    val haptics = LocalHapticFeedback.current
    var drag by remember(filter, search, onlyFav, sort) { mutableStateOf<NoteDrag?>(null) }
    val reorderState = rememberReorderableLazyStaggeredGridState(gridState) { from, to ->
        val active = drag ?: return@rememberReorderableLazyStaggeredGridState
        val fromIndex = active.cards.indexOfFirst { it.id == from.key }
        val toIndex = active.cards.indexOfFirst { it.id == to.key }
        if (from.key == active.sourceId && fromIndex >= 0 && toIndex >= 0 && fromIndex != toIndex) {
            val cards = active.cards.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
            drag = active.copy(
                cards = cards,
                targetId = active.cards[toIndex].id.takeUnless { toIndex == active.startIndex },
                afterTarget = fromIndex < toIndex,
            )
        }
    }
    val gestureDetector = remember(filter, search, onlyFav, sort) {
        DragGestureDetector { onStart, onEnd, onCancel, onDrag ->
            detectDragGesturesAfterLongPress(
                onDragStart = onStart,
                onDragEnd = {
                    drag = drag?.copy(released = true)
                    onEnd()
                },
                onDragCancel = onCancel,
                onDrag = onDrag,
            )
        }
    }
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(2),
        modifier = modifier.fillMaxWidth(),
        state = gridState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalItemSpacing = 10.dp,
    ) {
        items(drag?.cards ?: list, key = { it.id }) { item ->
            ReorderableItem(reorderState, key = item.id) { isDragging ->
                NoteCard(
                    item = item,
                    modifier = Modifier.draggableHandle(
                        enabled = (drag?.cards ?: list).size > 1,
                        dragGestureDetector = gestureDetector,
                        onDragStarted = {
                            drag = NoteDrag(item.id, list, list.indexOf(item))
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragStopped = {
                            val active = drag
                            drag = null
                            if (active?.sourceId == item.id && active.released && active.targetId != null) {
                                App.reorderNote(item.id, active.targetId, active.afterTarget, sort)
                                onManualSort()
                            }
                        },
                    ).graphicsLayer {
                        alpha = if (isDragging) 0.9f else 1f
                    },
                )
            }
        }
    }
}

private data class NoteDrag(
    val sourceId: String,
    val cards: List<VaultItem>,
    val startIndex: Int,
    val targetId: String? = null,
    val afterTarget: Boolean = false,
    val released: Boolean = false,
)

/** 参照截图的笔记卡片：图标 + 标题 + 字段预览 + 日期/收藏角标 */
@Composable
private fun NoteCard(item: VaultItem, modifier: Modifier) {
    val meta = TypeDefs.of(item.type)
    Card(
        modifier = modifier.fillMaxWidth(),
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
private fun GeneratorPanel() {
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

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 22.dp, bottom = 6.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                current,
                fontSize = 17.sp,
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
    Text("长度：$len", fontSize = 12.5.sp, color = MiuixTheme.colorScheme.onBackgroundVariant, modifier = Modifier.padding(top = 8.dp))
    Slider(
        value = len.toFloat(),
        onValueChange = { v ->
            len = v.roundToInt().coerceIn(6, 64)
            regen()
        },
        valueRange = 6f..64f,
        steps = 57,
        modifier = Modifier.padding(end = 22.dp),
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

@Composable
private fun GenOpt(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(state = androidx.compose.ui.state.ToggleableState(checked), onClick = { onChange(!checked) })
        Text(label, fontSize = 12.5.sp, color = MiuixTheme.colorScheme.onSurface)
    }
}
