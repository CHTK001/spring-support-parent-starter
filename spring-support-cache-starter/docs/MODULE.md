模块：spring-support-cache-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-cache-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：Caffeine 与多级缓存：注解缓存增强、租户级缓存键、多级读写回填、`CacheTemplate` 手动模板（`pom.xml` 头注释与本地化描述）。
- 依赖方向：上游 `spring-support-common-starter`（`pom.xml` 唯一直接依赖，提供平台缓存契约与自动配置基础）；下游：需要 Spring Cache 多级能力的宿主与业务模块（按名注入 `CacheManager`/`CacheTemplate`）。
- 边界：归属本模块的是缓存管理器装配、键生成与注解解析增强；不归属 Redis 客户端与服务器实现（`utils`/`spring-support-redis-starter`，见 R1/R2）；`@AutoConfigureAfter` 显式排在 redis 缓存配置之后（`CacheConfiguration`）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 `com.chua.starter.common.support.cache.CacheConfiguration`（单类）；配置绑定 `CacheProperties`（`@EnableConfigurationProperties`）。
- 协作契约（与相邻模块）：三级管理器按 `CacheProperties` 前缀 + `enabled=true` 条件装配（Caffeine/Redis/多级）；多级查找按名解析（`CacheManagerResolver`），手动路径走 `CacheTemplate` 与注解 key 同源（租户键拼接，见 §7）。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| Caffeine 缓存管理器 | 支持 | `CacheConfiguration`（`@ConditionalOnClass(Caffeine.class)` + `enabled=true`，`@ConditionalOnMissingBean`） |
| Redis 缓存管理器 | 支持 | `CacheConfiguration`（`enabled=true`，排在 redis 配置之后） |
| 多级缓存管理器（本地+Redis 回填） | 支持 | `MultiLevelCacheManager`/`MultiLevelCache` + `CacheConfiguration` 多级 Bean |
| 注解缓存增强（key 与 keyGenerator 并用） | 支持 | `CacheCustomAnnotationParser` + `CacheProxyCachingConfiguration`（`pom.xml` 头注释第 2 条） |
| 租户级缓存键 | 支持 | `TenantedKeyGenerator` + `TenantIdProvider`（默认前缀 `cache:`，见 `CacheProperties.keyPrefix`） |
| 手动缓存模板 | 支持 | `CacheTemplate`（put/get/evict 内部拼接租户键，与注解路径一致） |
| 配置开关 | 支持 | 共 3 处 `@ConditionalOnProperty(prefix = CacheProperties.PRE, name = "enabled", havingValue = "true")`（`CacheConfiguration` L47/L89/L163，扫描计数） |
| HTTP 端点 | 不支持 | 无 Controller/端点（源码扫描 0 命中；纯自动配置模块） |
| SPI 提供与消费 | 不支持 | 无 `META-INF/extensions` 索引、无 `@Spi`（源码扫描 0 命中；`CacheProvider` 为普通接口契约非 SPI 注册） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-cache-starter | 不支持 | 源码扫描：无 `META-INF/extensions` 索引、无 `@Spi` 注解；`com.chua.common.support.cache.CacheProvider` 为接口契约（供 OAuth 等场景实现/消费，未走 SPI 注册） |

## 4. 任务：已完成

- ~~模块级总开关缺省开启：`plugin.cache.enabled` 改 `matchIfMissing=true` + 属性默认 `true`~~（2026-12-16，证据：compile EXIT=0、两宿主最小注入后启动成功、`docs/MODULE.md` 与 README 同步）

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-14，证据：`CacheConfiguration`/`CacheTemplate`/`CacheProperties` 源码与 imports 单行登记；质量审计 `temp/module-quality-report.txt`）

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`CacheConfiguration`（唯一自动配置，imports 单行）、`CacheTemplate`（手动 put/get/evict）、`TenantedKeyGenerator`/`TenantIdProvider`（租户键）、`MultiLevelCacheManager`（多级回填）、`CacheProperties`（`PRE` 前缀 + `enabled` 开关）。
- 当前有效口径：三级管理器同吃 `CacheProperties.PRE` + `enabled=true` 门控；缺 Caffeine 类时 Caffeine 管理器不装配（`@ConditionalOnClass`），宿主依赖选择决定实际生效层级。
- 易踩坑：手动 `CacheTemplate` 与注解缓存键必须同源（都经 `TenantedKeyGenerator` 拼应用名/平台名/租户标识），在业务侧手拼裸 key 会与注解缓存互不命中；`CacheConfiguration` 排在 redis 缓存配置之后，改顺序会让多级管理器先于底层管理器装配。
- 最近一次大任务结论：2026-12-14 质量审计补齐 §1 协作契约与 §7 四槽（证据：上述类源码与 `AutoConfiguration.imports` 实测登记）；其余同类 §7 空槽按同法逐模块补（已补 ai-training/aliyun/asynctask/cdp/collect/configcenter/control/datalake/datapool/datasearch/datasource/delta-lake 十二份），不批量臆造。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
