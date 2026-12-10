-- =====================================================================
-- V1.0__init_all_asynctask.sql - 异步任务台账
-- 通道: INIT 同步建表（由 spring-support-datasource-starter 的 FlywayLikePopulator 执行）
-- 约束: 三库自兼容（MySQL 8 / PostgreSQL 12 / Oracle 12c）
--   1. 字段以表名为前缀
--   2. 不使用方言专属关键字与内联 COMMENT
--   3. 64 位整型统一 NUMERIC(19, 0)（毫秒时间戳与计数都用它）
--   4. 主键由 ORM 生成，不使用 AUTO_INCREMENT / 序列
-- =====================================================================

-- =====================================================
-- 异步任务台账 (sys_async_task)
-- 用途: 任务实例的可查询、可恢复快照；不存进度帧与执行日志
-- =====================================================
CREATE TABLE IF NOT EXISTS sys_async_task (
    -- 任务标识（主键，引擎生成）
    task_id             VARCHAR(128)  NOT NULL,
    -- 链路标识：一次提交及其派生任务共享
    task_trace_id       VARCHAR(128),
    -- 父任务标识
    parent_task_id      VARCHAR(128),
    -- 处理器名
    handler             VARCHAR(255),
    -- 业务参数
    param               VARCHAR(512),
    -- 状态: CREATED/QUEUED/COOLING/RUNNING/CANCELLING/SUCCEEDED/FAILED/TIMEOUT/CANCELLED/SKIPPED
    state               VARCHAR(20),
    -- 已完成轮次
    attempt             INT,
    -- 计划轮次
    replay              INT,
    -- 任务链深度
    depth               INT,
    -- 计划执行时刻（毫秒）；立即执行为 0
    plan_at             NUMERIC(19, 0) DEFAULT 0,
    -- 受理时间（毫秒）
    created_at          NUMERIC(19, 0) DEFAULT 0,
    -- 开始时间（毫秒）
    start_at            NUMERIC(19, 0) DEFAULT 0,
    -- 结束时间（毫秒）
    finish_at           NUMERIC(19, 0) DEFAULT 0,
    -- 耗时（毫秒）
    cost_ms             NUMERIC(19, 0) DEFAULT 0,
    -- 失败原因
    error               VARCHAR(1000),
    -- 结果文本（大结果请放文件存储，这里放路径或摘要）
    result              VARCHAR(4000),
    -- 执行节点
    node_id             VARCHAR(128),
    -- 提交人（sys_user_id）
    owner_user_id       NUMERIC(19, 0),
    -- 标签（逗号分隔）
    tags                VARCHAR(512),

    PRIMARY KEY (task_id),
    -- 链路查询
    KEY `idx_sys_async_task_trace` (`task_trace_id`),
    -- 状态 + 时间：列表与恢复扫描
    KEY `idx_sys_async_task_state_created` (`state`, `created_at`)
);
