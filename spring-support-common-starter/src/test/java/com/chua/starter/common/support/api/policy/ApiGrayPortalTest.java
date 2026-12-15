package com.chua.starter.common.support.api.policy;

import com.chua.starter.common.support.api.annotations.ApiGray;
import com.chua.starter.common.support.api.gray.ApiGrayEvaluator;
import com.chua.starter.common.support.api.interceptor.ApiControlInterceptor;
import com.chua.starter.common.support.api.properties.ApiProperties;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.web.method.HandlerMethod;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 灰度门户测试：入口 = {@link ApiGrayEvaluator}（纯判定）与
 * {@link ApiControlInterceptor} 的灰度路径（命中头 / 强制拒绝）。
 *
 * <p>只经门户公开 API 断言业务结论：用户/角色/IP/头白名单命中、
 * SpEL 规则命中与表达式异常 fail-closed、百分比稳定哈希、拦截器命中写头、
 * 强制灰度未命中拒绝。不 mock 产品逻辑：请求对象用 JDK 动态代理
 * （仅替身 servlet 容器，与 {@link PolicyCenterPortalTest} 同口径）。</p>
 */
class ApiGrayPortalTest {

    /** 假灰度控制器：方法上的注解即灰度契约。 */
    static class GrayController {
        @ApiGray(value = "gray-a", users = {"admin", "tester"}, roles = {"vip"},
                ips = {"192.168.1.*"}, headers = {"X-Gray=on"}, percentage = 100)
        public String alwaysGray() {
            return "a";
        }

        @ApiGray(value = "gray-b", rule = "#userId % 10 == 0")
        public String ruleGray() {
            return "b";
        }

        @ApiGray(value = "gray-c", percentage = 50)
        public String halfGray() {
            return "c";
        }

        @ApiGray(value = "gray-d", forceGray = true, notInGrayStatus = 403,
                notInGrayMessage = "灰度未开放")
        public String forcedGray() {
            return "d";
        }
    }

    private final ApiGrayEvaluator evaluator = new ApiGrayEvaluator();

    /**
     * 用户白名单命中（含大小写不敏感）。
     */
    @Test
    void userWhitelistHits() throws Exception {
        ApiGray annotation = annotationOf("alwaysGray");
        HttpServletRequest request = request("192.168.9.9", Map.of(), Map.of());
        assertTrue(evaluator.evaluate(annotation, request, 1L, "ADMIN", null),
                "用户名白名单（忽略大小写）必须命中");
        assertTrue(evaluator.evaluate(annotation, request, 1L, "tester", null),
                "第二个白名单用户必须命中");
    }

    /**
     * 角色白名单命中。
     */
    @Test
    void roleWhitelistHits() throws Exception {
        ApiGray annotation = annotationOf("alwaysGray");
        HttpServletRequest request = request("192.168.9.9", Map.of(), Map.of());
        assertTrue(evaluator.evaluate(annotation, request, 1L, "someone", Set.of("VIP")),
                "角色白名单（忽略大小写）必须命中");
    }

    /**
     * IP 通配白名单命中（192.168.1.*）。
     */
    @Test
    void ipWhitelistHits() throws Exception {
        ApiGray annotation = annotationOf("alwaysGray");
        HttpServletRequest request = request("192.168.1.55", Map.of(), Map.of());
        assertTrue(evaluator.evaluate(annotation, request, 1L, "someone", null),
                "IP 通配白名单必须命中");
    }

    /**
     * 请求头匹配命中（Header=值）。
     */
    @Test
    void headerHits() throws Exception {
        ApiGray annotation = annotationOf("alwaysGray");
        HttpServletRequest request = request("192.168.9.9", Map.of("X-Gray", "on"), Map.of());
        assertTrue(evaluator.evaluate(annotation, request, 1L, "someone", null),
                "请求头等值匹配必须命中");
    }

    /**
     * 四类白名单都不沾时，百分比 100 兜底命中（alwaysGray 声明 percentage=100）。
     */
    @Test
    void percentageHundredAlwaysHits() throws Exception {
        ApiGray annotation = annotationOf("alwaysGray");
        HttpServletRequest request = request("192.168.9.9", Map.of(), Map.of());
        assertTrue(evaluator.evaluate(annotation, request, 2L, "nobody", null),
                "percentage=100 必须全量命中");
    }

    /**
     * SpEL 规则：#userId % 10 == 0 命中尾号 0，不命中其它尾号。
     */
    @Test
    void spelRuleHitsByUserIdTail() throws Exception {
        ApiGray annotation = annotationOf("ruleGray");
        HttpServletRequest request = request("192.168.9.9", Map.of(), Map.of());
        assertTrue(evaluator.evaluate(annotation, request, 20L, "u20", null),
                "尾号 0 必须命中规则灰度");
        assertFalse(evaluator.evaluate(annotation, request, 21L, "u21", null),
                "尾号非 0 不得命中规则灰度");
    }

    /**
     * SpEL 表达式写错时 fail-closed（不命中、不抛错拖垮请求）。
     */
    @Test
    void spelBadExpressionFailsClosed() throws Exception {
        ApiGray bad = proxyAnnotation("gray-bad", "#userId % ==", 0, new String[0],
                new String[0], new String[0], new String[0]);
        HttpServletRequest request = request("192.168.9.9", Map.of(), Map.of());
        assertFalse(evaluator.evaluate(bad, request, 20L, "u20", null),
                "表达式错误必须 fail-closed 返回 false");
    }

    /**
     * 百分比稳定哈希：同一用户多次评估结果一致（不漂移）。
     */
    @Test
    void percentageStableAcrossCalls() throws Exception {
        ApiGray annotation = annotationOf("halfGray");
        HttpServletRequest request = request("192.168.9.9", Map.of(), Map.of());
        boolean first = evaluator.evaluate(annotation, request, 42L, "stable", null);
        for (int i = 0; i < 5; i++) {
            assertEquals(first, evaluator.evaluate(annotation, request, 42L, "stable", null),
                    "同用户百分比灰度结果必须稳定");
        }
    }

    /**
     * 拦截器灰度路径：命中写 X-Gray-Hit 头并放行。
     */
    @Test
    void interceptorWritesGrayHeaderOnHit() throws Exception {
        ApiControlInterceptor interceptor = interceptor();
        HandlerMethod handler = handlerMethod("alwaysGray");
        CapturedResponse response = new CapturedResponse();
        boolean pass = interceptor.preHandle(
                request("192.168.9.9", Map.of("X-Gray", "on"), Map.of()),
                response.proxy(), handler);
        assertTrue(pass, "命中灰度必须放行");
        assertEquals("true", response.headers.get("X-Gray-Hit"),
                "命中必须写灰度响应头，实际 " + response.headers);
    }

    /**
     * 拦截器强制灰度：未命中拒绝（403 + 业务文案），不放行原方法。
     */
    @Test
    void interceptorForcedRejectsWhenMiss() throws Exception {
        ApiControlInterceptor interceptor = interceptor();
        HandlerMethod handler = handlerMethod("forcedGray");
        CapturedResponse response = new CapturedResponse();
        boolean pass = interceptor.preHandle(
                request("192.168.9.9", Map.of(), Map.of()), response.proxy(), handler);
        assertFalse(pass, "强制灰度未命中必须拒绝");
        assertEquals(403, response.status, "拒绝状态必须是注解声明的 403");
        response.flushBody();
        assertTrue(response.body.contains("灰度未开放"),
                "拒绝体必须带注解文案，实际 " + response.body);
    }

    private ApiControlInterceptor interceptor() {
        ApiProperties properties = new ApiProperties();
        // ApiProperties 的 GrayConfig 默认 enable=true、headerName=X-Gray-Hit
        org.springframework.beans.factory.ObjectProvider<com.chua.starter.common.support.api.feature.ApiSwitchOverrideProvider> overrideProvider =
                new EmptyObjectProvider<>();
        org.springframework.beans.factory.ObjectProvider<com.chua.starter.common.support.oauth.AuthService> authProvider =
                new EmptyObjectProvider<>();
        return new ApiControlInterceptor(properties, new StandardEnvironment(), null,
                overrideProvider, authProvider);
    }

    /** 空 ObjectProvider（容器替身：本门户只测灰度判定，不测覆盖/鉴权装配）。 */
    private static final class EmptyObjectProvider<T> implements org.springframework.beans.factory.ObjectProvider<T> {
        @Override
        public T getObject() {
            return null;
        }

        @Override
        public T getObject(Object... args) throws org.springframework.beans.BeansException {
            return null;
        }

        @Override
        public T getIfAvailable() {
            return null;
        }

        @Override
        public T getIfUnique() {
            return null;
        }

        @Override
        public java.util.stream.Stream<T> orderedStream() {
            return java.util.stream.Stream.empty();
        }
    }

    private static ApiGray annotationOf(String methodName) throws Exception {
        return GrayController.class.getMethod(methodName).getAnnotation(ApiGray.class);
    }

    private static HandlerMethod handlerMethod(String methodName) throws Exception {
        Object bean = new GrayController();
        return new HandlerMethod(bean, GrayController.class.getMethod(methodName));
    }

    /** 动态代理造一个可控的 ApiGray 注解（只替身注解值，不替身判定逻辑）。 */
    private static ApiGray proxyAnnotation(String value, String rule, int percentage,
                                           String[] users, String[] ips, String[] roles, String[] headers) {
        Map<String, Object> attrs = new java.util.LinkedHashMap<>();
        attrs.put("value", value);
        attrs.put("description", "");
        attrs.put("percentage", percentage);
        attrs.put("rule", rule);
        attrs.put("users", users);
        attrs.put("ips", ips);
        attrs.put("roles", roles);
        attrs.put("headers", headers);
        attrs.put("fallback", "");
        attrs.put("notInGrayMessage", "您暂未被邀请体验此功能");
        attrs.put("notInGrayStatus", 200);
        attrs.put("forceGray", false);
        attrs.put("group", "default");
        return (ApiGray) Proxy.newProxyInstance(ApiGrayPortalTest.class.getClassLoader(),
                new Class<?>[]{ApiGray.class},
                (proxy, method, args) -> {
                    if ("annotationType".equals(method.getName())) {
                        return ApiGray.class;
                    }
                    Object v = attrs.getOrDefault(method.getName(), null);
                    if (v == null && method.getReturnType() == boolean.class) {
                        return false;
                    }
                    if (v == null && method.getReturnType() == int.class) {
                        return 0;
                    }
                    return v;
                });
    }

    /** 构造只含 remoteAddr / header / param / cookie 的模拟请求。 */
    private static HttpServletRequest request(String remoteAddr,
                                              Map<String, String> headers,
                                              Map<String, String> params) {
        Map<String, String> safeHeaders = headers == null ? Map.of() : headers;
        Map<String, String> safeParams = params == null ? Map.of() : params;
        return (HttpServletRequest) Proxy.newProxyInstance(
                ApiGrayPortalTest.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getRemoteAddr" -> remoteAddr;
                    case "getHeader" -> safeHeaders.get(String.valueOf(args[0]));
                    case "getHeaders" -> enumerationOf(safeHeaders.get(String.valueOf(args[0])));
                    case "getHeaderNames" -> enumerationOf(String.join(",", safeHeaders.keySet()));
                    case "getParameter" -> safeParams.get(String.valueOf(args[0]));
                    case "getParameterNames" -> enumerationOf(String.join(",", safeParams.keySet()));
                    case "getCookies" -> new Cookie[0];
                    case "getSession" -> null;
                    case "getAttribute" -> null;
                    case "getRequestURI" -> "/gray-test";
                    case "getMethod" -> "GET";
                    case "getQueryString" -> null;
                    case "toString" -> "ApiGrayTestRequest[" + remoteAddr + "]";
                    default -> defaultValue(method.getReturnType());
                });
    }

    private static Enumeration<String> enumerationOf(String single) {
        List<String> values = new ArrayList<>();
        if (single != null && !single.isBlank()) {
            for (String part : single.split(",")) {
                if (!part.isBlank()) {
                    values.add(part.trim());
                }
            }
        }
        return java.util.Collections.enumeration(values);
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
        if (Collection.class.isAssignableFrom(type)) {
            return List.of();
        }
        return null;
    }

    /** 捕获响应头 / 状态 / body 的模拟响应（只录不仿造）。 */
    private static final class CapturedResponse {
        final Map<String, String> headers = new java.util.LinkedHashMap<>();
        int status = 200;
        String body = "";
        private java.io.PrintWriter capturedWriter;

        void flushBody() {
            if (capturedWriter != null) {
                capturedWriter.flush();
            }
        }

        HttpServletResponse proxy() {
            return (HttpServletResponse) Proxy.newProxyInstance(
                    ApiGrayPortalTest.class.getClassLoader(),
                    new Class<?>[]{HttpServletResponse.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "setHeader" -> {
                            headers.put(String.valueOf(args[0]), String.valueOf(args[1]));
                            yield null;
                        }
                        case "addHeader" -> {
                            headers.put(String.valueOf(args[0]), String.valueOf(args[1]));
                            yield null;
                        }
                        case "setStatus" -> {
                            status = (Integer) args[0];
                            yield null;
                        }
                        case "getStatus" -> status;
                        case "getWriter" -> writer();
                        case "getOutputStream" -> outputStream();
                        case "getHeader" -> headers.get(String.valueOf(args[0]));
                        case "containsHeader" -> headers.containsKey(String.valueOf(args[0]));
                        case "isCommitted" -> false;
                        case "toString" -> "ApiGrayTestResponse";
                        default -> defaultValue(method.getReturnType());
                    });
        }

        private java.io.PrintWriter writer() {
            java.io.StringWriter sink = new java.io.StringWriter();
            java.io.PrintWriter writer = new java.io.PrintWriter(sink) {
                @Override
                public void flush() {
                    super.flush();
                    body = sink.toString();
                }
            };
            capturedWriter = writer;
            return writer;
        }

        private jakarta.servlet.ServletOutputStream outputStream() {
            return new jakarta.servlet.ServletOutputStream() {
                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setWriteListener(jakarta.servlet.WriteListener writeListener) {
                }

                @Override
                public void write(int b) {
                    body += (char) b;
                }

                @Override
                public void write(byte[] b, int off, int len) {
                    body += new String(b, off, len, java.nio.charset.StandardCharsets.UTF_8);
                }
            };
        }
    }
}
