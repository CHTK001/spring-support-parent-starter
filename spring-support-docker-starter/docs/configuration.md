# spring-support-docker-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.docker.host-context`（DockerHostContextProperties，spring-support-docker-starter/src/main/java/com/chua/starter/docker/support/DockerHostContextProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `key` | `String` | — |
| `tokenTtlSeconds` | `long` | `300L` |

```yaml
plugin.docker.host-context:
  key: <<值>>
  tokenTtlSeconds: 300L
```
