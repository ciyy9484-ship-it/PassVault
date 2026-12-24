package com.passvault.app

import com.passvault.app.ui.vaultPalette
import androidx.compose.foundation.background
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import com.passvault.app.ui.AppThemes
import com.passvault.app.ui.BwLoginScreen
import com.passvault.app.ui.EditScreen
import com.passvault.app.ui.MainScreen
import com.passvault.app.ui.LockScreen
import com.passvault.app.ui.QrScanScreen
import com.passvault.app.ui.ThemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal fun FragmentActivity.applyCaptureProtection(enabled: Boolean) {
    val flag = WindowManager.LayoutParams.FLAG_SECURE
    if (enabled) window.addFlags(flag) else window.clearFlags(flag)
}

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        applyCaptureProtection(com.passvault.app.data.Prefs.blockCapture(this))
        App.init(this)
        setContent { PassVaultApp() }
    }

    override fun onStart() {
        super.onStart()
        App.onAppForeground()
    }

    override fun onStop() {
        App.onAppBackground()
        super.onStop()
    }
}

@Composable
fun PassVaultApp() {
    // 深浅模式：跟随系统，或在设置里强制浅色/深色
    val dark = when (App.themeMode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> isSystemInDarkTheme()
    }
    val theme = AppThemes.of(App.themeColor)
    MiuixTheme(colors = if (dark) theme.dark else theme.light) {
        // 状态栏 / 导航栏图标颜色跟随应用内深浅模式（强制模式与系统不同步时也要看得清）
        val view = LocalView.current
        if (!view.isInEditMode) {
            SideEffect {
                val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
        // 根层观察触摸事件，刷新「最后操作时间」；不消费事件，不影响子组件
        Box(
            Modifier
                .fillMaxSize().background(vaultPalette().background)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            App.markActivity()
                        }
                    }
                },
        ) {
            when (App.screen) {
                Screen.LOCK -> LockScreen()
                Screen.HOME -> MainScreen()
                Screen.EDIT -> EditScreen()
                Screen.BW_LOGIN -> BwLoginScreen()
                Screen.QR_SCAN -> QrScanScreen()
            }
        }
    }
}

/** 给需要 FragmentActivity（BiometricPrompt）的屏幕取当前 Activity */
@Composable
fun rememberActivity(): FragmentActivity {
    val context = androidx.compose.ui.platform.LocalContext.current
    // 单 Activity 架构下一定是 FragmentActivity；防御性处理避免未来上下文变化直接崩
    return context as? FragmentActivity
        ?: throw IllegalStateException("当前 Context 不是 FragmentActivity：${context.javaClass.name}")
}
