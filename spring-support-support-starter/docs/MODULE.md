模块：spring-support-support-starter｜仓库：spring-support-parent-starter｜路径：spring-support-support-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：认证对象分发 Spring 装配层。只做 `plugin.support.*` 配置绑定与 Bean 装配（服务端、客户端拉取、Holder 注册表），全部协议与运行时逻辑复用 `utils-support-support-starter`。
- 依赖方向：上游依赖 `utils-support-support-starter`（核心底座）与 `utils-support-common-starter`（TCP/keylog/ScriptMarker 契约）；下游为引入本 starter 的 Spring Boot 宿主。不依赖任何业务 starter，不读写业务表。
- 边界：归本模块的是配置形状、条件装配、种子源码发布与 Bean 生命周期；不归本模块的是分发协议、对象创建、存储实现选择与宿主业务规则（见规则.md R1/R2）。宿主提供同类型 Bean 时以宿主为准。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` → `SupportAutoConfiguration`（`@AutoConfiguration` + `@EnableConfigurationProperties(SupportProperties.class)`）。
- 协作契约（与相邻模块）：消费 utils 的 `SupportPayloadStore`、`SupportAuthenticator`、`SupportUpdateListener`、`SupportObjectClient`、`SupportObjectHolder`；宿主替换认证时新增一个 `SupportAuthenticator` Bean 即可，客户端协议不变。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 3 处 ConditionalOnProperty） | 支持 | `plugin.support.enabled`（类级，matchIfMissing）、`plugin.support.server.enabled`（服务端 Bean 级，同款 matchIfMissing）、`plugin.support.client.enabled`（客户端 Bean 级，同款 matchIfMissing，详见模块 README 开关表） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-support-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

说明：本模块不新增 `@Spi` 实现与 `META-INF/extensions` 索引（grep `@Spi`/`META-INF/extensions` 在本模块生产源码为 0），扩展点全部走 Spring Bean 覆盖；这正是为后续 OAuth 实现预留的替换口。

## 4. 任务：已完成

- ~~Spring 装配层落地（配置、服务端、客户端、Holder 注册表）~~（2026-12-13，证据：上下文测试 3/3、双进程探针 14/14，报告 `认证对象分发生产级验收.md`）
- ~~明文默认拒绝与配置透传（清单年龄/源码上限）回归~~（2026-12-13，证据：`plaintextServerIsRejectedByDefault` 用例）
- ~~生产级双进程复验与截图更新~~（2026-12-14，证据：上下文测试 3/3、双进程探针 14/14、`10-双进程复验证据页.png`）
- ~~只读状态查询装配（状态快照透出）~~（2026-12-14，证据：`SupportObjectStatusQuery` Bean、上下文测试 3/3）
- ~~只读 HTTP 状态端点与单对象手动刷新~~（2026-12-14，证据：`SupportObjectController` 的 `/v1/support/objects` 与 `/refresh`、上下文测试 3/3、双进程探针 17/17）

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 回滚、下线写操作端点（原因：需权限口径与审计；前置：管理端点路径与鉴权设计完成）
- 依赖作用域收口（原因：`spring-boot` 当前 compile 声明且本地 POM 出现 asm 版本警告；前置：根 POM 单源托管并跑 `dependency:tree` 复核）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：配置 `SupportProperties`（前缀 `plugin.support`）；装配 `SupportAutoConfiguration`（`supportPayloadStore/supportAuthenticator/supportTcpServer/supportObjectClient/supportObjectHolders` 五个 Bean）。
- 当前有效口径：服务端与客户端可独立开关，宿主同类型 Bean 优先于默认装配；种子源码走单行 Base64 避免多行属性转义；缺 keylog 私钥默认拒绝启动，只有显式 `allow-plaintext=true` 才允许明文；清单验签密钥与 appkey 密钥分离。
- 易踩坑：`@ConditionalOnMissingBean` 在自动配置解析期读不到用户 `@Bean` 方法定义，宿主覆盖普通类型没问题，但不要依赖它做细粒度条件；客户端端口必须指向已启动服务端真实端口，同进程回环时先定端口再启动上下文；不要把 `spring-boot` 测试依赖误加 compile 作用域。
- 最近一次大任务结论：上下文测试 3/3 与双进程探针 17/17 全过；只读 HTTP 端点与手动刷新已落地，剩余写操作需权限与审计口径，页面仍应建在真实端点之后逐控件验收。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
