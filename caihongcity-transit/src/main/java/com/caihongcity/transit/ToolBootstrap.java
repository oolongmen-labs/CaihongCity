package com.caihongcity.transit;

import com.caihongcity.transit.tool.ToolPaths;
import com.caihongcity.transit.tool.web.ToolServer;
import net.fabricmc.loader.api.FabricLoader;

import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * 线路图工具的启动/停止。只在服务端跑，不影响客户端。
 *
 * <p>装了 OPanel 时让出端口：功能由 OPanel 扩展提供（{@code opanel/extensions/}）。
 * 没装时自己在 {@code config/opanel.json} 的 webServerPort 上监听。</p>
 */
public final class ToolBootstrap {

    private static final String OPANEL_MOD_ID = "opanel";
    private static boolean started;

    private ToolBootstrap() {
    }

    public static synchronized void start() {
        if (started) {
            return;
        }
        final PrintStream out = new PrintStream(new LogStream(), true, StandardCharsets.UTF_8);
        if (FabricLoader.getInstance().isModLoaded(OPANEL_MOD_ID)) {
            CaihongTransit.LOGGER.info("");
            CaihongTransit.LOGGER.info("========== 彩虹市：线路图工具 ==========");
            CaihongTransit.LOGGER.info("检测到 OPanel：本模组不再监听独立端口");
            CaihongTransit.LOGGER.info("工具已作为 OPanel 扩展提供；请确认 opanel/extensions/ 下存在 caihongcity-transit-opanel-*.jar");
            CaihongTransit.LOGGER.info("密钥与端口由 OPanel 管理：config/opanel.json");
            CaihongTransit.LOGGER.info("=======================================");
            started = true;
            return;
        }

        final ToolPaths paths = ToolPaths.resolve(FabricLoader.getInstance().getGameDir().toString());
        ToolServer.start(paths, out);
        started = true;
    }

    public static synchronized void stop() {
        if (!started) {
            return;
        }
        ToolServer.stopCurrent();
        started = false;
    }

    /** 把工具的 println 转到模组日志，避免和控制台其它输出混在一起。 */
    private static final class LogStream extends OutputStream {
        private final java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();

        @Override
        public synchronized void write(int b) {
            if (b == '\n') {
                flushLine();
            } else if (b != '\r') {
                buffer.write(b);
            }
        }

        @Override
        public synchronized void flush() {
            if (buffer.size() > 0) {
                flushLine();
            }
        }

        private void flushLine() {
            CaihongTransit.LOGGER.info("[工具] {}", buffer.toString(java.nio.charset.StandardCharsets.UTF_8));
            buffer.reset();
        }
    }
}
