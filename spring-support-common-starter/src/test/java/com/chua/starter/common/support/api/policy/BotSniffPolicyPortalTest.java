package com.chua.starter.common.support.api.policy;

import com.chua.starter.common.support.api.policy.modules.BotSniffPolicyModule;
import com.chua.starter.common.support.api.sniff.BotSniffFilter;
import com.chua.starter.common.support.api.sniff.BotSniffProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 爬虫拦截（bot 挑战）门户测试：入口 = {@link BotSniffPolicyModule} + {@link BotSniffFilter}。
 *
 * <p>断言落在业务结论上：策略中心保存开关/路径后<b>下一次请求</b>即按新配置判定；
 * 两段检验的真实协议（第一段挑战 428 → 第二段一次性随机数加密解答重放 → 签发 ticket）
 * 用真实 {@code BotSniffGuard} 跑通，重放同一解答必须被拒。不 mock 判定逻辑，
 * 只替身 servlet 容器（JDK 动态代理）。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
class BotSniffPolicyPortalTest {

    /**
     * 真实 Chrome UA（不带会被第一段判为机器人身份信号）。
     */
    private static final String CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/131.0.0.0 Safari/537.36";

    private BotSniffProperties properties;

    private BotSniffFilter filter;

    private PolicyCenter center;

    @BeforeEach
    void setUp() {
        properties = new BotSniffProperties();
        properties.setEnabled(true);
        properties.setIncludePaths(List.of("/v2/**"));
        properties.setExcludePaths(List.of("/v2/setting/**"));
        filter = new BotSniffFilter(properties, null);
        center = new PolicyCenter(new MemoryPolicyStore());
        center.register(new BotSniffPolicyModule(filter));
    }

    /**
     * 策略中心保存「开 + 自定义路径」→ 过滤器配置与下一次请求判定同步变化。
     */
    @Test
    void saveEnableAndPathsApplyImmediately() throws Exception {
        PolicyApplyResult result = center.save(BotSniffPolicyModule.NAME, "enable", "true", "bool", "");
        assertTrue(result.applied(), "保存 enable 必须返回已生效，实际 " + result.message());
        assertTrue(filter.config().enabled(), "过滤器必须按策略中心开关打开");

        center.save(BotSniffPolicyModule.NAME, "includePaths", "/v3/**", "list", "");
        assertEquals(List.of("/v3/**"), filter.config().includePaths(),
                "嗅探路径应写回过滤器，实际 " + filter.config().includePaths());

        // /v2/** 已不在嗅探范围：即使缺 UA 也直接放行
        Call call = new Call("GET", "/v2/orders/list", Map.of());
        filter.doFilter(call.request, call.response, call.chain);
        assertTrue(call.chainCalled, "路径已移出嗅探范围，必须放行");
        assertEquals(200, call.status(), "放行时状态码不应被改写，实际 " + call.status());

        // /v3/** 生效：缺 UA 命中第一段身份信号 → 403
        Call blocked = new Call("GET", "/v3/orders/list", Map.of());
        filter.doFilter(blocked.request, blocked.response, blocked.chain);
        assertFalse(blocked.chainCalled, "新路径必须被拦截");
        assertEquals(403, blocked.status(), "缺 UA 应第一段拒绝，实际 " + blocked.status());
    }

    /**
     * 策略中心关掉开关 → 即使系统开关打开也不拦（显式配置优先）。
     */
    @Test
    void saveDisableBypassesAllRequests() throws Exception {
        center.save(BotSniffPolicyModule.NAME, "enable", "false", "bool", "");
        Call call = new Call("GET", "/v2/orders/list", Map.of());
        filter.doFilter(call.request, call.response, call.chain);
        assertTrue(call.chainCalled, "开关关闭后必须放行");
        assertFalse(filter.config().enabled(), "配置回显应为关闭");
    }

    /**
     * 豁免路径不受开关影响；CORS 预检恒放行。
     */
    @Test
    void excludedAndPreflightAlwaysPass() throws Exception {
        center.save(BotSniffPolicyModule.NAME, "enable", "true", "bool", "");
        Call excluded = new Call("GET", "/v2/setting/default", Map.of());
        filter.doFilter(excluded.request, excluded.response, excluded.chain);
        assertTrue(excluded.chainCalled, "豁免路径必须放行（设置水合不能被挑战卡死）");

        Call preflight = new Call("OPTIONS", "/v2/orders/list", Map.of());
        filter.doFilter(preflight.request, preflight.response, preflight.chain);
        assertTrue(preflight.chainCalled, "OPTIONS 预检必须放行");
    }

    /**
     * 两段检验真实协议：挑战 → 一次性随机数加密解答重放 → 签发 ticket；重放同一解答被拒。
     */
    @Test
    void twoStageChallengeSolvedReplayAndTicket() throws Exception {
        center.save(BotSniffPolicyModule.NAME, "enable", "true", "bool", "");

        // 第一段：真实浏览器头但无 ticket → 428 挑战
        Call challenge = new Call("GET", "/v2/orders/list", browserHeaders());
        filter.doFilter(challenge.request, challenge.response, challenge.chain);
        assertFalse(challenge.chainCalled, "无 ticket 时不得直放");
        assertEquals(428, challenge.status(), "第一段必须下发挑战，实际 " + challenge.status()
                + " body=" + challenge.body());
        assertEquals("1", challenge.header("X-Bot-Sniff-Challenge"));
        String nonce = extractNonce(challenge.body());
        assertNotNull(nonce, "挑战体必须内嵌一次性随机数，实际 " + challenge.body());

        // 第二段：用随机数作 AES 密钥加密解答后重放同一请求
        String solved = nonce + "." + encrypt(nonce, probePayload(nonce, "/v2/orders/list"));
        Map<String, String> solvedHeaders = browserHeaders();
        solvedHeaders.put("X-Bot-Sniff-Solved", solved);
        Call accepted = new Call("GET", "/v2/orders/list", solvedHeaders);
        filter.doFilter(accepted.request, accepted.response, accepted.chain);
        assertTrue(accepted.chainCalled, "解答通过后必须放行，实际 status=" + accepted.status()
                + " body=" + accepted.body());
        String ticket = accepted.header("X-Bot-Sniff-Ticket");
        assertNotNull(ticket, "通过后必须签发 ticket（响应头回写）");
        assertFalse(ticket.isBlank(), "ticket 不能为空");

        // 随机数一次性：同一解答重放必须被拒
        Call replay = new Call("GET", "/v2/orders/list", solvedHeaders);
        filter.doFilter(replay.request, replay.response, replay.chain);
        assertFalse(replay.chainCalled, "同一 challenge 解答重放必须被拒");
        assertEquals(403, replay.status(), "重放应 403，实际 " + replay.status());
    }

    /**
     * 键白名单：拼错的键必须被拒且不落盘。
     */
    @Test
    void unknownKeyRejectedByWhitelist() {
        PolicyApplyResult result = center.save(BotSniffPolicyModule.NAME, "enableFlag", "true", "bool", "");
        assertFalse(result.applied(), "不在模块 keys() 里的键必须被拒，实际 " + result.message());
        assertTrue(result.message().contains("不属于模块"), "拒绝原因应指出键归属，实际 " + result.message());
        assertTrue(center.config(BotSniffPolicyModule.NAME).isEmpty(),
                "被拒的键不得落盘，实际 " + center.config(BotSniffPolicyModule.NAME));
    }

    /**
     * 校验：ticket 有效期与密钥强度在保存前被拦下。
     */
    @Test
    void validateRejectsOutOfRangeValues() {
        PolicyValidationResult ttl = center.validate(BotSniffPolicyModule.NAME, "ticketTtlSeconds", "10");
        assertFalse(ttl.valid(), "10 秒过短必须拒绝");

        PolicyValidationResult secret = center.validate(BotSniffPolicyModule.NAME, "secretKey", "short");
        assertFalse(secret.valid(), "短密钥必须拒绝");

        PolicyValidationResult ok = center.validate(BotSniffPolicyModule.NAME, "ticketTtlSeconds", "600");
        assertTrue(ok.valid(), "600 秒应通过，实际 " + ok.message());
    }

    /**
     * 保存有效的 ticket 有效期后过滤器随即可见。
     */
    @Test
    void saveTicketTtlApplies() {
        center.save(BotSniffPolicyModule.NAME, "ticketTtlSeconds", "600", "number", "");
        assertEquals(600L, filter.config().ticketTtlSeconds());
    }

    private static String encrypt(String nonce, String plain) {
        return com.chua.common.support.lang.algorithm.crypto.Codec.build("aes", nonce).encodeHex(plain);
    }

    private static String probePayload(String nonce, String path) {
        Map<String, Object> probe = new LinkedHashMap<>();
        probe.put("webdriver", false);
        probe.put("cdp", false);
        probe.put("plugins", 5);
        probe.put("languages", "zh-CN,zh");
        probe.put("timezone", "Asia/Shanghai");
        probe.put("platform", "Win32");
        probe.put("hardwareConcurrency", 8);
        probe.put("devicePixelRatio", 1);
        probe.put("screenWidth", 1920);
        probe.put("screenHeight", 1080);
        probe.put("hasChromeRuntime", true);
        probe.put("webGlVendor", "Google Inc. (Intel)");
        probe.put("webGlRenderer", "ANGLE (Intel, Intel(R) UHD Graphics, OpenGL 4.1)");
        probe.put("canvasHash", "9f2c1e7b");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("n", nonce);
        payload.put("p", path);
        payload.put("d", probe);
        return com.chua.common.support.lang.json.Json.toJson(payload);
    }

    private static String extractNonce(String body) {
        if (body == null) {
            return null;
        }
        int start = body.indexOf("var n=\"");
        if (start < 0) {
            return null;
        }
        start += "var n=\"".length();
        int end = body.indexOf('"', start);
        return end > start ? body.substring(start, end) : null;
    }

    private static Map<String, String> browserHeaders() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("User-Agent", CHROME_UA);
        headers.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,*/*;q=0.8");
        headers.put("Accept-Language", "zh-CN,zh;q=0.9");
        headers.put("Accept-Encoding", "gzip, deflate, br");
        headers.put("sec-ch-ua", "\"Chromium\";v=\"131\", \"Not_A Brand\";v=\"24\"");
        headers.put("sec-ch-ua-mobile", "?0");
        headers.put("sec-ch-ua-platform", "\"Windows\"");
        headers.put("sec-fetch-dest", "empty");
        headers.put("sec-fetch-mode", "cors");
        headers.put("sec-fetch-site", "same-origin");
        return headers;
    }

    /**
     * 一次请求/响应/过滤链替身（只替 servlet 容器，不替产品逻辑）。
     */
    private static final class Call {

        private final HttpServletRequest request;
        private final HttpServletResponse response;
        private final FilterChain chain;
        private final StringWriter body = new StringWriter();
        private final Map<String, String> headers = new LinkedHashMap<>();
        private int status = 200;
        private boolean chainCalled;

        private Call(String method, String uri, Map<String, String> requestHeaders) {
            this.request = (HttpServletRequest) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[]{HttpServletRequest.class},
                    (proxy, m, args) -> switch (m.getName()) {
                        case "getRequestURI" -> uri;
                        case "getContextPath" -> "";
                        case "getMethod" -> method;
                        case "getHeader" -> requestHeaders.get((String) args[0]);
                        case "getHeaders" -> Collections.enumeration(
                                requestHeaders.containsKey((String) args[0])
                                        ? List.of(requestHeaders.get((String) args[0])) : List.of());
                        case "getHeaderNames" -> Collections.enumeration(requestHeaders.keySet());
                        case "getRemoteAddr" -> "127.0.0.1";
                        case "toString" -> "BotSniffProbeRequest[" + method + " " + uri + "]";
                        default -> defaultValue(m.getReturnType());
                    });
            this.response = (HttpServletResponse) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[]{HttpServletResponse.class},
                    (proxy, m, args) -> {
                        switch (m.getName()) {
                            case "setStatus" -> {
                                status = (Integer) args[0];
                                return null;
                            }
                            case "getStatus" -> {
                                return status;
                            }
                            case "setHeader" -> {
                                headers.put((String) args[0], String.valueOf(args[1]));
                                return null;
                            }
                            case "addHeader" -> {
                                headers.putIfAbsent((String) args[0], String.valueOf(args[1]));
                                return null;
                            }
                            case "getHeader" -> {
                                return headers.get((String) args[0]);
                            }
                            case "getWriter" -> {
                                return new PrintWriter(body, true);
                            }
                            case "flushBuffer" -> {
                                return null;
                            }
                            default -> {
                                return defaultValue(m.getReturnType());
                            }
                        }
                    });
            this.chain = (req, res) -> chainCalled = true;
        }

        private int status() {
            return status;
        }

        private String header(String name) {
            return headers.get(name);
        }

        private String body() {
            return body.toString();
        }

        private static Object defaultValue(Class<?> type) {
            if (type == boolean.class) {
                return false;
            }
            if (type == int.class) {
                return 0;
            }
            if (type == long.class) {
                return 0L;
            }
            return null;
        }
    }
}
