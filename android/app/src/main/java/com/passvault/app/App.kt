package com.passvault.app

import android.content.Context
import android.util.Base64
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import com.passvault.app.crypto.VaultCrypto
import com.passvault.app.data.DavConfig
import com.passvault.app.data.KeystoreBox
import com.passvault.app.data.Prefs
import com.passvault.app.data.Vault
import com.passvault.app.data.VaultItem
import com.passvault.app.data.VaultStore
import com.passvault.app.data.WebDavClient
import com.passvault.app.data.vaultJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Screen { LOCK, HOME, DETAIL, EDIT }

/** 主界面底部标签：0=密码 1=笔记 2=生成器 3=设置 */

/** 全局状态与业务逻辑（同步/合并/持久化） */
object App {

    lateinit var appContext: Context
        private set

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var screen by mutableStateOf(Screen.LOCK)
    var tab by mutableIntStateOf(0)
    var unlocked by mutableStateOf(false)
    var vault by mutableStateOf<Vault?>(null)
    var detailId by mutableStateOf<String?>(null)
    var editingItem by mutableStateOf<VaultItem?>(null)
    var editingIsNew by mutableStateOf(false)
    var syncStatus by mutableStateOf("本地模式")
    var syncing by mutableStateOf(false)
    var lastSyncAt by mutableStateOf(0L)

    private var masterPassword: String? = null
    private var syncJob: Job? = null

    fun init(ctx: Context) {
        appContext = ctx.applicationContext
    }

    fun toast(msg: String) {
        Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show()
    }

    fun fmtTime(ts: Long): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ts))

    // ---------- 解锁 / 创建 ----------

    fun hasLocalCache() = VaultStore.readCache(appContext) != null
    fun davConfigured() = Prefs.davUrl(appContext).isNotBlank()

    private fun davClient(): WebDavClient? {
        val url = Prefs.davUrl(appContext)
        if (url.isBlank()) return null
        val pass = Prefs.davPass(appContext)
            ?: throw Exception("WebDAV 密码无法解密（Keystore 密钥失效），请到设置里重新保存")
        return WebDavClient(DavConfig(url, Prefs.davUser(appContext), pass, Prefs.davDir(appContext)))
    }

    /** 返回 null 表示无数据可解锁（应进入创建流程） */
    fun unlockWithPassword(pw: String, onDone: (String?) -> Unit) {
        scope.launch {
            try {
                val cache = VaultStore.readCache(appContext)
                if (cache != null) {
                    enter(pw, vaultJson.decodeFromString<Vault>(VaultCrypto.decrypt(pw, cache)))
                    onDone(null)
                } else if (davConfigured()) {
                    val bytes = withContext(Dispatchers.IO) {
                        davClient()?.get() ?: throw Exception("WebDAV 上还没有保险库，请先创建")
                    }
                    val v = vaultJson.decodeFromString<Vault>(VaultCrypto.decrypt(pw, bytes))
                    withContext(Dispatchers.IO) {
                        VaultStore.writeCache(appContext, VaultCrypto.encrypt(pw, vaultJson.encodeToString(Vault.serializer(), v)))
                    }
                    enter(pw, v)
                    onDone(null)
                } else {
                    onDone("EMPTY")
                }
            } catch (e: VaultCrypto.BadPasswordException) {
                onDone(e.message)
            } catch (e: Exception) {
                onDone(e.message ?: "出错")
            }
        }
    }

    fun createVault(pw: String, onDone: (String?) -> Unit) {
        scope.launch {
            try {
                val v = Vault()
                enter(pw, v)
                withContext(Dispatchers.IO) {
                    VaultStore.writeCache(appContext, VaultCrypto.encrypt(pw, vaultJson.encodeToString(Vault.serializer(), v)))
                }
                if (davConfigured() && Prefs.autosync(appContext)) syncNow(true)
                onDone(null)
            } catch (e: Exception) {
                onDone(e.message ?: "创建失败")
            }
        }
    }

    private fun enter(pw: String, v: Vault) {
        masterPassword = pw
        vault = v
        unlocked = true
        screen = Screen.HOME
        if (davConfigured()) {
            syncStatus = if (Prefs.autosync(appContext)) "WebDAV 已连接 · 自动同步开启" else "WebDAV 已连接 · 手动同步"
            syncNow(true)
        } else {
            syncStatus = "本地模式（未配置 WebDAV）"
        }
    }

    fun lock() {
        masterPassword = null
        vault = null
        detailId = null
        editingItem = null
        unlocked = false
        screen = Screen.LOCK
    }

    // ---------- 数据变更 ----------

    fun newItem(type: String): VaultItem = VaultItem(id = java.util.UUID.randomUUID().toString()).apply {
        this.type = type
        createdAt = System.currentTimeMillis()
        touch()
    }

    fun saveItem(item: VaultItem, isNew: Boolean) {
        val v = vault ?: return
        item.touch()
        if (isNew) v.items.add(0, item)
        v.rev += 1
        v.updatedAt = System.currentTimeMillis()
        persist()
    }

    fun deleteItem(id: String) {
        val v = vault ?: return
        val it = v.items.find { it.id == id } ?: return
        it.deleted = true
        it.touch()
        v.rev += 1
        persist()
    }

    fun toggleFavorite(id: String) {
        val v = vault ?: return
        val it = v.items.find { it.id == id } ?: return
        it.favorite = !it.favorite
        it.touch()
        v.rev += 1
        persist()
    }

    /** 重新加密并写本地缓存，然后按需调度同步 */
    fun persist() {
        val pw = masterPassword ?: return
        val v = vault ?: return
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    VaultStore.writeCache(appContext, VaultCrypto.encrypt(pw, vaultJson.encodeToString(Vault.serializer(), v)))
                }
                scheduleSync()
            } catch (e: Exception) {
                syncStatus = "本地保存失败：" + e.message
            }
        }
    }

    // ---------- 同步 ----------

    fun scheduleSync() {
        if (!davConfigured() || !Prefs.autosync(appContext)) return
        syncJob?.cancel()
        syncJob = scope.launch {
            delay(1500)
            syncNow(true)
        }
    }

    fun syncNow(silent: Boolean = false, force: Boolean = false, onDone: ((String?) -> Unit)? = null) {
        if (syncing) {
            onDone?.invoke("正在同步中")
            return
        }
        val pw = masterPassword
        if (pw == null) {
            onDone?.invoke("未解锁")
            return
        }
        syncing = true
        syncStatus = "同步中…"
        scope.launch {
            var err: String? = null
            try {
                val dav = davClient() ?: throw Exception("未配置 WebDAV")
                val remoteBytes = withContext(Dispatchers.IO) { dav.get() }
                var remote: Vault? = null
                if (remoteBytes != null) {
                    remote = try {
                        vaultJson.decodeFromString<Vault>(VaultCrypto.decrypt(pw, remoteBytes))
                    } catch (e: VaultCrypto.BadPasswordException) {
                        if (!force) throw e
                        null // 修改主密码后远端仍是旧密码：以本机为准覆盖
                    }
                } else {
                    withContext(Dispatchers.IO) { dav.mkcol() }
                }
                val local = vault ?: Vault()
                val merged = if (remote != null) mergeVaults(local, remote).first else local
                vault = merged
                val mergedJson = vaultJson.encodeToString(Vault.serializer(), merged)
                val needPut = remote == null || mergedJson != vaultJson.encodeToString(Vault.serializer(), remote)
                if (needPut) {
                    withContext(Dispatchers.IO) { dav.put(VaultCrypto.encrypt(pw, mergedJson)) }
                }
                withContext(Dispatchers.IO) {
                    VaultStore.writeCache(appContext, VaultCrypto.encrypt(pw, mergedJson))
                }
                lastSyncAt = System.currentTimeMillis()
                syncStatus = "已同步 · ${fmtTime(lastSyncAt)}"
            } catch (e: Exception) {
                err = e.message ?: e.toString()
                syncStatus = "同步失败：$err"
            } finally {
                syncing = false
                if (!silent && err != null) toast("同步失败：$err")
                onDone?.invoke(err)
            }
        }
    }

    /** 合并：按 id 取 updatedAt 较大者；返回 (合并结果, 本地是否有领先改动) */
    fun mergeVaults(local: Vault, remote: Vault): Pair<Vault, Boolean> {
        val map = linkedMapOf<String, VaultItem>()
        local.items.forEach { map[it.id] = it }
        var localAhead = false
        remote.items.forEach { r ->
            val cur = map[r.id]
            when {
                cur == null -> map[r.id] = r
                (r.updatedAt) > (cur.updatedAt) -> map[r.id] = r
                (r.updatedAt) < (cur.updatedAt) -> localAhead = true
            }
        }
        local.items.forEach { l ->
            if (remote.items.none { it.id == l.id }) localAhead = true
        }
        val items = map.values.sortedByDescending { it.updatedAt }.toMutableList()
        val merged = Vault(
            rev = maxOf(local.rev, remote.rev) + 1,
            updatedAt = System.currentTimeMillis(),
            items = items,
        )
        return merged to localAhead
    }

    // ---------- 生物识别解锁 ----------

    fun canBiometricUnlock(): Boolean {
        val bm = BiometricManager.from(appContext)
        val okHw = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        return okHw && Prefs.biometric(appContext) && Prefs.bioBlob(appContext) != null
    }

    fun biometricUnlock(activity: FragmentActivity, onDone: (String?) -> Unit) {
        val blobB64 = Prefs.bioBlob(appContext)
        if (blobB64 == null) {
            onDone("未启用生物识别")
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    try {
                        val pw = String(KeystoreBox.unwrap(Base64.decode(blobB64, Base64.DEFAULT)), Charsets.UTF_8)
                        unlockWithPassword(pw, onDone)
                    } catch (e: Exception) {
                        // Keystore 密钥失效（如新增指纹）
                        Prefs.setBioBlob(appContext, null)
                        Prefs.setBiometric(appContext, false)
                        onDone("生物识别数据失效，请用主密码解锁后重新开启")
                    }
                }

                override fun onAuthenticationError(code: Int, msg: CharSequence) {
                    if (code != BiometricPrompt.ERROR_NEGATIVE_BUTTON && code != BiometricPrompt.ERROR_USER_CANCELED) {
                        onDone(msg.toString())
                    }
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("解锁 PassVault")
            .setSubtitle("验证生物识别以打开保险库")
            .setNegativeButtonText("取消")
            .build()
        prompt.authenticate(info)
    }

    /** 解锁状态下启用生物识别：包裹当前主密码 */
    fun enableBiometric(): Boolean {
        val pw = masterPassword ?: return false
        return try {
            Prefs.setBioBlob(appContext, Base64.encodeToString(KeystoreBox.wrap(pw.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP))
            Prefs.setBiometric(appContext, true)
            true
        } catch (e: Exception) {
            toast("开启失败：" + e.message)
            false
        }
    }

    fun disableBiometric() {
        Prefs.setBiometric(appContext, false)
        Prefs.setBioBlob(appContext, null)
    }

    // ---------- 导入导出 ----------

    fun cacheBytes(): ByteArray? = VaultStore.readCache(appContext)

    fun importBytes(bytes: ByteArray, password: String, onDone: (String?) -> Unit) {
        scope.launch {
            try {
                val remote = vaultJson.decodeFromString<Vault>(VaultCrypto.decrypt(password, bytes))
                val local = vault ?: Vault()
                val merged = mergeVaults(local, remote).first
                vault = merged
                persist()
                onDone(null)
            } catch (e: Exception) {
                onDone(if (e is VaultCrypto.BadPasswordException) e.message else e.message ?: "导入失败")
            }
        }
    }

    /** 修改主密码：用旧密码校验本地缓存后重新加密 */
    fun changePassword(old: String, new: String, onDone: (String?) -> Unit) {
        scope.launch {
            try {
                val cache = VaultStore.readCache(appContext)
                if (cache != null) VaultCrypto.decrypt(old, cache) // 校验旧密码
                masterPassword = new
                disableBiometric() // 需要重新用新密码开启
                persist()
                if (davConfigured() && Prefs.autosync(appContext)) syncNow(silent = true, force = true)
                onDone(null)
            } catch (e: Exception) {
                onDone(if (e is VaultCrypto.BadPasswordException) "当前主密码不正确" else e.message ?: "修改失败")
            }
        }
    }

    fun wipeLocal() {
        VaultStore.clearCache(appContext)
        Prefs.wipe(appContext)
        lock()
    }
}
