package com.passvault.app.data

import android.content.Context
import android.util.Log
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * 轻量运行日志（参考 Keyguard 的内存日志 + 导出思路）：
 * - 内存保留最近 500 条，设置页可直接查看/复制
 * - 同时落盘到 filesDir/logs/app.log（256KB 上限，超出保留后半段）
 * - 写盘放到单线程执行器，避免主线程做文件 IO；崩溃路径用 logSync 保证落盘
 */
object AppLog {
    private const val MAX_ENTRIES = 500
    private const val MAX_FILE_BYTES = 256 * 1024
    private const val MAX_MESSAGE = 800

    private val entries = CopyOnWriteArrayList<String>()
    private val formatter = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "pv-log").apply { isDaemon = true }
    }
    private val lock = Any()

    @Volatile
    private var dir: File? = null

    fun init(ctx: Context) {
        dir = File(ctx.filesDir, "logs").apply { mkdirs() }
        log("app", "PassVault 启动")
    }

    private fun format(tag: String, message: String, t: Throwable?): String {
        val time = LocalDateTime.now().format(formatter)
        val extra = if (t != null) " | ${t.javaClass.simpleName}: ${t.message}" else ""
        return "$time [$tag] ${message.take(MAX_MESSAGE)}$extra"
    }

    /** 异常链摘要（日志文件里 format 只带最外层异常，Keystore 这类包装异常必须看内层原因） */
    fun chain(t: Throwable): String = buildString {
        var e: Throwable? = t
        var depth = 0
        while (e != null && depth < 6) {
            if (depth > 0) append(" <- ")
            append(e.javaClass.simpleName).append(": ").append(e.message)
            e = e.cause
            depth++
        }
    }

    private fun remember(line: String) {
        entries.add(line)
        while (entries.size > MAX_ENTRIES) entries.removeAt(0)
    }

    /** 普通日志：内存立即更新，文件异步写 */
    fun log(tag: String, message: String, t: Throwable? = null) {
        val line = format(tag, message, t)
        remember(line)
        mirrorToLogcat(tag, message, t)
        io.execute { write(line) }
    }

    /** 崩溃路径：同步落盘，避免进程退出前丢日志 */
    fun logSync(tag: String, message: String, t: Throwable? = null) {
        val line = format(tag, message, t)
        remember(line)
        mirrorToLogcat(tag, message, t)
        write(line)
    }

    /**
     * 同时打到 logcat（tag 为业务标签，如 autofill），
     * 这样 adb logcat -s autofill 与 app.log 两条取证通道都可用。
     */
    private fun mirrorToLogcat(tag: String, message: String, t: Throwable?) {
        try {
            val safeTag = tag.take(23).ifBlank { "PassVault" }
            if (t == null) Log.d(safeTag, message.take(MAX_MESSAGE))
            else Log.w(safeTag, message.take(MAX_MESSAGE), t)
        } catch (_: Throwable) {
            // 日志失败不能影响业务
        }
    }

    private fun write(line: String) {
        synchronized(lock) {
            val file = dir?.let { File(it, "app.log") } ?: return
            try {
                // 清空本机数据会删掉 logs 目录：重新创建，日志功能不能因此静默失效
                file.parentFile?.mkdirs()
                file.appendText(line + "\n", Charsets.UTF_8)
                if (file.length() > MAX_FILE_BYTES) {
                    val keep = file.readLines().takeLast(MAX_ENTRIES / 2)
                    file.writeText(keep.joinToString("\n", postfix = "\n"))
                }
            } catch (_: Exception) {
                // 日志失败不能影响业务
            }
        }
    }

    fun read(): String = entries.joinToString("\n").ifBlank { "(暂无日志)" }

    fun clear() {
        entries.clear()
        io.execute {
            synchronized(lock) {
                try {
                    dir?.let { File(it, "app.log").delete() }
                } catch (_: Exception) {
                }
            }
        }
    }
}
