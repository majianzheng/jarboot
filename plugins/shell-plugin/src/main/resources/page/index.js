/**
 * Jarboot shell 插件页面（随插件 jar 发布：page/index.js + page/index.css）。
 *
 * 控制台点击菜单时在运行期加载本脚本，并渲染通过 Jarboot.registerPlugin 注册的 Vue 组件：
 *   - 不使用 iframe，也不打进控制台包——卸载插件后 fe/shell-plugin/ 随之删除，菜单与页面一起消失
 *   - Jarboot.vue 是控制台同一份 Vue（完整构建，支持 template 字符串）；Jarboot.usePluginMessages 读取 page/i18n/<locale>.json
 *   - 颜色只用控制台主题变量 --jb-*，亮暗自动切换
 */
(function () {
  'use strict';
  var Jarboot = window.Jarboot;
  var COMMANDS = ['cat', 'ls', 'cd', 'pwd', 'sh'];

  Jarboot.registerPlugin('shell-plugin', {
    template: [
      '<div class="jp-np">',
      '  <header class="jp-np-hero">',
      '    <div>',
      '      <p class="jp-np-eyebrow">{{ t(\'eyebrow\', \'agent plugin\') }}</p>',
      '      <h1>{{ t(\'title\', \'Jarboot shell 插件\') }}</h1>',
      '      <p class="jp-np-lead">{{ t(\'lead\') }}</p>',
      '    </div>',
      '    <span class="jp-np-badge">{{ t(\'badge\', \'agent\') }}</span>',
      '  </header>',
      '  <section class="jp-np-card">',
      '    <h2>{{ t(\'types.title\', \'插件类型\') }}</h2>',
      '    <div class="jp-np-types">',
      '      <div class="jp-np-type"><b>agent</b><span>{{ t(\'types.agent\') }}</span></div>',
      '      <div class="jp-np-type"><b>server</b><span>{{ t(\'types.server\') }}</span></div>',
      '    </div>',
      '  </section>',
      '  <section class="jp-np-card">',
      '    <h2>{{ t(\'commands.title\', \'当前插件扩充的调试命令\') }}</h2>',
      '    <ul class="jp-np-cmds">',
      '      <li v-for="cmd in commands" :key="cmd"><code>{{ cmd }}</code><p v-html="t(\'commands.\' + cmd)"></p></li>',
      '    </ul>',
      '  </section>',
      '  <p class="jp-np-note" v-html="t(\'note\')"></p>',
      '</div>',
    ].join('\n'),
    setup: function () {
      var messages = Jarboot.usePluginMessages('shell-plugin');
      return { t: messages.t, commands: COMMANDS };
    },
  });
})();
