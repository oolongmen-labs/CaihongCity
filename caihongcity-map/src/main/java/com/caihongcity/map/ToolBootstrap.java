package com.caihongcity.map;

import com.caihongcity.map.tool.ToolPaths;
import com.caihongcity.map.tool.web.ToolServer;
import net.fabricmc.loader.api.FabricLoader;

import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * 线路图工具的启动/停止。只在服务端跑，不影响客户端。
 *
 * <p>始终自己监听 {@code config/caihongcity-map/config.json} 的 {@code tool.port}（默认 8899，绑 0.0.0.0）。
 * 与 OPanel 无关：OPanel 只负责「查看线路图」，导入与绑定走这个独立端口 + IP 白名单。</p>
 */
public final class ToolBootstrap {

    private static boolean started;

    private ToolBootstrap() {
    }

    public static synchronized void start() {
        if (started) {
            return;
        }
        final PrintStream out = new PrintStream(new LogStream(), true, StandardCharsets.UTF_8);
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
            CaihongMap.LOGGER.info("[工具] {}", buffer.toString(java.nio.charset.StandardCharsets.UTF_8));
            buffer.reset();
        }
    }
}
