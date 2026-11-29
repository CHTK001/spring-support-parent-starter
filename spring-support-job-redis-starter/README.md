# 任务调度 Redis 选主扩展

本模块提供 `LeaderElectionResolver` 的 `redis` 实现，完整包含调度契约和 Redis 客户端依赖。宿主按需引入本模块，或通过现有 OSGi 安装机制提供实现，再设置 `plugin.job.cluster.resolver=redis`。不安装时调度核心保留原数据库默认实现与缺实现回退。

实现通过本模块的 `META-INF/extensions` 索引注册，Java 包为 `com.chua.starter.job.redis`。租约键仍为 `job:leader:<命名空间>`，抢占、续期、释放和 Redis 故障处理保持原实现；同一集群的所有节点必须选择同一种选主存储。

本轮仅验证源码迁移、SPI 资源登记和离线编译。Redis 真链路与 OSGi 安装后的活体选主未实测。
