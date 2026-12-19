// 流程 2：服务首页（问候、健康卡、快捷入口、分段、启动/停止/重启、长按菜单、新增/校验/删除、导入 zip）
import { launch, finish, sleep } from './lib.mjs';
import { readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';

const ctx = await launch({ flow: '02-services' });
await ctx.apiLogin();
const downloads = join(ctx.outDir, 'downloads');
const dlFiles = () => { try { return readdirSync(downloads); } catch { return []; } };
const before = dlFiles();
let sid = '';
try {
  await ctx.goto('/services', { settle: 2500, waitSel: '.svc-card' });
  await ctx.step('问候语 + 健康卡数值', async () => {
    const s = await ctx.evaluate(`({ hi: document.querySelector('.home__hi')?.innerText, sub: document.querySelector('.home__sub')?.innerText, label: document.querySelector('.hero__label')?.innerText, big: document.querySelector('.hero__big')?.innerText.replace(/\\s+/g,' '), stats: [...document.querySelectorAll('.hero__stat')].map(e => e.innerText.replace(/\\s+/g,' ')) })`);
    await ctx.shot('01-home');
    ctx.note(JSON.stringify(s));
    ctx.expect(/早上好|下午好|晚上好|夜深了/.test(s.hi || ''), 'no greeting: ' + s.hi);
    ctx.expect(/服务运行中/.test(s.label || ''), 'hero label ' + s.label);
    ctx.expect(/\d+\s*\/\s*\d+/.test(s.big || ''), 'hero big ' + s.big);
    ctx.expect(s.stats.length >= 3 && /CPU/.test(s.stats[0]) && /物理内存/.test(s.stats[1]) && /主机/.test(s.stats[2]), 'stats ' + JSON.stringify(s.stats));
    ctx.expect(/\d+%/.test(s.stats[0]) && /\d+%/.test(s.stats[1]), 'stat values ' + JSON.stringify(s.stats));
    return JSON.stringify(s);
  });
  await ctx.step('4 个快捷入口可跳转（终端/文件/资源监控/设置）', async () => {
    const out = [];
    for (const [tile, hash] of [['终端', '/terminal'], ['文件', '/files'], ['资源监控', '/monitor'], ['设置', '/settings']]) {
      await ctx.goto('/services', { settle: 1500, waitSel: '.tile' });
      await ctx.tapText('.tile', tile, `tile ${tile}`, { after: 2200 });
      const h = await ctx.evaluate('location.hash');
      out.push(`${tile}→${h}`);
      ctx.expect(h.startsWith('#' + hash), `tile ${tile} landed on ${h}`);
      if (tile !== '设置') await ctx.shot(`02-tile-${hash.slice(1)}`);
    }
    return out.join(', ');
  });
  await ctx.step('分段：服务 ↔ JVM 进程', async () => {
    await ctx.goto('/services', { settle: 1500, waitSel: '.seg__item' });
    await ctx.tapText('.seg__item', 'JVM 进程', 'JVM segment', { after: 1500 });
    const a = await ctx.evaluate(`({ on: document.querySelector('.seg__item--on')?.innerText.trim(), svc: document.querySelectorAll('.home__svc').length, hero: !!document.querySelector('.hero'), text: document.body.innerText.replace(/\\s+/g,' ').slice(0, 200) })`);
    await ctx.shot('03-jvm-segment');
    ctx.note(JSON.stringify(a));
    ctx.expect(a.on === 'JVM 进程', 'segment not switched: ' + a.on);
    ctx.expect(a.svc === 0, 'service cards still visible under JVM segment');
    await ctx.tapText('.seg__item', '服务', 'services segment', { after: 1200 });
    const b = await ctx.evaluate(`({ on: document.querySelector('.seg__item--on')?.innerText.trim(), svc: document.querySelectorAll('.home__svc').length })`);
    ctx.expect(b.on === '服务' && b.svc > 0, 'back to services failed ' + JSON.stringify(b));
    return `JVM seg text: ${a.text.slice(0, 120)}`;
  });
  const card = ctx.byText('.home__svc', 'demo-server');
  const stateExpr = `((${card})?.querySelector('.svc-card__state')?.innerText || '')`;
  const sheetOpen = () => ctx.evaluate(`[...document.querySelectorAll('.van-action-sheet__item')].some(e => e.getClientRects().length)`);
  /** 长按打开服务操作面板；若松手后面板消失（旧版缺陷），改用 touchCancel 结束以便继续覆盖后续动作 */
  async function openSheet(c = card) {
    await ctx.longPress(c, 'long-press');
    if (await sheetOpen()) return 'release';
    const h = await ctx.evaluate('location.hash');
    ctx.note(`面板在松手后不可见 (hash=${h})，改用 touchCancel 方式重新长按`);
    if (!h.startsWith('#/services')) await ctx.goto('/services', { settle: 1500, waitSel: '.svc-card' });
    await ctx.longPress(c, 'long-press', 750, { cancel: true });
    if (!(await sheetOpen())) throw new Error('操作面板未弹出（touchCancel 方式）');
    return 'cancel';
  }
  const cardState = async () => (await ctx.evaluate(stateExpr)).replace(/\s+/g, ' ').trim();
  const wsNotes = re => ctx.wsFrames.filter(f => re.test(f)).map(f => f.slice(9, 120)).slice(-4).join(' || ');
  const startViaCard = async (label = 'card start') => { await ctx.tap(`(${card}).querySelector('.svc-card__btn--start')`, label, { after: 300 }); await ctx.waitFor('start dialog', `!!document.querySelector('.van-dialog .van-dialog__confirm') && document.querySelector('.van-dialog').getClientRects().length > 0`, 8000); await ctx.confirm({ after: 500 }); };
  const stopViaCard = async (label = 'card stop') => { await ctx.tap(`(${card}).querySelector('.svc-card__btn--stop')`, label, { after: 300 }); await ctx.waitFor('stop dialog', `!!document.querySelector('.van-dialog .van-dialog__confirm') && document.querySelector('.van-dialog').getClientRects().length > 0`, 8000); await ctx.confirm({ after: 500 }); };
  await ctx.step('卡片按钮启动 demo-server + 确认 → 40s 内运行中', async () => {
    sid = await ctx.evaluate(`(${card})?.querySelector('.svc-card')?.__vueParentComponent?.props?.service?.sid || ''`);
    const st0 = await cardState();
    if (/运行中|启动中/.test(st0 || '')) { ctx.note('already ' + st0 + ', stopping first'); await ctx.tap(`(${card}).querySelector('.svc-card__btn--stop')`, 'stop', { after: 700 }); await ctx.confirm(); await ctx.waitFor('stopped', `/已停止/.test(${stateExpr})`, 60000).catch(() => {}); await sleep(6000); }
    await ctx.tap(`(${card}).querySelector('.svc-card__btn--start')`, 'card start', { after: 300 });
    await ctx.waitFor('start dialog', `!!document.querySelector('.van-dialog .van-dialog__confirm') && document.querySelector('.van-dialog').getClientRects().length > 0`, 8000);
    await sleep(400);
    const dlg = await ctx.evaluate(`document.querySelector('.van-dialog')?.innerText.replace(/\\s+/g,' ')`);
    ctx.note('dialog: ' + dlg);
    ctx.expect(/确定启动 demo-server/.test(dlg || ''), 'confirm dialog text: ' + dlg);
    await ctx.shot('04-start-confirm');
    const t0 = Date.now();
    await ctx.confirm({ after: 500 });
    await ctx.waitFor('running', `/运行中/.test(${stateExpr})`, 40000);
    const secs = ((Date.now() - t0) / 1000).toFixed(1);
    await ctx.shot('05-running');
    return `运行中 after ${secs}s`;
  });
  await ctx.step('卡片按钮停止 → 已停止', async () => {
    await ctx.tap(`(${card}).querySelector('.svc-card__btn--stop')`, 'card stop', { after: 300 });
    await ctx.waitFor('stop dialog', `!!document.querySelector('.van-dialog .van-dialog__confirm') && document.querySelector('.van-dialog').getClientRects().length > 0`, 8000);
    await sleep(400);
    const dlg = await ctx.evaluate(`document.querySelector('.van-dialog')?.innerText.replace(/\\s+/g,' ')`);
    ctx.expect(/确定停止 demo-server/.test(dlg || ''), 'confirm dialog text: ' + dlg);
    await ctx.confirm({ after: 500 });
    await ctx.waitFor('stopped', `/已停止/.test(${stateExpr})`, 40000);
    await ctx.shot('06-stopped');
    return await cardState();
  });
  await ctx.step('停止后立刻再启动 → stopping 窗口内明确拒绝，窗口结束后可启动', async () => {
    if (!/运行中/.test(await cardState())) {
      // 刚停止过：等后端结束 stopping 窗口再启动，避免前置步骤本身撞上竞态
      await sleep(6000);
      await startViaCard();
      await ctx.waitFor('running', `/运行中/.test(${stateExpr})`, 40000).catch(async () => { ctx.note('precondition start rejected (race), retrying'); await sleep(3000); await startViaCard('precondition retry'); await ctx.waitFor('running', `/运行中/.test(${stateExpr})`, 40000); });
      await sleep(6000);
    }
    await stopViaCard();
    await ctx.waitFor('stopped', `/已停止/.test(${stateExpr})`, 40000);
    const t0 = Date.now();
    await startViaCard('card start (immediately)');
    const toast = await ctx.waitToast(1500);
    let s = '';
    for (let i = 0; i < 8 && !/启动中|运行中/.test(s); i++) { await sleep(1000); s = await cardState(); }
    const reject = wsNotes(/正在停止|正在启动中|失败/);
    await ctx.shot('06b-restart-race');
    // 后端设计：stopping 窗口内启动会被明确拒绝并提示"正在停止"（见 startPreCheck），这是预期行为，不是缺陷。
    const rejected = /正在停止/.test(reject) || /正在停止/.test(toast);
    if (!/启动中|运行中/.test(s)) {
      ctx.note(`stopping 窗口内启动被明确拒绝（符合设计）: WS="${reject}" toast="${toast}"；等待窗口结束后重试`);
      await sleep(3000);
      await startViaCard('card start (retry)');
      await ctx.waitFor('running', `/运行中/.test(${stateExpr})`, 40000);
      s = await cardState();
    }
    ctx.expect(/启动中|运行中/.test(s), `stopping 窗口结束后仍无法启动: ${s}，WS="${reject}" toast="${toast}"`);
    return `immediate=${rejected ? '明确拒绝(符合设计)' : '直接启动'}，窗口结束后=${s}`;
  });
  await ctx.step('重启（启动后 批量操作 → 一键重启）→ 运行中 → 停止', async () => {
    await ctx.waitFor('running', `/运行中/.test(${stateExpr})`, 40000);
    await sleep(8000);
    await ctx.tapText('.home__section-tool', '批量操作', 'batch', { after: 700 });
    const items = await ctx.evaluate(`[...document.querySelectorAll('.van-action-sheet__item')].map(e => e.innerText.trim())`);
    ctx.note('batch sheet: ' + JSON.stringify(items));
    await ctx.sheetItem('一键重启', { after: 700 });
    const dlg = await ctx.evaluate(`document.querySelector('.van-dialog')?.innerText.replace(/\\s+/g,' ')`);
    ctx.note('restart dialog: ' + dlg);
    ctx.expect(/确定重启全部服务/.test(dlg || ''), 'restart dialog: ' + dlg);
    await ctx.confirm({ after: 500 });
    const toast = await ctx.waitToast(1500);
    await ctx.waitFor('restarting→running', `/启动中|运行中/.test(${stateExpr})`, 40000);
    await ctx.waitFor('stopped then running', `/运行中/.test(${stateExpr}) && ${ctx.wsFrames.filter(f => /STOPPED/.test(f)).length}` , 60000).catch(() => {});
    await sleep(2000);
    await ctx.waitFor('running', `/运行中/.test(${stateExpr})`, 40000);
    await ctx.shot('07-restarted');
    ctx.expect(/指令已发送|已发送/.test(toast), 'toast after restart-all: ' + toast);
    await stopViaCard();
    await ctx.waitFor('stopped', `/已停止/.test(${stateExpr})`, 40000);
    return `toast="${toast}" restart ok, stopped again: ` + await cardState();
  });
  await ctx.step('长按服务卡 → 操作面板（编辑配置/导出 zip/打开控制台/删除），运行中禁止删除', async () => {
    await sleep(6000);
    if (!/运行中/.test(await cardState())) { await startViaCard(); await ctx.waitFor('running', `/运行中/.test(${stateExpr})`, 40000); }
    const how = await openSheet();
    ctx.expect(how === 'release', `操作面板在松手后不可见（方式=${how}）：面板在按住期间弹出，松手合成的 click 落在遮罩/卡片上把它关闭或跳进了控制台`);
    const items = await ctx.evaluate(`[...document.querySelectorAll('.van-action-sheet__item')].map(e => e.innerText.trim())`);
    const desc = await ctx.evaluate(`document.querySelector('.van-action-sheet__description')?.innerText`);
    await ctx.shot('08-longpress-sheet');
    ctx.note(`sheet desc=${desc} items=${JSON.stringify(items)}`);
    for (const t of ['编辑配置', '导出 zip', '打开控制台', '删除']) ctx.expect(items.some(i => i.includes(t)), `missing action ${t}`);
    ctx.expect(desc === 'demo-server', 'description ' + desc);
    await ctx.sheetItem('删除', { after: 500 });
    const toast = await ctx.waitToast(3000);
    ctx.note('delete-while-running toast: ' + toast);
    ctx.expect(/正在运行中/.test(toast), 'expected block toast, got: ' + toast);
    await ctx.tap(`(${card}).querySelector('.svc-card__btn--stop')`, 'card stop', { after: 700 });
    await ctx.confirm({ after: 500 });
    await ctx.waitFor('stopped', `/已停止/.test(${stateExpr})`, 40000);
    return `toast="${toast}"`;
  });
  await ctx.step('长按 → 编辑配置 进入配置页（sid 正确）', async () => {
    await openSheet();
    await ctx.sheetItem('编辑配置', { after: 2000 });
    const h = await ctx.evaluate('location.hash');
    ctx.expect(h.startsWith('#/service-config') && h.includes(sid), 'hash ' + h);
    const title = await ctx.evaluate(`document.querySelector('.van-nav-bar__title')?.innerText`);
    ctx.expect(title === '编辑配置', 'title ' + title);
    await ctx.shot('09-edit-config');
    return h + ' title=' + title;
  });
  await ctx.step('长按 → 导出 zip 下载成功', async () => {
    await ctx.goto('/services', { settle: 1500, waitSel: '.svc-card' });
    // 同名文件会被浏览器覆盖而不是另存为 (1)，所以先清掉旧的再比较
    const t0 = Date.now();
    await openSheet();
    await ctx.sheetItem('导出 zip', { after: 1200 });
    const toast = await ctx.waitToast(8000);
    const files = dlFiles().filter(f => /demo-server.*\.zip$/.test(f) && statSync(join(downloads, f)).mtimeMs >= t0 - 1000);
    ctx.note('toast=' + toast + ' files=' + JSON.stringify(files));
    ctx.expect(/已导出 demo-server\.zip/.test(toast), 'toast ' + toast);
    ctx.expect(files.some(f => /demo-server.*\.zip$/.test(f)), 'no zip downloaded: ' + JSON.stringify(files));
    return `toast="${toast}" file=${files.join(',')}`;
  });
  await ctx.step('长按 → 打开控制台', async () => {
    await openSheet();
    await ctx.sheetItem('打开控制台', { after: 2000 });
    const h = await ctx.evaluate('location.hash');
    ctx.expect(h.startsWith('#/console/' + sid), 'hash ' + h);
    return h;
  });
  await ctx.step('新增服务：非法名字（含 / 或 ..）被可读提示拒绝', async () => {
    const out = [];
    for (const bad of ['e2e/bad', '..']) {
      await ctx.goto('/service-config', { settle: 1500, waitSel: '.van-field' });
      const title = await ctx.evaluate(`document.querySelector('.van-nav-bar__title')?.innerText`);
      ctx.expect(title === '新增服务', 'title ' + title);
      await ctx.fillText(`[...document.querySelectorAll('.van-field')].find(f => f.querySelector('.van-field__label')?.innerText.trim() === '名字')?.querySelector('input,textarea')`, bad, { label: 'name field' });
      await ctx.fillText(`[...document.querySelectorAll('.van-field')].find(f => f.querySelector('.van-field__label')?.innerText.trim() === '启动命令')?.querySelector('input,textarea')`, '-version', { label: 'command field' });
      await ctx.tap(`document.querySelector('.cfg__bar .jb-btn')`, 'save', { after: 1500 });
      const toast = await ctx.waitToast(4000);
      const h = await ctx.evaluate('location.hash');
      const inline = await ctx.evaluate(`[...document.querySelectorAll('.van-field__error-message')].map(e => e.innerText).join('|')`);
      await ctx.shot(`10-invalid-${bad === '..' ? 'dotdot' : 'slash'}`);
      out.push(`name="${bad}" → toast="${toast}" inline="${inline}" hash=${h}`);
      ctx.expect((toast && !/成功/.test(toast)) || inline, `name "${bad}" not rejected (toast="${toast}")`);
      ctx.expect(h.startsWith('#/service-config'), `navigated away after invalid name: ${h}`);
    }
    const list = await ctx.api('GET', '/api/jarboot/services');
    const leaked = (list.json?.data || []).filter(s => /bad|\.\.|e2e\//.test(s.name));
    for (const s of leaked) { ctx.note('cleanup leaked service ' + s.name); await ctx.api('POST', '/api/jarboot/deleteService', { body: [{ sid: s.sid, name: s.name }] }); }
    ctx.expect(leaked.length === 0, 'backend accepted invalid names: ' + leaked.map(s => s.name));
    return out.join(' ; ');
  });
  await ctx.step('新增服务：合法表单保存 → 列表出现 e2e-m-svc', async () => {
    await ctx.goto('/service-config', { settle: 1500, waitSel: '.van-field' });
    await ctx.fillText(`[...document.querySelectorAll('.van-field')].find(f => f.querySelector('.van-field__label')?.innerText.trim() === '名字')?.querySelector('input,textarea')`, 'e2e-m-svc', { label: 'name field' });
    await ctx.fillText(`[...document.querySelectorAll('.van-field')].find(f => f.querySelector('.van-field__label')?.innerText.trim() === '启动命令')?.querySelector('input,textarea')`, '-version', { label: 'command field' });
    await ctx.shot('11-new-service-form');
    await ctx.tap(`document.querySelector('.cfg__bar .jb-btn')`, 'save', { after: 1500 });
    const toast = await ctx.waitToast(5000);
    ctx.note('save toast: ' + toast);
    ctx.expect(/成功/.test(toast), 'save toast ' + toast);
    await ctx.waitFor('back on services', `location.hash.startsWith('#/services')`, 8000);
    await ctx.waitFor('e2e-m-svc listed', `document.body.innerText.includes('e2e-m-svc')`, 10000);
    await ctx.shot('12-new-service-listed');
    return `toast="${toast}"`;
  });
  await ctx.step('长按新建服务 → 删除 → 确认 → 已删除', async () => {
    const c = ctx.byText('.home__svc', 'e2e-m-svc');
    await openSheet(c);
    await ctx.sheetItem('删除', { after: 700 });
    const dlg = await ctx.evaluate(`document.querySelector('.van-dialog')?.innerText.replace(/\\s+/g,' ')`);
    ctx.expect(/彻底删除/.test(dlg || ''), 'confirm dialog: ' + dlg);
    await ctx.shot('13-delete-confirm');
    await ctx.confirm({ after: 1000 });
    const toast = await ctx.waitToast(3000);
    ctx.expect(/已删除/.test(toast), 'toast ' + toast);
    await ctx.waitFor('gone', `!document.body.innerText.includes('e2e-m-svc')`, 8000);
    await ctx.shot('14-deleted');
    return `dialog="${dlg}" toast="${toast}"`;
  });
  await ctx.step('导入 zip：demo-server 运行中导入同名 zip → 应提示"请先停止再导入"而非"导入成功"', async () => {
    const zip = dlFiles().find(f => /demo-server.*\.zip$/.test(f));
    if (!zip) return 'SKIP: no exported zip available';
    await ctx.goto('/services', { settle: 1500, waitSel: '.van-uploader input[type=file]' });
    if (!/运行中/.test(await cardState())) { await sleep(6000); await startViaCard(); await ctx.waitFor('running', `/运行中/.test(${stateExpr})`, 40000); }
    const st = await cardState();
    await ctx.setInputFiles('.van-uploader input[type=file]', [join(downloads, zip)]);
    const toast = await ctx.waitToast(15000);
    await sleep(2500);
    const toast2 = await ctx.toast();
    const notice = wsNotes(/导入/);
    await ctx.shot('15-import-zip');
    const all = [toast, toast2].filter(Boolean).join(' | ');
    ctx.expect(!/导入成功/.test(all) && /请先停止/.test(all + notice), `toast="${toast}" later="${toast2}" backend="${notice}"`);
    return `toast="${toast}" backend="${notice}"`;
  });
  await ctx.step('导入 zip：demo-server 已停止 → 导入成功', async () => {
    const zip = dlFiles().find(f => /demo-server.*\.zip$/.test(f));
    if (!zip) return 'SKIP: no exported zip available';
    if (!/已停止/.test(await cardState())) { await stopViaCard(); await ctx.waitFor('stopped', `/已停止/.test(${stateExpr})`, 40000); await sleep(6000); }
    await ctx.setInputFiles('.van-uploader input[type=file]', [join(downloads, zip)]);
    const toast = await ctx.waitToast(15000);
    await sleep(2000);
    const notice = wsNotes(/导入|解压/);
    const list = await ctx.api('GET', '/api/jarboot/cluster/manager/services');
    const flat = (list.json?.data || []).flatMap(g => [g, ...(g.children || [])]);
    const names = flat.map(s => `${s.name}:${s.status}`);
    ctx.note('services after import: ' + names.join(', ') + ' ws=' + notice);
    ctx.expect(/导入成功/.test(toast) && /demo-server:STOPPED/.test(names.join(',')), `toast="${toast}" services=${names.join(',')} backend="${notice}"`);
    return `toast="${toast}" services=${names.join(',')}`;
  });
  await ctx.step('首页无横向滚动 + 控制台无错误', async () => {
    await ctx.goto('/services', { settle: 1500 });
    const hs = await ctx.hscroll();
    ctx.expect(!hs.hscroll, JSON.stringify(hs));
    return JSON.stringify(hs);
  });
} finally {
  await finish(ctx);
}
