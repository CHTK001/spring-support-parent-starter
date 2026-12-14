package com.chua.starter.common.support.api.cors;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 动态 CORS 配置源：每次请求实时读 {@link ApiCorsProperties} 当前值组装配置，
 * 策略中心保存后改属性即生效，不再是一次性快照。
 *
 * <p>保留既有两条口径：① 来源白名单为空时不放行任何跨域来源（同源不受影响）；
 * ② {@code /ws/**} 全放行（Origin 校验交 WebSocket 层），且优先级高于通用配置。
 * 方法空 = 全部方法，显式列表只放行列出的（预检按 {@code Access-Control-Request-Method} 判定）。</p>
 */
@Slf4j
public class DynamicCorsConfigurationSource implements CorsConfigurationSource {

    /**
     * WebSocket 路径（全放行优先）。
     */
    private static final String WS_PATTERN = "/ws/**";

    /**
     * 需要暴露给前端读的响应头（含 codec 与嗅探标记，与既有实现保持一致）。
     */
    private static final List<String> EXPOSED_HEADERS = Arrays.asList(
            "x-response-version",
            "x-oauth-token",
            "content-type",
            "X-Requested-With",
            "XMLHttpRequest",
            "x-ec",
            "x-ck",
            "x-ot",
            "X-Bot-Sniff-Challenge",
            "X-Bot-Sniff-Ticket",
            "X-Bot-Sniff-Solved-Ttl"
    );

    /**
     * 实时配置持有者（CORS 属性 Bean）。
     */
    private final ApiCorsProperties properties;

    /**
     * 最近一次来源白名单为空的告警版本（避免每请求刷日志）。
     */
    private final AtomicReference<Set<String>> lastWarnedOrigins = new AtomicReference<>(Set.of());

    /**
     * 构造。
     *
     * @param properties CORS 属性（策略中心热更新直接改此 Bean）
     */
    public DynamicCorsConfigurationSource(ApiCorsProperties properties) {
        this.properties = properties;
    }

    @Override
    public CorsConfiguration getCorsConfiguration(HttpServletRequest request) {
        String uri = request.getRequestURI();
        CorsConfiguration config = new CorsConfiguration();
        boolean ws = uri != null && (uri.equals("/ws") || uri.startsWith("/ws/"));
        if (ws) {
            config.addAllowedOriginPattern("*");
            config.setAllowCredentials(false);
            config.addAllowedMethod("*");
            config.addAllowedHeader("*");
            return config;
        }
        if (!matchesPattern(uri)) {
            return null;
        }
        applyCommon(config);
        return config;
    }

    /**
     * 路径是否命中配置的 pattern（空 = 全部）。
     *
     * @param uri 请求 URI
     * @return true 表示覆盖
     */
    private boolean matchesPattern(String uri) {
        Set<String> patterns = properties.getPattern();
        if (patterns == null || patterns.isEmpty()) {
            return true;
        }
        if (uri == null) {
            return false;
        }
        for (String pattern : patterns) {
            if (pattern == null || pattern.isBlank()) {
                continue;
            }
            if (pattern.endsWith("/**")) {
                String prefix = pattern.substring(0, pattern.length() - 3);
                if (uri.startsWith(prefix)) {
                    return true;
                }
            } else if (pattern.equals(uri)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 填充通用 CORS 项（来源/凭证/方法/暴露头）。
     *
     * @param config 待填充配置
     */
    private void applyCommon(CorsConfiguration config) {
        Set<String> origins = properties.getAllowedOrigins() == null ? Set.of() : properties.getAllowedOrigins();
        if (origins.isEmpty()) {
            Set<String> current = Set.copyOf(origins);
            if (!current.equals(lastWarnedOrigins.get()) && lastWarnedOrigins.compareAndSet(lastWarnedOrigins.get(), current)) {
                log.warn("[cors] 未配置 plugin.api.cors.allowed-origins，已禁用跨域来源放行。"
                        + "前端与服务端不同源时必须在配置中显式列出白名单。");
            }
        } else {
            for (String origin : origins) {
                if (origin != null && !origin.isBlank()) {
                    config.addAllowedOriginPattern(origin.trim());
                }
            }
        }
        config.setAllowCredentials(properties.isAllowCredentials());
        Set<String> methods = properties.getAllowedMethods();
        if (methods == null || methods.isEmpty()) {
            config.addAllowedMethod("*");
        } else {
            for (String method : methods) {
                if (method != null && !method.isBlank()) {
                    config.addAllowedMethod(method.trim().toUpperCase());
                }
            }
        }
        config.setExposedHeaders(EXPOSED_HEADERS);
        config.addAllowedHeader("*");
    }

    /**
     * 当前生效快照（策略台账展示用）。
     *
     * @param properties CORS 属性
     * @return 快照配置
     */
    public static CorsConfiguration snapshot(ApiCorsProperties properties) {
        DynamicCorsConfigurationSource source = new DynamicCorsConfigurationSource(properties);
        CorsConfiguration config = new CorsConfiguration();
        Set<String> origins = properties.getAllowedOrigins() == null ? Set.of() : properties.getAllowedOrigins();
        for (String origin : origins) {
            if (origin != null && !origin.isBlank()) {
                config.addAllowedOriginPattern(origin.trim());
            }
        }
        config.setAllowCredentials(properties.isAllowCredentials());
        Set<String> methods = properties.getAllowedMethods();
        if (methods == null || methods.isEmpty()) {
            config.addAllowedMethod("*");
        } else {
            for (String method : methods) {
                if (method != null && !method.isBlank()) {
                    config.addAllowedMethod(method.trim().toUpperCase());
                }
            }
        }
        config.setExposedHeaders(EXPOSED_HEADERS);
        config.addAllowedHeader("*");
        return config;
    }

    /**
     * WS 路径模式（文档口径）。
     *
     * @return WS 模式
     */
    public static String wsPattern() {
        return WS_PATTERN;
    }

    /**
     * 暴露头清单（文档口径）。
     *
     * @return 暴露头
     */
    public static List<String> exposedHeaders() {
        return EXPOSED_HEADERS;
    }

    /**
     * 方法集合归一（落盘/回显共用）：去空、大写、去重保序。
     *
     * @param methods 原始集合
     * @return 归一集合
     */
    public static Set<String> normalizeMethods(Set<String> methods) {
        Set<String> result = new LinkedHashSet<>();
        if (methods == null) {
            return result;
        }
        for (String method : methods) {
            if (method != null && !method.isBlank()) {
                result.add(method.trim().toUpperCase());
            }
        }
        return result;
    }
}
