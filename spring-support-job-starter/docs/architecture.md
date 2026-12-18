# spring-support-job-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 94 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 1"]
  L_Service["Service · 2"]
  L_Mapper["Mapper · 3"]
  L_VO["VO · 10"]
  L_DTO["DTO · 3"]
  L_Configuration["Configuration · 3"]
  L_AutoConfiguration["AutoConfiguration · 3"]
  L_Job["Job · 1"]
  L_Application["Application · 3"]
  L_Controller -.-> L_Service
  L_Service -.-> L_Mapper
  L_Mapper -.-> L_VO
  L_VO -.-> L_DTO
  L_DTO -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
  L_AutoConfiguration -.-> L_Job
  L_Job -.-> L_Application
```

| 层 | 文件数 |
| --- | --- |
| Controller | 1 |
| Service | 2 |
| Mapper | 3 |
| VO | 10 |
| DTO | 3 |
| Configuration | 3 |
| AutoConfiguration | 3 |
| Job | 1 |
| Application | 3 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_job_support["com.chua.starter.job.support · 74"]
  P_com_chua_starter_job_mybatis["com.chua.starter.job.mybatis · 15"]
  P_com_chua_starter_job["com.chua.starter.job · 3"]
  P_com_chua_starter_job_redis["com.chua.starter.job.redis · 2"]
```

## 3. 入口与使用流程

- 启动类：`JobExecutorApplication`（spring-support-job-starter/src/main/java/com/chua/starter/job/JobExecutorApplication.java）、`JobSchedulerApplication`（spring-support-job-starter/src/main/java/com/chua/starter/job/JobSchedulerApplication.java）、`JobSingleApplication`（spring-support-job-starter/src/main/java/com/chua/starter/job/JobSingleApplication.java）
- 流程：`main()` → Spring Boot 装配（`@SpringBootApplication`）→ 加载 `AutoConfiguration.imports` 与组件扫描 → 绑定 `plugin.*` 配置 → 数据源/迁移脚本执行 → Web 容器监听 → 控制器/SPI 对外提供能力。`

| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| JobManageController | `/v2/job` | 21 | spring-support-job-starter/src/main/java/com/chua/starter/job/support/manage/JobManageController.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.job.redis.JobRedisAutoConfiguration`
- `com.chua.starter.job.mybatis.JobMybatisAutoConfiguration`
- `com.chua.starter.job.support.JobAutoConfiguration`

**SPI 索引**（`META-INF/extensions` / `services`）：

| 类型 | 接口 | 条目数 | 文件 |
| --- | --- | --- | --- |
| extensions | `com.chua.starter.job.mybatis.cache.JobScanCache` | 5 | spring-support-job-starter/src/main/resources/META-INF/extensions/com.chua.starter.job.mybatis.cache.JobScanCache |
| extensions | `com.chua.starter.job.support.cluster.LeaderElectionResolver` | 4 | spring-support-job-starter/src/main/resources/META-INF/extensions/com.chua.starter.job.support.cluster.LeaderElectionResolver |
| extensions | `com.chua.starter.job.support.dispatch.JobRepository` | 2 | spring-support-job-starter/src/main/resources/META-INF/extensions/com.chua.starter.job.support.dispatch.JobRepository |
| extensions | `com.chua.starter.job.support.glue.GlueSynthesizer` | 4 | spring-support-job-starter/src/main/resources/META-INF/extensions/com.chua.starter.job.support.glue.GlueSynthesizer |
| extensions | `com.chua.starter.job.support.log.JobLogRepository` | 2 | spring-support-job-starter/src/main/resources/META-INF/extensions/com.chua.starter.job.support.log.JobLogRepository |
| extensions | `com.chua.starter.job.support.log.JobLogSink` | 3 | spring-support-job-starter/src/main/resources/META-INF/extensions/com.chua.starter.job.support.log.JobLogSink |

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
