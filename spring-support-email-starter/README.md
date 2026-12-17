# spring-support-email-starter

邮件域完整能力：IMAP/POP3 收件、MIME 附件与内联图、草稿/移动/标星/原文导出、临时邮箱与 `MailboxService` 编排；账号凭据经契约与 account 解耦。本模块属 parent 层，不依赖任何 API 模块——它不认识 `SysAccount`/`ApiException`，账号与凭据一律经 `MailboxCredentialResolver` 契约取（account 侧实现），错误经 `MailboxException` 由上层翻译。

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-email-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

## 1. 架构与边界

- **装配入口**：`EmailAutoConfiguration`（`@AutoConfiguration` + `@ComponentScan("com.chua.starter.email.support.mail")`，类级无开关）。引依赖即装配收件箱与临时邮箱控制器；真正能否收信取决于宿主是否提供 `MailboxCredentialResolver` 实现（见 §2）与各 Provider 的 SPI 注册。
- **凭据契约（本模块定义、宿主实现）**：`MailboxCredentialResolver`（`find/list/resolveDefault/secret` 及可选 `create/delete/secretRef*`）+ `MailboxAccountView`（账号视图）+ `MailboxException`（业务码）+ `MailboxResult`（`{success,data,msg}` 信封）+ `MailboxAccountSelection`（账号选择）+ `MailboxSendLogSink`（发送日志落库回 sink，落库归 message）。宿主未提供解析器时相关端点走明确失败语义，不伪造收件。
- **SPI 提供**：`AccountInboxProvider` 的 5 个邮件实现（`EmailInboxProvider` IMAP、`EmailPop3InboxProvider` POP3、`TempMailInboxProvider`、`GuerrillaMailInboxProvider`、`TempMailIoInboxProvider`）经本模块 `META-INF/extensions` 索引登记；注意索引文件名必须等于接口当前 FQN，跨包实现漏登记即静默无端点。
- **不归属本模块**：账号台账与启停（account）、真实 SMTP 发送器（`spring-support-mail-starter` 的 `MailService` 默认实现）、模板/站内信发送编排（message）。本模块的发送走 `MailService` 契约，落库经 `MailboxSendLogSink` 回调。
- **短信两种发送方式**：`POST /send` 的 `MailboxSendRequest.mode` = `template`（模板 ID）或 `content`（自有内容），留空自动判断；两者都支持 `${var}` / `{{var}}` 占位符，正文渲染与模板参数渲染由 `sms` 通道统一处理（口径见 `utils-support-sms-starter`）。

```mermaid
flowchart LR
    host["宿主实现<br/>MailboxCredentialResolver"] --> svc["MailboxService 编排"]
    spi["AccountInboxProvider ×5（SPI）"] --> svc
    svc --> ctrl["MailboxController / TempMailController / MailboxUnifiedController"]
    svc --> mail["MailService 契约<br/>（mail-starter 默认实现）"]
    svc --> sink["MailboxSendLogSink 回调<br/>（message 侧落库）"]
```

## 2. 装配条件与降级

| 条件 | 不满足时的行为 |
|---|---|
| 宿主无 `MailboxCredentialResolver` 实现 | 收件箱端点按契约失败语义返回（明确报错，不空转假成功）；临时邮箱自建账号链路另行核对 |
| 对应 `AccountInboxProvider` 未在 SPI 索引登记或未装配 | 该 kind 无收件实现，`sendable(kind)` 为假，统一页据此降级 |
| 无 `MailService` 契约实现（未装 mail-starter 且宿主未自建） | 发送路径按缺失处理，不伪造发送结果 |

## 3. HTTP 端点

类级路径与控制器如下（返回 `MailboxResult` 信封；`raw`/附件为二进制流端点）：

| 控制器 | 路径 | 端点 |
|---|---|---|
| `MailboxController` | `/api/accounts/{accountId}/mailbox` | `GET` 概览；`GET /messages` 列表（`MailboxQuery`）；`GET /messages/{messageId}` 详情；`POST /messages/{id}/seen` 标记已读；`POST /messages/{id}/delete` 删除；`POST /messages/{id}/move` 移动文件夹；`POST /messages/{id}/flagged` 标星切换；`POST /draft` 保存草稿；`GET /messages/{id}/raw` 原文导出；`GET /messages/{id}/attachments/{index}` 附件下载；`POST /send` 发送 |
| `MailboxUnifiedController` | `/api/mailbox-unified` | `GET /messages` 跨账号统一列表（`MailboxUnifiedPage`） |
| `TempMailController` | `/api/accounts/temp-mail` | `POST` 建临时邮箱；`GET` 列表；`GET /providers` 可用提供方；`DELETE /{accountId}` 注销（`claim/destroy` 经契约回宿主建号/删号，不直写账号表） |

## 4. 编排门面（`MailboxService`，业务注入面）

`overview / messages / messagesInternal / unifiedMessages / message / markSeen / delete / attachment / move / setFlagged / raw / saveDraft / send / sendByKind / defaultAccount / sendable / mailProbeTarget`，外加 `smsPush / mailPush`（拼 `MessagePush` 供上层分发）。收件实现按 kind 经 `ServiceProvider` 取 `AccountInboxProvider`（SPI 名统一大写，见源码 L1035 注记）；需要新收件通道时按该 SPI 新增实现并登记索引，不要在本模块复制第二套收件逻辑（R4）。

## 5. 能力矩阵

| 功能 | 状态 | 依据 |
|---|---|---|
| 配置开关 | 支持 | 无独立总开关，随宿主装配生效（`EmailAutoConfiguration` 类级无条件 + 组件扫描）；可用性另取决于 `MailboxCredentialResolver` 实现与 SPI 登记（见 §2） |
| HTTP 端点 | 支持 | `/api/accounts/{accountId}/mailbox`、`/api/accounts/temp-mail`、`/api/mailbox-unified` 三控制器全集（见 §3） |
| SPI 提供（索引文件 mail×5） | 支持 | `AccountInboxProvider` 五实现索引登记，按名/默认取用（见 §1） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 装配条件 | 不配置时 |
|---|---|---|
| （无总开关） | `EmailAutoConfiguration` 无条件 `@AutoConfiguration` + 组件扫描（类级无 `@ConditionalOnProperty`） | 随宿主装配生效；收件可用性另核对解析器实现与 SPI 索引（见 §2） |

## HTTP 端点

| 控制器 | 路径 |
|---|---|
| MailboxController,TempMailController,MailboxUnifiedController | /api/accounts/{accountId}/mailbox,/api/accounts/temp-mail,/api/mailbox-unified |

## SPI

| SPI 接口 | 别名 | 实现类 | 状态 |
| --- | --- | --- | --- |
| mail | - | EmailInboxProvider | 支持 |
| mail | - | EmailPop3InboxProvider | 支持 |
| mail | - | TempMailInboxProvider | 支持 |
| mail | - | GuerrillaMailInboxProvider | 支持 |
| mail | - | TempMailIoInboxProvider | 支持 |

模块级上下文见 [docs/MODULE.md](docs/MODULE.md)。
