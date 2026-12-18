# spring-support-oauth-third-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@ConfigurationProperties` | 2 | `spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/properties/SsoProperties.java:20`<br>`spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/properties/WechatMiniProperties.java:7` |
| `@RestController` | 2 | `spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/controller/ThirdLoginController.java:44`<br>`spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/controller/WechatMiniQrLoginController.java:20` |
| `@Configuration` | 1 | `spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/configuration/SsoAutoConfiguration.java:19` |
| `@Component` | 2 | `spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/support/SsoTicketStore.java:14`<br>`spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/support/ThirdPartyPendingBindStore.java:26` |
| `@Service` | 6 | `spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/service/impl/SysUserThirdPartyServiceImpl.java:22`<br>`spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/service/impl/SysWechatUserServiceImpl.java:13`<br>`spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/service/MiniAppIdentityService.java:21` |
| `@Mapper` | 2 | `spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/mapper/SysUserThirdPartyMapper.java:13`<br>`spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/mapper/SysWechatUserMapper.java:15` |
| `@MapperScan` | 1 | `spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/configuration/SsoAutoConfiguration.java:29` |
| `@ComponentScan` | 1 | `spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/configuration/SsoAutoConfiguration.java:20` |
| `@Permission` | 2 | `spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/controller/ThirdLoginController.java:206` |
| `@TokenForIgnore` | 9 | `spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/controller/ThirdLoginController.java:67`<br>`spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/controller/WechatMiniQrLoginController.java:26` |
| `@Transactional` | 7 | `spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/service/impl/SysUserThirdPartyServiceImpl.java:76`<br>`spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/service/MiniAppIdentityService.java:39`<br>`spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/service/ThirdPartyBindingService.java:20` |

## 使用流程（按注解）

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

### `@RestController` / `@RequestMapping`

1. 控制器自动扫描需宿主组件扫描到本模块包，或经本模块 `@AutoConfiguration` 的 `@ComponentScan` 注册。
2. 路由基础路径见 `docs/architecture.md` 的控制器表；鉴权用 `@Permission` / `@TokenForIgnore` 二选一，不留裸端点。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
