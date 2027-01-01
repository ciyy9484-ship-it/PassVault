package com.passvault.app.data

import java.text.Collator
import java.util.Locale

/** 左侧标签栏的顺序规则（纯函数，方便单测） */
internal object TagOrder {

    /**
     * 当前实际显示的标签顺序：保存过的自定义顺序优先（已不存在的标签忽略），
     * 新出现的标签按中文排序排在后面。
     */
    fun ordered(present: List<String>, saved: List<String>): List<String> {
        val all = present.map { JsText.trim(it) }.filter { !JsText.isBlank(it) }.distinct()
        val known = saved.map { JsText.trim(it) }.filter { it in all }.distinct()
        val collator = Collator.getInstance(Locale.CHINA)
        val rest = all.filter { it !in known }.sortedWith(Comparator { a, b -> collator.compare(a, b) })
        return known + rest
    }

    /** 删除标签时的名称清洗：等价扩展 removeTagInVault 的 String(tag || '').trim()（共享向量 interop/tag-remove-cases.json） */
    fun normalizeTag(raw: String): String = JsText.trim(raw)

    /** 新标签输入清洗：按逗号/分号/冒号拆分（KDBX 标签分隔符），去控制字符、JS trim、去重（共享向量 interop/tag-cases.json） */
    fun parseInput(raw: String): List<String> {
        val sep = Regex("[,，;；:：]")
        return sanitizeXmlText(raw).split(sep)
            .map { JsText.trim(it) }
            .filter { it.isNotEmpty() }
            .distinct()
    }
}
