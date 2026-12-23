# spring-support-ip-starter · 配置项

> 从 `@ConfigurationProperties` 抽取（2026-12-23）。唯一配置属性类 `IpProperties`，前缀 `plugin.ip`。

| 配置项 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `plugin.ip.enable` | `boolean` | `true` | 运行期开关（非 Bean 条件）；`false` 时服务与端点仍在容器里，直接返回「未启用」失败 |
| `plugin.ip.ip-type` | `String` | `ip2region` | 按名取 `IpPosition` SPI 实现；未命中回落 `collect()` 扫任一真实实现 |
| `plugin.ip.database-file` | `String` | 空串 | 离线库路径；空串使用本模块内置的 `classpath:ip2region.xdb`；ip2region 解析器只接受 `.xdb` 结尾的值 |
| `plugin.ip.license-key` | `String` | 空串 | GeoIP2 等需要许可证的数据库密钥 |
| `plugin.ip.cache-size` | `int` | `2048` | 进程内结果缓存上限；`<= 0` 关闭缓存，满后整表清空 |
| `plugin.ip.resolve-timeout-millis` | `long` | `3000` | 同步入口单次等待上限；下限 `200`（再短只会制造假超时） |
| `plugin.ip.threads` | `int` | `2` | 解析守护线程数（`ip-resolve-N`），不抢占宿主业务线程 |
| `plugin.ip.warm-on-startup` | `boolean` | `false` | 启动后后台预热解析器；只提交任务，不阻塞 `ApplicationReady` |

```yaml
plugin:
  ip:
    enable: true
    ip-type: ip2region
    database-file: ""
    cache-size: 2048
    resolve-timeout-millis: 3000
    threads: 2
    warm-on-startup: false
```

注册入口：`IpAutoConfiguration` 的 `@EnableConfigurationProperties(IpProperties.class)`（自动配置导入见 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`）。属性类带 `ignoreInvalidFields = true`，非法字段忽略并使用默认值。
