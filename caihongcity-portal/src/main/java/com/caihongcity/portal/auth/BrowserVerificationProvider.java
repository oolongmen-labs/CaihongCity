package com.caihongcity.portal.auth;

import java.util.UUID;

/**
 * 跳转到第三方官方页面登录的验证方式（OAuth / OIDC）。
 *
 * <p>门户只保存 state 与 PKCE verifier，不接触玩家在第三方的密码。</p>
 */
public interface BrowserVerificationProvider extends VerificationProvider {

    /** 构造第三方授权页地址。 */
    String authorizationUrl(String state, String codeChallenge, String redirectUri);

    /**
     * 用回调拿到的授权码换身份。
     *
     * @return 验证通过的身份 UUID
     */
    UUID verifyAuthorizationCode(String code, String codeVerifier, String redirectUri) throws VerificationException;
}
