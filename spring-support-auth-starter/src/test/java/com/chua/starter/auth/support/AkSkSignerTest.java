package com.chua.starter.auth.support;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AK/SK 签名门户测试：入口 = {@link AkSkSigner} 与 {@link AkSkAuthProvider}。
 *
 * <p>核心用例复算浪潮云官方 POST 测试向量，并钉住 Query 升序、空 body 的 MD5 与五件套请求头。</p>
 */
class AkSkSignerTest {

    /**
     * 官方文档 POST 向量：签名必须逐字符一致。
     */
    @Test
    void officialPostVectorMatchesDocumentedSignature() {
        String sk = "NmNmNzhmNGItNzczMi00ODJhLTkwNmEtYWExMWQ4NmI0NjA0";
        String body = "[{\"action\":\"CreateEip\", \"context\":{}, \"region\":\"cn-north-3\", "
                + "\"resourceType\":\"instance\", \"resourceAccountId\":\"\", \"instanceId\": null, "
                + "\"resourceCreator\":\"\", \"service\":\"eip\" }]";
        assertEquals("09ad60b0ed0e428af0fd3dd937ef5f49", AkSkSigner.md5Hex(body));
        assertEquals("YzdhMWI4NjBmNzRlNjI1NjAzOGE3Yzg4NTM0MzYxMTM=",
                AkSkSigner.signature(sk, "POST", "/auth/v1/has-permissions", null, body,
                        AkSkSigner.ALGORITHM_MD5, "1573722631879", "da3df059255345b5b07e23601109f5e7"));
    }

    /**
     * 官方 GET 向量：参数按名称升序、中文原样。
     */
    @Test
    void officialGetVectorSortsQueryByName() {
        Map<String, Object> query = new java.util.LinkedHashMap<>();
        query.put("name", "policy1");
        query.put("description", "策略1");
        assertEquals("/auth/v1/policies/testPolicyId?description=策略1&name=policy1",
                AkSkSigner.canonicalUri("/auth/v1/policies/testPolicyId", query));
        assertEquals("/auth/v1/has-permissions", AkSkSigner.canonicalUri("/auth/v1/has-permissions", null));
        assertEquals("/auth/v1/has-permissions", AkSkSigner.canonicalUri("/auth/v1/has-permissions", Map.of()));
    }

    /**
     * 空 body 按空串取 MD5；算法名归一。
     */
    @Test
    void emptyBodyAndAlgorithmNormalization() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", AkSkSigner.md5Hex(""));
        assertEquals("MD5", AkSkSigner.normalizeAlgorithm(null));
        assertEquals("SHA1", AkSkSigner.normalizeAlgorithm("sha-1"));
        assertEquals("SHA256", AkSkSigner.normalizeAlgorithm("SHA256"));
        assertEquals("MD5", AkSkSigner.normalizeAlgorithm("unknown"));
    }

    /**
     * Provider 必须产出恰好五个签名头，且时间戳/随机串格式正确。
     */
    @Test
    void providerEmitsAllSignatureHeaders() throws Exception {
        RequestAuthProvider provider = new AkSkAuthProvider("ak-1", "sk-1", AkSkSigner.ALGORITHM_SHA256);
        Map<String, String> headers = provider.headers("GET", "/auth/v1/policies?description=d&name=n", null);
        assertEquals(5, headers.size());
        assertEquals("ak-1", headers.get(AkSkSigner.HEADER_SECRET_ID));
        assertEquals("SHA256", headers.get(AkSkSigner.HEADER_ALGORITHM));
        assertTrue(headers.get(AkSkSigner.HEADER_TIME).matches("\\d{13}"));
        assertTrue(headers.get(AkSkSigner.HEADER_RANDOM).matches("[0-9a-f]{32}"));
        assertTrue(headers.get(AkSkSigner.HEADER_SIGN).length() > 20);
    }

    /**
     * 空 AK/SK 不允许构造。
     */
    @Test
    void rejectsNullCredentials() {
        assertThrows(NullPointerException.class, () -> new AkSkAuthProvider(null, "sk"));
        assertThrows(NullPointerException.class, () -> new AkSkAuthProvider("ak", null));
    }
}
