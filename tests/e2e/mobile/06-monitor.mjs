// 06 资源监控：实时卡片、历史趋势（30m/1h/6h）、自动刷新开关 + 间隔面板
import { finish, launch, sleep } from './lib.mjs';

const ctx = await launch({ flow: '06-monitor' });
const active = () => ctx.evaluate(`document.querySelector('.monitor__range.is-active')?.innerText.trim()`);
const charts = () => ctx.evaluate(`[...document.querySelectorAll('.mchart')].map(c => ({ title: c.querySelector('.mchart__title')?.innerText, canvas: c.querySelectorAll('canvas').length, empty: !!c.querySelector('.mchart__empty'), emptyText: c.querySelector('.mchart__empty')?.innerText || '' }))`);
const live = () => ctx.evaluate(`({ cpu: document.querySelector('.monitor__cpu')?.innerText.replace(/\\s+/g,' ').slice(0,80), mem: document.querySelectorAll('.monitor__card-title')[1]?.parentElement?.innerText.replace(/\\s+/g,' ').slice(0,80), updated: document.querySelector('.monitor__updated')?.innerText, groups: [...document.querySelectorAll('.monitor__group .van-cell-group__title')].map(e => e.innerText), cells: document.querySelectorAll('.monitor__group .van-cell').length })`);
const sw = () => ctx.evaluate(`document.querySelector('.monitor__refresh .van-switch')?.getAttribute('aria-checked')`);
const intervalTxt = () => ctx.evaluate(`document.querySelector('.monitor__interval')?.innerText.trim()`);

await ctx.apiLogin('jarboot');
try {
  await ctx.goto('/monitor', { waitSel: '.monitor__ranges', timeout: 20000 });
  await ctx.step('实时卡片（CPU/内存/磁盘/JVM 信息/系统信息）', async () => {
    await ctx.waitFor('live data', `document.querySelectorAll('.monitor__group .van-cell').length > 0 && !document.querySelector('.monitor__center')`, 20000);
    const l = await live();
    ctx.expect(!!l.cpu && /%/.test(l.cpu), 'cpu card: ' + l.cpu);
    ctx.expect(/内存/.test(l.mem || ''), 'mem card: ' + l.mem);
    ctx.expect(l.cells >= 4, 'jvm/sys info cells: ' + l.cells);
    ctx.expect(l.updated && l.updated.length > 3, 'updatedAt: ' + l.updated);
    await ctx.shot('01-live');
    return JSON.stringify(l).slice(0, 300);
  });
  await ctx.step('历史趋势 30m / 1h / 6h（3 张图有 canvas 或空态文案）', async () => {
    const out = [];
    let req;
    for (const label of ['最近30分钟', '1小时', '6小时']) {
      await ctx.tapText('.monitor__range', label, 'range ' + label, { after: 2500 });
      await sleep(1500);
      const a = await active();
      const cs = await charts();
      req = ctx.netAll.filter(n => /monitor\/history|monitorHistory|history/.test(n.url)).slice(-1)[0];
      ctx.expect(a === label, `active range: ${a}`);
      ctx.expect(cs.length === 3, 'chart count: ' + cs.length);
      for (const c of cs) ctx.expect(c.canvas > 0 || /暂无历史/.test(c.emptyText), `chart "${c.title}" canvas=${c.canvas} empty="${c.emptyText}"`);
      out.push(`${label}: ${cs.map(c => `${c.title}=${c.canvas ? 'canvas' + c.canvas : c.emptyText || 'EMPTY!'}`).join(' | ')}`);
      await ctx.shot('02-range-' + label);
    }
    return out.join(' || ') + (req ? ` || ${req.method} ${req.status} ${req.url.split('/api/')[1]}` : ' || [no history request seen]');
  });
  await ctx.step('自动刷新开关：关 → 间隔按钮禁用；开 → 恢复', async () => {
    const s0 = await sw();
    await ctx.tap('.monitor__refresh .van-switch', 'switch', { after: 600 });
    const s1 = await sw();
    const dis1 = await ctx.evaluate(`document.querySelector('.monitor__interval')?.disabled`);
    await ctx.tap('.monitor__refresh .van-switch', 'switch again', { after: 600 });
    const s2 = await sw();
    const dis2 = await ctx.evaluate(`document.querySelector('.monitor__interval')?.disabled`);
    ctx.expect(s0 !== s1 && s1 !== s2, `switch states ${s0}->${s1}->${s2}`);
    ctx.expect(s1 === 'false' && dis1 === true, 'off state should disable interval button');
    ctx.expect(s2 === 'true' && dis2 === false, 'on state should enable interval button');
    return `switch ${s0}->${s1}->${s2}; interval disabled: ${dis1}->${dis2}`;
  });
  await ctx.step('间隔面板：选择 每 10 秒 → 按钮文案更新', async () => {
    const before = await intervalTxt();
    await ctx.tap('.monitor__interval', 'interval button', { after: 600 });
    const items = await ctx.evaluate(`[...document.querySelectorAll('.van-action-sheet__item')].map(e => e.innerText.trim() + (e.classList.contains('van-action-sheet__item--disabled') ? '(disabled)' : ''))`);
    const title = await ctx.evaluate(`document.querySelector('.van-action-sheet__header')?.innerText.trim()`);
    ctx.note(`sheet "${title}": ${items.join(' / ')}`);
    ctx.expect(/刷新间隔/.test(title || ''), 'sheet title: ' + title);
    await ctx.shot('03-interval-sheet');
    await ctx.sheetItem('每 10 秒', { after: 700 });
    const after = await intervalTxt();
    ctx.expect(/每 10 秒/.test(after || ''), `interval text: ${before} -> ${after}`);
    await ctx.reload(2500); await ctx.waitFor("interval after reload", `!!document.querySelector('.monitor__interval')`, 15000);
    const persisted = await intervalTxt();
    ctx.expect(/每 10 秒/.test(persisted || ''), 'interval persisted after reload: ' + persisted);
    return `${before} -> ${after} (reload: ${persisted})`;
  });
  await ctx.step('无横向滚动', async () => (await ctx.hscroll()));
} catch (e) { await ctx.state('exception'); console.log('EXC', e.message); }
await finish(ctx);
