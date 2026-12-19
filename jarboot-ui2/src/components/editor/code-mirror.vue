<template>
  <div
    ref="container"
    class="vue-codemirror"
    :class="{ merge, 'is-fullscreen': isFullScreen }"
    :style="isFullScreen ? { height: '100%' } : { height }"></div>
</template>

<script lang="ts" setup>
import { watch, onMounted, onBeforeUnmount, reactive, nextTick, ref, shallowRef } from 'vue';
import {
  EditorView,
  GutterMarker,
  keymap,
  placeholder as cmPlaceholder,
  drawSelection,
  dropCursor,
  highlightActiveLine,
  highlightActiveLineGutter,
  highlightSpecialChars,
  lineNumbers,
  rectangularSelection,
  crosshairCursor,
  gutter,
  type DOMEventHandlers,
} from '@codemirror/view';
import { Compartment, EditorSelection, EditorState, RangeSetBuilder, StateEffect, StateField, Text, type Extension } from '@codemirror/state';
import { defaultKeymap, history, historyKeymap, indentWithTab } from '@codemirror/commands';
import {
  HighlightStyle,
  bracketMatching,
  defaultHighlightStyle,
  foldGutter,
  foldKeymap,
  indentOnInput,
  indentUnit,
  syntaxHighlighting,
} from '@codemirror/language';
import { autocompletion, closeBrackets, closeBracketsKeymap, completionKeymap } from '@codemirror/autocomplete';
import { highlightSelectionMatches, search, searchKeymap } from '@codemirror/search';
import { lintKeymap } from '@codemirror/lint';
import { MergeView } from '@codemirror/merge';
import { tags } from '@lezer/highlight';
import { loadLanguage } from '@/components/editor/LangUtils';

type Options = Record<string, any>;

/** 组件内部持有：MergeView 时 codemirror 为 MergeView、cminstance 为右侧可编辑的 EditorView */
let codemirror: EditorView | MergeView | null = null;
let cminstance: EditorView | null = null;
const container = ref<HTMLDivElement | null>(null);
const editorRef = shallowRef<EditorView | null>(null);
const isFullScreen = ref(false);

const data = reactive({ content: '' });
const props = defineProps({
  code: String,
  value: String,
  marker: Function,
  unseenLines: Array,
  height: {
    type: String,
    default: '400px',
  },
  name: {
    type: String,
    default: 'codemirror',
  },
  placeholder: {
    type: String,
    default: '',
  },
  merge: {
    type: Boolean,
    default: false,
  },
  options: {
    type: Object as any,
    default: {} as any,
  },
  events: {
    type: Array,
    default: [] as any[],
  },
  globalOptions: {
    type: Object,
    default: {} as any,
  },
  globalEvents: {
    type: Array,
    default: [] as any[],
  },
});
const emit = defineEmits([
  'ready',
  'contentChanged',
  'input',
  'scroll',
  'changes',
  'beforeChange',
  'cursorActivity',
  'keyHandled',
  'inputRead',
  'electricInput',
  'beforeSelectionChange',
  'viewportChange',
  'swapDoc',
  'gutterClick',
  'gutterContextMenu',
  'focus',
  'blur',
  'refresh',
  'optionChange',
  'scrollCursorIntoView',
  'update',
  'save',
]);

/* ------------------------------------------------------------------ */
/* 主题：Material 风格，颜色取自 CSS 变量，由 file-editor 的样式按 html.dark 切换明暗 */
/* ------------------------------------------------------------------ */
const materialTheme = EditorView.theme({
  '&': {
    color: 'var(--jb-cm-fg)',
    backgroundColor: 'var(--jb-cm-bg)',
    height: '100%',
    fontSize: '13px',
    borderRadius: '4px',
  },
  '.cm-content': {
    caretColor: 'var(--jb-cm-cursor)',
    fontFamily: 'var(--jp-mono)',
    padding: '4px 0',
  },
  '.cm-cursor, .cm-dropCursor': { borderLeftColor: 'var(--jb-cm-cursor)' },
  '&.cm-focused .cm-selectionBackground, .cm-selectionBackground, .cm-content ::selection': {
    backgroundColor: 'var(--jb-cm-selection)',
  },
  '.cm-scroller': { fontFamily: 'var(--jp-mono)', lineHeight: '1.5', overflow: 'auto' },
  '.cm-gutters': {
    backgroundColor: 'var(--jb-cm-gutter-bg)',
    color: 'var(--jb-cm-gutter-fg)',
    border: 'none',
    borderRight: '1px solid var(--jb-cm-line)',
    borderRadius: '4px 0 0 4px',
  },
  '.cm-lineNumbers .cm-gutterElement': { padding: '0 6px 0 10px', minWidth: '36px' },
  '.cm-activeLineGutter': { backgroundColor: 'var(--jb-cm-active-gutter)', color: 'var(--jb-cm-fg)' },
  '.cm-activeLine': { backgroundColor: 'var(--jb-cm-active-line)' },
  '.cm-foldGutter .cm-gutterElement': { padding: '0 2px' },
  '.cm-foldPlaceholder': {
    backgroundColor: 'var(--jb-cm-panel-3)',
    border: '1px solid var(--jb-cm-line)',
    color: 'var(--jb-cm-fg-2)',
    borderRadius: '3px',
  },
  '.cm-matchingBracket, .cm-nonmatchingBracket': { backgroundColor: 'var(--jb-cm-bracket)', outline: 'none' },
  '.cm-selectionMatch': { backgroundColor: 'var(--jb-cm-selection-match)' },
  '.cm-searchMatch': { backgroundColor: 'var(--jb-cm-search)', outline: '1px solid var(--jb-cm-search-outline)' },
  '.cm-searchMatch.cm-searchMatch-selected': { backgroundColor: 'var(--jb-cm-search-selected)' },
  '.cm-panels': {
    backgroundColor: 'var(--jb-cm-panel-2)',
    color: 'var(--jb-cm-fg)',
    borderBottom: '1px solid var(--jb-cm-line)',
  },
  '.cm-panels input, .cm-panels button, .cm-textfield': {
    backgroundColor: 'var(--jb-cm-panel)',
    color: 'var(--jb-cm-fg)',
    border: '1px solid var(--jb-cm-line)',
    borderRadius: '3px',
  },
  '.cm-panels button:hover, .cm-button:hover': { backgroundImage: 'none', backgroundColor: 'var(--jb-cm-fill-hover)' },
  '.cm-tooltip': {
    backgroundColor: 'var(--jb-cm-panel)',
    color: 'var(--jb-cm-fg)',
    border: '1px solid var(--jb-cm-line)',
    borderRadius: '4px',
    boxShadow: 'var(--jb-shadow)',
  },
  '.cm-tooltip-autocomplete ul li[aria-selected]': { backgroundColor: 'var(--jb-cm-selection)', color: 'var(--jb-cm-fg)' },
  '.cm-breakpoints-gutter .cm-gutterElement': { display: 'flex', alignItems: 'center', justifyContent: 'center' },
  '.cm-mergeView': { height: '100%', backgroundColor: 'var(--jb-cm-bg)' },
  '.cm-mergeViewEditors': { height: '100%' },
});

const materialHighlight = HighlightStyle.define([
  { tag: [tags.comment, tags.lineComment, tags.blockComment, tags.docComment], color: 'var(--jb-cm-comment)', fontStyle: 'italic' },
  {
    tag: [
      tags.keyword,
      tags.controlKeyword,
      tags.moduleKeyword,
      tags.operatorKeyword,
      tags.definitionKeyword,
      tags.self,
      tags.bool,
      tags.null,
      tags.atom,
      tags.modifier,
    ],
    color: 'var(--jb-cm-keyword)',
  },
  { tag: [tags.string, tags.special(tags.string), tags.character, tags.regexp, tags.quote], color: 'var(--jb-cm-string)' },
  { tag: [tags.number, tags.integer, tags.float], color: 'var(--jb-cm-number)' },
  {
    tag: [
      tags.function(tags.variableName),
      tags.function(tags.propertyName),
      tags.definition(tags.variableName),
      tags.definition(tags.propertyName),
    ],
    color: 'var(--jb-cm-def)',
  },
  {
    tag: [tags.typeName, tags.className, tags.namespace, tags.standard(tags.name), tags.constant(tags.variableName)],
    color: 'var(--jb-cm-type)',
  },
  { tag: [tags.propertyName, tags.attributeName, tags.macroName], color: 'var(--jb-cm-property)' },
  { tag: [tags.tagName, tags.angleBracket], color: 'var(--jb-cm-tag)' },
  { tag: [tags.attributeValue], color: 'var(--jb-cm-string)' },
  { tag: [tags.meta, tags.annotation, tags.processingInstruction, tags.labelName], color: 'var(--jb-cm-meta)' },
  {
    tag: [tags.heading, tags.heading1, tags.heading2, tags.heading3, tags.heading4, tags.heading5, tags.heading6],
    color: 'var(--jb-cm-heading)',
    fontWeight: '600',
  },
  { tag: tags.strong, fontWeight: 'bold' },
  { tag: tags.emphasis, fontStyle: 'italic' },
  { tag: tags.strikethrough, textDecoration: 'line-through' },
  { tag: tags.link, color: 'var(--jb-cm-link)', textDecoration: 'underline' },
  { tag: tags.url, color: 'var(--jb-cm-link)' },
  { tag: tags.contentSeparator, color: 'var(--jb-cm-meta)' },
  { tag: tags.invalid, color: 'var(--jb-cm-error)' },
  { tag: [tags.operator, tags.punctuation, tags.bracket, tags.separator, tags.brace], color: 'var(--jb-cm-fg)' },
  { tag: [tags.variableName, tags.name, tags.squareBracket, tags.color], color: 'var(--jb-cm-variable)' },
]);

/* ------------------------------------------------------------------ */
/* gutter 标记（unseenLines + marker），对应 CodeMirror 5 的 setGutterMarker */
/* ------------------------------------------------------------------ */
const setUnseenLines = StateEffect.define<readonly number[]>();
const unseenField = StateField.define<readonly number[]>({
  create: () => [],
  update(value, tr) {
    let next = value;
    for (const e of tr.effects) {
      if (e.is(setUnseenLines)) {
        next = e.value;
      }
    }
    if (tr.docChanged) {
      const doc = tr.startState.doc;
      const lines = new Set<number>();
      for (const l of next) {
        const lineNo = Math.min(Math.max(l, 1), doc.lines);
        const pos = tr.changes.mapPos(doc.line(lineNo).from, 1);
        lines.add(tr.newDoc.lineAt(pos).number);
      }
      next = [...lines].sort((a, b) => a - b);
    }
    return next;
  },
});

class MarkerGutter extends GutterMarker {
  constructor(private readonly marker: () => unknown) {
    super();
  }
  override eq(other: GutterMarker) {
    return other instanceof MarkerGutter && other.marker === this.marker;
  }
  override toDOM() {
    const m = this.marker();
    if (m instanceof Node) {
      return m;
    }
    const span = document.createElement('span');
    if ('string' === typeof m) {
      span.innerHTML = m;
    } else if (m != null) {
      span.textContent = String(m);
    }
    return span;
  }
}

const unseenGutter = () =>
  gutter({
    class: 'cm-breakpoints-gutter',
    markers: view => {
      const builder = new RangeSetBuilder<GutterMarker>();
      const lines = view.state.field(unseenField, false) ?? [];
      for (const l of lines) {
        const pos = view.state.doc.line(Math.min(Math.max(l, 1), view.state.doc.lines)).from;
        builder.add(pos, pos, new MarkerGutter(props.marker as () => unknown));
      }
      return builder.finish();
    },
    domEventHandlers: {
      click: (_view: EditorView, line, event) => {
        emit('gutterClick', cminstance, line.from, event);
        return false;
      },
      contextmenu: (_view: EditorView, line, event) => {
        emit('gutterContextMenu', cminstance, line.from, event);
        return false;
      },
    },
  });

/* ------------------------------------------------------------------ */
/* 扩展配置：把 CodeMirror 5 的 options 映射为 CodeMirror 6 扩展 */
/* ------------------------------------------------------------------ */
const confCompartment = new Compartment();
const langCompartment = new Compartment();

function themeExtension(theme: unknown): Extension {
  if (theme && typeof theme === 'object') {
    // 调用方直接传入自定义主题扩展
    return theme as Extension;
  }
  // 'material' / 'none' / 未设置 均使用内置 Material 风格主题
  return materialTheme;
}

function domEvents(): Extension {
  const handlers: DOMEventHandlers<EditorView> = {
    focus: () => {
      emit('focus', cminstance);
      return false;
    },
    blur: () => {
      emit('blur', cminstance);
      return false;
    },
    scroll: () => {
      emit('scroll', cminstance);
      return false;
    },
    keydown: (event: KeyboardEvent, _view: EditorView) => {
      if (event.defaultPrevented) {
        emit('keyHandled', cminstance, event.key, event);
      }
      if ((event.ctrlKey || event.metaKey) && 'KeyS' === event.code) {
        emit('save', cminstance);
      }
      return false;
    },
  };
  // 调用方通过 events / globalEvents 追加的 DOM 事件，原样转发
  const extra = {} as Record<string, unknown>;
  const extraNames = [...((props.events || []) as unknown as string[]), ...((props.globalEvents || []) as unknown as string[])];
  for (const e of extraNames) {
    if (!(e in handlers)) {
      extra[e] = (view: EditorView, event: Event) => {
        (emit as (name: string, ...args: unknown[]) => void)(e, view, event);
        return false;
      };
    }
  }
  return [EditorView.domEventHandlers(handlers), EditorView.domEventHandlers(extra as DOMEventHandlers<EditorView>)];
}

const updateListener = EditorView.updateListener.of(update => {
  if (!cminstance || update.view !== cminstance) {
    return;
  }
  if (update.docChanged) {
    data.content = update.state.doc.toString();
    emit('input', data.content);
    emit('contentChanged', data.content);
    emit('changes', cminstance, update);
  }
  if (update.docChanged || update.selectionSet) {
    emit('cursorActivity', cminstance);
  }
  emit('update', cminstance);
});

function buildSetup(o: Options): Extension {
  const tabSize = Number(o.tabSize) > 0 ? Number(o.tabSize) : 4;
  const indent = 'string' === typeof o.indentUnit ? o.indentUnit : ' '.repeat(tabSize);
  const text = 'string' === typeof o.placeholder && o.placeholder ? o.placeholder : props.placeholder;
  return [
    highlightActiveLineGutter(),
    highlightSpecialChars(),
    history(),
    drawSelection(),
    dropCursor(),
    EditorState.allowMultipleSelections.of(true),
    indentOnInput(),
    bracketMatching(),
    closeBrackets(),
    autocompletion(),
    rectangularSelection(),
    crosshairCursor(),
    highlightSelectionMatches(),
    search(),
    o.lineNumbers === false ? [] : lineNumbers(),
    o.foldGutter === false ? [] : foldGutter(),
    o.styleActiveLine === false ? [] : highlightActiveLine(),
    o.lineWrapping ? EditorView.lineWrapping : [],
    EditorState.tabSize.of(tabSize),
    indentUnit.of(indent),
    EditorState.readOnly.of(!!o.readOnly),
    EditorView.editable.of(!o.readOnly),
    syntaxHighlighting(defaultHighlightStyle, { fallback: true }),
    syntaxHighlighting(materialHighlight),
    themeExtension(o.theme),
    text ? cmPlaceholder(text) : [],
    keymap.of([...closeBracketsKeymap, ...defaultKeymap, ...searchKeymap, ...historyKeymap, ...foldKeymap, ...completionKeymap, ...lintKeymap]),
    keymap.of([indentWithTab]),
    'function' === typeof props.marker ? unseenGutter() : [],
    unseenField,
    domEvents(),
    updateListener,
  ];
}

const mergedOptions = (): Options => Object.assign({}, props.globalOptions, props.options) as Options;

/* 语言按需异步加载；用递增令牌避免快速切换时的过期回调 */
let langToken = 0;
/* 已销毁的视图登记处（EditorView 没有公开的 isDestroyed） */
const destroyedViews = new WeakSet<EditorView>();
const isAlive = (v: EditorView | null | undefined): v is EditorView => !!v && !destroyedViews.has(v);

async function applyLanguage(mode: unknown) {
  const token = ++langToken;
  const target = cminstance;
  const ext = await loadLanguage(mode as Parameters<typeof loadLanguage>[0]);
  if (token !== langToken || !isAlive(target) || target !== cminstance) {
    return;
  }
  const effects = langCompartment.reconfigure(ext ?? []);
  const views: EditorView[] = codemirror instanceof MergeView ? [codemirror.b, codemirror.a] : target ? [target] : [];
  views.forEach(v => isAlive(v) && v.dispatch({ effects }));
}

function applyOptions() {
  if (!cminstance) {
    return;
  }
  const o = mergedOptions();
  isFullScreen.value = !!o.fullScreen;
  const effects = confCompartment.reconfigure(buildSetup(o));
  const views: EditorView[] = codemirror instanceof MergeView ? [codemirror.b, codemirror.a] : [cminstance];
  views.forEach(v => isAlive(v) && v.dispatch({ effects }));
  applyLanguage(o.mode);
  emit('optionChange', cminstance, o);
}

const initialize = () => {
  const o = mergedOptions();
  isFullScreen.value = !!o.fullScreen;
  const value = props.code || props.value || o.value || data?.content;
  const doc = 'string' === typeof value ? value : '';
  const common: Extension[] = [confCompartment.of(buildSetup(o)), langCompartment.of([])];
  if (props.merge) {
    const orig = 'string' === typeof o.orig ? o.orig : '';
    codemirror = new MergeView({
      parent: container.value!,
      a: { doc: orig, extensions: [...common, EditorState.readOnly.of(true), EditorView.editable.of(false)] },
      b: { doc, extensions: [...common, EditorState.readOnly.of(!!o.readOnly), EditorView.editable.of(!o.readOnly)] },
      highlightChanges: o.highlightDifferences !== false,
      gutter: o.gutter !== false,
      collapseUnchanged: o.collapseIdentical ? { minSize: 4, margin: 3 } : undefined,
    });
    cminstance = codemirror.b;
  } else {
    codemirror = cminstance = new EditorView({
      parent: container.value!,
      state: EditorState.create({ doc, extensions: common }),
    });
  }
  editorRef.value = cminstance;
  if (!props.merge && props.name) {
    cminstance.contentDOM.setAttribute('aria-label', props.name);
  }
  observeResize();
  emit('ready', codemirror);
  unseenLineMarkers();
  applyLanguage(o.mode);
  // prevents funky dynamic rendering
  refresh();
};

const refresh = () => {
  if (!cminstance) {
    return;
  }
  nextTick(() => {
    cminstance?.requestMeasure();
    emit('refresh', cminstance);
  });
};
const destroy = () => {
  resizeObserver?.disconnect();
  resizeObserver = null;
  langToken++;
  if (codemirror instanceof MergeView) {
    destroyedViews.add(codemirror.a);
    destroyedViews.add(codemirror.b);
    codemirror.destroy();
  } else {
    if (codemirror) {
      destroyedViews.add(codemirror);
      codemirror.destroy();
    }
  }
  codemirror = null;
  cminstance = null;
  editorRef.value = null;
};
const handeCodeChange = (newVal: string) => {
  if (!cminstance || 'string' !== typeof newVal) {
    return;
  }
  const cm_value = cminstance.state.doc.toString();
  if (newVal !== cm_value) {
    const state = cminstance.state;
    const scrollInfo = { left: cminstance.scrollDOM.scrollLeft, top: cminstance.scrollDOM.scrollTop };
    // 外部内容变化：整篇替换，尽量保持光标所在的行列位置
    const cursor = state.selection.main.head;
    const oldLine = state.doc.lineAt(cursor);
    const newDoc = Text.of(newVal.split(state.lineBreak));
    const newLine = newDoc.line(Math.min(oldLine.number, newDoc.lines));
    const newCursor = newLine.from + Math.min(cursor - oldLine.from, newLine.length);
    cminstance.dispatch({
      changes: { from: 0, to: state.doc.length, insert: newVal },
      selection: EditorSelection.single(newCursor),
    });
    data.content = newVal;
    cminstance.scrollDOM.scrollTo(scrollInfo.left, scrollInfo.top);
  }
  unseenLineMarkers();
};

const unseenLineMarkers = () => {
  if (!cminstance || !props.unseenLines?.length || 'function' !== typeof props.marker) {
    return;
  }
  const total = cminstance.state.doc.lines;
  const next = new Set(cminstance.state.field(unseenField, false) ?? []);
  props.unseenLines.forEach(line => {
    const n = Math.min(Math.max(Number(line) || 1, 1), total);
    if (next.has(n)) {
      next.delete(n);
    } else {
      next.add(n);
    }
  });
  cminstance.dispatch({ effects: setUnseenLines.of([...next].sort((a, b) => a - b)) });
};

const switchMerge = () => {
  if (!cminstance) {
    return;
  }
  // Save current values
  props.options['value'] = cminstance.state.doc.toString() as any;
  destroy();
  initialize();
};

let resizeObserver: ResizeObserver | null = null;
function observeResize() {
  resizeObserver?.disconnect();
  if ('undefined' === typeof ResizeObserver || !container.value) {
    return;
  }
  resizeObserver = new ResizeObserver(() => cminstance?.requestMeasure());
  resizeObserver.observe(container.value);
}

/* ------------------------- 对外方法（defineExpose） ------------------------- */
const getValue = () => cminstance?.state.doc.toString() ?? '';
const setValue = (value: string) => handeCodeChange(value);
const focus = () => cminstance?.focus();
const blur = () => cminstance?.contentDOM.blur();
const scrollTo = (left: number, top: number) => cminstance?.scrollDOM.scrollTo(left, top);
const scrollToLine = (line: number) => {
  if (!cminstance) {
    return;
  }
  const no = Math.min(Math.max(Number(line) || 1, 1), cminstance.state.doc.lines);
  cminstance.dispatch({ effects: EditorView.scrollIntoView(cminstance.state.doc.line(no).from, { y: 'center' }) });
  emit('scrollCursorIntoView', cminstance);
};
const setLanguage = (mode: unknown) => applyLanguage(mode);
defineExpose({
  cm: editorRef,
  getValue,
  setValue,
  refresh,
  focus,
  blur,
  scrollTo,
  scrollToLine,
  setLanguage,
  unseenLineMarkers,
  destroy,
});

watch(
  () => [props.options, props.globalOptions, props.marker],
  () => applyOptions(),
  { deep: true }
);

watch(
  () => props.merge,
  () => {
    if (!cminstance) {
      return;
    }
    nextTick(switchMerge);
  }
);

watch(
  () => props.code,
  (newVal: any) => {
    if (!cminstance) {
      return;
    }
    handeCodeChange(newVal);
  }
);

watch(
  () => props.value,
  (newVal: any) => {
    if (!cminstance) {
      return;
    }
    handeCodeChange(newVal);
  }
);

watch(
  () => props.unseenLines,
  () => unseenLineMarkers(),
  { deep: true }
);

onMounted(initialize);
onBeforeUnmount(destroy);
</script>

<style lang="scss">
/* CodeMirror 6 的 Material 风格调色板：通过 CSS 变量切换明暗（跟随 html.dark），
   需为非 scoped，因为编辑器内部 DOM 由 CodeMirror 生成而非 Vue 渲染 */
.vue-codemirror {
  --jb-cm-bg: #fafafa;
  --jb-cm-fg: #37474f;
  --jb-cm-fg-2: #546e7a;
  --jb-cm-cursor: #272727;
  --jb-cm-selection: rgba(0, 0, 0, 0.12);
  --jb-cm-gutter-bg: #fafafa;
  --jb-cm-gutter-fg: #9e9e9e;
  --jb-cm-line: #e0e0e0;
  --jb-cm-active-gutter: #eceff1;
  --jb-cm-active-line: rgba(0, 0, 0, 0.04);
  --jb-cm-panel: #ffffff;
  --jb-cm-panel-2: #f5f5f5;
  --jb-cm-panel-3: #eef1f7;
  --jb-cm-bracket: rgba(0, 0, 0, 0.12);
  --jb-cm-selection-match: rgba(0, 0, 0, 0.08);
  --jb-cm-search: rgba(255, 213, 0, 0.5);
  --jb-cm-search-outline: #f5d76e;
  --jb-cm-search-selected: #ffdd99;
  --jb-cm-fill-hover: #e8ecf4;
  --jb-cm-comment: #90a4ae;
  --jb-cm-keyword: #673ab7;
  --jb-cm-string: #0b8a5f;
  --jb-cm-number: #6d4aff;
  --jb-cm-def: #6182b8;
  --jb-cm-type: #6182b8;
  --jb-cm-property: #6182b8;
  --jb-cm-tag: #7c4dff;
  --jb-cm-meta: #ff8a65;
  --jb-cm-heading: #6182b8;
  --jb-cm-link: #4078c0;
  --jb-cm-error: #d32f2f;
  --jb-cm-variable: #37474f;

  &.is-fullscreen {
    position: fixed;
    top: 0;
    right: 0;
    bottom: 0;
    left: 0;
    z-index: 2500;
  }
}

html.dark .vue-codemirror {
  --jb-cm-bg: #263238;
  --jb-cm-fg: #eceff1;
  --jb-cm-fg-2: #b2bfc9;
  --jb-cm-cursor: #ffcc00;
  --jb-cm-selection: rgba(255, 255, 255, 0.12);
  --jb-cm-gutter-bg: #263238;
  --jb-cm-gutter-fg: #546e7a;
  --jb-cm-line: #37474f;
  --jb-cm-active-gutter: rgba(255, 255, 255, 0.06);
  --jb-cm-active-line: rgba(255, 255, 255, 0.06);
  --jb-cm-panel: var(--jb-panel, #1c1f27);
  --jb-cm-panel-2: var(--jb-panel-2, #21252f);
  --jb-cm-panel-3: var(--jb-panel-3, #272c38);
  --jb-cm-bracket: rgba(255, 255, 255, 0.15);
  --jb-cm-selection-match: rgba(128, 203, 196, 0.25);
  --jb-cm-search: rgba(130, 190, 255, 0.4);
  --jb-cm-search-outline: #80cbc4;
  --jb-cm-search-selected: #b3d7ff;
  --jb-cm-fill-hover: var(--jb-fill-hover, #2b3140);
  --jb-cm-comment: #546e7a;
  --jb-cm-keyword: #c792ea;
  --jb-cm-string: #c3e88d;
  --jb-cm-number: #f78c6c;
  --jb-cm-def: #82aaff;
  --jb-cm-type: #ffcb6b;
  --jb-cm-property: #82aaff;
  --jb-cm-tag: #89ddff;
  --jb-cm-meta: #ffcb6b;
  --jb-cm-heading: #80cbc4;
  --jb-cm-link: #80cbc4;
  --jb-cm-error: #ff5370;
  --jb-cm-variable: #eeffff;
}
</style>
