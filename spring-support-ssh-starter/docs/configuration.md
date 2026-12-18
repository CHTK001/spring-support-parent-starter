# spring-support-ssh-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.ssh.server`（SshServerProperties，spring-support-ssh-starter/src/main/java/com/chua/starter/ssh/properties/SshServerProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `false` |
| `enabled` | `boolean` | `false` |
| `host` | `String` | `"127.0.0.1"` |
| `port` | `int` | `2222` |
| `authentication` | `Authentication` | `new Authentication()` |
| `session` | `Session` | `new Session()` |
| `fileTransfer` | `FileTransfer` | `new FileTransfer()` |
| `security` | `Security` | `new Security()` |
| `password` | `boolean` | `true` |
| `publicKey` | `boolean` | `false` |
| `username` | `String` | `"admin"` |
| `userPassword` | `String` | `""` |
| `publicKeyFile` | `String` | — |
| `privateKeyFile` | `String` | — |
| `timeout` | `long` | `3600` |
| `maxSessions` | `int` | `10` |
| `idleTimeout` | `long` | `1800` |
| `scpEnabled` | `boolean` | `true` |
| `sftpEnabled` | `boolean` | `true` |
| `rootDirectory` | `String` | `"/tmp"` |
| `maxFileSize` | `long` | `100 * 1024 * 1024` |
| `allowedIps` | `List<String>` | `new ArrayList<>()` |
| `deniedIps` | `List<String>` | `new ArrayList<>()` |
| `maxLoginAttempts` | `int` | `3` |
| `lockoutDuration` | `long` | `300` |
| `hostKeyVerification` | `boolean` | `true` |

```yaml
plugin.ssh.server:
  enable: false
  enabled: false
  host: "127.0.0.1"
  port: 2222
  authentication: new Authentication()
  session: new Session()
  fileTransfer: new FileTransfer()
  security: new Security()
  password: true
  publicKey: false
  username: "admin"
  userPassword: ""
```
