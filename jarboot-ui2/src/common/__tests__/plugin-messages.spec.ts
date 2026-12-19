import { describe, expect, it } from 'vitest';
import { lookupPluginMessage } from '@/common/plugin-messages';
import { PLUGIN_PAGE_ENTRY, mergePluginMessagesDeep, pluginAssetUrl, validateMessages } from '@/common/plugin-assets';

describe('lookupPluginMessage', () => {
  it('resolves nested keys', () => {
    const messages = { info: { title: '插件信息', refresh: '刷新' } };
    expect(lookupPluginMessage(messages, 'info.title')).toBe('插件信息');
    expect(lookupPluginMessage(messages, 'info.nope')).toBeUndefined();
    expect(lookupPluginMessage(messages, 'nope.title')).toBeUndefined();
  });

  it('resolves flat keys containing dots as a whole (mcp-plugin style)', () => {
    const messages = { 'section.endpoint.title': '接入方式', section: { tools: { title: '可用工具' } } };
    expect(lookupPluginMessage(messages, 'section.endpoint.title')).toBe('接入方式');
    expect(lookupPluginMessage(messages, 'section.tools.title')).toBe('可用工具');
  });

  it('is safe on non-object input', () => {
    expect(lookupPluginMessage(undefined, 'a')).toBeUndefined();
    expect(lookupPluginMessage('str', 'a')).toBeUndefined();
  });
});

describe('plugin assets', () => {
  it('merges plugin messages with the host winning on conflicts', () => {
    expect(
      mergePluginMessagesDeep(
        { a: 'host', nested: { x: 'host', y: 'host' } },
        { a: 'plugin', nested: { x: 'plugin', z: 'plugin' }, b: 'plugin' }
      )
    ).toEqual({
      a: 'host',
      nested: { x: 'host', y: 'host', z: 'plugin' },
      b: 'plugin',
    });
  });

  it('validates i18n resources', () => {
    expect(validateMessages({ a: 'x', b: { c: 'y' } })).toEqual([]);
    expect(validateMessages({ a: 1, b: [1] })).toHaveLength(2);
  });

  it('builds the page script / style url under fe/{dir}', () => {
    expect(PLUGIN_PAGE_ENTRY).toBe('index.js');
    expect(pluginAssetUrl('develop-help-plugin', 'index.js')).toMatch(/\/develop-help-plugin\/index\.js$/);
  });
});
