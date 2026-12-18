# spring-support-support-starter · 依赖关系

> 由 `pom.xml` 的 `<dependencies>` 自动抽取（2026-12-18）。内部 = 同仓模块；外部基础 = 其它两仓的 starter；第三方按 groupId 归并。

```mermaid
graph LR
  CUR["spring-support-support"]
```

## 上游（本模块直接依赖）

| 坐标 | scope | optional |
| --- | --- | --- |
| `com.chua:utils-support-support-starter` | compile |  |
| `com.chua:utils-support-common-starter` | compile |  |
| `org.springframework.boot:spring-boot-autoconfigure` | compile |  |
| `org.springframework.boot:spring-boot-webmvc` | compile |  |
| `org.springframework.boot:spring-boot-configuration-processor` | provided |  |
| `org.junit.jupiter:junit-jupiter` | test |  |
| `com.chua:utils-support-asm-starter` | test |  |
| `org.springframework.boot:spring-boot` | compile |  |

## 下游（同仓反向依赖本模块）

无（同仓无模块直接依赖本模块）。

## 归类

- 同仓内部：无
- 外部基础 starter：`utils-support-support-starter`、`utils-support-common-starter`、`utils-support-asm-starter`
- 第三方：`org.springframework.boot:spring-boot-autoconfigure`、`org.springframework.boot:spring-boot-webmvc`、`org.springframework.boot:spring-boot-configuration-processor`、`org.junit.jupiter:junit-jupiter`、`org.springframework.boot:spring-boot`

> 依赖方向铁律：只能向下依赖（`spring-api-support-*` → `spring-support-*` → `utils-support-*`）；跨仓不得反向。改动依赖后请重跑生成器。
