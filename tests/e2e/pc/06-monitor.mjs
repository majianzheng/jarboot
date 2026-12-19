// 06 Monitor (/monitor): live values, history charts for 30m/1h/6h, auto-refresh switch.
import { launch, Reporter, assert, sleep } from './lib.mjs';

const b = await launch();
const rep = new Reporter('06-monitor', b);
const text = () => b.ev(`(window.__e2e.q('.monitor')?.innerText || '').replace(/\\s+/g, ' ')`);
const canvases = () => b.ev(`window.__e2e.qa('.monitor canvas').length`);
const pickRange = async (label) => {
  await b.clickJs(`window.__e2e.qa('.monitor .el-select')[window.__e2e.qa('.monitor .el-select').length - 1]`, { wait: 400 });
  await b.waitFor(`window.__e2e.q('.el-select-dropdown__item', ${JSON.stringify(label)})`, 5000);
  await b.click('.el-select-dropdown__item', label, { wait: 400 });
  await b.key('Escape');
};
const countHistory = () => b.requests.filter((r) => /monitor\/history/.test(r.url)).length;

try {
  await b.login();
  await b.go('#/monitor', 5000);
  await b.waitFor(`window.__e2e.q('.monitor, .el-card')`, 15000);
  await sleep(2500);
  b.clearErrors();
  await rep.check('live values render (CPU/memory percentages)', async () => {
    const t = await text();
    const pct = (t.match(/\d+(\.\d+)?\s*%/g) || []).length;
    assert(/CPU|处理器/i.test(t) && pct >= 2, `no live values: "${t.slice(0, 300)}"`);
    return `percent values=${pct} text="${t.slice(0, 260)}" shot=${await rep.shot('01-live')}`;
  });
  await rep.check('history charts render (30m)', async () => {
    const ranges = await b.ev(`window.__e2e.q('.monitor')?.innerText.includes('历史范围')`);
    if (!ranges) {
      const c = await canvases();
      assert(c >= 1, 'no charts');
      return `SKIP range selector (old build): canvases=${c}`;
    }
    b.requests.length = 0;
    await pickRange('最近30分钟');
    await sleep(1500);
    const c = await canvases();
    assert(countHistory() >= 1 && c >= 1, `history request=${countHistory()} canvases=${c}`);
    return `history requests=${countHistory()} canvases=${c}`;
  });
  await rep.check('history charts render (1h)', async () => {
    b.requests.length = 0;
    await pickRange('最近1小时');
    await sleep(1500);
    assert(countHistory() >= 1, `history request=${countHistory()}`);
    return `history requests=${countHistory()} canvases=${await canvases()} shot=${await rep.shot('02-history-1h')}`;
  });
  await rep.check('history charts render (6h)', async () => {
    b.requests.length = 0;
    await pickRange('最近6小时');
    await sleep(1500);
    assert(countHistory() >= 1, `history request=${countHistory()}`);
    return `history requests=${countHistory()} canvases=${await canvases()} shot=${await rep.shot('03-history-6h')}`;
  });
  await rep.check('auto-refresh switch: off stops polling, on resumes', async () => {
    b.requests.length = 0;
    await sleep(6500);
    const on = b.requests.filter((r) => /monitor\/(server|runtime|history|status)/.test(r.url) || /api\/jarboot\/monitor/.test(r.url)).length;
    await b.click('.monitor .el-switch', undefined, { wait: 600 });
    const swOff = await b.ev(`window.__e2e.q('.monitor .el-switch')?.classList.contains('is-checked')`);
    b.requests.length = 0;
    await sleep(6500);
    const off = b.requests.filter((r) => /api\/jarboot\/monitor/.test(r.url)).length;
    await b.click('.monitor .el-switch', undefined, { wait: 600 });
    const swOn = await b.ev(`window.__e2e.q('.monitor .el-switch')?.classList.contains('is-checked')`);
    b.requests.length = 0;
    await sleep(6500);
    const on2 = b.requests.filter((r) => /api\/jarboot\/monitor/.test(r.url)).length;
    assert(on > 0 && off === 0 && on2 > 0 && swOff === false && swOn === true, `polling on=${on} off=${off} on2=${on2} switchOff=${swOff} switchOn=${swOn}`);
    return `monitor API calls: on=${on}/6.5s, off=${off}/6.5s, on again=${on2}/6.5s shot=${await rep.shot('04-switch')}`;
  });
  await rep.check('console errors during monitor flow', async () => {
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
