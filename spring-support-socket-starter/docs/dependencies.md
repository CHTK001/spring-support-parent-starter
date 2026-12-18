# spring-support-socket-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-socket"]
  UP0["spring-support-common"] --> CUR
  UP1["spring-support-discovery"] --> CUR
  CUR --> DOWN0["spring-support-asynctask"]
  CUR --> DOWN1["spring-support-datalake"]
  CUR --> DOWN2["spring-support-dispatcher"]
  CUR --> DOWN3["spring-support-socket-io"]
  CUR --> DOWN4["spring-support-socket-rsocket"]
  CUR --> DOWN5["spring-support-socket-sse"]
  CUR --> DOWN6["spring-support-tshark"]
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:spring-support-common-starter` | compile |  |
| `com.chua:spring-support-discovery-starter` | compile |  |
| `org.springframework.boot:spring-boot-configuration-processor` | provided |  |

## 下游（同仓反向依赖本模块）

- `spring-support-asynctask-starter`
- `spring-support-datalake-starter`
- `spring-support-dispatcher-starter`
- `spring-support-socket-io-starter`
- `spring-support-socket-rsocket-starter`
- `spring-support-socket-sse-starter`
- `spring-support-tshark-starter`

## 归类

- 同仓内部：`spring-support-common-starter`、`spring-support-discovery-starter`
- 外部基础 starter：无
- 第三方：`org.springframework.boot:spring-boot-configuration-processor`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
