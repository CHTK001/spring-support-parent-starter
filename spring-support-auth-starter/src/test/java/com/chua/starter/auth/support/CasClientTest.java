package com.chua.starter.auth.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CAS 门户测试：入口 = {@link CasClient}。
 *
 * <p>覆盖登录/登出地址、CAS 3.0 XML 成功解析、失败码识别（不发起真实网络请求）。</p>
 */
class CasClientTest {

    private static final String SUCCESS_XML = """
            <cas:serviceResponse xmlns:cas="http://www.yale.edu/tp/cas">
              <cas:authenticationSuccess>
                <cas:user>alice</cas:user>
                <cas:attributes>
                  <cas:email>alice@example.com</cas:email>
                  <cas:displayName>Alice</cas:displayName>
                </cas:attributes>
              </cas:authenticationSuccess>
            </cas:serviceResponse>
            """;

    private static final String FAILURE_XML = """
            <cas:serviceResponse xmlns:cas="http://www.yale.edu/tp/cas">
              <cas:authenticationFailure code="INVALID_TICKET">Ticket ST-1 not recognized</cas:authenticationFailure>
            </cas:serviceResponse>
            """;

    /**
     * 登录/登出地址：service 必须 URL 编码。
     */
    @Test
    void loginAndLogoutUrls() {
        CasClient client = new CasClient("https://cas.example.com/cas/");
        assertEquals("https://cas.example.com/cas/login?service=https%3A%2F%2Fapp%2Fcb",
                client.loginUrl("https://app/cb"));
        assertEquals("https://cas.example.com/cas/logout", client.logoutUrl(null));
        assertEquals("https://cas.example.com/cas/login", client.loginUrl(""));
    }

    /**
     * CAS 3.0 成功响应：用户与属性都要解析出来。
     */
    @Test
    void parsesSuccessXml() {
        CasClient.CasTicket ticket = CasClient.parseAny(SUCCESS_XML);
        assertEquals("alice", ticket.user());
        assertEquals("alice@example.com", ticket.attributes().get("email"));
        assertEquals("Alice", ticket.attributes().get("displayName"));
        assertNull(ticket.proxyGrantingTicket());
    }

    /**
     * 失败响应必须抛带 code 的业务异常，不能返回空用户。
     */
    @Test
    void failureXmlRaisesBusinessError() {
        AuthException error = assertThrows(AuthException.class, () -> CasClient.parseAny(FAILURE_XML));
        assertEquals("TICKET_INVALID", error.getCode());
        assertTrue(error.getMessage().contains("INVALID_TICKET"));
    }

    /**
     * CAS 3 JSON 形态也要支持（部分代理网关只回 JSON）。
     */
    @Test
    void parsesJsonForm() {
        String json = "{\"serviceResponse\":{\"authenticationSuccess\":{\"user\":\"bob\","
                + "\"attributes\":{\"dept\":\"ops\"}}}}";
        CasClient.CasTicket ticket = CasClient.parseAny(json);
        assertEquals("bob", ticket.user());
        assertEquals("ops", ticket.attributes().get("dept"));
    }

    /**
     * 空 ticket / service 直接拒绝，不发请求。
     */
    @Test
    void rejectsMissingTicketOrService() {
        CasClient client = new CasClient("https://cas");
        assertEquals("TICKET_MISSING",
                assertThrows(AuthException.class, () -> client.validate("", "https://app/cb")).getCode());
        assertEquals("SERVICE_MISSING",
                assertThrows(AuthException.class, () -> client.validate("ST-1", " ")).getCode());
    }
}
