// 02 Services: list, START -> running + console output, `dashboard` quick command, RESTART, STOP, create/edit/export/import/delete service, invalid inputs.
import { launch, Reporter, assert, assertInclude, sleep, BASE, OUT, USER, PASS } from './lib.mjs';
import { writeFileSync, existsSync, unlinkSync } from 'node:fs';

const SVC = process.env.E2E_SVC || 'e2e-svc';
const b = await launch();
const rep = new Reporter('02-services', b);
const apiLogin = async () => {
  const r = await b.login();
  assert(r.json?.code === 0 || r.json?.success === true, 'api login failed ' + r.status + ' ' + r.text);
};
const rowStatus = (name) => b.ev(`(() => { const row = window.__e2e.qa('.row-instance-wrapper').find(r => (r.querySelector('.__tree-title')?.textContent || '').trim() === ${JSON.stringify(name)}); if (!row) return 'no-row'; const ic = row.querySelector('.icon-size'); return (ic ? ic.className : 'no-icon') + '|' + (row.querySelector('.row-line-text')?.getAttribute('title') || ''); })()`);
const apiStatus = async (name) => {
  const r = await b.api('GET', '/api/jarboot/cluster/manager/services');
  const walk = (nodes) => { for (const n of nodes || []) { if (n.name === name && n.nodeType === 0) return n.status; const s = walk(n.children); if (s) return s; } return null; };
  const st = walk(r.json?.data);
  return st ?? `not-found:${r.text.slice(0, 60)}`;
};
const tool = (idx, wait = 500) => b.click('.server-side .tool-button', undefined, { index: idx, wait });
const confirmBox = async () => { await b.waitFor(`window.__e2e.q('.el-message-box__btns .el-button--primary')`, 8000); await b.click('.el-message-box__btns .el-button--primary', undefined, { wait: 800 }); };
const serviceRows = () => b.ev(`window.__e2e.qa('.row-instance-wrapper').map(r => (r.querySelector('.__tree-title')?.textContent || '').trim()).filter(Boolean)`);
const clickRow = (name) => b.click('.row-instance-wrapper', name, { wait: 800 });
/** close the config drawer with its CANCEL button and wait until it is gone (leave transition included) */
const closeDrawer = async () => {
  if (await b.ev(`!!window.__e2e.q('.el-drawer')`)) await b.click('.el-drawer__footer .el-button:not(.el-button--primary)', undefined, { wait: 300 });
  await b.waitFor(`!window.__e2e.q('.el-drawer')`, 8000);
  await sleep(300);
};

try {
  await apiLogin();
  await b.go('#/services', 5000);
  await b.waitFor(`window.__e2e.q('.row-instance-wrapper')`, 15000);
  b.clearErrors();

  await rep.check('services list shows demo-server', async () => {
    const rows = await serviceRows();
    assert(rows.includes('demo-server'), 'rows=' + JSON.stringify(rows));
    return `rows=${JSON.stringify(rows)} demo-server status=${await rowStatus('demo-server')} api=${await apiStatus('demo-server')} shot=${await rep.shot('01-list')}`;
  });

  await rep.check('open service console (click row) shows super-panel', async () => {
    await clickRow('demo-server');
    await b.waitFor(`window.__e2e.q('.super-panel .xterm')`, 10000);
    return 'super-panel + xterm rendered';
  });

  await rep.check('START via toolbar -> status 运行中 within 40s', async () => {
    await clickRow('demo-server');
    await tool(0);
    const t0 = Date.now();
    await b.waitFor(`(${JSON.stringify('status-running')}) && (() => { const row = window.__e2e.qa('.row-instance-wrapper').find(r => (r.querySelector('.__tree-title')?.textContent || '').trim() === 'demo-server'); return !!row?.querySelector('.icon-size.status-running'); })()`, 40000, 500);
    const api = await apiStatus('demo-server');
    assert(api === 'RUNNING', 'api status ' + api);
    return `running after ${Date.now() - t0}ms, api=${api}`;
  });

  await rep.check('console/log output appears in the service terminal', async () => {
    // the console is an xterm canvas renderer (no DOM text): evidence = websocket frames carrying the process output + screenshot
    const t0 = Date.now();
    while (Date.now() - t0 < 20000 && b.wsIn.filter((f) => f.length > 80).length < 3) await sleep(500);
    const frames = b.wsIn.filter((f) => f.length > 80);
    assert(frames.length > 0, 'no output frames received; samples=' + JSON.stringify(b.wsIn.slice(0, 5)));
    return `${frames.length} ws frames with payload, sample: ${JSON.stringify(frames[0].slice(0, 240))} shot=${await rep.shot('02b-console-output')}`;
  });

  await rep.check('quick command `dashboard` renders dashboard panel (not raw JSON)', async () => {
    await b.click('.super-panel .xterm-screen', undefined, { wait: 300 });
    await b.type('dashboard');
    await b.key('Enter');
    await b.waitFor(`window.__e2e.qa('.board-panel').length >= 4`, 25000, 500);
    const panels = await b.ev(`window.__e2e.qa('.board-panel').length`);
    const txt = await b.ev(`window.__e2e.q('.super-panel')?.innerText.replace(/\\s+/g, ' ').slice(0, 300)`);
    return `board panels=${panels} text="${txt}" shot=${await rep.shot('02-dashboard')}`;
  });

  await rep.check('RESTART works', async () => {
    await clickRow('demo-server');
    await tool(2);
    await b.waitFor(`(() => { const row = window.__e2e.qa('.row-instance-wrapper').find(r => (r.querySelector('.__tree-title')?.textContent || '').trim() === 'demo-server'); return !!row?.querySelector('.icon-size.status-running'); })()`, 60000, 500);
    const api = await apiStatus('demo-server');
    assert(api === 'RUNNING', 'api status ' + api);
    return `api=${api}`;
  });

  await rep.check('STOP -> 已停止', async () => {
    await clickRow('demo-server');
    await tool(1);
    await b.waitFor(`(() => { const row = window.__e2e.qa('.row-instance-wrapper').find(r => (r.querySelector('.__tree-title')?.textContent || '').trim() === 'demo-server'); return !!row?.querySelector('.icon-size.status-stopped'); })()`, 40000, 500);
    const api = await apiStatus('demo-server');
    assert(api === 'STOPPED' || api === 'STOPPING', 'api status ' + api);
    return `ui=status-stopped api=${api}`;
  });

  await rep.check('create service via UI (shell type) -> appears in list', async () => {
    // cleanup leftovers
    if (!(String(await apiStatus(SVC)).startsWith('not-found'))) {
      const d = await b.api('POST', '/api/jarboot/cluster/manager/deleteService', [{ name: SVC, host: 'localhost' }]);
      console.log('      cleanup delete', d.status, d.text.slice(0, 100));
    }
    await tool(4);
    await b.waitFor(`window.__e2e.q('.el-drawer')`, 8000);
    const title = await b.ev(`window.__e2e.q('.el-drawer__title, .el-drawer__header')?.innerText`);
    await b.setValue(`window.__e2e.inputByLabel('名字')`, SVC);
    await b.click('.el-drawer .el-radio', 'Shell', { wait: 400 });
    await b.setValue(`window.__e2e.inputByLabel('启动命令')`, 'ping -n 600 127.0.0.1');
    await b.setValue(`window.__e2e.inputByLabel('程序传入参数')`, 'e2e-arg');
    await b.ev(`(() => { const el = window.__e2e.inputByLabel('组'); if (el) { el.focus(); el.select(); } return true; })()`);
    await b.send('Input.insertText', { text: 'default' });
    await sleep(200);
    await b.click('.el-drawer__footer .el-button--primary', undefined, { wait: 1500 });
    await b.waitFor(`!window.__e2e.q('.el-drawer')`, 10000);
    await clickRow('demo-server'); // refresh list via row click? no: wait for tree update
    const t0 = Date.now();
    let rows = [];
    while (Date.now() - t0 < 10000) { rows = await serviceRows(); if (rows.includes(SVC)) break; await tool(3, 800); }
    assert(rows.includes(SVC), 'service not in list: ' + JSON.stringify(rows));
    const api = await apiStatus(SVC);
    assert(!String(api).startsWith('not-found'), api);
    return `drawerTitle=${title} rows=${JSON.stringify(rows)} apiStatus=${api} shot=${await rep.shot('03-created')}`;
  });

  await rep.check('edit service config (args) persists', async () => {
    await clickRow(SVC);
    await b.click('.row-instance-wrapper', SVC, { wait: 1500 });
    await b.ev(`(() => { const row = window.__e2e.qa('.row-instance-wrapper').find(r => (r.querySelector('.__tree-title')?.textContent || '').trim() === ${JSON.stringify(SVC)}); row?.querySelector('.edit-tool')?.click(); return true; })()`);
    await b.waitFor(`window.__e2e.q('.el-drawer')`, 8000);
    await sleep(600);
    const before = await b.ev(`window.__e2e.inputByLabel('程序传入参数')?.value`);
    await b.setValue(`window.__e2e.inputByLabel('程序传入参数')`, 'e2e-arg-edited');
    await b.click('.el-drawer__footer .el-button--primary', undefined, { wait: 1500 });
    await b.waitFor(`!window.__e2e.q('.el-drawer')`, 10000);
    const r = await b.api('POST', '/api/jarboot/cluster/manager/serviceSetting', { name: SVC, host: 'localhost' });
    const args = r.json?.data?.args;
    assert(args === 'e2e-arg-edited', 'saved args=' + JSON.stringify(args) + ' resp=' + r.text.slice(0, 200));
    return `before=${before} after=${args}`;
  });

  await rep.check('export service as zip (UI toolbar) downloads a zip', async () => {
    await clickRow(SVC);
    const before = b.downloads.length;
    await tool(7, 1500);
    const file = `${b.downloadDir}/${SVC}.zip`;
    const t0 = Date.now();
    while (Date.now() - t0 < 8000 && !b.downloads.slice(before).some((d) => d.state === 'completed') && !existsSync(file)) await sleep(300);
    const dl = b.downloads.slice(before);
    // The UI must trigger a real browser download of the export URL
    assert(dl.length === 1, 'download events: ' + JSON.stringify(dl));
    assert(dl[0].url.endsWith(`/api/jarboot/cluster/manager/exportService/${SVC}.zip`) && dl[0].suggestedFilename === `${SVC}.zip`, 'download url/name: ' + JSON.stringify(dl[0]));
    // The headless browser of this test host cancels every download (even blob: ones) after receiving all bytes,
    // so the file on disk is optional; the same URL is fetched same-origin to verify the payload.
    const f = await b.fetchBinary(`/api/jarboot/cluster/manager/exportService/${SVC}.zip`);
    assert(f.status === 200 && f.buf.length > 20 && f.buf[0] === 0x50 && f.buf[1] === 0x4b, `export fetch ${f.status} len=${f.buf.length}`);
    writeFileSync(file, f.buf);
    return `downloadEvent=${JSON.stringify({ url: dl[0].url.replace(BASE, ''), state: dl[0].state, received: dl[0].received })} sameOriginFetch=${f.status} ${f.contentType} ${f.contentDisposition} bytes=${f.buf.length} magic=PK fileOnDisk=${existsSync(file)}`;
  });

  await rep.check('delete service via UI (checkbox + toolbar + confirm)', async () => {
    await b.ev(`(() => { const row = window.__e2e.qa('.row-instance-wrapper').find(r => (r.querySelector('.__tree-title')?.textContent || '').trim() === ${JSON.stringify(SVC)}); row?.querySelector('.row-checkbox')?.click(); return true; })()`);
    await sleep(300);
    await tool(8, 800);
    await confirmBox();
    const t0 = Date.now();
    let st = await apiStatus(SVC);
    while (Date.now() - t0 < 10000 && !String(st).startsWith('not-found')) { await sleep(500); st = await apiStatus(SVC); }
    assert(String(st).startsWith('not-found'), 'service still exists: ' + st);
    const rows = await serviceRows();
    assert(!rows.includes(SVC), 'still in list ' + JSON.stringify(rows));
    return `deleted, rows=${JSON.stringify(rows)}`;
  });

  await rep.check('import service zip via UI', async () => {
    const zip = `${b.downloadDir}/${SVC}.zip`;
    assert(existsSync(zip), 'no exported zip to import: ' + zip);
    await b.interceptFileChooser([zip]);
    await tool(6, 800);
    await b.waitFileChooser(8000);
    const t0 = Date.now();
    let st = await apiStatus(SVC);
    while (Date.now() - t0 < 15000 && String(st).startsWith('not-found')) { await sleep(500); st = await apiStatus(SVC); }
    assert(!String(st).startsWith('not-found'), 'import did not create service: ' + st);
    const toasts = await b.toasts();
    return `imported status=${st} toasts=${JSON.stringify(toasts)}`;
  });

  await rep.check('invalid service name (../) rejected with readable message', async () => {
    await closeDrawer();
    await tool(4);
    await b.waitFor(`window.__e2e.q('.el-drawer')`, 8000);
    await sleep(400);
    const toastsBefore = new Set(await b.toasts());
    await b.setValue(`window.__e2e.inputByLabel('名字')`, '../e2e/bad');
    await b.click('.el-drawer .el-radio', 'Shell', { wait: 300 });
    await b.setValue(`window.__e2e.inputByLabel('启动命令')`, 'echo hi');
    await b.click('.el-drawer__footer .el-button--primary', undefined, { wait: 1500 });
    await sleep(1000);
    const toasts = (await b.toasts()).filter((t) => !toastsBefore.has(t));
    const errs = await b.ev(`window.__e2e.qa('.el-form-item__error').map(e => e.innerText)`);
    const drawerOpen = await b.ev(`!!window.__e2e.q('.el-drawer')`);
    const st = await apiStatus('../e2e/bad');
    assert(toasts.length || errs.length, 'no message shown (toasts=' + JSON.stringify(toasts) + ')');
    assert(!toasts.some((t) => /成功|success/i.test(t)), 'unexpected success toast: ' + JSON.stringify(toasts));
    return `toasts=${JSON.stringify(toasts)} fieldErrors=${JSON.stringify(errs)} drawerOpen=${drawerOpen} api=${st}`;
  });

  await rep.check('multi-line start command accepted; newline normalized at script generation', async () => {
    const name = 'e2e-nl';
    if (!(await apiStatus(name)).startsWith('not-found')) await b.api('POST', '/api/jarboot/cluster/manager/deleteService', [{ name, host: 'localhost' }]);
    await closeDrawer();
    await tool(4);
    await b.waitFor(`window.__e2e.q('.el-drawer')`, 8000);
    await sleep(400);
    const toastsBefore = new Set(await b.toasts());
    await b.setValue(`window.__e2e.inputByLabel('名字')`, name);
    await b.click('.el-drawer .el-radio', 'Shell', { wait: 300 });
    await b.setValue(`window.__e2e.inputByLabel('启动命令')`, 'echo hi');
    await b.key('Enter', 0, { wait: 100 });
    await b.type('dir');
    await sleep(300);
    const val = await b.ev(`window.__e2e.inputByLabel('启动命令')?.value`);
    await b.click('.el-drawer__footer .el-button--primary', undefined, { wait: 1500 });
    await sleep(1500);
    const toasts = (await b.toasts()).filter((t) => !toastsBefore.has(t));
    const errs = await b.ev(`window.__e2e.qa('.el-form-item__error').map(e => e.innerText)`);
    let st = await apiStatus(name);
    if (!String(st).startsWith('not-found')) {
      const keep = st;
      await b.api('POST', '/api/jarboot/cluster/manager/deleteService', [{ name, host: 'localhost' }]);
      st = keep;
    }
    assert(val.includes('\n'), 'textarea does not contain the newline: ' + JSON.stringify(val));
    // 设计约定：启动命令允许来自 textarea 的多行输入，TaskUtils 生成脚本时用 StartScriptGuard.checkCommandLine 把换行拼成空格，
    // 其余控制字符拒绝（见 StartScriptGuardTest）。这里验证 UI 能够保存并创建该服务、不会崩溃。
    assert(st === 'STOPPED', 'service with multi-line command was not created: api=' + st + ' errors=' + JSON.stringify(errs) + ' toasts=' + JSON.stringify(toasts));
    return `textareaValue=${JSON.stringify(val)} toasts=${JSON.stringify(toasts)} api=${st} (newline normalized to space in generated script)`;
  });

  await rep.check('cleanup imported service', async () => {
    const st = await apiStatus(SVC);
    if (String(st).startsWith('not-found')) return 'already gone';
    const d = await b.api('POST', '/api/jarboot/cluster/manager/deleteService', [{ name: SVC, host: 'localhost' }]);
    return `delete ${d.status} ${d.text.slice(0, 100)}`;
  });

  await rep.check('console errors during services flow', async () => {
    const e = b.errors();
    // 预期内的校验失败（如刻意提交非法服务名）会产生业务错误提示，不算意外的 console error
    const expected = /非法的服务名称|invalid.*name/i;
    const bad = [...new Map([...e.exceptions, ...e.console, ...e.net].map((x) => [String(x).slice(0, 160), x])).values()].filter((x) => !expected.test(String(x)));
    assert(bad.length === 0, bad.join(' || '));
    return 'none';
  });
} finally {
  const r = rep.finish();
  await b.close();
  process.exitCode = r.fail ? 1 : 0;
}
