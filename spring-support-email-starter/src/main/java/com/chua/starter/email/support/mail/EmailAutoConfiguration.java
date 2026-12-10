package com.chua.starter.email.support.mail;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FullyQualifiedAnnotationBeanNameGenerator;

/**
 * 邮件域自动装配。
 *
 * <p>宿主只扫自己的包（如 monitor 的 {@code com.chua.starter.monitor.host}），业务模块一律经
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports} 注册。
 * 本类负责把邮件域的端点与服务纳入容器：</p>
 *
 * <ul>
 *   <li>{@code MailboxController}：{@code /api/accounts/{accountId}/mailbox/**} 收 / 发信箱；</li>
 *   <li>{@code TempMailController}：临时邮箱领取 / 列表 / 销毁；</li>
 *   <li>{@code MailboxService} 与各 {@code AccountInboxProvider} 实现（SPI 索引登记）。</li>
 * </ul>
 *
 * <p><b>依赖降级</b>：账号与凭据经 {@link MailboxCredentialResolver} 契约取得，宿主未装配实现时
 * 邮件端点整体不可用而不是启动失败；发送日志与账号选择同为可选契约。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@AutoConfiguration
@ComponentScan(basePackages = "com.chua.starter.email.support.mail",
        nameGenerator = FullyQualifiedAnnotationBeanNameGenerator.class)
public class EmailAutoConfiguration {
}
