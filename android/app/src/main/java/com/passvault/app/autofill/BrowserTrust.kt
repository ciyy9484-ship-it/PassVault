package com.passvault.app.autofill

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import com.passvault.app.data.Prefs
import java.security.MessageDigest

/** 某个浏览器在「用户显式信任」上的状态（只用于自检卡展示与门控）。 */
internal enum class BrowserTrustState {
    /** 用户没信任过 */
    NOT_TRUSTED,
    /** 用户信任过，且当前签名集合与记录完全一致 → 视为 Tier 1 */
    TRUSTED,
    /** 用户信任过，但当前签名不一致或读不到签名 → fail closed，按未信任处理 */
    SIGNATURE_MISMATCH,
}

/**
 * 用户显式信任浏览器（Tier 2 → Tier 1 的唯一提权路径）。
 *
 * 安全前提（设计 v4 C.0）：
 * - 只存包名会被「同包名假 App」继承信任，所以存的是 包名 → 签名证书 SHA-256 **集合**；
 * - 多签名 APK 必须集合完全相等（双向无差集），不允许「任一签名匹配即通过」；
 * - 每次判定时实时读 Prefs + 当前安装包签名比对；读不到签名 / 集合为空 → 不信任（fail closed）。
 */
internal object BrowserTrust {

    /**
     * 纯函数：记录的签名者摘要集合是否与当前摘要集合一致。
     * 任一侧为 null / 空 → false；否则必须集合完全相等（双向无差集）。
     */
    internal fun signatureMatches(recorded: Set<String>?, current: Set<String>?): Boolean {
        if (recorded.isNullOrEmpty() || current.isNullOrEmpty()) return false
        return recorded.all { it.isNotBlank() } && recorded == current
    }

    /** 字节摘要 → 小写 hex（无冒号）。 */
    internal fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /**
     * 读取当前安装包的**全部**签名者证书 SHA-256 集合（去重）。
     * API 28+ 用 GET_SIGNING_CERTIFICATES（apkContentsSigners 全取，多签名者同样全取），
     * API < 28 回落 GET_SIGNATURES（minSdk=26）。读不到 / 为空返回 null（fail closed）。
     */
    fun currentDigests(pm: PackageManager, pkg: String): Set<String>? = runCatching {
        val raw: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            val signing = info.signingInfo ?: return@runCatching null
            // 多签名 APK（hasMultipleSigners=true）与单签名 + 历史证书链（false，取 apkContentsSigners）
            // 都以「当次读到的签名者集合」为准，不做特例。
            signing.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures
        }
        if (raw.isNullOrEmpty()) return@runCatching null
        raw.mapTo(LinkedHashSet()) { sha256Hex(it.toByteArray()) }
    }.getOrNull()

    /**
     * 纯函数：从「已记录映射 + 当前摘要集合提供者」算出通过签名校验的信任包集合。
     * 判定点唯一：tierOf 把本函数的返回值作为 trustedByUser 传给 classifyFromDiscovery。
     */
    internal fun verifiedPackages(
        recorded: Map<String, Set<String>>,
        digestsOf: (String) -> Set<String>?,
    ): Set<String> = recorded.keys.filterTo(LinkedHashSet()) { pkg ->
        signatureMatches(recorded[pkg], digestsOf(pkg))
    }

    /** 生产代码：签名校验通过的已信任包集合（tierOf 传给 classifyFromDiscovery）。 */
    fun trustedPackages(ctx: Context): Set<String> {
        val recorded = Prefs.trustedBrowsers(ctx)
        if (recorded.isEmpty()) return emptySet()
        val pm = ctx.packageManager
        return verifiedPackages(recorded) { pkg -> currentDigests(pm, pkg) }
    }

    /** 自检卡展示用：区分未信任 / 已信任 / 签名不一致（实时比对 Prefs 与当前签名集合）。 */
    fun stateOf(ctx: Context, pkg: String): BrowserTrustState {
        val recorded = Prefs.trustedBrowsers(ctx)
        if (pkg !in recorded) return BrowserTrustState.NOT_TRUSTED
        return if (signatureMatches(recorded[pkg], currentDigests(ctx.packageManager, pkg))) {
            BrowserTrustState.TRUSTED
        } else {
            BrowserTrustState.SIGNATURE_MISMATCH
        }
    }

    /** 用户确认信任：写入当前签名者摘要集合并立刻清快照缓存。写不进去（读不到签名）返回 false。 */
    fun trust(ctx: Context, pkg: String): Boolean {
        val digests = currentDigests(ctx.packageManager, pkg)?.takeIf { it.isNotEmpty() } ?: return false
        val next = Prefs.trustedBrowsers(ctx).toMutableMap()
        next[pkg] = digests
        Prefs.setTrustedBrowsers(ctx, next)
        BrowserPackageClassifier.invalidate()
        return true
    }

    /** 撤销信任：无二次确认、立即生效，并立刻清 30 秒快照缓存。 */
    fun revoke(ctx: Context, pkg: String) {
        val next = Prefs.trustedBrowsers(ctx).toMutableMap()
        if (next.remove(pkg) != null) Prefs.setTrustedBrowsers(ctx, next)
        BrowserPackageClassifier.invalidate()
    }

    /** 记录里存在但签名已不一致的包（自检卡要显示「需要重新确认」）。 */
    fun mismatchedPackages(ctx: Context): Set<String> {
        val recorded = Prefs.trustedBrowsers(ctx)
        if (recorded.isEmpty()) return emptySet()
        val pm = ctx.packageManager
        return recorded.keys.filterTo(LinkedHashSet()) { pkg ->
            !signatureMatches(recorded[pkg], currentDigests(pm, pkg))
        }
    }

    /**
     * 任一信任项签名不匹配时立刻清分类快照（设计 C.0/C.5：信任/撤销/签名不匹配三处都要 invalidate）。
     * 返回是否发现不匹配，便于调用方决定是否提示「需要重新确认」。
     */
    fun invalidateIfAnyMismatch(ctx: Context): Boolean {
        val any = mismatchedPackages(ctx).isNotEmpty()
        if (any) BrowserPackageClassifier.invalidate()
        return any
    }
}
