package com.passvault.app

import android.content.Context
import android.os.Handler
import android.os.Looper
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
import com.passvault.app.bitwarden.BwImport
import com.passvault.app.crypto.VaultCrypto
import com.passvault.app.data.BioMode
import com.passvault.app.data.DavConfig
import com.passvault.app.data.DavException
import com.passvault.app.data.Interop
import com.passvault.app.data.JsText
import com.passvault.app.data.KdbxVault
import com.passvault.app.data.KeystoreBox
import com.passvault.app.data.LauncherIcons
import com.passvault.app.data.NOTES_TYPES
import com.passvault.app.data.NoteSort
import com.passvault.app.data.Prefs
import com.passvault.app.data.TagOrder
import com.passvault.app.data.UnlockCooldown
import com.passvault.app.data.AppLog
import com.passvault.app.data.Vault
import com.passvault.app.data.VaultItem
import com.passvault.app.data.UrlPolicy
import com.passvault.app.data.VaultStore
import com.passvault.app.data.sanitizeForSaveInPlace
import com.passvault.app.data.sanitizeInPlace
import com.passvault.app.data.WebDavClient
import com.passvault.app.data.moveNote
import com.passvault.app.data.sha256Hex
import com.passvault.app.data.snapshot
import com.passvault.app.data.vaultJson
import com.passvault.app.ui.AppThemes
import com.passvault.app.ui.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Screen { LOCK, HOME, EDIT, BW_LOGIN, QR_SCAN }

/** Shared session policy used by asynchronous Bitwarden responses and JVM regression tests. */
internal fun bwResponseMayUpdateVault(requestGeneration: Long, currentGeneration: Long): Boolean =
    requestGeneration == currentGeneration

internal fun bwShouldPersistRefreshToken(saveSession: Boolean, refreshToken: String?): Boolean =
    saveSession && !refreshToken.isNullOrBlank()

/** 退出 Bitwarden 后，在途请求不得再把会话写回或合并结果（与锁库的 authGeneration 区分） */
internal fun bwSessionMayBeWritten(requestEpoch: Long, currentEpoch: Long): Boolean =
    requestEpoch == currentEpoch

/** 清空本机数据后，在途同步/导入/改同步密码完成后不得再把同步库密码写回已清空的 Prefs（锁定但未清空时仍要记住远端密码） */
internal fun wipeMayWritePrefs(requestEpoch: Long, currentEpoch: Long): Boolean =
    requestEpoch == currentEpoch

/** 清掉 cache/notes_share 下打开附件时写出的解密明文副本（锁定/回前台/启动/清空数据都调用） */
internal fun clearShareCacheDir(cacheDir: File) {
    runCatching { File(cacheDir, "notes_share").deleteRecursively() }
}

/**
 * 本地缓存落盘失败时的用户提示。编辑页点保存会先 toast「已添加/已保存」并返回首页，
 * 落盘在后台异步进行；失败时只在首页顶部留一行灰色小字，用户以为已保存、重启后条目丢失。
 * 这里给出一条明确的 toast 文案（存储只读/写满/权限被拒都会走到）。
 */
internal fun localSaveFailureMessage(err: Throwable?): String {
    val detail = err?.message?.trim().orEmpty()
    return if (detail.isEmpty()) "保存失败：修改未写入本机存储，请检查存储空间或权限"
    else "保存失败：修改未写入本机存储（$detail），请检查存储空间或权限"
}

internal const val LOCAL_SAVE_FAIL_PREFIX = "本地保存失败："

/** 保存失败横幅只在失败时显示：后续成功保存后恢复为无同步动作的常规状态，不覆盖同步中/已同步等状态 */
internal fun syncStatusAfterLocalSave(current: String, idle: String): String =
    if (current.startsWith(LOCAL_SAVE_FAIL_PREFIX)) idle else current

/** 全局状态与业务逻辑（同步/合并/持久化） */
object App {

    /** 冲突副本条目 fields 里的标记键：值是胜者条目的 id */
    internal const val CONFLICT_OF = "conflictOf"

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

    /**
     * 编辑页草稿快照：Activity 重建（旋转屏幕/切深色模式）或去扫码页再返回时，
     * 用它在 EditScreen 重新组合后恢复未保存的输入。保存/放弃/锁库时清空。
     */
    data class EditDraft(
        val itemId: String,
        val type: String,
        val title: String,
        val fields: Map<String, String>,
        val entries: List<com.passvault.app.data.FieldEntry>,
        val tags: String,
        val favorite: Boolean,
        val content: String,
    )
    var editDraft: EditDraft? = null

    /** 扫码得到的 2FA 密钥：回到编辑页后并入草稿，未保存前不写真实条目 */
    var pendingTotpSecret: String? = null
    var syncStatus by mutableStateOf("本地模式")
    var syncing by mutableStateOf(false)
    var lastSyncAt by mutableStateOf(0L)

    /** 外观：颜色主题 id（见 ui.AppThemes）与深浅模式；变化时 PassVaultApp 立即换配色 */
    var themeColor by mutableStateOf(AppThemes.default.id)
    var themeMode by mutableStateOf(ThemeMode.System)

    /** 应用图标 id（见 data.LauncherIcons）；切换时同步启用对应的 activity-alias */
    var appIcon by mutableStateOf(LauncherIcons.default.id)

    /** 切换颜色主题：未知 id 回退默认，并持久化到 Prefs */
    fun applyThemeColor(id: String) {
        val valid = AppThemes.of(id).id
        themeColor = valid
        Prefs.setThemeColor(appContext, valid)
    }

    /** 切换深浅模式并持久化到 Prefs */
    fun applyThemeMode(mode: ThemeMode) {
        themeMode = mode
        Prefs.setThemeMode(appContext, mode.id)
    }

    /** 切换应用图标：未知 id 回退默认，持久化到 Prefs 并切换桌面入口 alias */
    fun applyAppIcon(id: String) {
        val valid = LauncherIcons.of(id).id
        appIcon = valid
        Prefs.setAppIcon(appContext, valid)
        LauncherIcons.apply(appContext, valid)
    }

    /** 原地修改 items（删除/收藏/保存）后自增，驱动依赖它的列表立即刷新 */
    var dataVersion by mutableIntStateOf(0)

    // 主密码以 CharArray 持有，锁定时清零；避免不可擦除的 String 长期留在堆里
    private var masterPassword: CharArray? = null

    private fun setMasterPassword(pw: String) {
        masterPassword?.fill('\u0000')
        masterPassword = pw.toCharArray()
    }

    private fun clearMasterPassword() {
        masterPassword?.fill('\u0000')
        masterPassword = null
    }
    // Media created in the current note-edit draft is temporary until the user saves.
    private var noteDraftFiles: com.passvault.app.data.NoteDraftFiles? = null
    private var syncJob: Job? = null
    private var syncPending = false
    private var lastSyncAttemptAt = 0L
    private val cacheWriteMutex = Mutex()
    private var initialized = false

    /** 最近一次用户交互（用于无操作自动锁定）。单调时钟：改系统时间不能延长解锁状态 */
    private var lastActivityAt = android.os.SystemClock.elapsedRealtime()
    /** 进入后台的时刻（单调时钟）；0 表示在前台 */
    private var backgroundAt = 0L
    /** 缓存代次：只有最新代次允许写盘，避免异步写回旧快照 */
    @Volatile private var stateGeneration = 0L
    @Volatile private var authGeneration = 0L
    /** 清空本机数据的代次：清空后作废在途同步/导入/改同步密码的 Prefs 写回 */
    @Volatile private var wipeEpoch = 0L

    fun init(ctx: Context) {
        // Activity 重建/多入口都会调用，必须幂等
        if (initialized) return
        initialized = true
        appContext = ctx.applicationContext
        // 恢复外观设置：未知/未设置的主题 id 回退到默认主题
        themeColor = AppThemes.of(Prefs.themeColor(appContext)).id
        themeMode = ThemeMode.of(Prefs.themeMode(appContext))
        // 恢复应用图标：把桌面入口 alias 同步到已保存的选择（默认状态下不会改动任何组件）
        appIcon = LauncherIcons.of(Prefs.appIcon(appContext)).id
        LauncherIcons.apply(appContext, appIcon)
        clearShareCache()
        // 全应用唯一的 TOTP 秒级心跳（列表 chip 共享，避免每秒 N 个协程）
        com.passvault.app.ui.TotpTicker.start(scope)
        AppLog.init(appContext)
        installCrashHandler()
        // 无操作自动锁定检查（每 10 秒一次，开销很小）
        scope.launch {
            while (true) {
                delay(10_000)
                // 单次异常不能让轮询协程静默退出，否则自动锁定永久失效
                runCatching {
                    val min = Prefs.lockMin(appContext)
                    if (unlocked && shouldAutoLock(android.os.SystemClock.elapsedRealtime(), lastActivityAt, min)) {
                        lock()
                        toast("已自动锁定")
                    }
                }
            }
        }
        // 前台定期拉取：长时间停留时也能看到其他设备的修改，避免用旧数据覆盖远端
        scope.launch {
            while (true) {
                delay(60_000)
                val now = System.currentTimeMillis()
                if (unlocked && backgroundAt == 0L && davConfigured() &&
                    Prefs.autosync(appContext) && !syncing &&
                    now - maxOf(lastSyncAt, lastSyncAttemptAt) > 15 * 60_000L
                ) {
                    syncNow(silent = true)
                }
            }
        }
    }

    /** 纯函数便于单测：距离上次操作是否已达自动锁定阈值（0 = 不自动锁定） */
    internal fun shouldAutoLock(now: Long, last: Long, lockMin: Int): Boolean =
        lockMin > 0 && now - last >= lockMin * 60_000L

    /** 任意触摸/按键都应刷新活动时间（单调时钟，不受系统时间调整影响） */
    fun markActivity() {
        lastActivityAt = android.os.SystemClock.elapsedRealtime()
    }

    fun onAppBackground() {
        backgroundAt = android.os.SystemClock.elapsedRealtime()
    }

    /**
     * 打开附件时会把解密后的明文写到 cache/notes_share 给外部应用读。
     * 它只在那一次查看期间有用：回到前台和启动时清掉，不让明文长期留在缓存里
     * （外部应用已经打开的文件描述符不受影响）。
     */
    private fun clearShareCache() {
        clearShareCacheDir(appContext.cacheDir)
    }

    /** 回到前台：后台停留超过阈值就立即锁定；解锁状态下太久没同步则先拉一次 */
    fun onAppForeground() {
        clearShareCache()
        // force-stop 会取消剪贴板清除 alarm：回前台稍后按记录时刻兜底（到期即清，未到期重排）
        com.passvault.app.ui.scheduleResumePendingClipClear(appContext)
        val min = Prefs.lockMin(appContext)
        if (unlocked && backgroundAt > 0 &&
            shouldAutoLock(android.os.SystemClock.elapsedRealtime(), backgroundAt, min)
        ) {
            lock()
            toast("已自动锁定")
        }
        backgroundAt = 0
        markActivity()
        if (unlocked && davConfigured() && Prefs.autosync(appContext) && !syncing &&
            System.currentTimeMillis() - maxOf(lastSyncAt, lastSyncAttemptAt) > 3 * 60_000L
        ) {
            syncNow(silent = true)
        }
    }

    // ---------- 崩溃捕获 ----------

    private fun installCrashHandler() {
        val default = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                AppLog.logSync("crash", "未捕获异常 thread=" + t.name, e)
                val dir = File(appContext.filesDir, "logs").apply { mkdirs() }
                File(dir, "crash.log").appendText(
                    "\n===== " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()) +
                        " thread=" + t.name + " =====\n" +
                        android.util.Log.getStackTraceString(e)
                )
                // 只保留最近 5 次崩溃，防止无限膨胀
                val f = File(dir, "crash.log")
                val lines = f.readText()
                val parts = lines.split("===== ".toRegex()).filter { it.isNotBlank() }
                if (parts.size > 5) {
                    f.writeText(parts.takeLast(5).joinToString("===== ") { "===== $it" })
                }
            } catch (_: Exception) {
            }
            default?.uncaughtException(t, e)
        }
    }

    fun readCrashLog(): String? = try {
        val f = File(appContext.filesDir, "logs/crash.log")
        f.takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    fun clearCrashLog() {
        try { File(appContext.filesDir, "logs/crash.log").delete() } catch (_: Exception) {}
    }

    fun toast(msg: String) {
        val ctx = appContext
        val show = { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }
        if (Looper.myLooper() == Looper.getMainLooper()) show()
        else Handler(Looper.getMainLooper()).post(show)
    }

    fun fmtTime(ts: Long): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ts))

    // ---------- 解锁 / 创建 ----------

    fun hasLocalCache() = VaultStore.readCache(appContext) != null
    fun davConfigured() = Prefs.davUrl(appContext).isNotBlank()

    /** 无同步动作时的常规状态文案（解锁后 / 清除 WebDAV / 保存失败后恢复成功共用） */
    internal fun idleSyncStatus(): String = when {
        !davConfigured() -> "本地模式（未配置 WebDAV）"
        Prefs.autosync(appContext) -> "WebDAV 已连接 · 自动同步开启"
        else -> "WebDAV 已连接 · 手动同步"
    }

    private fun davClient(): WebDavClient? {
        val url = Prefs.davUrl(appContext)
        if (url.isBlank()) return null
        val pass = if (Prefs.hasDavPass(appContext)) {
            Prefs.davPass(appContext) ?: throw Exception("WebDAV 密码无法解密（Keystore 密钥失效），请到设置里重新保存")
        } else "" // 未设置密码：允许匿名/内网 WebDAV
        return WebDavClient(DavConfig(url, Prefs.davUser(appContext), pass, Prefs.davDir(appContext)))
    }

    /** 记录一次解锁失败；达到阈值时进入 30 秒冷却并返回冷却提示 */
    private fun registerUnlockFailure(): String {
        val fails = Prefs.unlockFails(appContext) + 1
        return if (fails >= 5) {
            Prefs.setUnlockFails(appContext, 0)
            Prefs.setUnlockUntil(appContext, UnlockCooldown.untilAfterFail(android.os.SystemClock.elapsedRealtime()))
            "密码错误次数过多，已冷却 30 秒"
        } else {
            Prefs.setUnlockFails(appContext, fails)
            "主密码错误"
        }
    }

    /** 返回 null 表示无数据可解锁（应进入创建流程） */
    fun unlockWithPassword(pw: String, onDone: (String?) -> Unit) {
        val now = android.os.SystemClock.elapsedRealtime()
        val until = Prefs.unlockUntil(appContext)
        if (now < until) {
            onDone("尝试次数过多，请 ${UnlockCooldown.remaining(until, now) / 1000 + 1} 秒后再试")
            return
        }
        scope.launch {
            val session = authGeneration
            try {
                val cache = VaultStore.readCache(appContext)
                if (cache != null) {
                    // PBKDF2 310k 放 IO，避免解锁卡主线程
                    val v = withContext(Dispatchers.IO) {
                        vaultJson.decodeFromString<Vault>(VaultCrypto.decrypt(pw, cache))
                    }
                    // 会话已变更（如并发恢复了远端库）：必须回调，否则解锁按钮会一直卡在「解锁中…」
                    if (session != authGeneration) { onDone("解锁会话已变更，请重试"); return@launch }
                    Prefs.setUnlockFails(appContext, 0)
                    Prefs.setUnlockUntil(appContext, 0L)
                    enter(pw, v)
                    onDone(null)
                } else if (davConfigured()) {
                    val dav = davClient() ?: throw Exception("未配置 WebDAV")
                    val kdbx = withContext(Dispatchers.IO) { dav.getKdbx() }
                    if (kdbx != null) {
                        val v = try {
                            withContext(Dispatchers.IO) { KdbxVault.decode(kdbx.bytes, pw) }
                        } catch (e: KdbxVault.KdbxBadPassword) {
                            val msg = registerUnlockFailure()
                            if (msg.startsWith("密码错误次数过多")) throw Exception(msg)
                            throw Exception("远端保险库由「同步库密码」加密，请用「从 WebDAV 恢复」")
                        }
                        if (session != authGeneration) { onDone("解锁会话已变更，请重试"); return@launch }
                        if (Prefs.syncPass(appContext).isNullOrBlank()) Prefs.setSyncPass(appContext, pw)
                        writeUnlockCache(pw, v)
                        // 本机内容就是远端内容：以它为合并基线，之后本地改动才算本地修改
                        VaultStore.writeBaseHashes(appContext, baseHashes(v))
                        enter(pw, v)
                        onDone(null)
                    } else {
                        // 旧格式 vault.bin（KDBX 尚未迁移）
                        val bytes = withContext(Dispatchers.IO) { dav.get() }
                            ?: throw Exception("WebDAV 上还没有保险库，请先创建")
                        val v = withContext(Dispatchers.IO) {
                            vaultJson.decodeFromString<Vault>(VaultCrypto.decrypt(pw, bytes))
                        }
                        if (session != authGeneration) { onDone("解锁会话已变更，请重试"); return@launch }
                        writeUnlockCache(pw, v)
                        VaultStore.writeBaseHashes(appContext, baseHashes(v))
                        enter(pw, v)
                        onDone(null)
                    }
                } else {
                    onDone("EMPTY")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: VaultCrypto.BadPasswordException) {
                onDone(registerUnlockFailure())
            } catch (e: kotlinx.serialization.SerializationException) {
                // 解密成功但 JSON 损坏：和密码错误区分开，提示走远端恢复
                onDone("本地缓存已损坏，请用「从 WebDAV 恢复」重新下载保险库")
            } catch (e: Exception) {
                onDone(e.message ?: "出错")
            }
        }
    }

    private suspend fun writeUnlockCache(pw: String, v: Vault) {
        val json = vaultJson.encodeToString(Vault.serializer(), v)
        val session = authGeneration
        withContext(Dispatchers.IO) {
            VaultStore.writeCacheIf(appContext, VaultCrypto.encrypt(pw, json)) { session == authGeneration }
        }
    }

    /**
     * 新设备从 WebDAV 恢复：用远端「同步库密码」解开 KDBX，
     * 再用新的本机主密码加密本机缓存，之后两端即可继续同步。
     */
    fun restoreFromRemote(
        remotePw: String,
        localPw: String,
        davConfig: DavConfig? = null,
        onDone: (String?) -> Unit,
    ) {
        if (localPw.length < 6) { onDone("本机主密码至少 6 位"); return }
        // 地址规则和设置页一致：只允许 https（本机回环可用 http）
        davConfig?.let { cfg -> UrlPolicy.error(cfg.url)?.let { onDone(it); return } }
        // 恢复会开启新会话：在途的解锁结果作废，避免两边同时写缓存/抢着进入主页
        authGeneration++
        val session = authGeneration
        scope.launch {
            try {
                val dav = davConfig?.let { WebDavClient(it) }
                    ?: davClient() ?: throw Exception("请先在设置里填写 WebDAV")
                syncStatus = "正在从 WebDAV 恢复…"
                val bytes = withContext(Dispatchers.IO) { dav.getKdbx() }?.bytes
                    ?: throw Exception("WebDAV 上没有保险库文件")
                val remote = withContext(Dispatchers.IO) { KdbxVault.decode(bytes, remotePw) }
                // 期间又锁定/解锁过：这次恢复作废。必须回调，否则恢复弹窗会一直卡在「恢复中」
                if (session != authGeneration) { onDone("会话已变更，请重试"); return@launch }
                setMasterPassword(localPw)
                remote.items.forEach { it.sanitizeInPlace() }
                vault = remote
                stateGeneration++
                // 恢复成功后才保存 WebDAV 配置，失败不会把错误地址留在本机
                davConfig?.let { setDavConfig(it.url, it.user, it.pass, it.dir) }
                Prefs.setSyncPass(appContext, remotePw)
                writeUnlockCache(localPw, remote)
                VaultStore.writeBaseHashes(appContext, baseHashes(remote))
                unlocked = true
                screen = Screen.HOME
                lastActivityAt = android.os.SystemClock.elapsedRealtime()
                Prefs.setUnlockFails(appContext, 0)
                Prefs.setUnlockUntil(appContext, 0L)
                syncStatus = idleSyncStatus()
                onDone(null)
            } catch (e: KdbxVault.KdbxBadPassword) {
                onDone("同步库密码不正确")
            } catch (e: Exception) {
                onDone(e.message ?: "恢复失败")
            }
        }
    }

    fun createVault(pw: String, onDone: (String?) -> Unit) {
        scope.launch {
            try {
                val v = Vault()
                // 先把空库缓存落盘（带代次保护），再 enter：
                // enter() 会立刻触发同步，若缓存晚一步才写，可能把同步合并回来的数据盖回空库；
                // 写盘失败时也还没进入主页，不会出现「已解锁但没缓存」的半截状态。
                val session = authGeneration
                val generation = ++stateGeneration
                val committed = withContext(Dispatchers.IO) {
                    VaultStore.writeCacheIf(
                        appContext,
                        VaultCrypto.encrypt(pw, vaultJson.encodeToString(Vault.serializer(), v)),
                    ) { generation == stateGeneration && session == authGeneration }
                }
                if (!committed) {
                    onDone("创建已取消，请重试")
                    return@launch
                }
                enter(pw, v) // 已配置 WebDAV 时内部会触发一次同步
                onDone(null)
            } catch (e: Exception) {
                onDone(e.message ?: "创建失败")
            }
        }
    }

    private fun enter(pw: String, v: Vault) {
        authGeneration++
        setMasterPassword(pw)
        v.items.forEach { it.sanitizeInPlace() }
        vault = v
        stateGeneration++
        unlocked = true
        screen = Screen.HOME
        lastActivityAt = android.os.SystemClock.elapsedRealtime()
        // 解锁时窗口已有焦点：再试一次剪贴板兜底清除（onStart 时可能因无焦点被系统拒绝）
        com.passvault.app.ui.resumePendingClipClear(appContext)
        // 解锁成功（本地缓存 / KDBX / 旧 vault.bin / 新建）都清零失败计数与冷却
        Prefs.setUnlockFails(appContext, 0)
        Prefs.setUnlockUntil(appContext, 0L)
        syncStatus = idleSyncStatus()
        if (davConfigured()) syncNow(true)
    }

    fun lock() {
        AppLog.log("app", "锁定保险库")
        com.passvault.app.autofill.PendingBrowserSave.clear()
        // 会话代次立即失效：在途和排队中的 Bitwarden 操作也必须作废。
        authGeneration++
        BwLogin.pendingTwoFactor?.masterKey?.fill(0)
        BwLogin.pendingTwoFactor = null
        bwPushPending = false
        discardNoteEdit()
        com.passvault.app.ui.clearSensitiveClipboard(appContext)
        // 打开附件时写到 cache/notes_share 的解密明文副本也一并清掉（手动锁定也要清）
        clearShareCache()
        clearMasterPassword()
        // 笔记图片的解密位图缓存也在内存里，锁定时一并清掉
        com.passvault.app.data.NoteImages.clearMemory()
        vault = null
        detailId = null
        editingItem = null
        editDraft = null
        pendingTotpSecret = null
        unlocked = false
        screen = Screen.LOCK
    }

    // ---------- 数据变更 ----------

    fun newItem(type: String): VaultItem = VaultItem(id = java.util.UUID.randomUUID().toString()).apply {
        this.type = type
        createdAt = System.currentTimeMillis()
        touch()
    }

    fun beginNoteEdit(item: VaultItem) {
        val attachments = com.passvault.app.data.NoteAtts.parse(item.fields["atts"]).map { it.id }.toSet()
        val images = KdbxVault.extractImageIds(item.fields["content"].orEmpty()).toSet()
        noteDraftFiles = com.passvault.app.data.NoteDraftFiles(attachments, images)
    }

    fun stageNoteAttachment(id: String) { noteDraftFiles?.stageAttachment(id) }
    fun stageNoteImage(id: String) { noteDraftFiles?.stageImage(id) }

    /**
     * 编辑笔记时插入图片。解码压缩在 IO 线程；id 先登记进草稿再落盘，
     * 这样落盘期间触发的媒体清理不会把还没写完的文件当成孤儿删掉。
     */
    fun importNoteImage(uri: android.net.Uri, onDone: (String?) -> Unit) {
        val draft = noteDraftFiles ?: run { onDone(null); return }
        scope.launch {
            val id = com.passvault.app.data.NoteImages.newId()
            draft.stageImage(id)
            val bytes = withContext(Dispatchers.IO) {
                com.passvault.app.data.NoteImages.readForInsert(appContext, uri)
            }
            if (bytes == null) { onDone(null); return@launch }
            // 落盘失败（磁盘满、Keystore 异常）只算导入失败，不能让协程把异常抛到顶层
            val written = withContext(Dispatchers.IO) {
                runCatching { com.passvault.app.data.NoteImages.write(id, bytes) }.isSuccess
            }
            onDone(if (written && settleNoteMedia(draft, id)) id else null)
        }
    }

    /** 编辑笔记时添加附件：读取（上限 25MB）和加密都在 IO 线程，避免大文件卡住主线程 */
    fun importNoteAttachment(ctx: Context, uri: android.net.Uri, onDone: (Pair<String, String>?) -> Unit) {
        val draft = noteDraftFiles ?: run { onDone(null); return }
        scope.launch {
            val id = com.passvault.app.data.NoteFiles.newId()
            draft.stageAttachment(id)
            val imported = withContext(Dispatchers.IO) { com.passvault.app.data.NoteFiles.readForImport(ctx, uri) }
            if (imported == null) { onDone(null); return@launch }
            val written = withContext(Dispatchers.IO) {
                runCatching { com.passvault.app.data.NoteFiles.write(appContext, id, imported.second) }.isSuccess
            }
            onDone(if (written && settleNoteMedia(draft, id)) id to imported.first else null)
        }
    }

    /** 导入期间用户已退出这次编辑（返回/锁定/换了条目）：文件没人认领，删掉。返回 false 表示已丢弃 */
    private suspend fun settleNoteMedia(draft: com.passvault.app.data.NoteDraftFiles, id: String): Boolean {
        if (noteDraftFiles === draft) return true
        withContext(Dispatchers.IO) {
            runCatching {
                com.passvault.app.data.NoteFiles.remove(appContext, id)
                com.passvault.app.data.NoteImages.remove(id)
            }
        }
        return false
    }

    fun removeNoteAttachment(id: String, draftAtts: String?): String {
        noteDraftFiles?.removeAttachment(id)
        return com.passvault.app.data.NoteAtts.remove(draftAtts, id)
    }

    fun removeNoteImage(id: String, draftContent: String): String {
        noteDraftFiles?.removeImage(id)
        val ref = "${KdbxVault.IMAGE_REF_PREFIX}$id"
        return draftContent.lines().filterNot { line ->
            KdbxVault.extractImageIds(line).contains(id) && line.contains(ref)
        }.joinToString("\n")
    }

    /**
     * 结束一次笔记编辑：只计算该删哪些媒体，不碰磁盘。
     * commit=true 表示内容已写入条目，删除动作必须等新缓存落盘后再做；
     * commit=false 表示放弃草稿，只清理本轮新加且从未入库的文件。
     */
    private fun finishNoteEdit(saved: VaultItem?, commit: Boolean): com.passvault.app.data.NoteMediaCleanup {
        val draft = noteDraftFiles ?: return com.passvault.app.data.NoteMediaCleanup(emptySet(), emptySet())
        val finalAttachments = saved?.let { com.passvault.app.data.NoteAtts.parse(it.fields["atts"]).map { att -> att.id }.toSet() } ?: emptySet()
        val finalImages = saved?.let { KdbxVault.extractImageIds(it.fields["content"].orEmpty()).toSet() } ?: emptySet()
        val liveItems = vault?.items.orEmpty().filter { it.type == "note" && it.id != saved?.id }
        val liveAttachments = liveItems.flatMap { com.passvault.app.data.NoteAtts.parse(it.fields["atts"]).map { att -> att.id } }.toSet()
        val liveImages = liveItems.flatMap { KdbxVault.extractImageIds(it.fields["content"].orEmpty()) }.toSet()
        val cleanup = draft.finish(commit, finalAttachments, finalImages, liveAttachments, liveImages)
        noteDraftFiles = null
        return cleanup
    }

    fun discardNoteEdit() {
        val cleanup = finishNoteEdit(saved = null, commit = false)
        if (cleanup.attachmentIds.isEmpty() && cleanup.imageIds.isEmpty()) return
        scope.launch { deleteNoteMediaNow(cleanup) }
    }

    private suspend fun deleteNoteMediaNow(cleanup: com.passvault.app.data.NoteMediaCleanup) =
        withContext(Dispatchers.IO) {
            cleanup.attachmentIds.forEach { com.passvault.app.data.NoteFiles.remove(appContext, it) }
            cleanup.imageIds.forEach { com.passvault.app.data.NoteImages.remove(it) }
        }

    private fun putItem(v: Vault, item: VaultItem, isNew: Boolean): Boolean {
        // 保存前清洗（对齐扩展 saveItemIntoVault/cleanFields）：控制字符、空白 trim、空串字段删除、空 key 自定义字段丢弃
        item.sanitizeForSaveInPlace()
        item.touch()
        if (isNew) {
            v.items.add(0, item)
        } else {
            // 按 id 回写：编辑期间同步可能替换过实例，不能假设旧引用还在列表里
            val index = v.items.indexOfFirst { it.id == item.id }
            if (index >= 0) v.items[index] = item else v.items.add(0, item)
        }
        // 编辑已关联 Bitwarden 的登录 / 笔记：标成待更新（bwDirty 记的是这次修改的时间戳），随后 PUT 回 Bitwarden
        val bwLinked = !item.fields["bwId"].isNullOrBlank() && (item.type == "password" || item.type == "note")
        if (!isNew && bwLinked) item.fields[BW_DIRTY] = System.currentTimeMillis().toString()
        v.rev += 1
        v.updatedAt = System.currentTimeMillis()
        return isNew || bwLinked
    }

    fun saveItem(item: VaultItem, isNew: Boolean) {
        val v = vault ?: return
        val push = putItem(v, item, isNew)
        // 笔记的附件/插图在保存后才真正提交，待新缓存落盘再删旧文件
        val cleanup = if (item.type == "note") finishNoteEdit(item, commit = true) else null
        dataVersion++
        persist(cleanup)
        if (push && bwHasSession()) bwPushChanges()
    }

    /** 浏览器确认页会立即退出，须等加密缓存真正提交再报告成功，写失败不改内存也不触发同步。 */
    internal fun saveBrowserItem(item: VaultItem, isNew: Boolean, done: (Boolean) -> Unit) {
        val current = vault
        val pw = masterPassword
        if (!unlocked || current == null || pw == null || item.type != "password" ||
            (screen == Screen.EDIT && editingItem?.id == item.id) ||
            current.items.any { it.id == item.id } == isNew) {
            done(false)
            return
        }
        val session = authGeneration
        val generation = stateGeneration
        val next = current.snapshot()
        val push = putItem(next, item, isNew)
        scope.launch {
            val written = try {
                val json = withContext(Dispatchers.IO) { vaultJson.encodeToString(Vault.serializer(), next) }
                writeCache(pw, json, generation, session)
            } catch (_: Exception) {
                false
            }
            if (!written || session != authGeneration || generation != stateGeneration || vault !== current) {
                done(false)
                return@launch
            }
            stateGeneration++
            if (isNew) {
                current.items.add(0, item)
            } else {
                val idx = current.items.indexOfFirst { it.id == item.id }
                if (idx >= 0) current.items[idx] = item else current.items.add(0, item)
            }
            current.rev = next.rev
            current.updatedAt = next.updatedAt
            dataVersion++
            scheduleSync()
            if (push && bwHasSession()) bwPushChanges()
            done(true)
        }
    }

    fun deleteItem(id: String) {
        val v = vault ?: return
        val it = v.items.find { it.id == id } ?: return
        // 只打墓碑；媒体等新缓存落盘后由 gcNoteFiles 清理，避免保存失败留下悬空引用
        it.deleted = true
        it.touch()
        v.rev += 1
        dataVersion++
        persist()
        // 已登录 Bitwarden：带 bwId 的条目也删到 Bitwarden（移入它的回收站）
        if (bwHasSession() && !it.fields["bwId"].isNullOrBlank()) bwPushChanges()
    }

    /** 从回收站恢复条目：清掉墓碑标记并刷新修改时间，下次同步会传播到其他设备 */
    fun restoreItem(id: String) {
        val v = vault ?: return
        val it = v.items.find { it.id == id && it.deleted } ?: return
        it.deleted = false
        it.touch()
        v.rev += 1
        v.updatedAt = System.currentTimeMillis()
        dataVersion++
        persist()
        toast("已恢复「${it.title}」")
        // 之前删到过 Bitwarden（还在它的回收站里）：也恢复回来
        if (bwHasSession() && it.fields[BW_DELETED] == "1") bwPushChanges()
    }

    /** 清空回收站：永久移除墓碑条目（删除已同步到各设备后才会收敛） */
    fun purgeDeleted() {
        val v = vault ?: return
        val removed = v.items.count { it.deleted }
        if (removed == 0) {
            toast("回收站已经是空的")
            return
        }
        v.items.removeAll { it.deleted }
        v.rev += 1
        v.updatedAt = System.currentTimeMillis()
        dataVersion++
        persist()
        toast("已永久删除 $removed 条")
    }

    fun toggleFavorite(id: String) {
        val v = vault ?: return
        val it = v.items.find { it.id == id } ?: return
        it.favorite = !it.favorite
        it.touch()
        // 收藏状态也是 Bitwarden cipher 的一部分：关联条目改了就标待更新
        val bwLinked = !it.fields["bwId"].isNullOrBlank() && (it.type == "password" || it.type == "note")
        if (bwLinked) it.fields[BW_DIRTY] = System.currentTimeMillis().toString()
        v.rev += 1
        dataVersion++
        persist()
        if (bwLinked && bwHasSession()) bwPushChanges()
    }

    /** 删除标签：所有条目（含笔记、回收站里的）上的这个标签一并去掉，并清掉自定义标签顺序里的记录 */
    fun removeTag(tag: String) {
        val v = vault ?: return
        val name = TagOrder.normalizeTag(tag)
        if (name.isEmpty()) return
        var changed = 0
        var bwChanged = false
        v.items.forEach { item ->
            if (name in item.tags) {
                item.tags = item.tags.filter { it != name }
                item.touch()
                changed++
                // 标签（Bitwarden 文件夹）也是 cipher 的一部分：关联条目改了就标待更新
                val bwLinked = !item.fields["bwId"].isNullOrBlank() && (item.type == "password" || item.type == "note")
                if (bwLinked) {
                    item.fields[BW_DIRTY] = System.currentTimeMillis().toString()
                    bwChanged = true
                }
            }
        }
        Prefs.setTagOrder(appContext, Prefs.tagOrder(appContext).filter { it != name })
        if (changed > 0) {
            v.rev += 1
            v.updatedAt = System.currentTimeMillis()
            dataVersion++
            persist()
            if (bwChanged && bwHasSession()) bwPushChanges()
        }
        toast(if (changed > 0) "已删除标签「$name」，$changed 条条目已移除该标签" else "已删除标签「$name」")
    }

    internal fun reorderNote(sourceId: String, targetId: String, afterTarget: Boolean, sort: NoteSort): Boolean {
        val v = vault ?: return false
        val notes = v.items.filter { !it.deleted && it.type in NOTES_TYPES }
        if (!moveNote(notes, sourceId, targetId, afterTarget, sort)) return false
        v.rev += 1
        v.updatedAt = System.currentTimeMillis()
        dataVersion++
        persist()
        return true
    }

    private suspend fun writeCache(
        pw: CharArray,
        snapshot: String,
        generation: Long = stateGeneration,
        session: Long = authGeneration,
    ): Boolean = cacheWriteMutex.withLock {
        // 代次过期说明期间已有更新的数据（如刚合并完远端），旧快照不能覆盖新缓存；
        // 会话过期说明期间已锁定或换了会话，旧快照更不能落盘。
        val mayCommit = { generation == stateGeneration && session == authGeneration }
        if (!mayCommit()) return@withLock false
        withContext(Dispatchers.IO) {
            VaultStore.writeCacheIf(appContext, VaultCrypto.encrypt(pw, snapshot), mayCommit)
        }
    }

    /**
     * notes 目录下可以删除的文件：没被任何笔记（含回收站里的）引用的图片/附件。
     * 回收站条目还要能「恢复」，所以在 purgeDeleted 真正删除条目前，它引用的媒体不能当成孤儿清掉。
     * 编辑中的笔记草稿里的媒体（刚插入还没点保存）必须一并保留——否则另一次保存或同步触发的清理
     * 会把草稿刚加的图片/附件直接删掉，保存后就成了坏图。
     */
    internal fun orphanNoteFiles(
        v: Vault,
        fileNames: List<String>,
        draftAttachments: Set<String> = emptySet(),
        draftImages: Set<String> = emptySet(),
    ): Set<String> {
        val images = HashSet<String>()
        val atts = HashSet<String>()
        v.items.filter { it.type == "note" }.forEach { item ->
            // 文件名里的 id 段经过 safeId 清洗（外部 KDBX 的 id 可含点/空格），引用集同样清洗后再比
            KdbxVault.extractImageIds(item.fields["content"].orEmpty()).forEach { images += com.passvault.app.data.NoteFiles.safeId(it) }
            com.passvault.app.data.NoteAtts.parse(item.fields["atts"]).forEach { atts += com.passvault.app.data.NoteFiles.safeId(it.id) }
        }
        draftAttachments.forEach { atts += com.passvault.app.data.NoteFiles.safeId(it) }
        draftImages.forEach { images += com.passvault.app.data.NoteFiles.safeId(it) }
        return fileNames.filter { name ->
            when {
                name.startsWith("att-") -> name.removePrefix("att-") !in atts
                name.endsWith(".png") -> name.removeSuffix(".png") !in images
                else -> false
            }
        }.toSet()
    }

    /** 清理不再被任何未删除笔记引用的图片/附件（保存、同步合并后调用） */
    private suspend fun gcNoteFiles(v: Vault) {
        // noteDraftFiles 只在主线程读写：引用集先在主线程取好，再去 IO 线程列目录
        val draft = noteDraftFiles
        val names = withContext(Dispatchers.IO) {
            File(appContext.filesDir, "notes").listFiles()?.map { it.name } ?: emptyList()
        }
        val orphans = orphanNoteFiles(v, names, draft?.referencedAttachments().orEmpty(), draft?.referencedImages().orEmpty())
        withContext(Dispatchers.IO) {
            orphans.forEach { runCatching { File(File(appContext.filesDir, "notes"), it).delete() } }
        }
    }

    /** 重新加密并写本地缓存，然后按需调度同步。cleanup 里的媒体在缓存落盘后才删除。 */
    internal fun persist(cleanup: com.passvault.app.data.NoteMediaCleanup? = null) {
        val pw = masterPassword ?: return
        val v = vault ?: return
        val generation = ++stateGeneration
        val session = authGeneration
        // 在主线程冻结一份深拷贝：编码和媒体回收都在 IO 线程读它，避免和主线程继续编辑冲突。
        // JSON 编码也放 IO（大库每次保存都在主线程编码会卡界面）。
        val mediaSnapshot = v.snapshot()
        scope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    vaultJson.encodeToString(Vault.serializer(), mediaSnapshot)
                }
                writeCache(pw, snapshot, generation, session)
                if (generation == stateGeneration && session == authGeneration) {
                    // 存储恢复后的成功保存要清掉上一次失败留下的横幅，否则一直误导用户
                    syncStatus = syncStatusAfterLocalSave(syncStatus, idleSyncStatus())
                    // 新缓存已不含这些媒体，此时删文件不会留下悬空引用
                    cleanup?.let { deleteNoteMediaNow(it) }
                    gcNoteFiles(mediaSnapshot)
                    scheduleSync()
                }
            } catch (e: Exception) {
                if (session == authGeneration) {
                    syncStatus = LOCAL_SAVE_FAIL_PREFIX + e.message
                    AppLog.log("app", "本地缓存写入失败：" + (e.message ?: e.javaClass.simpleName))
                    toast(localSaveFailureMessage(e))
                }
            }
        }
    }

    // ---------- 同步 ----------

    fun scheduleSync() {
        if (!davConfigured() || !Prefs.autosync(appContext)) return
        syncJob?.cancel()
        syncJob = scope.launch {
            delay(1500)
            if (syncing) syncPending = true else syncNow(true)
        }
    }

    /** 主页 ⟳：先 WebDAV 同步，再拉取 Bitwarden（有会话时），然后把本地的新增 / 删除 / 恢复推到 Bitwarden */
    fun syncAll() {
        syncNow(silent = true) { _ ->
            if (bwHasSession()) {
                bwPullAgain { _ -> bwPushChanges { _ -> } }
            } else {
                bwPushChanges { _ -> }
            }
        }
    }

    /** 本地已删、Bitwarden 侧也已经删掉（移入回收站）的标记；没有这个标记的墓碑条目 = 还欠 Bitwarden 一次删除 */
    private const val BW_DELETED = "bwDeleted"
    /** 本地改过、还没推回 Bitwarden 的标记（保存 / 收藏变化时打上，PUT 成功后清掉） */
    private const val BW_DIRTY = "bwDirty"

    /**
     * 把本地待同步的 Bitwarden 变更推上去：
     * - 本地新增、还没有 bwId 的密码 / 笔记 → POST /api/ciphers，成功写回 bwId
     * - 本地已删除、Bitwarden 还没删过的（有 bwId、没有 bwDeleted 标记）→ DELETE /api/ciphers/{id}（进 Bitwarden 回收站）
     * - 本地从回收站恢复、Bitwarden 还在回收站里的（bwDeleted 标记，且本地未删除）→ PUT /api/ciphers/{id}/restore
     * - 本地改过的（bwDirty 标记；仅 password / note，Bitwarden 那边类型明确）→ PUT /api/ciphers/{id}
     */
    fun bwPushChanges(onDone: ((String?) -> Unit)? = null) {
        if (!bwHasSession()) {
            onDone?.invoke(null)
            return
        }
        // 回调必须成对：调用方靠它收尾，中途 return 会留下关不掉的进度提示
        val v = vault ?: run { onDone?.invoke("未解锁"); return }
        // 同一时间只允许一个 Bitwarden 请求刷新 token（refresh token 用过即换，并发会互相顶掉）：
        // 拉取/登录/推送正在跑时先记一个待推送标记，等当前请求结束再补推
        if (!bwRequestMutex.tryLock()) {
            bwPushPending = true
            onDone?.invoke(null)
            return
        }
        val newItems = v.items.filter {
            !it.deleted && (it.type == "password" || it.type == "note") && it.fields["bwId"].isNullOrBlank()
        }
        val deleteItems = v.items.filter {
            it.deleted && !it.fields["bwId"].isNullOrBlank() && it.fields[BW_DELETED].isNullOrBlank()
        }
        val restoreItems = v.items.filter {
            !it.deleted && !it.fields["bwId"].isNullOrBlank() && it.fields[BW_DELETED] == "1"
        }
        val updateItems = v.items.filter {
            !it.deleted && (it.type == "password" || it.type == "note") &&
                !it.fields["bwId"].isNullOrBlank() && !it.fields[BW_DIRTY].isNullOrBlank() && it.fields[BW_DELETED] != "1"
        }
        if (newItems.isEmpty() && deleteItems.isEmpty() && restoreItems.isEmpty() && updateItems.isEmpty()) {
            // 空推送也必须走统一释放，不能把排队的 Bitwarden 请求或待补推卡住
            releaseBwRequest()
            onDone?.invoke(null)
            return
        }
        val session = authGeneration
        val epoch = bwSessionEpoch
        bwPushing = true
        scope.launch {
            var err: String? = null
            try {
                val server = Prefs.bwServer(appContext)
                val deviceId = Prefs.bwDevice(appContext)
                val key = Prefs.bwUserKey(appContext) ?: throw Exception("会话数据失效，请重新登录 Bitwarden")
                var refresh = Prefs.bwRefresh(appContext) ?: throw Exception("会话数据失效，请重新登录 Bitwarden")
                val doneParts = mutableListOf<String>()
                var failMsg: String? = null

                // 1) 删除：本地已删除的带 bwId 条目 → Bitwarden 回收站
                val deleteIds = deleteItems.mapNotNull { it.fields["bwId"] }
                if (deleteIds.isNotEmpty()) {
                    val res = withContext(Dispatchers.IO) {
                        com.passvault.app.bitwarden.BwImport.deleteCiphers(server, deviceId, refresh, deleteIds)
                    }
                    res.newRefresh?.let { refresh = it; if (bwSessionMayBeWritten(epoch, bwSessionEpoch)) Prefs.setBwRefresh(appContext, it) }
                    if (!bwSessionMayBeWritten(epoch, bwSessionEpoch)) {
                        err = "已退出 Bitwarden，推送结果未写回本地"
                        return@launch
                    }
                    if (session != authGeneration) {
                        err = "已锁定，推送结果未写回本地"
                        bwStatus = err
                        return@launch
                    }
                    res.deletedIds.forEach { id ->
                        v.items.firstOrNull { it.fields["bwId"] == id }?.fields?.put(BW_DELETED, "1")
                    }
                    if (res.deletedIds.isNotEmpty()) doneParts += "已删除 ${res.deletedIds.size} 条"
                    if (res.failed.isNotEmpty()) {
                        failMsg = "Bitwarden 删除失败：" + res.failed.values.first()
                        res.failed.forEach { (id, m) -> AppLog.log("bw", "删除 Bitwarden 条目 $id 失败：$m") }
                    }
                }

                // 2) 恢复：本地从回收站恢复、Bitwarden 还在回收站里的条目
                val restoreIds = restoreItems.mapNotNull { it.fields["bwId"] }
                if (restoreIds.isNotEmpty()) {
                    val res = withContext(Dispatchers.IO) {
                        com.passvault.app.bitwarden.BwImport.restoreCiphers(server, deviceId, refresh, restoreIds)
                    }
                    res.newRefresh?.let { refresh = it; if (bwSessionMayBeWritten(epoch, bwSessionEpoch)) Prefs.setBwRefresh(appContext, it) }
                    if (!bwSessionMayBeWritten(epoch, bwSessionEpoch)) {
                        err = "已退出 Bitwarden，推送结果未写回本地"
                        return@launch
                    }
                    if (session != authGeneration) {
                        err = "已锁定，推送结果未写回本地"
                        bwStatus = err
                        return@launch
                    }
                    res.restoredIds.forEach { id ->
                        v.items.firstOrNull { it.fields["bwId"] == id }?.fields?.remove(BW_DELETED)
                    }
                    if (res.restoredIds.isNotEmpty()) doneParts += "已恢复 ${res.restoredIds.size} 条"
                    if (res.failed.isNotEmpty()) {
                        failMsg = failMsg ?: ("Bitwarden 恢复失败：" + res.failed.values.first())
                        res.failed.forEach { (id, m) -> AppLog.log("bw", "恢复 Bitwarden 条目 $id 失败：$m") }
                    }
                }

                // 3) 修改：本地改过的登录 / 笔记 → PUT /api/ciphers/{id}
                if (updateItems.isNotEmpty()) {
                    // 记下推送前的 bwDirty 标记值：推送期间用户又改了这一条，标记会变，成功后不能清掉它
                    // （否则第二次修改就漏推了）。标记没变才清，变了留给下一轮补推。
                    val dirtyMarkers = updateItems.associate { it.fields["bwId"] to it.fields[BW_DIRTY] }
                    val res = withContext(Dispatchers.IO) {
                        com.passvault.app.bitwarden.BwImport.updateCiphers(server, deviceId, key, refresh, updateItems)
                    }
                    res.newRefresh?.let { refresh = it; if (bwSessionMayBeWritten(epoch, bwSessionEpoch)) Prefs.setBwRefresh(appContext, it) }
                    if (!bwSessionMayBeWritten(epoch, bwSessionEpoch)) {
                        err = "已退出 Bitwarden，推送结果未写回本地"
                        return@launch
                    }
                    if (session != authGeneration) {
                        err = "已锁定，推送结果未写回本地"
                        bwStatus = err
                        return@launch
                    }
                    res.updatedIds.forEach { id ->
                        val it = v.items.firstOrNull { it.fields["bwId"] == id } ?: return@forEach
                        if (it.fields[BW_DIRTY] == dirtyMarkers[id]) it.fields.remove(BW_DIRTY)
                    }
                    if (res.updatedIds.isNotEmpty()) doneParts += "已更新 ${res.updatedIds.size} 条"
                    if (res.failed.isNotEmpty()) {
                        failMsg = failMsg ?: ("Bitwarden 更新失败：" + res.failed.values.first())
                        res.failed.forEach { (id, m) -> AppLog.log("bw", "更新 Bitwarden 条目 $id 失败：$m") }
                    }
                }

                // 4) 新增：没有 bwId 的密码 / 笔记 → POST /api/ciphers
                if (newItems.isNotEmpty()) {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            com.passvault.app.bitwarden.BwImport.pushNew(server, deviceId, key, refresh, newItems)
                        }
                        // 刷新令牌已在服务端轮换：先落盘，再判会话。锁屏也不能丢，否则旧 token 已失效。
                        result.newRefresh?.let { if (bwSessionMayBeWritten(epoch, bwSessionEpoch)) Prefs.setBwRefresh(appContext, it) }
                        if (!bwSessionMayBeWritten(epoch, bwSessionEpoch)) {
                            err = "已退出 Bitwarden，推送结果未写回本地"
                            return@launch
                        }
                        // 推送期间锁屏：远端已经写入，但本地不应再修改内存/状态；下次拉取会按内容认领
                        if (session != authGeneration) {
                            err = "已锁定，推送结果未写回本地"
                            bwStatus = err
                            return@launch
                        }
                        for ((itemId, cipherId) in result.pushedIds) {
                            v.items.find { it.id == itemId }?.let {
                                it.fields["bwId"] = cipherId
                            }
                        }
                        if (result.pushedIds.isNotEmpty()) doneParts += "已推送 ${result.pushedIds.size} 条"
                    } catch (e: com.passvault.app.bitwarden.BwImport.PartialPushException) {
                        // 刷新令牌已在服务端轮换：先落盘，再判会话
                        e.result.newRefresh?.let { if (bwSessionMayBeWritten(epoch, bwSessionEpoch)) Prefs.setBwRefresh(appContext, it) }
                        if (!bwSessionMayBeWritten(epoch, bwSessionEpoch)) {
                            err = "已退出 Bitwarden，推送结果未写回本地"
                            return@launch
                        }
                        if (session != authGeneration) {
                            err = "已锁定，推送结果未写回本地"
                            bwStatus = err
                            return@launch
                        }
                        e.result.pushedIds.forEach { (itemId, cipherId) ->
                            v.items.find { it.id == itemId }?.apply {
                                fields["bwId"] = cipherId
                            }
                        }
                        failMsg = failMsg ?: (e.message ?: e.toString())
                        err = e.message ?: e.toString()
                    }
                }

                dataVersion++
                bwStatus = when {
                    failMsg != null && doneParts.isEmpty() -> "推送到 Bitwarden 失败：$failMsg"
                    failMsg != null -> doneParts.joinToString(" · ") + " · $failMsg"
                    doneParts.isNotEmpty() -> doneParts.joinToString(" · ") + "（Bitwarden）"
                    else -> bwStatus
                }
                persist()
            } catch (e: CancellationException) {
                err = e.message ?: "操作已取消"
                throw e
            } catch (e: Exception) {
                err = e.message ?: e.toString()
                bwStatus = "推送到 Bitwarden 失败：$err"
            } finally {
                bwPushing = false
                // 统一释放：有等待中的请求时由下一个持锁者释放后再补推，pending 不丢
                releaseBwRequest()
                onDone?.invoke(err)
            }
        }
    }

    fun syncNow(silent: Boolean = false, force: Boolean = false, onDone: ((String?) -> Unit)? = null) {
        if (syncing) {
            onDone?.invoke("正在同步中")
            return
        }
        val pwChars = masterPassword
        if (pwChars == null) {
            onDone?.invoke("未解锁")
            return
        }
        // KDBX 的 kotpass API 需要字符串；只做一次临时转换，长期存储仍是 CharArray
        val pw = pwChars.concatToString()
        // 同步库密码：加密 WebDAV 上的 KDBX，和本机主密码分开；未设置时先沿用主密码（老版本兼容）
        var dbPw = Prefs.syncPass(appContext)
        val session = authGeneration
        val wipe = wipeEpoch
        lastSyncAttemptAt = System.currentTimeMillis()
        syncing = true
        syncStatus = "同步中…"
        val syncStart = System.currentTimeMillis()
        AppLog.log("sync", "开始同步（dir=" + Prefs.davDir(appContext) + "）")
        scope.launch {
            var err: String? = null
            try {
                val dav = davClient() ?: throw Exception("未配置 WebDAV")
                // 主格式：passvault.kdbx（KeePass 兼容）；旧 vault.bin 自动迁移为 KDBX（旧文件保留作备份）
                var remoteFile = withContext(Dispatchers.IO) { dav.getKdbx() }
                val remoteBytes = remoteFile?.bytes
                AppLog.log("sync", if (remoteBytes == null) "远端无 KDBX，准备新建" else "远端 KDBX ${remoteBytes.size} 字节")
                var remote: Vault? = null
                var remoteSkippedIds: Set<String> = emptySet()
                if (remoteBytes != null) {
                    if (dbPw.isNullOrBlank()) {
                        // 老版本：远端用主密码加密 → 自动迁移成同步库密码
                        val decoded = try {
                            withContext(Dispatchers.IO) { KdbxVault.decodeResult(remoteBytes, pw) }
                        } catch (e: KdbxVault.KdbxBadPassword) {
                            throw Exception("请先在设置里填写「同步库密码」（WebDAV 上数据库的密码）")
                        }
                        remote = decoded.vault
                        remoteSkippedIds = decoded.skippedIds
                        dbPw = pw
                        if (wipeMayWritePrefs(wipe, wipeEpoch)) Prefs.setSyncPass(appContext, pw)
                    } else {
                        val decoded = try {
                            withContext(Dispatchers.IO) { KdbxVault.decodeResult(remoteBytes, dbPw!!) }
                        } catch (e: KdbxVault.KdbxBadPassword) {
                            throw Exception("同步库密码不正确，请到设置里修改（或用「从 WebDAV 导入」解一次）")
                        }
                        remote = decoded.vault
                        remoteSkippedIds = decoded.skippedIds
                    }
                } else {
                    val legacyBytes = withContext(Dispatchers.IO) { dav.get() }
                    if (legacyBytes != null) {
                        remote = try {
                            vaultJson.decodeFromString<Vault>(VaultCrypto.decrypt(pw, legacyBytes))
                        } catch (e: VaultCrypto.BadPasswordException) {
                            if (!force) throw e
                            null
                        }
                    } else {
                        withContext(Dispatchers.IO) { dav.mkcol() }
                    }
                }
                if (dbPw.isNullOrBlank()) {
                    // 远端还没有数据库：用主密码初始化同步库密码，之后可在设置里改成所有设备共用的固定密码
                    dbPw = pw
                    if (wipeMayWritePrefs(wipe, wipeEpoch)) Prefs.setSyncPass(appContext, pw)
                }
                // 期间已锁定或换了会话：这次同步结果作废，不能写回内存/缓存
                if (session != authGeneration) return@launch
                val mergeSession = SyncMergeSession(VaultStore.readBaseHashes(appContext))
                var merged = mergeSession.merge(vault ?: Vault(), remote, skippedRemoteIds = remoteSkippedIds)
                if (remoteSkippedIds.isNotEmpty()) {
                    val kept = (vault?.items ?: emptyList()).count { it.id in remoteSkippedIds }
                    if (kept > 0) {
                        AppLog.log("sync", "远端有 ${remoteSkippedIds.size} 条无法解析的条目，本地对应 $kept 条保持原样未删除")
                        syncStatus = "同步完成，但远端有 ${remoteSkippedIds.size} 条损坏条目未处理（详见日志）"
                    }
                }
                var generation = ++stateGeneration
                vault = merged
                writeCache(pwChars, vaultJson.encodeToString(Vault.serializer(), merged), generation, session)
                gcNoteFiles(merged)
                // 先冻结快照，再在 IO 线程编码：编码期间主线程继续编辑也不会污染上传内容
                var snapshot = merged.snapshot()
                // 只比较条目本身：rev/updatedAt 每次合并都会变，比较整份 JSON 会导致每次都重传
                var needPut = remote == null || comparableItems(snapshot) != comparableItems(remote)
                AppLog.log("sync", "合并完成：local=" + (vault?.items?.size ?: 0) + " remote=" + (remote?.items?.size ?: 0) + " merged=" + merged.items.size + " needPut=" + needPut)
                var retries = 0
                while (needPut) {
                    try {
                        withContext(Dispatchers.IO) {
                            dav.putKdbx(
                                KdbxVault.encode(snapshot, dbPw),
                                ifMatch = remoteFile?.etag,
                                ifUnmodifiedSince = remoteFile?.lastModified,
                                createOnly = remoteFile == null,
                                // 123 云盘这类 GET 跳 CDN 的服务器拿不到 ETag：带上下载时的摘要，替换前按内容复核
                                expectedSha256 = remoteFile?.bytes?.let { sha256Hex(it) },
                            )
                        }
                        AppLog.log("sync", "已上传 KDBX")
                        break
                    } catch (e: DavException) {
                        // 别的设备刚好也写了：重新拉取、合并后重试（最多 2 次）
                        if (e.code != 412 || retries >= 2) throw e
                        retries++
                        AppLog.log("sync", "上传遇到 412，重新拉取合并后重试（$retries）")
                        remoteFile = withContext(Dispatchers.IO) { dav.getKdbx() }
                        var skipped: Set<String> = emptySet()
                        remote = if (remoteFile == null) null else withContext(Dispatchers.IO) {
                            val d = KdbxVault.decodeResult(remoteFile.bytes, dbPw)
                            skipped = d.skippedIds
                            d.vault
                        }
                        remoteSkippedIds = skipped
                        if (session != authGeneration) return@launch
                        // 412 重试用上一轮已参与合并的远端快照作为临时基线（由会话维护）：
                        // 不能把尚未上传的本地改动当共同祖先，也不能把刚重拉的远端新版本当基线。
                        merged = mergeSession.merge(vault ?: Vault(), remote, skippedRemoteIds = remoteSkippedIds)
                        generation = ++stateGeneration
                        vault = merged
                        writeCache(pwChars, vaultJson.encodeToString(Vault.serializer(), merged), generation, session)
                        gcNoteFiles(merged)
                        snapshot = merged.snapshot()
                        needPut = remote == null || comparableItems(snapshot) != comparableItems(remote)
                    }
                }
                // 远端现在与本快照一致：记下基线，供下次三方合并识别冲突。
                // 但会话已失效（锁定/清空数据）时不能写：本地缓存没有同步提交这份快照，
                // 基线一旦记成远端状态，下次解锁会把「本地未改的旧条目」误判成本地修改并回传。
                if (session == authGeneration) {
                    VaultStore.writeBaseHashes(appContext, baseHashes(snapshot))
                } else {
                    AppLog.log("sync", "会话已失效，跳过同步基线写入")
                }
                if (session == authGeneration) {
                    lastSyncAt = System.currentTimeMillis()
                    syncStatus = "已同步 · ${fmtTime(lastSyncAt)}"
                    AppLog.log("sync", "成功，用时 " + (lastSyncAt - syncStart) + "ms")
                }
            } catch (e: Exception) {
                err = e.message ?: e.toString()
                if (session == authGeneration) syncStatus = "同步失败：$err"
                AppLog.log("sync", "失败：$err", e)
            } finally {
                syncing = false
                if (session == authGeneration) {
                    if (syncPending) {
                        syncPending = false
                        if (unlocked) scheduleSync()
                    }
                    if (!silent) {
                        if (err == null) toast("同步成功 ✓") else toast("同步失败：$err")
                    }
                } else {
                    syncPending = false
                }
                onDone?.invoke(err)
            }
        }
    }

    /**
     * 比较用投影：KDBX 解码只删空串（保留 BOM/NBSP-only 字段）、给笔记补 isMarkdown=1，
     * 直接比较模型会把「仅这些派生差异」误判成有改动，导致每次同步都重传。
     * 过滤口径必须对齐 KdbxVault decode/encode：只忽略空串（NBSP/纯空格密码是有效内容）；
     * totpSecret 在 encode 用 JsText.isBlank 跳过（BOM/NBSP 算空白），这里同样忽略。
     */
    internal fun comparableItems(v: Vault): List<VaultItem> = v.items
        .sortedBy { it.id } // 远端按 KDBX 分组顺序，本地按 updatedAt，必须先归一化顺序
        .map { item ->
            val fields = item.fields.filterValues { it.isNotEmpty() }.toMutableMap()
            if (JsText.isBlank(fields["totpSecret"].orEmpty())) fields.remove("totpSecret")
            if (item.type == "note") fields["isMarkdown"] = "1"
            item.copy(fields = fields)
        }

    /** 稳定指纹：字段/标签/自定义字段排序后拼接 */
    internal fun itemFingerprint(item: VaultItem): String = buildString {
        append(item.type).append('|').append(item.title).append('|').append(item.favorite)
        append('|').append(item.deleted).append('|').append(item.noteOrder).append('|').append(item.createdAt)
        append('|').append(item.tags.sorted().joinToString(","))
        item.fields.toSortedMap().forEach { (k, v) -> append('|').append(k).append('=').append(v) }
        item.entries.sortedWith(compareBy({ it.key }, { it.value })).forEach {
            append("|e:").append(it.key).append('=').append(it.value).append(it.secret)
        }
    }

    /** 指纹摘要（不含明文），用于本地保存「上次同步基线」 */
    internal fun fingerprintHash(item: VaultItem): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(itemFingerprint(item).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    internal fun baseHashes(v: Vault): Map<String, String> =
        v.items.associate { it.id to fingerprintHash(it) }

    /** 条目正文指纹（去掉冲突标记、历史和时间戳），用于识别「同一份内容的冲突副本」 */
    internal fun conflictBodyHash(item: VaultItem): String = fingerprintHash(
        item.copy(
            title = "",
            favorite = false,
            deleted = false,
            createdAt = 0,
            updatedAt = 0,
            fields = item.fields.filterKeys { it != CONFLICT_OF && it != "history" }.toMutableMap(),
        ),
    )

    /**
     * 同步合并会话：维护「上一轮已拉取并参与合并的远端快照」作为下一次 412 重试的临时基线。
     * 首轮使用持久化基线；重试时不能把当前本地合并结果（含未上传本地修改/冲突副本）
     * 当成共同祖先，也不能把刚重拉的远端新版本当基线，否则会误删本地新增或漏掉远端修改。
     */
    internal class SyncMergeSession(persistedBase: Map<String, String>) {
        private var base: Map<String, String> = persistedBase

        fun merge(local: Vault, remote: Vault?, skippedRemoteIds: Set<String> = emptySet()): Vault {
            val merged = if (remote != null) {
                App.mergeVaults(local, remote, base, skippedRemoteIds = skippedRemoteIds).first
            } else {
                local
            }
            // 下一轮重试的基线：本轮已拉取并参与合并的远端快照
            if (remote != null) base = App.baseHashes(remote)
            return merged
        }
    }

    /**
     * 三方合并：base 是上次成功同步时的条目指纹。
     * 只有双方都改过的同一条目才算冲突；冲突时保留胜者，并把败者复制成「冲突副本」，
     * 不再按墙钟静默丢掉一边。没有基线（首次同步/导入）时退回按 updatedAt 取新。
     *
     * skippedRemoteIds 是远端 KDBX 里解析失败被丢弃的条目 id：对这些 id 而言「远端没有」
     * 不代表「远端已删除」，本地对应条目必须原样保留——否则一次附件落盘失败就会把
     * 本地条目当删除清掉，还会随上传传播到其他设备。
     */
    fun mergeVaults(
        local: Vault,
        remote: Vault,
        base: Map<String, String> = emptyMap(),
        skippedRemoteIds: Set<String> = emptySet(),
    ): Pair<Vault, Boolean> {
        val localMap = local.items.associateBy { it.id }
        val remoteMap = remote.items.associateBy { it.id }
        // 远端库与同步基线毫无交集：WebDAV 上已是另一个库（换了服务器/目录，或远端库被重置/替换），
        // 旧基线不能用来判定「远端删除」——否则本地未改条目会被整批清掉并上传覆盖远端。
        // 保数据优先：按首次合并（无基线）处理。
        val effectiveBase =
            if (base.isNotEmpty() && remoteMap.isNotEmpty() && remoteMap.keys.none { it in base }) emptyMap() else base
        val ids = LinkedHashSet<String>().apply {
            addAll(localMap.keys)
            addAll(remoteMap.keys)
        }
        val out = mutableListOf<VaultItem>()
        var localAhead = false

        fun isConflictCopyOf(item: VaultItem, winnerId: String, loser: VaultItem): Boolean =
            item.id != winnerId && item.fields[CONFLICT_OF] == winnerId && conflictBodyHash(item) == conflictBodyHash(loser)

        fun addConflictCopy(loser: VaultItem, winnerId: String) {
            // 上传失败后重试、或 412 后重新合并时，同一份败者内容会再次冲突。
            // 已经有内容相同的副本就不再复制，否则每重试一次就多一条重复的「冲突副本」。
            if (local.items.any { isConflictCopyOf(it, winnerId, loser) } || out.any { isConflictCopyOf(it, winnerId, loser) }) return
            val copy = loser.copy(
                id = java.util.UUID.randomUUID().toString(),
                title = loser.title + " (冲突副本 " +
                    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date()) + ")",
                favorite = false,
                deleted = false,
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                tags = loser.tags.toList(),
                fields = LinkedHashMap(loser.fields),
                entries = loser.entries.map { it.copy() }.toMutableList(),
            )
            copy.fields[CONFLICT_OF] = winnerId
            com.passvault.app.data.History.stripNonPassword(copy.fields)
            out += copy
        }

        for (id in ids) {
            val l = localMap[id]
            val r = remoteMap[id]
            val b = effectiveBase[id]
            if (l == null && r == null) continue
            if (l == null) {
                // 本地没有：本地删除，或远端新增
                if (b != null && r != null && fingerprintHash(r) == b) continue // 本地删除，远端未改 → 保持删除
                if (r != null) out += r // 远端新增/编辑（编辑优先于删除）
                continue
            }
            if (r == null) {
                // 远端解析失败被跳过的条目：远端状态未知，本地原样保留，既不当删除也不上传覆盖
                if (id in skippedRemoteIds) { out += l; continue }
                // 远端没有：远端删除，或本地新增
                if (b != null && fingerprintHash(l) == b) { localAhead = true; continue } // 远端删除，本地未改 → 跟随删除
                localAhead = true
                out += l
                continue
            }
            val lf = fingerprintHash(l)
            val rf = fingerprintHash(r)
            if (lf == rf) { out += l; continue }
            if (b == null) {
                // 没有基线：保持旧行为，按 updatedAt 取新（同秒按指纹收敛）
                when {
                    l.updatedAt > r.updatedAt -> { out += l; localAhead = true }
                    l.updatedAt < r.updatedAt -> out += r
                    lf > rf -> { out += l; localAhead = true }
                    else -> out += r
                }
                continue
            }
            val lChanged = lf != b
            val rChanged = rf != b
            when {
                lChanged && !rChanged -> { out += l; localAhead = true }
                !lChanged && rChanged -> out += r
                !lChanged && !rChanged -> out += l
                else -> when {
                    l.deleted && r.deleted -> out += if (l.updatedAt >= r.updatedAt) l else r
                    l.deleted -> out += r // 删除 vs 编辑：编辑优先，避免内容丢失
                    r.deleted -> out += l
                    else -> {
                        val (winner, loser) = if (l.updatedAt >= r.updatedAt) l to r else r to l
                        out += winner
                        addConflictCopy(loser, winner.id)
                        localAhead = true
                    }
                }
            }
        }
        val merged = Vault(
            rev = maxOf(local.rev, remote.rev) + 1,
            updatedAt = System.currentTimeMillis(),
            items = out.sortedByDescending { it.updatedAt }.toMutableList(),
        )
        return merged to localAhead
    }

    // ---------- 生物识别解锁 ----------

    /** 当前设备可用的最强认证等级；0 表示没有可用的生物识别 */
    private fun biometricLevel(): Int {
        val bm = BiometricManager.from(appContext)
        if (bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS) {
            return BiometricManager.Authenticators.BIOMETRIC_STRONG
        }
        if (bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS) {
            return BiometricManager.Authenticators.BIOMETRIC_WEAK
        }
        return 0
    }

    private fun bioBlobBytes(): ByteArray? = Prefs.bioBlob(appContext)?.let {
        runCatching { Base64.decode(it, Base64.DEFAULT) }.getOrNull()
    }

    fun canBiometricUnlock(): Boolean {
        val blob = bioBlobBytes()
        return biometricLevel() != 0 && Prefs.biometric(appContext) && blob != null && KeystoreBox.isBioBlob(blob)
    }

    /** 已开启的凭据是否为兼容模式（设备无法创建绑定认证的密钥，生物识别只作界面门禁） */
    fun biometricCompatMode(): Boolean = bioBlobBytes()?.let { KeystoreBox.modeOf(it) == BioMode.PLAIN } == true

    /** 按设备实际可用的生物识别等级生成 Prompt：只有弱生物识别时显式允许弱认证 */
    private fun bioPromptInfo(title: String, subtitle: String, level: Int): BiometricPrompt.PromptInfo {
        val builder = BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle(subtitle)
        if (level == BiometricManager.Authenticators.BIOMETRIC_WEAK) {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        }
        return builder.setNegativeButtonText("取消").build()
    }

    fun biometricUnlock(activity: FragmentActivity, onDone: (String?) -> Unit) {
        val level = biometricLevel()
        if (level == 0) {
            onDone("设备没有可用的生物识别，请用主密码解锁")
            return
        }
        val blob = bioBlobBytes()
        val mode = blob?.let { KeystoreBox.modeOf(it) }
        if (blob == null || mode == null) {
            Prefs.setBioBlob(appContext, null)
            Prefs.setBiometric(appContext, false)
            onDone("生物识别数据版本过旧，请用主密码解锁后重新开启")
            return
        }
        val pair = try {
            KeystoreBox.bioDecryptCipher(blob)
        } catch (e: Exception) {
            AppLog.log("bio", "读取生物识别凭据失败：" + AppLog.chain(e))
            Prefs.setBioBlob(appContext, null)
            Prefs.setBiometric(appContext, false)
            onDone("生物识别数据失效，请用主密码解锁后重新开启")
            return
        }
        val (cipher, ciphertext) = pair
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    try {
                        val bytes = if (mode == BioMode.PLAIN) {
                            // 兼容模式：密钥不绑定认证，生物识别通过后再解密
                            KeystoreBox.plainDecrypt(blob)
                        } else {
                            val c = result.cryptoObject?.cipher ?: throw Exception("生物识别未返回解密结果")
                            c.doFinal(ciphertext)
                        }
                        val pw = String(bytes, Charsets.UTF_8)
                        bytes.fill(0)
                        unlockWithPassword(pw, onDone)
                    } catch (e: Exception) {
                        AppLog.log("bio", "生物识别解密失败：" + AppLog.chain(e))
                        Prefs.setBioBlob(appContext, null)
                        Prefs.setBiometric(appContext, false)
                        KeystoreBox.wipeBio()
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
        val info = bioPromptInfo("解锁 PassVault", "验证生物识别以打开保险库", level)
        if (cipher == null) prompt.authenticate(info) else prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    /**
     * 解锁状态下启用生物识别：优先用绑定 BIOMETRIC_STRONG 的密钥，每次解密都需要认证；
     * 设备创建不了绑定认证的密钥（root / 解锁引导后常见）时降级为兼容模式（生物识别只作界面门禁）。
     */
    fun enableBiometric(activity: FragmentActivity, onDone: (String?) -> Unit) {
        val pw = masterPassword?.concatToString() ?: run { onDone("请先解锁"); return }
        val level = biometricLevel()
        if (level == 0) {
            AppLog.log("bio", "设备没有可用的生物识别（未录入或没有传感器）")
            onDone("设备没有可用的生物识别，请先在系统设置里录入指纹或人脸")
            return
        }
        val (cipher, mode) = try {
            KeystoreBox.bioEncryptCipher(strongAvailable = level == BiometricManager.Authenticators.BIOMETRIC_STRONG)
        } catch (e: Exception) {
            AppLog.log("bio", "创建生物识别密钥失败：" + AppLog.chain(e))
            onDone("无法创建生物识别密钥：${e.message}")
            return
        }
        AppLog.log("bio", "生物识别密钥已创建：mode=$mode")
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    try {
                        val c = result.cryptoObject?.cipher ?: cipher
                        val blob = KeystoreBox.bioWrap(c, pw.toByteArray(Charsets.UTF_8), mode)
                        Prefs.setBioBlob(appContext, Base64.encodeToString(blob, Base64.NO_WRAP))
                        Prefs.setBiometric(appContext, true)
                        onDone(null)
                    } catch (e: Exception) {
                        AppLog.log("bio", "保存生物识别凭据失败：" + AppLog.chain(e))
                        onDone("开启失败：${e.message}")
                    }
                }

                override fun onAuthenticationError(code: Int, msg: CharSequence) {
                    if (code != BiometricPrompt.ERROR_NEGATIVE_BUTTON && code != BiometricPrompt.ERROR_USER_CANCELED) {
                        onDone(msg.toString())
                    }
                }
            }
        )
        val info = bioPromptInfo("开启生物识别解锁", "验证指纹 / 人脸以保存解锁凭据", level)
        if (mode == BioMode.PLAIN) prompt.authenticate(info) else prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    fun disableBiometric() {
        Prefs.setBiometric(appContext, false)
        Prefs.setBioBlob(appContext, null)
        KeystoreBox.wipeBio()
    }

    // ---------- 导入导出 ----------

    fun cacheBytes(): ByteArray? = VaultStore.readCache(appContext)

    fun importBytes(bytes: ByteArray, password: String, onDone: (String?) -> Unit) {
        val session = authGeneration
        scope.launch {
            try {
                // 格式自适应：KDBX / Bitwarden JSON / CSV / 旧 .pvault（解密与解析都放 IO）
                var skippedCount = 0
                val remote: Vault = withContext(Dispatchers.IO) {
                    when {
                        KdbxVault.isKdbx(bytes) -> {
                            val d = KdbxVault.decodeResult(bytes, password)
                            skippedCount = d.skippedIds.size
                            d.vault
                        }
                        Interop.looksLikeJson(bytes) -> {
                            val imported = Interop.importBitwardenJsonExt(String(bytes))
                            skippedCount = imported.skipped
                            Vault(items = imported.items.toMutableList())
                        }
                        Interop.looksLikeCsv(bytes) -> Vault(items = Interop.importCsv(String(bytes)).toMutableList())
                        else -> Interop.parsePvaultJson(VaultCrypto.decrypt(password, bytes))
                    }
                }
                if (remote.items.isEmpty()) throw Exception("未从文件中解析出任何条目")
                remote.items.forEach { it.sanitizeInPlace() }
                val local = vault ?: Vault()
                // 导入的文件不是同步对端，不能拿「上次同步基线」做三方合并：
                // 旧备份里改过的条目会被当成远端修改，本地只要没再改过就会被整条覆盖成旧版本。
                // 没有基线时按 updatedAt 取新，旧备份只会补回本地缺的条目。
                // 导入期间锁屏：不要把解密后的导入数据挂回内存
                if (session != authGeneration) {
                    onDone("已锁定，导入结果已丢弃")
                    return@launch
                }
                val merged = mergeVaults(local, remote).first
                vault = merged
                gcNoteFiles(merged)
                persist()
                onDone(if (skippedCount > 0) "已导入，但有 $skippedCount 条损坏条目被跳过（详见日志）" else null)
            } catch (e: Exception) {
                onDone(e.message ?: "导入失败")
            }
        }
    }

    /** 导出 KDBX（KeePass 兼容，需已解锁）。须在主线程调用：先冻结快照，再去 IO 线程编码 */
    suspend fun exportKdbxBytes(): ByteArray? {
        val pw = masterPassword?.concatToString() ?: return null
        // 编码期间主线程还能继续编辑：必须编码快照，不能直接遍历可变的 vault
        val snapshot = vault?.snapshot() ?: return null
        return withContext(Dispatchers.IO) { KdbxVault.encode(snapshot, pw) }
    }

    /** 须在主线程调用：在主线程遍历 vault 生成文本，避免和编辑并发读写同一个列表 */
    fun exportJsonText(): String? = vault?.let { Interop.exportBitwardenJson(it.snapshot()) }

    fun exportCsvText(): String? = vault?.let { Interop.exportCsv(it.snapshot()) }

    /** 修改主密码：用旧密码校验本地缓存后，用新密码重新加密落盘；落盘确认成功才切换内存里的主密码 */
    fun changePassword(old: String, new: String, onDone: (String?) -> Unit) {
        if (new.length < 6) {
            onDone("新主密码至少 6 位")
            return
        }
        val session = authGeneration
        scope.launch {
            try {
                val cache = VaultStore.readCache(appContext)
                if (cache != null) withContext(Dispatchers.IO) { VaultCrypto.decrypt(old, cache) } // 校验旧密码（PBKDF2 放 IO）
                if (session != authGeneration) { onDone("会话已失效，请重新解锁后再试"); return@launch }
                // 新缓存必须真的用新密码写成功，再切换主密码；否则下次解锁会出现「提示成功却打不开」。
                // 写盘期间若有新的编辑（代次变化），旧快照不能落盘，就基于最新数据重写一次。
                var committed = false
                var attempts = 0
                while (!committed && attempts < 3 && session == authGeneration) {
                    attempts++
                    val v = vault ?: throw Exception("未解锁")
                    val json = vaultJson.encodeToString(Vault.serializer(), v)
                    val generation = ++stateGeneration
                    committed = withContext(Dispatchers.IO) {
                        VaultStore.writeCacheIf(appContext, VaultCrypto.encrypt(new.toCharArray(), json)) {
                            generation == stateGeneration && session == authGeneration
                        }
                    }
                }
                if (!committed) {
                    if (session == authGeneration) onDone("修改失败：本地保存未完成，请稍后重试")
                    else onDone("会话已失效，请重新解锁后再试")
                    return@launch
                }
                setMasterPassword(new)
                disableBiometric() // 旧 blob 里包的是旧密码，需要用新密码重新开启
                if (davConfigured() && Prefs.autosync(appContext)) syncNow(silent = true, force = true)
                onDone(null)
            } catch (e: Exception) {
                onDone(if (e is VaultCrypto.BadPasswordException) "当前主密码不正确" else e.message ?: "修改失败")
            }
        }
    }

    /**
     * 用「远端 KDBX 的主密码」解密 WebDAV 上的保险库，合并到本机，再用本机主密码重新上传。
     * 解决两台设备主密码不一致时的导入问题。
     */
    fun importRemoteWithPassword(remotePw: String, onDone: (String?) -> Unit) {
        val localPw = masterPassword ?: run { onDone("未解锁"); return }
        val session = authGeneration
        val wipe = wipeEpoch
        scope.launch {
            try {
                val dav = davClient() ?: throw Exception("未配置 WebDAV")
                syncStatus = "正在从 WebDAV 导入…"
                val remoteFile = withContext(Dispatchers.IO) { dav.getKdbx() }
                    ?: throw Exception("WebDAV 上没有保险库文件")
                val remote = withContext(Dispatchers.IO) { KdbxVault.decode(remoteFile.bytes, remotePw) }
                if (session != authGeneration) { onDone("会话已变更，操作已取消"); return@launch }
                // 真正打开远端的是 remotePw：上传必须用它，并同步更新本机保存的同步库密码
                val dbPw = remotePw
                val local = vault ?: Vault()
                val base = VaultStore.readBaseHashes(appContext)
                val merged = mergeVaults(local, remote, base).first
                val generation = ++stateGeneration
                vault = merged
                val json = vaultJson.encodeToString(Vault.serializer(), merged)
                writeCache(localPw, json, generation, session)
                val snapshot = merged.snapshot()
                withContext(Dispatchers.IO) {
                    dav.putKdbx(
                        KdbxVault.encode(snapshot, dbPw),
                        ifMatch = remoteFile.etag,
                        ifUnmodifiedSince = remoteFile.lastModified,
                    )
                }
                // 上传已成功：远端现在就是 dbPw 加密的，锁定但未清空时仍要记住这个密码；清空后不再写回
                if (wipeMayWritePrefs(wipe, wipeEpoch)) Prefs.setSyncPass(appContext, dbPw)
                if (session != authGeneration) { onDone("会话已变更，操作已取消"); return@launch }
                VaultStore.writeBaseHashes(appContext, baseHashes(snapshot))
                dataVersion++
                lastSyncAt = System.currentTimeMillis()
                syncStatus = "已导入并合并 · ${fmtTime(lastSyncAt)}"
                onDone(null)
            } catch (e: KdbxVault.KdbxBadPassword) {
                onDone("远端主密码不正确")
            } catch (e: Exception) {
                onDone(e.message ?: "导入失败")
            }
        }
    }

    /**
     * 设置/修改「同步库密码」：用当前同步库密码（或主密码）确认能打开远端后，
     * 用新密码重新加密上传，并保存到本机。
     */
    fun changeSyncPassword(newPw: String, onDone: (String?) -> Unit) {
        if (newPw.length < 6) { onDone("同步库密码至少 6 位"); return }
        val localPw = masterPassword ?: run { onDone("未解锁"); return }
        val session = authGeneration
        val wipe = wipeEpoch
        scope.launch {
            try {
                val dav = davClient() ?: throw Exception("未配置 WebDAV")
                val remoteFile = withContext(Dispatchers.IO) { dav.getKdbx() }
                if (remoteFile != null) {
                    val remoteBytes = remoteFile.bytes
                    // 依次尝试：新密码（新设备首次填写）→ 已保存的同步库密码 → 本机主密码（老版本）
                    val oldPw = Prefs.syncPass(appContext)
                    val candidates = listOf(newPw, oldPw, localPw.concatToString()).filterNotNull().distinct()
                    val decoded = withContext(Dispatchers.IO) {
                        candidates.firstNotNullOfOrNull { pw ->
                            try {
                                pw to KdbxVault.decode(remoteBytes, pw)
                            } catch (_: KdbxVault.KdbxBadPassword) {
                                null
                            }
                        }
                    }
                    if (decoded == null) {
                        onDone("这个密码打不开远端数据库，请确认后重试（或用「从 WebDAV 导入」）")
                        return@launch
                    }
                    if (session != authGeneration) { onDone("会话已变更，操作已取消"); return@launch }
                    val (opener, remote) = decoded
                    val local = vault ?: Vault()
                    val merged = mergeVaults(local, remote, VaultStore.readBaseHashes(appContext)).first
                    if (opener == newPw && comparableItems(merged) == comparableItems(remote)) {
                        // 远端已经是这个密码且无需合并：直接保存，不重传
                        if (wipeMayWritePrefs(wipe, wipeEpoch)) Prefs.setSyncPass(appContext, newPw)
                        onDone(null)
                        return@launch
                    }
                    // 先合并并切换本机状态，再重传。合并结果要在上传前就交给界面：
                    // 上传期间（网络往返）用户还能继续编辑，上传完成后不能再拿旧快照回写，
                    // 否则这几秒里的新增/修改会凭空消失。
                    val generation = ++stateGeneration
                    vault = merged
                    dataVersion++
                    writeCache(localPw, vaultJson.encodeToString(Vault.serializer(), merged), generation, session)
                    val snapshot = merged.snapshot()
                    withContext(Dispatchers.IO) {
                        dav.putKdbx(
                            KdbxVault.encode(snapshot, newPw),
                            ifMatch = remoteFile.etag,
                            ifUnmodifiedSince = remoteFile.lastModified,
                        )
                    }
                    // 上传已成功：远端现在就是 newPw 加密的，锁定但未清空时仍要记住这个密码；清空后不再写回
                    if (wipeMayWritePrefs(wipe, wipeEpoch)) Prefs.setSyncPass(appContext, newPw)
                    if (session != authGeneration) { onDone("会话已变更，操作已取消"); return@launch }
                    VaultStore.writeBaseHashes(appContext, baseHashes(snapshot))
                    onDone(null)
                    return@launch
                }
                if (wipeMayWritePrefs(wipe, wipeEpoch)) Prefs.setSyncPass(appContext, newPw)
                onDone(null)
            } catch (e: Exception) {
                onDone(e.message ?: "保存失败")
            }
        }
    }

    /**
     * 保存 WebDAV 连接配置。连接目标（地址/账号/目录）变化时清空同步基线：
     * 旧基线属于旧的远端库，换了服务器/目录后再拿它判「远端删除」会把本地未改条目整批删掉。
     */
    fun setDavConfig(url: String, user: String, pass: String, dir: String) {
        val old = Prefs.davFields(Prefs.davUrl(appContext), Prefs.davUser(appContext), Prefs.davDir(appContext))
        val next = Prefs.davFields(url, user, dir)
        Prefs.setDav(appContext, url, user, pass, dir)
        if (next != old) {
            VaultStore.clearBaseHashes(appContext)
            AppLog.log("dav", "WebDAV 连接配置已变更，已清空同步基线")
        }
    }

    /** 清除 WebDAV 配置回纯本地模式：停掉待触发的自动同步并清空连接信息、同步库密码与同步基线 */
    fun clearDavConfig() {
        syncJob?.cancel()
        syncPending = false
        Prefs.clearDav(appContext)
        VaultStore.clearBaseHashes(appContext)
        syncStatus = idleSyncStatus()
        AppLog.log("dav", "已清除 WebDAV 配置，回到本地模式")
    }

    fun wipeLocal() {
        // 让在途 writeCache 的代次立即失效，避免清空后旧快照被写回
        stateGeneration++
        // 清空数据同样作废在途 Bitwarden 请求：完成后不能再把 refresh token / userKey 写回已清空的 Prefs
        bwSessionEpoch++
        // 作废在途同步/导入/改同步密码的偏好写回：完成后不能再把同步库密码写回已清空的 Prefs
        wipeEpoch++
        // 先锁定（清剪贴板定时器/会话/内存），再清 Prefs：lock() 会写剪贴板待清除记录，放在清空之前才不会留在清空后的设置里
        lock()
        VaultStore.clearCache(appContext)
        Prefs.wipe(appContext)
        bwSessionCache = null
        // 设置已清空：内存里的外观状态也回到默认，界面和 Prefs 保持一致
        themeColor = AppThemes.default.id
        themeMode = ThemeMode.System
        appIcon = LauncherIcons.default.id
        LauncherIcons.apply(appContext, appIcon)
        KeystoreBox.wipe()
        // 笔记图片/附件、运行日志、图标缓存也属于本机数据，一并清理
        AppLog.clear()
        runCatching { File(appContext.filesDir, "notes").deleteRecursively() }
        runCatching { File(appContext.filesDir, "logs").deleteRecursively() }
        runCatching { File(appContext.cacheDir, "favicons").deleteRecursively() }
        clearShareCache()
        com.passvault.app.data.NoteImages.clearMemory()
    }

    // ---------- Bitwarden 登录拉取 ----------

    var bwStatus by mutableStateOf("未登录")
    var bwPulling by mutableStateOf(false)
    /** 推送进行中 / 推送期间又有新条目需要补推（Bitwarden 同一时间只能有一个请求在刷新 token） */
    private var bwPushing = false
    private var bwPushPending = false
    /** Covers every operation that can refresh or use the Bitwarden session, including login. */
    private val bwRequestMutex = Mutex()

    private fun releaseBwRequest() {
        bwRequestMutex.unlock()
        if (bwPushPending && !bwRequestMutex.isLocked) {
            bwPushPending = false
            bwPushChanges()
        }
    }

    /** Bitwarden 登录状态机（仿 Monica LoginResult） */
    object BwLogin {
        /** 两步验证中间态：服务器接受主密码后的暂存（仅内存，不落盘） */
        var pendingTwoFactor: PendingTwoFactor? = null
    }

    /** 两步验证待验证状态（对应 Monica LoginResult.TwoFactorRequired，masterKey 仅存内存） */
    data class PendingTwoFactor(
        val server: String,
        val email: String,
        val passwordHash: String,
        val masterKey: ByteArray,
        val kdf: Int,
        val kdfIterations: Int,
        val providers: List<Int>,
    )

    /**
     * bwHasSession 的结果缓存。
     * 它要经 Keystore 解密两份凭据，一次要几毫秒；而列表每一行组合时都会问一次
     * （「🔗 已关联 Bitwarden」标记），登录过 Bitwarden 之后不能每次都解密。
     * 登录成功 / 退出 / 清空数据时置空失效。
     */
    @Volatile private var bwSessionCache: Boolean? = null

    /** Bitwarden 退出代次：bwLogout 递增，在途请求完成后不得把会话写回（锁库仍允许保存轮换后的 refresh token） */
    @Volatile private var bwSessionEpoch = 0L

    /** 是否有可用的已保存会话（可免主密码重新拉取） */
    fun bwHasSession(): Boolean {
        bwSessionCache?.let { return it }
        val ctx = appContext
        val v = Prefs.bwServer(ctx).isNotBlank() &&
            Prefs.bwEmail(ctx).isNotBlank() &&
            Prefs.bwUserKey(ctx) != null &&
            Prefs.bwRefresh(ctx) != null
        bwSessionCache = v
        return v
    }

    fun bwConfigured(): Boolean {
        val ctx = appContext
        return Prefs.bwServer(ctx).isNotBlank() && Prefs.bwEmail(ctx).isNotBlank()
    }

    /**
     * 第一步：主密码登录。服务器接受后进入 TwoFactor 状态（弹验证码对话框）。
     * passwordHash 暂存内存，验证码回来时无需重输主密码。
     */
    fun bwLogin(server: String, email: String, password: String, onDone: (String?) -> Unit) {
        if (server.isBlank() || email.isBlank() || password.isBlank()) {
            onDone("请填写服务器地址、邮箱和主密码")
            return
        }
        com.passvault.app.data.UrlPolicy.error(server)?.let {
            onDone(it)
            return
        }
        val session = authGeneration
        val epoch = bwSessionEpoch
        scope.launch {
            var err: String? = null
            var locked = false
            var masterKey: ByteArray? = null
            try {
                bwRequestMutex.lock()
                locked = true
                // 排队期间可能已锁屏 / 切换会话：获锁后重新确认，旧会话请求直接作废
                if (session != authGeneration) {
                    err = "已锁定，操作已取消"
                    return@launch
                }
                bwPulling = true
                bwStatus = "登录 Bitwarden…"
                val ctx = appContext
                val deviceId = Prefs.bwDevice(ctx)
                val client = com.passvault.app.bitwarden.BwClient(server)
                val pre = withContext(Dispatchers.IO) { client.prelogin(email) }
                com.passvault.app.bitwarden.BwImport.requirePbkdf2(pre.kdf)
                if (pre.kdfIterations < 1000 || pre.kdfIterations > 10_000_000) {
                    throw com.passvault.app.bitwarden.BwImport.BwImportException("KDF 迭代数异常：${pre.kdfIterations}")
                }
                val mk = com.passvault.app.bitwarden.BwCrypto.deriveMasterKey(password, email, pre.kdfIterations, pre.kdf)
                masterKey = mk
                val hash = com.passvault.app.bitwarden.BwCrypto.masterPasswordHash(mk, password, pre.kdf)
                try {
                    val (token, refresh) = withContext(Dispatchers.IO) { client.tokenPassword(email, hash, deviceId, null) }
                    // 无 2FA：直接拉取
                    val sync = withContext(Dispatchers.IO) { client.sync(token) }
                    val userKey = com.passvault.app.bitwarden.BwImport.unwrapUserKey(sync.profile.key, mk)
                    applyBwPull(sync, userKey, refresh, saveSession = true, session = session, epoch = epoch)
                    if (bwResponseMayUpdateVault(session, authGeneration) && bwSessionMayBeWritten(epoch, bwSessionEpoch)) {
                        Prefs.setBwAccount(ctx, server, email)
                    }
                } catch (e: com.passvault.app.bitwarden.BwClient.BwTwoFactorRequired) {
                    // 网络期间已锁屏：不能把主密钥重新挂回内存
                    if (session != authGeneration) {
                        mk.fill(0)
                        err = "已锁定，操作已取消"
                        return@launch
                    }
                    if (!bwSessionMayBeWritten(epoch, bwSessionEpoch)) {
                        mk.fill(0)
                        err = "已退出 Bitwarden，操作已取消"
                        return@launch
                    }
                    // 服务器接受主密码 → 进入两步验证状态（Monica 流程，masterKey 暂存内存）
                    BwLogin.pendingTwoFactor = PendingTwoFactor(server, email, hash, mk, pre.kdf, pre.kdfIterations, listOf(1))
                    bwStatus = "需要两步验证"
                }
            } catch (e: CancellationException) {
                err = e.message ?: "操作已取消"
                throw e
            } catch (e: com.passvault.app.bitwarden.BwClient.BwTwoFactorRequired) {
                // 理论上不会走到（内层已捕获），防御性保留
                bwStatus = "需要两步验证"
            } catch (e: Exception) {
                err = e.message ?: e.toString()
                bwStatus = "失败：$err"
            } finally {
                // 主密钥没有交给两步验证暂存时立即清零（成功、失败、取消、锁屏路径）
                val mk = masterKey
                if (mk != null && BwLogin.pendingTwoFactor?.masterKey !== mk) mk.fill(0)
                if (locked) {
                    bwPulling = false
                    releaseBwRequest()
                }
                onDone(err)
            }
        }
    }

    /** 触发向邮箱发送两步验证码（Monica sendTwoFactorEmailLogin） */
    fun bwSendEmailCode(onDone: (String?) -> Unit) {
        if (BwLogin.pendingTwoFactor == null) {
            onDone("请先登录")
            return
        }
        val session = authGeneration
        scope.launch {
            var err: String? = null
            var locked = false
            try {
                bwRequestMutex.lock()
                locked = true
                if (session != authGeneration) {
                    err = "已锁定，操作已取消"
                    return@launch
                }
                // 排队期间可能已锁屏（pendingTwoFactor 被清空）或重新登录：获锁后取当前暂存
                val pending = BwLogin.pendingTwoFactor ?: run {
                    err = "请先登录"
                    return@launch
                }
                bwPulling = true
                bwStatus = "正在发送邮箱验证码…"
                val deviceId = Prefs.bwDevice(appContext)
                withContext(Dispatchers.IO) {
                    com.passvault.app.bitwarden.BwClient(pending.server)
                        .requestEmailTwoFactorCode(pending.email, pending.passwordHash, deviceId)
                }
                bwStatus = "已发送邮箱验证码"
            } catch (e: CancellationException) {
                err = e.message ?: "操作已取消"
                throw e
            } catch (e: Exception) {
                err = e.message ?: e.toString()
                bwStatus = "发送失败：$err"
            } finally {
                if (locked) {
                    bwPulling = false
                    releaseBwRequest()
                }
                onDone(err)
            }
        }
    }

    /** 第二步：提交两步验证码（Monica loginWithTwoFactor） */
    fun bwSubmitTwoFactor(code: String, onDone: (String?) -> Unit) {
        if (BwLogin.pendingTwoFactor == null) { onDone("请先登录"); return }
        if (code.isBlank()) { onDone("请输入验证码"); return }
        val session = authGeneration
        val epoch = bwSessionEpoch
        scope.launch {
            var err: String? = null
            var locked = false
            try {
                bwRequestMutex.lock()
                locked = true
                if (session != authGeneration) {
                    err = "已锁定，操作已取消"
                    return@launch
                }
                // 排队期间可能已锁屏（pendingTwoFactor 被清空、主密钥被清零）：获锁后取当前暂存
                val pending = BwLogin.pendingTwoFactor ?: run {
                    err = "请先登录"
                    return@launch
                }
                bwPulling = true
                bwStatus = "正在验证…"
                val deviceId = Prefs.bwDevice(appContext)
                val client = com.passvault.app.bitwarden.BwClient(pending.server)
                val (token, refresh) = withContext(Dispatchers.IO) {
                    client.tokenPassword(pending.email, pending.passwordHash, deviceId, code)
                }
                // 需要主密钥解包用户密钥 → 重新派生（这里没有主密码原文，改用暂存 hash 不够）
                // 方案：tokenPassword 成功后 profile.key 用 pending 的主密钥解包——但主密钥未存。
                // 因此提交验证码时要求调用方保留 masterKey：由 BwLogin 暂存
                val sync = withContext(Dispatchers.IO) { client.sync(token) }
                val userKey = com.passvault.app.bitwarden.BwImport.unwrapUserKey(sync.profile.key, pending.masterKey)
                applyBwPull(sync, userKey, refresh, saveSession = true, session = session, epoch = epoch)
                if (bwResponseMayUpdateVault(session, authGeneration) && bwSessionMayBeWritten(epoch, bwSessionEpoch)) {
                    Prefs.setBwAccount(appContext, pending.server, pending.email)
                }
                pending.masterKey.fill(0)
                if (BwLogin.pendingTwoFactor === pending) BwLogin.pendingTwoFactor = null
            } catch (e: CancellationException) {
                err = e.message ?: "操作已取消"
                throw e
            } catch (e: Exception) {
                err = e.message ?: e.toString()
                bwStatus = "验证失败：$err"
            } finally {
                if (locked) {
                    bwPulling = false
                    releaseBwRequest()
                }
                onDone(err)
            }
        }
    }

    /** 用已保存会话（Keystore 包裹的用户密钥 + refresh token）免密重新拉取 */
    fun bwPullAgain(onDone: (String?) -> Unit) {
        val ctx = appContext
        val key = Prefs.bwUserKey(ctx)
        val refresh = Prefs.bwRefresh(ctx)
        val server = Prefs.bwServer(ctx)
        if (key == null || refresh == null || server.isBlank()) {
            onDone("没有已保存的会话，请先登录")
            return
        }
        val session = authGeneration
        val epoch = bwSessionEpoch
        scope.launch {
            var err: String? = null
            var locked = false
            try {
                bwRequestMutex.lock()
                locked = true
                if (session != authGeneration) {
                    err = "已锁定，操作已取消"
                    return@launch
                }
                // 排队期间前一个请求可能已把 refresh token 轮换掉：获锁后必须重读最新凭据
                val currentKey = Prefs.bwUserKey(ctx)
                val currentRefresh = Prefs.bwRefresh(ctx)
                val currentServer = Prefs.bwServer(ctx)
                if (currentKey == null || currentRefresh == null || currentServer.isBlank()) {
                    err = "没有已保存的会话，请先登录"
                    return@launch
                }
                bwPulling = true
                bwStatus = "正在从 Bitwarden 拉取…"
                val deviceId = Prefs.bwDevice(ctx)
                val result = withContext(Dispatchers.IO) {
                    BwImport.refreshPull(currentServer, deviceId, currentKey, currentRefresh)
                }
                // 刷新令牌已在服务端轮换：先落盘，再判会话（锁屏时 applyBwResult 会丢弃合并结果，但 token 不能丢）
                result.refreshToken?.let {
                    if (bwSessionMayBeWritten(epoch, bwSessionEpoch)) Prefs.setBwRefresh(ctx, it)
                }
                applyBwResult(result, saveSession = true, session = session, epoch = epoch)
            } catch (e: CancellationException) {
                err = e.message ?: "操作已取消"
                throw e
            } catch (e: Exception) {
                err = e.message ?: e.toString()
                bwStatus = if (err.contains("invalid_grant") || err.contains("过期") || err.contains("失效")) {
                    "会话已失效，请重新登录"
                } else {
                    "失败：$err"
                }
            } finally {
                if (locked) {
                    bwPulling = false
                    releaseBwRequest()
                }
                onDone(err)
            }
        }
    }

    fun bwLogout() {
        bwSessionEpoch++
        bwPushPending = false
        BwLogin.pendingTwoFactor?.masterKey?.fill(0)
        Prefs.clearBw(appContext)
        bwSessionCache = false
        BwLogin.pendingTwoFactor = null
        bwStatus = "未登录"
        // 列表 / 详情里的「🔗已关联 Bitwarden」标记跟着登录状态显示，退出后要立刻刷新掉
        dataVersion++
    }

    /** 登录路径：直接拿到 sync 响应，映射后走同一合并入口 */
    private fun applyBwPull(
        sync: com.passvault.app.bitwarden.BwSync,
        userKey: ByteArray,
        refresh: String?,
        saveSession: Boolean,
        session: Long,
        epoch: Long,
    ) {
        val mapped = com.passvault.app.bitwarden.BwImport.mapSync(sync, userKey, refresh)
        applyBwResult(mapped, saveSession, session, epoch)
    }

    /** 把拉取结果合并进保险库：规则见 [com.passvault.app.bitwarden.BwMerge]；这里只负责会话、界面和落盘 */
    private fun applyBwResult(result: com.passvault.app.bitwarden.BwImport.BwPullResult, saveSession: Boolean, session: Long, epoch: Long) {
        // 退出 Bitwarden 后：在途请求不得写回任何会话材料，也不得合并条目
        if (!bwSessionMayBeWritten(epoch, bwSessionEpoch)) {
            AppLog.log("bw", "请求完成前已退出 Bitwarden，丢弃结果")
            return
        }
        // 服务端已经把 refresh token 轮换掉了：哪怕这轮已锁屏，也必须把新 token 落盘。
        // 否则本地还留着已作废的旧 token，下次拉取只会 invalid_grant，被误报成「会话已失效，请重新登录」。
        if (bwShouldPersistRefreshToken(saveSession, result.refreshToken)) {
            result.refreshToken?.let {
                Prefs.setBwRefresh(appContext, it)
                bwSessionCache = null
            }
        }
        // 网络往返期间可能已经锁屏：锁定等于清空内存明文，拉取结果必须丢弃，
        // 不能把整份解密保险库重新挂回 App.vault（bwLogin / 2FA / 重新拉取三条路径都经过这里）
        if (!bwResponseMayUpdateVault(session, authGeneration)) {
            // 首次登录期间锁屏：refreshToken 已落盘，userKey 也要保存，否则下次 bwPullAgain 报「没有已保存的会话」
            if (saveSession) {
                result.userKey?.let { Prefs.setBwUserKey(appContext, it) }
                bwSessionCache = null
            }
            AppLog.log("bw", "拉取完成时会话已失效（锁定/切换），丢弃结果")
            bwStatus = "已锁定，拉取结果已丢弃"
            return
        }
        val v = vault ?: Vault()
        val report = com.passvault.app.bitwarden.BwMerge.apply(v, result)
        vault = v
        if (saveSession) {
            val ctx = appContext
            result.userKey?.let { Prefs.setBwUserKey(ctx, it) }
            result.refreshToken?.let { Prefs.setBwRefresh(ctx, it) }
            bwSessionCache = null // 会话刚写入：让 bwHasSession 重新计算
        }
        dataVersion++ // items 原地合并，驱动列表即时刷新
        val extras = listOfNotNull(
            result.skippedOrg.takeIf { it > 0 }?.let { "跳过组织条目 $it" },
            result.skippedTrash.takeIf { it > 0 }?.let { "回收站 $it" },
            result.skippedErr.takeIf { it > 0 }?.let { "解密失败 $it" },
        ).joinToString(" · ")
        bwStatus = com.passvault.app.bitwarden.BwMerge.status(report) +
            (if (extras.isNotBlank()) " · $extras" else "")
        report.replaced.forEach { AppLog.log("bw", "Bitwarden 覆盖本地条目 $it") }
        persist()
    }
}
