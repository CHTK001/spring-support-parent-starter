package com.chua.starter.email.support.mail;

import com.chua.starter.email.support.mail.tracking.MailTrackingProperties;
import com.chua.starter.email.support.mail.tracking.MailTrackingService;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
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
 *   <li>{@code MailTrackingController}：{@code /mail-open/<id>.gif} 阅读回执像素与回执查询；</li>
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
@EnableConfigurationProperties(MailTrackingProperties.class)
@ComponentScan(basePackages = "com.chua.starter.email.support.mail",
        nameGenerator = FullyQualifiedAnnotationBeanNameGenerator.class)
public class EmailAutoConfiguration {

    /**
     * 阅读回执服务（缺省开启，配置 {@code plugin.email.tracking.*}）。
     *
     * <p>不按开关条件注册：关闭开关只让服务在发信时跳过注入、像素端点不再记数，
     * 避免「关掉开关后控制器注入不到 Bean 而启动失败」。</p>
     *
     * @param properties 回执配置
     * @return 回执服务
     */
    @Bean
    public MailTrackingService mailTrackingService(MailTrackingProperties properties) {
        return new MailTrackingService(properties);
    }
}
