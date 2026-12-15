package com.chua.starter.logger.arthas;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Logger 的 Arthas 桥配置（前缀 {@code plugin.logger.arthas}）。
 *
 * <p>本桥只服务宿主本进程：attach 当前 JVM 的 Arthas 4，经 telnet 取受限诊断输出，
 * 转成链路数据（{@code OtnlEngine=arthas}）与集成日志事件（落 Logger 存储）。
 * 远程项目的 attach/SSH 执行仍由 API 层 server 模块承担，本桥不碰项目台账。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Data
@ConfigurationProperties(prefix = "plugin.logger.arthas")
public class LoggerArthasProperties {

    /**
     * 是否装配 Arthas 桥；false 时本模块零装配
     */
    private boolean enabled = true;

    /**
     * 是否在启动时 attach 当前 JVM（Arthas 4 本进程挂载）；已用 {@code -javaagent} 或
     * 外部 arthas-boot 挂载时应保持 false，本桥只连 telnet 取数。
     */
    private boolean attachOnStartup = false;

    /**
     * attach 时传给 Arthas 的 telnet 端口；0 表示让 Arthas 随机选端口（端口会写进其日志，
     * 本桥此时无法自动发现，应显式写死端口或保持 attachOnStartup=false 走外部挂载）。
     */
    private int telnetPort = 3658;

    /**
     * 本进程 telnet 地址，通常为回环；数据面只在本机进程内取数，不对外暴露任意命令端点。
     */
    private String host = "127.0.0.1";

    /**
     * 服务名：链路与日志事件的 app/服务名；空则回落 spring.application.name，再回落 unknown。
     */
    private String serviceName;

    /**
     * 单次 telnet 诊断的连接与读取总预算（毫秒）；与采样期限共同收口输出上限。
     */
    private long timeoutMs = 20_000L;

    /**
     * 单次诊断最多采样次数（1~5，与 server 侧受限诊断同口径）
     */
    private int maxSamples = 3;

    /**
     * 单次诊断采样期限（秒，1~15）
     */
    private int timeoutSeconds = 10;

    /**
     * 单次诊断输出字符上限；超出截断并标记，避免大输出压垮 Logger 存储。
     */
    private int maxOutputChars = 48 * 1024;

    /**
     * 链路环形缓冲上限（条）；只保留最近的受限诊断链路，避免常驻内存无限增长。
     */
    private int maxTraces = 200;

    /**
     * 拒绝诊断的类名前缀（JDK 类与框架内部类默认拒绝，与 server 侧口径一致）。
     */
    private List<String> deniedClassPrefixes = new ArrayList<>(List.of("java.", "javax.", "jdk.", "sun.", "com.sun."));
}
