package com.passvault.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.App
import com.passvault.app.data.JsText
import com.passvault.app.data.NOTES_TYPES
import com.passvault.app.data.NoteSort
import com.passvault.app.data.PasswordSort
import com.passvault.app.data.Prefs
import com.passvault.app.data.SecurityAudit
import com.passvault.app.data.TagOrder
import com.passvault.app.data.VaultItem
import com.passvault.app.data.hasTotp
import com.passvault.app.data.passwordSortComparator
import kotlin.math.ceil
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.calvin.reorderable.DragGestureDetector
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyStaggeredGridState
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.utils.overScrollVertical

/** 首页与其它页面共享同一套线稿图标和调色板。 */
private typealias HomeIcon = VaultIcon
private typealias HomePalette = VaultPalette

private val NAV_ITEMS = listOf(HomeIcon.Key to "密码", HomeIcon.Note to "笔记", HomeIcon.Gear to "设置")

@Composable
private fun HomeGlyph(icon: HomeIcon, tint: Color, modifier: Modifier = Modifier.size(22.dp), filled: Boolean = false) {
    VaultGlyph(icon, tint, modifier, filled)
}

@Composable
private fun homePalette(): HomePalette = vaultPalette()

@Composable
private fun HomeAction(icon: HomeIcon, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = homePalette()
    val add = icon == HomeIcon.Add
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(38.dp).background(if (add) colors.accent else colors.card, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            HomeGlyph(icon, if (!enabled) colors.muted else if (add) colors.onAccent else colors.accent)
        }
    }
}

val CAT_LABEL = mapOf("all" to "全部", "panel" to "面板", "vps" to "VPS", "domain" to "域名", "cert" to "证书", "note" to "笔记", "custom" to "自定义")

@Composable
fun MainScreen() {
    val tab = App.tab
    var showGenerator by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        if (wide) {
            // 平板 / 折叠屏展开：左侧固定导航栏 + 内容区居中限宽，列表和表单不被拉满整屏
            Row(Modifier.fillMaxSize().background(homePalette().background)) {
                SideNav(current = tab, onSelect = { App.tab = it })
                Box(
                    modifier = Modifier.weight(1f).fillMaxHeight().navigationBarsPadding(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(Modifier.widthIn(max = 820.dp).fillMaxSize()) {
                        when (tab) {
                            0 -> PasswordsTab(PaddingValues(0.dp), onOpenGenerator = { showGenerator = true })
                            1 -> NotesTab(PaddingValues(0.dp))
                            else -> SettingsContent(PaddingValues(0.dp))
                        }
                    }
                }
            }
        } else {
            Scaffold(
                bottomBar = {
                    if (tab == 2 || WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
                        BottomNav(current = tab, onSelect = { App.tab = it })
                    }
                },
            ) { padding ->
                when (tab) {
                    0 -> PasswordsTab(padding, onOpenGenerator = { showGenerator = true })
                    1 -> NotesTab(padding)
                    else -> SettingsContent(padding)
                }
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

/** 宽屏（平板 / 折叠屏展开）左侧导航栏：品牌标记 + 三个竖排 tab */
@Composable
private fun SideNav(current: Int, onSelect: (Int) -> Unit) {
    val colors = homePalette()
    Column(
        modifier = Modifier
            .width(88.dp)
            .fillMaxHeight()
            .background(colors.card)
            .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Vertical))
            .navigationBarsPadding()
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(40.dp).background(colors.soft, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text("P", fontSize = 20.sp, color = colors.accent, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.height(6.dp))
        NAV_ITEMS.forEachIndexed { index, (icon, label) ->
            val selected = index == current
            val tint = if (selected) colors.accent else colors.muted
            Column(
                Modifier
                    .width(72.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (selected) colors.soft else Color.Transparent)
                    .selectable(selected, role = Role.Tab) { onSelect(index) }
                    .heightIn(min = 64.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            ) {
                HomeGlyph(icon, tint, Modifier.size(24.dp))
                Text(
                    label,
                    fontSize = 12.sp,
                    color = tint,
                    maxLines = 1,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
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
    val colors = homePalette()
    Surface(color = colors.card) {
        Column {
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.text.copy(alpha = 0.07f)))
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .selectableGroup().padding(vertical = 4.dp),
            ) {
                NAV_ITEMS.forEachIndexed { index, (icon, label) ->
                    val selected = index == current
                    val tint = if (selected) colors.accent else colors.muted
                    Column(
                        Modifier.weight(1f).selectable(selected, role = Role.Tab) { onSelect(index) }
                            .heightIn(min = 54.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    ) {
                        HomeGlyph(icon, tint, Modifier.size(24.dp))
                        Text(label, fontSize = 12.sp, color = tint, maxLines = 1,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSearch(value: String, hint: String, onChange: (String) -> Unit) {
    val colors = homePalette()
    val focus = LocalFocusManager.current
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)).background(colors.card).semantics { contentDescription = hint },
        textStyle = TextStyle(fontSize = 15.sp, color = colors.text),
        singleLine = true,
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        decorationBox = { input ->
            Row(Modifier.heightIn(min = 48.dp).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                HomeGlyph(HomeIcon.Search, colors.muted, Modifier.size(20.dp))
                Box(Modifier.weight(1f).padding(horizontal = 9.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(hint, color = colors.muted, fontSize = 15.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    input()
                }
                if (value.isNotEmpty()) HomeAction(HomeIcon.Clear, "清空搜索") { onChange("") }
            }
        },
    )
}

@Composable
private fun CategoryPill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = homePalette()
    Box(
        modifier.clip(CircleShape).selectable(selected, role = Role.Tab, onClick = onClick).heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, color = if (selected) colors.accent else colors.muted,
            fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 168.dp).background(if (selected) colors.soft else colors.card, CircleShape)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun HomeTools(todo: Int, onGenerate: () -> Unit, onAudit: () -> Unit) {
    val colors = homePalette()
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        for ((icon, label) in listOf(HomeIcon.Dice to "密码生成器", HomeIcon.Shield to "安全体检")) {
            val audit = icon == HomeIcon.Shield
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClick = if (audit) onAudit else onGenerate)
                    .heightIn(min = 48.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                HomeGlyph(icon, colors.accent, Modifier.size(19.dp))
                Text(label, fontSize = 14.sp, color = colors.text, fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (audit && todo > 0) {
                    Text("$todo", color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, modifier = Modifier.background(colors.soft, CircleShape)
                            .padding(horizontal = 6.dp, vertical = 1.dp).semantics { contentDescription = "$todo 项待优化" })
                }
            }
        }
    }
}

/** 长按标签后的操作面板行 */
@Composable
private fun TagMenuRow(text: String, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) vaultPalette().danger else vaultPalette().text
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
        color = vaultPalette().muted,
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
    val allItems = remember(vaultRef, dataVersion) {
        vaultRef?.items.orEmpty().filter {
            !it.deleted && it.type in setOf("password", "card", "bank", "identity")
        }
    }
    val twoFactorItems = remember(vaultRef, dataVersion) {
        vaultRef?.items.orEmpty().filter { !it.deleted && it.hasTotp() }
    }
    // 标签顺序：自定义顺序优先，新标签按中文排在后面；拖动排序后 tagOrderRev++ 触发重算。
    // 必须带上 dataVersion：条目 tags 是原地改的，同一批 VaultItem 引用互相 equals，
    // 只靠 allItems 比较会误判「没变」而不重算，删掉的标签会留在分类行。
    val tagList = remember(allItems, dataVersion, tagOrderRev) {
        TagOrder.ordered(allItems.flatMap { it.tags }, Prefs.tagOrder(App.appContext))
    }
    val fixedCategories = listOf(CAT_ALL to "全部", CAT_FAV to "收藏", CAT_2FA to "动态码")
    // 拖动中的临时顺序（松手后才保存）
    var dragTags by remember { mutableStateOf<List<String>?>(null) }
    var dragMoved by remember { mutableStateOf(false) }
    var dragSource by remember { mutableStateOf<String?>(null) }
    // 长按松手时 clickable 也会算一次单击：这次不要顺带切换筛选，只弹删除确认
    var suppressClickTag by remember { mutableStateOf<String?>(null) }
    // 位移不一定完成换位：拖出边界、拖回原位或取消手势都不应触发删除。
    var released by remember { mutableStateOf(false) }
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val tagGesture = remember(touchSlop) {
        DragGestureDetector { onStart, onEnd, onCancel, onDrag ->
            var travel = Offset.Zero
            detectDragGesturesAfterLongPress(
                onDragStart = { travel = Offset.Zero; released = false; onStart(it) },
                onDragEnd = { released = true; onEnd() },
                onDragCancel = { released = false; onCancel() },
                onDrag = { change, delta ->
                    travel += delta
                    if (travel.getDistance() > touchSlop) dragMoved = true
                    onDrag(change, delta)
                },
            )
        }
    }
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
        val q = searchQuery(search)
        base.filter { passwordMatchesQuery(it, q) }.sortedWith(passwordSortComparator(sort))
    }
    // A-Z 索引：首字母 → 列表下标
    val indexMap = remember(filtered, dataVersion) {
        buildMap {
            filtered.forEachIndexed { i, item ->
                val c = item.title.trim().firstOrNull()?.uppercaseChar() ?: '#'
                val key = if (c in 'A'..'Z') c else '#'
                if (!containsKey(key)) put(key, i)
            }
        }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(sort, category, search) { listState.scrollToItem(0) }
    LaunchedEffect(tagMenu) { if (tagMenu == null) suppressClickTag = null }
    val colors = homePalette()
    val audit = remember(allItems, dataVersion) { SecurityAudit.audit(allItems) }
    val syncStatus = if (App.bwPulling) "正在拉取 Bitwarden…" else App.syncStatus
    val busy = App.syncing || App.bwPulling
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BoxWithConstraints(
        Modifier.fillMaxSize().background(colors.background).padding(padding).consumeWindowInsets(padding)
            .statusBarsPadding().imePadding(),
    ) {
        // 横屏折叠品牌行；键盘遮住大部分屏幕时仅固定搜索，保留可滚动的结果区。
        val compact = maxHeight < 420.dp
        val typing = keyboard && compact
        val toolsInList = compact && !typing
        val narrow = maxWidth < 340.dp || LocalDensity.current.fontScale > 1.35f
        val showInlineSync = maxWidth >= 520.dp
        val showTagRow = !typing || maxHeight >= 210.dp
        Column(Modifier.fillMaxSize()) {
            if (!compact) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 11.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(32.dp).background(colors.soft, CircleShape), contentAlignment = Alignment.Center) {
                        Text("P", fontSize = 18.sp, color = colors.accent, fontWeight = FontWeight.Bold)
                    }
                    Text("PassVault", fontSize = 18.sp, color = colors.text, fontWeight = FontWeight.Bold,
                        maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                    Text(syncStatus, color = colors.muted, fontSize = 12.sp, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f).padding(start = 10.dp, end = 2.dp))
                    HomeAction(HomeIcon.Sync, "同步", !busy) { App.syncAll() }
                }
            }
            if (!typing) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 11.dp, bottom = if (compact) 0.dp else 5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("密码", fontSize = if (compact) 25.sp else 34.sp, color = colors.text,
                        fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("${filtered.size} 项", fontSize = 14.sp, color = colors.muted, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 10.dp))
                    if (compact) {
                        if (showInlineSync) Text(syncStatus, color = colors.muted, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.4f))
                        HomeAction(HomeIcon.Sync, "同步，$syncStatus", !busy) { App.syncAll() }
                    }
                    Row(
                        Modifier.clip(CircleShape).clickable(role = Role.Button) { showSort = true }
                            .semantics { contentDescription = "排序方式，${sort.label}" }
                            .heightIn(min = 48.dp).padding(horizontal = if (narrow) 14.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HomeGlyph(HomeIcon.Sort, colors.accent, Modifier.size(20.dp))
                        if (!narrow) Text(sort.label, fontSize = 14.sp, color = colors.accent,
                            maxLines = 1, modifier = Modifier.padding(start = 4.dp))
                    }
                    HomeAction(HomeIcon.Add, "新增密码") { openDefaultForTab() }
                }
            }
            HomeSearch(search, "搜索账号、用户名或标签") { search = it }
            if (showTagRow) {
                LazyRow(
                    state = tagListState,
                    modifier = Modifier.fillMaxWidth().selectableGroup(),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(fixedCategories, key = { it.first }) { (id, label) ->
                        CategoryPill(label, category == id) { category = id }
                    }
                    items(shownTags, key = { "tag:$it" }) { tag ->
                        ReorderableItem(tagReorderState, key = "tag:$tag") { isDragging ->
                            CategoryPill(
                                tag, category == "tag:$tag",
                                Modifier.draggableHandle(
                                    dragGestureDetector = tagGesture,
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
                                        if (released && moved && order != null && order != tagList) {
                                            Prefs.setTagOrder(App.appContext, order)
                                            tagOrderRev++
                                        } else if (released && !moved && source != null) {
                                            tagMenu = source
                                        }
                                        if (moved || !released) suppressClickTag = null
                                    },
                                ).graphicsLayer {
                                    alpha = if (isDragging) 0.8f else 1f
                                    scaleX = if (isDragging) 1.05f else 1f
                                    scaleY = scaleX
                                },
                            ) {
                                if (suppressClickTag == tag) suppressClickTag = null else category = "tag:$tag"
                            }
                        }
                    }
                }
            }
            if (!compact) HomeTools(audit.todoCount, onOpenGenerator) { showAudit = true }
            if (category == CAT_2FA) TotpWindowBar()
            val indexed = sort == PasswordSort.Title && filtered.isNotEmpty()
            Row(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxHeight().overScrollVertical(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    if (toolsInList) item { HomeTools(audit.todoCount, onOpenGenerator) { showAudit = true } }
                    if (filtered.isEmpty()) item {
                        val message = when {
                            search.isNotBlank() -> "未找到匹配的条目，请换个关键词或分类"
                            category == CAT_2FA -> "还没有动态码，编辑条目时可填写两步验证密钥或扫码"
                            category == CAT_FAV -> "还没有收藏，点账号右侧的星标即可收藏"
                            category.startsWith("tag:") -> "此标签下暂无账号"
                            else -> "还没有条目，点右上角的加号添加密码、银行卡或证件"
                        }
                        Text(message, color = colors.muted, fontSize = 15.sp, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = if (compact) 10.dp else 40.dp))
                    }
                    items(filtered, key = { it.id }) { item ->
                        Box(Modifier.padding(start = 16.dp, end = if (indexed) 2.dp else 16.dp)) {
                            AccountRow(item, dataVersion)
                        }
                    }
                }
                if (indexed) {
                    AlphabetIndex(indexMap, modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp)) { i ->
                        scope.launch { listState.scrollToItem(if (toolsInList) i + 1 else i) }
                    }
                }
            }
        }
    }

    // 长按标签不拖动就松手：确认删除标签（只去掉标签，不删条目）
    val menuTag = tagMenu
    if (menuTag != null) {
        VaultDialog(show = true, title = "删除标签「$menuTag」", onDismissRequest = { tagMenu = null }) {
            Column {
                Text(
                    "只会把所有条目上的这个标签去掉（标签变为「无」），不会删除条目本身。",
                    fontSize = 13.sp,
                    color = vaultPalette().muted,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                TagMenuRow("删除标签", danger = true) { deleteTag(menuTag) }
                TagMenuRow("取消") { tagMenu = null }
            }
        }
    }

    // 排序方式：按名称（带 A-Z 索引）/ 最近更新 / 收藏优先
    if (showSort) {
        VaultDialog(show = true, title = "排序方式", onDismissRequest = { showSort = false }) {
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
                            color = if (sort == option) vaultPalette().accent else vaultPalette().text,
                            modifier = Modifier.weight(1f),
                        )
                        if (sort == option) Text(" ✓", color = vaultPalette().accent, fontSize = 14.sp)
                    }
                }
            }
        }
    }

    // 安全体检：离线统计，点条目直接打开详情
    if (showAudit) {
        val openItem: (VaultItem) -> Unit = { item ->
            showAudit = false
            App.detailId = item.id
        }
        VaultDialog(show = true, title = "安全体检", onDismissRequest = { showAudit = false }) {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (audit.total == 0) {
                    Text("还没有密码条目", fontSize = 13.sp, color = vaultPalette().muted)
                } else {
                    Text(
                        "共 ${audit.total} 条密码，全部在本机离线统计，不会联网。",
                        fontSize = 11.5.sp,
                        color = vaultPalette().muted,
                    )
                    if (audit.todoCount == 0) {
                        Text(
                            "未发现弱密码 / 重复密码 / 长期未修改的密码 ✓",
                            fontSize = 13.sp,
                            color = vaultPalette().accent,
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
        color = vaultPalette().text,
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
                color = vaultPalette().text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                reason,
                fontSize = 11.5.sp,
                color = vaultPalette().muted,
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
            .padding(start = 16.dp, end = 16.dp, bottom = 4.dp)
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(vaultPalette().muted.copy(alpha = 0.15f)),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(frac.coerceIn(0f, 1f))
                .clip(RoundedCornerShape(2.dp))
                .background(vaultPalette().accent),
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

/** 独立于账号行的触摸区；短屏减少显示的刻度，仍然能滑到每一个字母。 */
@Composable
private fun AlphabetIndex(
    indexMap: Map<Char, Int>,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    val colors = homePalette()
    val currentSelect by rememberUpdatedState(onSelect)
    val currentMap by rememberUpdatedState(indexMap)
    var activeIdx by remember { mutableIntStateOf(-1) }
    var barHeightPx by remember { mutableFloatStateOf(0f) }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var hideJob by remember { mutableStateOf<Job?>(null) }

    fun select(i: Int) {
        if (i < 0 || i == activeIdx) return
        activeIdx = i
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        currentMap[INDEX_LETTERS[i]]?.let(currentSelect)
    }

    Box(
        modifier = modifier
            .width(26.dp)
            .fillMaxHeight()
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
        val cellDp = with(LocalDensity.current) { (barHeightPx / INDEX_LETTERS.length).toDp().value }
        val step = ceil(10f / cellDp.coerceAtLeast(1f)).toInt().coerceAtLeast(1)
        val letterSize = with(LocalDensity.current) { (cellDp * step * 0.83f).coerceIn(9f, 12f).dp.toSp() }
        Column(Modifier.fillMaxHeight()) {
            INDEX_LETTERS.forEachIndexed { i, ch ->
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if ((i % step == 0 && i + step <= INDEX_LETTERS.lastIndex) || i == INDEX_LETTERS.lastIndex) {
                        Text(ch.toString(), fontSize = letterSize, lineHeight = letterSize, maxLines = 1,
                            modifier = Modifier.requiredHeight(14.dp),
                            fontWeight = if (ch in indexMap) FontWeight.Bold else FontWeight.Normal,
                            color = if (ch in indexMap || i == activeIdx) colors.accent else colors.muted.copy(alpha = 0.65f))
                    }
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
                    .requiredSize(bubbleSize)
                    .shadow(6.dp, CircleShape)
                    .background(colors.accent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    INDEX_LETTERS[idx].toString(),
                    color = colors.onAccent,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

private val siteTints = listOf(Color(0xFF3379EF), Color(0xFF078C77), Color(0xFF8062CE),
    Color(0xFFCA6731), Color(0xFFB34D76), Color(0xFF42778F))

/** 无图标时只用本地标题生成字标，不根据站点发起额外请求。 */
@Composable
private fun SiteInitial(title: String, colors: HomePalette) {
    val letter = title.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()
    val tint = siteTints[(title.hashCode() ushr 1) % siteTints.size]
    val bg = tint.copy(alpha = if (colors.dark) 0.24f else 0.12f).compositeOver(colors.card)
    val ink = remember(tint, bg) { vaultLegibleOn(tint, bg) }
    Box(Modifier.size(42.dp).background(bg, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        if (letter != null) Text(letter.toString(), fontWeight = FontWeight.Bold, fontSize = 19.sp, color = ink, maxLines = 1)
        else HomeGlyph(HomeIcon.Key, ink)
    }
}

@Composable
private fun AccountRow(item: VaultItem, dataVersion: Int) {
    val colors = homePalette()
    val favicon = rememberFavicon(item.fields["url"], item.fields["address"], item.fields["host"])
    // 绑定了应用（fields["androidPackage"]）的条目：左侧显示应用图标（异步加载，不阻塞列表滚动）
    val boundPkg = remember(item, dataVersion) { com.passvault.app.data.AppBindings.packageOf(item) }
    val appCtx = androidx.compose.ui.platform.LocalContext.current
    var appIcon by remember(boundPkg) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(boundPkg) {
        if (boundPkg != null) {
            appIcon = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.passvault.app.data.AppBindings.iconOf(appCtx, boundPkg)
            }
        }
    }
    // 副标题同扩展列表 item.summary：itemSummary（password/panel 摘要已 trim 并回退，不再单独取 username 原值）
    val sub = remember(item, dataVersion) { itemSummary(item) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp)).background(colors.card)
            .clickable(onClickLabel = "查看详情") { App.detailId = item.id }
            .heightIn(min = 74.dp).padding(start = 13.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
    ) {
        val boundIcon = appIcon
        if (boundIcon != null) SiteIcon(icon = boundIcon, size = 42.dp) {}
        else SiteIcon(icon = favicon, size = 42.dp) { SiteInitial(item.title, colors) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 标题回退同扩展 `item.title || '未命名'`：仅空串回退，空白标题原样显示
                Text(item.title.ifEmpty { "未命名" }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                if (!item.fields["bwId"].isNullOrBlank() && App.bwHasSession()) {
                    HomeGlyph(HomeIcon.Link, colors.accent, Modifier.padding(start = 5.dp).size(15.dp)
                        .semantics { contentDescription = "已关联 Bitwarden" })
                }
            }
            if (!JsText.isBlank(sub)) {
                Text(sub, fontSize = 13.sp, color = colors.muted, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            }
            item.fields["totpSecret"]?.takeIf { !JsText.isBlank(it) }?.let { TotpFlatCode(it) }
        }
        val favorite = item.favorite
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) {
                App.toggleFavorite(item.id)
                App.toast(if (item.favorite) "已收藏" else "已取消收藏")
            }.semantics { contentDescription = if (favorite) "取消收藏" else "添加收藏" },
            contentAlignment = Alignment.Center,
        ) {
            HomeGlyph(HomeIcon.Star, if (favorite) colors.favorite else colors.muted, Modifier.size(21.dp), favorite)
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
            color = homePalette().success,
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

/** 笔记筛选弹窗各分类的计数：全部只数笔记类型（与 NoteGrid 的过滤一致），其余按类型 */
internal fun noteCategoryCount(items: List<VaultItem>, cat: String): Int =
    items.count { !it.deleted && (if (cat == "all") it.type in NOTES_TYPES else it.type == cat) }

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
        else -> "笔记"
    }
    val colors = homePalette()
    Column(Modifier.fillMaxSize().background(colors.background).padding(padding).consumeWindowInsets(padding)
        .statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 11.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(titleText, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = colors.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            HomeAction(HomeIcon.Filter, "筛选分类") { showFilterDialog = true }
            HomeAction(HomeIcon.Search, if (searchOn) "关闭搜索" else "搜索笔记") {
                searchOn = !searchOn
                if (!searchOn) search = ""
            }
            HomeAction(HomeIcon.More, "显示选项") { showMoreDialog = true }
            HomeAction(HomeIcon.Add, "新增笔记") { openDefaultForTab() }
        }
        if (searchOn) HomeSearch(search, "搜索主机、域名、服务商或备注") { search = it }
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
    VaultDialog(show = showFilterDialog, title = "筛选分类", onDismissRequest = { showFilterDialog = false }) {
        Column {
            val cats = listOf("all") + NOTES_TYPES
            cats.forEach { cat ->
                val on = filter == cat && !onlyFav
                val count = v?.let { noteCategoryCount(it.items, cat) } ?: 0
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
                        if (cat == "all") "全部" else CAT_LABEL[cat] ?: TypeDefs.of(cat).label,
                        fontSize = 15.sp,
                        color = if (on) vaultPalette().accent else vaultPalette().text,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "$count",
                        fontSize = 13.sp,
                        color = vaultPalette().muted,
                    )
                    if (on) Text(" ✓", color = vaultPalette().accent, fontSize = 14.sp)
                }
            }
        }
    }

    // 更多（只看收藏 / 排序）
    VaultDialog(show = showMoreDialog, title = "显示选项", onDismissRequest = { showMoreDialog = false }) {
        Column {
            VaultSwitch(
                title = "只看收藏",
                summary = "仅显示带 ★ 的条目",
                checked = onlyFav,
                onCheckedChange = { onlyFav = it },
            )
            Text(
                "排序方式",
                fontSize = 12.5.sp,
                color = vaultPalette().muted,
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
                        color = if (sort == option) vaultPalette().accent else vaultPalette().text,
                        modifier = Modifier.weight(1f),
                    )
                    if (sort == option) Text(" ✓", color = vaultPalette().accent, fontSize = 14.sp)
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
        val q = searchQuery(search)
        val notes = vault?.items.orEmpty().filter { !it.deleted && it.type in NOTES_TYPES }
        notes.filter { filter == "all" || it.type == filter }
            .filter { !onlyFav || it.favorite }
            .filter { noteMatchesQuery(it, q) }
            .sortedWith(sort.comparator(notes.any { it.noteOrder != null }))
    }
    if (list.isEmpty()) {
        Column(modifier.fillMaxWidth()) {
            EmptyView("这里记录 VPS / 面板 / 域名 / 证书等基础设施信息\n点右上角的加号新增")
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
    VaultCard(
        modifier = modifier.fillMaxWidth(),
        onClick = {
            App.detailId = item.id
        },
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TypeBadge(meta, size = 30.dp)
                Text(
                    item.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = vaultPalette().text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 9.dp),
                )
                // 已关联 Bitwarden（带 bwId）的笔记：标题旁标一个小链子（退出 Bitwarden 登录后不再显示）
                if (!item.fields["bwId"].isNullOrBlank() && App.bwHasSession()) {
                    VaultGlyph(VaultIcon.Link, vaultPalette().accent, Modifier.padding(start = 2.dp).size(15.dp))
                }
            }
            val lines = previewLines(item)
            if (lines.isNotEmpty()) {
                Column(Modifier.padding(top = 8.dp)) {
                    lines.take(5).forEach { ln ->
                        Text(
                            ln,
                            fontSize = 12.sp,
                            color = vaultPalette().muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                    if (lines.size > 5) {
                        Text("…", fontSize = 12.sp, color = vaultPalette().muted)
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
                    color = vaultPalette().muted,
                )
                Box(Modifier.weight(1f))
                if (item.favorite) {
                    VaultGlyph(VaultIcon.Star, vaultPalette().favorite, Modifier.size(15.dp), filled = true)
                }
            }
        }
    }
}

/** 笔记搜索：标题 + 摘要（正文前 60 字原文）+ 标签 + 正文纯文本，与扩展 matchQuery 一致；不搜 isMarkdown/atts 等内部字段 */
/** 搜索关键词归一化：与扩展 listItems `String(o.query || '').trim().toLowerCase()` 同口径（JS trim） */
internal fun searchQuery(raw: String): String = JsText.trim(raw).lowercase()

/** 密码 tab 列表搜索：标题 + 摘要 + 标签，与扩展 matchQuery（非 note）一致 */
internal fun passwordMatchesQuery(item: VaultItem, q: String): Boolean {
    if (JsText.isBlank(q)) return true
    val hay = listOf(item.title, itemSummary(item), item.tags.joinToString(" ")).joinToString(" ").lowercase()
    return hay.contains(q)
}

internal fun noteMatchesQuery(item: VaultItem, q: String): Boolean {
    val query = searchQuery(q)
    if (JsText.isBlank(query)) return true
    val hay = listOf(
        item.title,
        itemSummary(item),
        item.tags.joinToString(" "),
        Md.plain(item.fields["content"].orEmpty()),
    ).joinToString(" ").lowercase()
    return hay.contains(query)
}
