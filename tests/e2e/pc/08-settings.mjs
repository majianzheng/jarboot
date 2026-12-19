// 08 Settings: preference/common/role/user/privilege/open-api/trusted-hosts/audit pages render and data/CRUD works.
import { launch, Reporter, assert, sleep } from './lib.mjs';

const b = await launch();
const rep = new Reporter('08-settings', b);
const bodyText = async () => (await b.ev(`document.body.innerText`)).replace(/\s+/g, ' ');
let roleCreated = false;
let hostCreated = null;
let tokenId = null;

try {
  await b.login();

  await rep.check('preferences page renders logo/bg/icon fields and saves', async () => {
    await b.go('#/setting/preference', 3500);
    await sleep(500);
    b.clearErrors(); // 页面初始加载时未登录探测的 401 属预期
    const t = await bodyText();
    assert(/偏好设置/.test(t) && /系统LOGO/.test(t) && /登录背景/.test(t) && /系统名称/.test(t), 'preference page content: ' + t.slice(0, 240));
    const p = await b.api('GET', '/jarboot/preferences/productName');
    assert(p.status === 200 && p.json?.code === 0, 'productName API ' + p.status + ' ' + p.text.slice(0, 100));
    const productName = p.json?.data || '';
    assert(!!productName, 'productName empty');
    const inputVals = await b.ev(`[...document.querySelectorAll('input')].map(i => i.value)`);
    assert(inputVals.includes(productName), `page input should contain product name ${productName}: ${JSON.stringify(inputVals).slice(0, 200)}`);
    return `productName=${productName} keys=${['偏好设置', '系统LOGO', '登录背景', '系统名称'].join('/')} shot=${await rep.shot('01-preference')}`;
  });

  await rep.check('common system settings page renders fields and settings API', async () => {
    await b.go('#/setting/common', 3500);
    const t = await bodyText();
    for (const k of ['默认的VM参数', 'JDK', '服务启动最长等待时间']) assert(t.includes(k), 'missing common setting field: ' + k);
    const api = await b.api('GET', '/api/jarboot/setting/globalSetting');
    return `fields ok; setting API status=${api.status} shot=${await rep.shot('02-common')}`;
  });

  await rep.check('role manager lists roles; create -> visible -> delete -> gone', async () => {
    await b.go('#/setting/role', 3000);
    let t = await bodyText();
    assert(/ROLE_SYS/.test(t) && /ROLE_ADMIN/.test(t), 'builtin roles missing: ' + t.slice(0, 200));
    const add = await b.api('PUT', '/api/jarboot/role', { __form: { role: 'ROLE_E2EPC', name: 'E2E PC Role' } });
    assert(add.status === 200 && add.json?.success !== false && add.json?.code === 0, 'create role failed: ' + add.text.slice(0, 200));
    roleCreated = true;
    await b.go('#/setting/role', 3000);
    t = await bodyText();
    assert(t.includes('ROLE_E2EPC'), 'new role not shown: ' + t.slice(0, 220));
    const del = await b.api('DELETE', '/api/jarboot/role?role=ROLE_E2EPC');
    assert(del.status === 200 && del.json?.code === 0, 'delete role failed: ' + del.text.slice(0, 160));
    roleCreated = false;
    await b.go('#/setting/role', 3000);
    t = await bodyText();
    assert(!t.includes('ROLE_E2EPC'), 'deleted role still shown');
    return `roles ROLE_SYS/ROLE_ADMIN + ROLE_E2EPC created/deleted; shot=${await rep.shot('03-roles')}`;
  });

  await rep.check('user manager lists jarboot and role/user columns', async () => {
    await b.go('#/setting/user', 3000);
    await sleep(600);
    const t = await bodyText();
    const rows = await b.ev(`document.querySelectorAll('.el-table__body-wrapper tbody tr').length`);
    assert(rows >= 1 && t.includes('jarboot') && /ROLE_SYS|SYSTEM/.test(t) && t.includes('default'), 'user table unexpected: rows=' + rows + ' text=' + t.slice(0, 240));
    return `rows=${rows} includes jarboot/SYSTEM/default shot=${await rep.shot('04-users')}`;
  });

  await rep.check('privilege page renders role list + permission config', async () => {
    await b.go('#/setting/privilege', 3000);
    const t = await bodyText();
    assert(t.includes('权限配置') && t.includes('ROLE_SYS') && t.includes('ROLE_ADMIN'), 'privilege page content: ' + t.slice(0, 220));
    return `roles + 权限配置 visible shot=${await rep.shot('05-privilege')}`;
  });

  await rep.check('OpenAPI token page: create token -> UI lists it -> delete -> gone', async () => {
    await b.go('#/setting/open-api', 3000);
    const create = await b.api('POST', '/api/jarboot/user/open-api-token', { __form: { username: 'jarboot', password: 'jarboot', expireTimestamp: String(Date.now() + 3600000) } });
    assert(create.status === 200 && create.json?.code === 0 && create.json?.data, 'create token failed: ' + create.text.slice(0, 200));
    const token = create.json.data;
    const list = await b.api('GET', '/api/jarboot/user/open-api-token?pageNo=0&pageSize=50&page=0&limit=50');
    const row = (list.json?.data?.rows || []).find((r) => r.token === token);
    assert(row?.id, 'created token not in list: ' + list.text.slice(0, 220));
    tokenId = row.id;
    await b.go('#/setting/open-api', 3000);
    let t = await bodyText();
    assert(t.includes(token.slice(0, 24)) || t.includes(token.slice(-24)), 'created token not shown in grid: ' + t.slice(0, 220));
    const del = await b.api('DELETE', '/api/jarboot/user/open-api-token/' + encodeURIComponent(tokenId));
    assert(del.status === 200 && del.json?.code === 0, 'delete token failed: ' + del.text.slice(0, 160));
    tokenId = null;
    const list2 = await b.api('GET', '/api/jarboot/user/open-api-token?pageNo=0&pageSize=50&page=0&limit=50');
    assert(!(list2.json?.data?.rows || []).some((r) => r.token === token), 'deleted token still in list');
    await b.go('#/setting/open-api', 3000);
    t = await bodyText();
    assert(/暂无数据|共 0 条/.test(t), 'deleted token still shown in UI');
    return `token created/listed/deleted; shot=${await rep.shot('06-openapi')}`;
  });

  await rep.check('trusted hosts page: add -> visible -> delete -> gone', async () => {
    hostCreated = '10.10.10.10';
    await b.go('#/setting/trusted-hosts', 3000);
    const add = await b.api('POST', '/api/jarboot/setting/trustedHost', { __form: { host: hostCreated } });
    assert(add.status === 200 && add.json?.code === 0, 'add trusted host failed: ' + add.text.slice(0, 200));
    await b.reload(3000);
    let t = await bodyText();
    assert(t.includes(hostCreated), 'trusted host not shown: ' + t.slice(0, 220));
    const del = await b.api('DELETE', '/api/jarboot/setting/trustedHost?host=' + encodeURIComponent(hostCreated));
    assert(del.status === 200 && del.json?.code === 0, 'delete trusted host failed: ' + del.text.slice(0, 160));
    hostCreated = null;
    await b.reload(3000);
    t = await bodyText();
    assert(!t.includes('10.10.10.10'), 'deleted trusted host still shown');
    return `trusted host add/visible/delete/empty ok shot=${await rep.shot('07-trusted-hosts')}`;
  });

  await rep.check('audit log page renders audit rows from real operations', async () => {
    await b.go('#/setting/audit', 3500);
    await sleep(800);
    const t = await bodyText();
    const rows = await b.ev(`document.querySelectorAll('.el-table__body-wrapper tbody tr').length`);
    assert(rows >= 1 && /jarboot/.test(t) && /登入系统|修改密码|新增|删除|创建/.test(t), 'audit rows unexpected: rows=' + rows + ' text=' + t.slice(0, 260));
    const api = await b.api('GET', '/api/jarboot/auditLog?page=0&limit=5');
    return `rows=${rows}; api status=${api.status}; shot=${await rep.shot('08-audit')}`;
  });

  await rep.check('console errors during settings flow', async () => {
    const e = b.errors();
    // ignore expected HTTP business errors (we only used successful statuses) — all four arrays should be clean
    const bad = [...new Map([...e.exceptions, ...e.console, ...e.net].map((x) => [String(x).slice(0, 160), x])).values()];
    assert(bad.length === 0, bad.join(' || '));
    return 'none';
  });
} finally {
  try { if (roleCreated) await b.api('DELETE', '/api/jarboot/role?role=ROLE_E2EPC'); } catch { /* ignore */ }
  try { if (hostCreated) await b.api('DELETE', '/api/jarboot/setting/trustedHost?host=' + encodeURIComponent(hostCreated)); } catch { /* ignore */ }
  try { if (tokenId) await b.api('DELETE', '/api/jarboot/user/open-api-token/' + encodeURIComponent(tokenId)); } catch { /* ignore */ }
  const r = rep.finish();
  await b.close();
  process.exitCode = r.fail ? 1 : 0;
}
