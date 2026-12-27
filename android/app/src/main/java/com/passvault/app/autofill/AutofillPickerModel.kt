package com.passvault.app.autofill

import com.passvault.app.data.VaultItem
import java.util.Locale

/** 选择页「目标」行的三态（设计 v4 A.2）。 */
internal enum class PickerTargetKind { DOMAIN, BROWSER_NO_DOMAIN, APP }

/** 选择页「目标」行：主行 + 可选副行。主副行都不允许出现包名。 */
internal data class PickerTargetHeading(
    val kind: PickerTargetKind,
    /** 域名（DOMAIN）或应用显示名（BROWSER_NO_DOMAIN / APP），用于资源格式化。 */
    val value: String,
    val primary: String,
    val secondary: String?,
)

/** 选择页分组类型（设计 v4 B.2）。 */
internal enum class PickerSectionKind { MATCHED, OTHERS, BOUND, SEARCH_OTHER }

/** 选择页一个分组：key 用于 LazyColumn 稳定键。 */
internal data class PickerSection(
    val key: String,
    val kind: PickerSectionKind,
    /** 域名（MATCHED）或应用名（SEARCH_OTHER），用于资源格式化。 */
    val value: String,
    val title: String,
    val credentials: List<MatchedCredential>,
    /** 搜索结果（不属于当前目标）分组：用于加一行跨目标提醒。 */
    val isSearchOther: Boolean = false,
)

/** 选择页空态类型，渲染层据此选资源文案。 */
internal enum class PickerEmptyKind { NONE, BOUND, VAULT, SEARCH }

/** 选择页整体视图模型：分组 + 空态文案。 */
internal data class PickerView(
    val sections: List<PickerSection>,
    val emptyKind: PickerEmptyKind = PickerEmptyKind.NONE,
    val emptyValue: String = "",
    val emptyTitle: String? = null,
    val emptyHint: String? = null,
)

/**
 * 选择页分组与目标三态（设计 v4 A/B）。纯 Kotlin，便于 JVM 单测。
 *
 * 安全口径：没有可信域名时（浏览器没交出网址 / 非浏览器），**不平铺全库**：
 * 只列「已绑定到此应用」的条目，其余条目仅在用户主动搜索命中时出现。
 */
internal object AutofillPickerModel {

    const val GROUP_BOUND = "已绑定到此应用"
    const val GROUP_OTHERS = "其他密码"
    const val SEARCH_PLACEHOLDER = "搜索名称 / 用户名 / 网址"

    fun targetHeading(webDomain: String?, isBrowser: Boolean, appLabel: String): PickerTargetHeading {
        val domain = if (isBrowser) AutofillMatcher.normalizeDomain(webDomain) else null
        return when {
            domain != null -> PickerTargetHeading(
                kind = PickerTargetKind.DOMAIN,
                value = domain,
                primary = "目标：$domain",
                secondary = null,
            )
            isBrowser -> PickerTargetHeading(
                kind = PickerTargetKind.BROWSER_NO_DOMAIN,
                value = appLabel,
                primary = appLabel,
                secondary = "未读取到网页地址 · 只能按应用匹配",
            )
            else -> PickerTargetHeading(
                kind = PickerTargetKind.APP,
                value = appLabel,
                primary = "应用：$appLabel",
                secondary = null,
            )
        }
    }

    /** 搜索框 placeholder 三态：有域名沿用默认，无域名提示这是跨目标填充。 */
    fun searchPlaceholder(hasDomain: Boolean, appLabel: String): String =
        if (hasDomain) SEARCH_PLACEHOLDER else "搜索其他条目（将填到 $appLabel 里的这个页面）"

    fun matchesQuery(cred: MatchedCredential, q: String): Boolean {
        if (q.isEmpty()) return true
        val needle = q.lowercase(Locale.ROOT)
        return cred.displayTitle.lowercase(Locale.ROOT).contains(needle) ||
            cred.username.lowercase(Locale.ROOT).contains(needle) ||
            cred.item.fields["url"].orEmpty().lowercase(Locale.ROOT).contains(needle)
    }

    private fun othersSorted(items: List<VaultItem>, excludeIds: Set<String>): List<MatchedCredential> =
        AutofillMatcher.allFillable(items)
            .filter { it.id !in excludeIds }
            .sortedWith(
                compareByDescending<VaultItem> { it.favorite }.thenByDescending { it.updatedAt },
            )
            .map { MatchedCredential(it, 0) }

    fun buildView(
        items: List<VaultItem>,
        packageName: String?,
        webDomain: String?,
        isBrowser: Boolean,
        appLabel: String,
        query: String,
        matched: List<MatchedCredential>,
    ): PickerView {
        val domain = if (isBrowser) AutofillMatcher.normalizeDomain(webDomain) else null
        val q = query.trim()

        if (domain != null) {
            // ① 有域名：匹配分组 + 其他密码（保持原行为）
            val matchedIds = matched.map { it.item.id }.toSet()
            val filteredMatched = matched.filter { matchesQuery(it, q) }
            val filteredOthers = othersSorted(items, matchedIds).filter { matchesQuery(it, q) }
            val sections = buildList {
                if (filteredMatched.isNotEmpty()) {
                    add(
                        PickerSection(
                            key = "matched",
                            kind = PickerSectionKind.MATCHED,
                            value = domain,
                            title = "匹配 $domain",
                            credentials = filteredMatched,
                        ),
                    )
                }
                if (filteredOthers.isNotEmpty()) {
                    add(
                        PickerSection(
                            key = "others",
                            kind = PickerSectionKind.OTHERS,
                            value = domain,
                            title = GROUP_OTHERS,
                            credentials = filteredOthers,
                        ),
                    )
                }
            }
            val emptyKind = if (sections.isEmpty()) {
                if (q.isEmpty()) PickerEmptyKind.VAULT else PickerEmptyKind.SEARCH
            } else {
                PickerEmptyKind.NONE
            }
            return PickerView(
                sections = sections,
                emptyKind = emptyKind,
                emptyValue = appLabel,
                emptyTitle = when (emptyKind) {
                    PickerEmptyKind.VAULT -> "保险库中暂无可填充的账号密码"
                    PickerEmptyKind.SEARCH -> "未找到匹配的条目"
                    else -> null
                },
                emptyHint = null,
            )
        }

        // ② 浏览器无域名 / ③ 非浏览器：只列严格包绑定；其余条目仅在搜索命中时出现
        val bound = AutofillMatcher.boundToPackage(items, packageName)
        val boundIds = bound.map { it.item.id }.toSet()
        val boundHits = bound.filter { matchesQuery(it, q) }

        if (q.isEmpty()) {
            if (boundHits.isEmpty()) {
                return PickerView(
                    sections = emptyList(),
                    emptyKind = PickerEmptyKind.BOUND,
                    emptyValue = appLabel,
                    emptyTitle = "没有找到绑定到 $appLabel 的条目",
                    emptyHint = "可以先在 PassVault 里给条目填上这个应用的包名，或在下方搜索其他条目。",
                )
            }
            return PickerView(
                sections = listOf(
                    PickerSection(
                        key = "bound",
                        kind = PickerSectionKind.BOUND,
                        value = appLabel,
                        title = GROUP_BOUND,
                        credentials = boundHits,
                    ),
                ),
            )
        }

        val otherHits = othersSorted(items, boundIds).filter { matchesQuery(it, q) }
        val sections = buildList {
            if (boundHits.isNotEmpty()) {
                add(
                    PickerSection(
                        key = "bound",
                        kind = PickerSectionKind.BOUND,
                        value = appLabel,
                        title = GROUP_BOUND,
                        credentials = boundHits,
                    ),
                )
            }
            if (otherHits.isNotEmpty()) {
                add(
                    PickerSection(
                        key = "search-others",
                        kind = PickerSectionKind.SEARCH_OTHER,
                        value = appLabel,
                        title = "搜索结果（不属于 $appLabel）",
                        credentials = otherHits,
                        isSearchOther = true,
                    ),
                )
            }
        }
        val emptyKind = if (sections.isEmpty()) PickerEmptyKind.SEARCH else PickerEmptyKind.NONE
        return PickerView(
            sections = sections,
            emptyKind = emptyKind,
            emptyValue = appLabel,
            emptyTitle = if (emptyKind == PickerEmptyKind.SEARCH) "未找到匹配的条目" else null,
            emptyHint = null,
        )
    }
}
