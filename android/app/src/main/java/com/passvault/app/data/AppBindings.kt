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

    /** 绑定时保存的应用名（系统应用名）：同步到没装该应用的设备也能显示「绑定 Discord」而不是只回退包名 */
    const val FIELD_LABEL = "androidAppName"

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

    /** 应用名：已安装取系统应用名；未安装（同步到另一台手机）回退绑定时保存的应用名，再回退包名 */
    fun labelOf(ctx: Context, pkg: String, saved: String? = null): String {
        val installed = runCatching {
            val pm = ctx.packageManager
            val ai = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(ai).toString()
        }.getOrNull()
        return displayLabel(installed, saved, pkg)
    }

    /** 纯函数便于单测：installed 非空优先 → saved 非空 → 包名 */
    fun displayLabel(installed: String?, saved: String?, pkg: String): String {
        val inst = installed?.let { JsText.trim(it) }?.takeIf { it.isNotEmpty() }
        if (inst != null) return inst
        val s = saved?.let { JsText.trim(it) }?.takeIf { it.isNotEmpty() }
        return s ?: pkg
    }

    /**
     * 绑定/保存时找可合并的重复候选：同名（忽略大小写，JS trim）且账号相同或一方为空——
     * 同一应用的多个账号（标题或账号不同）不提示合并；排除当前条目、回收站、不同类型；按修改时间倒序。
     */
    fun mergeCandidates(items: List<VaultItem>, currentId: String?, type: String, title: String, username: String?): List<VaultItem> {
        val t = JsText.trim(title).lowercase()
        if (t.isEmpty()) return emptyList()
        val u = JsText.trim(username.orEmpty())
        return items.filter { it ->
            it.id != currentId && !it.deleted && it.type == type &&
                JsText.trim(it.title).lowercase() == t &&
                (u.isEmpty() || JsText.trim(it.fields["username"].orEmpty()).isEmpty() || JsText.trim(it.fields["username"].orEmpty()) == u)
        }.sortedByDescending { it.updatedAt }
    }

    /**
     * 把当前编辑条目（src）合并进已有条目（dst）：同名字段 src 非空覆盖（账号/密码以刚填写的为准），src 空保留 dst（网址/备注不丢）；
     * notes 两边都非空且不同时拼接；entries/tags 去重合并；绑定字段以 src 为准；dst 无 bwId 时继承 src 的。
     */
    fun mergeInto(dst: VaultItem, src: VaultItem): VaultItem {
        val out = dst.copy(fields = LinkedHashMap(dst.fields), entries = dst.entries.toMutableList(), tags = dst.tags.toList())
        val internal = setOf("bwId", "history", "bwDirty", FIELD_PACKAGE, FIELD_LABEL)
        for ((k, v) in src.fields) {
            if (k in internal || JsText.isBlank(v)) continue
            if (k == "notes") {
                val old = out.fields["notes"]
                out.fields[k] = if (old != null && !JsText.isBlank(old) && JsText.trim(old) != JsText.trim(v)) JsText.trimEnd(old) + "\n\n" + v else v
            } else {
                out.fields[k] = v
            }
        }
        if (JsText.isBlank(out.fields["bwId"])) src.fields["bwId"]?.takeIf { !JsText.isBlank(it) }?.let { out.fields["bwId"] = it }
        src.fields[FIELD_PACKAGE]?.let { out.fields[FIELD_PACKAGE] = it }
        src.fields[FIELD_LABEL]?.let { out.fields[FIELD_LABEL] = it }
        val seen = out.entries.map { Triple(it.key, it.value, it.secret) }.toMutableSet()
        for (e in src.entries) if (seen.add(Triple(e.key, e.value, e.secret))) out.entries.add(e)
        val tags = out.tags.toMutableList()
        for (t in src.tags) if (t.isNotEmpty() && t !in tags) tags.add(t)
        out.tags = tags
        out.favorite = out.favorite || src.favorite
        out.deleted = false
        out.touch()
        return out
    }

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
