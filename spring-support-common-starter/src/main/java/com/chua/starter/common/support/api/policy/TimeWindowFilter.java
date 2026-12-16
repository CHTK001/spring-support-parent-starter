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
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 时间区间校验过滤器（统一策略中心 · time-window 模块的运行时实现）。
 *
 * <p>区间外直接按配置的状态码拒绝，命中 {@code excludePaths} 时放行；
 * 每次过滤实时读当前配置快照，因此策略中心保存后下一次请求即按新值判定
 * （{@link #applyConfig} 整体替换引用，读侧无锁）。</p>
 *
 * <p>时钟可注入（{@link #setClock}）：单测用固定时钟断言边界与容错，
 * 生产保持 {@code Clock.system(zone)}，不依赖测试专有逻辑。</p>
 */
@Slf4j
public class TimeWindowFilter extends OncePerRequestFilter {

    /**
     * 路径匹配器（豁免清单用）。
     */
    private final AntPathMatcher matcher = new AntPathMatcher();

    /**
     * 当前生效配置（热更新整体替换引用）。
     */
    private volatile Config config;

    /**
     * 判定时钟（生产为系统时钟；测试可替换为固定时钟）。
     */
    private volatile Clock clock;

    /**
     * 构造：以 YAML 配置初始化。
     *
     * @param properties YAML 配置
     */
    public TimeWindowFilter(TimeWindowProperties properties) {
        this.config = from(properties);
        this.clock = Clock.system(zoneOf(properties.getZone()));
    }

    /**
     * 配置快照。
     *
     * @param enable     是否启用
     * @param guard      区间判定器
     * @param excludePaths 豁免路径
     * @param statusCode 拒绝状态码
     * @param message    拒绝文案
     */
    public record Config(boolean enable, TimeWindowGuard guard, Set<String> excludePaths,
                         int statusCode, String message) {
    }

    /**
     * 热更新：整体替换配置（策略中心 time-window 模块调用）。
     *
     * @param enable           是否启用（null 保持现值）
     * @param windows          时间区间（null 保持现值）
     * @param days             星期（null 保持现值）
     * @param toleranceSeconds 容错秒数（null/&lt;0 保持现值）
     * @param excludePaths     豁免路径（null 保持现值）
     * @param statusCode       拒绝状态码（null/越界保持现值）
     * @param message          拒绝文案（null/空保持现值）
     */
    public void applyConfig(Boolean enable, List<String> windows, List<String> days,
                            Integer toleranceSeconds, Set<String> excludePaths,
                            Integer statusCode, String message) {
        Config current = this.config;
        boolean nextEnable = enable == null ? current.enable() : enable;
        List<String> nextWindows = windows == null ? windowsOf(current.guard()) : windows;
        List<String> nextDays = days == null ? dayNamesOf(current.guard()) : days;
        int nextTolerance = toleranceSeconds == null || toleranceSeconds < 0
                ? current.guard().toleranceSeconds() : toleranceSeconds;
        Set<String> nextExclude = excludePaths == null ? current.excludePaths() : copy(excludePaths);
        int nextStatus = statusCode == null || statusCode < 100 || statusCode > 599
                ? current.statusCode() : statusCode;
        String nextMessage = message == null || message.isBlank() ? current.message() : message;
        this.config = new Config(nextEnable,
                new TimeWindowGuard(nextEnable, nextWindows, nextDays, nextTolerance),
                nextExclude, nextStatus, nextMessage);
        log.info("[policy:time-window] 配置已更新: enable={}, windows={}, tolerance={}s, status={}",
                nextEnable, nextWindows, nextTolerance, nextStatus);
    }

    /**
     * 当前配置快照。
     *
     * @return 配置
     */
    public Config config() {
        return this.config;
    }

    /**
     * 替换判定时钟（单测固定时间用）。
     *
     * @param clock 时钟
     */
    public void setClock(Clock clock) {
        if (clock != null) {
            this.clock = clock;
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        Config current = this.config;
        if (!current.enable()) {
            return true;
        }
        String uri = request.getRequestURI();
        for (String pattern : current.excludePaths()) {
            if (matcher.match(pattern, uri)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        Config current = this.config;
        LocalDateTime now = LocalDateTime.now(this.clock);
        if (current.guard().allowed(now)) {
            chain.doFilter(request, response);
            return;
        }
        log.debug("[policy:time-window] 拒绝 {} {}（now={}）", request.getMethod(), request.getRequestURI(), now);
        response.setStatus(current.statusCode());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String body = "{\"code\":" + current.statusCode() + ",\"msg\":\"" + escape(current.message()) + "\"}";
        response.getWriter().write(body);
    }

    /**
     * JSON 字符串转义（仅处理必要字符，避免拼出非法 JSON）。
     *
     * @param text 原文
     * @return 转义后文本
     */
    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    /**
     * 由 YAML 配置构造快照。
     *
     * @param properties YAML 配置
     * @return 快照
     */
    private static Config from(TimeWindowProperties properties) {
        return new Config(properties.isEnable(),
                new TimeWindowGuard(properties.isEnable(), properties.getWindows(),
                        properties.getDays(), properties.getToleranceSeconds()),
                copy(properties.getExcludePaths()),
                properties.getStatusCode(), properties.getMessage());
    }

    /**
     * 时区解析（空或非法回落 JVM 默认）。
     *
     * @param zone 时区文本
     * @return 时区
     */
    private static ZoneId zoneOf(String zone) {
        if (zone == null || zone.isBlank()) {
            return ZoneId.systemDefault();
        }
        try {
            return ZoneId.of(zone.trim());
        } catch (RuntimeException e) {
            log.warn("[policy:time-window] 时区非法（{}），回落 JVM 默认", zone);
            return ZoneId.systemDefault();
        }
    }

    private static Set<String> copy(Set<String> src) {
        return src == null ? new LinkedHashSet<>() : new LinkedHashSet<>(src);
    }

    /**
     * 从守卫反推区间文本（热更新时只改容错等单项，需保留原区间）。
     *
     * @param guard 守卫
     * @return 区间文本
     */
    private static List<String> windowsOf(TimeWindowGuard guard) {
        List<String> result = new ArrayList<>();
        for (TimeWindowGuard.Span span : guard.spans()) {
            result.add(String.format("%02d:%02d-%02d:%02d",
                    span.startSec() / 60 / 60, (span.startSec() / 60) % 60,
                    span.endSec() / 60 / 60, (span.endSec() / 60) % 60));
        }
        return result;
    }

    /**
     * 从守卫反推星期文本。
     *
     * @param guard 守卫
     * @return 星期文本
     */
    private static List<String> dayNamesOf(TimeWindowGuard guard) {
        List<String> result = new ArrayList<>();
        guard.days().forEach(d -> result.add(d.name()));
        return result;
    }
}
