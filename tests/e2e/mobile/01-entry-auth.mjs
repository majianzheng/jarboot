// 流程 1：入口与鉴权（iPhone/iPad UA 重定向、未登录、错误密码、触控登录、退出登录、刷新保持会话）
import { launch, finish, IPAD_UA, DESKTOP_UA, BASE, sleep } from './lib.mjs';

const ctx = await launch({ flow: '01-entry-auth' });
try {
  await ctx.step('iPhone UA 访问 /jarboot/ 重定向到 /jarboot/m/', async () => {
    await ctx.send('Page.navigate', { url: `${BASE}/jarboot/` });
    await ctx.waitFor('m entry', `document.readyState === 'complete' && location.pathname.startsWith('/jarboot/m/')`, 15000);
    await sleep(1500);
    const p = await ctx.evaluate('location.pathname + location.hash');
    await ctx.shot('01-redirect');
    ctx.expect(p.startsWith('/jarboot/m/'), 'not redirected: ' + p);
    return p;
  });
  await ctx.step('未登录 → 登录页', async () => {
    await ctx.waitFor('login form', `!!document.querySelector('input[name=username]')`, 10000);
    const h = await ctx.evaluate('location.hash');
    await ctx.shot('02-login');
    const hs = await ctx.hscroll();
    ctx.expect(h.includes('/login'), 'hash=' + h);
    ctx.expect(!hs.hscroll, 'horizontal scroll on login');
    return h;
  });
  await ctx.step('错误密码 → 可读错误提示，仍停留登录页', async () => {
    await ctx.fillText(`document.querySelector('input[name=username]')`, 'jarboot');
    await ctx.fillText(`document.querySelector('input[name=password]')`, 'wrong-password');
    await ctx.tapText('.login__submit button', '登', 'login submit', { after: 300 });
    const toast = await ctx.waitToast(6000);
    await ctx.shot('03-login-wrong-pwd');
    const h = await ctx.evaluate('location.hash');
    ctx.note(`toast="${toast}" hash=${h}`);
    ctx.expect(toast && !/成功/.test(toast), 'no error toast');
    ctx.expect(h.includes('/login'), 'left login page');
    return `toast="${toast}"`;
  });
  await ctx.step('触控输入正确账号密码 → 服务页', async () => {
    await ctx.waitFor('toast gone', `![...document.querySelectorAll('.van-toast')].some(e => e.getClientRects().length)`, 6000);
    await ctx.fillText(`document.querySelector('input[name=password]')`, 'jarboot');
    const vals = await ctx.evaluate(`[document.querySelector('input[name=username]').value, document.querySelector('input[name=password]').value]`);
    ctx.expect(vals[0] === 'jarboot' && vals[1] === 'jarboot', 'typed values ' + JSON.stringify(vals));
    await ctx.tapText('.login__submit button', '登', 'login submit', { after: 2500 });
    await ctx.waitFor('services', `location.hash.includes('/services') && document.body.innerText.includes('demo-server')`, 15000);
    await sleep(1500);
    await ctx.shot('04-services');
    const hs = await ctx.hscroll();
    ctx.expect(!hs.hscroll, 'horizontal scroll on services sw=' + hs.sw);
    return 'hash=' + await ctx.evaluate('location.hash');
  });
  await ctx.step('刷新保持会话', async () => {
    const h = await ctx.reload(2500);
    await ctx.waitFor('services after reload', `document.body.innerText.includes('demo-server')`, 10000);
    ctx.expect(h.includes('/services'), 'hash after reload ' + h);
    return h;
  });
  await ctx.step('退出登录 → 登录页', async () => {
    await ctx.goto('/mine', { settle: 800 });
    await ctx.tapText('.van-cell', '退出登录', 'logout cell', { after: 600 });
    await ctx.confirm();
    await ctx.waitFor('login page', `!!document.querySelector('input[name=username]')`, 8000);
    await ctx.shot('05-logged-out');
    const cookie = await ctx.evaluate('document.cookie');
    return 'hash=' + await ctx.evaluate('location.hash') + ' cookie=' + JSON.stringify(cookie);
  });
  await ctx.step('退出后直接访问 /services → 回到登录页', async () => {
    const h = await ctx.goto('/services', { settle: 800 });
    ctx.expect(h.includes('/login'), 'hash ' + h);
    return h;
  });
} finally {
  await finish(ctx);
}

// iPad UA：服务端重定向到移动端
const pad = await launch({ flow: '01-entry-auth-ipad', ua: IPAD_UA });
try {
  await pad.step('iPad UA 访问 /jarboot/ 重定向到 /jarboot/m/', async () => {
    await pad.send('Page.navigate', { url: `${BASE}/jarboot/` });
    await pad.waitFor('m entry', `document.readyState === 'complete' && location.pathname.startsWith('/jarboot/m/')`, 15000);
    await sleep(1200);
    await pad.shot('01-ipad-redirect');
    const p = await pad.evaluate('location.pathname + location.hash');
    ctx.expect(p.startsWith('/jarboot/m/'), 'not redirected: ' + p);
    return p;
  });
  await pad.step('iPad UA 登录页无横向滚动', async () => {
    await pad.waitFor('login form', `!!document.querySelector('input[name=username]')`, 10000);
    const hs = await pad.hscroll();
    ctx.expect(!hs.hscroll, 'horizontal scroll ' + JSON.stringify(hs));
    return JSON.stringify(hs);
  });
} finally {
  await finish(pad);
}

// 对照：桌面 UA 应进入电脑版（仅信息）
const pc = await launch({ flow: '01-entry-auth-desktop', ua: DESKTOP_UA, desktop: true, width: 1280, height: 800, dpr: 1 });
try {
  await pc.step('[info] 桌面 UA 访问 /jarboot/ 不进入移动端', async () => {
    await pc.send('Page.navigate', { url: `${BASE}/jarboot/` });
    await pc.waitFor('pc entry', `document.readyState === 'complete'`, 15000);
    await sleep(1500);
    const p = await pc.evaluate('location.pathname + location.hash');
    await pc.shot('01-desktop-redirect');
    ctx.note('desktop UA landed on ' + p);
    return p;
  });
} finally {
  await finish(pc, { expectNoConsoleErrors: false });
}
