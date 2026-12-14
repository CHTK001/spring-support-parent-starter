package com.chua.starter.common.support.api.codec;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Codec 算法只读管理端点装配（{@code plugin.codec.manage.enable}，默认开启）。
 *
 * <p>仅当宿主类路径上有 utils 层 {@link com.chua.common.support.lang.algorithm.crypto.CodecCapabilityRegistry}
 * 时注册端点；关闭时端点整体不注册、零副作用。不写任何表、不读配置密钥落盘。</p>
 */
@Configuration(proxyBeanMethods = false)
@AutoConfiguration
@ConditionalOnClass(name = "com.chua.common.support.lang.algorithm.crypto.CodecCapabilityRegistry")
@ConditionalOnProperty(prefix = "plugin.codec.manage", name = "enable", matchIfMissing = true)
public class CodecCapabilityAutoConfiguration {

    /**
     * Codec 只读管理端点（{@code /v2/codec/**}）。
     *
     * @return 控制器
     */
    @Bean
    @ConditionalOnMissingBean(CodecCapabilityController.class)
    public CodecCapabilityController codecCapabilityController() {
        return new CodecCapabilityController();
    }
}
