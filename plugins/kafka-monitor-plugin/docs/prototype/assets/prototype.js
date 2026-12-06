/*
 * Kafka 监控插件原型脚本：纯原生 JS，不依赖构建。
 * 负责：时间窗口联动、节点（数据源）切换、单曲线切换、Topic 下钻、配置页交互。
 */
(function () {
    'use strict';

    var params = new URLSearchParams(window.location.search);

    /* ================= 基础数据 ================= */
    var DAY_END = 14 * 60 + 34; // 当前时间 14:34，单位分钟

    var TOPICS = [
        { key: 'order-events', parts: 12, share: 0.3720, failDay: 0, seed: 1.0 },
        { key: 'payment-callback', parts: 8, share: 0.2452, failDay: 0, seed: 2.3 },
        { key: 'user-behavior', parts: 16, share: 0.2281, failDay: 0, seed: 3.4 },
        { key: 'inventory-sync', parts: 6, share: 0.0989, failDay: 0, seed: 4.2 },
        { key: 'log-collect', parts: 10, share: 0.0461, failDay: 0, seed: 5.1 },
        { key: 'risk-alert', parts: 4, share: 0.0097, failDay: 26, seed: 6.4 }
    ];

    /* 两台机器同一消费者组：分区归属不同，消费量按分区拆分 */
    var NODES = {
        all: { label: '全部节点', long: '全部节点（2 台汇总）' },
        'node-1': { label: 'node-1', long: 'node-1 · 10.20.8.31', host: '10.20.8.31', produce: 0.55 },
        'node-2': { label: 'node-2', long: 'node-2 · 10.20.8.42', host: '10.20.8.42', produce: 0.45 }
    };

    /* 每个 Topic 的分区在 node-1 / node-2 之间的归属（示例） */
    var NODE_SPLIT = {
        'order-events': [7, 5],
        'payment-callback': [5, 3],
        'user-behavior': [9, 7],
        'inventory-sync': [3, 3],
        'log-collect': [6, 4],
        'risk-alert': [3, 1]
    };

    var RANGES = {
        hour: { key: 'hour', label: '近 1 小时', minutes: 60 },
        six: { key: 'six', label: '近 6 小时', minutes: 360 },
        today: { key: 'today', label: '今日', minutes: DAY_END }
    };

    var rangeKey = 'hour';
    var seriesMode = params.get('series') === 'consume' ? 'consume' : 'produce';
    var topicKey = params.get('topic') || 'order-events';
    if (!TOPICS.some(function (item) { return item.key === topicKey; })) {
        topicKey = 'order-events';
    }
    var nodeKey = params.get('node') || 'all';
    if (!NODES[nodeKey]) {
        nodeKey = 'all';
    }

    function topicMeta() {
        return TOPICS.filter(function (item) { return item.key === topicKey; })[0];
    }

    function produceFactor(node) {
        return node === 'all' ? 1 : NODES[node].produce;
    }

    function consumeShare(topic, node) {
        if (node === 'all') {
            return 1;
        }
        var split = NODE_SPLIT[topic];
        var total = split[0] + split[1];
        return (node === 'node-1' ? split[0] : split[1]) / total;
    }

    function aggregateConsumeShare(node) {
        if (node === 'all') {
            return 1;
        }
        return TOPICS.reduce(function (sum, topic) {
            return sum + topic.share * consumeShare(topic.key, node);
        }, 0);
    }

    function ownedPartitions(topic, node) {
        var split = NODE_SPLIT[topic];
        if (node === 'all') {
            return split[0] + split[1];
        }
        return node === 'node-1' ? split[0] : split[1];
    }

    /* ================= 数据生成（模拟分钟级入库结果） ================= */
    function baseMinute(minute) {
        if (minute < 0) {
            return 0;
        }
        return 1380
            + 380 * Math.sin(minute / 97 + 0.6)
            + 160 * Math.sin(minute / 19 + 1.1)
            + 70 * Math.sin(minute / 5.3 + 2.0);
    }

    function minuteProduce(minute, share) {
        return Math.max(0, Math.round(baseMinute(minute) * share));
    }

    function minuteConsume(minute, share) {
        return Math.max(0, Math.round(baseMinute(minute - 1) * share * 0.985));
    }

    function pad(value) {
        return value < 10 ? '0' + value : String(value);
    }

    function clockAt(value) {
        var total = Math.round(value);
        var hour = Math.floor(total / 60) % 24;
        var minute = ((total % 60) + 60) % 60;
        return pad(hour) + ':' + pad(minute);
    }

    function fmt(value) {
        return Math.round(value).toLocaleString('en-US');
    }

    function fmt1(value) {
        return value.toFixed(1);
    }

    function buildWindow(range, share, node, topic) {
        var start = DAY_END - range.minutes;
        var buckets = range.minutes; // 每分钟一个采样点
        var pFactor = produceFactor(node);
        var cFactor = node === 'all'
            ? 1
            : (topic ? consumeShare(topic, node) : aggregateConsumeShare(node));
        var produce = new Array(buckets).fill(0);
        var consume = new Array(buckets).fill(0);

        for (var minute = start; minute < DAY_END; minute++) {
            var index = minute - start;
            produce[index] += Math.round(minuteProduce(minute, share) * pFactor);
            consume[index] += Math.round(minuteConsume(minute, share) * cFactor);
        }

        var labels = [];
        for (var i = 0; i < buckets; i++) {
            labels.push(clockAt(start + i + 1));
        }

        return {
            start: start,
            step: 1,
            stepSec: 60,
            produce: produce,
            consume: consume,
            produceSum: produce.reduce(function (a, b) { return a + b; }, 0),
            consumeSum: consume.reduce(function (a, b) { return a + b; }, 0),
            labels: labels
        };
    }

    function windowSum(share, endMinute, minutes, factor) {
        var total = 0;
        for (var minute = endMinute - minutes; minute < endMinute; minute++) {
            if (minute >= 0) {
                total += Math.round(minuteProduce(minute, share) * factor);
            }
        }
        return total;
    }

    function niceScale(maxValue) {
        var target = Math.max(maxValue * 1.18, 4);
        var steps = [1, 2, 5, 10, 20, 25, 50, 100, 200, 500, 1000];
        var step = steps[steps.length - 1];
        for (var i = 0; i < steps.length; i++) {
            if (target / steps[i] <= 4.2) {
                step = steps[i];
                break;
            }
        }
        return { maxY: Math.ceil(target / step) * step, step: step };
    }

    function hintText() {
        return '每分钟一个采样点 · 速率 = 该分钟增量 ÷ 60 秒';
    }

    /* ================= 曲线渲染 ================= */
    function smoothPath(points) {
        var d = 'M ' + points[0].x + ' ' + points[0].y;
        for (var i = 0; i < points.length - 1; i++) {
            var p0 = points[i - 1] || points[i];
            var p1 = points[i];
            var p2 = points[i + 1];
            var p3 = points[i + 2] || p2;
            d += ' C '
                + (p1.x + (p2.x - p0.x) / 6).toFixed(2) + ' ' + (p1.y + (p2.y - p0.y) / 6).toFixed(2) + ', '
                + (p2.x - (p3.x - p1.x) / 6).toFixed(2) + ' ' + (p2.y - (p3.y - p1.y) / 6).toFixed(2) + ', '
                + p2.x.toFixed(2) + ' ' + p2.y.toFixed(2);
        }
        return d;
    }

    function renderChart(element, rates, labels, suffix, colorA, colorB) {
        if (!element) {
            return;
        }
        var W = 1000;
        var H = 300;
        var pad = { left: 46, right: 18, top: 20, bottom: 30 };
        var plotW = W - pad.left - pad.right;
        var plotH = H - pad.top - pad.bottom;
        var baseline = pad.top + plotH;
        var maxRate = Math.max.apply(null, rates);
        var scale = niceScale(maxRate);
        var count = rates.length;

        function px(index) {
            return pad.left + index * plotW / (count - 1);
        }

        function py(value) {
            return pad.top + (1 - value / scale.maxY) * plotH;
        }

        var points = rates.map(function (value, index) {
            return { x: px(index), y: py(value) };
        });
        var line = smoothPath(points);
        var area = line
            + ' L ' + points[count - 1].x.toFixed(2) + ' ' + baseline
            + ' L ' + points[0].x.toFixed(2) + ' ' + baseline + ' Z';

        var svg = [];
        svg.push('<svg viewBox="0 0 ' + W + ' ' + H + '" role="img" aria-label="速率曲线">');
        svg.push('<defs>');
        svg.push('<linearGradient id="area-' + suffix + '" x1="0" y1="0" x2="0" y2="1">'
            + '<stop offset="0%" stop-color="' + colorA + '" stop-opacity="0.32"/>'
            + '<stop offset="60%" stop-color="' + colorA + '" stop-opacity="0.08"/>'
            + '<stop offset="100%" stop-color="' + colorA + '" stop-opacity="0"/>'
            + '</linearGradient>');
        svg.push('<linearGradient id="line-' + suffix + '" x1="0" y1="0" x2="1" y2="0">'
            + '<stop offset="0%" stop-color="' + colorA + '"/>'
            + '<stop offset="100%" stop-color="' + colorB + '"/>'
            + '</linearGradient>');
        svg.push('</defs>');

        for (var value = 0; value <= scale.maxY + 0.001; value += scale.step) {
            var gridY = py(value);
            svg.push('<line x1="' + pad.left + '" y1="' + gridY + '" x2="' + (W - pad.right) + '" y2="' + gridY
                + '" stroke="var(--jb-chart-grid)" stroke-width="1" stroke-dasharray="3 5"/>');
            svg.push('<text x="' + (pad.left - 12) + '" y="' + (gridY + 4)
                + '" text-anchor="end" font-size="10.5" fill="var(--jb-text-3)" font-family="var(--jb-mono)">'
                + Math.round(value) + '</text>');
        }

        var labelStep = Math.max(1, Math.ceil(count / 6));
        for (var t = 0; t < count; t += labelStep) {
            svg.push('<text x="' + px(t) + '" y="' + (H - 6)
                + '" text-anchor="middle" font-size="10.5" fill="var(--jb-text-3)" font-family="var(--jb-mono)">'
                + labels[t] + '</text>');
        }
        if ((count - 1) % labelStep !== 0) {
            svg.push('<text x="' + (px(count - 1) - 2) + '" y="' + (H - 6)
                + '" text-anchor="end" font-size="10.5" fill="var(--jb-text-3)" font-family="var(--jb-mono)">'
                + labels[count - 1] + '</text>');
        }

        svg.push('<path d="' + area + '" fill="url(#area-' + suffix + ')"/>');
        svg.push('<path d="' + line + '" fill="none" stroke="url(#line-' + suffix + ')" stroke-width="2.4"'
            + ' stroke-linecap="round" stroke-linejoin="round"/>');

        var peakIndex = rates.indexOf(maxRate);
        var peakX = px(peakIndex);
        var peakY = py(maxRate);
        svg.push('<line x1="' + peakX + '" y1="' + (peakY + 10) + '" x2="' + peakX + '" y2="' + baseline
            + '" stroke="' + colorA + '" stroke-width="1" stroke-dasharray="3 4" opacity="0.45"/>');
        svg.push('<circle cx="' + peakX + '" cy="' + peakY + '" r="4.4" fill="var(--jb-panel)"'
            + ' stroke="' + colorA + '" stroke-width="2.4"/>');

        var tipW = 132;
        var tipH = 40;
        var tipX = Math.min(Math.max(peakX - tipW / 2, pad.left), W - pad.right - tipW);
        var tipY = Math.max(4, peakY - tipH - 14);
        svg.push('<rect x="' + tipX + '" y="' + tipY + '" width="' + tipW + '" height="' + tipH
            + '" rx="8" fill="var(--jb-panel)" stroke="var(--jb-line)"/>');
        svg.push('<text x="' + (tipX + 12) + '" y="' + (tipY + 16)
            + '" font-size="10.5" fill="var(--jb-text-3)" font-family="var(--jb-mono)">' + labels[peakIndex] + '</text>');
        svg.push('<text x="' + (tipX + 12) + '" y="' + (tipY + 31)
            + '" font-size="12" fill="var(--jb-text)" font-family="var(--jb-mono)" font-weight="600">'
            + fmt1(maxRate) + ' <tspan font-size="10" fill="var(--jb-text-3)" font-weight="400">条/秒</tspan></text>');

        var lastX = points[count - 1].x;
        var lastY = points[count - 1].y;
        svg.push('<circle cx="' + lastX + '" cy="' + lastY + '" r="7" fill="' + colorA + '" opacity="0.16"/>');
        svg.push('<circle cx="' + lastX + '" cy="' + lastY + '" r="3.4" fill="' + colorA + '"'
            + ' stroke="var(--jb-panel)" stroke-width="1.6"/>');

        svg.push('</svg>');
        element.innerHTML = svg.join('');
    }

    /* ================= KPI ================= */
    var ICONS = {
        up: '<path d="M12 19V5"/><path d="M6 11l6-6 6 6"/>',
        down: '<path d="M12 5v14"/><path d="M6 13l6 6 6-6"/>',
        activity: '<path d="M4 17l5-6 4 3 7-8"/>',
        delay: '<path d="M12 8v5l3 2"/><circle cx="12" cy="12" r="8"/>',
        panel: '<path d="M4 6h16v12H4z"/><path d="M8 10h8"/><path d="M8 14h5"/>',
        server: '<rect x="3" y="4" width="18" height="7" rx="2"/><rect x="3" y="13" width="18" height="7" rx="2"/><path d="M7 7.5h.01"/><path d="M7 16.5h.01"/>',
        topic: '<path d="M4 7h16"/><path d="M4 12h10"/><path d="M4 17h13"/>',
        layers: '<path d="M12 3l9 5-9 5-9-5 9-5z"/><path d="M3 13l9 5 9-5"/>',
        group: '<circle cx="9" cy="9" r="3"/><path d="M3 20c0-3.3 2.7-6 6-6s6 2.7 6 6"/><circle cx="17" cy="10" r="2.4"/><path d="M16 15.4c2.7.3 5 2.4 5 5.1"/>'
    };

    function kpiCard(icon, label, valueHtml, subHtml, accent) {
        return '<article class="kpi' + (accent ? ' is-accent' : '') + '">'
            + '<div class="kpi-top">'
            + '<span class="kpi-ico"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9"'
            + ' stroke-linecap="round" stroke-linejoin="round">' + ICONS[icon] + '</svg></span>'
            + '<span class="kpi-label">' + label + '</span>'
            + '</div>'
            + '<div class="kpi-value' + (accent ? ' gradient' : '') + '">' + valueHtml + '</div>'
            + '<div class="kpi-sub">' + subHtml + '</div>'
            + '</article>';
    }

    function renderKpis(container, topic) {
        if (!container) {
            return;
        }
        var range = RANGES[rangeKey];
        var share = topic ? topic.share : 1;
        var win = buildWindow(range, share, nodeKey, topic ? topic.key : null);
        var rateNow = win.produce[win.produce.length - 1] / win.stepSec;
        var rateMean = win.produceSum / (range.minutes * 60);
        var ratePeak = Math.max.apply(null, win.produce.map(function (value) { return value / win.stepSec; }));
        var fail = topic
            ? Math.round(topic.failDay * range.minutes / DAY_END * consumeShare(topic.key, nodeKey))
            : Math.round(26 * range.minutes / DAY_END * aggregateConsumeShare(nodeKey));

        var deltaHtml;
        if (win.start === 0) {
            deltaHtml = '00:00 起累计 · ' + range.minutes + ' 分钟';
        } else {
            var prev = windowSum(share, win.start, range.minutes, produceFactor(nodeKey));
            var pct = prev > 0 ? (win.produceSum - prev) / prev * 100 : 0;
            var cls = pct >= 0 ? 'up' : 'down';
            deltaHtml = '<span class="' + cls + '">' + (pct >= 0 ? '+' : '') + pct.toFixed(1) + '%</span> 较上一窗口';
        }

        var cards = [
            kpiCard('up', '生产成功（' + range.label + '）',
                fmt(win.produceSum) + '<span class="unit">条</span>', deltaHtml),
            kpiCard('down', '消费成功（' + range.label + '）',
                fmt(win.consumeSum) + '<span class="unit">条</span>',
                topic
                    ? (nodeKey === 'all'
                        ? '落后生产 <span class="warn">' + fmt(win.produceSum - win.consumeSum) + '</span> 条'
                        : '占全局 <b>' + (consumeShare(topic.key, nodeKey) * 100).toFixed(1) + '%</b> · 负责 '
                            + ownedPartitions(topic.key, nodeKey) + '/' + topic.parts + ' 分区')
                    : (nodeKey === 'all'
                        ? '落后生产 <span class="warn">' + fmt(win.produceSum - win.consumeSum) + '</span> 条'
                        : '占全部节点 <b>' + (aggregateConsumeShare(nodeKey) * 100).toFixed(1) + '%</b>')),
            kpiCard('activity', '当前生产速率',
                fmt1(rateNow) + '<span class="unit">条/秒</span>',
                '均值 <b>' + fmt1(rateMean) + '</b> · 峰值 <b>' + fmt1(ratePeak) + '</b>', true)
        ];

        if (topic) {
            if (nodeKey === 'all') {
                cards.push(kpiCard('delay', '消费延迟',
                    fmt(win.produceSum - win.consumeSum) + '<span class="unit">条</span>',
                    '失败 <span class="' + (fail ? 'warn' : 'ok') + '">' + fail + '</span> 条 · ' + topic.parts + ' 分区'));
            } else {
                cards.push(kpiCard('delay', '负责分区',
                    ownedPartitions(topic.key, nodeKey) + '<span class="unit">/ ' + topic.parts + ' 分区</span>',
                    '消费占比 <b>' + (consumeShare(topic.key, nodeKey) * 100).toFixed(1) + '%</b> · 消费 '
                        + fmt(win.consumeSum) + ' 条'));
            }
        } else {
            cards.push(kpiCard('panel', '采集状态',
                '<span class="ok">正常</span>',
                '3 个目录监听中 · 延迟 <span class="warn">16 秒</span>'));
        }

        container.innerHTML = cards.join('');
    }

    /* ================= 公共渲染 ================= */
    var viewOverview = document.getElementById('view-overview');
    var viewConfig = document.getElementById('view-config');
    var viewTopic = document.getElementById('view-topic');
    var viewAdmin = document.getElementById('view-admin');
    var chartEl = document.getElementById('chart');
    var chartTopicEl = document.getElementById('chart-topic');

    function seriesColors() {
        return seriesMode === 'produce'
            ? ['#7c5cff', '#34d3ff']
            : ['#2ec9e0', '#4be3b0'];
    }

    function setStats(scope, rates) {
        if (!scope) {
            return;
        }
        var current = rates[rates.length - 1];
        var mean = rates.reduce(function (a, b) { return a + b; }, 0) / rates.length;
        var peak = Math.max.apply(null, rates);
        var map = { current: current, mean: mean, peak: peak };
        Array.prototype.forEach.call(scope.querySelectorAll('[data-stat]'), function (el) {
            var value = map[el.getAttribute('data-stat')];
            el.textContent = fmt1(value);
        });
    }

    function sparkline(seed, danger) {
        var width = 92;
        var height = 26;
        var count = 24;
        var values = [];
        for (var i = 0; i < count; i++) {
            values.push(Math.min(1, Math.max(0.08, 0.5
                + 0.24 * Math.sin(i / 3.1 + seed)
                + 0.14 * Math.sin(i / 1.4 + seed * 2)
                + 0.07 * Math.sin(i * 1.9 + seed))));
        }
        var points = values.map(function (value, index) {
            return { x: index * width / (count - 1), y: height - 3 - value * (height - 6) };
        });
        var color = danger ? 'var(--jb-danger)' : 'var(--jb-brand-2)';
        return '<svg viewBox="0 0 ' + width + ' ' + height + '" preserveAspectRatio="none">'
            + '<path d="' + smoothPath(points) + '" fill="none" stroke="' + color + '" stroke-width="1.6"'
            + ' stroke-linecap="round" opacity="' + (danger ? '0.9' : '0.75') + '"/></svg>';
    }

    function initials(name) {
        if (name.indexOf('__') === 0) {
            return 'CO';
        }
        var parts = name.split('-');
        return parts.length > 1
            ? (parts[0].charAt(0) + parts[1].charAt(0)).toUpperCase()
            : name.slice(0, 2).toUpperCase();
    }

    /* ================= 概览 ================= */
    function renderOverview() {
        var range = RANGES[rangeKey];
        var win = buildWindow(range, 1, nodeKey, null);
        var rates = (seriesMode === 'produce' ? win.produce : win.consume).map(function (value) {
            return value / win.stepSec;
        });
        var colors = seriesColors();

        renderKpis(document.getElementById('kpis-overview'), null);
        renderChart(chartEl, rates, win.labels, 'overview', colors[0], colors[1]);
        setStats(viewOverview, rates);

        var hint = document.getElementById('window-hint');
        if (hint) {
            hint.textContent = '统计窗口 ' + clockAt(win.start) + ' – ' + clockAt(DAY_END)
                + ' · ' + range.minutes + ' 个采样点 · ' + NODES[nodeKey].label;
        }
        var note = document.getElementById('note-overview');
        if (note) {
            note.innerHTML = '数据源：<b>stats-2026-12-04.json</b> · 视角 <b>' + NODES[nodeKey].label
                + '</b> · 入库时间 14:31:56';
        }
        var chartHint = document.getElementById('chart-hint-overview');
        if (chartHint) {
            chartHint.textContent = hintText();
        }

        var body = document.getElementById('topic-body');
        var allWin = buildWindow(range, 1, 'all', null);
        var rows = TOPICS.map(function (topic) {
            var produce = Math.round(allWin.produceSum * topic.share * produceFactor(nodeKey));
            var consume = Math.round(allWin.consumeSum * topic.share * consumeShare(topic.key, nodeKey));
            var fail = Math.round(topic.failDay * range.minutes / DAY_END * consumeShare(topic.key, nodeKey));
            var prate = produce / (range.minutes * 60);
            var crate = consume / (range.minutes * 60);
            return '<tr>'
                + '<td><div class="topic">'
                + '<span class="topic-ico">' + initials(topic.key) + '</span>'
                + '<a class="topic-name" href="?theme=' + (document.documentElement.getAttribute('data-theme') || 'dark')
                + '&topic=' + topic.key + '" data-topic="' + topic.key + '">' + topic.key + '</a>'
                + '<span class="topic-tag">' + topic.parts + ' 分区</span>'
                + '</div></td>'
                + '<td class="num">' + fmt(produce) + '</td>'
                + '<td class="num muted">' + fmt(consume) + '</td>'
                + '<td class="rate">' + fmt1(prate) + '<i>条/s</i></td>'
                + '<td class="rate"><span class="num muted">' + fmt1(crate) + '</span><i>条/s</i></td>'
                + '<td class="fail' + (fail ? ' has' : '') + '">' + (fail || '—') + '</td>'
                + '<td><div class="spark">' + sparkline(topic.seed, fail > 0) + '</div></td>'
                + '<td class="updated">14:34:02</td>'
                + '</tr>';
        });
        body.innerHTML = rows.join('');

        var totalFail = Math.round(26 * range.minutes / DAY_END * aggregateConsumeShare(nodeKey));
        var totals = {
            produce: fmt(win.produceSum),
            consume: fmt(win.consumeSum),
            prate: fmt1(win.produceSum / (range.minutes * 60)),
            crate: fmt1(win.consumeSum / (range.minutes * 60)),
            fail: String(totalFail)
        };
        Array.prototype.forEach.call(viewOverview.querySelectorAll('[data-total]'), function (el) {
            var key = el.getAttribute('data-total');
            if (key !== 'time') {
                el.textContent = totals[key];
            }
        });
    }

    /* ================= Topic 明细 ================= */
    function partitionRange(topic, node) {
        var split = NODE_SPLIT[topic];
        var start = node === 'node-1' ? 0 : split[0];
        var end = start + (node === 'node-1' ? split[0] : split[1]) - 1;
        return 'P' + start + '–P' + end;
    }

    function renderNodeBar(range, topic) {
        var track = document.getElementById('node-track');
        if (!track) {
            return;
        }
        var split = NODE_SPLIT[topic.key];
        var totalParts = split[0] + split[1];
        track.innerHTML = ['node-1', 'node-2'].map(function (key) {
            var owned = key === 'node-1' ? split[0] : split[1];
            var pct = owned / totalParts * 100;
            var count = buildWindow(range, topic.share, key, topic.key).consumeSum;
            return '<button class="node-seg ' + (key === 'node-1' ? 'n1' : 'n2')
                + (nodeKey === key ? ' is-active' : '') + '" type="button" data-node="' + key + '"'
                + ' style="flex:' + owned + '">'
                + '<span class="node-seg-name">' + key + ' · ' + owned + '/' + totalParts + ' 分区</span>'
                + '<span class="node-seg-stat"><b>' + pct.toFixed(1) + '%</b> · ' + fmt(count) + ' 条</span>'
                + '</button>';
        }).join('');

        Array.prototype.forEach.call(document.querySelectorAll('[data-node="all"]'), function (el) {
            el.classList.toggle('is-active', nodeKey === 'all');
        });
    }

    function renderTopic() {
        var range = RANGES[rangeKey];
        var topic = topicMeta();
        var win = buildWindow(range, topic.share, nodeKey, topic.key);
        var rates = (seriesMode === 'produce' ? win.produce : win.consume).map(function (value) {
            return value / win.stepSec;
        });
        var colors = seriesColors();

        document.getElementById('crumb-topic').textContent = topic.key;
        document.getElementById('topic-name').textContent = topic.key;
        document.getElementById('topic-avatar').textContent = initials(topic.key);
        document.getElementById('topic-parts').textContent = topic.parts + ' 分区';

        var fail = Math.round(topic.failDay * range.minutes / DAY_END * consumeShare(topic.key, nodeKey));
        var state = document.getElementById('topic-state');
        state.textContent = fail > 0 ? '存在失败' : '消费正常';
        state.className = 'state' + (fail > 0 ? ' warn' : '');
        document.getElementById('topic-sub').textContent =
            '统计粒度：单个 Topic · ' + range.label + ' · 视角 ' + NODES[nodeKey].label
            + ' · 页面激活时每 60 秒刷新';

        renderKpis(document.getElementById('kpis-topic'), topic);
        renderChart(chartTopicEl, rates, win.labels, 'topic', colors[0], colors[1]);
        setStats(viewTopic, rates);
        renderNodeBar(range, topic);

        var hint = document.getElementById('window-hint-topic');
        if (hint) {
            hint.textContent = '统计窗口 ' + clockAt(win.start) + ' – ' + clockAt(DAY_END)
                + ' · ' + range.minutes + ' 个采样点';
        }
        var chartHint = document.getElementById('chart-hint-topic');
        if (chartHint) {
            chartHint.textContent = hintText();
        }
        var note = document.getElementById('note-topic');
        if (note) {
            note.innerHTML = '数据源：stats-2026-12-04.json · 已按 Topic 过滤 · 视角 <b>' + NODES[nodeKey].label + '</b>';
        }

        /* 每分钟明细：最近 12 分钟 */
        var rows = [];
        var backlog = 0;
        var firstMinute = DAY_END - 12;
        for (var minute = win.start; minute < firstMinute; minute++) {
            backlog += minuteProduce(minute, topic.share) - minuteConsume(minute, topic.share);
        }
        for (var m = firstMinute; m < DAY_END; m++) {
            var rawProduce = minuteProduce(m, topic.share);
            var rawConsume = minuteConsume(m, topic.share);
            if (nodeKey === 'all') {
                backlog += rawProduce - rawConsume;
            }
            var produce = Math.round(rawProduce * produceFactor(nodeKey));
            var consume = Math.round(rawConsume * (nodeKey === 'all' ? 1 : consumeShare(topic.key, nodeKey)));
            var minuteFail = topic.failDay > 0 && m % 41 === 0 ? 1 : 0;
            var lastCell = nodeKey === 'all'
                ? '<td class="num muted">' + fmt(Math.max(backlog, 0)) + '</td>'
                : '<td class="num muted">' + partitionRange(topic.key, nodeKey) + '</td>';
            rows.push('<tr>'
                + '<td class="updated">' + clockAt(m) + '</td>'
                + '<td class="num">' + fmt(produce) + '</td>'
                + '<td class="num muted">' + fmt(consume) + '</td>'
                + '<td class="rate">' + fmt1(produce / 60) + '<i>条/s</i></td>'
                + '<td class="rate"><span class="num muted">' + fmt1(consume / 60) + '</span><i>条/s</i></td>'
                + '<td class="fail' + (minuteFail ? ' has' : '') + '">' + (minuteFail || '—') + '</td>'
                + lastCell
                + '</tr>');
        }
        document.getElementById('topic-rows').innerHTML = rows.join('');
        document.getElementById('minute-count').textContent = String(rows.length);
        document.getElementById('minute-pager').textContent = '1 / ' + Math.ceil(range.minutes / 12);
        document.getElementById('topic-extra-head').textContent = nodeKey === 'all' ? '消费延迟' : '负责分区';

        var totals = {
            produce: fmt(win.produceSum),
            consume: fmt(win.consumeSum),
            prate: fmt1(win.produceSum / (range.minutes * 60)),
            crate: fmt1(win.consumeSum / (range.minutes * 60)),
            fail: String(fail)
        };
        Array.prototype.forEach.call(viewTopic.querySelectorAll('[data-topic-total]'), function (el) {
            el.textContent = totals[el.getAttribute('data-topic-total')];
        });
        document.getElementById('topic-total-label').textContent = '窗口合计 · ' + range.label;
    }

    /* ================= Kafka Admin ================= */
    var CLUSTERS = [
        {
            key: 'prod-east', name: 'prod-east', env: '生产', status: '健康',
            bootstrap: 'b-1.kafka.prod:9092,b-2.kafka.prod:9092,b-3.kafka.prod:9092',
            version: '3.6.1', clusterId: 'kafka-prod-east-7f2c', controller: 1,
            security: 'SASL_SSL · SCRAM-SHA-512',
            rf: 3,
            topicTotal: 128, partitionTotal: 1536, groupTotal: 24,
            urp: 0, offline: 0, disk: 62,
            brokers: [
                { id: 1, host: '10.20.8.11', rack: 'az-a', leaders: 512, replicas: 1536 },
                { id: 2, host: '10.20.8.12', rack: 'az-b', leaders: 508, replicas: 1536 },
                { id: 3, host: '10.20.8.13', rack: 'az-c', leaders: 516, replicas: 1536 }
            ],
            topics: [
                { name: 'order-events', partitions: 48, rf: 3, retention: '7 天', size: '42.6 GB', policy: 'delete' },
                { name: 'payment-callback', partitions: 24, rf: 3, retention: '7 天', size: '18.4 GB', policy: 'delete' },
                { name: 'user-behavior', partitions: 36, rf: 3, retention: '3 天', size: '26.1 GB', policy: 'delete' },
                { name: 'inventory-sync', partitions: 12, rf: 3, retention: '7 天', size: '6.8 GB', policy: 'compact' },
                { name: 'log-collect', partitions: 24, rf: 3, retention: '1 天', size: '12.3 GB', policy: 'delete' },
                { name: 'risk-alert', partitions: 6, rf: 3, retention: '30 天', size: '1.2 GB', policy: 'delete' },
                { name: '__consumer_offsets', partitions: 50, rf: 3, retention: '7 天', size: '2.1 GB', policy: 'compact', internal: true },
                { name: 'clickstream-raw', partitions: 32, rf: 3, retention: '3 天', size: '31.7 GB', policy: 'delete' },
                { name: 'cdc-orders', partitions: 16, rf: 3, retention: '7 天', size: '9.4 GB', policy: 'compact' },
                { name: 'audit-log', partitions: 8, rf: 3, retention: '90 天', size: '4.2 GB', policy: 'delete' }
            ],
            groups: [
                { name: 'order-service', state: 'Stable', members: 6, topics: 'order-events', lag: 1240, coordinator: 2 },
                { name: 'payment-service', state: 'Stable', members: 4, topics: 'payment-callback', lag: 86, coordinator: 1 },
                { name: 'user-etl', state: 'Stable', members: 8, topics: 'user-behavior, clickstream-raw, order-events, audit-log, inventory-sync', lag: 18342, coordinator: 3 },
                { name: 'risk-engine', state: 'Stable', members: 2, topics: 'risk-alert', lag: 0, coordinator: 2 },
                { name: 'console-consumer-8821', state: 'Empty', members: 0, topics: '—', lag: 0, coordinator: 1 }
            ]
        },
        {
            key: 'prod-west', name: 'prod-west', env: '生产', status: '健康',
            bootstrap: 'b-1.kafka.west:9092,b-2.kafka.west:9092,b-3.kafka.west:9092',
            version: '3.6.1', clusterId: 'kafka-prod-west-2a91', controller: 2,
            security: 'SASL_SSL · SCRAM-SHA-512',
            rf: 3,
            topicTotal: 96, partitionTotal: 1152, groupTotal: 18,
            urp: 0, offline: 0, disk: 58,
            brokers: [
                { id: 1, host: '10.20.9.21', rack: 'az-a', leaders: 384, replicas: 1152 },
                { id: 2, host: '10.20.9.22', rack: 'az-b', leaders: 381, replicas: 1152 },
                { id: 3, host: '10.20.9.23', rack: 'az-c', leaders: 387, replicas: 1152 }
            ],
            topics: [
                { name: 'order-events', partitions: 36, rf: 3, retention: '7 天', size: '33.2 GB', policy: 'delete' },
                { name: 'payment-callback', partitions: 18, rf: 3, retention: '7 天', size: '12.7 GB', policy: 'delete' },
                { name: 'user-behavior', partitions: 24, rf: 3, retention: '3 天', size: '19.5 GB', policy: 'delete' },
                { name: 'inventory-sync', partitions: 12, rf: 3, retention: '7 天', size: '5.1 GB', policy: 'compact' },
                { name: 'log-collect', partitions: 18, rf: 3, retention: '1 天', size: '8.8 GB', policy: 'delete' },
                { name: '__consumer_offsets', partitions: 50, rf: 3, retention: '7 天', size: '1.6 GB', policy: 'compact', internal: true },
                { name: 'audit-log', partitions: 6, rf: 3, retention: '90 天', size: '3.4 GB', policy: 'delete' },
                { name: 'cdc-orders', partitions: 12, rf: 3, retention: '7 天', size: '7.2 GB', policy: 'compact' }
            ],
            groups: [
                { name: 'order-service', state: 'Stable', members: 5, topics: 'order-events', lag: 640, coordinator: 2 },
                { name: 'payment-service', state: 'Stable', members: 3, topics: 'payment-callback', lag: 42, coordinator: 1 },
                { name: 'user-etl', state: 'Stable', members: 6, topics: 'user-behavior, order-events, audit-log', lag: 2301, coordinator: 3 },
                { name: 'report-sink', state: 'Stable', members: 2, topics: 'audit-log', lag: 0, coordinator: 2 }
            ]
        },
        {
            key: 'test', name: 'test', env: '测试', status: '告警',
            bootstrap: '10.20.9.31:9092',
            version: '3.5.2', clusterId: 'kafka-test-5c08', controller: 1,
            security: 'PLAINTEXT',
            rf: 3,
            topicTotal: 22, partitionTotal: 132, groupTotal: 5,
            urp: 3, offline: 0, disk: 41,
            brokers: [
                { id: 1, host: '10.20.9.31', rack: '—', leaders: 132, replicas: 396 }
            ],
            topics: [
                { name: 'order-events-test', partitions: 12, rf: 3, retention: '3 天', size: '2.1 GB', policy: 'delete', status: '副本不足' },
                { name: 'payment-test', partitions: 6, rf: 3, retention: '3 天', size: '860 MB', policy: 'delete', status: '副本不足' },
                { name: 'user-behavior-test', partitions: 8, rf: 3, retention: '1 天', size: '1.4 GB', policy: 'delete' },
                { name: 'inventory-test', partitions: 6, rf: 3, retention: '3 天', size: '310 MB', policy: 'compact' },
                { name: '__consumer_offsets', partitions: 50, rf: 3, retention: '7 天', size: '120 MB', policy: 'compact', internal: true },
                { name: 'mock-events', partitions: 4, rf: 1, retention: '1 天', size: '48 MB', policy: 'delete' }
            ],
            groups: [
                { name: 'order-service-test', state: 'Stable', members: 2, topics: 'order-events-test', lag: 320, coordinator: 1 },
                { name: 'payment-test', state: 'Stable', members: 1, topics: 'payment-test', lag: 12, coordinator: 1 },
                { name: 'mock-consumer', state: 'Empty', members: 0, topics: 'mock-events', lag: 0, coordinator: 1 }
            ]
        }
    ];

    var TOPIC_NAME_POOL = [
        'notification-push', 'search-index', 'recommend-feed', 'coupon-claim', 'flash-sale',
        'settlement-bill', 'refund-flow', 'merchant-sync', 'device-heartbeat', 'trace-span',
        'metric-rollup', 'email-dispatch', 'sms-gateway', 'file-ingest', 'report-daily',
        'report-hourly', 'session-event', 'cart-update', 'stock-deduct', 'price-change'
    ];

    function expandTopics(cluster) {
        if (cluster._allTopics) {
            return cluster._allTopics;
        }
        var list = cluster.topics.slice();
        var usedPartitions = list.reduce(function (sum, topic) { return sum + topic.partitions; }, 0);
        var remaining = Math.max(0, cluster.topicTotal - list.length);
        var budget = Math.max(0, cluster.partitionTotal - usedPartitions);
        var base = remaining ? Math.floor(budget / remaining) : 0;
        var extra = remaining ? budget - base * remaining : 0;
        var retentions = ['1 天', '3 天', '7 天', '7 天', '30 天', '90 天'];
        for (var i = 0; i < remaining; i++) {
            var partitions = base + (i < extra ? 1 : 0);
            list.push({
                name: TOPIC_NAME_POOL[i % TOPIC_NAME_POOL.length] + '-' + ('00' + (i + 1)).slice(-3),
                partitions: partitions,
                rf: cluster.rf,
                retention: retentions[i % retentions.length],
                size: (partitions * 0.34 + (i % 7) * 0.21 + 0.4).toFixed(1) + ' GB',
                policy: i % 9 === 4 ? 'compact' : 'delete'
            });
        }
        cluster._allTopics = list;
        return list;
    }

    function groupTopics(group) {
        if (!group.topics || group.topics === '—') {
            return [];
        }
        return group.topics.split(',').map(function (item) { return item.trim(); }).filter(function (item) {
            return item.length > 0;
        });
    }

    var GROUP_NAME_POOL = [
        'report-sink', 'audit-writer', 'search-indexer', 'cache-warmer', 'billing-sync',
        'fraud-detect', 'email-sender', 'inventory-worker', 'analytics-rollup', 'cdc-shipper',
        'log-forwarder', 'metrics-sink', 'trace-collector', 'alert-dispatcher'
    ];

    function expandGroups(cluster) {
        if (cluster._allGroups) {
            return cluster._allGroups;
        }
        var list = cluster.groups.slice();
        var remaining = Math.max(0, cluster.groupTotal - list.length);
        var topics = expandTopics(cluster).filter(function (topic) { return !topic.internal; });
        var memberCycle = [2, 4, 6, 3, 8, 1];
        for (var i = 0; i < remaining; i++) {
            var empty = i % 11 === 10;
            var first = topics[(i * 3 + 4) % topics.length];
            var second = topics[(i * 5 + 7) % topics.length];
            list.push({
                name: GROUP_NAME_POOL[i % GROUP_NAME_POOL.length] + '-' + ('0' + (i + 2)).slice(-2),
                state: empty ? 'Empty' : 'Stable',
                members: empty ? 0 : memberCycle[i % memberCycle.length],
                topics: empty ? '—' : (i % 4 === 0 ? first.name + ', ' + second.name : first.name),
                lag: empty ? 0 : (i % 9) * 137 + (i % 4) * 260 + 40,
                coordinator: 1 + (i % cluster.brokers.length)
            });
        }
        cluster._allGroups = list;
        return list;
    }

    var clusterKey = params.get('cluster') || 'prod-east';
    if (!CLUSTERS.some(function (item) { return item.key === clusterKey; })) {
        clusterKey = 'prod-east';
    }
    var adminTab = params.get('admin') || 'overview';
    if (['overview', 'topics', 'groups', 'consumption'].indexOf(adminTab) === -1) {
        adminTab = 'overview';
    }
    var consumptionTopicKey = params.get('ctopic') || 'risk-alert';
    var consumptionPartitionKey = params.get('cpartition') || 'all';
    var consumptionRangeStart = params.get('cstart') || '00:00:00';
    var consumptionRangeEnd = params.get('cend') || '14:34:00';
    var consumptionShowAll = params.get('call') === '1';

    function currentCluster() {
        return CLUSTERS.filter(function (item) { return item.key === clusterKey; })[0];
    }

    function topicStatus(topic, cluster) {
        if (topic.status) {
            return topic.status;
        }
        return cluster.urp > 0 && topic.rf > 1 ? '正常' : '正常';
    }

    function renderClusterList() {
        var list = document.getElementById('cluster-list');
        list.innerHTML = CLUSTERS.map(function (cluster) {
            return '<button class="cluster-item' + (cluster.key === clusterKey ? ' is-active' : '')
                + '" type="button" data-cluster="' + cluster.key + '">'
                + '<span class="cluster-dot' + (cluster.status === '告警' ? ' warn' : '') + '"></span>'
                + '<span class="cluster-text">'
                + '<span class="cluster-item-name">' + cluster.name
                + '<em class="cluster-env">' + cluster.env + '</em></span>'
                + '<span class="cluster-item-meta">' + cluster.brokers.length + ' brokers · '
                + cluster.bootstrap.split(',')[0] + '</span>'
                + '</span></button>';
        }).join('');
    }

    function renderAdminHeader() {
        var cluster = currentCluster();
        document.getElementById('admin-name').textContent = cluster.name;
        document.getElementById('admin-env').textContent = cluster.env;
        var state = document.getElementById('admin-state');
        state.textContent = cluster.status;
        state.className = 'state' + (cluster.status === '告警' ? ' warn' : '');
        document.getElementById('admin-sub').textContent =
            cluster.bootstrap + ' · ' + cluster.brokers.length + ' brokers · v' + cluster.version;
        document.getElementById('admin-topic-pill').textContent = String(cluster.topicTotal);
        document.getElementById('admin-group-pill').textContent = String(cluster.groupTotal);
    }

    function renderAdminOverview() {
        var cluster = currentCluster();
        var brokerRows = cluster.brokers.map(function (broker) {
            var isController = broker.id === cluster.controller;
            return '<tr>'
                + '<td class="mono"><b>broker-' + broker.id + '</b></td>'
                + '<td class="mono muted">' + broker.host + ':9092</td>'
                + '<td class="muted">' + broker.rack + '</td>'
                + '<td>' + (isController ? '<span class="role-pill">Controller</span>' : '<span class="muted">Follower</span>') + '</td>'
                + '<td class="num">' + fmt(broker.leaders) + '</td>'
                + '<td class="num muted">' + fmt(broker.replicas) + '</td>'
                + '<td><span class="state">在线</span></td>'
                + '</tr>';
        }).join('');

        var healthRows = [
            { label: 'Controller', value: 'broker-' + cluster.controller + ' · 正常', ok: true },
            { label: '离线分区', value: cluster.offline + ' 个', ok: cluster.offline === 0 },
            { label: '副本不足分区', value: cluster.urp + ' 个', ok: cluster.urp === 0 },
            { label: '磁盘使用率', value: cluster.disk + '%', ok: cluster.disk < 80 },
            { label: 'Admin 连接', value: '正常 · 15 秒前', ok: true }
        ].map(function (row) {
            return '<div class="health-row"><span>' + row.label + '</span><b class="' + (row.ok ? 'ok' : 'warn') + '">'
                + row.value + '</b></div>';
        }).join('');

        document.getElementById('admin-panel-overview').innerHTML =
            '<div class="kpis admin-kpis">'
            + kpiCard('server', 'Broker 节点', cluster.brokers.length + '<span class="unit">个</span>',
                cluster.brokers.length + ' 个可用区 · 全部在线')
            + kpiCard('topic', 'Topics', fmt(cluster.topicTotal) + '<span class="unit">个</span>',
                '含内部 Topic · ' + cluster.partitionTotal + ' 个分区')
            + kpiCard('layers', '分区副本', fmt(cluster.partitionTotal * cluster.rf) + '<span class="unit">份</span>',
                '默认 RF ' + cluster.rf + ' · 跨可用区')
            + kpiCard('group', '消费者组', fmt(cluster.groupTotal) + '<span class="unit">个</span>',
                'Stable ' + Math.max(cluster.groupTotal - 1, 0) + ' · Empty 1', true)
            + '</div>'
            + '<article class="card table-card">'
            + '<div class="table-head"><div><h3>Broker 节点</h3>'
            + '<p class="hint">Leader / 副本分布与节点状态，数据来自 AdminClient.describeCluster()</p></div>'
            + '<span class="flex"></span><span class="tag node">' + cluster.brokers.length + ' 在线</span></div>'
            + '<div class="table-wrap"><table class="admin-table">'
            + '<colgroup><col style="width:12%"><col style="width:24%"><col style="width:10%"><col style="width:14%">'
            + '<col style="width:13%"><col style="width:13%"><col style="width:14%"></colgroup>'
            + '<thead><tr><th>Broker</th><th>Host</th><th>Rack</th><th>角色</th><th>Leader 分区</th><th>副本数</th><th>状态</th></tr></thead>'
            + '<tbody>' + brokerRows + '</tbody></table></div></article>'
            + '<div class="admin-grid">'
            + '<article class="card panel-pad"><h3>集群信息</h3><dl class="kv admin-kv">'
            + '<div><dt>Cluster ID</dt><dd class="mono">' + cluster.clusterId + '</dd></div>'
            + '<div><dt>Kafka 版本</dt><dd>' + cluster.version + '</dd></div>'
            + '<div><dt>Controller</dt><dd>broker-' + cluster.controller + '</dd></div>'
            + '<div><dt>安全协议</dt><dd>' + cluster.security + '</dd></div>'
            + '<div><dt>分区总数</dt><dd>' + fmt(cluster.partitionTotal) + '</dd></div>'
            + '<div><dt>默认副本数</dt><dd>' + cluster.rf + '</dd></div>'
            + '</dl></article>'
            + '<article class="card panel-pad"><h3>集群健康</h3><div class="health-list">' + healthRows + '</div></article>'
            + '</div>';
    }

    function renderAdminTopics() {
        var cluster = currentCluster();
        var topics = expandTopics(cluster);
        var rows = topics.map(function (topic) {
            var status = topicStatus(topic, cluster);
            return '<tr data-topic="' + topic.name + '" data-status="' + status + '">'
                + '<td><div class="topic-cell"><span class="topic-ico sm">' + initials(topic.name) + '</span>'
                + '<span class="mono">' + topic.name + '</span>'
                + (topic.internal ? '<span class="tag node">内部</span>' : '') + '</div></td>'
                + '<td class="num">' + topic.partitions + '</td>'
                + '<td class="num muted">' + topic.rf + '</td>'
                + '<td class="muted">' + topic.retention + '</td>'
                + '<td class="num muted">' + topic.size + '</td>'
                + '<td><span class="policy">' + topic.policy + '</span></td>'
                + '<td><span class="state' + (status === '正常' ? '' : ' warn') + '">' + status + '</span></td>'
                + '<td class="row-arrow">›</td>'
                + '</tr>';
        }).join('');

        document.getElementById('admin-panel-topics').innerHTML =
            '<article class="card table-card">'
            + '<div class="table-head"><div><h3>Topics</h3>'
            + '<p class="hint">共 ' + cluster.topicTotal + ' 个 · 全部加载，滚动查看 · 点击行查看分区、副本与配置</p></div>'
            + '<span class="flex"></span>'
            + '<span class="count-pill" id="admin-topic-shown">' + cluster.topicTotal + ' / ' + cluster.topicTotal + '</span>'
            + '<label class="search"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">'
            + '<circle cx="11" cy="11" r="7"/><path d="M20 20l-3.5-3.5"/></svg>'
            + '<input type="text" placeholder="搜索 Topic" data-topic-search></label>'
            + '<button class="filter-pill" type="button" data-topic-filter><span class="box"></span>仅看异常</button></div>'
            + '<div class="table-wrap scroll-y"><table class="admin-table">'
            + '<colgroup><col style="width:30%"><col style="width:9%"><col style="width:8%"><col style="width:11%">'
            + '<col style="width:12%"><col style="width:12%"><col style="width:14%"><col style="width:4%"></colgroup>'
            + '<thead><tr><th>Topic</th><th>分区</th><th>副本</th><th>保留</th><th>大小</th><th>清理策略</th><th>状态</th><th></th></tr></thead>'
            + '<tbody>' + rows + '</tbody></table></div></article>';
    }

    function filterTopicRows() {
        var panel = document.getElementById('admin-panel-topics');
        var input = panel.querySelector('[data-topic-search]');
        var toggle = panel.querySelector('[data-topic-filter]');
        var count = panel.querySelector('#admin-topic-shown');
        if (!input || !toggle || !count) {
            return;
        }
        var query = input.value.trim().toLowerCase();
        var onlyBad = toggle.classList.contains('is-active');
        var visible = 0;
        Array.prototype.forEach.call(panel.querySelectorAll('tbody tr[data-topic]'), function (row) {
            var nameMatch = row.getAttribute('data-topic').toLowerCase().indexOf(query) !== -1;
            var statusMatch = !onlyBad || row.getAttribute('data-status') !== '正常';
            var show = nameMatch && statusMatch;
            row.hidden = !show;
            if (show) {
                visible += 1;
            }
        });
        count.textContent = visible + ' / ' + currentCluster().topicTotal;
    }

    function renderAdminGroups() {
        var cluster = currentCluster();
        var groups = expandGroups(cluster);
        var rows = groups.map(function (group) {
            var lagWarn = group.lag > 10000;
            return '<tr data-group="' + group.name + '">'
                + '<td class="mono"><b>' + group.name + '</b></td>'
                + '<td><span class="state' + (group.state === 'Empty' ? ' off' : '') + '">' + group.state + '</span></td>'
                + '<td class="num">' + group.members + '</td>'
                + '<td class="muted mono ellipsis">' + group.topics + '</td>'
                + '<td class="num ' + (lagWarn ? 'warn-text' : '') + '">' + fmt(group.lag) + '</td>'
                + '<td class="muted mono">broker-' + group.coordinator + '</td>'
                + '<td class="row-arrow">›</td>'
                + '</tr>';
        }).join('');

        document.getElementById('admin-panel-groups').innerHTML =
            '<article class="card table-card">'
            + '<div class="table-head"><div><h3>消费者组</h3>'
            + '<p class="hint">共 ' + cluster.groupTotal + ' 个 · 全部加载，滚动查看 · 点击行查看成员、分区分配与 Lag</p></div>'
            + '<span class="flex"></span>'
            + '<span class="count-pill">' + cluster.groupTotal + ' / ' + cluster.groupTotal + '</span>'
            + '<label class="search"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">'
            + '<circle cx="11" cy="11" r="7"/><path d="M20 20l-3.5-3.5"/></svg>'
            + '<input type="text" placeholder="搜索消费者组"></label>'
            + '</div>'
            + '<div class="table-wrap scroll-y"><table class="admin-table">'
            + '<colgroup><col style="width:24%"><col style="width:10%"><col style="width:8%"><col style="width:24%">'
            + '<col style="width:12%"><col style="width:14%"><col style="width:4%"></colgroup>'
            + '<thead><tr><th>消费者组</th><th>状态</th><th>成员</th><th>订阅 Topic</th><th>总 Lag</th><th>Coordinator</th><th></th></tr></thead>'
            + '<tbody>' + rows + '</tbody></table></div></article>';
    }

    var LAG_COLORS = ['#7c5cff', '#34d3ff', '#38c976', '#f0b34a', '#ff6b81', '#5b8cff', '#ff8ad4', '#35d0c0'];

    function buildPartitionStats(topic) {
        var stats = [];
        for (var i = 0; i < topic.partitions; i++) {
            var end = 1280000 + (i * 173) % 24000 + topic.partitions * 37;
            var lag = 320 + (i * 977) % 5200 + (i % 5 === 0 ? 1800 : 0);
            stats.push({
                partition: i,
                end: end,
                lag: lag,
                rate: 35 + (i * 29) % 110,
                current: end - lag
            });
        }
        return stats;
    }

    function parseClock(value, fallback) {
        var match = /^(\d{1,2}):(\d{2})(?::(\d{2}))?$/.exec(String(value || '').trim());
        if (!match) {
            return fallback;
        }
        var hour = Math.min(23, parseInt(match[1], 10));
        var minute = Math.min(59, parseInt(match[2], 10));
        var second = Math.min(59, parseInt(match[3] || '0', 10));
        return hour * 3600 + minute * 60 + second;
    }

    function clockText(seconds, withSeconds) {
        var hour = Math.floor(seconds / 3600) % 24;
        var minute = Math.floor(seconds / 60) % 60;
        var second = Math.floor(seconds % 60);
        var text = ('0' + hour).slice(-2) + ':' + ('0' + minute).slice(-2);
        return withSeconds ? text + ':' + ('0' + second).slice(-2) : text;
    }

    function buildTimePoints(startSec, endSec) {
        var span = Math.max(60, endSec - startSec);
        var step = span > 6 * 3600 ? 300 : span > 2 * 3600 ? 120 : 60;
        var seconds = [];
        for (var value = startSec; value < endSec; value += step) {
            seconds.push(value);
        }
        seconds.push(endSec);
        return {
            seconds: seconds,
            labels: seconds.map(function (item) { return clockText(item, false); })
        };
    }

    function lagSeries(stats, partition, seconds) {
        var stat = stats[partition];
        var raw = seconds.map(function (second) {
            var minute = second / 60;
            var daily = 0.58 + 0.26 * Math.sin((minute / 1440) * Math.PI * 2 - 1.9);
            var swing = 0.06 * Math.sin((minute / 1440) * Math.PI * 4 + partition * 0.8);
            var noise = 0.035 * Math.sin(minute * 0.07 + partition * 1.3);
            var spike = Math.abs(minute - 1265) < 35 ? 0.08 : 0;
            return Math.max(0.12, daily + swing + noise + spike);
        });
        var last = raw[raw.length - 1];
        return raw.map(function (value) {
            return Math.max(30, Math.round(stat.lag * value / last));
        });
    }

    function renderLagChart(element, series, labels) {
        if (!element) {
            return;
        }
        var W = 1000;
        var H = 320;
        var pad = { left: 52, right: 24, top: 18, bottom: 30 };
        var plotW = W - pad.left - pad.right;
        var plotH = H - pad.top - pad.bottom;
        var baseline = pad.top + plotH;
        var allValues = series.reduce(function (acc, item) { return acc.concat(item.values); }, []);
        var maxValue = Math.max.apply(null, allValues);
        var steps = [100, 200, 500, 1000, 2000, 5000, 10000, 20000, 50000];
        var step = steps[steps.length - 1];
        for (var s = 0; s < steps.length; s++) {
            if (maxValue * 1.15 / steps[s] <= 5.4) {
                step = steps[s];
                break;
            }
        }
        var maxY = Math.ceil(maxValue * 1.15 / step) * step;
        var count = labels.length;

        function px(index) {
            return pad.left + index * plotW / (count - 1);
        }

        function py(value) {
            return pad.top + (1 - value / maxY) * plotH;
        }

        function axisText(value) {
            return value >= 1000 ? (value / 1000) + 'k' : String(value);
        }

        var svg = [];
        svg.push('<svg viewBox="0 0 ' + W + ' ' + H + '" role="img" aria-label="消费延迟趋势">');
        for (var value = 0; value <= maxY + 0.001; value += step) {
            var gridY = py(value);
            svg.push('<line x1="' + pad.left + '" y1="' + gridY + '" x2="' + (W - pad.right) + '" y2="' + gridY
                + '" stroke="var(--jb-chart-grid)" stroke-width="1" stroke-dasharray="3 5"/>');
            svg.push('<text x="' + (pad.left - 12) + '" y="' + (gridY + 4)
                + '" text-anchor="end" font-size="10.5" fill="var(--jb-text-3)" font-family="var(--jb-mono)">'
                + axisText(value) + '</text>');
        }
        var labelStep = Math.max(1, Math.ceil(count / 6));
        for (var t = 0; t < count; t += labelStep) {
            svg.push('<text x="' + px(t) + '" y="' + (H - 6)
                + '" text-anchor="middle" font-size="10.5" fill="var(--jb-text-3)" font-family="var(--jb-mono)">'
                + labels[t] + '</text>');
        }

        series.forEach(function (item, index) {
            var color = item.color || LAG_COLORS[index % LAG_COLORS.length];
            var points = item.values.map(function (value, i) {
                return { x: px(i), y: py(value) };
            });
            var path = smoothPath(points);
            if (series.length === 1) {
                svg.push('<defs><linearGradient id="lag-area" x1="0" y1="0" x2="0" y2="1">'
                    + '<stop offset="0%" stop-color="' + color + '" stop-opacity="0.28"/>'
                    + '<stop offset="100%" stop-color="' + color + '" stop-opacity="0"/></linearGradient></defs>');
                svg.push('<path d="' + path + ' L ' + points[count - 1].x.toFixed(2) + ' ' + baseline
                    + ' L ' + points[0].x.toFixed(2) + ' ' + baseline + ' Z" fill="url(#lag-area)"/>');
            }
            svg.push('<path d="' + path + '" fill="none" stroke="' + color + '"'
                + ' stroke-width="' + (series.length === 1 ? '2.6' : '1.8') + '"'
                + ' stroke-linecap="round" stroke-linejoin="round" opacity="' + (series.length === 1 ? '1' : '0.9') + '"/>');
            var last = points[count - 1];
            svg.push('<circle cx="' + last.x.toFixed(2) + '" cy="' + last.y.toFixed(2) + '" r="'
                + (series.length === 1 ? '4' : '2.6') + '" fill="' + color + '"/>');
            if (series.length === 1) {
                svg.push('<text x="' + (last.x - 10).toFixed(2) + '" y="' + Math.max(last.y - 10, 16)
                    + '" text-anchor="end" font-size="11.5" fill="' + color + '" font-family="var(--jb-mono)" font-weight="600">'
                    + fmt(item.values[count - 1]) + '</text>');
            }
        });

        svg.push('</svg>');
        element.innerHTML = svg.join('');
    }

    function renderAdminConsumption() {
        var cluster = currentCluster();
        var topics = expandTopics(cluster).filter(function (topic) { return !topic.internal; });
        var topic = topics.filter(function (item) { return item.name === consumptionTopicKey; })[0];
        if (!topic) {
            topic = topics[0];
            consumptionTopicKey = topic.name;
        }
        if (consumptionPartitionKey !== 'all') {
            var parsed = parseInt(consumptionPartitionKey, 10);
            if (isNaN(parsed) || parsed < 0 || parsed >= topic.partitions) {
                consumptionPartitionKey = 'all';
            }
        }

        var stats = buildPartitionStats(topic);
        var totalLag = stats.reduce(function (sum, item) { return sum + item.lag; }, 0);
        var totalRate = stats.reduce(function (sum, item) { return sum + item.rate; }, 0);
        var maxStat = stats.reduce(function (max, item) { return item.lag > max.lag ? item : max; }, stats[0]);
        var selected = consumptionPartitionKey === 'all' ? null : parseInt(consumptionPartitionKey, 10);

        var topicOptions = topics.map(function (item) {
            return '<option value="' + item.name + '"' + (item.name === topic.name ? ' selected' : '') + '>'
                + item.name + '（' + item.partitions + ' 分区）</option>';
        }).join('');
        var partitionOptions = '<option value="all"' + (selected === null ? ' selected' : '') + '>全部 '
            + topic.partitions + ' 个分区</option>'
            + stats.map(function (item) {
                return '<option value="' + item.partition + '"' + (selected === item.partition ? ' selected' : '') + '>P'
                    + item.partition + '</option>';
            }).join('');

        var startSec = parseClock(consumptionRangeStart, 0);
        var endSec = parseClock(consumptionRangeEnd, 14 * 3600 + 34 * 60);
        if (endSec <= startSec) {
            endSec = Math.min(86399, startSec + 3600);
        }
        consumptionRangeStart = clockText(startSec, true);
        consumptionRangeEnd = clockText(endSec, true);
        var timePoints = buildTimePoints(startSec, endSec);
        var sampleCount = timePoints.seconds.length;

        var progressRows = stats.map(function (item) {
            return '<tr data-consume-partition="' + item.partition + '"'
                + (selected === item.partition ? ' class="is-selected"' : '') + '>'
                + '<td class="mono"><b>P' + item.partition + '</b></td>'
                + '<td class="num muted">' + fmt(item.current) + '</td>'
                + '<td class="num muted">' + fmt(item.end) + '</td>'
                + '<td class="num ' + (item.lag > 5000 ? 'warn-text' : '') + '">' + fmt(item.lag) + '</td>'
                + '<td class="num muted">' + item.rate + ' 条/秒</td>'
                + '<td><span class="state' + (item.lag > 5000 ? ' warn' : '') + '">'
                + (item.lag > 5000 ? '落后' : '正常') + '</span></td></tr>';
        }).join('');

        var showAllEffective = selected === null && (consumptionShowAll || stats.length <= 8);
        var topStats = stats.slice().sort(function (a, b) { return b.lag - a.lag; }).slice(0, 8)
            .sort(function (a, b) { return a.partition - b.partition; });
        var chartStats = selected !== null ? [stats[selected]] : (showAllEffective ? stats : topStats);
        var series = chartStats.map(function (item) {
            return {
                partition: item.partition,
                values: lagSeries(stats, item.partition, timePoints.seconds),
                color: LAG_COLORS[item.partition % LAG_COLORS.length]
            };
        });

        var legendSeries = series.slice(0, 8);
        var legendItems = legendSeries.map(function (item) {
            return '<span class="legend-item"><i style="background:' + item.color + '"></i>P' + item.partition + '</span>';
        }).join('');
        var hiddenCount = Math.max(0, series.length - legendSeries.length);
        var truncated = selected === null && !showAllEffective && stats.length > chartStats.length;

        document.getElementById('admin-panel-consumption').innerHTML =
            '<div class="consume-toolbar card">'
            + '<label class="mini-field big"><span>Topic</span><select id="consume-topic">' + topicOptions + '</select></label>'
            + '<span class="flex"></span>'
            + '<span class="tag local">每分钟抓取入库</span>'
            + '<span class="hint">抓取频率可在「采集配置」中调整</span>'
            + '</div>'
            + '<div class="kpis admin-kpis consume-kpis">'
            + kpiCard('topic', 'Topic 分区', topic.partitions + '<span class="unit">个</span>', topic.name + ' · RF ' + topic.rf)
            + kpiCard('delay', '总 Lag', fmt(totalLag) + '<span class="unit">条</span>', '所选 Topic 全部分区之和', true)
            + kpiCard('activity', '消费速率', fmt(totalRate) + '<span class="unit">条/秒</span>', '全部分区当前合计')
            + kpiCard('layers', '最大分区 Lag', fmt(maxStat.lag) + '<span class="unit">条</span>', 'P' + maxStat.partition, maxStat.lag > 5000)
            + '</div>'
            + '<article class="card table-card consume-table">'
            + '<div class="table-head"><div><h3>分区消费进度</h3>'
            + '<p class="hint">' + topic.name + ' · 每分钟抓取一次并写入数据库，点击行可在下方只看该分区</p></div>'
            + '<span class="flex"></span><span class="count-pill">' + topic.partitions + ' 个分区</span></div>'
            + '<div class="table-wrap scroll-y compact"><table class="admin-table">'
            + '<colgroup><col style="width:12%"><col style="width:22%"><col style="width:22%"><col style="width:18%">'
            + '<col style="width:14%"><col style="width:12%"></colgroup>'
            + '<thead><tr><th>分区</th><th>当前 Offset</th><th>Log End</th><th>Lag</th><th>消费速率</th><th>状态</th></tr></thead>'
            + '<tbody>' + progressRows + '</tbody></table></div></article>'
            + '<article class="card lag-card">'
            + '<div class="chart-head">'
            + '<div class="chart-title"><h3>消费延迟趋势</h3>'
            + '<p class="hint">' + (selected === null
                ? (truncated
                    ? '默认展示 Lag 最高的前 8 个分区（共 ' + topic.partitions + ' 个）'
                    : '全部 ' + topic.partitions + ' 个分区 · 每条曲线对应一个分区')
                : '仅看 P' + selected + ' · 单分区消费延迟曲线')
            + ' · ' + consumptionRangeStart + '–' + consumptionRangeEnd + ' · ' + sampleCount + ' 个采样点</p></div>'
            + '<div class="chart-controls">'
            + '<label class="mini-field"><span>曲线分区</span><select id="consume-partition">' + partitionOptions + '</select></label>'
            + '<label class="mini-field clock"><span>时间</span>'
            + '<input type="time" id="consume-start" step="1" min="00:00:00" max="23:59:59" value="' + consumptionRangeStart + '">'
            + '<em>—</em>'
            + '<input type="time" id="consume-end" step="1" min="00:00:00" max="23:59:59" value="' + consumptionRangeEnd + '">'
            + '</label>'
            + (selected === null
                ? '<label class="switch' + (stats.length <= 8 ? ' is-disabled' : '') + '">'
                    + '<input type="checkbox" id="consume-showall"' + (showAllEffective ? ' checked' : '')
                    + (stats.length <= 8 ? ' disabled' : '') + '>'
                    + '<span class="track"></span>显示全部分区</label>'
                : '')
            + '</div></div>'
            + '<div class="chart-legend">' + legendItems
            + (hiddenCount ? '<span class="legend-item more">+' + hiddenCount + '</span>' : '') + '</div>'
            + '<div class="lag-chart" id="lag-chart"></div>'
            + '</article>';

        renderLagChart(document.getElementById('lag-chart'), series, timePoints.labels);
    }

    function syncAdminTabs() {
        Array.prototype.forEach.call(document.querySelectorAll('[data-admin-tab]'), function (button) {
            button.classList.toggle('is-active', button.getAttribute('data-admin-tab') === adminTab);
        });
        ['overview', 'topics', 'groups', 'consumption'].forEach(function (key) {
            document.getElementById('admin-panel-' + key).hidden = key !== adminTab;
        });
    }

    function renderAdmin() {
        renderClusterList();
        renderAdminHeader();
        syncAdminTabs();
        renderAdminOverview();
        renderAdminTopics();
        renderAdminGroups();
        renderAdminConsumption();
    }

    /* ---------------- Admin 明细抽屉 ---------------- */
    var drawerMask = document.getElementById('drawer-mask');

    function closeDrawer() {
        drawerMask.hidden = true;
    }

    function openTopicDrawer(name) {
        var cluster = currentCluster();
        var topic = expandTopics(cluster).filter(function (item) { return item.name === name; })[0];
        if (!topic) {
            return;
        }
        document.getElementById('drawer-eyebrow').textContent = 'TOPIC · ' + cluster.name;
        document.getElementById('drawer-title').textContent = topic.name;
        document.getElementById('drawer-meta').innerHTML =
            '<span class="tag node">' + topic.partitions + ' 分区</span>'
            + '<span class="tag local">RF ' + topic.rf + '</span>'
            + '<span class="state' + (topic.status ? ' warn' : '') + '">' + (topic.status || '正常') + '</span>'
            + '<span class="hint-inline">保留 ' + topic.retention + ' · ' + topic.size + '</span>';

        var partitionRows = '';
        var limit = Math.min(topic.partitions, 8);
        for (var i = 0; i < limit; i++) {
            var leader = cluster.brokers[i % cluster.brokers.length].id;
            var replicas = [];
            var isr = [];
            for (var r = 0; r < topic.rf; r++) {
                var broker = cluster.brokers[(i + r) % cluster.brokers.length].id;
                replicas.push(broker);
                isr.push(broker);
            }
            var underReplicated = topic.status === '副本不足' && i === 0;
            if (underReplicated) {
                isr.pop();
            }
            partitionRows += '<tr><td class="num">' + i + '</td><td class="mono">broker-' + leader + '</td>'
                + '<td class="mono muted">' + replicas.map(function (id) { return 'broker-' + id; }).join(', ') + '</td>'
                + '<td class="mono">' + isr.map(function (id) { return 'broker-' + id; }).join(', ') + '</td>'
                + '<td><span class="state' + (underReplicated ? ' warn' : '') + '">'
                + (underReplicated ? 'ISR 不足' : '正常') + '</span></td></tr>';
        }

        var retentionMs = {
            '1 天': '86400000',
            '3 天': '259200000',
            '7 天': '604800000',
            '30 天': '2592000000',
            '90 天': '7776000000'
        };
        var configs = [
            ['retention.ms', retentionMs[topic.retention] || '604800000', '动态'],
            ['cleanup.policy', topic.policy, '动态'],
            ['min.insync.replicas', '2', '静态'],
            ['max.message.bytes', '1048576', '默认'],
            ['segment.bytes', '1073741824', '默认'],
            ['compression.type', 'producer', '默认']
        ];
        var configRows = configs.map(function (row) {
            return '<tr><td class="mono">' + row[0] + '</td><td class="mono">' + row[1] + '</td>'
                + '<td><span class="policy">' + row[2] + '</span></td></tr>';
        }).join('');

        document.getElementById('drawer-body').innerHTML =
            '<div class="drawer-kpis">'
            + '<div class="drawer-kpi"><span>分区</span><b>' + topic.partitions + '</b></div>'
            + '<div class="drawer-kpi"><span>副本数</span><b>' + topic.rf + '</b></div>'
            + '<div class="drawer-kpi"><span>占用空间</span><b>' + topic.size + '</b></div>'
            + '</div>'
            + '<section class="drawer-section"><h3>分区与副本 <span class="count-pill">前 ' + limit + ' / ' + topic.partitions + '</span></h3>'
            + '<div class="table-wrap"><table><colgroup><col style="width:12%"><col style="width:16%"><col style="width:34%">'
            + '<col style="width:26%"><col style="width:12%"></colgroup>'
            + '<thead><tr><th>分区</th><th>Leader</th><th>副本</th><th>ISR</th><th>状态</th></tr></thead>'
            + '<tbody>' + partitionRows + '</tbody></table></div></section>'
            + '<section class="drawer-section"><h3>Topic 配置</h3>'
            + '<div class="table-wrap"><table><colgroup><col style="width:38%"><col style="width:42%"><col style="width:20%"></colgroup>'
            + '<thead><tr><th>配置项</th><th>值</th><th>来源</th></tr></thead>'
            + '<tbody>' + configRows + '</tbody></table></div></section>';

        drawerMask.hidden = false;
    }

    var activeGroup = null;

    function groupLagPlan(group, filter) {
        var topics = groupTopics(group);
        if (!topics.length) {
            return [];
        }
        var base = [0.42, 0.26, 0.16, 0.1, 0.06];
        var shares = topics.map(function (topic, index) {
            return base[index] || 0.05;
        });
        var shareSum = shares.reduce(function (sum, value) { return sum + value; }, 0);
        var topicLags = [];
        var assigned = 0;
        topics.forEach(function (topic, index) {
            var lag = index === topics.length - 1
                ? Math.max(0, group.lag - assigned)
                : Math.round(group.lag * shares[index] / shareSum);
            assigned += lag;
            topicLags.push(lag);
        });
        return topics.filter(function (topic) {
            return filter === 'all' || topic === filter;
        }).map(function (topic) {
            return { topic: topic, lag: topicLags[topics.indexOf(topic)] };
        });
    }

    function renderGroupDrawerBody(filter) {
        var group = activeGroup;
        if (!group) {
            return;
        }
        var cluster = currentCluster();
        var topics = groupTopics(group);
        var plan = groupLagPlan(group, filter);
        var selectedLag = plan.reduce(function (sum, item) { return sum + item.lag; }, 0);

        document.getElementById('drawer-eyebrow').textContent = 'CONSUMER GROUP · ' + cluster.name;
        document.getElementById('drawer-title').textContent = group.name;
        document.getElementById('drawer-meta').innerHTML =
            '<span class="state' + (group.state === 'Empty' ? ' off' : '') + '">' + group.state + '</span>'
            + '<span class="tag node">' + group.members + ' 成员</span>'
            + '<span class="tag local">' + topics.length + ' 订阅 Topic</span>'
            + '<span class="hint-inline">Coordinator broker-' + group.coordinator + '</span>';

        var memberRows = '';
        for (var i = 0; i < group.members; i++) {
            var assignment = '—';
            if (topics.length && filter === 'all') {
                assignment = topics[0] + '#' + i + (topics.length > 1 ? ' · +' + (topics.length - 1) + ' Topic' : '');
            } else if (topics.length) {
                assignment = filter + '#' + i;
            }
            memberRows += '<tr><td class="mono">' + group.name + '-' + i + '</td>'
                + '<td class="mono muted">client-' + (1000 + i * 37) + '</td>'
                + '<td class="mono muted">10.20.8.' + (41 + i) + '</td>'
                + '<td class="mono assign">' + assignment + '</td></tr>';
        }

        var lagRows = '';
        var end = 1284000;
        plan.forEach(function (item) {
            if (!group.members) {
                return;
            }
            var shares = filter === 'all' ? [0.65, 0.35] : [0.5, 0.3, 0.2];
            var assigned = 0;
            shares.forEach(function (share, k) {
                var lag = k === shares.length - 1 ? item.lag - assigned : Math.round(item.lag * share);
                assigned += lag;
                end += 1400;
                lagRows += '<tr><td class="mono">' + item.topic + '</td>'
                    + '<td class="num">' + k + '</td>'
                    + '<td class="num muted">' + fmt(end - lag) + '</td>'
                    + '<td class="num muted">' + fmt(end) + '</td>'
                    + '<td class="num ' + (lag > 0 ? 'warn-text' : '') + '">' + fmt(lag) + '</td></tr>';
            });
        });

        var options = '<option value="all"' + (filter === 'all' ? ' selected' : '') + '>全部 Topic（' + topics.length + '）</option>'
            + topics.map(function (topic) {
                return '<option value="' + topic + '"' + (filter === topic ? ' selected' : '') + '>' + topic + '</option>';
            }).join('');

        document.getElementById('drawer-body').innerHTML =
            '<div class="drawer-kpis">'
            + '<div class="drawer-kpi"><span>成员数</span><b>' + group.members + '</b></div>'
            + '<div class="drawer-kpi"><span>总 Lag</span><b class="' + (group.lag > 10000 ? 'warn-text' : '') + '">' + fmt(group.lag) + '</b></div>'
            + '<div class="drawer-kpi"><span>订阅 Topic</span><b>' + topics.length + '</b></div>'
            + '</div>'
            + '<div class="drawer-tools">'
            + '<label class="mini-field"><span>Topic 筛选</span><select id="group-topic-filter">' + options + '</select></label>'
            + '<span class="hint">成员分配与位点按所选 Topic 过滤</span>'
            + '<span class="flex"></span>'
            + '<span class="count-pill">筛选内 Lag ' + fmt(selectedLag) + '</span>'
            + '</div>'
            + '<section class="drawer-section"><h3>成员与分区分配</h3>'
            + '<div class="table-wrap"><table><colgroup><col style="width:32%"><col style="width:20%"><col style="width:18%"><col style="width:30%"></colgroup>'
            + '<thead><tr><th>Member ID</th><th>Client ID</th><th>Host</th><th>分配分区</th></tr></thead>'
            + '<tbody>' + (memberRows || '<tr><td colspan="4" class="muted">当前没有活跃成员</td></tr>') + '</tbody></table></div></section>'
            + '<section class="drawer-section"><h3>分区消费进度</h3>'
            + '<div class="table-wrap"><table><colgroup><col style="width:34%"><col style="width:12%"><col style="width:18%">'
            + '<col style="width:18%"><col style="width:18%"></colgroup>'
            + '<thead><tr><th>Topic</th><th>分区</th><th>当前 Offset</th><th>Log End</th><th>Lag</th></tr></thead>'
            + '<tbody>' + (lagRows || '<tr><td colspan="5" class="muted">该组当前没有提交位点</td></tr>') + '</tbody></table></div></section>';
    }

    function openGroupDrawer(name) {
        var cluster = currentCluster();
        var group = expandGroups(cluster).filter(function (item) { return item.name === name; })[0];
        if (!group) {
            return;
        }
        activeGroup = group;
        renderGroupDrawerBody('all');
        drawerMask.hidden = false;
    }

    document.getElementById('drawer-body').addEventListener('change', function (event) {
        if (event.target.id === 'group-topic-filter') {
            renderGroupDrawerBody(event.target.value);
        }
    });

    Array.prototype.forEach.call(document.querySelectorAll('[data-close-drawer]'), function (el) {
        el.addEventListener('click', closeDrawer);
    });
    drawerMask.addEventListener('click', function (event) {
        if (event.target === drawerMask) {
            closeDrawer();
        }
    });

    /* 集群列表 / 子 Tab / 行点击 */
    document.getElementById('cluster-list').addEventListener('click', function (event) {
        var item = event.target.closest('[data-cluster]');
        if (!item) {
            return;
        }
        clusterKey = item.getAttribute('data-cluster');
        closeDrawer();
        renderAdmin();
    });

    Array.prototype.forEach.call(document.querySelectorAll('[data-admin-tab]'), function (button) {
        button.addEventListener('click', function () {
            adminTab = button.getAttribute('data-admin-tab');
            syncAdminTabs();
        });
    });

    document.getElementById('admin-panel-topics').addEventListener('click', function (event) {
        var row = event.target.closest('[data-topic]');
        if (row) {
            openTopicDrawer(row.getAttribute('data-topic'));
        }
    });

    document.getElementById('admin-panel-groups').addEventListener('click', function (event) {
        var row = event.target.closest('[data-group]');
        if (row) {
            openGroupDrawer(row.getAttribute('data-group'));
        }
    });

    var consumePanel = document.getElementById('admin-panel-consumption');
    consumePanel.addEventListener('change', function (event) {
        if (event.target.id === 'consume-topic') {
            consumptionTopicKey = event.target.value;
            consumptionPartitionKey = 'all';
            renderAdminConsumption();
        }
        if (event.target.id === 'consume-partition') {
            consumptionPartitionKey = event.target.value;
            renderAdminConsumption();
        }
        if (event.target.id === 'consume-showall') {
            consumptionShowAll = event.target.checked;
            renderAdminConsumption();
        }
        if (event.target.id === 'consume-start' || event.target.id === 'consume-end') {
            var startInput = document.getElementById('consume-start');
            var endInput = document.getElementById('consume-end');
            var nextStart = parseClock(startInput.value, parseClock(consumptionRangeStart, 0));
            var nextEnd = parseClock(endInput.value, parseClock(consumptionRangeEnd, 86399));
            if (nextEnd <= nextStart) {
                if (event.target.id === 'consume-start') {
                    if (nextStart + 60 <= 86399) {
                        nextEnd = nextStart + 60;
                    } else {
                        nextEnd = 86399;
                        nextStart = 86399 - 60;
                    }
                } else if (nextEnd >= 60) {
                    nextStart = nextEnd - 60;
                } else {
                    nextStart = 0;
                    nextEnd = 60;
                }
            }
            consumptionRangeStart = clockText(nextStart, true);
            consumptionRangeEnd = clockText(nextEnd, true);
            renderAdminConsumption();
        }
    });
    consumePanel.addEventListener('click', function (event) {
        var row = event.target.closest('[data-consume-partition]');
        if (row) {
            consumptionPartitionKey = row.getAttribute('data-consume-partition');
            renderAdminConsumption();
        }
    });

    document.getElementById('admin-panel-topics').addEventListener('input', function (event) {
        if (event.target.matches('[data-topic-search]')) {
            filterTopicRows();
        }
    });

    document.getElementById('admin-panel-topics').addEventListener('click', function (event) {
        var toggle = event.target.closest('[data-topic-filter]');
        if (toggle) {
            toggle.classList.toggle('is-active');
            filterTopicRows();
        }
    });

    /* 添加 / 编辑 / 删除集群 */
    var clusterMask = document.getElementById('cluster-mask');
    var deleteMask = document.getElementById('delete-mask');
    var editingClusterKey = null;

    var CLUSTER_DEFAULTS = {
        name: '生产集群 B',
        bootstrap: 'b-1.kafka.prod:9092,b-2.kafka.prod:9092,b-3.kafka.prod:9092',
        env: '生产',
        protocol: 'SASL_SSL',
        mechanism: 'SCRAM-SHA-512',
        username: 'jarboot_admin',
        password: '••••••••••',
        truststore: '/opt/kafka/certs/kafka.truststore.jks',
        truststorePass: '••••••••',
        timeout: '5 秒'
    };

    function syncProtocolRows() {
        var plain = document.getElementById('cluster-protocol').value === 'PLAINTEXT';
        Array.prototype.forEach.call(clusterMask.querySelectorAll('[data-auth-row]'), function (row) {
            row.hidden = plain;
        });
    }

    function openClusterModal(cluster) {
        editingClusterKey = cluster ? cluster.key : null;
        document.getElementById('cluster-modal-title').textContent = cluster ? '编辑 Kafka 集群' : '添加 Kafka 集群';
        document.getElementById('cluster-modal-hint').textContent = cluster
            ? '修改连接信息后重新拉取元数据；集群名称仅影响本地展示。'
            : '连接信息加密保存；保存后通过 Admin API 拉取集群、Topic 与消费者组元数据。';
        document.getElementById('cluster-name').value = cluster ? cluster.name : CLUSTER_DEFAULTS.name;
        document.getElementById('cluster-bootstrap').value = cluster ? cluster.bootstrap : CLUSTER_DEFAULTS.bootstrap;
        document.getElementById('cluster-env').value = cluster ? cluster.env : CLUSTER_DEFAULTS.env;
        document.getElementById('cluster-protocol').value = cluster
            ? cluster.security.split(' · ')[0]
            : CLUSTER_DEFAULTS.protocol;
        document.getElementById('cluster-mechanism').value = cluster && cluster.security.indexOf(' · ') > -1
            ? cluster.security.split(' · ')[1]
            : CLUSTER_DEFAULTS.mechanism;
        document.getElementById('cluster-username').value = CLUSTER_DEFAULTS.username;
        document.getElementById('cluster-password').value = CLUSTER_DEFAULTS.password;
        document.getElementById('cluster-truststore').value = CLUSTER_DEFAULTS.truststore;
        document.getElementById('cluster-truststore-pass').value = CLUSTER_DEFAULTS.truststorePass;
        document.getElementById('cluster-timeout').value = CLUSTER_DEFAULTS.timeout;
        document.getElementById('cluster-test').hidden = !!cluster;
        document.getElementById('cluster-submit').textContent = cluster ? '保存修改' : '保存并连接';
        syncProtocolRows();
        clusterMask.hidden = false;
    }

    function closeClusterModal() {
        clusterMask.hidden = true;
    }

    Array.prototype.forEach.call(document.querySelectorAll('[data-open-cluster]'), function (el) {
        el.addEventListener('click', function () {
            openClusterModal(null);
        });
    });
    Array.prototype.forEach.call(document.querySelectorAll('[data-close-cluster]'), function (el) {
        el.addEventListener('click', closeClusterModal);
    });
    clusterMask.addEventListener('click', function (event) {
        if (event.target === clusterMask) {
            closeClusterModal();
        }
    });

    document.getElementById('cluster-protocol').addEventListener('change', syncProtocolRows);

    document.getElementById('cluster-submit').addEventListener('click', function () {
        if (editingClusterKey) {
            var cluster = CLUSTERS.filter(function (item) { return item.key === editingClusterKey; })[0];
            if (cluster) {
                cluster.name = document.getElementById('cluster-name').value.trim() || cluster.name;
                cluster.bootstrap = document.getElementById('cluster-bootstrap').value.trim() || cluster.bootstrap;
                cluster.env = document.getElementById('cluster-env').value;
                var protocol = document.getElementById('cluster-protocol').value;
                cluster.security = protocol === 'PLAINTEXT' || protocol === 'SSL'
                    ? protocol
                    : protocol + ' · ' + document.getElementById('cluster-mechanism').value;
                cluster.status = cluster.status === '告警' ? '告警' : '健康';
            }
            closeClusterModal();
            renderAdmin();
            return;
        }
        closeClusterModal();
    });

    document.getElementById('admin-edit').addEventListener('click', function () {
        openClusterModal(currentCluster());
    });

    function openDeleteModal() {
        document.getElementById('delete-cluster-name').textContent = currentCluster().name;
        deleteMask.hidden = false;
    }

    document.getElementById('admin-delete').addEventListener('click', openDeleteModal);
    Array.prototype.forEach.call(document.querySelectorAll('[data-close-delete]'), function (el) {
        el.addEventListener('click', function () {
            deleteMask.hidden = true;
        });
    });
    deleteMask.addEventListener('click', function (event) {
        if (event.target === deleteMask) {
            deleteMask.hidden = true;
        }
    });
    document.getElementById('delete-confirm').addEventListener('click', function () {
        if (CLUSTERS.length <= 1) {
            deleteMask.hidden = true;
            return;
        }
        CLUSTERS = CLUSTERS.filter(function (item) { return item.key !== clusterKey; });
        deleteMask.hidden = true;
        closeDrawer();
        clusterKey = CLUSTERS[0].key;
        renderAdmin();
    });

    /* ================= 视图切换 ================= */
    var tabs = Array.prototype.slice.call(document.querySelectorAll('[data-tab]'));
    var VIEWS = { overview: viewOverview, admin: viewAdmin, config: viewConfig, topic: viewTopic };

    function showView(name) {
        Object.keys(VIEWS).forEach(function (key) {
            VIEWS[key].hidden = key !== name;
        });
        tabs.forEach(function (tab) {
            var target = tab.getAttribute('data-tab');
            var active = name === 'topic' ? 'overview' : name;
            tab.classList.toggle('is-active', target === active);
        });
        if (name === 'topic') {
            renderTopic();
        }
        if (name === 'admin') {
            renderAdmin();
        }
    }

    tabs.forEach(function (tab) {
        tab.addEventListener('click', function () {
            showView(tab.getAttribute('data-tab'));
        });
    });

    Array.prototype.forEach.call(document.querySelectorAll('[data-back-overview]'), function (el) {
        el.addEventListener('click', function (event) {
            event.preventDefault();
            showView('overview');
        });
    });

    document.getElementById('topic-body').addEventListener('click', function (event) {
        var link = event.target.closest('a[data-topic]');
        if (!link) {
            return;
        }
        event.preventDefault();
        topicKey = link.getAttribute('data-topic');
        showView('topic');
    });

    /* ================= 节点（数据源）切换 ================= */
    function syncNodeControls() {
        Array.prototype.forEach.call(document.querySelectorAll('[data-node-select]'), function (select) {
            select.value = nodeKey;
        });
    }

    function setNode(key) {
        if (!NODES[key]) {
            return;
        }
        nodeKey = key;
        syncNodeControls();
        renderOverview();
        renderTopic();
    }

    Array.prototype.forEach.call(document.querySelectorAll('[data-node-select]'), function (select) {
        select.addEventListener('change', function () {
            setNode(select.value);
        });
    });

    document.getElementById('node-track').addEventListener('click', function (event) {
        var segment = event.target.closest('[data-node]');
        if (segment) {
            setNode(segment.getAttribute('data-node'));
        }
    });

    Array.prototype.forEach.call(document.querySelectorAll('.node-all'), function (el) {
        el.addEventListener('click', function () {
            setNode('all');
        });
    });

    /* ================= 时间范围 / 曲线切换 ================= */
    Array.prototype.forEach.call(document.querySelectorAll('[data-range]'), function (button) {
        button.addEventListener('click', function () {
            rangeKey = button.getAttribute('data-range');
            syncRangeButtons();
            renderOverview();
            renderTopic();
        });
    });

    function syncRangeButtons() {
        Array.prototype.forEach.call(document.querySelectorAll('[data-range]'), function (button) {
            button.classList.toggle('is-active', button.getAttribute('data-range') === rangeKey);
        });
    }

    Array.prototype.forEach.call(document.querySelectorAll('[data-series]'), function (button) {
        button.addEventListener('click', function () {
            seriesMode = button.getAttribute('data-series');
            syncSeriesButtons();
            renderOverview();
            renderTopic();
        });
    });

    function syncSeriesButtons() {
        Array.prototype.forEach.call(document.querySelectorAll('[data-series]'), function (button) {
            button.classList.toggle('is-active', button.getAttribute('data-series') === seriesMode);
        });
    }

    /* ================= 弹窗 ================= */
    var mask = document.getElementById('mask');

    Array.prototype.forEach.call(document.querySelectorAll('[data-open-dialog]'), function (button) {
        button.addEventListener('click', function () {
            mask.hidden = false;
        });
    });
    Array.prototype.forEach.call(document.querySelectorAll('[data-close-dialog]'), function (button) {
        button.addEventListener('click', function () {
            mask.hidden = true;
        });
    });
    mask.addEventListener('click', function (event) {
        if (event.target === mask) {
            mask.hidden = true;
        }
    });
    document.addEventListener('keydown', function (event) {
        if (event.key === 'Escape') {
            mask.hidden = true;
            clusterMask.hidden = true;
            deleteMask.hidden = true;
            closeDrawer();
        }
    });

    /* ================= 初始化 ================= */
    syncRangeButtons();
    syncSeriesButtons();
    syncNodeControls();
    renderOverview();
    renderTopic();

    if (params.get('dialog') === 'add') {
        mask.hidden = false;
    }
    if (params.get('dialog') === 'cluster') {
        openClusterModal(null);
    }
    if (params.get('dialog') === 'cluster-edit') {
        openClusterModal(currentCluster());
    }
    if (params.get('dialog') === 'cluster-delete') {
        openDeleteModal();
    }
    if (params.get('tab') === 'admin' || params.get('admin')) {
        showView('admin');
        if (params.get('drawer') === 'topic') {
            openTopicDrawer(params.get('name') || 'order-events');
        } else if (params.get('drawer') === 'group') {
            openGroupDrawer(params.get('name') || 'order-service');
            if (params.get('groupfilter')) {
                renderGroupDrawerBody(params.get('groupfilter'));
            }
        }
        if (params.get('scroll') === 'topics-bottom') {
            var scrollTopics = function () {
                var topicScroll = document.querySelector('#admin-panel-topics .scroll-y');
                if (topicScroll) {
                    topicScroll.scrollTop = topicScroll.scrollHeight;
                }
            };
            scrollTopics();
            setTimeout(scrollTopics, 400);
        }
    } else if (params.get('topic')) {
        showView('topic');
    } else if (params.get('tab') === 'config') {
        showView('config');
    } else {
        showView('overview');
    }

    /* 主题跟随控制台 iframe */
    window.addEventListener('message', function (event) {
        var data = event.data;
        if (data && data.type === 'jarboot:theme' && (data.theme === 'dark' || data.theme === 'light')) {
            document.documentElement.setAttribute('data-theme', data.theme);
        }
    });
})();
