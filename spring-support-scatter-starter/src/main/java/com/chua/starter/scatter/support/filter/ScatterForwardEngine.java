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
        ClientResponse response = builder.execute();
        Map<String, String> headers = response.getHeaders() == null
                ? Map.of() : response.getHeaders().toMap();
        return new Response(response.getStatusCode(), headers, response.getBody());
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
     * @param response 上游响应（未交付时为 {@code null}）
     * @param error    最终异常（未失败时为 {@code null}）
     */
    public record Outcome(Status status, Discovery target, Response response, Exception error) {

        /**
         * 本地放行结果。
         *
         * @return 本地放行
         */
        public static Outcome local() {
            return new Outcome(Status.LOCAL, null, null, null);
        }

        /**
         * 失败结果。
         *
         * @param error 最终异常
         * @return 失败
         */
        public static Outcome failed(Exception error) {
            return new Outcome(Status.FAILED, null, null, error);
        }
    }
}
