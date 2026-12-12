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
import java.util.List;

/**
 * 资源助手主界面：一行状态 + 待下载列表 + 三个按钮（重拉清单 / 同步资源 / 设置）。
 *
 * <p>比对在后台线程算，算完把 {@link SyncPlan} 丢回主线程再刷新界面——
 * 界面代码不许在渲染线程碰文件 IO。列表显示哪些状态由配置决定。</p>
 */
public final class AssetsScreen extends Screen {

    private SyncPlan plan;
    private SyncJob job;
    private String status;
    private String current = "";
    private int done;
    private int total;
    private String resultText = "";

    public AssetsScreen() {
        super(Text.literal(Lang.t("screen.assets")));
        this.status = Lang.t("status.reading");
    }

    @Override
    protected void init() {
        final int cx = this.width / 2;
        addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("btn.rescan")), b -> {
            status = Lang.t("status.fetching");
            resultText = "";
            CaihongAssets.refreshManifestAsync(true);
            rebuildPlan();
        }).dimensions(cx - 154, this.height - 52, 100, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("btn.sync")), b -> startSync())
                .dimensions(cx - 50, this.height - 52, 100, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("btn.settings")), b ->
                        MinecraftClient.getInstance().setScreen(new AssetsConfigScreen(this)))
                .dimensions(cx + 54, this.height - 52, 100, 20).build());

        rebuildPlan();
    }

    /** 后台算比对结果，算完切回主线程刷新。 */
    private void rebuildPlan() {
        final Manifest m = CaihongAssets.manifest();
        if (m == null) {
            final String err = CaihongAssets.manifestError();
            status = err == null ? Lang.t("status.noManifest") : Lang.t("status.manifestFailed", err);
            plan = null;
            return;
        }
        status = Lang.t("status.comparing");
        final AssetsConfig config = AssetsConfig.get();
        new Thread(() -> {
            final SyncPlan computed = SyncPlan.build(m, config);
            MinecraftClient.getInstance().execute(() -> {
                plan = computed;
                CaihongAssets.setLastPlan(computed);
                total = computed.pending().size();
                done = 0;
                status = computed.blockedCount() > 0
                        ? Lang.t("status.summaryBlocked", computed.total(), computed.sameCount(),
                        computed.pending().size(), computed.blockedCount())
                        : Lang.t("status.summary", computed.total(), computed.sameCount(),
                        computed.pending().size());
            });
        }, "caihong-assets-plan").start();
    }

    private void startSync() {
        if (plan == null || job != null && job.running()) {
            return;
        }
        final List<SyncPlan.Item> pending = plan.pending();
        if (pending.isEmpty()) {
            resultText = Lang.t("status.alreadyNew");
            return;
        }
        job = new SyncJob(AssetsConfig.get(), plan);
        done = 0;
        total = pending.size();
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
                    resultText = Lang.t("status.result", r.downloaded(), r.skipped(), r.failed())
                            + (r.errors().isEmpty() ? "" : "（" + r.errors().get(0) + "）")
                            + (r.restartRequired() ? Lang.t("status.restart") : "");
                    rebuildPlan();
                });
            }
        });
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        renderBackground(ctx);
        final AssetsConfig config = AssetsConfig.get();
        final int cx = this.width / 2;
        int y = 36;
        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, cx, y, 0xFFFFFF);
        y += 22;
        ctx.drawTextWithShadow(this.textRenderer, Text.literal(status), 20, y, 0xA0A0A0);
        y += 14;
        if (job != null && total > 0) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(Lang.t("status.progress", done, total)),
                    20, y, 0x909090);
            y += 14;
        }
        if (!resultText.isEmpty()) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(resultText), 20, y, 0x7FE08A);
            y += 14;
        }
        if (!current.isEmpty()) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(Lang.t("status.current", current)), 20, y, 0x808080);
            y += 14;
        }
        y += 4;
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal(Lang.t("status.header", config.rootDir().toString())), 20, y, 0x707070);
        y += 14;
        if (plan != null) {
            final List<SyncPlan.Item> visible = visibleItems(plan, config);
            int shown = 0;
            for (SyncPlan.Item item : visible) {
                if (shown >= config.maxRows()) {
                    ctx.drawTextWithShadow(this.textRenderer,
                            Text.literal(Lang.t("status.more", visible.size() - shown)), 24, y, 0x606060);
                    break;
                }
                final int color = switch (item.state()) {
                    case SAME -> 0x6E6E6E;
                    case BLOCKED -> 0xE07050;
                    case SKIPPED -> 0x707070;
                    default -> 0xE0E0E0;
                };
                ctx.drawTextWithShadow(this.textRenderer,
                        Text.literal(tagOf(item.state()) + item.target()), 24, y, color);
                y += 13;
                shown++;
            }
        }
        super.render(ctx, mouseX, mouseY, delta);
    }

    /** 按配置过滤：一致/跳过要不要显示由 show_same / show_skipped 决定。 */
    private static List<SyncPlan.Item> visibleItems(SyncPlan plan, AssetsConfig config) {
        final List<SyncPlan.Item> out = new ArrayList<>();
        for (SyncPlan.Item item : plan.items()) {
            switch (item.state()) {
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

    private static String tagOf(SyncPlan.State state) {
        return switch (state) {
            case MISSING -> Lang.t("tag.missing");
            case CHANGED -> Lang.t("tag.changed");
            case SAME -> Lang.t("tag.same");
            case BLOCKED -> Lang.t("tag.blocked");
            case SKIPPED -> Lang.t("tag.skipped");
        };
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}