package com.passvault.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
            var msg = ""
            try {
                KdbxVault.decodeResult(bytes, password)
            } catch (e: Exception) {
                rejected = true
                msg = e.message ?: e.javaClass.simpleName
            }
            val ms = (System.nanoTime() - t0) / 1_000_000
            assertTrue("$name 必须被拒绝（未抛异常）", rejected)
            assertTrue("$name 应快速拒绝（实际 ${ms}ms）", ms < 2000)
            if (name.startsWith("kdf-")) {
                assertTrue("$name 应给出 KDF 上限提示：$msg", msg.contains("KDF 参数超出安全上限"))
            }
        }
    }
}
