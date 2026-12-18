# spring-support-socket-sse-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@Spi` | 2 | `spring-support-socket-sse-starter/src/main/java/com/chua/starter/sse/support/server/SseStandaloneProvider.java:36`<br>`spring-support-socket-sse-starter/src/main/java/com/chua/starter/sse/support/socket/SseSocketProvider.java:23` |
| `@RestController` | 1 | `spring-support-socket-sse-starter/src/main/java/com/chua/starter/sse/support/socket/SseSocketController.java:23` |
| `@Configuration` | 1 | `spring-support-socket-sse-starter/src/main/java/com/chua/starter/sse/support/SseServiceInfoConfiguration.java:15` |
| `@AutoConfiguration` | 1 | `spring-support-socket-sse-starter/src/main/java/com/chua/starter/sse/support/socket/SseSocketAutoConfiguration.java:33` |
| `@ConditionalOnProperty` | 1 | `spring-support-socket-sse-starter/src/main/java/com/chua/starter/sse/support/socket/SseSocketAutoConfiguration.java:45` |

## 使用流程（按注解）

### `@Spi` 扩展点

1. 实现接口并在类上加 `@Spi("别名")`。
2. 在 `src/main/resources/META-INF/extensions/<接口全限定名>` 登记：`别名=实现类FQN`（或裸 FQN）。
3. 消费方用 `ServiceProvider.of(接口).getExtension("别名")` 取用；有构造参数时用 `getNewExtension("别名", args...)`。
4. 未登记索引的实现不会被发现（同包实现可被同包扫描发现）。

### `@RestController` / `@RequestMapping`

1. 控制器自动扫描需宿主组件扫描到本模块包，或经本模块 `@AutoConfiguration` 的 `@ComponentScan` 注册。
2. 路由基础路径见 `docs/architecture.md` 的控制器表；鉴权用 `@Permission` / `@TokenForIgnore` 二选一，不留裸端点。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
