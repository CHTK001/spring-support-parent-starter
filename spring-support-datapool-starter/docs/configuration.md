# spring-support-datapool-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.monitor.database-backup`（DatabaseBackupProperties，spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/backup/DatabaseBackupProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `backupDir` | `String` | — |
| `retentionDays` | `int` | `30` |
| `maxBackupCount` | `int` | `0` |
| `consistentSnapshot` | `boolean` | `true` |
| `writeManifest` | `boolean` | `true` |
| `toolDirs` | `Map<String, String>` | `new LinkedHashMap<>()` |

```yaml
plugin.monitor.database-backup:
  enabled: true
  backupDir: <<值>>
  retentionDays: 30
  maxBackupCount: 0
  consistentSnapshot: true
  writeManifest: true
  toolDirs: new LinkedHashMap<>()
```

## `plugin.datapool`（DatapoolProperties，spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/config/DatapoolProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `connectionTtlMinutes` | `long` | `10L` |
| `connectionSweepIntervalMs` | `long` | `60_000L` |
| `probeTimeoutMs` | `int` | `5000` |
| `connectTimeoutSeconds` | `int` | `30` |
| `queryTimeoutSeconds` | `int` | `60` |
| `driverJarDir` | `String` | `"data" + java.io.File.separator + "jdbc-driver"` |
| `driverJarMaxBytes` | `long` | `64L * 1024 * 1024` |
| `fileDbUploadDir` | `String` | `"data" + java.io.File.separator + "file-db"` |
| `fileDbMaxBytes` | `long` | `64L * 1024 * 1024` |
| `fileJdbcAllowedDirs` | `List<String>` | `new ArrayList<>()` |
| `secretKey` | `String` | `""` |
| `segmentKey` | `String` | `""` |
| `segmentAutoIncrementColumn` | `String` | `""` |
| `segmentRowConnector` | `String` | `""` |

```yaml
plugin.datapool:
  enabled: true
  connectionTtlMinutes: 10L
  connectionSweepIntervalMs: 60_000L
  probeTimeoutMs: 5000
  connectTimeoutSeconds: 30
  queryTimeoutSeconds: 60
  driverJarDir: "data" + java.io.File.separator + "jdbc-driver"
  driverJarMaxBytes: 64L * 1024 * 1024
  fileDbUploadDir: "data" + java.io.File.separator + "file-db"
  fileDbMaxBytes: 64L * 1024 * 1024
  fileJdbcAllowedDirs: new ArrayList<>()
  secretKey: ""
```
