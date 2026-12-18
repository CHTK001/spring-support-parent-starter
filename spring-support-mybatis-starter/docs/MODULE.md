模块：spring-support-mybatis-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-mybatis-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 2 处 ConditionalOnProperty） | 支持 | `plugin.mybatis.slow-sql.enabled`（Bean 级，matchIfMissing）、`plugin.mybatis.open-xml-reload`（Bean 级，无 matchIfMissing，详见模块 README 开关表） |
| SPI 提供（Spi 注解） | 支持 | 注解名：default |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| （注解） | default | 见源码 Spi 注解 default | spring-support-mybatis-starter | 支持 | 代码扫描 Spi 注解 |

## 4. 任务：已完成

- ~~默认开改造：`mapper-reload`（`open-xml-reload`）的 Bean 条件改为 `matchIfMissing=true`，与属性默认 `true` 对齐，缺省注册、显式 false 才关~~（2026-12-16，证据：`MybatisPlusConfiguration` 注解与 `MybatisPlusProperties` javadoc 同步；`mvn -o -q -pl spring-support-mybatis-starter compile` EXIT=0；README 9 处开关口径同步；编码 BOM=0/FFFD=0）

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~codec 旧名切换（`AesCipher`→`AesSymmetricCipher`，EncryptTypeHandler/CryptoInterceptor 同步改类型）~~（2026-12-14，证据：spring-support-mybatis-starter mvn -o compile EXIT=0）

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）
- `limitN` 多数据源只返回最后一条的方言差异（原因：`QueryWrapperX:254` 已知局限，不同数据源「只返回一条」语法不同；前置：多数据源方言策略定版）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：
- 易踩坑：
- 最近一次大任务结论：
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
