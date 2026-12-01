package com.passvault.app.passkey

import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/**
 * 极简 CBOR 编解码，只覆盖通行密钥需要的类型：
 * 无符号/负数整数、字节串、文本串、数组、map、true/false/null。
 */
object Cbor {

    private fun head(major: Int, len: Long): ByteArray {
        val m = (major shl 5)
        return when {
            len < 24 -> byteArrayOf((m or len.toInt()).toByte())
            len < 256 -> byteArrayOf((m or 24).toByte(), len.toByte())
            len < 65536 -> byteArrayOf((m or 25).toByte(), (len ushr 8).toByte(), len.toByte())
            len < 0x100000000L -> byteArrayOf(
                (m or 26).toByte(), (len ushr 24).toByte(), (len ushr 16).toByte(),
                (len ushr 8).toByte(), len.toByte()
            )
            else -> {
                val out = ByteArray(9)
                out[0] = (m or 27).toByte()
                for (i in 0 until 8) out[1 + i] = (len ushr (56 - i * 8)).toByte()
                out
            }
        }
    }

    fun uint(v: Long): ByteArray {
        require(v >= 0) { "uint 需要非负数" }
        return head(0, v)
    }

    fun nint(v: Long): ByteArray {
        require(v < 0) { "nint 需要负数" }
        return head(1, -1L - v)
    }

    fun bytes(b: ByteArray): ByteArray = head(2, b.size.toLong()) + b

    fun text(s: String): ByteArray = s.toByteArray(Charsets.UTF_8).let { head(3, it.size.toLong()) + it }

    fun array(items: List<ByteArray>): ByteArray {
        var out = head(4, items.size.toLong())
        for (i in items) out += i
        return out
    }

    fun map(pairs: List<Pair<ByteArray, ByteArray>>): ByteArray {
        var out = head(5, pairs.size.toLong())
        for ((k, v) in pairs) {
            out += k
            out += v
        }
        return out
    }

    fun bool(b: Boolean): ByteArray = byteArrayOf(if (b) 0xF5.toByte() else 0xF4.toByte())

    /** 解析任意值：Long / ByteArray / String / List<Any?> / Map<Any?, Any?> / Boolean / null */
    fun decode(data: ByteArray): Any? = Reader(data).readAny()

    private class Reader(private val b: ByteArray, private var p: Int = 0) {

        private fun byte(): Int {
            require(p < b.size) { "CBOR 数据不完整" }
            return b[p++].toInt() and 0xFF
        }

        private fun head(): Pair<Int, Long> {
            val ib = byte()
            val major = ib shr 5
            val ai = ib and 0x1F
            val len = when {
                ai < 24 -> ai.toLong()
                ai == 24 -> byte().toLong()
                ai == 25 -> ((byte() shl 8) or byte()).toLong()
                ai == 26 -> ((byte() shl 24) or (byte() shl 16) or (byte() shl 8) or byte()).toLong()
                ai == 27 -> {
                    var v = 0L
                    repeat(8) { v = (v shl 8) or byte().toLong() }
                    v
                }
                else -> throw IllegalArgumentException("不支持的 CBOR 附加信息 " + ai)
            }
            return major to len
        }

        fun readAny(): Any? {
            val h = head()
            val major = h.first
            val len = h.second
            return when (major) {
                0 -> len
                1 -> -1L - len
                2 -> {
                    val n = len.toInt()
                    require(p + n <= b.size) { "CBOR 字节串越界" }
                    val out = b.copyOfRange(p, p + n)
                    p += n
                    out
                }
                3 -> {
                    val n = len.toInt()
                    require(p + n <= b.size) { "CBOR 文本越界" }
                    val s = String(b, p, n, Charsets.UTF_8)
                    p += n
                    s
                }
                4 -> (0 until len.toInt()).map { readAny() }
                5 -> {
                    val m = LinkedHashMap<Any?, Any?>()
                    repeat(len.toInt()) { m[readAny()] = readAny() }
                    m
                }
                6 -> readAny()
                7 -> when (len.toInt()) {
                    20 -> false
                    21 -> true
                    else -> null
                }
                else -> throw IllegalArgumentException("不支持的 CBOR 主类型 " + major)
            }
        }
    }
}

/** WebAuthn / CTAP2 的编码与签名（ES256 / P-256） */
object PasskeyCrypto {

    private val random = SecureRandom()

    // 用 java.util.Base64（minSdk 26 起可用），这样纯 JVM 单测也能跑
    private val urlEncoder = java.util.Base64.getUrlEncoder().withoutPadding()
    private val urlDecoder = java.util.Base64.getUrlDecoder()
    private val stdEncoder = java.util.Base64.getEncoder()
    private val stdDecoder = java.util.Base64.getDecoder()

    fun b64u(b: ByteArray): String = urlEncoder.encodeToString(b)

    fun b64uDecode(s: String): ByteArray = urlDecoder.decode(s)

    fun b64(b: ByteArray): String = stdEncoder.encodeToString(b)

    fun b64Decode(s: String): ByteArray = stdDecoder.decode(s)

    fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

    fun generateKey(): KeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        return kpg.generateKeyPair()
    }

    private fun fixed32(v: BigInteger): ByteArray {
        val raw = v.toByteArray()
        return when {
            raw.size == 32 -> raw
            raw.size > 32 -> raw.copyOfRange(raw.size - 32, raw.size)
            else -> ByteArray(32 - raw.size) + raw
        }
    }

    /** COSE_Key：{1:2(kty EC2), 3:-7(ES256), -1:1(P-256), -2:x, -3:y} */
    fun coseKey(pub: ECPublicKey): ByteArray = Cbor.map(
        listOf(
            Cbor.uint(1) to Cbor.uint(2),
            Cbor.uint(3) to Cbor.nint(-7),
            Cbor.nint(-1) to Cbor.uint(1),
            Cbor.nint(-2) to Cbor.bytes(fixed32(pub.w.affineX)),
            Cbor.nint(-3) to Cbor.bytes(fixed32(pub.w.affineY)),
        )
    )

    fun parseCoseKey(cose: ByteArray): ECPublicKey {
        val m = Cbor.decode(cose) as? Map<*, *> ?: throw IllegalArgumentException("COSE 不是 map")
        val x = m[-2L] as? ByteArray ?: throw IllegalArgumentException("COSE 缺 x")
        val y = m[-3L] as? ByteArray ?: throw IllegalArgumentException("COSE 缺 y")
        val params = java.security.AlgorithmParameters.getInstance("EC")
        params.init(ECGenParameterSpec("secp256r1"))
        val ecSpec = params.getParameterSpec(java.security.spec.ECParameterSpec::class.java)
        val point = ECPoint(BigInteger(1, x), BigInteger(1, y))
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, ecSpec)) as? ECPublicKey
            ?: throw IllegalArgumentException("COSE 不是 EC 公钥")
    }

    /**
     * authenticatorData = rpIdHash(32) | flags(1) | signCount(4 大端) | [attestedCredentialData]
     * attestedCredentialData = aaguid(16) | credIdLen(2) | credId | COSE 公钥
     */
    fun authenticatorData(
        rpId: String,
        flags: Int,
        signCount: Long,
        aaguid: ByteArray? = null,
        credId: ByteArray? = null,
        cose: ByteArray? = null,
    ): ByteArray {
        var out = sha256(rpId.toByteArray(Charsets.UTF_8))
        out += byteArrayOf(flags.toByte())
        out += byteArrayOf(
            (signCount ushr 24).toByte(), (signCount ushr 16).toByte(),
            (signCount ushr 8).toByte(), signCount.toByte()
        )
        if (aaguid != null && credId != null && cose != null) {
            out += aaguid
            out += byteArrayOf((credId.size ushr 8).toByte(), credId.size.toByte())
            out += credId
            out += cose
        }
        return out
    }

    /** attestationObject = {fmt:"none", attStmt:{}, authData:h'...'} */
    fun attestationObject(authData: ByteArray): ByteArray = Cbor.map(
        listOf(
            Cbor.text("fmt") to Cbor.text("none"),
            Cbor.text("attStmt") to Cbor.map(emptyList()),
            Cbor.text("authData") to Cbor.bytes(authData),
        )
    )

    /**
     * 手写 JSON（字段全部可控、无需转义），避免依赖 org.json，方便纯 JVM 单测。
     *
     * - 原生 App 流：带 androidPackageName + crossOrigin:false（GMS 既定做法）
     * - 浏览器中介流（系统给了 clientDataHash）：两者都不带，让 RP 用自己那份
     *   clientDataJSON 算哈希，否则 Microsoft 等站点会验签失败
     */
    fun clientDataJson(
        type: String,
        challengeB64: String,
        origin: String,
        packageName: String? = null,
        includeCrossOrigin: Boolean = true,
    ): ByteArray {
        var s = "{\"type\":\"" + type +
            "\",\"challenge\":\"" + challengeB64 +
            "\",\"origin\":\"" + origin + "\""
        if (!packageName.isNullOrBlank()) {
            s += ",\"androidPackageName\":\"" + packageName + "\""
        }
        if (includeCrossOrigin) {
            s += ",\"crossOrigin\":false"
        }
        s += "}"
        return s.toByteArray(Charsets.UTF_8)
    }

    /** Android 原生应用的 WebAuthn origin：android:apk-key-hash:<base64url(sha256(签名证书))> */
    fun originOf(certBytes: ByteArray?): String =
        "android:apk-key-hash:" + b64u(sha256(certBytes ?: ByteArray(0)))

    fun sign(privateKey: PrivateKey, data: ByteArray): ByteArray {
        val s = Signature.getInstance("SHA256withECDSA")
        s.initSign(privateKey)
        s.update(data)
        return s.sign()
    }

    fun verify(publicKey: ECPublicKey, data: ByteArray, signature: ByteArray): Boolean = try {
        val s = Signature.getInstance("SHA256withECDSA")
        s.initVerify(publicKey)
        s.update(data)
        s.verify(signature)
    } catch (_: Exception) {
        false
    }

    fun privateKeyFromPkcs8(b: ByteArray): PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(b))

    fun publicKeyFromX509(b: ByteArray): ECPublicKey =
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(b)) as? ECPublicKey
            ?: throw IllegalArgumentException("不是 EC 公钥")
}
