# spring-support-datapool-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-datapool"]
  UP0["spring-support-common"] --> CUR
  UP1["spring-support-mybatis"] --> CUR
  UP2["spring-support-swagger"] --> CUR
  CUR --> DOWN0["spring-support-collect"]
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:spring-support-common-starter` | compile |  |
| `org.springframework.boot:spring-boot-autoconfigure` | compile |  |
| `org.springframework:spring-web` | provided |  |
| `org.springframework:spring-webmvc` | provided |  |
| `com.chua:spring-support-mybatis-starter` | compile |  |
| `com.chua:utils-support-calcite-starter` | compile |  |
| `com.chua:spring-support-swagger-starter` | provided |  |
| `com.chua:utils-support-redis-starter` | compile |  |
| `com.chua:utils-support-datasource-starter` | compile |  |
| `com.chua:utils-support-word-starter` | compile |  |
| `com.chua:utils-support-ssh-starter` | compile |  |
| `com.chua:utils-support-datasync-starter` | compile |  |
| `com.chua:utils-support-debezium-starter` | compile |  |
| `org.apache.poi:poi-ooxml` | compile |  |
| `org.jsoup:jsoup` | compile |  |
| `org.mongodb:mongodb-driver-sync` | provided |  |
| `org.junit.jupiter:junit-jupiter` | test |  |
| `com.h2database:h2` | test |  |

## 下游（同仓反向依赖本模块）

- `spring-support-collect-starter`

## 归类

- 同仓内部：`spring-support-common-starter`、`spring-support-mybatis-starter`、`spring-support-swagger-starter`
- 外部基础 starter：`utils-support-calcite-starter`、`utils-support-redis-starter`、`utils-support-datasource-starter`、`utils-support-word-starter`、`utils-support-ssh-starter`、`utils-support-datasync-starter`、`utils-support-debezium-starter`
- 第三方：`org.springframework.boot:spring-boot-autoconfigure`、`org.springframework:spring-web`、`org.springframework:spring-webmvc`、`org.apache.poi:poi-ooxml`、`org.jsoup:jsoup`、`org.mongodb:mongodb-driver-sync`、`org.junit.jupiter:junit-jupiter`、`com.h2database:h2`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
