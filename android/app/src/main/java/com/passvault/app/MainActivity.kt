package com.passvault.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.fragment.app.FragmentActivity
import com.passvault.app.ui.BwLoginScreen
import com.passvault.app.ui.DetailScreen
import com.passvault.app.ui.EditScreen
import com.passvault.app.ui.MainScreen
import com.passvault.app.ui.LockScreen
import com.passvault.app.ui.QrScanScreen
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        App.init(this)
        setContent { PassVaultApp() }
    }
}

@Composable
fun PassVaultApp() {
    val dark = isSystemInDarkTheme()
    MiuixTheme(colors = if (dark) darkColorScheme() else lightColorScheme()) {
        when (App.screen) {
            Screen.LOCK -> LockScreen()
            Screen.HOME -> MainScreen()
            Screen.DETAIL -> DetailScreen()
            Screen.EDIT -> EditScreen()
            Screen.BW_LOGIN -> BwLoginScreen()
            Screen.QR_SCAN -> QrScanScreen()
        }
    }
}

/** 给需要 FragmentActivity（BiometricPrompt）的屏幕取当前 Activity */
@Composable
fun rememberActivity(): FragmentActivity =
    androidx.compose.ui.platform.LocalContext.current as FragmentActivity
