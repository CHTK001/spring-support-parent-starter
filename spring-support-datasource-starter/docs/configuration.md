# spring-support-datasource-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.datasource.calcite`（CalciteDataSourceProperties，spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/properties/CalciteDataSourceProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `false` |
| `maxPoolSize` | `int` | `10` |
| `beanName` | `String` | `"calciteDataSource"` |
| `registerMode` | `String` | `"replace"` |
| `dataSources` | `List<String>` | — |
| `schemaMapping` | `Map<String, String>` | — |
| `defaultSchema` | `String` | — |

```yaml
plugin.datasource.calcite:
  enabled: false
  maxPoolSize: 10
  beanName: "calciteDataSource"
  registerMode: "replace"
  dataSources: <<值>>
  schemaMapping: <<值>>
  defaultSchema: <<值>>
```

## `plugin.datasource.partition`（DsPartitionProperties，spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/properties/DsPartitionProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `autoCreateEnabled` | `boolean` | `false` |
| `checkIntervalMinutes` | `long` | `60` |
| `tables` | `List<PartitionTableSpec>` | `new ArrayList<>()` |
| `sourceTable` | `String` | — |
| `prefix` | `String` | — |
| `granularity` | `String` | `"MONTH"` |

```yaml
plugin.datasource.partition:
  autoCreateEnabled: false
  checkIntervalMinutes: 60
  tables: new ArrayList<>()
  sourceTable: <<值>>
  prefix: <<值>>
  granularity: "MONTH"
```

## `plugin.h2`（H2DataSourceProperties，spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/properties/H2DataSourceProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `false` |
| `url` | `String` | `"jdbc:h2:mem:springh2db` |
| `username` | `String` | `"sa"` |
| `password` | `String` | `""` |
| `scriptPath` | `String` | `""` |
| `cleanupAfterShutdown` | `boolean` | `false` |
| `cleanupAfterTest` | `boolean` | `false` |

```yaml
plugin.h2:
  enable: false
  url: "jdbc:h2:mem:springh2db
  username: "sa"
  password: ""
  scriptPath: ""
  cleanupAfterShutdown: false
  cleanupAfterTest: false
```

## `plugin.sqlite`（SqliteDataSourceProperties，spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/properties/SqliteDataSourceProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `false` |
| `path` | `String` | `"./data/app.sqlite"` |
| `initSql` | `String` | `""` |
| `maxPoolSize` | `int` | `5` |

```yaml
plugin.sqlite:
  enable: false
  path: "./data/app.sqlite"
  initSql: ""
  maxPoolSize: 5
```
