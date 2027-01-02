package com.passvault.app.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 导出落盘策略：先写用户通过 SAF 选的位置；失败或写出的字节数不对时回退到系统下载目录。
 *
 * 部分系统 ROM（如 MuMu 模拟器的 Android 15）会拒绝给 DocumentsUI 创建的 URI 发 grant：
 * 文件已被选择器创建成 0 字节，但 App 打开输出流时抛 SecurityException / 写不进去。
 * 这时改由 App 自己通过 MediaStore.Downloads 写一份（API 29+ 不需要存储权限），保证导出可用。
 */
object ExportSink {

    enum class Kind(val ext: String, val mime: String) {
        KDBX("kdbx", "application/x-kdbx"),
        JSON("json", "application/json"),
        CSV("csv", "text/csv"),
        PVAULT("pvault", "application/octet-stream"),
    }

    /** 兜底文件名：passvault-<yyyyMMdd-HHmmss>.<ext> */
    fun fallbackName(kind: Kind, now: Long = System.currentTimeMillis()): String =
        "passvault-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now)) + "." + kind.ext

    /**
     * 先调 [primary]（写 SAF 目标，返回实际落盘字节数；失败抛异常）；返回的字节数与 [bytes] 长度不一致
     * （例如只创建了 0 字节文件）也算失败。失败时若给了 [fallback] 则调用它（写系统下载目录）并返回 false；
     * 没给 fallback 或 fallback 也抛异常时把错误抛出去。返回 true 表示主目标写入成功。
     * [cleanup] 在主目标失败后调用（无论 fallback 成败），用于删掉 SAF 选择器留下的 0 字节占位文档；
     * 它自己的异常会被吞掉，不影响导出结果与错误传播。
     */
    fun write(bytes: ByteArray, primary: () -> Int, fallback: (() -> Unit)?, cleanup: (() -> Unit)? = null): Boolean {
        val primaryError: Exception = try {
            val written = primary()
            if (written == bytes.size) return true
            IllegalStateException("写入不完整（$written/${bytes.size} 字节）")
        } catch (e: Exception) {
            e
        }
        if (fallback == null) throw primaryError
        try {
            fallback()
        } finally {
            cleanup?.let { runCatching { it() } }
        }
        return false
    }
}
