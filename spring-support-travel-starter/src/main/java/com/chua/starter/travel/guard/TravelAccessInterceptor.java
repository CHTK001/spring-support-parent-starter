package com.chua.starter.travel.guard;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;

/**
 * 时间回溯写端点准入拦截器：只拦非 GET/HEAD/OPTIONS，判定交给 {@link TravelAccessGuard}。
 *
 * <p>拒绝时返回 403 与可读 JSON，不把请求交给业务方法；放行时不改写任何头/体。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
public class TravelAccessInterceptor implements HandlerInterceptor {

    private final TravelAccessGuard guard;

    /**
     * 构造。
     *
     * @param guard 准入判定
     */
    public TravelAccessInterceptor(TravelAccessGuard guard) {
        this.guard = guard;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        String method = request.getMethod();
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)
                || "OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        boolean allowed = guard.allowed(request.getRemoteAddr(),
                request.getHeader("Authorization"), request.getHeader("X-Travel-Token"));
        if (allowed) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write(
                "{\"error\":\"时间回溯写端点需要 X-Travel-Token 或来自本机/私网\"}"
                        .getBytes(StandardCharsets.UTF_8));
        return false;
    }
}
