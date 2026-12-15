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
| 接口聚合（批量入参转发） | 支持 | `@ApiAggregate` + `ApiAggregateAdvisor` + `AggregateExecutor`；`plugin.policy.aggregate.*`（enable 默认 true、上限 200、并行、容错、超时 5s）；策略中心 `aggregate` 模块 |
| 灰度发布 / 功能开关目录 / 权限拦截 / Mock | 支持 | `plugin.api.gray.enable`、`feature.enable`（默认关）、`permission.enable`、`mock.enable`（默认关）；灰度行为单测 `ApiGrayPortalTest` 10/10（评估器 + 拦截器命中头/强制拒绝） |
| 验证码 / Actuator 认证 / SPI 短名映射 | 支持 | `plugin.captcha.enable`、`plugin.actuator.enable-auth`、`plugin.api.spi.enable` |
| 配置开关（共 17 处 ConditionalOnProperty，按键分组列全） | 支持 | `plugin.optional.enable`、`plugin.captcha.enable`（Provider 无 matchIfMissing / 配置级 matchIfMissing 双门控）、`plugin.captcha.external.enable/provider/api-token`、`plugin.async.enable`、`plugin.security.sniff.enabled`、`plugin.api.permission.enable`、`plugin.api.security.header.enable`、`plugin.api.cors.enable`、`plugin.api.feature.enable`、`plugin.api.encode.enable`、`plugin.api.decode.enable`、`plugin.api.version.enable`、`plugin.api.uniform`、`plugin.policy.enable`、`plugin.actuator.enable`、`plugin.actuator.enable-auth`、`plugin.codec.manage.enable`（详见模块 README 开关表） |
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
| PolicyModule（消费） | cors/codec/nonce/path/gray/aggregate | CorsPolicyModule/CodecPolicyModule/NoncePolicyModule/PathPolicyModule/GrayPolicyModule/AggregatePolicyModule | spring-support-common-starter | 支持 | `PolicyAutoConfiguration` 收集容器内 {@code PolicyModule} Bean 注册进 `PolicyCenter` 台账，启动逐个应用 |
| PolicyModule（消费·外部） | system/oauth/ai-moderation | SystemPolicyModule/OauthPolicyModule/AiModerationPolicyModule | common-system/oauth/common-ai | 支持 | 各模块以适配器 Bean 注册，不复制业务；装配期项回 `requiresRestart=true` |
| PolicyModule（本模块） | aggregate | AggregatePolicyModule | spring-support-common-starter | 支持 | `plugin.policy.aggregate.*` 可调项热更（上限/并行/容错/超时/targets），`enable`/`parallelThreads` 回 `requiresRestart` |

## 4. 任务：已完成

- ~~通用热更新 SPI 收敛（`HotUpdateFlow` 门面 + `HotUpdateState/HotUpdateConfigAsset` 瘦身载体 + `HotUpdateLoaderInitializer/HotUpdateConfigParser/HotUpdateRefresher` 三 SPI；setting 走 `SettingHotUpdateRefresher` 只经 `GlobalSettingFactory.set`、不再直调 `Upgrade`；`PolicyChangeEvent` 全量事件推送 + `PolicyTraceContext` 请求头优先串联）~~（2026-12-15，证据：四类门户测试 39/39 `EXIT=0`（`temp/hotupdate-test2.log`，聚合 9 + 灰度 10 + 策略中心 16 + 热更新 4，`@Test` 计数一致）；SPI 索引 `HotUpdateRefresher/HotUpdateConfigParser` 已登记）
- ~~策略审计端点回显 traceId（本地真链路发现的缺陷）~~（2026-12-15，证据：最小宿主实测 `SAVE_TRACE_OK=true AUDIT_HAS_RECORD=true`（`temp/policy-enh-accept/probe-server7.log`）；新增门户测试 `auditEndpointViewIncludesTraceId` 锁控制器视图（`PolicyCenterPortalTest` 17/17 `EXIT=0`，`temp/policy-audit-test.log`））
- ~~策略中心 UI/功能增强（保存前校验 `PolicyModule.validate` + `/validate`、整模块逐键回执、变更审计流水 `/audit`、灰度策略模块 `gray`、文件外部变更感知 `reloadIfChanged` + `plugin.policy.watch-interval-ms` 轮询、聚合失败明细 `AggregateResult`；前端孤儿行徽标/审计区/逐键失败提示）~~（2026-12-15，证据：三类门户测试 35/35 `EXIT=0`（`temp/policy-enh-test5.log`，聚合 9 + 灰度 10 + 策略中心 16，`@Test` 计数一致）；编译 `EXIT=0`；前端定向 vue-tsc 本轮两文件零错误（宿主全量 62 个既有基线错误在 ReTabs/JobView 等无关文件））
- ~~接口聚合注解与参数上限、聚合执行门面（`@ApiAggregate` + `AggregateProperties` + `AggregateExecutor`/`ApiAggregateAdvisor`，批量入参转发；`plugin.policy.aggregate.*`）~~（2026-12-15，证据：`ApiAggregatePortalTest` 8/8、聚合+灰度+策略中心三类 30/30 `EXIT=0`（`temp/aggregate-test4.log`）；编译 `EXIT=0`）
- ~~灰度评估器与策略注册集成测试（`ApiGrayPortalTest` 评估器+拦截器路径 10/10；`PolicyCenterPortalTest` 新增 registerAll/启动加载 2 例达 12/12；`ApiAggregatePortalTest.policyAutoConfigurationCollectsExternalModules` 真实 Spring 上下文收集验）~~（2026-12-15，证据：三类合计 30/30，`@Test` 计数 8+10+12 与 surefire 一致）
- ~~统一策略中心落地（common 契约+文件存储+动态 CORS+路径穿透+Codec/Nonce 热更新；system/oauth/ai 适配注册）~~（2026-12-15，证据：`PolicyCenterPortalTest` 10/10、`mvn -o -q compile -pl spring-support-common-starter` EXIT=0；路径穿透双斜杠误判已修，194 单类热补后 8082 200）
- ~~P3C 逐文件深度审查修复 AggregateExecutor 经典池工厂~~（2026-12-15，证据：`Executors.newFixedThreadPool(threads, factory)` 改显式 `ThreadPoolExecutor(threads, threads, 0L, LinkedBlockingQueue, 同一 factory)`，api-aggregate 守护线程名不变；`mvn -o -q compile -DskipTests` EXIT=0）
- ~~默认 RestTemplate/HttpClient 统一挂 trace 拦截器并发版 194~~（2026-12-14，证据：mvn compile SUCCESS；194 8082 providers/stats/traces 200；本地探针 12/12）
- ~~重新发版升级到 194 并重跑真实链路~~（2026-12-14，证据：精确停 PID 27268 后替换 logger/common 双端 SHA256 一致；utils-common 热补后 8082 providers 200；本地探针 12/12；备份 D:\ops\logger-trace-redeploy-20261214-095943）

## 5. 任务：进行中

- 策略中心页签浏览器验收（2026-12-15；**本地真链路已闭环**：最小宿主 `temp/policy-enh-accept/probe-host` 起 18966 实测 modules 含 codec/path/aggregate/gray、`/validate` 拒 rot13 收 aes、`/save` 非法值 `applied=false`+traceId、合法值 `applied=true` 且 `/audit` 落一条同 traceId（`SAVE_TRACE_OK=true AUDIT_HAS_RECORD=true`，证据 `temp/policy-enh-accept/probe-server7.log`）；页面结构 9/10 在 8096 已验（`results.json`）；剩余：194 的 8082/18170 新后端部署后于真实宿主复验同一组断言）
- 配合 Logger 六页生产级验收单实例复跑（开始 2026-12-14；阻塞：8082 恢复窗口与 8848 preview 单实例稳定性）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- **脱离 194 的端点级真链路探针配方（2026-12-15 实测定版）**：本模块无 `@SpringBootApplication`，要验 `/v2/policy-center/**` 的真 HTTP 行为时，在 `temp/` 下建最小宿主（不进仓库）：
  1. `@SpringBootApplication(excludeName = "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration")`——**用 `excludeName` 字符串**，Boot 4 里 `DataSourceAutoConfiguration` 已不在 `autoconfigure.jdbc` 包，直接 import 编译失败；
  2. `@EnableConfigurationProperties({ApiCorsProperties.class, ApiProperties.class}) + @Import(PolicyAutoConfiguration.class)`——两个属性 Bean 不预置则 `corsPolicyModule`/`grayPolicyModule` 注入失败；
  3. **classpath 必须显式补 4 个 Tomcat 件**：`spring-boot-tomcat-4.1.2.jar`（`TomcatServletWebServerFactory` 与 `TomcatServletWebServerAutoConfiguration` 在这里，**不在 `spring-boot-starter-tomcat`**）、`spring-boot-starter-tomcat`、`tomcat-embed-core`、`tomcat-embed-websocket`、`tomcat-embed-el`；只补 `tomcat-embed-core` 会报 `no ServletWebServerFactory bean`；
  4. **`@Permission` 会拦写端点**：裸宿主未装鉴权时 `validate/save/delete` 全 403「权限不足，需要：admin/super_admin」。探针里补一个返回 `ADMIN/SUPER_ADMIN` 的 `AuthService` 替身 Bean 即可（替身只放探针目录，不进产品源码）；
  5. javac/`-cp` 长 classpath 用 `@argfile`（用 Node 生成，不经 PowerShell 引号，避免 `-cp` 被拆）；服务用 `java -cp ... Application --server.port=<临时高位>`，验完立刻 SIGTERM/SIGKILL。
  实测结果：modules 含 codec/path/aggregate/gray、validate 拒 `rot13` 收 `aes`、save 非法 `applied=false`、合法 `applied=true` 且 `/audit` 落同 traceId 一条。探针留档 `temp/policy-enh-accept/{probe-host,build-probe.mjs,run-probe-server.mjs}`。
- 关键类/入口：`AsyncThreadPoolConfiguration`（双执行器 + TaskDecorator）、`CommonConfiguration`（默认 RestTemplate 与 CloseableHttpClient）。
- 当前有效口径：trace 透传只认 `traceId + parentTraceId` 成对；HTTP 头为 `x-trace-id` / `x-parent-trace-id`。
- 易踩坑：`addExecInterceptorFirst` 只收执行链处理器，`HttpRequestInterceptor` 必须走 `addRequestInterceptorFirst`；194 上若只换 common/logger 而不补 utils-common 的 `ReflectUtils.forNameWithoutInit`，8082 会启动失败。
- 最近一次大任务结论：2026-12-14 已把 common/logger 两个 jar 发到 194 exploded lib，并热补 utils-common 的 `ReflectUtils`，8082 已恢复。
- 策略中心口径（2026-12-15 实测）：`PolicyCenter` 是唯一门户，只管台账/存取/应用回执；CORS 走 `DynamicCorsConfigurationSource` 实时组装（方法空=全部、来源空=不放行、`/ws/**` 全放行）；Codec/Nonce 写回 `GlobalSettingFactory` 的 `config` 分组运行时对象复用既有 upgrade 链；路径穿透是新过滤器（`plugin.policy.path-traversal.*`），完整 URL 必须先剥协议头再判双斜杠；存储默认 FileEngine 文件模式（`~/.chua/policy/policy.csv`），未引 datasource 时回落内存。system 限流/名单、oauth 配置、AI 审查业务不在本模块复制，各以 `PolicyModule` 适配器注册，装配期项如实回 `requiresRestart`。证据：`PolicyCenterPortalTest` 12/12、`mvn -o -q compile` EXIT=0；194 单类热补后 8082 200。
- 接口聚合口径（2026-12-15）：`@ApiAggregate` 只标在恰好一个集合入参的方法上；`ApiAggregateAdvisor`（静态匹配 + 单 advice，与 `@Watch` 同构）命中后由 `AggregateExecutor` 转发——逐 target 调同名单元素方法（经 `ReflectUtils.invokeProxy` 解包异常，不走吞异常返 null 的 `invoke`，否则单个失败静默变空结果）、拍平、按 target 声明序整批去重保序合并（`key` 属性优先）。超限整次拒绝、部分失败按容错位跳过或整批抛，并行池为本模块自带守护池。全局 `plugin.policy.aggregate.enable=false` 时注解不生效。证据：`ApiAggregatePortalTest` 9/9、`ApiGrayPortalTest` 10/10、`PolicyCenterPortalTest` 16/16（聚合+灰度+策略中心+热更新 39/39）。坑：`PolicyAutoConfiguration` 的 `corsPolicyModule`/`grayPolicyModule` 直接注入属性 Bean——脱离宿主的单测上下文必须自备，否则 refresh 失败。
- 热更新与事件口径（2026-12-15）：通用热更新只经 `HotUpdateFlow`（load→parse→validate→refresh），五接口均为 SPI（`hotupdate-loader/parser/refresher` + `setting`/`policy` 实现名），载体 `HotUpdateState/HotUpdateConfigAsset` 为瘦身 record（防御拷贝）。setting 域统一走 `SettingHotUpdateRefresher`（只经 `GlobalSettingFactory.set` 落字段 + 既有 `Upgrade` 自升级链，业务不再直调 `Upgrade.upgrade`）；策略域走 `PolicyHotUpdateParser/Refresher` 复用 `PolicyCenter.validate/save`。每次 save/delete/reload 发 `PolicyChangeEvent` 并写审计（共用 `PolicyTraceContext`：请求头 `X-Trace-Id` 优先 → MDC `policy.traceId` → 既有 `traceId` → 新生成），控制器四写端点已透传并回 `traceId`；`/audit` 回显 `traceId`（2026-12-15 本地真链路实测缺失并已补，`SAVE_TRACE_OK=true AUDIT_HAS_RECORD=true`）。前端回放区把审计流水按时间序拼 `ReFlowGraph` 事件链只读回放；system 旧五页签（热更新/限流/名单保留/灰度/接口管控）可写入口收敛到策略中心深链，不再双写。
