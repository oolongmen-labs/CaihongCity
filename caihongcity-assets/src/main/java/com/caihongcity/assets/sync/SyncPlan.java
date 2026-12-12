package com.caihongcity.assets.sync;

import com.caihongcity.assets.manifest.Manifest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 比对结果：把清单和本地文件对一遍，只留下「缺失」和「内容不同」的项。
 *
 * <p>不删本地多出来的文件（{@code remove_unknown} 目前只作为配置位保留，需要显式开启才会用，
 * 默认关闭——误删玩家自己放的东西代价太大）。</p>
 */
public final class SyncPlan {

    /** 单项状态。 */
    public enum State {
        /** 本地没有。 */
        MISSING,
        /** 本地有，但哈希不同。 */
        CHANGED,
        /** 已经一致，不用动。 */
        SAME
    }

    /** 计划里的一项。 */
    public record Item(Manifest.Entry entry, State state, String localSha1, long localSize) {
        public boolean needsDownload() {
            return state != State.SAME;
        }
    }

    private final List<Item> items;

    private SyncPlan(List<Item> items) {
        this.items = List.copyOf(items);
    }

    public static SyncPlan build(Manifest manifest, Path root) {
        final List<Item> items = new ArrayList<>(manifest.files().size());
        for (Manifest.Entry e : manifest.files()) {
            final Path file = root.resolve(e.path()).normalize();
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
            items.add(new Item(e, state, local, size));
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
}