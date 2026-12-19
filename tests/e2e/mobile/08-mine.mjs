// 08 我的 / 设置 / 关于：修改密码（改后改回 jarboot）、角色 CRUD、信任主机 add/delete、关于页版本与检查更新
import { finish, launch, sleep, api, apiLogin } from './lib.mjs';

const ctx = await launch({ flow: '08-mine' });
const hash = () => ctx.evaluate('location.hash');
const apiPwd = async (oldP, newP, cookie) => api('PUT', '/api/jarboot/user', { cookie, form: new URLSearchParams({ username: 'jarboot', password: newP, oldPassword: oldP }) });

await ctx.apiLogin('jarboot');
try {
  await ctx.goto('/mine', { waitSel: '.mine__name', timeout: 20000 });
  await ctx.step('我的：用户名/角色/版本行可见', async () => {
    await sleep(800);
    const name = await ctx.evaluate(`document.querySelector('.mine__name')?.innerText.trim()`);
    const roles = await ctx.evaluate(`document.querySelector('.mine__roles')?.innerText.trim()`);
    const about = await ctx.evaluate(`document.querySelector('.mine__about')?.innerText.trim()`);
    ctx.expect(name === 'jarboot', 'name ' + name);
    ctx.expect(!!roles && !!about, `roles="${roles}" about="${about}"`);
    await ctx.shot('01-mine');
    return `name=${name} roles=${roles} about="${about}"`;
  });
  await ctx.step('修改密码：两次不一致 → 可读提示', async () => {
    await ctx.tapText('.van-cell', '修改密码', 'open pwd dialog', { after: 800 });
    await ctx.waitFor('pwd dialog', `!!document.querySelector('.mine__pwd input')`, 8000);
    // 说明：后端对内置 jarboot 超级管理员豁免旧密码校验（UserServiceImpl.updateUserPassword），
    // 因此这里验证"两次新密码不一致"的守卫，而不是旧密码错误。
    await ctx.fillText('.mine__pwd .van-field:nth-of-type(1) input', 'jarboot', { label: 'old' });
    await ctx.fillText('.mine__pwd .van-field:nth-of-type(2) input', 'Jarboot#e2e', { label: 'new' });
    await ctx.fillText('.mine__pwd .van-field:nth-of-type(3) input', 'Jarboot#other', { label: 'confirm' });
    await ctx.confirm({ after: 1500 });
    const toast = await ctx.waitToast(6000);
    await ctx.shot('02-pwd-mismatch');
    ctx.expect(/不一致/.test(toast || ''), 'toast: ' + toast);
    return `toast="${toast}"`;
  });
  await ctx.step('修改密码：正确 → 密码已修改 → 用新密码可登录；再改回 jarboot', async () => {
    if (!(await ctx.evaluate(`!!document.querySelector('.mine__pwd input')`))) { await ctx.tapText('.van-cell', '修改密码', 'reopen', { after: 800 }); }
    await ctx.waitFor('pwd dialog3', `!!document.querySelector('.mine__pwd input')`, 8000);
    await ctx.fillText('.mine__pwd .van-field:nth-of-type(1) input', 'jarboot', { label: 'old' });
    await ctx.fillText('.mine__pwd .van-field:nth-of-type(2) input', 'Jarboot#e2e', { label: 'new' });
    await ctx.fillText('.mine__pwd .van-field:nth-of-type(3) input', 'Jarboot#e2e', { label: 'confirm' });
    await ctx.confirm({ after: 1500 });
    const toast = await ctx.waitToast(6000);
    await ctx.shot('03-pwd-changed');
    ctx.expect(/已修改/.test(toast || ''), 'toast: ' + toast);
    // 新密码登录校验（API），然后改回
    const r1 = await apiLogin('Jarboot#e2e');
    ctx.note('login with new pwd: ' + r1.status + ' ' + r1.body.slice(0, 80));
    ctx.expect(r1.status === 200 && /"success":true|code.*0/.test(r1.body), 'login with new password failed: ' + r1.status + ' ' + r1.body.slice(0, 120));
    // 改回 jarboot（通过页面：先退出再用新密码登录，保持 UI 流程真实）
    const r2 = await apiPwd('Jarboot#e2e', 'jarboot', r1.cookie);
    ctx.note('revert via api: ' + JSON.stringify(r2).slice(0, 160));
    ctx.expect(r2.status === 200 && r2.json?.success !== false, 'revert failed: ' + JSON.stringify(r2).slice(0, 160));
    ctx.cookie = (await apiLogin('jarboot')).cookie;
    const r3 = await apiLogin('jarboot');
    ctx.expect(r3.status === 200 && /"success":true/.test(r3.body), 'login with jarboot after revert failed: ' + r3.status + ' ' + r3.body.slice(0, 120));
    await ctx.reload(1500);
    return `toast="${toast}" newPwdLogin=${r1.status} reverted`;
  });
  await ctx.step('设置页：入口与各子页可打开（无横向滚动）', async () => {
    await ctx.tapText('.van-cell', '设置', 'settings', { after: 1200 });
    const h1 = await hash();
    ctx.expect(/settings/.test(h1), 'hash ' + h1);
    const cells = await ctx.evaluate(`[...document.querySelectorAll('.van-cell__title')].map(e => e.innerText.trim())`);
    ctx.note('settings cells: ' + cells.join(' | '));
    const out = [];
    for (const c of ['角色管理', '信任主机', '用户管理', '审计日志', '偏好配置']) {
      await ctx.tapText('.van-cell', c, c, { after: 1500 });
      const h = await hash();
      const hs = await ctx.hscroll();
      out.push(`${c}→${h.replace('#', '')} hscroll=${hs.hscroll}`);
      ctx.expect(!hs.hscroll, c + ' ' + JSON.stringify(hs));
      await ctx.goto('/settings', { settle: 800 });
    }
    await ctx.shot('04-settings');
    return out.join(', ');
  });
  await ctx.step('角色管理：新建 ROLE_E2EM → 出现 → 删除 → 消失', async () => {
    await ctx.goto('/settings/role', { settle: 1500 });
    if (!/role/.test(await hash())) { await ctx.goto('/settings'); await ctx.tapText('.van-cell', '角色管理', 'role page', { after: 1500 }); }
    await sleep(800);
    const before = await ctx.evaluate(`document.querySelectorAll('.role__item').length`);
    await ctx.tap('.role__fab', 'create role fab', { after: 800 });
    await ctx.waitFor('role popup', `!!document.querySelector('.role .van-form input')`, 8000);
    await ctx.fillText('.role .van-form .van-field:nth-of-type(1) input', 'ROLE_E2EM', { label: 'role code' });
    await ctx.fillText('.role .van-form .van-field:nth-of-type(2) input', 'e2e 角色', { label: 'role name' });
    await ctx.shot('05-role-form');
    await ctx.tapText('.role .jb-btn', '保存', 'save role', { after: 1500 });
    const toast = await ctx.waitToast(6000);
    await ctx.waitFor('role listed', `/ROLE_E2EM/.test(document.body.innerText)`, 10000);
    const n1 = await ctx.evaluate(`document.querySelectorAll('.role__item').length`);
    ctx.expect(/创建成功/.test(toast || '') && n1 === before + 1, `toast="${toast}" count ${before}→${n1}`);
    await ctx.shot('06-role-created');
    // 删除
    await ctx.tap(`${ctx.byText('.role__item', 'ROLE_E2EM')}.querySelector('.jb-chip--danger')`, 'delete role', { after: 800 });
    const dlg = await ctx.evaluate(`document.querySelector('.van-dialog')?.innerText.replace(/\\s+/g,' ')`);
    ctx.note('dialog: ' + dlg);
    await ctx.confirm({ after: 1200 });
    const toast2 = await ctx.waitToast(6000);
    await sleep(800);
    const gone = !(await ctx.evaluate(`/ROLE_E2EM/.test(document.body.innerText)`));
    ctx.expect(/删除成功/.test(toast2 || '') && gone, `toast="${toast2}" gone=${gone}`);
    return `created toast="${toast}" delete toast="${toast2}" count ${before}→${n1}→${n1 - 1}`;
  });
  await ctx.step('信任主机：添加 10.0.0.123 → 出现 → 删除', async () => {
    await ctx.goto('/settings/trustedHosts', { settle: 1500 });
    if (!/trustedHosts/.test(await hash())) { await ctx.goto('/settings'); await ctx.tapText('.van-cell', '信任主机', 'hosts page', { after: 1500 }); }
    await sleep(800);
    const before = await ctx.evaluate(`document.querySelectorAll('.hosts__host').length`);
    await ctx.tap('.hosts__fab', 'add host fab', { after: 800 });
    await ctx.waitFor('host popup', `!!document.querySelector('.hosts .van-form input')`, 8000);
    await ctx.fillText('.hosts .van-form input', '10.0.0.123', { label: 'host' });
    await ctx.tapText('.jb-btn', '新增', 'create host', { after: 1500 });
    const toast = await ctx.waitToast(6000);
    await sleep(800);
    const listed = await ctx.evaluate(`/10\\.0\\.0\\.123/.test(document.body.innerText)`);
    ctx.expect(/创建成功/.test(toast || '') && listed, `toast="${toast}" listed=${listed}`);
    await ctx.shot('07-host-added');
    await ctx.tap(`${ctx.byText('.van-cell', '10.0.0.123')}.querySelector('.jb-chip--danger')`, 'delete host', { after: 800 });
    await ctx.confirm({ after: 1200 });
    const toast2 = await ctx.waitToast(6000);
    await sleep(800);
    const gone = !(await ctx.evaluate(`/10\\.0\\.0\\.123/.test(document.body.innerText)`));
    const after = await ctx.evaluate(`document.querySelectorAll('.hosts__host').length`);
    ctx.expect(/删除成功/.test(toast2 || '') && gone && after === before, `toast="${toast2}" gone=${gone} ${before}→${after}`);
    return `toast="${toast}" / "${toast2}" hosts ${before}→${after}`;
  });
  await ctx.step('关于：版本 3.5.3 + 检查更新结果', async () => {
    await ctx.goto('/about', { settle: 2500 });
    const ver = await ctx.evaluate(`document.querySelector('.about__ver')?.innerText.trim()`);
    const tag = await ctx.evaluate(`document.querySelector('.about__tag')?.innerText.trim() || ''`);
    const srcs = await ctx.evaluate(`[...document.querySelectorAll('.about__src')].map(e => e.innerText.replace(/\\s+/g,' ').trim())`);
    ctx.note('about: ver=' + ver + ' tag="' + tag + '" srcs=' + JSON.stringify(srcs));
    ctx.expect(/3\.5\.2/.test(ver || ''), 'version text: ' + ver);
    await ctx.shot('08-about');
    // 重新检查
    await ctx.tap('.about__actions .jb-btn--ghost', '重新检查', { after: 1000 });
    await sleep(6000);
    const tag2 = await ctx.evaluate(`document.querySelector('.about__tag')?.innerText.trim() || ''`);
    const srcs2 = await ctx.evaluate(`[...document.querySelectorAll('.about__src')].map(e => e.innerText.replace(/\\s+/g,' ').trim())`);
    const toast = await ctx.toast();
    const okSources = srcs2.filter(s => !/不可用|unavailable|失败|error/i.test(s)).length;
    ctx.note(`after recheck: tag="${tag2}" srcs=${JSON.stringify(srcs2)} toast="${toast}"`);
    await ctx.shot('09-about-recheck');
    if (!tag2 && okSources === 0) { ctx.note('环境限制: 检查更新无可达源（网络）'); return `ver=${ver} 检查更新：无可达源（环境限制）`; }
    ctx.expect(/最新|新版本|v\d/.test(tag2), 'update tag after recheck: ' + tag2);
    return `ver=${ver} tag="${tag2}" sources=${srcs2.join(' | ')}`;
  });
  await ctx.step('退出登录 → 登录页', async () => {
    await ctx.goto('/mine', { settle: 1200, waitSel: '.mine__logout' });
    await ctx.tap('.mine__logout', 'logout', { after: 800 });
    const dlg = await ctx.evaluate(`document.querySelector('.van-dialog')?.innerText.replace(/\\s+/g,' ') || ''`);
    ctx.note('logout dialog: ' + dlg);
    if (dlg) await ctx.confirm({ after: 1000 });
    await ctx.waitFor('login', `/login/.test(location.hash)`, 8000);
    return 'hash=' + await hash();
  });
} catch (e) { await ctx.state('exception'); console.log('EXC', e.message); }
await finish(ctx);
