package com.caihongcity.assets.ui;

import com.caihongcity.assets.AssetsConfig;
import com.caihongcity.assets.CaihongAssets;
import com.caihongcity.assets.Lang;
import com.caihongcity.assets.manifest.Signing;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * 设置页，三页：常用 / 网络与下载 / 安全与界面。
 *
 * <p>装《模组菜单》时也出现在模组菜单里；没装就从资源助手界面点「设置」进来。
 * 翻页前先把当前页的控件值抄进草稿，保存时一次性写回配置并立即生效。</p>
 */
public final class AssetsConfigScreen extends Screen {

    private static final int PAGES = 3;

    private final Screen parent;
    private int page;
    private String error = "";

    // 草稿
    private String url;
    private String key;
    private String root;
    private String proxy;
    private String dirs;
    private String exts;
    private String openKey;
    private int threads;
    private int timeout;
    private int retries;
    private int backoff;
    private int backupKeep;
    private int partDays;
    private int maxRows;
    private boolean backup;
    private boolean cleanup;
    private boolean allowMods;
    private boolean showSame;
    private boolean showSkipped;
    private int startupIndex;
    private String language;

    // 当前页控件
    private TextFieldWidget f1;
    private TextFieldWidget f2;
    private TextFieldWidget f3;
    private TextFieldWidget f4;
    private TextFieldWidget f5;
    private TextFieldWidget f6;
    private TextFieldWidget f7;

    public AssetsConfigScreen(Screen parent) {
        super(Text.literal(Lang.t("screen.config")));
        this.parent = parent;
        final AssetsConfig c = AssetsConfig.get();
        this.url = c.manifestUrl();
        this.key = c.publicKey();
        this.root = c.rootRaw();
        this.proxy = c.proxyUrl();
        this.dirs = String.join(", ", c.allowedDirs());
        this.exts = String.join(", ", c.allowedExtensions());
        this.openKey = c.openKey();
        this.threads = c.threads();
        this.timeout = c.timeoutSeconds();
        this.retries = c.maxRetries();
        this.backoff = c.retryBackoffMs();
        this.backupKeep = c.backupKeep();
        this.partDays = c.partKeepDays();
        this.maxRows = c.maxRows();
        this.backup = c.backupBeforeOverwrite();
        this.cleanup = c.cleanupPart();
        this.allowMods = c.allowMods();
        this.showSame = c.showSame();
        this.showSkipped = c.showSkipped();
        this.startupIndex = switch (c.startup()) {
            case MANIFEST_ONLY -> 0;
            case CHECK_ONLY -> 1;
            case MANUAL -> 2;
        };
        this.language = c.language();
    }

    @Override
    protected void init() {
        final int cx = this.width / 2;
        final int left = cx - 150;
        int y = 46;
        f1 = f2 = f3 = f4 = f5 = f6 = f7 = null;

        switch (page) {
            case 0 -> {
                f1 = field(left, y, 300, url);
                y += 34;
                f2 = field(left, y, 300, key);
                y += 34;
                f3 = field(left, y, 300, root);
                y += 34;
                addDrawableChild(ButtonWidget.builder(startupLabel(), b -> {
                    startupIndex = (startupIndex + 1) % 3;
                    b.setMessage(startupLabel());
                }).dimensions(left, y, 146, 20).build());
                addDrawableChild(ButtonWidget.builder(langLabel(), b -> {
                    language = "zh_cn".equals(language) ? "en_us" : "zh_cn";
                    b.setMessage(langLabel());
                }).dimensions(left + 154, y, 146, 20).build());
            }
            case 1 -> {
                f1 = field(left, y, 60, String.valueOf(threads));
                f2 = field(left + 76, y, 60, String.valueOf(timeout));
                f3 = field(left + 152, y, 60, String.valueOf(retries));
                f4 = field(left + 228, y, 72, String.valueOf(backoff));
                y += 30;
                f5 = field(left, y, 300, proxy);
                y += 30;
                f6 = field(left, y, 60, String.valueOf(backupKeep));
                f7 = field(left + 76, y, 60, String.valueOf(partDays));
                y += 30;
                addDrawableChild(ButtonWidget.builder(backupLabel(), b -> {
                    backup = !backup;
                    b.setMessage(backupLabel());
                }).dimensions(left, y, 146, 20).build());
                addDrawableChild(ButtonWidget.builder(cleanupLabel(), b -> {
                    cleanup = !cleanup;
                    b.setMessage(cleanupLabel());
                }).dimensions(left + 154, y, 146, 20).build());
            }
            default -> {
                f1 = field(left, y, 300, dirs);
                y += 30;
                f2 = field(left, y, 300, exts);
                y += 30;
                f3 = field(left, y, 300, openKey);
                y += 30;
                f4 = field(left, y, 60, String.valueOf(maxRows));
                y += 30;
                addDrawableChild(ButtonWidget.builder(modsLabel(), b -> {
                    allowMods = !allowMods;
                    b.setMessage(modsLabel());
                }).dimensions(left, y, 96, 20).build());
                addDrawableChild(ButtonWidget.builder(sameLabel(), b -> {
                    showSame = !showSame;
                    b.setMessage(sameLabel());
                }).dimensions(left + 102, y, 96, 20).build());
                addDrawableChild(ButtonWidget.builder(skippedLabel(), b -> {
                    showSkipped = !showSkipped;
                    b.setMessage(skippedLabel());
                }).dimensions(left + 204, y, 96, 20).build());
            }
        }

        final int by = this.height - 52;
        if (page > 0) {
            addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("btn.prev")), b -> switchPage(-1))
                    .dimensions(cx - 154, by, 100, 20).build());
        }
        if (page < PAGES - 1) {
            addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("btn.next")), b -> switchPage(1))
                    .dimensions(cx + 54, by, 100, 20).build());
        }
        addDrawableChild(ButtonWidget.builder(Text.literal(Lang.t("btn.save")), b -> save())
                .dimensions(cx - 50, by, 100, 20).build());
    }

    private TextFieldWidget field(int x, int y, int w, String value) {
        final TextFieldWidget f = new TextFieldWidget(this.textRenderer, x, y, w, 20, Text.literal(""));
        f.setMaxLength(4096);
        f.setText(value);
        addDrawableChild(f);
        return f;
    }

    private void switchPage(int delta) {
        capture();
        page = Math.max(0, Math.min(PAGES - 1, page + delta));
        this.clearAndInit();
    }

    /** 把当前页控件值抄回草稿。 */
    private void capture() {
        switch (page) {
            case 0 -> {
                url = f1.getText().trim();
                key = f2.getText();
                root = f3.getText().trim();
            }
            case 1 -> {
                threads = parseInt(f1, threads);
                timeout = parseInt(f2, timeout);
                retries = parseInt(f3, retries);
                backoff = parseInt(f4, backoff);
                proxy = f5.getText().trim();
                backupKeep = parseInt(f6, backupKeep);
                partDays = parseInt(f7, partDays);
            }
            default -> {
                dirs = f1.getText().trim();
                exts = f2.getText().trim();
                openKey = f3.getText().trim();
                maxRows = parseInt(f4, maxRows);
            }
        }
    }

    private static int parseInt(TextFieldWidget f, int def) {
        if (f == null) {
            return def;
        }
        try {
            return Integer.parseInt(f.getText().trim());
        } catch (Exception e) {
            return def;
        }
    }

    private void save() {
        capture();
        if (!url.isEmpty() && !url.startsWith("http://") && !url.startsWith("https://")) {
            error = Lang.t("err.badUrl");
            return;
        }
        final String cleanKey = key.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "").trim();
        if (!cleanKey.isEmpty() && !Signing.looksLikePublicKey(cleanKey)) {
            error = Lang.t("err.notBase64");
            return;
        }
        final AssetsConfig c = AssetsConfig.get();
        c.setManifestUrl(url);
        c.setPublicKey(cleanKey);
        c.setRoot(root);
        c.setStartup(switch (startupIndex) {
            case 1 -> AssetsConfig.Startup.CHECK_ONLY;
            case 2 -> AssetsConfig.Startup.MANUAL;
            default -> AssetsConfig.Startup.MANIFEST_ONLY;
        });
        c.setLanguage(language);
        c.setThreads(threads);
        c.setTimeoutSeconds(timeout);
        c.setMaxRetries(retries);
        c.setRetryBackoffMs(backoff);
        c.setProxyUrl(proxy);
        c.setBackupBeforeOverwrite(backup);
        c.setBackupKeep(backupKeep);
        c.setCleanupPart(cleanup);
        c.setPartKeepDays(partDays);
        c.setAllowedDirs(split(dirs, true));
        c.setAllowedExtensions(split(exts, false));
        c.setAllowMods(allowMods);
        c.setOpenKey(openKey);
        c.setShowSame(showSame);
        c.setShowSkipped(showSkipped);
        c.setMaxRows(maxRows);
        c.save();
        CaihongAssets.LOGGER.info("资源助手配置已保存：{}", AssetsConfig.path());
        CaihongAssets.refreshManifestAsync(true);
        MinecraftClient.getInstance().setScreen(parent);
    }

    /** 逗号分隔切分；目录补结尾 `/`，后缀补开头 `.`。 */
    private static List<String> split(String raw, boolean dir) {
        final List<String> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return out;
        }
        for (String part : raw.split("[,，;；\\s]+")) {
            String v = part.trim().replace('\\', '/');
            if (v.isEmpty()) {
                continue;
            }
            if (dir) {
                while (v.startsWith("./")) {
                    v = v.substring(2);
                }
                while (v.startsWith("/")) {
                    v = v.substring(1);
                }
                if (v.isEmpty() || v.contains("..")) {
                    continue;
                }
                out.add(v.endsWith("/") ? v : v + "/");
            } else {
                final String lower = v.toLowerCase(java.util.Locale.ROOT);
                out.add(lower.startsWith(".") ? lower : "." + lower);
            }
        }
        return out;
    }

    private Text startupLabel() {
        final String value = switch (startupIndex) {
            case 1 -> "拉清单并比对";
            case 2 -> "都不做";
            default -> "只拉清单";
        };
        return Text.literal(Lang.t("cfg.startup") + "：" + value);
    }

    private Text langLabel() {
        return Text.literal(Lang.t("cfg.language") + "：" + ("zh_cn".equals(language) ? "中文" : "English"));
    }

    private Text backupLabel() {
        return Text.literal(Lang.t("cfg.backup") + "：" + (backup ? "开" : "关"));
    }

    private Text cleanupLabel() {
        return Text.literal(Lang.t("cfg.cleanup") + "：" + (cleanup ? "开" : "关"));
    }

    private Text modsLabel() {
        return Text.literal(Lang.t("cfg.allowMods") + "：" + (allowMods ? "开" : "关"));
    }

    private Text sameLabel() {
        return Text.literal(Lang.t("cfg.showSame") + "：" + (showSame ? "开" : "关"));
    }

    private Text skippedLabel() {
        return Text.literal(Lang.t("cfg.showSkipped") + "：" + (showSkipped ? "开" : "关"));
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        renderBackground(ctx);
        final int cx = this.width / 2;
        final int left = cx - 150;
        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, cx, 16, 0xFFFFFF);
        ctx.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal(Lang.t("cfg.page", page + 1, PAGES)), cx, 30, 0x808080);

        switch (page) {
            case 0 -> {
                label(ctx, Lang.t("cfg.manifest"), left, 36);
                label(ctx, Lang.t("cfg.key"), left, 70);
                label(ctx, Lang.t("cfg.root"), left, 104);
            }
            case 1 -> {
                label(ctx, Lang.t("cfg.threads"), left, 36);
                label(ctx, Lang.t("cfg.timeout"), left + 76, 36);
                label(ctx, Lang.t("cfg.retries"), left + 152, 36);
                label(ctx, Lang.t("cfg.backoff"), left + 228, 36);
                label(ctx, Lang.t("cfg.proxy"), left, 76);
                label(ctx, Lang.t("cfg.backupKeep"), left, 106);
                label(ctx, Lang.t("cfg.partDays"), left + 76, 106);
            }
            default -> {
                label(ctx, Lang.t("cfg.dirs"), left, 36);
                label(ctx, Lang.t("cfg.exts"), left, 66);
                label(ctx, Lang.t("cfg.openKey"), left, 96);
                label(ctx, Lang.t("cfg.maxRows"), left, 126);
            }
        }
        if (!error.isEmpty()) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(error), left, this.height - 70, 0xE07050);
        }
        super.render(ctx, mouseX, mouseY, delta);
    }

    private void label(DrawContext ctx, String text, int x, int y) {
        ctx.drawTextWithShadow(this.textRenderer, Text.literal(text), x, y, 0x909090);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}