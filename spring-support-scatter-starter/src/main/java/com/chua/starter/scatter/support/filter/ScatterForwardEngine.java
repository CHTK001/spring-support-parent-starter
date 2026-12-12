package com.chua.starter.scatter.support.filter;

import com.chua.common.support.network.client.ClientResponse;
import com.chua.common.support.network.client.HttpClientBuilder;
import com.chua.common.support.network.client.HttpClientFactory;
import com.chua.common.support.network.discovery.Discovery;
import com.chua.common.support.network.http.HttpMethod;
import com.chua.common.support.scatter.Scatter;
import com.chua.starter.scatter.support.metrics.ScatterMetrics;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * self-balance 转发引擎：候选选择、故障转移（重试其它实例）、超时与熔断。
 *
 * <p>与 Servlet 解耦：入参是请求快照，出参是转发结果，便于在无容器环境下做真实链路验证。
 * 转发语义保持原 Filter 口径：只按 {@code protocol=http} 选实例；失败且未交付响应时由调用方本地兜底。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public class ScatterForwardEngine {

    /**
     * 连接/读取超时（毫秒）；&le;0 用 utils 缺省。
     */
    private final long timeoutMillis;

    /**
     * 最大重试次数（0 = 不重试）。
     */
    private final int retries;

    /**
     * 熔断器；{@code null} 表示未启用。
     */
    private final ScatterPeerBreaker breaker;

    /**
     * 转发统计（可为 {@code null}）。
     */
    private final ScatterMetrics metrics;

    /**
     * 路由与路径排除选项。
     */
    private final ScatterRoutingOptions routing;

    /**
     * 是否流式转发响应体（收到响应头即交付、逐块中继）。
     */
    private final boolean streaming;

    /**
     * 构造方法（关闭元数据路由与路径排除）。
     *
     * @param options 转发容错选项
     * @param metrics 转发统计（可为 {@code null}）
     */
    public ScatterForwardEngine(ScatterForwardOptions options, ScatterMetrics metrics) {
        this(options, ScatterRoutingOptions.disabled(), metrics);
    }

    /**
     * 构造方法。
     *
     * @param options 转发容错选项
     * @param routing 路由与路径排除选项
     * @param metrics 转发统计（可为 {@code null}）
     */
    public ScatterForwardEngine(ScatterForwardOptions options, ScatterRoutingOptions routing,
                                ScatterMetrics metrics) {
        ScatterForwardOptions effective = options == null ? ScatterForwardOptions.defaults() : options;
        this.timeoutMillis = effective.timeoutMillis();
        this.retries = effective.retries();
        this.breaker = effective.breakerThreshold() <= 0
                ? null : new ScatterPeerBreaker(effective.breakerThreshold(), effective.breakerCooldownMillis());
        this.routing = routing == null ? ScatterRoutingOptions.disabled() : routing;
        this.metrics = metrics;
        this.streaming = effective.streaming();
    }

    /**
     * 执行一次 self-balance 转发决策。
     *
     * @param scatter         scatter 聚合入口
     * @param servicePath     服务分组
     * @param selfServerId    本节点业务端点 serverId（与组网 self 条目区分）
     * @param balanceStrategy 负载均衡策略
     * @param request         请求快照
     * @return 转发结果
     */
    public Outcome forward(Scatter scatter, String servicePath, String selfServerId,
                           String balanceStrategy, Request request) {
        return forward(scatter, servicePath, selfServerId, balanceStrategy, request, false);
    }

    /**
     * 执行一次 self-balance 转发决策（可带排空标记）。
     *
     * @param scatter         scatter 聚合入口
     * @param servicePath     服务分组
     * @param selfServerId    本节点业务端点 serverId（与组网 self 条目区分）
     * @param balanceStrategy 负载均衡策略
     * @param request         请求快照
     * @param drained         是否处于排空状态（排空时一律本地放行，不再对外转发）
     * @return 转发结果
     */
    public Outcome forward(Scatter scatter, String servicePath, String selfServerId,
                           String balanceStrategy, Request request, boolean drained) {
        if (drained) {
            recordSkipped("drained");
            return Outcome.local();
        }
        if (excludedByPath(request.pathAndQuery())) {
            recordSkipped("path-excluded");
            return Outcome.local();
        }
        long startNanos = System.nanoTime();

        List<Discovery> candidates;
        List<Discovery> routed = routedCandidates(scatter, servicePath, selfServerId, request);
        if (routed != null && !routed.isEmpty()) {
            candidates = routed;
        } else if (routed != null && !routing.fallbackNormal()) {
            // 路由头存在但没有匹配实例：按配置本地处理，避免把流量打错版本
            recordSkipped("route-miss");
            return Outcome.local();
        } else {
            candidates = normalCandidates(scatter, servicePath, selfServerId, balanceStrategy);
            if (candidates.isEmpty()) {
                // 池内没有其它实例，或选中自己 → 本地放行
                recordLocal();
                return Outcome.local();
            }
        }
        if (candidates.size() > retries + 1) {
            candidates = candidates.subList(0, retries + 1);
        }

        int attempts = 0;
        Exception lastError = null;
        for (Discovery target : candidates) {
            if (breaker != null && !breaker.allow(target.getServerId())) {
                continue;
            }
            if (attempts > 0) {
                recordRetried();
            }
            attempts++;
            if (streaming) {
                StreamingAttempt streamedAttempt = attemptStreaming(request, target);
                if (streamedAttempt != null) {
                    if (breaker != null) {
                        breaker.recordSuccess(target.getServerId());
                    }
                    recordStreamed();
                    recordForwarded(target.getServerId(), elapsedMillis(startNanos));
                    return new Outcome(Status.DELIVERED, target, streamedAttempt.response(),
                            streamedAttempt.streaming(), null);
                }
                // 流式发送失败（响应头未交付）与整段同口径：计失败并尝试下一候选
                lastError = new java.io.IOException("streaming forward failed: " + target.getHost()
                        + ":" + target.getPort());
                if (breaker != null) {
                    breaker.recordFailure(target.getServerId());
                }
                recordPeerFailed(target.getServerId(), elapsedMillis(startNanos));
                continue;
            }
            try {
                Response response = attempt(request, target);
                if (breaker != null) {
                    breaker.recordSuccess(target.getServerId());
                }
                recordForwarded(target.getServerId(), elapsedMillis(startNanos));
                return new Outcome(Status.DELIVERED, target, response, null);
            } catch (Exception e) {
                lastError = e;
                if (breaker != null) {
                    breaker.recordFailure(target.getServerId());
                }
                recordPeerFailed(target.getServerId(), elapsedMillis(startNanos));
                log.warn("[Scatter] 转发 {} -> {}:{} 失败: {} ({})",
                        request.pathAndQuery(), target.getHost(), target.getPort(), e.getMessage(),
                        e.getCause() == null ? "-" : e.getCause().getMessage());
            }
        }

        if (attempts == 0) {
            // 候选全部处于熔断冷却期：按跳过处理，本地兜底
            recordSkipped("circuit-open");
            return Outcome.local();
        }
        recordFailed(elapsedMillis(startNanos));
        return Outcome.failed(lastError);
    }

    /**
     * 判断路径是否命中排除前缀。
     *
     * @param pathAndQuery 路径与查询串
     * @return {@code true} 表示永不转发
     */
    private boolean excludedByPath(String pathAndQuery) {
        if (pathAndQuery == null || routing.excludePrefixes().isEmpty()) {
            return false;
        }
        for (String prefix : routing.excludePrefixes()) {
            if (prefix != null && !prefix.isBlank() && pathAndQuery.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 计算普通负载均衡候选：选中实例在前，按重试名额补足其它 http 实例。
     *
     * @param scatter         scatter 聚合入口
     * @param servicePath     服务分组
     * @param selfServerId    本节点业务端点 serverId
     * @param balanceStrategy 负载均衡策略
     * @return 候选列表；池内无其它实例返回空
     */
    private List<Discovery> normalCandidates(Scatter scatter, String servicePath,
                                             String selfServerId, String balanceStrategy) {
        Discovery selected;
        try {
            selected = scatter.discovery().getService(servicePath, balanceStrategy, "http");
        } catch (Exception e) {
            log.debug("[Scatter] 选择目标实例失败: {}", e.getMessage());
            selected = null;
        }
        if (selected == null || selfServerId.equals(selected.getServerId())) {
            return List.of();
        }
        return orderCandidates(scatter, servicePath, selfServerId, selected);
    }

    /**
     * 按请求头做元数据路由：命中返回匹配实例（按权重降序）；未启用或请求头缺失返回 {@code null}。
     *
     * @param scatter      scatter 聚合入口
     * @param servicePath  服务分组
     * @param selfServerId 本节点业务端点 serverId
     * @param request      请求快照
     * @return 匹配实例列表（可能为空）；未启用返回 {@code null}
     */
    private List<Discovery> routedCandidates(Scatter scatter, String servicePath,
                                             String selfServerId, Request request) {
        String metadataKey = routing.metadataKey();
        if (metadataKey == null) {
            return null;
        }
        String routeValue = firstHeader(request, routing.routeHeader());
        if (routeValue == null || routeValue.isBlank()) {
            return null;
        }
        List<Discovery> matched = new ArrayList<>();
        Set<Discovery> all;
        try {
            all = scatter.discovery().getServiceAll(servicePath);
        } catch (Exception e) {
            all = null;
        }
        if (all == null) {
            return matched;
        }
        for (Discovery candidate : all) {
            if (candidate == null || candidate.getServerId() == null) {
                continue;
            }
            if (!"http".equalsIgnoreCase(candidate.getProtocol())
                    || selfServerId.equals(candidate.getServerId())) {
                continue;
            }
            Map<String, String> metadata = candidate.getMetadata() == null
                    ? Map.of() : candidate.getMetadata();
            if (routeValue.equals(metadata.get(metadataKey))) {
                matched.add(candidate);
            }
        }
        matched.sort(java.util.Comparator.comparingDouble(Discovery::getWeight).reversed());
        return matched;
    }

    /**
     * 读取请求头首个值（头名大小写不敏感）。
     *
     * @param request 请求快照
     * @param name    头名
     * @return 头值；缺失返回 {@code null}
     */
    private static String firstHeader(Request request, String name) {
        if (name == null) {
            return null;
        }
        for (Map.Entry<String, List<String>> entry : request.headers().entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)
                    && entry.getValue() != null && !entry.getValue().isEmpty()) {
                return entry.getValue().get(0);
            }
        }
        return null;
    }

    /**
     * 计算自开始时间以来的耗时（毫秒）。
     *
     * @param startNanos {@link System#nanoTime()} 起点
     * @return 耗时（毫秒）
     */
    private static long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    /**
     * 候选顺序：先由负载均衡选中的实例，再按成员表顺序补足重试名额。
     *
     * @param scatter      scatter 聚合入口
     * @param servicePath  服务分组
     * @param selfServerId 本节点业务端点 serverId
     * @param selected     负载均衡选中的实例
     * @return 候选列表
     */
    private List<Discovery> orderCandidates(Scatter scatter, String servicePath, String selfServerId,
                                            Discovery selected) {
        if (retries <= 0) {
            // 常态（不重试）：返回单元素不可变列表，避免每请求 ArrayList 分配
            return List.of(selected);
        }
        List<Discovery> candidates = new ArrayList<>();
        candidates.add(selected);
        Set<Discovery> all;
        try {
            all = scatter.discovery().getServiceAll(servicePath);
        } catch (Exception e) {
            all = null;
        }
        if (all == null) {
            return candidates;
        }
        for (Discovery candidate : all) {
            if (candidates.size() >= retries + 1) {
                break;
            }
            if (candidate == null || candidate.getServerId() == null) {
                continue;
            }
            if (!"http".equalsIgnoreCase(candidate.getProtocol())) {
                continue;
            }
            if (selfServerId.equals(candidate.getServerId())
                    || candidate.getServerId().equals(selected.getServerId())) {
                continue;
            }
            candidates.add(candidate);
        }
        return candidates;
    }

    /**
     * 向单个目标执行一次 HTTP 转发。
     *
     * @param request 请求快照
     * @param target  目标实例
     * @return 上游响应
     * @throws Exception 连接/读取失败
     */
    private Response attempt(Request request, Discovery target) throws Exception {
        ClientResponse response = buildRequest(request, target).execute();
        Map<String, String> headers = response.getHeaders() == null
                ? Map.of() : response.getHeaders().toMap();
        return new Response(response.getStatusCode(), headers, response.getBody());
    }

    /**
     * 向单个目标执行一次流式转发：仅发送请求并读到响应头，响应体以流交出。
     *
     * <p>返回 {@code null} 表示发送阶段失败（连接/发送未拿到响应头），
     * 调用方按整段口径计失败并尝试下一候选；响应头一旦命中即不可回退。</p>
     *
     * @param request 请求快照
     * @param target  目标实例
     * @return 流式响应句柄；发送失败返回 {@code null}
     */
    private StreamingAttempt attemptStreaming(Request request, Discovery target) {
        ClientResponse response;
        try {
            response = buildRequest(request, target).executeStreaming();
        } catch (Exception e) {
            log.warn("[Scatter] 流式转发 {} -> {}:{} 发送失败，将尝试下一候选: {} ({})",
                    request.pathAndQuery(), target.getHost(), target.getPort(), e.getMessage(),
                    e.getCause() == null ? "-" : e.getCause().getMessage());
            return null;
        }
        Map<String, String> headers = response.getHeaders() == null
                ? Map.of() : response.getHeaders().toMap();
        long startNanos = System.nanoTime();
        StreamingResponse streaming = new StreamingResponse(response.getStatusCode(), headers,
                response.getBodyStream(), response, () -> {
                    if (metrics != null) {
                        metrics.recordStreamBroken();
                    }
                }, () -> elapsedMillis(startNanos));
        return new StreamingAttempt(new Response(response.getStatusCode(), headers, null), streaming,
                response.getBodyStream());
    }

    /**
     * 构建转发请求（整段与流式共用）。
     *
     * @param request 请求快照
     * @param target  目标实例
     * @return 已填请求头/请求体/超时的构建器
     */
    private HttpClientBuilder buildRequest(Request request, Discovery target) {
        HttpClientBuilder builder = HttpClientFactory.of("http://" + target.getHost() + ":" + target.getPort())
                .path(request.pathAndQuery())
                .method(request.method());
        if (timeoutMillis > 0) {
            builder.connectTimeout(timeoutMillis).readTimeout(timeoutMillis);
        }
        for (Map.Entry<String, List<String>> entry : request.headers().entrySet()) {
            for (String value : entry.getValue()) {
                builder.header(entry.getKey(), value);
            }
        }
        if (request.body() != null && request.body().length > 0) {
            builder.body(request.body());
        }
        return builder;
    }

    /**
     * 出口侧断流回调：响应头已交付后读取失败时只关流收口，不再重试其它实例。
     */
    private void recordStreamed() {
        if (metrics != null) {
            metrics.recordStreamed();
        }
    }

    /**
     * 记录一次本地放行。
     */
    private void recordLocal() {
        if (metrics != null) {
            metrics.recordLocal();
        }
    }

    /**
     * 记录一次转发成功（带对端）。
     *
     * @param serverId      对端实例标识
     * @param latencyMillis 耗时（毫秒）
     */
    private void recordForwarded(String serverId, long latencyMillis) {
        if (metrics != null) {
            metrics.recordForwarded(serverId, latencyMillis);
        }
    }

    /**
     * 记录一次重试尝试。
     */
    private void recordRetried() {
        if (metrics != null) {
            metrics.recordRetried();
        }
    }

    /**
     * 只记录按对端拆分的失败统计（全局失败在整次请求失败时统一记一次）。
     *
     * @param serverId      对端实例标识
     * @param latencyMillis 耗时（毫秒）
     */
    private void recordPeerFailed(String serverId, long latencyMillis) {
        if (metrics != null) {
            metrics.recordPeerFailure(serverId, latencyMillis);
        }
    }

    /**
     * 记录一次最终转发失败（只记全局计数与样本，不拆对端）。
     *
     * @param latencyMillis 耗时（毫秒）
     */
    private void recordFailed(long latencyMillis) {
        if (metrics != null) {
            metrics.recordFailed(latencyMillis);
        }
    }

    /**
     * 记录一次最终转发失败（带对端）。
     *
     * @param serverId      对端实例标识
     * @param latencyMillis 耗时（毫秒）
     */
    private void recordFailed(String serverId, long latencyMillis) {
        if (metrics != null) {
            metrics.recordFailed(serverId, latencyMillis);
        }
    }

    /**
     * 记录一次跳过。
     *
     * @param reason 跳过原因
     */
    private void recordSkipped(String reason) {
        if (metrics != null) {
            metrics.recordSkipped(reason);
        }
    }

    /**
     * 熔断状态快照（未启用熔断时返回空列表）。
     *
     * @return 各对端熔断状态；熔断未启用返回空
     */
    public java.util.List<ScatterPeerBreaker.BreakerView> breakerSnapshot() {
        return breaker == null ? java.util.List.of() : breaker.snapshot();
    }

    /**
     * 重置熔断状态（未启用熔断时无操作）。
     */
    public void resetBreaker() {
        if (breaker != null) {
            breaker.reset();
        }
    }

    /**
     * 转发结果状态。
     */
    public enum Status {

        /**
         * 本地放行（池内仅自己 / 未选中其它实例 / 候选全部熔断）。
         */
        LOCAL,

        /**
         * 已转发并拿到上游响应。
         */
        DELIVERED,

        /**
         * 所有候选尝试失败。
         */
        FAILED
    }

    /**
     * 请求快照（与 Servlet 解耦）。
     *
     * @param pathAndQuery 路径与查询串（原样透传）
     * @param method       HTTP 方法
     * @param headers      请求头（多值，逐跳头已在调用方剥离）
     * @param body         请求体字节（无体为 {@code null}）
     */
    public record Request(String pathAndQuery, HttpMethod method, Map<String, List<String>> headers, byte[] body) {

        /**
         * 紧凑构造器：请求头做不可变拷贝。
         */
        public Request {
            headers = headers == null ? Map.of() : headers;
        }
    }

    /**
     * 上游响应快照。
     *
     * @param statusCode 状态码
     * @param headers    响应头
     * @param body       响应体字节
     */
    public record Response(int statusCode, Map<String, String> headers, byte[] body) {

        /**
         * 紧凑构造器：响应头做不可变拷贝。
         */
        public Response {
            headers = headers == null ? Map.of() : headers;
        }
    }

    /**
     * 转发结果。
     *
     * @param status   状态
     * @param target   实际命中的目标（未交付时为 {@code null}）
     * @param response 上游响应（未交付时为 {@code null}；流式交付时响应体为 {@code null}）
     * @param streaming 流式响应句柄（整段转发时为 {@code null}；非空时调用方负责关流）
     * @param error    最终异常（未失败时为 {@code null}）
     */
    public record Outcome(Status status, Discovery target, Response response,
                          StreamingResponse streaming, Exception error) {

        /**
         * 兼容构造（整段转发结果）。
         *
         * @param status   状态
         * @param target   实际命中的目标
         * @param response 上游响应
         * @param error    最终异常
         */
        public Outcome(Status status, Discovery target, Response response, Exception error) {
            this(status, target, response, null, error);
        }

        /**
         * 本地放行结果。
         *
         * @return 本地放行
         */
        public static Outcome local() {
            return new Outcome(Status.LOCAL, null, null, null, null);
        }

        /**
         * 失败结果。
         *
         * @param error 最终异常
         * @return 失败
         */
        public static Outcome failed(Exception error) {
            return new Outcome(Status.FAILED, null, null, null, error);
        }
    }

    /**
     * 一次流式发送的内部结果（响应头已到）。
     *
     * @param response 响应头快照（响应体为 {@code null}）
     * @param streaming 流式响应句柄（响应体所有者）
     * @param bodyStream 响应体流（与句柄内的流同一对象）
     */
    private record StreamingAttempt(Response response, StreamingResponse streaming,
                                    java.io.InputStream bodyStream) {
    }

    /**
     * 流式上游响应句柄：响应头已交付，响应体以流中继。
     *
     * <p>关闭即释放上游连接；读取中途失败只收口关流，不再重试其它实例
     * （响应头已回写下游，重试会重复交付）。</p>
     *
     * @param statusCode 状态码
     * @param headers    响应头（防御性拷贝）
     * @param bodyStream 上游响应体流
     * @param upstream   底层流式响应（关流时关闭其响应体）
     * @param onBroken   断流回调（读取失败时调用一次）
     * @param elapsedSupplier 耗时供给（毫秒，当前未用，预留统计口径）
     */
    public record StreamingResponse(int statusCode, Map<String, String> headers,
                                    java.io.InputStream bodyStream, ClientResponse upstream,
                                    Runnable onBroken,
                                    java.util.function.LongSupplier elapsedSupplier)
            implements AutoCloseable {

        /**
         * 紧凑构造器：响应头做不可变拷贝。
         */
        public StreamingResponse {
            headers = headers == null ? Map.of() : headers;
            if (onBroken == null) {
                onBroken = () -> {
                };
            }
            if (elapsedSupplier == null) {
                elapsedSupplier = () -> 0L;
            }
        }

        /**
         * 关闭流式响应并释放上游连接（幂等）。
         */
        @Override
        public void close() {
            if (upstream != null) {
                try {
                    upstream.closeBodyStream();
                } catch (Exception ignore) {
                    // 关流失败不改变交付结论
                }
            }
        }

        /**
         * 将响应体逐块中继到下游输出流；中途读失败时触发断流回调并关流。
         *
         * @param out 下游输出流
         * @return 是否完整中继（{@code true} 读到 EOF，{@code false} 中途断流）
         * @throws java.io.IOException 写下游失败
         */
        public boolean relayTo(java.io.OutputStream out) throws java.io.IOException {
            java.io.InputStream in = bodyStream == null ? java.io.InputStream.nullInputStream() : bodyStream;
            byte[] buffer = new byte[8192];
            try {
                int n;
                while ((n = in.read(buffer)) != -1) {
                    if (n > 0) {
                        out.write(buffer, 0, n);
                        out.flush();
                    }
                }
                out.flush();
                return true;
            } catch (java.io.IOException e) {
                onBroken.run();
                throw e;
            }
        }
    }
}
