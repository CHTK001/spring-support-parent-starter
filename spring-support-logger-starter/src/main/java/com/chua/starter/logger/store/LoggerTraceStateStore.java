package com.chua.starter.logger.store;

import com.chua.starter.logger.event.LoggerEvent;
import java.util.List;
import java.util.function.Function;

/** 请求生命周期的持久化事务边界；事务失败时状态与事件一起回滚。 */
public interface LoggerTraceStateStore {
    /** 使用独立 JDBC 事务执行回调，成功提交后返回；回调不得发布外部事件。 */
    <T> T transaction(Function<Transaction, T> work);

    /** 有界查询当前封锁状态。 */
    List<RateState> findBlocked(long now, int limit);

    /** 按应用或用户原子清除封锁，并重置窗口计数。 */
    int clearBlocked(String scope, String value, long now);

    /** 所有方法复用同一连接；锁顺序为频控行、trace 行、事件 KV。 */
    interface Transaction {
        /** 获取或创建频控行并加排他锁，直到事务结束。 */
        RateState lockRate(String userId, String app, String category, long now);
        /** 保存已加锁的频控状态。 */
        void saveRate(RateState state);
        /** 获取 trace 并加排他锁，不存在返回 null。 */
        TraceState lockTrace(String traceId);
        /** 插入新登记，不允许覆盖已有 trace。 */
        void createTrace(TraceState state);
        /** 更新已加锁的阶段位。 */
        void updateTracePhases(String traceId, int phases);
        /** 日志事件、计数与应用登记共用本事务，失败必须抛出。 */
        void append(LoggerEvent event);
    }

    /** 请求级 trace 状态；expiresAt 为后端签发时确定的绝对过期时间。 */
    record TraceState(String traceId, String userId, String app, long createdAt, long expiresAt, int phases) { }

    /** 用户与应用的频控状态。 */
    record RateState(String userId, String app, String category, long windowStart, int count,
                     long blockedUntil, long updatedAt) { }
}
