package com.passvault.app

import android.content.ContextWrapper
import android.content.SharedPreferences
import com.passvault.app.data.Prefs
import com.passvault.app.data.Vault
import com.passvault.app.data.VaultItem
import com.passvault.app.data.VaultStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * WebDAV 连接配置变化/清除时同步基线必须失效：
 * v1.17.97 真机 16384 复现 P0——清除 WebDAV 配置后 sync_base.json 残留，
 * 重配指向另一个库（与旧基线恰有 1 个同 id 条目）时 mergeVaults 把本地未改条目判成「远端删除」清到 1 项。
 */
class DavConfigBaselineTest {

    private class FakePrefs(val values: MutableMap<String, Any?> = mutableMapOf()) : SharedPreferences {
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

    private class FakeCtx(private val prefs: SharedPreferences, private val files: File) : ContextWrapper(null) {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
        override fun getFilesDir(): File = files
    }

    private lateinit var tempDir: File
    private lateinit var prefs: FakePrefs
    private lateinit var ctx: FakeCtx

    @Before
    fun setUp() {
        tempDir = File(System.getProperty("java.io.tmpdir"), "pv-dav-baseline-${System.nanoTime()}").apply { mkdirs() }
        prefs = FakePrefs()
        ctx = FakeCtx(prefs, tempDir)
        val field = App::class.java.getDeclaredField("appContext")
        field.isAccessible = true
        field.set(App, ctx)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun seedBase() {
        File(tempDir, "sync_base.json").writeText("""{"aaaaaaaa-0000-4000-8000-000000000001":"hash"}""")
        assertEquals(1, VaultStore.readBaseHashes(ctx).size)
    }

    @Test
    fun `clearDavConfig removes the persisted sync baseline`() {
        App.setDavConfig("http://127.0.0.1:18590/", "u", "", "passvault")
        seedBase()
        App.clearDavConfig()
        assertFalse(File(tempDir, "sync_base.json").exists())
        assertTrue(VaultStore.readBaseHashes(ctx).isEmpty())
        assertEquals("", Prefs.davUrl(ctx))
    }

    @Test
    fun `changing dav target removes stale sync baseline`() {
        App.setDavConfig("http://127.0.0.1:18590/", "u", "", "passvault")
        seedBase()
        App.setDavConfig("http://127.0.0.1:18591/", "u", "", "passvault")
        assertFalse(File(tempDir, "sync_base.json").exists())
        assertEquals("http://127.0.0.1:18591/", Prefs.davUrl(ctx))
    }

    @Test
    fun `saving same dav target keeps the sync baseline`() {
        App.setDavConfig("http://127.0.0.1:18590/", "u", "", "passvault")
        seedBase()
        App.setDavConfig("http://127.0.0.1:18590/", "u", "", "passvault")
        assertEquals(1, VaultStore.readBaseHashes(ctx).size)
    }

    @Test
    fun `after config change a shared-id remote keeps local items instead of deleting them`() {
        val local = Vault(items = mutableListOf(
            VaultItem(id = "aaaaaaaa-0000-4000-8000-000000000001", title = "本地A", fields = mutableMapOf("username" to "u1", "password" to "p1")),
            VaultItem(id = "bbbbbbbb-0000-4000-8000-000000000002", title = "本地B", fields = mutableMapOf("username" to "u2", "password" to "p2")),
        ))
        val remote = Vault(items = mutableListOf(
            VaultItem(id = "aaaaaaaa-0000-4000-8000-000000000001", title = "新库同id条目", fields = mutableMapOf("username" to "other", "password" to "other")),
        ))
        // 残留旧基线时：本地未改条目被当成「远端删除」整批清掉（v1.17.97 真机 1339→1）
        val withStale = App.mergeVaults(local, remote, App.baseHashes(local)).first
        assertEquals(1, withStale.items.size)

        // 配置变更后基线被清空：按首次合并，本地条目保留
        App.setDavConfig("http://127.0.0.1:18590/", "u", "", "passvault")
        seedBase()
        App.setDavConfig("http://127.0.0.1:18591/", "u", "", "passvault")
        val merged = App.mergeVaults(local, remote, VaultStore.readBaseHashes(ctx)).first
        assertEquals(2, merged.items.size)
        assertTrue(merged.items.any { it.id == "bbbbbbbb-0000-4000-8000-000000000002" })
    }
}
