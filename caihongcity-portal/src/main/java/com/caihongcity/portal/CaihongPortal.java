package com.caihongcity.portal;

import com.caihongcity.portal.account.AccountStore;
import com.caihongcity.portal.account.PendingStore;
import com.caihongcity.portal.account.SessionStore;
import com.caihongcity.portal.auth.VerificationProvider;
import com.caihongcity.portal.auth.YggdrasilProvider;
import com.caihongcity.portal.command.AccountCommand;
import com.caihongcity.portal.web.PortalServer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 彩虹市：网页门户。
 *
 * <p>只跑专用服务端：{@code fabric.mod.json} 声明 {@code environment=server}，
 * 启动后再检查 {@code server.isDedicated()}；集成服务器上不启动网页、不注册注册入口。</p>
 */
public final class CaihongPortal implements ModInitializer {

    public static final String MOD_ID = "caihongcity_portal";
    public static final Logger LOGGER = LoggerFactory.getLogger("CaihongPortal");

    @Override
    public void onInitialize() {
        if (FabricLoader.getInstance().getEnvironmentType() != EnvType.SERVER) {
            LOGGER.error("网页门户只支持专用服务端，当前环境不是 server，已禁用");
            return;
        }
        final PortalConfig config = PortalConfig.get();
        final AccountStore accounts = new AccountStore();
        final PendingStore pending = new PendingStore(config.pendingMinutes());
        final SessionStore sessions = new SessionStore(config.sessionDays());
        final VerificationProvider provider = buildProvider(config);
        Portal.init(config, accounts, pending, sessions, provider);

        final PortalServer web = new PortalServer(config, accounts, pending, sessions, provider);

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) ->
                AccountCommand.register(dispatcher, config, accounts, pending, provider));
        JoinListener.register(accounts);

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (!server.isDedicated()) {
                LOGGER.warn("检测到集成服务器：网页门户与 /account 注册仅在专用服务端可用，已跳过网页启动");
                return;
            }
            if (!server.isOnlineMode() && !authlibDetected()) {
                LOGGER.warn("服务器是离线模式且没有检测到 authlib-injector：游戏 UUID 与 LittleSkin/Yggdrasil 档案不一致，"
                        + "浏览器验证会因 UUID 不匹配被拒绝。请用 authlib-injector 登录，或改配置里的验证方式。");
            }
            if (server.isOnlineMode()) {
                LOGGER.warn("服务器开启 online-mode，玩家 UUID 来自 Mojang；当前只实现 Yggdrasil 验证，"
                        + "注册会因 UUID 不匹配失败。微软 Provider 待 Azure client id。");
            }
            if (!provider.available()) {
                LOGGER.warn("身份验证方式不可用：请配置 config/caihongcity-portal/config.json 的 yggdrasil.api_root；"
                        + "在此之前 /account create 会被拒绝");
            }
            web.start();
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> web.stop());

        LOGGER.info("彩虹市：网页门户已加载，配置 {}，端口 {}，验证方式 {}（{}）",
                PortalConfig.path(), config.port(), provider.title(), provider.available() ? "可用" : "未配置");
    }

    private static boolean authlibDetected() {
        if (System.getProperty("authlibinjector.yggdrasil.prefetched") != null) {
            return true;
        }
        try {
            return java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                    .anyMatch(a -> a.contains("authlib-injector"));
        } catch (Exception e) {
            return false;
        }
    }

    private static VerificationProvider buildProvider(PortalConfig config) {
        // 本轮只有 Yggdrasil（LittleSkin / authlib-injector）；微软 OAuth 待有 Azure client id 后补同一接口实现
        return new YggdrasilProvider(config.yggdrasilApiRoot(), config.yggdrasilTitle());
    }
}
