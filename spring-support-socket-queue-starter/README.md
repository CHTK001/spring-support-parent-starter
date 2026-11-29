# spring-support-socket-queue-starter

提供从 `MessageTemplate` 的 `socket:push` 主题到 `SocketSessionTemplate.broadcast("message", payload)` 的完整桥接。模块自行登记自动配置，依赖 Socket 基础层与队列模块，不绑定传输协议。

## 装配与依赖

引入本模块即带入两侧契约与订阅实现，不需要宿主补扫描包或手工注册监听器。具体 Socket 协议与外部队列实现仍按部署需要安装。

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-socket-queue-starter</artifactId>
</dependency>
```

版本由 `spring-support-parent-starter` 的 `dependencyManagement` 托管。自动配置类为 `com.chua.starter.socket.queue.SocketQueueAutoConfiguration`，在 Socket 与队列配置之后注册桥；已有同类型桥 Bean 时退让。

## 载荷与订阅

- 缺省 `ENVELOPE` 模式：要求 `plugin.queue.enable=true`，按 `QueueProperties.type` 选择模板。JSON 对象保留原字段并补缺失的 `timestamp`；非对象载荷包装为 `system/message`。
- `PASSTHROUGH` 模式：由消费方声明 `SocketQueueBridge.PayloadMode` Bean，选择单一或主模板。非空载荷按原文广播，空载荷跳过；monitor 仅声明该模式，完整保留原监控消息格式。
- `plugin.queue.enable=false` 时整个扩展关闭。开关未配置时保留原监控订阅语义；通用模式仍要求显式启用队列。没有队列模板时不订阅，没有 Socket 模板时消费后跳过广播。
- 两种模式共用一个订阅回调。成功、空消息、缺模板及广播失败均在 `finally` 确认，避免异常路径漏确认；订阅资源由 `MessageTemplate` 管理并随模板关闭。

```yaml
plugin:
  queue:
    enable: true
    type: local
```

本模块不自行开启 Socket；模板仍由 `plugin.socket.*` 与对应协议实现负责。本轮验证限源码对照、资源注册和离线编译，未连接外部队列或启动业务服务。
