# spring-support-tunnel-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-tunnel"]
  UP0["spring-support-common"] --> CUR
  UP1["spring-support-swagger"] --> CUR
  CUR --> DOWN0["spring-support-tunnel-cloudflared"]
  CUR --> DOWN1["spring-support-tunnel-ngrok"]
  CUR --> DOWN2["spring-support-tunnel-tailscale"]
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:spring-support-common-starter` | compile |  |
| `org.springframework:spring-webmvc` | provided |  |
| `org.springframework.boot:spring-boot-configuration-processor` | provided |  |
| `com.chua:spring-support-swagger-starter` | provided |  |

## 下游（同仓反向依赖本模块）

- `spring-support-tunnel-cloudflared-starter`
- `spring-support-tunnel-ngrok-starter`
- `spring-support-tunnel-tailscale-starter`

## 归类

- 同仓内部：`spring-support-common-starter`、`spring-support-swagger-starter`
- 外部基础 starter：无
- 第三方：`org.springframework:spring-webmvc`、`org.springframework.boot:spring-boot-configuration-processor`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
