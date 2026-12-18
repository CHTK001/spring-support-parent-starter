# spring-support-docker-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-docker"]
  UP0["spring-support-logger"] --> CUR
  UP1["spring-support-common"] --> CUR
  UP2["spring-support-swagger"] --> CUR
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.fasterxml.jackson.core:jackson-databind` | compile |  |
| `com.chua:utils-support-common-starter` | compile |  |
| `com.chua:utils-support-ssh-starter` | compile |  |
| `com.chua:spring-support-logger-starter` | compile |  |
| `com.chua:spring-support-common-starter` | compile |  |
| `org.springframework.boot:spring-boot-autoconfigure` | compile |  |
| `org.springframework:spring-webmvc` | provided |  |
| `com.chua:spring-support-swagger-starter` | provided |  |

## 下游（同仓反向依赖本模块）

无（同仓无模块直接依赖本模块）。

## 归类

- 同仓内部：`spring-support-logger-starter`、`spring-support-common-starter`、`spring-support-swagger-starter`
- 外部基础 starter：`utils-support-common-starter`、`utils-support-ssh-starter`
- 第三方：`com.fasterxml.jackson.core:jackson-databind`、`org.springframework.boot:spring-boot-autoconfigure`、`org.springframework:spring-webmvc`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
