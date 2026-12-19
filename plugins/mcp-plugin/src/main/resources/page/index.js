/**
 * Jarboot MCP 插件页面（随插件 jar 发布：page/index.js + page/index.css）。
 *
 * 控制台点击菜单时在运行期加载本脚本，并渲染通过 Jarboot.registerPlugin 注册的 Vue 组件：
 *   - 不使用 iframe，也不打进控制台包——卸载插件后 fe/mcp-plugin/ 随之删除，菜单与页面一起消失
 *   - Jarboot.vue 是控制台同一份 Vue（完整构建，支持 template 字符串）；Jarboot.usePluginMessages 读取 page/i18n/<locale>.json
 */
(function () {
  'use strict';
  var Jarboot = window.Jarboot;
  var BEARER = 'Authorization: Bearer <jwt>';

  Jarboot.registerPlugin('mcp-plugin', {
    template: [
      '<div class="jp-np">',
      '  <header class="jp-np-hero">',
      '    <div>',
      '      <p class="jp-np-eyebrow">{{ t(\'eyebrow\', \'server plugin · mcp over http\') }}</p>',
      '      <h1>{{ t(\'title\', \'模型上下文协议\') }}</h1>',
      '      <p class="jp-np-lead">{{ t(\'lead\') }}</p>',
      '    </div>',
      '    <span class="jp-np-badge">MCP</span>',
      '  </header>',
      '  <section class="jp-np-card">',
      '    <div class="jp-np-card-head"><h2>{{ t(\'section.endpoint.title\', \'接入方式\') }}</h2><code class="jp-np-endpoint">POST /mcp</code></div>',
      '    <p class="jp-np-hint">{{ t(\'section.endpoint.lead\') }}</p>',
      '    <div class="jp-np-kv">',
      '      <div><span>Auth</span><code>{{ t(\'section.endpoint.bearer\', bearer) }}</code></div>',
      '      <div><span>Methods</span><code>{{ t(\'section.endpoint.methods\') }}</code></div>',
      '    </div>',
      '  </section>',
      '  <section class="jp-np-card">',
      '    <div class="jp-np-card-head"><h2>{{ t(\'section.tools.title\', \'可用工具\') }}</h2></div>',
      '    <p class="jp-np-hint">{{ t(\'section.tools.lead\') }}</p>',
      '    <ul class="jp-np-tools"><li>{{ t(\'section.tools.list\') }}</li></ul>',
      '  </section>',
      '  <section class="jp-np-card">',
      '    <div class="jp-np-card-head"><h2>{{ t(\'section.flow.title\', \'诊断流程\') }}</h2></div>',
      '    <ol class="jp-np-steps">',
      '      <li>{{ t(\'section.flow.step1\') }}</li>',
      '      <li>{{ t(\'section.flow.step2\') }}</li>',
      '      <li>{{ t(\'section.flow.step3\') }}</li>',
      '    </ol>',
      '  </section>',
      '  <section class="jp-np-card">',
      '    <div class="jp-np-card-head"><h2>{{ t(\'section.note.title\', \'说明\') }}</h2></div>',
      '    <p class="jp-np-hint-box">{{ t(\'section.note.body\') }}</p>',
      '  </section>',
      '  <footer class="jp-np-note">{{ t(\'footer\') }}</footer>',
      '</div>',
    ].join('\n'),
    setup: function () {
      var messages = Jarboot.usePluginMessages('mcp-plugin');
      return { t: messages.t, bearer: BEARER };
    },
  });
})();
