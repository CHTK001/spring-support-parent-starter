package com.chua.starter.inspur.support;

import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Bearer 令牌认证：适用于已经换好的 OIDC / JWT / CAS service token 等。
 *
 * <p>令牌可以是固定值，也可以由外部 {@link Supplier} 动态提供（例如从令牌服务取），
 * 每次请求都会调用一次 Supplier，便于调用方自行做刷新策略。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public class BearerAuthProvider implements InspurAuthProvider {

    /**
     * 令牌来源。
     */
    private final Supplier<String> tokenSupplier;

    /**
     * 固定令牌。
     *
     * @param token 令牌
     */
    public BearerAuthProvider(String token) {
        this(() -> Objects.requireNonNull(token, "token"));
    }

    /**
     * 动态令牌。
     *
     * @param tokenSupplier 令牌提供者（每次请求调用）
     */
    public BearerAuthProvider(Supplier<String> tokenSupplier) {
        this.tokenSupplier = Objects.requireNonNull(tokenSupplier, "tokenSupplier");
    }

    @Override
    public Map<String, String> headers(String method, String uriToSign, String body) {
        String token = tokenSupplier.get();
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("Bearer 令牌为空，请检查令牌源");
        }
        return Map.of("Authorization", "Bearer " + token);
    }
}
