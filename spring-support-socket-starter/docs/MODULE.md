模块：spring-support-socket-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-socket-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 1 处 ConditionalOnProperty） | 支持 | enable（详见模块 README 开关表） |
| HTTP 端点 | 支持 | /ndjson,/connect |
| SPI 提供（索引文件 spi×1) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| spi | ndjson | NdjsonSocketProvider | spring-support-socket-starter | 支持 | 索引文件 META-INF/extensions/com.chua.socket.support.spi |
| com.chua.common.support.task.message.MessagePush | socket-bean / socket | com.chua.socket.support.push.SocketBeanMessagePush | spring-support-socket-starter | 支持 | 索引文件 META-INF/extensions/com.chua.common.support.task.message.MessagePush；借宿主 SocketSessionTemplate Bean 投递（2026-12-15）|

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）

## 5. 任务：进行中

- ~~socket-bean 消息推送适配：`MessagePush` 的 socket 渠道实现迁入本模块，借宿主 `SocketSessionTemplate` Bean 推送~~（2026-12-15，证据：`SocketBeanMessagePush` 编译 EXIT=0、18170 渠道列表含 SOCKET-BEAN，提交 `639326df2`）
- ~~Hook 真实投递与强制下线确认执行复验~~（2026-12-15，证据：Hook POST 命中且 HMAC 正确、强制下线请求 200 且第二会话权限接口 403，报告 `04-系统/系统管理与IP归属验收`）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：消息通知渠道 `socket-bean` 在本模块（借宿主 `SocketSessionTemplate` 投递）；站内信业务仍归 message 模块，本模块只做传输适配。
- 易踩坑：SPI 索引与注解双名会各注册一条定义（渠道列表重复），只登记一行别名即可；无参构造 + 发送时借 Bean，未开启 Socket 时返回失败不抛异常。
- 最近一次大任务结论：2026-12-15 socket-bean 适配上线（18170 渠道列表含 SOCKET-BEAN，Hook 真实投递 HMAC 命中）。
