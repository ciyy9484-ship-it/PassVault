/**
 * 笔记 Markdown：plain() 与 render() 对齐 Android 端 Markdown.kt 的 Md.plain / Md.build 语法。
 *
 * render() 输出 HTML 字符串（给 popup 的 innerHTML 用）：
 * - 先整体 HTML 转义，再套用 Markdown 标记；链接只允许 http/https，图片只允许 monica-image://<id>
 * - 图片渲染成 <img class="md-img" data-img-id="<id>">，popup 再从 KDBX 二进制加载 data URL
 */
(function (root) {
  'use strict';

  // 字符类排除 [ 和 ]，避免大量 "[" 无 "]" 时回溯成 O(n²)（1MB 文本卡十几秒）。
  // 图片 id 与链接 URL 都排除 [ ] ) 空白：未闭合的 `![a](monica-image://x` / `[a](https://x` 重复出现时，
  // 能越过下一个起点的字符类（旧 `[^)\s]+` / `[^)]*`）会一路扫到串尾 → O(n²)（420KB 卡 7 秒）；
  // `[` 作为停止符把每次匹配限制在一段内，非法字符仍由 safeId 过滤（保持既有渲染行为）
  const IMAGE_RE = /!\[([^\[\]]*)\]\(monica-image:\/\/([^)\s\[\]]+)\)/g;
  const LINK_RE = /\[([^\[\]]+)\]\((https?:\/\/[^\s)\[\]]+)\)/g;

  function plain(s) {
    const out = [];
    for (const raw of String(s == null ? '' : s).split('\n')) {
      const l = raw.trim();
      if (!l || l.startsWith('```') || (l.startsWith('---') && l.length >= 3)) continue;
      let t = l
        .replace(/^#{1,6}\s+/, '')
        .replace(/^[-*]\s+\[( |x|X)\]\s*/, '○ ')
        .replace(/^[-*]\s+/, '· ')
        .replace(/^>\s?/, '')
        .replace(/\*\*/g, '')
        .replace(/__/g, '')
        .replace(/~~/g, '')
        .replace(/`/g, '');
      if (t.includes('](')) {
        // 字符类排除 [ 和 ]，URL 部分也排除 [ ]：避免未闭合 `![a](x` 重复时一路扫到串尾（O(n²)）
        t = t
          .replace(/!\[([^\[\]]*)\]\([^)\[\]]*\)/g, '$1')
          .replace(/\[([^\[\]]*)\]\([^)\[\]]*\)/g, '$1');
      }
      t = t.trim();
      if (t) out.push(t);
    }
    return out.join('\n');
  }

  function escapeHtml(s) {
    return String(s == null ? '' : s)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  /** 行内标记：**加粗**、~~删除线~~、`代码`、[链接](https://…)、*斜体*、图片引用（已转义文本上操作） */
  function inline(escaped) {
    let s = escaped;
    if (s.includes('](')) {
      // 图片引用（转义后仍是 ![...](monica-image://id)）
      s = s.replace(IMAGE_RE, (_, alt, id) => {
        // id 原样保留：inline() 的输入已整体 HTML 转义（" < > & 已变实体），直接放进属性值即安全；
        // 不再删字符——data-img-id 要与 KDBX 二进制名 img-<id> 对应，删点号等会让图片显示「未找到二进制」
        const safeId = String(id);
        return '<img class="md-img" data-img-id="' + safeId + '" alt="' + alt + '">';
      });
      // 链接：仅 http/https
      s = s.replace(LINK_RE, (_, label, url) => {
        const safeUrl = url.replace(/&amp;/g, '&').replace(/"/g, '%22');
        if (!/^https?:\/\//i.test(safeUrl)) return label;
        return '<a href="' + escapeHtml(safeUrl) + '" target="_blank" rel="noopener">' + label + '</a>';
      });
    }
    // 行内代码先占位，避免内部被加粗/斜体处理
    const codes = [];
    s = s.replace(/`([^`]+)`/g, (_, code) => {
      codes.push(code);
      return '\u0000CODE' + (codes.length - 1) + '\u0000';
    });
    s = s.replace(/\*\*([\s\S]+?)\*\*/g, '<strong>$1</strong>');
    s = s.replace(/~~([\s\S]+?)~~/g, '<del>$1</del>');
    s = s.replace(/(^|[^*])\*([^*\s][^*]*?)\*(?!\*)/g, '$1<em>$2</em>');
    s = s.replace(/\u0000CODE(\d+)\u0000/g, (_, i) => '<code>' + codes[Number(i)] + '</code>');
    return s;
  }

  function render(src) {
    const lines = String(src == null ? '' : src).split('\n');
    const html = [];
    let inCode = false;
    let codeLines = [];
    let listOpen = false;
    const closeList = () => {
      if (listOpen) {
        html.push('</ul>');
        listOpen = false;
      }
    };
    for (const raw of lines) {
      const line = raw.replace(/\s+$/, '');
      if (line.trim().startsWith('```')) {
        closeList();
        if (inCode) {
          html.push('<pre class="md-code"><code>' + escapeHtml(codeLines.join('\n')) + '</code></pre>');
          codeLines = [];
          inCode = false;
        } else {
          inCode = true;
        }
        continue;
      }
      if (inCode) {
        codeLines.push(line);
        continue;
      }
      const trimmed = line.trim();
      if (!trimmed) {
        closeList();
        continue;
      }
      if (/^-{3,}$/.test(trimmed)) {
        closeList();
        html.push('<hr>');
        continue;
      }
      const h = /^(#{1,3})\s+(.*)$/.exec(trimmed);
      if (h) {
        closeList();
        const level = h[1].length;
        html.push('<h' + (level + 2) + ' class="md-h' + level + '">' + inline(escapeHtml(h[2])) + '</h' + (level + 2) + '>');
        continue;
      }
      const task = /^[-*]\s+\[( |x|X)\]\s*(.*)$/.exec(trimmed);
      if (task) {
        if (!listOpen) {
          html.push('<ul class="md-list">');
          listOpen = true;
        }
        const done = task[1].toLowerCase() === 'x';
        html.push('<li class="md-task">' + (done ? '☑ ' : '☐ ') + inline(escapeHtml(task[2])) + '</li>');
        continue;
      }
      const bullet = /^[-*]\s+(.*)$/.exec(trimmed);
      if (bullet) {
        if (!listOpen) {
          html.push('<ul class="md-list">');
          listOpen = true;
        }
        html.push('<li>' + inline(escapeHtml(bullet[1])) + '</li>');
        continue;
      }
      closeList();
      const quote = /^>\s?(.*)$/.exec(trimmed);
      if (quote) {
        html.push('<blockquote class="md-quote">' + inline(escapeHtml(quote[1])) + '</blockquote>');
        continue;
      }
      html.push('<p class="md-p">' + inline(escapeHtml(trimmed)) + '</p>');
    }
    if (inCode) {
      html.push('<pre class="md-code"><code>' + escapeHtml(codeLines.join('\n')) + '</code></pre>');
    }
    closeList();
    return html.join('\n');
  }

  const api = { plain, render, escapeHtml };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).md = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
