# AI 只读诊断扩展

引入 `spring-support-ai-actuator-starter` 会完整装入 AI 与 Actuator，提供 `ai-config`、`ai-models`、`ai-beans`、`ai-cache` 四组只读端点。仅引入 `spring-support-ai-starter` 不会注册这些端点或引入 Actuator。

开关保持 `chua.ai.actuator.enabled`（缺省开启），端点暴露仍由宿主的 `management.endpoints.web.exposure.include` 控制。自动配置在 AI 核心之后执行，同类型端点 Bean 可由宿主覆盖。

配置凭据仍脱敏，模型与客户端端点读取当前解析结果，缓存端点只读取本地 Caffeine 统计，不主动遍历 Redis。扩展不复制 AI 设置或模型业务。
