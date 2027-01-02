package com.passvault.app.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** SharedPreferences 封装。WebDAV 密码与生物识别 blob 用 Keystore 包裹后存储。 */
object Prefs {

    private const val NAME = "pv_prefs"
    private const val K_DAV_URL = "dav_url"
    private const val K_DAV_USER = "dav_user"
    private const val K_DAV_PASS = "dav_pass" // Keystore wrap 后的 Base64
    private const val K_DAV_DIR = "dav_dir"
    private const val K_AUTOSYNC = "autosync"
    private const val K_BLOCK_CAPTURE = "blockCapture"
    private const val K_BIOMETRIC = "biometric"
    private const val K_BIO_BLOB = "bio_blob" // 主密码 Keystore wrap 后的 Base64
    private const val K_LOCK_MIN = "lock_min"
    private const val K_UNLOCK_FAILS = "unlock_fails"
    private const val K_UNLOCK_UNTIL = "unlock_until"
    private const val K_ONLINE_ICONS = "online_icons"
    private const val K_THEME_COLOR = "theme_color"
    private const val K_THEME_MODE = "theme_mode"
    private const val K_APP_ICON = "app_icon"
    private const val K_PASSWORD_SORT = "password_sort"
    private const val K_TAG_ORDER = "tag_order"
    private const val K_CLIP_CLEAR_SEC = "clip_clear_sec"
    private const val K_CLIP_SENSITIVE = "clip_sensitive_tag"
    private const val K_CLIP_PENDING = "clip_pending_until" // 待清除的敏感剪贴板触发时刻（单调时钟毫秒）
    private const val K_SYNC_PASS = "sync_pass" // 同步库密码（加密 WebDAV 上的 KDBX），Keystore wrap 后 Base64
    private const val K_BW_SERVER = "bw_server"
    private const val K_BW_EMAIL = "bw_email"
    private const val K_BW_DEVICE = "bw_device"
    private const val K_BW_USERKEY = "bw_userkey" // Keystore wrap 后的 Base64
    private const val K_BW_REFRESH = "bw_refresh" // Keystore wrap 后的 Base64
    private const val K_AUTOFILL_ENABLED = "autofill_enabled"
    private const val K_AUTOFILL_INLINE = "autofill_inline"
    private const val K_BROWSER_SAVE = "browser_save"
    private const val K_BROWSER_UPDATE = "browser_update"
    private const val K_TRUSTED_BROWSERS = "autofill_trusted_browsers"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    // 旧配置/损坏/迁移残留可能让同一个 key 存成别的类型：SharedPreferences.getXxx 会抛 ClassCastException
    // （v1.17.94 真机复现：theme_color 为 int 时 App.init 启动闪退）。读取层统一捕获并回退默认值。
    private fun sStr(sp: SharedPreferences, key: String, def: String): String =
        try { sp.getString(key, def) ?: def } catch (_: ClassCastException) { def }

    private fun sStrOrNull(sp: SharedPreferences, key: String): String? =
        try { sp.getString(key, null) } catch (_: ClassCastException) { null }

    private fun sBool(sp: SharedPreferences, key: String, def: Boolean): Boolean =
        try { sp.getBoolean(key, def) } catch (_: ClassCastException) { def }

    private fun sInt(sp: SharedPreferences, key: String, def: Int): Int =
        try { sp.getInt(key, def) } catch (_: ClassCastException) { def }

    private fun sLong(sp: SharedPreferences, key: String, def: Long): Long =
        try { sp.getLong(key, def) } catch (_: ClassCastException) { def }

    fun davUrl(ctx: Context) = sStr(sp(ctx), K_DAV_URL, "")
    fun davUser(ctx: Context) = sStr(sp(ctx), K_DAV_USER, "")
    fun davDir(ctx: Context) = sStr(sp(ctx), K_DAV_DIR, "passvault")
    fun autosync(ctx: Context) = sBool(sp(ctx), K_AUTOSYNC, true)
    fun blockCapture(ctx: Context) = sBool(sp(ctx), K_BLOCK_CAPTURE, true)
    fun biometric(ctx: Context) = sBool(sp(ctx), K_BIOMETRIC, false)
    fun bioBlob(ctx: Context): String? = sStrOrNull(sp(ctx), K_BIO_BLOB)
    fun lockMin(ctx: Context) = sInt(sp(ctx), K_LOCK_MIN, 5)

    internal fun noteSort(ctx: Context): NoteSort =
        NoteSort.entries.firstOrNull { it.name == sStrOrNull(sp(ctx), "note_sort") } ?: NoteSort.Manual

    internal fun setNoteSort(ctx: Context, sort: NoteSort) =
        sp(ctx).edit().putString("note_sort", sort.name).apply()

    internal fun passwordSort(ctx: Context): PasswordSort =
        PasswordSort.entries.firstOrNull { it.name == sStrOrNull(sp(ctx), K_PASSWORD_SORT) } ?: PasswordSort.Title

    internal fun setPasswordSort(ctx: Context, sort: PasswordSort) =
        sp(ctx).edit().putString(K_PASSWORD_SORT, sort.name).apply()

    internal fun cleanTagOrder(order: List<String>): List<String> =
        order.map { JsText.trim(it) }.filter { !JsText.isBlank(it) }.distinct()

    /** 左侧标签栏的自定义顺序（标签名 JSON 数组）；没保存过或解析失败返回空 */
    fun tagOrder(ctx: Context): List<String> {
        val raw = sStrOrNull(sp(ctx), K_TAG_ORDER) ?: return emptyList()
        return runCatching { Json.decodeFromString(ListSerializer(String.serializer()), raw) }
            .getOrDefault(emptyList())
            .let { cleanTagOrder(it) }
    }

    fun setTagOrder(ctx: Context, order: List<String>) {
        val clean = cleanTagOrder(order)
        sp(ctx).edit().putString(K_TAG_ORDER, Json.encodeToString(ListSerializer(String.serializer()), clean)).apply()
    }

    /** 剪贴板里敏感内容的自动清除秒数（可选 15 / 30 / 45 / 90，默认 45） */
    fun clipClearSec(ctx: Context): Int =
        ClipClear.clearSec(sInt(sp(ctx), K_CLIP_CLEAR_SEC, ClipClear.DEFAULT_SEC))

    fun setClipClearSec(ctx: Context, sec: Int) =
        sp(ctx).edit().putInt(K_CLIP_CLEAR_SEC, ClipClear.clearSec(sec)).apply()

    /**
     * 复制敏感内容时是否给剪贴板打 EXTRA_IS_SENSITIVE 标记。默认关：
     * 带标记的内容在 Android 13+ 输入法（如 CJ 输入法）剪贴板面板里不会立即显示，用户反馈要等一会才出现。
     */
    fun clipSensitiveTag(ctx: Context): Boolean = clipSensitiveTagFrom(sp(ctx))

    fun setClipSensitiveTag(ctx: Context, on: Boolean) = setClipSensitiveTagTo(sp(ctx), on)

    internal fun clipSensitiveTagFrom(sp: SharedPreferences): Boolean = sBool(sp, K_CLIP_SENSITIVE, false)

    internal fun setClipSensitiveTagTo(sp: SharedPreferences, on: Boolean) =
        sp.edit().putBoolean(K_CLIP_SENSITIVE, on).apply()

    /** 待清除的敏感剪贴板触发时刻（SystemClock.elapsedRealtime 毫秒，0=无记录） */
    fun clipPendingUntil(ctx: Context): Long = sLong(sp(ctx), K_CLIP_PENDING, 0L)

    fun setClipPendingUntil(ctx: Context, v: Long) = sp(ctx).edit().putLong(K_CLIP_PENDING, v).apply()

    val CLIP_CLEAR_OPTIONS = listOf(15, 30, 45, 90)

    internal data class DavFields(val url: String, val user: String, val dir: String)

    internal fun davFields(url: String, user: String, dir: String): DavFields {
        val cleanDir = JsText.trim(dir)
        return DavFields(JsText.trim(url), JsText.trim(user), if (cleanDir.isEmpty()) "passvault" else cleanDir)
    }

    fun setDav(ctx: Context, url: String, user: String, pass: String, dir: String) {
        val f = davFields(url, user, dir)
        sp(ctx).edit()
            .putString(K_DAV_URL, f.url)
            .putString(K_DAV_USER, f.user)
            .putString(K_DAV_DIR, f.dir)
            .apply()
        setDavPass(ctx, pass)
    }

    /** 清除 WebDAV 连接配置与同步库密码（回到纯本地模式）；其它设置保持不变 */
    fun clearDav(ctx: Context) = clearDavFrom(sp(ctx))

    internal fun clearDavFrom(sp: SharedPreferences) {
        sp.edit()
            .remove(K_DAV_URL)
            .remove(K_DAV_USER)
            .remove(K_DAV_PASS)
            .remove(K_DAV_DIR)
            .remove(K_SYNC_PASS)
            .apply()
    }

    /** 是否保存过 WebDAV 密码（用于区分「未设置」和「解密失败」） */
    fun hasDavPass(ctx: Context): Boolean = sp(ctx).contains(K_DAV_PASS)

    fun davPass(ctx: Context): String? {
        val b64 = sStrOrNull(sp(ctx), K_DAV_PASS) ?: return null
        return try {
            String(KeystoreBox.unwrap(Base64.decode(b64, Base64.DEFAULT)), Charsets.UTF_8)
        } catch (e: Exception) {
            // Keystore 密钥失效（如恢复备份/清除凭据），无法解出旧密码
            null
        }
    }

    fun setDavPass(ctx: Context, pass: String) {
        val edit = sp(ctx).edit()
        if (pass.isBlank()) edit.remove(K_DAV_PASS)
        else edit.putString(
            K_DAV_PASS,
            Base64.encodeToString(KeystoreBox.wrap(pass.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        )
        edit.apply()
    }

    /** 同步库密码：所有设备共用，用来加解密 WebDAV 上的 KDBX；与本地主密码分开 */
    fun syncPass(ctx: Context): String? {
        val b64 = sStrOrNull(sp(ctx), K_SYNC_PASS) ?: return null
        return try {
            String(KeystoreBox.unwrap(Base64.decode(b64, Base64.DEFAULT)), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    /** 是否保存过同步库密码：只看键在不在，不做 Keystore 解密（设置页组合时会判断） */
    fun hasSyncPass(ctx: Context): Boolean = sp(ctx).contains(K_SYNC_PASS)

    fun setSyncPass(ctx: Context, pass: String) {
        val edit = sp(ctx).edit()
        if (pass.isBlank()) edit.remove(K_SYNC_PASS)
        else edit.putString(
            K_SYNC_PASS,
            Base64.encodeToString(KeystoreBox.wrap(pass.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        )
        edit.apply()
    }

    fun setAutosync(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(K_AUTOSYNC, v).apply()
    fun setBlockCapture(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(K_BLOCK_CAPTURE, v).apply()
    fun setBiometric(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(K_BIOMETRIC, v).apply()
    fun setBioBlob(ctx: Context, v: String?) {
        val edit = sp(ctx).edit()
        if (v == null) edit.remove(K_BIO_BLOB) else edit.putString(K_BIO_BLOB, v)
        edit.apply()
    }

    fun setLockMin(ctx: Context, v: Int) = sp(ctx).edit().putInt(K_LOCK_MIN, v).apply()

    /** 主密码失败计数与冷却截止时间（单调时钟毫秒），用于阻挡在线暴力尝试 */
    fun unlockFails(ctx: Context) = sInt(sp(ctx), K_UNLOCK_FAILS, 0)
    fun setUnlockFails(ctx: Context, v: Int) = sp(ctx).edit().putInt(K_UNLOCK_FAILS, v).apply()

    /**
     * 冷却截止时间（SystemClock.elapsedRealtime 毫秒）：不受系统墙钟前后调整影响。
     * 旧版存墙钟截止时间（~1.7e12，远大于单调时钟值）：读取时迁移为单调时钟（只接受剩余 ≤60s），其余丢弃。
     */
    fun unlockUntil(ctx: Context): Long {
        val raw = sLong(sp(ctx), K_UNLOCK_UNTIL, 0L)
        if (raw <= 0L) return 0L
        val monoNow = android.os.SystemClock.elapsedRealtime()
        if (raw > monoNow + UnlockCooldown.MAX_MS) {
            val migrated = UnlockCooldown.migrateLegacy(raw, System.currentTimeMillis(), monoNow)
            sp(ctx).edit().putLong(K_UNLOCK_UNTIL, migrated).apply()
            return migrated
        }
        return raw
    }

    fun setUnlockUntil(ctx: Context, v: Long) = sp(ctx).edit().putLong(K_UNLOCK_UNTIL, v).apply()

    /** 是否允许向第三方图标服务查询条目域名（默认关闭，避免泄露资产清单） */
    fun onlineIcons(ctx: Context) = sBool(sp(ctx), K_ONLINE_ICONS, false)
    fun setOnlineIcons(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(K_ONLINE_ICONS, v).apply()

    // ---------- 自动填充与输入法内联建议 ----------

    /** 是否响应系统自动填充请求（默认开启） */
    fun autofillEnabled(ctx: Context) = sBool(sp(ctx), K_AUTOFILL_ENABLED, true)
    fun setAutofillEnabled(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(K_AUTOFILL_ENABLED, v).apply()

    /** 是否向支持内联建议的输入法（Android 11+，如 CJIME）返回候选栏内联建议（默认开启） */
    fun autofillInline(ctx: Context) = sBool(sp(ctx), K_AUTOFILL_INLINE, true)
    fun setAutofillInline(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(K_AUTOFILL_INLINE, v).apply()

    // 网页保存需要单独授权，升级后不改变原有自动填充行为。
    fun browserSave(ctx: Context) = sBool(sp(ctx), K_BROWSER_SAVE, false)
    fun setBrowserSave(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(K_BROWSER_SAVE, v).apply()
    fun browserUpdate(ctx: Context) = sBool(sp(ctx), K_BROWSER_UPDATE, false)
    fun setBrowserUpdate(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(K_BROWSER_UPDATE, v).apply()

    /**
     * 用户显式信任的浏览器：包名 → 签名证书 SHA-256「集合」（小写 hex，无冒号）。
     * 键值都是完整字符串，不做 trim / 小写；集合当且仅当完全相等才算匹配（多签名不放过），
     * 是否仍一致由 BrowserTrust 负责（fail closed）。
     */
    fun trustedBrowsers(ctx: Context): Map<String, Set<String>> {
        val raw = sStrOrNull(sp(ctx), K_TRUSTED_BROWSERS) ?: return emptyMap()
        return runCatching {
            Json.decodeFromString(
                MapSerializer(String.serializer(), ListSerializer(String.serializer())),
                raw,
            ).mapValuesTo(LinkedHashMap()) { it.value.toSet() }
        }.getOrDefault(emptyMap())
    }

    fun setTrustedBrowsers(ctx: Context, map: Map<String, Set<String>>) {
        val encoded = map.mapValues { it.value.toList() }
        sp(ctx).edit().putString(
            K_TRUSTED_BROWSERS,
            Json.encodeToString(MapSerializer(String.serializer(), ListSerializer(String.serializer())), encoded),
        ).apply()
    }

    // ---------- 外观 ----------

    /** 颜色主题 id（取值见 ui.AppThemes）；空/未知时由 AppThemes.of 回退到默认主题 */
    fun themeColor(ctx: Context) = sStr(sp(ctx), K_THEME_COLOR, "")

    fun setThemeColor(ctx: Context, id: String) = sp(ctx).edit().putString(K_THEME_COLOR, id).apply()

    /** 深浅模式：system / light / dark（取值见 ui.ThemeMode） */
    fun themeMode(ctx: Context) = sStr(sp(ctx), K_THEME_MODE, "")

    fun setThemeMode(ctx: Context, mode: String) = sp(ctx).edit().putString(K_THEME_MODE, mode).apply()

    /** 应用图标 id（取值见 LauncherIcons）；空/未知时回退默认图标 */
    fun appIcon(ctx: Context) = sStr(sp(ctx), K_APP_ICON, "")

    fun setAppIcon(ctx: Context, id: String) = sp(ctx).edit().putString(K_APP_ICON, id).apply()

    // ---------- Bitwarden 会话 ----------
    // 只保存服务器/邮箱/设备号与经 Keystore 包裹的会话材料；主密码永不落盘。

    fun bwServer(ctx: Context) = sStr(sp(ctx), K_BW_SERVER, "")
    fun bwEmail(ctx: Context) = sStr(sp(ctx), K_BW_EMAIL, "")

    /** 设备号：首次读取时生成并持久化，用于 Bitwarden 识别同一设备 */
    fun bwDevice(ctx: Context): String {
        val existing = sStrOrNull(sp(ctx), K_BW_DEVICE)
        if (!existing.isNullOrBlank()) return existing
        val id = java.util.UUID.randomUUID().toString()
        sp(ctx).edit().putString(K_BW_DEVICE, id).apply()
        return id
    }

    fun setBwAccount(ctx: Context, server: String, email: String) {
        sp(ctx).edit()
            .putString(K_BW_SERVER, server.trim())
            .putString(K_BW_EMAIL, email.trim())
            .apply()
    }

    /** 用户密钥（64B：enc32+mac32），Keystore 包裹保存；保存后可免主密码重新拉取 */
    fun bwUserKey(ctx: Context): ByteArray? {
        val b64 = sStrOrNull(sp(ctx), K_BW_USERKEY) ?: return null
        return try {
            KeystoreBox.unwrap(Base64.decode(b64, Base64.DEFAULT))
        } catch (_: Exception) {
            null
        }
    }

    fun setBwUserKey(ctx: Context, key: ByteArray) {
        sp(ctx).edit().putString(
            K_BW_USERKEY,
            Base64.encodeToString(KeystoreBox.wrap(key), Base64.NO_WRAP),
        ).apply()
    }

    fun bwRefresh(ctx: Context): String? {
        val b64 = sStrOrNull(sp(ctx), K_BW_REFRESH) ?: return null
        return try {
            String(KeystoreBox.unwrap(Base64.decode(b64, Base64.DEFAULT)), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun setBwRefresh(ctx: Context, token: String) {
        sp(ctx).edit().putString(
            K_BW_REFRESH,
            Base64.encodeToString(KeystoreBox.wrap(token.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP),
        ).apply()
    }

    fun clearBw(ctx: Context) {
        sp(ctx).edit()
            .remove(K_BW_USERKEY)
            .remove(K_BW_REFRESH)
            .apply()
    }

    fun wipe(ctx: Context) {
        // 同步落盘：清空本机数据返回后即使进程立刻被杀，磁盘上的旧设置也不会复活
        sp(ctx).edit().clear().commit()
    }
}
