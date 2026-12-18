# spring-support-datasource-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-datasource"]
  UP0["spring-support-common"] --> CUR
  UP1["spring-support-logger"] --> CUR
  CUR --> DOWN0["spring-support-mybatis"]
  CUR --> DOWN1["spring-support-tshark"]
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `p6spy:p6spy` | compile |  |
| `org.apache.calcite:calcite-core` | compile |  |
| `org.apache.commons:commons-pool2` | compile |  |
| `com.chua:spring-support-common-starter` | compile |  |
| `com.chua:spring-support-logger-starter` | compile |  |
| `com.chua:utils-support-flyway-starter` | compile |  |
| `org.springframework.boot:spring-boot-starter-jdbc` | compile |  |
| `org.springframework.boot:spring-boot-webmvc` | compile |  |
| `org.aspectj:aspectjweaver` | compile |  |
| `com.alibaba:druid-spring-boot-4-starter` | provided |  |
| `org.apache.commons:commons-dbcp2` | provided |  |
| `org.apache.tomcat:tomcat-jdbc` | provided |  |
| `com.mchange:c3p0` | provided |  |
| `org.springframework.boot:spring-boot-starter-actuator` | provided |  |
| `com.chua:utils-support-datasource-starter` | compile |  |
| `com.chua:utils-support-h2-starter` | provided |  |
| `com.chua:utils-support-sqlite-starter` | provided |  |
| `com.chua:utils-support-spring-starter` | compile |  |

## 下游（同仓反向依赖本模块）

- `spring-support-mybatis-starter`
- `spring-support-tshark-starter`

## 归类

- 同仓内部：`spring-support-common-starter`、`spring-support-logger-starter`
- 外部基础 starter：`utils-support-flyway-starter`、`utils-support-datasource-starter`、`utils-support-h2-starter`、`utils-support-sqlite-starter`、`utils-support-spring-starter`
- 第三方：`p6spy:p6spy`、`org.apache.calcite:calcite-core`、`org.apache.commons:commons-pool2`、`org.springframework.boot:spring-boot-starter-jdbc`、`org.springframework.boot:spring-boot-webmvc`、`org.aspectj:aspectjweaver`、`com.alibaba:druid-spring-boot-4-starter`、`org.apache.commons:commons-dbcp2`、`org.apache.tomcat:tomcat-jdbc`、`com.mchange:c3p0`、`org.springframework.boot:spring-boot-starter-actuator`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
