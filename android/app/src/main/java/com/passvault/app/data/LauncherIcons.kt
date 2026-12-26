package com.passvault.app.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * 应用图标选项：每个选项对应 AndroidManifest 里的一个 activity-alias。
 * 切换时启用目标 alias、禁用其余 alias（PackageManager.setComponentEnabledSetting）。
 */
object LauncherIcons {

    data class Option(val id: String, val name: String, val summary: String, val alias: String)

    val all = listOf(
        Option("cards", "湖青 · 密码卡片", "两张斜叠的条目卡", "LauncherCards"),
        Option("key_amber", "暖橙 · 钥匙", "实心粗钥匙", "LauncherKeyAmber"),
        Option("puzzle", "柠檬绿 · 拼图块", "一块拼图补进网格", "LauncherPuzzle"),
        Option("book", "栗棕 · 密码本", "书本加锁扣", "LauncherBook"),
    )

    val default: Option = all.first()

    /** 未知 id 回退默认图标 */
    fun of(id: String?): Option = all.firstOrNull { it.id == id } ?: default

    /** 选中 [selectedId] 时，某个 alias 是否应当启用（纯逻辑，便于单测） */
    fun shouldEnable(selectedId: String, optionId: String): Boolean = of(selectedId).id == optionId

    /**
     * 把桌面入口切到指定图标。只在组件实际启用状态与目标不一致时才调用系统接口：
     * manifest 里默认 alias 是 enabled=true、其余是 false，首次启动不需要改动任何组件。
     */
    fun apply(ctx: Context, id: String) {
        val target = of(id)
        val pm = ctx.packageManager
        val pkg = ctx.packageName
        // activity-alias 的相对名按 manifest 的 package（namespace）解析，独立测试包的 applicationId 不同，
        // 所以从 PackageManager 查实际组件名，而不是拼 "$pkg.${alias}"
        val components = runCatching {
            @Suppress("DEPRECATION")
            // MATCH_DISABLED_COMPONENTS：默认只返回已启用的组件，被禁用的 alias 也要能查到
            pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS)
                .activities?.map { it.name } ?: emptyList()
        }.getOrDefault(emptyList())
        for (opt in all) {
            val name = components.firstOrNull { it == opt.alias || it.endsWith(".${opt.alias}") } ?: continue
            val cn = ComponentName(pkg, name)
            val want = shouldEnable(target.id, opt.id)
            val current = pm.getComponentEnabledSetting(cn)
            val currentEnabled = when (current) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
                // DEFAULT：沿用 manifest 的 android:enabled（只有默认图标是 true）
                else -> opt.id == default.id
            }
            if (currentEnabled != want) {
                pm.setComponentEnabledSetting(
                    cn,
                    if (want) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }
}
