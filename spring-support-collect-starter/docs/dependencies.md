# spring-support-collect-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-collect"]
  UP0["spring-support-common"] --> CUR
  UP1["spring-support-datapool"] --> CUR
  UP2["spring-support-job"] --> CUR
  UP3["spring-support-mail"] --> CUR
  UP4["spring-support-swagger"] --> CUR
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:utils-support-datalake-starter` | compile |  |
| `com.chua:spring-support-common-starter` | compile |  |
| `com.chua:spring-support-datapool-starter` | compile |  |
| `com.chua:spring-support-job-starter` | compile |  |
| `com.chua:spring-support-mail-starter` | compile |  |
| `com.chua:utils-support-crawler-starter` | compile |  |
| `com.chua:utils-support-groovy-starter` | compile |  |
| `org.apache.groovy:groovy` | compile |  |
| `org.springframework.boot:spring-boot-tomcat` | provided |  |
| `org.springframework.boot:spring-boot-web-server` | provided |  |
| `org.jsoup:jsoup` | compile |  |
| `jakarta.mail:jakarta.mail-api` | compile |  |
| `com.chua:spring-support-swagger-starter` | provided |  |
| `org.apache.lucene:lucene-core` | compile |  |
| `org.apache.lucene:lucene-queryparser` | compile |  |

## 下游（同仓反向依赖本模块）

无（同仓无模块直接依赖本模块）。

## 归类

- 同仓内部：`spring-support-common-starter`、`spring-support-datapool-starter`、`spring-support-job-starter`、`spring-support-mail-starter`、`spring-support-swagger-starter`
- 外部基础 starter：`utils-support-datalake-starter`、`utils-support-crawler-starter`、`utils-support-groovy-starter`
- 第三方：`org.apache.groovy:groovy`、`org.springframework.boot:spring-boot-tomcat`、`org.springframework.boot:spring-boot-web-server`、`org.jsoup:jsoup`、`jakarta.mail:jakarta.mail-api`、`org.apache.lucene:lucene-core`、`org.apache.lucene:lucene-queryparser`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
