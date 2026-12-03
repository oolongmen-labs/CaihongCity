package com.caihongcity.transit.mixin;

import com.caihongcity.transit.web.ThemeAssetServlet;
import com.caihongcity.transit.web.ThemedMapServlet;
import org.mtr.libraries.org.eclipse.jetty.servlet.ServletHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦 MTR 注册根路径 servlet 的那一刻，换成我们的代理 servlet。
 *
 * <p>不重写资源分发：原 servlet 被包在 {@link ThemedMapServlet} 里做委托，
 * 我们只接管首页 HTML 文档；其它路径（JS/CSS/API）原样透传。</p>
 */
@Mixin(targets = "org.mtr.core.servlet.Webserver", remap = false)
public abstract class WebserverMixin {

    private static final Logger CAIHONG_LOGGER = LoggerFactory.getLogger("CaihongTransit");
    private static final String MTR_ROOT_SERVLET = "org.mtr.core.Main$MainWebServlet";
    private static final String ROOT_PATH = "/";

    @Inject(method = "addServlet", at = @At("HEAD"), cancellable = true)
    private void caihong$wrapRootServlet(ServletHolder holder, String path, CallbackInfo ci) {
        try {

            if (!ROOT_PATH.equals(path) || holder == null) {
                return;
            }
            final String holderClass = holder.toString();
            if (!holderClass.startsWith(MTR_ROOT_SERVLET)) {
                return; // 已经是我们自己的 servlet，放行
            }
            final Object self = this;
            if (!(self instanceof org.mtr.core.servlet.Webserver)) {
                return;
            }
            final org.mtr.core.servlet.Webserver webserver = (org.mtr.core.servlet.Webserver) self;
            webserver.addServlet(new ServletHolder(new ThemedMapServlet()), ROOT_PATH);
            webserver.addServlet(new ServletHolder(new ThemeAssetServlet()), "/caihong/*");
            ci.cancel();
            CAIHONG_LOGGER.info("已接管线路图首页：/ ，主题资源挂载在 /caihong/*");
        } catch (Throwable t) {
            // 任何异常都不阻止 MTR 原本的注册流程
            CAIHONG_LOGGER.error("接管线路图首页失败，回落到官方页面", t);
        }
    }
}
