package com.passvault.app.data

import android.content.ContextWrapper
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 旧配置/损坏/迁移残留的 SharedPreferences 类型不匹配（如 theme_color 存成 int）：
 * v1.17.94 真机 16384 复现 App.init → Prefs.themeColor getString 抛 ClassCastException 启动闪退；
 * 读取层统一回退默认值（sStr/sBool/sInt/sLong/sStrOrNull）。
 */
class PrefsTypeSafeTest {

    private class FakePrefs(val values: MutableMap<String, Any?>) : SharedPreferences {
        private val editor = object : SharedPreferences.Editor {
            override fun putString(key: String?, value: String?) = apply { values[key ?: ""] = value }
            override fun putStringSet(key: String?, value: MutableSet<String>?) = apply { values[key ?: ""] = value }
            override fun putInt(key: String?, value: Int) = apply { values[key ?: ""] = value }
            override fun putLong(key: String?, value: Long) = apply { values[key ?: ""] = value }
            override fun putFloat(key: String?, value: Float) = apply { values[key ?: ""] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { values[key ?: ""] = value }
            override fun remove(key: String?) = apply { values.remove(key ?: "") }
            override fun clear() = apply { values.clear() }
            override fun commit(): Boolean = true
            override fun apply() {}
        }

        override fun getAll(): MutableMap<String, *> = HashMap(values)
        override fun getString(key: String?, defValue: String?): String? =
            if (!values.containsKey(key ?: "")) defValue else values[key ?: ""] as String
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            if (!values.containsKey(key ?: "")) defValues else @Suppress("UNCHECKED_CAST") (values[key ?: ""] as MutableSet<String>)
        override fun getInt(key: String?, defValue: Int): Int =
            if (!values.containsKey(key ?: "")) defValue else values[key ?: ""] as Int
        override fun getLong(key: String?, defValue: Long): Long =
            if (!values.containsKey(key ?: "")) defValue else values[key ?: ""] as Long
        override fun getFloat(key: String?, defValue: Float): Float =
            if (!values.containsKey(key ?: "")) defValue else values[key ?: ""] as Float
        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            if (!values.containsKey(key ?: "")) defValue else values[key ?: ""] as Boolean
        override fun contains(key: String?): Boolean = values.containsKey(key ?: "")
        override fun edit(): SharedPreferences.Editor = editor
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    private class FakeCtx(private val prefs: SharedPreferences) : ContextWrapper(null) {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
    }

    @Test
    fun `mismatched pref types fall back to defaults instead of crashing`() {
        val ctx = FakeCtx(FakePrefs(mutableMapOf(
            "theme_color" to 123,
            "theme_mode" to 456,
            "app_icon" to 789,
            "dav_url" to 1,
            "dav_user" to 2,
            "dav_dir" to 3,
            "autosync" to "oops",
            "blockCapture" to "oops",
            "biometric" to 1,
            "bio_blob" to 1,
            "lock_min" to "5",
            "note_sort" to 1,
            "password_sort" to 1,
            "tag_order" to 1,
            "clip_clear_sec" to "45",
            "clip_sensitive_tag" to "no",
            "clip_pending_until" to "0",
            "dav_pass" to 1,
            "sync_pass" to 1,
            "unlock_fails" to "0",
            "unlock_until" to "0",
            "online_icons" to "no",
            "autofill_enabled" to "yes",
            "autofill_inline" to "yes",
            "browser_save" to "no",
            "browser_update" to "no",
            "autofill_trusted_browsers" to 1,
            "bw_server" to 1,
            "bw_email" to 1,
            "bw_device" to 1,
            "bw_userkey" to 1,
            "bw_refresh" to 1,
        )))
        assertEquals("", Prefs.themeColor(ctx))
        assertEquals("", Prefs.themeMode(ctx))
        assertEquals("", Prefs.appIcon(ctx))
        assertEquals("", Prefs.davUrl(ctx))
        assertEquals("", Prefs.davUser(ctx))
        assertEquals("passvault", Prefs.davDir(ctx))
        assertEquals(true, Prefs.autosync(ctx))
        assertEquals(true, Prefs.blockCapture(ctx))
        assertEquals(false, Prefs.biometric(ctx))
        assertNull(Prefs.bioBlob(ctx))
        assertEquals(5, Prefs.lockMin(ctx))
        assertEquals(NoteSort.Manual, Prefs.noteSort(ctx))
        assertEquals(PasswordSort.Title, Prefs.passwordSort(ctx))
        assertEquals(emptyList<String>(), Prefs.tagOrder(ctx))
        assertEquals(45, Prefs.clipClearSec(ctx))
        assertEquals(false, Prefs.clipSensitiveTag(ctx))
        assertEquals(0L, Prefs.clipPendingUntil(ctx))
        assertNull(Prefs.davPass(ctx))
        assertNull(Prefs.syncPass(ctx))
        assertEquals(0, Prefs.unlockFails(ctx))
        assertEquals(0L, Prefs.unlockUntil(ctx))
        assertEquals(false, Prefs.onlineIcons(ctx))
        assertEquals(true, Prefs.autofillEnabled(ctx))
        assertEquals(true, Prefs.autofillInline(ctx))
        assertEquals(false, Prefs.browserSave(ctx))
        assertEquals(false, Prefs.browserUpdate(ctx))
        assertEquals(emptyMap<String, Set<String>>(), Prefs.trustedBrowsers(ctx))
        assertEquals("", Prefs.bwServer(ctx))
        assertEquals("", Prefs.bwEmail(ctx))
        assertNull(Prefs.bwUserKey(ctx))
        assertNull(Prefs.bwRefresh(ctx))
        assertTrue(Prefs.bwDevice(ctx).isNotBlank())
    }

    @Test
    fun `valid pref values still read normally`() {
        val ctx = FakeCtx(FakePrefs(mutableMapOf(
            "theme_color" to "blue",
            "theme_mode" to "dark",
            "app_icon" to "icon2",
            "dav_url" to "https://dav.example.com",
            "dav_user" to "u",
            "dav_dir" to "dir1",
            "autosync" to false,
            "blockCapture" to false,
            "biometric" to true,
            "bio_blob" to "blob",
            "lock_min" to 15,
            "note_sort" to "Updated",
            "password_sort" to "Updated",
            "tag_order" to "[\"a\",\"b\"]",
            "clip_clear_sec" to 30,
            "clip_sensitive_tag" to true,
            "clip_pending_until" to 99L,
            "unlock_fails" to 2,
            "unlock_until" to 0L,
            "online_icons" to true,
            "autofill_enabled" to false,
            "autofill_inline" to false,
            "browser_save" to true,
            "browser_update" to true,
            "autofill_trusted_browsers" to "{\"com.browser\":[\"abc\"]}",
            "bw_server" to "https://bw.example.com",
            "bw_email" to "e@x.com",
            "bw_device" to "dev1",
        )))
        assertEquals("blue", Prefs.themeColor(ctx))
        assertEquals("dark", Prefs.themeMode(ctx))
        assertEquals("icon2", Prefs.appIcon(ctx))
        assertEquals("https://dav.example.com", Prefs.davUrl(ctx))
        assertEquals("u", Prefs.davUser(ctx))
        assertEquals("dir1", Prefs.davDir(ctx))
        assertEquals(false, Prefs.autosync(ctx))
        assertEquals(false, Prefs.blockCapture(ctx))
        assertEquals(true, Prefs.biometric(ctx))
        assertEquals("blob", Prefs.bioBlob(ctx))
        assertEquals(15, Prefs.lockMin(ctx))
        assertEquals(NoteSort.Updated, Prefs.noteSort(ctx))
        assertEquals(PasswordSort.Updated, Prefs.passwordSort(ctx))
        assertEquals(listOf("a", "b"), Prefs.tagOrder(ctx))
        assertEquals(30, Prefs.clipClearSec(ctx))
        assertEquals(true, Prefs.clipSensitiveTag(ctx))
        assertEquals(99L, Prefs.clipPendingUntil(ctx))
        assertEquals(2, Prefs.unlockFails(ctx))
        assertEquals(0L, Prefs.unlockUntil(ctx))
        assertEquals(true, Prefs.onlineIcons(ctx))
        assertEquals(false, Prefs.autofillEnabled(ctx))
        assertEquals(false, Prefs.autofillInline(ctx))
        assertEquals(true, Prefs.browserSave(ctx))
        assertEquals(true, Prefs.browserUpdate(ctx))
        assertEquals(mapOf("com.browser" to setOf("abc")), Prefs.trustedBrowsers(ctx))
        assertEquals("https://bw.example.com", Prefs.bwServer(ctx))
        assertEquals("e@x.com", Prefs.bwEmail(ctx))
        assertEquals("dev1", Prefs.bwDevice(ctx))
    }
}
