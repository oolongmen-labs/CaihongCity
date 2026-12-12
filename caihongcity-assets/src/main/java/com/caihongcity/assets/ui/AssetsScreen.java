package com.caihongcity.assets.ui;

import com.caihongcity.assets.AssetsConfig;
import com.caihongcity.assets.CaihongAssets;
import com.caihongcity.assets.Lang;
import com.caihongcity.assets.manifest.Manifest;
import com.caihongcity.assets.sync.SyncJob;
import com.caihongcity.assets.sync.SyncPlan;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 「下载文件」界面：清单里每个文件一行复选框，默认勾选「合规 + 本地不存在」的项。
 *
 * <p>合规只影响默认勾选和提示：勾了不合规的项会给出提示，但照样能下——真正的硬边界是
 * 「必须落在当前版本文件夹内」，越界条目根本不会出现在可勾选列表里。</p>
 */
public final class AssetsScreen extends Screen {

    private static final int ROW_H = 13;

    private final Screen parent;
    private SyncPlan plan;
    private SyncJob job;
    private final Set<String> selected = new LinkedHashSet<>();
    private boolean selectionInitialized;
    private boolean syncStartedOnce;
    private int scroll;
    private String status;
    private String hint = "";
    private String current = "";
    private int done;
    private int total;
    private String resultText = "";
    private final boolean autoSync;

    public AssetsScreen() {
        this(null);
    }

    public AssetsScreen(Screen parent) {
        super(Text.literal(Lang.t("screen.download")));
        this.parent = parent;
        this.status = Lang.t("status.reading");
        this.autoSync = CaihongAssets.consumeAutoSync();
    }

    @Override
    protected void init() {
        final int cx = this.width / 2;
        final int by = this.height - 52;
        addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("btn.selectAll")), b -> {
            selected.clear();
            for (SyncPlan.Item item : visibleItems()) {
                if (item.needsDownload()) {
                    selected.add(item.target());
                }
            }
            hint = "";
        }).dimensions(cx - 206, by, 72, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("btn.clearSel")), b -> {
            selected.clear();
            hint = "";
        }).dimensions(cx - 130, by, 72, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("btn.download")), b -> startSync())
                .dimensions(cx - 54, by, 96, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("btn.rescan")), b -> {
            status = Lang.t("status.fetching");
            resultText = "";
            CaihongAssets.refreshManifestAsync(true);
            rebuildPlan();
        }).dimensions(cx + 46, by, 100, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("btn.settings")), b ->
                        MinecraftClient.getInstance().setScreen(new AssetsConfigScreen(this)))
                .dimensions(cx + 150, by, 56, 20).build());

        final SyncPlan cached = CaihongAssets.lastPlan();
        if (cached != null && plan == null) {
            plan = cached;
            initSelection();
        }
        rebuildPlan();
    }

    private void rebuildPlan() {
        final Manifest m = CaihongAssets.manifest();
        if (m == null) {
            final String err = CaihongAssets.manifestError();
            status = err == null ? Lang.t("status.noManifest") : Lang.t("status.manifestFailed", err);
            return;
        }
        status = Lang.t("status.comparing");
        final AssetsConfig config = AssetsConfig.get();
        new Thread(() -> {
            final SyncPlan computed = SyncPlan.build(m, config);
            MinecraftClient.getInstance().execute(() -> {
                plan = computed;
                CaihongAssets.setLastPlan(computed);
                initSelection();
                status = Lang.t("status.summary", computed.total(), computed.sameCount(),
                        computed.pending().size());
                if (autoSync && !syncStartedOnce) {
                    syncStartedOnce = true;
                    startSync();
                }
            });
        }, "caihong-assets-plan").start();
    }

    /** 首次比对完成后按「合规 + 缺失」预勾选；之后再刷新不清掉玩家手动改过的选择。 */
    private void initSelection() {
        if (selectionInitialized || plan == null) {
            return;
        }
        selected.clear();
        for (SyncPlan.Item item : plan.items()) {
            if (item.defaultSelected()) {
                selected.add(item.target());
            }
        }
        selectionInitialized = true;
    }

    private void startSync() {
        if (plan == null || job != null && job.running()) {
            return;
        }
        final List<SyncPlan.Item> chosen = new ArrayList<>();
        for (SyncPlan.Item item : plan.items()) {
            if (item.needsDownload() && selected.contains(item.target())) {
                chosen.add(item);
            }
        }
        if (chosen.isEmpty()) {
            hint = Lang.t("hint.noneSelected");
            return;
        }
        job = new SyncJob(AssetsConfig.get(), chosen);
        done = 0;
        total = chosen.size();
        resultText = "";
        job.start(new SyncJob.Listener() {
            @Override
            public void onProgress(int d, int t, String path) {
                MinecraftClient.getInstance().execute(() -> {
                    done = d;
                    total = t;
                    current = path;
                    status = Lang.t("status.downloading", d, t, path);
                });
            }

            @Override
            public void onFinished(SyncJob.Result r) {
                MinecraftClient.getInstance().execute(() -> {
                    status = Lang.t("status.done");
                    current = "";
                    resultText = Lang.t("status.result", r.downloaded(), r.failed())
                            + (r.errors().isEmpty() ? "" : "（" + r.errors().get(0) + "）")
                            + (r.restartRequired() ? Lang.t("status.restart") : "");
                    selected.clear();
                    selectionInitialized = false;
                    rebuildPlan();
                });
            }
        });
    }

    /** 列表里显示哪些项：越界的不显示；一致/跳过按配置隐藏。 */
    private List<SyncPlan.Item> visibleItems() {
        final List<SyncPlan.Item> out = new ArrayList<>();
        if (plan == null) {
            return out;
        }
        final AssetsConfig config = AssetsConfig.get();
        for (SyncPlan.Item item : plan.items()) {
            switch (item.state()) {
                case ESCAPED -> {
                    // 越界条目永远不可选，也不展示
                }
                case SAME -> {
                    if (config.showSame()) {
                        out.add(item);
                    }
                }
                case SKIPPED -> {
                    if (config.showSkipped()) {
                        out.add(item);
                    }
                }
                default -> out.add(item);
            }
        }
        return out;
    }

    private int visibleRows() {
        return Math.max(3, Math.min(AssetsConfig.get().maxRows(), (this.height - 120) / ROW_H));
    }

    private int listTop() {
        return 92;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        final List<SyncPlan.Item> visible = visibleItems();
        final int top = listTop();
        final int row = (int) ((mouseY - top) / ROW_H);
        if (button == 0 && mouseY >= top && row >= 0 && row < visibleRows()) {
            final int index = scroll + row;
            if (index < visible.size()) {
                final SyncPlan.Item item = visible.get(index);
                if (item.needsDownload()) {
                    final String key = item.target();
                    if (selected.remove(key)) {
                        hint = "";
                    } else {
                        selected.add(key);
                        hint = item.compliant() ? "" : Lang.t("hint.nonCompliant", key);
                    }
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        final int max = Math.max(0, visibleItems().size() - visibleRows());
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(amount)));
        return true;
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        renderBackground(ctx);
        final int cx = this.width / 2;
        int y = 22;
        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, cx, y, 0xFFFFFF);
        y += 16;
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal(Lang.t("status.selected", selected.size(), plan == null ? 0 : plan.pending().size())),
                cx, y, 0xA0A0A0);
        y += 15;
        ctx.drawTextWithShadow(this.textRenderer, Text.literal(status), 20, y, 0x909090);
        y += 14;
        if (job != null && total > 0) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(Lang.t("status.progress", done, total)),
                    20, y, 0x909090);
            if (!current.isEmpty()) {
                ctx.drawTextWithShadow(this.textRenderer, Text.literal(Lang.t("status.current", current)),
                        cx, y, 0x808080);
            }
            y += 13;
        }
        if (!resultText.isEmpty()) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(resultText), 20, y, 0x7FE08A);
            y += 13;
        }
        if (!hint.isEmpty()) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(hint), 20, y, 0xE0C060);
        }

        final List<SyncPlan.Item> visible = visibleItems();
        final int top = listTop();
        final int rows = visibleRows();
        final int max = Math.max(0, visible.size() - rows);
        if (scroll > max) {
            scroll = max;
        }
        final int tagWidth = Math.max(this.textRenderer.getWidth("[缺失] "),
                this.textRenderer.getWidth("[skipped] ")) + 2;
        for (int i = 0; i < rows; i++) {
            final int index = scroll + i;
            if (index >= visible.size()) {
                break;
            }
            final SyncPlan.Item item = visible.get(index);
            final int ry = top + i * ROW_H;
            final boolean isSelected = selected.contains(item.target());
            final String box = item.needsDownload() ? (isSelected ? "[x] " : "[ ] ") : "    ";
            final boolean hovered = mouseY >= ry && mouseY < ry + ROW_H && mouseX >= 18 && mouseX <= this.width - 18;
            if (hovered) {
                ctx.fill(18, ry - 1, this.width - 18, ry + ROW_H - 2, 0x30FFFFFF);
            }
            final int color = item.needsDownload() ? (item.compliant() ? 0xE0E0E0 : 0xE0C060) : 0x707070;
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(box), 22, ry, 0xA0A0A0);
            final int tagX = 22 + this.textRenderer.getWidth(box);
            final String tag = (item.compliant() ? "" : "⚠ ") + tagOf(item.state());
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(tag), tagX, ry, color);
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(item.target()), tagX + tagWidth, ry, color);
        }
        if (max > 0) {
            ctx.drawTextWithShadow(this.textRenderer,
                    Text.literal("↕ " + (scroll + 1) + "-" + Math.min(scroll + rows, visible.size())
                            + " / " + visible.size()), 22, top + rows * ROW_H + 4, 0x707070);
        }
        if (plan != null && plan.escapedCount() > 0) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(Lang.t("status.escaped", plan.escapedCount())),
                    22, top + rows * ROW_H + 17, 0xE07050);
        }
        super.render(ctx, mouseX, mouseY, delta);
    }

    private static String tagOf(SyncPlan.State state) {
        final String base = switch (state) {
            case MISSING -> Lang.t("tag.missing");
            case CHANGED -> Lang.t("tag.changed");
            case SAME -> Lang.t("tag.same");
            case SKIPPED -> Lang.t("tag.skipped");
            case ESCAPED -> Lang.t("tag.blocked");
        };
        return base.endsWith(" ") ? base : base + " ";
    }

    @Override
    public void close() {
        MinecraftClient.getInstance().setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}