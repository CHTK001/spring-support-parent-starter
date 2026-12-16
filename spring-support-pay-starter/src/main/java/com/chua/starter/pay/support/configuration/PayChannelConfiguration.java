package com.chua.starter.pay.support.configuration;

import com.chua.starter.pay.support.PaymentChannelFacade;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 支付门面装配：只注册一个无状态门面 Bean，不扫描渠道实现、不建表、不起定时任务。
 *
 * @author CH
 * @since 4.0.0.51
 */
@AutoConfiguration
public class PayChannelConfiguration {

    /**
     * 支付通道门面。
     *
     * @return 门面实例
     */
    @Bean
    @ConditionalOnMissingBean
    public PaymentChannelFacade paymentChannelFacade() {
        return new PaymentChannelFacade();
    }
}
