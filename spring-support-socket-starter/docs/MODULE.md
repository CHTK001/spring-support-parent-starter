模块：spring-support-socket-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-socket-starter｜构建：pom.xml｜最后更新：2026-12-15

## 1. 模块说明

- 一句话定位：Socket 统一契约、装配与 SPI 发现层；内置 NDJSON 传输与 `socket-bean` 消息渠道适配，其余协议由实现模块提供。
- 依赖方向：上游（本模块依赖 `spring-support-common-starter`、`spring-support-discovery-starter`）／下游（依赖本模块的实现模块与业务宿主）
- 边界：归属本模块的是会话模型、模板装配、事件分发与传输适配；不归属通知模板、站内信台账与发送编排（归 `spring-api-support-common-message-starter`），不归属进程间消息分发（归 utils `DispatcherProvider`）（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：`SocketSessionTemplate` 供业务注入直发；`MessagePush` 的 `socket`/`socket-bean` 渠道供消息模块消费；实例发现经统一发现服务注册存活地址。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 1 处 ConditionalOnProperty） | 支持 | `plugin.socket.enable`（核心三 Bean + NDJSON，`havingValue="true"` + `matchIfMissing=true`，详见模块 README 开关表） |
| HTTP 端点 | 支持 | `NdjsonSocketController`：POST /ndjson/connect、GET /ndjson/status、POST /ndjson/bind、POST /ndjson/disconnect |
| SPI 提供（索引文件 spi×1) | 支持 | META-INF/extensions 索登记，按名/默认取用（`SocketProvider` 的 `ndjson`） |
| 统一会话模板 | 支持 | `SocketConfiguration` + `SocketSessionTemplate`（广播/定向/对象/二进制） |
| 消息渠道适配（socket-bean） | 支持 | `SocketBeanMessagePush` + MessagePush 索引；18170 渠道列表含 SOCKET-BEAN（2026-12-15） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| com.chua.socket.support.spi.SocketProvider | ndjson | com.chua.socket.support.ndjson.NdjsonSocketProvider | spring-support-socket-starter | 支持 | 索引文件 META-INF/extensions/com.chua.socket.support.spi.SocketProvider（本模块内置） |
| com.chua.common.support.task.message.MessagePush | socket-bean / socket | com.chua.socket.support.push.SocketBeanMessagePush | spring-support-socket-starter | 支持 | 索引文件 META-INF/extensions/com.chua.common.support.task.message.MessagePush；借宿主 SocketSessionTemplate Bean 投递（2026-12-15）|

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）

## 5. 任务：进行中

- ~~socket-bean 消息推送适配：`MessagePush` 的 socket 渠道实现迁入本模块，借宿主 `SocketSessionTemplate` Bean 推送~~（2026-12-15，证据：`SocketBeanMessagePush` 编译 EXIT=0、18170 渠道列表含 SOCKET-BEAN，提交 `639326df2`）
- ~~Hook 真实投递与强制下线确认执行复验~~（2026-12-15，证据：Hook POST 命中且 HMAC 正确、强制下线请求 200 且第二会话权限接口 403，报告 `04-系统/系统管理与IP归属验收`）
- ~~README/docs 完善与删除子类实现矩阵：补完整用法、删 §3.1 与取舍实现表、同步模块文档~~（2026-12-15，证据：`gen-module-docs.ps1 -Verify pass=578 fail=0 missing=0`、socket-starter compile EXIT=0、清单表残留 grep 为 0，提交 `3ee952932`）
- ~~starter 默认开启与双端 MessagePush 支撑~~（2026-12-15，证据：后端 compile EXIT=0、前端 core vue-tsc TSC_EXIT=0、README/module 文档缺省口径已同步、sync 提交 `d149c64e4` 带入前端门户）
- ~~其余开关全量对齐：SSE 控制器与 websocket 模块总开关缺省开启，能力位/预留字段保持原默认~~（2026-12-15，证据：sse/websocket 两模块 compile EXIT=0、README 旧口径 grep 清零）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：消息通知渠道 `socket-bean` 在本模块（借宿主 `SocketSessionTemplate` 投递）；站内信业务仍归 message 模块，本模块只做传输适配。
- 易踩坑：SPI 索引与注解双名会各注册一条定义（渠道列表重复），只登记一行别名即可；无参构造 + 发送时借 Bean，未开启 Socket 时返回失败不抛异常。
- 最近一次大任务结论：2026-12-15 socket-bean 适配上线（18170 渠道列表含 SOCKET-BEAN，Hook 真实投递 HMAC 命中）。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
