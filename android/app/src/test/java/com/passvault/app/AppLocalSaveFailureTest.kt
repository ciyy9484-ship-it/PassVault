package com.passvault.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException

/**
 * 本地缓存写入失败（存储只读/写满）时，编辑页仍先 toast「已保存」并返回首页，
 * 落盘失败只在首页顶部留一行被截断的灰色小字；重启后条目丢失，用户全程以为已保存。
 * persist 的 catch 必须再弹一条明确的「保存失败」toast 文案（并保留失败原因）。
 */
class AppLocalSaveFailureTest {

    @Test
    fun `failure message says not saved and keeps the cause`() {
        val msg = localSaveFailureMessage(FileNotFoundException("open failed: EACCES (Permission denied)"))
        assertTrue("应明确告知保存失败：" + msg, msg.contains("保存失败"))
        assertTrue("应说明修改未写入本机存储：" + msg, msg.contains("未写入本机存储"))
        assertTrue("应保留底层原因方便排查：" + msg, msg.contains("EACCES"))
    }

    @Test
    fun `failure message falls back when cause has no text`() {
        val msg = localSaveFailureMessage(IOException())
        assertTrue("应明确告知保存失败：" + msg, msg.contains("保存失败"))
        assertTrue("应说明修改未写入本机存储：" + msg, msg.contains("未写入本机存储"))
        assertFalse("没有原因时不应出现空括号：" + msg, msg.contains("（）"))
        val msgNull = localSaveFailureMessage(null)
        assertTrue("null 异常也要有提示：" + msgNull, msgNull.contains("保存失败"))
        assertFalse("null 异常时不应出现空括号：" + msgNull, msgNull.contains("（）"))
    }

    @Test
    fun `local save failure banner clears after a later successful save`() {
        // 只读/写满失败后首页会留一行「本地保存失败：…」；存储恢复后成功保存应恢复常规状态，不能一直误导用户
        org.junit.Assert.assertEquals("本地模式（未配置 WebDAV）", syncStatusAfterLocalSave(LOCAL_SAVE_FAIL_PREFIX + "EACCES", "本地模式（未配置 WebDAV）"))
        org.junit.Assert.assertEquals("WebDAV 已连接 · 自动同步开启", syncStatusAfterLocalSave(LOCAL_SAVE_FAIL_PREFIX + "disk full", "WebDAV 已连接 · 自动同步开启"))
        // 不覆盖同步中 / 已同步 / 同步失败等非保存失败状态
        org.junit.Assert.assertEquals("同步中…", syncStatusAfterLocalSave("同步中…", "本地模式（未配置 WebDAV）"))
        org.junit.Assert.assertEquals("已同步 · 17:40", syncStatusAfterLocalSave("已同步 · 17:40", "本地模式（未配置 WebDAV）"))
        org.junit.Assert.assertEquals("同步失败：timeout", syncStatusAfterLocalSave("同步失败：timeout", "本地模式（未配置 WebDAV）"))
    }
}
