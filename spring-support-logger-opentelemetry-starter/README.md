# spring-support-logger-opentelemetry-starter

Logger 的 OpenTelemetry/OTLP 桥接。只把它加进宿主，日志就能与 OTLP 链路对齐：

- 创建并登记 `OpenTelemetryClient`（`OtnlEngine` SPI 通过进程级持有者取用）；
- 为 HTTP 请求生成 server Span（`method path`，含 `http.request.method` / `url.path` / `http.response.status_code`）；
- 日志侧无需改动：logback 的 TurboFilter 在事件生成前把活动上下文写入 MDC，桥接 Appender 取 `otelTraceId` / `otelSpanId`。

## 配置（`plugin.logger.opentelemetry`）

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `enabled` | `true` | 关闭后本模块零装配 |
| `service-name` | `unknown-service` | 写入 SDK 资源 |
| `sampler` / `ratio` | `always_on` / `1.0` | 采样策略与比例 |
| `endpoint` | 空 | 空=Span 只留进程内存供本地查询；配置后按 OTLP/HTTP JSON 批量外发 |
| `public-key` / `secret-key` | 空 | OTLP Basic 认证 |
| `compression` | 空 | `gzip` 或空 |
| `timeout-ms` | SDK 默认 | 单次导出超时 |
| `connector` | `http` | `http` / `skywalking-11.0` / `skywalking-10` |
| `instrument-http` | `true` | 是否生成请求级 Span |
| `ignore-paths` | `["/actuator"]` | 不埋点的路径前缀 |

## 边界

- 不依赖 `spring-support-apm-starter`，也不提供 `ApmProvider`；APM 页面与本模块无关。
- 只做装配与埋点，Span 的存储/导出/查询仍由 `utils-support-opentelemetry-starter` 提供。
- 未配置 `endpoint` 时数据只在进程内存，重启即丢；跨进程追踪需配 OTLP 接收端。

## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 2 处 ConditionalOnProperty） | 支持 | `plugin.logger.opentelemetry.enabled`（`LoggerOpenTelemetryAutoConfiguration` 类级，`havingValue="true"` + `matchIfMissing=true`）、`plugin.logger.opentelemetry.instrument-http`（Web 自动配置额外门控，同款 matchIfMissing，详见模块 README 开关表） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| `plugin.logger.opentelemetry.enabled` | `@ConditionalOnProperty(prefix="plugin.logger.opentelemetry", name="enabled", havingValue="true", matchIfMissing=true)`（核心自动配置类级） | 开启（不配置即装配） |
| `plugin.logger.opentelemetry.instrument-http` | `@ConditionalOnProperty(prefix="plugin.logger.opentelemetry", name="instrument-http", havingValue="true", matchIfMissing=true)`（Web 自动配置额外门控，两者同真才装 HTTP 埋点） | 开启（不配置即视为开启） |

