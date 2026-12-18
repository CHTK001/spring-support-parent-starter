# spring-support-mybatis-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 80 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 4"]
  L_Mapper["Mapper · 1"]
  L_Entity["Entity · 6"]
  L_Configuration["Configuration · 2"]
  L_AutoConfiguration["AutoConfiguration · 1"]
  L_Interceptor["Interceptor · 10"]
  L_Endpoint["Endpoint · 2"]
  L_Controller -.-> L_Mapper
  L_Mapper -.-> L_Entity
  L_Entity -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
  L_AutoConfiguration -.-> L_Interceptor
  L_Interceptor -.-> L_Endpoint
```

| 层 | 文件数 |
| --- | --- |
| Controller | 4 |
| Mapper | 1 |
| Entity | 6 |
| Configuration | 2 |
| AutoConfiguration | 1 |
| Interceptor | 10 |
| Endpoint | 2 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_mybatis_interceptor["com.chua.starter.mybatis.interceptor · 12"]
  P_com_chua_starter_mybatis_entity["com.chua.starter.mybatis.entity · 6"]
  P_com_chua_starter_mybatis_permission["com.chua.starter.mybatis.permission · 6"]
  P_com_chua_starter_mybatis_utils["com.chua.starter.mybatis.utils · 6"]
  P_com_chua_starter_mybatis_type["com.chua.starter.mybatis.type · 5"]
  P_com_chua_starter_mybatis_controller["com.chua.starter.mybatis.controller · 4"]
  P_com_chua_starter_mybatis["com.chua.starter.mybatis · 4"]
  P_com_chua_starter_mybatis_annotations["com.chua.starter.mybatis.annotations · 3"]
  P_com_chua_starter_mybatis_datasource["com.chua.starter.mybatis.datasource · 3"]
  P_com_chua_starter_mybatis_handler["com.chua.starter.mybatis.handler · 3"]
  P_com_chua_starter_mybatis_marker["com.chua.starter.mybatis.marker · 3"]
  P_com_chua_starter_mybatis_method["com.chua.starter.mybatis.method · 3"]
```

## 3. 入口与使用流程


**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.mybatis.MybatisPlusConfiguration`
- `com.chua.starter.mybatis.datasource.MybatisDatasourceAutoConfiguration`

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
