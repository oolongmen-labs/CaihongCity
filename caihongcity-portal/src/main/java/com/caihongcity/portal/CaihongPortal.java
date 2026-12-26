package com.caihongcity.portal;

import com.caihongcity.portal.account.AccountStore;
import com.caihongcity.portal.account.CodeStore;
import com.caihongcity.portal.account.PendingStore;
import com.caihongcity.portal.account.SessionStore;
import com.caihongcity.portal.auth.MicrosoftProvider;
import com.caihongcity.portal.auth.VerificationProvider;
import com.caihongcity.portal.auth.YggdrasilConnectProvider;
import com.caihongcity.portal.auth.YggdrasilProvider;
import com.caihongcity.portal.chat.ChatroomModule;
import com.caihongcity.portal.command.AccountCommand;
import com.caihongcity.portal.proxy.ProxyTargets;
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
        final int serverLangKeys = L10n.registerIntoServerLang();
        if (serverLangKeys > 0) {
            LOGGER.info("已接入 ServerLang（汉化控制台）：{} 条文案", serverLangKeys);
        }
        final PortalConfig config = PortalConfig.get();
        final AccountStore accounts = new AccountStore();
        final PendingStore pending = new PendingStore(config.pendingMinutes(), config.pendingMaxAttempts());
        final SessionStore sessions = new SessionStore(config.sessionDays(),
                PortalConfig.path().getParent().resolve("sessions.json"));
        final VerificationProvider provider = buildProvider(config);
        // 游戏内登录码：/account code 发码、/api/pair 建号；密钥为空说明配置坏了，直接关掉这条路
        final boolean pairing = config.pairingEnabled() && !config.pairingSecret().isBlank();
        final CodeStore codes = pairing
                ? new CodeStore(PortalConfig.configDir().resolve("codes.json"),
                        config.pairingSecret(), config.pairingCodeTtlSeconds())
                : null;
        if (config.pairingEnabled() && codes == null) {
            LOGGER.warn("pairing.enabled=true 但 pairing.code_secret 为空：已停用游戏内登录码，请检查 {}",
                    PortalConfig.path());
        }
        Portal.init(config, accounts, pending, sessions, provider);
        // 聊天室是门户的一个子页面（/chat/），与门户同端口、同会话；独立端口那套已删除
        ChatroomModule.init();

        ProxyTargets.init();
        // 配置里手写的首页入口（例如独立端口的线路图工具）
        for (String[] link : config.extraLinks()) {
            Portal.registerLink(link[0], link[1], link[2], link[3]);
        }
        final PortalServer web = new PortalServer(config, accounts, pending, sessions, provider, codes);

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) ->
                AccountCommand.register(dispatcher, config, accounts, pending, sessions, provider, codes));
        JoinListener.register(accounts, pairing);

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (!server.isDedicated()) {
                LOGGER.warn("检测到集成服务器：网页门户与 /account 注册仅在专用服务端可用，已跳过网页启动");
                return;
            }
            if (!server.isOnlineMode() && !authlibDetected()) {
                LOGGER.warn("服务器是离线模式且没有检测到 authlib-injector：游戏 UUID 与 LittleSkin/Yggdrasil 档案不一致，"
                        + "浏览器验证会因 UUID 不匹配被拒绝。请用 authlib-injector 登录，或改配置里的验证方式。");
            }
            if (server.isOnlineMode() && !"microsoft".equalsIgnoreCase(config.provider())) {
                LOGGER.warn("服务器开启 online-mode，玩家 UUID 来自 Mojang，但配置的验证方式不是 microsoft；"
                        + "除正版账号外会因 UUID 不匹配被拒绝。正版服请把 provider 设为 microsoft。");
            }
            if (!server.isOnlineMode() && "microsoft".equalsIgnoreCase(config.provider())) {
                LOGGER.warn("当前配置为微软验证，但服务器没有开启 online-mode：玩家 UUID 不是 Mojang UUID，"
                        + "微软验证会因 UUID 不匹配被拒绝。请开启 online-mode=true，或让代理转发正版 UUID。");
            }
            if (!provider.available()) {
                LOGGER.warn("身份验证方式不可用：请检查 config/caihongcity-portal/config.json。"
                        + "provider=yggdrasil 需要 yggdrasil.api_root；provider=microsoft 需要 "
                        + "microsoft.client_id / client_secret；在此之前 /account create 会被拒绝");
            }
            web.start();
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> web.stop());

        LOGGER.info("彩虹市：网页接口已加载，配置 {}，端口 {}，游戏内登录码 {}，第三方验证 {}（{}）",
                PortalConfig.path(), config.port(), pairing ? "已启用" : "未启用",
                provider.title(), provider.available() ? "可用" : "未配置");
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
        if (YggdrasilConnectProvider.ID.equalsIgnoreCase(config.provider())) {
            final YggdrasilConnectProvider connect =
                    new YggdrasilConnectProvider(config.connect(), config.connectRedirectUri());
            LOGGER.info("LittleSkin 登录方式：{}（client_id={}）",
                    connect.codeFlow() ? "授权码流" : "设备码流",
                    config.connectClientId().isEmpty() ? "未配置" : config.connectClientId());
            return connect;
        }
        if ("microsoft".equalsIgnoreCase(config.provider())) {
            return new MicrosoftProvider(config.microsoftClientId(), config.microsoftClientSecret(),
                    config.microsoftTenant());
        }
        return new YggdrasilProvider(config.yggdrasilApiRoot(), config.yggdrasilTitle());
    }
}
