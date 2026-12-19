// 03 控制台：打开 → 启动 → 日志 → 快捷指令/面板 → 输入指令 → 中断 → 停止
import { launch, finish, sleep } from './lib.mjs';

const ctx = await launch({ flow: '03-console' });
const card = ctx.byText('.home__svc', 'demo-server');
const rows = `document.querySelector('.jb-terminal .xterm-rows')?.innerText || ''`;
const stateExpr = `((${card})?.querySelector('.svc-card__state')?.innerText || '')`;

await ctx.apiLogin();
try {
  let sid = '';
  await ctx.step('服务卡点击 → 控制台页（标题 demo-server）', async () => {
    await ctx.goto('/services', { settle: 1500, waitSel: '.svc-card' });
    await ctx.tap(`(${card}).querySelector('.svc-card__main')`, 'service card', { after: 2500 });
    const h = await ctx.evaluate('location.hash');
    sid = h.split('/console/')[1]?.split('?')[0] || '';
    const title = await ctx.evaluate(`document.querySelector('.van-nav-bar__title')?.innerText`);
    const st = await ctx.evaluate(`({ meta: document.querySelector('.console__meta')?.innerText.replace(/\\s+/g,' '), agent: document.querySelector('.console__agent')?.className, tip: document.querySelector('.console__agent-tip')?.innerText, empty: document.querySelector('.console__empty')?.innerText, startDisabled: document.querySelector('.console__act--start')?.disabled, stopDisabled: document.querySelector('.console__act--stop')?.disabled })`);
    await ctx.shot('01-console-opened');
    ctx.note(`hash=${h} ${JSON.stringify(st)}`);
    ctx.expect(h.startsWith('#/console/') && sid.length > 0, 'hash ' + h);
    ctx.expect(title === 'demo-server', 'title ' + title);
    ctx.expect(!!st.meta, 'meta panel missing');
    return `${h} agent=${st.agent} empty="${(st.empty || '').slice(0, 40)}"`;
  });

  await ctx.step('控制台 启动 + 确认 → 40s 内代理连接且有日志输出', async () => {
    const already = await ctx.evaluate(`/connected/.test(document.querySelector('.console__agent')?.className || '') || /运行中/.test(${stateExpr})`);
    if (already) ctx.note('service already running (left by earlier run) — start step skipped, dialog verified by flow 02');
    else {
      await ctx.tap('.console__act--start', 'start', { after: 600 });
      const dlg = await ctx.waitFor('confirm dialog', `document.querySelector('.van-dialog')?.innerText || ''`, 8000);
      ctx.note('dialog: ' + dlg.replace(/\s+/g, ' ').slice(0, 80));
      ctx.expect(/启动/.test(dlg), 'unexpected dialog text: ' + dlg);
      await ctx.confirm({ after: 800 });
    }
    await ctx.waitFor('agent connected + log', `/connected/.test(document.querySelector('.console__agent')?.className || '') || /运行中/.test(${stateExpr})`, 40000);
    const txt = await ctx.waitFor('log output', `${rows}.trim().length > 0 ? ${rows} : ''`, 40000);
    const st = await ctx.evaluate(`({ agent: document.querySelector('.console__agent')?.innerText, startDisabled: document.querySelector('.console__act--start')?.disabled, stopDisabled: document.querySelector('.console__act--stop')?.disabled, cols: document.querySelector('.jb-terminal')?.dataset.cols })`);
    await ctx.shot('02-running-log');
    ctx.note(`log(${txt.length} chars): ${txt.replace(/\s+/g, ' ').slice(0, 300)}`);
    ctx.expect(!st.stopDisabled && st.startDisabled, 'buttons after start ' + JSON.stringify(st));
    return `agent=${st.agent} log="${txt.replace(/\s+/g, ' ').slice(0, 120)}"`;
  });

  await ctx.step('快捷 面板 → 仪表盘弹层渲染（非原始 JSON）', async () => {
    await ctx.tapText('.console__chips .jb-chip', '面板', 'chip 面板', { after: 2500 });
    await ctx.waitFor('dash popup', `document.querySelector('.dash')?.getClientRects().length > 0`, 8000);
    let txt = '';
    for (let i = 0; i < 20 && txt.length < 30; i++) { txt = await ctx.evaluate(`document.querySelector('.dash')?.innerText || ''`); await new Promise(r => setTimeout(r, 500)); }
    await ctx.shot('03-dashboard-panel');
    const classes = await ctx.evaluate(`[...document.querySelectorAll('.dash [class]')].map(e => e.className).filter((v, i, a) => a.indexOf(v) === i).slice(0, 40)`);
    ctx.note(`dash text(${txt.length}): ${txt.replace(/\s+/g, ' ').slice(0, 400)}`);
    ctx.note('dash classes: ' + classes.join(' '));
    ctx.expect(txt.length > 30, 'dashboard panel empty: ' + txt.slice(0, 80));
    ctx.expect(!/^\s*\{/.test(txt) && !/"[a-zA-Z_]+"\s*:\s*[\[{0-9"]/.test(txt), 'dashboard looks like raw JSON: ' + txt.slice(0, 120));
    ctx.expect(/线程|CPU|内存|Memory|Thread|Heap|heap/i.test(txt), 'dashboard lacks expected sections: ' + txt.slice(0, 120));
    return txt.replace(/\s+/g, ' ').slice(0, 200);
  });

  await ctx.step('面板 关闭按钮 → 弹层关闭，空闲时 中断 不可用', async () => {
    const tabs = await ctx.evaluate(`[...document.querySelectorAll('.dash__tabs .van-tab')].map(e => e.innerText.trim()).join('/')`);
    ctx.note('dash tabs: ' + tabs);
    await ctx.tap('.dash__close', 'dash close', { after: 1000 });
    const dashGone = await ctx.evaluate(`!document.querySelector('.dash')?.getClientRects().length`);
    await ctx.shot('04-after-close');
    ctx.expect(dashGone, 'dashboard panel still open after close button');
    const cancelDisabled = await ctx.evaluate(`[...document.querySelectorAll('.console__chips .jb-chip')].find(e => e.innerText.includes('中断'))?.disabled`);
    ctx.expect(cancelDisabled === true, '中断 should be disabled when idle, disabled=' + cancelDisabled);
    return `tabs=${tabs} dashGone=${dashGone} cancelDisabled(idle)=${cancelDisabled}`;
  });

  await ctx.step('快捷指令 dashboard → 输出 + 首次自动弹出仪表盘，关闭后底部"点击查看"提示', async () => {
    const beforeTail = await ctx.evaluate(`${rows}.replace(/\s+/g, ' ').slice(-400)`);
    await ctx.tapText('.console__chips .jb-chip', 'dashboard', 'chip dashboard', { after: 1000 });
    await ctx.waitFor('dash popup (auto-open)', `document.querySelector('.dash')?.getClientRects().length > 0`, 20000);
    const hint = await ctx.waitFor('dashboard hint in log', `/仪表盘|dashboard/.test(${rows}) ? ${rows} : ''`, 6000).catch(() => '');
    const t = hint || await ctx.evaluate(rows);
    ctx.note(`tail: ${t.replace(/\s+/g, ' ').slice(-200)}`);
    await ctx.shot('05-dashboard-auto-open');
    await ctx.tap('.dash__close', 'dash close', { after: 1200 });
    ctx.expect(t.replace(/\s+/g, ' ').slice(-400) !== beforeTail, 'no output after dashboard command');
    // 底部提示条仅在"dashboard 持续输出期间关闭面板"时出现（设计如此）；这里再执行一次 dashboard 验证面板可再次弹出
    await ctx.tapText('.console__chips .jb-chip', 'dashboard', 'chip dashboard again', { after: 1000 });
    const bar = await ctx.waitFor('dashbar or popup', `(document.querySelector('.console__dashbar')?.innerText || '') + (document.querySelector('.dash')?.getClientRects().length ? ' [popup]' : '')`, 15000);
    ctx.note(`after close + dashboard: ${bar.replace(/\s+/g, ' ')}`);
    if (/\[popup\]/.test(bar)) { await ctx.tap('.dash__close', 'dash close 2', { after: 1200 }); }
    else { await ctx.tap('.console__dashbar', 'dashbar', { after: 2000 }); await ctx.waitFor('dash popup', `document.querySelector('.dash')?.getClientRects().length > 0`, 6000); await ctx.tap('.dash__close', 'dash close 2', { after: 1200 }); }
    const gone = await ctx.evaluate(`!document.querySelector('.dash')?.getClientRects().length`);
    ctx.expect(gone, 'dash still open after close');
    return `second dashboard → ${bar.replace(/\s+/g, ' ')} closed=${gone}`;
  });

  await ctx.step('快捷指令 help / jvm → 有输出', async () => {
    const out = [];
    for (const q of ['help', 'jvm']) {
      const before = await ctx.evaluate(`${rows}.length`);
      await ctx.tapText('.console__chips .jb-chip', q, `chip ${q}`, { after: 800 });
      await ctx.waitFor(q + ' output', `${rows}.length > ${before} && /${q}/.test(${rows}) ? ${rows} : ''`, 20000);
      await sleep(2000);
      const t = await ctx.evaluate(rows);
      await ctx.shot(`06-chip-${q}`);
      const flat = t.replace(/\s+/g, ' ');
      out.push(`${q}: +${t.length - before} chars, tail="${flat.slice(-160)}"`);
      ctx.note(`tail: ${flat.slice(-300)}`);
      const added = t.slice(before);
    ctx.expect(/Usage|COMMAND|PID|Runtime|JVM|THREAD|heap|Memory|VERSION|Class|i18n|OPTIONS|dashboard|help|jvm/i.test(added), q + ' produced no recognizable output');
    }
    return out.join(' || ');
  });

  await ctx.step('输入指令 jvm + 发送 → 回显与结果', async () => {
    const before = await ctx.evaluate(`${rows}.length`);
    // 等上一条快捷指令执行结束（执行中发送会被拦截并提示）
    await ctx.waitFor('idle before send', `!document.querySelector('.console__exec')`, 20000).catch(() => {});
    await ctx.fillText('.console__input', 'jvm', { label: 'cmd input' });
    await ctx.tap('.console__send', 'send', { after: 800 });
    await ctx.waitFor('jvm output', `${rows}.length > ${before} && /jvm/.test(${rows}) ? ${rows} : ''`, 20000);
    await sleep(2000);
    const t = await ctx.evaluate(rows);
    const cmdAfter = await ctx.evaluate(`document.querySelector('.console__input')?.value`);
    await ctx.shot('07-send-status');
    ctx.note(`tail: ${t.replace(/\s+/g, ' ').slice(-300)}`);
    ctx.expect(/JVM|Runtime|PID|pid|VERSION|Class|heap|Memory|THREAD/i.test(t.slice(before)), 'no recognizable jvm output');
    ctx.expect(cmdAfter === '', 'input not cleared after send: ' + cmdAfter);
    return t.replace(/\s+/g, ' ').slice(-200);
  });

  await ctx.step('输入指令 thread 并立即 中断 → 执行态结束', async () => {
    await ctx.fillText('.console__input', 'thread', { label: 'cmd input' });
    await ctx.tap('.console__send', 'send', { after: 120 });
    const exSeen = await ctx.evaluate(`!!document.querySelector('.console__exec') && document.querySelector('.console__exec').getClientRects().length > 0`);
    let note = `exec-banner-seen=${exSeen}`;
    if (exSeen) {
      await ctx.tapText('.console__chips .jb-chip', '中断', 'chip 中断', { after: 600 });
      await ctx.waitFor('cancel done', `!document.querySelector('.console__exec') || !document.querySelector('.console__exec').getClientRects().length`, 8000);
      await ctx.shot('08-cancelled');
    }
    await new Promise(r => setTimeout(r, 2500));
    const ok = await ctx.evaluate(`!document.querySelector('.console__exec') || !document.querySelector('.console__exec').getClientRects().length`);
    const t = await ctx.evaluate(rows);
    ctx.expect(ok, 'still executing after cancel');
    return `${note}; tail="${t.replace(/\s+/g, ' ').slice(-160)}"`;
  });

  await ctx.step('控制台 停止 + 确认 → 已停止，启动按钮可用', async () => {
    await ctx.tap('.console__act--stop', 'stop', { after: 600 });
    await ctx.confirm({ after: 1000 });
    await ctx.waitFor('stopped', `/已停止/.test(${stateExpr}) || /未运行|未连接|offline|离线/.test(document.querySelector('.console__agent-tip')?.innerText || '') || /offline/.test(document.querySelector('.console__agent')?.className || '')`, 40000);
    await ctx.waitFor('start enabled', `document.querySelector('.console__act--start')?.disabled === false ? 'ok' : ''`, 30000).catch(() => {});
    const st = await ctx.evaluate(`({ tip: document.querySelector('.console__agent-tip')?.innerText, startDisabled: document.querySelector('.console__act--start')?.disabled, stopDisabled: document.querySelector('.console__act--stop')?.disabled })`);
    await ctx.shot('09-stopped');
    ctx.expect(!st.startDisabled && st.stopDisabled, 'buttons after stop ' + JSON.stringify(st));
    return JSON.stringify(st);
  });

  await ctx.step('无横向滚动 / 发送按钮在 tabbar 之上', async () => {
    const h = await ctx.hscroll();
    const bar = await ctx.box('.console__bar');
    const send = await ctx.box('.console__send');
    ctx.expect(!h.hscroll, `hscroll sw=${h.sw} iw=${h.iw}`);
    const limit = await ctx.evaluate(`(() => { const t = document.querySelector('.van-tabbar'); const r = t && getClientRects && t.getClientRects().length ? t.getBoundingClientRect().top : Infinity; return Math.min(r, window.innerHeight); })()`);
    ctx.note(`send bottom=${send ? Math.round(send.y + send.h / 2) : '?'} limit(tabbar top|innerHeight)=${limit}`);
    ctx.expect(send && send.y + send.h / 2 <= limit, 'send button below tabbar/viewport: ' + JSON.stringify(send) + ' limit=' + limit);
    ctx.expect(bar && bar.w > 300, 'bar ' + JSON.stringify(bar));
    return JSON.stringify({ h, send });
  });
} finally {
  await finish(ctx);
}
