/**
 * Jarboot 插件页面运行时（参考实现，两个示例插件共用同一套约定）：
 *
 *  - 主题：入口地址带 ?theme=dark|light，缺省跟随系统配色（由主界面加载 iframe 时透传）
 *  - 国际化：按 ?locale=（默认 zh-CN）加载与页面同目录的 i18n/<locale>.json
 *      data-i18n="key"       纯文本，嵌套 key 用点号（如 "types.title"）
 *      data-i18n-html="key"  含标记的文案（插件自己的静态内容，允许内联 <code> 等）
 *      data-i18n-placeholder / data-i18n-title="key"  属性文案
 *    未命中或未提供该语言时，保留 HTML 里写的默认文案，页面照常可用。
 *
 * 这个文件只是"约定"的参考实现；插件完全可以用自己的 i18n 方案，
 * 主界面只依赖两个约定：资源位置 i18n/<locale>.json，菜单名取其中的 name 字段。
 */
(function () {
    var params = new URLSearchParams(window.location.search);

    // ---- 主题 ----
    var theme = params.get('theme');
    var explicitTheme = theme === 'dark' || theme === 'light';
    if (!explicitTheme) {
        theme = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
    }
    document.documentElement.setAttribute('data-theme', theme);
    // 暴露给插件自己的脚本：是否由控制台显式指定了主题
    window.__jarbootExplicitTheme = explicitTheme;

    // ---- 国际化 ----
    var locale = params.get('locale') || 'zh-CN';
    document.documentElement.setAttribute('lang', locale);
    // 暴露当前语言，插件脚本可用于格式化日期/数字或请求对应语言的后端资源
    window.__jarbootLocale = locale;

    // 支持的属性文案（data-i18n-<attr>）
    var ATTRS = ['placeholder', 'title'];

    var textNodes = document.querySelectorAll('[data-i18n]');
    var htmlNodes = document.querySelectorAll('[data-i18n-html]');
    // 属性文案：data-i18n-placeholder / data-i18n-title / data-i18n-aria-label（键为对应属性名）
    var attrNodes = document.querySelectorAll('[data-i18n-placeholder],[data-i18n-title],[data-i18n-aria-label]');

    // 插件脚本可能在没有声明任何 data-i18n 节点的情况下用 __jarbootT：先给一个安全的默认实现
    window.__jarbootT = function (key, fallback) {
        return fallback === undefined ? key : fallback;
    };

    function lookup(obj, path) {
        var cur = obj;
        var parts = path.split('.');
        for (var i = 0; i < parts.length; i++) {
            if (cur === null || cur === undefined || typeof cur !== 'object') {
                return undefined;
            }
            cur = cur[parts[i]];
        }
        return typeof cur === 'string' ? cur : undefined;
    }

    // 页面地址形如 .../{插件目录}/index.html，国际化资源与页面同目录
    var base = window.location.href.replace(/[^\/]*$/, '');
    fetch(base + 'i18n/' + encodeURIComponent(locale) + '.json', { credentials: 'same-origin' })
        .then(function (r) {
            if (!r.ok) {
                throw new Error('HTTP ' + r.status);
            }
            return r.json();
        })
        .then(function (messages) {
            var i;
            for (i = 0; i < textNodes.length; i++) {
                var text = lookup(messages, textNodes[i].getAttribute('data-i18n'));
                if (text !== undefined) {
                    textNodes[i].textContent = text;
                }
            }
            for (i = 0; i < htmlNodes.length; i++) {
                var html = lookup(messages, htmlNodes[i].getAttribute('data-i18n-html'));
                if (html !== undefined) {
                    htmlNodes[i].innerHTML = html;
                }
            }
            // 属性：data-i18n-placeholder="key" -> placeholder="文案"
            for (i = 0; i < attrNodes.length; i++) {
                var el = attrNodes[i];
                for (var a = 0; a < ATTRS.length; a++) {
                    var attrName = ATTRS[a];
                    var key = el.getAttribute('data-i18n-' + attrName);
                    if (!key) {
                        continue;
                    }
                    var val = lookup(messages, key);
                    if (val !== undefined) {
                        el.setAttribute(attrName === 'aria-label' ? 'aria-label' : attrName, val);
                    }
                }
            }
            // 暴露给插件脚本：按 key 取当前语言的文案（用于脚本里的按钮状态、错误提示等），
            // 未命中返回 fallback，插件不必自己处理缺失翻译
            window.__jarbootMessages = messages;
            window.__jarbootT = function (key, fallback) {
                var v = lookup(messages, key);
                return v !== undefined ? v : (fallback === undefined ? key : fallback);
            };
            // 通知插件脚本文案已就位（插件可据此重绘依赖文案的组件）
            document.dispatchEvent(new CustomEvent('jarboot:i18n-ready', { detail: { locale: locale } }));
        })
        .catch(function (e) {
            // 未提供该语言或加载失败：保留页面默认文案，不打断页面
            console.info('[plugin-i18n] ' + locale + ' not loaded: ' + e.message);
        });
})();
