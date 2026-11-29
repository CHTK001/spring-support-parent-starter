# spring-support-socket-discovery-starter

通过统一 `DiscoveryService` 提供 Socket 实例注册、心跳续期、停机摘除、存活地址聚合及实例明细。实现后端由服务发现模块选择，本模块不直接读写 Redis。

## 装配

引入本模块后，`SocketDiscoveryAutoConfiguration` 在 `DiscoveryConfiguration` 之后导入完整注册器，无需宿主补扫描包。模块通过标准 `AutoConfiguration.imports` 自行登记。

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-socket-discovery-starter</artifactId>
</dependency>
```

版本由父 POM 托管。唯一直接依赖为 `spring-support-discovery-starter`，同时传递提供应用身份及共享工具契约。

## 生命周期与消费

- `plugin.socket.enable=true` 时，在应用就绪事件注册到 `/socket/instance`；`public-url`、`publish-host`、`publish-port` 等沿用原设置接口注册逻辑。
- 默认每 30 秒续期；首注册失败按 10 秒递增退避，最多 60 秒，默认总尝试上限为 6 次。
- 上下文关闭时停止调度并摘除同一注册身份。
- `resolveAggregate()` 返回存活 URL 与最近注册错误；`resolveInstances()` 返回实例明细。
- 空结果默认保留最近非空快照 10 秒；`plugin.socket.discovery-sticky-seconds` 可调整，非正值关闭粘性。

`spring-api-support-common-service-starter` 消费本扩展返回设置接口的 Socket 地址，不在 API 模块重复实现生命周期。本轮只验证迁移前后代码及资源注册、离线编译，未启动服务或连接发现后端。
