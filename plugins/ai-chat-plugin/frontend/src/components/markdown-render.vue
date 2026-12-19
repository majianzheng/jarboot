<template>
  <div class="md-body" v-html="html"></div>
</template>

<script setup lang="ts">
import { computed } from 'vue';

const props = defineProps<{ content: string }>();

function esc(s: any): string {
  return String(s ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function inline(text: string): string {
  let s = esc(text);
  s = s.replace(/`([^`]+)`/g, (_, c) => `<code>${c}</code>`);
  s = s.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
  s = s.replace(/(^|[^*])\*([^*\n]+)\*/g, '$1<em>$2</em>');
  s = s.replace(/\[([^\]]+)\]\(([^)\s]+)\)/g, '<a href="$2" target="_blank" rel="noopener">$1</a>');
  return s;
}

function codeBlock(lang: string, code: string): string {
  return (
    `<div class="md-code"><div class="md-code-head"><span class="md-code-lang">${esc(lang || 'text')}</span>` +
    `<button class="md-copy" type="button" data-copy="${esc(code)}">复制</button></div>` +
    `<pre><code>${esc(code)}</code></pre></div>`
  );
}

function splitRow(line: string): string[] {
  return line
    .replace(/^\|/, '')
    .replace(/\|$/, '')
    .split('|')
    .map(c => c.trim());
}

function textBlock(text: string): string {
  const lines = text.replace(/\r\n/g, '\n').split('\n');
  let out = '';
  let i = 0;
  while (i < lines.length) {
    const trimmed = lines[i].trim();
    if (!trimmed) {
      i++;
      continue;
    }
    const hm = /^(#{1,6})\s+(.*)$/.exec(trimmed);
    if (hm) {
      out += `<h${hm[1].length}>${inline(hm[2])}</h${hm[1].length}>`;
      i++;
      continue;
    }
    if (/^(-{3,}|\*{3,}|_{3,})$/.test(trimmed)) {
      out += '<hr>';
      i++;
      continue;
    }
    if (/^>\s?/.test(trimmed)) {
      const buf: string[] = [];
      while (i < lines.length && /^>\s?/.test(lines[i].trim())) {
        buf.push(lines[i].trim().replace(/^>\s?/, ''));
        i++;
      }
      out += `<blockquote>${inline(buf.join(' '))}</blockquote>`;
      continue;
    }
    if (trimmed.includes('|') && i + 1 < lines.length && /^\s*\|?[\s:|-]+\|?\s*$/.test(lines[i + 1])) {
      const header = splitRow(trimmed);
      i += 2;
      const rows: string[][] = [];
      while (i < lines.length && lines[i].trim().includes('|')) {
        rows.push(splitRow(lines[i].trim()));
        i++;
      }
      out += '<div class="md-table-wrap"><table><thead><tr>';
      header.forEach(c => (out += `<th>${inline(c)}</th>`));
      out += '</tr></thead><tbody>';
      rows.forEach(r => {
        out += '<tr>';
        r.forEach(c => (out += `<td>${inline(c)}</td>`));
        out += '</tr>';
      });
      out += '</tbody></table></div>';
      continue;
    }
    if (/^[-*+]\s+/.test(trimmed)) {
      const items: string[] = [];
      while (i < lines.length && /^[-*+]\s+/.test(lines[i].trim())) {
        items.push(lines[i].trim().replace(/^[-*+]\s+/, ''));
        i++;
      }
      out += '<ul>' + items.map(x => `<li>${inline(x)}</li>`).join('') + '</ul>';
      continue;
    }
    if (/^\d+[.)]\s+/.test(trimmed)) {
      const items: string[] = [];
      while (i < lines.length && /^\d+[.)]\s+/.test(lines[i].trim())) {
        items.push(lines[i].trim().replace(/^\d+[.)]\s+/, ''));
        i++;
      }
      out += '<ol>' + items.map(x => `<li>${inline(x)}</li>`).join('') + '</ol>';
      continue;
    }
    const para = [trimmed];
    i++;
    while (i < lines.length) {
      const nt = lines[i].trim();
      if (
        !nt ||
        /^(#{1,6})\s/.test(nt) ||
        /^[-*+]\s+/.test(nt) ||
        /^\d+[.)]\s+/.test(nt) ||
        /^>\s?/.test(nt) ||
        /^(-{3,}|\*{3,}|_{3,})$/.test(nt) ||
        (nt.includes('|') && i + 1 < lines.length && /^\s*\|?[\s:|-]+\|?\s*$/.test(lines[i + 1]))
      ) {
        break;
      }
      para.push(nt);
      i++;
    }
    out += `<p>${inline(para.join('<br>'))}</p>`;
  }
  return out;
}

function mdToHtml(src: string): string {
  if (!src) return '';
  const parts: Array<{ type: string; lang?: string; content: string }> = [];
  const fenceRe = /```([\w+#.-]*)\r?\n([\s\S]*?)```/g;
  let last = 0;
  let m: RegExpExecArray | null;
  while ((m = fenceRe.exec(src))) {
    if (m.index > last) parts.push({ type: 'text', content: src.slice(last, m.index) });
    parts.push({ type: 'code', lang: m[1] || '', content: m[2] });
    last = m.index + m[0].length;
  }
  if (last < src.length) parts.push({ type: 'text', content: src.slice(last) });
  return parts.map(p => (p.type === 'code' ? codeBlock(p.lang!, p.content) : textBlock(p.content))).join('');
}

const html = computed(() => mdToHtml(props.content || ''));
</script>

<style scoped lang="scss">
.md-body {
  font-size: 14px;
  line-height: 1.75;
  word-break: break-word;
  :deep(> *:first-child) {
    margin-top: 0;
  }
  :deep(> *:last-child) {
    margin-bottom: 0;
  }
  :deep(p) {
    margin: 0 0 9px;
  }
  :deep(h1),
  :deep(h2),
  :deep(h3),
  :deep(h4),
  :deep(h5),
  :deep(h6) {
    margin: 16px 0 8px;
    font-weight: 600;
    line-height: 1.4;
  }
  :deep(h1) {
    font-size: 20px;
  }
  :deep(h2) {
    font-size: 18px;
  }
  :deep(h3) {
    font-size: 16px;
  }
  :deep(h4) {
    font-size: 15px;
  }
  :deep(ul),
  :deep(ol) {
    margin: 7px 0;
    padding-left: 22px;
  }
  :deep(li) {
    margin: 2.5px 0;
  }
  :deep(code) {
    background: var(--el-fill-color-light);
    padding: 1.5px 6px;
    border-radius: 5px;
    font-size: 12.5px;
    font-family: ui-monospace, 'Cascadia Code', Consolas, monospace;
  }
  :deep(blockquote) {
    margin: 9px 0;
    padding: 5px 13px;
    border-left: 3px solid var(--el-color-primary);
    background: var(--el-fill-color-lighter);
    border-radius: 0 7px 7px 0;
  }
  :deep(a) {
    color: var(--el-color-primary);
    text-decoration: none;
  }
  :deep(hr) {
    border: none;
    border-top: 1px solid var(--el-border-color-lighter);
    margin: 12px 0;
  }
  :deep(.md-table-wrap) {
    overflow-x: auto;
    margin: 9px 0;
    border: 1px solid var(--el-border-color-lighter);
    border-radius: 9px;
  }
  :deep(table) {
    border-collapse: collapse;
    width: 100%;
    font-size: 13px;
  }
  :deep(th),
  :deep(td) {
    border-bottom: 1px solid var(--el-border-color-lighter);
    padding: 7px 11px;
    text-align: left;
  }
  :deep(th) {
    background: var(--el-fill-color-light);
    font-weight: 600;
  }
  :deep(.md-code) {
    margin: 9px 0;
    border-radius: 10px;
    border: 1px solid var(--el-border-color-lighter);
    overflow: clip;
    background: var(--el-fill-color-light);
  }
  :deep(.md-code-head) {
    position: sticky;
    top: 0;
    z-index: 8;
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 5px 12px;
    background: var(--el-fill-color-light);
    border-bottom: 1px solid var(--el-border-color-lighter);
  }
  :deep(.md-code-lang) {
    font-size: 11px;
    color: var(--el-text-color-placeholder);
    font-family: ui-monospace, Consolas, monospace;
  }
  :deep(.md-copy) {
    border: none;
    background: transparent;
    color: var(--el-text-color-placeholder);
    font-size: 11px;
    cursor: pointer;
    padding: 2px 7px;
    border-radius: 5px;
  }
  :deep(.md-copy:hover) {
    background: var(--el-fill-color);
    color: var(--el-text-color-primary);
  }
  :deep(.md-code pre) {
    margin: 0;
    padding: 11px 14px;
    overflow-x: auto;
  }
  :deep(.md-code pre code) {
    background: transparent;
    padding: 0;
    font-size: 12.5px;
    line-height: 1.65;
  }
}
</style>
