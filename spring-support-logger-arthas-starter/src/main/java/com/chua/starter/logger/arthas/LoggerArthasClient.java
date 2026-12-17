package com.chua.starter.logger.arthas;

import com.chua.common.support.trace.TraceContext;
import com.chua.common.support.trace.TraceFlow;
import com.chua.common.support.trace.arthas.ArthasTraceSource;
import com.chua.starter.logger.event.LoggerEvent;
import com.taobao.arthas.agent.attach.ArthasAgent;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.Consumer;

/**
 * Logger 的 Arthas 本进程客户端：attach、受限诊断与集成日志的唯一落点。
 * <p>
 * 链路数据面供 {@code ArthasOtnlEngine}（SPI 名 {@code arthas}）读侧消费；
 * 集成日志面把每次诊断落成 {@link LoggerEvent} 经 {@code LoggerEventBus} 发布到既有存储与 SSE，
 * 不自建表、不另建队列。每条事件带本次诊断的 {@code traceId} 与发起线程的父链路
 * {@code parentTraceId}（MDC），与 Logger 既有链路口径一致：子诊断挂父链下。
 * </p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public final class LoggerArthasClient {

    /** 应用名回落键：与 LoggerAutoConfiguration.resolveAppName 同口径（配置优先，其次 spring 属性） */
    static final String TRACE_ID_KEY = "traceId";
    static final String PARENT_TRACE_ID_KEY = "parentTraceId";

    private final LoggerArthasProperties properties;
    private final ArthasTelnetClient telnet;
    private final ConcurrentLinkedDeque<LoggerArthasDiagnostic> ring = new ConcurrentLinkedDeque<>();
    private volatile Consumer<List<LoggerEvent>> eventPublisher = events -> {
    };
    private volatile boolean attached;
    private volatile String attachMessage = "未 attach（telnet 数据面仍可用）";

    /**
     * @param properties 本桥配置
     */
    public LoggerArthasClient(LoggerArthasProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties");
        this.telnet = new ArthasTelnetClient(properties);
        this.attached = false;
    }

    /**
     * 注入集成日志发布器（自动配置在 LoggerEventBus 可用时绑定；缺失保持空发布，不落日志）。
     *
     * @param publisher 事件发布器
     */
    public void setEventPublisher(Consumer<List<LoggerEvent>> publisher) {
        this.eventPublisher = publisher == null ? events -> {
        } : publisher;
    }

    /**
     * 是否已在本进程 attach 成功（或由外部 javaagent/arthas-boot 挂载时 telnet 可连）。
     *
     * @return attach 状态
     */
    public boolean isAttached() {
        return attached;
    }

    /**
     * attach 结论（面向管理员提示：成功/已挂载/失败原因）。
     *
     * @return attach 消息
     */
    public String attachMessage() {
        return attachMessage;
    }

    /**
     * attach 当前 JVM 的 Arthas 4（仅本进程；远程项目 attach 仍归 server 模块）。
     * <p>
     * 幂等：重复调用直接返回当前状态。attach 失败只降级为“telnet 数据面不可用”，
     * 不拖垮宿主启动——Arthas 本身缺失或权限不足时日志链路照常工作。
     * </p>
     *
     * @return 是否 attach 成功
     */
    public boolean attach() {
        if (attached) {
            return true;
        }
        try {
            // Arthas 4 attach 入口为 attach(Map)（官方 arthas-agent-attach）。
            // 键名必须带 arthas. 前缀：Configure 类标 @Config(prefix="arthas")，
            // BinderUtils 按 prefix + "." + 字段名绑定（字节码实证）；裸键 telnetPort 绑不上，
            // 会回落 arthas.properties 的 3658（实测三次）。overrideAll 只在
            // tryToLoadArthasProperties 里决定 properties 源置顶/置底，缺省为 false 时
            // properties 垫底、attach Map（addFirst）生效，无需再写系统属性。
            java.util.Map<String, String> args = new java.util.LinkedHashMap<>();
            args.put("arthas.telnetPort", String.valueOf(properties.getTelnetPort()));
            args.put("arthas.httpPort", "-1");
            args.put("arthas.ip", properties.getHost());
            args.put("arthas.sessionTimeout", String.valueOf(Math.max(60, properties.getTimeoutSeconds() + 300)));
            ArthasAgent.attach(args);
            attached = true;
            attachMessage = "Arthas 已 attach 本进程（telnet 端口 " + properties.getTelnetPort() + "）";
            log.info("[Arthas] 本进程 attach 成功: {}", attachMessage);
        } catch (Throwable e) {
            String detail = e.getMessage() == null ? "无细节" : e.getMessage();
            attachMessage = "本进程 attach 失败：" + e.getClass().getSimpleName() + "（" + detail
                    + "）；telnet 数据面不可用，日志与既有链路不受影响";
            log.warn("[Arthas] {}", attachMessage);
        }
        return attached;
    }

    /**
     * 执行一次受限方法诊断并落集成日志（trace 命令，结构可解析则进链路环形缓冲）。
     *
     * @param className 精确类全名
     * @param methodName 精确方法名
     * @param maxSamples 采样次数（1~5，超限抛可读异常）
     * @param timeoutSeconds 采样期限（秒，1~15）
     * @param telnetPort Arthas telnet 端口
     * @return 结构化诊断结果（同时已发布集成日志事件）
     */
    public LoggerArthasDiagnostic diagnose(String className, String methodName, int maxSamples,
                                           int timeoutSeconds, int telnetPort) {
        long capturedAt = System.currentTimeMillis();
        // 链路标识统一由门户生成：有父上下文就派生 child（父 traceId 挂靠），否则新建。
        // 门户上下文缺失时回落 MDC（第三方库只写 MDC 的场景），仍不自己造 ID。
        TraceContext parentCtx = TraceFlow.current();
        TraceContext ctx = parentCtx == null ? TraceFlow.start() : TraceFlow.child(parentCtx);
        String traceId = ctx.traceId();
        String parentTraceId = parentCtx != null ? parentCtx.traceId() : mdcParentTraceId(traceId);
        // 参数校验在 telnet 客户端内完成：不合法直接抛可读异常，不落诊断、不发集成日志。
        // 诊断期间把标识写给 arthas 来源（TraceFlow.fromSource("arthas") 读系统属性回退），结束后还原。
        String prevTrace = System.getProperty(ArthasTraceSource.PROP_TRACE_ID);
        String prevSpan = System.getProperty(ArthasTraceSource.PROP_SPAN_ID);
        ArthasTelnetClient.TelnetResult result;
        try {
            System.setProperty(ArthasTraceSource.PROP_TRACE_ID, traceId);
            System.setProperty(ArthasTraceSource.PROP_SPAN_ID, ctx.spanId());
            result = TraceFlow.supply(ctx, () -> telnet.trace(className, methodName, maxSamples, timeoutSeconds, telnetPort));
        } finally {
            restoreProperty(ArthasTraceSource.PROP_TRACE_ID, prevTrace);
            restoreProperty(ArthasTraceSource.PROP_SPAN_ID, prevSpan);
        }
        List<LoggerArthasDiagnostic.Span> spans = ArthasTraceParser.parse(
                result.output(), className, methodName, capturedAt);
        String cleaned = result.output() == null ? "" : result.output().replace(result.marker(), "[诊断状态]");
        boolean truncated = cleaned.length() >= properties.getMaxOutputChars();
        String message = result.completed()
                ? (spans.isEmpty() ? "命令已正常结束；未解析到结构化调用行，请检查原始输出" : "命令已正常结束；采样行已结构化进链路")
                : "达到时间或输出上限，已发送中断；采样行已按可得部分结构化";
        var diagnostic = new LoggerArthasDiagnostic(traceId, parentTraceId, result.completed(),
                message, cleaned, truncated, className, methodName, spans, capturedAt);
        offer(diagnostic);
        publish(diagnostic);
        return diagnostic;
    }

    /**
     * 最近的诊断链路（最新在前）。
     *
     * @return 诊断列表快照
     */
    public List<LoggerArthasDiagnostic> diagnostics() {
        return List.copyOf(ring);
    }

    /**
     * 按 traceId 取诊断。
     *
     * @param traceId 链路标识
     * @return 诊断，不存在返回 null
     */
    public LoggerArthasDiagnostic diagnostic(String traceId) {
        if (traceId == null || traceId.isBlank()) {
            return null;
        }
        for (LoggerArthasDiagnostic diagnostic : ring) {
            if (traceId.equals(diagnostic.traceId())) {
                return diagnostic;
            }
        }
        return null;
    }

    /**
     * 关闭：注销进程级登记；telnet 为短连接，无常驻资源需释放。
     */
    public void close() {
        LoggerArthasHolder.unregister(this);
    }

    /**
     * 诊断目标方法。
     *
     * @return 配置
     */
    public LoggerArthasProperties properties() {
        return properties;
    }

    /**
     * 实例标识（pid@host，与 LoggerAutoConfiguration.instanceId 同口径）。
     *
     * @return 实例标识
     */
    static String instanceId() {
        try {
            return ManagementFactory.getRuntimeMXBean().getName();
        } catch (Exception e) {
            return "unknown";
        }
    }

    /**
     * 发起线程的父链路回落：门户上下文缺失时读 MDC（第三方库只写 MDC 的场景）。
     *
     * @param ownTraceId 本次诊断链路（避免误把自己当父）
     * @return 父链路标识，无则 null
     */
    static String mdcParentTraceId(String ownTraceId) {
        String parent = MDC.get(PARENT_TRACE_ID_KEY);
        if (parent == null || parent.isBlank() || parent.equals(ownTraceId)) {
            parent = MDC.get(TRACE_ID_KEY);
        }
        return parent == null || parent.isBlank() || parent.equals(ownTraceId) ? null : parent;
    }

    /**
     * 还原系统属性：原值为 null 时清掉，避免把本次诊断的标识留在进程上。
     *
     * @param key  属性名
     * @param prev 原值
     */
    static void restoreProperty(String key, String prev) {
        if (prev == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, prev);
        }
    }

    private void offer(LoggerArthasDiagnostic diagnostic) {
        int capacity = Math.max(1, properties.getMaxTraces());
        ring.addFirst(diagnostic);
        while (ring.size() > capacity) {
            ring.pollLast();
        }
    }

    /**
     * 集成日志发布：一行诊断结论 + 每个采样节点一行（节点行带 class/method/cost）。
     * 发布失败只降级告警，不回滚已采集的链路数据。
     */
    private void publish(LoggerArthasDiagnostic diagnostic) {
        List<LoggerEvent> events = new ArrayList<>();
        String app = serviceName();
        String instance = instanceId();
        Map<String, String> baseMdc = new LinkedHashMap<>();
        baseMdc.put("arthas.traceId", diagnostic.traceId());
        if (diagnostic.parentTraceId() != null) {
            baseMdc.put("arthas.parentTraceId", diagnostic.parentTraceId());
        }
        baseMdc.put("arthas.class", diagnostic.className());
        baseMdc.put("arthas.method", diagnostic.methodName());
        // 诊断结论行：ERROR/WARN 决定前端颜色，不把“未采样到”误报 ERROR
        LoggerEvent head = new LoggerEvent()
                .setTs(diagnostic.capturedAt())
                .setApp(app).setInstance(instance)
                .setLevel(diagnostic.success() ? "INFO" : "WARN")
                .setThread(Thread.currentThread().getName())
                .setLogger("arthas.diagnostic")
                .setTraceId(diagnostic.traceId())
                .setMessage("[Arthas] " + diagnostic.className() + "#" + diagnostic.methodName()
                        + " " + diagnostic.message() + "（采样节点 " + diagnostic.spans().size() + "）")
                .setMdc(new LinkedHashMap<>(baseMdc));
        events.add(head);
        for (LoggerArthasDiagnostic.Span span : diagnostic.spans()) {
            Map<String, String> mdc = new LinkedHashMap<>(baseMdc);
            mdc.put("arthas.costMs", String.valueOf(span.durationMs()));
            mdc.put("arthas.depth", String.valueOf(span.depth()));
            events.add(new LoggerEvent()
                    .setTs(span.startTime())
                    .setApp(app).setInstance(instance)
                    .setLevel(span.error() ? "ERROR" : "INFO")
                    .setThread(Thread.currentThread().getName())
                    .setLogger("arthas.trace")
                    .setTraceId(diagnostic.traceId())
                    .setMessage("[Arthas] " + span.className() + "#" + span.methodName()
                            + " cost=" + span.durationMs() + "ms" + (span.error() ? " 异常出口" : ""))
                    .setMdc(mdc));
        }
        try {
            eventPublisher.accept(events);
        } catch (Exception | LinkageError e) {
            log.warn("[Arthas] 集成日志发布失败（链路数据已保留）: {}", e.getMessage());
        }
    }

    private String serviceName() {
        String configured = properties.getServiceName();
        if (configured != null && !configured.isBlank()) {
            return configured.trim();
        }
        String fromProperty = System.getProperty("spring.application.name");
        if (fromProperty != null && !fromProperty.isBlank()) {
            return fromProperty.trim();
        }
        String fromEnv = System.getenv("SPRING_APPLICATION_NAME");
        return fromEnv == null || fromEnv.isBlank() ? "unknown" : fromEnv.trim();
    }
}
