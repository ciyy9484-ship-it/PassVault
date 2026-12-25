package com.passvault.app.autofill

import android.app.assist.AssistStructure
import android.os.Build
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId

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

    private val PASSWORD_KEYWORDS = listOf(
        "password", "passwd", "passcode", "pwd", "密码", "口令",
    )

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

    fun parse(structure: AssistStructure?): ParsedForm {
        if (structure == null) {
            return ParsedForm(null, null, emptyList(), emptyList(), emptyList(), null)
        }
        // 只信任 Activity 组件自身的包名，不用 node.idPackage 兜底（WebView 节点可伪造）
        val packageName = runCatching { structure.activityComponent?.packageName }.getOrNull()
            ?.takeIf { it.isNotBlank() }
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
            webDomain = effectiveWebDomain(packageName, webDomain),
            usernameIds = usernameIds.toList(),
            passwordIds = passwordIds.toList(),
            otpIds = otpIds.toList(),
            focusedId = focusedId,
        )
    }

    /** 纯 Kotlin 策略：只有完整包名命中浏览器白名单时才保留规范化后的 webDomain。 */
    internal fun effectiveWebDomain(packageName: String?, webDomain: String?): String? =
        if (AutofillMatcher.isBrowserPackage(packageName)) {
            AutofillMatcher.normalizeDomain(webDomain)
        } else {
            null
        }

    private fun traverse(
        node: AssistStructure.ViewNode,
        onDomain: (String) -> Unit,
        onFocused: (AutofillId) -> Unit,
        usernameIds: MutableSet<AutofillId>,
        passwordIds: MutableSet<AutofillId>,
        otpIds: MutableSet<AutofillId>,
    ) {
        val domain = node.webDomain
        if (!domain.isNullOrBlank()) {
            AutofillMatcher.normalizeDomain(domain)?.let(onDomain)
        }

        val id = node.autofillId
        val htmlTag = node.htmlInfo?.tag?.lowercase()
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
            val signals = buildList {
                node.idEntry?.let(this::add)
                node.hint?.let(this::add)
                node.contentDescription?.toString()?.let(this::add)
                htmlAttrs["name"]?.let(this::add)
                htmlAttrs["id"]?.let(this::add)
                htmlAttrs["placeholder"]?.let(this::add)
                htmlAttrs["aria-label"]?.let(this::add)
                htmlAttrs["autocomplete"]?.let(this::add)
            }
            val kind = classifyField(
                autofillHints = node.autofillHints?.toList().orEmpty(),
                htmlInputType = htmlAttrs["type"],
                htmlAutocomplete = htmlAttrs["autocomplete"],
                isPasswordInputType = isPasswordInputType,
                isEmailInputType = isEmailInputType,
                signals = signals,
            )
            when (kind) {
                AutofillFieldKind.OTP -> otpIds.add(id)
                AutofillFieldKind.PASSWORD -> passwordIds.add(id)
                AutofillFieldKind.USERNAME -> usernameIds.add(id)
                null -> Unit
            }
        }

        val childCount = node.childCount
        for (i in 0 until childCount) {
            node.getChildAt(i)?.let { child ->
                traverse(child, onDomain, onFocused, usernameIds, passwordIds, otpIds)
            }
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
        // 1. 显式 autofillHints 最可靠
        for (raw in autofillHints) {
            val h = raw.trim().lowercase().replace(" ", "")
            if (h.isEmpty()) continue
            if (h in OTP_HINTS) return AutofillFieldKind.OTP
            if (h in PASSWORD_HINTS || h.contains("password")) return AutofillFieldKind.PASSWORD
            if (h in USERNAME_HINTS || h == View.AUTOFILL_HINT_USERNAME || h == View.AUTOFILL_HINT_EMAIL_ADDRESS) {
                return AutofillFieldKind.USERNAME
            }
        }

        // 2. HTML autocomplete 属性
        val autoTokens = htmlAutocomplete?.lowercase()?.split(' ', '\t')?.filter { it.isNotBlank() }.orEmpty()
        for (token in autoTokens) {
            if (token in OTP_HINTS) return AutofillFieldKind.OTP
            if (token in PASSWORD_HINTS) return AutofillFieldKind.PASSWORD
            if (token in USERNAME_HINTS) return AutofillFieldKind.USERNAME
        }

        // 3. 系统 inputType / HTML type
        val htmlType = htmlInputType?.trim()?.lowercase()
        if (isPasswordInputType || htmlType == "password") return AutofillFieldKind.PASSWORD
        if (htmlType in setOf("search", "hidden", "submit", "button", "checkbox", "radio", "file")) return null

        val joined = signals.joinToString(" ").lowercase()
        val hasExclude = EXCLUDE_KEYWORDS.any { joined.contains(it) }

        // 4. 明确关键词判断（避免把搜索框等误判为用户名）
        if (OTP_KEYWORDS.any { joined.contains(it) }) return AutofillFieldKind.OTP
        if (PASSWORD_KEYWORDS.any { joined.contains(it) }) return AutofillFieldKind.PASSWORD
        if (isEmailInputType || htmlType == "email") return AutofillFieldKind.USERNAME
        if (!hasExclude && USERNAME_KEYWORDS.any { joined.contains(it) }) return AutofillFieldKind.USERNAME

        return null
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
