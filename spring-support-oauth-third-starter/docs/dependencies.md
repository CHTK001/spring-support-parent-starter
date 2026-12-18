# spring-support-oauth-third-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-oauth-third"]
  UP0["spring-support-common"] --> CUR
  UP1["spring-support-oauth"] --> CUR
  UP2["spring-support-mybatis"] --> CUR
  UP3["spring-support-swagger"] --> CUR
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:spring-support-common-starter` | compile |  |
| `com.nimbusds:oauth2-oidc-sdk` | compile |  |
| `com.alibaba.fastjson2:fastjson2` | compile |  |
| `com.chua:spring-support-oauth-starter` | compile |  |
| `com.chua:spring-support-mybatis-starter` | compile |  |
| `com.chua:spring-support-swagger-starter` | provided |  |
| `org.springframework:spring-web` | provided |  |
| `org.springframework:spring-webmvc` | provided |  |

## 下游（同仓反向依赖本模块）

无（同仓无模块直接依赖本模块）。

## 归类

- 同仓内部：`spring-support-common-starter`、`spring-support-oauth-starter`、`spring-support-mybatis-starter`、`spring-support-swagger-starter`
- 外部基础 starter：无
- 第三方：`com.nimbusds:oauth2-oidc-sdk`、`com.alibaba.fastjson2:fastjson2`、`org.springframework:spring-web`、`org.springframework:spring-webmvc`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
