// 共享 CDP 触控测试工具：headless Edge + iPhone 视口 + Input.dispatchTouchEvent 真实触控
// 用法见 tests/e2e/README.md
import { spawn, spawnSync } from 'node:child_process';
import { mkdtempSync, mkdirSync, writeFileSync, rmSync, existsSync, readFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';

export const BASE = process.env.JB_BASE || 'http://localhost:9894';
export const OUT_DIR = process.env.JB_OUT || 'D:/develop/jarboot-packtest/bizmobile/logs/e2e-mobile';
// 9692：避开 93xx 段——其他 agent 的清理脚本会按 'remote-debugging-port=93' 前缀杀 Edge，会误杀本套件的浏览器
export const PORT = Number(process.env.JB_CDP_PORT || 9692);
export const IPHONE_UA = 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1';
export const IPAD_UA = 'Mozilla/5.0 (iPad; CPU OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1';
export const DESKTOP_UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36';
export const EDGE = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
export const USER = { username: 'jarboot', password: 'jarboot' };
export const sleep = ms => new Promise(r => setTimeout(r, ms));

export function killLeakedEdge() {
  const ps = `Get-CimInstance Win32_Process -Filter "Name='msedge.exe'" | Where-Object { $_.CommandLine -match 'remote-debugging-port=${PORT}\\b' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }`;
  try { spawnSync('powershell', ['-NoProfile', '-Command', ps], { stdio: 'ignore' }); } catch { /* */ }
  return sleep(500);
}

/** Node 侧 API（仅用于准备数据 / 校验），登录一次拿 cookie */
export async function apiLogin(password = USER.password) {
  const r = await fetch(`${BASE}/api/jarboot/auth/login`, { method: 'POST', body: new URLSearchParams({ username: USER.username, password }) });
  const cookie = (r.headers.getSetCookie?.() || []).map(c => c.split(';')[0]).join('; ');
  return { status: r.status, cookie, body: await r.text() };
}
export async function api(method, path, { cookie, body, form, raw } = {}) {
  const init = { method, headers: { Cookie: cookie || '' } };
  if (form) init.body = form;
  else if (body !== undefined) { init.headers['Content-Type'] = 'application/json'; init.body = JSON.stringify(body); }
  const r = await fetch(`${BASE}${path}`, init);
  const text = await r.text();
  let json = null; try { json = JSON.parse(text); } catch { /* */ }
  return { status: r.status, json, text: raw ? text : text.slice(0, 600) };
}

export async function launch(opts = {}) {
  const outDir = opts.outDir || OUT_DIR;
  const port = opts.port || PORT;
  const flow = opts.flow || 'flow';
  mkdirSync(outDir, { recursive: true });
  mkdirSync(join(outDir, 'downloads'), { recursive: true });
  if (opts.killLeaked !== false) await killLeakedEdge();
  const profile = mkdtempSync(join(tmpdir(), `jb-e2e-${flow}-`));
  const edge = spawn(EDGE, ['--headless=new', `--remote-debugging-port=${port}`, `--user-data-dir=${profile}`, '--window-size=500,900', '--no-first-run', '--disable-gpu', '--no-default-browser-check', 'about:blank'], { stdio: 'ignore' });
  let targets = null;
  for (let i = 0; i < 80 && !targets; i++) { await sleep(250); for (const h of ['127.0.0.1', '[::1]']) { if (targets) break; try { targets = await (await fetch(`http://${h}:${port}/json`)).json(); } catch { /* */ } } }
  if (!targets) { edge.kill(); throw new Error('CDP not ready'); }
  const page = targets.find(t => t.type === 'page');
  const ws = new WebSocket(page.webSocketDebuggerUrl);
  await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });
  let id = 0;
  const pending = new Map();
  // 浏览器被外部杀掉时，让所有挂起的 CDP 调用立即失败，而不是各等 30s 超时
  ws.onclose = () => { for (const [, p] of pending) p({ error: { code: -1, message: 'browser closed (CDP websocket closed)' } }); pending.clear(); };
  const ctx = { base: BASE, outDir, flow, results: [], errors: [], logs: [], netErrors: [], netAll: [], wsFrames: [], stepNo: 0, ua: opts.ua || IPHONE_UA };
  const nets = new Map();
  ws.onmessage = e => {
    const msg = JSON.parse(e.data);
    if (msg.id && pending.has(msg.id)) { pending.get(msg.id)(msg); pending.delete(msg.id); return; }
    const p = msg.params;
    if (msg.method === 'Runtime.exceptionThrown') ctx.errors.push('EXC ' + (p.exceptionDetails.exception?.description || p.exceptionDetails.text || '').slice(0, 500));
    else if (msg.method === 'Runtime.consoleAPICalled' && ['error', 'warning'].includes(p.type)) ctx.logs.push(`CONSOLE ${p.type} ` + p.args.map(a => a.value ?? a.description ?? '').join(' ').slice(0, 400));
    else if (msg.method === 'Log.entryAdded' && ['error', 'warning'].includes(p.entry.level)) ctx.errors.push(`LOG ${p.entry.level} ${String(p.entry.text).slice(0, 300)} ${p.entry.url || ''}`);
    else if (msg.method === 'Network.requestWillBeSent') nets.set(p.requestId, { url: p.request.url, method: p.request.method, ts: Date.now() });
    else if (msg.method === 'Network.responseReceived' && nets.has(p.requestId)) { nets.get(p.requestId).status = p.response.status; }
    else if (msg.method === 'Network.loadingFinished' && nets.has(p.requestId)) { const n = nets.get(p.requestId); nets.delete(p.requestId); ctx.netAll.push(n); if (n.status >= 400) ctx.netErrors.push(`${n.method} ${n.status} ${n.url}`); }
    else if (msg.method === 'Network.loadingFailed' && nets.has(p.requestId)) { const n = nets.get(p.requestId); nets.delete(p.requestId); ctx.netErrors.push(`FAILED ${n.method} ${n.url} ${p.errorText}`); }
    else if (msg.method === 'Page.javascriptDialogOpening') { ctx.errors.push(`DIALOG ${p.type} ${p.message}`); send('Page.handleJavaScriptDialog', { accept: true }).catch(() => {}); }
    else if (msg.method === 'Network.webSocketFrameReceived' && ctx.wsFrames) { const d = p.response?.payloadData; if (typeof d === 'string') ctx.wsFrames.push(`${new Date().toTimeString().slice(0, 8)} ${d.slice(0, 300)}`); if (ctx.wsFrames.length > 400) ctx.wsFrames.shift(); }
  };
  const send = (method, params = {}) => new Promise((res, rej) => { const i = ++id; pending.set(i, res); ws.send(JSON.stringify({ id: i, method, params })); setTimeout(() => { if (pending.delete(i)) rej(new Error(`CDP timeout ${method}`)); }, 30000); }).then(r => { if (r.error) throw new Error(`CDP ${r.error.message} (${method})`); return r; });
  ctx.send = send;
  ctx.evaluate = async expression => {
    const r = await send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
    if (r.result?.exceptionDetails) throw new Error('eval: ' + (r.result.exceptionDetails.exception?.description || JSON.stringify(r.result.exceptionDetails)).slice(0, 500));
    return r.result?.result?.value;
  };
  ctx.shot = async name => { const r = await send('Page.captureScreenshot', { format: 'png' }); const f = join(outDir, `${flow}-${name}.png`); writeFileSync(f, Buffer.from(r.result.data, 'base64')); return f; };
  ctx.waitFor = async (desc, expr, timeout = 10000) => {
    const end = Date.now() + timeout; let last;
    while (Date.now() < end) { try { last = await ctx.evaluate(expr); } catch (e) { last = 'ERR ' + e.message; } if (last) return last; await sleep(200); }
    throw new Error(`waitFor timeout [${desc}] last=${JSON.stringify(last)} body=${String(await ctx.evaluate('document.body.innerText')).replace(/\s+/g, ' ').slice(0, 300)}`);
  };
  // 纯 CSS 选择器（无括号/document/$）自动包装为 document.querySelector
  const norm = e => (/^[.#]/.test(e) ? `document.querySelector(${JSON.stringify(e)})` : (/[()]|=>|\bdocument\b|\$/.test(e) ? e : `document.querySelector(${JSON.stringify(e)})`));
  ctx.box = async rawExpr => {
    const expr = norm(rawExpr);
    const r = await ctx.evaluate(`(() => { const el = ${expr}; if (!el) return null; el.scrollIntoView({block:'center',inline:'nearest'}); const b = el.getBoundingClientRect(); const x=b.left+b.width/2, y=b.top+b.height/2; const top=document.elementFromPoint(x,y); return {x,y,w:b.width,h:b.height,top:String(top?.className||top?.tagName||''),self:!!el.contains(top),r:{l:b.left,t:b.top,r:b.right,b:b.bottom}}; })()`);
    if (!r) throw new Error('box not found: ' + expr.slice(0, 200));
    return r;
  };
  /** 真实触控点击：hit-test 取中心点 → touchStart/touchEnd */
  ctx.tap = async (expr, label = '', o = {}) => {
    const b = await ctx.box(expr);
    if (!b.w && !b.h) throw new Error(`tap ${label}: zero rect`);
    if (!b.self) ctx.results.push({ warn: `${label}: 命中点被遮挡 top=${b.top}` }) , console.log(`  !! ${label}: 命中点被遮挡 top=${b.top}`);
    await send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: b.x, y: b.y, radiusX: 2, radiusY: 2, force: 1, id: 1 }] });
    await sleep(o.hold ?? 60);
    await send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
    await sleep(o.after ?? 450);
    return b;
  };
  ctx.longPress = async (expr, label = '', ms = 750, o = {}) => {
    const b = await ctx.box(expr);
    if (!b.self) console.log(`  !! ${label}: 命中点被遮挡 top=${b.top}`);
    await send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: b.x, y: b.y, radiusX: 2, radiusY: 2, force: 1, id: 1 }] });
    await sleep(ms);
    // cancel=true：以 touchCancel 结束（不会合成 click），用于绕过"面板在按住期间弹出、松手即被关闭"的旧版缺陷
    await send('Input.dispatchTouchEvent', { type: o.cancel ? 'touchCancel' : 'touchEnd', touchPoints: [] });
    await sleep(o.after ?? 600);
    return b;
  };
  ctx.type = async text => { await send('Input.insertText', { text }); await sleep(150); };
  ctx.pressEnter = async () => {
    await send('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13, nativeVirtualKeyCode: 13, text: '\r' });
    await send('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13, nativeVirtualKeyCode: 13 });
    await sleep(300);
  };
  ctx.fillText = async (expr, text, o = {}) => {
    await ctx.tap(expr, o.label, { after: 250 });
    await ctx.evaluate(`(() => { const el = ${norm(expr)}; const proto = el instanceof HTMLTextAreaElement ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype; Object.getOwnPropertyDescriptor(proto, 'value').set.call(el, ''); el.dispatchEvent(new Event('input', { bubbles: true })); el.focus(); })()`);
    await sleep(100);
    await ctx.type(text);
    if (o.enter) await ctx.pressEnter();
  };
  ctx.setInputFiles = async (selector, files) => {
    const doc = await send('DOM.getDocument', { depth: 1 });
    const q = await send('DOM.querySelector', { nodeId: doc.result.root.nodeId, selector });
    if (!q.result?.nodeId) throw new Error('file input not found ' + selector);
    await send('DOM.setFileInputFiles', { nodeId: q.result.nodeId, files });
    await sleep(600);
  };
  /** 整页加载到某个 hash 路由（带 ?r=N 避免仅 hash 变化不触发路由守卫） */
  ctx.goto = async (hash, o = {}) => {
    ctx.r = (ctx.r || 0) + 1;
    const url = `${BASE}/jarboot/m/?r=${ctx.r}#${hash}`;
    await send('Page.navigate', { url });
    await ctx.waitFor('page ready ' + hash, `document.readyState === 'complete' && (document.querySelector('.van-nav-bar, .login, .jb-page, .van-empty') || document.querySelector('.acm'))`, o.timeout || 15000);
    await sleep(o.settle ?? 1200);
    if (o.waitSel) await ctx.waitFor('waitSel ' + o.waitSel, `!!document.querySelector(${JSON.stringify(o.waitSel)})`, o.timeout || 15000);
    return ctx.evaluate('location.hash');
  };
  ctx.reload = async (settle = 1500) => { await send('Page.reload'); await sleep(settle); return ctx.evaluate('location.hash'); };
  ctx.byText = (sel, text) => `[...document.querySelectorAll(${JSON.stringify(sel)})].find(e => e.getClientRects().length && (e.innerText || e.textContent || '').replace(/\\s+/g, ' ').trim().includes(${JSON.stringify(text)}))`;
  ctx.tapText = (sel, text, label, o) => ctx.tap(ctx.byText(sel, text), label || `${sel}~${text}`, o);
  ctx.leaf = text => `(() => { const all = [...document.querySelectorAll('body *')].filter(e => e.getClientRects().length && !e.children.length && (e.textContent || '').replace(/\\s+/g, ' ').trim() === ${JSON.stringify(text)}); return all[0]; })()`;
  ctx.tapLeaf = (text, label, o) => ctx.tap(ctx.leaf(text), label || `leaf "${text}"`, o);
  ctx.toast = async (wait = 300) => { await sleep(wait); return ctx.evaluate(`[...document.querySelectorAll('.van-toast')].filter(e => e.getClientRects().length).map(e => e.innerText.replace(/\\s+/g,' ')).join(' | ')`); };
  ctx.waitToast = async (timeout = 4000) => { const end = Date.now() + timeout; let t = ''; while (Date.now() < end) { t = await ctx.toast(0); if (t) return t; await sleep(100); } return t; };
  ctx.dialogs = () => ctx.evaluate(`[...document.querySelectorAll('.van-dialog,.van-toast,.van-popup,.van-overlay')].filter(e => e.getClientRects().length).map(e => e.className.split(' ')[0] + ':' + e.innerText.replace(/\\s+/g,' ').slice(0, 160))`);
  ctx.body = () => ctx.evaluate(`document.body.innerText.replace(/\\s+/g, ' ')`);
  ctx.hscroll = () => ctx.evaluate(`({ hscroll: document.scrollingElement.scrollWidth > innerWidth, sw: document.scrollingElement.scrollWidth, iw: innerWidth })`);
  ctx.confirm = async (o = {}) => { await ctx.waitFor('confirm dialog', `!!document.querySelector('.van-dialog__confirm') && document.querySelector('.van-dialog').getClientRects().length`, 8000); await ctx.tap(`document.querySelector('.van-dialog__confirm')`, 'dialog confirm', { after: o.after ?? 900 }); };
  ctx.cancel = async () => { await ctx.tap(`document.querySelector('.van-dialog__cancel')`, 'dialog cancel', { after: 500 }); };
  ctx.sheetItem = (text, o) => ctx.tapText('.van-action-sheet__item', text, `sheet ${text}`, { after: o?.after ?? 700 });
  ctx.state = async tag => {
    const s = await ctx.evaluate(`({ hash: location.hash, text: document.body.innerText.replace(/\\s+/g,' ').slice(0, 500), hscroll: document.scrollingElement.scrollWidth > innerWidth, dialogs: [...document.querySelectorAll('.van-dialog,.van-toast,.van-popup')].filter(e => e.getClientRects().length).map(e => e.innerText.replace(/\\s+/g,' ').slice(0, 120)) })`);
    console.log(`STATE[${tag}] hash=${s.hash} hscroll=${s.hscroll} overlays=${JSON.stringify(s.dialogs.slice(0, 3))}\n  TEXT: ${s.text.slice(0, 300)}`);
    return s;
  };
  ctx.expect = (cond, msg) => { if (!cond) throw new Error(msg); };
  /** 一个步骤：返回字符串/true 记 PASS；抛错或返回 false 记 FAIL 并截图 */
  ctx.step = async (name, fn) => {
    ctx.stepNo++; const no = String(ctx.stepNo).padStart(2, '0');
    console.log(`\n=== ${no} ${name} ===`);
    try {
      const r = await fn();
      if (r === false) { const line = `FAIL ${flow}/${name}`; console.log(line); ctx.results.push({ step: name, ok: false, detail: 'returned false', shot: await ctx.shot(`fail-${no}`) }); return false; }
      const detail = typeof r === 'string' ? r : '';
      const line = `PASS ${flow}/${name}${detail ? ': ' + detail : ''}`; console.log(line); ctx.results.push({ step: name, ok: true, detail });
      return true;
    } catch (e) {
      const line = `FAIL ${flow}/${name}: ${e.message}`; console.log(line);
      let shot; try { shot = await ctx.shot(`fail-${no}`); } catch { /* */ }
      try { const s = await ctx.evaluate(`({ hash: location.hash, text: document.body.innerText.replace(/\\s+/g,' ').slice(0, 400), overlays: [...document.querySelectorAll('.van-dialog,.van-toast,.van-popup')].filter(e => e.getClientRects().length).map(e => e.innerText.replace(/\\s+/g,' ').slice(0, 160)) })`); console.log(`  AT: hash=${s.hash} overlays=${JSON.stringify(s.overlays)}\n  TEXT: ${s.text.slice(0, 300)}`); } catch { /* */ }
      ctx.results.push({ step: name, ok: false, detail: e.message, shot });
      return false;
    }
  };
  ctx.note = s => { console.log('  ' + s); ctx.results.push({ note: s }); };

  await send('Page.enable'); await send('Runtime.enable'); await send('Log.enable'); await send('Network.enable'); await send('DOM.enable');
  const w = opts.width || 390, h = opts.height || 844, dpr = opts.dpr || 3;
  await send('Emulation.setDeviceMetricsOverride', { width: w, height: h, deviceScaleFactor: dpr, mobile: !opts.desktop, screenWidth: w, screenHeight: h });
  await send('Emulation.setUserAgentOverride', { userAgent: ctx.ua, acceptLanguage: 'zh-CN' });
  if (!opts.desktop) await send('Emulation.setTouchEmulationEnabled', { enabled: true, maxTouchPoints: 5 });
  await send('Page.setDownloadBehavior', { behavior: 'allow', downloadPath: join(outDir, 'downloads') }).catch(() => {});

  /** 用 fetch 登录（准备步骤）后整页进入 hash */
  ctx.apiLogin = async () => {
    await send('Page.navigate', { url: `${BASE}/jarboot/m/` });
    await ctx.waitFor('entry loaded', `document.readyState === 'complete' && location.pathname.startsWith('/jarboot/m/')`, 15000).catch(() => {});
    await sleep(500);
    const r = await apiLogin();
    ctx.cookie = r.cookie;
    const st = await ctx.evaluate(`fetch('/api/jarboot/auth/login', { method: 'POST', body: new URLSearchParams({ username: ${JSON.stringify(USER.username)}, password: ${JSON.stringify(USER.password)} }) }).then(r => r.status)`);
    ctx.note(`apiLogin status=${r.status} pageLogin=${st}`);
    return r;
  };
  ctx.api = (method, path, o = {}) => api(method, path, { cookie: ctx.cookie, ...o });
  ctx.close = async () => {
    const summary = { flow, results: ctx.results, errors: ctx.errors, logs: ctx.logs, netErrors: ctx.netErrors, netAll: ctx.netAll.map(n => `${n.method} ${n.status ?? '-'} ${n.url} @${new Date(n.ts).toTimeString().slice(0, 8)}`), wsFrames: ctx.wsFrames.slice(-200) };
    writeFileSync(join(outDir, `${flow}.json`), JSON.stringify(summary, null, 2));
    try { ws.close(); } catch { /* */ }
    edge.kill();
    await sleep(600);
    try { rmSync(profile, { recursive: true, force: true }); } catch { /* */ }
    return summary;
  };
  return ctx;
}

/** 打印流程结尾汇总（错误、网络、PASS/FAIL 计数），返回是否全过 */
export async function finish(ctx, { expectNoConsoleErrors = true } = {}) {
  const expected = /getCurrentUser|favicon/;
  const errs = ctx.errors.filter(e => !expected.test(e));
  const logs = ctx.logs.filter(l => !expected.test(l));
  const net = ctx.netErrors.filter(n => !expected.test(n));
  console.log('\n--- console errors (excluding pre-login 401 getCurrentUser) ---');
  for (const e of errs.slice(0, 30)) console.log('  ' + e);
  for (const l of logs.slice(0, 20)) console.log('  ' + l);
  console.log('--- network >=400 / failed ---');
  for (const n of net.slice(0, 40)) console.log('  ' + n);
  if (expectNoConsoleErrors && errs.length) ctx.results.push({ step: 'no console errors', ok: false, detail: errs.slice(0, 5).join(' || ') });
  else if (expectNoConsoleErrors) ctx.results.push({ step: 'no console errors', ok: true, detail: `${ctx.errors.length} pre-login filtered` });
  const summary = await ctx.close();
  const pass = summary.results.filter(r => r.step && r.ok).length, fail = summary.results.filter(r => r.step && !r.ok).length;
  console.log(`\n#### ${ctx.flow}: PASS=${pass} FAIL=${fail}`);
  return fail === 0;
}
