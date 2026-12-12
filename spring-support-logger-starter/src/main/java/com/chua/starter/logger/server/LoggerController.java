package com.chua.starter.logger.server;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.logger.event.LoggerEvent;
import com.chua.starter.logger.properties.LoggerProperties;
import com.chua.starter.logger.store.LoggerEventStore;
import com.chua.starter.logger.store.LoggerPage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 日志检索 API（{@code /v2/logger}）。
 *
 * <p>全部端点返回统一 {@link ReturnResult} 信封；{@code /stream} 为 SSE 长连。
 * 另提供浏览器 JS 推送入口：{@code GET /sdk.js} 加载零依赖 SDK，
 * {@code POST /ingest} 批量接收前端日志事件（与 TCP 通道同构：入库 + SSE 实时转发）。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@RestController
@RequestMapping("/v2/logger")
public class LoggerController {

    /**
     * 单页上限
     */
    private static final int MAX_LIMIT = 500;

    /**
     * 单次推送批量上限
     */
    private static final int MAX_BATCH = 1000;

    /**
     * 链路摘要单页上限
     */
    private static final int MAX_TRACE_LIMIT = 200;

    /**
     * 浏览器 SDK 脚本资源路径
     */
    private static final String SDK_RESOURCE = "com/chua/starter/logger/logger-sdk.js";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final LoggerEventStore store;
    private final LoggerSseBroker broker;
    private final LoggerTraceRegistry traceRegistry;
    private final LoggerIdentityProvider identityProvider;
    private final LoggerProperties properties;

    /**
     * @param store       日志存储
     * @param broker      SSE 推送
     * @param properties  模块配置
     */
    public LoggerController(LoggerEventStore store, LoggerSseBroker broker,
                            LoggerTraceRegistry traceRegistry, LoggerIdentityProvider identityProvider,
                            LoggerProperties properties) {
        this.store = store;
        this.broker = broker;
        this.traceRegistry = traceRegistry;
        this.identityProvider = identityProvider;
        this.properties = properties;
    }

    /**
     * 应用/实例清单
     *
     * @return 清单
     */
    @GetMapping("/apps")
    public ReturnResult<List<Map<String, Object>>> apps() {
        return ReturnResult.list(store.apps());
    }

    /**
     * 分页查询日志
     *
     * @param app      应用过滤
     * @param instance 实例过滤
     * @param level    级别过滤（逗号分隔多值）
     * @param keyword    关键字
     * @param traceId    链路追踪标识过滤
     * @param logger     精确 Logger 名过滤（与 keyword 的子串匹配区分）
     * @param hasTrace   是否只保留带有效链路标识的事件（true=只要有链路，false=只要无链路）
     * @param start      起始时间（毫秒）
     * @param end        结束时间（毫秒）
     * @param cursor     翻页游标
     * @param limit      每页条数（1~500）
     * @return 分页结果
     */
    @GetMapping("/events")
    public ReturnResult<LoggerPage> events(@RequestParam(required = false) String app,
                                           @RequestParam(required = false) String instance,
                                           @RequestParam(required = false) String level,
                                           @RequestParam(required = false) String keyword,
                                           @RequestParam(required = false) String traceId,
                                           @RequestParam(required = false, name = "logger") String loggerName,
                                           @RequestParam(required = false) Boolean hasTrace,
                                           @RequestParam(required = false) Long start,
                                           @RequestParam(required = false) Long end,
                                           @RequestParam(required = false) String cursor,
                                           @RequestParam(defaultValue = "100") int limit) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_LIMIT));
        return ReturnResult.ok(store.query(app, instance, level, keyword, traceId, loggerName, hasTrace,
                start, end, cursor, safeLimit));
    }

    /**
     * 链路追踪摘要：按 traceId 聚合近期事件（条数/错误数/起止/涉及应用）
     *
     * @param app       应用过滤
     * @param limit     返回条数上限（1~200）
     * @param provider  链路来源（opentelemetry/skywalking/logger），空为全部
     * @param errorOnly 是否只保留含错误的链路
     * @param start     起始时间（毫秒），空为不限
     * @param end       结束时间（毫秒），空为不限
     * @return 摘要列表
     */
    @GetMapping("/traces")
    public ReturnResult<List<Map<String, Object>>> traces(@RequestParam(required = false) String app,
                                                          @RequestParam(defaultValue = "50") int limit,
                                                          @RequestParam(required = false) String provider,
                                                          @RequestParam(required = false, defaultValue = "false") boolean errorOnly,
                                                          @RequestParam(required = false) Long start,
                                                          @RequestParam(required = false) Long end) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_TRACE_LIMIT));
        return ReturnResult.list(store.traces(app, safeLimit, provider, errorOnly, start, end));
    }

    /**
     * 统计信息（total/levels/eps/topLoggers/apps/instances/traceCoverage）
     *
     * @param app      应用过滤
     * @param instance 实例过滤
     * @return 统计数据（含链路覆盖率 traceCoverage）
     */
    @GetMapping("/stats")
    public ReturnResult<Map<String, Object>> stats(@RequestParam(required = false) String app,
                                                    @RequestParam(required = false) String instance) {
        return ReturnResult.ok(store.statsWithTraceCoverage(app, instance));
    }

    /**
     * 统计完整快照流，与 /stats 使用同一真实存储口径，默认订阅整个日志中心。
     *
     * @param app 应用过滤
     * @param instance 实例过滤
     * @return stats / stats-error / heartbeat 事件流
     */
    @GetMapping(value = "/stats/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter statsStream(@RequestParam(required = false) String app,
                                  @RequestParam(required = false) String instance) {
        return broker.subscribeStats(app, instance);
    }

    /**
     * 删除事件
     *
     * @param app      应用过滤
     * @param instance 实例过滤
     * @param level    级别过滤（逗号分隔多值）
     * @param before   删除该时间（毫秒）之前的事件
     * @return 删除条数
     */
    @DeleteMapping("/events")
    public ReturnResult<Integer> delete(@RequestParam(required = false) String app,
                                        @RequestParam(required = false) String instance,
                                        @RequestParam(required = false) String level,
                                        @RequestParam(required = false) Long before) {
        int deleted = store.delete(app, instance, level, before);
        broker.invalidateStats(app, instance);
        return ReturnResult.ok(deleted);
    }

    /**
     * 浏览器/JS 日志推送入口。请求体支持三种形态：事件数组、单事件对象、
     * {@code {"events":[...]}} 包装；单批上限 {@value #MAX_BATCH} 条。
     *
     * <p>必须经过宿主认证并提供合法 {@code x-logger-app}。事件中的 app、traceId、
     * SkyWalking 标识与 phase 字段不会作为服务端请求生命周期记录。可选共享密钥
     * {@code plugin.logger.server.ingest-token} 作为额外校验。</p>
     *
     * @param request 请求（取头）
     * @param body    事件载荷
     * @return 接收条数
     */
    @PostMapping(value = "/ingest", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ReturnResult<Integer> ingest(HttpServletRequest request,
                                        @RequestBody(required = false) JsonNode body) {
        LoggerIdentityProvider.Identity identity = requireIdentity();
        String expected = properties.getServer().getIngestToken();
        if (expected != null && !expected.isBlank()) {
            String token = request.getHeader("x-logger-token");
            if (!expected.equals(token)) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "ingest token 不匹配");
            }
        }
        String app = requireApp(identity, request.getHeader("x-logger-app"));
        List<LoggerEvent> events = parseEvents(body);
        long now = System.currentTimeMillis();
        for (LoggerEvent event : events) {
            if (event.getTs() <= 0) {
                event.setTs(now);
            }
            // SkyWalking / OpenTelemetry 标识必须由服务端 Agent/采集链写入，不能信任浏览器 SDK 自报。
            event.setApp(app).setTraceId(null)
                    .setSkywalkingTraceId(null).setSkywalkingSegmentId(null).setSkywalkingSpanId(null)
                    .setOtelTraceId(null).setOtelSpanId(null);
            if (event.getLevel() == null || event.getLevel().isBlank()) {
                event.setLevel("INFO");
            }
        }
        return ReturnResult.ok(traceRegistry.ingest(identity.userId(), app, events));
    }

    /** 为当前已认证用户与应用登记一个新的请求级 traceId。 */
    @PostMapping(value = "/trace/register", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ReturnResult<Map<String, Object>> registerTrace(HttpServletRequest request,
                                                           @RequestBody(required = false) JsonNode body) {
        LoggerIdentityProvider.Identity identity = requireIdentity();
        String app = requireApp(identity, firstNonBlank(request.getHeader("x-logger-app"), text(body, "app")));
        return ReturnResult.ok(traceRegistry.register(identity.userId(), app));
    }

    /** 登记请求前/响应后阶段；任一阶段对同一 traceId 只允许成功一次。 */
    @PostMapping(value = "/trace/report", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ReturnResult<Void> reportTrace(HttpServletRequest request, @RequestBody JsonNode body) {
        LoggerIdentityProvider.Identity identity = requireIdentity();
        String app = requireApp(identity, request.getHeader("x-logger-app"));
        traceRegistry.report(identity.userId(), app,
                text(body, "traceId"), text(body, "phase"), text(body, "method"), text(body, "path"),
                integer(body, "status"), longValue(body, "durationMs"),
                text(body, "requestBody"), text(body, "responseBody"));
        return ReturnResult.ok(null);
    }

    /** 管理员查看仍处于封锁期的 SDK 身份。 */
    @GetMapping("/trace/blocked")
    public ReturnResult<List<Map<String, Object>>> blockedTraces(HttpServletRequest request) {
        requireAdmin();
        return ReturnResult.list(traceRegistry.blocked());
    }

    /** 管理员按应用或用户解除 SDK 频控封锁。 */
    @PostMapping(value = "/trace/unblock", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ReturnResult<Integer> unblockTrace(HttpServletRequest request, @RequestBody JsonNode body) {
        requireAdmin();
        return ReturnResult.ok(traceRegistry.unblock(text(body, "scope"), text(body, "value")));
    }

    private LoggerIdentityProvider.Identity requireIdentity() {
        LoggerIdentityProvider.Identity identity = identityProvider.currentIdentity();
        if (identity != null && identity.userId() != null && !identity.userId().isBlank()) {
            return identity;
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Logger 写入与封锁管理 API 需要有效登录身份");
    }

    private void requireAdmin() {
        if (!requireIdentity().admin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅管理员可管理 SDK 封锁");
        }
    }

    private String requireApp(LoggerIdentityProvider.Identity identity, String app) {
        if (app == null || !app.trim().matches("[A-Za-z0-9_.-]{1,128}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "x-logger-app 仅支持 1~128 位字母、数字、点、横线或下划线");
        }
        String normalized = app.trim();
        if (!identity.canWriteApp(normalized)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前身份无该应用的日志写入权限");
        }
        return normalized;
    }

    private static String firstNonBlank(String first, String second) {
        return first == null || first.isBlank() ? second : first;
    }

    private static String text(JsonNode body, String name) {
        JsonNode value = body == null ? null : body.get(name);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static Integer integer(JsonNode body, String name) {
        JsonNode value = body == null ? null : body.get(name);
        return value == null || !value.canConvertToInt() ? null : value.asInt();
    }

    private static Long longValue(JsonNode body, String name) {
        JsonNode value = body == null ? null : body.get(name);
        return value == null || !value.canConvertToLong() ? null : value.asLong();
    }

    /**
     * 浏览器 JS SDK（零依赖 UMD 脚本）：{@code <script src="/v2/logger/sdk.js"></script>}
     * 后调 {@code LoggerJS.init({...})} 即可采集 console/异常并批量推送。
     *
     * @throws IOException 资源读取失败
     */
    @GetMapping(value = "/sdk.js", produces = "application/javascript;charset=utf-8")
    public void sdk(HttpServletResponse response) throws IOException {
        response.setContentType("application/javascript;charset=utf-8");
        response.setHeader("Cache-Control", "no-cache");
        try (InputStream in = new ClassPathResource(SDK_RESOURCE).getInputStream()) {
            in.transferTo(response.getOutputStream());
        }
    }

    /**
     * 实时日志流（SSE；事件名 log / heartbeat / open）。
     * 订阅可带过滤条件（与 /events 同口径），服务端过滤后再推送。
     *
     * @param app      应用过滤
     * @param instance 实例过滤
     * @param level    级别过滤（逗号分隔多值）
     * @param keyword  关键字过滤
     * @param traceId  链路追踪标识过滤
     * @return SSE emitter
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestParam(required = false) String app,
                             @RequestParam(required = false) String instance,
                             @RequestParam(required = false) String level,
                             @RequestParam(required = false) String keyword,
                             @RequestParam(required = false) String traceId) {
        return broker.subscribe(app, instance, level, keyword, traceId);
    }

    /**
     * 解析推送载荷为数组：兼容 [事件...]、单事件、{"events":[...]} 三种形态；
     * 单条解析失败跳过，不阻断整批。
     */
    private List<LoggerEvent> parseEvents(JsonNode body) {
        List<LoggerEvent> events = new ArrayList<>();
        if (body == null || body.isNull()) {
            return events;
        }
        JsonNode array = body;
        if (body.isObject() && body.has("events") && body.get("events").isArray()) {
            array = body.get("events");
        }
        if (array.isArray()) {
            for (JsonNode node : array) {
                if (events.size() >= MAX_BATCH) {
                    break;
                }
                LoggerEvent event = toEvent(node);
                if (event != null) {
                    events.add(event);
                }
            }
            return events;
        }
        LoggerEvent single = toEvent(body);
        if (single != null) {
            events.add(single);
        }
        return events;
    }

    private LoggerEvent toEvent(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        try {
            return MAPPER.treeToValue(node, LoggerEvent.class);
        } catch (Exception e) {
            return null;
        }
    }
}
