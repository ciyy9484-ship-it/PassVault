package com.passvault.app.autofill

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** 浏览器是否允许第三方（PassVault）自动填充的绑定状态。 */
internal enum class BrowserAutofillBindingStatus { ALLOWED, BLOCKED, UNKNOWN, NOT_INSTALLED }

/** 受支持浏览器的静态描述：包名、显示名、第三方模式 ContentProvider authority、引导页 Activity。 */
internal data class BrowserAutofillBrowser(
    val packageName: String,
    val label: String,
    val providerAuthority: String?,
    val guideComponent: String?,
)

/** 检测结果：某个浏览器当前是否允许 PassVault 填充，以及引导页组件。 */
internal data class BrowserAutofillSupport(
    val packageName: String,
    val label: String,
    val status: BrowserAutofillBindingStatus,
    val guideComponent: String?,
)

/**
 * Edge 等 Chromium 系浏览器有自己的「自动填充服务」单选（Microsoft 自动填充 / 其他服务），
 * 只有选择后者才会向系统 AutofillManager 发 fill request，PassVault 才能出候选。
 * 这里通过浏览器暴露的 ContentProvider 读取绑定状态，并提供拉起设置页的引导。
 */
internal object BrowserAutofillBinding {

    /** 目前有绑定状态 Provider 或需要提示的浏览器；Chrome 没有该 Provider，状态只能是 UNKNOWN。 */
    val SUPPORTED_BROWSERS: List<BrowserAutofillBrowser> = listOf(
        BrowserAutofillBrowser(
            packageName = "com.microsoft.emmx",
            label = "Edge",
            providerAuthority = "com.microsoft.emmx.AutofillThirdPartyModeContentProvider",
            guideComponent = "org.chromium.chrome.browser.AutofillOptionsLauncher",
        ),
        BrowserAutofillBrowser(
            packageName = "com.brave.browser",
            label = "Brave",
            providerAuthority = "com.brave.browser.AutofillThirdPartyModeContentProvider",
            guideComponent = "org.chromium.chrome.browser.AutofillOptionsLauncher",
        ),
        BrowserAutofillBrowser(
            packageName = "com.android.chrome",
            label = "Chrome",
            providerAuthority = null,
            guideComponent = null,
        ),
    )

    private const val STATE_COLUMN = "autofill_third_party_state"

    /** 纯字符串构造 Provider URI，便于 JVM 单测；authority 为空返回 null。 */
    fun providerUriString(authority: String?): String? {
        val clean = authority?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return "content://$clean/autofill_third_party_mode"
    }

    /** 1=允许第三方，0=不允许，其它或 null 视为无法判断。 */
    fun parseState(raw: Int?): BrowserAutofillBindingStatus = when (raw) {
        1 -> BrowserAutofillBindingStatus.ALLOWED
        0 -> BrowserAutofillBindingStatus.BLOCKED
        else -> BrowserAutofillBindingStatus.UNKNOWN
    }

    fun isInstalled(pm: PackageManager, pkg: String): Boolean = runCatching {
        pm.getPackageInfo(pkg, 0)
        true
    }.getOrDefault(false)

    /** 读取单个浏览器的绑定状态；任何异常都降级为 UNKNOWN，绝不崩溃。 */
    fun queryStatus(ctx: Context, browser: BrowserAutofillSupport): BrowserAutofillBindingStatus {
        if (!isInstalled(ctx.packageManager, browser.packageName)) {
            return BrowserAutofillBindingStatus.NOT_INSTALLED
        }
        val authority = SUPPORTED_BROWSERS.firstOrNull { it.packageName == browser.packageName }?.providerAuthority
            ?: return BrowserAutofillBindingStatus.UNKNOWN
        val uri = providerUriString(authority)?.let(Uri::parse) ?: return BrowserAutofillBindingStatus.UNKNOWN
        return runCatching {
            ctx.contentResolver.query(uri, arrayOf(STATE_COLUMN), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use BrowserAutofillBindingStatus.UNKNOWN
                val index = cursor.getColumnIndex(STATE_COLUMN)
                if (index < 0 || cursor.isNull(index)) BrowserAutofillBindingStatus.UNKNOWN
                else parseState(cursor.getInt(index))
            } ?: BrowserAutofillBindingStatus.UNKNOWN
        }.getOrDefault(BrowserAutofillBindingStatus.UNKNOWN)
    }

    /** 只返回本机已安装的受支持浏览器。 */
    fun checkAll(ctx: Context): List<BrowserAutofillSupport> {
        val pm = ctx.packageManager
        return SUPPORTED_BROWSERS.filter { isInstalled(pm, it.packageName) }.map { spec ->
            val support = BrowserAutofillSupport(
                packageName = spec.packageName,
                label = spec.label,
                status = BrowserAutofillBindingStatus.UNKNOWN,
                guideComponent = spec.guideComponent,
            )
            support.copy(status = queryStatus(ctx, support))
        }
    }

    /** 用显式组件构造引导 Intent；Activity 不存在时返回 null。 */
    fun guideIntent(ctx: Context, browser: BrowserAutofillSupport): Intent? {
        val guide = browser.guideComponent?.takeIf { it.isNotBlank() } ?: return null
        val intent = Intent().setComponent(ComponentName(browser.packageName, guide))
        val resolved = runCatching {
            ctx.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrNull() ?: return null
        return intent
    }
}
