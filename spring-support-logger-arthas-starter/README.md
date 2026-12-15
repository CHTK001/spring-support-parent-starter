# spring-support-logger-arthas-starter

Logger 的 Arthas 4 桥接：只服务宿主本进程，把 Arthas 的诊断数据接进 Logger 的链路与日志两条路。

- 数据面：`ArthasOtnlEngine`（SPI 名 `arthas`）读 telnet 受限诊断出 `OtnlTrace/OtnlSpan`，`/v2/logger/trace/providers` 会列出 `arthas`，`/spans?provider=arthas&traceId=…` 按诊断链路查；
- 集成日志面：每次诊断落成 `LoggerEvent`（`logger=arthas.diagnostic` 结论行 + `logger=arthas.trace` 采样节点行），带本次诊断 `traceId` 与发起线程的 `parentTraceId`（MDC），经 `LoggerEventBus` 进既有存储与 SSE，不另建表；
- 本进程 attach：`attach-on-startup=true` 时用 `ArthasAgent.attach()` 挂当前 JVM，失败只降级（telnet 数据面不可用），不拖垮宿主。

## 配置（`plugin.logger.arthas`）

配置类 `LoggerArthasProperties`，装配门控为类级 `@ConditionalOnProperty(prefix="plugin.logger.arthas", name="enabled", havingValue="true", matchIfMissing=true)`：

| 键 | 默认 | 说明 |
|---|---|---|
| `enabled` | `true` | 关闭后本模块零装配 |
| `attach-on-startup` | `false` | 是否在应用就绪后 attach 本进程（已用 `-javaagent`/arthas-boot 挂载时不要打开） |
| `host` / `telnet-port` | `127.0.0.1` / `3658` | telnet 目标与端口 |
| `service-name` | 空 | 链路与日志的 app/服务名；空则回落 `spring.application.name` |
| `timeout-ms` | `20000` | 单次 telnet 读预算（毫秒） |
| `max-samples` / `timeout-seconds` | `3` / `10` | 单次诊断采样次数（1~5）与期限（1~15 秒） |
| `max-output-chars` | `49152` | 单次输出字符上限 |
| `max-traces` | `200` | 链路环形缓冲上限（条） |
| `denied-class-prefixes` | `java.` 等 | 拒绝诊断的 JDK 类前缀 |

```yaml
plugin:
  logger:
    arthas:
      enabled: true            # 可省（缺省 true）
      attach-on-startup: false # 可省；已用 javaagent 挂载时保持 false
```

## 受限诊断口径（与 server 侧同口径）

- 只接受精确类+方法 + 1~5 次采样 + 1~15 秒 + 有效端口；不接受通配符、表达式或原始命令；
- telnet 只拼一条 `trace -n N <class> <method>`，输出按字符上限截断并带完成/中断标记；
- 无结构化采样行时只保留原始输出，不伪造 Span、不伪造耗时。

## 边界

- 不依赖 `spring-support-apm-starter`，也不提供 `ApmProvider`；APM 页面与本模块无关；
- 远程项目 attach/SSH 执行、项目台账与 `app.pid` 核对仍归 API 层 `spring-api-support-common-server-starter` 的 `ArthasMethodDiagnosticProvider`，本桥只做本进程数据面，不重复实现远程业务（规则 R1/R2）；
- Logger 既有 `GET/POST /v2/logger/trace/diagnostics` 只消费 `MethodDiagnosticProvider` SPI，本模块不新增任意命令端点，需要远程诊断时仍走 server 模块。

## 能力矩阵

见 `docs/MODULE.md` §2。

## 配置开关

| 开关 | 装配条件 | 不配置时 |
|---|---|---|
| `plugin.logger.arthas.enabled` | `@ConditionalOnProperty(prefix="plugin.logger.arthas", name="enabled", havingValue="true", matchIfMissing=true)`（`LoggerArthasAutoConfiguration` 类级） | 开启（不配置即装配） |
