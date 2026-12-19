// 01 Auth: redirect to login, wrong password, login (HttpOnly cookie), refresh keeps session, logout, reopen asks login.
import { launch, Reporter, assert, assertInclude, sleep, BASE, OUT } from './lib.mjs';

const b = await launch();
const rep = new Reporter('01-auth', b);
try {
  b.clearErrors();
  await b.go('#/services', 3000);
  await rep.check('unauthenticated /services redirects to login', async () => {
    const h = await b.hash();
    assert(h.startsWith('#/login'), 'hash=' + h);
    await b.waitFor(`window.__e2e.q('button.login-button')`, 10000);
    const inputs = await b.ev(`[...document.querySelectorAll('input')].map(i => i.placeholder + '|' + i.type)`);
    return `hash=${h} inputs=${JSON.stringify(inputs)} shot=${await rep.shot('01-login-page')}`;
  });

  await rep.check('wrong password shows error and stays on login', async () => {
    await b.setValue(`window.__e2e.q('input[type=text], input:not([type=password])')`, 'jarboot');
    await b.setValue(`window.__e2e.q('input[type=password]')`, 'wrong-password');
    await b.click('button.login-button');
    const toast = await b.waitFor(`window.__e2e.toasts().length ? window.__e2e.toasts().join(' | ') : ''`, 10000);
    const h = await b.hash();
    assert(h.startsWith('#/login'), 'left login page: ' + h);
    const btnLoading = await b.ev(`!!window.__e2e.q('button.login-button.is-loading')`);
    // after the failure the button must be clickable again, otherwise the user has to refresh the page
    await b.setValue(`window.__e2e.q('input[type=password]')`, process.env.E2E_PASS || 'jarboot');
    await b.click('button.login-button');
    await sleep(1500);
    const retryHash = await b.hash();
    assert(!btnLoading && !retryHash.startsWith('#/login'), `login button still loading=${btnLoading} after wrong password, retry with correct password stays on ${retryHash} (user must refresh the page)`);
    return `toast="${toast}" retryAfterFailure=ok`;
  });

  await rep.check('login sets HttpOnly SameSite=Lax cookie and loads console', async () => {
    // 上一项刚用正确密码重试并已登录；这里先退出，才能重新验证一次真实的登录 Set-Cookie 流程。
    await b.api('POST', '/api/jarboot/auth/logout');
    await b.go('#/login', 2500);
    await b.waitFor(`window.__e2e.q('button.login-button')`, 10000);
    b.extraHeaders.length = 0;
    await b.setValue(`window.__e2e.q('input:not([type=password])')`, process.env.E2E_USER || 'jarboot');
    await b.setValue(`window.__e2e.q('input[type=password]')`, process.env.E2E_PASS || 'jarboot');
    await b.click('button.login-button');
    await b.waitFor(`!location.hash.startsWith('#/login')`, 15000);
    await b.waitFor(`!window.__e2e.q('button.login-button')`, 10000).catch(() => {});
    await sleep(1500);
    const sc = b.extraHeaders.map((h) => h.setCookie).flat().join(' | ');
    assert(sc.includes('jt_token'), 'no jt_token Set-Cookie captured: ' + sc);
    assert(/httponly/i.test(sc), 'Set-Cookie lacks HttpOnly: ' + sc);
    assert(/samesite=lax/i.test(sc), 'Set-Cookie lacks SameSite=Lax: ' + sc);
    const docCookie = await b.ev('document.cookie');
    const me = await b.api('GET', '/api/jarboot/auth/getCurrentUser');
    assert(me.status === 200 && me.json?.code === 0, 'getCurrentUser ' + me.status + ' ' + me.text);
    return `hash=${await b.hash()} setCookie="${sc.replace(/jt_token=[^;]+/, 'jt_token=<redacted>')}" document.cookie=${JSON.stringify(docCookie)} getCurrentUser=${me.json?.data?.username ?? me.text}`;
  });

  await rep.check('refresh keeps session', async () => {
    await b.reload(3500);
    const h = await b.hash();
    assert(!h.startsWith('#/login'), 'refresh lost session: ' + h);
    const me = await b.api('GET', '/api/jarboot/auth/getCurrentUser');
    assert(me.json?.code === 0, 'getCurrentUser ' + me.text);
    return `after reload hash=${h} user=${me.json?.data?.username}`;
  });

  await rep.check('unauthenticated API returns 401', async () => {
    const r = await fetch(`${BASE}/api/jarboot/cluster/manager/services`);
    const t = await r.text();
    assert(r.status === 401 || r.status === 403, 'expected 401/403, got ' + r.status + ' ' + t.slice(0, 100));
    return `GET services without cookie -> ${r.status} ${t.slice(0, 80)}`;
  });

  await rep.check('logout via user menu returns to login; reopening asks login again', async () => {
    await b.click('.user-avatar', undefined, { wait: 600 });
    const items = await b.ev(`window.__e2e.qa('.el-dropdown-menu__item').map(e => e.innerText.trim())`);
    const idx = items.findIndex((t) => /sign out|退出|注销/i.test(t));
    assert(idx >= 0, 'no sign-out item in ' + JSON.stringify(items));
    await b.click('.el-dropdown-menu__item', items[idx]);
    await b.waitFor(`location.hash.startsWith('#/login')`, 10000);
    await b.go('#/setting/user', 3000);
    const h = await b.hash();
    assert(h.startsWith('#/login'), 'reopen after logout not redirected: ' + h);
    const me = await b.api('GET', '/api/jarboot/auth/getCurrentUser');
    return `menu=${JSON.stringify(items)} afterLogout=${h} reopen=${h} getCurrentUser=${me.status} ${me.text.slice(0, 80)} shot=${await rep.shot('03-after-logout')}`;
  });

  await rep.check('console errors (only 401 getCurrentUser before login allowed)', async () => {
    const e = b.errors();
    // 未登录访问时预期出现的 401（getCurrentUser / upgrade check）以及错误密码提示不算异常。
    const allowed = /getCurrentUser|upgrade\/check|用户名或密码错误|status code 401/;
    const bad = [
      ...e.exceptions.map((x) => 'exception ' + x),
      ...e.console.filter((x) => !allowed.test(x)).map((x) => 'console ' + x),
      ...e.net.filter((x) => !allowed.test(x)).map((x) => 'net ' + x),
    ];
    assert(bad.length === 0, bad.join(' || '));
    return `all=${JSON.stringify(e).slice(0, 400)}`;
  });
} finally {
  const r = rep.finish();
  await b.close();
  process.exitCode = r.fail ? 1 : 0;
}
