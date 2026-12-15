# spring-support-delta-lake-starter

Delta Lake 表格式读写与历史查询（`/v2/delta-history`）。

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-delta-lake-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```
## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 1 处 ConditionalOnProperty） | 支持 | `datalake.enabled`（`DeltaLakeHistoryAutoConfiguration` 三 Bean 级，`havingValue="true"` 无 matchIfMissing，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /v2/delta-history |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| `datalake.enabled` | `@ConditionalOnProperty(name="datalake.enabled", havingValue="true")`（无前缀、无 matchIfMissing） | 关闭（不装配 Delta 历史端点与服务） |

## HTTP 端点

| 控制器 | 路径 |
| --- | --- |
| DeltaHistoryController | /v2/delta-history |

## SPI

| SPI 接口 | 别名 | 实现类 | 状态 |
| --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | 未实测 |

模块级上下文见 [docs/MODULE.md](docs/MODULE.md)。

