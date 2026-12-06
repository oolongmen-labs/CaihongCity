package com.caihongcity.portal.auth;

import java.util.UUID;

/** 在门户页面直接提交第三方账号密码的验证方式。 */
public interface PasswordVerificationProvider extends VerificationProvider {

    /**
     * @return 验证通过的身份 UUID
     * @throws VerificationException 认证失败/网络错误，message 可直接展示给玩家
     */
    UUID verify(String username, String password) throws VerificationException;
}
