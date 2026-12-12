package com.caihongcity.assets.sync;

import com.caihongcity.assets.AssetsConfig;
import com.caihongcity.assets.manifest.Manifest;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 比对结果：把清单和本地文件对一遍，只留下「缺失」和「内容不同」的项。
 *
 * <p>两道闸：条目 {@code mc} 与本机版本不匹配直接跳过；目标路径不在白名单里标 {@link State#BLOCKED}，
 * 不下载也不删，只在界面上告诉玩家。不删本地多出来的文件——误删玩家自己放的东西代价太大。</p>
 */
public final class SyncPlan {

    /** 单项状态。 */
    public enum State {
        /** 本地没有。 */
        MISSING,
        /** 本地有，但哈希不同。 */
        CHANGED,
        /** 已经一致，不用动。 */
        SAME,
        /** 目标路径不在白名单目录/后缀里，拒绝写入。 */
        BLOCKED,
        /** 该条目不适配本机的游戏版本，跳过。 */
        SKIPPED
    }

    /** 计划里的一项。 */
    public record Item(Manifest.Entry entry, State state, String target, String localSha1, long localSize) {
        public boolean needsDownload() {
            return state == State.MISSING || state == State.CHANGED;
        }
    }

    private final List<Item> items;

    private SyncPlan(List<Item> items) {
        this.items = List.copyOf(items);
    }

    public static SyncPlan build(Manifest manifest, AssetsConfig config) {
        final Path root = config.rootDir();
        final String gameVersion = FabricLoader.getInstance()
                .getModContainer("minecraft")
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("");
        final List<Item> items = new ArrayList<>(manifest.files().size());
        for (Manifest.Entry e : manifest.files()) {
            final String target = e.target();
            if (!e.appliesTo(gameVersion)) {
                items.add(new Item(e, State.SKIPPED, target, null, -1L));
                continue;
            }
            if (!config.isAllowedExtension(target) || !config.isAllowedTarget(target)) {
                items.add(new Item(e, State.BLOCKED, target, null, -1L));
                continue;
            }
            final Path file = root.resolve(target).normalize();
            if (!file.startsWith(root)) {
                items.add(new Item(e, State.BLOCKED, target, null, -1L));
                continue;
            }
            String local = null;
            long size = -1L;
            try {
                local = LocalFiles.sha1(file);
                if (local != null) {
                    size = Files.size(file);
                }
            } catch (Exception ignored) {
                // 读不出来当作需要重下
            }
            final State state;
            if (local == null) {
                state = State.MISSING;
            } else if (!local.equals(e.sha1())) {
                state = State.CHANGED;
            } else {
                state = State.SAME;
            }
            items.add(new Item(e, state, target, local, size));
        }
        return new SyncPlan(items);
    }

    public List<Item> items() {
        return items;
    }

    public List<Item> pending() {
        return items.stream().filter(Item::needsDownload).toList();
    }

    public int total() {
        return items.size();
    }

    public int sameCount() {
        return (int) items.stream().filter(i -> i.state() == State.SAME).count();
    }

    public int blockedCount() {
        return (int) items.stream().filter(i -> i.state() == State.BLOCKED).count();
    }
}