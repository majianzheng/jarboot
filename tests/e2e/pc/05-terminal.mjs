// 05 Terminal (/tools/terminal): create terminal, run `echo e2e_pc_ok`, second tab.
import { launch, Reporter, assert, sleep } from './lib.mjs';

const b = await launch();
const rep = new Reporter('05-terminal', b);
const termSel = () => b.ev(`(() => { const p = window.__e2e.qa('.el-tab-pane').filter(x => x.offsetParent !== null && x.querySelector('.term-main .xterm')); const t = p[0]?.querySelector('.term-main .xterm'); if (!t) return ''; t.setAttribute('data-e2e-term', '1'); return '[data-e2e-term="1"]'; })()`);
const tabs = () => b.ev(`window.__e2e.qa('.el-tabs__item').map(t => t.textContent.trim()).filter(t => !/^\\+$/.test(t))`);
const connectNew = async () => {
  await b.click('.el-button', '新建终端', { wait: 800 });
  if (await b.ev(`!!window.__e2e.q('.el-dialog')`)) {
    await sleep(500);
    await b.click('.el-dialog__footer .el-button', '连接', { wait: 1000 });
  }
  await b.waitFor(`window.__e2e.q('.term-main .xterm')`, 15000);
};
const run = async (cmd) => {
  const sel = await termSel();
  assert(sel, 'no visible terminal');
  await b.click(sel, undefined, { wait: 300 });
  const before = b.wsIn.length;
  await b.type(cmd);
  await b.key('Enter');
  let got = '';
  const t0 = Date.now();
  while (Date.now() - t0 < 15000) {
    got = b.wsIn.slice(before).map(String).join('');
    if (/e2e_pc_ok/.test(got) && got.indexOf('e2e_pc_ok') !== got.lastIndexOf('e2e_pc_ok')) break; // echo of the input + the output line
    await sleep(300);
  }
  return got;
};

try {
  await b.login();
  await b.go('#/tools/terminal', 5000);
  await b.waitFor(`window.__e2e.q('.el-button, .term-main .xterm')`, 15000);
  b.clearErrors();
  await rep.check('create terminal via 新建终端 -> 连接', async () => {
    if (await b.ev(`!!window.__e2e.q('.term-main .xterm')`)) return 'terminal already connected';
    await connectNew();
    const t = await tabs();
    return `connected, tabs=${JSON.stringify(t)} shot=${await rep.shot('01-connected')}`;
  });
  await rep.check('type `echo e2e_pc_ok` and see the output', async () => {
    const got = await run('echo e2e_pc_ok');
    const n = (got.match(/e2e_pc_ok/g) || []).length;
    assert(n >= 2, `output not seen: frames sample="${got.replace(/\r/g, '\\r').slice(0, 200)}"`);
    return `output frames contain e2e_pc_ok x${n} sample="${got.replace(/\r/g, '\\r').slice(0, 160)}" shot=${await rep.shot('02-echo')}`;
  });
  await rep.check('second terminal tab (editable tabs "+")', async () => {
    const has = await b.ev(`!!window.__e2e.q('.el-tabs__new-tab')`);
    if (!has) return 'SKIP: no add-tab button in this build (tabs editable=false)';
    await b.click('.el-tabs__new-tab', undefined, { wait: 800 });
    if (await b.ev(`!!window.__e2e.q('.el-dialog')`)) { await sleep(400); await b.click('.el-dialog__footer .el-button', '连接', { wait: 1200 }); }
    await sleep(1500);
    const t = await tabs();
    assert(t.length >= 2, `expected 2 tabs, got ${JSON.stringify(t)}`);
    const got = await run('echo second_tab_ok');
    assert(/second_tab_ok/.test(got), 'second terminal has no output: ' + got.slice(0, 120));
    return `tabs=${JSON.stringify(t)} second terminal answered shot=${await rep.shot('03-second-tab')}`;
  });
  await rep.check('console errors during terminal flow', async () => {
    const e = b.errors();
    const bad = [...new Map([...e.exceptions, ...e.console, ...e.net].map((x) => [String(x).slice(0, 160), x])).values()];
    assert(bad.length === 0, bad.join(' || '));
    return 'none';
  });
} finally {
  const r = rep.finish();
  await b.close();
  process.exitCode = r.fail ? 1 : 0;
}
