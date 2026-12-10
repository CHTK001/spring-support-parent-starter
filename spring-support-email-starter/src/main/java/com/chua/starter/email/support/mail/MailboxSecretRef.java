package com.chua.starter.email.support.mail;

/**
 * 密钥库条目视图（短信通道的 AccessKey / Secret / 地域引用）。
 *
 * <p><b>为什么不是 {@code SysAccountSecret}</b>：密钥库属上层账号域，本模块只读它暴露的字段；
 * 明文 Secret 由 {@link MailboxCredentialResolver#secretRef(String)} 之外的解密接口单独提供，
 * 本视图不携带明文。</p>
 *
 * @param secretId  密钥条目标识
 * @param accessKey AccessKey
 * @param region    地域
 * @author CH
 * @since 4.0.0.51
 */
public record MailboxSecretRef(String secretId, String accessKey, String region) {

    /**
     * AccessKey。
     *
     * @return AccessKey
     */
    public String getAccessKey() {
        return accessKey;
    }

    /**
     * 地域。
     *
     * @return 地域
     */
    public String getRegion() {
        return region;
    }

    /**
     * 条目标识。
     *
     * @return 标识
     */
    public String getSecretId() {
        return secretId;
    }
}
