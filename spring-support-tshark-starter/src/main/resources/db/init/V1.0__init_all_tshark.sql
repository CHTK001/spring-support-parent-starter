-- 网络抓包唯一建表入口，归 spring-support-tshark-starter。
-- 由 datasource-starter 的 FlywayLike 扫描 classpath*:db/init/*.sql。
-- 既有表名及列保持兼容；主库保存会话，各会话的 SQLite 报文库由本模块登记。
-- 存量库缺失列由本模块 TsharkSchemaGuard 按列检查后补齐。

CREATE TABLE IF NOT EXISTS `ms_tshark_session` (
    `id`                            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `ms_tshark_session_name`        VARCHAR(128) DEFAULT NULL            COMMENT '会话名称',
    `ms_tshark_session_interface`   VARCHAR(128) DEFAULT NULL            COMMENT '抓包网卡',
    `ms_tshark_session_source`      VARCHAR(16) DEFAULT 'live'            COMMENT '来源: live 实时抓包 / import 导入 pcap',
    `ms_tshark_session_filter`      VARCHAR(512) DEFAULT NULL            COMMENT 'BPF 过滤器',
    `ms_tshark_session_status`      TINYINT      DEFAULT 0               COMMENT '状态: 0停止 1运行中 2异常',
    `ms_tshark_session_last_error`  VARCHAR(2000) DEFAULT NULL           COMMENT '异常原因/停止说明',
    `ms_tshark_session_file_size`   BIGINT       DEFAULT 0               COMMENT 'pcap 文件大小(字节)',
    `ms_tshark_session_max_size`    INT          DEFAULT 0               COMMENT '会话大小上限(MB)，0=不限',
    `ms_tshark_session_packet_count` INT         DEFAULT 0               COMMENT '已入库数据包数',
    `ms_tshark_session_file_path`   VARCHAR(512) DEFAULT NULL            COMMENT 'pcap 文件路径',
    `ms_tshark_session_duration`    INT          DEFAULT NULL            COMMENT '抓包时长(秒)',
    `ms_tshark_session_start_time`  DATETIME     DEFAULT NULL            COMMENT '开始时间',
    `ms_tshark_session_end_time`    DATETIME     DEFAULT NULL            COMMENT '结束时间',
    `create_name`                   VARCHAR(64)  NULL                    COMMENT '创建人姓名',
    `create_by`                     INT          NULL                    COMMENT '创建人',
    `create_time`                   DATETIME     NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_name`                   VARCHAR(64)  NULL                    COMMENT '更新人姓名',
    `update_by`                     INT          NULL                    COMMENT '更新人',
    `update_time`                   DATETIME     NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_ms_tshark_session_status` (`ms_tshark_session_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='TShark 抓包会话';

CREATE TABLE IF NOT EXISTS `ms_tshark_packet` (
    `id`                         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `ms_tshark_packet_session_id` BIGINT      NOT NULL                COMMENT '所属会话 ID',
    `ms_tshark_packet_frame_no`  BIGINT       DEFAULT NULL            COMMENT 'tshark 帧号(frame.number)',
    `ms_tshark_packet_time`      DATETIME(3)  DEFAULT NULL            COMMENT '报文时间(毫秒精度)',
    `ms_tshark_packet_source_ip` VARCHAR(64)  DEFAULT NULL            COMMENT '源 IP',
    `ms_tshark_packet_dest_ip`   VARCHAR(64)  DEFAULT NULL            COMMENT '目的 IP',
    `ms_tshark_packet_source_port` INT        DEFAULT NULL            COMMENT '源端口',
    `ms_tshark_packet_dest_port` INT          DEFAULT NULL            COMMENT '目的端口',
    `ms_tshark_packet_protocol`  VARCHAR(64)  DEFAULT NULL            COMMENT '协议分层',
    `ms_tshark_packet_length`    INT          DEFAULT NULL            COMMENT '报文长度',
    `ms_tshark_packet_info`      VARCHAR(1024) DEFAULT NULL           COMMENT '摘要信息',
    `ms_tshark_packet_raw`       LONGTEXT     DEFAULT NULL            COMMENT '解码后的 JSON 原文',
    `ms_tshark_packet_restored`  LONGTEXT     DEFAULT NULL            COMMENT '还原出的载荷文本',
    `create_name`                VARCHAR(64)  NULL                    COMMENT '创建人姓名',
    `create_by`                  INT          NULL                    COMMENT '创建人',
    `create_time`                DATETIME     NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_name`                VARCHAR(64)  NULL                    COMMENT '更新人姓名',
    `update_by`                  INT          NULL                    COMMENT '更新人',
    `update_time`                DATETIME     NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_ms_tshark_packet_session` (`ms_tshark_packet_session_id`, `id`),
    KEY `idx_ms_tshark_packet_protocol` (`ms_tshark_packet_protocol`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='TShark 抓包数据包';
