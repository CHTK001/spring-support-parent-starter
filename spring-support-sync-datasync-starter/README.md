# spring-support-sync-datasync-starter

Sync 与 DataSync 的独立桥接扩展。它完整声明 `spring-support-sync-starter` 和 `utils-support-datasync-starter`，不通过业务 optional 依赖要求宿主补齐实现。仅使用 Sync 通道的应用无需安装本模块。

## 安装与装配

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-sync-datasync-starter</artifactId>
</dependency>
```

版本由父 POM 托管。`AutoConfiguration.imports` 登记 `SyncDataSyncConfiguration` 与 `DataSyncAgentLifecycleConfiguration`，在 `SyncAutoConfiguration` 后处理；宿主无需补组件扫描或导入内部配置类。

```yaml
plugin:
  sync:
    datasync:
      enabled: true
```

该开关沿用原 `plugin.sync.datasync.enabled`。条件匹配缺省为开启；建议显式配置，原消息配置的服务信息标志仍按显式值报告。设为 `false` 时两份桥接配置均不装配。

## 行为与边界

- `dataSyncMessageBridge` 对 Map 复制为 `LinkedHashMap`，其他输入原样返回，null 仍返回 null。
- `dataSyncMessagePublisher` 沿用 `plugin.sync.data-sync` 的主题前缀和默认通道，发布及广播分别取用已有的 Sync 客户端和服务端；未装配的一端不发送。
- Agent 生命周期桥接仅在已有 `SyncServer` 与 `DataSyncAgentServer` Bean 时登记断开监听；仅注销能力列表包含 `datasync` 且有客户端 ID 的 Agent。
- 本模块不自行创建 DataSyncServer 或 DataSyncAgentServer，不启动独立业务服务，不增加端口、表迁移或任务调度。Sync 的启用、协议和连接仍由原通道配置决定。

原桥接包与属性描述类已整体迁入 `com.chua.starter.sync.datasync`，原配置内部的发布、复制和注销规则保持不变。数据库任务编排及字段映射仍归 `spring-support-datapool-starter`。
