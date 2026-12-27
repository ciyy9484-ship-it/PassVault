package com.passvault.app.autofill

/** 自检卡三色：绿=可直接自动填充，黄=需要用户操作/每次手选，灰=暂时用不了。 */
internal enum class SelfCheckTone { GREEN, YELLOW, GRAY }

/** 自检卡的一行数据（展示层模型，状态判定仍来自 BrowserBindingState）。 */
internal data class SelfCheckItem(
    val browser: BrowserAutofillBrowser,
    val label: String,
    val state: BrowserBindingState,
    val tier: BrowserTier,
    val trustState: BrowserTrustState = BrowserTrustState.NOT_TRUSTED,
) {
    val packageName: String get() = browser.packageName
    val tone: SelfCheckTone get() = selfCheckTone(state, tier, trustState)
    val connected: Boolean get() = state is BrowserBindingState.Connected
    val trustedByUser: Boolean get() = trustState == BrowserTrustState.TRUSTED
    val signatureMismatch: Boolean get() = trustState == BrowserTrustState.SIGNATURE_MISMATCH

    /** 只有能通过系统/浏览器设置修复的未连接项才展开三步引导。 */
    val needsGuide: Boolean
        get() = state is BrowserBindingState.SystemNotBound || state is BrowserBindingState.BrowserNotUsingSystem

    /**
     * 是否显示信任入口（「以后自动填充」）。设计 v4 C.1/C.4：
     * 只在系统已绑定 PassVault 的行显示；系统没绑定时先解决系统绑定。
     * 未信任的 Tier2 或签名不一致（需要重新确认）才给入口；已信任的行给「撤销信任」。
     */
    val canTrust: Boolean
        get() = !trustedByUser && state !is BrowserBindingState.SystemNotBound &&
            (signatureMismatch || tier == BrowserTier.UNTRUSTED)

    /** 已由用户信任（签名一致）时显示「撤销信任」；撤销无二次确认。 */
    val canRevokeTrust: Boolean
        get() = trustedByUser
}

/** 三色映射纯函数：不向用户暴露 Tier 数字。 */
internal fun selfCheckTone(
    state: BrowserBindingState,
    tier: BrowserTier,
    trustState: BrowserTrustState = BrowserTrustState.NOT_TRUSTED,
): SelfCheckTone = when {
    state is BrowserBindingState.NotInstalled -> SelfCheckTone.GRAY
    // 用户信任过但签名不一致：安全事件，必须让用户重新确认
    trustState == BrowserTrustState.SIGNATURE_MISMATCH -> SelfCheckTone.YELLOW
    // 用户显式信任（签名一致）：等同 Tier 1，可直接自动填充
    trustState == BrowserTrustState.TRUSTED -> SelfCheckTone.GREEN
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
    trustOf: (String) -> BrowserTrustState = { BrowserTrustState.NOT_TRUSTED },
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
            trustState = trustOf(result.packageName),
        )
    }
    // 稳定排序：需要重新确认的签名不一致排最前，其次未连接项，最后已连接
    .sortedWith(
        compareBy<SelfCheckItem> { if (it.signatureMismatch) 0 else 1 }
            .thenBy { if (it.connected) 1 else 0 },
    )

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

/** 主行状态文字（设计 v3/v4 状态矩阵，不向用户暴露 Tier 数字）。 */
internal fun selfCheckItemStatus(item: SelfCheckItem): String = when {
    item.signatureMismatch -> "需要重新确认"
    item.trustedByUser -> "可以自动填充"
    item.tier == BrowserTier.UNTRUSTED -> "能匹配，需手选"
    item.state is BrowserBindingState.Connected -> "可以自动填充"
    item.state is BrowserBindingState.SystemNotBound -> "未绑定到 PassVault"
    item.state is BrowserBindingState.BrowserNotUsingSystem -> "还没把网页交给我们"
    item.state is BrowserBindingState.CannotCheck -> "无法判断"
    else -> ""
}

/** 副行补充说明（与 summary 重复时由 UI 去重）。 */
internal fun selfCheckItemDetail(item: SelfCheckItem): String = when {
    item.signatureMismatch -> ""
    item.trustedByUser -> ""
    item.tier == BrowserTier.UNTRUSTED -> "这个浏览器无法确认安全，填充时需要你自己确认。"
    else -> ""
}

/** 单个浏览器的一行说明，全部使用非技术表达。 */
internal fun selfCheckItemSummary(item: SelfCheckItem): String = when {
    item.signatureMismatch -> "浏览器已更新或重装，为安全起见需要重新信任。"
    item.trustedByUser -> "已由你信任 · 可撤销"
    item.tier == BrowserTier.UNTRUSTED -> "能匹配，需手选"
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
        trustOf: (String) -> BrowserTrustState = { BrowserTrustState.NOT_TRUSTED },
    ): SelfCheckState = copy(items = buildSelfCheckItems(results, tierOf, labelOf, trustOf))
}

/** 自检卡空态（discoverHttpsBrowsers 为空时）的文案，纯常量便于单测。 */
internal const val SELF_CHECK_EMPTY_TITLE = "暂时没检测到可用的浏览器"
internal const val SELF_CHECK_EMPTY_DESC = "点右上角「重新检测」再试一次；如果一直为空，看看是不是刚装完系统还没完成初始化。"

/** 信任二次确认文案（设计 v4 C.3，逐字）。 */
internal const val TRUST_DIALOG_TITLE_FMT = "信任「%s」？"
internal const val TRUST_DIALOG_BODY = "该浏览器里的任何页面都可一键填充，只在你确认它可信时开启。"
internal const val TRUST_DIALOG_SIGNATURE = "信任后如果这个浏览器被卸载重装，会要求你重新确认（签名不一致自动失效）。"
internal const val TRUST_DIALOG_MORE = "会有什么变化"
internal val TRUST_DIALOG_CHANGES = listOf(
    "这个浏览器里打开任何网站，PassVault 都可能自动填入唯一匹配的账号密码，不再让你点。",
    "输入法候选栏会出现 PassVault 的填充卡片。",
    "撤销立刻生效，不需要重启浏览器或 PassVault。",
)
internal const val TRUST_ACTION = "以后自动填充"
internal const val TRUST_REVOKE = "撤销信任"
internal const val TRUST_REVOKED_TOAST = "已撤销，之后填充会需要你手动选择"
