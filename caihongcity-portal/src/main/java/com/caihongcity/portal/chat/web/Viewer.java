package com.caihongcity.portal.chat.web;

import java.util.UUID;

/**
 * 一次网页请求的访问者。匿名时 {@code name} 为 null、{@code loggedIn} 为 false。
 *
 * @param name     登录后的显示名；匿名时为 null
 * @param uuid     登录后的账号 UUID；独立模式或匿名时为 null
 * @param loginUrl 需要登录时跳转的地址；独立模式为 null（页面内填昵称）
 */
public record Viewer(String name, UUID uuid, boolean loggedIn, String loginUrl) {

    public static final Viewer ANONYMOUS = new Viewer(null, null, false, null);

    /** 限流键：登录用户用 UUID，独立模式用昵称。 */
    public String key() {
        if (uuid != null) {
            return uuid.toString();
        }
        return name == null ? "anon" : "nick:" + name;
    }
}