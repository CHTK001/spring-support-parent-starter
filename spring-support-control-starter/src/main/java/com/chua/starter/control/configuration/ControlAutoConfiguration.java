package com.chua.starter.control.configuration;

import com.chua.common.support.network.ProtocolType;
import com.chua.common.support.network.server.ServerSetting;
import com.chua.starter.control.properties.ControlProperties;
import com.chua.starter.control.controller.ControlController;
import com.chua.webrtc.server.WebRtcServer;
import com.chua.webrtc.spi.WebRtcService;
import com.chua.webrtc.spi.media.ScreenCaptureService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * WebRTC 远程控制自动配置。
 *
 * <p>注册 {@link WebRtcServer} Bean：同时承担</p>
 * <ul>
 *   <li>{@link com.chua.common.support.network.server.AbstractServer}：在 {@code control.webrtc.port}
 *       （默认 10000）上提供 {@code /webrtc} WebSocket 信令</li>
 *   <li>{@link com.chua.webrtc.spi.WebRtcService}：通过
 *       {@link com.chua.common.support.spi.ServiceProvider} SPI 提供会话/采集/控制能力</li>
 * </ul>
 *
 * <p>桌面采集使用 {@link ScreenCaptureService}（Windows DXGI Desktop Duplication），
 * 键鼠注入使用 {@link com.chua.webrtc.control.ControlService}（java.awt.Robot）。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ControlProperties.class)
@Import(ControlController.class)
@Conditional(ControlAutoConfiguration.ControlEnabledCondition.class)
public class ControlAutoConfiguration {

    /**
     * 远控启用条件：{@code control.webrtc.enabled=true} 且令牌非空。
     *
     * <p>在自动配置条件评估阶段完成判定；令牌缺失直接拒绝装配，
     * 不生成随机令牌，也不放行无令牌信令。自定义 {@code WebRtcService}
     * Bean 仍可由宿主提供，但本模块不会为其补配置。</p>
     */
    static class ControlEnabledCondition implements org.springframework.context.annotation.Condition {

        @Override
        public boolean matches(org.springframework.context.annotation.ConditionContext context,
                               org.springframework.core.type.AnnotatedTypeMetadata metadata) {
            boolean enabled = context.getEnvironment().getProperty(
                    ControlProperties.PREFIX + ".enabled", Boolean.class, false);
            if (!enabled) {
                return false;
            }
            String token = context.getEnvironment().getProperty(ControlProperties.PREFIX + ".token");
            return token != null && !token.isBlank();
        }
    }

    /**
     * 创建 WebRTC 远控服务器。
     *
     * @param properties 远控配置
     * @return WebRtcServer
     */
    @Bean(destroyMethod = "stop")
    @ConditionalOnMissingBean(WebRtcService.class)
    public WebRtcService webRtcServer(ControlProperties properties) {
        validateProperties(properties);
        ServerSetting setting = ServerSetting.defaults();
        setting.setHost(properties.getHost());
        setting.setPort(properties.getPort());
        setting.setProtocol(ProtocolType.WS.name());
        WebRtcServer server = new WebRtcServer(setting);
        server.setAutoClose(true);
        // 信令通道不经过 Spring 鉴权，令牌由配置显式提供；缺失已在启用条件中拒绝装配
        server.setSignalingToken(properties.getToken());
        server.setIceServers(toIceServers(properties));
        try {
            server.extensions().screenCaptureService().setCaptureRate(properties.getFrameRate());
        } catch (Exception e) {
            log.warn("[webrtc] 设置采集帧率失败: {}", e.getMessage());
        }
        if (properties.isAutoStart()) {
            try {
                server.start();
                String displayHost = "0.0.0.0".equals(properties.getHost()) ? "127.0.0.1" : properties.getHost();
                log.info("[webrtc] 远程控制信令已启动: ws://{}:{}{} (token 已启用)",
                        displayHost, properties.getPort(), WebRtcServer.SIGNALING_PATH);
            } catch (Exception e) {
                // 端口被占用等情况下让宿主继续启动，远控降级为不可用，而不是整站起不来
                log.error("[webrtc] 远程控制信令启动失败（端口 {} 可能被占用）：{}",
                        properties.getPort(), e.getMessage());
            }
        }
        return server;
    }

    /**
     * 把配置里的 ICE 列表转成下游服务端可直接使用的结构。
     *
     * @param properties 远控配置
     * @return ICE 服务器列表
     */
    private static java.util.List<WebRtcServer.IceServer> toIceServers(ControlProperties properties) {
        if (properties.getIceServers() == null || properties.getIceServers().isEmpty()) {
            return java.util.List.of();
        }
        return properties.getIceServers().stream()
                .map(s -> new WebRtcServer.IceServer(
                        s.urls() == null ? java.util.List.of() : java.util.List.copyOf(s.urls()),
                        s.username(), s.credential()))
                .toList();
    }

    /**
     * 校验远控数值配置，避免非法端口或帧率被原样传入下游。
     *
     * @param properties 远控配置
     */
    private static void validateProperties(ControlProperties properties) {
        if (properties.getToken() == null || properties.getToken().isBlank()) {
            throw new IllegalStateException("control.webrtc.token 不能为空");
        }
        if (properties.getPort() < 1 || properties.getPort() > 65535) {
            throw new IllegalStateException("control.webrtc.port 必须在 1-65535 之间");
        }
        if (properties.getFrameRate() < 1 || properties.getFrameRate() > 60) {
            throw new IllegalStateException("control.webrtc.frame-rate 必须在 1-60 之间");
        }
        if (properties.getWidth() < 16 || properties.getWidth() > 16384) {
            throw new IllegalStateException("control.webrtc.width 必须在 16-16384 之间");
        }
        if (properties.getHeight() < 16 || properties.getHeight() > 16384) {
            throw new IllegalStateException("control.webrtc.height 必须在 16-16384 之间");
        }
    }
}
