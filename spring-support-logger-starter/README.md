# spring-support-logger-starter

日志采集与检索一体化模块：客户端运行时注入 slf4j Appender（自动探测 Logback / Log4j2），经 utils 同步通道（TCP）把日志事件推送到远端；服务端接收、存储并提供 `/v2/logger` REST / SSE 检索与实时推送。通过 `plugin.logger.type` 选择角色：`client`（默认）/ `server` / `both`。

模块坐标：`com.chua:spring-support-logger-starter:4.0.0.51`，自动装配入口见 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`：

- `com.chua.starter.logger.LoggerAutoConfiguration`（采集客户端 + 接收服务端）
- `com.chua.starter.common.support.log.TracePortalConfiguration`（链路日志汇聚，默认关闭）
- `com.chua.starter.common.support.log.MdcReactorPropagationConfiguration`（Reactor 响应式链路 MDC 自动传播）

> 本模块同时承载了一批「随包迁移」的历史能力：MDC 链路追踪、HTTP 参数日志过滤器、服务信息端点 / 横幅（`plugin.service-info`）等，详见下文「配置说明」与「注意事项」。

## 能力概览

Logger 数据路径及与 SkyWalking / OpenTelemetry 的边界、关联字段见[架构图](docs/架构图.md)。APM Agent 与 Logger 请求标识分别保留；本模块不以 OAP 查询适配器替代 Agent 插桩。

- **采集客户端**（client / both）
  - slf4j 绑定自动探测：按 classpath 注入 Logback 或 Log4j2 Appender（`frameworks=auto|logback|log4j2|none`）；Logback 同时覆盖关闭 additivity 的 logger 及其父级截断点。
  - 有界内存队列（`queue-capacity`）：队列满时丢弃新事件并计数，**绝不阻塞业务线程**。
  - 批量推送线程（`batch-size` / `flush-interval-ms`）：攒满条数或超时即整批发送；停机前排空队列尽量不丢尾批。
  - 防递归保护：本模块自身（`com.chua.starter.logger.`）与同步通道（`com.chua.common.support.network.sync`）的日志不进采集队列。
- **传输通道**：utils `TcpSyncServer` / `TcpSyncClient`（topic `logger-events`）；优先经服务发现（`client.service-name` + `client.scatter-id`）寻址服务端，`client.server-url` 显式地址兜底；`both` 角色且未配 `server-url` 时自动回环 `tcp://127.0.0.1:{server.port}`。
- **接收服务端**（server / both）
  - TCP 监听（`server.host` / `server.port`，默认 `0.0.0.0:19391`），发现中心可用时按 `server.service-name` + `server.scatter-id` 注册。
  - 存储引擎可插拔（`storage.engine`）：`datasource-bean`（复用容器 DataSource 落 JDBC KV）/ `memory`（有界内存）/ `redis-bean`（SPI 探测）；引擎不可用时回落 `memory` 并告警。
  - 日志事件速率（EPS）时序落 `logger_eps` 表，建表脚本 `db/init/V1.0__init_all_logger.sql`（`CREATE TABLE IF NOT EXISTS`，幂等）。
- **检索与实时 API**（`/v2/logger`，仅 Servlet Web 环境装配）
  - `GET /apps`：应用 / 实例清单。
  - `GET /events`：分页查询（应用、实例、级别、关键字、traceId、时间区间、游标翻页，`limit` 1~500，默认 100）。
  - `GET /traces`：按 traceId 聚合的链路摘要（条数 / 错误数 / 起止 / 涉及应用，`limit` 1~200，默认 50）。
  - `GET /stats`：统计信息（total / levels / eps / topLoggers / apps / instances）。
  - `DELETE /events`：按条件删除（应用 / 实例 / 级别 / `before` 时间戳）。
  - `POST /ingest`：浏览器 / JS 批量推送入口（单批上限 1000 条；必须通过宿主认证并带 `x-logger-app`；可选 `x-logger-token` 仅作额外校验）。
   - `POST /trace/register`、`POST /trace/report`：认证用户为每个业务请求登记 trace，并分别上报请求与响应阶段；认证用户须获该应用的 `logger:app:<应用名>:write` 权限，或显式获授 `logger:app:*:write`，管理员可写任意应用。
  - `GET /trace/blocked`、`POST /trace/unblock`：管理员查询封锁记录，并按应用或用户解除封锁。
  - `GET /trace/providers`、`GET /trace/spans`：可选链路 SPI 的实现清单与真实 Span 查询；未安装/后端不可用只降级本视图。
  - `GET /trace/diagnostics`、`POST /trace/diagnostics`：可选方法诊断 SPI 的实现清单与管理员受限诊断。
  - `GET /sdk.js`：零依赖浏览器 SDK（UMD）。
  - `GET /stream`：SSE 实时日志流（事件名 `log` / `heartbeat` / `open`，订阅过滤条件与 `/events` 同口径）。
- **浏览器 SDK**（`/v2/logger/sdk.js`）：采集 console、window 异常、网络失败（HTTP ≥ 400 或连接失败）、资源加载错误；仅对同源业务请求按 `register → request report → business request → response report` 独立建立 trace 并通过 `x-trace-id` 关联，避免跨源自定义头触发 CORS 预检；跨源请求仍可采集普通网络日志。支持采样率、忽略规则与 `beforeSend` 钩子；自动附带 `mdc.page` 与 `mdc.sessionId`。SDK 生命周期与普通日志上报均须认证身份具备对应应用的 `logger:app:<应用名>:write` 权限（管理员可跨应用）。
- **MDC 链路追踪**（随包能力）：`MdcHandlerFilter` 注册于过滤链最前（Header `x-trace-id`），`MdcTaskDecorator` / `MdcWrap` 覆盖异步线程池与 WebSocket，Reactor 场景经 `Hooks.enableAutomaticContextPropagation()` 自动传播；另提供 RestTemplate / HttpClient traceId 拦截器。
  - Logger `traceId` 与 APM 的 trace/span 是独立字段。`TraceContexts` 按名经可选 SPI（`TraceContextProvider`）读取 `skywalking`（trace/segment/span）与 `opentelemetry`（trace/span，无 segment）两个实现，Appender 入队前固定日志事件的 MDC 快照。异步事件只使用其生产时的 MDC，不读取队列消费者上下文；缺少实现或活动 span 时不影响 Logger 采集。装 SkyWalking 只读 Agent toolkit，不因配置 OAP 查询连接而安装 Agent；装 `spring-support-logger-opentelemetry-starter` 后日志自动带上 `otelTraceId` / `otelSpanId`（该模块同时为 HTTP 请求生成 Span）。
  - `/traces` 的链路聚合优先使用 `otelTraceId`（与 APM 侧 Span 同源），没有时回落到 Logger 自有请求 `traceId`；结果里的 `traceProvider` 标明来源。
- **服务信息**（随包能力，`plugin.service-info`）：`GET /service-info` 端点 + 启动横幅，可选基础认证（用户名 / 密码 / IP 白名单）。
- **SPI 扩展**：`META-INF/extensions` 注册 `DefaultConsole`（watchlog 控制台）。

## 可选真实 Span 与方法诊断 SPI

- Logger 只消费 utils 的 `OtnlEngine` 与 `TraceContextProvider`，不声明 SkyWalking、OpenTelemetry、APM 或 server 实现依赖。`GET /v2/logger/trace/providers` 在每次请求时枚举当前已安装、声明支持 `traces` 的引擎，不发起 OAP 探活；没有实现时返回空列表。
- `GET /v2/logger/trace/spans?provider=<实现名>&traceId=<后端TraceID>` 只调用明确选择的实现；未安装、卸载、关闭或后端不可用均返回可解释的降级结果，不阻断 `/events`、`/traces` 和 SSE。连接、认证、超时沿用实现自身的配置，不在 Logger 内再设一套 OAP 地址。
- 控制台「后端 Span」按需加载，实现名从接口获取；「方法诊断」在页面工具栏独立打开抽屉，不要求先选中日志链路。Logger `traceId` 与日志保存的 `skywalkingTraceId`、`skywalkingSegmentId`、`skywalkingSpanId` 分开显示，不把浏览器请求 ID 当成 OAP Trace ID。关联日志必须同时匹配后端 trace、segment、span 三个标识。
- Span 层级使用 `segmentId + parentSpanId`，跨段/跨线程使用 `refs`（含父 trace/segment/span 和引用类型）。父 Span ID 为 `0` 是合法值。多父引用保留在详情，父节点不在结果中时保留为根，不按时间猜测连边。`OtnlSpan` 保留旧 17 参数构造器，旧引擎无需补传引用。
- `MethodDiagnosticProvider` 是 utils 公共的容器托管诊断 SPI；server 模块提供 Arthas 实现，Logger 通过 `ObjectProvider` 延迟取用，没有实现也能启动。`GET /v2/logger/trace/diagnostics` 只向有效管理员返回实现名；`POST` 指定 `provider` 与结构化请求，不能提交任意命令或 OGNL。
- Arthas 方法诊断需要管理员明确指定项目 ID、精确类名、方法名、Telnet 端口；不根据日志应用/实例名猜项目，不自动 attach。服务端限制为 1~5 次、1~15 秒、48 KiB 输出，同一宿主进程内按主机串行（多实例部署需由外部调度避免并发）；拒绝通配符、表达式与 JDK 类。远端需 Python 3、项目目录下有效 `app.pid`，且端口所属进程或 Arthas 提示符 PID 必须与该文件一致，否则拒绝执行。
- 到期或输出超限后发送 Ctrl+C，并检查是否返回终端提示符；没有确认就明确报告未确认，不把关闭网络连接当作停止成功。既有 `/ms/server/arthas/**` 管理入口也显式要求有效管理员，缺少鉴权实现时拒绝访问。
- Span 与诊断面板独立管理超时、取消和过期结果；取消页面请求只停止本地等待，不能据此保证远端工作已结束，Arthas 的期限由远端脚本独立控制。日志事件共享请求由自身 90 秒期限管理，单个消费者离开不取消其他消费者共用的请求。

已按无实现、SPI 抛错、后端关闭、未采样、父 Span `0`、跨段/悬空/环形引用、超大 trace、404、超时取消、非管理员、PID 不匹配、中断未确认等边界设计降级与重试。上述是源码契约，不代表已验证 Agent/OAP 采样、远端 Python/Arthas 中断或浏览器运行态。本次仅做离线编译及静态、类型、语法、编码、依赖检查，不启动、探测服务或运行测试。

## 引入方式

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-logger-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

引入即生效（无需额外开关）：

- 默认角色 `client`：仅注入 Appender 采集并推送，不启动接收端。
- Logback / Log4j2 依赖为 `provided`：模块按宿主既有绑定自动探测，不把日志实现传递给消费方。
- `/v2/logger` 检索 API 仅在 Servlet Web 环境注册；纯非 Web 应用只提供 TCP 接收与存储能力。

## 配置说明

### 配置总表

#### `plugin.logger.*`（采集与接收主配置）

| 配置键 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `plugin.logger.type` | String | `client` | 角色：`client` / `server` / `both` |
| `plugin.logger.app-name` | String | `""` | 应用名；为空回落 `spring.application.name`，再回落 `unknown` |
| `plugin.logger.transport` | String | `tcp` | 传输协议，目前固定 `tcp` |
| `plugin.logger.frameworks` | String | `auto` | slf4j 绑定探测：`auto` / `logback` / `log4j2` / `none` |
| `plugin.logger.client.service-name` | String | `logger-server` | 服务端在发现中心的服务名 |
| `plugin.logger.client.scatter-id` | String | `""` | 业务分组；为空回落 `client.service-name` |
| `plugin.logger.client.server-url` | String | `""` | 显式服务端地址（如 `tcp://172.16.9.194:19391`），发现不可用时兜底 |
| `plugin.logger.client.batch-size` | int | `100` | 批量推送条数阈值；配置 ≤ 0 时按 `1` 生效 |
| `plugin.logger.client.flush-interval-ms` | long | `1000` | 刷新间隔（毫秒）；配置 < 50 时按 `50` 生效 |
| `plugin.logger.client.queue-capacity` | int | `8192` | 内存队列容量；配置 < 256 时按 `256` 生效；满则丢弃并计数 |
| `plugin.logger.server.host` | String | `0.0.0.0` | TCP 监听地址 |
| `plugin.logger.server.port` | int | `19391` | TCP 监听端口 |
| `plugin.logger.server.service-name` | String | `logger-server` | 注册到发现中心的服务名（与客户端对齐） |
| `plugin.logger.server.scatter-id` | String | `""` | 注册分组；为空回落 `server.service-name` |
| `plugin.logger.server.ingest-token` | String | `""` | `POST /v2/logger/ingest` 的额外共享密钥；为空不校验，非空时还要求请求头 `x-logger-token` 相等；不能代替用户认证 |
| `plugin.logger.storage.engine` | String | `datasource-bean` | 存储引擎：`datasource-bean` / `memory` / `redis-bean`；无 DataSource 或 SPI 缺失时回落 `memory` |
| `plugin.logger.storage.retention-hours` | long | `72` | 原始日志保留时长（小时） |
| `plugin.logger.storage.memory-capacity` | int | `100000` | `memory` 引擎最大保留条数；配置 &lt; 1000 时按 `1000` 生效；超出丢最旧事件 |
| `plugin.logger.server.trace-requests-per-minute` | int | `60` | 每个认证用户+应用每分钟允许登记的 trace 数；超限后持久封锁 30 分钟 |
| `plugin.logger.server.ingest-requests-per-minute` | int | `300` | 每个认证用户+应用每分钟允许的 ingest 请求数；与 trace 独立计数，超限后持久封锁 30 分钟 |

请求生命周期状态、两类频控计数与日志事件共用 JDBC 事务写入。启用 SDK trace/HTTP ingest 的服务端必须使用可用的 `datasource-bean` JDBC 存储；非 JDBC 引擎或数据库不可用时，这些接口失败关闭并返回服务不可用，不会退化为堆内存或本地文件状态。历史频控记录会保留封锁期限；历史表迁移若遇到身份重复则拒绝启动该能力，不丢弃旧记录。

#### `plugin.log.*`（参数日志 / 慢请求）

| 配置键 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `plugin.log.enable` | boolean | `true` | 是否启用参数日志过滤器（记录请求方法 / URL / 参数 / 自定义头 / 耗时） |
| `plugin.log.open-interface-log` | boolean | `false` | 是否开启接口日志事件 |
| `plugin.log.slow-request-threshold-ms` | long | `3000` | 慢请求阈值（毫秒），超过打印 WARN |

> 参数日志过滤器 Bean 的注册条件为 `plugin.log.enable=true`（未显式配置时不注册）。该配置类属随包迁移能力，需宿主装配 `LogConfiguration` 才生效（见「注意事项」）。

#### `plugin.log.portal.*`（链路日志汇聚，默认关闭）

| 配置键 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `plugin.log.portal.enabled` | boolean | `false` | 是否启用链路日志汇聚；`true` 才装配 Appender |
| `plugin.log.portal.file` | String | `./logs/trace-portal.log` | 汇聚块输出文件路径 |
| `plugin.log.portal.max-events-per-trace` | int | `200` | 单链路最大缓冲条数，达到即收口 |
| `plugin.log.portal.idle-millis` | long | `3000` | 链路空闲多久（毫秒）自动收口 |
| `plugin.log.portal.max-pending-traces` | int | `512` | 最大待收口链路数，超过淘汰最老的 |
| `plugin.log.portal.sweep-interval-millis` | long | `1000` | 空闲清扫周期（毫秒） |

#### `plugin.service-info.*`（服务信息端点与横幅）

| 配置键 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `plugin.service-info.enable` | boolean | `true` | 是否启用 `/service-info` 端点与横幅（仅 Web 环境） |
| `plugin.service-info.banner` | boolean | `true` | 启动时是否输出横幅 |
| `plugin.service-info.auth-enable` | boolean | `false` | 是否对 `/service-info` 启用认证（过滤器注册条件 `plugin.service-info.auth.enable=true`） |
| `plugin.service-info.auth-username` | String | `admin` | 认证用户名 |
| `plugin.service-info.auth-password` | String | `""` | 认证密码；生产环境务必显式配置 |
| `plugin.service-info.auth-ip-whitelist` | Set&lt;String&gt; | 空 | IP 白名单（精确 / 通配符 / CIDR），命中跳过认证 |
| `plugin.service-info.infrastructure` | boolean | `true` | 横幅是否展示基础设施连接信息（仅展示真实配置了的中间件） |

### 逐项配置示例

**角色与采集客户端：**

```yaml
plugin:
  logger:
    type: client                # client：只采集推送；server：只接收；both：单进程闭环
    app-name: order-service     # 缺省回落 spring.application.name
    frameworks: auto            # auto | logback | log4j2 | none
    client:
      service-name: logger-server
      scatter-id: prod-cluster  # 同一服务名下区分集群；留空回落 service-name
      server-url: ""            # 留空走服务发现；直连示例：tcp://172.16.9.194:19391
      batch-size: 200           # 攒满 200 条即推送（<=0 按 1）
      flush-interval-ms: 500    # 500ms 未攒满也推送（<50 按 50）
      queue-capacity: 16384     # 有界队列容量（<256 按 256）
```

**接收服务端：**

```yaml
plugin:
  logger:
    type: server
    server:
      host: 0.0.0.0
      port: 19391
      service-name: logger-server
      scatter-id: prod-cluster
      ingest-token: change-me   # 额外共享密钥；请求仍必须通过宿主认证
      trace-requests-per-minute: 60
      ingest-requests-per-minute: 300
    storage:
      engine: datasource-bean   # datasource-bean | memory | redis-bean
      retention-hours: 168      # 保留 7 天
      memory-capacity: 200000   # memory 引擎上限
```

**链路日志汇聚（默认关闭，按需开启）：**

```yaml
plugin:
  log:
    portal:
      enabled: true
      file: ./logs/trace-portal.log
      max-events-per-trace: 200
      idle-millis: 3000
      max-pending-traces: 512
      sweep-interval-millis: 1000
```

**参数日志与慢请求：**

```yaml
plugin:
  log:
    enable: true
    open-interface-log: false
    slow-request-threshold-ms: 3000
```

**服务信息端点（开启认证示例）：**

```yaml
plugin:
  service-info:
    enable: true
    banner: true
    auth-enable: true
    auth-username: admin
    auth-password: change-me
    auth-ip-whitelist:
      - 127.0.0.1
      - 192.168.0.0/16
    infrastructure: true
```

### 完整 YAML 使用示例

单机联调（both：同进程采集 + 接收 + 检索）：

```yaml
spring:
  application:
    name: order-service

plugin:
  logger:
    type: both                  # 客户端与服务端同进程，自动回环 127.0.0.1:19391
    app-name: order-service
    frameworks: auto
    client:
      service-name: logger-server
      batch-size: 100
      flush-interval-ms: 1000
      queue-capacity: 8192
    server:
      host: 0.0.0.0
      port: 19391
      ingest-token: change-me
    storage:
      engine: datasource-bean   # 复用容器 DataSource；无 DataSource 时自动回落 memory
      retention-hours: 72
      memory-capacity: 100000
  log:
    enable: true
    open-interface-log: false
    slow-request-threshold-ms: 3000
  service-info:
    enable: true
    banner: true
```

生产分离部署：业务应用用上面 `type: client` 的客户端片段；日志服务单独部署 `type: server` 的服务端片段，二者通过服务发现（或 `client.server-url`）对接。

## 使用示例

**1. 宿主认证 / codec 传输桥：**

在宿主 `createContextApp({ extend })` 中先安装传输桥，再初始化 SDK。此实现复用宿主令牌、codec、取消信号，并保留原始 HTTP 状态，使服务端 `429` 能触发 SDK 本地暂停：

```ts
import { setLoggerTokenProvider, setLoggerTransportAdapter } from "@pages/logger/src/api/http";
import type { LoggerTransportRequest } from "@pages/logger/src/api/http";
import { getAccessToken } from "@repo/utils";

createContextApp({
  // 其它应用配置略
  extend: (_vueApp, context) => {
    const http = context.http.getInstance();
    setLoggerTokenProvider(() => getAccessToken() || undefined);
    setLoggerTransportAdapter((request: LoggerTransportRequest) =>
      http.request({
        url: request.url,
        method: request.method,
        headers: request.headers,
        data: request.body,
        signal: request.signal,
        validateStatus: () => true,
        hc: request.hc,
      }).then((response) => ({ status: response.status, data: response.data }))
        .catch((error: unknown) => {
          // 统一响应拦截器可能把 HTTP 错误包装成 Error；恢复状态供 SDK 识别 429。
          const source = error as {
            response?: { status?: number; data?: unknown };
            status?: number;
            data?: unknown;
          };
          if (source.response) {
            source.status = source.response.status;
            source.data = source.response.data;
          }
          throw error;
        })
    );
  },
});
```

`extend` 必须在 SDK 初始化前执行。桥接缺失时，页面 API 会退回同源 `fetch`；该回退仅适合
独立调试，生产嵌入必须使用宿主桥，不能用裸 `fetch` 绕过认证或 codec。

**2. 浏览器页面接入零依赖 SDK：**

```html
<script src="/v2/logger/sdk.js"></script>
<script>
  LoggerJS.init({
    app: 'my-web-app',        // 应用名，缺省取 location.hostname
    level: 'info',            // console 采集下限：debug|info|warn|error
    console: true,            // 劫持 console
    errors: true,             // 捕获 window.onerror / unhandledrejection
    network: true,            // 采集 fetch / XHR 网络失败
    resources: true,          // 采集资源加载错误
    trace: true,              // 每个请求独立登记并上报请求/响应阶段
    sampleRate: 1,            // 采样率 0~1
    beforeSend: null          // (event) => event | false，返回 false 丢弃
  });
  LoggerJS.info('页面已就绪');
  LoggerJS.error('下单失败', { orderId: 123 });
</script>
```

**3. 浏览器业务代码手动上报：**

在已安装宿主桥的模块中调用包内 API；认证令牌由桥接注入，应用名需显式提供：

```ts
import { ingestLoggerEvents } from "@pages/logger/src/api/logger";

await ingestLoggerEvents("my-web-app", [{
  level: "ERROR",
  logger: "com.demo.OrderService",
  message: "order create failed",
  ts: Date.now(),
}]);
```

**4. HTTP 日志推送（需要真实登录身份）：**

```bash
curl -X POST "http://your-logger-server:8080/v2/logger/ingest" \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <登录 access token>" \
  -H "x-logger-app: my-web-app" \
  -H "x-logger-token: change-me" \
  -d '{"events":[{"level":"ERROR","logger":"pay","message":"refund failed"}]}'
```

`x-logger-token` 仅在配置 `plugin.logger.server.ingest-token` 时作为第二道校验；它不能替代 `Authorization` / 宿主认证。事件体中的 `traceId` 不会建立或授权请求生命周期，普通日志的 trace 关联由 SDK 独立协议完成。

**5. 请求级 trace 与管理员解封：**

- SDK 对每个同源业务请求分别调用 `/trace/register`，上报 `phase=request` 后才发业务请求，再上报 `phase=response`；跨源请求不登记 trace、不添加 `X-Trace-Id`，以免引入 CORS 预检；`X-Trace-Id` 仅用于关联日志，不作为身份凭据。
- `POST /ingest`、`POST /trace/register`、`POST /trace/report` 均要求宿主认证身份具有 `logger:app:<应用名>:write` 权限，或显式获授 `logger:app:*:write`；管理员可跨应用写入。应用名由请求指定，但必须同时匹配宿主权限快照，不能仅凭有效登录身份更换应用。
- `trace-requests-per-minute` 与 `ingest-requests-per-minute` 分别按认证用户+应用计数，默认每分钟 60 / 300 次。超限会持久封锁 30 分钟；SDK 收到封锁响应后停止继续发送日志，管理员解封后已暂停的页面 SDK 仍需等待本地暂停期结束或刷新页面。
- 管理端点均要求管理员身份：`GET /v2/logger/trace/blocked` 查看当前封锁；`POST /v2/logger/trace/unblock` 请求体为 `{"scope":"app","value":"my-web-app"}` 或 `{"scope":"user","value":"<用户 ID>"}`。解封只重置仍处于有效封锁期的匹配记录。

**6. 检索与实时流：**

```bash
# 分页查询（limit 1~500）
curl "http://your-logger-server:8080/v2/logger/events?app=order-service&level=ERROR&limit=100"

# 链路摘要
curl "http://your-logger-server:8080/v2/logger/traces?limit=50"

# 统计
curl "http://your-logger-server:8080/v2/logger/stats"

# SSE 实时日志流（事件名 log / heartbeat / open）
curl -N "http://your-logger-server:8080/v2/logger/stream?level=ERROR"
```

**7. 后端业务代码**：无需改造——slf4j Appender 已挂到日志绑定上，`log.info(...)` / `log.error(...)` 自动进采集队列；MDC 中的 `traceId` 随事件一同上报。

## 注意事项

- **角色选择**：默认 `client` 只采集不接收；生产建议业务应用用 `client`、独立部署 `server`；单机/联调用 `both`（自动回环本进程接收端，无需服务发现）。
- **寻址兜底顺序**：客户端优先走服务发现（`client.service-name` + `scatter-id`），发现不可用时用 `client.server-url`；`both` 且未配 `server-url` 时回环 `tcp://127.0.0.1:{server.port}`。
- **过载策略**：采集队列为有界队列，满时丢弃新事件并计数，不阻塞业务线程；`batch-size` / `flush-interval-ms` / `queue-capacity` 配置过小会被抬到下限（1 / 50ms / 256）。
- **存储回落**：`datasource-bean` 需容器存在 `DataSource`；`redis-bean` 需 SPI 探测到 Redis 版 KvEngine；二者不可用时均回落 `memory` 并输出 WARN。`memory` 引擎仅保留 `memory-capacity` 条，适合开发联调。
- **建表**：持久化存储会在启动时经 `db/init/V1.0__init_all_logger.sql` 幂等创建 `logger_eps`（日志事件速率时序表，`CREATE TABLE IF NOT EXISTS`），无需手工执行。
- **HTTP 推送鉴权**：`/ingest` 与请求级 trace API 必须由宿主认证系统提供当前用户身份；`server.ingest-token` 只提供可选的额外共享密钥校验。浏览器嵌入场景应复用宿主的认证与 codec 传输桥，不能把共享密钥当作用户身份。
- **SDK trace 存储**：trace 生命周期与封锁状态必须使用 JDBC 持久化，JDBC 不可用时端点返回 503；`memory` / `redis-bean` 日志存储配置不提供该状态的回退实现。
- **Web 依赖**：`/v2/logger` 检索 API 与 `/service-info` 端点仅在 Servlet Web 环境装配；非 Web 宿主只有采集 / 接收 / 存储能力。
- **随包迁移能力**：`LogConfiguration`（参数日志过滤器）与 `ServiceInfoAutoConfiguration`（服务信息端点 / 横幅）不在本模块 `AutoConfiguration.imports` 清单中，属随包迁移的历史能力，需宿主通过组件扫描或显式 `@Import` 装配后，对应配置项才会真正生效。
- **链路汇聚默认关闭**：`plugin.log.portal.enabled` 默认 `false`，关闭时不分配缓冲、不起线程、不改动任何现有 appender；开启后输出到 `plugin.log.portal.file`。
- **隐私与凭据**：本页所有口令 / 密钥均为占位符（如 `change-me`），接入时请替换为真实凭据并纳入配置中心 / 环境变量管理。

## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 4 处 ConditionalOnProperty） | 支持 | `plugin.log.enable`（`LogConfiguration`，`havingValue="true"` 无 matchIfMissing）、`plugin.log.portal.enabled`（`TracePortalConfiguration`，同款无 matchIfMissing）、`plugin.service-info.enable`（`ServiceInfoAutoConfiguration` 类级，matchIfMissing）、`plugin.service-info.auth.enable`（同类 Bean 级，无 matchIfMissing，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /service-info,/v2/logger,/stats/stream,/ingest,/trace/register,/trace/report,/trace/unblock,/sdk.js,/stream,/v2/logger/trace/diagnostics,/v2… |
| SPI 提供（索引文件 console×1) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| `plugin.log.enable` | `@ConditionalOnProperty(name="plugin.log.enable", havingValue="true")`（`LogConfiguration`，无 matchIfMissing；随包迁移能力，需扫描或显式 Import 才生效） | 关闭（缺省不装配参数日志过滤器） |
| `plugin.log.portal.enabled` | `@ConditionalOnProperty(name="plugin.log.portal.enabled", havingValue="true")`（`TracePortalConfiguration`，无 matchIfMissing） | 关闭（缺省不分配缓冲、不起汇聚线程） |
| `plugin.service-info.enable` | `@ConditionalOnProperty(name="plugin.service-info.enable", havingValue="true", matchIfMissing=true)`（`ServiceInfoAutoConfiguration` 类级 + Web 条件，随包迁移能力需扫描/Import） | 开启（配置此键缺省视为真） |
| `plugin.service-info.auth.enable` | `@ConditionalOnProperty(name="plugin.service-info.auth.enable", havingValue="true")`（服务信息鉴权 Filter Bean 级，无 matchIfMissing） | 关闭（不装服务信息鉴权过滤器） |

