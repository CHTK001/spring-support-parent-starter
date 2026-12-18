# spring-support-common-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.actuator`（ActuatorProperties，spring-support-common-starter/src/main/java/com/chua/starter/common/support/actuator/ActuatorProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `false` |
| `enableAuth` | `boolean` | `false` |
| `username` | `String` | `""` |
| `password` | `String` | `""` |
| `ipWhitelist` | `Set<String>` | `new LinkedHashSet<>()` |
| `excludePaths` | `Set<String>` | `new LinkedHashSet<>(java.util.Set.of("/actuator/health", "/actuator/health/**"))` |

```yaml
plugin.actuator:
  enable: false
  enableAuth: false
  username: ""
  password: ""
  ipWhitelist: new LinkedHashSet<>()
  excludePaths: new LinkedHashSet<>(java.util.Set.of("/actuator/health", "/actuator/health/**"))
```

## `plugin.api.cors`（ApiCorsProperties，spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/cors/ApiCorsProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `false` |
| `pattern` | `Set<String>` | `new HashSet<>()` |
| `allowedOrigins` | `Set<String>` | `new HashSet<>()` |
| `allowedMethods` | `Set<String>` | `new HashSet<>()` |
| `allowCredentials` | `boolean` | `false` |

```yaml
plugin.api.cors:
  enable: false
  pattern: new HashSet<>()
  allowedOrigins: new HashSet<>()
  allowedMethods: new HashSet<>()
  allowCredentials: false
```

## `plugin.api.security.header`（ApiSecurityHeaderFilter，spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/cors/ApiSecurityHeaderFilter.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `true` |
| `frameOptions` | `String` | `"SAMEORIGIN"` |
| `referrerPolicy` | `String` | `"strict-origin-when-cross-origin"` |
| `permissionsPolicy` | `String` | `"camera=(), microphone=(), geolocation=()"` |
| `csp` | `String` | `""` |
| `hstsEnabled` | `boolean` | `false` |
| `hstsMaxAgeSeconds` | `int` | `31536000` |

```yaml
plugin.api.security.header:
  enable: true
  frameOptions: "SAMEORIGIN"
  referrerPolicy: "strict-origin-when-cross-origin"
  permissionsPolicy: "camera=(), microphone=(), geolocation=()"
  csp: ""
  hstsEnabled: false
  hstsMaxAgeSeconds: 31536000
```

## `plugin.policy.aggregate`（AggregateProperties，spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/AggregateProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `true` |
| `parallel` | `boolean` | `false` |
| `maxElementsPerCall` | `int` | `200` |
| `targetTimeoutMillis` | `long` | `5000L` |
| `parallelThreads` | `int` | `4` |
| `partialFailureTolerant` | `boolean` | `true` |
| `defaultTargets` | `List<String>` | `new ArrayList<>()` |

```yaml
plugin.policy.aggregate:
  enable: true
  parallel: false
  maxElementsPerCall: 200
  targetTimeoutMillis: 5000L
  parallelThreads: 4
  partialFailureTolerant: true
  defaultTargets: new ArrayList<>()
```

## `plugin.policy.path-traversal`（PathTraversalProperties，spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PathTraversalProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `true` |
| `excludePaths` | `Set<String>` | `new LinkedHashSet<>()` |

```yaml
plugin.policy.path-traversal:
  enable: true
  excludePaths: new LinkedHashSet<>()
```

## `plugin.policy`（PolicyProperties，spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `true` |
| `engine` | `String` | `"file"` |
| `file` | `String` | `"~/.chua/policy/policy.csv"` |
| `watchIntervalMs` | `long` | `5000L` |
| `isolateByApp` | `boolean` | `true` |

```yaml
plugin.policy:
  enable: true
  engine: "file"
  file: "~/.chua/policy/policy.csv"
  watchIntervalMs: 5000L
  isolateByApp: true
```

## `plugin.policy.time-window`（TimeWindowProperties，spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/TimeWindowProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `false` |
| `windows` | `List<String>` | `new ArrayList<>()` |
| `toleranceSeconds` | `int` | `60` |
| `days` | `List<String>` | `new ArrayList<>()` |
| `statusCode` | `int` | `403` |
| `message` | `String` | `"当前时间不允许访问此接口"` |
| `zone` | `String` | `""` |

```yaml
plugin.policy.time-window:
  enable: false
  windows: new ArrayList<>()
  toleranceSeconds: 60
  days: new ArrayList<>()
  statusCode: 403
  message: "当前时间不允许访问此接口"
  zone: ""
```

## `plugin.security.sniff`（BotSniffProperties，spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/sniff/BotSniffProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `secretKey` | `String` | `BotSniffGuard.DEFAULT_SECRET_KEY` |
| `ticketHeader` | `String` | `BotSniffGuard.DEFAULT_TICKET_HEADER` |
| `solvedHeader` | `String` | `BotSniffGuard.DEFAULT_SOLVED_HEADER` |
| `ticketTtlSeconds` | `long` | `1800L` |
| `includePaths` | `List<String>` | `new ArrayList<>(List.of("/v2/**", "/api/**"))` |
| `excludePaths` | `List<String>` | `new ArrayList<>()` |
| `trustForwardedHeader` | `boolean` | `false` |

```yaml
plugin.security.sniff:
  enabled: true
  secretKey: BotSniffGuard.DEFAULT_SECRET_KEY
  ticketHeader: BotSniffGuard.DEFAULT_TICKET_HEADER
  solvedHeader: BotSniffGuard.DEFAULT_SOLVED_HEADER
  ticketTtlSeconds: 1800L
  includePaths: new ArrayList<>(List.of("/v2/**", "/api/**"))
  excludePaths: new ArrayList<>()
  trustForwardedHeader: false
```

## `plugin.captcha.external`（ExternalCaptchaConfiguration，spring-support-common-starter/src/main/java/com/chua/starter/common/support/configuration/ExternalCaptchaConfiguration.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | — |
| `apiToken` | `String` | — |
| `apiUrl` | `String` | `CaptchaSetting.YESCAPTCHA_API_URL` |
| `connectTimeout` | `long` | `30000` |
| `readTimeout` | `long` | `30000` |
| `provider` | `String` | `"yescaptcha"` |

```yaml
plugin.captcha.external:
  enable: <<值>>
  apiToken: <<值>>
  apiUrl: CaptchaSetting.YESCAPTCHA_API_URL
  connectTimeout: 30000
  readTimeout: 30000
  provider: "yescaptcha"
```

## `plugin.security.fingerprint`（RequestFingerprintAutoConfiguration，spring-support-common-starter/src/main/java/com/chua/starter/common/support/configuration/security/RequestFingerprintAutoConfiguration.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `fingerprintCleaner` | `ScheduledExecutorService` | — |
| `enabled` | `boolean` | `false` |
| `headerName` | `String` | `"X-Request-Fingerprint"` |
| `algorithm` | `String` | `"SHA-256"` |
| `salt` | `String` | — |
| `includeMethod` | `boolean` | `true` |
| `includePath` | `boolean` | `true` |
| `includeParams` | `boolean` | `true` |
| `includeHeaders` | `Set<String>` | `new LinkedHashSet<>()` |
| `includeBody` | `boolean` | `false` |
| `includeBodyMaxBytes` | `long` | `1024 * 1024` |
| `bodyMethods` | `Set<String>` | `new LinkedHashSet<>(Arrays.asList("POST", "PUT", "PATCH"))` |
| `validityMs` | `long` | `60_000` |
| `rejectDuplicate` | `boolean` | `false` |

```yaml
plugin.security.fingerprint:
  fingerprintCleaner: <<值>>
  enabled: false
  headerName: "X-Request-Fingerprint"
  algorithm: "SHA-256"
  salt: <<值>>
  includeMethod: true
  includePath: true
  includeParams: true
  includeHeaders: new LinkedHashSet<>()
  includeBody: false
  includeBodyMaxBytes: 1024 * 1024
  bodyMethods: new LinkedHashSet<>(Arrays.asList("POST", "PUT", "PATCH"))
```
