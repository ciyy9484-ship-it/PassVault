package com.passvault.app.autofill

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.util.concurrent.atomic.AtomicReference

/**
 * 内联候选的唯一门控。生产代码与单测共用同一个函数，避免「测试里自己复制一份」的自证陷阱。
 *
 * 规则：只有 Tier 1（TRUSTED）浏览器、且输入法真的支持内联（inlineActive）时才允许出内联候选；
 * Tier 2 / Tier 3 一律只走系统下拉菜单。锁定状态下的「解锁 PassVault」卡也走这条门控。
 */
internal object InlineGate {
    fun allowInline(inlineActive: Boolean, tier: BrowserTier): Boolean =
        inlineActive && tier == BrowserTier.TRUSTED
}

/** 浏览器可信档位（决定能不能自动回填、能不能出候选）。 */
internal enum class BrowserTier {
    /** Tier 1：能开 https 且可信（系统预装 / 已更新系统应用 / 命中已知可信列表）→ 可自动回填 */
    TRUSTED,

    /** Tier 2：能开 https 但不可信（自封浏览器、新装未知）→ 只出候选，必须用户手选 */
    UNTRUSTED,

    /** Tier 3：不能开 https → 不参与网页域名匹配 */
    NOT_A_BROWSER,
}

/**
 * 运行时识别「这个包是不是浏览器」，取代手工枚举包名。
 *
 * 判定维度：
 * 1) 能不能开 https：PackageManager 是否能解析 ACTION_VIEW + https + CATEGORY_BROWSABLE，
 *    或系统解析同一 Intent 的默认处理者就是它。这一层任何浏览器都覆盖得到（含以后新装的）。
 * 2) 可不可信（决定能否自动回填）：FLAG_SYSTEM / FLAG_UPDATED_SYSTEM_APP 预装标记，
 *    或命中已知可信列表。CATEGORY_APP_BROWSER 不能作为依据——manifest 里谁都能自称浏览器。
 *
 * Android 11+ 的包可见性要求 AndroidManifest 里有 <queries><intent> 规则，
 * 否则 queryIntentActivities 只能看到声明的 <package>，这里会得到近似空集。
 */
internal object BrowserPackageClassifier {

    private const val CACHE_TTL_MS = 30_000L

    /** 已知可信浏览器（只用于 Tier 1 提权，不再作为准入闸门）。 */
    private val KNOWN_TRUSTED = setOf(
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.focus",
        "com.microsoft.emmx", "com.brave.browser", "com.brave.browser_beta", "com.brave.browser_nightly",
        "com.opera.browser", "com.opera.beta",
        "com.sec.android.app.sbrowser", "com.android.browser", "com.kiwibrowser.browser",
        "com.vivaldi.browser", "com.duckduckgo.mobile.android", "com.ecosia.android",
        "com.tencent.mtt", "com.ucmobile", "com.UCMobile", "com.quark.browser",
        "com.miui.browser", "com.huawei.browser", "com.heytap.browser",
        "com.android.chromium", "com.google.android.webview", "com.android.webview",
    )

    /**
     * 动态发现快照：https 与 http 必须分开存。
     *
     * 混成一个集合会让「只能开 http」的预装 App（例如只能打开内网 http 页的老系统组件）
     * 被当成能开 https → 命中 FLAG_SYSTEM → 误判 Tier 1（可自动回填），属于安全分层漏洞。
     */
    private data class Snapshot(
        val httpsBrowsers: Set<String>,
        val httpBrowsers: Set<String>,
        val at: Long,
    )
    private val cache = AtomicReference<Snapshot?>(null)

    fun invalidate() = cache.set(null)

    /** 纯函数：包信息 → 档位。便于 JVM 单测注入，不触 PackageManager。 */
    internal fun classify(
        isInstalled: Boolean,
        handlesHttps: Boolean,
        isSystemApp: Boolean,
        isUpdatedSystemApp: Boolean,
        hitsKnownTrusted: Boolean,
    ): BrowserTier = when {
        !isInstalled -> BrowserTier.NOT_A_BROWSER
        !handlesHttps -> BrowserTier.NOT_A_BROWSER
        isSystemApp || isUpdatedSystemApp || hitsKnownTrusted -> BrowserTier.TRUSTED
        else -> BrowserTier.UNTRUSTED
    }

    /**
     * 包可见性查询用的 flags。
     *
     * 必须用纯 MATCH_ALL：带 CATEGORY_BROWSABLE 的 Intent 默认只匹配默认处理器，
     * 传 0 / MATCH_DEFAULT_ONLY 只能拿到默认浏览器一家（16384 实测 1 vs 3），
     * 表现与「白名单漏包」完全一样。MATCH_ALL 是 API 23+，minSdk=26 恒可用。
     *
     * sdkInt 可注入，仅用于验证「API 28/29 无需 <queries> 也能直接查询、API 30+ 依赖 <queries>」
     * 这条分支语义；真正的包可见性由系统的 <queries> 决定，无法在 JVM 里模拟。
     */
    internal fun queryFlags(sdkInt: Int = Build.VERSION.SDK_INT): Int {
        // API 30 起包可见性生效，必须靠 manifest <queries><intent> 才能看到其他浏览器；
        // 28/29 不限制查询，但仍然要 MATCH_ALL 才能拿到非默认浏览器。
        return if (sdkInt >= Build.VERSION_CODES.R) {
            PackageManager.MATCH_ALL
        } else {
            PackageManager.MATCH_ALL
        }
    }

    /** sdk 版本是否处于「包可见性生效」区间（API 30+），决定是否需要 <queries> 兜底。 */
    internal fun requiresQueriesDeclaration(sdkInt: Int): Boolean =
        sdkInt >= Build.VERSION_CODES.R

    /**
     * 该包是否能处理 https 网页（动态发现；读不到返回空集，不抛异常）。
     *
     * 只返回真正能开 https 的包。只能开 http 的包不在此集合内，见 [discoverHttpBrowsers]。
     */
    fun discoverHttpsBrowsers(
        ctx: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Set<String> = discover(ctx, sdkInt).httpsBrowsers

    /**
     * 该包是否能处理 http 网页（当前无生产调用方，保留用于诊断/后续自检）。
     * 绝不参与「能不能开 https」判定。
     */
    fun discoverHttpBrowsers(
        ctx: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Set<String> = discover(ctx, sdkInt).httpBrowsers

    private fun discover(
        ctx: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Snapshot {
        val now = System.currentTimeMillis()
        cache.get()?.let { if (now - it.at < CACHE_TTL_MS) return it }

        val pm = ctx.packageManager
        // 必须用纯 MATCH_ALL：带 CATEGORY_BROWSABLE 的 Intent 默认只匹配默认处理器，
        // 传 0 / MATCH_DEFAULT_ONLY 只能拿到默认浏览器一家（16384 实测 1 vs 3），
        // 表现与「白名单漏包」完全一样。MATCH_ALL 是 API 23+，minSdk=26 恒可用。
        val flags = queryFlags(sdkInt)

        fun query(scheme: String): LinkedHashSet<String> {
            val out = LinkedHashSet<String>()
            runCatching {
                pm.queryIntentActivities(
                    Intent(Intent.ACTION_VIEW, Uri.parse("$scheme://example.com/"))
                        .addCategory(Intent.CATEGORY_BROWSABLE),
                    flags,
                )
            }.getOrNull()?.forEach { info ->
                info.activityInfo?.packageName?.takeIf { it.isNotBlank() }?.let(out::add)
            }
            return out
        }

        val httpsBrowsers = query("https")
        val httpBrowsers = query("http")

        // 系统默认处理者也是真实能开 https 的浏览器，补进 https 集合
        runCatching {
            pm.resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")), flags)
                ?.activityInfo?.packageName?.takeIf { it.isNotBlank() }?.let(httpsBrowsers::add)
        }

        val snapshot = Snapshot(httpsBrowsers = httpsBrowsers, httpBrowsers = httpBrowsers, at = now)
        cache.set(snapshot)
        return snapshot
    }

    /**
     * 纯函数：由动态发现的两个集合判定档位。
     *
     * 只看 httpsBrowsers：http-only 的预装 App 即便出现在 httpBrowsers 里也绝不算浏览器，
     * 不会获得 Tier 1（自动回填）资格。单测直接调用本函数做 http-only 反例验证。
     */
    @Suppress("UNUSED_PARAMETER")
    internal fun classifyFromDiscovery(
        pkg: String?,
        httpsBrowsers: Set<String>,
        httpBrowsers: Set<String>,
        isInstalled: Boolean,
        isSystemApp: Boolean,
        isUpdatedSystemApp: Boolean,
        hitsKnownTrusted: Boolean,
        trustedByUser: Set<String> = emptySet(),
    ): BrowserTier = classify(
        isInstalled = isInstalled && !pkg.isNullOrBlank(),
        handlesHttps = pkg != null && httpsBrowsers.contains(pkg),
        isSystemApp = isSystemApp,
        isUpdatedSystemApp = isUpdatedSystemApp,
        // 判定点唯一：已知可信与用户显式信任（签名校验通过）同一处合并，Tier2 只能靠信任提权
        hitsKnownTrusted = hitsKnownTrusted || (pkg != null && pkg in trustedByUser),
    )

    /** 真实设备上的档位判定（会查 PackageManager）。 */
    fun tierOf(ctx: Context, pkg: String?): BrowserTier {
        if (pkg.isNullOrBlank()) return BrowserTier.NOT_A_BROWSER
        val pm = ctx.packageManager
        val appInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkg, 0)
            }
        }.getOrNull() ?: return BrowserTier.NOT_A_BROWSER

        val snapshot = discover(ctx)
        return classifyFromDiscovery(
            pkg = pkg,
            httpsBrowsers = snapshot.httpsBrowsers,
            httpBrowsers = snapshot.httpBrowsers,
            isInstalled = true,
            isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            isUpdatedSystemApp = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0,
            hitsKnownTrusted = pkg in KNOWN_TRUSTED,
            // 实时读信任名单并逐个比对当前签名（不一致/读不到即不信任），不信任缓存
            trustedByUser = BrowserTrust.trustedPackages(ctx),
        )
    }

    /** 是否参与网页域名匹配（Tier 1 / Tier 2 都算）。 */
    fun matchesWebDomain(ctx: Context, pkg: String?): Boolean =
        tierOf(ctx, pkg) != BrowserTier.NOT_A_BROWSER

    /** 是否允许自动回填（仅 Tier 1）。 */
    fun canAutoFill(ctx: Context, pkg: String?): Boolean =
        tierOf(ctx, pkg) == BrowserTier.TRUSTED

    /** 仅测试用：暴露已知可信列表判定，避免单测依赖真实 PackageManager。 */
    internal fun isKnownTrustedForTest(pkg: String): Boolean = pkg in KNOWN_TRUSTED

    /** 纯 Kotlin 层可注入的解析器。 */
    fun resolver(ctx: Context): (String?) -> BrowserTier = { pkg -> tierOf(ctx, pkg) }
}
