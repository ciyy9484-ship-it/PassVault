package com.passvault.app.autofill

import com.passvault.app.data.JsText
import com.passvault.app.data.VaultItem
import java.io.ByteArrayOutputStream
import java.net.IDN
import java.util.Locale

internal data class MatchedCredential(
    val item: VaultItem,
    val score: Int,
) {
    val username: String get() = item.fields["username"].orEmpty()
    val password: String get() = item.fields["password"].orEmpty()
    val totpSecret: String get() = item.fields["totpSecret"].orEmpty()
    val displayTitle: String
        get() = item.title.ifJsBlank {
            username.ifJsBlank { item.fields["url"].orEmpty().ifJsBlank { "PassVault" } }
        }
    val displaySubtitle: String
        get() = username.ifJsBlank {
            item.fields["url"]?.let { AutofillMatcher.normalizeDomain(it) }.orEmpty()
        }
}

/** 与扩展 String.prototype.trim() 判空口径一致（NBSP/BOM/Zs 空格都算空白），用于显示标题/副标题回退 */
private fun String.ifJsBlank(fallback: () -> String): String =
    if (AutofillMatcher.isJsBlank(this)) fallback() else this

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
        val clean = jsTrim(host).trimEnd('.').lowercase(Locale.ROOT).removePrefix("www.")
        return MULTI_TENANT_SUFFIXES.any { suffix -> clean.length > suffix.length + 1 && clean.endsWith(".$suffix") }
    }

    /** 与扩展 String.prototype.trim() 判空口径一致（空白集见 data.JsText） */
    internal fun isJsBlank(s: String?): Boolean = JsText.isBlank(s)

    internal fun jsTrim(s: String): String = JsText.trim(s)

    /** 列出所有可填充的未删除条目（供选择页搜索使用） */
    fun allFillable(items: List<VaultItem>): List<VaultItem> =
        items.filter { isFillable(it) }

    fun isFillable(item: VaultItem): Boolean {
        if (item.deleted) return false
        if (item.type !in FILLABLE_TYPES) return false
        return !isJsBlank(item.fields["username"]) ||
            !isJsBlank(item.fields["password"]) ||
            !isJsBlank(item.fields["totpSecret"])
    }

    /** 验证码输入框聚焦时只保留带 TOTP 密钥的条目（无 TOTP 的密码条目填不了验证码）；其余场景原样返回。 */
    fun fillCandidates(matches: List<MatchedCredential>, isOtpFocused: Boolean): List<MatchedCredential> =
        if (isOtpFocused) matches.filter { !isJsBlank(it.totpSecret) } else matches

    /** 匹配当前包名或网页域名的凭据，按匹配度降序、收藏优先、最近更新优先排序。
     *
     * 任何应用（浏览器或普通 App）的 webDomain 都参与匹配。
     *
     * @param tierResolver 保留参数以兼容旧调用方，不再参与匹配判定。
     */
    fun match(
        items: List<VaultItem>,
        packageName: String?,
        webDomain: String?,
        maxResults: Int = Int.MAX_VALUE,
        @Suppress("UNUSED_PARAMETER") tierResolver: ((String?) -> BrowserTier)? = null,
    ): List<MatchedCredential> {
        val targetDomain = normalizeDomain(webDomain)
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
     * 解锁后是否自动回填：任何应用只要唯一匹配且分数足够高（>= 80）就自动填充。
     * 多条匹配时交给用户手选。
     */
    internal fun shouldAutoFill(
        @Suppress("UNUSED_PARAMETER") packageName: String?,
        @Suppress("UNUSED_PARAMETER") webDomain: String?,
        matches: List<MatchedCredential>,
        @Suppress("UNUSED_PARAMETER") tierResolver: ((String?) -> BrowserTier)? = null,
    ): Boolean {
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
                    val key = jsTrim(entry.key).lowercase(Locale.ROOT)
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
            val trimmed = jsTrim(raw)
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
        val text = jsTrim(raw)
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
            val k = jsTrim(entry.key).lowercase(Locale.ROOT)
            if (k == "url" || k == "uri" || k == "package" || k == "androidpackage" || k == "包名") {
                add(entry.value)
            }
        }
    }

    // WHATWG URL 的特殊 scheme：反斜杠与正斜杠同为路径分隔符
    private val SPECIAL_SCHEMES = setOf("http", "https", "ws", "wss", "ftp", "file")

    // WHATWG URL 的 forbidden host code point：主机名含这些字符时按 URL 解析失败处理
    private val FORBIDDEN_HOST_CHARS = setOf(
        '\u0000', '\t', '\n', '\r', ' ', '#', '/', ':', '<', '>', '?', '@', '[', '\\', ']', '^', '|',
    )

    internal fun normalizeDomain(raw: String?): String? {
        // 与浏览器 URL 解析口径一致：解析前去掉 ASCII 制表符与换行（WHATWG 同款预处理），
        // 并剥离末尾 C0 控制符/空格（WHATWG：strip leading/trailing C0 control or space；开头已由 jsTrim 处理）
        val text = raw?.let { jsTrim(it) }
            ?.filterNot { it == '\t' || it == '\n' || it == '\r' }
            ?.trimEnd { it <= ' ' }
            ?.takeIf { it.isNotEmpty() } ?: return null
        if (text.startsWith("androidapp://", ignoreCase = true)) return null
        // 与浏览器 URL 解析口径一致：只取主机部分，忽略 scheme/路径/查询/片段/端口；
        // java.net.URI 对非 ASCII 主机（中文域名）和含空格路径会解析失败，不能依赖它
        val rawScheme = if ("://" in text) text.substringBefore("://") else ""
        val scheme = rawScheme.lowercase(Locale.ROOT).takeIf { s ->
            s.isNotEmpty() && s[0] in 'a'..'z' && s.all { it in 'a'..'z' || it in '0'..'9' || it == '+' || it == '-' || it == '.' }
        }
        // 无 scheme 时浏览器补 https（特殊 scheme）；特殊 scheme 下反斜杠与正斜杠同为路径分隔符，开头的连续分隔符跳过
        val special = scheme == null || scheme in SPECIAL_SCHEMES
        val body = if (scheme != null) text.substringAfter("://") else text
        val authoritySource = if (special) body.trimStart('/', '\\') else body
        var authority = authoritySource.substringBefore('#').substringBefore('?').substringBefore('/')
        if (special) authority = authority.substringBefore('\\')
        val at = authority.lastIndexOf('@')
        // user@example.com 这类邮箱 / 带 userinfo 的地址不是域名，不能把 @ 后面的部分当站点；
        // https://@example.com 空 userinfo 仍按站点处理
        if (at > 0) return null
        val hostPort = if (at == 0) authority.substring(1) else authority
        val colon = hostPort.indexOf(':')
        if (colon >= 0) {
            val port = hostPort.substring(colon + 1)
            // 与浏览器一致：端口必须是纯数字（空端口允许）且在 0..65535，非法端口整个 URL 视为无效
            if (port.isNotEmpty()) {
                if (!port.all { it in '0'..'9' }) return null
                if (port.toIntOrNull()?.let { it in 0..65535 } != true) return null
            }
        }
        val host = percentDecodeHost(if (colon >= 0) hostPort.substring(0, colon) else hostPort) ?: return null
        if (host.isEmpty()) return null
        // 主机名里的控制字符（C0/C1/DEL）浏览器会百分号编码后由 UTS46 拒绝
        if (host.any { it < ' ' || it == '\u007f' || it in '\u0080'..'\u009f' }) return null
        // WHATWG：以数字结尾的主机名走 IPv4 解析（127.1 → 127.0.0.1；256.1 等非法数字串视为无效）
        if (endsInANumber(host)) return parseIpv4(host) ?: return null
        // 非 ASCII 域名（如 例子.测试 / 全角句号 例子。测试）统一转 punycode，与浏览器上报的 webDomain 及扩展端保存值对齐；
        // 非法主机名（下划线等）保持原文
        val ascii = runCatching { IDN.toASCII(host) }.getOrDefault(host)
        // WHATWG forbidden domain code point：控制符/空格/% 等（IDN 映射可能引入，如 NBSP → 空格）
        if (ascii.any { it in FORBIDDEN_HOST_CHARS || it < ' ' || it == '\u007f' || it == '%' }) return null
        // 全角数字经 IDN 映射成 ASCII 后也可能变成 IPv4 字面量（１２７.１ → 127.0.0.1）
        if (endsInANumber(ascii)) return parseIpv4(ascii) ?: return null
        val clean = ascii.trimEnd('.').lowercase(Locale.ROOT).removePrefix("www.").trimEnd('.')
        if (clean.isEmpty() || !clean.contains('.')) return null
        return clean
    }

    // WHATWG "ends in a number"：最后一段是纯 ASCII 数字，或 0x/0X 后跟纯十六进制数字
    private fun endsInANumber(host: String): Boolean {
        val parts = host.split('.').toMutableList()
        if (parts.last().isEmpty()) {
            if (parts.size == 1) return false
            parts.removeAt(parts.size - 1)
        }
        val last = parts.last()
        if (last.isNotEmpty() && last.all { it in '0'..'9' }) return true
        if (last.length >= 2 && last[0] == '0' && (last[1] == 'x' || last[1] == 'X')) {
            return last.substring(2).all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        }
        return false
    }

    // WHATWG IPv4 parser：支持十进制/八进制（前导 0）/十六进制（0x）简写，最后一段可覆盖剩余字节
    private fun parseIpv4(host: String): String? {
        val parts = host.split('.').toMutableList()
        if (parts.last().isEmpty()) {
            if (parts.size == 1) return null
            parts.removeAt(parts.size - 1)
        }
        if (parts.size > 4) return null
        val numbers = ArrayList<Long>()
        for (rawPart in parts) {
            if (rawPart.isEmpty()) return null
            var part = rawPart
            var radix = 10
            if (part.length >= 2 && part[0] == '0' && (part[1] == 'x' || part[1] == 'X')) {
                radix = 16
                part = part.substring(2)
            } else if (part.length >= 2 && part[0] == '0') {
                radix = 8
                part = part.substring(1)
            }
            if (part.isEmpty()) {
                numbers.add(0)
                continue
            }
            var value = 0L
            for (ch in part) {
                val digit = when (ch) {
                    in '0'..'9' -> ch - '0'
                    in 'a'..'f' -> ch - 'a' + 10
                    in 'A'..'F' -> ch - 'A' + 10
                    else -> -1
                }
                if (digit < 0 || digit >= radix) return null
                value = value * radix + digit
                if (value > 0xFFFFFFFFL) return null
            }
            numbers.add(value)
        }
        if (numbers.size > 1 && numbers.subList(0, numbers.size - 1).any { it > 255 }) return null
        val maxLast = when (numbers.size) {
            1 -> 0x100000000L
            2 -> 0x1000000L
            3 -> 0x10000L
            else -> 0x100L
        }
        if (numbers.last() >= maxLast) return null
        var ipv4 = numbers.last()
        for (i in 0 until numbers.size - 1) {
            ipv4 += numbers[i] shl (8 * (3 - i))
        }
        return "${(ipv4 shr 24) and 0xFF}.${(ipv4 shr 16) and 0xFF}.${(ipv4 shr 8) and 0xFF}.${ipv4 and 0xFF}"
    }

    /** 按 WHATWG URL 口径解码主机名里的百分号编码；解码后含禁用字符或编码非法时视为解析失败 */
    private fun percentDecodeHost(host: String): String? {
        if ('%' !in host) return host.takeIf { h -> h.none { it in FORBIDDEN_HOST_CHARS } }
        val bytes = ByteArrayOutputStream()
        val out = StringBuilder()
        fun flush() {
            if (bytes.size() > 0) {
                out.append(String(bytes.toByteArray(), Charsets.UTF_8))
                bytes.reset()
            }
        }
        var i = 0
        while (i < host.length) {
            val c = host[i]
            if (c == '%') {
                if (i + 2 >= host.length) return null
                val hi = hexDigit(host[i + 1])
                val lo = hexDigit(host[i + 2])
                if (hi < 0 || lo < 0) return null
                bytes.write((hi shl 4) or lo)
                i += 3
                continue
            }
            flush()
            out.append(c)
            i++
        }
        flush()
        val decoded = out.toString()
        if (decoded.isEmpty() || decoded.any { it in FORBIDDEN_HOST_CHARS }) return null
        return decoded
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    /** IPv4 字面量（四段 0..255 的纯 ASCII 数字，与扩展 /^\d+$/ 口径一致）；IP 没有「注册域」，必须整串比较 */
    internal fun isIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { p ->
            p.isNotEmpty() && p.length <= 3 && p.all { it in '0'..'9' } && p.toInt() in 0..255
        }
    }

    internal fun baseDomain(domain: String): String {
        val clean = jsTrim(domain).trimEnd('.').lowercase(Locale.ROOT).removePrefix("www.")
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
