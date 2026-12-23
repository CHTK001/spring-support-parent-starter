# spring-support-ip-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 抽取（2026-12-23）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-ip"]
  UP0["spring-support-common"] --> CUR
  UP1["spring-support-swagger"] --> CUR
  UP2["utils-support-common"] --> CUR
  UP3["utils-support-ip2region"] --> CUR
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional | 用途 |
| --- | --- | --- | --- |
| `com.chua:spring-support-common-starter` | compile |  | `@TokenForIgnore` 平台注解契约 |
| `com.chua:utils-support-common-starter` | compile |  | `IpPosition` / `GeoCity` / `GeoSetting` / `ServiceProvider` / `ReturnResult` |
| `com.chua:utils-support-ip2region-starter` | compile |  | 默认 `ip2region` 解析器实现（`@Spi("ip2region")`，读内置 `classpath:ip2region.xdb`） |
| `org.springframework.boot:spring-boot-autoconfigure` | compile |  | `@AutoConfiguration`、`@ConditionalOn*` |
| `org.springframework.boot:spring-boot-webmvc` | compile |  | `@RestController` / `@GetMapping` / `@RequestParam` |
| `org.springframework.boot:spring-boot-configuration-processor` | provided |  | `plugin.ip.*` 配置元数据 |
| `com.chua:spring-support-swagger-starter` | provided |  | `@Tag` / `@Operation` / `@Parameter` / `@Schema` 注解契约 |
| `org.junit.jupiter:junit-jupiter` | test |  | 单元测试 |

## 下游（依赖本模块的同仓/跨仓模块）

- 同仓：无（本模块为 spring 层共享能力，由各宿主按需引入）。
- api 仓：`spring-api-support-common-system-starter`、`spring-api-support-common-ai-starter`、`spring-api-support-common-oauth-starter`（经 `spring-api-support-common-service-starter` 传递亦有）。

## 归类与边界

- **内置资源与实现**：`src/main/resources/ip2region.xdb`（11,114,380B，来自 `utils-support-resource-ip2region`）与 `utils-support-ip2region-starter` 随本模块打包，宿主不再依赖 resource 仓制品或手工放库文件。
- **备选实现**：geoip2 / qqwry 属宿主可选 `IpPosition` SPI starter，本模块不声明。
- **缓存**：不再依赖 `redis-cache-600` 等宿主缓存管理器，结果缓存为进程内有界缓存。
