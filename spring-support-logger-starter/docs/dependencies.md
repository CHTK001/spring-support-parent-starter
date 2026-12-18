# spring-support-logger-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-logger"]
  UP0["spring-support-trace"] --> CUR
  CUR --> DOWN0["spring-support-cdp"]
  CUR --> DOWN1["spring-support-common"]
  CUR --> DOWN2["spring-support-configcenter"]
  CUR --> DOWN3["spring-support-datasource"]
  CUR --> DOWN4["spring-support-docker"]
  CUR --> DOWN5["spring-support-logger-arthas"]
  CUR --> DOWN6["spring-support-osgi"]
  CUR --> DOWN7["spring-support-ssh"]
  CUR --> DOWN8["spring-support-sync"]
  CUR --> DOWN9["spring-support-tshark"]
  CUR --> DOWN10["spring-support-ueba"]
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:utils-support-datasource-starter` | compile |  |
| `com.chua:utils-support-spring-starter` | compile |  |
| `com.chua:utils-support-trace-starter` | compile |  |
| `com.chua:spring-support-trace-starter` | compile |  |
| `com.chua:utils-support-trace-mdc-starter` | compile |  |
| `org.springframework.boot:spring-boot-configuration-processor` | provided |  |
| `jakarta.annotation:jakarta.annotation-api` | compile |  |
| `org.springframework.boot:spring-boot-webmvc` | compile |  |
| `org.springframework:spring-websocket` | compile |  |
| `com.fasterxml.jackson.core:jackson-databind` | compile |  |
| `ch.qos.logback:logback-classic` | provided |  |
| `org.apache.logging.log4j:log4j-core` | provided |  |
| `io.micrometer:context-propagation` | compile |  |
| `org.apache.httpcomponents.core5:httpcore5` | compile |  |
| `org.springframework.boot:spring-boot-autoconfigure` | compile |  |
| `org.junit.jupiter:junit-jupiter` | test |  |
| `com.h2database:h2` | test |  |

## 下游（同仓反向依赖本模块）

- `spring-support-cdp-starter`
- `spring-support-common-starter`
- `spring-support-configcenter-starter`
- `spring-support-datasource-starter`
- `spring-support-docker-starter`
- `spring-support-logger-arthas-starter`
- `spring-support-osgi-starter`
- `spring-support-ssh-starter`
- `spring-support-sync-starter`
- `spring-support-tshark-starter`
- `spring-support-ueba-starter`

## 归类

- 同仓内部：`spring-support-trace-starter`
- 外部基础 starter：`utils-support-datasource-starter`、`utils-support-spring-starter`、`utils-support-trace-starter`、`utils-support-trace-mdc-starter`
- 第三方：`org.springframework.boot:spring-boot-configuration-processor`、`jakarta.annotation:jakarta.annotation-api`、`org.springframework.boot:spring-boot-webmvc`、`org.springframework:spring-websocket`、`com.fasterxml.jackson.core:jackson-databind`、`ch.qos.logback:logback-classic`、`org.apache.logging.log4j:log4j-core`、`io.micrometer:context-propagation`、`org.apache.httpcomponents.core5:httpcore5`、`org.springframework.boot:spring-boot-autoconfigure`、`org.junit.jupiter:junit-jupiter`、`com.h2database:h2`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
