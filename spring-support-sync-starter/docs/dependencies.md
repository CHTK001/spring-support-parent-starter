# spring-support-sync-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-sync"]
  UP0["spring-support-logger"] --> CUR
  CUR --> DOWN0["spring-support-socket-io"]
  CUR --> DOWN1["spring-support-socket-rsocket"]
  CUR --> DOWN2["spring-support-socket-websocket"]
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `org.springframework.boot:spring-boot-configuration-processor` | provided |  |
| `com.chua:spring-support-logger-starter` | compile |  |
| `com.chua:utils-support-datasync-starter` | compile |  |

## 下游（同仓反向依赖本模块）

- `spring-support-socket-io-starter`
- `spring-support-socket-rsocket-starter`
- `spring-support-socket-websocket-starter`

## 归类

- 同仓内部：`spring-support-logger-starter`
- 外部基础 starter：`utils-support-datasync-starter`
- 第三方：`org.springframework.boot:spring-boot-configuration-processor`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
