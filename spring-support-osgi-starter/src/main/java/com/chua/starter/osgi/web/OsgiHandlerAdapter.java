package com.chua.starter.osgi.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.HandlerAdapter;
import org.springframework.web.servlet.ModelAndView;

/**
 * bundle 内部 HandlerMethod 的适配器。
 *
 * <p>把请求转交给该 bundle 自己的 MVC 子容器执行，返回 null 表示响应已由子容器写完。</p>
 *
 * @author CH
 * @since 4.0.0.43
 */
public final class OsgiHandlerAdapter implements HandlerAdapter, Ordered {

    @Override
    public int getOrder() {
        return Integer.MIN_VALUE;
    }

    @Override
    public boolean supports(Object handler) {
        return handler instanceof OsgiHandlerMethod;
    }

    @Override
    public ModelAndView handle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        OsgiRequestLease.from(request).dispatch(request, response);
        return null;
    }
}
