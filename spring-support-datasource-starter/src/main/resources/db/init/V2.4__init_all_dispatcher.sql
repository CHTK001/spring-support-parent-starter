-- 消息分发的 JDBC 传输（datasource-bean）所用 outbox 表。
-- 归属：该表由 spring-support-datasource-starter 的 JdbcDispatcherProvider 独占读写；
--       业务只经 DispatcherProvider 契约使用，不直接访问此表。
-- 执行器按「script_name + version」记账；存量库按新文件名补跑。

CREATE TABLE IF NOT EXISTS `sys_queue_message`
(
    `id`            varchar(64)  NOT NULL COMMENT '消息标识（UUID）',
    `topic`         varchar(255) NOT NULL COMMENT '目的地',
    `payload`       longblob     NULL COMMENT '消息体（JSON，UTF-8）',
    `headers`       text         NULL COMMENT '消息头（JSON）',
    `status`        tinyint      NOT NULL DEFAULT 0 COMMENT '0待投递 1投递中 2已完成 3死信',
    `retry_count`   int          NOT NULL DEFAULT 0 COMMENT '已重试次数',
    `next_retry_at` datetime(3)  NOT NULL COMMENT '下次可投递时间',
    `consumer`      varchar(128) NULL COMMENT '领取该消息的实例',
    `created_at`    datetime(3)  NOT NULL COMMENT '入队时间',
    `acked_at`      datetime(3)  NULL COMMENT '完成/转死信时间',
    PRIMARY KEY (`id`),
    KEY `idx_queue_dispatch` (`topic`, `status`, `next_retry_at`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='消息分发 JDBC outbox';
