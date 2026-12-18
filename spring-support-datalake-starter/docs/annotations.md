# spring-support-datalake-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@RestController` | 2 | `spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/controller/DatalakeManageController.java:58`<br>`spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/service/DlServiceController.java:58` |
| `@AutoConfiguration` | 1 | `spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/configuration/DatalakeManageAutoConfiguration.java:56` |
| `@ConditionalOnProperty` | 11 | `spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/configuration/DatalakeManageAutoConfiguration.java:44` |
| `@ConditionalOnMissingBean` | 8 | `spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/configuration/DatalakeManageAutoConfiguration.java:71` |

## 使用流程（按注解）

### `@RestController` / `@RequestMapping`

1. 控制器自动扫描需宿主组件扫描到本模块包，或经本模块 `@AutoConfiguration` 的 `@ComponentScan` 注册。
2. 路由基础路径见 `docs/architecture.md` 的控制器表；鉴权用 `@Permission` / `@TokenForIgnore` 二选一，不留裸端点。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
