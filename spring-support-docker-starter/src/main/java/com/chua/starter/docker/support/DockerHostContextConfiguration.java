package com.chua.starter.docker.support;

import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@EnableConfigurationProperties({DockerHostContextProperties.class})
public class DockerHostContextConfiguration {
   @Generated
   private static final Logger log = LoggerFactory.getLogger(DockerHostContextConfiguration.class);

   @Bean
   @ConditionalOnMissingBean
   public DockerHostContextCodec dockerHostContextCodec(DockerHostContextProperties properties) {
      String key = properties.getKey();
      if (key != null && !key.isBlank()) {
         log.info("[docker] 主机上下文密钥指纹 {}", DockerHostContextCodec.keyFingerprint(key));
      } else {
         log.warn("[docker] 未配置 plugin.docker.host-context.key，使用进程内随机密钥；多实例部署时签发方与消费方将无法互通，请显式配置同一 Base64 32 字节密钥");
      }

      return DockerHostContextCodec.fromBase64Key(key, properties.getTokenTtlSeconds());
   }
}
