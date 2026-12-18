模块：spring-support-redis-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-redis-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 2 处 ConditionalOnProperty） | 支持 | `plugin.redis.server.enable`（类级，matchIfMissing）、`plugin.cache.enabled`（缓存 Bean 级，无 matchIfMissing，详见模块 README 开关表） |
| SPI 提供（索引文件 dispatcher×1) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| dispatcher | redis-bean | RedisBeanDispatcherProvider | spring-support-redis-starter | 支持 | 索引文件 META-INF/extensions/com.chua.common.support.concurrent.dispatcher |
| com.chua.common.support.lang.datasource.kv.KvEngine | redis-bean | RedisKvEngine | spring-support-redis-starter | 支持 | 索引 `META-INF/extensions/...kv.KvEngine` + `@Spi("redis-bean")`；无参构造经 `SpringBeanUtils` 自取 `StringRedisTemplate`（缺上下文/Bean 时抛可读 `IllegalStateException`）；探针 `temp/kv-bean-spi` 4/4（含注册表列举与按名解析） |

## 4. 任务：已完成

- ~~RedisKvEngine 升为 SPI（自适配 Spring 的 StringRedisTemplate）~~（2026-12-16，证据：`@Spi("redis-bean")` + 索引登记；无参构造 `SpringBeanUtils.getBean(StringRedisTemplate.class)`，缺失时显式失败；`mvn -o compile` EXIT=0；最小 Spring 上下文探针 `KvSpiBeanProbe` 4/4（`EXTENSIONS` 含 REDIS-BEAN、`getExtension("redis-bean")` 返回 RedisKvEngine）；补 `utils-support-spring-starter` 依赖）
- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）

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
