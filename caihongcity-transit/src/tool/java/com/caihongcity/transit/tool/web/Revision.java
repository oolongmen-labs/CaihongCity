package com.caihongcity.transit.tool.web;

import com.caihongcity.transit.tool.Io;
import com.caihongcity.transit.tool.ToolPaths;

import java.nio.file.Path;

/**
 * 数据修订号。任何写盘（页面、绑定）之后自增，地图页轮询它决定要不要重载。
 *
 * <p>落在 {@code map/.revision}，跨进程有效：控制台 CLI 改完，浏览器里的页面也能感知。</p>
 */
public final class Revision {

    private final Path file;

    public Revision(ToolPaths paths) {
        this.file = paths.mapDir().resolve(".revision");
    }

    public synchronized long current() {
        if (!Io.exists(file)) {
            return 0L;
        }
        try {
            return Long.parseLong(Io.read(file).trim());
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    public synchronized long bump() {
        final long next = current() + 1;
        Io.write(file, Long.toString(next));
        return next;
    }
}
