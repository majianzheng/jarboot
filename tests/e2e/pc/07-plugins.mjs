// 07 Plugins (/plugins): list, ai-chat reply, develop-help / mcp pages, detail rename, disable/enable, non-jar upload.
import { launch, Reporter, assert, sleep, OUT } from './lib.mjs';
import { writeFileSync, mkdirSync } from 'node:fs';

const b = await launch();
const rep = new Reporter('07-plugins', b);
const plugins = async () => { const r = await b.api('GET', '/api/jarboot/plugins'); return { status: r.status, list: r.json?.data || [], text: r.text }; };
const card = (name) => `[...window.__e2e.qa('.jp-card')].find(c => c.textContent.includes(${JSON.stringify(name)}))`;
const cardName = (name) => b.ev(`(${card(name)})?.querySelector('.jp-name')?.textContent.trim() || (${card(name)})?.querySelector('.jp-rename-input')?.value || ''`);
const menuText = () => b.ev(`[...document.querySelectorAll('header a, .menu-side a, .menu-side li, nav a')].map(a => a.textContent.trim()).filter(Boolean).join('|')`);
const openPage = async (name) => {
  await b.ev(`(() => { (${card(name)}).scrollIntoView({ block: 'center' }); return true; })()`);
  await b.clickJs(`(${card(name)}).querySelector('.jp-btn.jp-primary')`, { wait: 2500 });
  await sleep(2500);
  return b.hash();
};
const NOT_CONFIGURED = /未配置|请先配置|请配置|API ?Key|api[-_ ]?key|provider|模型.*未|not configured|no provider|缺少.*配置|前往设置/i;

try {
  await b.login();
  // make sure the four shipped plugins are enabled (a previous failed run may have left one disabled)
  for (const p of (await plugins()).list) if (!p.enabled) await b.api('POST', '/api/jarboot/plugins/enable', { type: p.type, filename: p.fileName, enabled: true });
  await b.go('#/plugins', 5000);
  await b.waitFor(`window.__e2e.q('.jp-card')`, 15000);
  b.clearErrors();

  await rep.check('plugin list shows the 4 shipped plugins', async () => {
    const api = await plugins();
    const names = api.list.map((p) => p.name);
    const cards = await b.ev(`window.__e2e.qa('.jp-card').length`);
    assert(api.status === 200 && names.length === 4 && cards === 4, `api=${api.status} names=${JSON.stringify(names)} cards=${cards} ${api.text.slice(0, 120)}`);
    return `api=${JSON.stringify(names)} cards=${cards} menu=${await menuText()} shot=${await rep.shot('01-list')}`;
  });

  await rep.check('ai-chat-plugin page opens and answers "现在几点了"', async () => {
    const hash = await openPage('ai-chat-plugin');
    await b.waitFor(`window.__e2e.q('textarea')`, 15000);
    const before = new Set(await b.toasts());
    await b.click('textarea', undefined, { wait: 300 });
    await b.type('现在几点了');
    await b.key('Enter', 0, { wait: 1000 });
    let txt = '', prev = '', stable = 0;
    const t0 = Date.now();
    while (Date.now() - t0 < 90000) {
      txt = await b.ev(`(document.querySelector('.messages-wrap')?.innerText || '').replace(/\\s+/g, ' ').trim()`);
      const toasts = (await b.toasts()).filter((t) => !before.has(t));
      const answer = txt.slice(txt.indexOf('现在几点了') + '现在几点了'.length).trim();
      if (toasts.length && /请先在|错误|失败/.test(toasts.join(' '))) break;
      if (answer.length > 3 && !/正在|思考中|输入中|生成中/.test(txt)) {
        stable = txt === prev ? stable + 1 : 0;
        if (stable >= 2) break;
      }
      prev = txt;
      await sleep(1000);
    }
    const toasts = (await b.toasts()).filter((t) => !before.has(t));
    const reply = txt.slice(txt.indexOf('现在几点了') + '现在几点了'.length).trim().slice(0, 300);
    const shot = await rep.shot('02-ai-reply');
    if (toasts.some((t) => /请先在「AI 设置」里选择模型/.test(t))) {
      await rep.record('SKIP', 'ai-chat reply (环境限制)', `no model/provider configured on this fresh package: toast="${toasts.join(' | ')}" messages="${txt.slice(0, 200)}" shot=${shot}`);
      return `环境限制: ${toasts.join(' | ')}`;
    }
    assert(/\d{1,2}[:：]\d{2}|\d{1,2}\s*点|上午|下午|凌晨|晚上|中午/.test(reply), `no real answer within 90s: messages="${txt.slice(0, 300)}" toasts=${JSON.stringify(toasts)}`);
    return `hash=${hash} reply="${reply}" elapsed=${Date.now() - t0}ms toasts=${JSON.stringify(toasts)} shot=${shot}`;
  });

  await rep.check('develop-help-plugin page renders content', async () => {
    await b.go('#/plugins', 4000);
    await b.waitFor(`window.__e2e.q('.jp-card')`, 15000);
    const hash = await openPage('develop-help-plugin');
    await sleep(2500);
    const txt = await b.ev(`(document.querySelector('.el-main, main, .page-container, #app')?.innerText || '').replace(/\\s+/g, ' ')`);
    assert(/develop|插件|文档|开发|API/.test(txt) && txt.length > 300, `page nearly empty: "${txt.slice(0, 200)}"`);
    return `hash=${hash} text="${txt.slice(0, 200)}" shot=${await rep.shot('03-develop-help')}`;
  });

  await rep.check('mcp-plugin page renders content', async () => {
    await b.go('#/plugins', 4000);
    await b.waitFor(`window.__e2e.q('.jp-card')`, 15000);
    const hash = await openPage('mcp-plugin');
    await sleep(2500);
    const txt = await b.ev(`(document.querySelector('.el-main, main, .page-container, #app')?.innerText || '').replace(/\\s+/g, ' ')`);
    assert(/mcp|MCP|工具|tool|服务/.test(txt) && txt.length > 100, `page nearly empty: "${txt.slice(0, 200)}"`);
    return `hash=${hash} text="${txt.slice(0, 200)}" shot=${await rep.shot('04-mcp')}`;
  });

  await rep.check('detail drawer: rename display name (and revert)', async () => {
    await b.go('#/plugins', 4000);
    await b.waitFor(`window.__e2e.q('.jp-card')`, 15000);
    const orig = (await plugins()).list.find((p) => p.name === 'ai-chat-plugin')?.showName;
    await b.clickJs(card('ai-chat-plugin'), { wait: 800 });
    await b.waitFor(`window.__e2e.q('.jp-drawer.jp-on')`, 5000);
    await sleep(900); // drawer slide-in: a click during the transition lands on the mask and closes it
    const drawerText = await b.ev(`window.__e2e.q('.jp-drawer.jp-on').innerText.replace(/\\s+/g, ' ').slice(0, 160)`);
    await b.clickJs(`window.__e2e.q('.jp-drawer.jp-on .jp-icon-act[title="重命名"]')`, { wait: 600 });
    await b.waitFor(`!!window.__e2e.q('.jp-drawer .jp-rename-input')`, 5000);
    await b.setValue(`window.__e2e.q('.jp-drawer .jp-rename-input')`, 'E2E Chat Plugin');
    await b.key('Enter', 0, { wait: 1500 });
    const after = (await plugins()).list.find((p) => p.name === 'ai-chat-plugin')?.showName;
    const shown = await cardName('E2E Chat Plugin');
    await b.key('Escape'); await sleep(400);
    assert(after === 'E2E Chat Plugin', `rename not persisted: api showName=${after} toasts=${JSON.stringify(await b.toasts())}`);
    const shot = await rep.shot('05-renamed');
    // revert (inline rename on the card)
    await b.clickJs(`(${card('E2E Chat Plugin')}).querySelector('.jp-icon-act[title="重命名"]')`, { wait: 600 });
    await b.waitFor(`!!window.__e2e.q('.jp-rename-input')`, 5000);
    await b.setValue(`window.__e2e.q('.jp-rename-input')`, orig);
    await b.key('Enter', 0, { wait: 1500 });
    const reverted = (await plugins()).list.find((p) => p.name === 'ai-chat-plugin')?.showName;
    assert(reverted === orig, `revert failed: ${reverted}`);
    return `drawer="${drawerText}" renamed ${orig} -> ${after} (card shows "${shown}") -> reverted to ${reverted}; toasts=${JSON.stringify(await b.toasts())} shot=${shot}`;
  });

  await rep.check('disable -> confirm -> menu/route removed + 已禁用; re-enable restores', async () => {
    await b.go('#/plugins', 4000);
    await b.waitFor(`window.__e2e.q('.jp-card')`, 15000);
    const menuBefore = await menuText();
    await b.clickJs(`(${card('ai-chat-plugin')}).querySelector('.jp-switch')`, { wait: 800 });
    await b.waitFor(`window.__e2e.q('.el-message-box')`, 5000);
    const confirmText = await b.ev(`window.__e2e.q('.el-message-box__message')?.innerText`);
    await b.click('.el-message-box__btns .el-button--primary', undefined, { wait: 1500 });
    let api = (await plugins()).list.find((p) => p.name === 'ai-chat-plugin');
    const t0 = Date.now();
    while (api?.enabled !== false && Date.now() - t0 < 10000) { await sleep(500); api = (await plugins()).list.find((p) => p.name === 'ai-chat-plugin'); }
    await b.reload(3500);
    await b.waitFor(`window.__e2e.q('.jp-card')`, 15000);
    const menuAfter = await menuText();
    const cardText = await b.ev(`(${card('ai-chat-plugin')})?.innerText.replace(/\\s+/g, ' ').slice(0, 160)`);
    const openDisabled = await b.ev(`(${card('ai-chat-plugin')})?.querySelector('.jp-btn.jp-sm')?.disabled`);
    const aiMenuGone = !/AI/.test(menuAfter.replace(/jarboot/g, ''));
    const shot = await rep.shot('06-disabled');
    assert(api?.enabled === false && /已禁用/.test(cardText), `disable failed: api.enabled=${api?.enabled} card="${cardText}"`);
    assert(aiMenuGone, `menu still shows AI after disable: "${menuAfter}"`);
    assert(openDisabled === true, `open button not disabled: ${openDisabled}`);
    await b.clickJs(`(${card('ai-chat-plugin')}).querySelector('.jp-switch')`, { wait: 800 });
    if (await b.ev(`!!window.__e2e.q('.el-message-box')`)) await b.click('.el-message-box__btns .el-button--primary', undefined, { wait: 1500 });
    await sleep(1500);
    api = (await plugins()).list.find((p) => p.name === 'ai-chat-plugin');
    await b.reload(3500);
    await b.waitFor(`window.__e2e.q('.jp-card')`, 15000);
    const menuFinal = await menuText();
    assert(api?.enabled === true && /AI/.test(menuFinal), `re-enable failed: api.enabled=${api?.enabled} menu="${menuFinal}"`);
    return `confirm="${confirmText?.slice(0, 80)}" menu before="${menuBefore.slice(0, 80)}" after="${menuAfter.slice(0, 80)}" card="${cardText}" openDisabled=${openDisabled} -> re-enabled, menu="${menuFinal.slice(0, 80)}" shot=${shot}`;
  });

  await rep.check('upload of a non-.jar is rejected', async () => {
    await b.clickJs(`[...document.querySelectorAll('.jp-btn')].find(x => /上传插件/.test(x.textContent))`, { wait: 600 });
    await b.waitFor(`!!document.querySelector('input[type=file][accept=".jar"]')`, 5000);
    mkdirSync(`${OUT}/tmp`, { recursive: true });
    const f = `${OUT}/tmp/not-a-plugin.txt`;
    writeFileSync(f, 'this is not a jar');
    b.requests.length = 0;
    await b.setFiles('input[type=file][accept=".jar"]', [f]);
    await sleep(1500);
    const toasts = await b.toasts();
    const uploads = b.requests.filter((r) => /upload/i.test(r.url));
    assert(toasts.some((t) => /只支持 \.jar/.test(t)), `no rejection toast: ${JSON.stringify(toasts)}`);
    assert(!b.requests.some((r) => /upload/i.test(r.url) && r.status === 200), `upload request sent: ${JSON.stringify(b.requests.map((r) => r.url.slice(-40)))}`);
    return `toasts=${JSON.stringify(toasts)} uploadRequests=${uploads.length} shot=${await rep.shot('07-non-jar')}`;
  });

  await rep.check('console errors during plugins flow', async () => {
    const e = b.errors();
    const bad = [...new Map([...e.exceptions, ...e.console, ...e.net].map((x) => [String(x).slice(0, 160), x])).values()];
    assert(bad.length === 0, bad.join(' || '));
    return 'none';
  });
} finally {
  for (const p of (await plugins().catch(() => ({ list: [] }))).list) if (!p.enabled) await b.api('POST', '/api/jarboot/plugins/enable', { type: p.type, filename: p.fileName, enabled: true }).catch(() => {});
  const r = rep.finish();
  await b.close();
  process.exitCode = r.fail ? 1 : 0;
}
