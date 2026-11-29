package com.chua.starter.server.support.ai;

import com.chua.starter.common.support.ai.ChatClientCatalog;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 发布管理 AI 能力装配。
 *
 * <p>只消费 common 的只读目录契约，通过延迟取用判断能力是否可用。
 * 未提供目录 Bean 时能力探测返回不可用，不依赖实现类名或 Bean 注册顺序。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Configuration
public class ReleaseAiConfiguration {

    /**
     * 注册 AI 能力门面。
     *
     * @param registryProvider 只读对话目录提供者
     * @return 能力门面
     */
    @Bean
    @ConditionalOnMissingBean(ReleaseAiCapability.class)
    public ReleaseAiCapability releaseAiCapability(ObjectProvider<ChatClientCatalog> registryProvider) {
        return new RegistryReleaseAiCapability(registryProvider);
    }
}
