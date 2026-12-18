# spring-support-common-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-common"]
  UP0["spring-support-logger"] --> CUR
  CUR --> DOWN0["spring-support-ai-training"]
  CUR --> DOWN1["spring-support-asynctask"]
  CUR --> DOWN2["spring-support-cache"]
  CUR --> DOWN3["spring-support-captcha"]
  CUR --> DOWN4["spring-support-collect"]
  CUR --> DOWN5["spring-support-control"]
  CUR --> DOWN6["spring-support-datalake"]
  CUR --> DOWN7["spring-support-datapool"]
  CUR --> DOWN8["spring-support-datasearch"]
  CUR --> DOWN9["spring-support-datasource"]
  CUR --> DOWN10["spring-support-discovery"]
  CUR --> DOWN11["spring-support-docker"]
  CUR --> DOWN12["spring-support-email"]
  CUR --> DOWN13["spring-support-filesystem"]
  CUR --> DOWN14["spring-support-job"]
  CUR --> DOWN15["spring-support-lowcode"]
  CUR --> DOWN16["spring-support-mail"]
  CUR --> DOWN17["spring-support-mybatis"]
  CUR --> DOWN18["spring-support-oauth"]
  CUR --> DOWN19["spring-support-oauth-third"]
  CUR --> DOWN20["spring-support-pay"]
  CUR --> DOWN21["spring-support-rpc"]
  CUR --> DOWN22["spring-support-scatter"]
  CUR --> DOWN23["spring-support-socket"]
  CUR --> DOWN24["spring-support-swagger"]
  CUR --> DOWN25["spring-support-tshark"]
  CUR --> DOWN26["spring-support-tunnel"]
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `org.apache.commons:commons-lang3` | compile |  |
| `io.swagger.core.v3:swagger-annotations` | provided |  |
| `commons-codec:commons-codec` | compile |  |
| `com.chua:utils-support-common-starter` | compile |  |
| `com.chua:utils-support-datasource-starter` | compile |  |
| `com.chua:spring-support-logger-starter` | compile |  |
| `org.springframework.boot:spring-boot-starter-validation` | compile |  |
| `com.fasterxml.jackson.datatype:jackson-datatype-jsr310` | compile |  |
| `com.fasterxml.jackson.datatype:jackson-datatype-jdk8` | compile |  |
| `com.chua:utils-support-httpclient-starter` | compile |  |
| `com.chua:utils-support-jdk15on-starter` | compile |  |
| `com.google.guava:guava` | compile |  |
| `com.github.whvcse:easy-captcha` | compile |  |
| `com.chua:utils-support-captcha-starter` | compile |  |
| `com.github.ben-manes.caffeine:caffeine` | compile |  |
| `com.fasterxml.jackson.dataformat:jackson-dataformat-xml` | compile |  |
| `org.springframework.boot:spring-boot-starter-cache` | compile |  |
| `org.springframework.boot:spring-boot-starter-webflux` | provided |  |
| `org.springframework.boot:spring-boot-webmvc` | compile |  |
| `org.springframework:spring-tx` | provided |  |
| `com.squareup.okhttp3:okhttp` | provided |  |
| `com.fasterxml.jackson.core:jackson-databind` | compile |  |
| `com.ip2proxy:ip2proxy-java` | provided |  |
| `org.junit.jupiter:junit-jupiter` | test |  |

## 下游（同仓反向依赖本模块）

- `spring-support-ai-training-starter`
- `spring-support-asynctask-starter`
- `spring-support-cache-starter`
- `spring-support-captcha-starter`
- `spring-support-collect-starter`
- `spring-support-control-starter`
- `spring-support-datalake-starter`
- `spring-support-datapool-starter`
- `spring-support-datasearch-starter`
- `spring-support-datasource-starter`
- `spring-support-discovery-starter`
- `spring-support-docker-starter`
- `spring-support-email-starter`
- `spring-support-filesystem-starter`
- `spring-support-job-starter`
- `spring-support-lowcode-starter`
- `spring-support-mail-starter`
- `spring-support-mybatis-starter`
- `spring-support-oauth-starter`
- `spring-support-oauth-third-starter`
- `spring-support-pay-starter`
- `spring-support-rpc-starter`
- `spring-support-scatter-starter`
- `spring-support-socket-starter`
- `spring-support-swagger-starter`
- `spring-support-tshark-starter`
- `spring-support-tunnel-starter`

## 归类

- 同仓内部：`spring-support-logger-starter`
- 外部基础 starter：`utils-support-common-starter`、`utils-support-datasource-starter`、`utils-support-httpclient-starter`、`utils-support-jdk15on-starter`、`utils-support-captcha-starter`
- 第三方：`org.apache.commons:commons-lang3`、`io.swagger.core.v3:swagger-annotations`、`commons-codec:commons-codec`、`org.springframework.boot:spring-boot-starter-validation`、`com.fasterxml.jackson.datatype:jackson-datatype-jsr310`、`com.fasterxml.jackson.datatype:jackson-datatype-jdk8`、`com.google.guava:guava`、`com.github.whvcse:easy-captcha`、`com.github.ben-manes.caffeine:caffeine`、`com.fasterxml.jackson.dataformat:jackson-dataformat-xml`、`org.springframework.boot:spring-boot-starter-cache`、`org.springframework.boot:spring-boot-starter-webflux`、`org.springframework.boot:spring-boot-webmvc`、`org.springframework:spring-tx`、`com.squareup.okhttp3:okhttp`、`com.fasterxml.jackson.core:jackson-databind`、`com.ip2proxy:ip2proxy-java`、`org.junit.jupiter:junit-jupiter`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
