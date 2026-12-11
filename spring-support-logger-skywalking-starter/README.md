# spring-support-logger-skywalking-starter

Logger 的 SkyWalking 桥接：把 `plugin.logger.skywalking.*` 写入进程级 OAP 设置。

- 引擎（`OtnlEngine` SPI `skywalking`）与 Agent 上下文（`TraceContextProvider` SPI `skywalking`）都在 `utils-support-skywalking-starter`；
- 本模块只做 Spring 配置绑定，声明在 utils 的 `SkywalkingAutoConfiguration` 之后，同名项以本模块为准；
- 只有显式配置 `url` 时桥接 Bean 才装配，未配置时沿用 `skywalking.*` 或环境变量。

## 配置（`plugin.logger.skywalking`）

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `url` | 空 | OAP 地址，如 `http://127.0.0.1:12800`；写入前去掉尾部 `/` 与 `/graphql` |
| `username` / `password` | 空 | OAP Basic 认证 |
| `timeout` | 5000 | 单次查询超时毫秒，`<=0` 沿用 utils 默认值 |

## 边界

- 不依赖 `spring-support-apm-starter`，不提供 `ApmProvider`；APM 页面不再由本模块供数。
- 不安装 SkyWalking Agent：只读 Agent 已产生的上下文；链路数据由 Agent 上报 OAP。
