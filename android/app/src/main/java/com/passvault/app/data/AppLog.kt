package com.passvault.app.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 轻量运行日志（参考 Keyguard 的内存日志 + 导出思路）：
 * - 内存保留最近 500 条，设置页可直接查看/复制
 * - 同时落盘到 filesDir/logs/app.log（256KB 上限，超出保留后半段）
 */
object AppLog {
    private const val MAX_ENTRIES = 500
    private const val MAX_FILE_BYTES = 256 * 1024
    private const val MAX_MESSAGE = 800

    private val entries = CopyOnWriteArrayList<String>()
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())
    private val lock = Any()
    private var dir: File? = null

    fun init(ctx: Context) {
        dir = File(ctx.filesDir, "logs").apply { mkdirs() }
        log("app", "PassVault 启动")
    }

    fun log(tag: String, message: String, t: Throwable? = null) {
        val time = fmt.format(Date())
        val extra = if (t != null) " | ${t.javaClass.simpleName}: ${t.message}" else ""
        val line = "$time [$tag] ${message.take(MAX_MESSAGE)}$extra"
        entries.add(line)
        while (entries.size > MAX_ENTRIES) entries.removeAt(0)
        synchronized(lock) {
            val file = dir?.let { File(it, "app.log") } ?: return
            try {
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
        synchronized(lock) {
            try {
                dir?.let { File(it, "app.log").delete() }
            } catch (_: Exception) {
            }
        }
    }
}