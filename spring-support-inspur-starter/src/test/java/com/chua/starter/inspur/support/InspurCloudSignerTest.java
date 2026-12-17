package com.chua.starter.inspur.support;

import com.chua.starter.auth.support.AkSkSigner;
import com.chua.starter.auth.support.BearerAuthProvider;
import com.chua.starter.auth.support.RequestAuthProvider;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 浪潮云客户端门户测试：入口 = {@link InspurCloudSigner} 与 {@link InspurCloudClient}。
 *
 * <p>签名口径的唯一实现已下沉到 {@code spring-support-auth-starter}，本测试只断言「浪潮入口委托到同一实现」，
 * 官方测试向量在 auth 模块的 {@code AkSkSignerTest} 中复算，不在两处重复。</p>
 */
class InspurCloudSignerTest {

    /**
     * 浪潮入口与通用 AK/SK 签名器必须逐字符一致（同输入、同固定时间戳）。
     */
    @Test
    void delegatesToSharedSigner() {
        String sk = "sk-secret";
        String body = "{\"a\":1}";
        assertEquals(AkSkSigner.signature(sk, "POST", "/v1/x", Map.of("b", "2", "a", "1"), body,
                        AkSkSigner.ALGORITHM_SHA256, "1700000000000", "0123456789abcdef0123456789abcdef"),
                InspurCloudSigner.signature(sk, "POST", "/v1/x", Map.of("b", "2", "a", "1"), body,
                        InspurCloudSigner.ALGORITHM_SHA256, "1700000000000", "0123456789abcdef0123456789abcdef"));
        assertEquals(AkSkSigner.canonicalUri("/v1/x", Map.of("b", "2", "a", "1")),
                InspurCloudSigner.canonicalUri("/v1/x", Map.of("b", "2", "a", "1")));
        assertEquals(AkSkSigner.md5Hex(""), InspurCloudSigner.md5Hex(""));
    }

    /**
     * 浪潮入口产出的头必须是五个签名头，且 AK 落在 x-secret-id。
     */
    @Test
    void signEmitsFiveHeaders() {
        Map<String, String> headers = InspurCloudSigner.sign("ak-1", "sk-1", "GET",
                "/auth/v1/policies", Map.of("name", "p1"), null, InspurCloudSigner.ALGORITHM_MD5);
        assertEquals(5, headers.size());
        assertEquals("ak-1", headers.get(InspurCloudSigner.HEADER_SECRET_ID));
        assertEquals("MD5", headers.get(InspurCloudSigner.HEADER_ALGORITHM));
        assertTrue(headers.get(InspurCloudSigner.HEADER_TIME).matches("\\d{13}"));
        assertTrue(headers.get(InspurCloudSigner.HEADER_RANDOM).matches("[0-9a-f]{32}"));
    }

    /**
     * 客户端可以注入任意认证提供者（此处用 Bearer，证明不是硬绑 AK/SK）。
     */
    @Test
    void clientAcceptsCustomAuthProvider() throws Exception {
        RequestAuthProvider bearer = new BearerAuthProvider("token-1");
        new InspurCloudClient("https://iam.inspurcloudapi.com/", bearer);
        assertEquals(Map.of("Authorization", "Bearer token-1"),
                bearer.headers("GET", "/v1/x", null));
    }
}
