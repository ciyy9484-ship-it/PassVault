package com.passvault.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * 一套颜色主题：浅色 / 深色两套 miuix 配色 + 设置页展示用的色块。
 * 只覆盖主色相关的角色（primary / primaryContainer / tertiaryContainer 等），
 * 背景、卡片、文字等中性色沿用 miuix 默认，保证各主题下对比度一致。
 */
data class ColorTheme(
    val id: String,
    val name: String,
    val swatch: Color,
    val light: Colors,
    val dark: Colors,
)

/** 深浅模式：跟随系统 / 强制浅色 / 强制深色 */
enum class ThemeMode(val id: String, val label: String) {
    System("system", "跟随系统"),
    Light("light", "浅色"),
    Dark("dark", "深色");

    companion object {
        fun of(id: String?): ThemeMode = entries.firstOrNull { it.id == id } ?: System
    }
}

object AppThemes {

    private fun mix(a: Color, b: Color, t: Float): Color = lerp(a, b, t)

    /** 以 accent 为主色生成浅色配色（t=1 为白、0 为 accent） */
    private fun lightScheme(accent: Color): Colors = lightColorScheme(
        primary = accent,
        primaryVariant = accent,
        primaryContainer = mix(accent, Color.White, 0.18f),
        onPrimaryVariant = mix(accent, Color.White, 0.72f),
        disabledPrimary = mix(accent, Color.White, 0.68f),
        disabledOnPrimary = mix(accent, Color.White, 0.90f),
        disabledPrimaryButton = mix(accent, Color.White, 0.68f),
        disabledPrimarySlider = mix(accent, Color.White, 0.62f),
        tertiaryContainer = mix(accent, Color.White, 0.90f),
        onTertiaryContainer = accent,
        sliderKeyPointForeground = mix(accent, Color.White, 0.30f),
    )

    /** 以 accent 为主色生成深色配色 */
    private fun darkScheme(accent: Color): Colors = darkColorScheme(
        primary = mix(accent, Color.Black, 0.08f),
        primaryVariant = mix(accent, Color.Black, 0.22f),
        primaryContainer = mix(accent, Color.White, 0.08f),
        onPrimaryVariant = mix(accent, Color.White, 0.55f),
        disabledPrimary = mix(accent, Color.Black, 0.62f),
        disabledOnPrimary = mix(accent, Color.White, 0.30f),
        disabledPrimaryButton = mix(accent, Color.Black, 0.62f),
        disabledOnPrimaryButton = mix(accent, Color.White, 0.30f),
        disabledPrimarySlider = mix(accent, Color.Black, 0.52f),
        tertiaryContainer = mix(accent, Color.Black, 0.72f),
        onTertiaryContainer = mix(accent, Color.White, 0.25f),
        sliderKeyPointForeground = mix(accent, Color.White, 0.20f),
    )

    private fun custom(id: String, name: String, accent: Long): ColorTheme {
        val c = Color(accent)
        return ColorTheme(id = id, name = name, swatch = c, light = lightScheme(c), dark = darkScheme(c))
    }

    /**
     * 第一项是默认主题：沿用 miuix 原厂蓝，配色与旧版本完全一致。
     * 用 lazy 构建：每个 Colors 含几十个 mutableStateOf，没切到该主题前不必创建。
     */
    val all: List<ColorTheme> by lazy {
        listOf(
            ColorTheme("blue", "经典蓝", Color(0xFF3482FF), lightColorScheme(), darkColorScheme()),
            custom("green", "薄荷绿", 0xFF1FB673),
            custom("teal", "海洋青", 0xFF0FA5B5),
            custom("purple", "罗兰紫", 0xFF8B5CF6),
            custom("pink", "樱花粉", 0xFFED5C8E),
            custom("orange", "琥珀橙", 0xFFF57C1F),
            custom("red", "玫瑰红", 0xFFE5484D),
            custom("graphite", "石墨灰", 0xFF5B6472),
        )
    }

    val default: ColorTheme get() = all.first()

    /** 未知 id（例如降级安装后旧版本不认识的新主题）回退到默认主题 */
    fun of(id: String?): ColorTheme = all.firstOrNull { it.id == id } ?: default
}
