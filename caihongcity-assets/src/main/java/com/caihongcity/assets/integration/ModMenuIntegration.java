package com.caihongcity.assets.integration;

import com.caihongcity.assets.ui.AssetsConfigScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * 《模组菜单》接入：只在装了 ModMenu 时被加载（{@code fabric.mod.json} 的 {@code modmenu} entrypoint），
 * 没装就不会碰这个类，所以是编译期可选依赖。
 */
public final class ModMenuIntegration implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return AssetsConfigScreen::new;
    }
}