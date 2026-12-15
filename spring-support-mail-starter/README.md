# SMTP 邮件服务

独立安装 `com.chua:spring-support-mail-starter` 后，使用 `spring.mail.*` 配置真实 SMTP 发送器。Boot 邮件自动配置完成后，本模块在存在 `JavaMailSender` 且宿主未自定义 `MailService` 时注册默认实现。`spring-support-common-starter` 仅提供 `MailService` 契约，不携带 JavaMail 实现。未安装本模块或未配置发送器时不提供邮件服务；消费方通过 `ObjectProvider<MailService>` 处理能力缺失，不返回虚假的发送成功。支持文本邮件、HTML 与附件、通知邮件。发件人沿用 `spring.mail.from` JVM 系统属性的既有取值规则；网络发送能力须由部署环境另行验证。

## 1. 装配口径（有条件默认实现）

- **唯一 Bean**：`MailAutoConfiguration#mailService(JavaMailSender)`，双条件才注册：`@ConditionalOnBean(JavaMailSender.class)`（Boot 的 `MailSenderAutoConfiguration` 已建出发送器）**且** `@ConditionalOnMissingBean(MailService.class)`（宿主未自建同名 Bean）。类级 `@AutoConfiguration(afterName="org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration")` 保证排在 Boot 邮件配置之后。
- **无独立总开关**：本模块没有 `plugin.mail.*` 之类的启停键。装或不装只取决于上面两个条件——未配置 SMTP（无 `JavaMailSender`）时零 Bean、零副作用；宿主自建 `MailService` 时本模块默认实现自动退让，不冲突、不覆盖。
- **消费方口径**：业务代码注入契约 `com.chua.starter.common.support.service.MailService`（由 common-starter 提供），不要直接依赖本模块的 `JavaMailService` 实现类；未装配时用 `ObjectProvider<MailService>` 取空走“邮件未启用”分支，不要伪造发送成功。

```mermaid
flowchart LR
    boot["Boot MailSenderAutoConfiguration<br/>spring.mail.* → JavaMailSender"] --> cond{"容器里有 JavaMailSender<br/>且无 MailService？"}
    cond -->|"是"| bean["MailAutoConfiguration<br/>注册 JavaMailService"]
    cond -->|"否"| skip["不注册（宿主自建或未配 SMTP）"]
    bean --> biz["业务注入 MailService 契约"]
```

## 2. 配置（`spring.mail.*`，Boot 既有口径）

本模块不新增配置前缀；发送器参数全部沿用 Spring Boot `spring.mail.*`（示例为常用子集，完整键以 Boot 文档为准）：

```yaml
spring:
  mail:
    host: smtp.example.com
    port: 587
    username: ${MAIL_USERNAME:}
    password: ${MAIL_PASSWORD:}
    properties:
      mail:
        smtp:
          auth: true
          starttls:
            enable: true
    # 发件人走 JVM 系统属性 spring.mail.from 的既有取值规则（见契约实现），不要在此模块另配发件人键后期待生效
```

凭据一律走环境变量/配置中心注入，不要把明文口令提交进仓库或 YAML。

## 3. 能力范围

- 文本邮件、HTML 邮件、附件发送与通知邮件（实现见 `JavaMailService`，契约见 common 的 `MailService`）。
- 本模块无 Controller、无定时任务、无表迁移；宿主副作用只有一个条件 Bean。
- 不负责：收件（IMAP/POP3/MIME 收件箱归 `spring-support-email-starter`）、模板渲染业务（由调用方拼装正文后传入）、发送回执台账（业务侧自理）。

## 能力矩阵

| 功能 | 状态 | 依据 |
|---|---|---|
| 配置开关 | 支持 | 无独立总开关；条件装配双门控（`@ConditionalOnBean(JavaMailSender)` + `@ConditionalOnMissingBean(MailService)`，`MailAutoConfiguration` L26-27），详见下开关表 |
| HTTP 端点 | 不支持 | 本模块无控制器（纯服务装配，发送入口在业务侧） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 `@Spi` 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 装配条件 | 不配置时 |
|---|---|---|
| （无独立开关） | `@ConditionalOnBean(JavaMailSender.class)` 且 `@ConditionalOnMissingBean(MailService.class)`（`MailAutoConfiguration#mailService`），类级排在 Boot 邮件自动配置之后 | 无 `JavaMailSender` 或宿主已自建 `MailService` 时不注册；未配 `spring.mail.*` 即无发送器、自然不装配 |
