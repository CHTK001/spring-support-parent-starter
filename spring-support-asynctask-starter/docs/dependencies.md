# spring-support-asynctask-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-asynctask"]
  UP0["spring-support-common"] --> CUR
  UP1["spring-support-socket"] --> CUR
  UP2["spring-support-mybatis"] --> CUR
  UP3["spring-support-swagger"] --> CUR
  CUR --> DOWN0["spring-support-job"]
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:utils-support-asynctask-starter` | compile |  |
| `com.chua:spring-support-common-starter` | compile |  |
| `org.springframework:spring-webmvc` | provided |  |
| `com.chua:spring-support-socket-starter` | compile |  |
| `com.chua:spring-support-mybatis-starter` | provided |  |
| `com.chua:spring-support-swagger-starter` | provided |  |

## 下游（同仓反向依赖本模块）

- `spring-support-job-starter`

## 归类

- 同仓内部：`spring-support-common-starter`、`spring-support-socket-starter`、`spring-support-mybatis-starter`、`spring-support-swagger-starter`
- 外部基础 starter：`utils-support-asynctask-starter`
- 第三方：`org.springframework:spring-webmvc`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
