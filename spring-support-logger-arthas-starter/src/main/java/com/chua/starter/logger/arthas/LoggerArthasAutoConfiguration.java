package com.chua.starter.logger.arthas;

import com.chua.starter.logger.event.LoggerEvent;
import com.chua.starter.logger.store.LoggerEventBus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.boot.context.event.ApplicationReadyEvent;

import java.util.List;
import java.util.function.Consumer;

/**
 * Logger 的 Arthas 桥装配：创建本进程客户端、登记给 SPI 引擎、按需 attach、桥接集成日志。
 *
 * <p>装配条件与 OTel 桥同口径：{@code plugin.logger.arthas.enabled} 缺省开启，
 * {@link LoggerArthasClient}/ {@link ArthasTelnetClient} 只在类在册时装配；
 * 宿主未装 Arthas 或未开服务端角色时引擎侧报不可用而非启动失败（降级不落日志）。</p>
 *
 * <p>attach 默认关闭：宿主已用 {@code -javaagent} 或 arthas-boot 挂载时保持 false，
 * 本桥只连 telnet 取数；确需本进程 attach 时把
 * {@code plugin.logger.arthas.attach-on-startup=true} 打开（端口须与 telnet 目标一致）。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@AutoConfiguration
@EnableConfigurationProperties(LoggerArthasProperties.class)
@ConditionalOnClass(ArthasTelnetClient.class)
@ConditionalOnProperty(prefix = "plugin.logger.arthas", name = "enabled", havingValue = "true", matchIfMissing = true)
public class LoggerArthasAutoConfiguration {

    /**
     * 创建 Arthas 本进程客户端并登记到进程级持有者。
     *
     * @param properties 本桥配置
     * @return 客户端
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public LoggerArthasClient loggerArthasClient(LoggerArthasProperties properties) {
        LoggerArthasClient client = new LoggerArthasClient(properties);
        LoggerArthasHolder.register(client);
        log.info("[Arthas] Logger Arthas 桥装配完成 target={}:{} attachOnStartup={}",
                properties.getHost(), properties.getTelnetPort(), properties.isAttachOnStartup());
        return client;
    }

    /**
     * 桥接集成日志：Logger 服务端角色在册时把诊断事件发布到既有总线（存储/SSE 共用同一条路）；
     * 不在册时保持空发布（只留链路数据面，不伪造落盘）。
     *
     * @param client 客户端
     * @param eventBus 事件总线（ObjectProvider，未装配服务端时为空）
     * @return 已桥接发布钩子的客户端
     */
    @Bean
    @ConditionalOnMissingBean(name = "loggerArthasEventBridge")
    public LoggerArthasClient loggerArthasEventBridge(LoggerArthasClient client,
                                                      ObjectProvider<LoggerEventBus> eventBus) {
        LoggerEventBus bus = eventBus.getIfAvailable();
        if (bus != null) {
            Consumer<List<LoggerEvent>> publisher = events -> bus.publish(events);
            client.setEventPublisher(publisher);
            log.info("[Arthas] 集成日志已桥接到 LoggerEventBus（存储与 SSE 同一条路）");
        } else {
            log.info("[Arthas] 未发现 LoggerEventBus（非服务端角色）：集成日志不落存储，链路读侧仍可用");
        }
        return client;
    }

    /**
     * attach 时机：应用就绪后按配置 attach 本进程；失败只降级，不拖垮已就绪应用。
     *
     * @param client 客户端
     * @return 就绪监听器
     */
    @Bean
    @ConditionalOnMissingBean(name = "loggerArthasAttachListener")
    public ApplicationListener<ApplicationReadyEvent> loggerArthasAttachListener(LoggerArthasClient client,
                                                                                 LoggerArthasProperties properties) {
        return event -> {
            if (!properties.isAttachOnStartup()) {
                log.info("[Arthas] attachOnStartup=false，未自动 attach 本进程（telnet 数据面仅在外部挂载时可用）");
                return;
            }
            if (!client.attach()) {
                log.warn("[Arthas] {} 对应 status 将报不可用并给出原因", client.attachMessage());
            }
        };
    }

    /**
     * 容器关闭时注销进程级登记，避免 SPI 引擎查已关闭的客户端。
     *
     * @param client 客户端
     * @return 关闭监听器
     */
    @Bean
    @ConditionalOnMissingBean(name = "loggerArthasCloseListener")
    public ApplicationListener<ContextClosedEvent> loggerArthasCloseListener(LoggerArthasClient client) {
        return event -> LoggerArthasHolder.unregister(client);
    }

    /**
     * 纯 Java 直建入口（不经 Spring）：登记者自行登记到持有者。
     *
     * @param properties 本桥配置
     * @return 客户端（未自动登记）
     */
    public static LoggerArthasClient create(LoggerArthasProperties properties) {
        return new LoggerArthasClient(properties);
    }

    /**
     * 供 SPI 引擎与诊断入口共用的进程级客户端取用（未装配返回 null）。
     *
     * @return 当前客户端
     */
    public static LoggerArthasClient current() {
        return LoggerArthasHolder.get();
    }
}
