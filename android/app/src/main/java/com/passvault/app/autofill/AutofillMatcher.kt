package com.passvault.app.autofill

import com.passvault.app.data.VaultItem
import java.net.URI
import java.util.Locale

internal data class MatchedCredential(
    val item: VaultItem,
    val score: Int,
) {
    val username: String get() = item.fields["username"].orEmpty()
    val password: String get() = item.fields["password"].orEmpty()
    val totpSecret: String get() = item.fields["totpSecret"].orEmpty()
    val displayTitle: String
        get() = item.title.ifBlank {
            username.ifBlank { item.fields["url"].orEmpty().ifBlank { "PassVault" } }
        }
    val displaySubtitle: String
        get() = username.ifBlank {
            item.fields["url"]?.let { AutofillMatcher.normalizeDomain(it) }.orEmpty()
        }
}

/** 根据目标应用包名 / 网页域名对保险库条目做匹配和排序（纯 Kotlin，便于 JVM 单测） */
internal object AutofillMatcher {

    private val FILLABLE_TYPES = setOf("password", "panel", "vps")

    /**
     * 只有浏览器提供的 webDomain 才可信：任意 App 的 WebView 也能把 webDomain 写进 AssistStructure。
     *
     * 不再手工枚举包名（漏一个就整站不弹）：改为由调用方用 PackageManager 动态判定
     * 「这个包是不是浏览器」（见 [BrowserPackageClassifier]），判不出来的才回落到这份兜底名单。
     * 兜底名单只用于 JVM 单测和极少数读不到 ApplicationInfo 的场景。
     */
    private val FALLBACK_BROWSER_PACKAGES = setOf(
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.focus",
        "com.microsoft.emmx", "com.brave.browser", "com.opera.browser",
        "com.sec.android.app.sbrowser", "com.android.browser", "com.kiwibrowser.browser",
        "com.vivaldi.browser", "com.duckduckgo.mobile.android", "com.ecosia.android",
        "com.tencent.mtt", "com.ucmobile", "com.UCMobile", "com.quark.browser",
        "com.miui.browser", "com.huawei.browser", "com.heytap.browser",
        "com.android.chromium",
        "com.android.webview", "com.google.android.webview",
    )

    /** 完整包名精确匹配（区分大小写）的兜底判定，供无 Context 的纯 Kotlin 层使用。 */
    internal fun isFallbackBrowserPackage(pkg: String?): Boolean =
        pkg != null && pkg in FALLBACK_BROWSER_PACKAGES

    /**
     * 兼容旧调用点：优先由 [browserResolver] 动态判定，未注入时退回兜底名单。
     * 生产代码统一走 [match] / [shouldAutoFill] 的 browserResolver 参数。
     */
    internal fun isBrowserPackage(pkg: String?): Boolean = isFallbackBrowserPackage(pkg)

    // 常见双段公共后缀，避免把 example.com.cn 的注册域误算成 com.cn
    private val MULTI_PART_TLDS = setOf(
        "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn",
        "co.uk", "org.uk", "ac.uk", "co.jp", "ne.jp", "or.jp",
        "com.hk", "com.tw", "com.au", "com.sg", "com.br",
        "co.kr", "or.kr", "com.mx", "co.in", "net.in", "org.in",
        "com.tr", "com.vn", "co.th", "com.my", "com.ph", "co.za",
        "com.ua", "com.ar", "com.co", "com.pe", "com.eg", "com.sa",
        "com.ng", "com.pk", "co.id", "co.il", "com.pl",
    )

    /**
     * 多租户公共后缀：不同用户各占一个子域的托管平台。
     * alice.github.io 与 bob.github.io 属于不同站点，绝不能按 base 域互相匹配，
     * 否则会把 A 用户的密码填到 B 用户的站点上。
     * 这些后缀在 baseDomain 里必须原样保留完整主机名。
     */
    private val MULTI_TENANT_SUFFIXES = setOf(
        "github.io", "gitlab.io", "vercel.app", "netlify.app", "pages.dev",
        "herokuapp.com", "blogspot.com", "web.app", "firebaseapp.com",
        "azurewebsites.net", "cloudfront.net", "s3.amazonaws.com",
        "workers.dev", "glitch.me", "repl.co", "onrender.com",
    )

    /** host 是否落在多租户公共后缀下（至少两级子域，如 alice.github.io） */
    internal fun isMultiTenantHost(host: String): Boolean {
        val clean = host.trim().trimEnd('.').lowercase(Locale.ROOT).removePrefix("www.")
        return MULTI_TENANT_SUFFIXES.any { suffix -> clean.length > suffix.length + 1 && clean.endsWith(".$suffix") }
    }

    /** 列出所有可填充的未删除条目（供选择页搜索使用） */
    fun allFillable(items: List<VaultItem>): List<VaultItem> =
        items.filter { isFillable(it) }

    fun isFillable(item: VaultItem): Boolean {
        if (item.deleted) return false
        if (item.type !in FILLABLE_TYPES) return false
        return !item.fields["username"].isNullOrBlank() ||
            !item.fields["password"].isNullOrBlank() ||
            !item.fields["totpSecret"].isNullOrBlank()
    }

    /** 匹配当前包名或网页域名的凭据，按匹配度降序、收藏优先、最近更新优先排序。
     *
     * @param tierResolver 运行时浏览器档位解析（生产代码传 BrowserPackageClassifier::tierOf）；
     *   为 null 时退回静态兜底名单，仅用于 JVM 单测与无 Context 场景。
     */
    fun match(
        items: List<VaultItem>,
        packageName: String?,
        webDomain: String?,
        maxResults: Int = Int.MAX_VALUE,
        tierResolver: ((String?) -> BrowserTier)? = null,
    ): List<MatchedCredential> {
        // 只有「能被判定为浏览器」的调用方，其 webDomain 才参与匹配（任意 App 的 WebView 不可信）
        val isBrowser = if (tierResolver != null) {
            tierResolver(packageName) != BrowserTier.NOT_A_BROWSER
        } else {
            isBrowserPackage(packageName)
        }
        val targetDomain = if (isBrowser) normalizeDomain(webDomain) else null
        // 完整包名原样保留，不做 trim/lowercase，避免大小写或前后缀造成误匹配
        val targetPkg = packageName?.takeIf { it.isNotBlank() && it.trim() == it }
        if (targetDomain == null && targetPkg == null) return emptyList()

        return items.asSequence()
            .filter { isFillable(it) }
            .mapNotNull { item ->
                val score = scoreItem(item, targetPkg, targetDomain)
                if (score > 0) MatchedCredential(item, score) else null
            }
            .sortedWith(
                compareByDescending<MatchedCredential> { it.score }
                    .thenByDescending { it.item.favorite }
                    .thenByDescending { it.item.updatedAt }
                    .thenBy { it.displayTitle.lowercase(Locale.ROOT) },
            )
            .take(maxResults)
            .toList()
    }

    /**
     * 严格包绑定条目（选择页「已绑定到此应用」分组 / 空态用）。
     *
     * 直接复用 [scoreItem] 的 `targetDomain == null` 分支：score >= 100 即严格包绑定
     * （支持 androidPackage / url / entries 里的包名 / androidapp://<pkg>），不另写一套解析。
     * 包名口径与 scoreItem 一致：完整包名精确、区分大小写、不做 trim / lowercase。
     */
    fun boundToPackage(items: List<VaultItem>, packageName: String?): List<MatchedCredential> {
        val targetPkg = packageName?.takeIf { it.isNotBlank() && it.trim() == it } ?: return emptyList()
        return items.asSequence()
            .filter { isFillable(it) }
            .mapNotNull { item ->
                val score = scoreItem(item, targetPkg, targetDomain = null)
                if (score >= 100) MatchedCredential(item, score) else null
            }
            .sortedWith(
                compareByDescending<MatchedCredential> { it.score }
                    .thenByDescending { it.item.favorite }
                    .thenByDescending { it.item.updatedAt }
                    .thenBy { it.displayTitle.lowercase(Locale.ROOT) },
            )
            .toList()
    }

    /**
     * 解锁后是否自动回填：仅白名单浏览器、有有效 webDomain、唯一高分匹配才自动填充。
     * 非浏览器即使只有一条精确包绑定匹配，也必须由用户手动选择。
     */
    internal fun shouldAutoFill(
        packageName: String?,
        webDomain: String?,
        matches: List<MatchedCredential>,
        tierResolver: ((String?) -> BrowserTier)? = null,
    ): Boolean {
        val trusted = if (tierResolver != null) {
            tierResolver(packageName) == BrowserTier.TRUSTED
        } else {
            isBrowserPackage(packageName)
        }
        if (!trusted) return false
        if (normalizeDomain(webDomain) == null) return false
        val only = matches.singleOrNull() ?: return false
        return only.score >= 80
    }

    internal fun scoreItem(
        item: VaultItem,
        targetPkg: String?,
        targetDomain: String?,
    ): Int {
        // 非浏览器只允许显式完整包名 / androidapp:// 包名绑定，不按关键词猜网站或标题
        if (targetDomain == null) {
            if (targetPkg == null) return 0
            val boundPackages = buildList {
                item.fields["androidPackage"]?.let(::add)
                item.fields["url"]?.let(::add)
                item.entries.forEach { entry ->
                    val key = entry.key.trim().lowercase(Locale.ROOT)
                    if (key == "url" || key == "uri" || key == "package" || key == "androidpackage" || key == "包名") {
                        add(entry.value)
                    }
                }
            }
            val typeBonus = if (item.type == "password") 4 else if (item.type == "panel") 2 else 0
            val matched = boundPackages.any { boundPackageCandidate(it) == targetPkg }
            return if (matched) 100 + typeBonus else 0
        }
        var best = 0
        val typeBonus = when (item.type) {
            "password" -> 4
            "panel" -> 2
            else -> 0
        }

        val urlCandidates = collectUrlCandidates(item)
        for (raw in urlCandidates) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue

            // androidapp://com.example.app 精确匹配（包名区分大小写）
            if (trimmed.startsWith("androidapp://", ignoreCase = true) && targetPkg != null) {
                val appPkg = trimmed.substring("androidapp://".length)
                    .substringBefore('/').substringBefore('?')
                if (appPkg == targetPkg) best = maxOf(best, 100 + typeBonus)
                continue
            }

            // 裸包名字段直接匹配（区分大小写、完整包名）
            if (targetPkg != null && trimmed == targetPkg) {
                best = maxOf(best, 100 + typeBonus)
                continue
            }

            val itemDomain = normalizeDomain(trimmed) ?: continue
            if (itemDomain == targetDomain) {
                best = maxOf(best, 100 + typeBonus)
            } else if (baseDomain(itemDomain) == baseDomain(targetDomain)) {
                best = maxOf(best, 80 + typeBonus)
            }
        }

        return best
    }

    private fun boundPackageCandidate(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        if (text.startsWith("androidapp://", ignoreCase = true)) {
            return text.substring("androidapp://".length).substringBefore('/').substringBefore('?')
        }
        return text
    }

    private fun collectUrlCandidates(item: VaultItem): List<String> = buildList {
        item.fields["url"]?.let(this::add)
        item.fields["host"]?.let(this::add)
        item.fields["androidPackage"]?.let(this::add)
        item.entries.forEach { entry ->
            val k = entry.key.trim().lowercase(Locale.ROOT)
            if (k == "url" || k == "uri" || k == "package" || k == "androidpackage" || k == "包名") {
                add(entry.value)
            }
        }
    }

    internal fun normalizeDomain(raw: String?): String? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (text.startsWith("androidapp://", ignoreCase = true)) return null
        val uri = runCatching {
            URI(if ("://" in text) text else "https://$text")
        }.getOrNull()
        // user@example.com 这类邮箱 / 带 userinfo 的地址不是域名，不能把 @ 后面的部分当站点
        if (uri?.userInfo != null) return null
        val host = uri?.host ?: text.substringBefore('/').substringBefore('?').substringBefore(':')
        val clean = host.trim().trimEnd('.').lowercase(Locale.ROOT).removePrefix("www.")
        if (clean.isEmpty() || !clean.contains('.')) return null
        return clean
    }

    /** IPv4 字面量（四段 0..255 的纯数字）；IP 没有「注册域」，必须整串比较 */
    internal fun isIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { p ->
            p.isNotEmpty() && p.length <= 3 && p.all { it.isDigit() } && p.toInt() in 0..255
        }
    }

    internal fun baseDomain(domain: String): String {
        val clean = domain.trim().trimEnd('.').lowercase(Locale.ROOT).removePrefix("www.")
        // IP 地址没有公共后缀：192.168.1.1 与 172.16.1.1 取最后两段都会变成 1.1，必须整串比较
        if (isIpv4(clean)) return clean
        // 多租户平台的每个子域都是独立站点：完整主机名即注册域
        if (isMultiTenantHost(clean)) return clean
        val parts = clean.split('.').filter { it.isNotEmpty() }
        if (parts.size <= 2) return clean
        val lastTwo = "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        return if (lastTwo in MULTI_PART_TLDS && parts.size >= 3) {
            "${parts[parts.size - 3]}.$lastTwo"
        } else {
            lastTwo
        }
    }
}
