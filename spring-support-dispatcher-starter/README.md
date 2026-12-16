# spring-support-dispatcher-starter

消息分发抽象层：`MessageQueueTemplate` 定义统一收发契约，`@QueueListener` / `@QueueEventListener` / `@EventToQueue` 把 Spring Bean 与分发器打通；传输层直接复用 utils 的 `DispatcherProvider`（`memory` / `event-bean` / `redis-bean` / `kafka` / `rabbitmq` / `mqtt` / `nats` …），本模块只保留分发语义，由 `DispatcherTemplate` 承载，并提供死信门户（`DeadLetterPortal`）、死信模板 `DeadLetterTemplate` 与事务消息 `TransactionalMessageTemplate`。模块不绑定任何具体 MQ 中间件，客户端 jar 由业务方按需引入。在 spring-support 体系中，它是「消息分发」的基础设施层，与 `spring-support-sync-starter`（同步通道）、`spring-support-job-starter`（任务调度）互不依赖。

## 1. 架构图

```mermaid
flowchart TB
    subgraph APP["宿主应用（Spring Boot）"]
        BIZ["业务 Bean：@QueueListener / @QueueEventListener / @EventToQueue<br/>TransactionalMessageTemplate / 自定义 MessageQueueTemplate"]
    end

    subgraph QS["spring-support-dispatcher-starter"]
        AC["自动装配层：QueueAutoConfiguration（AutoConfiguration.imports 登记）<br/>DeadLetterAutoConfiguration（@ComponentScan 扫入）+ MessageListenerBeanPostProcessor"]
        CORE["契约层：MessageQueueTemplate / Message / SendResult / Acknowledgment / MessageHandler"]
        IMPL["实现层：DispatcherTemplate（队列语义）<br/>DeadLetterTemplate（重试 + 死信）"]
        SPI["传输层：utils DispatcherProvider（按 plugin.queue.type 选择，不重复定义 SPI）"]
        AC --> CORE --> IMPL
        IMPL --> SPI
    end

    subgraph COMMON["spring-support-common-starter（compile 依赖）"]
        SUP["Json 序列化 / ModuleLog / ServiceInfoRegistry"]
    end

    subgraph MQ["业务方自备（本模块不引入客户端 jar）"]
        EXT["Kafka / RabbitMQ / RocketMQ / MQTT / NATS / Redis"]
    end

    BIZ -->|"BeanPostProcessor 扫描注解"| AC
    QS -->|"compile"| COMMON
    IMPL -.->|"type 非 local 时需业务方提供 MessageQueueTemplate Bean 接入"| EXT
```

依赖方向：本模块 → `spring-support-common-starter`；不依赖任何兄弟业务 starter，也不自带 MQ 客户端。

## 2. 核心流程图（自动装配）

```mermaid
flowchart TD
    S["Spring Boot 启动"] --> L["读 META-INF/spring/...AutoConfiguration.imports<br/>仅 com.chua.starter.queue.configuration.QueueAutoConfiguration"]
    L --> C1{"plugin.queue.enable=true ?"}
    C1 -->|否| STOP["不装配任何队列 Bean"]
    C1 -->|是| CS["@EnableConfigurationProperties 注册 QueueProperties<br/>@ComponentScan(com.chua.starter.queue) 注册各 @Component"]
    CS --> C2{"容器已有 MessageQueueTemplate Bean ?"}
    C2 -->|是| SKIP["跳过：业务方自备的 MessageQueueTemplate Bean 生效"]
    C2 -->|否| LOCAL["创建 messageTemplate（DispatcherTemplate）<br/>按 plugin.queue.type 选 DispatcherProvider"]
    LOCAL --> BPP["messageListenerBeanPostProcessor"]
    SKIP --> BPP
    BPP --> SCAN["扫描 Bean 方法上的 @QueueListener / @QueueEventListener<br/>按 type 从 templateMap 取模板并 subscribe"]
    CS --> DL{"plugin.dead-letter.enable != false ?"}
    DL -->|是| DLT["创建 deadLetterTemplate（DeadLetterTemplate + 本地死信存储）"]
    DL -->|否| END["装配结束"]
    DLT --> END
```

## 3. 能力清单

| 能力域 | 关键类 | 入口/触发方式 |
|---|---|---|
| 统一收发契约 | `MessageQueueTemplate`、`Message`、`SendResult`、`Acknowledgment`、`MessageHandler` | `send` / `sendAsync` / `sendDelayed` / `subscribe` / `unsubscribe` |
| 本地队列实现 | `DispatcherTemplate`（utils 核心；传输走 `DispatcherProvider`，异步走虚拟线程，延迟消息用平台线程调度器） | `plugin.queue.type=local`（或未配置）时使用内存分发器 |
| 队列→Socket 推送 | `com.chua.starter.queue.socket.SocketQueueBridge`（内置，订阅 `socket:push`） | 宿主同时引入 socket-starter 即生效；未启用 Socket 时消费后跳过广播 |
| 方法级监听 | `MessageListenerBeanPostProcessor` + `@QueueListener` | 方法标注 `@QueueListener`，支持 `group` / `payloadType` / `autoAck` / `concurrency` |
| 事件式监听 | `MessageListenerBeanPostProcessor` + `@QueueEventListener` | 消息反序列化为 `ApplicationEvent`，可 `republish` 回 Spring 事件总线 |
| Spring 事件转队列 | `ApplicationEventToQueueListener` + `@EventToQueue` | 对标注 `@EventToQueue` 的事件类 `publishEvent(...)` 自动转发到队列 |
| 死信队列 | `DeadLetterAutoConfiguration`、`DeadLetterTemplate`、`RetryPolicy` | 缺省开启（`plugin.dead-letter.enable` 默认 `true`，显式 `false` 才跳过） |
| 事务消息 | `TransactionalMessageTemplate` | 注入后调 `sendAfterCommit`，事务提交后才发送 |
| 发送/消费增强 | `MessageInterceptor`（Logging / Metrics / Trace / Audit）、`DuplicateMessageFilter`、`GzipMessageConverter` | 由 `QueueAutoConfiguration` 显式登记（通用件在 utils，Bean 名不变），但**未被收发链路自动调用**，需自行组合 |
| 限流 / 路由 | `SemaphoreMessageRateLimiter`、`TenantBasedMessageRouter` | 由 `QueueAutoConfiguration` 显式登记，需自行调用 |
| 批量与优先级 | `MessageBatchProcessor`、`MessagePriorityComparator` | 独立工具类（非 Bean） |
| 传输层 SPI | utils `DispatcherProvider`（`memory` / `event-bean` / `redis-bean` / `kafka` / `rabbitmq` / `mqtt` / `nats` …） | `plugin.queue.type` 按名选择；未命中回落容器默认实现 |
| 服务信息 | `QueueAutoConfiguration#queueServiceInfoContributor` | 向 `ServiceInfoRegistry` 注册 `queue` 标志 |

## 4. Bean 能力矩阵

下表为 `plugin.queue.enable=true` 时实际注册的 Bean。

| Bean 名 | 类型 | 装配条件（含默认值） | 可否覆盖 | 典型用途 |
|---|---|---|---|---|
| `messageTemplate` | `DispatcherTemplate`（实现 `MessageQueueTemplate`） | `@ConditionalOnMissingBean(MessageQueueTemplate.class)`；传输按 `plugin.queue.type` 选 `DispatcherProvider`，未命中回落容器默认/内存分发器 | **可**：自定义 `MessageQueueTemplate` Bean 优先 | 收发消息的默认实现 |
| `messageListenerBeanPostProcessor` | `MessageListenerBeanPostProcessor` | `@ConditionalOnMissingBean` | 可（一般无需覆盖） | 框架内部：扫描监听注解 |
| `queueServiceInfoContributor` | `ServiceInfoContributor`（lambda） | 无条件 | 同名定义会冲突，不建议覆盖 | 服务信息面板展示 |
| `applicationEventToQueueListener` | `ApplicationEventToQueueListener` | 无条件（`@Component`） | 不建议覆盖 | `@EventToQueue` 事件转发 |
| `transactionalMessageTemplate` | `TransactionalMessageTemplate` | 无条件（`@Component`），**构造器强依赖 `MessageQueueTemplate`** | 不建议覆盖 | 事务提交后发送 |
| `semaphoreMessageRateLimiter` | `SemaphoreMessageRateLimiter`（实现 `MessageRateLimiter`） | 无条件（`@Component`） | 不建议覆盖 | 发送限流 |
| `tenantBasedMessageRouter` | `TenantBasedMessageRouter`（实现 `MessageRouter`） | 无条件（`@Component`） | 不建议覆盖 | 按租户头路由 |
| `loggingMessageInterceptor` | `LoggingMessageInterceptor` | 无条件（`@Component`） | 不建议覆盖 | 收发日志 |
| `metricsMessageInterceptor` | `MetricsMessageInterceptor` | 无条件（`@Component`） | 不建议覆盖 | 收发指标 |
| `messageTraceInterceptor` | `MessageTraceInterceptor` | 无条件（`@Component`） | 不建议覆盖 | 链路追踪 |
| `messageAuditInterceptor` | `MessageAuditInterceptor` | `@ConditionalOnProperty(plugin.queue.audit.enabled=true)`（默认关闭） | 不建议覆盖 | 审计日志 |
| `duplicateMessageFilter` | `DuplicateMessageFilter`（实现 `MessageFilter`） | 无条件（`@Component`） | 不建议覆盖 | 幂等去重 |
| `gzipMessageConverter` | `GzipMessageConverter`（实现 `MessageConverter`） | 无条件（`@Component`） | 不建议覆盖 | 大消息压缩 |
| `deadLetterTemplate` | `DeadLetterTemplate`（实现 `MessageQueueTemplate`） | `DeadLetterAutoConfiguration`：`@ConditionalOnProperty(plugin.dead-letter.enable, havingValue="true", matchIfMissing=true)`，缺省创建；显式 `false` 才跳过，且主配置已激活（被扫描） | 同名定义会冲突 | 重试与死信 |

- `QueueProperties`、`DeadLetterProperties` 经 `@EnableConfigurationProperties` 注册为属性 Bean，可直接注入。
- 只要 `plugin.queue.enable=true`，`messageTemplate` 一定存在（未配置 type 或实现缺失时回落内存分发器），`transactionalMessageTemplate` 的强依赖不会再导致启动失败。

### 4.1 传输实现（`*-bean` 与 utils SPI）

队列只按 `plugin.queue.type` 选实现，所有传输都来自 utils 的
`com.chua.common.support.concurrent.dispatcher.DispatcherProvider`，不再有队列私有 SPI。

| 名称 | 所在模块 | 依赖的宿主 Bean | 能力 |
|---|---|---|---|
| `memory`（默认） | `utils-support-common-starter` | — | 同进程发布/订阅 |
| `event-bean` | `spring-support-common-starter` | `ApplicationContext` 的事件总线 | 发布/订阅（同步语义，异步需给 multicaster 配 executor） |
| `redis-bean` | `spring-support-redis-starter` | 宿主 `RedisTemplate`（发布）+ `RedisMessageListenerContainer`（订阅；缺失时用宿主 `RedisConnectionFactory` 建托管容器） | 发布/订阅，JSON 线格式；`close()` 不关宿主客户端/容器 |
| `datasource-bean` | `spring-support-datasource-starter` | 宿主 `DataSource` | JDBC outbox：发布落库、轮询投递、失败退避重试、超限转死信并写入门户；表 `sys_queue_message` |
| `kafka` / `rabbitmq` / `mqtt` / `nats` / `chronicle` / `oracle` / `rsocket` / `socketio` / `zmq` | 对应 utils starter | —（自行建连） | 发布/订阅 |

- `*-bean` 适配器统一登记在各自模块的
  `META-INF/extensions/com.chua.common.support.concurrent.dispatcher.DispatcherProvider`，
  形如 `redis-bean=com.chua.starter.redis.support.dispatcher.RedisBeanDispatcherProvider`。
- Bean 适配器**复用宿主客户端**，不新建、不关闭宿主 Bean；只在 `close()` 里注销自己的订阅。
- 需要新传输时优先实现 utils 的 `DispatcherProvider` 并登记 SPI，队列侧无需改代码。

### 4.2 多实例（`plugin.queue.instances`）

一个宿主可同时启用多个传输实例，默认实例用于普通发送，其余按名指定或全部广播：

```yaml
plugin:
  queue:
    instances:
      memory: memory
      redis: redis-bean
      kafka: kafka
    default-instance: redis   # 未指定时取第一个（这里是 memory）
```

- 每个键创建一个 `MessageQueueTemplate`，注册进 `MessageQueueTemplates`；
- `plugin.queue.type` 只在**未配置 instances** 时生效（单实例兼容模式）；
- 装配后注入 `MessageQueueTemplates`：

```java
templates.send("kafka", "order.created", payload);  // 指定实例
templates.sendAll("order.created", payload);         // 全部实例广播
templates.defaultTemplate().send("order.created", payload); // 默认实例
```

- 默认实例模板同时以 `@Primary` 暴露为 `MessageQueueTemplate` Bean，旧的按类型注入代码无需改动。

### 4.3 ack 与重投

订阅方法可声明第二个参数 `com.chua.common.support.concurrent.dispatcher.DispatchAcknowledgment`：

```java
@QueueListener(value = "order.created", autoAck = false)
public void onCreated(Message message, Acknowledgment ack) { ... }   // 模板层句柄
// 或直接使用分发器契约（非注解路径）：
void onCreated(Message message, DispatchAcknowledgment ack) { ... }
```

| 传输 | ack | nack(requeue=true) |
|---|---|---|
| `kafka` | 关闭自动提交时 `commitSync(offset+1)` | `seek` 回退到当前位点重新消费 |
| `rabbitmq` | `basicAck(deliveryTag)` | `basicNack(deliveryTag, false, true)` |
| `datasource-bean` | 删除 outbox 行 | 退避重试，超限转死信 |
| `memory` / `event-bean` / `redis-bean` / 其它 | 逻辑确认（无 broker 语义） | 由模板重新 `publish` 一次 |

- 未声明确认参数的方法保持「消费即完成」；`dispatch(body)` 等价 `dispatchAck(body, AUTO)`。
- 同一目的地有多个订阅时，自动确认与手动确认**统一聚合**：全部成功才向传输层 ack，任一 nack 才按 requeue nack；处理器抛异常时兜底 `nack(true)`，不再吞掉。
- 订阅监听可用 `@QueueListener(type = "<实例名>")` 指定实例；`type` 既匹配 `plugin.queue.instances` 的键，也匹配传输类型（`getType()`），未指定走默认实例。多实例同名传输不再互相覆盖。



## 5. 完整配置

### 5.1 `plugin.queue`（`QueueProperties`）

| 配置路径 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `plugin.queue.enable` | `boolean` | `true` | 总开关；类级 `@ConditionalOnProperty(havingValue="true", matchIfMissing=true)`，不配置即装配；显式 `false` 才不装配任何队列 Bean |
| `plugin.queue.type` | `String` | `chronicle-queue` | 队列类型：`local`/空 → 内存分发器；其它值按 utils `DispatcherProvider` 的 SPI 名查找（`event-bean` / `redis-bean` / `kafka` / …），未命中回落内存分发器并打 WARN |
| `plugin.queue.default-destination` | `String` | 未设置（null） | 默认目标地址（属性已定义，当前代码未消费） |
| `plugin.queue.local.delay-threads` | `int` | `2` | 本地延迟消息调度线程数（`LocalConfig.delayThreads`） |
| `plugin.queue.mqtt.address` | `String` | `tcp://localhost:1883` | MQTT 服务器地址（需自行接入实现） |
| `plugin.queue.mqtt.client-id` | `String` | 未设置 | MQTT 客户端标识 |
| `plugin.queue.mqtt.username` / `plugin.queue.mqtt.password` | `String` | 未设置 | MQTT 凭据 |
| `plugin.queue.mqtt.qos` | `int` | `1` | QoS 级别 |
| `plugin.queue.mqtt.connection-timeout` | `int` | `30` | 连接超时（秒） |
| `plugin.queue.mqtt.keep-alive-interval` | `int` | `60` | 心跳间隔（秒） |
| `plugin.queue.kafka.bootstrap-servers` | `String` | `localhost:9092` | Kafka 集群地址（需自行接入实现） |
| `plugin.queue.kafka.group-id` | `String` | `default-group` | 消费组 |
| `plugin.queue.kafka.auto-offset-reset` | `String` | `earliest` | 位点重置策略 |
| `plugin.queue.kafka.enable-auto-commit` | `boolean` | `true` | 是否自动提交位点 |
| `plugin.queue.kafka.auto-commit-interval-ms` | `int` | `5000` | 自动提交间隔（毫秒） |
| `plugin.queue.kafka.acks` | `String` | `all` | 生产者确认机制 |
| `plugin.queue.rabbitmq.host` / `plugin.queue.rabbitmq.port` | `String` / `int` | `localhost` / `5672` | RabbitMQ 地址（需自行接入实现） |
| `plugin.queue.rabbitmq.username` / `plugin.queue.rabbitmq.password` | `String` | `""` | RabbitMQ 凭据 |
| `plugin.queue.rabbitmq.virtual-host` | `String` | `/` | 虚拟主机 |
| `plugin.queue.rabbitmq.connection-timeout` | `int` | `60000` | 连接超时（毫秒） |
| `plugin.queue.rocketmq.name-server` | `String` | `localhost:9876` | NameServer 地址（需自行接入实现） |
| `plugin.queue.rocketmq.producer-group` / `plugin.queue.rocketmq.consumer-group` | `String` | `default-producer` / `default-consumer` | 生产/消费组 |
| `plugin.queue.rocketmq.send-msg-timeout` | `int` | `3000` | 发送超时（毫秒） |
| `plugin.queue.rocketmq.max-message-size` | `int` | `4194304` | 最大消息大小（字节） |
| `plugin.queue.nats.url` | `String` | `nats://localhost:4222` | NATS 服务地址（需自行接入实现） |
| `plugin.queue.nats.username` / `plugin.queue.nats.password` / `plugin.queue.nats.token` | `String` | 未设置 | NATS 凭据 |
| `plugin.queue.nats.consumer-group` | `String` | `default-group` | 消费组 |
| `plugin.queue.nats.connection-timeout` | `long` | `5000` | 连接超时（毫秒） |
| `plugin.queue.nats.reconnect-wait` | `long` | `2000` | 重连等待（毫秒） |
| `plugin.queue.nats.max-reconnects` | `int` | `60` | 最大重连次数 |
| `plugin.queue.audit.enabled` | `boolean` | 未配置即关闭 | 是否装配 `MessageAuditInterceptor`；来自该类上的 `@ConditionalOnProperty(prefix="plugin.queue.audit", name="enabled")`，不属于 `QueueProperties` 字段 |

### 5.2 `plugin.dead-letter`（`DeadLetterProperties`）

| 配置路径 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `plugin.dead-letter.enable` | `boolean` | `true` | 死信总开关（缺省开启，与 `matchIfMissing=true` 一致）；显式 `false` 才跳过死信装配（`DeadLetterAutoConfiguration` 仍依赖主配置被扫描，`plugin.queue.enable=false` 时整块不生效） |
| `plugin.dead-letter.type` | `String` | `chronicle-queue` | 死信底层存储；`createDlqStorage` 先按 `DispatcherProvider` SPI 名解析（`redis-bean` / `kafka` / …），`local` 或未命中/初始化失败一律回落内存分发器并打 WARN |
| `plugin.dead-letter.delay-threads` | `int` | `2` | 死信延迟调度线程数 |
| `plugin.dead-letter.max-retries` | `int` | `3` | 最大重试次数 |
| `plugin.dead-letter.retry-delay-seconds` | `long` | `5` | 首次重试延迟（秒） |
| `plugin.dead-letter.max-retry-delay-seconds` | `long` | `300` | 重试延迟上限（秒） |
| `plugin.dead-letter.exponential-backoff` | `boolean` | `true` | 是否指数退避 |
| `plugin.dead-letter.backoff-multiplier` | `double` | `2.0` | 退避乘数 |

除上表外无其他配置；`type=chronicle-queue` 仅为默认字符串，模块内**不存在** Chronicle Queue 实现。

### 5.3 逐项配置示例（按功能分组）

#### ① 总开关与队列类型

| 配置项 | 含义 | 默认值 |
|---|---|---|
| `plugin.queue.enable` | 队列自动装配总开关；缺省 `true`（`matchIfMissing=true`），显式 `false` 才不注册任何队列 Bean | `true` |
| `plugin.queue.type` | 队列类型：`local`（内存分发器）或 `DispatcherProvider` 的 SPI 名（`event-bean` / `redis-bean` / `kafka` / `rabbitmq` / `mqtt` / `nats` / `chronicle` …）；未命中回落容器默认实现 | `chronicle-queue` |
| `plugin.queue.default-destination` | 预留的默认目标地址（当前代码未消费） | 未设置（null） |

```yaml
plugin:
  queue:
    enable: true          # 不开总开关，以下所有配置均不生效
    type: local           # local=内存分发器；也可填 redis-bean / kafka / rabbitmq / mqtt / nats 等 DispatcherProvider 名
    # default-destination: order.events   # 预留字段，当前代码未消费
```

#### ② 本地队列（type=local 时生效）

| 配置项 | 含义 | 默认值（含回落） |
|---|---|---|
| `plugin.queue.local.delay-threads` | 延迟消息（`sendDelayed`）调度线程数 | `2`；配置 ≤0 时 `DispatcherTemplate` 构造时回落为 `2` |

```yaml
plugin:
  queue:
    local:
      delay-threads: 2    # 0 或负数按 2 处理
```

#### ③ MQTT（属性模型，需自备客户端与 MessageQueueTemplate 实现）

| 配置项 | 含义 | 默认值 |
|---|---|---|
| `plugin.queue.mqtt.address` | broker 地址 | `tcp://localhost:1883` |
| `plugin.queue.mqtt.client-id` | 客户端标识 | 未设置（null） |
| `plugin.queue.mqtt.username` / `password` | 认证凭据 | 未设置（null） |
| `plugin.queue.mqtt.qos` | QoS 级别（0/1/2） | `1` |
| `plugin.queue.mqtt.connection-timeout` | 连接超时（秒） | `30` |
| `plugin.queue.mqtt.keep-alive-interval` | 心跳间隔（秒） | `60` |

```yaml
plugin:
  queue:
    mqtt:
      address: tcp://localhost:1883
      client-id: your-client-id
      username: your-username
      password: your-password      # 占位符，勿提交真实凭据
      qos: 1
      connection-timeout: 30       # 秒
      keep-alive-interval: 60      # 秒
```

#### ④ Kafka（`plugin.queue.type=kafka`，需 classpath 里有 `utils-support-kafka-starter`）

| 配置项 | 含义 | 默认值 |
|---|---|---|
| `plugin.queue.kafka.bootstrap-servers` | 集群接入地址 | `localhost:9092` |
| `plugin.queue.kafka.group-id` | 消费组 | `default-group` |
| `plugin.queue.kafka.auto-offset-reset` | 位点重置策略（earliest/latest/none） | `earliest` |
| `plugin.queue.kafka.enable-auto-commit` | 是否自动提交位点 | `true` |
| `plugin.queue.kafka.auto-commit-interval-ms` | 自动提交间隔（毫秒） | `5000` |
| `plugin.queue.kafka.acks` | 生产者确认级别（0/1/all） | `all` |

> 说明：以上 `plugin.queue.*` 下的 Kafka/RabbitMQ/MQTT/NATS 属性为**历史占位模型**，队列侧只按 `plugin.queue.type` 选择 `DispatcherProvider`；实际连接参数由对应 utils starter 自己的配置（如 `plugin.kafka.*`）读取，二者不要混用。

```yaml
plugin:
  queue:
    kafka:
      bootstrap-servers: localhost:9092
      group-id: default-group
      auto-offset-reset: earliest
      enable-auto-commit: true
      auto-commit-interval-ms: 5000
      acks: all
```

#### ⑤ RabbitMQ（属性模型，需自备客户端与 MessageQueueTemplate 实现）

| 配置项 | 含义 | 默认值 |
|---|---|---|
| `plugin.queue.rabbitmq.host` / `port` | 服务器地址与 AMQP 端口 | `localhost` / `5672` |
| `plugin.queue.rabbitmq.username` / `password` | 认证凭据 | 空串 `""` |
| `plugin.queue.rabbitmq.virtual-host` | 虚拟主机 | `/` |
| `plugin.queue.rabbitmq.connection-timeout` | 连接超时（毫秒） | `60000` |

```yaml
plugin:
  queue:
    rabbitmq:
      host: localhost
      port: 5672
      username: your-username
      password: your-password      # 占位符，勿提交真实凭据
      virtual-host: /
      connection-timeout: 60000    # 毫秒
```

#### ⑥ RocketMQ（属性模型，需自备客户端与 MessageQueueTemplate 实现）

| 配置项 | 含义 | 默认值 |
|---|---|---|
| `plugin.queue.rocketmq.name-server` | NameServer 地址 | `localhost:9876` |
| `plugin.queue.rocketmq.producer-group` / `consumer-group` | 生产/消费组 | `default-producer` / `default-consumer` |
| `plugin.queue.rocketmq.send-msg-timeout` | 同步发送超时（毫秒） | `3000` |
| `plugin.queue.rocketmq.max-message-size` | 单条消息上限（字节） | `4194304`（4MB） |

```yaml
plugin:
  queue:
    rocketmq:
      name-server: localhost:9876
      producer-group: default-producer
      consumer-group: default-consumer
      send-msg-timeout: 3000       # 毫秒
      max-message-size: 4194304    # 字节
```

#### ⑦ NATS（属性模型，需自备客户端与 MessageQueueTemplate 实现）

| 配置项 | 含义 | 默认值 |
|---|---|---|
| `plugin.queue.nats.url` | 服务器地址 | `nats://localhost:4222` |
| `plugin.queue.nats.username` / `password` / `token` | 认证凭据 | 未设置（null） |
| `plugin.queue.nats.consumer-group` | 消费组 | `default-group` |
| `plugin.queue.nats.connection-timeout` | 连接超时（毫秒） | `5000` |
| `plugin.queue.nats.reconnect-wait` | 重连等待（毫秒） | `2000` |
| `plugin.queue.nats.max-reconnects` | 最大重连次数（-1 无限） | `60` |

```yaml
plugin:
  queue:
    nats:
      url: nats://localhost:4222
      username: your-username
      password: your-password      # 占位符，勿提交真实凭据
      token: your-token
      consumer-group: default-group
      connection-timeout: 5000     # 毫秒
      reconnect-wait: 2000         # 毫秒
      max-reconnects: 60
```

#### ⑧ 审计拦截器

| 配置项 | 含义 | 默认值 |
|---|---|---|
| `plugin.queue.audit.enabled` | 是否装配 `MessageAuditInterceptor`；来自该类上的 `@ConditionalOnProperty`，**不是** `QueueProperties` 字段 | 未配置即关闭 |

```yaml
plugin:
  queue:
    audit:
      enabled: true    # 默认关闭；开启后注册审计拦截器 Bean（仍需自行编入收发链路）
```

#### ⑨ 死信队列

| 配置项 | 含义 | 默认值（含校验/回落） |
|---|---|---|
| `plugin.dead-letter.enable` | 死信总开关；缺省开启（`matchIfMissing=true`），显式 `false` 才跳过；主配置 `plugin.queue.enable=false` 时整块不生效 | `true` |
| `plugin.dead-letter.type` | 死信底层存储类型；按 `DispatcherProvider` SPI 名解析，`local`/未命中/初始化失败回落内存分发器并 WARN | `chronicle-queue` |
| `plugin.dead-letter.delay-threads` | 死信延迟调度线程数 | `2`；≤0 时回落 `2` |
| `plugin.dead-letter.max-retries` | 最大重试次数 | `3`；必须 >0，否则启动抛 `IllegalArgumentException` |
| `plugin.dead-letter.retry-delay-seconds` | 首次重试延迟（秒） | `5`；必须 >0，否则启动抛 `IllegalArgumentException` |
| `plugin.dead-letter.max-retry-delay-seconds` | 重试延迟上限（秒） | `300`；负数启动抛 `IllegalArgumentException`（0 合法但会把上限压为 0，不建议） |
| `plugin.dead-letter.exponential-backoff` | 是否指数退避 | `true` |
| `plugin.dead-letter.backoff-multiplier` | 退避乘数 | `2.0`；必须 >0，否则启动抛 `IllegalArgumentException` |

```yaml
plugin:
  dead-letter:
    enable: true
    type: local
    delay-threads: 2
    max-retries: 3
    retry-delay-seconds: 5
    max-retry-delay-seconds: 300
    exponential-backoff: true
    backoff-multiplier: 2.0
```

### 5.4 完整 YAML 示例（本地队列 + 审计 + 死信，可直接运行）

```yaml
plugin:
  queue:
    enable: true                 # 总开关：不开启则本文件其余 queue 配置全部无效
    type: local                  # 内存分发器；也可填 redis-bean / kafka 等 DispatcherProvider 名
    local:
      delay-threads: 4           # 延迟消息调度线程数（<=0 回落为 2）
    audit:
      enabled: true              # 装配审计拦截器 Bean
  dead-letter:
    enable: true                 # 缺省开启；显式 false 才跳过死信装配
    type: local                  # 死信底层存储：DispatcherProvider SPI 名（redis-bean/kafka/…），local 或未命中回落内存
    delay-threads: 2
    max-retries: 3               # 最多重试 3 次（必须 >0）
    retry-delay-seconds: 5       # 首次重试等 5 秒（必须 >0）
    max-retry-delay-seconds: 300 # 重试延迟上限 5 分钟
    exponential-backoff: true    # 5s -> 10s -> 20s ...
    backoff-multiplier: 2.0      # 退避乘数（必须 >0）
```

## 6. 使用方式

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-dispatcher-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

依赖说明：`spring-support-common-starter`（compile，必需，提供 JSON / `ModuleLog` / 服务信息）；`org.springframework:spring-tx`（compile，事务消息钩子）；`org.projectlombok:lombok`（provided，仅编译期）。传输层不额外引依赖：`DispatcherProvider` 与其实现由 utils 侧 starter 提供，本模块按 `plugin.queue.type` 通过 `ServiceProvider` 选择，未命中回落内存分发器。

最小启用示例（`type=local` 走内存分发器；接 Redis/Kafka 等时填对应的 `DispatcherProvider` SPI 名）：

```yaml
plugin:
  queue:
    enable: true
    type: local
    local:
      delay-threads: 2
  dead-letter:
    enable: true
    max-retries: 3
    retry-delay-seconds: 5
```

```java
// 发送：同步 / 异步 / 延迟
@Service
public class OrderPublisher {
    private final MessageQueueTemplate messageTemplate; // type=local 时由自动配置提供

    public OrderPublisher(MessageQueueTemplate messageTemplate) {
        this.messageTemplate = messageTemplate;
    }

    public void publish(OrderCreatedEvent event) {
        messageTemplate.send("order.created", event);                 // 返回 SendResult
        messageTemplate.sendAsync("order.audit", event);              // CompletableFuture<SendResult>
        messageTemplate.sendDelayed("order.timeout", event, Duration.ofMinutes(30));
    }
}

// 接收：参数支持 Message / Acknowledgment / String / byte[] / 反序列化 POJO
@Component
public class OrderListener {
    @QueueListener("order.created")
    public void onCreated(OrderCreatedEvent event) { /* 业务 */ }

    @QueueListener(value = "order.audit", group = "audit-group", autoAck = false)
    public void onAudit(Message message, Acknowledgment ack) {
        ack.acknowledge(); // 手动确认；异常未确认时框架 nack(true)（本地实现等同丢弃）
    }
}
```

Spring 事件互通：事件类标注 `@EventToQueue(value = "payment.order.created", headers = {"priority=high"})` 后，`applicationEventPublisher.publishEvent(...)` 会自动转发到队列；消费侧用 `@QueueEventListener(value = "payment.order.created", eventType = OrderCreatedEvent.class)` 接收。事务场景注入 `TransactionalMessageTemplate` 调 `sendAfterCommit(destination, payload)`：无事务立即发送，有事务注册 `TransactionSynchronization`，提交后再发。

`@EnableMessageQueue` 只是 `@Import(QueueAutoConfiguration.class)` 的语法糖；自动配置缺省即开（`plugin.queue.enable=true` 由 `matchIfMissing` 兜底），显式写 `enable=false` 时它也救不回来。

## 7. 使用场景

**适用**：① 单体应用内的进程内解耦，不希望引入外部 MQ 基础设施；② 已有 Spring `ApplicationEvent`，想平滑过渡到队列语义（`@EventToQueue` / `@QueueEventListener`）；③ 本地开发与测试用 `type=local` 跑通收发、重试、死信，生产再切换自定义 `MessageQueueTemplate`；④ 需要「数据库提交成功才发消息」的事务一致性发送。

**不适用/慎用**：跨节点、高可靠场景——`type=local` 仅单进程有效、消息存内存、重启即丢、`nack(requeue=true)` 只是重新投递一次（不保证持久化）；顺序 / 分区 / 海量吞吐需选择对应的 `DispatcherProvider`（`redis-bean` / `kafka` 等）。死信存储统一走内存分发器。

**与相邻模块取舍**：需要即时响应、长连接推送选 `spring-support-sync-starter`；需要重试、死信、事务等消息语义选本模块，二者可组合、互不依赖；`spring-support-job-starter` 与本模块无装配关系，不要混用；纯进程内通知直接用 Spring `@EventListener` 更简单。

## 8. 扩展点

- **替换 `MessageQueueTemplate`（推荐、当前真正生效的方式）**：实现 `send` / `sendAsync` / `send(destination, payload, headers)` / `subscribe(...)` / `unsubscribe` / `getType` / `isConnected` / `close` 并注册为 Spring Bean，即可整体接管收发。`messageTemplate` 带 `@ConditionalOnMissingBean(MessageQueueTemplate.class)` 不会冲突；注解监听按 `type` 解析模板：**优先按实例名**（`plugin.queue.instances.<name>` 或注册的 `queue.<name>`），其次按传输类型（`getType()`，需与 `plugin.queue.type` 一致，如 `"kafka"`），最后回落默认实例。多实例同名传输不再互相覆盖。所有注解监听按 `type` 解析模板；不指定 `type` 时用默认实例。
- **新增传输实现（推荐）**：实现 utils 的 `com.chua.common.support.concurrent.dispatcher.DispatcherProvider`，以自己的 SPI 名登记到 `META-INF/extensions/com.chua.common.support.concurrent.dispatcher.DispatcherProvider`，再把 `plugin.queue.type` 配成该名即可；队列语义（延迟、确认、死信、订阅生命周期）由 `DispatcherTemplate` 统一处理，不必再写一套模板。
- **Spring Bean 型实现（如 `redis-bean` / `event-bean`）**：放在对应 starter，构造时从容器取宿主已有的能力（`RedisTemplate` / `RedisMessageListenerContainer` / `ApplicationContext` 事件总线），`close()` 只注销自己的订阅、不关闭宿主 Bean；队列侧按 SPI 名选择即可。
- **横切组件接口**（Bean 已注册，但收发链路不会自动调用，需在自己的 `MessageQueueTemplate` 或业务代码中显式编排）：

| 接口 | 默认实现（已注册 Bean） | 关键方法 |
|---|---|---|
| `MessageInterceptor` | `LoggingMessageInterceptor`、`MetricsMessageInterceptor`、`MessageTraceInterceptor`（以上无条件注册）、`MessageAuditInterceptor`（需 `plugin.queue.audit.enabled=true`） | `beforeSend` / `afterSend` / `beforeReceive` / `afterReceive` / `getOrder` |
| `MessageFilter` | `DuplicateMessageFilter`（5 分钟 TTL 去重） | `filter(Message)` |
| `MessageConverter` | `GzipMessageConverter`（≥1KB 才压缩，`X-Compressed` 头） | `convertBeforeSend` / `convertAfterReceive` |
| `MessageRateLimiter` | `SemaphoreMessageRateLimiter`（默认 100 许可） | `tryAcquire` / `acquire` / `release` |
| `MessageRouter` | `TenantBasedMessageRouter`（按 `tenantId` 头路由到 `原目标.tenant.<id>`） | `route` / `supports` / `getOrder` |

- **重试与死信**：`RetryPolicy` 为纯 POJO 策略（`maxRetries` / `initialDelay` / `maxDelay` / `multiplier` / `enableDeadLetter` / `deadLetterSuffix` 默认 `.dlq`，提供 `defaultPolicy` / `fastRetry` / `slowRetry` / `noRetry` 静态工厂）；`DeadLetterTemplate` 支持双模板构造（主模板 + 独立死信存储），死信消息带 `X-Retry-Count` / `X-Original-Destination` / `X-Failure-Reason` / `X-Failure-Time` / `X-Original-Message-Id` 头，重试走 `retry:` 前缀目标、死信走 `dlq:` 前缀目标。`@DeadLetterListener` 注解**没有对应解析器**，监听死信需自行用 `@QueueListener` 订阅死信目标。

## 9. 常见问题

**Q1：引入 starter 后为什么没有 `MessageQueueTemplate` Bean？**
先确认是不是显式写了 `plugin.queue.enable=false`——缺省是 `true`（`matchIfMissing=true`），只有显式关掉才不装配。缺省装配时 `type` 未配或对应 `DispatcherProvider` 未注册会回落内存分发器并打日志，`MessageQueueTemplate` 仍然存在。

**Q2：配了 `type` 但对应实现没装，启动会失败吗？**
不会。`createTemplate` 先按 SPI 名找实现，找不到再取容器内 `DispatcherProvider`，仍没有则回落 `MemoryDispatcherProvider` 并打日志；`messageTemplate`（`@Primary`）因此总存在，`TransactionalMessageTemplate` 的构造器强依赖不会失败。要换真 broker 实现就装对应 starter 并把 `type` 写成它的 SPI 名。

**Q3：`@QueueListener` / `@QueueEventListener` 方法没被调用？**
`MessageListenerBeanPostProcessor` 按注解 `type`（缺省取 `plugin.queue.type`）解析模板：**优先实例名**（`plugin.queue.instances` 的键 / `queue.<name>` Bean），其次传输类型（`getType()`），最后回落默认实例。找不到会打印 `No MessageQueueTemplate found for instance/type` 并跳过注册。另外本地实现**忽略 `group`**（不支持消费组），`concurrency > 1` 通过 `Semaphore` + 虚拟线程包装实现。

**Q4：死信队列为什么不生效？**
① `plugin.dead-letter.enable` 未设 `true`；② 主开关 `plugin.queue.enable=false`——`DeadLetterAutoConfiguration` 不在 `AutoConfiguration.imports` 里，只靠 `QueueAutoConfiguration` 的 `@ComponentScan` 带入；③ `@DeadLetterListener` 没有解析器，要自己用 `@QueueListener` 订阅 `dlq:` 目标。

**Q5：`LoggingMessageInterceptor`、`DuplicateMessageFilter` 等 Bean 存在，为什么没效果？**
它们只是被 `@ComponentScan` 注册成 Bean；`DispatcherTemplate` / `DeadLetterTemplate` 的收发链路**不会自动调用**拦截器/过滤器/转换器，需在自定义 `MessageQueueTemplate` 中显式编排。

**Q6：与 Spring Boot 4 兼容吗？消息会丢吗？**
兼容。本模块只用 `META-INF/spring/...AutoConfiguration.imports` 登记自动配置（Boot 2.7 起标准方式，Boot 4 继续支持），无 `spring.factories`；本地实现用 Java 21 虚拟线程（`Thread.ofVirtual()`），要求运行时 JDK 21+。本地队列消息在内存中，进程重启即丢，可靠性要求高时请实现自己的 `MessageQueueTemplate` 对接持久化 MQ。

## 10. 生产注意事项

1. **开关与类型**：`plugin.queue.enable=true` 即会创建 `MessageQueueTemplate`（`DispatcherTemplate`），传输按 `plugin.queue.type` 选择：`local`/空 → 内存分发器，其它值按 `DispatcherProvider` SPI 名查找，未命中回落内存分发器并打 WARN，不会因缺实现导致启动失败。
2. **本地实现的可靠性边界**：`type=local` 走内存分发器，消息存内存、进程重启即丢；`nack(requeue=true)` 仅重新投递一次；不支持消费组、顺序分区与海量吞吐。生产高可靠场景请把 `plugin.queue.type` 配成持久化实现（`redis-bean` / `kafka` / `rabbitmq` …）或自备 `MessageQueueTemplate`，并保证 `getType()` 与配置一致。
3. **横切组件不会自动生效**：`MessageInterceptor`（日志/指标/链路/审计）、`DuplicateMessageFilter`、`GzipMessageConverter`、`SemaphoreMessageRateLimiter`、`TenantBasedMessageRouter` 只是注册成 Bean，收发链路**不会自动调用**，需在自定义 `MessageQueueTemplate` 或业务代码中显式编排。
4. **死信参数校验**：`plugin.dead-letter.max-retries`、`retry-delay-seconds`、`backoff-multiplier` 必须 >0，`max-retry-delay-seconds` 不可为负，否则 `DeadLetterTemplate` 初始化抛 `IllegalArgumentException` 使启动失败；`type` 非 `local` 只会 WARN 后回落本地存储，不要误以为接入了外部 MQ。
5. **审计拦截器默认关闭**：`plugin.queue.audit.enabled` 未配置即不装配；它是注解条件而非 `QueueProperties` 字段，配置时注意前缀是 `plugin.queue.audit.enabled`。
6. **运行时要求**：JDK 21+（虚拟线程）；`@QueueListener` 的 `concurrency > 1` 通过 `Semaphore` + 虚拟线程包装实现，本地实现忽略 `group`。
7. **凭据安全**：示例中的 `your-username` / `your-password` / `your-token` 均为占位符；真实凭据请通过环境变量或配置中心注入，不要把明文口令提交进代码库或 YAML。
8. **变更后先冒烟**：调整 `type`、`delay-threads`、死信参数后，先在测试环境验证收发、重试与死信转移链路，再发布生产。

## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 3 处 ConditionalOnProperty） | 支持 | `plugin.queue.enable`（`QueueAutoConfiguration` 类级，`havingValue="true"` + `matchIfMissing=true`，缺省开启；`SocketQueueAutoConfiguration` 另带 matchIfMissing 见下）、`plugin.dead-letter.enable`（`DeadLetterAutoConfiguration` 类级，缺省开启，显式 `false` 才跳过）、`plugin.queue.audit.enabled`（`MessageAuditInterceptor` Bean 级，缺省关闭，详见模块 README 开关表） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| `plugin.queue.enable` | `@ConditionalOnProperty(prefix="plugin.queue", name="enable", havingValue="true", matchIfMissing=true)`（`QueueAutoConfiguration` 类级，缺省开启；`SocketQueueAutoConfiguration` 同键亦带 `matchIfMissing=true`） | 开启（不配置即装配队列主通道；显式 `false` 才关闭） |
| `plugin.queue.dead-letter.enable` | `@ConditionalOnProperty(prefix="plugin.queue.dead-letter", name="enable", havingValue="true")`（`DeadLetterAutoConfiguration` 类级，无 matchIfMissing） | 关闭（不装死信） |
| `plugin.queue.audit.enabled` | `@ConditionalOnProperty(prefix="plugin.queue.audit", name="enabled", havingValue="true")`（`MessageAuditInterceptor` Bean 级，无 matchIfMissing） | 关闭（不装审计拦截器） |

