// 09 视觉/UX：各页面无横向滚动；底部 tabbar 不遮挡交互元素（控制台/终端/AI 的发送按钮在 tabbar 之上）；服务页暗色切换生效并持久化；除登录前 401 外无控制台错误
import { finish, launch, sleep } from './lib.mjs';

const ctx = await launch({ flow: '09-visual' });
const hash = () => ctx.evaluate('location.hash');
const PAGES = ['/services', '/assistant', '/plugins', '/mine', '/terminal', '/files', '/monitor', '/jvm', '/settings', '/about', '/service-config', '/login'];
const bg = () => ctx.evaluate(`getComputedStyle(document.body).backgroundColor + ' / ' + getComputedStyle(document.documentElement).className`);

await ctx.apiLogin('jarboot');
try {
  await ctx.step('每个页面无横向滚动（scrollWidth <= innerWidth）', async () => {
    const out = [];
    for (const p of PAGES) {
      await ctx.goto(p, { settle: 1500 });
      const hs = await ctx.hscroll();
      const h = await hash();
      out.push(`${p}→${h.replace('#', '')}:${hs.hscroll ? 'HSCROLL ' + hs.sw + '>' + hs.iw : 'ok'}`);
      if (hs.hscroll) {
        const culprits = await ctx.evaluate(`[...document.querySelectorAll('body *')].filter(e => { const r = e.getBoundingClientRect(); return r.right > innerWidth + 1 && r.width > 0; }).slice(0, 5).map(e => e.tagName.toLowerCase() + '.' + [...e.classList].join('.') + ' right=' + Math.round(e.getBoundingClientRect().right))`);
        ctx.note(`  ${p} culprits: ${culprits.join(' ; ')}`);
        await ctx.shot('hscroll-' + p.replace(/\//g, '_'));
      }
      ctx.expect(!hs.hscroll, p + ' ' + JSON.stringify(hs));
    }
    return out.join(', ');
  });
  await ctx.step('控制台：输入栏/发送按钮完整位于 tabbar 之上', async () => {
    await ctx.goto('/services', { settle: 1500, waitSel: '.svc-card' });
    await ctx.tap('.home__svc .svc-card__main', 'open console', { after: 2500 });
    await ctx.waitFor('console', `/console\\//.test(location.hash) && !!document.querySelector('.console__send')`, 15000);
    await sleep(1500);
    const r = await ctx.evaluate(`(() => { const s = document.querySelector('.console__send').getBoundingClientRect(); const t = document.querySelector('.van-tabbar'); const tb = t ? t.getBoundingClientRect().top : innerHeight; return { sendBottom: Math.round(s.bottom), sendTop: Math.round(s.top), tabbarTop: Math.round(tb), visible: s.height > 0 && s.top >= 0 }; })()`);
    const hs = await ctx.hscroll();
    await ctx.shot('01-console-tabbar');
    ctx.expect(r.visible && r.sendBottom <= r.tabbarTop + 1, JSON.stringify(r));
    ctx.expect(!hs.hscroll, JSON.stringify(hs));
    return JSON.stringify(r);
  });
  await ctx.step('终端：输入栏/发送按钮完整位于 tabbar 之上', async () => {
    await ctx.goto('/terminal', { settle: 2500 });
    await ctx.waitFor('term input', `!!document.querySelector('.term__send')`, 15000);
    const r = await ctx.evaluate(`(() => { const s = document.querySelector('.term__send').getBoundingClientRect(); const t = document.querySelector('.van-tabbar'); const tb = t ? t.getBoundingClientRect().top : innerHeight; return { sendBottom: Math.round(s.bottom), tabbarTop: Math.round(tb), visible: s.height > 0 }; })()`);
    await ctx.shot('02-terminal-tabbar');
    ctx.expect(r.visible && r.sendBottom <= r.tabbarTop + 1, JSON.stringify(r));
    return JSON.stringify(r);
  });
  await ctx.step('AI 助手：输入框/发送按钮完整位于 tabbar 之上', async () => {
    await ctx.goto('/assistant', { settle: 2500 });
    await ctx.waitFor('acm', `!!document.querySelector('.acm-send')`, 15000);
    const r = await ctx.evaluate(`(() => { const s = document.querySelector('.acm-send').getBoundingClientRect(); const f = document.querySelector('.acm-field').getBoundingClientRect(); const t = document.querySelector('.van-tabbar'); const tb = t ? t.getBoundingClientRect().top : innerHeight; return { sendBottom: Math.round(s.bottom), fieldBottom: Math.round(f.bottom), tabbarTop: Math.round(tb), visible: s.height > 0 }; })()`);
    await ctx.shot('03-assistant-tabbar');
    ctx.expect(r.visible && r.sendBottom <= r.tabbarTop + 1 && r.fieldBottom <= r.tabbarTop + 1, JSON.stringify(r));
    return JSON.stringify(r);
  });
  await ctx.step('服务页：暗色模式切换 → 背景变化 → 刷新后保持 → 切回', async () => {
    await ctx.goto('/services', { settle: 1500, waitSel: '.home__tool' });
    const before = await bg();
    const dark0 = await ctx.evaluate(`document.documentElement.classList.contains('dark')`);
    await ctx.tap('.home__tool[aria-label="深色模式"]', 'theme toggle', { after: 1000 });
    const after = await bg();
    const dark1 = await ctx.evaluate(`document.documentElement.classList.contains('dark')`);
    const stored = await ctx.evaluate(`localStorage.getItem('jb-theme')`);
    ctx.note(`before="${before}" dark=${dark0} → after="${after}" dark=${dark1} storage=${stored}`);
    ctx.expect(dark1 === !dark0, 'dark class did not toggle');
    ctx.expect(before !== after, 'background unchanged: ' + before);
    await ctx.shot('04-dark-toggled');
    await ctx.reload(2000);
    const dark2 = await ctx.evaluate(`document.documentElement.classList.contains('dark')`);
    const bg2 = await bg();
    ctx.expect(dark2 === dark1, `dark not persisted after reload (${dark1} → ${dark2})`);
    const hs = await ctx.hscroll();
    ctx.expect(!hs.hscroll, JSON.stringify(hs));
    // 切回原状态
    await ctx.tap('.home__tool[aria-label="深色模式"]', 'theme toggle back', { after: 1000 });
    const dark3 = await ctx.evaluate(`document.documentElement.classList.contains('dark')`);
    ctx.expect(dark3 === dark0, `restore failed: ${dark3} vs ${dark0}`);
    return `dark ${dark0}→${dark1} (persisted ${dark2}, bg "${bg2}") → ${dark3}`;
  });
} catch (e) { await ctx.state('exception'); console.log('EXC', e.message); }
await finish(ctx);
