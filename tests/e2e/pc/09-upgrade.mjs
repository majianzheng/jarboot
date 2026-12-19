// 09 Upgrade / Help: header buttons open real dialogs, check-update API and recheck work, no mutation is performed.
import { launch, Reporter, assert, sleep } from './lib.mjs';

const b = await launch();
const rep = new Reporter('09-upgrade', b);
const visibleDialogText = () => b.ev(`[...document.querySelectorAll('.el-dialog')].filter(d => d.getClientRects().length > 0).map(d => d.innerText.replace(/\\s+/g, ' ').trim()).join(' || ')`);
const clickVisibleDialogButton = (re) => b.ev(`(() => { const d = [...document.querySelectorAll('.el-dialog')].find(x => x.getClientRects().length > 0); if (!d) return false; const btn = [...d.querySelectorAll('button')].find(x => ${re}.test(x.innerText.trim())); if (!btn) return false; btn.click(); return true; })()`);

try {
  await b.login();
  await b.go('#/services', 3500);
  await b.waitFor(`window.__e2e.q('.version-title')`, 15000);
  b.clearErrors();

  await rep.check('header 升级 button opens upgrade dialog with safe options', async () => {
    const clicked = await b.ev(`(() => { const el = [...document.querySelectorAll('.version-title button')].find(x => /升级/.test(x.innerText)); if (!el) return false; el.click(); return true; })()`);
    assert(clicked, 'upgrade button not found');
    await b.waitFor(`[...document.querySelectorAll('.el-dialog')].some(d => d.getClientRects().length && /升级\\/重装/.test(d.innerText))`, 8000);
    const t = await visibleDialogText();
    assert(/系统版本/.test(t) && /3\.5\.2/.test(t) && /在线升级/.test(t) && /从外部链接下载/.test(t) && /从本地上传/.test(t), 'upgrade dialog content unexpected: ' + t.slice(0, 500));
    for (const k of ['下载源', 'Gitee', 'GitHub', '关闭']) assert(t.includes(k), 'missing upgrade dialog item: ' + k);
    return `dialog rendered: 系统版本 v3.5.3, 在线升级, 外部链接/本地上传, 下载源 Gitee/GitHub shot=${await rep.shot('01-upgrade-dialog')}`;
  });

  await rep.check('upgrade/check API returns current+latest versions and sources', async () => {
    const r = await b.api('GET', '/api/jarboot/upgrade/check');
    assert(r.status === 200 && r.json?.code === 0 && r.json?.data, 'upgrade check failed: ' + r.status + ' ' + r.text.slice(0, 200));
    const d = r.json.data;
    assert(String(d.currentVersion) === '3.5.3' && Array.isArray(d.sources) && d.sources.length >= 1, 'unexpected upgrade check data: ' + r.text.slice(0, 300));
    const g = d.sources.find((s) => s.source === 'gitee');
    assert(g && g.ok && g.version, 'gitee source unavailable: ' + r.text.slice(0, 300));
    return `current=${d.currentVersion} latest=${d.latestVersion} hasNew=${d.hasNewVersion}; gitee=${g.version} asset=${g.assetName || ''}`;
  });

  await rep.check('重新检查 refreshes dialog without crashing', async () => {
    const clicked = await clickVisibleDialogButton('/重新检查/');
    assert(clicked, 'recheck button missing');
    await sleep(2500);
    const t = await visibleDialogText();
    assert(/升级\/重装/.test(t) && howeverOk(t), 'dialog lost after recheck: ' + t.slice(0, 300));
    const api = await b.api('GET', '/api/jarboot/upgrade/check');
    assert(api.status === 200 && api.json?.code === 0, 'check api after recheck ' + api.status);
    return `recheck done; ${t.match(/Gitee[^ ]* ?v?\d[\d.]*|GitHub[^ ]*/g)?.slice(0, 4).join(' | ')} shot=${await rep.shot('02-upgrade-recheck')}`;
  });

  await rep.check('close dialog then 帮助 opens version/runtime/help dialog', async () => {
    const closed = await clickVisibleDialogButton('/^关闭$/');
    assert(closed, 'close button in upgrade dialog missing');
    await sleep(800);
    let t = await visibleDialogText();
    assert(!/升级\/重装/.test(t), 'upgrade dialog still visible after close');
    const clicked = await b.ev(`(() => { const el = [...document.querySelectorAll('.version-title button')].find(x => /帮助/.test(x.innerText)); if (!el) return false; el.click(); return true; })()`);
    assert(clicked, 'help button not found');
    await b.waitFor(`[...document.querySelectorAll('.el-dialog')].some(d => d.getClientRects().length && /机器码/.test(d.innerText))`, 8000);
    t = await visibleDialogText();
    for (const k of ['帮助', '系统版本', 'v3.5.3', '机器码', '使用手册', 'API', '命令行工具下载', '操作系统', 'JAVA']) assert(t.includes(k), 'help dialog missing: ' + k + ' in ' + t.slice(0, 300));
    assert(/Windows|Linux|macOS|Darwin/.test(t) && /21\.0\.2|java|JDK/i.test(t), 'help OS/JDK info missing: ' + t.slice(0, 300));
    const closed2 = await clickVisibleDialogButton('/^关闭$/');
    assert(closed2, 'help close button missing');
    await sleep(600);
    t = await visibleDialogText();
    assert(!/机器码/.test(t), 'help dialog still visible');
    return `help dialog rendered OS/JAVA/version and closed; shot=${await rep.shot('03-help')}`;
  });

  await rep.check('console errors during upgrade/help flow', async () => {
    const e = b.errors();
    const bad = [...new Map([...e.exceptions, ...e.console, ...e.net].map((x) => [String(x).slice(0, 160), x])).values()];
    assert(bad.length === 0, bad.join(' || '));
    return 'none';
  });
} finally {
  const r = rep.finish();
  await b.close();
  process.exitCode = r.fail ? 1 : 0;
}

function howeverOk(t) {
  return /已是最新版本|有新版本|重新检查/.test(t);
}
