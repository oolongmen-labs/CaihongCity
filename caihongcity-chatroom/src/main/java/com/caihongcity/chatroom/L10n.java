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

    /** ServerLang API 的类名候选：0.2 起是 {@code com.lamian.*}，旧版本是 {@code io.github.railwayloverlm.*}。 */
    private static final String[] API_CLASSES = {
            "com.lamian.serverlang.api.ServerLangApi",
            "io.github.railwayloverlm.serverlang.api.ServerLangApi",
    };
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

    /** 装了 ServerLang 就把本模组的语言表注册进去（{@code assets/caihongcity_chatroom/serverlang/*.json}）。
     * 没装就返回 0，调用点不用判断。
     *
     * <p>ServerLang 0.2 换了包名（{@code com.lamian.serverlang.api}）并删掉了有歧义的两参 {@code translate}；
     * 这里同时认新包名与旧包名，服务器没升级也照常工作。优先用 {@code registerAll(language, map)}
     * 一次注册整张表，老版本没有这个方法就退回逐条 {@code register(key, language, pattern)}。</p> */
    public static int registerIntoServerLang() {
        if (!FabricLoader.getInstance().isModLoaded("serverlang")) {
            return 0;
        }
        final Class<?> api = findApi();
        if (api == null) {
            CaihongChatroom.LOGGER.warn("检测到 ServerLang，但没有认得的 API 类（包名又变了？），控制台文案保持原样");
            return 0;
        }
        final String apiVersion = apiVersion(api);
        final Method registerAll = method(api, "registerAll", String.class, java.util.Map.class);
        final Method register = method(api, "register",
                String.class, String.class, String.class);
        if (registerAll == null && register == null) {
            CaihongChatroom.LOGGER.warn("ServerLang {} 没有可用的注册方法，控制台文案保持原样", apiVersion);
            return 0;
        }

        int count = 0;
        final java.util.List<String> failed = new java.util.ArrayList<>();
        for (String language : LANGUAGES) {
            final Map<String, String> table = load(language);
            if (table.isEmpty()) {
                continue;
            }
            if (registerAll != null) {
                try {
                    registerAll.invoke(null, language, table);
                    count += table.size();
                    continue;
                } catch (ReflectiveOperationException | RuntimeException e) {
                    CaihongChatroom.LOGGER.warn("ServerLang registerAll({}) 失败，改用逐条注册：{}", language, e.toString());
                }
            }
            for (Map.Entry<String, String> entry : table.entrySet()) {
                try {
                    register.invoke(null, entry.getKey(), language, entry.getValue());
                    count++;
                } catch (ReflectiveOperationException | RuntimeException e) {
                    failed.add(language + "/" + entry.getKey());
                }
            }
        }
        if (!failed.isEmpty()) {
            CaihongChatroom.LOGGER.warn("向 ServerLang 注册失败 {} 条：{}", failed.size(), String.join(", ", failed));
        }
        if (count > 0) {
            CaihongChatroom.LOGGER.info("已向 ServerLang（API {}）注册 {} 条控制台文案（{}）",
                    apiVersion, count, String.join(", ", LANGUAGES));
            // 自检：有 hasTranslation 就问一句，注册表没吃进去时能第一时间发现
            final Method has = method(api, "hasTranslation", String.class, String.class);
            if (has != null) {
                try {
                    Object ok = has.invoke(null, LANGUAGES[0], checkKey());
                    if (Boolean.FALSE.equals(ok)) {
                        CaihongChatroom.LOGGER.warn("ServerLang 回读 {} 失败，控制台可能仍显示原文", checkKey());
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // 自检失败不影响功能
                }
            }
        }
        return count;
    }

    /** 依次尝试各版本 ServerLang 的 API 类，都没有就返回 {@code null}。 */
    private static Class<?> findApi() {
        for (String name : API_CLASSES) {
            try {
                return Class.forName(name);
            } catch (ClassNotFoundException | LinkageError ignored) {
                // 换下一个候选
            }
        }
        return null;
    }

    /** API 契约版本（0.2 起才有）；拿不到就写“未知”。 */
    private static String apiVersion(Class<?> api) {
        try {
            final Object version = api.getField("API_VERSION").get(null);
            return version == null ? "未知" : String.valueOf(version);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "未知";
        }
    }

    private static Method method(Class<?> api, String name, Class<?>... types) {
        try {
            return api.getMethod(name, types);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** 自检用的一个 key：语言表非空时取第一条。 */
    private static String checkKey() {
        final Map<String, String> table = load(LANGUAGES[0]);
        return table.isEmpty() ? PREFIX + "missing" : table.keySet().iterator().next();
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
