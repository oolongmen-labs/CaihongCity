/*
 * 彩虹市：交通 · 标准线路图渲染器（render.js）
 *
 * 输入：/caihong/rmp/network.json（由 `caihongtransit import-rmp` 归一化）
 *       /caihong/rmp/bindings.json（车站级绑定，可选）
 * 输出：纯 SVG（不依赖 WebGL）
 *
 * 设计约束：
 *   - 与内置页面的自动线网图共用同一套 CSS 变量（--text / --muted / --stage …），
 *     因此深浅色、字号、配色都跟着页面走，不在这里写死颜色。
 *   - 样式解析永远不失败：JSON 自带 → 图结构推导 → 样式默认值 → 副方案 → 通用兜底。
 *   - 这个文件是「可以换的」：用户改 map/rmp/render.js 就会覆盖内置实现，
 *     所以对外接口（CaihongRmp.create）要保持稳定。
 */
(function (global) {
  'use strict';

  var FALLBACKS = ['generic-dot', 'generic-capsule', 'generic-ring'];

  /* 19 个受支持的样式 → 体系。与工具侧 Styles.java 保持一致。 */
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

  function familyOf(type) { return STYLE_FAMILY[type] || null; }

  /* ---------- 小工具 ---------- */
  function num(v, d) { var n = Number(v); return isFinite(n) ? n : (d || 0); }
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
  /* 归一化：去空白、小写、去结尾「站」/station —— 用于折叠副标题 */
  function normName(raw) {
    var v = String(raw == null ? '' : raw).toLowerCase().replace(/\s+/g, '').trim();
    while (v.charAt(v.length - 1) === '站') v = v.slice(0, -1);
    if (v.slice(-7) === 'station') v = v.slice(0, -7);
    return v;
  }
  /* 绑定名与线路图名是否同一个站（中英双比，任一相同即视作相同） */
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
      k: 1, tx: 0, ty: 0, fitK: 1,
      legendKeys: {},
      stats: { stations: 0, edges: 0, downgraded: 0, unbound: 0, bound: 0, legend: 0 },
      selected: null,
      NS: 'http://www.w3.org/2000/svg'
    };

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

    /* 图例元素：来自两处 —— 导入时就标好的（network.stations[].legend），以及事后用工具补标的 legend.json。
       它们只作为图画出图，不参与绑定、不响应点击、不计入站数/绑定数。 */
    function indexLegend(legend) {
      state.legendKeys = {};
      ((state.network && state.network.stations) || []).forEach(function (s) {
        if (s.legend) state.legendKeys[s.key] = true;
      });
      var keys = legend && legend.keys;
      if (Array.isArray(keys)) keys.forEach(function (k) { state.legendKeys[k] = true; });
      // 工具里「取消图例」过的自动标记：从集合里去掉
      var disabled = legend && legend.disable;
      if (Array.isArray(disabled)) disabled.forEach(function (k) { delete state.legendKeys[k]; });
      // 图例元素即使被误绑定也不生效
      Object.keys(state.legendKeys).forEach(function (k) { delete state.bindings[k]; });
    }

    function indexBindings() {
      state.boundByKey = {};
      var bound = 0;
      Object.keys(state.bindings).forEach(function (key) {
        var entry = state.bindings[key];
        if (entry && entry.mtr) { state.boundByKey[key] = entry; bound++; }
      });
      state.stats.bound = bound;
    }

    /* ---------- 几何 ---------- */
    function stationMap() {
      var map = {};
      (state.network.stations || []).forEach(function (s) { map[s.key] = s; });
      return map;
    }

    /* transfer 数：样式里自带就用自带的，否则从相邻边推导线数（剔除 virtual） */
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
      // 换乘站但拿不到 transfer → 会画成小圆点，先降级到副方案更稳
      if (INTERCHANGE[type] && transferCount(station, edges) <= 0) {
        return { id: fallbackFor(), mode: mode, downgraded: true };
      }
      return { id: type, mode: mode, downgraded: downgraded };
    }

    /* ---------- 构建 ---------- */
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

      var root = document.createElementNS(state.NS, 'g');
      root.setAttribute('id', 'rmpRoot');
      var gLines = document.createElementNS(state.NS, 'g');
      var gStations = document.createElementNS(state.NS, 'g');
      var gLabels = document.createElementNS(state.NS, 'g');
      var gSel = document.createElementNS(state.NS, 'g');
      root.appendChild(gLines); root.appendChild(gStations);
      root.appendChild(gLabels); root.appendChild(gSel);
      svg.appendChild(root);
      state.root = root; state.gLines = gLines; state.gStations = gStations;
      state.gLabels = gLabels; state.gSel = gSel;

      paint();
      fit();
    }

    function paint() {
      var network = state.network;
      var stations = network.stations || [];
      var edges = network.edges || [];
      var byKey = {};
      stations.forEach(function (s) { byKey[s.key] = s; });

      state.gLines.innerHTML = '';
      state.gStations.innerHTML = '';
      state.gLabels.innerHTML = '';
      state.gSel.innerHTML = '';
      state.stats.downgraded = 0;
      state.stats.unbound = 0;

      /* --- 线：同走廊（同一对车站）的并行线按顺序横向错开 --- */
      var corridors = {};
      edges.forEach(function (e) {
        if (!byKey[e.from] || !byKey[e.to]) return;   // 端点不是车站（虚拟换乘/装饰线）
        var key = [e.from, e.to].sort().join('~');
        (corridors[key] = corridors[key] || []).push(e);
      });

      Object.keys(corridors).forEach(function (key) {
        var group = corridors[key];
        group.forEach(function (e, i) {
          var a = byKey[e.from], b = byKey[e.to];
          var ox = 0, oy = 0;
          if (group.length > 1) {
            var dx = b.x - a.x, dy = b.y - a.y;
            var len = Math.sqrt(dx * dx + dy * dy) || 1;
            var off = (i - (group.length - 1) / 2) * 7;
            ox = -dy / len * off;
            oy = dx / len * off;
          }
          var line = document.createElementNS(state.NS, 'line');
          line.setAttribute('x1', a.x + ox); line.setAttribute('y1', a.y + oy);
          line.setAttribute('x2', b.x + ox); line.setAttribute('y2', b.y + oy);
          line.setAttribute('stroke', e.color || '#8b949e');
          line.setAttribute('stroke-width', '7');
          line.setAttribute('stroke-linecap', 'round');
          line.setAttribute('opacity', e.virtual ? '0.45' : '1');
          if (e.strokeStyle && e.strokeStyle.indexOf('constr') >= 0) line.setAttribute('stroke-dasharray', '10 8');
          state.gLines.appendChild(line);
        });
      });

      /* --- 站 --- */
      stations.forEach(function (s) {
        if (state.legendKeys[s.key]) return;   // 图例元素单独画，见 paintLegend
        var boundEntry = state.boundByKey[s.key];
        var style = resolveStyle(s, edges);
        if (style.downgraded) state.stats.downgraded++;
        if (!boundEntry) state.stats.unbound++;

        var isInt = style.mode === 'native' ? !!INTERCHANGE[style.id] : (style.id === 'generic-capsule');
        var count = isInt ? transferCount(s, edges) : 1;

        var g = document.createElementNS(state.NS, 'g');
        g.setAttribute('data-key', s.key);
        g.setAttribute('class', 'rmp-st' + (boundEntry ? '' : ' rmp-st--unbound'));

        var stroke = boundEntry ? 'var(--text, #1b2434)' : 'var(--muted, #8b949e)';
        var dash = boundEntry ? null : '5 4';

        var shape;
        if (style.id === 'generic-dot') {
          shape = document.createElementNS(state.NS, 'circle');
          shape.setAttribute('cx', s.x); shape.setAttribute('cy', s.y); shape.setAttribute('r', '7');
          shape.setAttribute('fill', pickColor(s, edges));
          shape.setAttribute('stroke', stroke);
          shape.setAttribute('stroke-width', '2');
        } else if (style.id === 'generic-ring') {
          shape = document.createElementNS(state.NS, 'circle');
          shape.setAttribute('cx', s.x); shape.setAttribute('cy', s.y); shape.setAttribute('r', '8');
          shape.setAttribute('fill', 'var(--panel-solid, #fff)');
          shape.setAttribute('stroke', pickColor(s, edges));
          shape.setAttribute('stroke-width', '5');
        } else if (isInt) {
          var w = 30 + Math.max(0, Math.min(count - 1, 4)) * 9;
          shape = document.createElementNS(state.NS, 'rect');
          shape.setAttribute('x', s.x - w / 2); shape.setAttribute('y', s.y - 8);
          shape.setAttribute('width', w); shape.setAttribute('height', '16');
          shape.setAttribute('rx', '8');
          shape.setAttribute('fill', 'var(--panel-solid, #fff)');
          shape.setAttribute('stroke', stroke);
          shape.setAttribute('stroke-width', '3');
        } else {
          shape = document.createElementNS(state.NS, 'circle');
          shape.setAttribute('cx', s.x); shape.setAttribute('cy', s.y); shape.setAttribute('r', '7.5');
          shape.setAttribute('fill', 'var(--panel-solid, #fff)');
          shape.setAttribute('stroke', stroke);
          shape.setAttribute('stroke-width', '3');
        }
        if (dash) shape.setAttribute('stroke-dasharray', dash);
        g.appendChild(shape);

        var hit = document.createElementNS(state.NS, 'circle');
        hit.setAttribute('cx', s.x); hit.setAttribute('cy', s.y); hit.setAttribute('r', '20');
        hit.setAttribute('fill', 'transparent');
        hit.setAttribute('style', 'cursor:pointer');
        g.appendChild(hit);

        g.addEventListener('click', function (ev) {
          ev.stopPropagation();
          select(s.key);
          onStation(s.key, boundEntry || null);
        });
        state.gStations.appendChild(g);

        /* --- 站名 --- */
        var label = document.createElementNS(state.NS, 'text');
        var offset = labelOffset(s, isInt, count);
        label.setAttribute('x', s.x + offset.dx);
        label.setAttribute('y', s.y + offset.dy);
        label.setAttribute('text-anchor', offset.anchor);
        label.setAttribute('dominant-baseline', offset.baseline);
        label.setAttribute('font-size', '15');
        label.setAttribute('fill', 'var(--text, #1b2434)');
        label.setAttribute('style', 'pointer-events:none;user-select:none');
        label.textContent = pickName(s.names, 'zh');
        state.gLabels.appendChild(label);

        s._label = label;
        s._shape = shape;
      });

      state.stats.stations = stations.filter(function (s) { return !state.legendKeys[s.key]; }).length;
      state.stats.legend = stations.filter(function (s) { return !!state.legendKeys[s.key]; }).length;
      state.stats.edges = Object.keys(corridors).length;
      paintLegend(byKey);
    }

    /* 图例元素：按原样式画出来，但整组 pointer-events:none，没有热区、没有 click */
    function paintLegend(byKey) {
      var network = state.network || {};
      var stations = network.stations || [];
      var edges = network.edges || [];
      var g = document.createElementNS(state.NS, 'g');
      g.setAttribute('id', 'rmpLegendLayer');
      g.setAttribute('style', 'pointer-events:none');
      stations.forEach(function (s) {
        if (!state.legendKeys[s.key]) return;
        var isInt = INTERCHANGE[s.type] || (s.style && Array.isArray(s.style.transfer) && s.style.transfer.length > 0);
        var shape = document.createElementNS(state.NS, 'circle');
        shape.setAttribute('cx', s.x);
        shape.setAttribute('cy', s.y);
        if (isInt) {
          shape = document.createElementNS(state.NS, 'rect');
          shape.setAttribute('x', s.x - 15);
          shape.setAttribute('y', s.y - 8);
          shape.setAttribute('width', '30');
          shape.setAttribute('height', '16');
          shape.setAttribute('rx', '8');
          shape.setAttribute('fill', 'var(--panel-solid, #fff)');
        } else {
          shape.setAttribute('r', '7.5');
          shape.setAttribute('fill', 'var(--panel-solid, #fff)');
        }
        shape.setAttribute('stroke', pickColor(s, edges));
        shape.setAttribute('stroke-width', '3');
        g.appendChild(shape);

        var label = document.createElementNS(state.NS, 'text');
        label.setAttribute('x', s.x + 18);
        label.setAttribute('y', s.y + 5);
        label.setAttribute('font-size', '15');
        label.setAttribute('fill', 'var(--text, #1b2434)');
        label.setAttribute('dominant-baseline', 'middle');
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
        s._shape.setAttribute('stroke-width', active ? '5' : (INTERCHANGE[s.type] ? '3' : '3'));
        s._label && s._label.setAttribute('font-weight', active ? '700' : '400');
        s._label && s._label.setAttribute('fill', active ? 'var(--accent, #2f6fed)' : 'var(--text, #1b2434)');
      });
    }

    /* ---------- 视图变换（拖拽 + 滚轮） ---------- */
    function applyTransform() {
      if (!state.root) return;
      state.root.setAttribute('transform', 'translate(' + state.tx.toFixed(2) + ',' + state.ty.toFixed(2) + ') scale(' + state.k.toFixed(4) + ')');
    }

    function fit() {
      state.k = 1; state.tx = 0; state.ty = 0; state.fitK = 1;
      applyTransform();
    }

    function zoomBy(factor) {
      var cx = state.view.x + state.view.w / 2;
      var cy = state.view.y + state.view.h / 2;
      var k2 = Math.max(0.4, Math.min(state.k * factor, 8));
      var ratio = k2 / state.k;
      state.tx = cx - (cx - state.tx) * ratio;
      state.ty = cy - (cy - state.ty) * ratio;
      state.k = k2;
      applyTransform();
    }

    function focusKey(key) {
      var s = ((state.network && state.network.stations) || []).filter(function (x) { return x.key === key; })[0];
      if (!s) return;
      state.k = 2.2;
      state.tx = s.x - state.view.x - state.view.w / 2;
      state.ty = s.y - state.view.y - state.view.h / 2;
      applyTransform();
      select(key);
    }

    var drag = null;
    svg.addEventListener('pointerdown', function (ev) {
      drag = { x: ev.clientX, y: ev.clientY, tx: state.tx, ty: state.ty };
      svg.setPointerCapture(ev.pointerId);
    });
    svg.addEventListener('pointermove', function (ev) {
      if (!drag) return;
      var scale = state.view.w / svg.clientWidth;
      state.tx = drag.tx + (ev.clientX - drag.x) * scale;
      state.ty = drag.ty + (ev.clientY - drag.y) * scale;
      applyTransform();
    });
    svg.addEventListener('pointerup', function () { drag = null; });
    svg.addEventListener('wheel', function (ev) {
      ev.preventDefault();
      zoomBy(ev.deltaY < 0 ? 1.12 : 0.89);
    }, { passive: false });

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
      binding: function (key) {
        if (state.legendKeys[key]) return null;   // 图例不可绑定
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
    pickName: pickName
  };
})(window);
