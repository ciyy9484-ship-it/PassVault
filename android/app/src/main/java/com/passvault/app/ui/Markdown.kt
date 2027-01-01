package com.passvault.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.passvault.app.data.JsText
import com.passvault.app.data.KdbxVault
import com.passvault.app.data.NoteImages
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 轻量 Markdown 渲染（笔记正文）。
 * 支持：# 标题、- 列表、- [ ] 任务、> 引用、--- 分隔线、``` 代码块、
 * **加粗** *斜体* ~~删除线~~ `行内代码` [文字](链接)。
 * 仅供展示：解析前不需要转义（AnnotatedString 按字面文本绘制，无 HTML 注入面）。
 * 空白判定与正则 `\s` 对齐扩展 markdown.js：行 trim/判空走 JsText（JS trim：BOM/NBSP 算空白，U+001C–1F 不算），
 * 正则里的 `\s` 用 JS_WS 字符类（Java `\s` 只含 ASCII 空白，会漏 NBSP/BOM/全角空格）。
 */
/** 与 JS `\s` 等价的字符类内容（同 JsText.isWhitespace）：TAB/LF/VT/FF/CR/空格、NBSP、BOM、U+2028/2029 与 Zs 空格 */
private const val JS_WS = "\\t\\n\\x0B\\x0C\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

object Md {

    /** 去掉 Markdown 标记后的纯文本，用于卡片预览 */
    fun plain(s: String): String = s.lines().mapNotNull { raw ->
        val l = JsText.trim(raw)
        when {
            l.isEmpty() || l.startsWith("```") -> null
            l.startsWith("---") && l.length >= 3 -> null
            else -> l
                .replace(Regex("^#{1,6}[$JS_WS]+"), "")
                .replace(Regex("^[-*][$JS_WS]+\\[( |x|X)\\][$JS_WS]*"), "○ ")
                .replace(Regex("^[-*][$JS_WS]+"), "· ")
                .replace(Regex("^>[$JS_WS]?"), "")
                .replace("**", "")
                .replace("__", "")
                .replace("~~", "")
                .replace("`", "")
                .let { t ->
                    if (!t.contains("](")) return@let t
                    // 字符类排除 [ 和 ]，URL 部分也排除 [ ]：避免未闭合 `![a](x` 重复时一路扫到串尾（O(n²)）
                    t.replace(Regex("!\\[([^\\[\\]]*)\\]\\([^)\\[\\]]*\\)"), "$1")
                        .replace(Regex("\\[([^\\[\\]]*)\\]\\([^)\\[\\]]*\\)"), "$1")
                }
                .let { JsText.trim(it) }
                .ifEmpty { null }
        }
    }.joinToString("\n")

    private val HR_RE = Regex("^-{3,}$")
    private val H_RE = Regex("^#{1,3}[$JS_WS]+.*$")
    private val TASK_RE = Regex("^[-*][$JS_WS]+\\[( |x|X)\\][$JS_WS]*.*$")
    private val TASK_PREFIX_RE = Regex("^[-*][$JS_WS]+\\[( |x|X)\\][$JS_WS]*")
    private val BULLET_RE = Regex("^[-*][$JS_WS]+.*$")
    private val BULLET_PREFIX_RE = Regex("^[-*][$JS_WS]+")
    private val QUOTE_RE = Regex("^>[$JS_WS]?.*$")
    private val QUOTE_PREFIX_RE = Regex("^>[$JS_WS]?")

    /** 渲染为 AnnotatedString */
    fun build(
        src: String,
        base: Color,
        primary: Color,
        sub: Color,
    ): AnnotatedString = buildAnnotatedString {
        var inCodeBlock = false
        val lines = src.lines()
        lines.forEachIndexed { idx, raw ->
            if (idx > 0) append("\n")
            val line = JsText.trimEnd(raw)

            if (JsText.trim(line).startsWith("```")) {
                inCodeBlock = !inCodeBlock
                return@forEachIndexed
            }
            if (inCodeBlock) {
                pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = base, background = sub.copy(alpha = 0.14f)))
                append(if (JsText.isBlank(line)) " " else line)
                pop()
                return@forEachIndexed
            }

            val trimmed = JsText.trim(line)
            when {
                trimmed.matches(HR_RE) -> {
                    pushStyle(SpanStyle(color = sub))
                    append("────────────")
                    pop()
                }
                trimmed.matches(H_RE) -> {
                    val level = trimmed.takeWhile { it == '#' }.length
                    val body = JsText.trim(trimmed.dropWhile { it == '#' })
                    val style = when (level) {
                        1 -> SpanStyle(fontWeight = FontWeight.Bold, fontSize = 19.sp, color = base)
                        2 -> SpanStyle(fontWeight = FontWeight.Bold, fontSize = 16.5.sp, color = base)
                        else -> SpanStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = base)
                    }
                    inline(body, style, base, primary, sub)
                }
                trimmed.matches(TASK_RE) -> {
                    val done = TASK_PREFIX_RE.find(trimmed)?.value?.contains("[x]", true) == true
                    pushStyle(SpanStyle(color = if (done) primary else sub))
                    append(if (done) "☑ " else "☐ ")
                    pop()
                    inline(trimmed.replace(TASK_PREFIX_RE, ""), SpanStyle(color = base), base, primary, sub)
                }
                trimmed.matches(BULLET_RE) -> {
                    pushStyle(SpanStyle(color = primary))
                    append("•  ")
                    pop()
                    inline(trimmed.replace(BULLET_PREFIX_RE, ""), SpanStyle(color = base), base, primary, sub)
                }
                trimmed.matches(QUOTE_RE) -> {
                    pushStyle(SpanStyle(color = sub, fontStyle = FontStyle.Italic))
                    append("▎ ")
                    inline(trimmed.replace(QUOTE_PREFIX_RE, ""), SpanStyle(color = sub), base, primary, sub)
                    pop()
                }
                JsText.isBlank(trimmed) -> { /* 空行 */ }
                else -> inline(trimmed, SpanStyle(color = base), base, primary, sub)
            }
        }
    }

    /** 行内标记解析：先取最早命中的标记，命中后对其内部递归（支持粗斜体等简单嵌套） */
    private fun AnnotatedString.Builder.inline(
        text: String,
        style: SpanStyle,
        base: Color,
        primary: Color,
        sub: Color,
    ) {
        var rest = text
        while (rest.isNotEmpty()) {
            var best: MatchResult? = null
            var bestIdx = -1
            INLINE_PATTERNS.forEachIndexed { i, p ->
                val m = p.find(rest)
                val cur = best
                if (m != null && (cur == null || m.range.first < cur.range.first)) {
                    best = m
                    bestIdx = i
                }
            }
            val m = best
            if (m == null) {
                pushStyle(style)
                append(rest)
                pop()
                return
            }
            // 命中标记之前的普通文本
            if (m.range.first > 0) {
                pushStyle(style)
                append(rest.substring(0, m.range.first))
                pop()
            }
            when (bestIdx) {
                0 -> inline(m.groupValues[1], style.copy(fontWeight = FontWeight.Bold), base, primary, sub)
                1 -> inline(m.groupValues[1], style.copy(textDecoration = TextDecoration.LineThrough), base, primary, sub)
                2 -> {
                    pushStyle(style.copy(fontFamily = FontFamily.Monospace, background = sub.copy(alpha = 0.14f)))
                    append(m.groupValues[1])
                    pop()
                }
                3 -> {
                    val label = m.groupValues[1]
                    val url = m.groupValues[2]
                    val linkStyle = style.copy(color = primary, textDecoration = TextDecoration.Underline)
                    try {
                        withLink(
                            LinkAnnotation.Url(
                                url,
                                TextLinkStyles(style = linkStyle),
                            ),
                        ) {
                            pushStyle(linkStyle)
                            append(label)
                            pop()
                        }
                    } catch (_: Exception) {
                        // LinkAnnotation 不可用时降级为纯着色文本
                        pushStyle(linkStyle)
                        append(label)
                        pop()
                    }
                }
                4 -> inline(m.groupValues[1], style.copy(fontStyle = FontStyle.Italic), base, primary, sub)
            }
            // 命中标记之后的剩余文本继续迭代（不递归，避免大量标记时栈溢出）
            rest = rest.substring(m.range.last + 1)
        }
    }

    private val INLINE_PATTERNS = listOf(
        Regex("""\*\*(.+?)\*\*"""),                      // 加粗
        Regex("""~~(.+?)~~"""),                          // 删除线
        Regex("""`([^`]+?)`"""),                         // 行内代码
        // 字符类排除 [ 和 ]，URL 也排除 [ ]：避免未闭合 `[a](https://x` 重复时一路扫到串尾（O(n²)）
        Regex("""\[([^\[\]]+)]\((https?://[^$JS_WS)\[\]]+)\)"""), // 链接
        Regex("""(?<!\*)\*([^*$JS_WS][^*]*?)\*(?!\*)"""),    // 斜体
    )
}

/** 笔记正文的 Markdown 展示 */
@Composable
fun MdText(markdown: String, modifier: Modifier = Modifier) {
    val base = vaultPalette().text
    val primary = vaultPalette().accent
    val sub = vaultPalette().muted
    BasicText(
        text = Md.build(markdown, base, primary, sub),
        modifier = modifier,
        style = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, color = base),
    )
}

/**
 * 笔记正文富展示：文本走 Markdown，独立成行的 ![](monica-image://<id>) 渲染为图片。
 */
@Composable
fun MdRich(markdown: String, modifier: Modifier = Modifier) {
    val imageLine = Regex("^!\\[[^\\[\\]]*\\]\\(" + Regex.escape(KdbxVault.IMAGE_REF_PREFIX) + "([^\\)$JS_WS\\[\\]]+)\\)[$JS_WS]*$")
    Column(modifier = modifier) {
        val textBuf = StringBuilder()
        @Composable fun flush() {
            if (textBuf.isNotBlank()) {
                MdText(textBuf.toString(), modifier = Modifier.fillMaxWidth())
                textBuf.clear()
            }
        }
        for (raw in markdown.lines()) {
            val m = imageLine.find(JsText.trim(raw))
            if (m != null) {
                flush()
                NoteImageBlock(imageId = m.groupValues[1])
            } else {
                textBuf.append(raw).append('\n')
            }
        }
        flush()
    }
}

@Composable
private fun NoteImageBlock(imageId: String) {
    var bmp by remember(imageId) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var missing by remember(imageId) { mutableStateOf(false) }
    LaunchedEffect(imageId) {
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            NoteImages.load(imageId)
        }
        bmp = loaded
        missing = loaded == null
    }
    val loaded = bmp
    if (loaded != null) {
        VaultCard(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            androidx.compose.foundation.Image(
                bitmap = loaded,
                contentDescription = null,
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                contentScale = androidx.compose.ui.layout.ContentScale.FillWidth,
            )
        }
    } else {
        Text(
            // 文件确实不在时不要一直显示「加载中」
            if (missing) "🖼️ 图片文件不存在（可能还没同步到这台设备）" else "🖼️ 图片加载中…",
            fontSize = 12.5.sp,
            color = vaultPalette().muted,
            modifier = Modifier.padding(vertical = 6.dp),
        )
    }
}
