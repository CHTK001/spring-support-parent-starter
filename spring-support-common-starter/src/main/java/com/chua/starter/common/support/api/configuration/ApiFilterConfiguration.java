package com.chua.starter.common.support.api.configuration;
import com.chua.common.support.application.GlobalSettingFactory;
import com.chua.common.support.lang.version.Version;

import com.chua.starter.common.support.configuration.resolver.VersionArgumentResolver;
import com.chua.starter.common.support.api.decode.ApiRequestDecodeRegister;
import com.chua.starter.common.support.api.decode.ApiRequestDecodeSetting;
import com.chua.starter.common.support.api.decode.CodecTraceChunkFilter;
import com.chua.starter.common.support.utils.NonceUtils;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.chua.common.support.utils.StringUtils;


/**
 * API 过滤器配置类
 * <p>
 * 统一管理 API 相关的过滤器，包括：
 * <ul>
 *     <li>版本过滤器 - 在响应头中添加 API 版本信息</li>
 *     <li>XHR Nonce 防重放过滤器 - 对携带 x-nonce 的请求做时间戳、重放、签名校验</li>
 * </ul>
 * </p>
 *
 * @since 2024/06/21
 * @author CH
 */
public class ApiFilterConfiguration  {
    /**
     * 日志
    */
    private static final Logger log = LoggerFactory.getLogger(ApiFilterConfiguration.class);

    /**
     * Sc_nonce_reject
    */
    private static final int SC_NONCE_REJECT = 400;
        /**
         * 响应头中的版本字段名
         */
    private static final String X_HEADER_VERSION = "x-response-version";

    /**
     * API 版本过滤器
     * <p>
     * 在每个响应头中添加当前 API 版本信息，便于客户端识别服务版本。
     * </p>
     *
     * @param versionArgumentResolver 版本参数解析器（可选）
     * @return FilterRegistrationBean 过滤器注册 Bean
     */
    @Bean("apiVersionFilterRegistration")
    @ConditionalOnMissingBean(name = "apiVersionFilterRegistration")
    public FilterRegistrationBean<ApiVersionFilter> apiVersionFilterRegistration(
            @Autowired(required = false) VersionArgumentResolver versionArgumentResolver) {
        FilterRegistrationBean<ApiVersionFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new ApiVersionFilter(versionArgumentResolver));
        registration.setUrlPatterns(Collections.singletonList("/*"));
        registration.setName("apiVersionFilter");
        registration.setOrder(Integer.MIN_VALUE);
        registration.setAsyncSupported(true);
        return registration;
    }

    /**
     * XHR Nonce 防重放过滤器
     * <p>
     * 仅对携带 x-nonce、x-标志、x-时间戳、x-req-fingerprint 的请求做校验，
     * 校验失败返回 403。
     * </p>
     * @return noncexhr过滤器registration的结果
     */
    @Bean("nonceXhrFilterRegistration")
    @ConditionalOnMissingBean(name = "nonceXhrFilterRegistration")
    public FilterRegistrationBean<NonceXhrFilter> nonceXhrFilterRegistration() {
        var registration = new FilterRegistrationBean<NonceXhrFilter>();
        registration.setFilter(new NonceXhrFilter());
        registration.setUrlPatterns(Collections.singletonList("/*"));
        registration.setName("nonceXhrFilter");
        registration.setOrder(Integer.MIN_VALUE + 1);
        registration.setAsyncSupported(true);
        return registration;
    }

    /**
     * codec 分段传输过滤器（traceId 分片协议）
     * <p>
     * 仅对携带 X-Codec-Trace-Id 头的请求生效：分片上传缓冲重组、响应分片拉取。
     * 请求解码注册器按条件装配（plugin.api.decode.enable），缺失时视为功能关闭。
     * </p>
     * @return codecTraceChunk过滤器registration的结果
     */
    @Bean("codecTraceChunkFilterRegistration")
    @ConditionalOnMissingBean(name = "codecTraceChunkFilterRegistration")
    public FilterRegistrationBean<CodecTraceChunkFilter> codecTraceChunkFilterRegistration(
            ObjectProvider<ApiRequestDecodeRegister> registerProvider) {
        var registration = new FilterRegistrationBean<CodecTraceChunkFilter>();
        registration.setFilter(new CodecTraceChunkFilter(registerProvider.getIfAvailable()));
        registration.setUrlPatterns(Collections.singletonList("/*"));
        registration.setName("codecTraceChunkFilter");
        registration.setOrder(Integer.MIN_VALUE + 2);
        registration.setAsyncSupported(true);
        return registration;
    }

    /**
     * API 版本过滤器
     * <p>
     * 在响应头中添加版本信息。
     * </p>
     * @author CH
     * @since 4.0.0
     */
    public static class ApiVersionFilter implements Filter {

        /**
         * 版本参数解析器
        */
        private final VersionArgumentResolver versionArgumentResolver;

        /**
         * 创建 api版本过滤器 实例
         * @param versionArgumentResolver 版本参数解析器
         */
        public ApiVersionFilter(VersionArgumentResolver versionArgumentResolver) {
            this.versionArgumentResolver = versionArgumentResolver;
        }

        @Override
        /**
         * 执行过滤
        */
        public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
                throws IOException, ServletException {
            if (versionArgumentResolver != null && response instanceof HttpServletResponse httpServletResponse) {
                String version = versionArgumentResolver.version();
                if (StringUtils.isNotEmpty(version)) {
                    httpServletResponse.setHeader(X_HEADER_VERSION, version);
                }
            }
            chain.doFilter(request, response);
        }
    }

    /**
     * XHR Nonce 防重放过滤器
     * 对携带完整签名头的请求做 x-nonce 重放校验及签名校验
     * @author CH
     * @since 4.0.0
     */
    public static class NonceXhrFilter implements Filter {
        /**
         * 日志
        */
        private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(NonceXhrFilter.class);

        /**
         * 强制签名拒绝报文
         */
        private static final String FORBIDDEN_MSG = "{\"code\":403,\"msg\":\"接口已开启强制签名校验，请求缺少签名头\"}";

        /**
         * Reject_msg
        */
        private static final String REJECT_MSG = "{\"code\":400,\"msg\":\"请求校验失败，请勿重放请求\"}";

        @Override
        /**
         * 执行过滤
        */
        public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
                throws IOException, ServletException {
            if (!(request instanceof HttpServletRequest req) || !(response instanceof HttpServletResponse resp)) {
                chain.doFilter(request, response);
                return;
            }
            // 配置控制台自身豁免：否则前端打开 ApiSignOpen 后连关闭它的请求也会被 403 挡住（自锁）
            if (NonceUtils.isSignExemptPath(req.getRequestURI())) {
                chain.doFilter(request, response);
                return;
            }
            if (!NonceUtils.hasSignHeaders(req)) {
                if (isApiSignOpen()) {
                    log.warn("[Nonce][XHR] ApiSignOpen 已开启，请求缺少签名头 uri={}", req.getRequestURI());
                    resp.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    resp.setContentType("application/json;charset=UTF-8");
                    resp.getOutputStream().write(FORBIDDEN_MSG.getBytes(StandardCharsets.UTF_8));
                    return;
                }
                chain.doFilter(request, response);
                return;
            }
            if (!NonceUtils.validateXhrRequest(req)) {
                log.warn("[Nonce][XHR] 请求校验失败 uri={}", req.getRequestURI());
                resp.setStatus(SC_NONCE_REJECT);
                resp.setContentType("application/json;charset=UTF-8");
                resp.getOutputStream().write(REJECT_MSG.getBytes(StandardCharsets.UTF_8));
                return;
            }
            req.setAttribute(NonceUtils.REQUEST_SIGN_VALIDATED_ATTRIBUTE, Boolean.TRUE);
            chain.doFilter(request, response);
        }

        /**
         * 接口强制签名开关（sys_setting ApiSignOpen，默认关闭）。
         *
         * @return 是否强制签名
         */
        private boolean isApiSignOpen() {
            try {
                ApiRequestDecodeSetting setting = GlobalSettingFactory.getInstance()
                        .get("config", ApiRequestDecodeSetting.class);
                return null != setting && setting.isApiSignOpen();
            } catch (Exception e) {
                return false;
            }
        }
    }
}
