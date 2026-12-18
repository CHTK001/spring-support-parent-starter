# spring-support-osgi-bundle-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.bundle`（BundleProperties，spring-support-osgi-bundle-starter/src/main/java/com/chua/starter/bundle/properties/BundleProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `installAtStartup` | `List<String>` | `new ArrayList<>()` |
| `uninstallAtStartup` | `List<String>` | `new ArrayList<>()` |
| `autoUpgrade` | `boolean` | `true` |
| `repositoryUrl` | `String` | `"https://repo1.maven.org/maven2"` |

```yaml
plugin.bundle:
  enabled: true
  installAtStartup: new ArrayList<>()
  uninstallAtStartup: new ArrayList<>()
  autoUpgrade: true
  repositoryUrl: "https://repo1.maven.org/maven2"
```
