package com.chua.starter.common.support.api.policy;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;

/**
 * 策略变更串联上下文：请求头 traceId 优先，其次 MDC，最后新生成。
 *
 * <p>所有策略变更日志/事件都带同一 traceId，页面审计区与日志可按它串联一次操作：
 * 请求头 {@code X-Trace-Id} 最优先（跨进程排障），其次当前线程 MDC 的 {@code traceId}，
 * 都没有时生成 UUID 短码。写入 MDC 的键固定 {@code policy.traceId}，
 * 供 logback pattern 与 {@code @Watch} 链路共用同一把钥匙。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public final class PolicyTraceContext {

    /**
     * 请求头名（跨进程串联优先读它）。
     */
    public static final String HEADER_TRACE_ID = "X-Trace-Id";

    /**
     * MDC 键（日志 pattern 共用）。
     */
    public static final String MDC_KEY = "policy.traceId";

    /**
     * 既有链路 MDC 键（`@Watch` 体系沿用 traceId 名，本类只读不写冲突键）。
     */
    private static final String EXISTING_MDC_KEY = "traceId";

    private PolicyTraceContext() {
    }

    /**
     * 取串联标识：请求头 → MDC(policy.traceId) → MDC(traceId) → 新生成。
     *
     * @param request 当前请求（可为空）
     * @return 非空串联标识
     */
    public static String current(HttpServletRequest request) {
        String fromHeader = request == null ? null : request.getHeader(HEADER_TRACE_ID);
        if (fromHeader != null && !fromHeader.isBlank()) {
            return fromHeader.trim();
        }
        String fromMdc = MDC.get(MDC_KEY);
        if (fromMdc != null && !fromMdc.isBlank()) {
            return fromMdc;
        }
        String existing = MDC.get(EXISTING_MDC_KEY);
        if (existing != null && !existing.isBlank()) {
            return existing;
        }
        return java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    /**
     * 把串联标识写入当前线程 MDC（policy.traceId），供本方法调用链内日志复用。
     *
     * @param traceId 串联标识（空则忽略）
     */
    public static void bind(String traceId) {
        if (traceId != null && !traceId.isBlank()) {
            MDC.put(MDC_KEY, traceId);
        }
    }

    /**
     * 清除本类写入的 MDC 键（防止线程池复用串扰）。
     */
    public static void unbind() {
        MDC.remove(MDC_KEY);
    }
}
