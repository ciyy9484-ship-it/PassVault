package com.passvault.app.data

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prefs.clearDavFrom：清除 WebDAV 配置（地址/账号/密码/目录/同步库密码），其它设置保持不变 */
class DavClearTest {

    private class FakeSp(initial: Map<String, Any?> = emptyMap()) : SharedPreferences {
        val data = HashMap<String, Any?>(initial)
        override fun getAll(): MutableMap<String, *> = HashMap(data)
        override fun getString(key: String, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = HashMap<String, Any?>()
            private val removed = HashSet<String>()
            private var cleared = false
            override fun putString(key: String, value: String?): SharedPreferences.Editor {
                pending[key] = value
                return this
            }
            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor =
                putString(key, values?.toString())
            override fun putInt(key: String, value: Int): SharedPreferences.Editor {
                pending[key] = value
                return this
            }
            override fun putLong(key: String, value: Long): SharedPreferences.Editor {
                pending[key] = value
                return this
            }
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor {
                pending[key] = value
                return this
            }
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor {
                pending[key] = value
                return this
            }
            override fun remove(key: String): SharedPreferences.Editor {
                pending.remove(key)
                removed.add(key)
                return this
            }
            override fun clear(): SharedPreferences.Editor {
                cleared = true
                pending.clear()
                removed.clear()
                return this
            }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (cleared) data.clear()
                for (k in removed) data.remove(k)
                for ((k, v) in pending) if (v == null) data.remove(k) else data[k] = v
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    @Test
    fun `clearDavFrom removes webdav keys and keeps other settings`() {
        val sp = FakeSp(
            mapOf(
                "dav_url" to "https://dav.example.com/dav/",
                "dav_user" to "alice",
                "dav_pass" to "wrapped-dav-pass",
                "dav_dir" to "passvault",
                "sync_pass" to "wrapped-sync-pass",
                "autosync" to true,
                "lock_min" to 5,
                "clip_clear_sec" to 45,
            )
        )
        Prefs.clearDavFrom(sp)
        assertFalse("dav_url 已清除", sp.contains("dav_url"))
        assertFalse("dav_user 已清除", sp.contains("dav_user"))
        assertFalse("dav_pass 已清除", sp.contains("dav_pass"))
        assertFalse("dav_dir 已清除", sp.contains("dav_dir"))
        assertFalse("sync_pass 已清除", sp.contains("sync_pass"))
        assertTrue("自动同步开关保留", sp.getBoolean("autosync", false))
        assertEquals(5, sp.getInt("lock_min", 0))
        assertEquals(45, sp.getInt("clip_clear_sec", 0))
    }

    @Test
    fun `clearDavFrom on empty prefs is a no-op`() {
        val sp = FakeSp(mapOf("autosync" to false))
        Prefs.clearDavFrom(sp)
        assertFalse(sp.contains("dav_url"))
        assertEquals(false, sp.getBoolean("autosync", true))
    }
}
