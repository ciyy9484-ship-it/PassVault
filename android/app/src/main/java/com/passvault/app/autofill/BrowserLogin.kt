package com.passvault.app.autofill

import com.passvault.app.data.History
import com.passvault.app.data.JsText
import com.passvault.app.data.UrlPolicy
import com.passvault.app.data.VaultItem
import com.passvault.app.data.sanitizeXmlText
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.nio.CharBuffer

/** 保存比推荐填充更严格：保留 www、子域及显式端口，不拿主域、标题或浏览器包名猜更新对象。 */
internal fun loginOrigin(raw: String?, scheme: String? = null, stored: Boolean = false): String? {
    // 与扩展 fields.js loginOrigin 同口径：JS trim 空白集（JsText，剥 BOM 不剥 U+001C–1F）+ 只拒绝 <0x20 / 0x7F 控制字符与反斜杠
    val text = raw?.let { JsText.trim(it) }?.takeIf { it.isNotEmpty() && it.length <= 4096 } ?: return null
    if (text.any { it.code < 0x20 || it.code == 0x7f || it == '\\' }) return null
    val protocol = scheme?.lowercase()?.takeIf { it.isNotEmpty() }
    val url = (if ("://" in text) text else "${protocol ?: "https"}://$text").toHttpUrlOrNull() ?: return null
    if (protocol != null && protocol != url.scheme) return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    if (!stored && (url.encodedPath != "/" || url.query != null || url.fragment != null)) return null
    val host = url.host.trimEnd('.')
    if (host.length !in 1..253 || ('.' !in host && host != "localhost")) return null
    if (host.split('.').any { part ->
            part.length !in 1..63 || part.startsWith('-') || part.endsWith('-') ||
                part.any { it !in 'a'..'z' && it !in '0'..'9' && it != '-' }
        }) return null
    val origin = url.newBuilder().host(host).encodedPath("/").query(null).fragment(null).build().toString().removeSuffix("/")
    return origin.takeIf { UrlPolicy.error(it) == null }
}

/** 保存登录账号归一化：等价扩展 service-worker.js decideLogin 的 sanitizeText(String(username)).trim()（共享向量 interop/login-account-cases.json） */
internal fun loginAccount(raw: CharSequence?): String = JsText.trim(sanitizeXmlText(raw?.toString().orEmpty()))

/** 浏览器包名 → 标签名；未知包名直接用包名，至少能看出是哪个应用保存的 */
internal fun browserTag(packageName: String?): String? {
    val pkg = packageName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return when (pkg) {
        "com.brave.browser", "com.brave.browser_beta", "com.brave.browser_nightly" -> "Brave"
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus" -> "Firefox"
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary" -> "Chrome"
        "com.microsoft.emmx" -> "Edge"
        "com.sec.android.app.sbrowser", "com.sec.android.app.sbrowser.beta" -> "Samsung Internet"
        "com.kiwibrowser.browser", "com.kiwi.browser" -> "Kiwi"
        "com.vivaldi.browser" -> "Vivaldi"
        "org.chromium.chrome" -> "Chromium"
        "com.opera.browser", "com.opera.browser.beta", "com.opera.mini.native" -> "Opera"
        "com.duckduckgo.mobile.android" -> "DuckDuckGo"
        "com.ecosia.android" -> "Ecosia"
        "com.qwant.liberty" -> "Qwant"
        "com.miui.browser", "com.mi.globalbrowser" -> "小米浏览器"
        "com.huawei.browser" -> "华为浏览器"
        "com.heytap.browser" -> "OPPO 浏览器"
        "com.tencent.mtt" -> "QQ 浏览器"
        "com.ucmobile", "com.UCMobile", "com.uc.browser.en" -> "UC 浏览器"
        "com.quark.browser" -> "夸克"
        "com.android.browser" -> "浏览器"
        else -> pkg
    }
}

internal enum class PasswordRole { PASSWORD, CURRENT, NEW, CONFIRM }

/** 只考虑一个表单的密码；新密码和确认框必须一致，绝不能拿旧密码兜底。 */
internal fun <T> selectPasswordFields(fields: Map<T, PasswordRole>): List<T> {
    val new = fields.filterValues { it == PasswordRole.NEW }.keys
    val confirm = fields.filterValues { it == PasswordRole.CONFIRM }.keys
    val current = fields.filterValues { it == PasswordRole.CURRENT }.keys
    val plain = fields.filterValues { it == PasswordRole.PASSWORD }.keys
    if (current.size > 1 || confirm.size > 1) return emptyList()
    val selected = when {
        new.isNotEmpty() -> new + confirm + plain
        current.isNotEmpty() && fields.size == 1 -> current
        current.isNotEmpty() -> return emptyList()
        plain.isNotEmpty() -> plain + confirm
        else -> return emptyList()
    }
    return if (selected.size in 1..2) selected.toList() else emptyList()
}

/** AutofillId 在单测里用普通字符串代替。没有唯一账号时，宁可让用户补填。 */
internal data class BrowserForm<T>(val origin: String, val username: T?, val passwords: List<T>) {
    fun read(value: (T) -> CharSequence?, browser: String? = null): BrowserLogin? =
        BrowserLogin.from(origin, username?.let(value), passwords.map(value), browser)
}

internal class BrowserFields<T> {
    private val accounts = linkedSetOf<T>()
    private val passwords = linkedMapOf<T, PasswordRole>()
    private var origin: String? = null
    private var invalid = false
    private var form: Any? = null

    fun site(domain: String, scheme: String?) {
        val next = loginOrigin(domain, scheme)
        if (next == null || (origin != null && origin != next)) invalid = true
        origin = next
    }

    fun add(id: T, role: PasswordRole?, group: Any) {
        if (form != null && form !== group) invalid = true
        form = group
        if (role == null) accounts.add(id) else passwords[id] = role
    }

    fun build(): BrowserForm<T>? {
        val site = origin ?: return null
        if (invalid || accounts.any { it in passwords }) return null
        val selected = selectPasswordFields(passwords)
        if (selected.isEmpty()) return null
        return BrowserForm(site, accounts.singleOrNull(), selected)
    }
}

internal data class BrowserSaveOptions(val create: Boolean, val update: Boolean) {
    val enabled: Boolean get() = create || update
}

internal sealed interface LoginDecision {
    data object Create : LoginDecision
    data class Update(val id: String, val version: Long, val title: String) : LoginDecision
    data object Unchanged : LoginDecision
    data object Ambiguous : LoginDecision
    data object MissingAccount : LoginDecision
    /** 账号是新的，但用户没开「网页登录后提示保存」 */
    data object CreateBlocked : LoginDecision
    /** 密码变了，但用户没开「密码变更时提示更新」 */
    data object UpdateBlocked : LoginDecision
    data object Disabled : LoginDecision
}

/** 只开了「更新」时，网站上没有已存条目就不必让系统弹保存提示；保险库锁定时无法判断，照常提供。 */
internal fun worthOffering(form: BrowserForm<*>, items: List<VaultItem>?, options: BrowserSaveOptions): Boolean =
    options.create || items == null || items.any {
        !it.deleted && it.type == "password" && loginOrigin(it.fields["url"], stored = true) == form.origin
    }

/** 只在用户接受系统保存提示后创建；不序列化、不参与日志，离开确认页即清除。 */
internal class BrowserLogin private constructor(
    val origin: String,
    val username: String,
    private val password: CharArray,
    val browser: String? = null,
) {
    companion object {
        fun from(
            origin: String, username: CharSequence?, passwords: List<CharSequence?>, browser: String? = null,
        ): BrowserLogin? {
            val first = passwords.firstOrNull() ?: return null
            // 密码与扩展 decideLogin 同口径：sanitizeText 剥非法控制字符后保存，剥完为空或纯空白（JS trim 空白集，含 NBSP/BOM）视为空密码
            val secret = sanitizeXmlText(first.toString())
            if (passwords.size > 2 || secret.length !in 1..4096 || JsText.isBlank(secret)) return null
            if (passwords.any { it == null || !first.contentEquals(it) }) return null
            val account = loginAccount(username)
            return BrowserLogin(
                origin, account.takeIf(::validAccount).orEmpty(), CharArray(secret.length) { secret[it] }, browser,
            )
        }

        /** 清洗后只剩长度上限（单端防御）：扩展不限制控制字符（sanitizeText 已剥 C0，C1/DEL/中间制表换行两端都保留） */
        private fun validAccount(text: String) = text.length in 1..320
    }

    fun clear() = password.fill('\u0000')

    fun decide(items: List<VaultItem>, account: String, options: BrowserSaveOptions): LoginDecision {
        if (!options.enabled || password.all { it == '\u0000' }) return LoginDecision.Disabled
        val name = loginAccount(account)
        if (!validAccount(name)) return LoginDecision.MissingAccount
        val matches = items.asSequence().filter {
            !it.deleted && it.type == "password" && JsText.trim(it.fields["username"].orEmpty()) == name &&
                loginOrigin(it.fields["url"], stored = true) == origin
        }.take(2).toList()
        if (matches.isEmpty()) return if (options.create) LoginDecision.Create else LoginDecision.CreateBlocked
        val item = matches.singleOrNull() ?: return LoginDecision.Ambiguous
        if (item.fields["password"].orEmpty().contentEquals(CharBuffer.wrap(password))) return LoginDecision.Unchanged
        if (!options.update) return LoginDecision.UpdateBlocked
        return LoginDecision.Update(item.id, item.updatedAt, item.title)
    }

    /** 提交时重算目标。确认期间发生删除、同步或关闭开关，都不能把更新降级成新增。 */
    fun prepare(
        items: List<VaultItem>, account: String, options: BrowserSaveOptions,
        confirmed: LoginDecision, newItem: () -> VaultItem,
    ): VaultItem? {
        if (confirmed != decide(items, account, options)) return null
        val item = when (confirmed) {
            LoginDecision.Create -> newItem().apply {
                title = origin.substringAfter("://")
                fields["url"] = origin
                fields["username"] = loginAccount(account)
                browser?.let { tags = listOf(it) }
            }
            is LoginDecision.Update -> {
                val old = items.singleOrNull { it.id == confirmed.id } ?: return null
                old.copy(fields = LinkedHashMap(old.fields)).apply {
                    val oldPassword = fields["password"]
                    if (History.shouldRecordPasswordChange(type, oldPassword, String(password))) {
                        History.record(fields, History.PASSWORD_ACTION, oldPassword)
                    }
                    if (browser != null && browser !in tags) tags = tags + browser
                }
            }
            else -> return null
        }
        item.fields["password"] = String(password)
        return item
    }
}
