package com.passvault.app.ui

import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent

/**
 * AlarmManager 兜底：进程被杀/设备休眠后仍能清除自己写入的敏感剪贴板内容。
 * 主线程 Handler 在前台按时清除；本 receiver 只做兜底，label 不匹配时不覆盖用户剪贴板。
 */
class ClipboardClearReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_CLEAR) return
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            clearOwnClipboard(cm)
            com.passvault.app.data.Prefs.setClipPendingUntil(context.applicationContext, 0)
        }
    }

    companion object {
        const val ACTION_CLEAR = "com.passvault.app.action.CLEAR_CLIPBOARD"
    }
}
