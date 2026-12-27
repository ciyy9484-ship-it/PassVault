package com.passvault.app.autofill

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.passvault.app.ui.VaultIcon
import com.passvault.app.ui.VaultBadge
import com.passvault.app.ui.VaultSection
import com.passvault.app.ui.vaultContrastForeground
import com.passvault.app.ui.vaultPalette
import android.app.Activity
import android.app.assist.AssistStructure
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.autofill.AutofillManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.passvault.app.App
import com.passvault.app.applyCaptureProtection
import com.passvault.app.data.Prefs
import com.passvault.app.data.VaultItem
import com.passvault.app.ui.AppThemes
import com.passvault.app.ui.ThemeMode
import com.passvault.app.ui.VaultButton
import com.passvault.app.ui.VaultCard
import com.passvault.app.ui.VaultHeader
import com.passvault.app.ui.VaultTextField
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 自动填充解锁 / 凭据选择界面。
 * 当用户在输入法内联建议（如 CJIME 候选栏）点击「解锁 PassVault」或「更多密码」时拉起，
 * 解锁或选中条目后直接通过 EXTRA_AUTHENTICATION_RESULT 回填到目标输入框。
 */
class AutofillAuthActivity : FragmentActivity() {

    private lateinit var parsed: ParsedForm
    private var mode: String = MODE_UNLOCK_AND_FILL

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        applyCaptureProtection(Prefs.blockCapture(this))
        App.init(this)

        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_UNLOCK_AND_FILL
        val structure = readAssistStructure(intent)
        parsed = AutofillParser.parse(
            structure,
            isBrowserPackage = { pkg -> BrowserPackageClassifier.matchesWebDomain(this, pkg) },
        )
        if (!parsed.hasFillableFields) {
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }

        setContent {
            AutofillTheme {
                AutofillAuthScreen(
                    activity = this,
                    parsed = parsed,
                    mode = mode,
                    onPickItem = ::returnCredential,
                    onCancel = {
                        setResult(Activity.RESULT_CANCELED)
                        finish()
                    },
                )
            }
        }
    }

    private fun readAssistStructure(intent: Intent): AssistStructure? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(AutofillManager.EXTRA_ASSIST_STRUCTURE, AssistStructure::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(AutofillManager.EXTRA_ASSIST_STRUCTURE)
        }

    private fun returnCredential(cred: MatchedCredential) {
        val dataset = InlinePresentationFactory.buildCredentialDataset(
            context = this,
            parsed = parsed,
            credential = cred,
            inlinePresentation = null,
        )
        if (dataset == null) {
            App.toast("该条目没有可填充的账号或密码")
            return
        }
        val reply = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset)
        setResult(Activity.RESULT_OK, reply)
        finish()
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_UNLOCK_AND_FILL = "unlock_and_fill"
        const val MODE_PICKER = "picker"
    }
}

@Composable
internal fun AutofillTheme(content: @Composable () -> Unit) {
    val dark = when (App.themeMode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> isSystemInDarkTheme()
    }
    val theme = AppThemes.of(App.themeColor)
    MiuixTheme(colors = if (dark) theme.dark else theme.light) {
        // 与主界面一致：根层监听触摸刷新「最后操作时间」，否则在核对页停留过久会被自动锁定打断。
        // 不消费事件，不影响子组件点击。
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            App.markActivity()
                        }
                    }
                },
        ) { content() }
    }
}

@Composable
private fun AutofillAuthScreen(
    activity: FragmentActivity,
    parsed: ParsedForm,
    mode: String,
    onPickItem: (MatchedCredential) -> Unit,
    onCancel: () -> Unit,
) {
    var unlocked by remember { mutableStateOf(App.unlocked && App.vault != null) }
    var autoPicked by remember { mutableStateOf(false) }

    LaunchedEffect(unlocked) {
        if (unlocked && mode == AutofillAuthActivity.MODE_UNLOCK_AND_FILL && !autoPicked) {
            val items = App.vault?.items.orEmpty()
            val matches = AutofillMatcher.match(
                items, parsed.packageName, parsed.webDomain,
                tierResolver = { pkg -> BrowserPackageClassifier.tierOf(activity, pkg) },
            )
            // 解锁后仅「可信浏览器」+ 有效域名 + 唯一高分匹配自动回填；非浏览器即使唯一精确匹配也须手选
            if (AutofillMatcher.shouldAutoFill(
                    parsed.packageName, parsed.webDomain, matches,
                    tierResolver = { pkg -> BrowserPackageClassifier.tierOf(activity, pkg) },
                )
            ) {
                autoPicked = true
                onPickItem(matches[0])
            }
        }
    }

    if (!unlocked) {
        AutofillUnlockContent(
            activity = activity,
            onUnlocked = { unlocked = true },
            onCancel = onCancel,
        )
    } else {
        AutofillPickerContent(
            parsed = parsed,
            items = App.vault?.items.orEmpty(),
            onPick = onPickItem,
            onCancel = onCancel,
        )
    }
}

@Composable
internal fun AutofillUnlockContent(
    activity: FragmentActivity,
    onUnlocked: () -> Unit,
    onCancel: () -> Unit,
    explanation: String = "解锁后将自动填充当前应用的账号和密码",
) {
    var pw by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val bioAvailable = remember { App.canBiometricUnlock() }
    var promptedBio by remember { mutableStateOf(false) }

    LaunchedEffect(bioAvailable) {
        if (bioAvailable && !promptedBio) {
            promptedBio = true
            App.biometricUnlock(activity) { err ->
                if (err == null) onUnlocked() else msg = err
            }
        }
    }

    fun doUnlock() {
        if (pw.isBlank() || loading) return
        loading = true
        msg = ""
        App.unlockWithPassword(pw) { err ->
            loading = false
            if (err == null) onUnlocked() else msg = err
        }
    }

    Scaffold(
        topBar = {
            VaultHeader(
                title = "解锁 PassVault",
                navigationIcon = {
                    VaultButton(text = "取消", onClick = onCancel)
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .background(vaultPalette().background)
                .imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = explanation,
                fontSize = 13.sp,
                color = vaultPalette().muted,
            )
            VaultCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VaultTextField(
                        value = pw,
                        onValueChange = { pw = it },
                        label = "主密码",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        keyboardActions = KeyboardActions(onDone = { doUnlock() }),
                    )
                    if (bioAvailable) {
                        VaultButton(
                            text = "生物识别解锁",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                msg = ""
                                App.biometricUnlock(activity) { err ->
                                    if (err == null) onUnlocked() else msg = err
                                }
                            },
                        )
                    }
                    Button(
                        onClick = { doUnlock() },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !loading,
                        colors = ButtonDefaults.buttonColors(color = vaultPalette().accent, contentColor = vaultPalette().onAccent),
                    ) {
                        Text(if (loading) "解锁中…" else "解 锁")
                    }
                    if (msg.isNotBlank()) {
                        Text(msg, fontSize = 13.sp, color = vaultPalette().danger)
                    }
                }
            }
        }
    }
}

@Composable
private fun AutofillPickerContent(
    parsed: ParsedForm,
    items: List<VaultItem>,
    onPick: (MatchedCredential) -> Unit,
    onCancel: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val matched = remember(items, parsed.packageName, parsed.webDomain) {
        AutofillMatcher.match(
            items, parsed.packageName, parsed.webDomain,
            tierResolver = { pkg -> BrowserPackageClassifier.tierOf(ctx, pkg) },
        )
    }
    val matchedIds = remember(matched) { matched.map { it.item.id }.toSet() }
    val others = remember(items, matchedIds) {
        AutofillMatcher.allFillable(items)
            .filter { it.id !in matchedIds }
            .sortedWith(
                compareByDescending<VaultItem> { it.favorite }
                    .thenByDescending { it.updatedAt },
            )
            .map { MatchedCredential(it, 0) }
    }

    val q = query.trim().lowercase()
    val filteredMatched = remember(matched, q) {
        if (q.isEmpty()) matched else matched.filter { matchesQuery(it, q) }
    }
    val filteredOthers = remember(others, q) {
        if (q.isEmpty()) others else others.filter { matchesQuery(it, q) }
    }

    // 非浏览器传来的 webDomain 不可信，目标标签只展示真实包名，避免把伪造域名当「目标」误导用户
    val targetLabel = (if (BrowserPackageClassifier.matchesWebDomain(ctx, parsed.packageName)) parsed.webDomain else null)
        ?: parsed.packageName ?: "当前应用"

    Scaffold(
        topBar = {
            VaultHeader(
                title = "选择凭据填充",
                navigationIcon = {
                    VaultButton(text = "取消", onClick = onCancel)
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .background(vaultPalette().background),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "目标：$targetLabel",
                    fontSize = 12.sp,
                    color = vaultPalette().muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                VaultTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "搜索名称 / 用户名 / 网址",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (filteredMatched.isNotEmpty()) {
                    item(key = "header-matched") {
                        VaultSection(text = "匹配当前应用")
                    }
                    items(filteredMatched, key = { "m-${it.item.id}" }) { cred ->
                        CredentialRow(cred = cred, onClick = { onPick(cred) })
                    }
                }
                if (filteredOthers.isNotEmpty()) {
                    item(key = "header-others") {
                        VaultSection(text = if (filteredMatched.isNotEmpty()) "全部密码" else "选择要填充的条目")
                    }
                    items(filteredOthers, key = { "o-${it.item.id}" }) { cred ->
                        CredentialRow(cred = cred, onClick = { onPick(cred) })
                    }
                }
                if (filteredMatched.isEmpty() && filteredOthers.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = if (q.isEmpty()) "保险库中暂无可填充的账号密码" else "未找到匹配的条目",
                            fontSize = 13.sp,
                            color = vaultPalette().muted,
                            modifier = Modifier.padding(vertical = 24.dp, horizontal = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun matchesQuery(cred: MatchedCredential, q: String): Boolean =
    cred.displayTitle.lowercase().contains(q) ||
        cred.username.lowercase().contains(q) ||
        cred.item.fields["url"].orEmpty().lowercase().contains(q)

@Composable
private fun CredentialRow(
    cred: MatchedCredential,
    onClick: () -> Unit,
) {
    VaultCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            VaultBadge(VaultIcon.Key, size = 34.dp)
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    text = cred.displayTitle,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = vaultPalette().text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (cred.displaySubtitle.isNotBlank()) {
                    Text(
                        text = cred.displaySubtitle,
                        fontSize = 12.5.sp,
                        color = vaultPalette().muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = "填充",
                fontSize = 13.sp,
                color = vaultPalette().accent,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}
