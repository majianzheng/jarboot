<template>
  <section class="mchart">
    <div class="mchart__head">
      <span class="mchart__title">{{ title }}</span>
      <span v-if="hint" class="mchart__hint">{{ hint }}</span>
    </div>
    <div v-if="empty" ref="emptyEl" class="mchart__empty" :style="{ height }">{{ emptyText }}</div>
    <div v-else ref="canvasEl" class="mchart__canvas" :style="{ height }"></div>
  </section>
</template>

<script lang="ts">
/** 一条折线：name 为图例文案，data 为 [时间戳ms, 数值]（数值为 null 时折线断开） */
export interface MonitorChartSeries {
  name: string;
  data: [number, number | null][];
  /** CSS 变量名（如 --jb-brand）或任意合法颜色值；缺省按调色板顺序取 */
  color?: string;
}
</script>

<script setup lang="ts">
import { nextTick, onActivated, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import * as echarts from 'echarts/core';
import { LineChart, type LineSeriesOption } from 'echarts/charts';
import { GridComponent, LegendComponent, TooltipComponent, type GridComponentOption, type LegendComponentOption, type TooltipComponentOption } from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';
import type { ComposeOption, EChartsType } from 'echarts/core';
import { useAppStore } from '@/stores/app';

// 按需注册，避免整包引入 echarts
echarts.use([LineChart, GridComponent, TooltipComponent, LegendComponent, CanvasRenderer]);
type ChartOption = ComposeOption<LineSeriesOption | GridComponentOption | TooltipComponentOption | LegendComponentOption>;

const props = withDefaults(
  defineProps<{
    title: string;
    hint?: string;
    series?: MonitorChartSeries[];
    /** 纵轴/提示单位 */
    unit?: string;
    height?: string;
    /** 无数据时不画图，只显示一条灰色提示 */
    empty?: boolean;
    emptyText?: string;
  }>(),
  { hint: '', series: () => [], unit: '%', height: '180px', empty: false, emptyText: '' },
);

const app = useAppStore();
const canvasEl = ref<HTMLDivElement | null>(null);
const emptyEl = ref<HTMLDivElement | null>(null);
let chart: EChartsType | null = null;
let observer: ResizeObserver | null = null;

function pad(n: number) {
  return String(n).padStart(2, '0');
}
function fmtClock(ts: number) {
  const d = new Date(ts);
  return Number.isNaN(d.getTime()) ? '' : `${pad(d.getHours())}:${pad(d.getMinutes())}`;
}
function fmtFull(ts: number) {
  const d = new Date(ts);
  return Number.isNaN(d.getTime()) ? '' : `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
}

/** 从当前组件读取主题 CSS 变量（随 html.dark 切换），读不到时回退到内置色 */
function cssColor(name: string, fallback: string) {
  const el = canvasEl.value || emptyEl.value;
  const v = el ? getComputedStyle(el).getPropertyValue(name).trim() : '';
  return v || fallback;
}
function resolveColor(spec?: string, fallback = '') {
  if (!spec) return fallback;
  return spec.startsWith('--') ? cssColor(spec, fallback) : spec;
}
/** #rgb / #rrggbb → rgba；其它写法原样返回 */
function withAlpha(color: string, alpha: number) {
  const m = /^#([0-9a-f]{3}|[0-9a-f]{6})$/i.exec(color);
  if (!m) return color;
  let h = m[1];
  if (h.length === 3) h = h.split('').map(c => c + c).join('');
  const n = parseInt(h, 16);
  return `rgba(${(n >> 16) & 255}, ${(n >> 8) & 255}, ${n & 255}, ${alpha})`;
}
function round2(v: number) {
  return Math.round(v * 100) / 100;
}

function buildOption(): ChartOption {
  const text = cssColor('--jb-text', '#1b2430');
  const text2 = cssColor('--jb-text-2', '#5f6b7a');
  const text3 = cssColor('--jb-text-3', '#9aa3b2');
  const line = cssColor('--jb-line', '#e9edf3');
  const cardBg = cssColor('--jb-card-bg', '#ffffff');
  const palette = [cssColor('--jb-brand', '#4f6ef7'), cssColor('--jb-brand-2', '#22c1c3'), cssColor('--jb-ok', '#10b981'), cssColor('--jb-warn', '#f59e0b')];
  const unit = props.unit;

  const series: LineSeriesOption[] = props.series.map((s, i) => {
    const color = resolveColor(s.color, palette[i % palette.length]);
    return {
      name: s.name,
      type: 'line',
      smooth: 0.3,
      showSymbol: false,
      data: s.data,
      lineStyle: { width: 1.5, color },
      itemStyle: { color },
      emphasis: { focus: 'series' },
      areaStyle: {
        color: {
          type: 'linear',
          x: 0,
          y: 0,
          x2: 0,
          y2: 1,
          colorStops: [
            { offset: 0, color: withAlpha(color, 0.22) },
            { offset: 1, color: withAlpha(color, 0.02) },
          ],
        },
      },
    };
  });

  return {
    animationDuration: 300,
    color: palette,
    grid: { left: 8, right: 12, top: 30, bottom: 4, containLabel: true },
    legend: {
      top: 0,
      left: 0,
      icon: 'roundRect',
      itemWidth: 12,
      itemHeight: 4,
      itemGap: 12,
      textStyle: { fontSize: 11, color: text2 },
    },
    tooltip: {
      trigger: 'axis',
      confine: true,
      backgroundColor: cardBg,
      borderColor: line,
      padding: [8, 12],
      textStyle: { color: text, fontSize: 12 },
      axisPointer: { type: 'line', lineStyle: { color: text3, width: 1, type: 'dashed' } },
      formatter: (params: unknown) => {
        const list = (Array.isArray(params) ? params : [params]) as { axisValue?: number; value?: [number, number]; marker?: string; seriesName?: string; color?: string }[];
        if (!list.length) return '';
        const ts = list[0].value?.[0] ?? list[0].axisValue ?? 0;
        const rows = list
          .map(p => `${p.marker || ''}${p.seriesName || ''}<b style="float:right;margin-left:16px;font-variant-numeric:tabular-nums">${p.value?.[1] ?? '—'}${unit}</b>`)
          .join('<br/>');
        return `<div style="font-size:11px;opacity:.7;margin-bottom:4px">${fmtFull(ts)}</div>${rows}`;
      },
    },
    xAxis: {
      type: 'time',
      axisLine: { lineStyle: { color: line } },
      axisTick: { show: false },
      axisLabel: { color: text3, fontSize: 10, hideOverlap: true, formatter: (v: number) => fmtClock(v) },
      splitLine: { show: false },
    },
    yAxis: {
      type: 'value',
      min: 0,
      max: 100,
      interval: 25,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: { color: text3, fontSize: 10, formatter: `{value}${unit}` },
      splitLine: { lineStyle: { color: line, type: 'dashed' } },
    },
    series,
  };
}

function disposeChart() {
  observer?.disconnect();
  observer = null;
  chart?.dispose();
  chart = null;
}

function render() {
  const el = canvasEl.value;
  if (!el) {
    // 空数据时模板把画布换成了提示文案，旧实例绑着已移除的 DOM，需要释放
    if (chart) disposeChart();
    return;
  }
  if (!chart) {
    chart = echarts.init(el);
    observer = new ResizeObserver(() => chart?.resize());
    observer.observe(el);
  }
  chart.setOption(buildOption(), true);
}

function resize() {
  chart?.resize();
}

watch(canvasEl, el => {
  if (!el) disposeChart();
  else nextTick(render);
});
// 父组件每次重拉历史都会给出新的 series 数组，浅监听即可
watch(() => props.series, () => nextTick(render));
watch(() => [props.empty, props.unit], () => nextTick(render));
// 明暗切换：CSS 变量变了，重建一次配置即可
watch(() => app.dark, () => nextTick(render));

onMounted(() => {
  window.addEventListener('resize', resize);
  nextTick(render);
});
onActivated(() => nextTick(resize));
onBeforeUnmount(() => {
  window.removeEventListener('resize', resize);
  disposeChart();
});

defineOptions({ name: 'MonitorChart' });
</script>

<style scoped>
.mchart {
  margin: 0 16px;
  padding: 16px 16px 10px;
  border-radius: 18px;
  background: var(--jb-card-bg);
  box-shadow: var(--jb-shadow);
}
.mchart__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}
.mchart__title {
  font-size: 15px;
  font-weight: 700;
  color: var(--jb-text);
}
.mchart__hint {
  font-size: 12px;
  color: var(--jb-text-3);
  text-align: right;
}
.mchart__canvas {
  width: 100%;
}
.mchart__empty {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  color: var(--jb-text-3);
  background: var(--jb-card-bg-2);
  border-radius: 12px;
}
</style>
