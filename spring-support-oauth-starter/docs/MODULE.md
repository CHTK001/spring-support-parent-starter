模块：spring-support-oauth-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-oauth-starter｜构建：pom.xml｜最后更新：2026-12-15

## 1. 模块说明

- 一句话定位：单点登录客户端：令牌校验、白名单、权限判定、登录页、会话控制；AK/SK 与 AppKey 凭据校验。
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 单点登录客户端（令牌校验/白名单/权限/登录页） | 支持 | `plugin.oauth.enable` 默认开；`plugin.oauth.address` 支持 `discovery://` |
| AK/SK 与 AppKey 凭据校验 | 支持 | `plugin.oauth.ak-sk.enabled`、`plugin.oauth.ai-app-key.enabled` |
| 临时令牌 | 支持（默认关） | `plugin.oauth.temp.open=false` |
| 统一策略中心（oauth 适配） | 支持 | `OauthPolicyModule`（`AuthClientConfiguration` 注册）：`dynamicWhitelist`/`useDefaultWhitelist` 热更，装配期项（enable/protocol/address/encryption）回 `requiresRestart` |
| 配置开关（共 4 处 ConditionalOnProperty） | 支持 | `plugin.oauth.enable`（类级，matchIfMissing）、`plugin.oauth.ak-sk.enabled`（类级，无 matchIfMissing）、`plugin.oauth.ai-app-key.enabled`（Bean 级，无 matchIfMissing）、`plugin.oauth.temp.open`（Bean 级，`matchIfMissing=false`，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /oauth/whitelist,${plugin.oauth.login-page:/login},/v1/users,${plugin.oauth.login-form-action:/login/form} |
| SPI 提供（Spi 注解） | 支持 | 注解名：default、static、web |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| （注解） | default | 见源码 Spi 注解 default | spring-support-oauth-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | static | 见源码 Spi 注解 static | spring-support-oauth-starter | 支持 | 代码扫描 Spi 注解 |
| （注解） | web | 见源码 Spi 注解 web | spring-support-oauth-starter | 支持 | 代码扫描 Spi 注解 |

## 4. 任务：已完成

- ~~默认开改造：`plugin.oauth.ak-sk.enabled` 改为缺省开启（matchIfMissing=true + 属性默认 true）；无凭据时 `available()=false` 拦截器透传，配齐 ak/sk 才签名~~（2026-12-16，证据：`AkSkClientAutoConfiguration`/`AkSkClientProperties` 同步；`mvn -o -q -pl spring-support-oauth-starter compile` EXIT=0；README 4 处口径同步；编码 BOM=0/FFFD=0）

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~codec 旧名切换（TokenCipher 的 `Sm4Cipher`→`Sm4SymmetricCipher`）~~（2026-12-14，证据：spring-support-oauth-starter mvn -o compile EXIT=0；SM4/ECB+Hex 线格式不变，令牌互通性不变）
- ~~统一策略中心 OAuth 适配~~（2026-12-15，证据：`OauthPolicyModule` 已注册（动态白名单/`useDefaultWhitelist` 热更，装配期项回 `requiresRestart`）；与 common 策略中心集成由宿主装配（`/v2/policy-center/modules` 可见））
- ~~在线会话登录类型续刷~~（2026-12-15，证据：`StaticSessionRegistry.record` 已有会话分支补「非空即更新 `loginType`」；`mvn -o compile` EXIT=0、`git diff --check` 0；随宿主整包部署后复验在线多类型分组，单类/浏览器复验待 194 恢复可达）

- ~~`@Permission(scope)` 拦截器判定与 USER 身份域写入~~（2026-12-17，证据：`PermissionInterceptor` 在「无用户上下文」分支之前判身份域——TEAM 凭据直接放行且不参与本地角色/权限判定，USER 要求下 team 凭据 403、无任何身份 401；`AuthSessionUtils.currentUserInfo()` 在会话/令牌解析成功后写 `PrincipalContext(USER)`（仅请求上下文内写，异步线程不污染）；`mvn -o -q compile -pl spring-support-oauth-starter` EXIT=0；194 注入 oauth jar（176→176 条目、SHA_BAD=0、备份 `.bak-scope-20261217-101402`））

## 5. 任务：进行中

- 逐文件效率复核（2026-12-22）：操作日志固定格式器缓存须继续按调用时 FORMAT Locale 与系统时区格式化；本轮只复核相关路径，待定向编译与编码检查，不代表模块全量审阅完成。

- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`AuthClientConfiguration`（含 `OauthPolicyModule` Bean）、`OauthPolicyModule`（策略中心适配）
- 当前有效口径：动态白名单与内置白名单开关走策略中心热更（`dynamicWhitelist`/`useDefaultWhitelist`）；`enable`/`protocol`/`address`/`encryption`/`enableEncryption` 是装配期项，保存只落存储并回 `requiresRestart=true`，不伪装生效。
- 易踩坑：策略中心未装配时本模块按 YAML（`plugin.oauth.*`）运行，不依赖策略中心 Bean 存在。
- 最近一次大任务结论：2026-12-15 统一策略中心 OAuth 适配已注册，与 common 策略中心经 `PolicyModule` 台账对接；见 §4。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
