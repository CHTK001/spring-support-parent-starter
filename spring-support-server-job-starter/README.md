# 发布调度扩展

`spring-support-server-job-starter` 把 server 的 `ReleaseTaskScheduler` 契约接到 job 引擎。扩展完整依赖 server 与 job 核心，不访问 server 的 Mapper 或项目表。

发布项目的开关校验、启动同步、残留任务清理、定时发布、Git 轮询及发布后状态回写均由 server 实现。扩展只转换任务规格、转交执行参数、维护处理器注册并返回运行态，保持本地执行、错过不补跑和同任务禁止并发的原有策略。

自动配置顺序为 job 核心、server-job 适配、server 发布排期服务。提供自定义 `ReleaseTaskScheduler` 或 `ReleaseScheduleService` Bean 时，默认实现退让。仅引入 server 时不会带入 job 或注册发布排期服务；需要台账与日志持久化的部署壳应再选择 `spring-support-job-mybatis-starter`，Redis 选主由独立扩展提供。
