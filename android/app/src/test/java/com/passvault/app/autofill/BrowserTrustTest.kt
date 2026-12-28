package com.passvault.app.autofill

import com.passvault.app.data.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 用户显式信任的签名集合语义（设计 v4 C.0 / C.5 / E.1）。
 * 全部直接调生产纯函数，不在这里复制判定逻辑。
 */
class BrowserTrustTest {

    private val pkg = "com.example.browser"
    private val a = "a".repeat(64)
    private val b = "b".repeat(64)

    private fun item(id: String, title: String, url: String): VaultItem = VaultItem(
        id = id,
        type = "password",
        title = title,
        favorite = false,
        deleted = false,
        updatedAt = 1L,
        fields = mutableMapOf(
            "username" to "alice@example.com",
            "password" to "pw123",
            "url" to url,
        ),
        entries = mutableListOf(),
    )

    /** 与生产 tierOf 相同的纯判定路径：只把签名校验通过的包集合交给 classifyFromDiscovery。 */
    private fun tierFor(trustedByUser: Set<String>): BrowserTier =
        BrowserPackageClassifier.classifyFromDiscovery(
            pkg = pkg,
            httpsBrowsers = setOf(pkg),
            httpBrowsers = setOf(pkg),
            isInstalled = true,
            isSystemApp = false,
            isUpdatedSystemApp = false,
            hitsKnownTrusted = false,
            trustedByUser = trustedByUser,
        )

    @Test
    fun signatureMatches_requiresExactSetEquality() {
        // 集合完全相等才通过（顺序无关）
        assertTrue(BrowserTrust.signatureMatches(setOf(a), setOf(a)))
        assertTrue(BrowserTrust.signatureMatches(setOf(a, b), setOf(b, a)))

        // 子集 / 超集 / 空 / null 均不通过
        assertFalse("子集不得放行", BrowserTrust.signatureMatches(setOf(a), setOf(a, b)))
        assertFalse("超集不得放行", BrowserTrust.signatureMatches(setOf(a, b), setOf(a)))
        assertFalse(BrowserTrust.signatureMatches(emptySet(), setOf(a)))
        assertFalse(BrowserTrust.signatureMatches(setOf(a), emptySet()))
        assertFalse(BrowserTrust.signatureMatches(emptySet(), emptySet()))
        assertFalse(BrowserTrust.signatureMatches(setOf(a), null))
        assertFalse(BrowserTrust.signatureMatches(null, setOf(a)))
        assertFalse(BrowserTrust.signatureMatches(null, null))
        assertFalse("空白摘要不算有效记录", BrowserTrust.signatureMatches(setOf(""), setOf("")))
    }

    @Test
    fun T1_signatureMismatch_demotesToTier2_butNoLongerBlocksFill() {
        // 记录 {A}，当前安装签名 {B}（同包名）
        assertFalse(BrowserTrust.signatureMatches(setOf(a), setOf(b)))
        val verified = BrowserTrust.verifiedPackages(mapOf(pkg to setOf(a))) { setOf(b) }
        assertTrue(verified.isEmpty())

        val tier = tierFor(verified)
        assertEquals(BrowserTier.UNTRUSTED, tier)
        // 取消分层后：不再按档位阻止内联与自动回填
        assertTrue(InlineGate.allowInline(true, tier))

        val site = item("site", "Portal", "https://example.com/login")
        val matches = AutofillMatcher.match(listOf(site), pkg, "example.com", tierResolver = { tier })
        assertTrue(AutofillMatcher.shouldAutoFill(pkg, "example.com", matches) { tier })
    }

    @Test
    fun T2_revokeTrust_takesEffectImmediately() {
        // 已信任 → 签名一致 → Tier 1
        val trusted = BrowserTrust.verifiedPackages(mapOf(pkg to setOf(a))) { setOf(a) }
        assertEquals(setOf(pkg), trusted)
        assertEquals(BrowserTier.TRUSTED, tierFor(trusted))
        assertTrue(InlineGate.allowInline(true, tierFor(trusted)))

        // 撤销：记录清空后立刻再判（不等待 30s 缓存过期）→ Tier 2
        val afterRevoke = BrowserTrust.verifiedPackages(emptyMap()) { setOf(a) }
        assertTrue(afterRevoke.isEmpty())
        assertEquals(BrowserTier.UNTRUSTED, tierFor(afterRevoke))
        // 取消分层后：撤销信任不再影响内联
        assertTrue(InlineGate.allowInline(true, tierFor(afterRevoke)))
    }

    @Test
    fun T3_multiSigner_appendedSigner_isRejected() {
        // 记录 {A}，当前 {A, B}：追加签名不得因 A 仍在集合里而放行
        assertFalse(BrowserTrust.signatureMatches(setOf(a), setOf(a, b)))
        val rejected = BrowserTrust.verifiedPackages(mapOf(pkg to setOf(a))) { setOf(a, b) }
        assertTrue(rejected.isEmpty())
        assertEquals(BrowserTier.UNTRUSTED, tierFor(rejected))

        // 对照：合法双签名浏览器集合完全相等时必须正常通过（不是一刀切拒绝多签名）
        assertTrue(BrowserTrust.signatureMatches(setOf(a, b), setOf(a, b)))
        val accepted = BrowserTrust.verifiedPackages(mapOf(pkg to setOf(a, b))) { setOf(a, b) }
        assertEquals(setOf(pkg), accepted)
        assertEquals(BrowserTier.TRUSTED, tierFor(accepted))
    }

    @Test
    fun verifiedPackages_onlyReturnsSignatureMatchedPackages() {
        val other = "com.example.other"
        val recorded = mapOf(pkg to setOf(a), other to setOf(b))
        val verified = BrowserTrust.verifiedPackages(recorded) { p ->
            if (p == pkg) setOf(a) else setOf("c".repeat(64))
        }
        assertEquals(setOf(pkg), verified)
    }

    @Test
    fun unreadableSignature_failsClosed() {
        // PackageManager 读不到签名 / 返回空集合 → 不信任
        val verified = BrowserTrust.verifiedPackages(mapOf(pkg to setOf(a))) { null }
        assertTrue(verified.isEmpty())
        assertEquals(BrowserTier.UNTRUSTED, tierFor(verified))
        // 取消分层后：读不到签名仍判 UNTRUSTED，但不再阻止内联
        assertTrue(InlineGate.allowInline(true, tierFor(verified)))

        val empty = BrowserTrust.verifiedPackages(mapOf(pkg to setOf(a))) { emptySet() }
        assertTrue(empty.isEmpty())
        assertEquals(BrowserTier.UNTRUSTED, tierFor(empty))
    }

    @Test
    fun trustedPackage_isPromotedToTier1_andCanAutoFill() {
        val verified = BrowserTrust.verifiedPackages(mapOf(pkg to setOf(a))) { setOf(a) }
        val tier = tierFor(verified)
        assertEquals(BrowserTier.TRUSTED, tier)
        assertTrue(InlineGate.allowInline(true, tier))

        val site = item("site", "Portal", "https://example.com/login")
        val matches = AutofillMatcher.match(listOf(site), pkg, "example.com", tierResolver = { tier })
        assertTrue(AutofillMatcher.shouldAutoFill(pkg, "example.com", matches) { tier })
    }
}
