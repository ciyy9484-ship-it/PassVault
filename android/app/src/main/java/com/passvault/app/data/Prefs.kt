package com.passvault.app.data

import android.content.Context
import android.util.Base64

/** SharedPreferences 封装。WebDAV 密码与生物识别 blob 用 Keystore 包裹后存储。 */
object Prefs {

    private const val NAME = "pv_prefs"
    private const val K_DAV_URL = "dav_url"
    private const val K_DAV_USER = "dav_user"
    private const val K_DAV_PASS = "dav_pass" // Keystore wrap 后的 Base64
    private const val K_DAV_DIR = "dav_dir"
    private const val K_AUTOSYNC = "autosync"
    private const val K_BIOMETRIC = "biometric"
    private const val K_BIO_BLOB = "bio_blob" // 主密码 Keystore wrap 后的 Base64
    private const val K_LOCK_MIN = "lock_min"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun davUrl(ctx: Context) = sp(ctx).getString(K_DAV_URL, "") ?: ""
    fun davUser(ctx: Context) = sp(ctx).getString(K_DAV_USER, "") ?: ""
    fun davDir(ctx: Context) = sp(ctx).getString(K_DAV_DIR, "passvault") ?: "passvault"
    fun autosync(ctx: Context) = sp(ctx).getBoolean(K_AUTOSYNC, true)
    fun biometric(ctx: Context) = sp(ctx).getBoolean(K_BIOMETRIC, false)
    fun bioBlob(ctx: Context): String? = sp(ctx).getString(K_BIO_BLOB, null)
    fun lockMin(ctx: Context) = sp(ctx).getInt(K_LOCK_MIN, 5)

    fun setDav(ctx: Context, url: String, user: String, pass: String, dir: String) {
        sp(ctx).edit()
            .putString(K_DAV_URL, url.trim())
            .putString(K_DAV_USER, user.trim())
            .putString(K_DAV_DIR, dir.trim().ifBlank { "passvault" })
            .apply()
        setDavPass(ctx, pass)
    }

    fun davPass(ctx: Context): String? {
        val b64 = sp(ctx).getString(K_DAV_PASS, null) ?: return null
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

    fun setAutosync(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(K_AUTOSYNC, v).apply()
    fun setBiometric(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(K_BIOMETRIC, v).apply()
    fun setBioBlob(ctx: Context, v: String?) {
        val edit = sp(ctx).edit()
        if (v == null) edit.remove(K_BIO_BLOB) else edit.putString(K_BIO_BLOB, v)
        edit.apply()
    }

    fun setLockMin(ctx: Context, v: Int) = sp(ctx).edit().putInt(K_LOCK_MIN, v).apply()

    fun wipe(ctx: Context) {
        sp(ctx).edit().clear().apply()
    }
}
