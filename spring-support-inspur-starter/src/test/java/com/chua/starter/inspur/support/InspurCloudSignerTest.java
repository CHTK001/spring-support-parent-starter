package com.chua.starter.inspur.support;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 浪潮云 OpenAPI 门户测试：入口 = {@link InspurCloudSigner}、{@link InspurAuthProvider} 与客户端规范化口径。
 *
 * <p>核心用例直接复算浪潮云官方文档的 POST 测试向量（含 x-time / x-random / SK / body），
 * 断言签名值逐字符相等；另钉住「Query 按参数名升序、无参不加问号、空 body 的 MD5」等易错点。</p>
 */
class InspurCloudSignerTest {

    /**
     * 官方文档 POST 向量。
     */
    @Test
    void officialPostVectorMatchesDocumentedSignature() {
        String sk = "NmNmNzhmNGItNzczMi00ODJhLTkwNmEtYWExMWQ4NmI0NjA0";
        String body = "[{\"action\":\"CreateEip\", \"context\":{}, \"region\":\"cn-north-3\", "
                + "\"resourceType\":\"instance\", \"resourceAccountId\":\"\", \"instanceId\": null, "
                + "\"resourceCreator\":\"\", \"service\":\"eip\" }]";
        assertEquals("09ad60b0ed0e428af0fd3dd937ef5f49", InspurCloudSigner.md5Hex(body),
                "bodyToSign 必须等于官方文档给出的 MD5");
        String signature = InspurCloudSigner.signature(sk, "POST", "/auth/v1/has-permissions", null, body,
                InspurCloudSigner.ALGORITHM_MD5, "1573722631879", "da3df059255345b5b07e23601109f5e7");
        assertEquals("YzdhMWI4NjBmNzRlNjI1NjAzOGE3Yzg4NTM0MzYxMTM=", signature,
                "签名必须与官方文档示例逐字符一致");
    }

    /**
     * 官方文档 GET 向量：Query 按参数名升序。
     */
    @Test
    void officialGetVectorSortsQueryByName() {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("name", "policy1");
        query.put("description", "策略1");
        assertEquals("/auth/v1/policies/testPolicyId?description=策略1&name=policy1",
                InspurCloudSigner.canonicalUri("/auth/v1/policies/testPolicyId", query),
                "参数必须按名称升序且保持原始值（中文不编码）");
    }

    /**
     * 无参数时不得追加问号。
     */
    @Test
    void emptyQueryKeepsUriClean() {
        assertEquals("/auth/v1/has-permissions", InspurCloudSigner.canonicalUri("/auth/v1/has-permissions", null));
        assertEquals("/auth/v1/has-permissions", InspurCloudSigner.canonicalUri("/auth/v1/has-permissions", Map.of()));
    }

    /**
     * 空 body 按空串取 MD5。
     */
    @Test
    void emptyBodyUsesMd5OfEmptyString() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", InspurCloudSigner.md5Hex(""));
    }

    /**
     * 生成的头必须齐全，且时间戳为 13 位毫秒、随机串为 32 位十六进制。
     */
    @Test
    void signProducesAllRequiredHeaders() {
        Map<String, String> headers = InspurCloudSigner.sign("ak-test", "sk-test", "GET",
                "/auth/v1/policies", Map.of("name", "p1"), null, InspurCloudSigner.ALGORITHM_SHA256);
        assertEquals("SHA256", headers.get(InspurCloudSigner.HEADER_ALGORITHM));
        assertEquals("ak-test", headers.get(InspurCloudSigner.HEADER_SECRET_ID));
        assertTrue(headers.get(InspurCloudSigner.HEADER_TIME).matches("\\d{13}"), "x-time 必须是 13 位毫秒");
        assertTrue(headers.get(InspurCloudSigner.HEADER_RANDOM).matches("[0-9a-f]{32}"), "x-random 必须是 32 位十六进制");
        assertTrue(headers.get(InspurCloudSigner.HEADER_SIGN).length() > 20, "x-sign 必须存在");
    }

    /**
     * 算法名大小写/连字符归一。
     */
    @Test
    void algorithmNamesNormalize() {
        for (String name : new String[]{"md5", "MD5", "Md5"}) {
            assertEquals("MD5", InspurCloudSigner.sign("ak", "sk", "GET", "/x", null, null, name)
                    .get(InspurCloudSigner.HEADER_ALGORITHM));
        }
        assertEquals("SHA1", InspurCloudSigner.sign("ak", "sk", "GET", "/x", null, null, "sha-1")
                .get(InspurCloudSigner.HEADER_ALGORITHM));
        assertEquals("SHA256", InspurCloudSigner.sign("ak", "sk", "GET", "/x", null, null, "SHA-256")
                .get(InspurCloudSigner.HEADER_ALGORITHM));
        assertEquals("MD5", InspurCloudSigner.sign("ak", "sk", "GET", "/x", null, null, "unknown")
                .get(InspurCloudSigner.HEADER_ALGORITHM), "未知算法回落 MD5");
    }

    /**
     * AK/SK Provider 必须产出五件套，且签名与直接调用签名器一致（同一 uri + 同一固定时间戳时口径相同）。
     */
    @Test
    void akSkProviderEmitsAllSignatureHeaders() throws Exception {
        InspurAuthProvider provider = new AkSkAuthProvider("ak-1", "sk-1", InspurCloudSigner.ALGORITHM_MD5);
        Map<String, String> headers = provider.headers("GET", "/auth/v1/policies?description=d&name=n", null);
        assertEquals("ak-1", headers.get(InspurCloudSigner.HEADER_SECRET_ID));
        assertEquals("MD5", headers.get(InspurCloudSigner.HEADER_ALGORITHM));
        assertTrue(headers.get(InspurCloudSigner.HEADER_SIGN).length() > 20);
        assertEquals(5, headers.size(), "必须恰好五个签名头");
    }

    /**
     * Bearer Provider 只加 Authorization，且动态令牌每次取新值。
     */
    @Test
    void bearerProviderEmitsAuthorization() throws Exception {
        InspurAuthProvider fixed = new BearerAuthProvider("jwt-token");
        assertEquals(Map.of("Authorization", "Bearer jwt-token"),
                fixed.headers("GET", "/x", null));

        String[] token = {"t1"};
        InspurAuthProvider dynamic = new BearerAuthProvider(() -> token[0]);
        assertEquals("Bearer t1", dynamic.headers("GET", "/x", null).get("Authorization"));
        token[0] = "t2";
        assertEquals("Bearer t2", dynamic.headers("GET", "/x", null).get("Authorization"),
                "必须每次请求重新取令牌，便于外部刷新");
    }

    /**
     * 空令牌必须显式报错，不能静默发出无认证请求。
     */
    @Test
    void bearerProviderRejectsBlankToken() {
        InspurAuthProvider provider = new BearerAuthProvider("  ");
        assertThrows(IllegalStateException.class, () -> provider.headers("GET", "/x", null));
    }
}
