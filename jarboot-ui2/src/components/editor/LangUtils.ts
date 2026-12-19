import { languages } from '@codemirror/language-data';
import { LanguageDescription, LanguageSupport } from '@codemirror/language';
import type { Extension } from '@codemirror/state';

/**
 * 编辑器语言解析（CodeMirror 6）
 *
 * 语言集合来自 @codemirror/language-data（lezer 语法 + legacy stream 模式，按需动态加载）。
 * 这里保留 CodeMirror 5 时代可识别的全部文件名/扩展名集合，并补齐 language-data 缺少的映射。
 */
export { languages };

/** language-data 之外、按文件名模式匹配的语言（与 CodeMirror 5 meta 的 file 正则保持一致） */
const FILE_PATTERNS: ReadonlyArray<readonly [RegExp, string]> = [
  [/^dockerfile(\.[^/]+)?$/i, 'Dockerfile'],
  [/\.dockerfile$/i, 'Dockerfile'],
  [/^cmakelists\.txt$/i, 'CMake'],
  [/^cmakeroot\.txt$/i, 'CMake'],
  [/^nginx[^/]*\.conf$/i, 'Nginx'],
  [/^extensions\.conf$/i, 'Asterisk'],
];

/**
 * 额外的扩展名 → 语言名。CodeMirror 5 有独立模式、language-data 没有对应实现或别名的，归入最接近的语言。
 */
const EXTRA_EXT: Readonly<Record<string, string>> = {
  // CodeMirror 5 的扩展名在 language-data 中缺失的部分
  cbl: 'Cobol',
  lhs: 'Haskell',
  jsonc: 'JSON',
  json5: 'JSON',
  mdx: 'Markdown',
  dockerfile: 'Dockerfile',
  gradle: 'Groovy',
  jl: 'Julia',
  // 模板类语言：CodeMirror 5 为独立模式，CodeMirror 6 无对应实现，按 HTML 处理
  ejs: 'HTML',
  erb: 'HTML',
  aspx: 'HTML',
  jsp: 'HTML',
  haml: 'HTML',
  slim: 'HTML',
  tpl: 'HTML',
  smarty: 'HTML',
  soy: 'HTML',
  twig: 'HTML',
  django: 'HTML',
  jinja: 'Jinja',
  jinja2: 'Jinja',
};

/** 旧的 mode 名 / mime → language-data 语言名（CodeMirror 5 命名兼容） */
const MODE_ALIAS: Readonly<Record<string, string>> = {
  javascript: 'JavaScript',
  typescript: 'TypeScript',
  gfm: 'GitHub Flavored Markdown',
  markdown: 'Markdown',
  htmlmixed: 'HTML',
  htmlembedded: 'HTML',
  clike: 'C++',
  'c#': 'C#',
  csharp: 'C#',
  'objective-c': 'Objective-C',
  shell: 'Shell',
  'text/x-sh': 'Shell',
  yaml: 'YAML',
  properties: 'Properties files',
  protobuf: 'ProtoBuf',
  dockerfile: 'Dockerfile',
  mathematica: 'Mathematica',
  'json-ld': 'JSON-LD',
  'vb.net': 'VB.NET',
  stex: 'sTeX',
  ttcn_cfg: 'TTCN_CFG',
  'ms sql': 'MS SQL',
  'mariadb sql': 'MariaDB SQL',
  // CodeMirror 5 的模板类模式名：CodeMirror 6 无独立实现，按 HTML 处理
  django: 'HTML',
  haml: 'HTML',
  'asp.net': 'HTML',
  slim: 'HTML',
  smarty: 'HTML',
  soy: 'HTML',
  tornado: 'HTML',
  twig: 'HTML',
  'embedded javascript': 'HTML',
  'embedded ruby': 'HTML',
  'literate haskell': 'Haskell',
  'peg.js': 'JavaScript',
  pegjs: 'JavaScript',
  xu: 'Xù',
};

/** mime 类型 → 语言名（language-data 只按名字/别名匹配） */
const MIME_ALIAS: Readonly<Record<string, string>> = {
  'application/json': 'JSON',
  'text/x-json': 'JSON',
  'text/javascript': 'JavaScript',
  'application/javascript': 'JavaScript',
  'application/x-javascript': 'JavaScript',
  'text/x-typescript': 'TypeScript',
  'text/x-vue': 'Vue',
  'application/x-httpd-php': 'PHP',
  'text/x-ruby': 'Ruby',
  'text/x-mariadb': 'MariaDB SQL',
  'text/x-mysql': 'MySQL',
  'text/x-plsql': 'PLSQL',
  'text/x-cassandra': 'CQL',
  'text/x-sql;mode=oracle': 'PLSQL',
  'application/x-ejs': 'HTML',
  'application/x-erb': 'HTML',
  'application/x-aspx': 'HTML',
  'application/x-jsp': 'HTML',
  'application/x-slim': 'HTML',
  'application/n-triples': 'NTriples',
  'application/n-quads': 'NTriples',
};

/**
 * 可编辑但无语法高亮的文本文件扩展名（CodeMirror 5 时代即为纯文本处理）。
 * .rst 在 CodeMirror 5 有模式，CodeMirror 6 无对应实现，这里退化为纯文本。
 */
const PLAIN_TEXT_EXT = ['.cmd', '.bat', '.csv', '.tsv', '.dat', '.rst'] as const;

function baseName(filename: string): string {
  if (!filename) {
    return '';
  }
  const index = Math.max(filename.lastIndexOf('/'), filename.lastIndexOf('\\'));
  return filename.substring(index + 1);
}

function extOf(name: string): string {
  const index = name.lastIndexOf('.');
  return index > 0 ? name.substring(index + 1).toLowerCase() : '';
}

function byName(name: string): LanguageDescription | null {
  return LanguageDescription.matchLanguageName(languages, name) ?? null;
}

/** 支持的 mode 入参：语言名、别名、mime、LanguageDescription 或已加载的 LanguageSupport */
export type ModeInput = string | { name: string } | LanguageDescription | LanguageSupport | Extension | null | undefined;

/** 根据文件名查找语言（含 language-data 的扩展名/文件名模式与上面的补充映射），找不到返回 null */
export function findLanguageByFilename(filename: string): LanguageDescription | null {
  const name = baseName(filename);
  if (!name) {
    return null;
  }
  for (const [pattern, lang] of FILE_PATTERNS) {
    if (pattern.test(name)) {
      return byName(lang);
    }
  }
  const ext = extOf(name);
  if (!ext) {
    return null;
  }
  const extra = EXTRA_EXT[ext];
  if (extra) {
    return byName(extra);
  }
  // language-data 自身的文件名规则与扩展名（其扩展名区分大小写，故先用原名再退回小写名）
  return LanguageDescription.matchFilename(languages, name) ?? LanguageDescription.matchFilename(languages, name.toLowerCase());
}

/** 根据 mode（语言名/别名/mime/{name}/LanguageDescription）查找语言，找不到返回 null */
export function findLanguageByMode(mode: ModeInput): LanguageDescription | null {
  if (!mode) {
    return null;
  }
  if (mode instanceof LanguageDescription) {
    return mode;
  }
  if (typeof mode === 'object' && 'name' in mode && typeof (mode as { name: unknown }).name === 'string') {
    return findLanguageByMode((mode as { name: string }).name);
  }
  if (typeof mode !== 'string') {
    return null;
  }
  const name = mode.trim();
  if (!name || 'text/plain' === name) {
    return null;
  }
  const alias = MODE_ALIAS[name.toLowerCase()] ?? MIME_ALIAS[name.toLowerCase()];
  return byName(alias ?? name) ?? byName(name.replace(/^(application|text)\/(x-)?/, '')) ?? null;
}

/** 判断是否为纯文本（可编辑但无高亮）扩展名 */
function isTextFile(filename: string): boolean {
  const name = baseName(filename).toLowerCase();
  return PLAIN_TEXT_EXT.some(e => name.endsWith(e));
}

/** 文件是否可在编辑器中打开（文本文件且语言可识别，或已知纯文本类型） */
export function canEdit(filename: string): boolean {
  return !!findLanguageByFilename(filename) || isTextFile(filename);
}

/**
 * 兼容旧接口：根据文件名推测显示模式，返回语言名；未知时返回 'text/plain'。
 */
export const parseModeByFilename = (filename: string): string => findLanguageByFilename(filename)?.name ?? 'text/plain';

/**
 * 把 mode 入参解析为可用的编辑器语言扩展（按需异步加载语言包）。
 * 传入 LanguageSupport/Extension 时原样返回；找不到语言时返回 null。
 */
export async function loadLanguage(mode: ModeInput): Promise<Extension | null> {
  if (!mode) {
    return null;
  }
  if (mode instanceof LanguageSupport) {
    return mode;
  }
  if (typeof mode === 'object' && !(mode instanceof LanguageDescription)) {
    if ('name' in mode && typeof (mode as { name: unknown }).name === 'string') {
      return loadLanguage((mode as { name: string }).name);
    }
    // 已是扩展（如 LanguageSupport 以外的 Extension）
    return mode as Extension;
  }
  const desc = findLanguageByMode(mode);
  return desc ? desc.load() : null;
}

/** 预加载常用语言，首次打开文件时无需等待语言包加载 */
export function preloadLanguages(modes: readonly string[]): void {
  modes.forEach(m => {
    findLanguageByMode(m)
      ?.load()
      .catch(() => void 0);
  });
}
