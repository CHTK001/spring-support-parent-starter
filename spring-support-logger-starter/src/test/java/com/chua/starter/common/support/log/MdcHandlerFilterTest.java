package com.chua.starter.common.support.log;

import com.chua.common.support.trace.TraceFlow;
import com.chua.starter.logger.constant.MdcConstant;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 请求边界链路开立的口碑测试：{@link MdcHandlerFilter} 必须把「链路标识」交给追踪门户唯一决定。
 *
 * <p>用动态代理充当 servlet 容器（只实现被测过滤器真正调用的方法），不 mock 产品逻辑。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
class MdcHandlerFilterTest {

    private final Map<String, String> requestHeaders = new HashMap<>();

    private final Map<String, String> responseHeaders = new HashMap<>();

    @AfterEach
    void cleanup() {
        TraceFlow.detach();
        MDC.clear();
        requestHeaders.clear();
        responseHeaders.clear();
    }

    @Test
    void adoptsUpstreamTraceIdAndPropagatesIt() throws Exception {
        requestHeaders.put(MdcConstant.X_TRACE_ID, "upstream-trace-123");
        AtomicReference<String> traceIdInChain = new AtomicReference<>();
        AtomicReference<String> spanIdInChain = new AtomicReference<>();

        runFilter(() -> {
            traceIdInChain.set(MDC.get(MdcConstant.TRACE_ID));
            spanIdInChain.set(MDC.get("spanId"));
        });

        assertEquals("upstream-trace-123", traceIdInChain.get(), "上游 x-trace-id 必须被沿用而不是另造");
        assertEquals("upstream-trace-123", responseHeaders.get(MdcConstant.X_TRACE_ID), "响应头必须回写同一 traceId");
        assertNotNull(spanIdInChain.get(), "MDC 应同时写入 spanId（来自 mdc 数据来源）");
        assertNull(MDC.get(MdcConstant.TRACE_ID), "请求结束后必须清理线程 MDC");
        assertNull(TraceFlow.traceId(), "请求结束后必须解绑追踪上下文");
    }

    @Test
    void generatesGloballyUniqueTraceIdWhenAbsent() throws Exception {
        AtomicReference<String> traceIdInChain = new AtomicReference<>();
        runFilter(() -> traceIdInChain.set(MDC.get(MdcConstant.TRACE_ID)));

        String traceId = traceIdInChain.get();
        assertNotNull(traceId, "无上游标识时必须由门户生成 traceId");
        assertTrue(traceId.matches("[0-9a-f]{32}"), "门户生成的 traceId 应为 32 位小写十六进制，实际=" + traceId);
        assertEquals(traceId, responseHeaders.get(MdcConstant.X_TRACE_ID), "响应头应回写生成的 traceId");
    }

    /**
     * 执行一次过滤器：请求/响应以动态代理模拟，链路体由调用方断言。
     *
     * @param insideChain 过滤器链内要执行的断言
     */
    private void runFilter(Runnable insideChain) throws Exception {
        FilterChain chain = (request, response) -> insideChain.run();
        new MdcHandlerFilter().doFilter(request(), response(), chain);
    }

    private HttpServletRequest request() {
        InvocationHandler handler = (proxy, method, args) -> switch (method.getName()) {
            case "getHeader" -> args == null ? null : requestHeaders.get(String.valueOf(args[0]).toLowerCase());
            case "getRemoteAddr" -> "127.0.0.1";
            case "getRequestURI" -> "/logger-accept";
            case "getMethod" -> "GET";
            case "toString" -> "HttpServletRequestProxy";
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            default -> defaultValue(method);
        };
        return (HttpServletRequest) Proxy.newProxyInstance(
                MdcHandlerFilterTest.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class}, handler);
    }

    private HttpServletResponse response() {
        InvocationHandler handler = (proxy, method, args) -> {
            if ("setHeader".equals(method.getName()) && args != null && args.length == 2) {
                responseHeaders.put(String.valueOf(args[0]).toLowerCase(), String.valueOf(args[1]));
                return null;
            }
            return switch (method.getName()) {
                case "toString" -> "HttpServletResponseProxy";
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> defaultValue(method);
            };
        };
        return (HttpServletResponse) Proxy.newProxyInstance(
                MdcHandlerFilterTest.class.getClassLoader(), new Class<?>[]{HttpServletResponse.class}, handler);
    }

    private static Object defaultValue(Method method) {
        Class<?> type = method.getReturnType();
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == long.class) {
            return 0L;
        }
        return 0;
    }
}
