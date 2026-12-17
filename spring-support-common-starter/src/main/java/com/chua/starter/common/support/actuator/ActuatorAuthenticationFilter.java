package com.chua.starter.common.support.actuator;
import com.chua.common.support.constant.CommonConstant;
import com.chua.common.support.matcher.PathMatcher;
import com.chua.spring.support.utils.IpUtils;
import com.chua.spring.support.utils.RequestUtils;
import com.chua.starter.common.support.oauth.AuthService;
import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


/**
 * Actuator认证过滤器
 * <p>
 * 用于对Actuator端点进行认证，防止未授权访问。
 * </p>
 *
 * @since 2024/6/21
 * @author CH
 */
@WebFilter(filterName = "ActuatorAuthenticationFilter", urlPatterns = {"/actuator/**"})
public class ActuatorAuthenticationFilter implements Filter  {
    /**
     * 日志
    */
    private static final Logger log = LoggerFactory.getLogger(ActuatorAuthenticationFilter.class);
        /**
         * 授权
        */
        private static final String AUTHORIZATION = "Authorization";
    /**
     * 基础
    */
    private static final String BASIC = "Basic ";

    /**
     * Actuator属性
    */
    private final ActuatorProperties actuatorProperties;

    /**
     * 平台鉴权服务（可选）。
     *
     * <p>有平台身份时（会话或 {@code Authorization: Bearer} / {@code x-oauth-token} 令牌）放行，
     * 否则浏览器里的 Actuator 观测台只能靠 Basic 认证——浏览器不会自动带 Basic 头，
     * 开启 {@code plugin.actuator.enable-auth} 后观测台会整片 401。</p>
     */
    private final org.springframework.beans.factory.ObjectProvider<AuthService> authServiceProvider;

    /**
     * 创建 actuator认证过滤器 实例
     * @param actuatorProperties actuator属性
     */
    public ActuatorAuthenticationFilter(ActuatorProperties actuatorProperties) {
        this(actuatorProperties, null);
    }

    /**
     * 创建 actuator认证过滤器 实例
     * @param actuatorProperties actuator属性
     * @param authServiceProvider 平台鉴权服务（null 表示不接平台身份，只走 Basic）
     */
    public ActuatorAuthenticationFilter(ActuatorProperties actuatorProperties,
                                        org.springframework.beans.factory.ObjectProvider<AuthService> authServiceProvider) {
        this.actuatorProperties = actuatorProperties;
        this.authServiceProvider = authServiceProvider;
    }

    @Override
    /**
     * 执行过滤
    */
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        String requestUri = httpRequest.getRequestURI();

        // 检查是否在排除路径中
        if (isExcludedPath(requestUri)) {
            chain.doFilter(request, response);
            return;
        }

        // 如果未开启认证，直接放行
        if (!actuatorProperties.isEnableAuth()) {
            chain.doFilter(request, response);
            return;
        }

        // IP白名单检查
        String clientIp = RequestUtils.getIpAddress(httpRequest);
        if (isIpWhitelisted(clientIp)) {
            chain.doFilter(request, response);
            return;
        }

 // 基础认证
        String authHeader = httpRequest.getHeader(AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith(BASIC)) {
            String base64Credentials = authHeader.substring(BASIC.length());
            String credentials = new String(Base64.getDecoder().decode(base64Credentials), StandardCharsets.UTF_8);
            String[] values = credentials.split(CommonConstant.SYMBOL_COLON, 2);

            if (values.length == 2) {
                String username = values[0];
                String password = values[1];

                if (actuatorProperties.getUsername().equals(username)
                        && actuatorProperties.getPassword().equals(password)) {
                    chain.doFilter(request, response);
                    return;
                }
            }
        }

        // 平台身份（会话或 Authorization: Bearer / x-oauth-token 令牌）。
        // 浏览器里的观测台走这条：Basic 头不会被自动带上，只认 Basic 会让页面整片 401。
        if (isPlatformAuthenticated(httpRequest)) {
            chain.doFilter(request, response);
            return;
        }

        // 认证失败
        httpResponse.setHeader("WWW-Authenticate", "Basic realm=\"Actuator\"");
        httpResponse.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
    }

    /**
     * 平台身份是否成立。
     *
     * <p>鉴权服务取的是 common-starter 的 {@link AuthService} 契约（宿主未接鉴权时为 null，
     * 直接判定不成立、不抛异常）。过滤器跑在 Spring 请求上下文建立之前，因此这里显式绑定
     * {@code ServletRequestAttributes}，让鉴权实现能读到当前请求的头或会话。</p>
     *
     * @param request 当前请求
     * @return true 表示已有平台身份，可放行
     */
    private boolean isPlatformAuthenticated(HttpServletRequest request) {
        if (authServiceProvider == null) {
            return false;
        }
        AuthService authService = authServiceProvider.getIfAvailable();
        if (authService == null) {
            return false;
        }
        boolean bound = false;
        try {
            if (org.springframework.web.context.request.RequestContextHolder.getRequestAttributes() == null) {
                org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                        new org.springframework.web.context.request.ServletRequestAttributes(request));
                bound = true;
            }
            return authService.isAuthenticated();
        } catch (RuntimeException error) {
            log.debug("Actuator 平台身份解析失败: {}", error.getMessage());
            return false;
        } finally {
            if (bound) {
                org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
            }
        }
    }

    /**
     * 检查IP是否在白名单中，支持精确匹配、通配符（192.168.1.*）和 CIDR（192.168.0.0/24）
     *
     * @param ip IP地址
     * @return 是否在白名单中
     */
    private boolean isIpWhitelisted(String ip) {
        if (actuatorProperties.getIpWhitelist().isEmpty()) {
            return false;
        }
        return actuatorProperties.getIpWhitelist().stream()
                .anyMatch(pattern -> IpUtils.matchIp(ip, pattern));
    }

    /**
     * 检查路径是否在排除列表中
     *
     * @param path 请求路径
     * @return 是否在排除列表中
     */
    private boolean isExcludedPath(String path) {
        if (actuatorProperties.getExcludePaths().isEmpty()) {
            return false;
        }
        for (String excludePath : actuatorProperties.getExcludePaths()) {
            if (PathMatcher.INSTANCE.match(excludePath, path)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 生成基础认证头
     *
     * @param username 用户名
     * @param password 密码
     * @return Basic认证头字符串
     */
    public static String getKey(String username, String password) {
        String credentials = username + CommonConstant.SYMBOL_COLON + password;
        return BASIC + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }
}
