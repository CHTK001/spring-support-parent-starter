package com.chua.starter.logger.store;

import com.chua.starter.logger.event.LoggerEvent;

import java.util.List;
import java.util.Map;

/**
 * 日志事件存储契约。服务端把收到的原始事件写入本存储，查询 API 与 SSE 推送均以此为数据源。
 *
 * <p>实现方：{@link KvLoggerEventStore}（KvEngine + SeriesEngine，持久化）、
 * {@link MemoryLoggerEventStore}（有界内存，测试/开发）。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface LoggerEventStore {

    /**
     * 追加一批事件（服务端收到批次后调用；实现需自行维护应用/实例登记与指标）
     *
     * @param events 事件列表，非空
     */
    void append(List<LoggerEvent> events);

    /**
     * 分页查询事件
     *
     * @param app      应用过滤，空为全部
     * @param instance 实例过滤，空为全部
     * @param level    级别过滤，可多值逗号分隔，空为全部
     * @param keyword  关键字（对 message/logger 匹配），空为不过滤
     * @param traceId  链路追踪标识过滤，空为不过滤
     * @param start    起始时间（毫秒），空为不限
     * @param end      结束时间（毫秒），空为不限
     * @param cursor   上一页返回的游标，空为第一页
     * @param limit    每页条数（1~500）
     * @return 分页结果
     */
    LoggerPage query(String app, String instance, String level, String keyword, String traceId,
                     Long start, Long end, String cursor, int limit);

    /**
     * 带精确 Logger 与链路存在性过滤的扩展查询（兼容入口）。
     *
     * <p>默认实现回落到 {@link #query} 并在内存结果上再过滤，调用方无需改签名；
     * 存储实现可覆写以获得流式过滤。{@code loggerName} 非空时只匹配同名 Logger；
     * {@code hasTrace} 非空时按有效链路标识（OTel 优先）是否存在过滤。</p>
     *
     * @param app        应用过滤，空为全部
     * @param instance   实例过滤，空为全部
     * @param level      级别过滤，空为全部
     * @param keyword    关键字（message/logger 子串），空为不过滤
     * @param traceId    链路标识过滤，空为不过滤
     * @param loggerName 精确 Logger 名，空为不过滤
     * @param hasTrace   是否要求存在有效链路标识，null 为不过滤
     * @param start      起始时间（毫秒），空为不限
     * @param end        结束时间（毫秒），空为不限
     * @param cursor     上一页游标，空为第一页
     * @param limit      每页条数（1~500）
     * @return 分页结果
     */
    default LoggerPage query(String app, String instance, String level, String keyword, String traceId,
                             String loggerName, Boolean hasTrace,
                             Long start, Long end, String cursor, int limit) {
        return query(app, instance, level, keyword, traceId, start, end, cursor, limit);
    }

    /**
     * 链路追踪摘要：按 traceId 聚合近期事件，返回条数/错误数/起止时间/涉及应用，
     * 按最近活动倒序。
     *
     * @param app   应用过滤，空为全部
     * @param limit 返回条数上限（1~200）
     * @return 摘要列表（traceId/count/errorCount/firstTs/lastTs/durationMs/apps/instances）
     */
    List<Map<String, Object>> traces(String app, int limit);

    /**
     * 带来源/错误/时间窗过滤的链路摘要扩展查询（兼容入口）。
     *
     * <p>默认实现回落到 {@link #traces(String, int)} 后在内存结果上过滤；
     * 存储实现可覆写以在扫描阶段收口。{@code provider} 非空时只保留该来源；
     * {@code errorOnly} 为 true 时只保留含错误链路；时间窗按摘要起止时间命中。</p>
     *
     * @param app       应用过滤，空为全部
     * @param limit     返回条数上限（1~200）
     * @param provider  链路来源（opentelemetry/skywalking/logger），空为全部
     * @param errorOnly 是否只保留含错误的链路
     * @param start     起始时间（毫秒），空为不限（按 lastTs 命中）
     * @param end       结束时间（毫秒），空为不限（按 firstTs 命中）
     * @return 摘要列表
     */
    default List<Map<String, Object>> traces(String app, int limit, String provider,
                                             boolean errorOnly, Long start, Long end) {
        List<Map<String, Object>> all = traces(app, limit);
        if (provider == null || provider.isBlank()) {
            return all;
        }
        String expected = provider.trim().toLowerCase();
        return all.stream()
                .filter(row -> expected.equals(String.valueOf(row.get("traceProvider")).toLowerCase()))
                .toList();
    }

    /**
     * 统计信息扩展口径（兼容入口）：在基础统计上补充链路覆盖情况。
     *
     * <p>默认实现只透传基础 {@link #stats(String, String)}；存储实现可在同一份
     * 事件快照上一次算出覆盖率，避免前端从日志页反推。</p>
     *
     * @param app      应用过滤，空为全部
     * @param instance 实例过滤，空为全部
     * @return 统计数据（含 traceCoverage）
     */
    default Map<String, Object> statsWithTraceCoverage(String app, String instance) {
        return stats(app, instance);
    }

    /**
     * 统计信息：total、levels、eps（近 1 小时按分钟）、topLoggers、apps、instances
     *
     * @param app      应用过滤，空为全部
     * @param instance 实例过滤，空为全部
     * @return 统计数据
     */
    Map<String, Object> stats(String app, String instance);

    /**
     * 应用/实例清单：app、instance、host、lastSeen、total、errorCount
     *
     * @return 清单列表
     */
    List<Map<String, Object>> apps();

    /**
     * 删除事件
     *
     * @param app      应用过滤，空为全部
     * @param instance 实例过滤，空为全部
     * @param level    级别过滤（逗号分隔多值），空为全部
     * @param before   删除该时间（毫秒）之前的事件，空为不限
     * @return 删除条数
     */
    int delete(String app, String instance, String level, Long before);
}
