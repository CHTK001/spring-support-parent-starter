模块：spring-support-common-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-common-starter｜构建：pom.xml｜最后更新：2026-12-15

## 1. 模块说明

- 一句话定位：Spring 通用底座装配（异步、消息转换、通用 Bean 与平台契约）。
- 依赖方向：上游（本模块依赖）utils / spring-support-logger-starter；下游（依赖本模块）几乎全部 spring starter 与宿主。
- 边界：归属本模块的是通用装配与契约 Bean；不归属具体业务规则、表结构与端点业务（见规则.md R1/R2）。
- 装配入口：`AsyncThreadPoolConfiguration`、`CommonConfiguration`、`MessageConverterWebMvcConfigurer`。
- 协作契约（与相邻模块）：异步执行器统一挂 `MdcTaskDecorator`；默认 RestTemplate/HttpClient 统一挂 trace 拦截器，业务模块直接注入即可。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 跨域 CORS | 支持 | `ApiCorsConfiguration` + `DynamicCorsConfigurationSource`（动态数据源，策略保存即热更新）+ `plugin.api.cors.*`（`enable` 默认 true；`allowed-origins` 默认空=不放行任何跨域来源；`allowed-methods` 默认空=全部方法） |
| 统一策略中心 | 支持 | `PolicyCenter` + `PolicyStore`（默认 FileEngine 文件模式）+ `PolicyController`（`/v2/policy-center/**`）；`plugin.policy.enable` 默认 true；装配期项如实回 `requiresRestart` |
| 路径穿透拦截 | 支持 | `PathTraversalFilter`，`plugin.policy.path-traversal.enable` 默认 true（`..`/`%2e`/反斜杠/双斜杠 → 400） |
| 请求解密 | 支持（默认关） | `plugin.api.decode.enable=false`；`codec-type=aes/keylog`、`codec-request-key`、`keylog-key-file`；策略中心 `CodecRequestOpen/CodecType` 保存即热更新（写回 `config` 分组运行时对象） |
| 响应加密 | 支持（默认关） | `plugin.api.encode.enable=false`、`response-enable`、`white-list` 不加密路径白名单；策略中心 `CodecResponseOpen` 保存即热更新 |
| 防重放（nonce 一次性） | 支持 | `NonceUtils`：`x-nonce` 仅可使用一次 + 时间戳窗口 + MD5 签名，已用 nonce 缓存拒绝重放 |
| 机器人嗅探挑战 | 支持 | `BotSniffFilter`，`plugin.security.sniff.enabled` 默认 true；utils `BotSniffGuard` 同一判定引擎 |
| 安全响应头 / 请求指纹 | 支持 | `plugin.api.security.header.enable`、`plugin.security.fingerprint.*` |
| 黑白名单（内部接口/灰度） | 支持 | `plugin.api.internal.global-allowed-ips/global-allowed-services`、`plugin.api.gray.*-white-list` |
| 幂等（once 语义） | 支持 | `IdempotentTemplate`：acquire / release / complete 内存幂等键 |
| 统一响应 / 版本路由 / 平台标识 / 弃用告警 | 支持 | `plugin.api.uniform`、`version.enable`、`platform.enable`、`deprecated.enable` |
| 灰度发布 / 功能开关目录 / 权限拦截 / Mock | 支持 | `plugin.api.gray.enable`、`feature.enable`（默认关）、`permission.enable`、`mock.enable`（默认关） |
| 验证码 / Actuator 认证 / SPI 短名映射 | 支持 | `plugin.captcha.enable`、`plugin.actuator.enable-auth`、`plugin.api.spi.enable` |
| 配置开关（共 17 处 ConditionalOnProperty） | 支持 | enable、plugin.actuator.enable-auth、plugin.actuator.enable、plugin.api.cors.enable、plugin.api.decode.enable、plugin.api.enc…（详见模块 README 开关表） |
| HTTP 端点 | 支持 | /api/admin,${plugin.api.feature.path:/api/features},${plugin.captcha.context-path:/v1/},/v1/option |
| SPI 提供（索引文件 dispatcher×1、ast×1、spi×1、invoker×2、formatter×2、media×1) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| dispatcher | event-bean | EventBeanDispatcherProvider | spring-support-common-starter | 支持 | 索引文件 META-INF/extensions/com.chua.common.support.concurrent.dispatcher |
| ast | spring | SpelExpressionParser | spring-support-common-starter | 支持 | 索引文件 META-INF/extensions/com.chua.common.support.lang.ast |
| spi | webclient | WebClientHttpClientExecutor | spring-support-common-starter | 支持 | 索引文件 META-INF/extensions/com.chua.common.support.network.client.spi |
| invoker | - | HttpClientInvoker | spring-support-common-starter | 支持 | 索引文件 META-INF/extensions/com.chua.common.support.network.invoker |
| invoker | - | SoapInvoker | spring-support-common-starter | 支持 | 索引文件 META-INF/extensions/com.chua.common.support.network.invoker |
| formatter | - | DateFormatter | spring-support-common-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.common.support.media.formatter |
| formatter | - | NoneFormatter | spring-support-common-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.common.support.media.formatter |
| media | - | XmlMediaTypeHandler | spring-support-common-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.common.support.media |
| PolicyModule（消费） | cors/codec/nonce/path | CorsPolicyModule/CodecPolicyModule/NoncePolicyModule/PathPolicyModule | spring-support-common-starter | 支持 | `PolicyAutoConfiguration` 收集容器内 {@code PolicyModule} Bean 注册进 `PolicyCenter` 台账，启动逐个应用 |
| PolicyModule（消费·外部） | system/oauth/ai-moderation | SystemPolicyModule/OauthPolicyModule/AiModerationPolicyModule | common-system/oauth/common-ai | 支持 | 各模块以适配器 Bean 注册，不复制业务；装配期项回 `requiresRestart=true` |

## 4. 任务：已完成

- ~~统一策略中心落地（common 契约+文件存储+动态 CORS+路径穿透+Codec/Nonce 热更新；system/oauth/ai 适配注册）~~（2026-12-15，证据：`PolicyCenterPortalTest` 10/10、`mvn -o -q compile -pl spring-support-common-starter` EXIT=0；路径穿透双斜杠误判已修，194 单类热补后 8082 200）
- ~~默认 RestTemplate/HttpClient 统一挂 trace 拦截器并发版 194~~（2026-12-14，证据：mvn compile SUCCESS；194 8082 providers/stats/traces 200；本地探针 12/12）
- ~~重新发版升级到 194 并重跑真实链路~~（2026-12-14，证据：精确停 PID 27268 后替换 logger/common 双端 SHA256 一致；utils-common 热补后 8082 providers 200；本地探针 12/12；备份 D:\ops\logger-trace-redeploy-20261214-095943）

## 5. 任务：进行中

- 配合 Logger 六页生产级验收单实例复跑（开始 2026-12-14；阻塞：8082 恢复窗口与 8848 preview 单实例稳定性）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`AsyncThreadPoolConfiguration`（双执行器 + TaskDecorator）、`CommonConfiguration`（默认 RestTemplate 与 CloseableHttpClient）。
- 当前有效口径：trace 透传只认 `traceId + parentTraceId` 成对；HTTP 头为 `x-trace-id` / `x-parent-trace-id`。
- 易踩坑：`addExecInterceptorFirst` 只收执行链处理器，`HttpRequestInterceptor` 必须走 `addRequestInterceptorFirst`；194 上若只换 common/logger 而不补 utils-common 的 `ReflectUtils.forNameWithoutInit`，8082 会启动失败。
- 最近一次大任务结论：2026-12-14 已把 common/logger 两个 jar 发到 194 exploded lib，并热补 utils-common 的 `ReflectUtils`，8082 已恢复。
- 策略中心口径（2026-12-15 实测）：`PolicyCenter` 是唯一门户，只管台账/存取/应用回执；CORS 走 `DynamicCorsConfigurationSource` 实时组装（方法空=全部、来源空=不放行、`/ws/**` 全放行）；Codec/Nonce 写回 `GlobalSettingFactory` 的 `config` 分组运行时对象复用既有 upgrade 链；路径穿透是新过滤器（`plugin.policy.path-traversal.*`），完整 URL 必须先剥协议头再判双斜杠；存储默认 FileEngine 文件模式（`~/.chua/policy/policy.csv`），未引 datasource 时回落内存。system 限流/名单、oauth 配置、AI 审查业务不在本模块复制，各以 `PolicyModule` 适配器注册，装配期项如实回 `requiresRestart`。证据：`PolicyCenterPortalTest` 10/10、`mvn -o -q compile` EXIT=0；194 单类热补后 8082 200。
