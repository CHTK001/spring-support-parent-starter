模块：spring-support-email-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-email-starter｜构建：pom.xml｜最后更新：2026-12-17

## 1. 模块说明

- 一句话定位：邮件域完整能力：IMAP/POP3 收件、MIME 附件与内联图、草稿/移动/标星/原文导出、临时邮箱与 `MailboxService` 编排；账号凭据经契约与 account 解耦。
- 依赖方向：上游 `spring-support-common-starter`（鉴权契约、`@TokenForIgnore`）、`utils-support-email-starter`（JavaMail SMTP 发信与 IMAP/POP3）；下游 `spring-api-support-common-account-starter`（`MailboxCredentialResolver` 等契约适配器）、宿主 monitor（装配 `EmailAutoConfiguration`）。**不依赖任何 API 模块。**
- 边界：归属于本模块＝邮件域收/发/附件/草稿/临时邮箱/阅读回执；不归属＝账号与凭据（account 契约）、发送日志落库（message 的 `MailboxSendLogSink` 适配器）、站内信与短信模板（message）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` → `com.chua.starter.email.support.mail.EmailAutoConfiguration`（`@ComponentScan` 本模块包 + `MailTrackingService` Bean）。
- 协作契约（与相邻模块）：`MailboxCredentialResolver`、`MailboxAccountSelection`、`MailboxSendLogSink`、`MailboxResult` 信封；阅读回执只在本模块内闭环（像素端点 + 文件存储），不写邮件服务器。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关 | — | 无独立总开关，随宿主装配生效（细节见模块 README） |
| HTTP 端点 | 支持 | /api/accounts/{accountId}/mailbox,/api/accounts/temp-mail |
| 短信两种发送方式 | 支持 | `MailboxService.sendSms` 按 `MailboxSendRequest.mode`（template/content）组装 `MessageRequest`；`${var}`/`{{var}}` 占位符由 sms 通道统一渲染 |
| SPI 提供（索引文件 mail×5) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 已读 / 未读筛选 | 支持（代码） | `MailboxQuery.readOnly`（与 `unreadOnly` 互斥）→ `EmailInboxProvider.filteredPage` 过滤后分页；`MailboxController` / `MailboxUnifiedController` 暴露 `readOnly` 参数；`mvn -o compile` EXIT=0，待 194 部署后浏览器复验 |
| 阅读回执（追踪像素） | 支持 | `tracking` 包：`GET /mail-open/{id}.gif`（匿名、`@TokenForIgnore`、不缓存）、`GET /api/accounts/{id}/mailbox/tracking`；`plugin.email.tracking.*`（enabled 缺省 true）；发信在 HTML 尾部注入像素并返回 `tracked/trackingId/trackingUrl`。已部署 194（SHA256 `945E7768…37575`），真实链路 `receipt-api.mjs` 全 PASS（发信→0 次→像素 200→1 次）；前端回读待复验 |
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
- ~~已读筛选（服务端）~~（2026-12-17，证据：`MailboxQuery.readOnly` + `EmailInboxProvider.filteredPage` 过滤后分页、两控制器透出参数、`MailboxService.copyQuery` 透传统一聚合；`mvn -o compile -pl spring-support-email-starter` EXIT=0；直连 194 实测 `?readOnly=true` 返回 20 行且 `unread=0`）
- ~~阅读回执（追踪像素）后端~~（2026-12-17，证据：`tracking` 包 + 自动配置 Bean + 发信注入 + `MailboxSendRequest.tracking`；已部署 194（jar SHA256 `945E7768…37575`，备份 `.bak-tracking-20261217-1200`）；真实链路 `temp/mailbox-accept/receipt-api.mjs` 全 PASS——真实 SMTP 发信 `tracked=true/trackingId/trackingUrl`、回执查询 `openCount=0`、像素 `200 image/gif`、再查 `openCount=1` 并记录 firstOpenAt/ip/UA）

## 5. 任务：进行中

- 阅读回执的**前端回读**待复验（2026-12-17）：写信页「正文格式/阅读回执」与列表工具栏「阅读回执」面板已在源码实现，但 8848 当时由他会话的 dist 产物伺服（11:59 构建，早于最后前端改动），产物里没有这两项，浏览器断言未完成。
- README 按源码完善（2026-12-15 开始）：补齐无总开关的装配口径、邮箱/临时邮箱端点全集、凭据契约与 SPI 提供说明，与 `EmailAutoConfiguration` 及两控制器源码对齐；下一步：改 README 后回写 §4。
- ~~IMAP 未读最旧升序修复~~（2026-12-16，证据：`EmailInboxProvider` 的 `unreadOnly+oldestFirst` 改走 `filteredPage` 升序分页；前端单账号筛选改服务端同步取数；浏览器验收 `ENHANCE2 13/14`，单账号 `attachmentOnly/flaggedOnly/unreadOnly/oldestFirst` 真实发出且 200，截图 `64-二期增强-05-筛选带附件.png`/`66-二期增强-07-排序最旧在前.png`；仅剩无真实行时详情/快速动作未验）
- ~~统一收件箱并行聚合与超时收口~~（2026-12-16，证据：`MailboxService.unifiedMessages` 改有界并行（并发 6、单账号 15s 超时）并已部署 194（新 jar SHA256 `4E1B8739…`，备份 `.bak-unified-timeout-20261216-010905`）；直连统一端点由 27.6s 压到约 6–10s，浏览器统一同步真实 200 且进度条/骨架出现、工具栏不消失，截图 `62-二期增强-03-统一同步进度.png`/`63-二期增强-04-统一同步后.png`）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`MailboxService`（收/发编排、统一聚合）、`MailboxController`（`/api/accounts/{id}/mailbox/**`）、`MailboxUnifiedController`（`/api/mailbox-unified/messages`）、`EmailInboxProvider`（IMAP 分页与筛选）、`tracking/MailTrackingController`（`/mail-open/{id}.gif`、回执查询）、`EmailAutoConfiguration`。
- 当前有效口径：取信条件由 `MailboxQuery` 表达（folder/limit/offset/unreadOnly/readOnly/flaggedOnly/attachmentOnly/oldestFirst/preferUnread/keyword/since）；`readOnly` 与 `unreadOnly` 互斥、同传以已读为准；筛选一律「先过滤后分页」，避免首屏被挤出。发信走 `MessagePush`（email/sms），发送日志经 `MailboxSendLogSink` 异步落库（不阻塞发送）。阅读回执：仅在 HTML 正文注入，`base-url` 未配置时按当前请求推导，推不出就不注入；像素端点匿名（`@TokenForIgnore`）且不缓存。
- 易踩坑：`/api/**` 有嗅探挑战与鉴权链，任何要给邮件客户端匿名拉取的资源都必须放到别的路径（回执像素用 `/mail-open/**`）；账号更新接口是**整单回写** `config`（`existing.setConfig(input.getConfig())`），改 `config.remark` 之类字段必须带上原 config 合并，否则会清空端口/SSL 等配置；`@TokenForIgnore` 只解决鉴权，不代表绕过挑战或 CORS。
- 最近一次大任务结论：2026-12-17 补入已读筛选与阅读回执；后端编译 EXIT=0，回执与已读筛选的运行时结论需在 194 恢复后随新 jar 一次发版并用真实邮件验证（打开→计数→列表回读）。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
