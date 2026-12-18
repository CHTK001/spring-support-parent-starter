# spring-support-job-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `jobMapper` | `org.mybatis.spring.mapper.MapperFactoryBean<com.chua.starter.job.mybatis.store.JobMapper>` | JobMybatisAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/JobMybatisAutoConfiguration.java:64 |
| `jobLogMapper` | `org.mybatis.spring.mapper.MapperFactoryBean<com.chua.starter.job.mybatis.store.JobLogMapper>` | JobMybatisAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/JobMybatisAutoConfiguration.java:77 |
| `clusterMapper` | `org.mybatis.spring.mapper.MapperFactoryBean<com.chua.starter.job.mybatis.store.ClusterMapper>` | JobMybatisAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/JobMybatisAutoConfiguration.java:90 |
| `mybatisJobLogRepository` | `JobLogRepository` | JobMybatisAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/JobMybatisAutoConfiguration.java:105 |
| `mybatisJobRepository` | `JobRepository` | JobMybatisAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/JobMybatisAutoConfiguration.java:119 |
| `mybatisJobLogSink` | `JobLogSink` | JobMybatisAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/JobMybatisAutoConfiguration.java:134 |
| `mysqlLeaderElectionResolver` | `com.chua.starter.job.support.cluster.LeaderElectionResolver` | JobMybatisAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/JobMybatisAutoConfiguration.java:171 |
| `redisLeaderElectionResolver` | `LeaderElectionResolver` | JobRedisAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/redis/JobRedisAutoConfiguration.java:33 |
| `jobNodeId` | `String` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:92 |
| `jobTaskScheduler` | `TaskScheduler` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:107 |
| `jobScheduledAnnotationScanner` | `ScheduledAnnotationScanner` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:127 |
| `jobHandlerFactory` | `JobHandlerFactory` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:138 |
| `jobAnnotationScanner` | `JobAnnotationScanner` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:148 |
| `jobSyncBus` | `JobSyncBus` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:158 |
| `jobOperator` | `JobOperator` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:175 |
| `jobGovernanceService` | `JobGovernanceService` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:195 |
| `jobManageController` | `JobManageController` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:221 |
| `emptyJobLogRepository` | `JobLogRepository` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:235 |
| `inMemoryJobRepository` | `JobRepository` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:246 |
| `jobLeaderElector` | `LeaderElector` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:257 |
| `stdoutJobLogSink` | `JobLogSink` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:267 |
| `inMemoryLeaderElectionResolver` | `com.chua.starter.job.support.cluster.LeaderElectionResolver` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:283 |
| `jobSyncServer` | `SyncServer` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:320 |
| `jobSchedulerSyncBinder` | `SchedulerSyncBinder` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:383 |
| `jobGlueSyncService` | `GlueSyncService` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:403 |
| `remoteHandlerRegistry` | `RemoteHandlerRegistry` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:418 |
| `jobLeaderLoop` | `JobLeaderLoop` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:442 |
| `jobClusterElectionHeartbeat` | `com.chua.starter.job.support.cluster.ClusterElectionHeartbeat` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:470 |
| `jobSyncClient` | `SyncClient` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:497 |
| `jobExecutorSyncBinder` | `ExecutorSyncBinder` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:573 |
| `jobExecutor` | `JobExecutor` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:593 |
| `jobTaskAdapter` | `JobTaskAdapter` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:620 |
| `jobSingleLeaderLoop` | `JobLeaderLoop` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:661 |
| `jobSingleClusterHeartbeat` | `com.chua.starter.job.support.cluster.ClusterElectionHeartbeat` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:698 |
| `jobSingleExecutor` | `JobExecutor` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:726 |
| `jobSingleLogBinder` | `LocalJobLogBinder` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:756 |
| `jobSampleSeeder` | `JobSampleSeeder` | JobAutoConfiguration | — | spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:773 |

共 **37** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
