package com.caihongcity.portal.auth;

import java.util.UUID;

/**
 * 身份验证方式。网页上验证的账号必须和游戏角色是同一个 UUID。
 *
 * <p>当前实现：{@link YggdrasilProvider}（LittleSkin / authlib-injector / 其他兼容 Yggdrasil 的登录）。
 * 微软登录需要一个 Azure 应用的 client id，拿到后再补 {@code MicrosoftProvider}，接口不变。</p>
 */
public interface VerificationProvider {

    /** 机器标识，写进账号记录的 verified_via。 */
    String id();

    /** 展示给玩家的名称，如 LittleSkin。 */
    String title();

    boolean available();

    /**
     * 在浏览器提交的第三方账号密码上做验证。
     *
     * @return 验证通过的身份 UUID
     * @throws VerificationException 认证失败/网络错误，message 可直接展示给玩家
     */
    UUID verify(String username, String password) throws VerificationException;
}
