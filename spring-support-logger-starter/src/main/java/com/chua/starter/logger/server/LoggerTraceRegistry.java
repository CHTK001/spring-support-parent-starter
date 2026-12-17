package com.chua.starter.logger.server;

import com.chua.common.support.trace.TraceFlow;
import com.chua.starter.logger.LoggerAutoConfiguration;
import com.chua.starter.logger.event.LoggerEvent;
import com.chua.starter.logger.properties.LoggerProperties;
import com.chua.starter.logger.store.LoggerEventBus;
import com.chua.starter.logger.store.LoggerTraceStateStore;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 管理浏览器 SDK 的请求级 trace 登记、双阶段上报与频控。
 *
 * <p>登记、阶段位和频控状态全部交给持久化状态存储，服务端堆内不按客户端数量保留
 * Map；请求身份来自 LoggerIdentityProvider 的认证身份契约，不使用 X-Trace-Id 作为
 * 身份或鉴权材料。</p>
 */
public class LoggerTraceRegistry {

    private static final long WINDOW_MS = 60_000L;
    private static final long BLOCK_MS = 30 * 60_000L;
    private static final long TRACE_TTL_MS = 60 * 60_000L;

    private final LoggerEventBus bus;
    private final LoggerTraceStateStore stateStore;
    private final LoggerProperties properties;

    public LoggerTraceRegistry(LoggerEventBus bus,
                               LoggerTraceStateStore stateStore, LoggerProperties properties) {
        this.bus = bus;
        this.stateStore = stateStore;
        this.properties = properties;
    }

    public Map<String, Object> register(String userId, String app) {
        long now = System.currentTimeMillis();
        RegisterResult result = stateStore.transaction(tx -> {
            LoggerTraceStateStore.RateState oldRate = tx.lockRate(userId, app, "trace", now);
            if (oldRate.blockedUntil() > now) { return new RegisterResult(null, oldRate.blockedUntil()); }
            int limit = Math.max(1, properties.getServer().getTraceRequestsPerMinute());
            long windowStart = now - (now % WINDOW_MS);
            int count = oldRate.windowStart() == windowStart ? oldRate.count() : 0;
            if (count >= limit) {
                long blockedUntil = now + BLOCK_MS;
                tx.saveRate(new LoggerTraceStateStore.RateState(userId, app, "trace", windowStart, count, blockedUntil, now));
                return new RegisterResult(null, blockedUntil);
            }
            tx.saveRate(new LoggerTraceStateStore.RateState(userId, app, "trace", windowStart, count + 1, 0L, now));
            String traceId = TraceFlow.generator(null).newTraceId();
            tx.createTrace(new LoggerTraceStateStore.TraceState(traceId, userId, app, now, now + TRACE_TTL_MS, 0));
            return new RegisterResult(Map.of("traceId", traceId, "expiresInMs", TRACE_TTL_MS), 0L);
        });
        if (result.blockedUntil() > now) { throw blocked(result.blockedUntil()); }
        return Objects.requireNonNull(result.response());
    }

    public void report(String userId, String app, String traceId, String phase,
                       String method, String path, Integer status, Long durationMs,
                       String requestBody, String responseBody) {
        long now = System.currentTimeMillis();
        if (traceId == null || traceId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "traceId 不能为空");
        }
        int phaseBit = switch (phase == null ? "" : phase) {
            case "request" -> 1;
            case "response" -> 2;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "phase 只能是 request 或 response");
        };
        LoggerEvent event = stateStore.transaction(tx -> {
            LoggerTraceStateStore.RateState rate = tx.lockRate(userId, app, "trace", now);
            if (rate.blockedUntil() > now) { throw blocked(rate.blockedUntil()); }
            LoggerTraceStateStore.TraceState trace = tx.lockTrace(traceId);
            if (trace == null || trace.expiresAt() <= now) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "traceId 未登记或已过期");
            }
            if (!trace.userId().equals(userId) || !trace.app().equals(app)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "traceId 不属于当前用户与应用");
            }
            if ((trace.phases() & phaseBit) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "该 trace 阶段已上报");
            }
            if (phaseBit == 2 && (trace.phases() & 1) == 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "响应阶段必须晚于请求阶段");
            }
            LoggerEvent row = new LoggerEvent()
                    .setTs(now)
                    .setApp(app)
                    .setInstance(LoggerAutoConfiguration.instanceId())
                    .setLevel("INFO")
                    .setLogger("logger-sdk.trace")
                    .setThread("browser")
                    .setTraceId(traceId)
                    .setMessage("request".equals(phase) ? "SDK request started" : "SDK request completed")
                    .setMdc(Map.of(
                            "phase", phase,
                            "method", safe(method, 16),
                            "path", safe(path, 512),
                            "status", status == null ? "" : String.valueOf(status),
                            "durationMs", durationMs == null ? "" : String.valueOf(Math.max(0L, durationMs)),
                            "requestBody", safe(requestBody, 2048),
                            "responseBody", safe(responseBody, 2048)));
            tx.append(row);
            tx.updateTracePhases(traceId, trace.phases() | phaseBit);
            return row;
        });
        bus.publish(List.of(event));
    }

    /** Authenticated, persistent ingest admission and event append share one JDBC transaction. */
    public int ingest(String userId, String app, List<LoggerEvent> events) {
        long now = System.currentTimeMillis();
        IngestResult result = stateStore.transaction(tx -> {
            LoggerTraceStateStore.RateState oldRate = tx.lockRate(userId, app, "ingest", now);
            if (oldRate.blockedUntil() > now) return new IngestResult(0, oldRate.blockedUntil());
            int limit = Math.max(1, properties.getServer().getIngestRequestsPerMinute());
            long windowStart = now - (now % WINDOW_MS);
            int count = oldRate.windowStart() == windowStart ? oldRate.count() : 0;
            if (count >= limit) {
                long blockedUntil = now + BLOCK_MS;
                tx.saveRate(new LoggerTraceStateStore.RateState(userId, app, "ingest",
                        windowStart, count, blockedUntil, now));
                return new IngestResult(0, blockedUntil);
            }
            tx.saveRate(new LoggerTraceStateStore.RateState(userId, app, "ingest",
                    windowStart, count + 1, 0L, now));
            for (LoggerEvent event : events) {
                event.setApp(app).setTraceId(null);
                if ("logger-sdk.trace".equals(event.getLogger())) event.setLogger("browser");
                if (event.getMdc() != null && event.getMdc().containsKey("phase")) {
                    java.util.HashMap<String, String> mdc = new java.util.HashMap<>(event.getMdc());
                    mdc.remove("phase");
                    event.setMdc(mdc.isEmpty() ? null : Map.copyOf(mdc));
                }
                tx.append(event);
            }
            return new IngestResult(events.size(), 0L);
        });
        if (result.blockedUntil() > now) throw blocked(result.blockedUntil());
        if (!events.isEmpty()) bus.publish(events);
        return result.accepted();
    }

    public List<Map<String, Object>> blocked() {
        long now = System.currentTimeMillis();
        List<Map<String, Object>> result = new ArrayList<>();
        for (LoggerTraceStateStore.RateState state : stateStore.findBlocked(now, 500)) {
            result.add(Map.of("userId", state.userId(), "app", state.app(), "category", state.category(),
                    "blockedUntil", state.blockedUntil()));
        }
        return result;
    }

    public int unblock(String scope, String value) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "解除目标不能为空");
        }
        if (!"app".equals(scope) && !"user".equals(scope)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "scope 只能是 app 或 user");
        }
        return stateStore.clearBlocked(scope, value, System.currentTimeMillis());
    }

    private ResponseStatusException blocked(long until) {
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "SDK 请求频率超限，已封锁 30 分钟；blockedUntil=" + until);
    }

    private static String safe(String value, int maxLength) {
        if (value == null) return "";
        String clean = value.replace('\r', ' ').replace('\n', ' ').trim();
        return clean.length() <= maxLength ? clean : clean.substring(0, maxLength);
    }

    private record RegisterResult(Map<String, Object> response, long blockedUntil) { }
    private record IngestResult(int accepted, long blockedUntil) { }
}
