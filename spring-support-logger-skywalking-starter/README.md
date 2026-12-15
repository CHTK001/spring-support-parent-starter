# spring-support-logger-skywalking-starter

Logger 的 SkyWalking 桥接：把 OAP 地址写入进程级 `SkywalkingSettings`，供 `OtnlEngine` 查询链路。只服务“已运行 SkyWalking Agent 的宿主进程”——本桥只读 Agent 已产生的上下文，不负责另起 Agent 数据面。

- 不安装 SkyWalking Agent：只读 Agent 已产生的上下文；链路数据由 Agent 上报 OAP。
- 只有显式配置 `url` 时桥接 Bean 才装配；未配置时沿用 utils 的 `skywalking.*` 系统属性/环境变量口径。

## 配置（`plugin.logger.skywalking.*`）

配置类 `LoggerSkywalkingProperties`：

| 配置项 | 默认值 | 说明 |
|---|---|---|
| `url` | 无 | OAP 地址，例 `http://127.0.0.1:12800`；写入前去掉尾部 `/` 与 `/graphql` |
| `username` | 无 | OAP Basic 鉴权用户 |
| `password` | 无 | OAP Basic 鉴权口令 |
| `timeout` | `5000` | 单次查询超时（毫秒）；`<=0` 时沿用 utils 默认 |

```yaml
plugin:
  logger:
    skywalking:
      url: http://127.0.0.1:12800   # 不配则本桥整体不装配
      # username / password 按 OAP 鉴权配置
      # timeout: 5000               # 可省
```

## 能力矩阵

| 功能 | 状态 | 依据 |
|---|---|---|
| 配置开关（共 1 处 ConditionalOnProperty） | 支持 | `plugin.logger.skywalking.url`（`LoggerSkywalkingAutoConfiguration` 类级，键存在才装配、无 havingValue，详见下开关表） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 `@Spi` 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 装配条件 | 不配置时 |
|---|---|---|
| `plugin.logger.skywalking.url` | `@ConditionalOnProperty(prefix="plugin.logger.skywalking", name="url")`（键存在即装配，无 havingValue；`url` 为空串也算存在） | 关闭（不装配 SkyWalking 上报桥） |
