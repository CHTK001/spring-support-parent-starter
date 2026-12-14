模块：spring-support-oauth-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-oauth-starter｜构建：pom.xml｜最后更新：2026-12-14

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
| 配置开关（共 4 处 ConditionalOnProperty） | 支持 | plugin.oauth.ai-app-key.enabled、plugin.oauth.ak-sk.enabled、plugin.oauth.enable、plugin.oauth.temp.open（详见模块 README 开关表） |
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

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~codec 旧名切换（TokenCipher 的 `Sm4Cipher`→`Sm4SymmetricCipher`）~~（2026-12-14，证据：spring-support-oauth-starter mvn -o compile EXIT=0；SM4/ECB+Hex 线格式不变，令牌互通性不变）

## 5. 任务：进行中

- 统一策略中心 OAuth 适配（2026-12-14 开始）：`OauthPolicyModule` 已注册（动态白名单/`useDefaultWhitelist` 热更，装配期项回 `requiresRestart`）；待编译与真实链路复验（阻塞：heavy 编译槽位）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：
- 易踩坑：
- 最近一次大任务结论：
