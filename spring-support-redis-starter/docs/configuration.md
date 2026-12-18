# spring-support-redis-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.redis.server`（RedisServerProperties，spring-support-redis-starter/src/main/java/com/chua/starter/redis/support/properties/RedisServerProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `false` |
| `openEmbedded` | `boolean` | `false` |
| `port` | `Integer` | `6379` |
| `database` | `Integer` | `0` |
| `host` | `String` | `"0.0.0.0"` |
| `maxMemory` | `String` | `"128M"` |
| `maxHeap` | `String` | `"100M"` |

```yaml
plugin.redis.server:
  enable: false
  openEmbedded: false
  port: 6379
  database: 0
  host: "0.0.0.0"
  maxMemory: "128M"
  maxHeap: "100M"
```
