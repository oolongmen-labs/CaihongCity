package com.caihongcity.currency.compat;

import com.caihongcity.currency.CaihongCityCurrency;
import com.caihongcity.currency.api.CurrencyApi;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.item.Item;
import net.minecraft.text.Text;

/**
 * 与钢云纪元（{@code steelcloud-core}）的兼容兜底。
 *
 * <p><b>要解决的问题</b>：钢云纪元的 {@code RainbowCurrency.register()} 在自己
 * {@code onInitialize()} 里用 {@code Registries.ITEM.get(caihongcity:chb)} 判断彩虹市是否已注册物品，
 * 读不到就记一条 WARN 并直接返回（连 {@code CurrencySpec} 都不注册）。Fabric 不保证
 * 模组初始化顺序：如果钢云先初始化，彩虹币就会在钢云经济里静默失效——钱包存不进、
 * 余额恒为 0，但没有任何报错。
 *
 * <p><b>做法</b>：彩虹市这边反向兜一层。初始化时试一次，{@code SERVER_STARTING} 再试一次
 * （此时所有模组初始化都已完成），如果发现钢云已加载但 {@code caihongcity:chb} 的
 * {@code CurrencySpec} 缺席，就用反射按钢云的公开 API 补注册一份（面额阶梯与 NBT 键
 * 与本模组完全一致）。已经存在则直接跳过，绝不覆盖钢云自己的定义。
 *
 * <p>反射是刻意的：彩虹市对钢云纪元必须是可选依赖（不装也能独立跑），不能为了这几个
 * 调用把它变成硬依赖。所有失败都只记日志，不影响模组加载与游戏启动。
 */
public final class SteelCloudCompat {
    private static final String MOD_ID = "steelcloud-core";
    private static final String SERVICES_CLASS = "com.steelcloud.core.api.SteelCloudServices";
    private static final String CURRENCY_SERVICE_CLASS = "com.steelcloud.core.api.currency.CurrencyService";
    private static final String CURRENCY_SPEC_CLASS = "com.steelcloud.core.api.currency.CurrencySpec";
    private static final String DENOMINATION_CLASS = "com.steelcloud.core.api.currency.Denomination";
    private static final String CURRENCY_SYMBOL = "CHB";
    private static final String DISPLAY_KEY = "item.caihongcity.chb";

    private SteelCloudCompat() {}

    /** 由模组入口在彩虹币物品注册完成后调用。 */
    public static void onInitialize(Item chb) {
        if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) {
            return;
        }
        // 钢云纪元若已经初始化完，这里就能立刻把缺失的 CurrencySpec 补上
        ensureCurrencySpec(chb);
        // 无论初始化顺序如何，服务端启动前再兜一次
        ServerLifecycleEvents.SERVER_STARTING.register(server -> ensureCurrencySpec(chb));
    }

    private static void ensureCurrencySpec(Item chb) {
        try {
            ClassLoader loader = SteelCloudCompat.class.getClassLoader();
            Class<?> servicesClass = Class.forName(SERVICES_CLASS, true, loader);
            Class<?> serviceClass = Class.forName(CURRENCY_SERVICE_CLASS, true, loader);

            Object service;
            try {
                Method getService = servicesClass.getMethod("get", Class.class);
                service = getService.invoke(null, serviceClass);
            } catch (InvocationTargetException e) {
                // 钢云纪元还没走到注册服务这一步，交给 SERVER_STARTING 的重试
                return;
            }

            Method getCurrency = serviceClass.getMethod("getCurrency", net.minecraft.util.Identifier.class);
            Optional<?> existing = (Optional<?>) getCurrency.invoke(service, CaihongCityCurrency.CHB_ID);
            if (existing != null && existing.isPresent()) {
                return;
            }

            Class<?> specClass = Class.forName(CURRENCY_SPEC_CLASS, true, loader);
            Class<?> denominationClass = Class.forName(DENOMINATION_CLASS, true, loader);
            Constructor<?> denominationCtor = denominationClass.getConstructor(int.class, Item.class);
            List<Object> denominations = new ArrayList<>();
            for (int value : CurrencyApi.DENOMINATION_LADDER) {
                denominations.add(denominationCtor.newInstance(value, chb));
            }

            Constructor<?> specCtor = specClass.getConstructor(
                    net.minecraft.util.Identifier.class, Text.class, String.class, List.class, String.class);
            Object spec = specCtor.newInstance(
                    CaihongCityCurrency.CHB_ID,
                    Text.translatable(DISPLAY_KEY),
                    CURRENCY_SYMBOL,
                    denominations,
                    CurrencyApi.NBT_DENOMINATION);

            serviceClass.getMethod("registerCurrency", specClass).invoke(service, spec);
            CaihongCityCurrency.LOGGER.info(
                    "steelcloud-core 已加载但缺少 {} 的 CurrencySpec（初始化顺序导致），"
                            + "彩虹市已按钢云 API 补注册，阶梯={}",
                    CaihongCityCurrency.CHB_ID, CurrencyApi.ladderText());
        } catch (ClassNotFoundException e) {
            // 钢云纪元的 API 类不存在（没装或版本不是 0.1.x），无需处理
        } catch (NoSuchMethodException e) {
            CaihongCityCurrency.LOGGER.warn(
                    "steelcloud-core 的货币 API 签名与预期不符，跳过 CurrencySpec 补注册：{}", e.getMessage());
        } catch (Throwable t) {
            CaihongCityCurrency.LOGGER.warn("彩虹市→钢云纪元 CurrencySpec 补注册失败（不影响启动）", t);
        }
    }
}
