-- 时间回溯：序号计数表
-- 物理事件表 travel_event_yyyyMMdd 由 JdbcTimeRawEngine 在首次写入时按分片键自动创建（结构固定）
CREATE TABLE IF NOT EXISTS travel_seq (
    id BIGINT NOT NULL,
    seq_value BIGINT NOT NULL,
    PRIMARY KEY (id)
);
