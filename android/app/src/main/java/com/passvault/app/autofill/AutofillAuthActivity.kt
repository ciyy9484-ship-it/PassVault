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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.passvault.app.App
import com.passvault.app.R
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
        // 选择页停留期间可能已自动锁定：锁定后不能再把之前渲染的条目填出去
        if (!App.unlocked || App.vault == null) {
            App.toast("保险库已锁定，请重新解锁")
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }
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
    val isBrowser = remember(parsed.packageName) {
        BrowserPackageClassifier.matchesWebDomain(ctx, parsed.packageName)
    }
    // 应用显示名：取不到才回落包名，且包名绝不进主副行（只用于诊断信息）
    val appLabel = remember(parsed.packageName) {
        val pkg = parsed.packageName.orEmpty()
        if (pkg.isBlank()) "当前应用"
        else BrowserAutofillBinding.appLabel(ctx.packageManager, pkg, pkg)
    }
    // 非浏览器传来的 webDomain 不可信，只有浏览器才当作目标域名
    val targetDomain = remember(isBrowser, parsed.webDomain) {
        if (isBrowser) AutofillMatcher.normalizeDomain(parsed.webDomain) else null
    }
    val matched = remember(items, parsed.packageName, targetDomain, isBrowser) {
        AutofillMatcher.match(
            items, parsed.packageName, parsed.webDomain,
            tierResolver = { pkg -> BrowserPackageClassifier.tierOf(ctx, pkg) },
        )
    }
    val heading = remember(targetDomain, isBrowser, appLabel) {
        AutofillPickerModel.targetHeading(parsed.webDomain, isBrowser, appLabel)
    }
    val headingPrimary = when (heading.kind) {
        PickerTargetKind.DOMAIN -> stringResource(R.string.autofill_target_domain, heading.value)
        PickerTargetKind.BROWSER_NO_DOMAIN -> heading.value
        PickerTargetKind.APP -> stringResource(R.string.autofill_target_app, heading.value)
    }
    val headingSecondary = if (heading.kind == PickerTargetKind.BROWSER_NO_DOMAIN) {
        stringResource(R.string.autofill_target_browser_no_domain)
    } else null
    val searchPlaceholder = if (targetDomain != null) {
        stringResource(R.string.autofill_search_default)
    } else {
        stringResource(R.string.autofill_search_other_target, appLabel)
    }
    val diagCopied = stringResource(R.string.autofill_diag_copied)
    val view = remember(items, parsed.packageName, targetDomain, isBrowser, appLabel, query, matched) {
        AutofillPickerModel.buildView(
            items = items,
            packageName = parsed.packageName,
            webDomain = targetDomain,
            isBrowser = isBrowser,
            appLabel = appLabel,
            query = query,
            matched = matched,
        )
    }
    val emptyTitle = when (view.emptyKind) {
        PickerEmptyKind.BOUND -> stringResource(R.string.autofill_empty_bound, view.emptyValue)
        PickerEmptyKind.VAULT -> stringResource(R.string.autofill_empty_vault)
        PickerEmptyKind.SEARCH -> stringResource(R.string.autofill_empty_search)
        PickerEmptyKind.NONE -> null
    }
    val emptyHint = if (view.emptyKind == PickerEmptyKind.BOUND) {
        stringResource(R.string.autofill_empty_bound_hint)
    } else null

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
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // 长按「目标」区域 2 秒复制诊断信息（包名只出现在诊断文本里，不展示给普通用户）
                val diagText = "pkg=${parsed.packageName ?: "null"} domain=${parsed.webDomain ?: "null"} " +
                    "tier=${BrowserPackageClassifier.tierOf(ctx, parsed.packageName).name}"
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                Column(
                    modifier = Modifier.fillMaxWidth().then(
                        Modifier.pointerInput(diagText) {
                            detectTapGestures(
                                onLongPress = {
                                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(diagText))
                                    App.toast(diagCopied)
                                },
                            )
                        }
                    ),
                ) {
                    Text(
                        text = headingPrimary,
                        fontSize = 13.sp,
                        color = vaultPalette().muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    headingSecondary?.let { secondary ->
                        Text(
                            text = secondary,
                            fontSize = 12.sp,
                            color = vaultPalette().muted.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                VaultTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = searchPlaceholder,
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                view.sections.forEach { section ->
                    item(key = "header-${section.key}") {
                        val sectionTitle = when (section.kind) {
                            PickerSectionKind.MATCHED ->
                                stringResource(R.string.autofill_group_matched_domain, section.value)
                            PickerSectionKind.OTHERS -> stringResource(R.string.autofill_group_others)
                            PickerSectionKind.BOUND -> stringResource(R.string.autofill_group_bound_to_app)
                            PickerSectionKind.SEARCH_OTHER ->
                                stringResource(R.string.autofill_group_search_results, section.value)
                        }
                        VaultSection(text = sectionTitle)
                    }
                    items(section.credentials, key = { "${section.key}-${it.item.id}" }) { cred ->
                        CredentialRow(cred = cred, onClick = { onPick(cred) })
                    }
                }
                if (emptyTitle != null) {
                    item(key = "empty") {
                        Column(modifier = Modifier.padding(vertical = 24.dp, horizontal = 8.dp)) {
                            Text(
                                text = emptyTitle,
                                fontSize = 14.sp,
                                color = vaultPalette().text,
                            )
                            emptyHint?.let { hint ->
                                Text(
                                    text = hint,
                                    fontSize = 12.5.sp,
                                    color = vaultPalette().muted,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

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
