package com.passvault.app.autofill

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

/** 受支持浏览器的静态描述：包名、显示名、第三方模式 ContentProvider authority、引导页 Activity、选项文案。 */
internal data class BrowserAutofillBrowser(
    val packageName: String,
    val label: String,
    val providerAuthority: String?,
    val guideComponent: String?,
    val thirdPartyOptionLabel: String?,
)

/** 单个浏览器与系统绑定交叉判定后的结论。 */
internal sealed interface BrowserBindingState {
    /** 系统绑定的是本应用，且浏览器允许第三方自动填充 */
    data object Connected : BrowserBindingState

    /** 系统绑定的是本应用，但浏览器仍在使用自带自动填充 */
    data object BrowserNotUsingSystem : BrowserBindingState

    /** 系统自动填充服务不是本应用；actual 为当前实际绑定包名（可能为 null） */
    data class SystemNotBound(val actual: String?) : BrowserBindingState

    /** 系统版本过低、Provider 读不到或浏览器没有该 Provider */
    data object CannotCheck : BrowserBindingState

    /** 浏览器未安装（界面不渲染） */
    data object NotInstalled : BrowserBindingState
}

/** checkAll 的返回项：浏览器描述 + 判定结论。 */
internal data class BrowserBindingResult(
    val browser: BrowserAutofillBrowser,
    val state: BrowserBindingState,
) {
    val packageName: String get() = browser.packageName
    val label: String get() = browser.label
}

/** 引导跳转的降级步骤，纯数据便于 JVM 单测。 */
internal enum class GuideIntentKind { EXPLICIT_PREFERENCES, IMPLICIT_PREFERENCES, APP_DETAILS }

internal data class GuideIntentSpec(
    val kind: GuideIntentKind,
    val packageName: String,
    val component: String?,
    val action: String,
    val categories: List<String>,
)

/**
 * Edge/Brave 等 Chromium 系浏览器有自己的「自动填充服务」单选（自带服务 / 其他服务），
 * 只有选择其他服务才会向系统 AutofillManager 发 fill request，PassVault 才能出候选。
 * 自检必须把「系统绑定的是谁」和「浏览器是否允许第三方」交叉判定，避免误报。
 */
internal object BrowserAutofillBinding {

    val SUPPORTED_BROWSERS: List<BrowserAutofillBrowser> = listOf(
        BrowserAutofillBrowser(
            packageName = "com.microsoft.emmx",
            label = "Edge",
            providerAuthority = "com.microsoft.emmx.AutofillThirdPartyModeContentProvider",
            guideComponent = "org.chromium.chrome.browser.AutofillOptionsLauncher",
            thirdPartyOptionLabel = "使用其他服务自动填充",
        ),
        BrowserAutofillBrowser(
            packageName = "com.brave.browser",
            label = "Brave",
            providerAuthority = "com.brave.browser.AutofillThirdPartyModeContentProvider",
            guideComponent = "org.chromium.chrome.browser.AutofillOptionsLauncher",
            thirdPartyOptionLabel = "使用其他自动填充服务",
        ),
        BrowserAutofillBrowser(
            packageName = "com.android.chrome",
            label = "Chrome",
            providerAuthority = null,
            guideComponent = null,
            thirdPartyOptionLabel = null,
        ),
    )

    private const val STATE_COLUMN = "autofill_third_party_state"

    /** 纯字符串构造 Provider URI，便于 JVM 单测；authority 为空返回 null。 */
    fun providerUriString(authority: String?): String? {
        val clean = authority?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return "content://$clean/autofill_third_party_mode"
    }

    /** 1=允许第三方，0=不允许，其它或 null 视为无法判断。 */
    fun parseThirdPartyAllowed(raw: Int?): Boolean? = when (raw) {
        1 -> true
        0 -> false
        else -> null
    }

    fun isInstalled(pm: PackageManager, pkg: String): Boolean = runCatching {
        pm.getPackageInfo(pkg, 0)
        true
    }.getOrDefault(false)

    /** 取应用显示名；读不到时回退到已知标签或包名。 */
    fun appLabel(pm: PackageManager, pkg: String, fallback: String): String = runCatching {
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback

    /** 当前系统自动填充服务的包名（API 28+），读不到返回 null。 */
    fun systemBindingPackage(ctx: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            ctx.getSystemService(android.view.autofill.AutofillManager::class.java)
                ?.autofillServiceComponentName?.packageName
        }.getOrNull()
    }

    /**
     * 严格按设计顺序判定，纯函数便于单测：
     * 1) 未安装 → NotInstalled
     * 2) SDK < 28 → CannotCheck
     * 3) 系统绑定包名 != 自己 → SystemNotBound
     * 4) 浏览器 Provider 读不到 → CannotCheck
     * 5) 浏览器不允许第三方 → BrowserNotUsingSystem
     * 6) 允许 → Connected
     */
    fun evaluateBinding(
        installed: Boolean,
        sdkInt: Int,
        systemPackage: String?,
        selfPackage: String,
        browserAllowsThirdParty: Boolean?,
    ): BrowserBindingState = when {
        !installed -> BrowserBindingState.NotInstalled
        sdkInt < Build.VERSION_CODES.P -> BrowserBindingState.CannotCheck
        systemPackage != selfPackage -> BrowserBindingState.SystemNotBound(systemPackage)
        browserAllowsThirdParty == null -> BrowserBindingState.CannotCheck
        !browserAllowsThirdParty -> BrowserBindingState.BrowserNotUsingSystem
        else -> BrowserBindingState.Connected
    }

    /** 读取浏览器 Provider 的第三方自动填充开关；读不到返回 null（绝不崩溃）。 */
    private fun queryThirdPartyAllowed(ctx: Context, browser: BrowserAutofillBrowser): Boolean? {
        val authority = browser.providerAuthority ?: return null
        val uri = providerUriString(authority)?.let(Uri::parse) ?: return null
        return runCatching {
            ctx.contentResolver.query(uri, arrayOf(STATE_COLUMN), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val index = cursor.getColumnIndex(STATE_COLUMN)
                if (index < 0 || cursor.isNull(index)) null else parseThirdPartyAllowed(cursor.getInt(index))
            }
        }.getOrNull()
    }

    /**
     * 动态枚举本机能打开 https 的已安装浏览器并逐个自检。
     * 已知浏览器（Edge/Brave/Chrome）用其第三方 Provider 配置，未知浏览器只做通用判定。
     */
    fun checkAll(ctx: Context, selfPackage: String = ctx.packageName): List<BrowserBindingResult> {
        val pm = ctx.packageManager
        val sdk = Build.VERSION.SDK_INT
        val systemPackage = systemBindingPackage(ctx)
        val packages = LinkedHashSet<String>()
        packages += BrowserPackageClassifier.discoverHttpsBrowsers(ctx)
        // 包可见性受限时仍把已安装的已知浏览器纳入自检
        SUPPORTED_BROWSERS.forEach { spec ->
            if (isInstalled(pm, spec.packageName)) packages += spec.packageName
        }
        return packages.map { pkg ->
            val base = SUPPORTED_BROWSERS.firstOrNull { it.packageName == pkg }
                ?: BrowserAutofillBrowser(
                    packageName = pkg,
                    label = pkg,
                    providerAuthority = null,
                    guideComponent = null,
                    thirdPartyOptionLabel = null,
                )
            val browser = base.copy(label = appLabel(pm, pkg, base.label))
            val installed = isInstalled(pm, pkg)
            val allowsThirdParty = if (installed && sdk >= Build.VERSION_CODES.P && systemPackage == selfPackage) {
                queryThirdPartyAllowed(ctx, browser)
            } else {
                null
            }
            BrowserBindingResult(
                browser = browser,
                state = evaluateBinding(installed, sdk, systemPackage, selfPackage, allowsThirdParty),
            )
        }
    }

    /** 引导跳转的降级顺序（纯数据）：显式组件 → 隐式应用偏好页 → 应用详情页。 */
    fun guideIntentSpecs(browser: BrowserAutofillBrowser): List<GuideIntentSpec> = buildList {
        val guide = browser.guideComponent?.takeIf { it.isNotBlank() }
        if (guide != null) {
            add(
                GuideIntentSpec(
                    kind = GuideIntentKind.EXPLICIT_PREFERENCES,
                    packageName = browser.packageName,
                    component = guide,
                    action = "android.intent.action.APPLICATION_PREFERENCES",
                    categories = listOf("android.intent.category.DEFAULT"),
                )
            )
        }
        add(
            GuideIntentSpec(
                kind = GuideIntentKind.IMPLICIT_PREFERENCES,
                packageName = browser.packageName,
                component = null,
                action = "android.intent.action.APPLICATION_PREFERENCES",
                categories = listOf("android.intent.category.DEFAULT"),
            )
        )
        add(
            GuideIntentSpec(
                kind = GuideIntentKind.APP_DETAILS,
                packageName = browser.packageName,
                component = null,
                action = "android.settings.APPLICATION_DETAILS_SETTINGS",
                categories = emptyList(),
            )
        )
    }

    /**
     * 按降级顺序构造可尝试的 Intent 列表；调用方逐个 startActivity，
     * 全部失败时按第 ④ 级给用户文字步骤。
     */
    fun guideIntents(ctx: Context, browser: BrowserAutofillBrowser): List<Intent> =
        guideIntentSpecs(browser).mapNotNull { spec ->
            when (spec.kind) {
                GuideIntentKind.EXPLICIT_PREFERENCES -> Intent(Intent.ACTION_APPLICATION_PREFERENCES).apply {
                    component = ComponentName(spec.packageName, spec.component ?: return@mapNotNull null)
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                GuideIntentKind.IMPLICIT_PREFERENCES -> Intent(Intent.ACTION_APPLICATION_PREFERENCES).apply {
                    setPackage(spec.packageName)
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                GuideIntentKind.APP_DETAILS -> Intent("android.settings.APPLICATION_DETAILS_SETTINGS").apply {
                    data = Uri.fromParts("package", spec.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }
}
