package com.passvault.app.autofill

/** 自检卡三色：绿=可直接自动填充，黄=需要用户操作/每次手选，灰=暂时用不了。 */
internal enum class SelfCheckTone { GREEN, YELLOW, GRAY }

/** 自检卡的一行数据（展示层模型，状态判定仍来自 BrowserBindingState）。 */
internal data class SelfCheckItem(
    val browser: BrowserAutofillBrowser,
    val label: String,
    val state: BrowserBindingState,
    val tier: BrowserTier,
) {
    val packageName: String get() = browser.packageName
    val tone: SelfCheckTone get() = selfCheckTone(state, tier)
    val connected: Boolean get() = state is BrowserBindingState.Connected

    /** 只有能通过系统/浏览器设置修复的未连接项才展开三步引导。 */
    val needsGuide: Boolean
        get() = state is BrowserBindingState.SystemNotBound || state is BrowserBindingState.BrowserNotUsingSystem
}

/** 三色映射纯函数：不向用户暴露 Tier 数字。 */
internal fun selfCheckTone(state: BrowserBindingState, tier: BrowserTier): SelfCheckTone = when {
    state is BrowserBindingState.NotInstalled -> SelfCheckTone.GRAY
    // Tier 2 非可信浏览器能匹配，但每次都要用户手选
    tier == BrowserTier.UNTRUSTED -> SelfCheckTone.YELLOW
    state is BrowserBindingState.Connected -> SelfCheckTone.GREEN
    state is BrowserBindingState.CannotCheck -> SelfCheckTone.GRAY
    state is BrowserBindingState.BrowserNotUsingSystem -> SelfCheckTone.YELLOW
    state is BrowserBindingState.SystemNotBound -> SelfCheckTone.YELLOW
    else -> SelfCheckTone.GRAY
}

/** 组装自检卡数据：过滤未安装、取应用名、未连接的排最前。 */
internal fun buildSelfCheckItems(
    results: List<BrowserBindingResult>,
    tierOf: (String) -> BrowserTier,
    labelOf: (BrowserBindingResult) -> String = { it.label },
): List<SelfCheckItem> = results
    // resolveActivity(https) 在无默认浏览器时可能返回 ResolverActivity（包名 android），不是浏览器
    .filter { it.packageName != "android" }
    .filter { it.state !is BrowserBindingState.NotInstalled }
    .map { result ->
        SelfCheckItem(
            browser = result.browser,
            label = labelOf(result).ifBlank { result.label }.ifBlank { result.packageName },
            state = result.state,
            tier = tierOf(result.packageName),
        )
    }
    // sortedBy 是稳定排序，未连接项排最前后保持原发现顺序
    .sortedBy { if (it.connected) 1 else 0 }

/** 卡片汇总文案：只陈述配置状态，不对站点行为做承诺。 */
internal fun selfCheckSummary(items: List<SelfCheckItem>): String {
    if (items.isEmpty()) return ""
    val all = items.joinToString("、") { it.label }
    if (items.all { it.connected }) {
        return if (items.size == 1) "$all 已连接" else "$all 均已连接"
    }
    // 系统绑定问题优先说系统，避免把灰态的浏览器也误说成在用自带服务
    if (items.any { it.state is BrowserBindingState.SystemNotBound }) {
        return "系统自动填充服务还没绑定 PassVault"
    }
    val pending = items.filter { !it.connected && it.tone == SelfCheckTone.YELLOW }
    if (pending.isNotEmpty()) {
        return "${pending.joinToString("、") { it.label }} 还在用自己的自动填充"
    }
    return "部分浏览器暂时无法检测"
}

/** 单个浏览器的一行说明，全部使用非技术表达。 */
internal fun selfCheckItemSummary(item: SelfCheckItem): String = when {
    item.tier == BrowserTier.UNTRUSTED -> "可以匹配，但每次要你点一下选择 PassVault"
    item.state is BrowserBindingState.Connected -> "配置层已连接，可直接自动填充"
    item.state is BrowserBindingState.SystemNotBound -> "系统自动填充服务不是 PassVault，需要重新绑定"
    item.state is BrowserBindingState.BrowserNotUsingSystem -> "还在用自己的自动填充，需要改成其他服务"
    item.state is BrowserBindingState.CannotCheck ->
        if (item.browser.providerAuthority != null) "暂时无法检测，可能版本不支持"
        else "这个浏览器不支持自检，请直接打开网页试一次"
    else -> ""
}

/** 自检卡状态：每次重新检测都重跑判定并刷新整卡。 */
internal data class SelfCheckState(val items: List<SelfCheckItem> = emptyList()) {
    val allConnected: Boolean get() = items.isNotEmpty() && items.all { it.connected }
    val firstGuidePackage: String? get() = items.firstOrNull { it.needsGuide }?.packageName

    fun recheck(
        results: List<BrowserBindingResult>,
        tierOf: (String) -> BrowserTier,
        labelOf: (BrowserBindingResult) -> String = { it.label },
    ): SelfCheckState = copy(items = buildSelfCheckItems(results, tierOf, labelOf))
}
