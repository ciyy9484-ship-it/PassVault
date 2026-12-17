package com.passvault.app.bitwarden

import com.passvault.app.data.History
import com.passvault.app.data.Vault
import com.passvault.app.data.VaultItem

/**
 * 把 Bitwarden 拉取结果并进本地保险库。
 *
 * 不碰 Android API，便于单测；[com.passvault.app.App] 只负责保存会话、刷新界面和落盘。
 * 合并规则：
 * - 本地有同标题+账号+密码、但还没 bwId 的条目 → 视为同一条，直接认领，避免重复
 * - 内容没变就跳过（空字段与缺字段视为相同：Bitwarden 存不下这个区别）
 * - 内容不同时比较「远端 revisionDate」与「本地最后一次修改」：本地更晚就保留本地，绝不静默覆盖
 */
object BwMerge {

    /** 推送成功时写进历史的动作名（判断「本地修改时间」时排除：它不代表用户改了内容） */
    const val PUSH_ACTION = "同步到 Bitwarden"

    data class Report(
        val created: Int,
        val updated: Int,
        val unchanged: Int,
        val skippedLocal: Int,
        /** 本地已删除（墓碑）、远端仍存在的条目数：保持删除，不复活 */
        val keptDeleted: Int = 0,
        /** 被远端覆盖的条目及原因（写日志用） */
        val replaced: List<String> = emptyList(),
        /** 和带 bwId 的条目重复而被收起（进回收站）的本地无主条目数 */
        val mergedDuplicates: Int = 0,
    )

    /** PassVault 自己的记账字段：Bitwarden 里没有，不能拿它们判断内容有没有变 */
    private val BOOKKEEPING = setOf("history", "bwId", "bwDirty", "bwDeleted")

    /**
     * 空字段与缺字段等价：推上去再拉回来只会多出空键，不应算作改动。
     * 记账字段也要忽略：否则每次拉取都判定「内容变了」，多一条「被 Bitwarden 更新覆盖」历史。
     * isMarkdown 是 KDBX 解码给笔记补的派生字段（见 App.comparableItems），Bitwarden 里没有。
     */
    private fun comparable(item: VaultItem): Map<String, String> = item.fields.filter { (key, value) ->
        key !in BOOKKEEPING && value.isNotBlank() && !(key == "isMarkdown" && item.type == "note")
    }

    fun contentDiffers(a: VaultItem, b: VaultItem): Boolean = diffReason(a, b) != null

    /** 内容差异的一行说明（写进应用日志，方便排查「为什么这条被远端覆盖」）；没有差异返回 null */
    internal fun diffReason(a: VaultItem, b: VaultItem): String? {
        if (a.type != b.type) return "类型 ${a.type} → ${b.type}"
        if (a.title != b.title) return "标题「${a.title}」→「${b.title}」"
        if (a.favorite != b.favorite) return "收藏 ${a.favorite} → ${b.favorite}"
        val fa = comparable(a)
        val fb = comparable(b)
        if (fa != fb) {
            val keys = (fa.keys + fb.keys).filter { fa[it] != fb[it] }
            return "字段 ${keys.joinToString(",")}"
        }
        val ea = a.entries.filter { it.key.isNotBlank() }
        val eb = b.entries.filter { it.key.isNotBlank() }
        if (ea != eb) return "自定义字段（${ea.size} → ${eb.size} 条）"
        return null
    }

    /**
     * 本地最后一次修改该条目内容的时间。
     * updatedAt 覆盖所有本地编辑（改名、改备注、改标签、拖排序…）；历史上的「修改密码」再兜一层。
     * Bitwarden 同步自己写下的记录（推送成功、被远端覆盖、保留本地）都不算本地修改。
     */
    private fun localEditedAt(item: VaultItem): Long = maxOf(
        History.parse(item.fields["history"])
            .filterNot { it.a.contains("Bitwarden") }
            .maxOfOrNull { it.t } ?: 0L,
        item.updatedAt,
    )

    /**
     * 设备墙钟与服务器 revisionDate 之间允许的误差。本地时间比服务器快一点是常态，
     * 没有这个窗口时「本地修改更晚」永远成立，远端更新永远合不进来。
     */
    private const val CLOCK_SKEW_TOLERANCE_MS = 60_000L

    fun apply(local: Vault, result: BwImport.BwPullResult): Report {
        // 墓碑也要参与匹配：本地删掉的条目在 Bitwarden 侧仍然存在（PassVault 不推删除），
        // 如果只按「未删除」建索引，每次拉取都会把它当新条目重新插入——删除永远失效。
        val existing = local.items
            .filter { !it.fields["bwId"].isNullOrBlank() }
            .associateBy { it.fields["bwId"] }
        var created = 0
        var updated = 0
        var unchanged = 0
        var skippedLocal = 0
        var keptDeleted = 0
        val replaced = mutableListOf<String>()

        for (item in result.mapped) {
            val cur = existing[item.fields["bwId"]]
            if (cur?.deleted == true) {
                // 本地已删除：保持删除，不复活也不覆盖
                keptDeleted++
                continue
            }
            // 本地已有同一条目（同标题+账号+密码的登录，或同标题+正文的笔记）但还没 bwId：
            // 视为同一条，直接认领，避免重复出条目
            val twin = if (cur == null) local.items.firstOrNull { candidate ->
                !candidate.deleted && candidate.fields["bwId"].isNullOrBlank() && isTwin(candidate, item)
            } else null
            if (cur == null && twin != null) {
                item.fields["bwId"]?.let { id ->
                    twin.fields["bwId"] = id
                    // 认领时把远端独有的字段补进来（TOTP/备注/URL/收藏/标签/自定义字段），
                    // 本地已有的值不覆盖。不能 touch()：那会把 updatedAt 刷成现在，
                    // 此后每次拉取都判「本地较新保留」，远端字段永远进不来。
                    mergeRemoteFieldsInto(twin, item)
                    History.record(twin.fields, "从 Bitwarden 认领")
                    updated++
                }
            } else if (cur == null) {
                local.items.add(0, item)
                created++
            } else if (contentDiffers(cur, item)) {
                val remoteRev = item.fields["bwId"]?.let { result.revisions[it] }
                if (remoteRev != null && localEditedAt(cur) > remoteRev + CLOCK_SKEW_TOLERANCE_MS) {
                    // 远端确实有更新，但本地在它之后也改过：保留本地，绝不静默覆盖
                    History.record(cur.fields, "Bitwarden 远端有更新，但本地修改更晚，已保留本地版本")
                    skippedLocal++
                } else {
                    // 整体替换实例，不原地 clear/putAll（同步编码线程可能正在读旧实例）
                    val idx = local.items.indexOfFirst { it.id == cur.id }
                    val replacement = item.copy(id = cur.id, createdAt = cur.createdAt)
                    replacement.updatedAt = maxOf(System.currentTimeMillis(), cur.updatedAt + 1)
                    // 保留本地的修改历史（含旧密码），再追加一条「被覆盖」
                    cur.fields["history"]?.let { replacement.fields["history"] = it }
                    // Bitwarden 的「文件夹」只是一个标签位；远端没有文件夹时不拿空标签盖掉本地标签
                    if (item.tags.isEmpty()) replacement.tags = cur.tags
                    History.record(replacement.fields, "被 Bitwarden 更新覆盖", cur.fields["password"])
                    diffReason(cur, item)?.let { replaced += "${cur.title}：$it" }
                    if (idx >= 0) local.items[idx] = replacement else local.items.add(0, replacement)
                    updated++
                }
            } else {
                unchanged++
            }
        }
        // 旧版本拉取时笔记不会认领，本机可能已经留着「本地原件 + 带 bwId 的拉取副本」两份。
        // 和带 bwId 的条目内容一模一样的本地无主条目，把独有字段并过去后收起（墓碑进回收站），只留一份。
        var mergedDuplicates = 0
        val linked = local.items.filter { !it.deleted && !it.fields["bwId"].isNullOrBlank() }
        for (keep in linked) {
            val dups = local.items.filter { cand ->
                cand.id != keep.id && !cand.deleted && cand.fields["bwId"].isNullOrBlank() && isTwin(cand, keep)
            }
            for (dup in dups) {
                mergeRemoteFieldsInto(keep, dup)
                dup.deleted = true
                dup.touch()
                mergedDuplicates++
            }
        }
        local.rev += 1
        local.updatedAt = System.currentTimeMillis()
        return Report(created, updated, unchanged, skippedLocal, keptDeleted, replaced, mergedDuplicates)
    }

    /** 笔记正文归一：换行风格和末尾空白不算差异 */
    private fun noteBody(s: String?): String = s.orEmpty().replace("\r\n", "\n").trimEnd()

    /** 两个条目内容是否「一模一样」：登录比 标题+账号+密码，笔记比 标题+正文 */
    private fun isTwin(a: VaultItem, b: VaultItem): Boolean {
        if (a.type != b.type) return false
        if (!a.title.equals(b.title, ignoreCase = true)) return false
        return when (a.type) {
            "password" -> (a.fields["username"] ?: "") == (b.fields["username"] ?: "") &&
                (a.fields["password"] ?: "") == (b.fields["password"] ?: "")
            "note" -> noteBody(a.fields["content"]) == noteBody(b.fields["content"])
            else -> false
        }
    }

    /** 把远端条目独有的字段补进本地条目；本地已有的非空值一律保留 */
    private fun mergeRemoteFieldsInto(local: VaultItem, remote: VaultItem) {
        for ((key, value) in remote.fields) {
            if (key == "bwId" || key == "history" || value.isBlank()) continue
            if (local.fields[key].isNullOrBlank()) local.fields[key] = value
        }
        if (local.tags.isEmpty() && remote.tags.isNotEmpty()) local.tags = remote.tags
        if (remote.favorite) local.favorite = true
        for (entry in remote.entries) {
            if (local.entries.none { it.key == entry.key }) local.entries.add(entry.copy())
        }
    }

    /** 状态栏文案：新增 / 更新 / 不变 / 本地较新保留 */
    fun status(report: Report): String = buildString {
        append("已同步 Bitwarden：新增 ").append(report.created).append(" · 更新 ").append(report.updated)
        if (report.unchanged > 0) append(" · 不变 ").append(report.unchanged)
        if (report.skippedLocal > 0) append(" · 本地较新保留 ").append(report.skippedLocal)
        if (report.keptDeleted > 0) append(" · 本地已删除 ").append(report.keptDeleted)
        if (report.mergedDuplicates > 0) append(" · 合并重复 ").append(report.mergedDuplicates)
    }
}
