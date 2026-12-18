# spring-support-trace-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-trace"]
  CUR --> DOWN0["spring-support-logger"]
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:utils-support-trace-starter` | compile |  |
| `com.chua:utils-support-trace-query-starter` | compile |  |
| `com.chua:utils-support-trace-mdc-starter` | compile |  |
| `org.springframework.boot:spring-boot-webmvc` | compile |  |
| `org.springframework.boot:spring-boot-autoconfigure` | compile |  |
| `com.chua:utils-support-spring-starter` | compile |  |
| `jakarta.servlet:jakarta.servlet-api` | provided |  |
| `org.slf4j:slf4j-api` | compile |  |
| `org.junit.jupiter:junit-jupiter` | test |  |
| `ch.qos.logback:logback-classic` | test |  |

## 下游（同仓反向依赖本模块）

- `spring-support-logger-starter`

## 归类

- 同仓内部：无
- 外部基础 starter：`utils-support-trace-starter`、`utils-support-trace-query-starter`、`utils-support-trace-mdc-starter`、`utils-support-spring-starter`
- 第三方：`org.springframework.boot:spring-boot-webmvc`、`org.springframework.boot:spring-boot-autoconfigure`、`jakarta.servlet:jakarta.servlet-api`、`org.slf4j:slf4j-api`、`org.junit.jupiter:junit-jupiter`、`ch.qos.logback:logback-classic`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
