package com.chua.starter.auth.support;

import java.util.List;
import java.util.Map;

/**
 * 校验通过的令牌身份（JWT / OIDC id_token）。
 *
 * @param subject    sub
 * @param issuer     iss（无则 null）
 * @param audience   aud（规整为列表）
 * @param expiresAt  exp（秒级时间戳，无则 0）
 * @param notBefore  nbf（秒级时间戳，无则 0）
 * @param claims     全部声明
 * @author CH
 * @since 4.0.0.61
 */
public record VerifiedPrincipal(String subject, String issuer, List<String> audience, long expiresAt,
                                long notBefore, Map<String, Object> claims) {

    /**
     * 紧凑构造器：集合与声明做防御性拷贝。
     */
    public VerifiedPrincipal {
        audience = audience == null ? List.of() : List.copyOf(audience);
        claims = claims == null ? Map.of() : Map.copyOf(claims);
    }
}
