模块：spring-support-mybatis-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-mybatis-starter｜构建：pom.xml｜最后更新：2026-12-21

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 3 处 ConditionalOnProperty） | 支持 | `plugin.mybatis.slow-sql.enabled`、`plugin.mybatis.audit.enabled`（Bean 级，matchIfMissing）、`plugin.mybatis.open-xml-reload`（Bean 级，详见模块 README 开关表） |
| Mapper 审计事件 | 支持 | `@Audit` / `MybatisAuditInterceptor` / `MybatisAuditEvent`；真实 Spring + H2 + MyBatis + `@DS` 探针通过，事件含当前数据源名；宿主业务事件消费仍需按业务继续复验 |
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
- ~~MyBatis Mapper 审计事件（`Audit` 注解、配置、Executor 拦截与 Spring 事件发布）~~（2026-12-21，证据：`mvn -o -q -pl spring-support-mybatis-starter clean compile -DskipTests` EXIT=0；UTF-8/BOM/U+FFFD 扫描全零；真实宿主事件消费仍列未完成）

## 5. 任务：进行中

- ~~审计事件补充当前 `@DS` 数据源并调整拦截器顺序~~（2026-12-21，证据：真实 `MybatisAuditDsProbe` 2/2 事件均为 `secondary`；Mapper 级 `@DS` 的 `queryCursor` 路由签名补齐；模块 clean compile EXIT=0；编码扫描 BOM=0/U+FFFD=0）

## 6. 任务：未完成

- 生产宿主中的事件监听消费与持久化仍需按业务验证（原因：本轮只验证 starter 的真实 Spring 上下文和事件发布；前置：接入实际宿主并由宿主监听）
- `limitN` 多数据源只返回最后一条的方言差异（原因：`QueryWrapperX:254` 已知局限，不同数据源「只返回一条」语法不同；前置：多数据源方言策略定版）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`MybatisPlusConfiguration` 装配 `MybatisAuditInterceptor`；审计入口为 `@Audit`，事件为 `MybatisAuditEvent`。
- 当前有效口径：Mapper 显式注解默认参与审计；`plugin.mybatis.audit.include-unannotated=true` 才审计无注解语句；全局或注解 `force=true` 覆盖 `enabled=false`，`exclude=true` 与全局排除规则、总开关优先。事件不携带 SQL 或参数，包含当前逻辑数据源名；审计插件注册在数据源路由插件之前，以便在 `@DS` 上下文仍有效时发布事件。
- 实体/DDL边界：`Engine` 契约提供 `query(Class)`、`insert(Class, entity)`、`ddl()` 与 `flyway()`；支持 DDL 的实现通过 `ddl().createTableDDL(catalog, schema, table)` 生成 SQL，默认入口明确抛出不支持异常。`JdbcEngine.createTable(...)` 是 JDBC 实现的直接执行方法，不属于 `Engine` 接口。Spring `plugin.datasource.script.mode=ENTITY` 是独立的启动扫描链，经 `SchemaDriver(entity)` 自动补建缺失表。
- 易踩坑：
- 最近一次大任务结论：审计拦截器源码已通过模块 clean compile；尚未在真实宿主里执行 Mapper 并观察订阅事件。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
