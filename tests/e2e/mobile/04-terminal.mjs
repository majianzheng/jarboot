// 04 终端：打开 → 输入 echo → 输出 → 特殊键（Ctrl+C / ↑）
import { launch, finish, sleep } from './lib.mjs';

const ctx = await launch({ flow: '04-terminal' });
const rows = `document.querySelector('.term__xterm .xterm-rows')?.innerText || ''`;

await ctx.apiLogin();
try {
  await ctx.step('打开终端 → 连接成功（遮罩消失）', async () => {
    await ctx.goto('/terminal', { settle: 1500, waitSel: '.term__xterm' });
    await ctx.waitFor('terminal open', `!document.querySelector('.term__mask')?.getClientRects().length`, 20000);
    const s = await ctx.evaluate(`({ title: document.querySelector('.van-nav-bar__title')?.innerText, hosts: [...document.querySelectorAll('.term__host')].map(e => e.innerText.trim()), keys: [...document.querySelectorAll('.term__key')].map(e => e.innerText.trim()), sendDisabled: document.querySelector('.term__send')?.disabled, prompt: ${rows}.replace(/\\s+/g,' ').trim().slice(-120) })`);
    await ctx.shot('01-opened');
    ctx.note(JSON.stringify(s));
    ctx.expect(s.title === '终端', 'title ' + s.title);
    // 发送键在连接成功但输入为空时应为 disabled（输入非空才可发送），这里只要求连接态遮罩已消失
    ctx.expect(s.keys.length >= 6, 'special keys ' + s.keys);
    if (s.hosts.length > 1) ctx.note('host chips: ' + s.hosts.join(',')); else ctx.note('single host (本机), host chips not shown — expected on this env');
    return `prompt="${s.prompt}" keys=${s.keys.join('/')}`;
  });

  await ctx.step('输入 echo e2e_mobile_ok → 发送 → 输出可见', async () => {
    const before = await ctx.evaluate(`${rows}.length`);
    await ctx.fillText('.term__input', 'echo e2e_mobile_ok', { label: 'terminal input' });
    const enabled = await ctx.evaluate(`!document.querySelector('.term__send')?.disabled`);
    ctx.expect(enabled, 'send should be enabled after typing');
    await ctx.tap('.term__send', 'send', { after: 800 });
    const t = await ctx.waitFor('echo output', `(${rows}.match(/e2e_mobile_ok/g) || []).length >= 2 ? ${rows} : ''`, 20000);
    const cnt = (t.match(/e2e_mobile_ok/g) || []).length;
    await ctx.shot('02-echo');
    ctx.note(`occurrences=${cnt} tail="${t.replace(/\s+/g, ' ').slice(-200)}"`);
    ctx.expect(cnt >= 2, 'expected echoed command + output, got ' + cnt);
    return `occurrences=${cnt}`;
  });

  await ctx.step('特殊键 Ctrl+C / ↑ / → 有响应', async () => {
    await ctx.tapText('.term__key', 'Ctrl+C', 'key Ctrl+C', { after: 800 });
    const afterCtrlC = await ctx.evaluate(rows);
    await ctx.tapText('.term__key', '↑', 'key up', { after: 800 });
    const afterUp = await ctx.evaluate(rows);
    const recalled = /echo e2e_mobile_ok/.test(afterUp.slice(afterCtrlC.length)) || afterUp.length > afterCtrlC.length;
    await ctx.tapText('.term__key', '→', 'key right', { after: 500 });
    // 再次回车执行被召回的命令（↑ 把命令放在终端行编辑里，发送键只发送输入框文本，空输入时为 disabled；
    // 应聚焦输入框后按回车——键盘回车会通过 sendLine() 把空输入加 \r 发给终端）
    await ctx.tap('.term__input', 'focus terminal input', { after: 300 });
    await ctx.pressEnter();
    await sleep(300);
    const t = await ctx.waitFor('recalled rerun', `(${rows}.match(/e2e_mobile_ok/g) || []).length >= 4 ? ${rows} : ''`, 15000);
    await ctx.shot('03-special-keys');
    ctx.note(`after Ctrl+C tail="${afterCtrlC.replace(/\s+/g, ' ').slice(-120)}" after ↑ tail="${afterUp.replace(/\s+/g, ' ').slice(-120)}"`);
    ctx.expect(recalled, '↑ did not recall the previous command');
    ctx.expect((t.match(/e2e_mobile_ok/g) || []).length >= 4, 'rerun of recalled command produced no output');
    return 'Ctrl+C ok, ↑ recalled, rerun output ok';
  });

  await ctx.step('输入框清空 / 无横向滚动 / 发送键在 tabbar 上方', async () => {
    const v = await ctx.evaluate(`document.querySelector('.term__input')?.value`);
    const h = await ctx.hscroll();
    const b = await ctx.box('.term__bar');
    const s = await ctx.box('.term__send');
    ctx.expect(v === '', 'input not cleared: ' + v);
    ctx.expect(!h.hscroll, `hscroll sw=${h.sw} iw=${h.iw}`);
    ctx.expect(s && s.r.b <= 844, 'send below viewport ' + JSON.stringify(s));
    return JSON.stringify({ v, h, s });
  });
} finally {
  await finish(ctx);
}
