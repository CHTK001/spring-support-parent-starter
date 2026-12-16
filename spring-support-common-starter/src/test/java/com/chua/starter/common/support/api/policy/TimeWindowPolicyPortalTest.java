package com.chua.starter.common.support.api.policy;

import com.chua.starter.common.support.api.policy.modules.TimeWindowPolicyModule;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 时间区间校验门户测试：入口 = {@link TimeWindowGuard}（判定）与 {@link TimeWindowFilter}（拦截）。
 *
 * <p>时钟由 {@link TimeWindowFilter#setClock} 注入固定值，断言落在「该时刻是否放行」这一
 * 业务结论上；边界容错、跨零点、星期与非法区间跳过都按口径验证。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
class TimeWindowPolicyPortalTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private TimeWindowProperties properties;

    private TimeWindowFilter filter;

    private PolicyCenter center;

    @BeforeEach
    void setUp() {
        properties = new TimeWindowProperties();
        properties.setEnable(true);
        properties.setWindows(List.of("09:00-18:00"));
        properties.setToleranceSeconds(60);
        filter = new TimeWindowFilter(properties);
        center = new PolicyCenter(new MemoryPolicyStore());
        center.register(new TimeWindowPolicyModule(filter));
    }

    private static LocalDateTime at(int hour, int minute) {
        return LocalDateTime.of(2026, 12, 16, hour, minute);
    }

    private static Clock clockAt(int hour, int minute) {
        return Clock.fixed(at(hour, minute).atZone(ZONE).toInstant(), ZONE);
    }

    /**
     * 区间内放行、区间外拒绝；容错秒数把边界放宽。
     */
    @Test
    void guardAllowsInsideWindowAndToleratesBoundary() {
        TimeWindowGuard guard = new TimeWindowGuard(true, List.of("09:00-18:00"), List.of(), 60);
        assertTrue(guard.allowed(at(12, 0)), "区间内必须放行");
        assertFalse(guard.allowed(at(19, 0)), "区间外必须拒绝");
        assertTrue(guard.allowed(at(8, 59)), "起点前 1 分钟在 60s 容错内应放行");
        assertTrue(guard.allowed(at(18, 0)), "结束整点应放行");
        assertFalse(guard.allowed(at(18, 2)), "结束 2 分钟后已超容错，应拒绝");
    }

    /**
     * 跨零点区间：22:00-06:00 两头都算区间内。
     */
    @Test
    void overnightWindowCoversBothSides() {
        TimeWindowGuard guard = new TimeWindowGuard(true, List.of("22:00-06:00"), List.of(), 0);
        assertTrue(guard.allowed(at(23, 0)), "跨零点前一天夜里应放行");
        assertTrue(guard.allowed(at(5, 0)), "跨零点次日凌晨应放行");
        assertFalse(guard.allowed(at(12, 0)), "跨零点区间之外应拒绝");
    }

    /**
     * 星期过滤：只配周日时其它天一律拒绝。
     */
    @Test
    void dayFilterRestrictsWeekdays() {
        // 2026-12-16 是周三
        TimeWindowGuard guard = new TimeWindowGuard(true, List.of(), List.of("SUN"), 0);
        assertFalse(guard.allowed(at(12, 0)), "周三不在仅周日清单内，应拒绝");
        TimeWindowGuard weekend = new TimeWindowGuard(true, List.of(), List.of("WED"), 0);
        assertTrue(weekend.allowed(at(12, 0)), "周三在清单内应放行");
    }

    /**
     * 非法区间被跳过；全部非法时按「不限制」放行（不因笔误锁死业务）。
     */
    @Test
    void invalidWindowSkippedAndAllInvalidMeansUnlimited() {
        TimeWindowGuard mixed = new TimeWindowGuard(true, List.of("25:00-26:00", "09:00-18:00"), List.of(), 0);
        assertTrue(mixed.allowed(at(12, 0)), "合法区间仍应生效");
        assertEquals(1, mixed.spans().size(), "非法区间应被跳过");

        TimeWindowGuard allInvalid = new TimeWindowGuard(true, List.of("oops"), List.of(), 0);
        assertTrue(allInvalid.allowed(at(3, 0)), "全部非法时不应限制访问");
    }

    /**
     * 过滤器：区间外按配置状态码拒绝，豁免路径放行。
     */
    @Test
    void filterBlocksOutsideWindowAndPassesExcluded() throws Exception {
        TimeWindowProperties props = new TimeWindowProperties();
        props.setEnable(true);
        props.setWindows(List.of("09:00-18:00"));
        props.setExcludePaths(java.util.Set.of("/actuator/**"));
        props.setStatusCode(403);
        props.setMessage("维护窗口");
        TimeWindowFilter windowFilter = new TimeWindowFilter(props);
        windowFilter.setClock(clockAt(20, 0));

        Call blocked = new Call("/v2/orders/list");
        windowFilter.doFilter(blocked.request, blocked.response, blocked.chain);
        assertFalse(blocked.chainCalled, "区间外必须拦截");
        assertEquals(403, blocked.status(), "状态码应取配置值，实际 " + blocked.status());
        assertTrue(blocked.body().contains("维护窗口"), "拒绝文案应取配置值，实际 " + blocked.body());

        Call excluded = new Call("/actuator/health");
        windowFilter.doFilter(excluded.request, excluded.response, excluded.chain);
        assertTrue(excluded.chainCalled, "豁免路径必须放行");

        windowFilter.setClock(clockAt(12, 0));
        Call inside = new Call("/v2/orders/list");
        windowFilter.doFilter(inside.request, inside.response, inside.chain);
        assertTrue(inside.chainCalled, "区间内必须放行");
    }

    /**
     * 策略中心保存区间 → 过滤器下一次判定即按新值（无需重启）。
     */
    @Test
    void saveWindowAppliesNextRequest() throws Exception {
        filter.setClock(clockAt(20, 0));
        Call before = new Call("/v2/orders/list");
        filter.doFilter(before.request, before.response, before.chain);
        assertFalse(before.chainCalled, "默认 09:00-18:00 下 20:00 应被拦");

        PolicyApplyResult saved = center.save(TimeWindowPolicyModule.NAME, "windows", "20:00-22:00", "list", "");
        assertTrue(saved.applied(), "保存区间必须已生效，实际 " + saved.message());

        Call after = new Call("/v2/orders/list");
        filter.doFilter(after.request, after.response, after.chain);
        assertTrue(after.chainCalled, "新区间 20:00-22:00 下 20:00 应放行");

        // 非法区间与越界状态码在保存前被拒
        assertFalse(center.validate(TimeWindowPolicyModule.NAME, "windows", "20:61-22:00").valid(),
                "非法时间必须被校验拒绝");
        assertFalse(center.validate(TimeWindowPolicyModule.NAME, "statusCode", "200").valid(),
                "2xx 状态码不能作为拒绝码");
    }

    /**
     * 一次请求/响应/过滤链替身（只替 servlet 容器）。
     */
    private static final class Call {

        private final HttpServletRequest request;
        private final HttpServletResponse response;
        private final FilterChain chain;
        private final StringWriter body = new StringWriter();
        private final Map<String, String> headers = new LinkedHashMap<>();
        private int status = 200;
        private boolean chainCalled;

        private Call(String uri) {
            this.request = (HttpServletRequest) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[]{HttpServletRequest.class},
                    (proxy, m, args) -> switch (m.getName()) {
                        case "getRequestURI" -> uri;
                        case "getContextPath" -> "";
                        case "getMethod" -> "GET";
                        case "getHeader" -> null;
                        case "getHeaders" -> Collections.emptyEnumeration();
                        case "getHeaderNames" -> Collections.emptyEnumeration();
                        case "getRemoteAddr" -> "127.0.0.1";
                        case "toString" -> "TimeWindowProbeRequest[" + uri + "]";
                        default -> defaultValue(m.getReturnType());
                    });
            this.response = (HttpServletResponse) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[]{HttpServletResponse.class},
                    (proxy, m, args) -> switch (m.getName()) {
                        case "setStatus" -> {
                            status = (Integer) args[0];
                            yield null;
                        }
                        case "getStatus" -> status;
                        case "setHeader" -> {
                            headers.put((String) args[0], String.valueOf(args[1]));
                            yield null;
                        }
                        case "getHeader" -> headers.get((String) args[0]);
                        case "getWriter" -> new PrintWriter(body, true);
                        case "flushBuffer" -> null;
                        default -> defaultValue(m.getReturnType());
                    });
            this.chain = (req, res) -> chainCalled = true;
        }

        private int status() {
            return status;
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
