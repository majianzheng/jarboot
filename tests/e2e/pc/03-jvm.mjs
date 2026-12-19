// 03 JVM 在线诊断 (/jvm-diagnose): list JVM processes, Attach -> 已接入, thread/dashboard commands return output, Detach.
import { launch, Reporter, assert, sleep } from './lib.mjs';
import { spawn } from 'node:child_process';
import { existsSync, copyFileSync, unlinkSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const b = await launch();
const rep = new Reporter('03-jvm', b);
let extJvm = null;
let extJar = null;

const walk = (nodes, out = []) => { for (const n of nodes || []) { if (!n.children || n.children.length === 0) out.push(n); else walk(n.children, out); } return out; };
const jvmLeaves = async () => {
  const r = await b.api('GET', '/api/jarboot/cluster/manager/jvmGroups');
  return { status: r.status, leaves: walk(r.json?.data), text: r.text };
};
const uiRows = () => b.ev(`window.__e2e.qa('.row-instance-wrapper').map(r => ({ title: (r.querySelector('.__tree-title')?.textContent || '').trim(), text: (r.innerText || '').trim() }))`);
/** locate the UI row of a leaf: the tree renders [host row, ...leaves in the order of the pinia store (services.jvmGroups[0].children)] */
const rowExprFor = async (leaf) => {
  await b.reload(2500);
  // 直接按树行标题查找（外部测试 JVM 使用唯一文件名，不会和 demo-server 服务进程混淆）
  const idx = await b.waitFor(`(() => {
    const rows = window.__e2e.qa('.row-instance-wrapper');
    const i = rows.findIndex(r => (r.querySelector('.__tree-title')?.textContent || '').trim() === ${JSON.stringify(leaf.name)});
    return i >= 0 ? i : 0;
  })()`, 20000);
  return `window.__e2e.qa('.row-instance-wrapper')[${idx}]`;
};

try {
  await b.login();
  // Dedicated external JVM to attach to: copy the demo server jar to a unique temp name so the tree row
  // cannot be confused with the demo-server *service* JVM (same original basename/path).
  const JAVA = process.env.E2E_JAVA || 'D:/soft/jdk-21.0.2/bin/java.exe';
  const JAR = process.env.E2E_DEMO_JAR || 'D:/develop/jarboot-packtest/bizpc/workspace/default/demo-server/demo-server.jar';
  assert(existsSync(JAVA) && existsSync(JAR), `E2E_JAVA/E2E_DEMO_JAR not found: ${JAVA} / ${JAR}`);
  extJar = join(tmpdir(), `e2e-attach-target-${process.pid}-${Date.now()}.jar`);
  copyFileSync(JAR, extJar);
  extJvm = spawn(JAVA, ['-De2e.marker=e2e-external-jvm', '-jar', extJar], { cwd: tmpdir(), stdio: 'ignore', windowsHide: true });
  console.log(`      precondition: started external JVM pid ${extJvm.pid} (${extJar})`);
  await sleep(8000);

  // precondition: the packaged demo-server must be running (started through the API here; the UI start is covered by 02)
  const svc = await b.api('GET', '/api/jarboot/cluster/manager/services');
  const demo = walk(svc.json?.data).find((l) => l.name === 'demo-server');
  if (demo && demo.status !== 'RUNNING') {
    await b.api('POST', '/api/jarboot/cluster/manager/startServices', [demo]);
    const t0 = Date.now();
    let st = demo.status;
    while (Date.now() - t0 < 60000 && st !== 'RUNNING') { await sleep(2000); const s2 = await b.api('GET', '/api/jarboot/cluster/manager/services'); st = walk(s2.json?.data).find((l) => l.name === 'demo-server')?.status; }
    console.log(`      precondition: demo-server start -> ${st} in ${Date.now() - t0}ms`);
  }
  await sleep(3000); // let the server refresh its jvm process list
  await b.go('#/jvm-diagnose', 5000);
  await b.waitFor(`window.__e2e.q('.server-side')`, 15000);
  b.clearErrors();

  let target = null;
  await rep.check('jvm-diagnose lists JVM processes (API + tree)', async () => {
    const api = await jvmLeaves();
    assert(api.status === 200, `jvmGroups ${api.status} ${api.text.slice(0, 120)}`);
    assert(api.leaves.length >= 1, 'no jvm leaves: ' + api.text.slice(0, 200));
    await b.waitFor(`window.__e2e.q('.row-instance-wrapper')`, 15000);
    const ui = await uiRows();
    assert(ui.length >= 2, 'no process rows in tree');
    // attach to the dedicated external JVM started by this suite (never to JVMs of other servers on this machine)
    const wantName = extJar.replace(/\\/g, '/');
    const leaf = api.leaves.find((l) => String(l.fullName || '').replace(/\\/g, '/').endsWith(wantName));
    assert(leaf, `no external e2e JVM (marker -De2e.marker=e2e-external-jvm) in the list: ${api.leaves.map((l) => l.fullName).join(' ; ')}`);
    target = { pid: String(leaf.pid), name: leaf.name, host: leaf.host || 'localhost', status: leaf.status, fullName: leaf.fullName };
    return `apiLeaves=${api.leaves.length} uiRows=${JSON.stringify(ui.map((u) => u.title))} target=${JSON.stringify(target)} shot=${await rep.shot('01-jvm-list')}`;
  });

  await rep.check('Attach via row button -> status 已接入 (ATTACHED)', async () => {
    const expr = await rowExprFor(target);
    await b.ev(`(() => { ${expr}.scrollIntoView({ block: 'center' }); return true; })()`);
    await b.clickJs(`${expr}.querySelector('.edit-tool')`, { wait: 1500 });
    const t0 = Date.now();
    let st = null;
    while (Date.now() - t0 < 40000) {
      const api = await jvmLeaves();
      const leaf = api.leaves.find((l) => String(l.pid) === target.pid);
      st = leaf?.status || leaf?.attached;
      if (st === 'ATTACHED' || st === true) break;
      await sleep(1000);
    }
    const rowIcon = await b.ev(`(${expr})?.querySelector('.icon-size')?.className || ''`);
    const panel = await b.ev(`window.__e2e.q('.super-panel .panel-title')?.innerText || ''`);
    assert(st === 'ATTACHED' || st === true, `attach timeout, api status=${st} rowIcon=${rowIcon} toasts=${JSON.stringify(await b.toasts())}`);
    return `pid=${target.pid} name=${target.name} status=${st} after ${Date.now() - t0}ms rowIcon=${rowIcon} panel=${panel} shot=${await rep.shot('02-attached')}`;
  });

  await rep.check('attached JVM console opens (click row) and `thread` command returns output', async () => {
    const expr = await rowExprFor(target);
    await b.ev(`(() => { ${expr}.scrollIntoView({ block: 'center' }); return true; })()`);
    await b.clickJs(`${expr}.querySelector('.row-line-text')`, { wait: 1500 });
    await b.waitFor(`window.__e2e.q('.super-panel .xterm')`, 15000);
    await b.click('.super-panel .xterm', undefined, { wait: 300 });
    const before = b.wsIn.length;
    await b.type('thread');
    await b.key('Enter');
    let got = '';
    const t0 = Date.now();
    while (Date.now() - t0 < 30000) {
      got = b.wsIn.slice(before).map(String).join('');
      if (/main"|http-nio|GC |java.lang.Thread|RUNNABLE|WAITING|thread/i.test(got)) break;
      await sleep(500);
    }
    assert(/main"|http-nio|GC |RUNNABLE|WAITING/i.test(got), `no thread output within 30s; frames=${b.wsIn.slice(before).length} sample=${got.slice(0, 200)}`);
    return `frames=${b.wsIn.slice(before).length} outputSample="${got.replace(/\r/g, '\\r').slice(0, 160)}" shot=${await rep.shot('03-thread')}`;
  });

  await rep.check('`dashboard` command renders dashboard view for the attached JVM', async () => {
    await b.click('.super-panel .xterm', undefined, { wait: 300 });
    const before = b.wsIn.length;
    await b.type('dashboard');
    await b.key('Enter');
    let ok = true;
    try {
      await b.waitFor(`window.__e2e.qa('.board-panel').length > 0 && !window.__e2e.q('.board-panel .el-loading-mask')`, 25000, 500);
    } catch { ok = false; }
    const panels = await b.ev(`window.__e2e.qa('.board-panel').length`);
    const txt = await b.ev(`window.__e2e.q('.super-panel')?.innerText.replace(/\\s+/g, ' ').slice(0, 200)`);
    assert(ok && panels > 0, `dashboard not rendered: panels=${panels} frames=${b.wsIn.slice(before).length} text=${txt}`);
    return `panels=${panels} text="${txt}" shot=${await rep.shot('04-dashboard')}`;
  });

  await rep.check('Detach -> status not attached', async () => {
    const expr = await rowExprFor(target);
    await b.ev(`(() => { ${expr}.scrollIntoView({ block: 'center' }); return true; })()`);
    await b.clickJs(`${expr}.querySelector('.edit-tool')`, { wait: 1500 });
    const t0 = Date.now();
    let st = 'ATTACHED';
    while (Date.now() - t0 < 40000) {
      const api = await jvmLeaves();
      const leaf = api.leaves.find((l) => String(l.pid) === target.pid);
      st = leaf?.status || String(leaf?.attached);
      if (st !== 'ATTACHED' && st !== 'true') break;
      await sleep(1000);
    }
    const rowIcon = await b.ev(`(${expr})?.querySelector('.icon-size')?.className || 'row-gone'`);
    assert(st !== 'ATTACHED' && st !== 'true', `detach timeout status=${st} toasts=${JSON.stringify(await b.toasts())}`);
    return `status=${st} after ${Date.now() - t0}ms rowIcon=${rowIcon} shot=${await rep.shot('05-detached')}`;
  });

  await rep.check('console errors during jvm flow', async () => {
    const e = b.errors();
    const bad = [...new Map([...e.exceptions, ...e.console, ...e.net].map((x) => [String(x).slice(0, 160), x])).values()];
    assert(bad.length === 0, bad.join(' || '));
    return 'none';
  });
} finally {
  if (extJvm) { try { extJvm.kill(); } catch { /* ignore */ } }
  try { if (extJar && existsSync(extJar)) unlinkSync(extJar); } catch { /* ignore */ }
  const r = rep.finish();
  await b.close();
  process.exitCode = r.fail ? 1 : 0;
}
