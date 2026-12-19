# spring-support-socket-websocket-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `webSocketSessionManager` | `WebSocketSessionManager` | WebSocketAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-socket-websocket-starter/src/main/java/com/chua/starter/socket/websocket/configuration/WebSocketAutoConfiguration.java:60 |
| `webSocketTemplate` | `WebSocketTemplate` | WebSocketAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-socket-websocket-starter/src/main/java/com/chua/starter/socket/websocket/configuration/WebSocketAutoConfiguration.java:75 |
| `delegatingWebSocketHandler` | `DelegatingWebSocketHandler` | WebSocketAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-socket-websocket-starter/src/main/java/com/chua/starter/socket/websocket/configuration/WebSocketAutoConfiguration.java:92 |
| `roomService` | `RoomService` | WebSocketAutoConfiguration | `@ConditionalOnMissingBean(RoomService.class)` | spring-support-socket-websocket-starter/src/main/java/com/chua/starter/socket/websocket/configuration/WebSocketAutoConfiguration.java:110 |
| `roomWebSocketHandler` | `RoomWebSocketHandler` | WebSocketAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-socket-websocket-starter/src/main/java/com/chua/starter/socket/websocket/configuration/WebSocketAutoConfiguration.java:126 |
| `createWebSocketContainer` | `ServletServerContainerFactoryBean` | WebSocketAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-socket-websocket-starter/src/main/java/com/chua/starter/socket/websocket/configuration/WebSocketAutoConfiguration.java:142 |
| `webSocketServiceInfoContributor` | `ServiceInfoContributor` | WebSocketAutoConfiguration | — | spring-support-socket-websocket-starter/src/main/java/com/chua/starter/socket/websocket/configuration/WebSocketAutoConfiguration.java:185 |

共 **7** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
