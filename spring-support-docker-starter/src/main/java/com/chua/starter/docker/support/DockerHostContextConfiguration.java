/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  lombok.Generated
 *  org.slf4j.Logger
 *  org.slf4j.LoggerFactory
 *  org.springframework.boot.autoconfigure.AutoConfiguration
 *  org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
 *  org.springframework.boot.context.properties.EnableConfigurationProperties
 *  org.springframework.context.annotation.Bean
 */
package com.chua.starter.docker.support;

import com.chua.starter.docker.support.DockerHostContextCodec;
import com.chua.starter.docker.support.DockerHostContextProperties;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@EnableConfigurationProperties(value={DockerHostContextProperties.class})
public class DockerHostContextConfiguration {
    @Generated
    private static final Logger log = LoggerFactory.getLogger(DockerHostContextConfiguration.class);

    @Bean
    @ConditionalOnMissingBean
    public DockerHostContextCodec dockerHostContextCodec(DockerHostContextProperties properties) {
        String key = properties.getKey();
        if (key == null || key.isBlank()) {
            log.warn("[docker] \u672a\u914d\u7f6e plugin.docker.host-context.key\uff0c\u4f7f\u7528\u8fdb\u7a0b\u5185\u968f\u673a\u5bc6\u94a5\uff1b\u591a\u5b9e\u4f8b\u90e8\u7f72\u65f6\u7b7e\u53d1\u65b9\u4e0e\u6d88\u8d39\u65b9\u5c06\u65e0\u6cd5\u4e92\u901a\uff0c\u8bf7\u663e\u5f0f\u914d\u7f6e\u540c\u4e00 Base64 32 \u5b57\u8282\u5bc6\u94a5");
        } else {
            log.info("[docker] \u4e3b\u673a\u4e0a\u4e0b\u6587\u5bc6\u94a5\u6307\u7eb9 {}", (Object)DockerHostContextCodec.keyFingerprint(key));
        }
        return DockerHostContextCodec.fromBase64Key(key, properties.getTokenTtlSeconds());
    }
}

