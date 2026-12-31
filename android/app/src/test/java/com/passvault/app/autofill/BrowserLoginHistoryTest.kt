package com.passvault.app.autofill

import com.passvault.app.data.History
import com.passvault.app.data.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 浏览器保存登录更新时的历史记录条件（G 跨端，对齐扩展端 saveItemIntoVault）：
 * 已有条目首次设置密码（旧密码为空）不记「修改密码」历史；旧密码非空改新密码才记。
 */
class BrowserLoginHistoryTest {

    private val both = BrowserSaveOptions(create = true, update = true)

    private fun login(password: String = "new-secret"): BrowserLogin =
        requireNotNull(BrowserLogin.from("https://github.com", "alice@example.com", listOf(password, password)))

    private fun item(fields: MutableMap<String, String>) = VaultItem(
        id = "1", type = "password", title = "GitHub", fields = fields,
    )

    @Test
    fun `first password set on an existing login does not record history`() {
        val original = item(mutableMapOf("url" to "https://github.com", "username" to "alice@example.com"))
        val items = listOf(original)
        val login = login()
        val decision = login.decide(items, "alice@example.com", both)
        val updated = login.prepare(items, "alice@example.com", both, decision) { error("must not create") }
        assertNotNull(updated)
        assertNull(updated!!.fields["history"])
        assertEquals("new-secret", updated.fields["password"])
    }

    @Test
    fun `changing an existing password still records the old value`() {
        val original = item(
            mutableMapOf("url" to "https://github.com", "username" to "alice@example.com", "password" to "old-secret"),
        )
        val items = listOf(original)
        val login = login()
        val decision = login.decide(items, "alice@example.com", both)
        val updated = login.prepare(items, "alice@example.com", both, decision) { error("must not create") }
        assertNotNull(updated)
        val history = History.parse(updated!!.fields["history"])
        assertEquals(1, history.size)
        assertEquals("old-secret", history.single().old)
    }
}
