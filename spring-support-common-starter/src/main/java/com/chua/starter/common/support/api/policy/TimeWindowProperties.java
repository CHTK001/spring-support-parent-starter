package com.chua.starter.common.support.api.policy;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 时间区间校验配置（{@code plugin.policy.time-window.*}）。
 *
 * <p>限制接口只在配置的时间段内可访问，区间外直接按 {@code status-code} 拒绝。
 * 区间格式 {@code HH:mm-HH:mm}，可配多个；{@code start > end} 视为跨零点
 * （如 {@code 22:00-06:00}）。{@code tolerance-seconds} 为边界容错：起止两端
 * 各放宽该秒数，吸收前后端时钟偏差，避免整点被误拒。</p>
 *
 * <p><b>默认关闭</b>：它是「挡流量」的闸门，误配会直接切断业务，
 * 必须由使用者显式 {@code enable=true} 打开（与 {@code path-traversal}
 * 这类「发现攻击才拦」的过滤器默认开启不同）。</p>
 */
@ConfigurationProperties(prefix = "plugin.policy.time-window", ignoreInvalidFields = true)
public class TimeWindowProperties {

    /**
     * 是否启用时间区间校验（默认关闭，显式开启才生效）。
     */
    private boolean enable = false;

    /**
     * 允许访问的时间区间，格式 {@code HH:mm-HH:mm}，可多个；空表示不限制。
     */
    private List<String> windows = new ArrayList<>();

    /**
     * 边界容错秒数（默认 60）：起止各放宽该秒数，吸收时钟偏差。
     */
    private int toleranceSeconds = 60;

    /**
     * 允许的星期（{@code MON}~{@code SUN} 或 {@code 1}~{@code 7}）；空表示每天。
     */
    private List<String> days = new ArrayList<>();

    /**
     * 豁免路径（Ant 风格，如 {@code /actuator/**}）。
     *
     * <p>默认豁免管理面（策略中心、Actuator）：区间窗口一旦把「改配置的入口」也挡在外面，
     * 就只能重启进程才能解除，属于必须避免的自锁。</p>
     */
    private Set<String> excludePaths = new LinkedHashSet<>(java.util.Set.of(
            "/v2/policy-center/**", "/actuator/**"));

    /**
     * 区间外拒绝的状态码（默认 403）。
     */
    private int statusCode = 403;

    /**
     * 区间外拒绝的提示文案。
     */
    private String message = "当前时间不允许访问此接口";

    /**
     * 时区（默认取 JVM 时区，如 {@code Asia/Shanghai}）。
     */
    private String zone = "";

    public boolean isEnable() {
        return enable;
    }

    public void setEnable(boolean enable) {
        this.enable = enable;
    }

    public List<String> getWindows() {
        return windows;
    }

    public void setWindows(List<String> windows) {
        this.windows = windows == null ? new ArrayList<>() : windows;
    }

    public int getToleranceSeconds() {
        return toleranceSeconds;
    }

    public void setToleranceSeconds(int toleranceSeconds) {
        this.toleranceSeconds = toleranceSeconds;
    }

    public List<String> getDays() {
        return days;
    }

    public void setDays(List<String> days) {
        this.days = days == null ? new ArrayList<>() : days;
    }

    public Set<String> getExcludePaths() {
        return excludePaths;
    }

    public void setExcludePaths(Set<String> excludePaths) {
        this.excludePaths = excludePaths == null ? new LinkedHashSet<>() : excludePaths;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public void setStatusCode(int statusCode) {
        this.statusCode = statusCode;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message == null ? "当前时间不允许访问此接口" : message;
    }

    public String getZone() {
        return zone;
    }

    public void setZone(String zone) {
        this.zone = zone == null ? "" : zone;
    }
}
