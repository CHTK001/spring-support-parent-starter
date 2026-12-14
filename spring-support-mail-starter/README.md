# SMTP 邮件服务

独立安装 `com.chua:spring-support-mail-starter` 后，使用 `spring.mail.*` 配置真实 SMTP 发送器。Boot 邮件自动配置完成后，本模块在存在 `JavaMailSender` 且宿主未自定义 `MailService` 时注册默认实现。

`spring-support-common-starter` 仅提供 `MailService` 契约，不携带 JavaMail 实现。未安装本模块或未配置发送器时不提供邮件服务；消费方通过 `ObjectProvider<MailService>` 处理能力缺失，不返回虚假的发送成功。

支持文本邮件、HTML 与附件、通知邮件。发件人沿用 `spring.mail.from` JVM 系统属性的既有取值规则；网络发送能力须由部署环境另行验证。

## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关 | — | 无独立总开关，随宿主装配生效（细节见模块 README） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| （无） | 无独立开关 |

