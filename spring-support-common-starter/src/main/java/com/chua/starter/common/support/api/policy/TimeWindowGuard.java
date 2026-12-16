package com.chua.starter.common.support.api.policy;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 时间区间判定（纯逻辑，不依赖 servlet/Spring，便于单测）。
 *
 * <p>判定顺序：总开关 → 星期 → 任一区间命中（含跨零点与容错）即放行。
 * 区间解析失败视为「该条区间无效并跳过」，不影响其它区间；
 * 全部区间都无效时按「不限制」放行——避免一条笔误把业务整体锁死。</p>
 *
 * <p>容错语义：区间 {@code [start, end]} 实际判定为
 * {@code [start - tolerance, end + tolerance]}（秒级），
 * 跨零点区间分别对两段扩展，不做整圈扩展。</p>
 */
public final class TimeWindowGuard {

    /**
     * 已解析的时间段（秒偏移，0 ~ 86400）。
     *
     * @param startSec 起始秒
     * @param endSec   结束秒（&lt; startSec 表示跨零点）
     */
    public record Span(int startSec, int endSec) {

        /**
         * 是否跨零点。
         *
         * @return true 表示跨零点
         */
        public boolean overnight() {
            return endSec < startSec;
        }
    }

    private final boolean enable;
    private final List<Span> spans;
    private final Set<DayOfWeek> days;
    private final int toleranceSeconds;

    /**
     * 构造。
     *
     * @param enable           总开关
     * @param windows          原始区间文本
     * @param days             原始星期文本（空 = 每天）
     * @param toleranceSeconds 边界容错秒数
     */
    public TimeWindowGuard(boolean enable, List<String> windows, List<String> days, int toleranceSeconds) {
        this.enable = enable;
        this.spans = parseSpans(windows);
        this.days = parseDays(days);
        this.toleranceSeconds = Math.max(0, toleranceSeconds);
    }

    /**
     * 当前时刻是否允许访问。
     *
     * @param now 当前本地时间（由调用方给时钟，便于测试固定）
     * @return true 表示放行
     */
    public boolean allowed(LocalDateTime now) {
        if (!enable) {
            return true;
        }
        if (!days.isEmpty() && !days.contains(now.getDayOfWeek())) {
            return false;
        }
        if (spans.isEmpty()) {
            return true;
        }
        int sec = now.toLocalTime().toSecondOfDay();
        for (Span span : spans) {
            if (inside(span, sec)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 单区间命中判定（含容错与跨零点）。
     *
     * @param span 区间
     * @param sec  当前秒偏移
     * @return true 表示命中
     */
    private boolean inside(Span span, int sec) {
        int tol = toleranceSeconds;
        if (!span.overnight()) {
            return sec >= span.startSec() - tol && sec <= span.endSec() + tol;
        }
        // 跨零点：[start - tol, 86400) 或 [0, end + tol]
        return sec >= span.startSec() - tol || sec <= span.endSec() + tol;
    }

    /**
     * 解析区间文本，跳过无效项。
     *
     * @param windows 原始文本
     * @return 已解析区间
     */
    private static List<Span> parseSpans(List<String> windows) {
        List<Span> result = new ArrayList<>();
        if (windows == null) {
            return result;
        }
        for (String raw : windows) {
            Span span = parseSpan(raw);
            if (span != null) {
                result.add(span);
            }
        }
        return result;
    }

    /**
     * 解析单个区间文本（{@code HH:mm-HH:mm}）。
     *
     * @param raw 原始文本
     * @return 区间；格式非法返回 null
     */
    public static Span parseSpan(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        int dash = text.indexOf('-');
        if (dash <= 0 || dash >= text.length() - 1) {
            return null;
        }
        Integer start = parseMinuteOfDay(text.substring(0, dash));
        Integer end = parseMinuteOfDay(text.substring(dash + 1));
        if (start == null || end == null) {
            return null;
        }
        return new Span(start * 60, end * 60);
    }

    /**
     * 解析 {@code HH:mm} 为分钟偏移。
     *
     * @param raw 文本
     * @return 分钟偏移；非法返回 null
     */
    private static Integer parseMinuteOfDay(String raw) {
        String text = raw.trim();
        int colon = text.indexOf(':');
        if (colon <= 0 || colon >= text.length() - 1) {
            return null;
        }
        try {
            int hour = Integer.parseInt(text.substring(0, colon).trim());
            int minute = Integer.parseInt(text.substring(colon + 1).trim());
            if (hour < 0 || hour > 24 || minute < 0 || minute > 59) {
                return null;
            }
            if (hour == 24 && minute != 0) {
                return null;
            }
            LocalTime.of(hour % 24, minute);
            return hour * 60 + minute;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 解析星期文本。
     *
     * @param days 原始文本（{@code MON}~{@code SUN} 或 {@code 1}~{@code 7}）
     * @return 星期集合；非法项跳过
     */
    private static Set<DayOfWeek> parseDays(List<String> days) {
        Set<DayOfWeek> result = new LinkedHashSet<>();
        if (days == null) {
            return result;
        }
        for (String raw : days) {
            if (raw == null) {
                continue;
            }
            String text = raw.trim().toUpperCase(Locale.ROOT);
            if (text.isEmpty()) {
                continue;
            }
            try {
                if (text.length() == 1) {
                    int n = Integer.parseInt(text);
                    if (n >= 1 && n <= 7) {
                        result.add(DayOfWeek.of(n));
                    }
                    continue;
                }
                // 支持 3 字母缩写（MON~SUN）与完整名（MONDAY~SUNDAY）
                if (text.length() == 3) {
                    result.add(DayOfWeek.valueOf(text + "DAY"));
                } else {
                    result.add(DayOfWeek.valueOf(text));
                }
            } catch (RuntimeException ignored) {
                // 非法星期项跳过，不影响其它项
            }
        }
        return result;
    }

    public boolean enabled() {
        return enable;
    }

    public List<Span> spans() {
        return spans;
    }

    public Set<DayOfWeek> days() {
        return days;
    }

    public int toleranceSeconds() {
        return toleranceSeconds;
    }
}
