package com.chua.starter.control.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * WebRTC 远程控制配置。
 *
 * <p>配置前缀 {@code control.webrtc}，与 {@code utils-support-webrtc-starter} 的
 * {@code WebRtcServer} 生命周期保持一致：</p>
 * <ul>
 *   <li>{@code control.webrtc.enabled} — 是否启用远程控制模块（默认 false，必须显式开启）</li>
 *   <li>{@code control.webrtc.token} — 信令令牌；启用时必填，为空自动配置拒绝装配</li>
 *   <li>{@code control.webrtc.host} — 信令监听地址（默认 0.0.0.0）</li>
 *   <li>{@code control.webrtc.port} — 信令端口（默认 10000）</li>
 *   <li>{@code control.webrtc.auto-start} — 是否随应用启动信令服务（默认 true）</li>
 *   <li>{@code control.webrtc.frame-rate} — 桌面采集帧率（默认 15）</li>
 *   <li>{@code control.webrtc.width} — 采集最大宽度（默认 1280）</li>
 *   <li>{@code control.webrtc.height} — 采集最大高度（默认 720）</li>
 *   <li>{@code control.webrtc.ice-servers} — ICE 服务器列表（STUN/TURN），缺省为空</li>
 * </ul>
 *
 * <p>{@code host} / {@code port} 只描述信令 WebSocket（{@code /webrtc}）监听；
 * REST（{@code /control/**}）走宿主 {@code server.port}。</p>
 *
 * <p>完整配置示例（application.yml）：</p>
 * <pre>{@code
 * control:
 *   webrtc:
 *     enabled: true        # 总开关，false 时整模块不装配（默认 false）
 *     token: change-me-to-a-long-random-string  # 信令令牌，启用时必填
 *     host: 0.0.0.0        # 信令监听地址（默认 0.0.0.0）
 *     port: 10000          # 信令端口，独立于 server.port（默认 10000）
 *     auto-start: true     # 是否随应用启动信令服务（默认 true）
 *     frame-rate: 15       # 桌面采集帧率（默认 15）
 *     width: 1280          # 采集最大宽度（默认 1280）
 *     height: 720          # 采集最大高度（默认 720）
 *     # ice-servers:       # 可选，浏览器与服务端共用同一份
 *     #   - urls: [stun:stun.example.com:3478]
 * }</pre>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Data
@ConfigurationProperties(prefix = ControlProperties.PREFIX)
public class ControlProperties {

    /**
     * 配置前缀
     */
    public static final String PREFIX = "control.webrtc";

    /**
     * 是否启用远程控制模块。
     *
     * <p>含义：模块总开关。默认值 {@code false}，未显式配置时整个自动配置不生效，
     * 不创建远控 Bean、不绑定 {@code /webrtc} 信令端口；本模块也不再通过外部
     * 组件扫描或手动 {@code @Import} 注册控制器。</p>
     *
     * <p>默认值：{@code false}（安全默认关闭）。</p>
     *
     * <p>示例：</p>
     * <pre>{@code
     * control:
     *   webrtc:
     *     enabled: true
     * }</pre>
     */
    private boolean enabled = false;

    /**
     * 信令访问令牌。
     *
     * <p>含义：保护 WebSocket 信令握手（{@code ws://host:port/webrtc?token=...}），
     * 不匹配时握手被拒（403）。令牌只通过管理员鉴权后的 {@code GET /control/config}
     * 下发给前端，页面连接时再拼到 ws 地址上。</p>
     *
     * <p>默认值：空字符串 {@code ""}。启用远控后为空（null 或空白）视为配置错误，
     * 自动配置在 {@code ControlEnabledCondition} 阶段拒绝装配，
     * 不生成随机令牌，也不放行无令牌信令。</p>
     *
     * <p>示例：</p>
     * <pre>{@code
     * control:
     *   webrtc:
     *     token: change-me-to-a-long-random-string
     * }</pre>
     */
    private String token = "";

    /**
     * 信令监听地址。
     *
     * <p>含义：信令服务（{@code /webrtc} WebSocket）的绑定地址。</p>
     *
     * <p>默认值：{@code 0.0.0.0}（监听全部网卡）。注意 {@code GET /control/config}
     * 下发的 {@code wsUrl} 使用当前请求的 Host 拼接，不会把 0.0.0.0 直接给浏览器。</p>
     *
     * <p>示例：</p>
     * <pre>{@code
     * control:
     *   webrtc:
     *     host: 0.0.0.0
     * }</pre>
     */
    private String host = "0.0.0.0";

    /**
     * 信令端口。
     *
     * <p>含义：信令服务监听端口，独立于 Spring Boot 的 {@code server.port}。</p>
     *
     * <p>默认值：{@code 10000}，装配时校验为 1–65535。端口被占用或不可绑定时
     * 信令启动失败仅记录 error 日志，应用继续启动（远控降级为不可用）。</p>
     *
     * <p>示例：</p>
     * <pre>{@code
     * control:
     *   webrtc:
     *     port: 10000
     * }</pre>
     */
    private int port = 10000;

    /**
     * 是否随应用启动信令服务。
     *
     * <p>含义：{@code true} 时自动配置在装配 {@code WebRtcServer} 后立即调用
     * {@code start()} 绑定信令端口；{@code false} 时 Bean 已创建但不启动，
     * 需要使用方在合适时机自行调用 {@code start()}。</p>
     *
     * <p>默认值：{@code true}。</p>
     *
     * <p>示例：</p>
     * <pre>{@code
     * control:
     *   webrtc:
     *     auto-start: true
     * }</pre>
     */
    private boolean autoStart = true;

    /**
     * 桌面采集帧率。
     *
     * <p>含义：桌面画面采集帧率（FPS），装配时经
     * {@code ScreenCaptureService#setCaptureRate(int)} 下发给采集服务，
     * 设置失败仅记录 warn 日志、不阻断启动。</p>
     *
     * <p>默认值：{@code 15}，装配时校验为 1–60。</p>
     *
     * <p>示例：</p>
     * <pre>{@code
     * control:
     *   webrtc:
     *     frame-rate: 15
     * }</pre>
     */
    private int frameRate = 15;

    /**
     * 采集最大宽度。
     *
     * <p>含义：桌面采集的最大宽度参考值。</p>
     *
     * <p>默认值：{@code 1280}。装配时校验为 16–16384；当前仅随
     * {@code GET /control/config} 下发给前端作为参考，模块内未参与采集参数设置。</p>
     *
     * <p>示例：</p>
     * <pre>{@code
     * control:
     *   webrtc:
     *     width: 1280
     * }</pre>
     */
    private int width = 1280;

    /**
     * 采集最大高度。
     *
     * <p>含义：桌面采集的最大高度参考值。</p>
     *
     * <p>默认值：{@code 720}。装配时校验为 16–16384；当前仅随
     * {@code GET /control/config} 下发给前端作为参考，模块内未参与采集参数设置。</p>
     *
     * <p>示例：</p>
     * <pre>{@code
     * control:
     *   webrtc:
     *     height: 720
     * }</pre>
     */
    private int height = 720;

    /**
     * ICE 服务器列表（浏览器与服务端共用）。
     *
     * <p>通过 {@code /control/config} 下发给浏览器作为 {@code iceServers}，
     * 同时配置到服务端 {@code RTCConfiguration}；未配置时为空列表，
     * 仅适用于同网/同机直连场景。</p>
     */
    private List<IceServer> iceServers = List.of();

    /**
     * 单台 ICE 服务器配置。
     *
     * @param urls       服务器地址列表（stun:/turn:/turns:）
     * @param username   TURN 用户名
     * @param credential TURN 凭据
     */
    public record IceServer(List<String> urls, String username, String credential) {
    }
}
