package com.caihongcity.assets.sync;

import com.caihongcity.assets.AssetsConfig;
import com.caihongcity.assets.manifest.Manifest;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 比对结果：把清单和本地文件对一遍，给出「缺 / 不同 / 一致」以及是否合规。
 *
 * <p>硬边界只有一条：目标必须落在当前版本文件夹内（{@code rootDir()}），越界直接判 {@link State#ESCAPED}，
 * 不下载、不给选项。合规性（目录/后缀/是否允许 mods）只是提示——不合规也能下，界面会标出来。</p>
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
        /** 该条目不适配本机的游戏版本，跳过。 */
        SKIPPED,
        /** 目标跑出了版本文件夹（`..`、绝对路径等），硬性拒绝。 */
        ESCAPED
    }

    /** 计划里的一项。{@code compliant=false} 表示不合规，仅作提示。 */
    public record Item(Manifest.Entry entry, State state, String target, boolean compliant,
                       String localSha1, long localSize) {

        public boolean needsDownload() {
            return state == State.MISSING || state == State.CHANGED;
        }

        /** 默认勾选：合规 + 本地没有。 */
        public boolean defaultSelected() {
            return compliant && state == State.MISSING;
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
                items.add(new Item(e, State.SKIPPED, target, config.isCompliant(target), null, -1L));
                continue;
            }
            final Path file;
            try {
                file = root.resolve(target).normalize();
            } catch (Exception ex) {
                items.add(new Item(e, State.ESCAPED, target, false, null, -1L));
                continue;
            }
            if (!file.startsWith(root)) {
                items.add(new Item(e, State.ESCAPED, target, false, null, -1L));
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
            items.add(new Item(e, state, target, config.isCompliant(target), local, size));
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

    public int escapedCount() {
        return (int) items.stream().filter(i -> i.state() == State.ESCAPED).count();
    }

    public int nonCompliantCount() {
        return (int) items.stream().filter(i -> !i.compliant()).count();
    }

    /** 默认勾选项：合规且本地不存在。 */
    public int defaultSelectedCount() {
        return (int) items.stream().filter(Item::defaultSelected).count();
    }
}