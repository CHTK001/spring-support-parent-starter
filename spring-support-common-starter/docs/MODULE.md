模块：spring-support-common-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-common-starter｜构建：pom.xml｜最后更新：2026-12-17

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
| 统一策略中心 | 支持 | `PolicyCenter` + `PolicyStore`（默认 FileEngine 文件模式）+ `PolicyController`（`/v2/policy-center/**`：`modules`（含 `keyMetas`）/`rows`/`save`/`validate`/`apply`/`delete`/`audit`（可按 `module`/`action` 过滤）/`health`/`export`/`import`/`snapshots`/`rollback`）；`plugin.policy.enable` 默认 true；保存前按键白名单校验（键不在 `keys()` 内直接拒不落盘） |
| 策略键渲染元数据 | 支持 | `PolicyKeyMeta`（类型/说明/枚举选项/数值范围/是否热更）+ `PolicyModule.keyMetas()` 默认方法；codec/time-window/bot-sniff/aggregate 已填充，前端据此渲染开关、枚举分段、数字输入、密钥框与「需重启」标记，未填充的模块走布尔/文本兜底 |
| 通用热更新门面 | 支持 | `HotUpdateFlow`（load→parse→validate→refresh）+ `HotUpdateLoaderInitializer` / `HotUpdateConfigParser` / `HotUpdateRefresher` 三 SPI；`hotUpdateFlow` Bean 除内置 policy/setting 刷新器外，**收集容器内全部 `HotUpdateRefresher` Bean**（业务声明成 Bean 即接入，无需改门面）；门面缺失时业务自行降级（如 hot_reload 分组回落直接清缓存） |
| 策略文件按应用隔离 | 支持 | `plugin.policy.isolate-by-app` 默认 true：未显式配置 `plugin.policy.file` 时路径为 `~/.chua/policy/<spring.application.name>/policy.csv`，避免同机多宿主（monitor/system/webacc/datalake/payment）互相覆盖；显式路径原样使用 |
| 策略审计落盘 | 支持 | `PolicyAuditStore` + `FilePolicyAuditStore`（策略文件同级 `.audit.csv`，2000 行上限、超限裁最旧）；未装配/不可用时回落内存环形 500 条；密钥类键一律掩码，`traceId` 串联 |
| 策略快照与回滚 | 支持 | `FilePolicyStore.snapshot/listSnapshots/restore`：写入前 10 秒节流自动留档、保留 20 份，回滚前再留一份当前态（可撤销）；回滚后逐模块重新应用 |
| 策略模块 SPI 门户（OSGi 可安装） | 支持 | `PolicyModuleProvider`（SPI，索引 `META-INF/extensions/com.chua.starter.common.support.api.policy.PolicyModuleProvider`）+ `PolicyCenter.registerSpiModules()`：bundle 内实现 + `@Spi` 即由 `BundleSpiAutoPublisher` 发布到宿主注册表并被策略中心装载；提供者异常只跳过自身 |
| 时间区间校验 | 支持（默认关） | `TimeWindowProperties`（`plugin.policy.time-window.*`）+ `TimeWindowGuard`（纯逻辑）+ `TimeWindowFilter`（`MIN_VALUE+4`，路径穿透之后）；`HH:mm-HH:mm` 可多段、跨零点、`days`（MON~SUN/1~7）、`tolerance-seconds` 边界容错、`exclude-paths`、可配拒绝码/文案；默认 `enable=false` 且「全部区间非法 = 不限制」 |
| 路径穿透拦截 | 支持 | `PathTraversalFilter`，`plugin.policy.path-traversal.enable` 默认 true（`..`/`%2e`/反斜杠/双斜杠 → 400）；策略中心 `path` 模块可热更 |
| 请求解密 | 支持（默认关） | `plugin.api.decode.enable=false`；`codec-type=aes/keylog`、`codec-request-key`、`keylog-key-file`；策略中心 `CodecRequestOpen/CodecType` 保存即热更新（写回 `config` 分组运行时对象） |
| 响应加密 | 支持（默认关） | `plugin.api.encode.enable=false`、`response-enable`、`white-list` 不加密路径白名单；策略中心 `CodecResponseOpen` 保存即热更新 |
| 防重放（nonce 一次性） | 支持 | `NonceUtils`：`x-nonce` 仅可使用一次 + 时间戳窗口 + MD5 签名；已用 nonce 缓存条目自带过期时刻（窗口调大不会被当成「未使用」重放）；策略中心 `nonce.windowSeconds` 经 `NonceUtils.setMaxAgeMillis` **热更新**（下一次请求生效） |
| 机器人嗅探挑战（爬虫拦截） | 支持 | `BotSniffFilter`（servlet 适配，`plugin.security.sniff.enabled` 默认 true，顺序 `HIGHEST_PRECEDENCE+30`）+ utils `BotSniffGuard`（与 NIO `BotSniffServerFilter` 同一判定引擎）；策略中心 `bot-sniff` 模块热更 `enable/includePaths/excludePaths/ticketTtlSeconds/secretKey`；两段检验 = 428 挑战（一次性随机数）+ `X-Bot-Sniff-Solved` 加密解答重放 + `ticket` 放行，前端 `@repo/core` 的 `botSniff.ts` 配套 |
| 安全响应头 / 请求指纹 | 支持 | `plugin.api.security.header.enable`、`plugin.security.fingerprint.*` |
| 黑白名单（内部接口/灰度） | 支持 | `plugin.api.internal.global-allowed-ips/global-allowed-services`、`plugin.api.gray.*-white-list` |
| 幂等（once 语义） | 支持 | `IdempotentTemplate`：acquire / release / complete 内存幂等键 |
| 统一响应 / 版本路由 / 平台标识 / 弃用告警 | 支持 | `plugin.api.uniform`、`version.enable`、`platform.enable`、`deprecated.enable` |
| 接口聚合（批量入参转发） | 支持 | `@ApiAggregate` + `ApiAggregateAdvisor` + `AggregateExecutor`；`plugin.policy.aggregate.*`（enable 默认 true、上限 200、并行、容错、超时 5s）；策略中心 `aggregate` 模块全部键热更（`enable` 由门面每调用实时读，`parallelThreads` 变更时执行器换池） |
| 灰度发布 / 功能开关目录 / 权限拦截 / Mock | 支持 | `plugin.api.gray.enable`、`feature.enable`（默认关）、`permission.enable`、`mock.enable`（默认关）；灰度行为单测 `ApiGrayPortalTest` 10/10（评估器 + 拦截器命中头/强制拒绝） |
| 验证码 / Actuator 认证 / SPI 短名映射 | 支持 | `plugin.captcha.enable`、`plugin.actuator.enable-auth`、`plugin.api.spi.enable` |
| 第三方人机验证（行为验证码）服务端校验 | 支持（凭据门控） | `ThirdPartyCaptchaConfiguration` + `ThirdPartyCaptchaService`（`plugin.captcha.third-party.*`）+ utils 门户 `CaptchaVerifiers`；`available()` = provider 与对应密钥齐全才生效，未配齐不拦截；system 侧 `ThirdPartyCaptchaGate` 在登录/发信端点前置校验（凭证头 `X-Captcha-Token`） |
| 登录验证统一服务（图形验证码 / 动态口令 / 第三方） | 支持 | `LoginVerificationConfiguration` 恒装配：`LoginVerificationService`（三类验证一个入口）、`CaptchaIssuer`（`/v1` 与 `/v2` 共用出题）、`CaptchaCodeStore`（默认内存，宿主可覆盖）；图形验证码 `verifyCodeKey` 改为一次性标识，答案不再回传客户端 |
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
| PolicyModule（消费） | cors/codec/nonce/path/time-window/gray/aggregate/bot-sniff | CorsPolicyModule/CodecPolicyModule/NoncePolicyModule/PathPolicyModule/TimeWindowPolicyModule/GrayPolicyModule/AggregatePolicyModule/BotSniffPolicyModule | spring-support-common-starter | 支持 | `PolicyAutoConfiguration` 收集容器内 `PolicyModule` Bean 注册进 `PolicyCenter` 台账，启动逐个应用（`bot-sniff` 由 `BotSniffAutoConfiguration` 提供 Bean） |
| PolicyModule（消费·外部） | system/oauth/ai-moderation | SystemPolicyModule/OauthPolicyModule/AiModerationPolicyModule | common-system/oauth/common-ai | 支持 | 各模块以适配器 Bean 注册，不复制业务 |
| PolicyModuleProvider（门户） | 任意（bundle 自定义） | 由后装包提供 | 外部 bundle / 独立 jar | 支持 | `PolicyCenter.registerSpiModules()` 经 `ServiceProvider.of(PolicyModuleProvider.class).list()` 装载；索引文件名 = 接口 FQN；测试资源同路径登记 `probe-spi` 验证（`PolicyModuleSpiPortalTest` 2/2） |
| PolicyModule（本模块） | aggregate | AggregatePolicyModule | spring-support-common-starter | 支持 | 全部键热更（上限/并行/容错/超时/targets/enable/parallelThreads） |

## 4. 任务：已完成

- ~~第三方人机验证（行为验证码）接入：utils 新增 `utils-support-captcha-verify-starter`（门户 `CaptchaVerifiers` + SPI `CaptchaVerifier`，阿里云/极验/腾讯云/Turnstile 四实现，门户测试 15/15），本模块装配 `ThirdPartyCaptchaService` 供登录/发信前置校验~~（2026-12-17，证据：`mvn -o test` 15/15 `EXIT=0`；`spring-support-common-starter` 与 system 模块 `mvn -o compile` `BUILD SUCCESS`；配置前缀 `plugin.captcha.third-party` 写入 `ThirdPartyCaptchaProperties`）
- ~~热更新门面收集容器内 `HotUpdateRefresher` Bean（业务模块声明 Bean 即接入，state 清零改由门面统一编排）~~（2026-12-16，证据：`PolicyAutoConfiguration.hotUpdateFlow(center, ObjectProvider<List<HotUpdateRefresher>>)`，内置 policy/setting 刷新器去重后按「越具体越先命中」注册；策略包回归 57/57 `EXIT=0`；下游 common-service 的 `HotReloadSettingRefresher` 经此接入，探针 17/17）
- ~~策略键渲染元数据（`PolicyKeyMeta` + `PolicyModule.keyMetas()`，`/modules` 带回 `keyMetas`；codec/time-window/bot-sniff/aggregate 已填）与审计按 `module/action` 过滤~~（2026-12-16，证据：`PolicyCenterPortalTest` 18/18（新增 `keyMetasOnlyReferenceDeclaredKeys`，锁「元数据只声明已注册键 + 枚举必须带选项 + CodecType=aes/keylog 且热更」），策略包 57/57 `EXIT=0`（`temp/policy-plus-tests2.log`）；`mvn -o -q compile` EXIT=0）
- ~~策略中心前端补线：健康角标 / 导出 / 导入 / 快照面板（留档+回滚）/ 键类型编辑器 / 审计过滤 / socket 变更自动刷新~~（2026-12-16，证据：`systemApi.ts` 六组端点与 `PolicyCenterTab.vue` 接线；模块由真实 vite dev 实例转译成功（`/@fs` transformed 模块含 `editorType`/`snapshotOpen`/`handleRollback`）；**浏览器逐控件交互未完成**——8848 在核验中被他会话切成生产构建，见 §7）

- ~~爬虫拦截（bot 挑战）接入策略中心 + 两段检验端到端验证~~（2026-12-16，证据：`BotSniffPolicyPortalTest` 7/7 `EXIT=0`（`temp/policy-all-tests3.log`）——策略中心保存开关/路径下一次请求即生效、豁免与 OPTIONS 放行、真实 428 挑战 → 一次性随机数 AES 解答重放 → 签发 ticket、同解答重放 403、未知键被白名单拒、区间校验）
- ~~时间区间校验（`TimeWindowProperties`/`TimeWindowGuard`/`TimeWindowFilter` + `TimeWindowPolicyModule`；跨零点、星期、边界容错、非法区间跳过、可配拒绝码与文案；默认关）~~（2026-12-16，证据：`TimeWindowPolicyPortalTest` 6/6 `EXIT=0`；`TimeWindowGuard.parseDays` 支持 3 字母缩写 MON~SUN 与 1~7）
- ~~策略模块 SPI 门户（OSGi 可安装）~~（2026-12-16，证据：`PolicyModuleProvider` + `PolicyCenter.registerSpiModules()`；`PolicyModuleSpiPortalTest` 2/2 `EXIT=0`，测试资源索引 `META-INF/extensions/...PolicyModuleProvider` 真实发现且保存写回同一实例）
- ~~策略中心缺项补齐（键白名单拒拼错键、审计落盘 `FilePolicyAuditStore`、快照/回滚、`/health`/`/export`/`/import`、按应用隔离策略文件、nonce 窗口与 aggregate enable/parallelThreads 真热更、Socket 变更推送桥）~~（2026-12-16，证据：策略包 56/56 `EXIT=0`（`temp/policy-all-tests3.log`，17 策略中心 + 4 热更新 + 10 灰度 + 10 聚合 + 6 时间区间 + 7 爬虫 + 2 SPI）；`spring-support-socket-starter` 编译 `EXIT=0`）
- ~~通用热更新 SPI 收敛（`HotUpdateFlow` 门面 + `HotUpdateState/HotUpdateConfigAsset` 瘦身载体 + `HotUpdateLoaderInitializer/HotUpdateConfigParser/HotUpdateRefresher` 三 SPI；setting 走 `SettingHotUpdateRefresher` 只经 `GlobalSettingFactory.set`、不再直调 `Upgrade`；`PolicyChangeEvent` 全量事件推送 + `PolicyTraceContext` 请求头优先串联）~~（2026-12-15，证据：四类门户测试 39/39 `EXIT=0`（`temp/hotupdate-test2.log`，聚合 9 + 灰度 10 + 策略中心 16 + 热更新 4，`@Test` 计数一致）；SPI 索引 `HotUpdateRefresher/HotUpdateConfigParser` 已登记）
- ~~策略审计端点回显 traceId（本地真链路发现的缺陷）~~（2026-12-15，证据：最小宿主实测 `SAVE_TRACE_OK=true AUDIT_HAS_RECORD=true`（`temp/policy-enh-accept/probe-server7.log`）；新增门户测试 `auditEndpointViewIncludesTraceId` 锁控制器视图（`PolicyCenterPortalTest` 17/17 `EXIT=0`，`temp/policy-audit-test.log`））
- ~~策略中心 UI/功能增强（保存前校验 `PolicyModule.validate` + `/validate`、整模块逐键回执、变更审计流水 `/audit`、灰度策略模块 `gray`、文件外部变更感知 `reloadIfChanged` + `plugin.policy.watch-interval-ms` 轮询、聚合失败明细 `AggregateResult`；前端孤儿行徽标/审计区/逐键失败提示）~~（2026-12-15，证据：三类门户测试 35/35 `EXIT=0`（`temp/policy-enh-test5.log`，聚合 9 + 灰度 10 + 策略中心 16，`@Test` 计数一致）；编译 `EXIT=0`；前端定向 vue-tsc 本轮两文件零错误（宿主全量 62 个既有基线错误在 ReTabs/JobView 等无关文件））
- ~~接口聚合注解与参数上限、聚合执行门面（`@ApiAggregate` + `AggregateProperties` + `AggregateExecutor`/`ApiAggregateAdvisor`，批量入参转发；`plugin.policy.aggregate.*`）~~（2026-12-15，证据：`ApiAggregatePortalTest` 8/8、聚合+灰度+策略中心三类 30/30 `EXIT=0`（`temp/aggregate-test4.log`）；编译 `EXIT=0`）
- ~~灰度评估器与策略注册集成测试（`ApiGrayPortalTest` 评估器+拦截器路径 10/10；`PolicyCenterPortalTest` 新增 registerAll/启动加载 2 例达 12/12；`ApiAggregatePortalTest.policyAutoConfigurationCollectsExternalModules` 真实 Spring 上下文收集验）~~（2026-12-15，证据：三类合计 30/30，`@Test` 计数 8+10+12 与 surefire 一致）
- ~~统一策略中心落地（common 契约+文件存储+动态 CORS+路径穿透+Codec/Nonce 热更新；system/oauth/ai 适配注册）~~（2026-12-15，证据：`PolicyCenterPortalTest` 10/10、`mvn -o -q compile -pl spring-support-common-starter` EXIT=0；路径穿透双斜杠误判已修，194 单类热补后 8082 200）
- ~~P3C 逐文件深度审查修复 AggregateExecutor 经典池工厂~~（2026-12-15，证据：`Executors.newFixedThreadPool(threads, factory)` 改显式 `ThreadPoolExecutor(threads, threads, 0L, LinkedBlockingQueue, 同一 factory)`，api-aggregate 守护线程名不变；`mvn -o -q compile -DskipTests` EXIT=0）
- ~~默认 RestTemplate/HttpClient 统一挂 trace 拦截器并发版 194~~（2026-12-14，证据：mvn compile SUCCESS；194 8082 providers/stats/traces 200；本地探针 12/12）
- ~~重新发版升级到 194 并重跑真实链路~~（2026-12-14，证据：精确停 PID 27268 后替换 logger/common 双端 SHA256 一致；utils-common 热补后 8082 providers 200；本地探针 12/12；备份 D:\ops\logger-trace-redeploy-20261214-095943）

- ~~权限作用域（scope）契约与三值判定~~（2026-12-17，证据：新增 `PrincipalScope{NONE,USER,TEAM}`（`parse` 大小写不敏感、未知回落 NONE、`allows` 三值矩阵）与请求级 `PrincipalContext`（优先请求属性、无上下文退化线程变量）；`@Permission` 增 `scope() default NONE`（存量端点零行为变化）；门户测试 `PermissionScopePortalTest` 6/6（含「注解默认值必须是 NONE」的防回退断言），`mvn -o test` BUILD SUCCESS；194 单批注入 common jar（451→454 条目、SHA_BAD=0、备份 `.bak-scope-20261217-101402`））
- ~~纯凭据接入方身份域写入（account 侧）~~（见 account 模块 §4：`AccountApiCredentialFilter` 验签后写 `PrincipalContext(TEAM)`）
- ~~能力门户端点（`EngineCatalogController`）~~（2026-12-17，证据：`GET /v2/engine/catalog` 返回 Kv/Search/Idempotent 三门户实现与能力位（CAS/TTL、`type=`、`token-fencing`）；`POST /v2/engine/idempotent/verify` 真实跑一次幂等流并回 `status/processed/actionRuns/elapsedMillis`，验证键结束即释放；`spring-support-common-starter` `mvn -o -q compile` EXIT=0；前端 `@pages/engine` 定向 vue-tsc 本包 0 错误；**浏览器验收未实测**（8848 与 194:8082 均 DOWN），待环境恢复后按 `07-平台能力/引擎门户能力矩阵` §12.3 清单执行）

## 5. 任务：进行中

- 策略中心页签浏览器验收（2026-12-15；**本地真链路已闭环**：最小宿主 `temp/policy-enh-accept/probe-host` 起 18966 实测 modules 含 codec/path/aggregate/gray、`/validate` 拒 rot13 收 aes、`/save` 非法值 `applied=false`+traceId、合法值 `applied=true` 且 `/audit` 落一条同 traceId（`SAVE_TRACE_OK=true AUDIT_HAS_RECORD=true`，证据 `temp/policy-enh-accept/probe-server7.log`）；页面结构 9/10 在 8096 已验（`results.json`）；剩余：194 的 8082/18170 新后端部署后于真实宿主复验同一组断言）
- 配合 Logger 六页生产级验收单实例复跑（开始 2026-12-14；阻塞：8082 恢复窗口与 8848 preview 单实例稳定性）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- **登录验证收敛口径（2026-12-17）**：图形验证码、动态口令（TOTP）与第三方人机验证的实现全部在 utils `utils-support-captcha-verify-starter`（门户 `Verifications`）；本模块只做薄适配——`LoginVerificationService`（登录/二次认证注入这一个 Bean）、`CaptchaIssuer`（`/v1/captcha` 与 system 的 `/v2/captcha` 共用出题，别再写「按类型 new 验证码」的 switch）、`CaptchaCodeStore`（答案存储，默认内存、system 覆盖为 Redis）。**图形验证码答案不再回传客户端**：`verifyCodeKey` 是一次性标识，登录提交 `codeKey` + `securityCode`，服务端取答案比对；旧 `verifyCodeKey=答案`、`Access-Control-Captcha` 响应头已删除，旧会话写入保留仅为兼容统计登录。
- **第三方人机验证口径（2026-12-17）**：登录页/发信入口的验证码交给第三方时，前端只拿一次性凭证（请求头 `X-Captcha-Token`），服务端用 `plugin.captcha.third-party.*` 的密钥调服务商换结论；门户与四家实现都在 utils `utils-support-captcha-verify-starter`，本模块只做装配与配置映射。**不要在 common 里再写一份服务商验签逻辑**（阿里云 ACS3、腾讯 TC3、极验 sign_token、Turnstile siteverify 各只有一份，且在 utils）。生效条件是凭据齐全（`ThirdPartyCaptchaService.isEnabled()`），缺凭据即不拦截；业务点（system 的登录/发信）只调 `ThirdPartyCaptchaGate`，返回可读文案而把服务商错误码打进日志。前端公开参数（`sceneId/prefix/captchaId/appId/siteKey`）在 app.yaml `login.thirdPartyCaptcha`，与后端 provider 必须一致。
- **热更新门面的扩展口径（2026-12-16）**：`hotUpdateFlow` Bean 现在是「内置刷新器 + 容器内全部 `HotUpdateRefresher` Bean」，`registerRefresher` 前插所以注册顺序 = 命中优先级（越具体越先）。新增业务域只做两件事：① 写一个 `implements HotUpdateRefresher` 的 Spring Bean；② `supports(assetId)` 用自己的前缀（如 `hot_reload`），**不要抢 `setting:` / 策略模块名**。门面缺失或刷新失败时业务必须自行降级（示例：`HotReloadConfigEventBridge` 回落直接清缓存），不要假定门面一定在。SPI 形态仍保留但只适合无参实现（需要构造参数的实现走 Bean）。
- **键渲染元数据（2026-12-16）**：`PolicyKeyMeta(type,hint,options,min,max,hot)` + `PolicyModule.keyMetas()`（默认空表）随 `/modules` 返回；`type` 取值 `bool/secret/text/list/number/enum`，`hot=false` 表示该键需重启。**只描述怎么编辑，不承载校验**——校验仍由 `PolicyModule.validate` 在保存前兜底。前端 `pages/system` 的 `PolicyCenterTab.vue` 按 `type` 渲染：布尔→`ReSegmented`、枚举→`ReSegmented(options)`、数字→`ReInputNumber(min/max)`、密钥→密码框（掩码 `******` 视为未改）、列表→逗号分隔文本并在 placeholder 写明；`hint` 优先于 i18n 词条（`hintOf`）。新增模块时把 `keyMetas` 一起填，前端无需改代码。
- **策略中心前端补线（2026-12-16）**：`pages/system` 的 `systemApi.ts` 补齐 `getPolicyCenterHealth/exportPolicyCenter/importPolicyCenter/listPolicyCenterSnapshots/snapshotPolicyCenter/rollbackPolicyCenter`，`PolicyCenterTab.vue` 接上：模块健康角标（需重启 / 未生效数）、导出 JSON（默认掩码）、导入（逐行回执 + 失败计数）、快照面板（留档 / 回滚，回滚前确认）、`listPolicyCenterAudit` 支持 `module/action` 过滤；并订阅 `socket.subscribe("policy","change")` 做 400ms 合并的静默刷新（后端 `SocketPolicyChangeBridge` 已在 socket-starter）。**深链竞态（2026-12-17 修）**：旧页签「去策略中心配置」可能在 `/modules` 返回前、甚至策略中心组件尚未挂载时调用 `selectModule`——前者被静默忽略、后者是 `centerTabRef` 为 null 被可选链吞掉，标签停在上一个/默认模块。修法两层：`PolicyTask.gotoCenterModule` 切页签后 `nextTick` + 轮询最多 3 秒等组件挂载再选；`PolicyCenterTab` 增加 `pendingModule` 在列表落定后补选。验收新增 `convergeModuleLabel` 断言：深链后轮询 `.pcenter__module-name` 必须落到「灰度发布」（31/31 通过）。**验证边界**：模块已由真实 vite dev 实例转译成功（`/@fs` 取到的 transformed 模块含 `editorType/snapshotOpen/handleRollback`），但 8848 在核验过程中被他会话切成了生产构建（`/assets/*.js`），**交互点击未在浏览器完成**，需在源码 dev 实例上补测。

- **爬虫拦截模块（2026-12-16 定版）**：判定引擎只有一份 = utils `BotSniffGuard`（`evaluate(method, path, headers)` 返回 pass/challenge/block）；spring 侧 `BotSniffFilter` 只做 servlet 适配（428 挑战体 `application/javascript` + `X-Bot-Sniff-Challenge: 1`、403 拒绝、通过时回写 ticket 头），已提成 Bean（策略模块要写回同一实例）。策略模块 `BotSniffPolicyModule`（键 `enable/includePaths/excludePaths/ticketTtlSeconds/secretKey`）经 `BotSniffFilter.applyConfig` 热写回，**`enable` 是显式开关且优先于 `sys_setting.CodecSniffOpen` 与 yaml**（显式配置优先于缺省），`includePaths/excludePaths` 清空回落引擎内置（含设置水合/登录/验证码/第三方回调豁免，不会把登录一起拦掉），`secretKey` 回显 `******`、提交掩码视为未改。**两段检验未搬走也不需要搬**：挑战下发 + 一次性随机数加密解答重放 + ticket 放行本来就是前端 `@repo/core` `botSniff.ts` 与 guard 的同一套协议，本模块只把参数纳入热更新，不存在第二份判定实现。OSGi 侧走 `ServerFilter` SPI（utils `BotSniffServerFilter`，别名 `bot-sniff`）与 `PolicyModuleProvider` 门户两条路，各自独立。**自锁修复（2026-12-17）**：`/v2/policy-center/**` 已加入 `BotSniffGuard.defaultExcludePatterns()`——它是关闭嗅探的唯一写入口，被挑战挡下就只能重启解除；验收实证：开着嗅探仍能保存 `enable=false`（热重载 13/13、浏览器 30/30，宿主不再需要 `sniff.exclude-paths` 覆盖）。
- **策略中心补齐口径（2026-12-16）**：① **键白名单**——`PolicyCenter.validate` 先判 `module.keys().contains(key)`，拼错的键当场拒、不落盘（`delete` 不校验，保留清理孤儿行的能力）；② **审计落盘**——`PolicyAuditStore` 默认 `FilePolicyAuditStore`（策略文件同级 `<policy>.audit.csv`，2000 行、超限裁 200 条），内存环形 500 条仍保留为兜底；③ **快照**——`FilePolicyStore.snapshot/listSnapshots/restore`，写入前 10 秒节流留档、保留 20 份，回滚本身先留一份当前态因此可撤销，回滚后 `loadAllOnStartup` 逐模块重应用；④ **端点**——`/health`（模块 + 最近一次 applied/requiresRestart）、`/export|/import`（逐行回执，密钥默认掩码）、`/snapshots`（GET 列表 / POST 手工留档）、`/rollback`；⑤ **按应用隔离**——`plugin.policy.isolate-by-app` 默认 true，未显式写 `file` 时路径为 `~/.chua/policy/<spring.application.name>/policy.csv`（同机五宿主不再抢同一个 CSV、也不再互相触发 mtime 轮询），显式路径原样使用；⑥ **SPI 门户**——`PolicyModuleProvider` 只能由后装包实现（`PolicyModule` 本身不按 SPI 遍历：内置模块多数需要运行时对象，无参实例会把 Spring Bean 静默替换掉）。
- **真热更收敛（2026-12-16）**：`nonce.windowSeconds` 改走 `NonceUtils.setMaxAgeMillis`（已用 nonce 缓存改为「键 → 过期时刻」，窗口调大后缓存先到期不再等于「未使用」）；`aggregate.enable` 本就被 `AggregateExecutor.enabled()` 每调用读取，`parallelThreads` 变更时执行器换池（旧池 shutdown）。因此这两个模块不再回 `requiresRestart`；oauth 的 enable/protocol/address 等装配期项仍如实回 `requiresRestart`（未做，属宿主装配语义）。
- **Socket 变更推送（2026-12-16）**：`spring-support-socket-starter` 新增 `SocketPolicyChangeBridge`（`com.chua.socket.support.bridge`），监听 `PolicyChangeEvent` 广播 `module=policy, event=change`，前端 `socket.subscribe("policy","change")` 即可自动刷新台账/审计；桥在 socket 侧、事件契约在 common，策略中心**不依赖 socket**，未启用时只打 debug。
- **本轮门测口径**：策略包 56/56（`PolicyCenterPortalTest` 17 + `HotUpdatePortalTest` 4 + `ApiGrayPortalTest` 10 + `ApiAggregatePortalTest` 10 + `TimeWindowPolicyPortalTest` 6 + `BotSniffPolicyPortalTest` 7 + `PolicyModuleSpiPortalTest` 2），命令见 `temp/policy-all-tests3.log`。**注意**：`-Dtest=A+B` 不被 Surefire 支持（会报 no tests matching），必须用逗号；测试须同时给 `-Dmaven.test.skip=false -DskipTests=false`。同批 `KeylessChannelTest` 7 例红（`chat-duckduckgo` SPI 解析不到）与本模块无关，属既有环境缺依赖。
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
