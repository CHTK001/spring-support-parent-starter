# spring-support-logger-opentelemetry-starter

Logger 的 OpenTelemetry 桥接：把宿主进程的 Span 经 OTLP/HTTP 外发或留在本地内存，并按配置为 HTTP 请求生成 server Span。

- 未配置 `endpoint` 时数据只在进程内存，重启即丢；跨进程追踪需配 OTLP 接收端。
- 装配分两层：核心自动配置（SDK/客户端）与 Web 自动配置（HTTP 埋点），后者额外受 `instrument-http` 门控。

## 配置（`plugin.logger.opentelemetry.*`）

配置类 `LoggerOpenTelemetryProperties`：

| 配置项 | 默认值 | 说明 |
|---|---|---|
| `enabled` | `true` | 总开关；`false` 时本模块零装配 |
| `service-name` | `unknown-service` | 写入 SDK 资源的服务名 |
| `sampler` | `always_on` | 采样策略：`always_on` / `always_off` / `parent_based` / `trace_id_ratio` |
| `ratio` | `1.0` | 采样概率，仅 `trace_id_ratio` 有效 |
| `endpoint` | 无 | OTLP/HTTP 基础地址或完整 traces 地址；留空表示不外发、只留进程内存 |
| `public-key` / `secret-key` | 无 | Basic 认证用户/口令（外发时使用） |
| `compression` | 空 | 压缩方式：`gzip` 或空 |
| `timeout-ms` | `OtlpSetting.DEFAULT_TIMEOUT` | 单次导出超时（毫秒） |
| `connector` | `http` | 传输连接器 SPI 名：`http` / `skywalking-11.0` / `skywalking-10` |
| `instrument-http` | `true` | 是否为 HTTP 请求生成 server Span；关闭后只有业务代码手动建的 Span |
| `ignore-paths` | `[/actuator]` | 不埋点的路径前缀 |

```yaml
plugin:
  logger:
    opentelemetry:
      enabled: true            # 可省（缺省 true）
      service-name: my-service # 可省
      endpoint: http://localhost:4318  # 可省；留空只留进程内存
      instrument-http: true    # 可省
```

> 外发只支持 `http/json`：`connector=skywalking-11.0` 用 ID 改写兼容旧 OAP，`skywalking-10` 走 Zipkin v2 协议（填 `/api/v2/spans` 路径的接收端）；gRPC/protobuf 显式拒绝，不静默降级。

## 能力矩阵

| 功能 | 状态 | 依据 |
|---|---|---|
| 配置开关（共 2 处 ConditionalOnProperty） | 支持 | `plugin.logger.opentelemetry.enabled`（核心类级，matchIfMissing）、`plugin.logger.opentelemetry.instrument-http`（Web 类级额外门控，同款 matchIfMissing，详见下开关表） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 `@Spi` 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 装配条件 | 不配置时 |
|---|---|---|
| `plugin.logger.opentelemetry.enabled` | `@ConditionalOnProperty(prefix="plugin.logger.opentelemetry", name="enabled", havingValue="true", matchIfMissing=true)`（`LoggerOpenTelemetryAutoConfiguration` 类级） | 开启（不配置即装配） |
| `plugin.logger.opentelemetry.instrument-http` | `@ConditionalOnProperty(prefix="plugin.logger.opentelemetry", name="instrument-http", havingValue="true", matchIfMissing=true)`（`LoggerOpenTelemetryWebAutoConfiguration` 类级，另需 Servlet Web；与上一键同真才装 HTTP 埋点） | 开启（不配置即视为真） |
