# spring-support-tencent-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@Spi` | 3 | `spring-support-tencent-starter/src/main/java/com/chua/starter/tencent/support/payment/spi/DefaultTencentWechatPayGateway.java:52`<br>`spring-support-tencent-starter/src/main/java/com/chua/starter/tencent/support/payment/spi/EpayTencentWechatPayGateway.java:10`<br>`spring-support-tencent-starter/src/main/java/com/chua/starter/tencent/support/user/WechatMiniUserInfoService.java:16` |
| `@ConfigurationProperties` | 3 | `spring-support-tencent-starter/src/main/java/com/chua/starter/tencent/support/properties/TencentMiniAppProperties.java:28`<br>`spring-support-tencent-starter/src/main/java/com/chua/starter/tencent/support/properties/TencentWechatOpenPlatformProperties.java:29`<br>`spring-support-tencent-starter/src/main/java/com/chua/starter/tencent/support/properties/TencentWechatPayProperties.java:33` |
| `@ConditionalOnProperty` | 2 | `spring-support-tencent-starter/src/main/java/com/chua/starter/tencent/support/TencentConfiguration.java:46` |
| `@ConditionalOnMissingBean` | 4 | `spring-support-tencent-starter/src/main/java/com/chua/starter/tencent/support/properties/TencentWechatOpenPlatformProperties.java:11`<br>`spring-support-tencent-starter/src/main/java/com/chua/starter/tencent/support/TencentConfiguration.java:30` |

## 使用流程（按注解）

### `@Spi` 扩展点

1. 实现接口并在类上加 `@Spi("别名")`。
2. 在 `src/main/resources/META-INF/extensions/<接口全限定名>` 登记：`别名=实现类FQN`（或裸 FQN）。
3. 消费方用 `ServiceProvider.of(接口).getExtension("别名")` 取用；有构造参数时用 `getNewExtension("别名", args...)`。
4. 未登记索引的实现不会被发现（同包实现可被同包扫描发现）。

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
