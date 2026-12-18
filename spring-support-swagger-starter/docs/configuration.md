# spring-support-swagger-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.swagger.export`（SwaggerExportProperties，spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/export/SwaggerExportProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `output` | `String` | `"./swagger-export.html"` |
| `title` | `String` | `"Open API 接口文档"` |
| `version` | `String` | `"1.0.0"` |
| `downloadAfterStart` | `boolean` | `true` |
| `includeRequestSample` | `boolean` | `true` |

```yaml
plugin.swagger.export:
  enabled: true
  output: "./swagger-export.html"
  title: "Open API 接口文档"
  version: "1.0.0"
  downloadAfterStart: true
  includeRequestSample: true
```

## `plugin.swagger`（Knife4jProperties，spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/Knife4jProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `false` |
| `knife4j` | `List<Knife4j>` | — |
| `defaultHeader` | `Map<String, String>` | — |
| `username` | `String` | `""` |
| `password` | `String` | `""` |
| `log` | `boolean` | — |
| `description` | `String` | `"无"` |
| `version` | `String` | `"1.0"` |
| `group` | `String` | — |
| `groupName` | `String` | — |
| `pathsToMatch` | `String[]` | — |
| `basePackage` | `String[]` | — |
| `title` | `String` | `""` |
| `description` | `String` | `""` |
| `version` | `String` | `"v1.0.0"` |

```yaml
plugin.swagger:
  enable: false
  knife4j: <<值>>
  defaultHeader: <<值>>
  username: ""
  password: ""
  log: <<值>>
  description: "无"
  version: "1.0"
  group: <<值>>
  groupName: <<值>>
  pathsToMatch: <<值>>
  basePackage: <<值>>
```
