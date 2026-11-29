# AI 独立部署宿主

本模块只负责启动与部署装配，业务来自 `spring-support-ai-starter`，四组只读诊断来自 `spring-support-ai-actuator-starter`。容器、Swagger 运行时与 MySQL 驱动由本宿主选择。

主类为 `com.chua.starter.aiapplication.AiStarterApplication`。启动时仍显式导入 `ai-starter.yml`，命令行参数和 JVM 系统属性优先级保持不变；默认端口保持 8787。配置文件不命名为 `application.yml`，避免其他宿主误加载。

构建独立可执行包选择本模块，使用 `-Dspring-boot.repackage.skip=false`，产物为 `spring-support-ai-application-starter-4.0.0.51-exec.jar`。其他部署壳依赖 AI 业务时仍选择核心；需要诊断端点时选择诊断扩展，均无需依赖本启动宿主。
