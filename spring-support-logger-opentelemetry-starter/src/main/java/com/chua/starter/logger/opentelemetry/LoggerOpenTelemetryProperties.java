package com.chua.starter.logger.opentelemetry;

import com.chua.opentelemetry.support.otlp.OtlpSetting;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Logger 的 OpenTelemetry 配置（前缀 {@code plugin.logger.opentelemetry}）。
 *
 * <p>两种运行形态：只装配 SDK 不填 {@code endpoint} 时 Span 留在进程内存，供
 * {@code OtnlEngine} 本地查询；填写 {@code endpoint} 后改用 OTLP/HTTP 批量外发，
 * 本地内存查询关闭，读侧改用接收端的 APM 实现。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Data
@ConfigurationProperties(prefix = "plugin.logger.opentelemetry")
public class LoggerOpenTelemetryProperties {

    /**
     * 是否装配 OpenTelemetry 客户端；false 时本模块零装配
     */
    private boolean enabled = true;

    /**
     * 服务名，写入 SDK 资源
     */
    private String serviceName = "unknown-service";

    /**
     * 采样策略：{@code always_on} / {@code always_off} / {@code parent_based} / {@code trace_id_ratio}
     */
    private String sampler = "always_on";

    /**
     * 采样概率，仅 {@code trace_id_ratio} 有效
     */
    private double ratio = 1.0;

    /**
     * OTLP/HTTP 基础地址或完整 traces 地址；留空表示不外发
     */
    private String endpoint;

    /**
     * Basic 认证用户名
     */
    private String publicKey;

    /**
     * Basic 认证口令
     */
    private String secretKey;

    /**
     * 压缩方式：{@code gzip} 或空
     */
    private String compression;

    /**
     * 单次导出超时毫秒
     */
    private long timeoutMs = OtlpSetting.DEFAULT_TIMEOUT;

    /**
     * 传输连接器 SPI 名：{@code http}（默认）/ {@code skywalking-11.0} / {@code skywalking-10}
     */
    private String connector = "http";

    /**
     * 是否为 HTTP 请求生成 server Span；关闭后只有业务代码手动建的 Span
     */
    private boolean instrumentHttp = true;

    /**
     * 不埋点的路径前缀（默认跳过 actuator）
     */
    private List<String> ignorePaths = new ArrayList<>(List.of("/actuator"));
}
