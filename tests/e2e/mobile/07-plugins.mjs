// 07 插件：列表 4 个无"电脑版可用"类标签；ai-chat-plugin 移动版对话/会话/设置协议；mcp-plugin、develop-help-plugin（兼容）渲染；详情重命名 + 停用/启用
import { finish, launch, sleep } from './lib.mjs';

const ctx = await launch({ flow: '07-plugins' });
const card = name => ctx.byText('.plug', name);
const body = () => ctx.evaluate(`document.body.innerText`);
const hash = () => ctx.evaluate('location.hash');
const aiReply = () => ctx.evaluate(`(() => { const m = [...document.querySelectorAll('.msg--assistant')]; const last = m[m.length-1]; if (!last) return ''; return last.innerText.replace(/\\s+/g,' ').trim(); })()`);
const aiStreaming = () => ctx.evaluate(`!!document.querySelector('.acm-send.is-stop, .typing-bubble')`);
const waitReply = async (timeout = 120000) => {
  const t0 = Date.now();
  await sleep(1500);
  while (Date.now() - t0 < timeout) { const s = await aiStreaming(); const r = await aiReply(); if (!s && r.length > 0) return r; await sleep(1000); }
  return await aiReply();
};
const shot = n => ctx.shot(n);

await ctx.apiLogin('jarboot');
let renamedBack = false;
try {
  await ctx.goto('/plugins', { waitSel: '.plug', timeout: 20000 });
  await ctx.step('插件列表：4 个插件，无"电脑版可用/原生移动版/兼容模式"标签', async () => {
    await sleep(1000);
    const names = await ctx.evaluate(`[...document.querySelectorAll('.plug .plug__name')].map(e => e.innerText.trim())`);
    const segs = await ctx.evaluate(`[...document.querySelectorAll('.plugins__seg')].map(e => e.innerText.replace(/\\s+/g,' ').trim())`);
    const b = await body();
    ctx.expect(names.length === 4, 'plugin count ' + names.length + ': ' + names.join(','));
    ctx.expect(/ai-chat-plugin/.test(names.join(',')) && /mcp-plugin/.test(names.join(',')) && /develop-help-plugin/.test(names.join(',')), 'names: ' + names.join(','));
    ctx.expect(!/电脑版可用|原生移动版|兼容模式/.test(b), 'found desktop/compat label text');
    await shot('01-list');
    return `names=${names.join(',')} segs=${segs.join(' / ')}`;
  });
  await ctx.step('分类筛选（Server/Agent）可切换', async () => {
    const out = [];
    const segs = await ctx.evaluate(`[...document.querySelectorAll('.plugins__seg')].map(e => e.innerText.replace(/\\s+/g,' ').trim())`);
    for (const s of segs.slice(0, 3)) {
      await ctx.tapText('.plugins__seg', s.replace(/\s*\d+$/, ''), 'seg ' + s, { after: 500 });
      const n = await ctx.evaluate(`document.querySelectorAll('.plug').length`);
      out.push(`${s}→${n}`);
    }
    await ctx.tapText('.plugins__seg', segs[0].replace(/\s*\d+$/, ''), 'back ' + segs[0], { after: 500 });
    return out.join(', ');
  });
  await ctx.step('打开 ai-chat-plugin → 详情弹层 → 打开界面 → 移动版对话页', async () => {
    await ctx.tap(card('ai-chat-plugin'), 'ai-chat-plugin card', { after: 1200 });
    await ctx.waitFor('detail', `!!document.querySelector('.sheet__actions .jb-btn')`, 8000);
    await ctx.tapText('.sheet__actions .jb-btn', '打开界面', 'open plugin', { after: 2500 });
    await ctx.waitFor('acm head', `!!document.querySelector('.acm-head')`, 15000);
    const h = await hash();
    const title = await ctx.evaluate(`document.querySelector('.acm-head__text')?.innerText.replace(/\\s+/g,' ')`);
    const welcome = await ctx.evaluate(`!!document.querySelector('.welcome')`);
    ctx.expect(/plugins\/page|assistant/.test(h), 'hash ' + h);
    const hs = await ctx.hscroll();
    ctx.expect(!hs.hscroll, JSON.stringify(hs));
    await shot('02-assistant');
    return `hash=${h} head="${title}" welcome=${welcome}`;
  });
  await ctx.step('会话抽屉：打开 → 新建会话', async () => {
    await ctx.tap('.acm-head button[aria-label="会话列表"]', 'sessions button', { after: 800 });
    await ctx.waitFor('drawer', `!!document.querySelector('.acm-drawer-pop') && document.querySelector('.acm-drawer-pop').offsetParent !== null || getComputedStyle(document.querySelector('.acm-drawer-pop')).display !== 'none'`, 8000);
    const items = await ctx.evaluate(`[...document.querySelectorAll('.sess')].map(e => e.innerText.replace(/\\s+/g,' ').trim())`);
    ctx.note('sessions: ' + JSON.stringify(items));
    await shot('03-sessions');
    await ctx.tap('.drawer__new', '新建会话', { after: 1000 });
    const h = await ctx.evaluate(`document.querySelector('.acm-head__text')?.innerText.replace(/\\s+/g,' ')`);
    const userMsgs = await ctx.evaluate(`document.querySelectorAll('.msg--user').length`);
    ctx.expect(userMsgs === 0, 'new session should be empty, user msgs=' + userMsgs);
    return `after new: head="${h}" userMsgs=${userMsgs} sessionsBefore=${items.length}`;
  });
  await ctx.step('发送「现在几点了」→ 收到真实回复（流式结束）', async () => {
    await ctx.fillText('.acm-field textarea', '现在几点了', { label: 'composer' });
    const sendBox = await ctx.box('.acm-send');
    const tb = await ctx.evaluate(`(() => { const t = document.querySelector('.van-tabbar'); return t ? t.getBoundingClientRect().top : -1; })()`);
    ctx.note(`send button bottom=${sendBox ? Math.round(sendBox.r.b) : '?'} tabbar top=${tb}`);
    ctx.expect(sendBox && (tb < 0 || sendBox.r.b <= tb + 1), 'send button overlapped by tabbar');
    await ctx.tap('.acm-send', 'send', { after: 1500 });
    await shot('04-sent');
    const toast = await ctx.toast();
    if (/选择模型/.test(toast || '')) { ctx._aiEnvLimit = true; ctx.note('环境限制: ' + toast); await shot('04b-no-model'); return '环境限制(SKIP): 未配置模型，正常提示 — ' + toast; }
    const reply = await waitReply(120000);
    await shot('05-reply');
    ctx.expect(reply.length >= 5, 'empty reply; toast=' + (await ctx.toast()) + ' body=' + (await body()).slice(0, 200));
    return `reply=${reply.slice(0, 160)}`;
  });
  await ctx.step('会话抽屉：管理 → 删除刚创建的会话（保留主对话）', async () => {
    if (ctx._aiEnvLimit) { await ctx.goto('/assistant', { settle: 1800 }); return '环境限制(SKIP): 未配置模型，未产生可删除的新会话（主对话保留）'; }
    const before = await ctx.evaluate(`[...document.querySelectorAll('.sess')].map(e => e.innerText.replace(/\\s+/g,' ').trim())`);
    const mainBefore = before.filter(x => /置顶/.test(x)).length;
    await ctx.tap('.acm-head button[aria-label="会话列表"]', 'sessions button', { after: 800 });
    await ctx.waitFor('drawer', `!!document.querySelector('.sess')`, 8000);
    await ctx.tap('.drawer__manage', '管理', { after: 600 });
    const delBtns = await ctx.evaluate(`document.querySelectorAll('.sess:not(.sess--main)').length`);
    if (delBtns < 1) { ctx.note('环境限制: 未配置模型，未产生可删除的新会话'); await ctx.goto('/assistant', { settle: 1800 }); return '环境限制(SKIP): 未配置模型，无新会话可删（主对话保留）'; }
    await shot('06-manage');
    await ctx.tap('.sess:not(.sess--main)', 'pick non-main session', { after: 600 });
    await ctx.tap('.drawer__del', '删除 selected', { after: 700 });
    const dlg = await ctx.evaluate(`document.querySelector('.van-dialog')?.innerText.replace(/\\s+/g,' ')`);
    ctx.note('dialog: ' + dlg);
    await ctx.confirm({ after: 900 });
    const toast = await ctx.waitToast(4000);
    await ctx.tap('.drawer__manage', '完成', { after: 600 });
    const after = await ctx.evaluate(`[...document.querySelectorAll('.sess')].map(e => e.innerText.replace(/\\s+/g,' ').trim())`);
    const mainAfter = after.filter(x => /置顶/.test(x)).length;
    ctx.expect(mainAfter === mainBefore && mainAfter >= 1, `main session lost: before=${mainBefore} after=${mainAfter}`);
    ctx.expect(/已删除/.test(toast || ''), 'toast: ' + toast);
    await ctx.evaluate(`document.querySelector('.van-overlay')?.click()`);
    await sleep(600);
    return `toast=${toast} sessions ${before.length}→${after.length}, main=${mainAfter}`;
  });
  await ctx.step('AI 设置：服务商编辑 → 协议下拉只列官方支持的协议，切换协议 API 地址随之变化', async () => {
    await ctx.tap('.acm-head button[aria-label="AI 设置"]', 'settings button', { after: 1000 });
    await ctx.waitFor('settings', `!!document.querySelector('.aset-pop .prov')`, 10000);
    const expect = { deepseek: 2, zhipu: 3, qwen: 1, 'moonshot|kimi': 3, doubao: 3 };
    const provs = await ctx.evaluate(`[...document.querySelectorAll('.prov')].map(e => e.querySelector('.prov__name')?.innerText.trim())`);
    ctx.note('providers: ' + JSON.stringify(provs));
    const nameMatchers = { deepseek: /DeepSeek/i, zhipu: /智谱|GLM/i, qwen: /通义|Qwen/i, 'moonshot|kimi': /Kimi|Moonshot/i, doubao: /豆包|Doubao/i };
    const out = [];
    for (const name of Object.keys(expect)) {
      const idx = provs.findIndex(p => nameMatchers[name].test(p || ''));
      if (idx < 0) { out.push(`${name}: MISSING`); continue; }
      await ctx.tap(`document.querySelectorAll('.prov')[${idx}].querySelector('.prov__btn')`, `编辑 ${name}`, { after: 800 });
      await ctx.evaluate(`(() => { const b = document.querySelector('.adv-toggle'); if (!/true/.test(b.getAttribute('aria-expanded') || '') && !document.querySelector('select.sf-select')) b.click(); })()`);
      await sleep(400);
      const opts = await ctx.evaluate(`[...document.querySelectorAll('select.sf-select')].filter(s => s.closest('.fcard') || true)[0] ? [...(document.querySelector('select.sf-select')?.options || [])].map(o => o.textContent.trim()) : []`);
      const urls = [];
      const n = await ctx.evaluate(`document.querySelector('select.sf-select')?.options.length || 0`);
      for (let i = 0; i < n; i++) {
        const u = await ctx.evaluate(`(() => { const s = document.querySelector('select.sf-select'); s.selectedIndex = ${i}; s.dispatchEvent(new Event('change', { bubbles: true })); return new Promise(r => setTimeout(() => r(document.querySelector('input.sf-input[readonly]')?.value || ''), 300)); })()`);
        urls.push(`${opts[i]}=${u}`);
      }
      ctx.expect(n === expect[name], `${name}: protocol options ${n} (expected ${expect[name]}): ${opts.join('/')}`);
      const uniqUrls = new Set(urls.map(u => u.slice(u.indexOf('=') + 1))).size;
      // 各协议的官方端点可能共享同一 base URL（例如 Kimi 的 OpenAI Chat 与 Responses 均为 https://api.moonshot.cn/v1），
      // 因此只要求每个协议都有官方 URL 且至少覆盖到不同的端点（≥2 个不同协议时至少有 URL 变化）
      ctx.expect(urls.every(u => /^https?:\/\//.test(u.slice(u.indexOf('=') + 1))), `${name}: non-http API address: ${urls.join(' | ')}`);
      ctx.expect(uniqUrls >= Math.min(n, 2), `${name}: API address should vary across protocols: ${urls.join(' | ')}`);
      out.push(`${name}: ${urls.join(' | ')}`);
      await ctx.tap('.aset__back', 'back to list', { after: 600 });
    }
    await shot('07-settings-provider');
    ctx.expect(Object.keys(expect).every(k => provs.some(p => nameMatchers[k].test(p || ''))), 'providers: ' + provs.join(','));
    return out.join(' || ');
  });
  await ctx.step('获取模型（错误密钥）→ 可读错误提示；取消不保存', async () => {
    await ctx.tap(`[...document.querySelectorAll('.prov')].find(e => /deepseek/i.test(e.innerText))?.querySelector('.prov__btn')`, '编辑 deepseek', { after: 800 });
    const keyInput = await ctx.evaluate(`(() => { const i = document.querySelector('.frow input.sf-input[type="password"]'); if (!i) return ''; i.focus(); return i.placeholder; })()`);
    await ctx.fillText('.frow input.sf-input[type="password"]', 'sk-e2e-bogus-key-000', { label: 'api key' });
    const before = await ctx.evaluate(`document.querySelectorAll('.mc').length || document.querySelectorAll('[class^="mc"]').length`);
    await ctx.tapText('.link-btn', '获取模型', 'fetch models', { after: 1000 });
    const toast = await ctx.waitToast(30000);
    await sleep(500);
    await shot('08-fetch-models-error');
    ctx.expect(toast && !/已获取/.test(toast) && toast.length >= 4, 'toast: ' + toast);
    ctx.expect(/失败|错误|无效|incorrect|invalid|unauthorized|401|error|无法|不正确|key/i.test(toast || ''), 'toast not a readable error: ' + toast);
    await ctx.tap('.foot-btn:not(.foot-btn--primary)', '取消', { after: 800 });
    const closed = await ctx.evaluate(`!document.querySelector('.aset-pop') || getComputedStyle(document.querySelector('.aset-pop')).display === 'none'`);
    ctx.expect(closed, 'settings sheet should close on cancel');
    return `toast="${toast}"`;
  });
  await ctx.step('打开 mcp-plugin（兼容模式）→ 内容渲染', async () => {
    await ctx.goto('/plugins', { settle: 1500, waitSel: '.plug' });
    await ctx.tap(card('mcp-plugin'), 'mcp card', { after: 1500 });
    // hasPage → 打开按钮
    if (await ctx.evaluate(`!!document.querySelector('.sheet__actions .jb-btn')`)) await ctx.tap('.sheet__actions .jb-btn', '打开', { after: 4000 });
    await ctx.waitFor('plugin page', `!/plugins$/.test(location.hash)`, 15000);
    await sleep(3000);
    const h = await hash();
    const txt = await body();
    await shot('09-mcp');
    ctx.expect(/plugins\/page\/mcp-plugin/.test(h), 'hash ' + h);
    // 兼容模式：页面由控制台运行期直接注入渲染（window.Jarboot + index.js），不再使用 iframe
    ctx.expect(/MCP|模型上下文协议|SERVER PLUGIN/i.test(txt), 'plugin content missing: ' + txt.slice(0, 120));
    const hs = await ctx.hscroll();
    ctx.note(`content length=${txt.length} hscroll=${JSON.stringify(hs)}`);
    ctx.expect(!hs.hscroll, JSON.stringify(hs));
    return `hash=${h} content=${txt.length} chars`;
  });
  await ctx.step('打开 develop-help-plugin（兼容模式）→ 内容渲染', async () => {
    await ctx.goto('/plugins', { settle: 1500, waitSel: '.plug' });
    await ctx.tap(card('develop-help-plugin'), 'develop-help card', { after: 1500 });
    if (await ctx.evaluate(`!!document.querySelector('.sheet__actions .jb-btn')`)) await ctx.tap('.sheet__actions .jb-btn', '打开', { after: 4000 });
    await ctx.waitFor('plugin page', `!/plugins$/.test(location.hash)`, 15000);
    await sleep(3000);
    const h = await hash();
    const txt2 = await body();
    await shot('10-develop-help');
    ctx.expect(/plugins\/page\/develop-help-plugin/.test(h), 'hash ' + h);
    ctx.expect(/插件开发|Jarboot|总览|后端开发/i.test(txt2), 'plugin content missing: ' + txt2.slice(0, 120));
    const hs = await ctx.hscroll();
    ctx.expect(!hs.hscroll, JSON.stringify(hs));
    return `hash=${h} content=${txt2.length} chars`;
  });
  await ctx.step('详情弹层：重命名 mcp-plugin → 列表更新 → 改回', async () => {
    await ctx.goto('/plugins', { settle: 1500, waitSel: '.plug' });
    await ctx.tap(card('mcp-plugin'), 'mcp card', { after: 1200 });
    await ctx.waitFor('detail', `!!document.querySelector('.plug-head__name')`, 8000);
    const old = await ctx.evaluate(`document.querySelector('.plug-head__name')?.innerText.trim()`);
    await ctx.tap('.plug-head__name', 'name → rename', { after: 500 });
    await ctx.waitFor('rename input', `!!document.querySelector('.plug-head__input')`);
    await ctx.fillText('.plug-head__input', 'mcp-e2e', { label: 'rename', enter: true });
    const toast = await ctx.waitToast(5000);
    await shot('11-renamed');
    ctx.expect(/重命名|mcp-e2e/.test(toast || ''), 'toast: ' + toast);
    await ctx.tap('.van-popup .van-popup__close-icon', 'close detail', { after: 800 });
    const names = await ctx.evaluate(`[...document.querySelectorAll('.plug .plug__name')].map(e => e.innerText.trim())`);
    ctx.expect(names.includes('mcp-e2e'), 'list after rename: ' + names.join(','));
    // 改回
    renamedBack = false;
    // 等成功 toast 消失（toast 会遮住卡片，导致点击落在 toast 上打不开详情）
    for (let i = 0; i < 30; i++) { if (!(await ctx.evaluate(`!!document.querySelector('.van-toast') && document.querySelector('.van-toast').getClientRects().length`))) break; await sleep(300); }
    await ctx.tap(card('mcp-e2e'), 'renamed card', { after: 1200 });
    await ctx.waitFor('detail2 visible', `!!document.querySelector('.plug-head__name') && document.querySelector('.plug-head__name').getClientRects().length > 0`, 8000);
    await ctx.waitFor('detail2', `!!document.querySelector('.plug-head__name')`, 8000);
    await ctx.tap('.plug-head__name', 'name → rename', { after: 500 });
    await ctx.waitFor('rename input2', `!!document.querySelector('.plug-head__input')`);
    await ctx.fillText('.plug-head__input', old, { label: 'rename back', enter: true });
    await ctx.waitToast(5000);
    await ctx.tap('.van-popup .van-popup__close-icon', 'close detail', { after: 800 });
    const names2 = await ctx.evaluate(`[...document.querySelectorAll('.plug .plug__name')].map(e => e.innerText.trim())`);
    renamedBack = names2.includes(old) && !names2.includes('mcp-e2e');
    ctx.expect(renamedBack, 'restore failed: ' + names2.join(','));
    return `old=${old} toast="${toast}" restored=${renamedBack}`;
  });
  await ctx.step('详情弹层：停用 mcp-plugin（确认框）→ 打开按钮消失 → 启用恢复', async () => {
    // 等上一个重命名成功的 toast 消失，避免它遮住卡片
    for (let i = 0; i < 30; i++) { if (!(await ctx.evaluate(`!!document.querySelector('.van-toast') && document.querySelector('.van-toast').getClientRects().length`))) break; await sleep(300); }
    await ctx.tap(card('mcp-plugin'), 'mcp card', { after: 1200 });
    await ctx.waitFor('detail3', `!!document.querySelector('.plug-head .van-switch') && document.querySelector('.plug-head .van-switch').getClientRects().length > 0`, 8000);
    await ctx.tap('.plug-head .van-switch', 'switch → disable', { after: 700 });
    const dlg = await ctx.evaluate(`document.querySelector('.van-dialog')?.innerText.replace(/\\s+/g,' ')`);
    ctx.note('disable dialog: ' + dlg);
    await ctx.confirm({ after: 1200 });
    const toast = await ctx.waitToast(5000);
    const off = await ctx.evaluate(`({ sw: document.querySelector('.plug-head .van-switch')?.getAttribute('aria-checked'), hint: document.querySelector('.plug-head__hint')?.innerText || '', open: [...document.querySelectorAll('.sheet__actions .jb-btn')].some(b => b.getClientRects().length && /打开界面/.test(b.innerText)) })`);
    await shot('12-disabled');
    ctx.expect(off.sw === 'false' && /disabledHint|已停用|停用/.test(off.hint) && !off.open, JSON.stringify(off));
    await ctx.tap('.plug-head .van-switch', 'switch → enable', { after: 1200 });
    const toast2 = await ctx.waitToast(5000);
    const on = await ctx.evaluate(`({ sw: document.querySelector('.plug-head .van-switch')?.getAttribute('aria-checked'), open: [...document.querySelectorAll('.sheet__actions .jb-btn')].some(b => b.getClientRects().length && /打开界面/.test(b.innerText)), off: !!document.querySelector('.plug--off') })`);
    ctx.expect(on.sw === 'true' && on.open, JSON.stringify(on));
    const listOff = await ctx.evaluate(`document.querySelectorAll('.plug--off').length`);
    ctx.expect(listOff === 0, 'plug--off cards: ' + listOff);
    return `off toast="${toast}" on toast="${toast2}" listOff=${listOff}`;
  });
  await ctx.step('插件页无横向滚动', async () => (await ctx.hscroll()));
} catch (e) { await ctx.state('exception'); console.log('EXC', e.message); }
if (!renamedBack) ctx.note('WARN: mcp-plugin rename may not have been restored — verify in UI');
await finish(ctx);
