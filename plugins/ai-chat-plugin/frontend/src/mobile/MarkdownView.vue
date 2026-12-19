<template>
  <div class="md-body" v-html="html" @click="onClick"></div>
</template>

<script setup lang="ts">
/**
 * 移动端 Markdown 渲染（无第三方依赖，体积小、离线可用）。
 * 支持：标题、段落、加粗/斜体、行内代码、围栏代码块（带复制）、有序/无序列表、引用、分割线、表格、链接。
 * 所有原始文本先做 HTML 转义再渲染，避免 XSS。
 */
import { ref, watch, onBeforeUnmount } from 'vue';
import { showToast } from 'vant';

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

/**
 * 流式渲染节流：每个 token 都重新解析 Markdown 并整体替换 v-html 的代价太高（手机上会卡），
 * 这里限制最多每 MIN_INTERVAL 毫秒重算一次，且合并到下一帧（rAF）执行；渲染时总是取最新的 content，不会丢尾部内容。
 */
const MIN_INTERVAL = 80;
const html = ref(mdToHtml(props.content || ''));
let lastRender = performance.now();
let timer: number | undefined;
let raf = 0;

function renderNow() {
  timer = undefined;
  raf = 0;
  lastRender = performance.now();
  html.value = mdToHtml(props.content || '');
}

watch(
  () => props.content,
  () => {
    if (timer !== undefined || raf) return; // 已有待渲染任务：触发时自然取到最新内容
    const wait = Math.max(0, MIN_INTERVAL - (performance.now() - lastRender));
    timer = window.setTimeout(() => {
      timer = undefined;
      raf = requestAnimationFrame(renderNow);
    }, wait);
  },
);

onBeforeUnmount(() => {
  if (timer !== undefined) clearTimeout(timer);
  if (raf) cancelAnimationFrame(raf);
});

function onClick(e: MouseEvent) {
  const btn = (e.target as HTMLElement)?.closest?.('[data-copy]') as HTMLElement | null;
  if (!btn) return;
  e.preventDefault();
  const text = btn.dataset.copy || '';
  if (navigator.clipboard?.writeText) {
    navigator.clipboard.writeText(text).then(
      () => showToast('已复制'),
      () => showToast('复制失败'),
    );
  } else {
    showToast('当前环境不支持复制');
  }
}
</script>

<style scoped>
.md-body {
  font-size: 15px;
  line-height: 1.7;
  word-break: break-word;
  color: inherit;
}
.md-body :deep(> *:first-child) {
  margin-top: 0;
}
.md-body :deep(> *:last-child) {
  margin-bottom: 0;
}
.md-body :deep(p) {
  margin: 0 0 8px;
}
.md-body :deep(h1),
.md-body :deep(h2),
.md-body :deep(h3),
.md-body :deep(h4),
.md-body :deep(h5),
.md-body :deep(h6) {
  margin: 14px 0 6px;
  font-weight: 600;
  line-height: 1.4;
}
.md-body :deep(h1) {
  font-size: 19px;
}
.md-body :deep(h2) {
  font-size: 17px;
}
.md-body :deep(h3) {
  font-size: 16px;
}
.md-body :deep(h4) {
  font-size: 15px;
}
.md-body :deep(ul),
.md-body :deep(ol) {
  margin: 6px 0;
  padding-left: 20px;
}
.md-body :deep(li) {
  margin: 2px 0;
}
.md-body :deep(code) {
  background: var(--van-active-color);
  padding: 1px 5px;
  border-radius: 4px;
  font-size: 13px;
  font-family: ui-monospace, 'Cascadia Code', Consolas, monospace;
}
.md-body :deep(blockquote) {
  margin: 8px 0;
  padding: 5px 12px;
  border-left: 3px solid var(--van-primary-color);
  background: var(--van-active-color);
  border-radius: 0 6px 6px 0;
  color: var(--van-text-color-2);
}
.md-body :deep(a) {
  color: var(--van-primary-color);
  text-decoration: none;
  word-break: break-all;
}
.md-body :deep(hr) {
  border: none;
  border-top: 1px solid var(--van-border-color);
  margin: 12px 0;
}
.md-body :deep(.md-table-wrap) {
  overflow-x: auto;
  -webkit-overflow-scrolling: touch;
  margin: 8px 0;
  border: 1px solid var(--van-border-color);
  border-radius: 8px;
}
.md-body :deep(table) {
  border-collapse: collapse;
  width: 100%;
  font-size: 13px;
}
.md-body :deep(th),
.md-body :deep(td) {
  border-bottom: 1px solid var(--van-border-color);
  padding: 6px 10px;
  text-align: left;
  white-space: nowrap;
}
.md-body :deep(th) {
  background: var(--van-active-color);
  font-weight: 600;
}
.md-body :deep(.md-code) {
  margin: 8px 0;
  border-radius: 10px;
  border: 1px solid var(--van-border-color);
  overflow: hidden;
  background: var(--van-active-color);
}
.md-body :deep(.md-code-head) {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 5px 10px;
  border-bottom: 1px solid var(--van-border-color);
}
.md-body :deep(.md-code-lang) {
  font-size: 11px;
  color: var(--van-text-color-3);
  font-family: ui-monospace, Consolas, monospace;
}
.md-body :deep(.md-copy) {
  border: none;
  background: transparent;
  color: var(--van-text-color-2);
  font-size: 12px;
  padding: 2px 8px;
  border-radius: 5px;
  cursor: pointer;
}
.md-body :deep(.md-copy:active) {
  background: var(--van-border-color);
}
.md-body :deep(.md-code pre) {
  margin: 0;
  padding: 10px 12px;
  overflow-x: auto;
  -webkit-overflow-scrolling: touch;
}
.md-body :deep(.md-code pre code) {
  background: transparent;
  padding: 0;
  font-size: 12.5px;
  line-height: 1.6;
}
</style>
