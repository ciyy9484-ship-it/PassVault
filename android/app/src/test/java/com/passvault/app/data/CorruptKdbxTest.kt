package com.passvault.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/**
 * B 项：损坏/截断 KDBX + KDF 极端值（样本由扩展脚本生成，见证据 round-20261231-0026/interop/corrupt-result.txt）。
 * 损坏样本：空文件、随机字节、坏魔数、截断（10/100/一半/尾部去 32 字节）、正文翻转、坏版本 → 必须快速拒绝不崩溃；
 * KDF 极端值：Argon2 迭代 10^9 / 内存 1GB / 并行度 1000 → 必须由 assertSafeKdf 直接拒绝（修前会进入 kotpass 卡死/OOM）。
 */
class CorruptKdbxTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `corrupt and extreme kdf kdbx samples are rejected quickly`() {
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/corrupt-kdbx.json")!!.use { it.readBytes().decodeToString() }
        val root = json.parseToJsonElement(raw).jsonObject
        val password = root["password"]!!.jsonPrimitive.content
        val samples = root["samples"]!!.jsonArray
        assertTrue("样本数应 >= 12，实际 ${samples.size}", samples.size >= 12)
        for (el in samples) {
            val o = el.jsonObject
            val name = o["name"]!!.jsonPrimitive.content
            val bytes = Base64.getDecoder().decode(o["b64"]!!.jsonPrimitive.content)
            val t0 = System.nanoTime()
            var rejected = false
            var badPw = false
            var msg = ""
            try {
                KdbxVault.decodeResult(bytes, password)
            } catch (e: KdbxVault.KdbxBadPassword) {
                rejected = true
                badPw = true
                msg = e.message ?: e.javaClass.simpleName
            } catch (e: Exception) {
                rejected = true
                msg = e.message ?: e.javaClass.simpleName
            }
            val ms = (System.nanoTime() - t0) / 1_000_000
            assertTrue("$name 必须被拒绝（未抛异常）", rejected)
            assertTrue("$name 应快速拒绝（实际 ${ms}ms）", ms < 2000)
            assertFalse("$name 是损坏/格式错误，不应提示主密码不正确：$msg", badPw)
            if (name.startsWith("kdf-")) {
                assertTrue("$name 应给出 KDF 上限提示：$msg", msg.contains("KDF 参数超出安全上限"))
            } else {
                assertTrue("$name 应给出解析失败提示：$msg", msg.contains("KDBX 解析失败"))
            }
        }
    }

    @Test
    fun `wrong password maps to KdbxBadPassword for kdbx4 and kdbx3`() {
        val v4 = KdbxVault.encode(
            Vault(items = mutableListOf(VaultItem(id = "dddd0001-0000-4000-8000-000000000001", title = "pw", fields = mutableMapOf("password" to "p")))),
            "right-pw"
        )
        val v3 = javaClass.classLoader!!.getResourceAsStream("interop/kdbx31.kdbx")!!.use { it.readBytes() }
        for ((label, bytes, right) in listOf(Triple("kdbx4", v4, "right-pw"), Triple("kdbx3", v3, "kdbx-compat-pw-2026"))) {
            var bad = false
            try {
                KdbxVault.decodeResult(bytes, right + "-wrong")
            } catch (e: KdbxVault.KdbxBadPassword) {
                bad = true
            } catch (_: Exception) {
            }
            assertTrue("$label 错密码应报主密码不正确", bad)
        }
    }

    @Test
    fun `kdbx3 transform rounds over limit rejected quickly`() {
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/corrupt-kdbx3.json")!!.use { it.readBytes().decodeToString() }
        val root = json.parseToJsonElement(raw).jsonObject
        val password = root["password"]!!.jsonPrimitive.content
        val samples = root["samples"]!!.jsonArray
        assertTrue("KDBX3 样本数应 >= 4，实际 ${samples.size}", samples.size >= 4)
        for (el in samples) {
            val o = el.jsonObject
            val name = o["name"]!!.jsonPrimitive.content
            val expect = o["expect"]!!.jsonPrimitive.content
            val bytes = Base64.getDecoder().decode(o["b64"]!!.jsonPrimitive.content)
            val t0 = System.nanoTime()
            var msg = ""
            var okItems = -1
            try {
                okItems = KdbxVault.decodeResult(bytes, password).vault.items.size
            } catch (e: Exception) {
                msg = e.message ?: e.javaClass.simpleName
            }
            val ms = (System.nanoTime() - t0) / 1_000_000
            if (expect == "ok") {
                assertEquals("$name 正常 KDBX3.1 应成功", 1, okItems)
            } else {
                assertTrue("$name 必须被拒绝（未抛异常）", msg.isNotEmpty())
                assertTrue("$name 应快速拒绝（实际 ${ms}ms）", ms < 2000)
                if (expect == "kdf-limit") {
                    assertTrue("$name 应给出 KDF 上限提示：$msg", msg.contains("KDF 参数超出安全上限"))
                }
            }
        }
    }
}
