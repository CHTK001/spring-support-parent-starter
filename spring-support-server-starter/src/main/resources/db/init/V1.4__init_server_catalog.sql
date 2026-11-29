-- 主机台账，由 server 模块与其实体、Mapper、服务统一维护。
CREATE TABLE IF NOT EXISTS `monitor_server` (
  `server_id` int NOT NULL AUTO_INCREMENT COMMENT '服务器ID',
  `server_name` varchar(255) NULL DEFAULT NULL COMMENT '服务器名称',
  `server_ip` varchar(64) NULL DEFAULT NULL COMMENT '服务器IP',
  `server_host` varchar(255) NULL DEFAULT NULL COMMENT '主机名',
  `server_port` int NULL DEFAULT NULL COMMENT '端口',
  `server_os` varchar(64) NULL DEFAULT NULL COMMENT '操作系统',
  `server_group` varchar(128) NULL DEFAULT NULL COMMENT '分组',
  `server_account` varchar(128) NULL DEFAULT NULL COMMENT '登录账号',
  `server_status` int NULL DEFAULT 1 COMMENT '状态（0禁用/1启用）',
  `server_remark` varchar(1024) NULL DEFAULT NULL COMMENT '备注',
  `create_name` varchar(255) NULL DEFAULT NULL COMMENT '创建人姓名',
  `create_by` int NULL DEFAULT NULL COMMENT '创建人',
  `create_time` datetime(6) NULL DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime(6) NULL DEFAULT NULL COMMENT '更新时间',
  `update_name` varchar(255) NULL DEFAULT NULL COMMENT '更新人姓名',
  `update_by` int NULL DEFAULT NULL COMMENT '更新人',
  PRIMARY KEY (`server_id`),
  KEY `monitor_server_idx_name` (`server_name`),
  KEY `monitor_server_idx_ip` (`server_ip`),
  KEY `monitor_server_idx_group` (`server_group`),
  KEY `monitor_server_idx_status` (`server_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='被监控服务器主机表';
