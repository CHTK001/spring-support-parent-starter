# spring-support-docker-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 36 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 3"]
  L_Service["Service · 3"]
  L_ServiceImpl["ServiceImpl · 1"]
  L_Configuration["Configuration · 3"]
  L_AutoConfiguration["AutoConfiguration · 1"]
  L_Interceptor["Interceptor · 1"]
  L_Provider["Provider · 3"]
  L_Client["Client · 1"]
  L_Controller -.-> L_Service
  L_Service -.-> L_ServiceImpl
  L_ServiceImpl -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
  L_AutoConfiguration -.-> L_Interceptor
  L_Interceptor -.-> L_Provider
  L_Provider -.-> L_Client
```

| 层 | 文件数 |
| --- | --- |
| Controller | 3 |
| Service | 3 |
| ServiceImpl | 1 |
| Configuration | 3 |
| AutoConfiguration | 1 |
| Interceptor | 1 |
| Provider | 3 |
| Client | 1 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_docker_support["com.chua.starter.docker.support · 9"]
  P_com_chua_starter_docker["com.chua.starter.docker · 5"]
  P_com_chua_starter_docker_local["com.chua.starter.docker.local · 5"]
  P_com_chua_starter_docker_spi["com.chua.starter.docker.spi · 5"]
  P_com_chua_starter_docker_context["com.chua.starter.docker.context · 3"]
  P_com_chua_starter_docker_model["com.chua.starter.docker.model · 3"]
  P_com_chua_starter_docker_service["com.chua.starter.docker.service · 3"]
  P_com_chua_starter_docker_controller["com.chua.starter.docker.controller · 2"]
  P_com_chua_starter_docker_config["com.chua.starter.docker.config · 1"]
```

## 3. 入口与使用流程


| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| RegistryController | `/ms/server/docker` | 7 | spring-support-docker-starter/src/main/java/com/chua/starter/docker/controller/RegistryController.java |
| TemplateController | `/ms/server/docker/templates` | 3 | spring-support-docker-starter/src/main/java/com/chua/starter/docker/controller/TemplateController.java |
| DockerController | `/ms/server/docker/{hostId}` | 23 | spring-support-docker-starter/src/main/java/com/chua/starter/docker/DockerController.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.docker.config.DockerAutoConfiguration`
- `com.chua.starter.docker.support.DockerHostContextConfiguration`

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
