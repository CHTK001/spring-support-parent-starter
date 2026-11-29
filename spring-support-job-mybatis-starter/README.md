# 任务调度持久化扩展

本模块完整提供任务台账、执行日志查询与写入、数据库行锁选主、数据库扫描缓存、三个 Mapper 和 `db/init` 初始化资源。宿主需要数据库调度能力时引入 `spring-support-job-mybatis-starter`，由它传递调度核心和完整 ORM／数据源路由适配；数据库驱动由部署壳选择。

自动配置先于调度核心注册，实现类位于 `com.chua.starter.job.mybatis`。已有同类型 Bean 仍优先。原有三个 `MapperFactoryBean` 注册方式、日志文件组合、异步开关、任务分组及选主 SPI 尝试顺序保持；未安装本扩展时核心按契约缺失注册内存任务仓库、控制台日志和进程内选主。

`plugin.job.enable=false` 同时关闭核心和本扩展装配。Redis 选主由独立 `spring-support-job-redis-starter` 提供，显式配置 `plugin.job.cluster.resolver=redis` 后生效；同一集群的全部节点必须采用同一种租约存储。

验证证据及未实测范围统一记录在集中依赖治理报告中；离线编译不能替代数据库、Redis 或调度服务的真实链路验证。
