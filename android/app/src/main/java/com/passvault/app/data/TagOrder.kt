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
        val all = present.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val known = saved.map { it.trim() }.filter { it in all }.distinct()
        val collator = Collator.getInstance(Locale.CHINA)
        val rest = all.filter { it !in known }.sortedWith(Comparator { a, b -> collator.compare(a, b) })
        return known + rest
    }

    /** 把 [tag] 在顺序里上移/下移 [delta] 位；越界或找不到时原样返回 */
    fun moved(order: List<String>, tag: String, delta: Int): List<String> {
        val i = order.indexOf(tag)
        val j = i + delta
        if (i < 0 || j !in order.indices) return order
        val out = order.toMutableList()
        val tmp = out[i]
        out[i] = out[j]
        out[j] = tmp
        return out
    }
}
