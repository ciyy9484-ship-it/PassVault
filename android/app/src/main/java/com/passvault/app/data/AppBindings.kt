package com.passvault.app.data

import android.content.Context
import android.content.Intent
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.text.Collator
import java.util.Locale

/**
 * 条目绑定应用：包名存 fields["androidPackage"]——与自动填充 AutofillMatcher 的严格包绑定同一字段，
 * 绑定后自动填充选择页「已绑定到此应用」分组与解锁后唯一匹配自动填充都会命中。
 */
object AppBindings {
    const val FIELD_PACKAGE = "androidPackage"

    // 合法 Android 包名：至少两段，每段字母开头（段内可含数字/下划线），与 PackageManager 的命名规则一致
    private val PACKAGE_RE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    data class InstalledApp(val packageName: String, val label: String)

    /** 条目绑定的包名（JS trim 后必须是合法包名，否则视为未绑定） */
    fun packageOf(item: VaultItem): String? = normalize(item.fields[FIELD_PACKAGE])

    /** 规范化包名：JS trim（等价扩展 JsText.trim）+ 合法包名校验；非法/空返回 null */
    fun normalize(raw: String?): String? {
        val s = raw?.let { JsText.trim(it) } ?: return null
        if (s.isEmpty() || !PACKAGE_RE.matches(s)) return null
        return s
    }

    /** 可启动应用列表（去重、排除自身、按应用名中文排序） */
    fun listLaunchable(ctx: Context): List<InstalledApp> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrElse { emptyList() }
        val seen = HashSet<String>()
        val out = ArrayList<InstalledApp>()
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == ctx.packageName || !seen.add(pkg)) continue
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrNull().orEmpty().ifBlank { pkg }
            out.add(InstalledApp(pkg, label))
        }
        val collator = Collator.getInstance(Locale.CHINA)
        out.sortWith { a, b ->
            val byLabel = collator.compare(a.label, b.label)
            if (byLabel != 0) byLabel else a.packageName.compareTo(b.packageName)
        }
        return out
    }

    /** 应用名（卸载/不可见回退包名） */
    fun labelOf(ctx: Context, pkg: String): String = runCatching {
        val pm = ctx.packageManager
        val ai = pm.getApplicationInfo(pkg, 0)
        pm.getApplicationLabel(ai).toString().ifBlank { pkg }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg

    // lazy：JVM 单测只调 normalize/packageOf，不触发 android.util.LruCache（android.jar stub 构造会抛异常）
    private val iconCache: LruCache<String, ImageBitmap> by lazy { LruCache(64) }

    /** 按包名查应用图标（卸载/不可见返回 null）；LruCache 缓存 */
    fun iconOf(ctx: Context, pkg: String): ImageBitmap? {
        iconCache.get(pkg)?.let { return it }
        val bmp = runCatching {
            ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96)
        }.getOrNull() ?: return null
        val img = bmp.asImageBitmap()
        iconCache.put(pkg, img)
        return img
    }

    /** 点击绑定行打开应用；无启动入口返回 false */
    fun launch(ctx: Context, pkg: String): Boolean {
        val intent = runCatching { ctx.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull() ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { ctx.startActivity(intent) }.isSuccess
    }
}
