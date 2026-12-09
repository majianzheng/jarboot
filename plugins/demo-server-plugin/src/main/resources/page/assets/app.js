/*
 * 插件页面脚本：只依赖浏览器原生 API，不需要前端构建。
 * 如果插件页面复杂到需要 Vue/React，可以在插件工程里单独加一套前端构建，
 * 把产物输出到 page/ 下即可，最终入口仍然是 page/index.html。
 */
(function () {
    'use strict';

    /** 插件自己的接口前缀，必须和后端 Controller 的 @RequestMapping 保持一致 */
    var API_BASE = '/api/jarboot/plugin-demo';

    var metaEl = document.getElementById('meta');
    var refreshBtn = document.getElementById('refresh');
    var formEl = document.getElementById('hello-form');
    var nameEl = document.getElementById('name');
    var submitBtn = formEl.querySelector('button[type="submit"]');
    var resultEl = document.getElementById('result');

    /** 取当前语言文案：key 取自 i18n/<locale>.json 的 js.* 节，未命中用 fallback（默认中文） */
    function t(key, fallback) {
        return window.__jarbootT ? window.__jarbootT('js.' + key, fallback) : fallback;
    }

    /**
     * 统一请求封装：
     * 1. 同源请求自动带 Cookie（JWT），无需手动加 Authorization；
     * 2. 同时处理 HTTP 状态码和业务 code，页面只关心 data 或错误文案。
     */
    async function request(path, options) {
        var response = await fetch(API_BASE + path, Object.assign({
            credentials: 'same-origin',
            headers: { 'Content-Type': 'application/json' }
        }, options || {}));

        var payload = null;
        try {
            payload = await response.json();
        } catch (e) {
            // 非 JSON 响应（例如网关错误页），保留状态码用于提示
        }

        if (response.status === 401) {
            throw new Error(t('authExpired', '登录已过期，请回到控制台重新登录后再打开插件页面'));
        }
        if (!response.ok) {
            throw new Error((payload && payload.msg) || ('HTTP ' + response.status));
        }
        if (!payload || payload.success !== true || payload.code !== 0) {
            throw new Error((payload && payload.msg) || t('apiFailed', '接口返回失败'));
        }
        return payload.data;
    }

    function setResult(text, state) {
        resultEl.textContent = text;
        resultEl.classList.remove('is-ok', 'is-error');
        if (state) {
            resultEl.classList.add(state);
        }
    }

    function fillMeta(info) {
        Array.prototype.forEach.call(metaEl.querySelectorAll('[data-field]'), function (dd) {
            var key = dd.getAttribute('data-field');
            var value = info ? info[key] : null;
            if (typeof value === 'boolean') {
                value = value ? t('yes', '是') : t('no', '否');
            }
            dd.textContent = (null === value || undefined === value || '' === value) ? '-' : String(value);
            dd.classList.remove('is-error');
        });
    }

    async function loadInfo() {
        refreshBtn.disabled = true;
        refreshBtn.textContent = t('refreshing', '刷新中…');
        try {
            fillMeta(await request('/info'));
        } catch (e) {
            var first = metaEl.querySelector('[data-field]');
            if (first) {
                first.textContent = e.message;
                first.classList.add('is-error');
            }
        } finally {
            refreshBtn.disabled = false;
            refreshBtn.textContent = t('refresh', '刷新');
        }
    }

    formEl.addEventListener('submit', async function (event) {
        event.preventDefault();
        var name = nameEl.value.trim();
        if (!name) {
            setResult(t('nameRequired', '请先输入 name'), 'is-error');
            nameEl.focus();
            return;
        }

        submitBtn.disabled = true;
        submitBtn.textContent = t('requesting', '请求中…');
        setResult(t('requesting', '请求中…'));
        try {
            var data = await request('/hello', {
                method: 'POST',
                body: JSON.stringify({ name: name })
            });
            setResult(JSON.stringify(data, null, 2), 'is-ok');
        } catch (e) {
            setResult(e.message, 'is-error');
        } finally {
            submitBtn.disabled = false;
            submitBtn.textContent = t('submit', '发送请求');
        }
    });

    refreshBtn.addEventListener('click', loadInfo);

    /*
     * 主题同步：
     * - 控制台切换主题时会重建 iframe 的 src 并带上新的 ?theme=，页面重新加载后自然同步；
     * - 这里再监听系统配色变化和父窗口消息，方便以后控制台改成 postMessage 通知时无需改页面。
     */
    var media = window.matchMedia ? window.matchMedia('(prefers-color-scheme: dark)') : null;
    if (media && media.addEventListener && !window.__jarbootExplicitTheme) {
        media.addEventListener('change', function (event) {
            document.documentElement.setAttribute('data-theme', event.matches ? 'dark' : 'light');
        });
    }
    window.addEventListener('message', function (event) {
        var data = event.data;
        if (data && data.type === 'jarboot:theme' && (data.theme === 'dark' || data.theme === 'light')) {
            document.documentElement.setAttribute('data-theme', data.theme);
        }
    });

    // 页面打开即拉取一次插件信息
    loadInfo();
})();