package com.chua.starter.oauth.client.support.user;

/**
 * 已通过第一步身份校验的短期挑战，不具有业务接口访问权限。
 * @param challengeToken 一次性不透明凭证
 * @param channel 验证渠道：{@code SMS}（手机短信，纯数字）或 {@code EMAIL}（邮箱 OTP，字母数字混排）
 * @param maskedTarget 脱敏目标
 * @param expiresAt 失效时间，Unix 毫秒
 * @param codeLength 本次验证码长度
 * @author CH
 */
public record SecondFactorChallenge(String challengeToken, String channel, String maskedTarget, long expiresAt,
                                    int codeLength) {
}
