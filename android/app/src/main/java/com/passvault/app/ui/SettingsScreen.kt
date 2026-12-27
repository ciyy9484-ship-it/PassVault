package com.passvault.app.ui

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.App
import com.passvault.app.R
import android.content.Context
import com.passvault.app.autofill.BrowserAutofillBinding
import com.passvault.app.autofill.BrowserPackageClassifier
import com.passvault.app.autofill.BrowserTrust
import com.passvault.app.autofill.SelfCheckItem
import com.passvault.app.autofill.SelfCheckState
import com.passvault.app.autofill.SelfCheckTone
import com.passvault.app.autofill.selfCheckItemDetail
import com.passvault.app.autofill.selfCheckItemStatus
import com.passvault.app.autofill.selfCheckItemSummary
import com.passvault.app.autofill.selfCheckSummary
import com.passvault.app.data.LauncherIcons
import com.passvault.app.applyCaptureProtection
import com.passvault.app.rememberActivity
import com.passvault.app.data.Prefs
import com.passvault.app.data.AppLog
import com.passvault.app.data.UpdateChecker
import com.passvault.app.data.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SETTINGS_SUBS = mapOf(
    "sync" to "同步与自动锁定",
    "security" to "安全",
    "appearance" to "外观与主题",
    "bitwarden" to "Bitwarden",
    "backup" to "备份与导入导出",
    "trash" to "回收站",
    "about" to "关于",
    "logs" to "日志",
)

/** 导入文件大小上限：保险库再大也远小于这个量级，超限基本是误选了大文件 */
private const val MAX_IMPORT_BYTES = 50L * 1024 * 1024

/** 重新枚举浏览器并跑一遍自检，返回可渲染的整卡状态。 */
private fun loadSelfCheck(ctx: Context): SelfCheckState {
    // 过滤掉无默认浏览器时 resolveActivity 返回的 ResolverActivity（包名 android）
    val results = BrowserAutofillBinding.checkAll(ctx, ctx.packageName)
        .filter { it.packageName != "android" }
    return SelfCheckState().recheck(
        results = results,
        tierOf = { pkg -> BrowserPackageClassifier.tierOf(ctx, pkg) },
        labelOf = { result -> result.label },
        trustOf = { pkg -> BrowserTrust.stateOf(ctx, pkg) },
    )
}

/** 引导步骤里的界面截图占位框，后续可替换成真实截图。 */
@Composable
private fun ScreenshotPlaceholder(step: Int) {
    val c = vaultPalette()
    Box(
        Modifier.fillMaxWidth().heightIn(min = 96.dp).padding(vertical = 2.dp)
            .drawBehind {
                drawRoundRect(
                    color = c.muted.copy(alpha = 0.55f),
                    style = Stroke(
                        width = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(12.dp.toPx(), 8.dp.toPx()), 0f,
                        ),
                    ),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text("界面截图占位 · 第 $step 步", fontSize = VaultStyle.caption, color = c.muted)
    }
}

/** 单个引导步骤：标题 + 最多 3 行的短句 + 截图占位 + 操作按钮。 */
@Composable
private fun GuideStepBlock(
    step: Int,
    title: String,
    lines: List<String>,
    buttons: @Composable () -> Unit,
) {
    val c = vaultPalette()
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontSize = VaultStyle.callout, fontWeight = FontWeight.Medium, color = c.text)
        lines.forEach { line ->
            Text(
                line,
                fontSize = VaultStyle.caption,
                color = c.muted,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ScreenshotPlaceholder(step)
        buttons()
    }
}

/** 三步引导：每一步都能原地重新检测，不再提供点不动的死路 CTA。 */
@Composable
private fun BrowserGuideSection(
    item: SelfCheckItem,
    onOpenSystemSettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onRecheck: () -> Unit,
) {
    val serviceLabel = stringResource(R.string.autofill_service_label)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = VaultStyle.inset, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GuideStepBlock(
            step = 1,
            title = stringResource(R.string.browser_guide_step1_title),
            lines = listOf(
                stringResource(R.string.browser_guide_step1_line1, serviceLabel),
                stringResource(R.string.browser_guide_step1_line2),
                stringResource(R.string.browser_guide_step1_note),
            ),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VaultButton(text = "重新检测", onClick = onRecheck)
            }
        }
        GuideStepBlock(
            step = 2,
            title = "第 2 步 · 重新绑定系统自动填充",
            lines = listOf(
                "打开手机设置 → 自动填充服务。",
                "先选「无」→ 回到桌面 → 再选回「PassVault 自动填充」。",
            ),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VaultButton(text = "打开系统设置", onClick = onOpenSystemSettings)
                VaultButton(text = "重新检测", onClick = onRecheck)
            }
        }
        GuideStepBlock(
            step = 3,
            title = "第 3 步 · 回来再检测一次",
            lines = listOf(
                "点「重新检测」立即刷新整张卡。",
                "如果仍未连接：可以清除浏览器应用数据（会清掉本机书签、历史、登录状态，账号同步的能恢复）。",
                "这个浏览器版本可能不支持第三方自动填充，可以换用 Brave / Chrome 等已验证浏览器。",
            ),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VaultButton(text = "重新检测", onClick = onRecheck)
                VaultButton(text = "打开浏览器应用信息", onClick = onOpenAppInfo)
            }
        }
    }
}

/** 浏览器自检行：彩色圆点区分连接状态，可点击时带箭头。 */
@Composable
private fun BrowserBindingRow(
    title: String,
    summary: String,
    dotColor: Color,
    clickable: Boolean,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = vaultPalette()
    Row(
        Modifier.fillMaxWidth()
            .then(
                if (clickable) Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
                else Modifier
            )
            .heightIn(min = 62.dp)
            .padding(horizontal = VaultStyle.inset, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(12.dp).background(dotColor, CircleShape))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = VaultStyle.body, fontWeight = FontWeight.Medium, color = c.text)
            if (summary.isNotBlank()) {
                Text(summary, fontSize = VaultStyle.caption, color = c.muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (trailing != null) trailing()
        if (clickable) VaultGlyph(VaultIcon.Next, c.muted, Modifier.size(17.dp))
    }
}

@Composable
fun SettingsContent(padding: androidx.compose.foundation.layout.PaddingValues) {
    val ctx = LocalContext.current
    val activity = rememberActivity()

    var davUrl by remember { mutableStateOf(Prefs.davUrl(ctx)) }
    var davUser by remember { mutableStateOf(Prefs.davUser(ctx)) }
    var davPass by remember { mutableStateOf(Prefs.davPass(ctx) ?: "") }
    var davSyncPw by remember { mutableStateOf("") }
    var davDir by remember { mutableStateOf(Prefs.davDir(ctx)) }
    var autosync by remember { mutableStateOf(Prefs.autosync(ctx)) }
    var blockCapture by remember { mutableStateOf(Prefs.blockCapture(ctx)) }
    var biometric by remember { mutableStateOf(Prefs.biometric(ctx)) }
    var onlineIcons by remember { mutableStateOf(Prefs.onlineIcons(ctx)) }
    var autofillEnabled by remember { mutableStateOf(Prefs.autofillEnabled(ctx)) }
    var autofillInline by remember { mutableStateOf(Prefs.autofillInline(ctx)) }
    var browserSave by remember { mutableStateOf(Prefs.browserSave(ctx)) }
    var browserUpdate by remember { mutableStateOf(Prefs.browserUpdate(ctx)) }
    var isSystemAutofill by remember {
        mutableStateOf(
            runCatching {
                ctx.getSystemService(android.view.autofill.AutofillManager::class.java)
                    ?.hasEnabledAutofillServices() == true
            }.getOrDefault(false)
        )
    }
    var selfCheck by remember { mutableStateOf(loadSelfCheck(ctx)) }
    fun refreshAutofillState() {
        isSystemAutofill = runCatching {
            ctx.getSystemService(android.view.autofill.AutofillManager::class.java)
                ?.hasEnabledAutofillServices() == true
        }.getOrDefault(false)
        selfCheck = loadSelfCheck(ctx)
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, ctx) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                refreshAutofillState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val lockOptions = listOf("不自动锁定", "1 分钟", "5 分钟", "10 分钟", "30 分钟")
    val lockValues = listOf(0, 1, 5, 10, 30)
    var lockSel by remember { mutableIntStateOf(lockValues.indexOf(Prefs.lockMin(ctx)).coerceAtLeast(0)) }

    var testing by remember { mutableStateOf(false) }
    var trustDialogPkg by remember { mutableStateOf<String?>(null) }
    var trustDialogLabel by remember { mutableStateOf("") }
    var trustMoreExpanded by remember { mutableStateOf(false) }
    var showChangePw by remember { mutableStateOf(false) }
    var showWipe by remember { mutableStateOf(false) }
    var showPurge by remember { mutableStateOf(false) }
    var pendingPlainExport by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<ByteArray?>(null) }

    // Bitwarden 登录表单（会话材料保存在 Prefs，主密码只留在输入框）
    var bwUrl by remember { mutableStateOf(Prefs.bwServer(ctx).ifBlank { "https://vault.bitwarden.com" }) }
    var bwEmail by remember { mutableStateOf(Prefs.bwEmail(ctx)) }
    var bwPw by remember { mutableStateOf("") }
    var bwTotp by remember { mutableStateOf("") }

    fun saveBw() {
        Prefs.setBwAccount(ctx, bwUrl, bwEmail)
    }

    var showCrashLog by remember { mutableStateOf(false) }

    // 检查更新（设置 → 关于）：正在检查 / 查询结果 / 失败原因，三者只会有一个非空
    var updateChecking by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }
    var showUpdate by remember { mutableStateOf(false) }

    val appVersion = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
    }

    fun openVerifiedUrl(url: String, failMsg: String) {
        if (!url.startsWith("https://", ignoreCase = true)) {
            App.toast(failMsg)
            return
        }
        runCatching {
            ctx.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { App.toast(failMsg) }
    }

    fun runUpdateCheck() {
        if (updateChecking) return
        showUpdate = true
        updateChecking = true
        updateInfo = null
        updateError = null
        App.scope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { UpdateChecker.fetchLatest() } }
            updateChecking = false
            res.onSuccess { updateInfo = it }
                .onFailure { updateError = it.message ?: it.javaClass.simpleName }
        }
    }

    // 修改主密码弹窗
    var oldPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var newPw2 by remember { mutableStateOf("") }
    // 改密码要等缓存重新加密落盘，期间按钮要禁用，否则连点会报「当前主密码不正确」
    var changingPw by remember { mutableStateOf(false) }

    // 导入密码弹窗
    var importPw by remember { mutableStateOf("") }

    // 从 WebDAV 导入（两端主密码不一致时）
    var showDavImport by remember { mutableStateOf(false) }
    var davImportPw by remember { mutableStateOf("") }
    var davImporting by remember { mutableStateOf(false) }

    /**
     * 导出通用流程：内容在主线程从 vault 取（vault 只在主线程改，IO 线程直接遍历会撞上并发修改），
     * 只有写文件在 IO。
     */
    fun runExport(uri: android.net.Uri?, fail: String, done: String, prepare: suspend () -> ByteArray) {
        if (uri == null) return
        App.scope.launch {
            try {
                val bytes = prepare()
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw Exception("无法写入所选位置")
                }
                App.toast(done)
            } catch (e: Exception) {
                App.toast("$fail：${e.message}")
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        // .pvault 是本机缓存原文件：导出的是最近一次落盘的快照
        runExport(uri, fail = "导出失败", done = "已导出") {
            withContext(Dispatchers.IO) { App.cacheBytes() } ?: throw Exception("本地缓存不可用，请先解锁并等待保存完成")
        }
    }
    val exportKdbxLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-kdbx")
    ) { uri ->
        // exportKdbxBytes 在主线程冻结快照、去 IO 线程编码：期间的编辑不会让导出读到半截数据
        runExport(uri, fail = "导出失败", done = "KDBX 已导出（KeePass 可直接打开）") {
            App.exportKdbxBytes() ?: throw Exception("请先解锁保险库")
        }
    }
    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        runExport(uri, fail = "导出失败", done = "Bitwarden JSON 已导出") {
            (App.exportJsonText() ?: throw Exception("没有数据")).toByteArray(Charsets.UTF_8)
        }
    }
    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        runExport(uri, fail = "导出失败", done = "CSV 已导出") {
            (App.exportCsvText() ?: throw Exception("没有数据")).toByteArray(Charsets.UTF_8)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            // 大文件读取放 IO，避免选完文件后主线程卡住
            App.scope.launch(Dispatchers.IO) {
                try {
                    // 导入是无上限读入内存的操作：先问大小，再限制读取量，避免误选大文件 OOM
                    val declared = runCatching {
                        ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                    }.getOrDefault(-1L)
                    if (declared > MAX_IMPORT_BYTES) {
                        withContext(Dispatchers.Main) { App.toast("文件过大（>${MAX_IMPORT_BYTES / 1024 / 1024}MB），无法导入") }
                        return@launch
                    }
                    val bytes = ctx.contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_IMPORT_BYTES) throw Exception("文件过大（>${MAX_IMPORT_BYTES / 1024 / 1024}MB）")
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                    withContext(Dispatchers.Main) {
                        pendingImport = bytes
                        importPw = ""
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { App.toast("读取文件失败：" + e.message) }
                }
            }
        }
    }

    fun saveDav() {
        if (davUrl.isNotBlank()) {
            com.passvault.app.data.UrlPolicy.error(davUrl)?.let {
                App.toast(it)
                return
            }
        }
        Prefs.setDav(ctx, com.passvault.app.data.UrlPolicy.normalize(davUrl), davUser, davPass, davDir)
        if (App.davConfigured()) {
            App.syncStatus = if (App.unlocked) "WebDAV 已配置，点「同步」立即生效" else App.syncStatus
        }
    }

    // ---------- 二级页导航 ----------
    var settingsSub by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = settingsSub != null) { settingsSub = null }

    if (settingsSub == null) {
        // ---------- 根菜单：分组入口 ----------
        Column(
            modifier = Modifier
                .fillMaxSize().background(vaultPalette().background)
                .padding(padding).consumeWindowInsets(padding).statusBarsPadding().imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Text("设置", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = vaultPalette().text,
                modifier = Modifier.padding(top = 12.dp))
            VaultSection(text = "通用")
            VaultCard(modifier = Modifier.fillMaxWidth()) {
                VaultArrow(
                    icon = VaultIcon.Sync,
                    tint = Color(0xFF3478F6),
                    title = "同步与自动锁定",
                    summary = "WebDAV 账号、自动同步、自动锁定时间",
                    onClick = { settingsSub = "sync" }
                )
                VaultDivider()
                VaultArrow(
                    icon = VaultIcon.Lock,
                    tint = Color(0xFF209763),
                    title = "安全",
                    summary = "截图与录屏、生物识别解锁、修改主密码、清空数据",
                    onClick = { settingsSub = "security" }
                )
                VaultDivider()
                VaultArrow(
                    icon = VaultIcon.Palette,
                    tint = Color(0xFFA05BD7),
                    title = "外观与主题",
                    summary = "颜色主题、深浅模式",
                    onClick = { settingsSub = "appearance" }
                )
            }
            VaultSection(text = "数据")
            VaultCard(modifier = Modifier.fillMaxWidth()) {
                VaultArrow(
                    icon = VaultIcon.Shield,
                    tint = Color(0xFF3478F6),
                    title = "Bitwarden",
                    summary = if (App.bwHasSession()) "已连接 · 可增量拉取" else "连接官方云端或 Vaultwarden",
                    onClick = { settingsSub = "bitwarden" }
                )
                VaultDivider()
                VaultArrow(
                    icon = VaultIcon.Box,
                    tint = Color(0xFFEA8025),
                    title = "备份与导入导出",
                    summary = "KDBX / Bitwarden JSON / CSV / .pvault",
                    onClick = { settingsSub = "backup" }
                )
                VaultDivider()
                VaultArrow(
                    icon = VaultIcon.Trash,
                    tint = Color(0xFFB0525C),
                    title = "回收站",
                    summary = "已删除的条目，可恢复或清空",
                    onClick = { settingsSub = "trash" }
                )
            }
            VaultSection(text = "其他")
            VaultCard(modifier = Modifier.fillMaxWidth()) {
                VaultArrow(
                    icon = VaultIcon.Note,
                    tint = Color(0xFF637286),
                    title = "日志",
                    summary = "同步记录、错误原因、崩溃排查",
                    onClick = { settingsSub = "logs" }
                )
                VaultDivider()
                VaultArrow(
                    icon = VaultIcon.Info,
                    tint = Color(0xFF3478F6),
                    title = "关于",
                    summary = "版本与格式说明",
                    onClick = { settingsSub = "about" }
                )
            }
        }
    } else {
        // ---------- 二级页 ----------
        Column(
            modifier = Modifier
                .fillMaxSize().background(vaultPalette().background)
                .padding(padding).consumeWindowInsets(padding).statusBarsPadding().imePadding()
        ) {
            // 二级页头部固定不动（不随内容滚动）；嵌套 Scaffold 的 TopAppBar 在 miuix 里不渲染，所以手写
            Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                VaultAction(VaultIcon.Back, "返回设置") { settingsSub = null }
                Text(
                    SETTINGS_SUBS[settingsSub] ?: "设置",
                    fontSize = 20.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = vaultPalette().text,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            // 只有下面的内容区滚动
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                when (settingsSub) {
                    "sync" -> {
                        VaultSection(text = "WebDAV")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                VaultTextField(
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    value = davUrl,
                                    onValueChange = { davUrl = it },
                                    label = "服务器地址",
                                    useLabelAsPlaceholder = true,
                                    singleLine = true,
                                )
                                VaultTextField(
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    value = davUser,
                                    onValueChange = { davUser = it },
                                    label = "账号",
                                    useLabelAsPlaceholder = true,
                                    singleLine = true,
                                )
                                VaultTextField(
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    value = davPass,
                                    onValueChange = { davPass = it },
                                    label = "密码 / 应用密码",
                                    useLabelAsPlaceholder = true,
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                )
                                VaultTextField(
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    value = davDir,
                                    onValueChange = { davDir = it },
                                    label = "目录名",
                                    useLabelAsPlaceholder = true,
                                    singleLine = true,
                                )
                                VaultTextField(
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    value = davSyncPw,
                                    onValueChange = { davSyncPw = it },
                                    label = if (Prefs.hasSyncPass(ctx))
                                        "同步库密码（已保存，留空不修改）"
                                    else
                                        "同步库密码（所有设备共用一个）",
                                    useLabelAsPlaceholder = true,
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                )
                                VaultButton(
                                    text = "保存同步库密码",
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = davSyncPw.isNotBlank() && davUrl.isNotBlank(),
                                    onClick = {
                                        saveDav()
                                        App.changeSyncPassword(davSyncPw) { err ->
                                            if (err == null) {
                                                davSyncPw = ""
                                                App.toast("同步库密码已保存 ✓")
                                            } else {
                                                App.toast("保存失败：$err")
                                            }
                                        }
                                    },
                                )
                                Text(
                                    "支持坚果云（https://dav.jianguoyun.com/dav/）、Alist、Nextcloud、InfiniCloud 等。密码以 Android Keystore 加密保存。",
                                    fontSize = 13.sp,
                                    color = vaultPalette().muted,
                                )
                                Text(
                                    "「同步库密码」用来加解密 WebDAV 上的 KDBX，和本机主密码是两回事；多台设备填同一个即可，主密码各自不同也没关系。",
                                    fontSize = 13.sp,
                                    color = vaultPalette().muted,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    VaultButton(
                                        text = if (testing) "测试中…" else "测试连接",
                                        enabled = !testing,
                                        onClick = {
                                            saveDav()
                                            testing = true
                                            App.scope.launch {
                                                val msg = withContext(Dispatchers.IO) {
                                                    try {
                                                        val pass = if (Prefs.hasDavPass(ctx)) {
                                                            Prefs.davPass(ctx) ?: throw Exception("密码无法解密，请重新输入")
                                                        } else ""
                                                        com.passvault.app.data.WebDavClient(
                                                            com.passvault.app.data.DavConfig(
                                                                Prefs.davUrl(ctx), Prefs.davUser(ctx), pass, Prefs.davDir(ctx)
                                                            )
                                                        ).test()
                                                        "连接成功 ✓"
                                                    } catch (e: Exception) {
                                                        e.message ?: "失败"
                                                    }
                                                }
                                                AppLog.log("dav", "测试连接结果：$msg")
                                                App.toast(msg)
                                                testing = false
                                            }
                                        }
                                    )
                                    VaultButton(
                                        text = "立即同步",
                                        enabled = !App.syncing && davUrl.isNotBlank(),
                                        onClick = {
                                            saveDav()
                                            App.syncNow(false)
                                        }
                                    )
                                }
                            }
                            VaultButton(
                                text = "从 WebDAV 导入（需远端主密码）",
                                modifier = Modifier.fillMaxWidth(),
                                enabled = davUrl.isNotBlank(),
                                onClick = {
                                    saveDav()
                                    davImportPw = ""
                                    showDavImport = true
                                },
                            )
                        }
                        VaultCard(modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                        ) {
                            VaultSwitch(
                                title = "自动同步",
                                summary = "修改数据后自动推送到 WebDAV",
                                checked = autosync,
                                onCheckedChange = {
                                    autosync = it
                                    Prefs.setAutosync(ctx, it)
                                    if (it) App.scheduleSync()
                                },
                            )
                        }
                        VaultCard(modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                        ) {
                            VaultDropdown(
                                title = "自动锁定",
                                summary = "无操作超过该时间后锁定保险库",
                                items = lockOptions,
                                selectedIndex = lockSel,
                                onSelectedIndexChange = {
                                    lockSel = it
                                    Prefs.setLockMin(ctx, lockValues[it])
                                },
                            )
                        }
                    }

                    "security" -> {
                        VaultSection(text = "屏幕保护")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            VaultSwitch(
                                title = "禁止截图和录屏",
                                summary = "关闭后，截图、录屏和最近任务预览可能显示密码",
                                checked = blockCapture,
                                onCheckedChange = {
                                    activity.applyCaptureProtection(it)
                                    Prefs.setBlockCapture(ctx, it)
                                    blockCapture = it
                                }
                            )
                        }
                        VaultSection(text = "剪贴板")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            val clipOptions = Prefs.CLIP_CLEAR_OPTIONS
                            var clipSec by remember { mutableIntStateOf(Prefs.clipClearSec(ctx)) }
                            VaultDropdown(
                                title = "敏感内容自动清除",
                                summary = "复制密码 / 验证码后，到时自动清空剪贴板",
                                items = clipOptions.map { "$it 秒" },
                                selectedIndex = clipOptions.indexOf(clipSec).coerceAtLeast(0),
                                onSelectedIndexChange = {
                                    clipSec = clipOptions[it]
                                    Prefs.setClipClearSec(ctx, clipSec)
                                },
                            )
                        }
                        VaultSection(text = "解锁")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            VaultSwitch(
                                title = "生物识别解锁",
                                summary = when {
                                    !biometric -> "开启后可用指纹 / 人脸解锁（需先解锁）"
                                    App.biometricCompatMode() ->
                                        "已开启（兼容模式：本机密钥未绑定生物识别，安全性较低，常见于 root 或解锁引导的设备）"
                                    else -> "已开启，下次可用指纹 / 人脸快速解锁"
                                },
                                checked = biometric,
                                onCheckedChange = {
                                    if (it) {
                                        if (!App.unlocked) {
                                            App.toast("请先解锁后再开启")
                                        } else {
                                            App.enableBiometric(activity) { err ->
                                                if (err == null) {
                                                    biometric = true
                                                    App.toast(
                                                        if (App.biometricCompatMode()) "已开启（兼容模式，安全性较低）"
                                                        else "已开启生物识别解锁"
                                                    )
                                                } else {
                                                    App.toast(err)
                                                }
                                            }
                                        }
                                    } else {
                                        App.disableBiometric()
                                        biometric = false
                                    }
                                },
                            )
                            VaultSwitch(
                                title = "在线网站图标",
                                summary = "开启后会向第三方图标服务查询你保存的域名；默认关闭，只用本地缓存",
                                checked = onlineIcons,
                                onCheckedChange = {
                                    onlineIcons = it
                                    Prefs.setOnlineIcons(ctx, it)
                                },
                            )
                        }
                        VaultSection(text = "自动填充")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            VaultArrow(
                                icon = VaultIcon.Key,
                                title = "系统自动填充服务",
                                summary = if (isSystemAutofill) "已启用 PassVault 作为系统自动填充服务" else "点击前往系统设置启用 PassVault",
                                onClick = {
                                    runCatching {
                                        val intent = android.content.Intent(
                                            android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE,
                                            android.net.Uri.parse("package:${ctx.packageName}"),
                                        )
                                        ctx.startActivity(intent)
                                    }.onFailure {
                                        App.toast("请在系统设置 → 自动填充服务中选择 PassVault")
                                    }
                                },
                            )
                        }
                        // 动态枚举已安装浏览器 + 系统绑定交叉判定，卡片右上角随时可重新检测
                        val visibleBindings = selfCheck.items
                        VaultSection(text = "浏览器自动填充")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            val c = vaultPalette()
                            if (visibleBindings.isEmpty()) {
                                // 空态：一个浏览器都没枚举到时也要给出明确提示与重新检测入口
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = VaultStyle.inset, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.browser_empty_title),
                                        fontSize = VaultStyle.body,
                                        fontWeight = FontWeight.Medium,
                                        color = c.text,
                                    )
                                    Text(
                                        stringResource(R.string.browser_empty_desc),
                                        fontSize = VaultStyle.caption,
                                        color = c.muted,
                                    )
                                    VaultButton(text = "重新检测", onClick = { refreshAutofillState() })
                                }
                            } else {
                                val allConnected = visibleBindings.all { it.connected }
                                var expandedPackage by remember { mutableStateOf<String?>(null) }
                                val firstGuide = visibleBindings.firstOrNull { it.needsGuide }?.packageName
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = VaultStyle.inset, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                                ) {
                                    Box(Modifier.size(12.dp).background(
                                        if (allConnected) c.success else c.favorite, CircleShape))
                                    Text(
                                        selfCheckSummary(visibleBindings),
                                        fontSize = VaultStyle.body,
                                        fontWeight = FontWeight.Medium,
                                        color = c.text,
                                        modifier = Modifier.weight(1f),
                                    )
                                    VaultButton(text = "重新检测", onClick = { refreshAutofillState() })
                                }
                                VaultDivider()
                                val trustAction = stringResource(R.string.browser_trust_action)
                                val revokeAction = stringResource(R.string.browser_trust_revoke)
                                val revokedToast = stringResource(R.string.browser_trust_revoked_toast)
                                visibleBindings.forEach { item ->
                                    val tone = item.tone
                                    val dotColor = when (tone) {
                                        SelfCheckTone.GREEN -> c.success
                                        SelfCheckTone.YELLOW -> c.favorite
                                        SelfCheckTone.GRAY -> c.muted
                                    }
                                    val expanded = item.needsGuide && (
                                        expandedPackage == item.packageName ||
                                            (expandedPackage == null && item.packageName == firstGuide)
                                    )
                                    val clickable = item.needsGuide
                                    val status = selfCheckItemStatus(item)
                                    val rowTitle = if (status.isBlank()) item.label else "${item.label}  $status"
                                    val rowSummary = buildList {
                                        val s = selfCheckItemSummary(item)
                                        if (s.isNotBlank() && s != status) add(s)
                                        val d = selfCheckItemDetail(item)
                                        if (d.isNotBlank() && d != s && d != status) add(d)
                                    }.joinToString("\n")
                                    val trailingAction: (@Composable () -> Unit)? = if (item.canRevokeTrust) {
                                        {
                                            VaultButton(
                                                text = revokeAction,
                                                onClick = {
                                                    BrowserTrust.revoke(ctx, item.packageName)
                                                    BrowserPackageClassifier.invalidate()
                                                    refreshAutofillState()
                                                    App.toast(revokedToast)
                                                },
                                            )
                                        }
                                    } else if (item.canTrust) {
                                        {
                                            VaultButton(
                                                text = trustAction,
                                                onClick = {
                                                    trustDialogPkg = item.packageName
                                                    trustDialogLabel = item.label
                                                    trustMoreExpanded = false
                                                },
                                            )
                                        }
                                    } else null
                                    Column(Modifier.fillMaxWidth()) {
                                        BrowserBindingRow(
                                            title = rowTitle,
                                            summary = rowSummary,
                                            dotColor = dotColor,
                                            clickable = clickable,
                                            onClick = {
                                                expandedPackage = if (expanded) "" else item.packageName
                                            },
                                            trailing = trailingAction,
                                        )
                                        if (expanded) {
                                            BrowserGuideSection(
                                                item = item,
                                                onOpenSystemSettings = {
                                                    val opened = runCatching {
                                                        ctx.startActivity(android.content.Intent(
                                                            android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE,
                                                            android.net.Uri.parse("package:${ctx.packageName}"),
                                                        ))
                                                    }.isSuccess
                                                    if (!opened) {
                                                        App.toast("请打开手机设置 → 自动填充服务，先选「无」再选回「PassVault 自动填充」")
                                                    }
                                                },
                                                onOpenAppInfo = {
                                                    val opened = runCatching {
                                                        ctx.startActivity(android.content.Intent(
                                                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                            android.net.Uri.parse("package:${item.packageName}"),
                                                        ))
                                                    }.isSuccess
                                                    if (!opened) App.toast("请到手机设置 → 应用管理中找到 ${item.label}，清除它的应用数据")
                                                },
                                                onRecheck = { refreshAutofillState() },
                                            )
                                        }
                                    }
                                }
                                VaultDivider()
                                Text(
                                    "ⓘ 自检以 Android 系统绑定为准。浏览器界面上显示的选项可能与实际不一致，请以这里的结论为准。",
                                    fontSize = VaultStyle.caption,
                                    color = c.muted,
                                    modifier = Modifier.padding(horizontal = VaultStyle.inset, vertical = 10.dp),
                                )
                            }
                        }
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            VaultSwitch(
                                title = "启用自动填充",
                                summary = "在其他应用的登录页响应自动填充请求",
                                checked = autofillEnabled,
                                onCheckedChange = {
                                    autofillEnabled = it
                                    Prefs.setAutofillEnabled(ctx, it)
                                },
                            )
                            VaultSwitch(
                                title = "输入法内联建议",
                                summary = "在 CJIME 等支持内联建议的输入法候选栏中显示填充卡片（Android 11+）",
                                checked = autofillInline,
                                onCheckedChange = {
                                    autofillInline = it
                                    Prefs.setAutofillInline(ctx, it)
                                },
                            )
                            VaultSwitch(
                                title = "网页登录后提示保存",
                                summary = "在支持系统自动填充的浏览器中，确认后保存新账号",
                                checked = browserSave,
                                enabled = autofillEnabled,
                                onCheckedChange = {
                                    browserSave = it
                                    Prefs.setBrowserSave(ctx, it)
                                },
                            )
                            VaultSwitch(
                                title = "密码变更时提示更新",
                                summary = "仅更新同一网站的同名账号，原密码保留在修改记录中",
                                checked = browserUpdate,
                                enabled = autofillEnabled,
                                onCheckedChange = {
                                    browserUpdate = it
                                    Prefs.setBrowserUpdate(ctx, it)
                                },
                            )
                        }
                        VaultSection(text = "主密码")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            VaultArrow(
                                icon = VaultIcon.Lock,
                                title = "修改主密码",
                                summary = "重新加密数据并同步，需重新开启生物识别",
                                onClick = {
                                    oldPw = ""; newPw = ""; newPw2 = ""
                                    showChangePw = true
                                }
                            )
                        }
                        if (App.readCrashLog() != null) {
                            VaultSection(text = "诊断")
                            VaultCard(modifier = Modifier.fillMaxWidth()) {
                                VaultArrow(
                                    icon = VaultIcon.Info,
                                    title = "查看崩溃日志",
                                    summary = "上次闪退的堆栈，点开可复制发给开发者",
                                    onClick = { showCrashLog = true }
                                )
                            }
                        }
                        VaultSection(text = "危险区")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            VaultArrow(
                                icon = VaultIcon.Trash,
                                destructive = true,
                                title = "清空本机数据",
                                summary = "删除本机缓存与设置，不影响 WebDAV 上的数据",
                                onClick = { showWipe = true }
                            )
                        }
                    }

                    "appearance" -> {
                        val modes = ThemeMode.entries
                        VaultSection(text = "深浅模式")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            VaultDropdown(
                                title = "深浅模式",
                                summary = "「跟随系统」随手机的深色模式自动切换",
                                items = modes.map { it.label },
                                selectedIndex = modes.indexOf(App.themeMode).coerceAtLeast(0),
                                onSelectedIndexChange = { App.applyThemeMode(modes[it]) },
                            )
                        }
                        VaultSection(text = "颜色主题")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                            ) {
                                // 每行 4 个色块，最后一行不足 4 个时补空位保持列对齐
                                AppThemes.all.chunked(4).forEach { row ->
                                    Row(Modifier.fillMaxWidth()) {
                                        row.forEach { theme ->
                                            ThemeOption(
                                                theme = theme,
                                                selected = App.themeColor == theme.id,
                                                modifier = Modifier.weight(1f),
                                                onClick = { App.applyThemeColor(theme.id) },
                                            )
                                        }
                                        repeat(4 - row.size) { Box(Modifier.weight(1f)) }
                                    }
                                }
                                Text(
                                    "当前：${AppThemes.of(App.themeColor).name} · 点击色块立即生效",
                                    fontSize = 13.sp,
                                    color = vaultPalette().muted,
                                    modifier = Modifier.padding(start = 6.dp, top = 8.dp),
                                )
                            }
                        }
                        VaultSection(text = "应用图标")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                            ) {
                                LauncherIcons.all.chunked(4).forEach { row ->
                                    Row(Modifier.fillMaxWidth()) {
                                        row.forEach { option ->
                                            IconOption(
                                                option = option,
                                                selected = App.appIcon == option.id,
                                                modifier = Modifier.weight(1f),
                                                onClick = { App.applyAppIcon(option.id) },
                                            )
                                        }
                                        repeat(4 - row.size) { Box(Modifier.weight(1f)) }
                                    }
                                }
                                Text(
                                    "当前：${LauncherIcons.of(App.appIcon).name} · 点击立即切换，桌面图标会短暂刷新",
                                    fontSize = 13.sp,
                                    color = vaultPalette().muted,
                                    modifier = Modifier.padding(start = 6.dp, top = 8.dp),
                                )
                            }
                        }
                    }

                    "trash" -> {
                        // 读 dataVersion：恢复 / 清空后列表立即刷新
                        App.dataVersion
                        val deleted = App.vault?.items
                            ?.filter { it.deleted }
                            ?.sortedByDescending { it.updatedAt }
                            ?: emptyList()
                        VaultSection(text = "已删除条目（${deleted.size}）")
                        if (deleted.isEmpty()) {
                            VaultCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    "回收站是空的。删除的条目会先放到这里，可随时恢复。",
                                    fontSize = 13.sp,
                                    color = vaultPalette().muted,
                                    modifier = Modifier.padding(14.dp),
                                )
                            }
                        } else {
                            VaultCard(modifier = Modifier.fillMaxWidth()) {
                                Column {
                                    deleted.forEach { item ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 8.dp),
                                        ) {
                                            TypeBadge(TypeDefs.of(item.type), size = 30.dp)
                                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                                Text(
                                                    item.title.ifBlank { "未命名" },
                                                    fontSize = 14.sp,
                                                    color = vaultPalette().text,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    "${TypeDefs.of(item.type).label} · 删除于 ${App.fmtTime(item.updatedAt)}",
                                                    fontSize = 13.sp,
                                                    color = vaultPalette().muted,
                                                )
                                            }
                                            VaultButton(text = "恢复", onClick = { App.restoreItem(item.id) })
                                        }
                                    }
                                }
                            }
                        }
                        VaultSection(text = "管理")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            VaultArrow(
                                icon = VaultIcon.Trash,
                                destructive = true,
                                title = "清空回收站",
                                summary = "永久删除回收站里的全部条目；删除会同步到其他设备",
                                onClick = { showPurge = true }
                            )
                        }
                    }

                    "bitwarden" -> {
                        // 读 dataVersion：登录 / 退出后本页的会话相关行立即刷新。
                        // 会话状态要在这里取成局部变量再传进 lambda：写在 Card 的 lambda 里会被跳过重组，退出后界面不刷新
                        App.dataVersion
                        val bwSession = App.bwHasSession()
                        VaultSection(text = "Bitwarden 导入")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            Column {
                                VaultArrow(
                                    icon = VaultIcon.Shield,
                                    title = "连接 Bitwarden 账户",
                                    summary = "登录官方云端或 Vaultwarden，拉取条目并入保险库",
                                    onClick = { App.screen = com.passvault.app.Screen.BW_LOGIN },
                                )
                                if (bwSession) {
                                    VaultDivider()
                                    VaultArrow(
                                        icon = VaultIcon.Sync,
                                        title = "重新拉取",
                                        summary = "用已保存会话免主密码增量更新",
                                        enabled = !App.bwPulling,
                                        onClick = {
                                            App.bwPullAgain { err ->
                                                if (err == null) App.toast("拉取完成")
                                                else App.toast(err)
                                            }
                                        },
                                    )
                                    VaultDivider()
                                    VaultArrow(
                                        icon = VaultIcon.Clear,
                                        destructive = true,
                                        title = "退出 Bitwarden 登录",
                                        summary = "清除本机保存的会话（不影响 Bitwarden 云端）",
                                        onClick = {
                                            App.bwLogout()
                                            App.toast("已清除 Bitwarden 会话")
                                        },
                                    )
                                }
                            }
                        }
                        VaultCard(modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                        ) {
                            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Text(
                                    App.bwStatus,
                                    fontSize = 12.sp,
                                    color = vaultPalette().accent,
                                )
                                Text(
                                    "按 Bitwarden 条目 id 增量合并（可重复执行）。会话经 Keystore 加密保存；主密码永不落盘。组织共享条目与回收站条目会跳过。Argon2id KDF 暂不支持。",
                                    fontSize = 13.sp,
                                    color = vaultPalette().muted,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }

                    "backup" -> {
                        VaultSection(text = "导出")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            Column {
                                VaultArrow(
                                    icon = VaultIcon.Shield,
                                    title = "导出 KDBX（KeePass）",
                                    summary = "通用加密格式，KeePass / Monica / Strongbox 可直接打开",
                                    onClick = {
                                        val name = "passvault-" +
                                            SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date()) + ".kdbx"
                                        exportKdbxLauncher.launch(name)
                                    }
                                )
                                VaultDivider()
                                VaultArrow(
                                    icon = VaultIcon.Export,
                                    title = "导出 Bitwarden JSON",
                                    summary = "明文 JSON，可导入 Bitwarden / Vaultwarden",
                                    onClick = { pendingPlainExport = "json" }
                                )
                                VaultDivider()
                                VaultArrow(
                                    icon = VaultIcon.Export,
                                    title = "导出 CSV",
                                    summary = "Bitwarden 列格式，兼容 Chrome / Edge 密码导入",
                                    onClick = { pendingPlainExport = "csv" }
                                )
                                VaultDivider()
                                VaultArrow(
                                    icon = VaultIcon.Export,
                                    title = "导出 .pvault 文件",
                                    summary = "PassVault 加密备份，可导入本应用",
                                    onClick = {
                                        val name = "passvault-" +
                                            SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date()) + ".pvault"
                                        exportLauncher.launch(name)
                                    }
                                )
                            }
                        }
                        VaultSection(text = "导入")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            VaultArrow(
                                icon = VaultIcon.Import,
                                title = "导入（自动识别格式）",
                                summary = "支持 KDBX / Bitwarden JSON / CSV / .pvault，与当前数据合并",
                                onClick = { importLauncher.launch(arrayOf("*/*")) }
                            )
                            VaultDivider()
                            VaultArrow(
                                icon = VaultIcon.Trash,
                                destructive = true,
                                title = "清空回收站",
                                summary = "永久删除已标记删除的条目；下次同步会传播到其他设备",
                                onClick = { showPurge = true }
                            )
                        }
                    }

                    "logs" -> {
                        var logText by remember { mutableStateOf(AppLog.read()) }
                        VaultSection(text = "运行日志")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    logText,
                                    fontSize = 10.5.sp,
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                    color = vaultPalette().text,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 420.dp)
                                        .verticalScroll(rememberScrollState()),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    VaultButton(
                                        text = "复制全部",
                                        onClick = {
                                            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                            cm.setPrimaryClip(android.content.ClipData.newPlainText("PassVault 日志", logText))
                                            App.toast("日志已复制")
                                        },
                                    )
                                    VaultButton(
                                        text = "刷新",
                                        onClick = {
                                            logText = AppLog.read()
                                            App.toast("已刷新")
                                        },
                                    )
                                    VaultButton(
                                        text = "清空",
                                        onClick = {
                                            AppLog.clear()
                                            logText = AppLog.read()
                                            App.toast("日志已清空")
                                        },
                                    )
                                }
                            }
                        }
                        VaultSection(text = "崩溃日志")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            VaultButton(
                                text = "查看崩溃日志",
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { showCrashLog = true },
                            )
                        }
                        Text(
                            "同步失败时，这里会记录 HTTP 状态、耗时和错误原因；崩溃日志保留最近 5 次。",
                            fontSize = 13.sp,
                            color = vaultPalette().muted,
                        )
                    }
                    "about" -> {
                        VaultSection(text = "关于")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text("PassVault v$appVersion", fontSize = 14.sp)
                                Text(
                                    "本地优先的密码保险库 · Android 端 WebDAV 同步为标准 KDBX4（KeePass 兼容）\n本机缓存：AES-256-GCM + PBKDF2(310000) · 支持 TOTP 两步验证\n规范详见 docs/vault-format.md",
                                    fontSize = 12.sp,
                                    color = vaultPalette().muted,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                        val aboutInfo = updateInfo
                        val updateHint = when {
                            updateChecking -> "正在检查…"
                            updateError != null -> "上次检查失败，点此重试"
                            aboutInfo != null && UpdateChecker.isNewer(aboutInfo.version, appVersion) ->
                                "发现新版本 v${aboutInfo.version}，点此查看"
                            aboutInfo != null -> "已是最新版本（v$appVersion）"
                            else -> "从 GitHub 获取最新版本"
                        }
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            VaultArrow(
                                icon = VaultIcon.Sync,
                                title = "检查更新",
                                summary = updateHint,
                                onClick = { runUpdateCheck() },
                            )
                        }
                        VaultSection(text = "修改主密码")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            VaultArrow(
                                icon = VaultIcon.Lock,
                                title = "修改主密码",
                                summary = "校验旧密码后用新密码重新加密本机缓存；WebDAV 上的 KDBX 由同步库密码加密，不受影响",
                                onClick = {
                                    oldPw = ""; newPw = ""; newPw2 = ""
                                    showChangePw = true
                                }
                            )
                        }
                        VaultSection(text = "致谢")
                        VaultCard(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text("本项目站在这些开源项目的肩膀上：", fontSize = 12.sp, color = vaultPalette().muted)
                                Text(
                                    "miuix — Miuix 风格 Compose UI 框架\n" +
                                    "kotpass — KDBX4 格式读写\n" +
                                    "ZXing + CameraX — 2FA 扫码\n" +
                                    "Bitwarden 协议 — 云端同步与端到端加密参考\n" +
                                    "Monica— 界面交互与 Steam 令牌实现参考\n" +
                                    "Keyguard — Bitwarden 客户端行为参考\n" +
                                    "kdbxweb + hash-wasm — KDBX 格式兼容性验证\n",
                                    fontSize = 12.sp,
                                    color = vaultPalette().text,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 从 WebDAV 导入（远端主密码可能与本机不同）
    VaultDialog(show = showDavImport, title = "从 WebDAV 导入", onDismissRequest = { if (!davImporting) showDavImport = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "输入 WebDAV 上那份保险库的密码（同步库密码，可能和你本机的主密码不一样）。导入后会合并到本机，用这个密码重新上传，并把它保存为本机的同步库密码。",
                fontSize = 12.sp,
                color = vaultPalette().muted,
            )
            VaultTextField(
                davImportPw,
                { davImportPw = it },
                label = "远端保险库的主密码",
                useLabelAsPlaceholder = true,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { showDavImport = false },
                    modifier = Modifier.weight(1f),
                    enabled = !davImporting,
                ) { Text("取消") }
                Button(
                    onClick = {
                        if (davImporting) return@Button
                        if (davImportPw.isBlank()) {
                            App.toast("请输入远端主密码")
                            return@Button
                        }
                        davImporting = true
                        App.importRemoteWithPassword(davImportPw) { err ->
                            davImporting = false
                            if (err == null) {
                                showDavImport = false
                                App.toast("已导入并合并 ✓")
                            } else {
                                App.toast("导入失败：$err")
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !davImporting,
                    colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
                ) { Text(if (davImporting) "导入中…" else "导入") }
            }
        }
    }

    // 信任浏览器二次确认（设计 v4 C.3，取消为默认焦点）
    val pendingTrustPkg = trustDialogPkg
    if (pendingTrustPkg != null) {
        val cancelFocus = remember { FocusRequester() }
        LaunchedEffect(pendingTrustPkg) {
            runCatching { cancelFocus.requestFocus() }
        }
        VaultDialog(
            show = true,
            title = stringResource(R.string.browser_trust_dialog_title, trustDialogLabel),
            onDismissRequest = { trustDialogPkg = null },
        ) {
            val c = vaultPalette()
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.browser_trust_dialog_body),
                    fontSize = VaultStyle.body,
                    color = c.text,
                )
                Text(
                    stringResource(R.string.browser_trust_dialog_signature),
                    fontSize = VaultStyle.caption,
                    color = c.muted,
                )
                Text(
                    stringResource(R.string.browser_trust_dialog_more),
                    fontSize = VaultStyle.caption,
                    color = c.accent,
                    modifier = Modifier.clickable { trustMoreExpanded = !trustMoreExpanded },
                )
                if (trustMoreExpanded) {
                    listOf(
                        R.string.browser_trust_dialog_change_1,
                        R.string.browser_trust_dialog_change_2,
                        R.string.browser_trust_dialog_change_3,
                    ).forEach { res ->
                        Text(
                            "· " + stringResource(res),
                            fontSize = VaultStyle.caption,
                            color = c.muted,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { trustDialogPkg = null },
                        modifier = Modifier.weight(1f).focusRequester(cancelFocus),
                    ) { Text(stringResource(R.string.browser_trust_cancel)) }
                    Button(
                        onClick = {
                            val pkg = pendingTrustPkg
                            val ok = BrowserTrust.trust(ctx, pkg)
                            trustDialogPkg = null
                            refreshAutofillState()
                            if (!ok) App.toast("读取不到签名，暂时无法信任这个浏览器")
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            color = vaultPalette().accent,
                            contentColor = vaultPalette().onAccent,
                        ),
                    ) { Text(stringResource(R.string.browser_trust_confirm)) }
                }
            }
        }
    }

    // 修改主密码
    VaultDialog(show = showChangePw, title = "修改主密码", onDismissRequest = { showChangePw = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            VaultTextField(oldPw, { oldPw = it }, label = "当前主密码", useLabelAsPlaceholder = true, singleLine = true, visualTransformation = PasswordVisualTransformation())
            VaultTextField(newPw, { newPw = it }, label = "新主密码（至少 6 位）", useLabelAsPlaceholder = true, singleLine = true, visualTransformation = PasswordVisualTransformation())
            VaultTextField(newPw2, { newPw2 = it }, label = "确认新主密码", useLabelAsPlaceholder = true, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { showChangePw = false }, modifier = Modifier.weight(1f)) { Text("取消") }
                Button(
                    onClick = {
                        if (changingPw) return@Button
                        if (newPw.length < 6) {
                            App.toast("新主密码至少 6 位")
                            return@Button
                        }
                        if (newPw != newPw2) {
                            App.toast("两次输入不一致")
                            return@Button
                        }
                        changingPw = true
                        App.changePassword(oldPw, newPw) { err ->
                            changingPw = false
                            if (err == null) {
                                showChangePw = false
                                App.toast("主密码已修改 ✓")
                            } else {
                                App.toast(err)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !changingPw,
                    colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
                ) { Text(if (changingPw) "修改中…" else "修改") }
            }
        }
    }

    // 导入输入密码
    VaultDialog(
        show = pendingImport != null,
        title = "导入备份",
        onDismissRequest = { pendingImport = null },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("自动识别 KDBX / Bitwarden JSON / CSV / .pvault。KDBX 与 .pvault 需要主密码，JSON / CSV 明文格式无需密码。")
            VaultTextField(importPw, { importPw = it }, label = "主密码（明文格式可留空）", useLabelAsPlaceholder = true, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { pendingImport = null }, modifier = Modifier.weight(1f)) { Text("取消") }
                Button(
                    onClick = {
                        val bytes = pendingImport ?: return@Button
                        App.importBytes(bytes, importPw) { err ->
                            if (err == null) {
                                pendingImport = null
                                App.toast("导入完成，已合并")
                            } else if (err.startsWith("已导入")) {
                                // 部分成功：导入已生效，关掉弹窗只提示跳过了几条
                                pendingImport = null
                                App.toast(err)
                            } else {
                                App.toast(err)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
                ) { Text("导入") }
            }
        }
    }

    // 崩溃日志
    if (showCrashLog) {
        val trace = App.readCrashLog() ?: ""
        VaultDialog(show = true, title = "崩溃日志", onDismissRequest = { showCrashLog = false }) {
            Column {
                Text(
                    trace,
                    fontSize = 10.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 12.dp)) {
                    VaultButton(
                        text = "复制",
                        onClick = {
                            com.passvault.app.ui.copySensitive(ctx, trace)
                            App.toast("已复制（${Prefs.clipClearSec(ctx)} 秒后自动清除）")
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { App.clearCrashLog(); showCrashLog = false },
                        modifier = Modifier.weight(1f),
                    ) { Text("清除") }
                }
            }
        }
    }

    // 检查更新
    if (showUpdate) {
        val info = updateInfo
        val hasNew = info != null && UpdateChecker.isNewer(info.version, appVersion)
        VaultDialog(
            show = true,
            title = if (hasNew) "发现新版本" else "检查更新",
            onDismissRequest = { if (!updateChecking) showUpdate = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    updateChecking -> {
                        Text("正在向 GitHub 查询最新版本…", fontSize = 13.sp)
                    }
                    updateError != null -> {
                        Text("检查失败：$updateError", fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { showUpdate = false }, modifier = Modifier.weight(1f)) { Text("关闭") }
                            Button(
                                onClick = { runUpdateCheck() },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
                            ) { Text("重试") }
                        }
                    }
                    info != null && hasNew -> {
                        Text("v${info.version}", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "当前 v$appVersion" + (if (info.publishedAt.length >= 10) " · 发布于 ${info.publishedAt.take(10)}" else ""),
                            fontSize = 13.sp,
                            color = vaultPalette().muted,
                        )
                        if (info.notes.isNotBlank()) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 300.dp)
                                    .verticalScroll(rememberScrollState())
                            ) { MdText(info.notes, modifier = Modifier.fillMaxWidth()) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { showUpdate = false }, modifier = Modifier.weight(1f)) { Text("稍后") }
                            Button(
                                onClick = {
                                    val url = info.apkUrl ?: info.htmlUrl
                                    openVerifiedUrl(url, "无法打开下载链接")
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
                            ) { Text(if (info.apkUrl != null) "下载安装包" else "打开 Release") }
                        }
                    }
                    info != null -> {
                        Text("已是最新版本 ✓", fontSize = 14.sp)
                        Text(
                            "当前 v$appVersion，GitHub 上最新正式版 v${info.version}",
                            fontSize = 12.sp,
                            color = vaultPalette().muted,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { showUpdate = false }, modifier = Modifier.weight(1f)) { Text("关闭") }
                            Button(
                                onClick = { openVerifiedUrl(info.htmlUrl, "无法打开 Release 页面") },
                                modifier = Modifier.weight(1f),
                            ) { Text("查看发布页") }
                        }
                    }
                }
            }
        }
    }

    // 清空回收站确认
    VaultDialog(show = showPurge, title = "清空回收站", onDismissRequest = { showPurge = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("将永久删除所有已标记删除的条目。删除会在下次同步时传播到其他设备；若其他设备长时间离线，之后同步可能让旧条目重新出现。")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { showPurge = false }, modifier = Modifier.weight(1f)) { Text("取消") }
                Button(
                    onClick = {
                        showPurge = false
                        App.purgeDeleted()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(color = vaultPalette().danger, contentColor = vaultContrastForeground(vaultPalette().danger)),
                ) { Text("永久删除") }
            }
        }
    }

    // 明文导出确认
    VaultDialog(
        show = pendingPlainExport != null,
        title = "明文导出确认",
        onDismissRequest = { pendingPlainExport = null },
    ) {
        val notesWithMedia = App.vault?.items?.count { item ->
            !item.deleted && item.type == "note" &&
                (item.fields["atts"]?.isNotBlank() == true ||
                    item.fields["content"]?.contains("monica-image://") == true)
        } ?: 0
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "JSON / CSV 是明文格式，包含全部密码和 2FA 种子。" +
                    "不包含笔记图片、附件与手动排序" +
                    (if (notesWithMedia > 0) "（当前有 $notesWithMedia 条笔记含媒体，导出后会丢失）" else "") +
                    "。请勿保存到网盘或共享目录。",
                fontSize = 12.sp,
                color = vaultPalette().muted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { pendingPlainExport = null }, modifier = Modifier.weight(1f)) { Text("取消") }
                Button(
                    onClick = {
                        val kind = pendingPlainExport
                        pendingPlainExport = null
                        val stamp = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
                        if (kind == "json") exportJsonLauncher.launch("passvault-$stamp.json")
                        else exportCsvLauncher.launch("passvault-$stamp.csv")
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
                ) { Text("仍要导出") }
            }
        }
    }

    // 清空确认
    VaultDialog(show = showWipe, title = "清空本机数据", onDismissRequest = { showWipe = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("将删除本机缓存与全部设置（WebDAV 数据不受影响）。清空后需用主密码重新拉取数据。")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { showWipe = false }, modifier = Modifier.weight(1f)) { Text("取消") }
                Button(
                    onClick = {
                        showWipe = false
                        App.wipeLocal()
                        // 设置已清空，禁止截图回到默认开启；窗口标志也要同步加回去（不用等下次启动）
                        activity.applyCaptureProtection(Prefs.blockCapture(ctx))
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(color = vaultPalette().danger, contentColor = vaultContrastForeground(vaultPalette().danger)),
                ) { Text("清空") }
            }
        }
    }
}

/** 设置页里的单个颜色主题色块：圆形色样 + 名称，选中时外圈描边并显示对勾 */
@Composable
private fun ThemeOption(
    theme: ColorTheme,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .then(
                    if (selected) {
                        Modifier
                            .border(2.dp, vaultPalette().accent, CircleShape)
                            .padding(4.dp)
                    } else {
                        Modifier
                    }
                )
                .background(theme.swatch, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                VaultGlyph(VaultIcon.Check, vaultContrastForeground(theme.swatch))
            }
        }
        Text(
            theme.name,
            fontSize = 12.sp,
            color = if (selected) vaultPalette().accent else vaultPalette().text,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** 设置页里的单个应用图标选项：图标预览 + 名称，选中时外圈描边并显示对勾 */
@Composable
private fun IconOption(
    option: LauncherIcons.Option,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val ctx = LocalContext.current
    val preview = remember(option.id) {
        runCatching {
            ContextCompat.getDrawable(ctx, launcherIconRes(option.id))?.toBitmap(96, 96)?.asImageBitmap()
        }.getOrNull()
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .then(
                    if (selected) {
                        Modifier
                            .border(2.dp, vaultPalette().accent, RoundedCornerShape(14.dp))
                            .padding(3.dp)
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (preview != null) {
                Image(
                    bitmap = preview,
                    contentDescription = option.name,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(18.dp)
                        .background(vaultPalette().accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    VaultGlyph(VaultIcon.Check, vaultContrastForeground(vaultPalette().accent))
                }
            }
        }
        Text(
            option.name,
            fontSize = 12.sp,
            color = if (selected) vaultPalette().accent else vaultPalette().text,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** 应用图标选项对应的 mipmap 资源（自适应图标） */
private fun launcherIconRes(id: String): Int = when (id) {
    "key_amber" -> R.mipmap.ic_launcher_key_amber
    "puzzle" -> R.mipmap.ic_launcher_puzzle
    "book" -> R.mipmap.ic_launcher_book
    else -> R.mipmap.ic_launcher_cards
}
