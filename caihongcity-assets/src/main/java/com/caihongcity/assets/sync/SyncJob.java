package com.caihongcity.assets.sync;

import com.caihongcity.assets.AssetsConfig;
import com.caihongcity.assets.CaihongAssets;
import com.caihongcity.assets.manifest.Manifest;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 下载器：把 {@link SyncPlan} 里待下载的项按配置的并发数拉下来。
 *
 * <p>落地流程：先写 {@code <文件>.part} → 校验长度与 SHA-1 → 覆盖前按配置备份 {@code .bak} →
 * 原子替换。任何一步失败都不动原文件，失败项记在结果里给界面显示。整条失败会重试一次。</p>
 */
public final class SyncJob {

    /** 单次任务的结果。 */
    public record Result(int downloaded, int skipped, int failed, List<String> errors, boolean restartRequired) {
    }

    /** 进度回调；全部在后台线程调用，界面侧自己切回主线程。 */
    public interface Listener {
        void onProgress(int done, int total, String currentPath);

        void onFinished(Result result);
    }

    private final AssetsConfig config;
    private final SyncPlan plan;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicInteger done = new AtomicInteger();

    public SyncJob(AssetsConfig config, SyncPlan plan) {
        this.config = config;
        this.plan = plan;
    }

    public boolean running() {
        return running.get();
    }

    /** 起一个后台线程池跑完整份计划；已有任务在跑时直接返回。 */
    public void start(Listener listener) {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        final List<SyncPlan.Item> pending = plan.pending();
        final int total = pending.size();
        final AtomicInteger failed = new AtomicInteger();
        final AtomicBoolean restartRequired = new AtomicBoolean(false);
        final List<String> errors = Collections.synchronizedList(new ArrayList<>());
        final ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, config.threads()), r -> {
            final Thread t = new Thread(r, "caihong-assets-download");
            t.setDaemon(true);
            return t;
        });
        for (SyncPlan.Item item : pending) {
            pool.submit(() -> {
                try {
                    download(item);
                    if (item.target().startsWith("mods/")) {
                        restartRequired.set(true);
                    }
                } catch (Exception e) {
                    failed.incrementAndGet();
                    errors.add(item.target() + "：" + e.getMessage());
                    CaihongAssets.LOGGER.warn("下载 {} 失败：{}", item.target(), e.toString());
                } finally {
                    final int d = done.incrementAndGet();
                    listener.onProgress(d, total, item.target());
                }
            });
        }
        pool.shutdown();
        final Thread waiter = new Thread(() -> {
            while (!pool.isTerminated()) {
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            running.set(false);
            listener.onFinished(new Result(total - failed.get(), plan.sameCount(), failed.get(),
                    List.copyOf(errors), restartRequired.get()));
        }, "caihong-assets-waiter");
        waiter.setDaemon(true);
        waiter.start();
    }

    private void download(SyncPlan.Item item) throws Exception {
        final Manifest.Entry entry = item.entry();
        final Path root = config.rootDir();
        final Path target = root.resolve(item.target()).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalStateException("路径越界：" + item.target());
        }
        Files.createDirectories(target.getParent());

        Exception last = null;
        Path part = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                part = fetchVerified(entry, target);
                last = null;
                break;
            } catch (Exception e) {
                last = e;
                if (attempt == 1) {
                    Thread.sleep(800L * attempt);
                }
            }
        }
        if (last != null) {
            throw last;
        }

        if (config.backupBeforeOverwrite() && Files.isRegularFile(target)) {
            Files.copy(target, target.resolveSibling(target.getFileName() + ".bak"),
                    StandardCopyOption.REPLACE_EXISTING);
        }
        try {
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** 拉到 {@code <target>.part} 并校验长度与 SHA-1，返回校验通过的临时文件。 */
    private Path fetchVerified(Manifest.Entry entry, Path target) throws Exception {
        final Path part = target.resolveSibling(target.getFileName() + ".part");
        final HttpURLConnection conn = (HttpURLConnection) new URL(entry.url()).openConnection();
        conn.setConnectTimeout(config.timeoutSeconds() * 1000);
        conn.setReadTimeout(config.timeoutSeconds() * 1000);
        conn.setRequestProperty("User-Agent", "CaihongCity-Assets/" + CaihongAssets.VERSION);
        try {
            final int code = conn.getResponseCode();
            if (code != 200) {
                throw new IllegalStateException("HTTP " + code);
            }
            try (InputStream in = conn.getInputStream(); OutputStream out = Files.newOutputStream(part)) {
                in.transferTo(out);
            }
        } finally {
            conn.disconnect();
        }

        if (entry.size() >= 0 && Files.size(part) != entry.size()) {
            Files.deleteIfExists(part);
            throw new IllegalStateException("长度不符（期望 " + entry.size() + "）");
        }
        final String actual = LocalFiles.sha1(part);
        if (!entry.sha1().equals(actual)) {
            Files.deleteIfExists(part);
            throw new IllegalStateException("哈希不符（得到 " + actual + "）");
        }
        return part;
    }

    /** 便捷方法：比对 + 下载一条龙。 */
    public static void runOnce(AssetsConfig config, Manifest manifest, Listener listener) {
        new SyncJob(config, SyncPlan.build(manifest, config)).start(listener);
    }

    /** 给界面用的「预计下载字节数」。 */
    public long pendingBytes() {
        long sum = 0;
        for (SyncPlan.Item i : plan.pending()) {
            if (i.entry().size() > 0) {
                sum += i.entry().size();
            }
        }
        return sum;
    }

    public SyncPlan plan() {
        return plan;
    }
}