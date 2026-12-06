package com.caihongcity.portal.auth;

/**
 * 身份验证方式。网页上验证的账号必须和游戏角色是同一个 UUID。
 *
 * <p>两种形态：</p>
 * <ul>
 *   <li>{@link PasswordVerificationProvider}：在门户页面填第三方账号密码（Yggdrasil / LittleSkin）</li>
 *   <li>{@link BrowserVerificationProvider}：跳转到第三方官方页面登录（Microsoft / OAuth）</li>
 * </ul>
 */
public interface VerificationProvider {

    /** 机器标识，写进账号记录的 verified_via。 */
    String id();

    /** 展示给玩家的名称，如 LittleSkin、Microsoft。 */
    String title();

    boolean available();

    /** 是否走浏览器跳转登录。 */
    default boolean browserFlow() {
        return false;
    }
}
