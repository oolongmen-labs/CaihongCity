/*
 * 彩虹市门户 · 页面 API
 *
 * 自定义大厅页（config/caihongcity-portal/pages/lobby.html）里可以直接用：
 *   CaihongPortal.addLink({title:"小游戏", url:"https://example.com", description:"说明"});
 *   CaihongPortal.state().then(s => ...);
 *
 * 门户在返回每个页面时都会自动引用本文件，自定义页面不需要自己加 script 标签。
 */
(function () {
  'use strict';

  var data = {};
  try {
    var el = document.getElementById('cc-portal-data');
    data = JSON.parse((el && el.textContent) || '{}');
  } catch (e) { data = {}; }

  // 只在自定义页面缺失样式时兜底：内置页有自己的样式，这里的选择器不会命中它的元素
  var style = document.createElement('style');
  style.textContent = [
    '.cc-portal-links{display:flex;flex-wrap:wrap;gap:12px;margin:12px 0}',
    '.cc-portal-link{display:block;min-width:180px;max-width:260px;box-sizing:border-box;padding:12px 14px;',
    'border:1px solid #d0d7de;border-radius:10px;background:#fff;color:#111;text-decoration:none;',
    'font:14px/1.5 system-ui,-apple-system,"PingFang SC","Microsoft YaHei",sans-serif}',
    '.cc-portal-link:hover{border-color:#2f81f7}',
    '.cc-portal-link b{display:block;font-size:15px;margin-bottom:4px;color:inherit}',
    '.cc-portal-link span{display:block;font-size:12px;color:#666;word-break:break-all}',
    '@media (prefers-color-scheme:dark){.cc-portal-link{background:#1c1f24;color:#e6edf3;border-color:#30363d}',
    '.cc-portal-link span{color:#9aa4af}}'
  ].join('');
  document.head.appendChild(style);

  function external(url) {
    return /^https?:\/\//i.test(url);
  }

  /** 只接受 http(s):// 或站内 / 路径，和服端 registerLink 的规则一致。 */
  function safeUrl(url) {
    if (typeof url !== 'string' || !url) {
      return null;
    }
    if (external(url)) {
      return url;
    }
    if (url.charAt(0) === '/' && url.charAt(1) !== '/') {
      return url;
    }
    return null;
  }

  function container() {
    var box = document.getElementById('cc-portal-links');
    if (!box) {
      box = document.createElement('div');
      box.id = 'cc-portal-links';
      box.className = 'cc-portal-links';
      document.body.appendChild(box);
    }
    return box;
  }

  /**
   * 在页面上加一个按钮。
   * @param {{title:string,url:string,description?:string,id?:string,external?:boolean}} link
   * @returns {HTMLAnchorElement|null} 地址不合法时返回 null 并在控制台说明
   */
  function addLink(link) {
    link = link || {};
    var url = safeUrl(link.url);
    if (!url) {
      console.warn('[CaihongPortal] 拒绝添加按钮：只允许 http(s):// 或站内 / 开头的地址，收到', link.url);
      return null;
    }
    var a = document.createElement('a');
    a.className = 'cc-portal-link';
    if (link.id) {
      a.id = 'cc-portal-link-' + link.id;
    }
    a.href = url;
    if (link.external || external(url)) {
      a.target = '_blank';
      a.rel = 'noopener';
    }
    var title = document.createElement('b');
    title.textContent = link.title || url;
    a.appendChild(title);
    var desc = link.description;
    if (desc) {
      var span = document.createElement('span');
      span.textContent = desc;
      a.appendChild(span);
    }
    container().appendChild(a);
    return a;
  }

  function getJson(url) {
    return fetch(url, {cache: 'no-store', credentials: 'same-origin'}).then(function (res) {
      return res.json();
    });
  }

  window.CaihongPortal = {
    /** 页面注入的门户状态（服务端渲染时写入，无需请求） */
    data: data,
    /** 拉最新状态：登录人、验证方式、模块、地图、其他入口 */
    state: function () { return getJson('/api/state'); },
    /** 只拉「其他入口」按钮列表 */
    links: function () { return getJson('/api/links').then(function (r) { return r.links || []; }); },
    /** 得到（必要时创建）按钮容器，可自己往里塞元素 */
    container: container,
    addLink: addLink,
    addButton: addLink,
    /** 地址是否会被接受（给自定义页做预校验） */
    safeUrl: safeUrl
  };
})();
