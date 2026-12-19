import type { ITheme } from '@xterm/xterm';

/**
 * 终端配色：浅色主题用纸白底 + 柔和 ANSI 色（避免默认亮黄/亮白在白底上看不清），
 * 深色主题用深海军蓝，与页面卡片同色系。
 */
export function termTheme(dark: boolean): ITheme {
  return dark
    ? {
        background: '#121a2c',
        foreground: '#d5dce8',
        cursor: '#7c8ff5',
        selectionBackground: 'rgba(124, 143, 245, 0.35)',
        black: '#3b4252',
        red: '#f87171',
        green: '#34d399',
        yellow: '#fbbf24',
        blue: '#6f8bff',
        magenta: '#c084fc',
        cyan: '#2dd4bf',
        white: '#c8ced9',
        brightBlack: '#6b7688',
        brightRed: '#fca5a5',
        brightGreen: '#6ee7b7',
        brightYellow: '#fde68a',
        brightBlue: '#93a8ff',
        brightMagenta: '#d8b4fe',
        brightCyan: '#5eead4',
        brightWhite: '#eef2f7',
      }
    : {
        background: '#fbfcfe',
        foreground: '#2a3340',
        cursor: '#4f6ef7',
        selectionBackground: 'rgba(79, 110, 247, 0.22)',
        black: '#3b4252',
        red: '#d73a49',
        green: '#22863a',
        yellow: '#b08800',
        blue: '#0366d6',
        magenta: '#a32ea1',
        cyan: '#3192aa',
        white: '#96a0b5',
        brightBlack: '#5c6675',
        brightRed: '#e45353',
        brightGreen: '#28a745',
        brightYellow: '#c99700',
        brightBlue: '#4a8fe7',
        brightMagenta: '#c05bd6',
        brightCyan: '#2b9fbf',
        brightWhite: '#eef2f7',
      };
}
