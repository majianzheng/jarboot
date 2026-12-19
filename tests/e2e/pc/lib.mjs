// Shared CDP helper for the PC web-console regression suite (headless Edge).
// Usage: import { launch, Reporter, sleep, BASE, OUT } from './lib.mjs'
import { spawn, spawnSync } from 'node:child_process';
import { mkdirSync, writeFileSync, appendFileSync, rmSync } from 'node:fs';
import { existsSync, readdirSync } from 'node:fs';
import { join } from 'node:path';

export const BASE = (process.env.BASE || 'http://localhost:9895').replace(/\/$/, '');
export const OUT = process.env.OUT || 'D:/develop/jarboot-packtest/bizpc/logs/e2e-pc';
export const PORT = Number(process.env.CDP_PORT || 9391);
export const USER = process.env.E2E_USER || 'jarboot';
export const PASS = process.env.E2E_PASS || 'jarboot';
/** Browser binary: E2E_BROWSER=edge|chrome (default edge) or an explicit path via BROWSER_PATH */
const BROWSERS = {
  edge: 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
  chrome: 'C:/Program Files/Google/Chrome/Application/chrome.exe',
};
export const EDGE = process.env.BROWSER_PATH || BROWSERS[(process.env.E2E_BROWSER || 'edge').toLowerCase()] || BROWSERS.edge;
export const WIDTH = Number(process.env.WIDTH || 1440);
export const HEIGHT = Number(process.env.HEIGHT || 900);
export const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

export function killLeakedEdge() {
  const ps = `Get-CimInstance Win32_Process | Where-Object { ($_.Name -eq 'msedge.exe' -or $_.Name -eq 'chrome.exe') -and $_.CommandLine -match 'remote-debugging-port=93' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }`;
  try {
    spawnSync('powershell', ['-NoProfile', '-Command', ps], { stdio: 'ignore', timeout: 20000 });
  } catch {
    /* ignore */
  }
}

const PAGE_HELPERS = `
window.__e2e = {
  vis(el) { if (!el) return false; const r = el.getBoundingClientRect(); const cs = getComputedStyle(el); if (!(r.width > 0 && r.height > 0 && cs.visibility !== 'hidden' && cs.display !== 'none')) return false; for (let e = el; e && e.nodeType === 1; e = e.parentElement) { if (Number(getComputedStyle(e).opacity) < 0.1) return false; } return true; },
  q(sel, text, index) {
    let els = [...document.querySelectorAll(sel)].filter((e) => this.vis(e));
    if (text) els = els.filter((e) => (e.innerText || e.textContent || '').replace(/\\s+/g, ' ').includes(text));
    if (index === undefined || index === null) index = 0;
    return els[index] || null;
  },
  qa(sel, text) {
    let els = [...document.querySelectorAll(sel)].filter((e) => this.vis(e));
    if (text) els = els.filter((e) => (e.innerText || e.textContent || '').replace(/\\s+/g, ' ').includes(text));
    return els;
  },
  rect(sel, text, index) {
    const el = typeof sel === 'string' ? this.q(sel, text, index) : sel;
    if (!el) return null;
    el.scrollIntoView({ block: 'center', inline: 'center' });
    const r = el.getBoundingClientRect();
    return { x: r.x + r.width / 2, y: r.y + r.height / 2, w: r.width, h: r.height };
  },
  /** find form item by its label text (any of candidates), return its input/textarea */
  inputByLabel(labels) {
    if (typeof labels === 'string') labels = [labels];
    const items = [...document.querySelectorAll('.el-form-item')];
    for (const it of items) {
      const lb = (it.querySelector('.el-form-item__label')?.textContent || '').replace(/[:：\\s]/g, '');
      if (labels.some((l) => lb === l.replace(/[:：\\s]/g, ''))) {
        const inp = it.querySelector('input:not([type=file]), textarea, .el-select, .el-date-editor, .el-input-number');
        if (inp) return inp;
      }
    }
    return null;
  },
  text() { return document.body.innerText.replace(/[ \\t]+/g, ' '); },
  toasts() { return [...document.querySelectorAll('.el-message, .el-notification, .el-message-box__message, .el-message-box__title')].filter((e) => this.vis(e)).map((e) => e.innerText.trim()); },
  dialogs() { return [...document.querySelectorAll('.el-dialog, .el-drawer, .el-message-box, .jp-drawer, .jp-dialog')].filter((e) => this.vis(e)).map((e) => (e.innerText || '').replace(/\\s+/g, ' ').trim().slice(0, 400)); },
  xterm() { return [...document.querySelectorAll('.xterm')].filter((e) => this.vis(e)).map((e) => e.querySelector('.xterm-rows')?.innerText || ''); },
};
`;

export async function launch(opts = {}) {
  killLeakedEdge();
  const profile = opts.profile || `D:/develop/jarboot-packtest/bizpc/logs/e2e-pc/profile-${PORT}-${Date.now()}`;
  mkdirSync(profile, { recursive: true });
  const proc = spawn(EDGE, ['--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${profile}`, `--window-size=${WIDTH},${HEIGHT}`, '--no-first-run', '--disable-gpu', '--lang=zh-CN', '--disable-smartscreen', '--disable-features=msSmartScreenProtection,DownloadBubble,SmartScreenForDownloads', ...(opts.args || []), 'about:blank'], { stdio: 'ignore' });
  let tabs;
  for (let i = 0; i < 40; i++) {
    try {
      tabs = await (await fetch(`http://127.0.0.1:${PORT}/json`)).json();
      break;
    } catch {
      await sleep(300);
    }
  }
  if (!tabs) throw new Error('Edge did not start on port ' + PORT);
  const tab = tabs.find((t) => t.type === 'page') || tabs[0];
  const ws = new WebSocket(tab.webSocketDebuggerUrl);
  await new Promise((r) => (ws.onopen = r));
  let id = 0;
  const pend = {};
  const b = {
    proc, ws, profile, base: opts.base || BASE,
    consoleErrors: [], exceptions: [], netErrors: [], extraHeaders: [], requests: [], dialogsOpened: [], closed: null, pending: {}, wsIn: [], wsOut: [], downloads: [],
  };
  ws.onclose = (e) => {
    b.closed = `CDP socket closed code=${e.code} reason=${e.reason} pending=${JSON.stringify(Object.keys(b.pending))}`;
    console.error('ERROR ' + b.closed);
    for (const k of Object.keys(pend)) { pend[k]({ error: { message: b.closed } }); delete pend[k]; }
  };
  ws.onmessage = (e) => {
    const m = JSON.parse(e.data);
    if (m.id && pend[m.id]) { delete b.pending[m.id]; pend[m.id](m); delete pend[m.id]; }
    const p = m.params;
    switch (m.method) {
      case 'Page.javascriptDialogOpening':
        b.dialogsOpened.push(`${p.type}: ${p.message} ${p.url || ''}`);
        b.send('Page.handleJavaScriptDialog', { accept: true }).catch(() => {});
        break;
      case 'Inspector.targetCrashed':
        b.closed = 'page crashed';
        break;
      case 'Browser.downloadWillBegin':
        b.downloads.push({ id: p.guid, url: p.url, suggestedFilename: p.suggestedFilename });
        break;
      case 'Browser.downloadProgress':
        if (p.state === 'completed') b.downloads.find((d) => d.id === p.guid)?.state !== 'completed' && Object.assign(b.downloads.find((d) => d.id === p.guid) || {}, { state: 'completed', received: p.receivedBytes });
        if (p.state === 'canceled') Object.assign(b.downloads.find((d) => d.id === p.guid) || {}, { state: 'canceled' });
        break;
      case 'Network.webSocketFrameReceived':
        b.wsIn.push(String(p.response?.payloadData || '').slice(0, 2000));
        if (b.wsIn.length > 3000) b.wsIn.splice(0, 1000);
        break;
      case 'Network.webSocketFrameSent':
        b.wsOut.push(String(p.response?.payloadData || '').slice(0, 2000));
        if (b.wsOut.length > 1000) b.wsOut.splice(0, 300);
        break;
      case 'Runtime.exceptionThrown':
        b.exceptions.push((p.exceptionDetails.exception?.description || p.exceptionDetails.text || '').slice(0, 400));
        break;
      case 'Runtime.consoleAPICalled':
        if (p.type === 'error' || p.type === 'warning') {
          b.consoleErrors.push(p.type + ': ' + p.args.map((a) => {
            if (a.value !== undefined) return typeof a.value === 'string' ? a.value : JSON.stringify(a.value);
            if (a.preview?.properties) return a.description + ' ' + JSON.stringify(Object.fromEntries(a.preview.properties.map((x) => [x.name, x.value])));
            if (a.description) return a.description;
            return a.type;
          }).join(' ').replace(/\s+/g, ' ').slice(0, 600) + (p.stackTrace?.callFrames?.[0] ? ` @${p.stackTrace.callFrames[0].url.split('/').pop()}:${p.stackTrace.callFrames[0].lineNumber}` : ''));
        }
        break;
      case 'Log.entryAdded':
        if (p.entry.level === 'error') b.netErrors.push('log: ' + p.entry.text + ' ' + (p.entry.url || ''));
        break;
      case 'Network.responseReceived':
        if (p.response.status >= 400) b.netErrors.push(`${p.response.status} ${p.response.url}`);
        b.requests.push({ url: p.response.url, status: p.response.status, method: p.type });
        break;
      case 'Network.loadingFailed':
        b.netErrors.push(`failed ${p.requestId} ${p.errorText}`);
        break;
      case 'Network.responseReceivedExtraInfo':
        if (p.headers['set-cookie'] || p.headers['Set-Cookie']) b.extraHeaders.push({ url: '', setCookie: p.headers['set-cookie'] || p.headers['Set-Cookie'], status: p.statusCode });
        break;
      case 'Page.fileChooserOpened':
        if (b.fileChooser) {
          const { backendNodeId, mode } = p;
          const files = Array.isArray(b.fileChooser) ? b.fileChooser : [b.fileChooser];
          b.fileChooser = null;
          b.send('DOM.setFileInputFiles', { backendNodeId, files }).then(() => (b.fileChooserDone = files));
        }
        break;
      default:
    }
  };
  b.send = (method, params = {}) => new Promise((r, j) => {
    const i = ++id;
    b.pending[i] = method;
    const timer = setTimeout(() => { delete pend[i]; delete b.pending[i]; j(new Error(`CDP ${method} timed out after 30s${b.closed ? ' (' + b.closed + ')' : ''}`)); }, 30000);
    pend[i] = (m) => { clearTimeout(timer); delete b.pending[i]; if (m.error) j(new Error(`CDP ${method} error: ${JSON.stringify(m.error)}`)); else r(m); };
    ws.send(JSON.stringify({ id: i, method, params }));
  });
  b.ev = async (expr) => {
    const r = await b.send('Runtime.evaluate', { expression: expr, awaitPromise: true, returnByValue: true });
    if (r.error) throw new Error('CDP eval error: ' + JSON.stringify(r.error));
    if (r.result?.exceptionDetails) throw new Error('page exception: ' + (r.result.exceptionDetails.exception?.description || r.result.exceptionDetails.text));
    return r.result?.result?.value;
  };
  await b.send('Runtime.enable');
  await b.send('Page.enable');
  await b.send('Network.enable');
  await b.send('Log.enable');
  await b.send('Emulation.setDeviceMetricsOverride', { width: WIDTH, height: HEIGHT, screenWidth: WIDTH, screenHeight: HEIGHT, deviceScaleFactor: 1, mobile: false });
  await b.send('Page.addScriptToEvaluateOnNewDocument', { source: PAGE_HELPERS });
  await b.send('Page.setInterceptFileChooserDialog', { enabled: true });
  b.downloadDir = `${OUT}/downloads`;
  mkdirSync(b.downloadDir, { recursive: true });
  await b.send('Browser.setDownloadBehavior', { behavior: 'allow', downloadPath: b.downloadDir, eventsEnabled: true }).catch(() => b.send('Page.setDownloadBehavior', { behavior: 'allow', downloadPath: b.downloadDir }).catch(() => {}));
  /** next file chooser opened by the page (input.click()) receives these files */
  b.interceptFileChooser = (files) => { b.fileChooser = files; b.fileChooserDone = null; };
  b.waitFileChooser = async (timeout = 8000) => { await b.waitFor('true', 10); const s = Date.now(); while (Date.now() - s < timeout) { if (b.fileChooserDone) return b.fileChooserDone; await sleep(200); } throw new Error('no file chooser opened within ' + timeout + 'ms'); };
  // first navigation so that the helpers + a same-origin fetch context exist
  b.url = () => b.ev('location.href');
  b.go = async (route, wait = 2500) => {
    const target = route.startsWith('http') ? route : `${b.base}/jarboot/index.html${route}`;
    await b.send('Page.navigate', { url: target });
    await sleep(wait);
    await b.waitFor('document.readyState === "complete"', 15000).catch(() => {});
    await sleep(300);
  };
  b.reload = async (wait = 2500) => { await b.send('Page.reload'); await sleep(wait); };
  b.hash = () => b.ev('location.hash');
  b.waitFor = async (expr, timeout = 10000, interval = 250) => {
    const start = Date.now();
    let last;
    while (Date.now() - start < timeout) {
      try { last = await b.ev(expr); } catch (e) { last = 'ERR ' + e.message; }
      if (last) return last;
      await sleep(interval);
    }
    throw new Error(`waitFor timeout ${timeout}ms: ${expr.slice(0, 200)} (last=${JSON.stringify(last)})`);
  };
  b.waitText = async (sel, text, timeout = 10000) => b.waitFor(`(() => { const e = window.__e2e.q(${JSON.stringify(sel)}, ${JSON.stringify(text)}); return !!e; })()`, timeout);
  /** CodeMirror editor helpers: support both CM6 (.cm-content) and the legacy CM5 (.CodeMirror) used by older bundles */
  const CM_CONTENT = (s) => `(${s}.querySelector('.cm-content') || ${s}.querySelector('.CodeMirror-code'))`;
  const CM_CLICK = (s) => `(${s}.querySelector('.cm-content') || ${s}.querySelector('.CodeMirror-lines'))`;
  /** is a CodeMirror editor mounted inside the given CSS scope? */
  b.hasCm = (scopeSel) => b.waitFor(`(() => { const s = window.__e2e.q(${JSON.stringify(scopeSel)}); return !!s && !!${CM_CONTENT('s')}; })()`, 8000);
  /** type at the end of the CodeMirror editor inside the given CSS scope (document.body when omitted) */
  b.cmType = async (scopeSel, value) => {
    await b.clickJs(`(() => { const s = window.__e2e.q(${JSON.stringify(scopeSel)}) || document.body; return ${CM_CLICK('s')}; })()`, { wait: 300 });
    await b.key('End', 3); // Ctrl+End
    await b.type(value);
  };
  /** visible text of the CodeMirror editor inside the given CSS scope */
  b.cmText = (scopeSel) => b.ev(`(() => { const s = window.__e2e.q(${JSON.stringify(scopeSel)}); const c = s ? ${CM_CONTENT('s')} : null; return c ? c.innerText : ''; })()`);
  b.text = (n = 2000) => b.ev(`window.__e2e.text().slice(0, ${n})`);
  b.toasts = () => b.ev('window.__e2e.toasts()');
  b.dialogs = () => b.ev('window.__e2e.dialogs()');
  b.xterm = () => b.ev('window.__e2e.xterm()');
  b.shot = async (name) => {
    mkdirSync(OUT, { recursive: true });
    const s = (await b.send('Page.captureScreenshot', { format: 'png' })).result;
    const file = `${OUT}/${name}.png`;
    writeFileSync(file, Buffer.from(s.data, 'base64'));
    return file;
  };
  b.pageState = () => b.ev(`JSON.stringify({ hash: location.hash, title: document.title, dialogs: window.__e2e.dialogs(), toasts: window.__e2e.toasts(), text: window.__e2e.text().slice(0, 300) })`);
  // --- real input ---
  b.clickAt = async (x, y, opts2 = {}) => {
    await b.send('Input.dispatchMouseEvent', { type: 'mouseMoved', x, y });
    await b.send('Input.dispatchMouseEvent', { type: 'mousePressed', x, y, button: 'left', clickCount: opts2.clickCount || 1 });
    await b.send('Input.dispatchMouseEvent', { type: 'mouseReleased', x, y, button: 'left', clickCount: opts2.clickCount || 1 });
  };
  /** real mouse click on selector (optionally filtered by text / index) */
  b.click = async (sel, text, opts2 = {}) => {
    const r = await b.ev(`window.__e2e.rect(${JSON.stringify(sel)}, ${text === undefined ? 'undefined' : JSON.stringify(text)}, ${opts2.index === undefined ? 'undefined' : opts2.index})`);
    if (!r) throw new Error(`click: element not found ${sel} ${text ?? ''}`);
    await b.clickAt(r.x, r.y, opts2);
    await sleep(opts2.wait ?? 300);
    return r;
  };
  /** focus an element (by selector or the result of __e2e.inputByLabel) and type text via CDP (replaces current value when clear=true) */
  /** real mouse click on an element addressed by a JS expression (e.g. `window.__e2e.qa(x)[2].querySelector('.edit-tool')`) */
  b.clickJs = async (jsEl, opts2 = {}) => {
    const r = await b.ev(`window.__e2e.rect(${jsEl})`);
    if (!r) throw new Error(`clickJs: element not found ${jsEl}`);
    await b.clickAt(r.x, r.y, opts2);
    await sleep(opts2.wait ?? 300);
    return r;
  };
  b.focus = async (jsEl) => {
    const r = await b.ev(`window.__e2e.rect(${jsEl})`);
    if (!r) throw new Error(`focus: element not found ${jsEl}`);
    await b.clickAt(r.x, r.y);
    await sleep(120);
    return r;
  };
  b.setValue = async (jsEl, value, clear = true) => {
    const r = await b.focus(jsEl);
    if (clear) {
      await b.ev(`(() => { const el = ${jsEl}; el.focus(); if (el.select) el.select(); return true; })()`);
      await b.send('Input.insertText', { text: ' ' }); // replace selection
      await b.key('Backspace');
    }
    await b.send('Input.insertText', { text: String(value) });
    await sleep(150);
    return r;
  };
  b.type = async (text) => { await b.send('Input.insertText', { text }); await sleep(100); };
  const KEYS = { Enter: [13, 'Enter', '\r'], Tab: [9, 'Tab', undefined], Escape: [27, 'Escape', undefined], Backspace: [8, 'Backspace', undefined], Delete: [46, 'Delete', undefined], ArrowDown: [40, 'ArrowDown'], ArrowUp: [38, 'ArrowUp'], ArrowLeft: [37, 'ArrowLeft'], ArrowRight: [39, 'ArrowRight'], Space: [32, 'Space', ' '], a: [65, 'KeyA', 'a'], c: [67, 'KeyC', 'c'] };
  b.key = async (key, modifiers = 0, opts2 = {}) => {
    const [vk, code, text] = KEYS[key] || [key.toUpperCase().charCodeAt(0), /^[a-zA-Z]$/.test(key) ? 'Key' + key.toUpperCase() : key, key];
    const base = { key, code, windowsVirtualKeyCode: vk, nativeVirtualKeyCode: vk, modifiers };
    await b.send('Input.dispatchKeyEvent', { ...base, type: text && !modifiers ? 'keyDown' : 'rawKeyDown', ...(text && !modifiers ? { text } : {}) });
    if (opts2.hold) await sleep(opts2.hold);
    await b.send('Input.dispatchKeyEvent', { ...base, type: 'keyUp' });
    await sleep(opts2.wait ?? 120);
  };
  b.ctrlA = async () => { await b.key('a', 2); };
  b.ctrlEnter = async () => { await b.key('Enter', 2); };
  b.setFiles = async (sel, files) => {
    const { root } = (await b.send('DOM.getDocument', { depth: 1 })).result;
    const { nodeId } = (await b.send('DOM.querySelector', { nodeId: root.nodeId, selector: sel })).result;
    await b.send('DOM.setFileInputFiles', { nodeId, files });
    await sleep(500);
  };
  /** element-plus select: open the dropdown at jsEl and pick the visible option containing text */
  b.selectOption = async (jsEl, text, opts2 = {}) => {
    await b.focus(jsEl);
    await sleep(400);
    const ok = await b.waitFor(`window.__e2e.q('.el-select-dropdown__item', ${JSON.stringify(text)})`, 5000);
    if (!ok) throw new Error('select option not found: ' + text);
    await b.click('.el-select-dropdown__item', text, { wait: 400 });
    if (opts2.close !== false) { await b.key('Escape'); await sleep(200); }
  };
  /** message box prompt/confirm helpers */
  b.mbInput = () => b.ev(`window.__e2e.q('.el-message-box__input input')?.value`);
  /** same-origin (cookie) GET from the page context, returns a Buffer — used when the headless browser cancels file downloads */
  b.fetchBinary = async (path) => {
    const b64 = await b.ev(`fetch(${JSON.stringify(path)}, { credentials: 'same-origin' }).then(async (r) => JSON.stringify({ status: r.status, ct: r.headers.get('content-type'), cd: r.headers.get('content-disposition'), b64: btoa(String.fromCharCode(...new Uint8Array(await r.arrayBuffer()))) }))`);
    const j = JSON.parse(b64);
    return { status: j.status, contentType: j.ct, contentDisposition: j.cd, buf: Buffer.from(j.b64, 'base64') };
  };
  b.api = async (method, path, body, opts2 = {}) => {
    const url = path.startsWith('http') ? path : `${b.base}${path}`;
    let bodyJs = 'undefined';
    let headers = '{}';
    if (body !== undefined && body !== null) {
      if (typeof body === 'string') bodyJs = JSON.stringify(body);
      else if (body.__form) { bodyJs = `new URLSearchParams(${JSON.stringify(Object.entries(body.__form))})`; }
      else if (body.__fd) {
        const parts = Object.entries(body.__fd).map(([k, v]) => `fd.append(${JSON.stringify(k)}, ${JSON.stringify(String(v))})`).join(';');
        bodyJs = `(() => { const fd = new FormData(); ${parts} return fd; })()`;
      } else { bodyJs = JSON.stringify(JSON.stringify(body)); headers = `{'Content-Type':'application/json'}`; }
    }
    const js = `(async () => { try { const r = await fetch(${JSON.stringify(url)}, { method: ${JSON.stringify(method)}, headers: ${headers}, body: ${bodyJs}, credentials: 'include' }); const t = await r.text(); return { status: r.status, text: t.slice(0, 4000) }; } catch (e) { return { status: -1, text: String(e) }; } })()`;
    const res = await b.ev(js);
    let json;
    try { json = JSON.parse(res.text); } catch { /* not json */ }
    return { ...res, json };
  };
  b.login = async (username = USER, password = PASS) => {
    b.extraHeaders.length = 0;
    const res = await b.api('POST', '/api/jarboot/auth/login', { __form: { username, password } });
    const sc = b.extraHeaders.map((h) => h.setCookie).flat().join(' | ');
    return { ...res, setCookie: sc };
  };
  b.errors = () => ({ exceptions: [...b.exceptions], console: [...b.consoleErrors], net: [...b.netErrors] });
  b.clearErrors = () => { b.exceptions.length = 0; b.consoleErrors.length = 0; b.netErrors.length = 0; b.requests.length = 0; b.wsIn.length = 0; b.wsOut.length = 0; };
  b.close = async () => {
    try { ws.close(); } catch { /* ignore */ }
    proc.kill();
    await sleep(300);
    try { if (!opts.keepProfile && existsSync(profile)) rmSync(profile, { recursive: true, force: true }); } catch { /* ignore */ }
  };
  await b.send('Page.navigate', { url: `${b.base}/jarboot/index.html` });
  await sleep(1500);
  return b;
}

/** PASS/FAIL reporter. Every check prints one line; failures are collected with evidence. */
export class Reporter {
  constructor(flow, b) {
    this.flow = flow;
    this.b = b;
    this.results = [];
    this.shots = [];
    // drop screenshots of previous runs so the folder only shows the latest evidence
    try {
      for (const f of readdirSync(OUT)) if (f.startsWith(`${flow}-`) && f.endsWith('.png')) rmSync(join(OUT, f), { force: true });
    } catch { /* ignore */ }
  }
  async shot(name) {
    if (!this.b) return '';
    const file = await this.b.shot(`${this.flow}-${name}`);
    this.shots.push(file);
    return file;
  }
  async record(status, step, detail = '', opts = {}) {
    const r = { flow: this.flow, step, status, detail: String(detail).slice(0, 1500), time: new Date().toISOString() };
    if (status === 'FAIL' && this.b) {
      r.shot = await this.shot(`fail-${this.results.filter((x) => x.status === 'FAIL').length + 1}-${step.replace(/[^a-zA-Z0-9_-]+/g, '_').slice(0, 40)}`);
      try { r.page = await this.b.pageState(); } catch { /* ignore */ }
    } else if (opts.shot && this.b) {
      r.shot = await this.shot(opts.shot);
    }
    this.results.push(r);
    console.log(`${status} ${this.flow} / ${step}${detail ? ': ' + r.detail : ''}${r.shot ? ' [shot ' + r.shot + ']' : ''}`);
    if (r.page) console.log('      page: ' + r.page);
    return r;
  }
  async check(step, fn, opts = {}) {
    try {
      const detail = await fn();
      return await this.record('PASS', step, detail ?? '', opts);
    } catch (e) {
      let extra = '';
      if (this.b) {
        try {
          const toasts = await this.b.toasts();
          const errs = this.b.errors();
          if (toasts.length) extra += ` | toasts=${JSON.stringify(toasts)}`;
          const recentErr = errs.net.slice(-5);
          if (recentErr.length) extra += ` | net=${JSON.stringify(recentErr)}`;
        } catch { /* ignore */ }
      }
      return await this.record('FAIL', step, (e?.message || String(e)) + extra, opts);
    }
  }
  finish() {
    const pass = this.results.filter((r) => r.status === 'PASS').length;
    const fail = this.results.filter((r) => r.status === 'FAIL').length;
    const skip = this.results.filter((r) => r.status === 'SKIP').length;
    console.log(`\n== ${this.flow}: PASS ${pass} / FAIL ${fail} / SKIP ${skip} ==`);
    mkdirSync(OUT, { recursive: true });
    appendFileSync(`${OUT}/results.jsonl`, this.results.map((r) => JSON.stringify(r)).join('\n') + '\n');
    writeFileSync(`${OUT}/${this.flow}.json`, JSON.stringify({ flow: this.flow, pass, fail, skip, results: this.results }, null, 2));
    return { flow: this.flow, pass, fail, skip, results: this.results };
  }
}

export function assert(cond, msg) {
  if (!cond) throw new Error(msg || 'assertion failed');
}
export function assertInclude(hay, needle, what) {
  const s = String(hay ?? '');
  if (!s.includes(needle)) throw new Error(`${what || 'text'} does not include ${JSON.stringify(needle)}: ${s.slice(0, 300)}`);
}
