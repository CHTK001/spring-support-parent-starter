# spring-support-tshark-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.monitor.tshark`（TsharkInstallProperties，spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/config/TsharkInstallProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `bin` | `String` | `""` |
| `autoInstall` | `boolean` | `true` |
| `installDir` | `String` | `""` |
| `packageUrl` | `String` | `""` |
| `packageUrlWindows` | `String` | `""` |
| `packageUrlLinux` | `String` | `""` |
| `packagePath` | `String` | `""` |
| `packagePathWindows` | `String` | `""` |
| `packagePathLinux` | `String` | `""` |
| `timeoutSeconds` | `int` | `600` |
| `tlsKeylogFile` | `String` | `""` |
| `jsonRestore` | `boolean` | `true` |

```yaml
plugin.monitor.tshark:
  bin: ""
  autoInstall: true
  installDir: ""
  packageUrl: ""
  packageUrlWindows: ""
  packageUrlLinux: ""
  packagePath: ""
  packagePathWindows: ""
  packagePathLinux: ""
  timeoutSeconds: 600
  tlsKeylogFile: ""
  jsonRestore: true
```

## `plugin.monitor.tshark.retention`（TsharkRetentionProperties，spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/config/TsharkRetentionProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `days` | `int` | `7` |
| `sizeMb` | `int` | `512` |
| `enabled` | `boolean` | `true` |

```yaml
plugin.monitor.tshark.retention:
  days: 7
  sizeMb: 512
  enabled: true
```
