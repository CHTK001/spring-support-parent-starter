package com.chua.starter.logger.arthas;

import java.util.List;

/**
 * 一次 Arthas 受限诊断的结构化结果。
 * <p>
 * {@code traceId} 是本次诊断生成的链路标识（与 Logger 的 MDC 口径一致：32 位 hex），
 * {@code parentTraceId} 是发起诊断时线程 MDC 中的当前链路（无则 null）；
 * 二者一起决定集成日志如何与既有链路关联——子诊断链路挂在父链路下，而不是另起孤链。
 * {@code spans} 由 telnet 输出解析得到：根为目标方法，其余为嵌套调用（按出现顺序）；
 * 解析不到结构化行时为空列表，只保留原始输出。
 * </p>
 *
 * @param traceId       本次诊断链路标识（32 位 hex）
 * @param parentTraceId 发起时的父链路标识，可空
 * @param success       telnet 命令是否正常结束（不代表采集到调用）
 * @param message       面向管理员的可读结论
 * @param output        截断后的原始 telnet 输出
 * @param truncated     输出是否被上限截断
 * @param className     目标类全名
 * @param methodName    目标方法名
 * @param spans         解析出的调用节点（按出现顺序）
 * @param capturedAt    采集时刻（毫秒戳）
 * @author CH
 * @since 4.0.0.51
 */
public record LoggerArthasDiagnostic(String traceId,
                                     String parentTraceId,
                                     boolean success,
                                     String message,
                                     String output,
                                     boolean truncated,
                                     String className,
                                     String methodName,
                                     List<Span> spans,
                                     long capturedAt) {

    public LoggerArthasDiagnostic {
        spans = spans == null ? List.of() : List.copyOf(spans);
        output = output == null ? "" : output;
    }

    /**
     * 一次方法调用节点（由 Arthas trace/watch 输出行解析）。
     *
     * @param className   类全名
     * @param methodName  方法名
     * @param startTime   起始毫秒戳（相对本次诊断起点还原）
     * @param endTime     结束毫秒戳
     * @param durationMs  耗时毫秒（Arthas 输出的 cost）
     * @param error       该节点是否抛异常（输出含 throw 标记时为 true）
     * @param depth       嵌套深度（0 为目标方法根节点）
     * @author CH
     * @since 4.0.0.51
     */
    public record Span(String className,
                       String methodName,
                       long startTime,
                       long endTime,
                       long durationMs,
                       boolean error,
                       int depth) {
    }
}
