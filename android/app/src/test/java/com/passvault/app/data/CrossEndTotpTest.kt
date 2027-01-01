package com.passvault.app.data

import com.passvault.app.crypto.Totp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * TOTP 跨端回归（G/A）：样本由浏览器扩展 0.4.41 的 src/lib/totp.js（独立实现）在固定时间戳生成，
 * 放在 src/test/resources/interop/totp-cases.json；Android Totp.kt 逐条比对输出与剩余秒数。
 * 覆盖：Base32 大小写/空格/填充、otpauth 参数大小写与重复 secret、fragment、中文 label、Steam issuer/label/Base64、
 * 非法字符与空密钥返回 null、2038/2100 高位 counter、畸形 authority/非法百分号编码/URL-safe Base64/内部空白（0.4.41）；
 * 1970 前负时间戳 counter 向下取整（Math.floor）与非法 UTF-8 百分号编码（%FF/%C0%AF/代理区）保留原文（0.4.50，第 57 轮）；
 * 普通 secret 归一化只 trim 两端、内部空白保留（与扩展 otpauthToSecret 第 71 行一致，0.4.50，第 58 轮）。
 */
class CrossEndTotpTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun sample(): kotlinx.serialization.json.JsonObject =
        json.parseToJsonElement(
            javaClass.classLoader!!.getResourceAsStream("interop/totp-cases.json")!!.use { it.readBytes().decodeToString() },
        ).jsonObject

    @Test
    fun `extension totp samples match android for every secret and timestamp`() {
        val cases = sample()["cases"]!!.jsonArray
        assertEquals(162, cases.size)
        var diffs = 0
        val detail = StringBuilder()
        for (el in cases) {
            val o = el.jsonObject
            val secret = o["secret"]!!.jsonPrimitive.content
            val at = o["at"]!!.jsonPrimitive.long
            val expected = o["code"]?.jsonPrimitive?.contentOrNull
            val got = Totp.code(secret, at)
            if (got != expected) {
                diffs++
                if (diffs <= 10) detail.append("\n  ").append(secret).append(" @").append(at).append(": ext=").append(expected).append(" android=").append(got)
            }
        }
        assertEquals("TOTP 两端输出不一致（共 $diffs 条）:$detail", 0, diffs)
    }

    @Test
    fun `seconds remaining matches extension at window boundaries`() {
        val rem = sample()["remaining"]!!.jsonArray
        assertEquals(15, rem.size)
        for (el in rem) {
            val o = el.jsonObject
            val at = o["at"]!!.jsonPrimitive.long
            val expected = o["remaining"]!!.jsonPrimitive.content.toInt()
            assertEquals("secondsRemaining @$at", expected, Totp.secondsRemaining(at))
        }
        // 跨分钟边界：1700000009 → 1700000010 是 30 秒窗口边界（窗口 56666666 → 56666667）
        val a = Totp.code("JBSWY3DPEHPK3PXP", 1700000009)
        val b = Totp.code("JBSWY3DPEHPK3PXP", 1700000010)
        assertEquals("同一窗口内最后 1 秒与前一秒同码", true, a == Totp.code("JBSWY3DPEHPK3PXP", 1700000008))
        assertEquals("进入下一个 30 秒窗口后换码", true, a != b)
        assertEquals(1, Totp.secondsRemaining(1700000009))
        assertEquals(30, Totp.secondsRemaining(1700000010))
    }

    @Test
    fun `normalized secret keeps inner spaces like extension otpauthToSecret`() {
        val norm = sample()["normalized"]!!.jsonArray
        assertEquals(13, norm.size)
        var diffs = 0
        val detail = StringBuilder()
        for (el in norm) {
            val o = el.jsonObject
            val secret = o["secret"]!!.jsonPrimitive.content
            val expected = o["expected"]!!.jsonPrimitive.content
            val got = Totp.normalizeSecret(secret)
            if (got != expected) {
                diffs++
                if (diffs <= 10) {
                    detail.append("\n  ").append(secret.map { it.code }.joinToString(","))
                        .append(": ext=").append(expected).append(" android=").append(got)
                }
            }
        }
        assertEquals("TOTP normalizeSecret 两端不一致（共 $diffs 条）:$detail", 0, diffs)
        // Bitwarden JSON / CSV 导入路径（Interop → KdbxVault.otpauthToSecret → Totp.normalizeSecret）保留内部空格
        val json = """{"items":[{"name":"r58","login":{"username":"u","password":"p","totp":"JBSW Y3DP EHPK 3PXP"}}]}"""
        assertEquals("JBSW Y3DP EHPK 3PXP", Interop.importBitwardenJson(json).first().fields["totpSecret"])
        val csv = "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n,0,login,r58csv,,,0,,u,p,JBSW Y3DP EHPK 3PXP\n"
        assertEquals("JBSW Y3DP EHPK 3PXP", Interop.importCsv(csv).first().fields["totpSecret"])
    }

    @Test
    fun `hasTotp uses js trim whitespace like extension vaultops hasTotp`() {
        // 共享向量（扩展 edge-cases.mjs 同读）：BOM/NBSP/Zs 算空白（无 TOTP），U+001C–1F 不算空白（有 TOTP）
        val cases = json.parseToJsonElement(
            javaClass.classLoader!!.getResourceAsStream("interop/totp-blank-cases.json")!!.use { it.readBytes().decodeToString() },
        ).jsonObject["cases"]!!.jsonArray
        assertEquals(14, cases.size)
        var diffs = 0
        val detail = StringBuilder()
        for (el in cases) {
            val o = el.jsonObject
            val name = o["name"]!!.jsonPrimitive.content
            val secret = o["secret"]!!.jsonPrimitive.content
            val expected = o["hasTotp"]!!.jsonPrimitive.content.toBoolean()
            val item = VaultItem(id = name, fields = linkedMapOf("totpSecret" to secret))
            if (item.hasTotp() != expected) {
                diffs++
                detail.append("\n  ").append(name).append(": expected=").append(expected).append(" android=").append(item.hasTotp())
            }
        }
        assertEquals("TOTP 空白口径两端不一致（共 $diffs 条）:$detail", 0, diffs)
        // 无字段 / 空字段也视为没有
        assertEquals(false, VaultItem(id = "none").hasTotp())
        assertEquals(false, VaultItem(id = "empty", fields = linkedMapOf("totpSecret" to "")).hasTotp())
    }
}
