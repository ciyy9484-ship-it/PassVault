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

    private val GENERIC_PKG_SEGMENTS = setOf(
        "com", "cn", "net", "org", "io", "app", "android", "mobile",
        "client", "main", "ui", "www", "dev", "beta", "release", "lite", "pro",
        "me", "co", "tv", "cc", "im", "hd", "pad", "phone", "activity", "login",
    )

    // 常见双段公共后缀，避免把 example.com.cn 的注册域误算成 com.cn
    private val MULTI_PART_TLDS = setOf(
        "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn",
        "co.uk", "org.uk", "ac.uk", "co.jp", "ne.jp", "or.jp",
        "com.hk", "com.tw", "com.au", "com.sg", "com.br",
    )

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

    /** 匹配当前包名或网页域名的凭据，按匹配度降序、收藏优先、最近更新优先排序 */
    fun match(
        items: List<VaultItem>,
        packageName: String?,
        webDomain: String?,
        maxResults: Int = Int.MAX_VALUE,
    ): List<MatchedCredential> {
        val targetDomain = normalizeDomain(webDomain)
        val targetPkg = packageName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        if (targetDomain == null && targetPkg == null) return emptyList()

        val pkgTokens = targetPkg?.let(::extractPackageTokens).orEmpty()

        return items.asSequence()
            .filter { isFillable(it) }
            .mapNotNull { item ->
                val score = scoreItem(item, targetPkg, targetDomain, pkgTokens)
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

    internal fun scoreItem(
        item: VaultItem,
        targetPkg: String?,
        targetDomain: String?,
        pkgTokens: List<String> = targetPkg?.let(::extractPackageTokens).orEmpty(),
    ): Int {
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
            val lower = trimmed.lowercase(Locale.ROOT)

            // androidapp://com.example.app 精确匹配
            if (lower.startsWith("androidapp://") && targetPkg != null) {
                val appPkg = lower.removePrefix("androidapp://").substringBefore('/').substringBefore('?').trim()
                if (appPkg == targetPkg) best = maxOf(best, 100 + typeBonus)
                continue
            }

            // 裸包名字段直接匹配
            if (targetPkg != null && lower == targetPkg) {
                best = maxOf(best, 100 + typeBonus)
                continue
            }

            val itemDomain = normalizeDomain(trimmed) ?: continue
            if (targetDomain != null) {
                if (itemDomain == targetDomain) {
                    best = maxOf(best, 100 + typeBonus)
                } else if (baseDomain(itemDomain) == baseDomain(targetDomain)) {
                    best = maxOf(best, 80 + typeBonus)
                }
            }
            if (pkgTokens.isNotEmpty()) {
                val domainBase = baseDomain(itemDomain).substringBefore('.')
                if (domainBase.length >= 3 && domainBase in pkgTokens) {
                    best = maxOf(best, 60 + typeBonus)
                }
            }
        }

        // 标题与包名关键词启发式匹配（例如 com.github.android ↔ "GitHub"）
        if (best == 0 && pkgTokens.isNotEmpty()) {
            val titleLower = item.title.trim().lowercase(Locale.ROOT)
            val titleCompact = titleLower.replace(Regex("[^a-z0-9\\u4e00-\\u9fff]"), "")
            for (token in pkgTokens) {
                if (token.length >= 4 && (titleCompact == token || titleLower.contains(token))) {
                    best = maxOf(best, 50 + typeBonus)
                    break
                }
            }
        }

        return best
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
        val host = runCatching {
            val withScheme = if ("://" in text) text else "https://$text"
            URI(withScheme).host
        }.getOrNull() ?: text.substringBefore('/').substringBefore('?').substringBefore(':')
        val clean = host.trim().trimEnd('.').lowercase(Locale.ROOT).removePrefix("www.")
        if (clean.isEmpty() || !clean.contains('.')) return null
        return clean
    }

    internal fun baseDomain(domain: String): String {
        val clean = domain.trim().trimEnd('.').lowercase(Locale.ROOT).removePrefix("www.")
        val parts = clean.split('.').filter { it.isNotEmpty() }
        if (parts.size <= 2) return clean
        val lastTwo = "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        return if (lastTwo in MULTI_PART_TLDS && parts.size >= 3) {
            "${parts[parts.size - 3]}.$lastTwo"
        } else {
            lastTwo
        }
    }

    internal fun extractPackageTokens(packageName: String): List<String> =
        packageName.lowercase(Locale.ROOT)
            .split('.', '_', '-')
            .map { it.trim() }
            .filter { it.length >= 3 && it !in GENERIC_PKG_SEGMENTS }
            .distinct()
}
