package com.chua.starter.logger.opentelemetry;

import com.chua.opentelemetry.support.client.OpenTelemetryClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Logger OTel 桥接配置与客户端装配门户测试。
 * <p>
 * 被测能力挂在桥模块门户 {@code LoggerOpenTelemetryAutoConfiguration} 上：
 * {@code plugin.logger.opentelemetry.*} 绑定后，端点为空时客户端保持本地内存查询，
 * 填写端点时客户端进入传输模式（{@code locallyQueryable=false}）。
 * 不启动完整 Spring 上下文、不 mock 桥接逻辑。
 * </p>
 *
 * @author CH
 * @since 4.0.0.51
 */
class LoggerOpenTelemetryBridgeTest {

    @AfterEach
    void tearDown() {
        com.chua.opentelemetry.support.client.OpenTelemetryClientHolder.unregister(null);
    }

    @Test
    void bindsLoggerOtelPrefix() {
        LoggerOpenTelemetryProperties properties = bind(Map.of(
                "plugin.logger.opentelemetry.service-name", "demo-service",
                "plugin.logger.opentelemetry.endpoint", "http://oap:4318",
                "plugin.logger.opentelemetry.connector", "skywalking-10",
                "plugin.logger.opentelemetry.instrument-http", "false",
                "plugin.logger.opentelemetry.ignore-paths[0]", "/health"));

        assertEquals("demo-service", properties.getServiceName());
        assertEquals("http://oap:4318", properties.getEndpoint());
        assertEquals("skywalking-10", properties.getConnector());
        assertFalse(properties.isInstrumentHttp());
        assertEquals("/health", properties.getIgnorePaths().get(0));
        assertTrue(properties.isEnabled());
    }

    @Test
    void buildsLocalClientWhenEndpointBlank() {
        LoggerOpenTelemetryProperties properties = new LoggerOpenTelemetryProperties();
        properties.setServiceName("bridge-test");

        try (OpenTelemetryClient client = new LoggerOpenTelemetryAutoConfiguration()
                .loggerOpenTelemetryClient(properties)) {
            assertNotNull(client, "端点为空也应装配出客户端Bean");
            assertTrue(client.locallyQueryable(), "端点为空时应为本地内存查询模式");
        }
    }

    @Test
    void buildsExportingClientWhenEndpointSet() {
        LoggerOpenTelemetryProperties properties = new LoggerOpenTelemetryProperties();
        properties.setServiceName("bridge-test");
        properties.setEndpoint("http://127.0.0.1:4318");
        properties.setPublicKey("user-bridge");
        properties.setSecretKey("pass-bridge");
        properties.setCompression("gzip");
        properties.setConnector("skywalking-11.0");

        try (OpenTelemetryClient client = new LoggerOpenTelemetryAutoConfiguration()
                .loggerOpenTelemetryClient(properties)) {
            assertNotNull(client);
            assertFalse(client.locallyQueryable(), "填写端点后应进入传输模式（本地不可查）");
            // 完整 setting 必须透传给客户端：日志桥靠它拿认证/连接器/压缩，
            // 只给 spanProcessor 时桥只能退回裸端点，与 Span 分叉。
            var setting = client.getOtlpSetting();
            assertNotNull(setting, "装配必须把完整 OtlpSetting 透传给客户端");
            assertEquals("http://127.0.0.1:4318", setting.endpoint());
            assertEquals("user-bridge", setting.publicKey(), "认证用户名必须透传到日志桥那份 setting");
            assertEquals("gzip", setting.compression(), "压缩配置必须透传");
            assertEquals("skywalking-11.0", setting.connector(), "连接器必须透传到日志桥那份 setting");
        }
    }

    private static LoggerOpenTelemetryProperties bind(Map<String, Object> values) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", values));
        return Binder.get(environment)
                .bind("plugin.logger.opentelemetry", LoggerOpenTelemetryProperties.class)
                .orElseGet(LoggerOpenTelemetryProperties::new);
    }
}
