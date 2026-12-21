# spring-support-mybatis-starter · 配置项

> 从 `@ConfigurationProperties` 与配置类源码核对（2026-12-21）。

## `plugin.mybatis`

| 配置项 | 类型 | 默认值 | 说明 |
|---|---|---:|---|
| `plugin.mybatis.enable` | boolean | `true` | 预留字段；当前不关闭模块装配 |
| `plugin.mybatis.read-only` | boolean | `false` | 开启后写操作被只读拦截器拒绝 |
| `plugin.mybatis.open-xml-reload` | boolean | `true` | XML 热重载；显式 `false` 才关闭 |
| `plugin.mybatis.reload-type` | enum | `AUTO` | XML 重载方式 |
| `plugin.mybatis.reload-time` | int | `3000` | 轮询间隔，单位毫秒 |
| `plugin.mybatis.reload-directories[]` | list | 空 | XML 监听目录、匹配模式与开关 |
| `plugin.mybatis.sql-method[]` | list | 空 | 自定义 SQL 注入来源配置 |

## `plugin.mybatis.data.scope`

| 配置项 | 类型 | 默认值 | 说明 |
|---|---|---:|---|
| `enable` | boolean | `false` | 启用数据权限拦截 |
| `table-name` | String | `sys_dept` | 部门表名 |
| `dept-id-column` | String | `sys_dept_id` | 部门 ID 列 |
| `dept-tree-id-column` | String | `sys_dept_tree_id` | 部门树 ID 列 |
| `current-user-id-column` | String | `create_by` | 当前用户列 |

## `plugin.mybatis.slow-sql`

| 配置项 | 类型 | 默认值 | 说明 |
|---|---|---:|---|
| `enabled` | boolean | `true` | 慢 SQL 事件开关 |
| `threshold-ms` | long | `500` | 触发阈值 |
| `print` | boolean | `true` | 是否打印 WARN |
| `include-sql` | boolean | `true` | 事件是否包含 SQL |
| `include-parameters` | boolean | `false` | 事件是否包含参数 |
| `max-sql-length` | int | `2000` | SQL 最大长度 |

## `plugin.mybatis.audit`

| 配置项 | 类型 | 默认值 | 说明 |
|---|---|---:|---|
| `enabled` | boolean | `true` | Mapper 审计事件总开关 |
| `include-unannotated` | boolean | `false` | 无 `@Audit` 时是否审计 |
| `force` | boolean | `false` | 覆盖标注项 `enabled=false`；不改变未标注项的 `include-unannotated` 语义 |
| `exclude-statements[]` | list | 空 | Ant 风格 mapped statement ID 排除模式 |
| `exclude-packages[]` | list | 空 | Mapper 包前缀排除列表 |

排除规则和总开关优先于所有注解；注解 `exclude=true` 优先于全局 `force=true`。
