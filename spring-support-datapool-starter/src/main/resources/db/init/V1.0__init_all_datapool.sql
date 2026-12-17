-- =====================================================================
-- V3.8__init_all_datapool.sql - spring-support-datapool-starter 全量表结构
-- 2026-12-01 合并: 原 V3.1__init_all_datapool.sql（建表基线）与
--   V3.2__init_backup_and_sync.sql（备份历史 / 同步任务 / 运行日志）
--   按原顺序并入本文件并删除原文件；换新文件名以便存量库补跑新增内容。
-- 通道: INIT 同步建表（表结构先于种子数据就位）
-- 版本递进原因: FlywayLike 按「脚本名 + 版本」记账，命中成功记录即跳过。
--   V3.7 -> V3.8 = 补 ms_backup_plan（计划备份台账）与 ms_backup_history 的
--   verify_status / verify_time（备份完成自动校验回写；2026-12-15）。
--   V3.6 -> V3.7 = 补 ms_backup_history 的 operator（触发人；2026-12-14）。
--   V3.5 -> V3.6 = 补 ms_backup_history 的 datasource_id / backup_scope /
--   backup_tables / backup_mode / include_data（重试与归属；2026-12-12）。
--   V3.4 -> V3.5 = 补 ms_backup_task / ms_backup_task_item（备份任务队列与表级进度）。
--   V3.3 -> V3.4 = 补 datasource_info_cdc_supported（CDC 变更捕获开关）。
--   注意：V3.3 在部分存量库已于 2026-12-02 记过账（当时文件名便已是 V3.3），
--   只改 V3.3 内容不会重跑，必须再递进一个版本；文件内的补列语句本身带
--   information_schema 守卫，重复执行安全。
--   更早的递进：V2.0/V3.0 -> V3.1 = 清除动态 DDL、收敛建表入口。
-- 迁移口径: 本文件是该模块唯一的建表入口，收敛并取代
--   V2.0__init_all_datapool.sql（建表基线）与
--   V3.0__rename_datasource_hub_tables.sql（存量库改名迁移）。
--   V3.0 的 information_schema 判存 + PREPARE/EXECUTE 动态 DDL 全部删除：
--   其表名/列名/索引名改名与审计列补齐针对的是从未跑过新 V2.0 的极老库，
--   新装库由本文件直接按最终形态（datasource_ 前缀 + SysBase 六审计列）建表，
--   极老库的在线改名迁移不再保留（与 server-starter V3.1 收敛口径一致）。
-- 命名规范: 表名一律以 datasource_ 开头；业务列以「完整表名」作前缀；
--   审计列统一为 SysBase 通用六列
--   （create_name / create_by / create_time / update_name / update_by / update_time）。
-- 约束: MySQL 专属语法（ENGINE / COMMENT / DATETIME）；H2 环境由 FlywayLike
--   的 H2ScriptConverter 将本文件转换为 H2 等价语句执行，无需维护 H2 副本
--   （monitor 模块 db/h2 下的历史 H2 副本已删除，以本文件为唯一来源）。
-- 幂等: 全文件只含 CREATE TABLE IF NOT EXISTS，可反复执行。
-- =====================================================================

-- ------------------------------------------------------------
-- 数据源台账
-- 供监控/采集等系统共享；连通性指标点「测试连接」时回写，覆盖写、不留历史
--   connect_latency：建立连接耗时（TCP + 协议握手）
--   session_latency：已建立连接上一次往返耗时（jdbc=SELECT 1 / redis=PING / 其余=TCP 探活）
-- 进程控制方式（仅 nginx 类型使用）
--   systemd：start/stop/restart 交给 systemctl，control_target 存托管单元名（如 nginx.service）
--   local  ：直接用 nginx -s 与裸启动，永不 systemctl
--   空     ：自动探测（认得出单元且当前用户有免密 systemctl 权限才走 systemd）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `datasource_info`
(
    `id`                     BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `datasource_info_name`   VARCHAR(128) NOT NULL COMMENT '数据源名称',
    `datasource_info_type`   VARCHAR(32)  NOT NULL COMMENT '数据源类型(jdbc/redis/influxdb/neo4j/nacos/zookeeper/kafka/nginx/etcd/prometheus/mongodb)',
    `datasource_info_version` VARCHAR(64) NULL DEFAULT '' COMMENT '版本：influxdb 存大版本 2/3；其余类型存探测到的服务端版本（如 ClickHouse 24.8.14.39）',
    `datasource_info_host`   VARCHAR(255) NULL DEFAULT '' COMMENT '主机地址',
    `datasource_info_port`   INT          NULL COMMENT '端口，空则按类型默认',
    `datasource_info_database` VARCHAR(512) NULL DEFAULT '' COMMENT '库名/命名空间；jdbc 可存完整 JDBC URL',
    `datasource_info_username` VARCHAR(128) NULL DEFAULT '' COMMENT '用户名',
    `datasource_info_password` VARCHAR(512) NULL DEFAULT '' COMMENT '口令',
    `datasource_info_remark` VARCHAR(512) NULL DEFAULT '' COMMENT '备注',
    `datasource_info_status` INT          NULL DEFAULT 1 COMMENT '状态 - 0:停用, 1:启用；停用的数据源不允许被流程引用',
    `datasource_info_connect_latency_ms` BIGINT NULL COMMENT '连接延迟(毫秒)，最近一次测试回写',
    `datasource_info_session_latency_ms` BIGINT NULL COMMENT '会话延迟(毫秒)，最近一次测试回写',
    `datasource_info_last_test_time` DATETIME NULL COMMENT '最近一次连通性测试时间',
    `datasource_info_last_test_ok` INT NULL COMMENT '最近一次测试是否连通 - 0:失败, 1:成功',
    `datasource_info_control_mode` VARCHAR(16) NULL DEFAULT '' COMMENT '进程控制方式 - systemd:systemctl托管, local:本地目录裸进程；空为自动探测',
    `datasource_info_control_target` VARCHAR(255) NULL DEFAULT '' COMMENT '托管单元名(control_mode=systemd 时使用)，空则自动探测',
    `datasource_info_driver_jar_id` BIGINT NULL COMMENT '引用的驱动 jar(datasource_jdbc_driver_jar.id)，空=用内置驱动',
    `datasource_info_top_flag` INT NULL DEFAULT 0 COMMENT '置顶标记 - 1:置顶, 0:普通',
    `datasource_info_driver_class_name` VARCHAR(255) NULL DEFAULT '' COMMENT 'JDBC 驱动类名，jdbc 类型非 MySQL 时可显式指定',
    `datasource_info_shared_collect` INT NULL DEFAULT 0 COMMENT '共享给采集平台 - 1:已注册, 0:未注册；采集台数据源下拉只列已注册行',
    `datasource_info_cdc_supported` INT NULL DEFAULT 0 COMMENT '支持 CDC 变更捕获 - 1:已开启, 0:未开启；未开启的库不允许配置 CDC 同步任务（探测与执行都先看此开关）',
    `create_name`            VARCHAR(64)  NULL DEFAULT NULL COMMENT '创建人姓名',
    `create_by`              INT          NULL DEFAULT NULL COMMENT '创建人',
    `create_time`            DATETIME     NULL DEFAULT NULL COMMENT '创建时间',
    `update_name`            VARCHAR(64)  NULL DEFAULT NULL COMMENT '更新人姓名',
    `update_by`              INT          NULL DEFAULT NULL COMMENT '更新人',
    `update_time`            DATETIME     NULL DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_datasource_info_name` (`datasource_info_name`),
    KEY `idx_datasource_info_type` (`datasource_info_type`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT = '数据源台账';

-- ------------------------------------------------------------
-- 存量库补列：datasource_info_cdc_supported（CDC 变更捕获开关）
--   CREATE TABLE IF NOT EXISTS 对已存在的表不会加列，因此存量库必须单独补。
--   守卫写法与 device/account 一致：先查 information_schema 再动态执行，
--   反复执行安全（列已存在时退化为 DO 0），H2 侧由转换器保留 ADD COLUMN IF NOT EXISTS 语义。
-- ------------------------------------------------------------
SET @ddl = (SELECT IF(
    EXISTS(SELECT 1 FROM information_schema.TABLES
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'datasource_info')
    AND NOT EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'datasource_info'
             AND COLUMN_NAME = 'datasource_info_cdc_supported'),
    'ALTER TABLE `datasource_info` ADD COLUMN `datasource_info_cdc_supported` INT NULL DEFAULT 0 COMMENT ''支持 CDC 变更捕获 - 1:已开启, 0:未开启'' AFTER `datasource_info_shared_collect`',
    'DO 0'));
PREPARE align_cdc_stmt FROM @ddl;
EXECUTE align_cdc_stmt;
DEALLOCATE PREPARE align_cdc_stmt;

-- ------------------------------------------------------------
-- 动态接口定义（全仓此前从未建过表，本表为首次落地。
-- 一行 = 一个「绑定到某个数据源的 SQL 查询」的对外接口，
-- 发布模式 embedded 走 Spring MVC 动态注册；standalone 走 common-starter 独立 Server）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `datasource_api`
(
    `id`                      BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `datasource_api_name`     VARCHAR(128) NOT NULL COMMENT '接口名',
    `datasource_api_path`     VARCHAR(255) NOT NULL COMMENT '对外地址段（同数据源下唯一），如 /order/summary',
    `datasource_api_method`   VARCHAR(16)  NULL DEFAULT 'GET' COMMENT 'HTTP 方法 - GET/POST/PUT',
    `datasource_api_datasource_id` BIGINT  NOT NULL DEFAULT 0 COMMENT '绑定的数据源 id(datasource_info.id)，0=应用默认主数据源',
    `datasource_api_description` VARCHAR(512) NULL DEFAULT '' COMMENT '描述',
    `datasource_api_sql_text` LONGTEXT     NULL COMMENT '保存的查询语句（接口本体）',
    `datasource_api_param_defs` TEXT       NULL COMMENT '参数定义（JSON 数组文本）：[{name,type,required,example}]',
    `datasource_api_auth_mode` VARCHAR(32) NULL DEFAULT 'none' COMMENT '鉴权方式 - oauth/appkey/none',
    `datasource_api_cache_ttl_seconds` INT NULL DEFAULT 0 COMMENT '结果缓存秒数；0=不缓存，>0 开启',
    `datasource_api_publish_mode` VARCHAR(16) NULL DEFAULT 'embedded' COMMENT '发布模式 - embedded:动态注册进当前应用, standalone:独立 Server',
    `datasource_api_standalone_port` INT NULL DEFAULT 0 COMMENT '独立 Server 监听端口（standalone 模式使用；0=默认端口）',
    `datasource_api_enabled`  INT          NULL DEFAULT 1 COMMENT '是否启用 - 0:停用, 1:启用',
    `create_name`             VARCHAR(64)  NULL DEFAULT NULL COMMENT '创建人姓名',
    `create_by`               INT          NULL DEFAULT NULL COMMENT '创建人',
    `create_time`             DATETIME     NULL DEFAULT NULL COMMENT '创建时间',
    `update_name`             VARCHAR(64)  NULL DEFAULT NULL COMMENT '更新人姓名',
    `update_by`               INT          NULL DEFAULT NULL COMMENT '更新人',
    `update_time`             DATETIME     NULL DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_datasource_api_ds` (`datasource_api_datasource_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT = '数据源动态接口定义';

-- ------------------------------------------------------------
-- SSH 隧道配置（高级配置）
-- 一个数据源至多一条配置；tunnel_type 对应 LOCAL(-L)/REMOTE(-R 反向)/DYNAMIC(SOCKS5)
-- 目标库在内网无法直连时，用反向隧道把远端可达的端口映射回本机再连
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `datasource_tunnel`
(
    `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `datasource_tunnel_datasource_id` BIGINT NOT NULL COMMENT '数据源 ID(datasource_info.id)',
    `datasource_tunnel_name` VARCHAR(128) NULL DEFAULT '' COMMENT '隧道名称',
    `datasource_tunnel_type` VARCHAR(16)  NOT NULL COMMENT '隧道类型 - LOCAL:本地转发(-L), REMOTE:反向转发(-R), DYNAMIC:动态SOCKS5',
    `datasource_tunnel_ssh_host` VARCHAR(255) NOT NULL COMMENT 'SSH 服务器地址',
    `datasource_tunnel_ssh_port` INT          NULL COMMENT 'SSH 端口，空则 22',
    `datasource_tunnel_ssh_username` VARCHAR(128) NULL DEFAULT '' COMMENT 'SSH 用户名',
    `datasource_tunnel_ssh_auth_type` VARCHAR(16) NULL DEFAULT 'PASSWORD' COMMENT '认证方式 - PASSWORD:口令, KEY:私钥',
    `datasource_tunnel_ssh_password` VARCHAR(512) NULL DEFAULT '' COMMENT 'SSH 口令（ssh_auth_type=PASSWORD 时使用）',
    `datasource_tunnel_ssh_private_key` TEXT     NULL COMMENT 'SSH 私钥内容（ssh_auth_type=KEY 时使用）',
    `datasource_tunnel_ssh_passphrase` VARCHAR(512) NULL DEFAULT '' COMMENT '私钥口令',
    `datasource_tunnel_local_port` INT          NULL COMMENT '本地端口，空则自动分配',
    `datasource_tunnel_remote_host` VARCHAR(255) NULL DEFAULT '' COMMENT '远端目标主机（DYNAMIC 时为空）',
    `datasource_tunnel_remote_port` INT          NULL COMMENT '远端目标端口（DYNAMIC 时为空）',
    `datasource_tunnel_bind_address` VARCHAR(128) NULL DEFAULT '127.0.0.1' COMMENT '本地绑定地址',
    `datasource_tunnel_status` INT          NULL DEFAULT 0 COMMENT '状态 - 0:停用, 1:启用',
    `create_name`     VARCHAR(64)  NULL DEFAULT NULL COMMENT '创建人姓名',
    `create_by`       INT          NULL DEFAULT NULL COMMENT '创建人',
    `create_time`     DATETIME     NULL DEFAULT NULL COMMENT '创建时间',
    `update_name`     VARCHAR(64)  NULL DEFAULT NULL COMMENT '更新人姓名',
    `update_by`       INT          NULL DEFAULT NULL COMMENT '更新人',
    `update_time`     DATETIME     NULL DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_datasource_tunnel_ds` (`datasource_tunnel_datasource_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT = '数据源 SSH 隧道配置（高级配置）';

-- ------------------------------------------------------------
-- JDBC 驱动 jar 库（原 ms_jdbc_driver_jar）
-- 为什么不内置全部驱动：每个 JDBC 驱动的许可、体积、传递依赖都不同，
--   打进产物等于强制所有部署都带上几十 MB 用不上的 jar；
--   而让用户「把 jar 放到某个目录」又不可控（版本、命名、驱动类名都得自己对）。
--   所以做成「上传 -> 落盘 -> 按 jar 建独立类加载器」的窄口子。
-- JDBC 驱动与「单 jar 的中间件客户端」共用这张表，由 kind 区分。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `datasource_jdbc_driver_jar`
(
    `id`                 BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `datasource_jdbc_driver_jar_jar_name` VARCHAR(255) NOT NULL COMMENT '上传时的原始文件名',
    `datasource_jdbc_driver_jar_stored_name` VARCHAR(255) NOT NULL COMMENT '落盘文件名（含内容指纹，避免同名覆盖）',
    `datasource_jdbc_driver_jar_driver_class_name` VARCHAR(255) NOT NULL COMMENT '驱动类全名，如 org.h2.Driver；中间件 jar 为 SPI 实现类全名',
    `datasource_jdbc_driver_jar_kind` VARCHAR(32) NULL DEFAULT 'jdbc' COMMENT 'jar 类别：jdbc / middleware（单 jar 的中间件客户端）',
    `datasource_jdbc_driver_jar_provider_name` VARCHAR(64) NULL DEFAULT '' COMMENT '中间件类型名，如 kafka；仅 kind=middleware 有值',
    `datasource_jdbc_driver_jar_size` BIGINT       NULL COMMENT '字节数',
    `datasource_jdbc_driver_jar_sha256` VARCHAR(64) NULL DEFAULT '' COMMENT '内容 sha256',
    `datasource_jdbc_driver_jar_remark` VARCHAR(512) NULL DEFAULT '' COMMENT '备注',
    `create_name`        VARCHAR(64)  NULL DEFAULT NULL COMMENT '创建人姓名',
    `create_by`          INT          NULL DEFAULT NULL COMMENT '创建人',
    `create_time`        DATETIME     NULL DEFAULT NULL COMMENT '上传时间',
    `update_name`        VARCHAR(64)  NULL DEFAULT NULL COMMENT '更新人姓名',
    `update_by`          INT          NULL DEFAULT NULL COMMENT '更新人',
    `update_time`        DATETIME     NULL DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_datasource_jdbc_driver_jar_stored` (`datasource_jdbc_driver_jar_stored_name`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT = 'JDBC 驱动 jar 库';

-- 存量行兜底 UPDATE（kind 回填）已移入 V3.1__initdata_datapool.sql：
-- 本文件只保留 DDL，数据修复归种子脚本。

-- ------------------------------------------------------------
-- Nginx 自定义看板（原 ms_nginx_dashboard）
-- 一行 = 一个 Nginx 数据源的自定义布局看板：布局 JSON（卡片类型、位置、
-- 背景色、自定义 CSS、数据采集脚本、ECharts 参数）由前端定义与解析，后端只存取。
-- embed_token 供「生成给别的系统嵌入」的公开只读链接使用；datasource_id 唯一。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `datasource_nginx_dashboard`
(
    `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `datasource_nginx_dashboard_datasource_id` BIGINT NOT NULL COMMENT '数据源 id（datasource_info.id，nginx 类型）',
    `datasource_nginx_dashboard_name` VARCHAR(128) NULL DEFAULT '' COMMENT '看板名称',
    `datasource_nginx_dashboard_config` LONGTEXT   NULL COMMENT '看板布局配置（JSON 文本：widgets/grid/卡片配置）',
    `datasource_nginx_dashboard_embed_token` VARCHAR(64) NULL DEFAULT '' COMMENT '嵌入令牌（公开只读链接用，随机十六进制）',
    `create_name`      VARCHAR(64)  NULL DEFAULT NULL COMMENT '创建人姓名',
    `create_by`        INT          NULL DEFAULT NULL COMMENT '创建人',
    `create_time`      DATETIME     NULL DEFAULT NULL COMMENT '创建时间',
    `update_name`      VARCHAR(64)  NULL DEFAULT NULL COMMENT '更新人姓名',
    `update_by`        INT          NULL DEFAULT NULL COMMENT '更新人',
    `update_time`      DATETIME     NULL DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_datasource_nginx_dashboard_ds` (`datasource_nginx_dashboard_datasource_id`),
    KEY `idx_datasource_nginx_dashboard_token` (`datasource_nginx_dashboard_embed_token`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT = 'Nginx 自定义看板（布局 JSON + 嵌入令牌）';

-- ------------------------------------------------------------
-- Prometheus 自定义看板（原 ms_prometheus_dashboard）：结构与 Nginx 看板一致
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `datasource_prometheus_dashboard`
(
    `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `datasource_prometheus_dashboard_datasource_id` BIGINT NOT NULL COMMENT '数据源 id（datasource_info.id，prometheus 类型）',
    `datasource_prometheus_dashboard_name` VARCHAR(128) NULL DEFAULT '' COMMENT '看板名称',
    `datasource_prometheus_dashboard_config` LONGTEXT NULL COMMENT '看板布局配置（JSON 文本：widgets/grid/卡片配置）',
    `datasource_prometheus_dashboard_embed_token` VARCHAR(64) NULL DEFAULT '' COMMENT '嵌入令牌（公开只读链接用，随机十六进制）',
    `create_name`      VARCHAR(64)  NULL DEFAULT NULL COMMENT '创建人姓名',
    `create_by`        INT          NULL DEFAULT NULL COMMENT '创建人',
    `create_time`      DATETIME     NULL DEFAULT NULL COMMENT '创建时间',
    `update_name`      VARCHAR(64)  NULL DEFAULT NULL COMMENT '更新人姓名',
    `update_by`        INT          NULL DEFAULT NULL COMMENT '更新人',
    `update_time`      DATETIME     NULL DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_datasource_prometheus_dashboard_ds` (`datasource_prometheus_dashboard_datasource_id`),
    KEY `idx_datasource_prometheus_dashboard_token` (`datasource_prometheus_dashboard_embed_token`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT = 'Prometheus 自定义看板（布局 JSON + 嵌入令牌）';

-- ------------------------------------------------------------
-- 数据源操作日志：一行 = 一次操作
--   - datasource_id 非空：只有能定位到具体数据源的操作才入账；
--   - datasource_name 冗余存一份：数据源被删掉之后日志仍能读出当时动的是哪个；
--   - 保留窗口由调度器滚动清理，不在本表里做。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `datasource_oper_log`
(
    `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `datasource_oper_log_datasource_id` BIGINT NOT NULL COMMENT '数据源 id（datasource_info.id）',
    `datasource_oper_log_datasource_name` VARCHAR(128) NULL DEFAULT '' COMMENT '数据源名称（冗余，数据源删除后仍可读）',
    `datasource_oper_log_action` VARCHAR(64) NOT NULL COMMENT '操作码：CREATE/UPDATE/DELETE/TEST/TUNNEL_* /CONSOLE_* 等',
    `datasource_oper_log_action_name` VARCHAR(128) NULL DEFAULT '' COMMENT '操作中文名',
    `datasource_oper_log_target` VARCHAR(255) NULL DEFAULT '' COMMENT '操作对象（库名/表名/隧道名），可空',
    `datasource_oper_log_detail` TEXT         NULL COMMENT '补充说明',
    `datasource_oper_log_success` TINYINT      NULL COMMENT '1 成功 / 0 失败 / NULL 未判定',
    `datasource_oper_log_cost_ms` BIGINT       NULL COMMENT '耗时（毫秒）',
    `datasource_oper_log_operator` VARCHAR(64) NULL DEFAULT '' COMMENT '操作人',
    `datasource_oper_log_client_ip` VARCHAR(64) NULL DEFAULT '' COMMENT '客户端 IP',
    `datasource_oper_log_request_url` VARCHAR(512) NULL DEFAULT '' COMMENT '请求路径（用于回溯与排查）',
    `create_name`    VARCHAR(64)  NULL DEFAULT NULL COMMENT '创建人姓名',
    `create_by`      INT          NULL DEFAULT NULL COMMENT '创建人',
    `create_time`    DATETIME     NOT NULL COMMENT '操作时间',
    `update_name`    VARCHAR(64)  NULL DEFAULT NULL COMMENT '更新人姓名',
    `update_by`      INT          NULL DEFAULT NULL COMMENT '更新人',
    `update_time`    DATETIME     NULL DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_datasource_oper_log_ds_time` (`datasource_oper_log_datasource_id`, `create_time`),
    KEY `idx_datasource_oper_log_action` (`datasource_oper_log_datasource_id`, `datasource_oper_log_action`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT = '数据源中心操作日志';

-- ------------------------------------------------------------
-- 数据源连通性指标采样：一行 = 一次探测
--   - 采集是「有人看才采」：只有存在 SSE 订阅者的数据源才会被探测；
--   - success 允许为 NULL：探测被跳过时记「未判定」，不伪造一次成功；
--   - 延迟与连接数存 BIGINT：观测值本身是整数，浮点只会引入不存在的精度；
--   - 服务器状态列仅 MySQL/MariaDB 取得到，其余类型保持 NULL（界面显示「暂未采集」）。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `datasource_metric`
(
    `id`               BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `datasource_metric_datasource_id` BIGINT NOT NULL COMMENT '数据源 id（datasource_info.id）',
    `datasource_metric_datasource_type` VARCHAR(32) NULL DEFAULT '' COMMENT '数据类型（冗余，便于按类型聚合）',
    `datasource_metric_success` TINYINT     NULL COMMENT '1 连通 / 0 不通 / NULL 未判定',
    `datasource_metric_connect_latency` BIGINT NULL COMMENT '建连耗时（毫秒）',
    `datasource_metric_session_latency` BIGINT NULL COMMENT '取会话耗时（毫秒）',
    `datasource_metric_connection_count` BIGINT NULL COMMENT '采样时刻客户端连接数（取不到为 NULL）',
    `datasource_metric_slow_queries` BIGINT     NULL COMMENT '累计慢查询数（取不到为 NULL）',
    `datasource_metric_threads_running` BIGINT NULL COMMENT '正在执行的线程数（取不到为 NULL）',
    `datasource_metric_questions` BIGINT         NULL COMMENT '累计提问次数（取不到为 NULL）',
    `datasource_metric_uptime` BIGINT             NULL COMMENT '服务器已运行秒数（取不到为 NULL）',
    `datasource_metric_max_used_connections` BIGINT NULL COMMENT '历史峰值客户端连接数（取不到为 NULL）',
    `datasource_metric_instance_memory` BIGINT    NULL COMMENT '实例内存占用字节数（performance_schema 的 InnoDB 事件合计，取不到为 NULL）',
    `datasource_metric_tunneled` TINYINT          NULL COMMENT '1 经 SSH 隧道 / 0 直连 / NULL 未判定',
    `datasource_metric_error_message` VARCHAR(512) NULL DEFAULT '' COMMENT '失败原因（成功时为空）',
    `create_name`      VARCHAR(64)  NULL DEFAULT NULL COMMENT '创建人姓名',
    `create_by`        INT          NULL DEFAULT NULL COMMENT '创建人',
    `create_time`      DATETIME     NOT NULL COMMENT '采样时刻',
    `update_name`      VARCHAR(64)  NULL DEFAULT NULL COMMENT '更新人姓名',
    `update_by`        INT          NULL DEFAULT NULL COMMENT '更新人',
    `update_time`      DATETIME     NULL DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_datasource_metric_ds_time` (`datasource_metric_datasource_id`, `create_time`),
    KEY `idx_datasource_metric_time` (`create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT = '数据源连通性指标采样';

-- ------------------------------------------------------------
-- Nginx 时序指标
--
-- 归位说明：本表原先建在 spring-support-monitor-starter 的
-- V1.0__init_all_monitor.sql 里，但它的实体 MsMonitorNginxMetric
-- 属于 spring-support-datapool-starter —— 表随实体归位。
--
-- 写入方：Nginx 采集（按数据源 + 指标名 + 采集时刻幂等写入）
-- 读取方：监控台「Nginx 趋势」图
--
-- 指标值列刻意不叫 value：MyBatis-Plus 的 selectList 会把列名按属性名起别名，
--   生成 datasource_nginx_metric_value AS value，而 value 是 H2 保留字，
--   H2 直接报语法错（101.200.205.64 走查时复现：「读趋势」500，趋势图永远空白，
--   而采集其实一直在写数据）。属性名 metricValue 后别名变成 metricValue，
--   两个库都安全，表结构与接口 JSON 字段都不变。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `datasource_nginx_metric`
(
    `id`                             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `datasource_nginx_metric_datasource_id` BIGINT NOT NULL COMMENT '数据源 id（datasource_info.id）',
    `datasource_nginx_metric_name`   VARCHAR(64)  NOT NULL COMMENT '指标名: active/accepts/handled/requests/reading/writing/waiting',
    `datasource_nginx_metric_value`  DOUBLE       NULL COMMENT '指标值（累计类为原始计数）',
    `datasource_nginx_metric_collect_time` DATETIME NOT NULL COMMENT '采集时刻',
    `create_name`                    VARCHAR(64)  NULL DEFAULT NULL COMMENT '创建人姓名',
    `create_by`                      INT          NULL DEFAULT NULL COMMENT '创建人',
    `create_time`                    DATETIME     NULL DEFAULT NULL COMMENT '创建时间',
    `update_name`                    VARCHAR(64)  NULL DEFAULT NULL COMMENT '更新人姓名',
    `update_by`                      INT          NULL DEFAULT NULL COMMENT '更新人',
    `update_time`                    DATETIME     NULL DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    -- 幂等写入：同一数据源同一指标同一时刻只留一行
    UNIQUE KEY `datasource_nginx_metric_uk_point` (`datasource_nginx_metric_datasource_id`,
                                                  `datasource_nginx_metric_name`,
                                                  `datasource_nginx_metric_collect_time`),
    -- 趋势查询主路径：按数据源 + 时间范围扫
    KEY `idx_datasource_nginx_metric_ds_time` (`datasource_nginx_metric_datasource_id`,
                                              `datasource_nginx_metric_collect_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT 'Nginx 时序指标';

-- ------------------------------------------------------------
-- 表结构版本快照
-- 一套完整可回滚的结构快照 = 「SHOW CREATE TABLE 取得的建表 DDL（已包含索引/外键）
-- + 列/表选项/字符集」，由拍快照时刻的表定义整份落盘；回滚时先 DROP TABLE IF EXISTS
-- （多表场景按依赖倒序），再按原顺序重执行 DDL。
-- 快照按「表」组织：手动拍给业务名称（如 v1.0.3），自动拍后端生成「保存于 …」。
-- 注意：database 列历史上就是 BIGINT（多图数据源的库 ID），实体属性是 String 属历史现状，
--   本次仅改名不改类型。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `datasource_schema_snapshot`
(
    `id`                      BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `datasource_schema_snapshot_ds_id` BIGINT NOT NULL COMMENT '数据源 ID（datasource_info.id）',
    `datasource_schema_snapshot_database` BIGINT NULL DEFAULT 0 COMMENT '数据库 ID（multi-database 数据源用，空=当前库）',
    `datasource_schema_snapshot_table` VARCHAR(255) NOT NULL COMMENT '表名',
    `datasource_schema_snapshot_name` VARCHAR(255) NOT NULL COMMENT '快照名称（手动拍时由用户填写，自动拍时后端生成）',
    `datasource_schema_snapshot_creator` VARCHAR(64) NULL DEFAULT 'SYSTEM' COMMENT '创建人（手动拍；自动拍=SYSTEM）',
    `datasource_schema_snapshot_snapshot` TEXT   NOT NULL COMMENT '表结构快照（JSON：ddl/indexes/foreignKeys/columns/options）',
    `datasource_schema_snapshot_deleted` INT     NULL DEFAULT 0 COMMENT '逻辑删除 0/1',
    `create_name`             VARCHAR(64)  NULL DEFAULT NULL COMMENT '创建人姓名',
    `create_by`               INT          NULL DEFAULT NULL COMMENT '创建人',
    `create_time`             DATETIME     NOT NULL COMMENT '快照创建时间（拍快照时刻）',
    `update_name`             VARCHAR(64)  NULL DEFAULT NULL COMMENT '更新人姓名',
    `update_by`               INT          NULL DEFAULT NULL COMMENT '更新人',
    `update_time`             DATETIME     NULL DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_datasource_schema_snapshot_ds_table_time` (`datasource_schema_snapshot_ds_id`, `datasource_schema_snapshot_table`, `create_time`),
    KEY `idx_datasource_schema_snapshot_creator` (`datasource_schema_snapshot_creator`),
    KEY `idx_datasource_schema_snapshot_table_created` (`datasource_schema_snapshot_table`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT '表结构版本快照（DDL 快照 + 回滚）';

-- =====================================================================
-- 以下并入原 V3.2__init_backup_and_sync.sql（备份中心与数据同步）
-- 全部 CREATE TABLE IF NOT EXISTS，可重复执行。
-- =====================================================================

-- ----------------------------------------------------------
-- 1. 数据库备份历史（备份中心）
-- ----------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ms_backup_history` (
    `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `record_id`        VARCHAR(64)  DEFAULT NULL            COMMENT '备份记录ID(批次标识)',
    `db_name`          VARCHAR(128) DEFAULT NULL            COMMENT '数据库名',
    `datasource_id`    BIGINT       DEFAULT NULL            COMMENT '目标数据源 ID，NULL=宿主默认库',
    `backup_scope`     VARCHAR(16)  DEFAULT NULL            COMMENT '备份范围: database / table',
    `backup_tables`    TEXT         DEFAULT NULL            COMMENT '选表 JSON 数组（空=整库）',
    `backup_mode`      VARCHAR(16)  DEFAULT NULL            COMMENT '备份模式: auto / native / jdbc',
    `include_data`     TINYINT      DEFAULT NULL            COMMENT '是否导出数据: 1 是 / 0 仅结构',
    `operator`         VARCHAR(64)  DEFAULT NULL            COMMENT '触发人（用户名优先，无鉴权时为空）',
    `verify_status`    VARCHAR(16)  DEFAULT NULL            COMMENT '自动校验: PASS/FAIL（手动校验不回写此列）',
    `verify_time`      DATETIME     DEFAULT NULL            COMMENT '自动校验时间',
    `success`          TINYINT      DEFAULT NULL            COMMENT '结果: 1 成功 / 0 失败',
    `backup_path`      VARCHAR(512) DEFAULT NULL            COMMENT '备份产物路径',
    `manifest_path`    VARCHAR(512) DEFAULT NULL            COMMENT '备份清单路径',
    `file_count`       INT          DEFAULT 0               COMMENT '产物文件数',
    `total_size_bytes` BIGINT       DEFAULT 0               COMMENT '产物总大小(字节)',
    `duration_millis`  BIGINT       DEFAULT 0               COMMENT '耗时(毫秒)',
    `start_time`       VARCHAR(48)  DEFAULT NULL            COMMENT '开始时间(ISO-8601)',
    `end_time`         VARCHAR(48)  DEFAULT NULL            COMMENT '结束时间(ISO-8601)',
    `error_message`    TEXT         DEFAULT NULL            COMMENT '错误信息',
    `create_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '落库时间',
    PRIMARY KEY (`id`),
    KEY `ms_backup_history_idx_create_time` (`create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '数据库备份历史';

-- ----------------------------------------------------------
-- 1.0.1 备份历史补「重试/归属」元数据（V3.5 -> V3.6）
--   历史记录原来只有 db_name：失败行「重试」只能按当前选择重跑，无法归属到具体
--   数据源，也无法区分整库/选表与导出内容。补以下五列后，重试可原样重放，
--   按数据源筛选与操作日志归属也有了依据。
--   存量库走 information_schema 守卫的动态 ALTER，重复执行安全。
-- ----------------------------------------------------------
SET @ddl = (SELECT IF(
    EXISTS(SELECT 1 FROM information_schema.TABLES
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history')
    AND NOT EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history'
             AND COLUMN_NAME = 'datasource_id'),
    'ALTER TABLE `ms_backup_history` ADD COLUMN `datasource_id` BIGINT DEFAULT NULL COMMENT ''目标数据源 ID，NULL=宿主默认库'' AFTER `db_name`',
    'DO 0'));
PREPARE align_bk_ds FROM @ddl;
EXECUTE align_bk_ds;
DEALLOCATE PREPARE align_bk_ds;

SET @ddl = (SELECT IF(
    EXISTS(SELECT 1 FROM information_schema.TABLES
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history')
    AND NOT EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history'
             AND COLUMN_NAME = 'backup_scope'),
    'ALTER TABLE `ms_backup_history` ADD COLUMN `backup_scope` VARCHAR(16) DEFAULT NULL COMMENT ''备份范围: database / table'' AFTER `datasource_id`',
    'DO 0'));
PREPARE align_bk_scope FROM @ddl;
EXECUTE align_bk_scope;
DEALLOCATE PREPARE align_bk_scope;

SET @ddl = (SELECT IF(
    EXISTS(SELECT 1 FROM information_schema.TABLES
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history')
    AND NOT EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history'
             AND COLUMN_NAME = 'backup_tables'),
    'ALTER TABLE `ms_backup_history` ADD COLUMN `backup_tables` TEXT DEFAULT NULL COMMENT ''选表 JSON 数组（空=整库）'' AFTER `backup_scope`',
    'DO 0'));
PREPARE align_bk_tables FROM @ddl;
EXECUTE align_bk_tables;
DEALLOCATE PREPARE align_bk_tables;

SET @ddl = (SELECT IF(
    EXISTS(SELECT 1 FROM information_schema.TABLES
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history')
    AND NOT EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history'
             AND COLUMN_NAME = 'backup_mode'),
    'ALTER TABLE `ms_backup_history` ADD COLUMN `backup_mode` VARCHAR(16) DEFAULT NULL COMMENT ''备份模式: auto / native / jdbc'' AFTER `backup_tables`',
    'DO 0'));
PREPARE align_bk_mode FROM @ddl;
EXECUTE align_bk_mode;
DEALLOCATE PREPARE align_bk_mode;

SET @ddl = (SELECT IF(
    EXISTS(SELECT 1 FROM information_schema.TABLES
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history')
    AND NOT EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history'
             AND COLUMN_NAME = 'include_data'),
    'ALTER TABLE `ms_backup_history` ADD COLUMN `include_data` TINYINT DEFAULT NULL COMMENT ''是否导出数据: 1 是 / 0 仅结构'' AFTER `backup_mode`',
    'DO 0'));
PREPARE align_bk_data FROM @ddl;
EXECUTE align_bk_data;
DEALLOCATE PREPARE align_bk_data;

SET @ddl = (SELECT IF(
    EXISTS(SELECT 1 FROM information_schema.TABLES
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history')
    AND NOT EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history'
             AND COLUMN_NAME = 'operator'),
    'ALTER TABLE `ms_backup_history` ADD COLUMN `operator` VARCHAR(64) DEFAULT NULL COMMENT ''触发人（用户名优先，无鉴权时为空）'' AFTER `include_data`',
    'DO 0'));
PREPARE align_bk_operator FROM @ddl;
EXECUTE align_bk_operator;
DEALLOCATE PREPARE align_bk_operator;

-- 1.0.2 备份历史补「自动校验」（V3.7 -> V3.8）
--   备份收口自动跑一次 SHA-256 核对后回写 PASS/FAIL 与时间；手动校验仍走既有
--   /verify 接口并落操作日志，不回写这两列（避免把手动复验误标成自动结论）。
SET @ddl = (SELECT IF(
    EXISTS(SELECT 1 FROM information_schema.TABLES
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history')
    AND NOT EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history'
             AND COLUMN_NAME = 'verify_status'),
    'ALTER TABLE `ms_backup_history` ADD COLUMN `verify_status` VARCHAR(16) DEFAULT NULL COMMENT ''自动校验: PASS/FAIL'' AFTER `operator`',
    'DO 0'));
PREPARE align_bk_verify_status FROM @ddl;
EXECUTE align_bk_verify_status;
DEALLOCATE PREPARE align_bk_verify_status;

SET @ddl = (SELECT IF(
    EXISTS(SELECT 1 FROM information_schema.TABLES
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history')
    AND NOT EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ms_backup_history'
             AND COLUMN_NAME = 'verify_time'),
    'ALTER TABLE `ms_backup_history` ADD COLUMN `verify_time` DATETIME DEFAULT NULL COMMENT ''自动校验时间'' AFTER `verify_status`',
    'DO 0'));
PREPARE align_bk_verify_time FROM @ddl;
EXECUTE align_bk_verify_time;
DEALLOCATE PREPARE align_bk_verify_time;

-- ----------------------------------------------------------
-- 1.1 数据库备份任务队列（备份中心「加入队列」的持久化台账）
-- ----------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ms_backup_task` (
    `id`                 BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `task_datasource_id` BIGINT       DEFAULT NULL            COMMENT '目标数据源 ID，空=宿主默认库',
    `task_tables`        LONGTEXT     DEFAULT NULL            COMMENT '选表 JSON 数组，空=全部',
    `task_include_data`  TINYINT      NOT NULL DEFAULT 1      COMMENT '是否导出数据: 1 是 / 0 仅表结构',
    `task_resume_mode`   VARCHAR(16)  NOT NULL DEFAULT 'RESUME' COMMENT '中断恢复: RESUME 按表续跑 / RESTART 整任务重跑',
    `task_status`        VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/RUNNING/SUCCESS/FAILED/INTERRUPTED/CANCELLED',
    `task_attempt`       INT          NOT NULL DEFAULT 0      COMMENT '已尝试次数',
    `task_next_run_at`   DATETIME     DEFAULT NULL            COMMENT '下次可执行时间',
    `task_started_at`    DATETIME     DEFAULT NULL            COMMENT '开始时间',
    `task_finished_at`   DATETIME     DEFAULT NULL            COMMENT '结束时间',
    `task_backup_path`   VARCHAR(512) DEFAULT NULL            COMMENT '最近一次产物目录',
    `task_error`         TEXT         DEFAULT NULL            COMMENT '失败原因',
    `create_time`        DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`        DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `ms_backup_task_idx_status_next` (`task_status`, `task_next_run_at`),
    KEY `ms_backup_task_idx_create_time` (`create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '数据库备份任务队列';

-- ----------------------------------------------------------
-- 1.2 数据库备份任务表级进度（按表续跑依据）
-- ----------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ms_backup_task_item` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `task_id`     BIGINT       NOT NULL                COMMENT '任务 ID',
    `table_name`  VARCHAR(255) NOT NULL                COMMENT '表名',
    `item_status` VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/DONE/FAILED/SKIPPED',
    `item_rows`   BIGINT       DEFAULT 0               COMMENT '导出/预估行数',
    `backup_path` VARCHAR(512) DEFAULT NULL            COMMENT '该表产物目录',
    `item_error`  TEXT         DEFAULT NULL            COMMENT '失败原因',
    `started_at`  DATETIME     DEFAULT NULL            COMMENT '开始时间',
    `finished_at` DATETIME     DEFAULT NULL            COMMENT '结束时间',
    `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `ms_backup_task_item_idx_task` (`task_id`, `item_status`),
    UNIQUE KEY `ms_backup_task_item_uk_task_table` (`task_id`, `table_name`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '数据库备份任务表级进度';

-- ----------------------------------------------------------
-- 1.3 数据库备份计划（到点只往现有队列入队，不新建执行引擎；2026-12-15）
-- ----------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ms_backup_plan` (
    `id`                 BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `plan_name`          VARCHAR(128) NOT NULL                COMMENT '计划名称',
    `plan_datasource_id` BIGINT       DEFAULT NULL            COMMENT '目标数据源 ID，空=宿主默认库',
    `plan_tables`        LONGTEXT     DEFAULT NULL            COMMENT '选表 JSON 数组，空=全部',
    `plan_include_data`  TINYINT      NOT NULL DEFAULT 1      COMMENT '是否导出数据: 1 是 / 0 仅表结构',
    `plan_resume_mode`   VARCHAR(16)  NOT NULL DEFAULT 'RESUME' COMMENT '中断恢复: RESUME 按表续跑 / RESTART 整任务重跑',
    `plan_cron`          VARCHAR(64)  DEFAULT NULL            COMMENT '定时表达式(Spring 6 段 cron)，空表示仅手动触发',
    `plan_enabled`       TINYINT(1)   NOT NULL DEFAULT 1      COMMENT '是否启用: 1 启用 0 停用',
    `plan_next_run_at`   DATETIME     DEFAULT NULL            COMMENT '下次计划执行时间（调度回写）',
    `plan_last_task_id`  BIGINT       DEFAULT NULL            COMMENT '最近一次入队生成的队列任务 ID',
    `plan_last_run_at`   DATETIME     DEFAULT NULL            COMMENT '最近一次触发时间',
    `create_time`        DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`        DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `ms_backup_plan_idx_enabled_next` (`plan_enabled`, `plan_next_run_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '数据库备份计划';

-- ----------------------------------------------------------
-- 2. 数据同步任务
-- ----------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ms_sync_task` (
    `id`                                    BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `ms_sync_task_name`                     VARCHAR(128) NOT NULL COMMENT '任务名称',
    `ms_sync_task_source_type`              VARCHAR(16)  NOT NULL DEFAULT 'JDBC' COMMENT '输入源类型 JDBC/FILE/DIR/HTTP_JSON/HTTP_HTML',
    `ms_sync_task_source_datasource_id`     BIGINT       DEFAULT NULL COMMENT '源数据源 ID(datasource_info.id)，仅 JDBC 源使用',
    `ms_sync_task_source_sql`               TEXT         DEFAULT NULL COMMENT '源读取 SQL，必须是 SELECT，仅 JDBC 源使用',
    `ms_sync_task_source_path`              VARCHAR(512) DEFAULT NULL COMMENT '源定位：FILE=本地文件绝对路径 / DIR=本地目录绝对路径 / HTTP_*=http(s) 请求地址',
    `ms_sync_task_source_options`           TEXT         DEFAULT NULL COMMENT '输入源扩展选项 JSON：文件族 {format,delimiter,sheetIndex,pattern,recursive,afterProcess}；HTTP 族 {method,headers,body,encoding,jsonPath,rowSelector,cellSelector,headerRow,timeoutSeconds}',
    `ms_sync_task_target_datasource_id`     BIGINT       NOT NULL COMMENT '目标数据源 ID(datasource_info.id)',
    `ms_sync_task_target_table`             VARCHAR(128) NOT NULL COMMENT '目标表名',
    `ms_sync_task_column_mapping`           TEXT         DEFAULT NULL COMMENT '字段映射 JSON 数组 [{"source":"a","target":"b"}]，空表示按同名匹配',
    `ms_sync_task_write_mode`               VARCHAR(16)  NOT NULL DEFAULT 'INSERT' COMMENT '写入模式 INSERT/REPLACE/UPSERT/OVERWRITE',
    `ms_sync_task_batch_size`               INT          NOT NULL DEFAULT 500 COMMENT '批量提交条数',
    `ms_sync_task_cron`                     VARCHAR(64)  DEFAULT NULL COMMENT '定时表达式(Spring 6 段 cron)，空表示仅手动执行',
    `ms_sync_task_enabled`                  TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否启用定时 1启用 0停用',
    `ms_sync_task_last_run_time`            DATETIME     DEFAULT NULL COMMENT '最近一次执行时间',
    `ms_sync_task_last_status`              VARCHAR(16)  DEFAULT NULL COMMENT '最近一次状态 SUCCESS/FAILED/RUNNING',
    `ms_sync_task_last_read_count`          BIGINT       DEFAULT NULL COMMENT '最近一次读取行数',
    `ms_sync_task_last_write_count`         BIGINT       DEFAULT NULL COMMENT '最近一次写入行数',
    `ms_sync_task_last_cost_ms`             BIGINT       DEFAULT NULL COMMENT '最近一次耗时(毫秒)',
    `ms_sync_task_last_message`             VARCHAR(512) DEFAULT NULL COMMENT '最近一次结果说明/错误信息',
    `ms_sync_task_sync_mode`                VARCHAR(16)  NOT NULL DEFAULT 'FULL' COMMENT '同步模式 FULL 全量/INCREMENTAL 增量',
    `ms_sync_task_inc_field`                VARCHAR(255) DEFAULT NULL COMMENT '增量字段（仅增量模式），只允许字母数字下划线；多字段按顺序逗号分隔',
    `ms_sync_task_inc_batch_size`           INT          DEFAULT NULL COMMENT '增量每批数量：单次执行最多同步条数，空表示不限',
    `ms_sync_task_last_seq`                 VARCHAR(255) DEFAULT NULL COMMENT '增量水位：上次成功同步到的最大增量字段值（服务端回写）',
    `ms_sync_task_hook_url`                 VARCHAR(512) DEFAULT NULL COMMENT 'Hook 通知地址（http/https），空表示不通知',
    `ms_sync_task_hook_notify`              VARCHAR(16)  DEFAULT NULL COMMENT 'Hook 通知时机 DONE 完成通知/ROW 每条数据+完成，全量固定 DONE',
    `ms_sync_task_targets`                  MEDIUMTEXT   DEFAULT NULL COMMENT '多目标 JSON 数组：一次采集分别写入多张表，空表示按单目标字段解析',
    `ms_sync_task_target_seqs`              TEXT         DEFAULT NULL COMMENT '多目标各自的增量水位 JSON：{"数据源ID#表名":"水位"}，服务端回写',
    `create_name`                           VARCHAR(64)  DEFAULT NULL COMMENT '创建人姓名',
    `create_by`                             INT          DEFAULT NULL COMMENT '创建人',
    `create_time`                           DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_name`                           VARCHAR(64)  DEFAULT NULL COMMENT '更新人姓名',
    `update_by`                             INT          DEFAULT NULL COMMENT '更新人',
    `update_time`                           DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_ms_sync_task_enabled` (`ms_sync_task_enabled`),
    KEY `idx_ms_sync_task_source_ds` (`ms_sync_task_source_datasource_id`),
    KEY `idx_ms_sync_task_target_ds` (`ms_sync_task_target_datasource_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '数据同步任务';

-- ----------------------------------------------------------
-- 3. 数据同步任务执行过程日志
-- ----------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ms_sync_task_run_log` (
    `id`                                    BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `ms_sync_task_run_log_task_id`          BIGINT       NOT NULL COMMENT '任务 ID(ms_sync_task.id)，任务删除后本行保留',
    `ms_sync_task_run_log_trigger`          VARCHAR(16)  NOT NULL DEFAULT 'MANUAL' COMMENT '触发方式 MANUAL手动/SCHEDULED定时/REALTIME实时录入',
    `ms_sync_task_run_log_status`           VARCHAR(16)  NOT NULL COMMENT '执行状态 SUCCESS/FAILED',
    `ms_sync_task_run_log_run_time`         DATETIME     NOT NULL COMMENT '执行开始时刻',
    `ms_sync_task_run_log_cost_ms`          BIGINT       DEFAULT NULL COMMENT '本次执行总耗时(毫秒)',
    `ms_sync_task_run_log_lines`            LONGTEXT     DEFAULT NULL COMMENT '过程日志正文：逐行「时间\t级别\t内容」，换行分隔',
    `ms_sync_task_run_log_line_count`       INT          NOT NULL DEFAULT 0 COMMENT '日志行数（列表展示用，免解析正文）',
    `ms_sync_task_run_log_read_count`       BIGINT       DEFAULT NULL COMMENT '本轮读取行数（执行结束时从过程日志解析）',
    `ms_sync_task_run_log_write_count`      BIGINT       DEFAULT NULL COMMENT '本轮写入行数（执行结束时从过程日志解析）',
    `ms_sync_task_run_log_create_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '入库时刻',
    PRIMARY KEY (`id`),
    KEY `idx_ms_sync_task_run_log_task_time` (`ms_sync_task_run_log_task_id`, `ms_sync_task_run_log_run_time`),
    KEY `idx_ms_sync_task_run_log_time` (`ms_sync_task_run_log_run_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '数据同步任务执行过程日志';

-- 2026-12-17 补齐：实体 MsBackupHistory.available（产物是否可用）DDL 缺列
-- 只用可移植写法：ADD COLUMN IF NOT EXISTS（MySQL 由转换器展开为判存动态 SQL，H2 原生支持）
ALTER TABLE ms_backup_history ADD COLUMN IF NOT EXISTS available TINYINT NOT NULL DEFAULT 1;
