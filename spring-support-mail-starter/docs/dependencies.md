# spring-support-mail-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-mail"]
  UP0["spring-support-common"] --> CUR
  CUR --> DOWN0["spring-support-collect"]
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:spring-support-common-starter` | compile |  |
| `org.springframework.boot:spring-boot-starter-mail` | compile |  |

## 下游（同仓反向依赖本模块）

- `spring-support-collect-starter`

## 归类

- 同仓内部：`spring-support-common-starter`
- 外部基础 starter：无
- 第三方：`org.springframework.boot:spring-boot-starter-mail`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
