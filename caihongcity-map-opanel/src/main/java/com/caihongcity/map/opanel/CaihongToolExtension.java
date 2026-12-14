package com.caihongcity.map.opanel;

import cn.opanel.api.Extension;
import cn.opanel.api.ExtensionLoad;
import cn.opanel.api.ExtensionUnload;
import cn.opanel.api.OPanelAPI;

/**
 * OPanel 扩展入口：只提供「查看线路图」。
 *
 * <p>导入线路图、维护车站绑定属于写操作，已经从 OPanel 撤掉：它们只在独立的
 * {@code caihongcity-map} 工具端口（默认 8899，IP 白名单）上提供。本扩展不注册任何路由，
 * 页面是 {@code web/index.html} 里的只读预览，直接嵌入 MTR 的 {@code /caihong/index.html}。</p>
 */
@Extension
public final class CaihongToolExtension {

    private static final String EXT_ID = "caihongcity-tool";

    private OPanelAPI api;

    @ExtensionLoad
    public void load(OPanelAPI api) {
        this.api = api;
        api.logInfo("线路图查看页已挂载：/panel/ext/" + EXT_ID + "/（导入与绑定请在游戏内用 /caihongmap 命令）");
    }

    @ExtensionUnload
    public void unload() {
        api = null;
    }
}