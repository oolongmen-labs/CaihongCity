package com.caihongcity.assets.ui;

import com.caihongcity.assets.AssetsConfig;
import com.caihongcity.assets.CaihongAssets;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/**
 * 配置页：清单地址、落盘根、并发、超时、启动是否自动检查、覆盖前是否备份。
 *
 * <p>装了《模组菜单》时这一页也会出现在模组菜单里；没装就从资源助手界面点「设置」进来。
 * 保存即写回 {@code config/caihongcity-assets/config.json} 并立刻重新拉清单。</p>
 */
public final class AssetsConfigScreen extends Screen {

    private final Screen parent;
    private TextFieldWidget urlField;
    private TextFieldWidget rootField;
    private TextFieldWidget threadsField;
    private TextFieldWidget timeoutField;
    private TextFieldWidget keyField;
    private ButtonWidget autoCheckButton;
    private ButtonWidget backupButton;
    private String error = "";

    public AssetsConfigScreen(Screen parent) {
        super(Text.literal("彩虹市 · 资源助手设置"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        final AssetsConfig config = AssetsConfig.get();
        final int cx = this.width / 2;
        final int left = cx - 150;
        int y = 44;

        urlField = new TextFieldWidget(this.textRenderer, left, y, 300, 20, Text.literal("清单地址"));
        urlField.setMaxLength(2048);
        urlField.setText(config.manifestUrl());
        addDrawableChild(urlField);
        y += 34;

        rootField = new TextFieldWidget(this.textRenderer, left, y, 300, 20, Text.literal("落盘根目录"));
        rootField.setMaxLength(512);
        rootField.setText(config.rootRaw());
        addDrawableChild(rootField);
        y += 34;

        threadsField = new TextFieldWidget(this.textRenderer, left, y, 60, 20, Text.literal("并发"));
        threadsField.setMaxLength(2);
        threadsField.setText(String.valueOf(config.threads()));
        addDrawableChild(threadsField);

        timeoutField = new TextFieldWidget(this.textRenderer, left + 120, y, 60, 20, Text.literal("超时"));
        timeoutField.setMaxLength(3);
        timeoutField.setText(String.valueOf(config.timeoutSeconds()));
        addDrawableChild(timeoutField);
        y += 30;

        autoCheckButton = ButtonWidget.builder(autoCheckLabel(), b -> {
            config.setAutoCheckOnStart(!config.autoCheckOnStart());
            b.setMessage(autoCheckLabel());
        }).dimensions(left, y, 146, 20).build();
        addDrawableChild(autoCheckButton);

        backupButton = ButtonWidget.builder(backupLabel(), b -> {
            config.setBackupBeforeOverwrite(!config.backupBeforeOverwrite());
            b.setMessage(backupLabel());
        }).dimensions(left + 154, y, 146, 20).build();
        addDrawableChild(backupButton);

        y += 28;
        keyField = new TextFieldWidget(this.textRenderer, left, y, 300, 20, Text.literal("签名公钥"));
        keyField.setMaxLength(2048);
        keyField.setText(config.publicKey());
        addDrawableChild(keyField);

        y = this.height - 52;
        addDrawableChild(ButtonWidget.builder(Text.literal("保存"), b -> save())
                .dimensions(cx - 104, y, 100, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("取消"), b ->
                        net.minecraft.client.MinecraftClient.getInstance().setScreen(parent))
                .dimensions(cx + 4, y, 100, 20).build());
    }

    private Text autoCheckLabel() {
        return Text.literal("启动自动检查：" + (AssetsConfig.get().autoCheckOnStart() ? "开" : "关"));
    }

    private Text backupLabel() {
        return Text.literal("覆盖前备份：" + (AssetsConfig.get().backupBeforeOverwrite() ? "开" : "关"));
    }

    private void save() {
        final String url = urlField.getText().trim();
        if (!url.isEmpty() && !url.startsWith("http://") && !url.startsWith("https://")) {
            error = "清单地址必须以 http:// 或 https:// 开头";
            return;
        }
        final AssetsConfig config = AssetsConfig.get();
        config.setManifestUrl(url);
        config.setRoot(rootField.getText());
        final String key = keyField.getText().replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "").trim();
        if (!key.isEmpty() && !com.caihongcity.assets.manifest.Signing.looksLikePublicKey(key)) {
            error = "签名公钥不是合法的 base64";
            return;
        }
        config.setPublicKey(key);
        config.setThreads(parse(threadsField.getText(), 3));
        config.setTimeoutSeconds(parse(timeoutField.getText(), 20));
        config.save();
        CaihongAssets.LOGGER.info("资源助手配置已保存：{}", AssetsConfig.path());
        CaihongAssets.refreshManifestAsync(true);
        net.minecraft.client.MinecraftClient.getInstance().setScreen(parent);
    }

    private static int parse(String v, int def) {
        try {
            return Integer.parseInt(v.trim());
        } catch (Exception e) {
            return def;
        }
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        renderBackground(ctx);
        final int cx = this.width / 2;
        ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, cx, 18, 0xFFFFFF);
        ctx.drawTextWithShadow(this.textRenderer, Text.literal("清单地址（指向 manifest.json）"),
                cx - 150, 33, 0x909090);
        ctx.drawTextWithShadow(this.textRenderer, Text.literal("落盘根目录（“.”＝当前游戏目录，版本隔离开启时即 versions/<版本>）"),
                cx - 150, 67, 0x909090);
        ctx.drawTextWithShadow(this.textRenderer, Text.literal("并发"), cx - 150, 101, 0x909090);
        ctx.drawTextWithShadow(this.textRenderer, Text.literal("超时(秒)"), cx - 30, 101, 0x909090);
        ctx.drawTextWithShadow(this.textRenderer,
                Text.literal("签名公钥（留空＝不验签；填了就一定验，验不过整份拒绝）"),
                cx - 150, 175, 0x909090);
        if (!error.isEmpty()) {
            ctx.drawTextWithShadow(this.textRenderer, Text.literal(error), cx - 150, this.height - 72, 0xE07050);
        }
        super.render(ctx, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}