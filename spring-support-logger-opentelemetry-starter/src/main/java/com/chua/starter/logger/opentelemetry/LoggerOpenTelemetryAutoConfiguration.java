package com.chua.starter.logger.opentelemetry;

import com.chua.opentelemetry.support.client.OpenTelemetryClient;
import com.chua.opentelemetry.support.client.OpenTelemetryClientHolder;
import com.chua.opentelemetry.support.config.OpenTelemetrySampler;
import com.chua.opentelemetry.support.otlp.OtlpExporters;
import com.chua.opentelemetry.support.otlp.OtlpSetting;
import io.opentelemetry.sdk.trace.SpanProcessor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.util.Map;

/**
 * Logger 的 OpenTelemetry 装配：创建客户端并登记给 SPI 引擎。
 *
 * <p>之所以放在 logger 专属模块：logger-starter 自身不内置 OTel SDK（依赖即带入会污染所有
 * 宿主），链路装配由本模块显式引入；APM 页面的 ApmProvider 不再参与。</p>
 *
 * <p>Span 生产：本模块另有 {@code LoggerOpenTelemetryWebAutoConfiguration} 为 HTTP 请求
 * 生成 server Span；业务代码也可直接取 {@link OpenTelemetryClient} 建 Span。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@AutoConfiguration
@EnableConfigurationProperties(LoggerOpenTelemetryProperties.class)
@ConditionalOnClass(OpenTelemetryClient.class)
@ConditionalOnProperty(prefix = "plugin.logger.opentelemetry", name = "enabled", havingValue = "true", matchIfMissing = true)
public class LoggerOpenTelemetryAutoConfiguration implements DisposableBean {

    /**
     * 创建客户端：端点为空时使用内存导出器，配置端点时改用 OTLP 批量导出。
     *
     * @param properties 配置
     * @return 客户端
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public OpenTelemetryClient loggerOpenTelemetryClient(LoggerOpenTelemetryProperties properties) {
        OpenTelemetryClient.OpenTelemetryClientBuilder builder = OpenTelemetryClient.builder()
                .serviceName(properties.getServiceName())
                .sampler(OpenTelemetrySampler.of(properties.getSampler(), properties.getRatio()));
        // 同一份完整设置同时喂 Span 处理器与日志桥：只给 processor 时 spanProcessor 场景下
        // 客户端拿不到 setting，日志桥只能退回裸端点（无认证、无连接器），Span 与日志分叉。
        OtlpSetting otlpSetting = new OtlpSetting(
                properties.getEndpoint(), OtlpSetting.PROTOCOL_JSON, Map.of(),
                properties.getPublicKey(), properties.getSecretKey(),
                properties.getCompression(), properties.getTimeoutMs(), properties.getConnector());
        SpanProcessor processor = OtlpExporters.create(otlpSetting);
        builder.setting(otlpSetting);
        if (processor != null) {
            builder.spanProcessor(processor);
            log.info("[Logger-OTel] OTLP 外发已启用: endpoint={}, connector={}",
                    properties.getEndpoint(), properties.getConnector());
        } else if (properties.getEndpoint() == null || properties.getEndpoint().isBlank()) {
            log.info("[Logger-OTel] 未配置 plugin.logger.opentelemetry.endpoint，Span 仅保留在进程内存供本地查询");
        }
        OpenTelemetryClient client = builder.build();
        OpenTelemetryClientHolder.register(client);
        log.info("[Logger-OTel] 客户端初始化: {} (采样器 {}, 采样比 {})",
                properties.getServiceName(), properties.getSampler(), properties.getRatio());
        return client;
    }

    /**
     * 容器关闭时清空进程级登记，避免 SPI 引擎继续查一个已关闭的客户端。
     */
    @Override
    public void destroy() {
        OpenTelemetryClientHolder.unregister(null);
    }
}
