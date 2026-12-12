package com.caihongcity.assets.sync;

import com.caihongcity.assets.AssetsConfig;
import com.caihongcity.assets.CaihongAssets;
import com.caihongcity.assets.manifest.Manifest;

import java.io.InputStream;
import java.io.OutputStream;
import com.caihongcity.assets.Net;

import java.net.HttpURLConnection;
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

    private static final int MAX_ATTEMPTS = 3;

    /** 单次任务的结果。 */
    public record Result(int downloaded, int failed, List<String> errors, boolean restartRequired) {
    }

    /** 进度回调；全部在后台线程调用，界面侧自己切回主线程。 */
    public interface Listener {
        void onProgress(int done, int total, String currentPath);

        void onFinished(Result result);
    }

    private final AssetsConfig config;
    private final List<SyncPlan.Item> items;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicInteger done = new AtomicInteger();

    /** 只下载计划里需要下载的项。 */
    public SyncJob(AssetsConfig config, SyncPlan plan) {
        this(config, plan.pending());
    }

    /** 只下载指定的一批项（界面上勾选出来的那些）。 */
    public SyncJob(AssetsConfig config, List<SyncPlan.Item> items) {
        this.config = config;
        this.items = List.copyOf(items);
    }

    public boolean running() {
        return running.get();
    }

    /** 起一个后台线程池跑完整份计划；已有任务在跑时直接返回。 */
    public void start(Listener listener) {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        final List<SyncPlan.Item> pending = this.items;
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
            listener.onFinished(new Result(total - failed.get(), failed.get(),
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

        final Path part = target.resolveSibling(target.getFileName() + ".part");
        Exception last = null;
        final int maxAttempts = Math.max(1, config.maxRetries());
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                fetchInto(entry, part);
                last = null;
                break;
            } catch (Exception e) {
                last = e;
                // 内容本身不对就没有续传的意义，删掉重来；网络中断则保留 .part 下次接着下
                if (e instanceof IntegrityException) {
                    Files.deleteIfExists(part);
                }
                if (attempt < maxAttempts) {
                    Thread.sleep(Math.min(10000L, (long) config.retryBackoffMs() * attempt));
                }
            }
        }
        if (last != null) {
            throw last;
        }

        verify(entry, part);
        backup(config, target);
        try {
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * 续传式下载到 {@code part}。
     *
     * <p>已有 {@code .part} 就从它的长度处用 {@code Range: bytes=N-} 接着要：
     * 服务器回 206 就追加；回 200 说明对方不支持 Range，老实地从 0 重写；
     * 回 416 说明本地的 .part 比远端还大（远端换过文件），删掉重来。
     * 中途断流不删 {@code .part}，下次进来继续。</p>
     */
    private void fetchInto(Manifest.Entry entry, Path part) throws Exception {
        long have = Files.exists(part) ? Files.size(part) : 0L;
        if (entry.size() >= 0 && have > entry.size()) {
            Files.deleteIfExists(part);
            have = 0L;
        }
        if (have > 0 && entry.size() >= 0 && have == entry.size()) {
            return; // 上次已经下完，只差校验，交给 verify
        }

        final HttpURLConnection conn = Net.open(entry.url(), config);
        if (have > 0) {
            CaihongAssets.LOGGER.info("从 {} 字节处续传：{}", have, entry.target());
            conn.setRequestProperty("Range", "bytes=" + have + "-");
        }
        try {
            final int code = conn.getResponseCode();
            if (code == 416) {
                Files.deleteIfExists(part);
                throw new IntegrityException("续传位置越界（HTTP 416），已删除半成品重下");
            }
            if (code != 200 && code != 206) {
                throw new IllegalStateException("HTTP " + code);
            }
            final boolean append = code == 206 && have > 0;
            final long offset = append ? checkContentRange(conn, have) : 0L;
            final long expected = entry.size() >= 0 ? entry.size() : conn.getContentLengthLong() + offset;
            if (expected > 0 && entry.size() >= 0 && offset >= expected) {
                throw new IntegrityException("续传偏移超过文件长度");
            }
            try (InputStream in = conn.getInputStream();
                 OutputStream out = append
                         ? Files.newOutputStream(part, java.nio.file.StandardOpenOption.APPEND)
                         : Files.newOutputStream(part)) {
                final byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            }
        } finally {
            conn.disconnect();
        }
    }

    /** 读 {@code Content-Range: bytes start-end/total}，校验起点与我们请求的位置一致。 */
    private static long checkContentRange(HttpURLConnection conn, long requested) throws IntegrityException {
        final String cr = conn.getHeaderField("Content-Range");
        if (cr == null) {
            return requested;
        }
        try {
            final String spec = cr.substring(cr.indexOf(' ') + 1);
            final String startText = spec.substring(0, spec.indexOf('-'));
            final long start = Long.parseLong(startText.trim());
            if (start != requested) {
                throw new IntegrityException("服务器返回的起点 " + start + " 与请求的 " + requested + " 不一致");
            }
            return start;
        } catch (IntegrityException e) {
            throw e;
        } catch (Exception e) {
            return requested;
        }
    }

    /** 校验长度与 SHA-1；不符删掉半成品抛 {@link IntegrityException}。 */
    private void verify(Manifest.Entry entry, Path part) throws Exception {
        if (!Files.isRegularFile(part)) {
            throw new IntegrityException("下载后找不到临时文件");
        }
        final long length = Files.size(part);
        if (entry.size() >= 0 && length != entry.size()) {
            Files.deleteIfExists(part);
            throw new IntegrityException("长度不符（期望 " + entry.size() + "，得到 " + length + "）");
        }
        final String actual = LocalFiles.sha1(part);
        if (!entry.sha1().equals(actual)) {
            Files.deleteIfExists(part);
            throw new IntegrityException("哈希不符（得到 " + actual + "）");
        }
    }

    /** 内容层面的失败（长度/哈希/续传越界）：半成品已经没有保留价值。 */
    private static final class IntegrityException extends Exception {
        IntegrityException(String message) {
            super(message);
        }
    }

    /**
     * 覆盖前备份：{@code backup_keep<=1} 时写单个 {@code .bak}；大于 1 时写带时间戳的
     * {@code .bak.20261212-153000}，并按配置只留最近 N 份。
     */
    private static void backup(AssetsConfig config, Path target) throws Exception {
        if (!config.backupBeforeOverwrite() || config.backupKeep() <= 0 || !Files.isRegularFile(target)) {
            return;
        }
        final String stamp = java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        final Path bak = target.resolveSibling(target.getFileName() + (config.backupKeep() <= 1
                ? ".bak" : ".bak." + stamp));
        Files.copy(target, bak, StandardCopyOption.REPLACE_EXISTING);
        if (config.backupKeep() > 1) {
            prune(target, config.backupKeep());
        }
    }

    /** 只保留最近 {@code keep} 份 {@code .bak.*}。 */
    private static void prune(Path target, int keep) {
        try (var stream = Files.list(target.getParent())) {
            final List<Path> baks = stream
                    .filter(f -> f.getFileName().toString().startsWith(target.getFileName() + ".bak."))
                    .sorted(java.util.Comparator.comparing(
                            (Path f) -> f.getFileName().toString()).reversed())
                    .toList();
            for (int i = keep; i < baks.size(); i++) {
                Files.deleteIfExists(baks.get(i));
            }
        } catch (Exception ignored) {
            // 清理失败不影响主流程
        }
    }

    /** 便捷方法：比对 + 下载一条龙。 */
    public static void runOnce(AssetsConfig config, Manifest manifest, Listener listener) {
        new SyncJob(config, SyncPlan.build(manifest, config)).start(listener);
    }

    /** 给界面用的「预计下载字节数」。 */
    public long pendingBytes() {
        long sum = 0;
        for (SyncPlan.Item i : items) {
            if (i.entry().size() > 0) {
                sum += i.entry().size();
            }
        }
        return sum;
    }

    public List<SyncPlan.Item> items() {
        return items;
    }
}