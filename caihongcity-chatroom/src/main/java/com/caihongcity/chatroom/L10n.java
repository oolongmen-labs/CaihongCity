package com.caihongcity.chatroom;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 文案出口：带中文兜底的翻译组件 + 向 ServerLang 注册语言表。
 *
 * <p>{@code L10n#t} 生成的组件里同时带着 key 和中文兜底：没装 ServerLang 时照旧显示中文；
 * 装了 ServerLang（本仓库的汉化控制台模组）时，控制台按 {@code /serverlang set} 选的语言输出。
 * 注册是纯反射调用，ServerLang 不存在时本类只空转，不做任何事。</p>
 */
public final class L10n {

    /** 文案 key 前缀，与控制台语言表里的 key 完全一致。 */
    public static final String PREFIX = "caihongcity.chatroom.";

    private static final String API_CLASS = "io.github.railwayloverlm.serverlang.api.ServerLangApi";
    private static final String[] LANGUAGES = {"en_us", "zh_cn"};

    private L10n() {
    }

    /**
     * 一件带兜底的翻译文案。
     *
     * @param key  短 key，前面自动补 {@link #PREFIX}
     * @param zh   中文兜底（支持 {@code %s} 占位，与语言表写法一致）
     * @param args 占位符实参
     */
    public static MutableText t(String key, String zh, Object... args) {
        // 1.20.1 里带兜底的写法是 translatableWithFallback(key, 兜底字符串, args)；
        // 写成 translatable(key, Text, args) 会把兜底当成占位符实参，控制台会打出“Chatroom: 聊天室：%s”。
        return Text.translatableWithFallback(PREFIX + key, zh, args);
    }

    /** 完整 key，用于注册或排错。 */
    public static String key(String shortKey) {
        return PREFIX + shortKey;
    }

    /**
     * 装了 ServerLang 就把本模组的语言表注册进去（{@code assets/caihongcity_chatroom/serverlang/*.json}）。
     * 没装就返回 0，调用点不用判断。
     */
    public static int registerIntoServerLang() {
        if (!FabricLoader.getInstance().isModLoaded("serverlang")) {
            return 0;
        }
        final Method register;
        try {
            register = Class.forName(API_CLASS).getMethod("register", String.class, String.class, String.class);
        } catch (ReflectiveOperationException | LinkageError e) {
            CaihongChatroom.LOGGER.warn("检测到 ServerLang，但拿不到它的 API（版本不匹配？），控制台文案保持原样：{}", e.toString());
            return 0;
        }

        int count = 0;
        for (String language : LANGUAGES) {
            for (Map.Entry<String, String> entry : load(language).entrySet()) {
                try {
                    register.invoke(null, entry.getKey(), language, entry.getValue());
                    count++;
                } catch (ReflectiveOperationException | RuntimeException e) {
                    CaihongChatroom.LOGGER.warn("向 ServerLang 注册 {}/{} 失败：{}", language, entry.getKey(), e.toString());
                }
            }
        }
        if (count > 0) {
            CaihongChatroom.LOGGER.info("已向 ServerLang 注册 {} 条控制台文案（{}）", count, String.join(", ", LANGUAGES));
        }
        return count;
    }

    /** 读本模组打包进 jar 的语言表，只取带 {@link #PREFIX} 的条目。 */
    private static Map<String, String> load(String language) {
        final String path = "/assets/caihongcity_chatroom/serverlang/" + language + ".json";
        final Map<String, String> entries = new LinkedHashMap<>();
        try (InputStream in = L10n.class.getResourceAsStream(path)) {
            if (in == null) {
                CaihongChatroom.LOGGER.debug("语言表不存在：{}", path);
                return entries;
            }
            final JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, com.google.gson.JsonElement> entry : root.entrySet()) {
                if (!entry.getKey().startsWith(PREFIX) || !entry.getValue().isJsonPrimitive()) {
                    continue;
                }
                entries.put(entry.getKey(), entry.getValue().getAsString());
            }
        } catch (Exception e) {
            CaihongChatroom.LOGGER.warn("读取语言表 {} 失败：{}", path, e.toString());
        }
        return entries;
    }
}
