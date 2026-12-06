/*
 * 彩虹市：交通 · 标准线路图渲染器（render.js）
 *
 * 输入：/caihong/rmp/network.json（`caihongtransit import-rmp` 归一化）
 *       /caihong/rmp/bindings.json（车站级绑定，可选）
 *       /caihong/rmp/legend.json（图例标记，可选）
 * 输出：纯 SVG（不依赖 WebGL）
 *
 * 原则：
 *   1. 照 RMP 原样画 —— 车站、虚拟节点、文字、线名号牌、图例全都画，
 *      连线按边自己的几何类型（diagonal / perpendicular / simple / …）走，
 *      不把折线强行拉直（虚拟节点是折线拐点，跳过它区间就断了）。
 *   2. 样式解析永不失败：JSON 自带 → 图结构推导 → 副方案 → 通用兜底。
 *   3. 颜色/字体都读页面 CSS 变量，深浅色跟随页面。
 *   4. 对外接口稳定：window.CaihongRmp.create({svg, onStation})。
 */
(function (global) {
  'use strict';

  var FALLBACKS = ['generic-dot', 'generic-capsule', 'generic-ring'];

  /* 19 个受支持样式 → 体系（与工具侧 Styles.java 一致） */
  var STYLE_FAMILY = {
    'shmetro-basic': 'shanghai', 'shmetro-basic-2020': 'shanghai', 'shmetro-int': 'shanghai',
    'shmetro-osysi': 'shanghai', 'shanghai-sub-rwy': 'shanghai',
    'bjsubway-basic': 'beijing', 'bjsubway-int': 'beijing',
    'gzmtr-basic': 'guangzhou', 'gzmtr-int': 'guangzhou', 'gzmtr-int-2024': 'guangzhou',
    'mtr': 'hongkong',
    'chongqingrt-basic': 'chongqing', 'chongqingrt-int': 'chongqing',
    'chongqingrt-basic-2021': 'chongqing', 'chongqingrt-int-2021': 'chongqing',
    'jr-east-basic': 'jr', 'jr-east-imp': 'jr',
    'shenzhen-basic': 'shenzhen', 'shenzhen-int': 'shenzhen'
  };

  var FAMILY_LABEL = {
    auto: '自动（按线路图原样）',
    shanghai: '上海', beijing: '北京', guangzhou: '广州', hongkong: '香港',
    chongqing: '重庆', jr: 'JR', shenzhen: '深圳（自建）'
  };

  var INTERCHANGE = {
    'shmetro-int': 1, 'bjsubway-int': 1, 'gzmtr-int': 1, 'gzmtr-int-2024': 1,
    'mtr': 1, 'chongqingrt-int': 1, 'chongqingrt-int-2021': 1, 'jr-east-imp': 1, 'shenzhen-int': 1
  };

  /* 装饰类型：不是车站，但要画出来 */
  function isDecor(type) {
    if (!type) return true;
    if (type === 'virtual' || type === 'text' || type === 'fill' || type === 'image'
        || type === 'facilities' || type === 'master' || type === 'i18n-text') {
      return true;
    }
    return /-badge$/.test(type) || /-text$/.test(type);
  }

  function familyOf(type) { return STYLE_FAMILY[type] || null; }

  /* ---------- 小工具 ---------- */
  function num(v, d) { var n = Number(v); return isFinite(n) ? n : (d || 0); }
  function clamp(v, lo, hi) { return Math.max(lo, Math.min(hi, v)); }
  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }
  function pickName(names, lang) {
    if (!names || !names.length) return '';
    if (lang === 'en') return names[1] || names[0] || '';
    return names[0] || names[1] || '';
  }
  function normName(raw) {
    var v = String(raw == null ? '' : raw).toLowerCase().replace(/\s+/g, '').trim();
    while (v.charAt(v.length - 1) === '站') v = v.slice(0, -1);
    if (v.slice(-7) === 'station') v = v.slice(0, -7);
    return v;
  }
  function sameName(a, b) {
    if (!a || !b) return false;
    var ap = String(a).split('|'), bp = String(b).split('|');
    for (var i = 0; i < ap.length; i++) {
      if (!ap[i].trim()) continue;
      for (var j = 0; j < bp.length; j++) {
        if (!bp[j].trim()) continue;
        if (normName(ap[i]) === normName(bp[j])) return true;
      }
    }
    return false;
  }

  /* RMP 的 color 是 ["city","code","#fill","#text"]，也允许直接给字符串 */
  function colorOf(raw, index, fallback) {
    if (typeof raw === 'string' && raw.charAt(0) === '#') return raw;
    if (Array.isArray(raw)) {
      var v = raw[index];
      if (typeof v === 'string' && v.charAt(0) === '#') return v;
    }
    return fallback;
  }

  function polylineLength(pts) {
    var len = 0;
    for (var i = 1; i < pts.length; i++) {
      len += Math.hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y);
    }
    return len;
  }

  /* ---------- 主对象 ---------- */
  function create(options) {
    var svg = options.svg;
    var onStation = options.onStation || function () {};
    var scheme = {
      primary: options.primary || 'auto',
      fallback: options.fallback || 'generic-capsule',
      onlyFallback: !!options.onlyFallback
    };

    var state = {
      network: null,
      bindings: {},
      boundByKey: {},
      legendKeys: {},
      nodesByKey: {},
      k: 1, cx: 0, cy: 0, fitK: 1,
      view: { x: 0, y: 0, w: 1000, h: 1000 },
      stats: { stations: 0, edges: 0, downgraded: 0, unbound: 0, bound: 0, legend: 0, nodes: 0 },
      selected: null,
      NS: 'http://www.w3.org/2000/svg'
    };

    function svgEl(name) { return document.createElementNS(state.NS, name); }
    function set(el, attrs) {
      Object.keys(attrs).forEach(function (k) {
        if (attrs[k] == null) return;
        el.setAttribute(k, attrs[k]);
      });
      return el;
    }

    /* ---------- 数据 ---------- */
    function load() {
      return fetch('/caihong/rmp/network.json', { cache: 'no-cache' })
        .then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); })
        .then(function (network) {
          state.network = network;
          return fetch('/caihong/rmp/bindings.json', { cache: 'no-cache' })
            .then(function (r) { return r.ok ? r.json() : { stations: {} }; })
            .catch(function () { return { stations: {} }; });
        })
        .then(function (bindings) {
          state.bindings = (bindings && bindings.stations) || {};
          return fetch('/caihong/rmp/legend.json', { cache: 'no-cache' })
            .then(function (r) { return r.ok ? r.json() : null; })
            .catch(function () { return null; });
        })
        .then(function (legend) {
          indexLegend(legend);
          indexBindings();
          build();
          return state.network;
        });
    }

    function indexLegend(legend) {
      state.legendKeys = {};
      ((state.network && state.network.stations) || []).forEach(function (s) {
        if (s.legend) state.legendKeys[s.key] = true;
      });
      var keys = legend && legend.keys;
      if (Array.isArray(keys)) keys.forEach(function (k) { state.legendKeys[k] = true; });
      var disabled = legend && legend.disable;
      if (Array.isArray(disabled)) disabled.forEach(function (k) { delete state.legendKeys[k]; });
      Object.keys(state.legendKeys).forEach(function (k) { delete state.bindings[k]; });
    }

    function indexBindings() {
      state.boundByKey = {};
      var bound = 0;
      Object.keys(state.bindings).forEach(function (key) {
        var entry = state.bindings[key];
        if (entry && entry.mtr && !state.legendKeys[key]) {
          state.boundByKey[key] = entry;
          bound++;
        }
      });
      state.stats.bound = bound;
    }

    /* 节点表：新格式用 nodes；老 network.json 只有 stations，退化成「车站 + 直连边」也能画 */
    function nodeList() {
      var net = state.network || {};
      if (Array.isArray(net.nodes) && net.nodes.length) return net.nodes;
      return (net.stations || []).map(function (s) {
        return { key: s.key, x: s.x, y: s.y, type: s.type, station: true, style: s.style, names: s.names, legend: s.legend };
      });
    }

    function stationMap() {
      var map = {};
      ((state.network && state.network.stations) || []).forEach(function (s) { map[s.key] = s; });
      return map;
    }

    /* transfer 数：样式里自带就用自带，否则从相邻边推导线数（剔除 virtual） */
    function transferCount(station, edges) {
      var style = station.style || {};
      if (Array.isArray(style.transfer)) {
        var n = 0;
        style.transfer.forEach(function (group) { n += Array.isArray(group) ? group.length : 0; });
        if (n > 0) return n;
      }
      var codes = {};
      edges.forEach(function (e) {
        if (e.virtual) return;
        if (e.from !== station.key && e.to !== station.key) return;
        codes[e.lineCode || e.color || 'x'] = 1;
      });
      return Object.keys(codes).length || 1;
    }

    /* ---------- 样式解析 ---------- */
    function resolveStyle(station, edges) {
      var type = station.type || '';
      var family = familyOf(type);
      var downgraded = false;
      var mode = 'native';

      function fallbackFor() {
        downgraded = true;
        mode = 'fallback';
        var fb = scheme.fallback;
        if (FALLBACKS.indexOf(fb) < 0) fb = 'generic-capsule';
        return fb;
      }

      if (scheme.onlyFallback) return { id: fallbackFor(), mode: mode, downgraded: true };
      if (!family) return { id: fallbackFor(), mode: mode, downgraded: true };
      if (scheme.primary !== 'auto' && scheme.primary !== family) {
        return { id: fallbackFor(), mode: mode, downgraded: true };
      }
      if (INTERCHANGE[type] && transferCount(station, edges) <= 0) {
        return { id: fallbackFor(), mode: mode, downgraded: true };
      }
      return { id: type, mode: mode, downgraded: downgraded };
    }

    /* ---------- 视图 ---------- */
    function build() {
      var bounds = state.network.bounds || { minX: 0, minY: 0, width: 1000, height: 1000 };
      var pad = 80;
      state.view = {
        x: num(bounds.minX) - pad,
        y: num(bounds.minY) - pad,
        w: Math.max(1, num(bounds.width)) + pad * 2,
        h: Math.max(1, num(bounds.height)) + pad * 2
      };
      svg.setAttribute('viewBox', [state.view.x, state.view.y, state.view.w, state.view.h].join(' '));
      svg.innerHTML = '';

      var root = svgEl('g');
      root.setAttribute('id', 'rmpRoot');
      var gEdges = svgEl('g');
      var gDecor = svgEl('g');
      var gStations = svgEl('g');
      var gLabels = svgEl('g');
      root.appendChild(gEdges);
      root.appendChild(gDecor);
      root.appendChild(gStations);
      root.appendChild(gLabels);
      svg.appendChild(root);

      state.root = root; state.gEdges = gEdges; state.gDecor = gDecor;
      state.gStations = gStations; state.gLabels = gLabels;

      paint();
      fit();
    }

    function paint() {
      var net = state.network || {};
      var nodes = nodeList();
      var edges = net.edges || [];

      state.nodesByKey = {};
      nodes.forEach(function (n) { state.nodesByKey[n.key] = n; });
      var byKey = state.nodesByKey;

      state.gEdges.innerHTML = '';
      state.gDecor.innerHTML = '';
      state.gStations.innerHTML = '';
      state.gLabels.innerHTML = '';
      state.stats.downgraded = 0;
      state.stats.unbound = 0;
      state.stats.nodes = nodes.length;

      /* ---- 1. 线：完全按每条边的几何类型画，端点可以是虚拟节点 ---- */
      edges.slice().sort(function (a, b) { return num(a.zIndex) - num(b.zIndex); }).forEach(function (e) {
        if (e.visible === false) return;
        var a = byKey[e.from], b = byKey[e.to];
        if (!a || !b) return;
        var d = edgePath(e, a, b);
        if (!d) return;
        var path = svgEl('path');
        path.setAttribute('d', d);
        path.setAttribute('fill', 'none');
        path.setAttribute('stroke', e.color || 'var(--muted, #8b949e)');
        path.setAttribute('stroke-width', String(num(e.strokeWidth, 7)));
        path.setAttribute('stroke-linecap', 'round');
        path.setAttribute('stroke-linejoin', 'round');
        if (e.virtual) path.setAttribute('opacity', '0.45');
        var styleId = String(e.strokeStyle || '');
        if (styleId.indexOf('constr') >= 0) path.setAttribute('stroke-dasharray', '10 8');
        state.gEdges.appendChild(path);
      });

      /* ---- 2. 装饰节点：文本、线名号牌、色块、图片、未知类型 ---- */
      nodes.forEach(function (n) {
        if (n.visible === false) return;
        if (n.station) return;
        if (n.type === 'virtual') return;     // 只作拐点，不画东西
        drawDecoration(n);
      });

      /* ---- 3. 车站（图例元素单独画） ---- */
      var stations = (net.stations || []).map(function (s) {
        var n = byKey[s.key];
        return Object.assign({}, s, { _node: n || null });
      });
      stations.forEach(function (s) {
        if (state.legendKeys[s.key]) return;
        drawStation(s, edges);
      });

      state.stats.stations = stations.filter(function (s) { return !state.legendKeys[s.key]; }).length;
      state.stats.legend = stations.filter(function (s) { return !!state.legendKeys[s.key]; }).length;
      state.stats.edges = edges.filter(function (e) { return e.visible !== false; }).length;

      drawLegend(stations, edges);
    }

    /* ---------- 边几何 ----------
     * 严格照 RailMapPainter 的路径生成器来（src/components/svgs/lines/paths/*）：
     *   diagonal      —— 先沿主轴走，再折 45° 斜切到终点（就是「135° 折线」），拐角可倒圆
     *   perpendicular —— L 形，startFrom 决定先横还是先竖，offset 沿首段法向偏移
     *   simple/move/fluid/shinkansen —— 有 controlPoints 走三次贝塞尔，否则直线
     * 圆角算法对齐 RMP 的 roundPathCorners：圆角半径不超过相邻段长度，
     * 用两段对称三次贝塞尔近似（控制点取在圆角端点与拐点的中点）。
     */

    function roundedPath(pts, radius) {
      if (pts.length < 2) return '';
      var d = 'M' + r(pts[0].x) + ',' + r(pts[0].y);
      for (var i = 1; i < pts.length; i++) {
        if (i < pts.length - 1 && radius > 0) {
          var P = pts[i], A = pts[i - 1], B = pts[i + 1];
          var l1 = Math.hypot(P.x - A.x, P.y - A.y) || 1;
          var l2 = Math.hypot(B.x - P.x, B.y - P.y) || 1;
          var t1 = Math.min(radius, l1) / l1;
          var t2 = Math.min(radius, l2) / l2;
          var s1 = { x: P.x - (P.x - A.x) * t1, y: P.y - (P.y - A.y) * t1 };
          var e1 = { x: P.x + (B.x - P.x) * t2, y: P.y + (B.y - P.y) * t2 };
          var c1 = { x: s1.x + (P.x - s1.x) * 0.5, y: s1.y + (P.y - s1.y) * 0.5 };
          var c2 = { x: e1.x + (P.x - e1.x) * 0.5, y: e1.y + (P.y - e1.y) * 0.5 };
          d += 'L' + r(s1.x) + ',' + r(s1.y)
            + 'C' + r(c1.x) + ',' + r(c1.y) + ' ' + r(c2.x) + ',' + r(c2.y) + ' ' + r(e1.x) + ',' + r(e1.y);
        } else {
          d += 'L' + r(pts[i].x) + ',' + r(pts[i].y);
        }
      }
      return d;
    }

    function edgePath(e, a, b) {
      var type = e.type || e.path || 'simple';
      var p = e.params || {};
      var from = { x: num(a.x), y: num(a.y) };
      var to = { x: num(b.x), y: num(b.y) };
      var startFrom = p.startFrom === 'to' ? 'to' : 'from';
      var radius = num(p.roundCornerFactor, 0);

      if (type === 'diagonal') {
        // RMP：把起点固定成 p1；横向差 > 纵向差时先横走，否则先竖走
        var flip = startFrom === 'to';
        var x1a = flip ? to.x : from.x, y1a = flip ? to.y : from.y;
        var x2a = flip ? from.x : to.x, y2a = flip ? from.y : to.y;
        var off1 = flip ? num(p.offsetTo, 0) : num(p.offsetFrom, 0);
        var off2 = flip ? num(p.offsetFrom, 0) : num(p.offsetTo, 0);
        var hv = Math.abs(x2a - x1a) < Math.abs(y2a - y1a) ? 'vertical' : 'horizontal';
        var dx1 = hv === 'horizontal' ? 0 : off1;
        var dy1 = hv === 'horizontal' ? off1 : 0;
        var dx2 = off2 * Math.SQRT1_2;
        var dy2 = off2 * Math.SQRT1_2 * ((x2a - x1a) * (y2a - y1a) < 0 ? 1 : -1);
        var x1b = x1a + dx1, y1b = y1a + dy1, x2b = x2a + dx2, y2b = y2a + dy2;
        var mx = hv === 'horizontal'
          ? x2b + Math.abs(y2b - y1b) * (x2b - x1b > 0 ? -1 : 1)
          : x1b;
        var my = hv === 'horizontal'
          ? y1b
          : y2b + Math.abs(x2b - x1b) * (y2b - y1b > 0 ? -1 : 1);
        var s1 = flip ? { x: x2b, y: y2b } : { x: x1b, y: y1b };
        var s2 = flip ? { x: x1b, y: y1b } : { x: x2b, y: y2b };
        var mid = hv === 'horizontal' ? { x: mx, y: my } : { x: mx, y: my };
        return roundedPath([s1, mid, s2], radius);
      }

      if (type === 'perpendicular') {
        var oF = startFrom === 'from' ? num(p.offsetFrom, 0) : num(p.offsetTo, 0);
        var oT = startFrom === 'from' ? num(p.offsetTo, 0) : num(p.offsetFrom, 0);
        var pts;
        if (startFrom === 'from') {
          pts = [
            { x: from.x, y: from.y + oF },
            { x: to.x + oT, y: from.y + oF },
            { x: to.x + oT, y: to.y }
          ];
        } else {
          pts = [
            { x: from.x + oF, y: from.y },
            { x: from.x + oF, y: to.y + oT },
            { x: to.x, y: to.y + oT }
          ];
        }
        return roundedPath(pts, radius);
      }

      if (type === 'move' || type === 'fluid' || type === 'shinkansen') {
        var cps = p.controlPoints;
        if (Array.isArray(cps) && cps.length >= 2) {
          var c1 = cps[0], c2 = cps[1];
          return 'M' + r(from.x) + ',' + r(from.y)
            + 'C' + r(num(c1.x)) + ',' + r(num(c1.y)) + ' ' + r(num(c2.x)) + ',' + r(num(c2.y)) + ' ' + r(to.x) + ',' + r(to.y);
        }
        if (cps && typeof cps === 'object') {
          return 'M' + r(from.x) + ',' + r(from.y)
            + 'C' + r(num(cps.x1)) + ',' + r(num(cps.y1)) + ' ' + r(num(cps.x2)) + ',' + r(num(cps.y2)) + ' ' + r(to.x) + ',' + r(to.y);
        }
      }

      // simple / direct
      return 'M' + r(from.x) + ',' + r(from.y) + 'L' + r(to.x) + ',' + r(to.y);
    }

    function r(v) { return Math.round(num(v) * 100) / 100; }

    /* ---------- 装饰节点 ---------- */
    function drawDecoration(n) {
      var style = n.style || {};
      var type = n.type || '';

      if (type === 'text' || /-text$/.test(type)) {
        var text = svgEl('text');
        var content = String(style.content == null ? (n.names ? pickName(n.names, 'zh') : '') : style.content);
        if (!content) return;
        set(text, {
          x: n.x,
          y: n.y,
          'font-size': num(style.fontSize, 16),
          'text-anchor': style.textAnchor || 'middle',
          'dominant-baseline': style.dominantBaseline || 'middle',
          fill: colorOf(style.color, 2, 'var(--text, #1b2434)'),
          'font-weight': style.bold === 'bold' ? '700' : null,
          'font-style': style.italic === 'italic' ? 'italic' : null,
          'style': 'user-select:none'
        });
        var rot = num(style.rotate, 0);
        if (rot) text.setAttribute('transform', 'rotate(' + rot + ' ' + num(n.x) + ' ' + num(n.y) + ')');
        text.textContent = content;
        state.gDecor.appendChild(text);
        return;
      }

      if (/-badge$/.test(type)) {
        var names = n.names || style.names || [];
        var label = pickName(names, 'zh') || (style.lineCode || '');
        if (!label) return;
        var fill = colorOf(style.color, 2, 'var(--muted, #8b949e)');
        var fg = colorOf(style.color, 3, '#fff');
        var fs = 13;
        var w = Math.max(28, label.length * fs * 0.92 + 18);
        var h = 22;
        var g = svgEl('g');
        var rect = svgEl('rect');
        set(rect, {
          x: num(n.x) - w / 2, y: num(n.y) - h / 2, width: w, height: h,
          rx: h / 2, fill: fill
        });
        var t = svgEl('text');
        set(t, {
          x: num(n.x), y: num(n.y) + 1, 'font-size': fs, 'text-anchor': 'middle',
          'dominant-baseline': 'middle', fill: fg, style: 'user-select:none'
        });
        t.textContent = label;
        g.appendChild(rect);
        g.appendChild(t);
        state.gDecor.appendChild(g);
        return;
      }

      if (type === 'fill') {
        // 填充块（若 RMP 给了宽高就画矩形，否则忽略）
        var w2 = num(style.width, 0), h2 = num(style.height, 0);
        if (w2 > 0 && h2 > 0) {
          var box = svgEl('rect');
          set(box, {
            x: num(n.x) - w2 / 2, y: num(n.y) - h2 / 2, width: w2, height: h2,
            fill: colorOf(style.color, 2, 'transparent'), 'fill-opacity': 0.25
          });
          state.gDecor.appendChild(box);
        }
        return;
      }

      if (type === 'image') {
        var href = style.href || style.url || style.src;
        if (!href) return;
        var img = svgEl('image');
        set(img, {
          x: num(n.x) - num(style.width, 40) / 2,
          y: num(n.y) - num(style.height, 40) / 2,
          width: num(style.width, 40), height: num(style.height, 40),
          href: href
        });
        state.gDecor.appendChild(img);
        return;
      }

      // 未知装饰：带站名就画个小圈，避免整块丢失
      if (n.names && n.names.length) {
        var dot = svgEl('circle');
        set(dot, { cx: n.x, cy: n.y, r: 4, fill: 'var(--muted, #8b949e)' });
        state.gDecor.appendChild(dot);
      }
    }

    /* ---------- 车站 ---------- */
    function drawStation(s, edges) {
      var boundEntry = state.boundByKey[s.key];
      var style = resolveStyle(s, edges);
      if (style.downgraded) state.stats.downgraded++;
      if (!boundEntry) state.stats.unbound++;

      var isInt = style.mode === 'native' ? !!INTERCHANGE[style.id] : (style.id === 'generic-capsule');
      var count = isInt ? transferCount(s, edges) : 1;

      var g = svgEl('g');
      g.setAttribute('data-key', s.key);
      g.setAttribute('class', 'rmp-st' + (boundEntry ? '' : ' rmp-st--unbound'));

      var stroke = boundEntry ? 'var(--text, #1b2434)' : 'var(--muted, #8b949e)';
      var dash = boundEntry ? null : '5 4';
      var shape = stationShape(s, style.id, isInt, count, stroke, edges);
      if (dash) shape.setAttribute('stroke-dasharray', dash);
      g.appendChild(shape);

      var hit = svgEl('circle');
      set(hit, { cx: s.x, cy: s.y, r: 20, fill: 'transparent', style: 'cursor:pointer' });
      g.appendChild(hit);

      g.addEventListener('click', function (ev) {
        ev.stopPropagation();
        select(s.key);
        onStation(s.key, boundEntry || null);
      });
      state.gStations.appendChild(g);

      var label = svgEl('text');
      var offset = labelOffset(s, isInt, count);
      set(label, {
        x: num(s.x) + offset.dx,
        y: num(s.y) + offset.dy,
        'text-anchor': offset.anchor,
        'dominant-baseline': offset.baseline,
        'font-size': 15,
        fill: 'var(--text, #1b2434)',
        style: 'pointer-events:none;user-select:none'
      });
      label.textContent = pickName(s.names, 'zh');
      state.gLabels.appendChild(label);

      s._label = label;
      s._shape = shape;
    }

    function stationShape(s, styleId, isInt, count, stroke, edges) {
      var x = num(s.x), y = num(s.y);
      var shape;
      if (styleId === 'generic-dot') {
        shape = set(svgEl('circle'), {
          cx: x, cy: y, r: 7, fill: pickColor(s, edges), stroke: stroke, 'stroke-width': 2
        });
      } else if (styleId === 'generic-ring') {
        shape = set(svgEl('circle'), {
          cx: x, cy: y, r: 8, fill: 'var(--panel-solid, #fff)', stroke: pickColor(s, edges), 'stroke-width': 5
        });
      } else if (isInt) {
        var w = 30 + Math.max(0, Math.min(count - 1, 4)) * 9;
        shape = set(svgEl('rect'), {
          x: x - w / 2, y: y - 8, width: w, height: 16, rx: 8,
          fill: 'var(--panel-solid, #fff)', stroke: stroke, 'stroke-width': 3
        });
      } else {
        shape = set(svgEl('circle'), {
          cx: x, cy: y, r: 7.5, fill: 'var(--panel-solid, #fff)', stroke: stroke, 'stroke-width': 3
        });
      }
      return shape;
    }

    /* 图例元素：照原样式画，整层 pointer-events:none，不可绑定、不可点 */
    function drawLegend(stations, edges) {
      var g = svgEl('g');
      g.setAttribute('id', 'rmpLegendLayer');
      g.setAttribute('style', 'pointer-events:none');
      stations.forEach(function (s) {
        if (!state.legendKeys[s.key]) return;
        var isInt = INTERCHANGE[s.type] || (s.style && Array.isArray(s.style.transfer) && s.style.transfer.length > 0);
        var shape = stationShape(s, isInt ? 'generic-capsule' : 'gzmtr-basic', isInt, 1, pickColor(s, edges), edges);
        shape.setAttribute('fill', 'var(--panel-solid, #fff)');
        g.appendChild(shape);
        // 图例样例的站名按 RMP 原生度量还原（站点内部坐标要乘 0.57915）：
        //   字号 zh 13.13 × 0.57915 ≈ 7.6；顶部 baseline ≈ -9.6；左右 ±8.7；底部 ≈ +13.4
        // 不这样摆，15px 的站名会把上一行的样例压住（这正是「图例站名位置不对」的来源）。
        var st2 = s.style || {};
        var ox = st2.nameOffsetX || 'middle', oy = st2.nameOffsetY || 'top';
        var ps = st2.preciseNameOffsets || null;
        var lx = 0, ly = -10, anchor = 'middle', baseline = 'auto';
        if (oy === 'top') { ly = -10; baseline = 'auto'; }
        else if (oy === 'bottom') { ly = 15; baseline = 'auto'; }
        else { ly = 3; baseline = 'middle'; }
        if (ox === 'left') { lx = -10; anchor = 'end'; }
        else if (ox === 'right') { lx = 10; anchor = 'start'; }
        var label = svgEl('text');
        set(label, {
          x: ps ? num(s.x) + num(ps.x) : num(s.x) + lx,
          y: ps ? num(s.y) + num(ps.y) : num(s.y) + ly,
          'text-anchor': (ps && ps.anchor) || anchor,
          'dominant-baseline': baseline,
          'font-size': 9,
          fill: 'var(--text, #1b2434)'
        });
        label.textContent = pickName(s.names, 'zh');
        g.appendChild(label);
      });
      state.gLabels.appendChild(g);
    }

    function pickColor(station, edges) {
      for (var i = 0; i < edges.length; i++) {
        var e = edges[i];
        if (e.virtual) continue;
        if ((e.from === station.key || e.to === station.key) && e.color) return e.color;
      }
      return '#8b949e';
    }

    function labelOffset(station, isInt, count) {
      var style = station.style || {};
      var x = style.nameOffsetX || 'middle';
      var y = style.nameOffsetY || 'top';
      var halfH = isInt ? 12 : 10;
      var halfW = isInt ? (30 + Math.max(0, Math.min(count - 1, 4)) * 9) / 2 : 10;
      if (y === 'top') {
        return { dx: x === 'right' ? halfW : x === 'left' ? -halfW : 0, dy: -halfH - 6, anchor: x === 'left' ? 'end' : x === 'right' ? 'start' : 'middle', baseline: 'auto' };
      }
      if (y === 'bottom') {
        return { dx: x === 'right' ? halfW : x === 'left' ? -halfW : 0, dy: halfH + 17, anchor: x === 'left' ? 'end' : x === 'right' ? 'start' : 'middle', baseline: 'auto' };
      }
      if (x === 'left') return { dx: -halfW - 8, dy: 5, anchor: 'end', baseline: 'middle' };
      if (x === 'right') return { dx: halfW + 8, dy: 5, anchor: 'start', baseline: 'middle' };
      return { dx: 0, dy: 5, anchor: 'middle', baseline: 'middle' };
    }

    function select(key) {
      state.selected = key;
      var stations = (state.network && state.network.stations) || [];
      stations.forEach(function (s) {
        if (!s._shape) return;
        var active = s.key === key;
        s._shape.setAttribute('stroke-width', active ? '5' : '3');
        if (s._label) {
          s._label.setAttribute('font-weight', active ? '700' : '400');
          s._label.setAttribute('fill', active ? 'var(--accent, #2f6fed)' : 'var(--text, #1b2434)');
        }
      });
    }

    /* ---------- 变换 / 手势 ----------
     * 用 viewBox 做缩放：浏览器对「带 viewBox 的 svg 里的 <g transform>」表现不一致
     * （有的版本不重排、getScreenCTM 也对不上），直接改 viewBox 最稳，且和页面另一张图观感一致。
     * 视图状态：k 倍率 + 内容中心 (cx, cy)；viewBox = (cx ± view.w/2k, cy ± view.h/2k)。
     */
    function vb() {
      var w = state.view.w / state.k, h = state.view.h / state.k;
      return { x: state.cx - w / 2, y: state.cy - h / 2, w: w, h: h };
    }

    function applyTransform() {
      var b = vb();
      svg.setAttribute('viewBox', [b.x.toFixed(2), b.y.toFixed(2), b.w.toFixed(2), b.h.toFixed(2)].join(' '));
    }

    function fit() {
      state.k = 1;
      state.cx = state.view.x + state.view.w / 2;
      state.cy = state.view.y + state.view.h / 2;
      state.fitK = 1;
      applyTransform();
    }

    /* 以内容坐标为锚点缩放：锚点下的图形保持不动 */
    function zoomAtContent(px, py, factor) {
      var k2 = clamp(state.k * factor, 0.25, 12);
      var b = vb();
      var fx = (px - b.x) / b.w;
      var fy = (py - b.y) / b.h;
      var w2 = state.view.w / k2, h2 = state.view.h / k2;
      state.cx = px + (0.5 - fx) * w2;
      state.cy = py + (0.5 - fy) * h2;
      state.k = k2;
      applyTransform();
    }

    function zoomAtView(vx, vy, factor) {
      // vx/vy 是 viewBox 坐标（视图空间的点），换成内容坐标再缩放
      var b = vb();
      var fx = (vx - b.x) / b.w, fy = (vy - b.y) / b.h;
      zoomAtContent(state.cx - state.view.w / 2 + fx * state.view.w, state.cy - state.view.h / 2 + fy * state.view.h, factor);
    }

    function zoomBy(factor) {
      zoomAtContent(state.cx, state.cy, factor);
    }

    function clientToContent(clientX, clientY) {
      var rect = svg.getBoundingClientRect();
      var b = vb();
      var w = rect.width || 1, h = rect.height || 1;
      return {
        x: b.x + (clientX - rect.left) / w * b.w,
        y: b.y + (clientY - rect.top) / h * b.h
      };
    }

    function clientFraction(clientX, clientY) {
      var rect = svg.getBoundingClientRect();
      var w = rect.width || 1, h = rect.height || 1;
      return { fx: (clientX - rect.left) / w, fy: (clientY - rect.top) / h };
    }

    function focusKey(key) {
      var s = ((state.network && state.network.stations) || []).filter(function (x) { return x.key === key; })[0];
      if (!s) return;
      state.k = 2.2;
      state.cx = num(s.x);
      state.cy = num(s.y);
      applyTransform();
      select(key);
    }

    /* 单指拖拽 + 双指捏合（Pointer Events 在 iPadOS / iOS Safari 13+ 都可用） */
    var pointers = {};
    var drag = null;
    var pinch = null;

    function pointerList() { return Object.keys(pointers).map(function (k) { return pointers[k]; }); }

    function pinchState() {
      var ps = pointerList();
      if (ps.length < 2) return null;
      var d = Math.hypot(ps[0].x - ps[1].x, ps[0].y - ps[1].y) || 1;
      var mid = { x: (ps[0].x + ps[1].x) / 2, y: (ps[0].y + ps[1].y) / 2 };
      return { d: d, mid: mid };
    }

    svg.addEventListener('pointerdown', function (ev) {
      pointers[ev.pointerId] = { x: ev.clientX, y: ev.clientY };
      try { svg.setPointerCapture(ev.pointerId); } catch (e) { }
      if (Object.keys(pointers).length === 1) {
        drag = { x: ev.clientX, y: ev.clientY, cx: state.cx, cy: state.cy };
        pinch = null;
      } else if (Object.keys(pointers).length === 2) {
        drag = null;
        var st = pinchState();
        pinch = st ? { d: st.d, k: state.k, anchor: clientToContent(st.mid.x, st.mid.y) } : null;
      }
    });

    svg.addEventListener('pointermove', function (ev) {
      if (!pointers[ev.pointerId]) return;
      pointers[ev.pointerId] = { x: ev.clientX, y: ev.clientY };

      if (Object.keys(pointers).length >= 2) {
        var st = pinchState();
        if (!st) return;
        if (!pinch) {
          pinch = { d: st.d, k: state.k, anchor: clientToContent(st.mid.x, st.mid.y) };
          return;
        }
        var k2 = clamp(pinch.k * (st.d / (pinch.d || 1)), 0.25, 12);
        var f = clientFraction(st.mid.x, st.mid.y);
        var w2 = state.view.w / k2, h2 = state.view.h / k2;
        state.cx = pinch.anchor.x + (0.5 - f.fx) * w2;
        state.cy = pinch.anchor.y + (0.5 - f.fy) * h2;
        state.k = k2;
        applyTransform();
        return;
      }

      if (!drag) return;
      var b = vb();
      var rect = svg.getBoundingClientRect();
      state.cx = drag.cx - (ev.clientX - drag.x) / (rect.width || 1) * b.w;
      state.cy = drag.cy - (ev.clientY - drag.y) / (rect.height || 1) * b.h;
      applyTransform();
    });

    function endPointer(ev) {
      delete pointers[ev.pointerId];
      try { svg.releasePointerCapture(ev.pointerId); } catch (e) { }
      if (Object.keys(pointers).length < 2) pinch = null;
      if (Object.keys(pointers).length === 1) {
        var ps = pointerList();
        drag = { x: ps[0].x, y: ps[0].y, cx: state.cx, cy: state.cy };
      }
      if (Object.keys(pointers).length === 0) drag = null;
    }
    svg.addEventListener('pointerup', endPointer);
    svg.addEventListener('pointercancel', endPointer);
    svg.addEventListener('pointerleave', endPointer);

    /* 滚轮 / 触控板：按住 ctrl 的手势是 Safari 的捏合，deltaY 很细，按比例缩 */
    svg.addEventListener('wheel', function (ev) {
      ev.preventDefault();
      var factor = ev.ctrlKey ? Math.exp(-ev.deltaY * 0.01) : (ev.deltaY < 0 ? 1.12 : 0.89);
      var c = clientToContent(ev.clientX, ev.clientY);
      zoomAtContent(c.x, c.y, factor);
    }, { passive: false });

    /* iOS / iPadOS Safari 的页面级捏合与双击缩放：拦住，不让整个网页被放大 */
    ['gesturestart', 'gesturechange', 'gestureend'].forEach(function (name) {
      svg.addEventListener(name, function (ev) { ev.preventDefault(); }, { passive: false });
    });
    svg.addEventListener('dblclick', function (ev) { ev.preventDefault(); });

    /* ---------- 对外 ---------- */
    return {
      load: load,
      setScheme: function (next) {
        scheme.primary = next.primary || scheme.primary;
        scheme.fallback = next.fallback || scheme.fallback;
        if (next.onlyFallback != null) scheme.onlyFallback = !!next.onlyFallback;
        if (state.network) { paint(); fit(); }
      },
      scheme: scheme,
      stats: function () { return state.stats; },
      // 覆盖绑定表并重画（页面内的绑定编辑器用；下载的 bindings.json 与这里的结构一致）
      setBindings: function (map) {
        state.bindings = map || {};
        indexBindings();
        if (state.network) build();
        return state.stats;
      },
      stations: function () { return ((state.network && state.network.stations) || []); },
      binding: function (key) {
        if (state.legendKeys[key]) return null;
        return state.boundByKey[key] || null;
      },
      isLegend: function (key) { return !!state.legendKeys[key]; },
      legendKeys: function () { return Object.keys(state.legendKeys); },
      station: function (key) {
        return ((state.network && state.network.stations) || []).filter(function (s) { return s.key === key; })[0] || null;
      },
      fit: fit,
      zoomBy: zoomBy,
      focusKey: focusKey,
      sameName: sameName,
      pickName: pickName,
      network: function () { return state.network; }
    };
  }

  global.CaihongRmp = {
    create: create,
    families: FAMILY_LABEL,
    familyOf: familyOf,
    sameName: sameName,
    pickName: pickName,
    isDecor: isDecor
  };
})(window);
