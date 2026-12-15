package com.chua.starter.logger.arthas;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Arthas telnet 文本输出解析器。
 * <p>
 * 只认 Arthas 4 实际吐出的几类行，避免把终端噪声误当链路数据：
 * </p>
 * <ul>
 *   <li>{@code trace}：每行带 {@code ts=...;cost=...;class=...;method=...;}，
 *       嵌套调用以 {@code ---} 前缀分层（每组 {@code ---} 为一层深度）；</li>
 *   <li>{@code watch}/{@code timecost}：{@code ts=yyyy-MM-dd HH:mm:ss; [cost=Xms] result=...}，
 *       无类/方法字段时归属到本次诊断的目标方法；</li>
 *   <li>异常行：含 {@code AtExceptionExit} 或非空 {@code throwExp} 时判错误节点。</li>
 * </ul>
 * <p>
 * 解析不到任何结构化行时返回空列表（调用方只保留原始输出，不伪造 Span）。
 * 输出字符上限由客户端在调用前截断，本类只做行级解析与条数封顶。
 * </p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public final class ArthasTraceParser {

    /** 单次解析最多保留的节点数，避免超长输出把内存与前端树压垮 */
    static final int MAX_SPANS = 500;

    private static final Pattern TS_TEXT = Pattern.compile("ts=(\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2})");
    private static final Pattern TS_NUM = Pattern.compile("ts=(\\d{10,})");
    private static final Pattern COST = Pattern.compile("cost=([0-9.]+)\\s*(ns|µs|us|ms|s)?");
    /** 真实树节点的 bracket 耗时：`---[12.34ms]...`（TraceView.renderCost 实证） */
    private static final Pattern TREE_COST = Pattern.compile("\\[([0-9.]+)\\s*(ns|µs|us|ms|s)?\\]");
    /** 真实树节点的方法声明：FQCN:method()，方法后缀可带 #行号 */
    private static final Pattern TREE_METHOD = Pattern.compile("([A-Za-z_$][\\w.$]*):([A-Za-z_$<][\\w$<>-]*)\\(\\)");
    /** 真实异常节点：throw:异常类名 #行号 */
    private static final Pattern TREE_THROW = Pattern.compile("throw:([\\w.$]+)");
    private static final Pattern CLASS_NAME = Pattern.compile("(?:^|;)\\s*(?:class|className)=([A-Za-z_$][\\w.$]*)");
    private static final Pattern METHOD_NAME = Pattern.compile("(?:^|;)\\s*(?:method|methodName)=([A-Za-z_$<][\\w$<>-]*)");
    private static final Pattern THROW_NON_NULL = Pattern.compile("throwExp=(?!null\\b)");
    private static final DateTimeFormatter TS_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ArthasTraceParser() {
    }

    /**
     * 解析一次诊断输出为调用节点（按出现顺序，深度由行前缀还原）。
     *
     * @param output          telnet 原始输出（已截断）
     * @param fallbackClass   行内无类名时的归属类（目标类）
     * @param fallbackMethod  行内无方法名时的归属方法（目标方法）
     * @param capturedAt      本次诊断采集时刻（行内时间缺失时的基准）
     * @return 节点列表，无结构化行时为空
     */
    public static List<LoggerArthasDiagnostic.Span> parse(String output, String fallbackClass,
                                                          String fallbackMethod, long capturedAt) {
        if (output == null || output.isBlank()) {
            return List.of();
        }
        List<LoggerArthasDiagnostic.Span> spans = new ArrayList<>();
        long cursor = capturedAt;
        long blockStart = capturedAt;
        for (String raw : output.lines().toList()) {
            if (spans.size() >= MAX_SPANS) {
                break;
            }
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            // 真实 trace 每采样块：先 ts= 树头（定块起始），再树节点行。
            // 树头本身不是 Span，只更新块起始游标；节点行不带 ts，起始时间用块起始 + 同块内已累计时长近似。
            if (line.startsWith("ts=") || line.contains(";ts=")) {
                blockStart = startTime(line, cursor);
                cursor = blockStart;
                // 兼容旧字段行：树头同时带 cost/class/method 时本身就是根节点，不跳过
                if (!line.contains("thread_name=")) {
                    long durationMs = treeDurationMs(line);
                    long end = blockStart + durationMs;
                    cursor = Math.max(cursor, end);
                    spans.add(new LoggerArthasDiagnostic.Span(
                            firstGroup(CLASS_NAME, line, fallbackClass),
                            firstGroup(METHOD_NAME, line, fallbackMethod),
                            blockStart, end, durationMs, isError(line), 0));
                }
                continue;
            }
            if (!isTraceTreeNode(line) && !isLegacyFieldLine(line)) {
                continue;
            }
            long start = blockStart + (spans.isEmpty() ? 0L : Math.max(0L, cursor - blockStart));
            if (spans.isEmpty()) {
                start = blockStart;
            }
            long durationMs = treeDurationMs(line);
            long end = start + durationMs;
            cursor = Math.max(cursor, end);
            String className = firstGroup(TREE_METHOD, line, 1);
            String methodName = firstGroup(TREE_METHOD, line, 2);
            if (className == null) {
                className = firstGroup(CLASS_NAME, line, fallbackClass);
            }
            if (methodName == null) {
                methodName = firstGroup(METHOD_NAME, line, fallbackMethod);
            }
            if (className == null && line.startsWith("throw:")) {
                className = firstGroup(TREE_THROW, line, fallbackClass);
                methodName = fallbackMethod;
            }
            spans.add(new LoggerArthasDiagnostic.Span(
                    className, methodName,
                    start, end, durationMs, isError(line) || line.startsWith("throw:"), depthOf(raw)));
        }
        return List.copyOf(spans);
    }

    /**
     * 是否是真实 trace 树节点行。
     * <p>TraceView 实证格式：步进前缀 `` `---`` / {@code +---} / {@code |---} 后紧跟
     * {@code [耗时]}，或 {@code throw:} 异常节点。命令回显逐字回显不带这三类前缀。</p>
     *
     * @param line 单行（已 trim）
     * @return 是否为树节点行
     */
    static boolean isTraceTreeNode(String line) {
        return line.startsWith("`---[") || line.startsWith("+---[") || line.startsWith("|---[")
                || line.startsWith("throw:");
    }

    /** 旧字段行兼容：{@code --- ts=...;cost=...;class=...;method=...;}（桩与更老版本） */
    static boolean isLegacyFieldLine(String line) {
        return (line.startsWith("---") || line.startsWith("ts=")) && line.contains("cost=");
    }

    /**
     * 是否是数据行（兼容旧口径）：ts= 树头、cost 字段行或真实树节点行。
     * 提示符、横幅、命令回显都不进链路。
     *
     * @param line 单行（已 trim）
     * @return 是否为采样数据行
     */
    static boolean isDataLine(String line) {
        return line.startsWith("ts=") || line.contains("cost=") || line.contains("cost:")
                || isTraceTreeNode(line);
    }

    /**
     * 嵌套深度：TraceView 用树枝前缀表达层级（STEP_FIRST_CHAR=`---、STEP_NORMAL_CHAR=+---）。
     * <p>深度按“缩进前缀里出现的 {@code ---} 段数”还原：根节点为 0，
     * 每多一层嵌套多一个 {@code ---} 段；{@code |} 只做竖线延续占位，不计深度。
     * 旧的分钟级 {@code ---} 分组写法在真实输出中不存在，故不再按分组计数。</p>
     *
     * @param raw 原始行（含前导空白）
     * @return 深度，至少 0
     */
    static int depthOf(String raw) {
        String trimmed = raw.stripLeading();
        if (trimmed.startsWith("`---")) {
            return 0;
        }
        if (trimmed.startsWith("+---")) {
            return 1;
        }
        if (trimmed.startsWith("|---")) {
            return 1;
        }
        // 多层缩进时按分支符号个数近似：`/`+ 为子树标记，深度至少按出现次数递增
        int depth = 0;
        int index = 0;
        while (index < trimmed.length()) {
            if (trimmed.startsWith("+---", index) || trimmed.startsWith("|---", index)) {
                depth++;
                index += 4;
            } else if (trimmed.startsWith("`---", index)) {
                index += 4;
            } else if (trimmed.startsWith("---", index)) {
                depth++;
                index += 3;
            } else if (trimmed.charAt(index) == '|' || trimmed.charAt(index) == ' ') {
                index++;
            } else {
                break;
            }
        }
        return depth;
    }

    /**
     * 行起始时间：优先行内 ts；缺失或不可解析时用游标（上一个节点结束时刻）。
     *
     * @param line   数据行
     * @param cursor 当前游标
     * @return 起始毫秒戳
     */
    static long startTime(String line, long cursor) {
        Matcher text = TS_TEXT.matcher(line);
        if (text.find()) {
            try {
                return LocalDateTime.parse(text.group(1), TS_FORMAT)
                        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            } catch (RuntimeException ignored) {
                // 时间不可解析时回落游标，不丢节点
            }
        }
        Matcher numeric = TS_NUM.matcher(line);
        if (numeric.find()) {
            try {
                long value = Long.parseLong(numeric.group(1));
                // 仅当落在近现在窗口内才当绝对毫秒时间戳（秒级转毫秒）；小数值是相对序号，回落游标
                long now = System.currentTimeMillis();
                if (value >= now - 86_400_000L) {
                    return value;
                }
                if (value >= (now - 86_400_000L) / 1000L && value < now / 1000L + 86_400L) {
                    return value * 1000L;
                }
                return cursor;
            } catch (NumberFormatException ignored) {
                // 同上回落游标
            }
        }
        return cursor;
    }

    /**
     * 行耗时（毫秒）：认 cost 数值与单位（ns/µs/us/ms/s），无单位按毫秒。
     *
     * @param line 数据行
     * @return 耗时毫秒，至少 0
     */
    static long durationMs(String line) {
        Matcher matcher = COST.matcher(line);
        if (!matcher.find()) {
            return 0;
        }
        try {
            double value = Double.parseDouble(matcher.group(1));
            String unit = matcher.group(2) == null ? "ms" : matcher.group(2).toLowerCase(Locale.ROOT);
            double ms = switch (unit) {
                case "ns" -> value / 1_000_000D;
                case "µs", "us" -> value / 1_000D;
                case "s" -> value * 1000D;
                default -> value;
            };
            return Math.max(0L, Math.round(ms));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * 是否错误节点：异常出口或非空 throwExp。
     *
     * @param line 数据行
     * @return 是否抛异常
     */
    static boolean isError(String line) {
        return line.contains("AtExceptionExit") || THROW_NON_NULL.matcher(line).find();
    }

    /**
     * 树节点耗时：优先方括号里的数值（如 {@code [0.12ms]}），无方括号时回落 {@code cost=} 字段口径。
     *
     * @param line 数据行
     * @return 耗时毫秒，至少 0
     */
    static long treeDurationMs(String line) {
        Matcher matcher = TREE_COST.matcher(line);
        if (matcher.find()) {
            try {
                double value = Double.parseDouble(matcher.group(1));
                String unit = matcher.group(2) == null ? "ms" : matcher.group(2).toLowerCase(Locale.ROOT);
                double ms = switch (unit) {
                    case "ns" -> value / 1_000_000D;
                    case "µs", "us" -> value / 1_000D;
                    case "s" -> value * 1000D;
                    default -> value;
                };
                return Math.max(0L, Math.round(ms));
            } catch (NumberFormatException ignored) {
                // 方括号数值不可解析时回落 cost 字段
            }
        }
        return durationMs(line);
    }

    private static String firstGroup(Pattern pattern, String line, int group) {
        Matcher matcher = pattern.matcher(line);
        return matcher.find() ? matcher.group(group) : null;
    }

    private static String firstGroup(Pattern pattern, String line, String fallback) {
        String value = firstGroup(pattern, line, 1);
        return value == null ? fallback : value;
    }
}
