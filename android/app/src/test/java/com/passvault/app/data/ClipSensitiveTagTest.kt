package com.passvault.app.data

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prefs.clipSensitiveTagFrom：默认关闭（复制密码不标记 EXTRA_IS_SENSITIVE，CJ 输入法等立即显示）；可开启 */
class ClipSensitiveTagTest {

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
    fun `default off so ime clipboard shows copied password immediately`() {
        val sp = FakeSp()
        assertFalse("默认不标记敏感内容", Prefs.clipSensitiveTagFrom(sp))
    }

    @Test
    fun `toggle persists and does not touch other settings`() {
        val sp = FakeSp(mapOf("clip_clear_sec" to 45))
        Prefs.setClipSensitiveTagTo(sp, true)
        assertTrue(Prefs.clipSensitiveTagFrom(sp))
        assertEquals(45, sp.getInt("clip_clear_sec", 0))
        Prefs.setClipSensitiveTagTo(sp, false)
        assertFalse(Prefs.clipSensitiveTagFrom(sp))
        assertEquals(45, sp.getInt("clip_clear_sec", 0))
    }
}
