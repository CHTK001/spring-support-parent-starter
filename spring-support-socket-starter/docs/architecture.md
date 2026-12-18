# spring-support-socket-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 29 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 1"]
  L_Configuration["Configuration · 3"]
  L_AutoConfiguration["AutoConfiguration · 2"]
  L_Provider["Provider · 2"]
  L_Controller -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
  L_AutoConfiguration -.-> L_Provider
```

| 层 | 文件数 |
| --- | --- |
| Controller | 1 |
| Configuration | 3 |
| AutoConfiguration | 2 |
| Provider | 2 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_socket_support_ndjson["com.chua.socket.support.ndjson · 5"]
  P_com_chua_starter_socket_discovery["com.chua.starter.socket.discovery · 5"]
  P_com_chua_socket_support["com.chua.socket.support · 4"]
  P_com_chua_socket_support_annotations["com.chua.socket.support.annotations · 3"]
  P_com_chua_socket_support_bridge["com.chua.socket.support.bridge · 3"]
  P_com_chua_socket_support_session["com.chua.socket.support.session · 3"]
  P_com_chua_socket_support_auth["com.chua.socket.support.auth · 1"]
  P_com_chua_socket_support_configuration["com.chua.socket.support.configuration · 1"]
  P_com_chua_socket_support_handler["com.chua.socket.support.handler · 1"]
  P_com_chua_socket_support_properties["com.chua.socket.support.properties · 1"]
  P_com_chua_socket_support_push["com.chua.socket.support.push · 1"]
  P_com_chua_socket_support_spi["com.chua.socket.support.spi · 1"]
```

## 3. 入口与使用流程


| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| NdjsonSocketController | `/ndjson` | 4 | spring-support-socket-starter/src/main/java/com/chua/socket/support/ndjson/NdjsonSocketController.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.socket.support.configuration.SocketConfiguration`
- `com.chua.socket.support.ndjson.NdjsonSocketAutoConfiguration`
- `com.chua.starter.socket.discovery.SocketDiscoveryAutoConfiguration`

**SPI 索引**（`META-INF/extensions` / `services`）：

| 类型 | 接口 | 条目数 | 文件 |
| --- | --- | --- | --- |
| extensions | `com.chua.common.support.task.message.MessagePush` | 1 | spring-support-socket-starter/src/main/resources/META-INF/extensions/com.chua.common.support.task.message.MessagePush |
| extensions | `com.chua.socket.support.spi.SocketProvider` | 1 | spring-support-socket-starter/src/main/resources/META-INF/extensions/com.chua.socket.support.spi.SocketProvider |

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
