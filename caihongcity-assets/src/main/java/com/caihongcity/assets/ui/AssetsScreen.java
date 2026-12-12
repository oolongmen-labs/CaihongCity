package com.caihongcity.assets.ui;

import com.caihongcity.assets.AssetsConfig;
import com.caihongcity.assets.CaihongAssets;
import com.caihongcity.assets.manifest.Manifest;
import com.caihongcity.assets.sync.SyncJob;
import com.caihongcity.assets.sync.SyncPlan;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.List;

/**
 * 资源助手主界面：一行状态 + 待下载列表 + 三个按钮（重拉清单 / 同步资源 / 完成）。
 *
 * <p>比对在后台线程算，算完把 {@link SyncPlan} 丢回主线程再刷新界面——
 * 界面代码不许在渲染线程碰文件 IO。</p>
 */
public final class AssetsScreen extends Screen {

    private static final int MAX_ROWS = 12;

    private SyncPlan plan;
    private SyncJob job;
    private String status = "正在读取本地文件…";
    private String current = "";
    private int done;
    private int total;
    private String resultText = "";

    public AssetsScreen() {
        super(Text.literal("彩虹市 · 资源助手"));
    }

    @Override
    protected void init() {
        final int cx = this.width / 2;
        addDrawableChild(ButtonWidget.builder(Text.literal("重新拉取清单"), b -> {
            status = "正在拉取清单…";
            resultText = "";
            CaihongAssets.refreshManifestAsync(true);
            rebuildPlan();
        }).dimensions(cx - 154, this.height - 52, 100, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("同步资源"), b -> startSync())
                .dimensions(cx - 50, this.height - 52, 100, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("设置"), b ->
                        MinecraftClient.getInstance().setScreen(new AssetsConfigScreen(this)))
                .dimensions(cx + 54, this.height - 52, 100, 20).build());

        rebuildPlan();
    }

    /** 后台算比对结果，算完切回主线程刷新。 */
    private void rebuildPlan() {
        final Manifest m = CaihongAssets.manifest();
        if (m == null) {
            status = CaihongAssets.manifestError() == null ? "清单还没有加载好…" : "清单加载失败：" + CaihongAssets.manifestError();
            plan = null;
            return;
        }
        status = "正在比对本地文件…";
        final AssetsConfig config = CaihongAssets.config();
        new Thread(() -> {
            final SyncPlan computed = SyncPlan.build(m, config);
            MinecraftClient.getInstance().execute(() -> {
                plan = computed;
                total = computed.pending().size();
                done = 0;
                status = "共 " + computed.total() + " 个文件，已一致 " + computed.sameCount()
                        + " 个，需要下载 " + computed.pending().size() + " 个";
            });
        }, "caihong-assets-plan").start();
    }

    private void startSync() {
        if (plan == null || job != null && job.running()) {
            return;
        }
        final List<SyncPlan.Item> pending = plan.pending();
        if (pending.isEmpty()) {
            resultText = "已经是最新，无需下载。";
            return;
        }
        final AssetsConfig config = CaihongAssets.config();
        job = new SyncJob(config, plan);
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
                    status = "下载中 " + d + "/" + t + "：" + path;
                });
            }

            @Override
            public void onFinished(SyncJob.Result r) {
                MinecraftClient.getInstance().execute(() -> {
                    status = "完成";
                    current = "";
                    resultText = "下载 " + r.downloaded() + " 个，跳过 " + r.skipped() + " 个，失败 "
                            + r.failed() + " 个" + (r.errors().isEmpty() ? "" : "（" + r.errors().get(0) + "）")
                            + (r.restartRequired() ? "；mods/ 下有新文件，需重启游戏生效" : "");
                    rebuildPlan();
                });
            }
        });
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        renderBackground(ctx);
        final int cx = this.width / 2;
        int y = 36;
        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, cx, y, 0xFFFFFF);
        y += 22;
        ctx.drawTextWithShadow(this.textRenderer, Text.literal(status), 20, y, 0xA0A0A0);
        y += 14;
        if (job != null && total > 0) {
            ctx.drawTextWithShadow(this.textRenderer,
                    Text.literal("进度 " + done + "/" + total), 20, y, 0x909090);
            y += 14;
        }
        if (!resultText.isEmpty()) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(resultText), 20, y, 0x7FE08A);
            y += 14;
        }
        if (!current.isEmpty()) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal("当前：" + current), 20, y, 0x808080);
            y += 14;
        }
        y += 4;
        ctx.drawTextWithShadow(this.textRenderer, Text.literal("路径（相对 " + AssetsConfig.get().rootDir() + "）"),
                20, y, 0x707070);
        y += 14;
        if (plan != null) {
            int shown = 0;
            for (SyncPlan.Item item : plan.items()) {
                if (shown >= MAX_ROWS) {
                    ctx.drawTextWithShadow(this.textRenderer,
                            Text.literal("… 还有 " + (plan.items().size() - shown) + " 个"), 24, y, 0x606060);
                    break;
                }
                final String tag = switch (item.state()) {
                    case MISSING -> "[缺失] ";
                    case CHANGED -> "[不同] ";
                    case SAME -> "[一致] ";
                    case BLOCKED -> "[禁止] ";
                    case SKIPPED -> "[跳过] ";
                };
                final int color = switch (item.state()) {
                    case SAME -> 0x6E6E6E;
                    case BLOCKED -> 0xE07050;
                    case SKIPPED -> 0x707070;
                    default -> 0xE0E0E0;
                };
                ctx.drawTextWithShadow(this.textRenderer, Text.literal(tag + item.target()), 24, y, color);
                y += 13;
                shown++;
            }
        }
        super.render(ctx, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}