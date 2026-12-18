# spring-support-osgi-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.osgi`（OsgiProperties，spring-support-osgi-starter/src/main/java/com/chua/starter/osgi/properties/OsgiProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `id` | `String` | `"default"` |
| `storage` | `String` | `"./osgi-cache"` |
| `startLevel` | `int` | `4` |
| `storageClean` | `String` | `"onFirstInit"` |
| `autoStartInstalledBundles` | `boolean` | `true` |
| `frameworkProperties` | `Map<String, Object>` | `new HashMap<>()` |
| `deploy` | `Deploy` | `new Deploy()` |
| `endpoint` | `Endpoint` | `new Endpoint()` |
| `bridge` | `Bridge` | `new Bridge()` |
| `source` | `Source` | `new Source()` |
| `shell` | `Shell` | `new Shell()` |
| `stats` | `Stats` | `new Stats()` |
| `recycle` | `Recycle` | `new Recycle()` |
| `spi` | `Spi` | `new Spi()` |
| `web` | `Web` | `new Web()` |
| `enabled` | `boolean` | `true` |
| `maxScanClasses` | `int` | `4000` |
| `drainTimeoutMillis` | `long` | `5000L` |
| `acceptanceEnabled` | `boolean` | `true` |
| `invalidateOnBundleLifecycle` | `boolean` | `true` |
| `proxyEnabled` | `boolean` | `true` |
| `enabled` | `boolean` | `false` |
| `manageEnabled` | `boolean` | `true` |
| `lifecycleTimeoutSeconds` | `int` | `60` |
| `maxUploadBytes` | `long` | `100L * 1024 * 1024` |
| `accessToken` | `String` | `""` |
| `allowPrivateNetwork` | `boolean` | `true` |
| `enabled` | `boolean` | `true` |
| `directory` | `String` | `"./osgi-source"` |
| `outputDirectory` | `String` | `""` |
| `pollingInterval` | `long` | `5000L` |
| `groovyEnabled` | `boolean` | `true` |
| `scriptEngine` | `String` | `"groovy"` |
| `enabled` | `boolean` | `false` |
| `directory` | `String` | `"./osgi-deploy"` |
| `pollingInterval` | `long` | `10000L` |
| `uninstallOnRemoved` | `boolean` | `true` |
| `updateOnChanged` | `boolean` | `false` |
| `enabled` | `boolean` | `false` |
| `protocol` | `String` | `"ssh"` |
| `port` | `int` | — |
| `host` | `String` | `"127.0.0.1"` |
| `username` | `String` | `""` |
| `password` | `String` | `""` |
| `hostKey` | `String` | `""` |
| `allowEmptyCredential` | `boolean` | `false` |
| `maxAuthAttempts` | `int` | `3` |
| `idleTimeoutSeconds` | `int` | `600` |
| `maxSessions` | `int` | `8` |
| `installFrameworkSshdBundles` | `boolean` | `false` |
| `enabled` | `boolean` | `true` |
| `intervalSeconds` | `long` | `60` |
| `historySize` | `int` | `240` |
| `enabled` | `boolean` | `true` |
| `dirName` | `String` | `".recycle"` |
| `enabled` | `boolean` | `true` |
| `maxScanClasses` | `int` | `2000` |

```yaml
plugin.osgi:
  enabled: true
  id: "default"
  storage: "./osgi-cache"
  startLevel: 4
  storageClean: "onFirstInit"
  autoStartInstalledBundles: true
  frameworkProperties: new HashMap<>()
  deploy: new Deploy()
  endpoint: new Endpoint()
  bridge: new Bridge()
  source: new Source()
  shell: new Shell()
```
