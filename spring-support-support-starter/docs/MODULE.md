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
| 总开关与服务端/客户端独立开关装配 | 支持 | `SupportAutoConfiguration` 类级 `@ConditionalOnProperty(plugin.support.enabled)` 与各 Bean 条件；上下文测试 `disabledContextAssemblesNothing` |
| 内存种子源码发布（Base64 单行） | 支持 | `supportPayloadStore` 解码 `server.sources-base64` 后 `publish`；上下文测试以真实种子源码完成拉取建对象 |
| 默认 appkey 认证 Bean | 支持 | `supportAuthenticator` 装配 `AppKeySupportAuthenticator` 并支持宿主 Bean 覆盖；上下文测试配置 allowlist 并完成真实拉取 |
| keylog 服务端启动与明文默认拒绝 | 支持 | 未配置私钥且 `allow-plaintext=false` 时启动失败；上下文测试 `plaintextServerIsRejectedByDefault` |
| 客户端拉取器装配（登记、监听器汇入、定时启动） | 支持 | `supportObjectClient` 按 `client.registrations` 登记并收集 `SupportUpdateListener` Bean 后 `start`；上下文测试断言对象建成且监听触发 |
| Holder 注册表视图 Bean | 支持 | `supportObjectHolders` 聚合已登记对象的 Holder；上下文测试断言注册表持有同一实例 |
| 服务端/客户端独立关闭与销毁回收 | 支持 | Bean `destroyMethod=stop/close`；关闭态上下文零装配断言 |
| 只读管理端点（对象列表/详情/状态） | 不支持 | 本模块无任何 `@RestController`；需先在 utils 补状态快照契约再加端点 |
| 手动刷新、回滚、下线等写操作端点 | 不支持 | 无端点且存储契约无回滚能力；前置条件为存储契约与权限口径设计完成 |
| 持久化载荷存储 Bean | 不支持 | 默认仅 `InMemorySupportPayloadStore` 种子兜底，重启即丢；宿主须自备 `SupportPayloadStore` 实现 |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| `com.chua.support.support.spi.SupportPayloadStore`（提供装配） | （无 SPI 名，Spring Bean） | `InMemorySupportPayloadStore` 默认装配 | utils-support-support-starter（实现）/ 本模块（装配） | 支持 | `SupportAutoConfiguration.supportPayloadStore`；注释说明宿主 Bean 覆盖；上下文测试真实发布与拉取 |
| `com.chua.support.support.spi.SupportAuthenticator`（提供装配） | （无 SPI 名，Spring Bean） | `AppKeySupportAuthenticator` 默认装配 | utils-support-support-starter（实现）/ 本模块（装配） | 支持 | `SupportAutoConfiguration.supportAuthenticator`；上下文测试以 allowlist 完成真实拉取 |
| `com.chua.support.support.spi.SupportUpdateListener`（消费） | （无 SPI 名，Spring Bean 收集） | 宿主监听 Bean | 宿主 | 支持 | `supportObjectClient` 通过 `ObjectProvider<SupportUpdateListener>` 汇入；上下文测试 ProbeConfig 监听计数断言 |
| `com.chua.common.support.lang.script.marker.ScriptMarker`（消费） | `dynamic` 等按登记名 | 宿主提供的标记器实现 | utils-support-asm-starter 等 | 支持 | 客户端登记 `marker` 名后由 utils 经 `ServiceProvider` 取实现；上下文测试配置 `dynamic` 并真实建对象 |
| `org.springframework.boot.autoconfigure.AutoConfiguration`（消费） | — | `SupportAutoConfiguration` | 本模块 | 支持 | `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记；上下文测试以 `SpringApplicationBuilder` 真实启动断言 |

说明：本模块不新增 `@Spi` 实现与 `META-INF/extensions` 索引（grep `@Spi`/`META-INF/extensions` 在本模块生产源码为 0），扩展点全部走 Spring Bean 覆盖；这正是为后续 OAuth 实现预留的替换口。

## 4. 任务：已完成

- ~~Spring 装配层落地（配置、服务端、客户端、Holder 注册表）~~（2026-12-13，证据：上下文测试 3/3、双进程探针 14/14，报告 `认证对象分发生产级验收.md`）
- ~~明文默认拒绝与配置透传（清单年龄/源码上限）回归~~（2026-12-13，证据：`plaintextServerIsRejectedByDefault` 用例）

## 5. 任务：进行中

- 生产级双进程复验与截图更新（开始日期：2026-12-14；下一步：跑完本轮双进程探针与 Obscura 截图后回写报告）

## 6. 任务：未完成

- 只读管理端点与状态映射（原因：utils 尚无状态快照契约；前置：先补客户端状态面）
- 刷新、回滚、下线写操作端点（原因：存储契约无回滚能力且需权限口径；前置：存储契约与鉴权设计）
- 依赖作用域收口（原因：`spring-boot` 当前 compile 声明且本地 POM 出现 asm 版本警告；前置：根 POM 单源托管并跑 `dependency:tree` 复核）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：配置 `SupportProperties`（前缀 `plugin.support`）；装配 `SupportAutoConfiguration`（`supportPayloadStore/supportAuthenticator/supportTcpServer/supportObjectClient/supportObjectHolders` 五个 Bean）。
- 当前有效口径：服务端与客户端可独立开关，宿主同类型 Bean 优先于默认装配；种子源码走单行 Base64 避免多行属性转义；缺 keylog 私钥默认拒绝启动，只有显式 `allow-plaintext=true` 才允许明文；清单验签密钥与 appkey 密钥分离。
- 易踩坑：`@ConditionalOnMissingBean` 在自动配置解析期读不到用户 `@Bean` 方法定义，宿主覆盖普通类型没问题，但不要依赖它做细粒度条件；客户端端口必须指向已启动服务端真实端口，同进程回环时先定端口再启动上下文；不要把 `spring-boot` 测试依赖误加 compile 作用域。
- 最近一次大任务结论：上下文测试 3/3 与双进程探针 14/14 全过；管理端点与页面仍未立项，顺序应为状态接口 → 只读端点 → 页面逐控件验收。
