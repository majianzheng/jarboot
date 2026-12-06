/*
 * 原型渲染脚本：启动无头 Chrome，通过 CDP 截取整页（captureBeyondViewport）。
 * 用法：node render.mjs
 */
import { spawn } from 'node:child_process';
import { mkdir, writeFile, rm } from 'node:fs/promises';
import path from 'node:path';

const CHROME = 'C:/Program Files/Google/Chrome/Application/chrome.exe';
const PORT = 9333;
const BASE = path.resolve('..');
const OUT = path.join(BASE, 'shots');
const PROFILE = path.join(process.env.TEMP || '.', 'jarboot-prototype-shot');

const shots = [
    { name: '01-overview-dark', query: '?theme=dark' },
    { name: '02-overview-light', query: '?theme=light' },
    { name: '03-overview-consume-dark', query: '?theme=dark&series=consume' },
    { name: '04-topic-dark', query: '?theme=dark&topic=order-events' },
    { name: '05-topic-node1-dark', query: '?theme=dark&topic=order-events&node=node-1' },
    { name: '06-config-dark', query: '?theme=dark&tab=config' },
    { name: '07-add-directory-dark', query: '?theme=dark&tab=config&dialog=add' },
    { name: '08-admin-overview-dark', query: '?theme=dark&tab=admin' },
    { name: '08b-admin-overview-light', query: '?theme=light&tab=admin' },
    { name: '09-admin-topics-dark', query: '?theme=dark&tab=admin&admin=topics' },
    { name: '10-admin-topic-drawer-dark', query: '?theme=dark&tab=admin&admin=topics&drawer=topic&name=order-events', viewport: true },
    { name: '11-admin-groups-dark', query: '?theme=dark&tab=admin&admin=groups' },
    { name: '12-admin-group-drawer-dark', query: '?theme=dark&tab=admin&admin=groups&drawer=group&name=user-etl', viewport: true, height: 1400 },
    { name: '12b-admin-group-drawer-filter-dark', query: '?theme=dark&tab=admin&admin=groups&drawer=group&name=user-etl&groupfilter=user-behavior', viewport: true, height: 1120 },
    { name: '13-admin-add-cluster-dark', query: '?theme=dark&tab=admin&dialog=cluster', viewport: true },
    { name: '14-admin-edit-cluster-dark', query: '?theme=dark&tab=admin&dialog=cluster-edit', viewport: true },
    { name: '15-admin-delete-cluster-dark', query: '?theme=dark&tab=admin&dialog=cluster-delete', viewport: true },
    { name: '16-admin-consumption-all-dark', query: '?theme=dark&tab=admin&admin=consumption&ctopic=risk-alert' },
    { name: '17-admin-consumption-single-dark', query: '?theme=dark&tab=admin&admin=consumption&ctopic=risk-alert&cpartition=2' },
    { name: '18-admin-consumption-range-dark', query: '?theme=dark&tab=admin&admin=consumption&ctopic=risk-alert&cstart=09:00:00&cend=10:30:00' },
    { name: '19-admin-consumption-topn-dark', query: '?theme=dark&tab=admin&admin=consumption&ctopic=order-events' },
    { name: '20-admin-consumption-showall-dark', query: '?theme=dark&tab=admin&admin=consumption&ctopic=order-events&call=1' }
];

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function waitForDevtools() {
    for (let i = 0; i < 60; i++) {
        try {
            const res = await fetch(`http://127.0.0.1:${PORT}/json/version`);
            if (res.ok) return;
        } catch {
            /* not ready */
        }
        await sleep(250);
    }
    throw new Error('Chrome DevTools 未就绪');
}

function createClient(wsUrl) {
    const ws = new WebSocket(wsUrl);
    const pending = new Map();
    let nextId = 0;
    const events = new Map();

    const ready = new Promise((resolve, reject) => {
        ws.addEventListener('open', resolve, { once: true });
        ws.addEventListener('error', reject, { once: true });
    });

    ws.addEventListener('message', (event) => {
        const msg = JSON.parse(event.data);
        if (msg.id && pending.has(msg.id)) {
            const { resolve, reject } = pending.get(msg.id);
            pending.delete(msg.id);
            if (msg.error) reject(new Error(msg.error.message));
            else resolve(msg.result);
            return;
        }
        if (msg.method && events.has(msg.method)) {
            events.get(msg.method).forEach((fn) => fn(msg.params));
            events.delete(msg.method);
        }
    });

    const send = (method, params = {}) => new Promise((resolve, reject) => {
        const id = ++nextId;
        pending.set(id, { resolve, reject });
        ws.send(JSON.stringify({ id, method, params }));
    });

    const once = (method) => new Promise((resolve) => {
        const list = events.get(method) || [];
        list.push(resolve);
        events.set(method, list);
    });

    return { ws, ready, send, once };
}

async function main() {
    await rm(OUT, { recursive: true, force: true });
    await mkdir(OUT, { recursive: true });

    const chrome = spawn(CHROME, [
        '--headless=new',
        '--disable-gpu',
        '--hide-scrollbars',
        '--no-first-run',
        '--no-default-browser-check',
        '--disable-extensions',
        '--force-device-scale-factor=2',
        `--remote-debugging-port=${PORT}`,
        `--user-data-dir=${PROFILE}`,
        '--window-size=1440,1000',
        'about:blank'
    ], { stdio: 'ignore' });

    try {
        await waitForDevtools();

        for (const shot of shots) {
            const fileUrl = 'file:///' + path.join(BASE, 'index.html').replace(/\\/g, '/') + shot.query;
            const res = await fetch(`http://127.0.0.1:${PORT}/json/new?${encodeURIComponent(fileUrl)}`, { method: 'PUT' });
            const target = await res.json();
            const client = createClient(target.webSocketDebuggerUrl);
            await client.ready;

            await client.send('Page.enable');
            await client.send('Runtime.enable');
            const viewportHeight = shot.height || 1000;
            await client.send('Emulation.setDeviceMetricsOverride', {
                width: 1440,
                height: viewportHeight,
                deviceScaleFactor: 2,
                mobile: false
            });

            const loaded = client.once('Page.loadEventFired');
            await client.send('Page.navigate', { url: fileUrl });
            await loaded;
            await sleep(700);

            const { cssContentSize } = await client.send('Page.getLayoutMetrics');
            const height = shot.viewport ? viewportHeight : Math.ceil(cssContentSize.height);
            const { data } = await client.send('Page.captureScreenshot', {
                format: 'png',
                captureBeyondViewport: true,
                clip: { x: 0, y: 0, width: 1440, height, scale: 1 }
            });

            await writeFile(path.join(OUT, `${shot.name}.png`), Buffer.from(data, 'base64'));
            console.log(`${shot.name}.png  ${1440}x${height} @2x`);

            client.ws.close();
            await fetch(`http://127.0.0.1:${PORT}/json/close/${target.id}`);
            await sleep(150);
        }
    } finally {
        chrome.kill();
    }
}

main().catch((error) => {
    console.error(error);
    process.exit(1);
});
