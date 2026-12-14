# spring-support-email-starter

邮件域完整能力：IMAP/POP3 收件、MIME 附件与内联图、草稿/移动/标星/原文导出、临时邮箱与 `MailboxService` 编排；账号凭据经契约与 account 解耦。

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-email-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```
## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关 | — | 无独立总开关，随宿主装配生效（细节见模块 README） |
| HTTP 端点 | 支持 | /api/accounts/{accountId}/mailbox,/api/accounts/temp-mail |
| SPI 提供（索引文件 mail×5) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| （无） | 无独立开关 |

## HTTP 端点

| 控制器 | 路径 |
| --- | --- |
| MailboxController,TempMailController | /api/accounts/{accountId}/mailbox,/api/accounts/temp-mail |

## SPI

| SPI 接口 | 别名 | 实现类 | 状态 |
| --- | --- | --- | --- |
| mail | - | EmailInboxProvider | 支持 |
| mail | - | EmailPop3InboxProvider | 支持 |
| mail | - | TempMailInboxProvider | 支持 |
| mail | - | GuerrillaMailInboxProvider | 支持 |
| mail | - | TempMailIoInboxProvider | 支持 |

模块级上下文见 [docs/MODULE.md](docs/MODULE.md)。

