# spring-support-logger-arthas-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-logger-arthas"]
  UP0["spring-support-logger"] --> CUR
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:spring-support-logger-starter` | compile |  |
| `com.chua:utils-support-common-starter` | compile |  |
| `com.chua:utils-support-trace-starter` | compile |  |
| `com.chua:utils-support-trace-arthas-starter` | compile |  |
| `com.taobao.arthas:arthas-agent-attach` | compile |  |
| `org.springframework.boot:spring-boot-autoconfigure` | compile |  |
| `org.junit.jupiter:junit-jupiter` | test |  |
| `ch.qos.logback:logback-classic` | test |  |

## 下游（同仓反向依赖本模块）

无（同仓无模块直接依赖本模块）。

## 归类

- 同仓内部：`spring-support-logger-starter`
- 外部基础 starter：`utils-support-common-starter`、`utils-support-trace-starter`、`utils-support-trace-arthas-starter`
- 第三方：`com.taobao.arthas:arthas-agent-attach`、`org.springframework.boot:spring-boot-autoconfigure`、`org.junit.jupiter:junit-jupiter`、`ch.qos.logback:logback-classic`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
