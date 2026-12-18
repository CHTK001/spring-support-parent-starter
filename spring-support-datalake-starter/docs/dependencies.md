# spring-support-datalake-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-datalake"]
  UP0["spring-support-common"] --> CUR
  UP1["spring-support-socket"] --> CUR
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:utils-support-datalake-starter` | compile |  |
| `com.chua:utils-support-datalake-sink-starter` | compile |  |
| `com.chua:utils-support-datalake-subscribe-starter` | compile |  |
| `com.chua:utils-support-travel-starter` | compile |  |
| `org.springframework.boot:spring-boot-autoconfigure` | compile |  |
| `com.chua:spring-support-common-starter` | compile |  |
| `com.chua:spring-support-socket-starter` | compile |  |
| `org.springframework.boot:spring-boot-webmvc` | compile |  |
| `org.springframework:spring-web` | compile |  |
| `org.junit.jupiter:junit-jupiter` | test |  |
| `org.springframework.boot:spring-boot-configuration-processor` | provided |  |

## 下游（同仓反向依赖本模块）

无（同仓无模块直接依赖本模块）。

## 归类

- 同仓内部：`spring-support-common-starter`、`spring-support-socket-starter`
- 外部基础 starter：`utils-support-datalake-starter`、`utils-support-datalake-sink-starter`、`utils-support-datalake-subscribe-starter`、`utils-support-travel-starter`
- 第三方：`org.springframework.boot:spring-boot-autoconfigure`、`org.springframework.boot:spring-boot-webmvc`、`org.springframework:spring-web`、`org.junit.jupiter:junit-jupiter`、`org.springframework.boot:spring-boot-configuration-processor`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
