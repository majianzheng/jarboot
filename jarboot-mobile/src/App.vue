<template>
  <van-config-provider :theme="theme" :theme-vars="baseVars" :theme-vars-dark="darkVars" :theme-vars-light="lightVars">
    <router-view v-slot="{ Component, route }">
      <keep-alive :include="cached">
        <component :is="Component" :key="route.path" />
      </keep-alive>
    </router-view>
  </van-config-provider>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import { showToast } from 'vant';
import { useAppStore } from '@/stores/app';
import { ws } from '@/common/ws';
import { MsgEvent } from '@/types';
import { NotifyType, parseNotice } from '@/common/notice';

const app = useAppStore();
const cached = ['ServicesPage', 'AssistantPage', 'PluginsPage', 'MinePage'];

const baseVars = {
  primaryColor: '#4f6ef7',
  successColor: '#10b981',
  dangerColor: '#ef4444',
  warningColor: '#f59e0b',
  fontFamily: `-apple-system, BlinkMacSystemFont, 'SF Pro Text', 'Helvetica Neue', 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', sans-serif`,
  buttonDefaultBorderRadius: '14px',
  buttonRoundBorderRadius: '999px',
  buttonNormalFontSize: '15px',
  cellHorizontalPadding: '16px',
  cellVerticalPadding: '13px',
  cellFontSize: '15px',
  cellLabelFontSize: '12px',
  cellGroupInsetPadding: '0 16px',
  cellGroupTitleFontSize: '14px',
  radiusMd: '12px',
  radiusLg: '18px',
  popupRoundBorderRadius: '22px',
  actionSheetItemFontsize: '16px',
  toastDefaultPadding: '14px 20px',
  dialogBorderRadius: '20px',
  dialogHeaderFontWeight: '700',
  dialogFontSize: '15px',
  tagBorderRadius: '999px',
  fieldInputTextColor: 'var(--jb-text)',
  fieldPlaceholderTextColor: 'var(--jb-input-ph)',
  navBarTitleFontSize: '17px',
  navBarIconColor: 'var(--jb-text)',
  navBarTextColor: 'var(--jb-text)',
  navBarBackground: 'transparent',
  tabbarBackground: 'var(--jb-card-bg)',
  tabbarItemActiveColor: 'var(--jb-brand)',
  tabbarItemTextColor: 'var(--jb-text-3)',
};

const lightVars = {
  background: '#f2f4f9',
  background2: '#ffffff',
  background3: '#ffffff',
  textColor: '#1b2430',
  textColor2: '#5f6b7a',
  textColor3: '#9aa3b2',
  borderColor: '#e9edf3',
  cellBackground: '#ffffff',
  cellTextColor: '#1b2430',
  cellLabelColor: '#9aa3b2',
  cellValueColor: '#5f6b7a',
  cellBorderColor: '#e9edf3',
  cellRightIconColor: '#c0c7d1',
  cellGroupBackgroundColor: '#ffffff',
  cellGroupTitleColor: '#9aa3b2',
  actionSheetItemBackground: '#ffffff',
  actionSheetCancelTextColor: '#5f6b7a',
  popupBackground: '#ffffff',
  cardBackgroundColor: '#ffffff',
  searchBackgroundColor: '#eef1f6',
};

const darkVars = {
  background: '#0e1320',
  background2: '#182032',
  background3: '#1e2740',
  textColor: '#e8ecf3',
  textColor2: '#a3adbf',
  textColor3: '#6f7a8e',
  borderColor: '#263046',
  cellBackground: '#182032',
  cellTextColor: '#e8ecf3',
  cellLabelColor: '#6f7a8e',
  cellValueColor: '#a3adbf',
  cellBorderColor: '#263046',
  cellRightIconColor: '#4b566d',
  cellGroupBackgroundColor: '#182032',
  cellGroupTitleColor: '#6f7a8e',
  actionSheetItemBackground: '#182032',
  actionSheetCancelTextColor: '#a3adbf',
  popupBackground: '#182032',
  cardBackgroundColor: '#182032',
  searchBackgroundColor: '#222c44',
  primaryColor: '#6f8bff',
  navBarBackground: 'transparent',
  tabbarBackground: '#182032',
};

const theme = computed(() => (app.dark ? 'dark' : 'light'));

// 全局 NOTICE（sid 为空）：后端的异步结果/拒绝提示，例如「服务x正在停止」「x 正在运行，请先停止再导入！」。
// 之前只有控制台页处理 NOTICE，其它页面这类消息被静默丢弃，用户只看到"指令已发送"。
// 带 sid 的 NOTICE 仍由各页面自己处理（控制台），这里只兜底全局消息。
ws.on(MsgEvent.NOTICE, data => {
  if (data.sid) return;
  const notice = parseNotice(data.body);
  if (notice.type !== NotifyType.INFO && notice.type !== NotifyType.WARN && notice.type !== NotifyType.ERROR) return;
  if (!notice.message) return;
  const fail = !notice.success || notice.type === NotifyType.ERROR;
  showToast({ type: fail ? 'fail' : 'text', message: notice.message, wordBreak: 'break-word' });
});
</script>
