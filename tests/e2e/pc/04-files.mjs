// 04 File manager (/tools/file-manager): tree, open/edit/save, create folder/file, upload, download, delete, invalid names, refresh.
import { launch, Reporter, assert, sleep, OUT } from './lib.mjs';
import { writeFileSync, mkdirSync, readFileSync } from 'node:fs';

const b = await launch();
const rep = new Reporter('04-files', b);
const FM = '/api/jarboot/file-manager';
const walk = (nodes, out = []) => { for (const n of nodes || []) { out.push(n); if (n.children?.length) walk(n.children, out); } return out; };
const form = (o) => ({ __form: { clusterHost: '', ...o } });
const list = async (baseDir = 'default', withRoot = false) => {
  const r = await b.api('POST', `${FM}/list`, form({ baseDir, withRoot }));
  return { status: r.status, names: walk(r.json?.data).map((n) => n.name), text: r.text };
};
const content = async (path) => { const r = await b.api('POST', `${FM}/file/text`, form({ path })); return r.json?.data ?? r.text; };
const writeFile = async (path, content) => (await b.api('POST', `${FM}/text`, form({ path, content }))).text;
const mkdirApi = async (path) => (await b.api('POST', `${FM}/directory`, form({ path }))).text;
const del = async (path) => (await b.api('DELETE', `${FM}/file/delete?path=${encodeURIComponent(path)}&clusterHost=`)).text;
const CLEANUP = ['default/e2e-files', 'default/e2e-folder', 'default/e2e-note.txt', 'default/e2e-upload.txt', 'default/escape', 'default/x', 'default/a', 'escape', 'esc2.txt', 'esc3', 'e2e-esc.txt', 'e2e-esc-dir'];
const treeRows = () => b.ev(`window.__e2e.qa('.el-tree-node__content').map(r => (r.innerText || '').trim()).filter(Boolean)`);
const rowSel = (name) => `window.__e2e.q('.el-tree-node__content', ${JSON.stringify(name)})`;
const expand = async (name) => { await b.clickJs(`${rowSel(name)}.querySelector('.el-tree-node__expand-icon')`, { wait: 800 }); };
/** make sure a row under the root is visible (the tree collapses after every reload) */
const ensureRow = async (name) => {
  if (await b.ev(`!!${rowSel(name)}`)) return;
  await expand('default');
  await sleep(800);
  if (!(await b.ev(`!!${rowSel(name)}`)) && name.includes('/')) {
    const dir = name.split('/')[0];
    if (await b.ev(`!!${rowSel(dir)}`)) await expand(dir);
  }
};
/** root (userDir) row tool button by index: 1 upload, 2 download, 3 add-file, 4 add-folder, 5 refresh, 6 edit, 7 delete */
const rootBtn = (n) => `window.__e2e.qa('.el-tree-node__content')[0].querySelector('.node-row-tool .row-btn:nth-child(${n}) button')`;
const boxOpen = () => b.ev(`!!window.__e2e.q('.el-message-box')`);
const mbConfirm = async () => { await b.click('.el-message-box__btns .el-button--primary', undefined, { wait: 600 }); };
/** close any message box left over from a previous step */
const closeAnyBox = async () => { if (await boxOpen()) { await b.key('Escape'); await sleep(500); } };
const mbPrompt = async (value) => { await b.waitFor(`window.__e2e.q('.el-message-box__input input')`, 5000); await b.setValue(`window.__e2e.q('.el-message-box__input input')`, value); await mbConfirm(); };
const contextMenu = async (name, item) => {
  const r = await b.ev(`window.__e2e.rect(${rowSel(name)}.querySelector('.el-dropdown > div'))`);
  assert(r, `no row ${name}`);
  await b.send('Input.dispatchMouseEvent', { type: 'mouseMoved', x: r.x, y: r.y });
  await b.send('Input.dispatchMouseEvent', { type: 'mousePressed', x: r.x, y: r.y, button: 'right', clickCount: 1 });
  await b.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: r.x, y: r.y, button: 'right', clickCount: 1 });
  await b.waitFor(`window.__e2e.q('.el-dropdown-menu__item', ${JSON.stringify(item)})`, 5000);
  await b.click('.el-dropdown-menu__item', item, { wait: 600 });
};
/** the visible editor pane of the file tabs */
/** visible editor pane of the file tabs (CM6 .cm-content or legacy CM5 .CodeMirror) */
const paneExpr = `(() => { const p = window.__e2e.qa('.file-browse-tabs .el-tab-pane').find(x => x.offsetParent !== null && (x.querySelector('.cm-content') || x.querySelector('.CodeMirror'))); if (!p) throw new Error('no visible editor pane'); return p; })()`;
/** marks the visible pane and returns a CSS selector for it */
const paneSel = async () => b.ev(`(() => { const p = ${paneExpr}; p.setAttribute('data-e2e-pane', '1'); return '.file-browse-tabs .el-tab-pane[data-e2e-pane]'; })()`);
const samples = {
  'app.yml': 'server:\n  port: 8080\n# e2e-yml-marker\n',
  'conf.json': '{"e2e": "json-marker", "n": 1}\n',
  'Sample.java': 'public class Sample { // e2e-java-marker\n}\n',
  'pom.xml': '<project><!-- e2e-xml-marker --></project>\n',
  'run.sh': '#!/bin/bash\necho e2e-sh-marker\n',
  'app.properties': 'e2e.key=properties-marker\n',
  'README.md': '# e2e-md-marker\n',
};

try {
  // --- setup / cleanup through the API (the UI steps below do the real work) ---
  await b.login();
  for (const p of CLEANUP) await del(p);
  await mkdirApi('default/e2e-files');
  for (const [n, c] of Object.entries(samples)) await writeFile(`default/e2e-files/${n}`, c);
  mkdirSync(`${OUT}/tmp`, { recursive: true });
  writeFileSync(`${OUT}/tmp/e2e-upload.txt`, 'uploaded by e2e\n');

  await b.go('#/tools/file-manager', 5000);
  await b.waitFor(`window.__e2e.q('.el-tree-node__content')`, 15000);
  b.clearErrors();

  await rep.check('tree renders root (userDir) and expands to default/demo-server', async () => {
    await expand('default');
    await b.waitFor(`window.__e2e.q('.el-tree-node__content', 'demo-server')`, 10000);
    await expand('demo-server');
    await sleep(800);
    const rows = await treeRows();
    assert(rows.length >= 3, 'demo-server children not listed: ' + JSON.stringify(rows));
    return `rows=${JSON.stringify(rows)} shot=${await rep.shot('01-tree')}`;
  });

  await rep.check('create folder via root toolbar -> prompt -> folder appears', async () => {
    await b.clickJs(`${rowSel('default')}`, { wait: 300 }); // root toolbar actions apply to the CURRENT node
    await b.clickJs(rootBtn(4), { wait: 600 });
    await mbPrompt('e2e-folder');
    await b.waitFor(`window.__e2e.q('.el-tree-node__content', 'e2e-folder')`, 10000);
    const api = await list();
    assert(api.names.includes('e2e-folder'), 'API list has no e2e-folder: ' + api.text.slice(0, 200));
    return `row shown, api has e2e-folder, toasts=${JSON.stringify(await b.toasts())}`;
  });

  await rep.check('create file via root toolbar -> prompt/dialog -> file exists', async () => {
    await closeAnyBox();
    await b.clickJs(`${rowSel('default')}`, { wait: 300 });
    await b.clickJs(rootBtn(3), { wait: 600 });
    await b.waitFor(`window.__e2e.q('.el-message-box__input input') || window.__e2e.q('.el-dialog')`, 5000);
    let how = '';
    if (await b.ev(`!!window.__e2e.q('.el-message-box__input input')`)) { await mbPrompt('e2e-note.txt'); how = 'prompt'; }
    let hasDialog = true;
    try { await b.hasCm('.el-dialog'); } catch { hasDialog = false; /* some builds create an empty file directly */ }
    if (hasDialog) {
      how += '+dialog';
      await b.cmType('.el-dialog', 'hello from e2e');
      const typed = await b.cmText('.el-dialog');
      await b.click('.el-dialog__footer .el-button', '保存', { wait: 1200 });
      let dialogGone = true;
      try { await b.waitFor(`!window.__e2e.vis(window.__e2e.q('.el-dialog'))`, 5000); } catch { dialogGone = false; }
      assert(dialogGone, `dialog still open after 保存: typed="${typed}" toasts=${JSON.stringify(await b.toasts())}`);
    }
    await b.waitFor(`window.__e2e.q('.el-tree-node__content', 'e2e-note.txt')`, 10000);
    const c = await content('default/e2e-note.txt');
    assert(!how.includes('dialog') || String(c).includes('hello from e2e'), 'content not saved: ' + String(c).slice(0, 200));
    return `ui=${how} content="${String(c).slice(0, 120).replace(/\n/g, '\\n')}" toasts=${JSON.stringify(await b.toasts())}`;
  });

  await rep.check('open editable text file in tab, edit in CodeMirror, Ctrl+S saves', async () => {
    await closeAnyBox();
    await ensureRow('e2e-files');
    await expand('e2e-files');
    await b.waitFor(`window.__e2e.q('.el-tree-node__content', 'app.yml')`, 10000);
    await b.clickJs(`${rowSel('app.yml')}`, { wait: 1000 });
    await b.hasCm('.file-browse-tabs');
    const sel = await paneSel();
    await b.cmType(sel, ' + edited');
    const typed = await b.cmText(sel);
    await b.key('s', 2, { wait: 800 }); // Ctrl+S
    await sleep(800);
    let saved = String(await content('default/e2e-files/app.yml'));
    let how = 'Ctrl+S';
    if (!saved.includes('+ edited')) {
      await rep.record('FAIL', 'Ctrl+S in the editor tab saves the file', `typed="${typed.replace(/\n/g, '\\n')}" but saved="${saved.replace(/\n/g, '\\n')}" (toasts=${JSON.stringify(await b.toasts())}); falling back to the tab save icon`);
      const icon = await b.ev(`(() => { const t = window.__e2e.qa('.file-browse-tabs .el-tabs__item').find(x => x.textContent.includes('app.yml')); const i = t && t.querySelector('.custom-tabs-label button'); if (!i) return false; i.click(); return true; })()`);
      await sleep(1200);
      saved = String(await content('default/e2e-files/app.yml'));
      how = `Ctrl+S did NOT save (finding on this build); save icon click=${icon}`;
    }
    assert(typed.includes('+ edited') && saved.includes('+ edited'), `edit not persisted: typed="${typed}" saved="${saved}"`);
    return `via ${how}; typed="${typed.replace(/\n/g, '\\n')}" saved="${saved.replace(/\n/g, '\\n')}" shot=${await rep.shot('02-edit-save')}`;
  });

  await rep.check('editor opens yml/json/java/xml/sh/properties/md files with content + highlighting', async () => {
    await closeAnyBox();
    await ensureRow('e2e-files');
    if (!(await b.ev(`!!window.__e2e.q('.el-tree-node__content', 'README.md')`))) await expand('e2e-files');
    await b.waitFor(`window.__e2e.q('.el-tree-node__content', 'README.md')`, 10000);
    const out = [];
    for (const [name, c] of Object.entries(samples)) {
      await b.clickJs(`${rowSel(name)}`, { wait: 900 });
      await b.waitFor(`window.__e2e.qa('.file-browse-tabs .el-tabs__item').some(t => t.textContent.includes(${JSON.stringify(name)}))`, 8000);
      const sel = await paneSel();
      const txt = await b.cmText(sel);
      const hl = await b.ev(`window.__e2e.q(${JSON.stringify(sel)}).querySelectorAll('.cm-line span, .CodeMirror-line span').length`);
      const marker = c.match(/(e2e-)?[a-z]+-marker/)[0];
      out.push(`${name}:${txt.includes(marker) ? 'ok' : 'MISSING'} hl=${hl}`);
      assert(txt.includes(marker), `${name} content not rendered: ${txt.slice(0, 80)}`);
    }
    const tabs = await b.ev(`window.__e2e.qa('.file-browse-tabs .el-tabs__item').map(t => t.textContent.trim())`);
    return `${out.join(' | ')} tabs=${JSON.stringify(tabs)} shot=${await rep.shot('03-editors')}`;
  });

  await rep.check('editor fullscreen toggle works', async () => {
    await closeAnyBox();
    const btnSel = '.file-browse-tabs .el-tab-pane .jb-file-editor__fullscreen';
    const btn = await b.ev(`(() => { const x = ${paneExpr}.querySelector('.jb-file-editor__fullscreen'); return x ? (x.className + ' ' + (x.getAttribute('title') || x.getAttribute('aria-label') || '')) : ''; })()`);
    if (!btn) return 'SKIP (old packaged editor has no fullscreen control; re-run on the rebuilt bundle)';
    const size = () => b.ev(`(() => { const e = ${paneExpr}.querySelector('.cm-editor') || ${paneExpr}.querySelector('.CodeMirror'); const r = e.getBoundingClientRect(); return [Math.round(r.width), Math.round(r.height)]; })()`);
    const before = await size();
    await b.click(btnSel, undefined, { wait: 800 });
    const fsOn = await b.ev(`!!window.__e2e.q('.jb-file-editor.is-fullscreen')`);
    const after = await b.ev(`(() => { const e = window.__e2e.q('.jb-file-editor.is-fullscreen .cm-editor, .jb-file-editor.is-fullscreen .CodeMirror'); const r = e.getBoundingClientRect(); return [Math.round(r.width), Math.round(r.height)]; })()`);
    await b.click(btnSel, undefined, { wait: 500 });
    const fsOff = await b.ev(`!window.__e2e.q('.jb-file-editor.is-fullscreen')`);
    assert(fsOn && fsOff && JSON.stringify(before) !== JSON.stringify(after), `fullscreen toggle had no effect: on=${fsOn} off=${fsOff} before=${JSON.stringify(before)} after=${JSON.stringify(after)}`);
    return `btn="${btn}" before=${JSON.stringify(before)} after=${JSON.stringify(after)} on=${fsOn} off=${fsOff} shot=${await rep.shot('04-fullscreen')}`;
  });

  await rep.check('upload a small file via root toolbar -> file appears and content matches', async () => {
    await closeAnyBox();
    await b.clickJs(`${rowSel('default')}`, { wait: 300 });
    b.interceptFileChooser([`${OUT}/tmp/e2e-upload.txt`]);
    await b.clickJs(rootBtn(1), { wait: 500 });
    await b.waitFileChooser();
    await b.waitFor(`window.__e2e.q('.el-tree-node__content', 'e2e-upload.txt')`, 20000);
    const c = String(await content('default/e2e-upload.txt'));
    assert(c.includes('uploaded by e2e'), 'uploaded content mismatch: ' + c.slice(0, 100));
    return `row shown, content="${c.trim()}" toasts=${JSON.stringify(await b.toasts())} shot=${await rep.shot('05-upload')}`;
  });

  await rep.check('download via context menu requests the file (POST /file/download 200)', async () => {
    await closeAnyBox();
    await ensureRow('e2e-upload.txt');
    b.requests.length = 0;
    await contextMenu('e2e-upload.txt', '下载');
    await sleep(2500);
    const req = b.requests.filter((r) => /file\/download/.test(r.url));
    assert(req.length >= 1 && req.every((r) => r.status === 200), 'download request missing/failed: ' + JSON.stringify(req) + ' toasts=' + JSON.stringify(await b.toasts()));
    const dlEvent = b.downloads.find((d) => /e2e-upload|blob/.test((d.url || '') + (d.suggestedFilename || '')));
    return `requests=${JSON.stringify(req.map((r) => ({ status: r.status, url: r.url.slice(-40) })))} downloadEvent=${JSON.stringify(dlEvent || null)} (headless Edge cancels the file write — test-env limitation)`;
  });

  await rep.check('path containment: outside-workspace traversal rejected; in-workspace relative path normalizes safely', async () => {
    await closeAnyBox();
    const outside = [
      ['text/create', { path: '../e2e-outside.txt', content: 'x' }],
      ['directory', { path: '../e2e-outside-dir' }],
      ['text/create', { path: 'default/../../e2e-outside2.txt', content: 'x' }],
    ];
    const rejected = [];
    for (const [ep, fields] of outside) {
      const f = new FormData(); for (const [k, v] of Object.entries(fields)) f.append(k, v);
      const r = await b.api('POST', `${FM}/${ep}`, fields.__form || { __form: fields });
      rejected.push(`${ep} ${fields.path} -> ${r.status} ${String(r.text).slice(0, 90)}`);
      assert(r.json && r.json.code !== 0, 'outside-workspace path was NOT rejected: ' + ep + ' ' + fields.path + ' -> ' + r.text.slice(0, 200));
    }
    const listUp = await b.api('POST', `${FM}/list`, { __form: { baseDir: '..', withRoot: 'false' } });
    const readOut = await b.api('POST', `${FM}/file/text`, { __form: { path: '../conf/jarboot.properties' } });
    assert(listUp.json && listUp.json.code !== 0, 'list(baseDir=..) should be rejected: ' + listUp.text.slice(0, 120));
    assert(readOut.json && readOut.json.code !== 0, 'read(../conf/...) should be rejected: ' + readOut.text.slice(0, 120));
    // 设计约定（FileService 以 workspace 为根，见 FileServiceWorkspaceGuardTest）：穿越后仍落在 workspace 内的路径允许并规范化
    const inside = await b.api('POST', `${FM}/text/create`, { __form: { path: 'default/../e2e-inside.txt', content: 'x' } });
    assert(inside.json && inside.json.code === 0, 'in-workspace normalized path should be accepted: ' + inside.text.slice(0, 120));
    await del('e2e-inside.txt'); await del('../e2e-outside.txt'); await del('../e2e-outside-dir'); await del('default/../../e2e-outside2.txt');
    return rejected.concat([`list(..)=${listUp.text.slice(0, 60)}`, `read(../conf)=${readOut.text.slice(0, 60)}`, `inside(normalized)=${inside.text.slice(0, 60)}`]).join(' || ');
  });

  await rep.check('delete file via context menu -> confirm -> gone', async () => {
    await closeAnyBox();
    await ensureRow('e2e-note.txt');
    const before = new Set(await b.toasts());
    await contextMenu('e2e-note.txt', '删除');
    await b.waitFor(`window.__e2e.q('.el-message-box')`, 5000);
    const msg = await b.ev(`window.__e2e.q('.el-message-box__message')?.innerText`);
    const wrongTarget = !String(msg).includes('e2e-note.txt');
    await mbConfirm();
    await sleep(1500);
    const rows = await treeRows();
    const api = await list();
    if (!rows.includes('e2e-note.txt') && !api.names.includes('e2e-note.txt')) return `confirm="${msg}" deleted`;
    // the row was NOT selected before the right click (real user flow) -> the old build deleted the previously selected node instead
    const toasts = (await b.toasts()).filter((t) => !before.has(t));
    await closeAnyBox();
    await ensureRow('e2e-note.txt');
    await b.clickJs(`${rowSel('e2e-note.txt')}`, { wait: 600 }); // select the row first
    await contextMenu('e2e-note.txt', '删除');
    await b.waitFor(`window.__e2e.q('.el-message-box')`, 5000);
    const msg2 = await b.ev(`window.__e2e.q('.el-message-box__message')?.innerText`);
    await mbConfirm();
    await sleep(1500);
    const api2 = await list();
    throw new Error(`right-click 删除 on the unselected row e2e-note.txt asked "${msg}" (expected the clicked file) -> toasts=${JSON.stringify(toasts)}; file still present: ${JSON.stringify(api.names)}. Fallback with the row selected first: confirm="${msg2}" -> deleted=${!api2.names.includes('e2e-note.txt')}`);
  });

  await rep.check('refresh (F5) keeps the created folder/file (persisted)', async () => {
    await closeAnyBox();
    await b.reload(3000);
    await b.waitFor(`window.__e2e.q('.el-tree-node__content')`, 15000);
    await expand('default');
    await b.waitFor(`window.__e2e.q('.el-tree-node__content', 'e2e-folder')`, 10000);
    const rows = await treeRows();
    assert(rows.includes('e2e-upload.txt') && rows.includes('e2e-files'), 'missing after refresh: ' + JSON.stringify(rows));
    return `rows after reload=${JSON.stringify(rows)} shot=${await rep.shot('06-after-reload')}`;
  });

  await rep.check('rename: feature check', async () => {
    const src = readFileSync('D:/develop/jarboot/jarboot-ui2/src/services/FileService.ts', 'utf8');
    const hasRenameApi = /rename/i.test(src);
    const items = await b.ev(`(() => { const r = ${rowSel('e2e-upload.txt')}; return r ? [...r.querySelectorAll('.node-row-tool button')].length : -1; })()`);
    return `NOT SUPPORTED by the PC file manager: no rename action in context menu/toolbar (FileService has rename API: ${hasRenameApi}); ".."/"/" rename therefore not applicable — covered by the invalid create names above (non-root row buttons: ${items})`;
  });

  await rep.check('console errors during file flow', async () => {
    const e = b.errors();
    const bad = [...new Map([...e.exceptions, ...e.console, ...e.net].map((x) => [String(x).slice(0, 160), x])).values()];
    assert(bad.length === 0, bad.join(' || '));
    return 'none';
  });
} finally {
  for (const p of CLEANUP) await del(p).catch(() => {});
  const r = rep.finish();
  await b.close();
  process.exitCode = r.fail ? 1 : 0;
}
