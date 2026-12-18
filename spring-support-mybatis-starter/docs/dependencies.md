# spring-support-mybatis-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-mybatis"]
  UP0["spring-support-common"] --> CUR
  UP1["spring-support-datasource"] --> CUR
  UP2["spring-support-swagger"] --> CUR
  CUR --> DOWN0["spring-support-asynctask"]
  CUR --> DOWN1["spring-support-datapool"]
  CUR --> DOWN2["spring-support-filesystem"]
  CUR --> DOWN3["spring-support-job"]
  CUR --> DOWN4["spring-support-oauth-third"]
  CUR --> DOWN5["spring-support-tshark"]
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:spring-support-common-starter` | compile |  |
| `p6spy:p6spy` | compile |  |
| `com.github.yulichang:mybatis-plus-join-boot-starter` | compile |  |
| `com.baomidou:mybatis-plus-spring-boot4-starter` | compile |  |
| `com.baomidou:mybatis-plus-jsqlparser` | compile |  |
| `com.chua:spring-support-datasource-starter` | compile |  |
| `com.chua:spring-support-swagger-starter` | provided |  |

## 下游（同仓反向依赖本模块）

- `spring-support-asynctask-starter`
- `spring-support-datapool-starter`
- `spring-support-filesystem-starter`
- `spring-support-job-starter`
- `spring-support-oauth-third-starter`
- `spring-support-tshark-starter`

## 归类

- 同仓内部：`spring-support-common-starter`、`spring-support-datasource-starter`、`spring-support-swagger-starter`
- 外部基础 starter：无
- 第三方：`p6spy:p6spy`、`com.github.yulichang:mybatis-plus-join-boot-starter`、`com.baomidou:mybatis-plus-spring-boot4-starter`、`com.baomidou:mybatis-plus-jsqlparser`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
