package com.passvault.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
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
import com.passvault.app.data.AppBindings
import com.passvault.app.data.FieldEntry
import com.passvault.app.data.JsText
import com.passvault.app.data.KdbxVault
import com.passvault.app.data.TagOrder
import com.passvault.app.data.VaultItem
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text

private enum class Kind { TEXT, MULTILINE, DATE, PASSWORD, SECRET }

private data class FieldDef(val key: String, val label: String, val kind: Kind)

private val typeFields: Map<String, List<FieldDef>> = mapOf(
    "password" to listOf(
        FieldDef("username", "用户名 / 邮箱", Kind.TEXT),
        FieldDef("password", "密码", Kind.PASSWORD),
        FieldDef("totpSecret", "2FA 密钥（TOTP Base32，如 JBSWY3DPEHPK3PXP）", Kind.TEXT),
        FieldDef("url", "网址", Kind.TEXT),
        FieldDef("notes", "备注", Kind.MULTILINE),
    ),
    "card" to listOf(
        FieldDef("bank", "发卡银行", Kind.TEXT),
        FieldDef("cardNumber", "卡号", Kind.SECRET),
        FieldDef("cardholder", "持卡人", Kind.TEXT),
        FieldDef("expiry", "有效期（MM/YY）", Kind.TEXT),
        FieldDef("cvv", "安全码（CVV）", Kind.SECRET),
        FieldDef("pin", "取款密码", Kind.SECRET),
        FieldDef("notes", "备注", Kind.MULTILINE),
    ),
    "bank" to listOf(
        FieldDef("bank", "银行", Kind.TEXT),
        FieldDef("accountName", "账户名称", Kind.TEXT),
        FieldDef("accountNumber", "账号", Kind.SECRET),
        FieldDef("branch", "开户网点", Kind.TEXT),
        FieldDef("notes", "备注", Kind.MULTILINE),
    ),
    "identity" to listOf(
        FieldDef("documentType", "证件类型", Kind.TEXT),
        FieldDef("fullName", "姓名", Kind.TEXT),
        FieldDef("documentNumber", "证件号码", Kind.SECRET),
        FieldDef("issuedBy", "签发机构", Kind.TEXT),
        FieldDef("expiresAt", "有效期至", Kind.DATE),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditScreen() {
    val item: VaultItem = App.editingItem ?: run {
        App.screen = Screen.HOME
        return
    }
    val isNew = App.editingIsNew
    // Activity 重建（旋转/深色切换）或从扫码页返回后，用草稿快照恢复未保存的输入
    val draft = remember { App.editDraft?.takeIf { it.itemId == item.id } }

    var type by remember { mutableStateOf(draft?.type ?: item.type) }
    var title by remember { mutableStateOf(draft?.title ?: item.title) }
    val fields = remember { mutableStateMapOf<String, String>().apply { putAll(draft?.fields ?: item.fields) } }
    val entries = remember { mutableStateListOf<FieldEntry>().apply { addAll(draft?.entries ?: item.entries) } }
    var tags by remember { mutableStateOf(draft?.tags ?: item.tags.joinToString(", ")) }
    var fav by remember { mutableStateOf(draft?.favorite ?: item.favorite) }

    // 笔记正文（编辑/预览）与底部 Markdown 工具栏
    var mode by remember { mutableIntStateOf(0) } // 0=编辑 1=预览
    var content by remember { mutableStateOf(TextFieldValue(draft?.content ?: item.fields["content"] ?: "")) }

    // 每次输入都更新草稿快照（不落盘）；Activity 重建后从快照恢复。
    LaunchedEffect(type, title, fields.toMap(), entries.toList(), tags, fav, content.text) {
        App.editDraft = App.EditDraft(
            itemId = item.id,
            type = type,
            title = title,
            fields = LinkedHashMap(fields),
            entries = entries.toList(),
            tags = tags,
            favorite = fav,
            content = content.text,
        )
    }

    var showGen by remember { mutableStateOf(false) }
    var genTarget by remember { mutableStateOf<String?>(null) }
    var typePickerExpanded by remember { mutableStateOf(false) }
    var showTagSheet by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var mergeTarget by remember { mutableStateOf<VaultItem?>(null) }

    // 扫码返回：并入草稿，用户点保存才写入条目
    LaunchedEffect(Unit) {
        App.pendingTotpSecret?.let { secret ->
            fields["totpSecret"] = secret
            App.pendingTotpSecret = null
        }
    }

    fun goBack() {
        App.editDraft = null
        App.discardNoteEdit()
        App.pendingTotpSecret = null
        // 详情是底部弹层：回到主页时若 detailId 还在会自动重新弹出
        App.screen = Screen.HOME
    }

    /** 把表单构建成条目（校验失败返回 null 并 toast）；保存与合并共用 */
    fun buildItem(): VaultItem? {
        if (JsText.isBlank(title)) {
            App.toast("请填写名称")
            return null
        }
        // 完全空白的字段行直接丢弃（和旧版一致），只填了一半的报错，避免悄悄丢数据
        val filledEntries = entries.filterNot { JsText.isBlank(it.key) && JsText.isBlank(it.value) }
        val keys = mutableSetOf<String>()
        for (entry in filledEntries) {
            val error = when {
                JsText.isBlank(entry.key) -> "请填写自定义字段名称"
                KdbxVault.isReservedField(entry.key) -> "「${entry.key}」是保留字段，请换个名称"
                !keys.add(entry.key) -> "自定义字段「${entry.key}」重名，请修改"
                else -> null
            }
            if (error != null) {
                App.toast(error)
                return null
            }
        }
        // 改动历史只记录密码修改（附旧值）
        val oldPassword = item.fields["password"]

        item.type = type
        item.title = title
        item.fields.clear()
        if (type == "note") {
            fields["content"] = content.text
        }
        item.fields.putAll(fields)
        // 顺带清掉旧版本写入的同步/冲突类非密码历史，只保留密码修改
        item.fields["history"]?.let { fields["history"] = it } ?: fields.remove("history")
        item.entries.clear()
        item.entries.addAll(filledEntries)
        item.tags = TagOrder.parseInput(tags)
        item.favorite = fav
        if (!isNew && com.passvault.app.data.History.shouldRecordPasswordChange(type, oldPassword, fields["password"])) {
            com.passvault.app.data.History.record(item.fields, com.passvault.app.data.History.PASSWORD_ACTION, oldPassword)
        }
        return item
    }

    fun save() {
        val edited = buildItem() ?: return
        App.saveItem(edited, isNew)
        App.editDraft = null
        App.screen = Screen.HOME
        App.toast(if (isNew) "已添加" else "已保存")
    }

    /** 合并到已有同名/同应用条目：保留它的网址/备注/Bitwarden 关联，当前填写的非空字段写入，当前重复条目删除 */
    fun mergeInto(target: VaultItem) {
        val src = buildItem() ?: return
        val merged = AppBindings.mergeInto(target, src)
        App.saveItem(merged, isNew = false)
        if (!isNew) App.deleteItem(item.id)
        App.editDraft = null
        App.screen = Screen.HOME
        App.toast("已合并到「" + target.title.ifEmpty { "未命名" } + "」")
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
    // 读取和解密在 IO 线程（App.importNoteAttachment），大文件不会卡住界面
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun stillEditing() = App.screen == Screen.EDIT && App.editingItem === item
    val attPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            App.importNoteAttachment(ctx, uri) { saved ->
                if (!stillEditing()) return@importNoteAttachment
                if (saved == null) {
                    App.toast("附件读取失败（空文件或超过 25MB）")
                } else {
                    val (id, name) = saved
                    fields["atts"] = com.passvault.app.data.NoteAtts.add(fields["atts"], com.passvault.app.data.NoteAtts.Att(id, name))
                    App.toast("已添加附件 $name")
                }
            }
        }
    }

    // 笔记插图：选图 → 存本地 → 光标处插入 monica-image:// 引用（KDBX 同步时作为附件带走）
    val imagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            App.importNoteImage(uri) { imageId ->
                if (!stillEditing()) return@importNoteImage
                if (imageId == null) {
                    App.toast("图片读取失败")
                } else {
                    insert("\n![](${com.passvault.app.data.KdbxVault.IMAGE_REF_PREFIX}$imageId)\n", "")
                }
            }
        }
    }

    BackHandler(enabled = true) { goBack() }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        topBar = {
            VaultHeader(
                title = (if (isNew) "新建" else "编辑") + TypeDefs.of(type).label,
                navigationIcon = {
                    VaultAction(VaultIcon.Back, "返回") { goBack() }
                },
                actions = {
                    VaultAction(VaultIcon.Star, if (fav) "取消收藏" else "收藏", selected = fav) { fav = !fav }
                    VaultButton(text = "保存", onClick = { save() })
                },
            )
        },
        bottomBar = {
            if (type == "note" && mode == 0) {
                Surface(color = vaultPalette().card) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .imePadding()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        VaultButton(text = "≡ 列表", onClick = { insert("- ", "") })
                        VaultButton(text = "☑ 任务", onClick = { insert("- [ ] ", "") })
                        VaultButton(text = "B", onClick = { insert("**", "**") })
                        VaultButton(text = "I", onClick = { insert("*", "*") })
                        VaultButton(text = "S̶", onClick = { insert("~~", "~~") })
                        VaultButton(text = "` 代码", onClick = { insert("`", "`") })
                        VaultButton(text = "― 分隔", onClick = { insert("---\n", "") })
                        VaultButton(text = "链接", onClick = { insert("[文字](", "https://)") })
                        VaultButton(
                            text = "图片",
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
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().background(vaultPalette().background),
            contentAlignment = Alignment.TopCenter,
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp).fillMaxWidth().fillMaxHeight()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            // 新建条目默认收起类型选项，点当前类型卡片后展开。
            VaultCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = isNew, role = Role.Button) {
                        typePickerExpanded = !typePickerExpanded
                    },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    TypeBadge(TypeDefs.of(type), size = 36.dp)
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp),
                    ) {
                        Text(
                            TypeDefs.of(type).label,
                            fontSize = 15.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            color = vaultPalette().text,
                        )
                        Text(
                            if (isNew) "点击${if (typePickerExpanded) "收起" else "展开"}类型选择" else "类型",
                            fontSize = 11.5.sp,
                            color = vaultPalette().muted,
                            modifier = Modifier.padding(top = 1.dp),
                        )
                    }
                    if (isNew) {
                        Text(
                            if (typePickerExpanded) "⌃" else "⌄",
                            fontSize = 18.sp,
                            color = vaultPalette().muted,
                        )
                    }
                }
            }
            if (isNew && typePickerExpanded) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TypeDefs.all.chunked(3).forEach { rowTypes ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowTypes.forEach { meta ->
                                val selected = type == meta.type
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (selected) vaultPalette().accent else vaultPalette().card)
                                        .clickable(role = Role.RadioButton) {
                                            if (type != meta.type) {
                                                type = meta.type
                                                fields.clear()
                                                content = TextFieldValue("")
                                                mode = 0
                                            }
                                            typePickerExpanded = false
                                        }
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    VaultGlyph(typeGlyph(meta.type), if (selected) vaultPalette().onAccent else vaultPalette().accent)
                                    Text(
                                        meta.label,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        color = if (selected) vaultPalette().onAccent else vaultPalette().text,
                                    )
                                }
                            }
                            repeat(3 - rowTypes.size) { Box(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            VaultTextField(
                value = title,
                onValueChange = { App.markActivity(); title = it },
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

            // 绑定应用：包名存 fields["androidPackage"]（自动填充严格包绑定同一字段），详情/列表显示应用图标
            val boundPkg = AppBindings.normalize(fields[AppBindings.FIELD_PACKAGE])
            VaultCard(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                ) {
                    if (boundPkg != null) {
                        BoundAppIcon(boundPkg, size = 34.dp)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(
                                AppBindings.labelOf(androidx.compose.ui.platform.LocalContext.current, boundPkg, fields[AppBindings.FIELD_LABEL]),
                                fontSize = 14.sp,
                                color = vaultPalette().text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                boundPkg,
                                fontSize = 11.sp,
                                color = vaultPalette().muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        VaultAction(VaultIcon.Clear, "清除绑定") {
                            fields.remove(AppBindings.FIELD_PACKAGE)
                            fields.remove(AppBindings.FIELD_LABEL)
                            App.markActivity()
                        }
                    } else {
                        Text("未绑定应用", fontSize = 13.sp, color = vaultPalette().muted, modifier = Modifier.weight(1f))
                    }
                    VaultAction(VaultIcon.Add, "选择应用") { showAppPicker = true }
                }
            }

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
                            color = if (on) vaultPalette().accent else vaultPalette().card,
                        ) {
                            Text(
                                label,
                                fontSize = 13.sp,
                                color = if (on) vaultPalette().onAccent else vaultPalette().text,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
                if (mode == 0) {
                    VaultTextField(
                        value = content,
                        onValueChange = { App.markActivity(); content = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp)
                            .padding(top = 4.dp),
                        label = "记点什么…（支持 Markdown）",
                        useLabelAsPlaceholder = true,
                        singleLine = false,
                    )
                } else {
                    VaultCard(modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp)
                        .padding(top = 8.dp)
                    ) {
                        if (content.text.isBlank()) {
                            Text(
                                "暂无内容",
                                fontSize = 13.sp,
                                color = vaultPalette().muted,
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
                            VaultGlyph(VaultIcon.Attach, vaultPalette().accent)
                            Text(
                                att.name,
                                fontSize = 13.sp,
                                color = vaultPalette().text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(start = 8.dp),
                            )
                            VaultAction(VaultIcon.Clear, "移除附件", onClick = {
                                fields["atts"] = App.removeNoteAttachment(att.id, fields["atts"])
                            })
                        }
                    }
                }
                VaultButton(
                    text = "添加附件",
                    onClick = { attPicker.launch("*/*") },
                    modifier = Modifier.padding(top = 6.dp),
                )
            } else {
                VaultCard(Modifier.padding(top = 12.dp)) {
                    Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
                        typeFields[type]?.forEach { def ->
                            val isPw = def.kind == Kind.PASSWORD
                            val isSecret = isPw || def.kind == Kind.SECRET
                            Text(def.label, fontSize = 13.sp, color = vaultPalette().muted, modifier = Modifier.padding(top = 10.dp))
                            VaultTextField(
                                value = fields[def.key] ?: "",
                                onValueChange = { App.markActivity(); fields[def.key] = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                singleLine = def.kind != Kind.MULTILINE,
                                visualTransformation = if (isSecret && (isNew || def.kind == Kind.SECRET)) PasswordVisualTransformation() else VisualTransformation.None,
                                keyboardOptions = when {
                                    isSecret -> KeyboardOptions(keyboardType = KeyboardType.Password)
                                    def.kind == Kind.DATE -> KeyboardOptions(keyboardType = KeyboardType.Number)
                                    else -> KeyboardOptions.Default
                                },
                                trailingIcon = when {
                                    isPw -> {
                                        {
                                            VaultAction(VaultIcon.Dice, "密码生成器") { showGen = true; genTarget = def.key }
                                        }
                                    }
                                    def.key == "totpSecret" -> {
                                        {
                                            IconButton(onClick = {
                                                // 扫码页会离开组合、所有 remember 状态丢失：
                                                // 先把当前编辑完整暂存回 editingItem，扫码回来不丢
                                                item.type = type
                                                item.title = title
                                                item.favorite = fav
                                                item.tags = TagOrder.parseInput(tags)
                                                item.fields.clear()
                                                item.fields.putAll(fields)
                                                if (type == "note") item.fields["content"] = content.text
                                                // 同步草稿快照：LaunchedEffect 是异步的，最后一次输入后立刻点扫码时它可能还没更新
                                                App.editDraft = App.EditDraft(
                                                    itemId = item.id,
                                                    type = type,
                                                    title = title,
                                                    fields = LinkedHashMap(fields),
                                                    entries = entries.toList(),
                                                    tags = tags,
                                                    favorite = fav,
                                                    content = content.text,
                                                )
                                                App.screen = Screen.QR_SCAN
                                            }) { Text("📷", fontSize = 15.sp) }
                                        }
                                    }
                                    else -> null
                                },
                            )
                        }
                    }
                }
            }

            Text(
                "自定义字段（勾选「密」后在详情页隐藏，导出为 KDBX 受保护字段）",
                fontSize = 13.sp,
                color = vaultPalette().muted,
                modifier = Modifier.padding(top = 14.dp),
            )
            entries.forEachIndexed { i, _ ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        VaultTextField(
                            value = entries[i].key,
                            onValueChange = { App.markActivity(); entries[i] = entries[i].copy(key = it) },
                            modifier = Modifier.fillMaxWidth(),
                            label = "字段名称",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                        )
                        VaultTextField(
                            value = entries[i].value,
                            onValueChange = { App.markActivity(); entries[i] = entries[i].copy(value = it) },
                            modifier = Modifier.fillMaxWidth(),
                            label = "字段值",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            keyboardOptions = if (entries[i].secret) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
                            visualTransformation = if (entries[i].secret) PasswordVisualTransformation() else VisualTransformation.None,
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(start = 6.dp)) {
                        Text("密", fontSize = 11.sp, color = vaultPalette().muted)
                        Checkbox(
                            state = ToggleableState(entries[i].secret),
                            onClick = { entries[i] = entries[i].copy(secret = !entries[i].secret) },
                        )
                    }
                    VaultAction(VaultIcon.Clear, "移除字段") { entries.removeAt(i) }
                }
            }
            VaultButton(
                text = "＋ 添加自定义字段",
                onClick = { entries.add(FieldEntry()) },
                modifier = Modifier.padding(vertical = 4.dp),
            )

            val currentTags = TagOrder.parseInput(tags)
            Text("标签", fontSize = 13.sp, color = vaultPalette().muted, modifier = Modifier.padding(top = 12.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (currentTags.isEmpty()) {
                    Text(
                        "未添加标签",
                        fontSize = 14.sp,
                        color = vaultPalette().muted,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        currentTags.forEach { tag ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(vaultPalette().soft)
                                    .clickable(role = Role.Button) { showTagSheet = true }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    tag,
                                    fontSize = 13.sp,
                                    color = vaultPalette().accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                VaultButton(
                    text = if (currentTags.isEmpty()) "选择标签" else "编辑",
                    onClick = { showTagSheet = true },
                )
            }
        }
        }
    }


    PasswordGeneratorSheet(
        show = showGen && genTarget != null,
        onDismiss = { showGen = false },
        onUse = { pw ->
            genTarget?.let { fields[it] = pw }
            showGen = false
        },
    )
    if (showTagSheet) {
        TagPickerSheet(
            initial = TagOrder.parseInput(tags),
            onDismiss = { showTagSheet = false },
            onSave = { picked ->
                tags = picked.joinToString(", ")
                showTagSheet = false
            },
        )
    }
    if (showAppPicker) {
        AppPickerDialog(
            current = AppBindings.normalize(fields[AppBindings.FIELD_PACKAGE]),
            onDismiss = { showAppPicker = false },
            onPick = { pkg, label ->
                if (pkg == null) {
                    fields.remove(AppBindings.FIELD_PACKAGE)
                    fields.remove(AppBindings.FIELD_LABEL)
                } else {
                    fields[AppBindings.FIELD_PACKAGE] = pkg
                    if (label != null) fields[AppBindings.FIELD_LABEL] = label else fields.remove(AppBindings.FIELD_LABEL)
                    // 已有同名（忽略大小写）或绑定同一应用的条目：提示合并，避免列表出现两条重复条目
                    val cands = AppBindings.mergeCandidates(
                        App.vault?.items.orEmpty(), if (isNew) null else item.id, type, pkg, title,
                    )
                    if (cands.isNotEmpty()) mergeTarget = cands.first()
                }
                App.markActivity()
                showAppPicker = false
            },
        )
    }
    mergeTarget?.let { target ->
        VaultDialog(show = true, title = "合并到已有条目？", onDismissRequest = { mergeTarget = null }) {
            val samePkg = AppBindings.packageOf(target) != null &&
                AppBindings.packageOf(target) == AppBindings.normalize(fields[AppBindings.FIELD_PACKAGE])
            val url = target.fields["url"]?.takeIf { !JsText.isBlank(it) }
            Text(
                "已存在" + (if (samePkg) "绑定同一应用" else "同名") + "条目「" + target.title.ifEmpty { "未命名" } + "」" +
                    (url?.let { "（" + it + "）" } ?: "") +
                    "。合并后保留它的网址、备注与 Bitwarden 关联，把当前填写的账号、密码等写入，并删除当前重复条目。",
                fontSize = 14.sp,
                color = vaultPalette().text,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                VaultButton(text = "不合并", onClick = { mergeTarget = null })
                VaultButton(text = "合并", onClick = { val t = target; mergeTarget = null; mergeInto(t) })
            }
        }
    }
    }
}
