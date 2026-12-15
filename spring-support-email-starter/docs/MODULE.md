模块：spring-support-email-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-email-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：邮件域完整能力：IMAP/POP3 收件、MIME 附件与内联图、草稿/移动/标星/原文导出、临时邮箱与 `MailboxService` 编排；账号凭据经契约与 account 解耦。
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关 | — | 无独立总开关，随宿主装配生效（细节见模块 README） |
| HTTP 端点 | 支持 | /api/accounts/{accountId}/mailbox,/api/accounts/temp-mail |
| SPI 提供（索引文件 mail×5) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| mail | - | EmailInboxProvider | spring-support-email-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.email.support.mail |
| mail | - | EmailPop3InboxProvider | spring-support-email-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.email.support.mail |
| mail | - | TempMailInboxProvider | spring-support-email-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.email.support.mail |
| mail | - | GuerrillaMailInboxProvider | spring-support-email-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.email.support.mail |
| mail | - | TempMailIoInboxProvider | spring-support-email-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.email.support.mail |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~P3C 逐文件深度审查修复 MailboxService 裸构造器实例化~~（2026-12-14，证据：短信推送环境构造改为 `ReflectUtils.newInstance`，受检异常回退原样保留；编码 BOM=0/UTF8=OK/FFFD=0；待模块编译输出回填）

## 5. 任务：进行中

- README 按源码完善（2026-12-15 开始）：补齐无总开关的装配口径、邮箱/临时邮箱端点全集、凭据契约与 SPI 提供说明，与 `EmailAutoConfiguration` 及两控制器源码对齐；下一步：改 README 后回写 §4。
- ~~IMAP 未读最旧升序修复~~（2026-12-16，证据：`EmailInboxProvider` 的 `unreadOnly+oldestFirst` 改走 `filteredPage` 升序分页；前端单账号筛选改服务端同步取数；浏览器验收 `ENHANCE2 13/14`，单账号 `attachmentOnly/flaggedOnly/unreadOnly/oldestFirst` 真实发出且 200，截图 `64-二期增强-05-筛选带附件.png`/`66-二期增强-07-排序最旧在前.png`；仅剩无真实行时详情/快速动作未验）
- ~~统一收件箱并行聚合与超时收口~~（2026-12-16，证据：`MailboxService.unifiedMessages` 改有界并行（并发 6、单账号 15s 超时）并已部署 194（新 jar SHA256 `4E1B8739…`，备份 `.bak-unified-timeout-20261216-010905`）；直连统一端点由 27.6s 压到约 6–10s，浏览器统一同步真实 200 且进度条/骨架出现、工具栏不消失，截图 `62-二期增强-03-统一同步进度.png`/`63-二期增强-04-统一同步后.png`）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：
- 易踩坑：
- 最近一次大任务结论：
