package com.passvault.app.autofill

import android.app.assist.AssistStructure
import android.os.Build
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import com.passvault.app.data.JsText

/** 单个可填充字段的语义分类（纯 Kotlin，便于 JVM 单测） */
internal enum class AutofillFieldKind {
    USERNAME,
    PASSWORD,
    OTP,
}

/** 从 AssistStructure 提取的表单信息 */
internal data class ParsedForm(
    val packageName: String?,
    val webDomain: String?,
    val usernameIds: List<AutofillId>,
    val passwordIds: List<AutofillId>,
    val otpIds: List<AutofillId>,
    val focusedId: AutofillId?,
    val loginForm: BrowserForm<AutofillId>? = null,
    // 实际要填的字段：只取聚焦字段所在作用域（等价扩展 formScope + nearestField 配对）
    val fillUsernameIds: List<AutofillId> = usernameIds,
    val fillPasswordIds: List<AutofillId> = passwordIds,
    val fillOtpIds: List<AutofillId> = otpIds,
) {
    val allFieldIds: Array<AutofillId>
        get() = (usernameIds + passwordIds + otpIds).distinct().toTypedArray()

    val hasFillableFields: Boolean
        get() = usernameIds.isNotEmpty() || passwordIds.isNotEmpty() || otpIds.isNotEmpty()

    val isOtpFocused: Boolean
        get() = focusedId != null && focusedId in otpIds && focusedId !in passwordIds && focusedId !in usernameIds
}

/** 已分类字段（同一作用域内按文档顺序排列） */
internal data class FillField<T>(val id: T, val kind: AutofillFieldKind, val fillable: Boolean)

internal data class FillSelection<T>(
    val usernames: List<T>,
    val passwords: List<T>,
    val otps: List<T>,
)

/**
 * 聚焦字段配对：等价扩展 fields.js planFillFields / content.js nearestField（共享向量 interop/autofill-pairing-cases.json）。
 * 给定聚焦字段所在作用域内按文档顺序排列的字段与聚焦下标（未定位到聚焦字段传 -1），选出要填的账号 / 密码 / 验证码字段。
 * - 聚焦账号框：账号=自身，密码=其后最近的普通/当前密码框，否则之前最近的
 * - 聚焦密码框（可填）：密码=自身，账号=其前最近的账号框，否则之后最近的
 * - 聚焦验证码框：只填验证码自身；其他聚焦不填验证码（与扩展 fillTotp / fillFromItem 一致）
 */
internal object AutofillFieldPairing {
    fun <T> select(fields: List<FillField<T>>, activeIndex: Int): FillSelection<T> {
        if (fields.isEmpty()) return FillSelection(emptyList(), emptyList(), emptyList())
        val usernames = fields.indices.filter { fields[it].kind == AutofillFieldKind.USERNAME }
        val passwords = fields.indices.filter { fields[it].kind == AutofillFieldKind.PASSWORD && fields[it].fillable }
        val active = fields.getOrNull(activeIndex)
        if (active?.kind == AutofillFieldKind.OTP) {
            return FillSelection(emptyList(), emptyList(), listOf(active.id))
        }
        fun nearest(list: List<Int>, preferBefore: Boolean): Int {
            if (list.isEmpty()) return -1
            if (activeIndex !in fields.indices) return list.first()
            var before = -1
            var after = -1
            for (i in list) {
                if (i < activeIndex) before = i
                else if (i > activeIndex && after < 0) after = i
            }
            return if (preferBefore) (if (before >= 0) before else after) else (if (after >= 0) after else before)
        }
        val usernameIdx = if (active?.kind == AutofillFieldKind.USERNAME) activeIndex else nearest(usernames, true)
        val passwordIdx = if (active?.kind == AutofillFieldKind.PASSWORD && active.fillable) activeIndex else nearest(passwords, false)
        return FillSelection(
            usernames = if (usernameIdx >= 0) listOf(fields[usernameIdx].id) else emptyList(),
            passwords = if (passwordIdx >= 0) listOf(fields[passwordIdx].id) else emptyList(),
            otps = emptyList(),
        )
    }
}

/**
 * 等价扩展 content.js formScope(node)：给每个输入框求分组键。
 * 1) 最近的 <form> 祖先；2) 否则向上最多 6 层内最近的「后代输入框 >= 2」的祖先；3) 否则文档根（祖先链首节点）。
 * inputs 为每个输入框的祖先链（root..parent）；targets 为要解析分组的祖先链（默认同 inputs）。
 */
internal object FillScopeResolver {
    fun <N> resolve(
        inputs: List<List<N>>,
        isForm: (N) -> Boolean,
        targets: List<List<N>> = inputs,
    ): List<N?> {
        val counts = HashMap<N, Int>()
        for (chain in inputs) for (a in chain) counts[a] = (counts[a] ?: 0) + 1
        return targets.map { chain ->
            chain.asReversed().firstOrNull(isForm)
                ?: chain.takeLast(6).asReversed().firstOrNull { (counts[it] ?: 0) >= 2 }
                ?: chain.firstOrNull()
        }
    }
}

/** 解析 AssistStructure 中的用户名 / 密码 / 2FA 验证码输入框 */
internal object AutofillParser {

    private val PASSWORD_HINTS = setOf(
        "password",
        "newpassword",
        "new-password",
        "currentpassword",
        "current-password",
        "passwd",
        "pwd",
    )

    private val USERNAME_HINTS = setOf(
        "username",
        "newusername",
        "email",
        "emailaddress",
        "email-address",
        "phone",
        "phonenumber",
        "tel",
        "account",
        "login",
    )

    private val OTP_HINTS = setOf(
        "smsotpcode",
        "emailotpcode",
        "2faappotpcode",
        "one-time-code",
        "onetimecode",
        "otp",
        "totp",
        "2fa",
    )

    private val PASSWORD_CJK_KEYWORDS = listOf(
        "密码", "口令", "登录密码", "账户密码", "登录口令",
    )

    // 归一化后的英文 token 匹配：避免误伤 bypass / compass 这类包含 pass 的单词
    private val PASSWORD_TOKEN_REGEX =
        Regex("(^|[^a-z])(pass|passwd|password|passcode|pwd|secret)([^a-z]|$)")

    private val OTP_KEYWORDS = listOf(
        "one-time-code", "onetimecode", "totp", "otp", "2fa", "mfa",
        "验证码", "动态码", "动态口令", "二步验证", "两步验证", "校验码",
    )

    private val USERNAME_KEYWORDS = listOf(
        "username", "user_name", "user-name", "userid", "user_id",
        "email", "e-mail", "account", "login", "signin", "sign-in",
        "phone", "mobile", "tel",
        "用户名", "账号", "账户", "帐号", "邮箱", "电子邮箱", "手机号", "手机号码", "登录名",
    )

    private val EXCLUDE_KEYWORDS = listOf(
        "search", "query", "find", "filter", "comment", "message", "reply", "subject",
        "搜索", "查找", "筛选", "评论", "留言", "回复", "标题", "备注",
    )

    fun parse(
        structure: AssistStructure?,
        forBrowserSave: Boolean = false,
        isBrowserPackage: ((String?) -> Boolean)? = null,
    ): ParsedForm {
        if (structure == null) {
            return ParsedForm(null, null, emptyList(), emptyList(), emptyList(), null)
        }
        // 只信任 Activity 组件自身的包名，不用 node.idPackage 兜底（WebView 节点可伪造）
        val packageName = runCatching { structure.activityComponent?.packageName }.getOrNull()
            ?.takeIf { it.isNotBlank() }
        val browserCheck = isBrowserPackage ?: AutofillMatcher::isBrowserPackage
        val browserFields = if (forBrowserSave && browserCheck(packageName)) {
            BrowserFields<AutofillId>()
        } else null
        var webDomain: String? = null
        val usernameIds = LinkedHashSet<AutofillId>()
        val passwordIds = LinkedHashSet<AutofillId>()
        val otpIds = LinkedHashSet<AutofillId>()
        var focusedId: AutofillId? = null
        val inputChains = mutableListOf<List<AssistStructure.ViewNode>>()
        val rawFields = mutableListOf<RawField>()
        var focusedChain: List<AssistStructure.ViewNode>? = null

        val windowCount = structure.windowNodeCount
        for (i in 0 until windowCount) {
            val root = structure.getWindowNodeAt(i).rootViewNode ?: continue
            traverse(
                node = root,
                browserFields = browserFields,
                formGroup = root,
                inWebsite = false,
                ancestors = emptyList(),
                inputChains = inputChains,
                rawFields = rawFields,
                onDomain = { domain -> if (webDomain.isNullOrBlank()) webDomain = domain },
                onFocused = { id, chain ->
                    focusedId = id
                    focusedChain = chain
                },
                usernameIds = usernameIds,
                passwordIds = passwordIds,
                otpIds = otpIds,
            )
        }

        // 若一个输入框被误判为多个类别，按 OTP > PASSWORD > USERNAME 收敛
        passwordIds.removeAll(otpIds)
        usernameIds.removeAll(otpIds)
        usernameIds.removeAll(passwordIds)

        // 只填聚焦字段所在分组里配对的那组字段（等价扩展 formScope + nearestField）：
        // 同页多组登录表单（无 <form> 的 SPA 常见）不再把凭据填进另一组
        val targetChains = rawFields.map { it.chain } + listOfNotNull(focusedChain)
        val resolvedGroups = FillScopeResolver.resolve(
            inputs = inputChains,
            isForm = { it.htmlInfo?.tag?.lowercase() == "form" },
            targets = targetChains,
        )
        val fieldGroups = resolvedGroups.take(rawFields.size)
        val focusedGroup = resolvedGroups.getOrNull(rawFields.size)
        val scopedIndices = if (focusedChain == null) rawFields.indices.toList()
        else rawFields.indices.filter { fieldGroups[it] === focusedGroup }
        val scoped = LinkedHashMap<AutofillId, RawField>()
        for (i in scopedIndices) {
            val f = rawFields[i]
            val prev = scoped[f.id]
            if (prev == null || kindPriority(f.kind) > kindPriority(prev.kind)) scoped[f.id] = f
        }
        val fillFields = scoped.values.map { FillField(it.id, it.kind, it.fillable) }
        val activeIndex = if (focusedId == null) -1 else fillFields.indexOfFirst { it.id == focusedId }
        val selection = AutofillFieldPairing.select(fillFields, activeIndex)

        return ParsedForm(
            packageName = packageName,
            // 非白名单浏览器（含空/未知包名）传来的 webDomain 不可信，直接清空
            webDomain = effectiveWebDomain(packageName, webDomain, browserCheck),
            usernameIds = usernameIds.toList(),
            passwordIds = passwordIds.toList(),
            otpIds = otpIds.toList(),
            focusedId = focusedId,
            loginForm = browserFields?.build(),
            fillUsernameIds = selection.usernames,
            fillPasswordIds = selection.passwords,
            fillOtpIds = selection.otps,
        )
    }

    /** 纯 Kotlin 策略：任何应用（浏览器或普通 App）的 webDomain 都规范化后参与匹配。 */
    internal fun effectiveWebDomain(
        @Suppress("UNUSED_PARAMETER") packageName: String?,
        webDomain: String?,
        @Suppress("UNUSED_PARAMETER") isBrowserPackage: (String?) -> Boolean = AutofillMatcher::isBrowserPackage,
    ): String? = AutofillMatcher.normalizeDomain(webDomain)

    private fun traverse(
        node: AssistStructure.ViewNode,
        browserFields: BrowserFields<AutofillId>?,
        formGroup: AssistStructure.ViewNode,
        inWebsite: Boolean,
        ancestors: List<AssistStructure.ViewNode>,
        inputChains: MutableList<List<AssistStructure.ViewNode>>,
        rawFields: MutableList<RawField>,
        onDomain: (String) -> Unit,
        onFocused: (AutofillId, List<AssistStructure.ViewNode>) -> Unit,
        usernameIds: MutableSet<AutofillId>,
        passwordIds: MutableSet<AutofillId>,
        otpIds: MutableSet<AutofillId>,
    ) {
        val domain = node.webDomain
        if (!domain.isNullOrBlank()) {
            AutofillMatcher.normalizeDomain(domain)?.let(onDomain)
            browserFields?.site(domain, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) node.webScheme else null)
        }

        val id = node.autofillId
        val htmlTag = node.htmlInfo?.tag?.lowercase()
        val group = if (htmlTag == "form") node else formGroup
        val onWebPage = inWebsite || !domain.isNullOrBlank()
        val htmlAttrs = mutableMapOf<String, String>()
        node.htmlInfo?.attributes?.forEach { pair ->
            if (!pair.first.isNullOrBlank() && pair.second != null) {
                htmlAttrs[pair.first.lowercase()] = pair.second
            }
        }

        val isEditable = node.autofillType == View.AUTOFILL_TYPE_TEXT ||
            htmlTag == "input" ||
            node.inputType != 0
        // 计数口径对齐扩展 querySelectorAll('input')：网页只数 <input>，原生应用数可编辑输入框
        val isInputNode = if (htmlTag != null) htmlTag == "input" else isEditable
        if (isInputNode) inputChains.add(ancestors)

        if (id != null && node.isFocused && isEditable) {
            onFocused(id, ancestors)
        }

        if (id != null && isEditable && node.visibility == View.VISIBLE) {
            val isPasswordInputType = isPasswordVariation(node.inputType)
            val isEmailInputType = isEmailVariation(node.inputType)
            // 网页语义信号不含 idEntry（Android 资源名里带包名，不能拿来判断新 / 旧密码）
            val semantic = buildList {
                node.hint?.let(this::add)
                node.contentDescription?.toString()?.let(this::add)
                htmlAttrs["name"]?.let(this::add)
                htmlAttrs["id"]?.let(this::add)
                htmlAttrs["placeholder"]?.let(this::add)
                htmlAttrs["aria-label"]?.let(this::add)
                htmlAttrs["autocomplete"]?.let(this::add)
            }
            val signals = buildList {
                node.idEntry?.let(this::add)
                addAll(semantic)
            }
            val hints = node.autofillHints?.toList().orEmpty()
            val kind = classifyField(
                autofillHints = hints,
                htmlInputType = htmlAttrs["type"],
                htmlAutocomplete = htmlAttrs["autocomplete"],
                isPasswordInputType = isPasswordInputType,
                isEmailInputType = isEmailInputType,
                signals = signals,
            )
            val role = passwordRole(hints + semantic)
            when (kind) {
                AutofillFieldKind.OTP -> {
                    otpIds.add(id)
                    rawFields.add(RawField(id, kind, true, ancestors))
                }
                AutofillFieldKind.PASSWORD -> {
                    // 不把已存的登录密码填进注册、改密或确认框。
                    val fillable = role == PasswordRole.PASSWORD || role == PasswordRole.CURRENT
                    if (fillable) passwordIds.add(id)
                    rawFields.add(RawField(id, kind, fillable, ancestors))
                }
                AutofillFieldKind.USERNAME -> {
                    usernameIds.add(id)
                    rawFields.add(RawField(id, kind, true, ancestors))
                }
                null -> Unit
            }
            if (browserFields != null && onWebPage && htmlAttrs["type"]?.lowercase() != "hidden") {
                if (kind == AutofillFieldKind.USERNAME) browserFields.add(id, null, group)
                if (kind == AutofillFieldKind.PASSWORD && (isPasswordInputType ||
                        htmlAttrs["type"].equals("password", true) || role != PasswordRole.PASSWORD ||
                        hints.any { it.lowercase() in PASSWORD_HINTS })) {
                    browserFields.add(id, role, group)
                }
            }
        }

        val childAncestors = ancestors + node
        val childCount = node.childCount
        for (i in 0 until childCount) {
            node.getChildAt(i)?.let { child ->
                traverse(
                    child,
                    browserFields,
                    group,
                    onWebPage,
                    childAncestors,
                    inputChains,
                    rawFields,
                    onDomain,
                    onFocused,
                    usernameIds,
                    passwordIds,
                    otpIds,
                )
            }
        }
    }

    internal fun passwordRole(signals: List<String>): PasswordRole {
        val text = signals.joinToString(" ").lowercase().replace("-", "").replace("_", "").replace(" ", "")
        return when {
            "confirm" in text || "repeat" in text || "retype" in text || "reenter" in text || "again" in text ||
                "password2" in text || "确认" in text || "再次输入" in text || "重复" in text || "再输入" in text ->
                PasswordRole.CONFIRM
            "newpassword" in text || "newpwd" in text || "新密码" in text -> PasswordRole.NEW
            "currentpassword" in text || "oldpassword" in text || "旧密码" in text || "原密码" in text -> PasswordRole.CURRENT
            else -> PasswordRole.PASSWORD
        }
    }

    internal fun classifyField(
        autofillHints: List<String>,
        htmlInputType: String? = null,
        htmlAutocomplete: String? = null,
        isPasswordInputType: Boolean = false,
        isEmailInputType: Boolean = false,
        signals: List<String> = emptyList(),
    ): AutofillFieldKind? {
        // 有些网站把一次性验证码和安全码也设成 password，必须在密码类型判断前排除。
        val rawSignals = signals.joinToString(" ")
        val joined = rawSignals.lowercase()
        val declared = (autofillHints.joinToString(" ") + " " + htmlAutocomplete.orEmpty()).lowercase()
        // 归一化：小写后去掉 JS 空白（JsText.JS_WS，等价扩展 fields.js 的 /\s\-_/）/连字符/下划线，兼容「密 码」「Pass word」等写法
        val compactSignals = joined.replace(Regex("[${JsText.JS_WS}\\-_]+"), "")
        // 英文按驼峰/分隔符切成 token，兼容 userPwd / loginPwd，同时不误伤 bypass、compass
        val tokenizedSignals = JsText.trim(
            rawSignals
                .replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
                .lowercase()
                .replace('-', ' ')
                .replace('_', ' ')
                .replace(Regex("[${JsText.JS_WS}]+"), " "),
        )
        // OTP 关键词同样按归一化后的串匹配：one_time_code / one time code / sms_code 都要认出来
        val compactDeclared = declared.replace(Regex("[${JsText.JS_WS}\\-_]+"), "")
        if (OTP_KEYWORDS.any { it.replace("-", "") in compactSignals || it.replace("-", "") in compactDeclared } ||
            "smscode" in compactSignals) {
            return AutofillFieldKind.OTP
        }
        if (listOf("cc-csc", "cc-number", "cvv", "cvc", "creditcard").any {
                it in joined || it in declared
            } || listOf("安全码", "支付密码").any {
                it in compactSignals || it in declared
            }) return null
        // 1. 显式 autofillHints 最可靠
        for (raw in autofillHints) {
            val h = JsText.trim(raw).lowercase().replace(" ", "")
            if (h.isEmpty()) continue
            if (h in OTP_HINTS) return AutofillFieldKind.OTP
            if (h in PASSWORD_HINTS || h.contains("password")) return AutofillFieldKind.PASSWORD
            if (h in USERNAME_HINTS || h == View.AUTOFILL_HINT_USERNAME || h == View.AUTOFILL_HINT_EMAIL_ADDRESS) {
                return AutofillFieldKind.USERNAME
            }
        }

        // 2. HTML autocomplete 属性
        val autoTokens = htmlAutocomplete?.lowercase()?.split(Regex("[${JsText.JS_WS}]+"))?.filter { it.isNotEmpty() }.orEmpty()
        for (token in autoTokens) {
            if (token in OTP_HINTS) return AutofillFieldKind.OTP
            if (token in PASSWORD_HINTS) return AutofillFieldKind.PASSWORD
            if (token in USERNAME_HINTS) return AutofillFieldKind.USERNAME
        }

        // 3. 系统 inputType / HTML type
        val htmlType = htmlInputType?.let { JsText.trim(it).lowercase() }
        if (isPasswordInputType || htmlType == "password") return AutofillFieldKind.PASSWORD
        if (htmlType in setOf("search", "hidden", "submit", "button", "checkbox", "radio", "file")) return null

        val hasExclude = EXCLUDE_KEYWORDS.any { matchesKeyword(tokenizedSignals, joined, it) }

        // 4. 明确关键词判断（避免把搜索框等误判为用户名）
        if (PASSWORD_CJK_KEYWORDS.any { it in compactSignals } ||
            PASSWORD_TOKEN_REGEX.containsMatchIn(tokenizedSignals)
        ) return AutofillFieldKind.PASSWORD
        if (isEmailInputType || htmlType == "email") return AutofillFieldKind.USERNAME
        if (!hasExclude && USERNAME_KEYWORDS.any { matchesKeyword(tokenizedSignals, joined, it) }) {
            return AutofillFieldKind.USERNAME
        }

        return null
    }

    /**
     * 关键词匹配：中文按原串包含；英文按 token 边界匹配，
     * 避免 hotel 命中 tel、automobile 命中 mobile、research 命中 search。
     * 允许 token 以关键词开头（emailaddress 命中 email、mobilenumber 命中 mobile）。
     */
    private fun matchesKeyword(tokenized: String, joined: String, keyword: String): Boolean {
        if (keyword.any { it.code > 127 }) return joined.contains(keyword)
        val kw = keyword.replace('_', ' ').replace('-', ' ')
        if (" $kw " in " $tokenized ") return true
        return tokenized.split(' ').any { it.startsWith(kw) && it.length > kw.length }
    }

    private fun isPasswordVariation(inputType: Int): Boolean {
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (cls) {
            InputType.TYPE_CLASS_TEXT ->
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            InputType.TYPE_CLASS_NUMBER ->
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    private fun isEmailVariation(inputType: Int): Boolean {
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return cls == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
            )
    }

    @Suppress("unused")
    private fun apiSafeHintNote(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
}

private data class RawField(
    val id: AutofillId,
    val kind: AutofillFieldKind,
    val fillable: Boolean,
    val chain: List<AssistStructure.ViewNode>,
)

private fun kindPriority(kind: AutofillFieldKind): Int = when (kind) {
    AutofillFieldKind.OTP -> 3
    AutofillFieldKind.PASSWORD -> 2
    AutofillFieldKind.USERNAME -> 1
}
