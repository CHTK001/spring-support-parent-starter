模块：spring-support-oauth-third-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-oauth-third-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：第三方登录（SSO）：授权码获取、回调编排、绑定/解绑、待绑定身份、一次性换票与令牌签发。
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 第三方登录/绑定/解绑/回调编排（SSO） | 支持 | GitHub/Gitee/Google/OIDC/微信回调全链路；无独立总开关，随 system 装配 |
| 一次性换票（redirectParam） | 支持 | 回调后前端调换票端点取 `accessToken`，凭证一次性 |
| 待绑定身份（bindToken） | 支持 | 未绑定身份落绑定页，账密核验后完成绑定 |
| 配置开关 | — | 无独立总开关，随宿主装配生效（细节见模块 README） |
| HTTP 端点 | 支持 | /v2/user,/v2/user/third/wechat_mini,/v2/third/login/gitee,/v2/third/login/github,/v2/third/login/google,/v2/third/login/oidc,/v2/third/login… |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-oauth-third-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~codec 旧名切换（ThirdPartyCallbackSupport 的 `AesCipher`→`AesSymmetricCipher`）~~（2026-12-14，证据：spring-support-oauth-third-starter mvn -o compile EXIT=0；换票凭证 CAS 核销→解密顺序与线格式不变）

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：
- 易踩坑：
- 最近一次大任务结论：
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
