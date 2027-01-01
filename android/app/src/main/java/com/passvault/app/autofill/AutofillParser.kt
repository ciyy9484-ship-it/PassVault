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
) {
    val allFieldIds: Array<AutofillId>
        get() = (usernameIds + passwordIds + otpIds).distinct().toTypedArray()

    val hasFillableFields: Boolean
        get() = usernameIds.isNotEmpty() || passwordIds.isNotEmpty() || otpIds.isNotEmpty()

    val isOtpFocused: Boolean
        get() = focusedId != null && focusedId in otpIds && focusedId !in passwordIds && focusedId !in usernameIds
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

        val windowCount = structure.windowNodeCount
        for (i in 0 until windowCount) {
            val root = structure.getWindowNodeAt(i).rootViewNode ?: continue
            traverse(
                node = root,
                browserFields = browserFields,
                formGroup = root,
                inWebsite = false,
                onDomain = { domain -> if (webDomain.isNullOrBlank()) webDomain = domain },
                onFocused = { id -> focusedId = id },
                usernameIds = usernameIds,
                passwordIds = passwordIds,
                otpIds = otpIds,
            )
        }

        // 若一个输入框被误判为多个类别，按 OTP > PASSWORD > USERNAME 收敛
        passwordIds.removeAll(otpIds)
        usernameIds.removeAll(otpIds)
        usernameIds.removeAll(passwordIds)

        return ParsedForm(
            packageName = packageName,
            // 非白名单浏览器（含空/未知包名）传来的 webDomain 不可信，直接清空
            webDomain = effectiveWebDomain(packageName, webDomain, browserCheck),
            usernameIds = usernameIds.toList(),
            passwordIds = passwordIds.toList(),
            otpIds = otpIds.toList(),
            focusedId = focusedId,
            loginForm = browserFields?.build(),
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
        onDomain: (String) -> Unit,
        onFocused: (AutofillId) -> Unit,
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

        if (id != null && node.isFocused && isEditable) {
            onFocused(id)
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
                AutofillFieldKind.OTP -> otpIds.add(id)
                AutofillFieldKind.PASSWORD -> {
                    // 不把已存的登录密码填进注册、改密或确认框。
                    if (role == PasswordRole.PASSWORD || role == PasswordRole.CURRENT) passwordIds.add(id)
                }
                AutofillFieldKind.USERNAME -> usernameIds.add(id)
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

        val childCount = node.childCount
        for (i in 0 until childCount) {
            node.getChildAt(i)?.let { child ->
                traverse(child, browserFields, group, onWebPage, onDomain, onFocused, usernameIds, passwordIds, otpIds)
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
