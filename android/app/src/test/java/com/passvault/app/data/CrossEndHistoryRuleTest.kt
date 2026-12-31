package com.passvault.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 密码修改历史记录条件（G 跨端）：与扩展端 vaultops.saveItemIntoVault 对齐——
 * 只有 password 类型、旧密码非空、新密码非空且不同才记「修改密码」历史。
 */
class CrossEndHistoryRuleTest {

    @Test
    fun `records only when an existing non-empty password changes to a different non-empty one`() {
        assertTrue(History.shouldRecordPasswordChange("password", "old", "new"))
    }

    @Test
    fun `first password assignment is not a password change`() {
        assertFalse(History.shouldRecordPasswordChange("password", "", "new"))
        assertFalse(History.shouldRecordPasswordChange("password", null, "new"))
    }

    @Test
    fun `clearing the password is not a password change`() {
        assertFalse(History.shouldRecordPasswordChange("password", "old", ""))
        assertFalse(History.shouldRecordPasswordChange("password", "old", null))
    }

    @Test
    fun `same password and non password types are ignored`() {
        assertFalse(History.shouldRecordPasswordChange("password", "same", "same"))
        assertFalse(History.shouldRecordPasswordChange("note", "old", "new"))
        assertFalse(History.shouldRecordPasswordChange("custom", "old", "new"))
    }
}
