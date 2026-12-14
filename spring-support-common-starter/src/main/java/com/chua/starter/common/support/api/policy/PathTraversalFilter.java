package com.chua.starter.common.support.api.policy;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 路径穿透过滤器（统一策略中心 · path 模块的运行时实现）。
 *
 * <p>判定只看请求 URI（已解码形态由容器给出，另对原始 URI 再做一次形态扫描）：
 * 含 {@code ..} 段、{@code %2e} 编码点、反斜杠或连续双斜杠即视为穿透尝试，
 * 直接 400 并记录日志。豁免路径命中 {@code excludePaths} 时放行。
 * 配置由 {@link PathTraversalProperties} 与策略中心热更新共同驱动
 * （{@link #applyConfig}），读侧每次过滤实时读最新配置。</p>
 */
@Slf4j
public class PathTraversalFilter extends OncePerRequestFilter {

    /**
     * 拒绝报文。
     */
    private static final String REJECT_MSG = "{\"code\":400,\"msg\":\"请求路径不合法\"}";

    /**
     * 路径匹配器（豁免清单用）。
     */
    private final AntPathMatcher matcher = new AntPathMatcher();

    /**
     * 当前生效配置（热更新整体替换引用）。
     */
    private volatile Config config;

    /**
     * 构造：以 YAML 配置初始化。
     *
     * @param properties YAML 配置
     */
    public PathTraversalFilter(PathTraversalProperties properties) {
        this.config = new Config(properties.isEnable(), copy(properties.getExcludePaths()));
    }

    /**
     * 当前生效配置快照。
     *
     * @param enable       是否开启
     * @param excludePaths 豁免路径
     */
    public record Config(boolean enable, Set<String> excludePaths) {
    }

    /**
     * 热更新：整体替换配置。
     *
     * @param enable       是否开启（null 表示保持现值）
     * @param excludePaths 豁免路径（null 表示保持现值）
     */
    public void applyConfig(Boolean enable, Set<String> excludePaths) {
        Config current = this.config;
        this.config = new Config(
                enable == null ? current.enable() : enable,
                excludePaths == null ? current.excludePaths() : copy(excludePaths));
        log.info("[policy:path] 路径穿透配置已更新: enable={}, exclude={}",
                this.config.enable(), this.config.excludePaths());
    }

    /**
     * 取得当前配置。
     *
     * @return 配置快照
     */
    public Config config() {
        return config;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        Config current = config;
        if (!current.enable()) {
            return true;
        }
        String uri = request.getRequestURI();
        for (String pattern : current.excludePaths()) {
            if (pattern != null && matcher.match(pattern, uri)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String uri = request.getRequestURI();
        String raw = request.getRequestURL() == null ? uri : request.getRequestURL().toString();
        if (isTraversal(uri) || isTraversal(raw)) {
            log.warn("[policy:path] 路径穿透拦截: uri={}, ip={}", uri, request.getRemoteAddr());
            reject(response);
            return;
        }
        chain.doFilter(request, response);
    }

    /**
     * 是否含穿透形态。
     *
     * @param uri 请求 URI（或完整 URL）
     * @return true 表示命中穿透
     */
    static boolean isTraversal(String uri) {
        if (uri == null || uri.isEmpty()) {
            return false;
        }
        // 先剥 PROTOCOL 头：完整 URL 的 http:// 本身含 //，不得参与后续形态判定，
        // 否则正常请求（如 http://host/v2/...）会被双斜杠规则全量误拦。
        String pathPart = uri;
        int schemeEnd = uri.indexOf("://");
        if (schemeEnd >= 0) {
            int pathStart = uri.indexOf('/', schemeEnd + 3);
            pathPart = pathStart >= 0 ? uri.substring(pathStart) : "";
        }
        String lower = pathPart.toLowerCase(Locale.ROOT);
        if (lower.contains("\\\\")) {
            return true;
        }
        // 解码后的 %2e / %2f / %5c 形态（容器未解码时也能拦）
        if (lower.contains("%2e") || lower.contains("%2f") || lower.contains("%5c")) {
            return true;
        }
        if (pathPart.contains("//")) {
            return true;
        }
        for (String segment : pathPart.split("/")) {
            if ("..".equals(segment) || "%2e%2e".equalsIgnoreCase(segment)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 写拒绝响应。
     *
     * @param response HTTP 响应
     * @throws IOException 写失败
     */
    private void reject(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getOutputStream().write(REJECT_MSG.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 集合防御拷贝。
     *
     * @param source 原集合
     * @return 不可变副本
     */
    private static Set<String> copy(Set<String> source) {
        if (source == null || source.isEmpty()) {
            return Collections.emptySet();
        }
        return Collections.unmodifiableSet(new LinkedHashSet<>(source));
    }
}
