# spring-support-osgi-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 23 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 1"]
  L_Configuration["Configuration · 4"]
  L_AutoConfiguration["AutoConfiguration · 3"]
  L_Application["Application · 1"]
  L_Controller -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
  L_AutoConfiguration -.-> L_Application
```

| 层 | 文件数 |
| --- | --- |
| Controller | 1 |
| Configuration | 4 |
| AutoConfiguration | 3 |
| Application | 1 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_osgi_support["com.chua.starter.osgi.support · 11"]
  P_com_chua_starter_osgi_web["com.chua.starter.osgi.web · 6"]
  P_com_chua_starter_osgi_configuration["com.chua.starter.osgi.configuration · 3"]
  P_com_chua_starter_osgi_controller["com.chua.starter.osgi.controller · 1"]
  P_com_chua_starter_osgi_properties["com.chua.starter.osgi.properties · 1"]
  P_com_chua_starter_osgi_shell["com.chua.starter.osgi.shell · 1"]
```

## 3. 入口与使用流程


| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| OsgiWebAutoConfiguration | `/` | 0 | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/configuration/OsgiWebAutoConfiguration.java |
| OsgiMonitorController | `/osgi` | 25 | spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/controller/OsgiMonitorController.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.osgi.configuration.OsgiAutoConfiguration`
- `com.chua.starter.osgi.configuration.OsgiServicePublisherAutoConfiguration`
- `com.chua.starter.osgi.configuration.OsgiWebAutoConfiguration`
- `com.chua.starter.osgi.support.realtime.OsgiRealtimeConfiguration`

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
