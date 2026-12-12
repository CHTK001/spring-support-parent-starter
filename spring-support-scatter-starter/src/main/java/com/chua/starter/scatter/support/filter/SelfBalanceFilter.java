package com.chua.starter.scatter.support.filter;

import com.chua.common.support.network.http.HttpMethod;
import com.chua.common.support.scatter.Scatter;
import com.chua.common.support.utils.StringUtils;
import com.chua.starter.scatter.support.metrics.ScatterMetrics;
import com.chua.starter.scatter.support.runtime.ScatterRuntimeState;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * self-balance Filter：本节点收到请求时，按负载均衡从 scatter 服务池选中一个 HTTP 实例；
 * 选中其它节点则反向代理转发，选中自己（或池内仅自己）则本地放行。
 *
 * <p>跳过条件（不转发，直接本地处理，并计入跳过原因统计）：</p>
 * <ul>
 *   <li>请求带防循环标记头 {@link #FORWARDED_MARKER_HEADER}（来自对端节点转发）</li>
 *   <li>WebSocket 升级请求（{@code Upgrade} 头或 {@code Connection: Upgrade}）</li>
 *   <li>SSE 请求（{@code Accept} 含 {@code text/event-stream}，流式转发开启时除外）</li>
 *   <li>异步请求已开始（{@code isAsyncStarted()}）</li>
 *   <li>multipart 上传，或请求体超过 {@code maxForwardBodyBytes}</li>
 * </ul>
 *
 * <p>转发执行交给 {@link ScatterForwardEngine}：支持连接/读取超时、失败后按服务池顺序重试其它实例、
 * 以及对端连续失败熔断；全部候选失败或熔断时本地放行兜底。</p>
 *
 * <p>转发语义：剥离逐跳头（Host / Connection / Content-Length / Transfer-Encoding 等），
 * 追加 {@code X-Forwarded-For} / {@code X-Forwarded-Proto} / {@code X-Forwarded-Host} 与防循环标记头，
 * 请求体字节透传，响应状态码、响应头（同样剥离逐跳头）与响应体按同口径回写。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class SelfBalanceFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(SelfBalanceFilter.class);

    /**
     * 防循环转发标记头：携带该头的请求说明来自对端 scatter 节点转发，本地直接处理，不再二次选路。
     */
    public static final String FORWARDED_MARKER_HEADER = "X-Scatter-Forwarded";

    /**
     * 逐跳请求头：转发时从上游请求剥离。
     */
    private static final Set<String> HOP_BY_HOP_REQUEST_HEADERS = Set.of(
            "connection", "content-length", "transfer-encoding", "host", "keep-alive",
            "proxy-connection", "proxy-authorization", "proxy-authenticate", "te", "trailer", "upgrade");

    /**
     * 逐跳响应头：回写时从下游响应剥离（Content-Length 由本容器按实际回传字节重新设置）。
     */
    private static final Set<String> HOP_BY_HOP_RESPONSE_HEADERS = Set.of(
            "connection", "content-length", "transfer-encoding", "keep-alive",
            "proxy-authenticate", "te", "trailer", "upgrade");

    /**
     * scatter 聚合入口（已启动）。
     */
    private final Scatter scatter;

    /**
     * 服务分组（发现路径）。
     */
    private final String servicePath;

    /**
     * 负载均衡策略：weight / random / round。
     */
    private final String balanceStrategy;

    /**
     * 本节点业务端点 serverId（区别于组网 self 条目的 nodeId）。
     */
    private final String selfServerId;

    /**
     * 转发请求体大小上限（字节）；&le;0 不限制。
     */
    private final long maxForwardBodyBytes;

    /**
     * 转发统计（可为 {@code null}：Filter 单独使用时不做统计）。
     */
    private final ScatterMetrics metrics;

    /**
     * 转发引擎（超时 / 重试 / 熔断）。
     */
    private final ScatterForwardEngine engine;

    /**
     * 运行期状态（排空 / 策略覆盖）；可为 {@code null}（不启用运行期控制）。
     */
    private final ScatterRuntimeState state;

    /**
     * 是否流式转发响应体；开启时 SSE 请求不再跳过、直接走流式中继。
     */
    private final boolean streaming;

    /**
     * 构造方法（默认容错选项，不带统计）。
     *
     * @param scatter              scatter 聚合入口
     * @param servicePath          服务分组（发现路径）
     * @param balanceStrategy      负载均衡策略
     * @param selfServerId         本节点业务端点 serverId
     * @param maxForwardBodyBytes  转发请求体大小上限（字节）
     */
    public SelfBalanceFilter(Scatter scatter, String servicePath, String balanceStrategy,
                             String selfServerId, long maxForwardBodyBytes) {
        this(scatter, servicePath, balanceStrategy, selfServerId, maxForwardBodyBytes,
                null, ScatterForwardOptions.defaults(), null, ScatterRoutingOptions.disabled());
    }

    /**
     * 构造方法（默认容错选项 + 统计）。
     *
     * @param scatter              scatter 聚合入口
     * @param servicePath          服务分组（发现路径）
     * @param balanceStrategy      负载均衡策略
     * @param selfServerId         本节点业务端点 serverId
     * @param maxForwardBodyBytes  转发请求体大小上限（字节）
     * @param metrics              转发统计（可为 {@code null}）
     */
    public SelfBalanceFilter(Scatter scatter, String servicePath, String balanceStrategy,
                             String selfServerId, long maxForwardBodyBytes, ScatterMetrics metrics) {
        this(scatter, servicePath, balanceStrategy, selfServerId, maxForwardBodyBytes,
                metrics, ScatterForwardOptions.defaults(), null, ScatterRoutingOptions.disabled());
    }

    /**
     * 构造方法（带容错选项，不含运行期状态）。
     *
     * @param scatter              scatter 聚合入口
     * @param servicePath          服务分组（发现路径）
     * @param balanceStrategy      负载均衡策略
     * @param selfServerId         本节点业务端点 serverId
     * @param maxForwardBodyBytes  转发请求体大小上限（字节）
     * @param metrics              转发统计（可为 {@code null}）
     * @param options              转发容错选项
     */
    public SelfBalanceFilter(Scatter scatter, String servicePath, String balanceStrategy,
                             String selfServerId, long maxForwardBodyBytes, ScatterMetrics metrics,
                             ScatterForwardOptions options) {
        this(scatter, servicePath, balanceStrategy, selfServerId, maxForwardBodyBytes, metrics, options,
                null, ScatterRoutingOptions.disabled());
    }

    /**
     * 构造方法。
     *
     * @param scatter              scatter 聚合入口
     * @param servicePath          服务分组（发现路径）
     * @param balanceStrategy      负载均衡策略（配置缺省值）
     * @param selfServerId         本节点业务端点 serverId
     * @param maxForwardBodyBytes  转发请求体大小上限（字节）
     * @param metrics              转发统计（可为 {@code null}）
     * @param options              转发容错选项
     * @param state                运行期状态（可为 {@code null}）
     * @param routing              路由与路径排除选项
     */
    public SelfBalanceFilter(Scatter scatter, String servicePath, String balanceStrategy,
                             String selfServerId, long maxForwardBodyBytes, ScatterMetrics metrics,
                             ScatterForwardOptions options, ScatterRuntimeState state,
                             ScatterRoutingOptions routing) {
        this.scatter = scatter;
        this.servicePath = servicePath;
        this.balanceStrategy = balanceStrategy == null || balanceStrategy.isBlank() ? "weight" : balanceStrategy;
        this.selfServerId = selfServerId;
        this.maxForwardBodyBytes = maxForwardBodyBytes;
        this.metrics = metrics;
        this.state = state;
        this.streaming = options != null && options.streaming();
        this.engine = new ScatterForwardEngine(options, routing, metrics);
    }

    /**
     * 熔断状态快照（未启用熔断或未装 Filter 时返回空列表）。
     *
     * @return 各对端熔断状态
     */
    public java.util.List<ScatterPeerBreaker.BreakerView> breakerSnapshot() {
        return engine.breakerSnapshot();
    }

    /**
     * 重置熔断状态（未启用熔断时无操作）。
     */
    public void resetBreaker() {
        engine.resetBreaker();
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest req) || !(response instanceof HttpServletResponse resp)) {
            chain.doFilter(request, response);
            return;
        }
        String skipReason = skipReason(req);
        if (skipReason != null) {
            recordSkipped(skipReason);
            chain.doFilter(request, response);
            return;
        }
        HttpMethod method = resolveMethod(req.getMethod());
        ScatterForwardEngine.Request snapshot;
        try {
            snapshot = snapshot(req, method);
        } catch (IOException e) {
            log.warn("[Scatter] 读取请求体失败，本地放行: {}", e.getMessage());
            chain.doFilter(request, response);
            return;
        }
        ScatterForwardEngine.Outcome outcome =
                engine.forward(scatter, servicePath, selfServerId,
                        state == null ? balanceStrategy : state.effectiveStrategy(balanceStrategy),
                        snapshot, state != null && state.isDrained());
        if (outcome.status() == ScatterForwardEngine.Status.DELIVERED) {
            if (outcome.streaming() != null) {
                writeStreamingResponse(outcome.streaming(), resp);
                return;
            }
            writeResponse(outcome.response(), resp);
            return;
        }
        // 本地放行（池内仅自己 / 未选中其它实例 / 全部候选失败或熔断）
        chain.doFilter(request, response);
    }

    /**
     * 判断请求是否参与 self-balance 转发；命中跳过条件时返回原因。
     *
     * @param request 当前请求
     * @return 跳过原因；{@code null} 表示可参与转发
     */
    private String skipReason(HttpServletRequest request) {
        if (request.getHeader(FORWARDED_MARKER_HEADER) != null) {
            return "marker";
        }
        String upgrade = request.getHeader("Upgrade");
        String connection = request.getHeader("Connection");
        if ((upgrade != null && !upgrade.isBlank())
                || (connection != null && connection.toLowerCase(Locale.ROOT).contains("upgrade"))) {
            return "websocket";
        }
        String accept = request.getHeader("Accept");
        if (!streaming && accept != null && accept.contains("text/event-stream")) {
            return "sse";
        }
        if (request.isAsyncStarted()) {
            return "async";
        }
        String contentType = request.getContentType();
        if (contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("multipart/")) {
            return "multipart";
        }
        if (maxForwardBodyBytes > 0 && request.getContentLengthLong() > maxForwardBodyBytes) {
            return "body-too-large";
        }
        return null;
    }

    /**
     * 构造与 Servlet 解耦的请求快照（剥离逐跳头、追加链路头与防循环标记）。
     *
     * @param request 当前请求
     * @param method  上游方法
     * @return 请求快照
     * @throws IOException 读取请求体失败
     */
    private ScatterForwardEngine.Request snapshot(HttpServletRequest request, HttpMethod method)
            throws IOException {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        Enumeration<String> names = request.getHeaderNames();
        while (names != null && names.hasMoreElements()) {
            String name = names.nextElement();
            if (name == null || HOP_BY_HOP_REQUEST_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            List<String> values = new ArrayList<>();
            Enumeration<String> headerValues = request.getHeaders(name);
            while (headerValues != null && headerValues.hasMoreElements()) {
                values.add(headerValues.nextElement());
            }
            if (!values.isEmpty()) {
                headers.put(name, values);
            }
        }
        String remoteAddr = request.getRemoteAddr();
        String forwardedFor = request.getHeader("X-Forwarded-For");
        String clientIp = forwardedFor == null || forwardedFor.isBlank()
                ? remoteAddr : forwardedFor + ", " + remoteAddr;
        if (clientIp != null && !clientIp.isBlank()) {
            headers.put("X-Forwarded-For", List.of(clientIp));
        }
        if (request.getScheme() != null) {
            headers.put("X-Forwarded-Proto", List.of(request.getScheme()));
        }
        String host = request.getHeader("Host");
        if (host != null && !host.isBlank()) {
            headers.put("X-Forwarded-Host", List.of(host));
        }
        headers.put(FORWARDED_MARKER_HEADER, List.of(selfServerId));
        return new ScatterForwardEngine.Request(buildPathAndQuery(request), method, headers,
                readBody(request, method));
    }

    /**
     * 回写上游响应（剥离逐跳头，按实际字节重设 Content-Length）。
     *
     * @param response 上游响应
     * @param resp     下游响应
     * @throws IOException 写出响应失败
     */
    private void writeResponse(ScatterForwardEngine.Response response, HttpServletResponse resp)
            throws IOException {
        resp.setStatus(response.statusCode());
        for (Map.Entry<String, String> entry : response.headers().entrySet()) {
            String name = entry.getKey();
            if (name == null || HOP_BY_HOP_RESPONSE_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            resp.setHeader(name, entry.getValue());
        }
        byte[] body = response.body();
        if (body != null && body.length > 0) {
            resp.setContentLength(body.length);
            resp.getOutputStream().write(body);
            resp.getOutputStream().flush();
        }
    }

    /**
     * 流式回写上游响应：先写响应头（剥离逐跳头），再逐块中继响应体。
     *
     * <p>响应头已交付后中途断流只关流收口、不再交给本地链处理（避免重复交付）；
     * 内容长度头在流式下不回写真实长度，由容器按 chunked 写出。</p>
     *
     * @param streaming 流式响应句柄
     * @param resp      下游响应
     * @throws IOException 写出响应失败
     */
    private void writeStreamingResponse(ScatterForwardEngine.StreamingResponse streaming,
                                        HttpServletResponse resp) throws IOException {
        try (streaming) {
            resp.setStatus(streaming.statusCode());
            for (Map.Entry<String, String> entry : streaming.headers().entrySet()) {
                String name = entry.getKey();
                if (name == null || HOP_BY_HOP_RESPONSE_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                resp.setHeader(name, entry.getValue());
            }
            try {
                streaming.relayTo(resp.getOutputStream());
            } catch (IOException e) {
                log.warn("[Scatter] 流式转发中途断流，已关流收口不再重试: {}", e.getMessage());
            }
        }
    }

    /**
     * 读取请求体字节（GET / HEAD / OPTIONS 无请求体）。
     *
     * @param request 当前请求
     * @param method  上游方法
     * @return 请求体字节；无请求体返回 {@code null}
     * @throws IOException 读取失败
     */
    private byte[] readBody(HttpServletRequest request, HttpMethod method) throws IOException {
        if (method == HttpMethod.GET || method == HttpMethod.HEAD || method == HttpMethod.OPTIONS) {
            return null;
        }
        if (maxForwardBodyBytes > 0 && request.getContentLengthLong() > maxForwardBodyBytes) {
            return null;
        }
        return request.getInputStream().readAllBytes();
    }

    /**
     * 拼接转发路径（含上下文路径与查询串）。
     *
     * @param request 当前请求
     * @return 形如 {@code /ctx/api/x? a=b} 的路径
     */
    private String buildPathAndQuery(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String query = request.getQueryString();
        return StringUtils.isEmpty(query) ? uri : uri + "?" + query;
    }

    /**
     * 解析上游 HTTP 方法。
     *
     * @param method 请求方法名
     * @return {@link HttpMethod}；未知方法回落 {@code GET}
     */
    private HttpMethod resolveMethod(String method) {
        if (method == null) {
            return HttpMethod.GET;
        }
        try {
            return HttpMethod.valueOf(method.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            log.debug("[Scatter] 未知请求方法 {}，按 GET 转发", method);
            return HttpMethod.GET;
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
}
