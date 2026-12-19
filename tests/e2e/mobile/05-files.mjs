// 05 文件管理：浏览、预览、编辑保存、新建文件夹/文件、上传、重命名、下载、删除、非法名称
import { join } from 'node:path';
import { writeFileSync, existsSync, mkdirSync, readdirSync } from 'node:fs';
import { finish, launch, sleep, OUT_DIR } from './lib.mjs';

const DL = join(OUT_DIR, 'downloads');
mkdirSync(DL, { recursive: true });
const ctx = await launch({ flow: '05-files' });
const cell = name => ctx.byText('.files__cell', name);
const more = name => `(${cell(name)})?.querySelector('.files__more')`;
const names = () => ctx.evaluate(`[...document.querySelectorAll('.files__cell .files__name')].map(e => e.innerText.trim())`);
const preview = () => ctx.evaluate(`document.querySelector('.files__preview-body .files__code')?.innerText ?? null`);
const crumbs = () => ctx.evaluate(`[...document.querySelectorAll('.files__crumb')].map(e => e.innerText.trim()).join('/')`);
const errText = () => ctx.evaluate(`document.querySelector('.files__field-error')?.innerText || ''`);
const openAdd = async item => { await ctx.tap('.files__nav-actions .files__nav-icon', '+ 新建或上传', { after: 600 }); const a = await ctx.evaluate(`[...document.querySelectorAll('.van-action-sheet__item')].map(e => e.innerText.trim())`); ctx.note('add sheet: ' + JSON.stringify(a)); await ctx.sheetItem(item, { after: 600 }); };
const fillSheet = async text => ctx.fillText('.files__name-sheet .van-field__control', text, { label: '名称' });
const submitSheet = () => ctx.tap('.files__name-sheet .files__sheet-actions .van-button--primary', '确认', { after: 800 });
const listDir = async () => (await ctx.api('POST', '/api/jarboot/file-manager/list', { form: { baseDir: 'default', withRoot: 'false' } })).json?.data?.map(n => n.name) || [];

await ctx.apiLogin('jarboot');
try {
  await ctx.goto('/files', { waitSel: '.files__crumbs' });
  await ctx.step('文件首页：面包屑 + default 目录', async () => {
    await ctx.waitFor('cells', `document.querySelectorAll('.files__cell').length > 0`);
    const c = await crumbs(); const n = await names();
    // 移动版从用户目录（default）进入，直接展示其中的服务/文件（如 demo-server）
    ctx.expect(n.length > 0, 'cells empty');
    ctx.expect(c.length > 0, 'crumbs empty: ' + c);
    await ctx.shot('01-root');
    return `crumbs=${c} cells=${n.join(',')}`;
  });
  await ctx.step('进入 default/demo-server，查看打包内置文件 demo-server.jar', async () => {
    if (await ctx.evaluate(`!!(${cell('default')})`)) await ctx.tap(cell('default'), 'default', { after: 1000 });
    await ctx.waitFor('demo-server cell', `!!(${cell('demo-server')})`);
    await ctx.tap(cell('demo-server'), 'demo-server', { after: 1000 });
    await ctx.waitFor('jar cell', `!!(${cell('demo-server.jar')})`, 15000);
    const n = await names(); ctx.note('demo-server: ' + n.join(','));
    ctx.expect(n.some(x => x === 'demo-server.jar'), 'demo-server.jar missing: ' + n.join(','));
    await ctx.shot('02-demo-server');
    return 'cells=' + n.join(',');
  });
  await ctx.step('返回列表（导航返回）→ 新建文本文件 e2e-note.txt', async () => {
    await ctx.tap('.van-nav-bar__left', 'nav back', { after: 900 });
    await ctx.waitFor('list again', `!!(${cell('demo-server')})`);
    await openAdd('新建文本文件');
    const t = await ctx.evaluate(`document.querySelector('.files__name-sheet .files__sheet-title')?.innerText`);
    ctx.expect(/新建文本文件/.test(t || ''), 'sheet title: ' + t);
    await fillSheet('e2e-note.txt');
    await submitSheet();
    const toast = await ctx.waitToast(4000);
    await ctx.waitFor('new file cell', `!!(${cell('e2e-note.txt')})`, 10000);
    ctx.expect(/已创建/.test(toast), 'toast: ' + toast);
    return `toast=${toast}`;
  });
  await ctx.step('打开 e2e-note.txt → 编辑 → 输入 → 保存 → 重新打开内容正确', async () => {
    await ctx.tap(cell('e2e-note.txt'), 'e2e-note', { after: 1000 });
    await ctx.waitFor('preview', `document.querySelector('.files__preview-body') !== null`);
    await ctx.tap('.files__nav-actions .van-icon-edit', 'nav edit', { after: 900 });
    await ctx.waitFor('editor', `!!document.querySelector('.files__editor-input')`);
    await ctx.fillText('.files__editor-input', 'hello e2e mobile 文件编辑', { label: 'editor' });
    await ctx.shot('04-editor');
    await ctx.tap('.files__editor .files__sheet-actions .van-button--primary', '保存', { after: 1000 });
    const toast = await ctx.waitToast(4000);
    ctx.expect(/已保存/.test(toast), 'toast: ' + toast);
    const p = await preview();
    ctx.expect(/hello e2e mobile/.test(p || ''), 'preview after save: ' + p);
    // 刷新后从后端重新读取
    await ctx.tap('.van-nav-bar__left', 'nav back', { after: 900 });
    await ctx.tap(cell('e2e-note.txt'), 'e2e-note reopen', { after: 1200 });
    const p2 = await preview();
    ctx.expect(/hello e2e mobile/.test(p2 || ''), 'preview after reopen: ' + p2);
    await ctx.tap('.van-nav-bar__left', 'nav back', { after: 900 });
    return `toast=${toast} content=${p2}`;
  });
  await ctx.step('新建文件夹 e2e-dir', async () => {
    await openAdd('新建文件夹');
    await fillSheet('e2e-dir');
    await submitSheet();
    const toast = await ctx.waitToast(4000);
    await ctx.waitFor('dir cell', `!!(${cell('e2e-dir')})`, 10000);
    ctx.expect(/已创建/.test(toast), 'toast: ' + toast);
    return `toast=${toast}`;
  });
  await ctx.step('非法名称 a/b 与 .. → 可读错误，不崩溃', async () => {
    await openAdd('新建文件夹');
    await fillSheet('a/b'); await submitSheet(); await sleep(500);
    const e1 = await errText();
    await ctx.shot('05-invalid-name');
    await fillSheet('..'); await submitSheet(); await sleep(500);
    const e2 = await errText();
    const sheetOpen = await ctx.evaluate(`!!document.querySelector('.files__name-sheet')`);
    ctx.expect(/名称不能包含/.test(e1), 'error for a/b: "' + e1 + '"');
    ctx.expect(/名称不能包含/.test(e2), 'error for ..: "' + e2 + '"');
    ctx.expect(sheetOpen, 'name sheet should stay open');
    await ctx.tap('.files__name-sheet .files__sheet-actions .van-button--plain', '取消', { after: 600 });
    const n = await names();
    ctx.expect(!n.some(x => x === 'a/b' || x === '..'), 'invalid names leaked: ' + n.join(','));
    return `errors="${e1}" / "${e2}"`;
  });
  await ctx.step('上传小文件 e2e-upload.txt → 上传完成 → 列表出现', async () => {
    const f = join(OUT_DIR, 'e2e-upload.txt');
    writeFileSync(f, 'e2e upload 中文内容\n');
    await openAdd('上传文件');
    await sleep(400);
    await ctx.setInputFiles('.files__file-input', [f]);
    const toast = await ctx.waitToast(15000);
    await ctx.waitFor('upload cell', `!!(${cell('e2e-upload.txt')})`, 10000);
    ctx.expect(/上传完成/.test(toast), 'toast: ' + toast);
    return `toast=${toast}`;
  });
  await ctx.step('更多操作 → 重命名 e2e-upload.txt → e2e-renamed.txt', async () => {
    await ctx.tap(more('e2e-upload.txt'), 'more', { after: 600 });
    const items = await ctx.evaluate(`[...document.querySelectorAll('.van-action-sheet__item')].map(e => e.innerText.trim())`);
    ctx.note('node sheet: ' + JSON.stringify(items));
    await ctx.sheetItem('重命名', { after: 600 });
    const pre = await ctx.evaluate(`document.querySelector('.files__name-sheet .van-field__control')?.value`);
    ctx.expect(pre === 'e2e-upload.txt', 'rename prefilled: ' + pre);
    await fillSheet('e2e-renamed.txt');
    await submitSheet();
    const toast = await ctx.waitToast(4000);
    await ctx.waitFor('renamed cell', `!!(${cell('e2e-renamed.txt')})`, 10000);
    ctx.expect(/已重命名/.test(toast), 'toast: ' + toast);
    return `toast=${toast} items=${items.join('/')}`;
  });
  await ctx.step('更多操作 → 下载 → 文件落到 downloads/', async () => {
    const before = new Set(readdirSync(DL));
    await ctx.tap(more('e2e-renamed.txt'), 'more', { after: 600 });
    await ctx.sheetItem('下载', { after: 2500 });
    let got = '';
    for (let i = 0; i < 10 && !got; i++) { got = readdirSync(DL).find(x => !before.has(x) && /e2e-renamed/.test(x)) || ''; if (!got) await sleep(500); }
    ctx.expect(!!got, 'no downloaded file; dir=' + readdirSync(DL).join(','));
    return `downloaded=${got}`;
  });
  await ctx.step('删除 e2e-renamed.txt（确认框）→ 已删除；清理 e2e-dir / e2e-note.txt', async () => {
    for (const name of ['e2e-renamed.txt', 'e2e-note.txt', 'e2e-dir']) {
      await ctx.tap(more(name), 'more ' + name, { after: 600 });
      await ctx.sheetItem('删除', { after: 700 });
      const dlg = await ctx.evaluate(`document.querySelector('.van-dialog')?.innerText.replace(/\\s+/g,' ')`);
      if (name === 'e2e-renamed.txt') { ctx.note('delete dialog: ' + dlg); ctx.expect(/删除/.test(dlg || ''), 'delete dialog: ' + dlg); await ctx.shot('06-delete-confirm'); }
      await ctx.confirm({ after: 900 });
      const toast = await ctx.waitToast(4000);
      await ctx.waitFor('gone ' + name, `!(${cell(name)})`, 10000);
      ctx.expect(/已删除/.test(toast), `toast for ${name}: ` + toast);
    }
    const left = (await listDir()).filter(x => x.startsWith('e2e-'));
    ctx.expect(left.length === 0, 'leftover e2e files: ' + left.join(','));
    return 'deleted 3, remaining e2e-*: ' + left.length;
  });
  await ctx.step('无横向滚动', async () => (await ctx.hscroll()));
} catch (e) { await ctx.state('exception'); console.log('EXC', e.message); }
await finish(ctx);
