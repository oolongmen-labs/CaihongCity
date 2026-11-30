package com.caihongcity.projector.util;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.net.URI;
import java.util.Locale;

/**
 * 幻灯片图片位置的两种来源：远程链接（{@code http/https}）与资源包（{@code pack:}）。
 *
 * <p>资源包写法：{@code pack:命名空间:路径}，例如
 * {@code pack:caihongcity_projector:textures/slides/welcome.png}。
 * 与链接放在同一个输入框里，靠前缀区分，底层仍只存一个字符串，
 * 老存档的 {@code ImageLocation} 不需要迁移。
 *
 * <p>放在独立的工具类里，是因为服务端落盘校验（{@code UpdatePacket}）、
 * 客户端加载（{@code SlideState}）和 GUI 输入校验（{@code ProjectorScreen}）
 * 必须使用完全一致的一套规则，否则会出现「GUI 显示绿色、实际加载失败」。
 */
public final class SlideLocation {
    /** 资源包前缀。 */
    public static final String PACK_PREFIX = "pack:";
    /** 位置字符串长度上限（与原版 URL 输入框一致）。 */
    public static final int MAX_LENGTH = 512;

    private SlideLocation() {}

    public enum Kind {
        /** 空字符串：不显示。 */
        EMPTY,
        /** 合法的 http/https 链接。 */
        URL,
        /** 合法的资源包位置。 */
        PACK,
        /** 非法（协议不支持、格式错误、超长）。 */
        INVALID
    }

    @Nonnull
    public static Kind classify(@Nullable String location) {
        if (location == null || location.isEmpty()) {
            return Kind.EMPTY;
        }
        if (location.length() > MAX_LENGTH) {
            return Kind.INVALID;
        }
        if (location.regionMatches(true, 0, PACK_PREFIX, 0, PACK_PREFIX.length())) {
            return toPackLocation(location) == null ? Kind.INVALID : Kind.PACK;
        }
        return toURI(location) == null ? Kind.INVALID : Kind.URL;
    }

    /** 解析资源包位置，非法返回 null。 */
    @Nullable
    public static ResourceLocation toPackLocation(@Nullable String location) {
        if (location == null) {
            return null;
        }
        int start = PACK_PREFIX.length();
        if (location.length() <= start || !location.regionMatches(true, 0, PACK_PREFIX, 0, start)) {
            return null;
        }
        return ResourceLocation.tryParse(location.substring(start).toLowerCase(Locale.ROOT));
    }

    /** 只接受 http/https，其它协议（file、jar、ftp……）一律拒绝。 */
    @Nullable
    public static URI toURI(@Nullable String location) {
        if (location == null || location.isEmpty() || location.length() > MAX_LENGTH) {
            return null;
        }
        try {
            URI uri = URI.create(location);
            String scheme = uri.getScheme();
            if (scheme == null) {
                return null;
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            return ("http".equals(scheme) || "https".equals(scheme)) ? uri : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 服务端落盘前的合法性检查。 */
    public static boolean isAcceptable(@Nullable String location) {
        return classify(location) != Kind.INVALID;
    }
}
