# spring-support-swagger-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-swagger"]
  UP0["spring-support-common"] --> CUR
  CUR --> DOWN0["spring-support-ai-training"]
  CUR --> DOWN1["spring-support-asynctask"]
  CUR --> DOWN2["spring-support-captcha"]
  CUR --> DOWN3["spring-support-cdp"]
  CUR --> DOWN4["spring-support-collect"]
  CUR --> DOWN5["spring-support-datapool"]
  CUR --> DOWN6["spring-support-datasearch"]
  CUR --> DOWN7["spring-support-docker"]
  CUR --> DOWN8["spring-support-filesystem"]
  CUR --> DOWN9["spring-support-job"]
  CUR --> DOWN10["spring-support-lowcode"]
  CUR --> DOWN11["spring-support-mybatis"]
  CUR --> DOWN12["spring-support-oauth"]
  CUR --> DOWN13["spring-support-oauth-third"]
  CUR --> DOWN14["spring-support-tshark"]
  CUR --> DOWN15["spring-support-tunnel"]
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:spring-support-common-starter` | provided |  |
| `com.github.xiaoymin:knife4j-openapi3-jakarta-spring-boot-starter` | compile |  |
| `io.swagger.core.v3:swagger-models-jakarta` | compile |  |
| `org.springdoc:springdoc-openapi-starter-common` | compile |  |
| `io.swagger.core.v3:swagger-annotations` | compile |  |
| `io.swagger:swagger-annotations` | compile |  |
| `org.springframework.boot:spring-boot-actuator` | compile |  |
| `org.springframework.boot:spring-boot-actuator-autoconfigure` | compile |  |
| `org.springframework.boot:spring-boot-webmvc` | compile |  |

## 下游（同仓反向依赖本模块）

- `spring-support-ai-training-starter`
- `spring-support-asynctask-starter`
- `spring-support-captcha-starter`
- `spring-support-cdp-starter`
- `spring-support-collect-starter`
- `spring-support-datapool-starter`
- `spring-support-datasearch-starter`
- `spring-support-docker-starter`
- `spring-support-filesystem-starter`
- `spring-support-job-starter`
- `spring-support-lowcode-starter`
- `spring-support-mybatis-starter`
- `spring-support-oauth-starter`
- `spring-support-oauth-third-starter`
- `spring-support-tshark-starter`
- `spring-support-tunnel-starter`

## 归类

- 同仓内部：`spring-support-common-starter`
- 外部基础 starter：无
- 第三方：`com.github.xiaoymin:knife4j-openapi3-jakarta-spring-boot-starter`、`io.swagger.core.v3:swagger-models-jakarta`、`org.springdoc:springdoc-openapi-starter-common`、`io.swagger.core.v3:swagger-annotations`、`io.swagger:swagger-annotations`、`org.springframework.boot:spring-boot-actuator`、`org.springframework.boot:spring-boot-actuator-autoconfigure`、`org.springframework.boot:spring-boot-webmvc`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
