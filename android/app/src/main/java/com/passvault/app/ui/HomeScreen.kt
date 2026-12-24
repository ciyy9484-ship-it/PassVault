package com.passvault.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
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
import com.passvault.app.data.PasswordSort
import com.passvault.app.data.Prefs
import com.passvault.app.data.SecurityAudit
import com.passvault.app.data.TagOrder
import com.passvault.app.data.VaultItem
import com.passvault.app.data.passwordSortComparator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.calvin.reorderable.DragGestureDetector
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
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
    var showGenerator by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                // 只有设置页需要标题栏；密码页 / 笔记页的「新增」「同步」按钮在各自页面内
                if (tab == 2) TopAppBar(largeTitle = "", title = "设置")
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
                0 -> PasswordsTab(padding, onOpenGenerator = { showGenerator = true })
                1 -> NotesTab(padding)
                else -> SettingsContent(padding)
            }
        }
        // 底部弹层详情（照账号本子）：压暗列表，圆角面板从底部滑出
        App.detailId?.let { id ->
            DetailSheet(itemId = id, onDismiss = { App.detailId = null })
        }
        PasswordGeneratorSheet(
            show = showGenerator,
            onDismiss = { showGenerator = false },
        )
    }
}

fun openEdit(existing: VaultItem?, type: String = "password") {
    App.editingItem = existing?.copy(
        fields = existing.fields.toMutableMap(),
        entries = existing.entries.toMutableList(),
        tags = existing.tags.toList(),
    ) ?: App.newItem(type)
    App.editingIsNew = existing == null
    App.beginNoteEdit(App.editingItem!!)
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

/** 长按标签后的操作面板行 */
@Composable
private fun TagMenuRow(text: String, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) Color(0xFFE64A19) else MiuixTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 15.sp, color = color, modifier = Modifier.weight(1f))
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
private fun PasswordsTab(
    padding: androidx.compose.foundation.layout.PaddingValues,
    onOpenGenerator: () -> Unit,
) {
    var search by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(CAT_ALL) }
    var sort by remember { mutableStateOf(Prefs.passwordSort(App.appContext)) }
    var showSort by remember { mutableStateOf(false) }
    var showAudit by remember { mutableStateOf(false) }
    // 长按标签不拖动就松手 → 确认删除标签
    var tagMenu by remember { mutableStateOf<String?>(null) }
    var tagOrderRev by remember { mutableIntStateOf(0) }
    val haptics = LocalHapticFeedback.current
    // 读取 dataVersion：原地修改（删除/收藏/保存）后立即重算
    val dataVersion = App.dataVersion
    val vaultRef = App.vault
    val allItems = vaultRef?.items?.filter {
        !it.deleted && (it.type == "password" || it.type == "card" || it.type == "bank" || it.type == "identity")
    } ?: emptyList()
    val twoFactorItems = vaultRef?.items?.filter {
        !it.deleted && !it.fields["totpSecret"].isNullOrBlank()
    } ?: emptyList()
    // 标签顺序：自定义顺序优先，新标签按中文排在后面；拖动排序后 tagOrderRev++ 触发重算。
    // 必须带上 dataVersion：条目 tags 是原地改的，同一批 VaultItem 引用互相 equals，
    // 只靠 allItems 比较会误判「没变」而不重算，删掉的标签会留在侧栏。
    val tagList = remember(allItems, dataVersion, tagOrderRev) {
        TagOrder.ordered(allItems.flatMap { it.tags }, Prefs.tagOrder(App.appContext))
    }
    val fixedCategories = listOf(CAT_2FA to "动态密码", CAT_ALL to "全部账号", CAT_FAV to "我的收藏")
    // 拖动中的临时顺序（松手后才保存）
    var dragTags by remember { mutableStateOf<List<String>?>(null) }
    var dragMoved by remember { mutableStateOf(false) }
    var dragSource by remember { mutableStateOf<String?>(null) }
    // 长按松手时 clickable 也会算一次单击：这次不要顺带切换筛选，只弹删除确认
    var suppressClickTag by remember { mutableStateOf<String?>(null) }
    val shownTags = dragTags ?: tagList
    val tagListState = rememberLazyListState()
    val tagReorderState = rememberReorderableLazyListState(tagListState) { from, to ->
        val cur = dragTags ?: return@rememberReorderableLazyListState
        val fromTag = (from.key as? String)?.takeIf { it.startsWith("tag:") }?.removePrefix("tag:")
            ?: return@rememberReorderableLazyListState
        val toTag = (to.key as? String)?.takeIf { it.startsWith("tag:") }?.removePrefix("tag:")
            ?: return@rememberReorderableLazyListState
        val fromIndex = cur.indexOf(fromTag)
        val toIndex = cur.indexOf(toTag)
        if (fromIndex >= 0 && toIndex >= 0 && fromIndex != toIndex) {
            dragTags = cur.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
            dragMoved = true
        }
    }

    fun deleteTag(tag: String) {
        App.removeTag(tag)
        if (category == "tag:$tag") category = CAT_ALL
        tagMenu = null
    }

    val filtered = remember(allItems, twoFactorItems, vaultRef, category, search, dataVersion, sort) {
        val base = when (category) {
            CAT_2FA -> twoFactorItems
            CAT_FAV -> allItems.filter { it.favorite }
            else -> if (category.startsWith("tag:")) allItems.filter { category.removePrefix("tag:") in it.tags } else allItems
        }
        val q = search.trim().lowercase()
        (if (q.isBlank()) base else base.filter {
            listOf(it.title, itemSummary(it), it.tags.joinToString(" ")).joinToString(" ").lowercase().contains(q)
        }).sortedWith(passwordSortComparator(sort))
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
    val scope = rememberCoroutineScope()
    // 切换排序后回到顶部：LazyColumn 会按 key 锚定原来可见的条目，
    // 要等新顺序重组生效之后再滚（直接写在点击回调里会和重排抢跑）
    LaunchedEffect(sort) { listState.scrollToItem(0) }

    Column(Modifier.padding(padding).fillMaxSize()) {
        // 顶行：PassVault + 新增/刷新（账号本子样式，横贯全宽）；顶部多留一点，别贴着状态栏
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "PassVault",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = if (sort == PasswordSort.Title) "⇅" else "⇅ " + sort.label,
                onClick = { showSort = true },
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
            LazyColumn(
                Modifier.weight(1f),
                state = tagListState,
            ) {
                items(fixedCategories, key = { it.first }) { (id, label) ->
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
                // 标签：单击筛选；长按上下拖动排序，松手保存；长按不动松手 = 删除标签
                items(shownTags, key = { "tag:$it" }) { tag ->
                    ReorderableItem(tagReorderState, key = "tag:$tag") { isDragging ->
                        val selected = category == "tag:$tag"
                        Text(
                            tag,
                            fontSize = if (selected) 15.5.sp else 14.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .longPressDraggableHandle(
                                    onDragStarted = {
                                        dragTags = tagList
                                        dragMoved = false
                                        dragSource = tag
                                        suppressClickTag = tag
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDragStopped = {
                                        val order = dragTags
                                        val moved = dragMoved
                                        val source = dragSource
                                        dragTags = null
                                        dragMoved = false
                                        dragSource = null
                                        if (moved) suppressClickTag = null
                                        if (order != null && moved && order != tagList) {
                                            Prefs.setTagOrder(App.appContext, order)
                                            tagOrderRev++
                                        } else if (!moved && source != null) {
                                            tagMenu = source
                                        }
                                    },
                                )
                                .clickable {
                                    // 长按松手后紧跟的这次单击只消费掉，不切换筛选
                                    if (suppressClickTag == tag) suppressClickTag = null
                                    else category = "tag:$tag"
                                }
                                .padding(vertical = 10.dp)
                                .graphicsLayer { alpha = if (isDragging) 0.85f else 1f },                        )
                    }
                }
            }
            IconButton(onClick = { App.tab = 2 }) {
                Text("⚙", fontSize = 18.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }
        // 右侧内容区
        Column(Modifier.weight(1f).fillMaxHeight()) {
            SyncLine()
            // 两个入口并排一行：密码生成器（底部弹层） / 安全体检（离线统计）
            val audit = remember(allItems, dataVersion) { SecurityAudit.audit(allItems) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenGenerator() }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    Text("🎲", fontSize = 15.sp)
                    Text(
                        "密码生成器",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 6.dp),
                    )
                    Text("›", fontSize = 16.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showAudit = true }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    Text("🛡️", fontSize = 14.sp)
                    Text(
                        "安全体检",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 6.dp),
                    )
                    if (audit.total > 0) {
                        Text(
                            if (audit.todoCount > 0) "待优化 ${audit.todoCount}" else "✓",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (audit.todoCount > 0) Color(0xFFE64A19) else MiuixTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                }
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
                TotpWindowBar()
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
                        contentPadding = PaddingValues(start = 0.dp, end = 34.dp, top = 2.dp, bottom = 12.dp),
                    ) {
                        items(filtered, key = { it.id }) { item ->
                            AccountRow(item, dataVersion = dataVersion)
                        }
                    }
                    // A-Z 字母索引条：只在按名称排序时可用（其他排序下首字母不再连续）
                    if (sort == PasswordSort.Title) {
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

    // 长按标签不拖动就松手：确认删除标签（只去掉标签，不删条目）
    val menuTag = tagMenu
    if (menuTag != null) {
        SuperDialog(show = true, title = "删除标签「$menuTag」", onDismissRequest = { tagMenu = null }) {
            Column {
                Text(
                    "只会把所有条目上的这个标签去掉（标签变为「无」），不会删除条目本身。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                TagMenuRow("删除标签", danger = true) { deleteTag(menuTag) }
                TagMenuRow("取消") { tagMenu = null }
            }
        }
    }

    // 排序方式：按名称（带 A-Z 索引）/ 最近更新 / 收藏优先
    if (showSort) {
        SuperDialog(show = true, title = "排序方式", onDismissRequest = { showSort = false }) {
            Column {
                PasswordSort.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                Prefs.setPasswordSort(App.appContext, option)
                                sort = option
                                showSort = false
                            }
                            .padding(vertical = 11.dp),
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

    // 安全体检：离线统计，点条目直接打开详情
    if (showAudit) {
        val audit = SecurityAudit.audit(allItems)
        val openItem: (VaultItem) -> Unit = { item ->
            showAudit = false
            App.detailId = item.id
        }
        SuperDialog(show = true, title = "安全体检", onDismissRequest = { showAudit = false }) {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (audit.total == 0) {
                    Text("还没有密码条目", fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                } else {
                    Text(
                        "共 ${audit.total} 条密码，全部在本机离线统计，不会联网。",
                        fontSize = 11.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    if (audit.todoCount == 0) {
                        Text(
                            "未发现弱密码 / 重复密码 / 长期未修改的密码 ✓",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                    AuditSection(
                        "弱密码（${audit.weak.size}）",
                        audit.weak.map { it to "不足 ${SecurityAudit.MIN_LENGTH} 位或过于简单" },
                        openItem,
                    )
                    AuditSection(
                        "重复密码（${audit.reused.size} 组）",
                        audit.reused.flatMap { group ->
                            group.map { it to "与另 ${group.size - 1} 条共用同一密码" }
                        },
                        openItem,
                    )
                    AuditSection(
                        "超过 ${SecurityAudit.STALE_DAYS} 天未修改（${audit.stale.size}）",
                        audit.stale.map { it to "建议定期更换" },
                        openItem,
                    )
                    AuditSection(
                        "未开启两步验证（${audit.no2fa.size}）",
                        audit.no2fa.map { it to "可绑定 2FA 增强安全" },
                        openItem,
                    )
                }
            }
        }
    }
}

/** 安全体检弹窗里的一组问题条目：小标题 + 条目行（点条目打开详情） */
@Composable
private fun AuditSection(
    title: String,
    rows: List<Pair<VaultItem, String>>,
    onItemClick: (VaultItem) -> Unit,
) {
    if (rows.isEmpty()) return
    Text(
        title,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = MiuixTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
    )
    rows.forEach { (item, reason) ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onItemClick(item) }
                .padding(vertical = 6.dp),
        ) {
            Text(
                item.title,
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                reason,
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}



private const val CAT_2FA = "2fa"
private const val CAT_ALL = "all"
private const val CAT_FAV = "fav"

/** 只读 TotpTicker 的进度条：每秒只重组这一小块，不带动整个密码页 */
@Composable
private fun TotpWindowBar() {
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

/** 字母索引条上的全部字母（# 收尾，归集非 A-Z 开头的条目） */
internal const val INDEX_LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#"

/** 按字母条内的 y 坐标算命中下标：整条高度均分给每个字母，超出边界取最近一项；高度未就绪返回 -1 */
internal fun indexLetterAt(y: Float, height: Float, count: Int): Int {
    if (height <= 0f || count <= 0) return -1
    return ((y / height) * count).toInt().coerceIn(0, count - 1)
}

/** 右下角悬浮按钮占用的高度（FAB 60dp + 与底栏间距 12dp + 余量），索引条底部要让出这段 */
private val INDEX_FAB_CLEARANCE = 78.dp

/**
 * A-Z 字母索引条（账号本子右侧那种）：
 * - 整条高度均分给 27 个字母，每个字母都是独立的触控行；按下立即定位，按住上下滑动连续定位（不用先长按）
 * - 字母变化时轻震反馈；选中的字母左侧弹出气泡提示，抬手后气泡短暂停留再收起
 * - 底部给悬浮按钮让位，最后几个字母不会被 FAB 挡住点不到
 */
@Composable
private fun AlphabetIndex(
    indexMap: Map<Char, Int>,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    var activeIdx by remember { mutableIntStateOf(-1) }
    var barHeightPx by remember { mutableFloatStateOf(0f) }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var hideJob by remember { mutableStateOf<Job?>(null) }

    fun select(i: Int) {
        if (i < 0 || i == activeIdx) return
        activeIdx = i
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        indexMap[INDEX_LETTERS[i]]?.let(onSelect)
    }

    Box(
        modifier = modifier
            .width(32.dp)
            .fillMaxHeight()
            .padding(bottom = INDEX_FAB_CLEARANCE)
            .onSizeChanged { barHeightPx = it.height.toFloat() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    hideJob?.cancel()
                    down.consume()
                    select(indexLetterAt(down.position.y, barHeightPx, INDEX_LETTERS.length))
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        if (change.positionChanged()) {
                            select(indexLetterAt(change.position.y, barHeightPx, INDEX_LETTERS.length))
                            change.consume()
                        }
                    }
                    // 抬手后气泡多停一会儿：轻点一下也能看清选中的是哪个字母
                    hideJob = scope.launch {
                        delay(420)
                        activeIdx = -1
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // 半透明圆角底板，列表滚动到字母条下方时也看得清
        Box(
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface.copy(alpha = 0.88f), RoundedCornerShape(16.dp))
        )
        // 字号随可用高度自适应：小屏上每个字母行变矮时字也跟着缩，不挤在一起
        val cellDp = with(LocalDensity.current) { (barHeightPx / INDEX_LETTERS.length).toDp().value }
        val letterSize = (cellDp * 0.8f).coerceIn(8f, 12f).sp
        Column(Modifier.fillMaxHeight()) {
            INDEX_LETTERS.forEachIndexed { i, ch ->
                val active = indexMap.containsKey(ch)
                val dragging = i == activeIdx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        ch.toString(),
                        fontSize = letterSize,
                        lineHeight = letterSize,
                        fontWeight = if (dragging || active) FontWeight.Bold else FontWeight.Normal,
                        color = when {
                            dragging -> MiuixTheme.colorScheme.primary
                            active -> MiuixTheme.colorScheme.primary
                            else -> MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f)
                        },
                    )
                }
            }
        }
        // 选中字母的气泡：贴在字母条左侧，垂直方向跟着当前字母走
        val idx = activeIdx
        if (idx >= 0) {
            val barHeightDp = with(LocalDensity.current) { barHeightPx.toDp() }
            val cell = barHeightDp / INDEX_LETTERS.length
            val bubbleSize = 46.dp
            val maxY = (barHeightDp - bubbleSize).coerceAtLeast(0.dp)
            val bubbleY = (cell * idx + (cell - bubbleSize) / 2).coerceIn(0.dp, maxY)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = -(bubbleSize + 6.dp), y = bubbleY)
                    .size(bubbleSize)
                    .shadow(6.dp, CircleShape)
                    .background(MiuixTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    INDEX_LETTERS[idx].toString(),
                    color = MiuixTheme.colorScheme.onPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                // 已关联 Bitwarden（带 bwId）的条目：标题旁标一个小链子（退出 Bitwarden 登录后不再显示）
                if (!item.fields["bwId"].isNullOrBlank() && App.bwHasSession()) {
                    Text("🔗", fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
                }
            }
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
    val context = androidx.compose.ui.platform.LocalContext.current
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
                    copySensitive(context, code)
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
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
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
                onDragCancel = {
                    drag = null
                    onCancel()
                },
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
                                if (App.reorderNote(item.id, active.targetId, active.afterTarget, sort)) {
                                    onManualSort()
                                }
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
                // 已关联 Bitwarden（带 bwId）的笔记：标题旁标一个小链子（退出 Bitwarden 登录后不再显示）
                if (!item.fields["bwId"].isNullOrBlank() && App.bwHasSession()) {
                    Text("🔗", fontSize = 11.sp, modifier = Modifier.padding(start = 2.dp))
                }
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
