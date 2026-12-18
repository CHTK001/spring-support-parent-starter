package com.chua.socket.support.properties;

import com.chua.socket.support.SocketProtocol;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import com.chua.common.support.utils.StringUtils;
import com.chua.common.support.utils.CollectionUtils;

import static com.chua.socket.support.properties.SocketProperties.PRE;

/**
 * Socket 基础配置属性类
 * 提供统一的 Socket 配置，支持多种协议切换
 *
 * <p>配置前缀为 {@code plugin.socket}（{@link #PRE}），开启 {@code ignoreInvalidFields}：
 * 绑定失败的字段被忽略、不抛异常。完整配置示例（各项默认值以字段初始化为准）：</p>
 *
 * <pre>
 * plugin:
 *   socket:
 *     enable: true                # 总开关，默认 true（缺省开启）；显式 false 时不创建任何会话模板 Bean
 *     auto-start: true            # 是否随容器启动自动监听端口，默认 true
 *     protocol: socketio          # 单协议：socketio/rsocket/sse/sse-server/ndjson，默认 sse
 *     host: 0.0.0.0               # 监听地址，默认 0.0.0.0
 *     codec-type: json            # 编解码类型，默认 json
 *     max-frame-size: 1048576     # 最大帧大小（字节），默认 1MB
 *     boss-count: 1               # Boss 线程数，默认 1
 *     work-count: 100             # 工作线程数，默认 100
 *     allow-custom-requests: true # 是否允许自定义请求，默认 true
 *     ping-timeout: 60000         # 心跳超时（毫秒），默认 60000
 *     ping-interval: 25000        # 心跳间隔（毫秒），默认 25000
 *     auth-factory: com.example.socket.MySocketAuthFactory # 鉴权工厂类全名，默认空
 *     use-linux-native-epoll: false # 是否启用 Linux Epoll，默认 false
 *     room:                       # 单协议模式的实例（房间）列表
 *       - client-id: default      # 实例标识，默认 default
 *         context-path: /socket.io # 上下文路径，默认 /socket.io
 *         port: 9000              # -1=主端口；-2/-3…=主端口+偏移；正数=独立端口
 *     protocols:                  # 多协议模式（非空时忽略 protocol 与 room）
 *       - protocol: socketio
 *         room:
 *           - client-id: default
 *             port: 9000
 *       - protocol: ndjson
 *         room:
 *           - client-id: default
 * </pre>
 *
 * @since 2024-12-04
 * @author CH
 */
@Data
@ConfigurationProperties(prefix = PRE, ignoreInvalidFields = true)
public class SocketProperties {

    /**
     * PRE
    */
    public static final String PRE = "plugin.socket";

    /**
     * 是否开启 Socket 模块
     * <p>
     * 默认 {@code true}：缺省开启，引入 starter 即按配置协议创建会话模板；
     * 显式设 {@code false} 时不创建任何会话模板/生命周期 Bean，装配静默跳过。
     * </p>
     * YAML 示例：
     * <pre>
     * plugin:
     *   socket:
     *     enable: true
     * </pre>
     */
    private boolean enable = true;

    /**
     * 是否在 Spring 容器启动阶段自动启动 Socket 服务，默认 {@code true}
     * <p>
     * 关闭后仍会创建对应的 {@link com.chua.socket.support.session.SocketSessionTemplate} Bean，
     * 但不会在应用启动时自动监听端口，适合由外部逻辑或运维脚本显式控制生命周期。
     * </p>
     * YAML 示例：
     * <pre>
     * plugin:
     *   socket:
     *     auto-start: false
     * </pre>
     */
    private boolean autoStart = true;

    /**
     * 房间配置列表，默认空列表（无实例配置时的行为由协议实现决定）
     * <p>
     * 支持配置多个独立的 Socket 服务实例，每个实例可以有不同的端口和路径
     * </p>
     * 示例配置：
     * <pre>
     * plugin:
     *   socket:
     *     enable: true
     *     room:
     *       - client-id: default
     *         port: 9000
     *       - client-id: webrtc
     *         context-path: /webrtc
     *         port: 9001
     *       - client-id: shell
     *         port: 9002
     * </pre>
     */
    private List<Room> room = new ArrayList<>();

    /**
     * 协议类型（单协议模式），默认 {@code sse}
     * 可选值：socketio / rsocket / sse / sse-server / ndjson（别名 jsonl）；
     * 无法识别的值经 {@link SocketProtocol#of(String)} 回落为 socketio。
     * 配置了 {@link #protocols} 时本项被忽略。
     * YAML 示例：
     * <pre>
     * plugin:
     *   socket:
     *     protocol: socketio
     * </pre>
     */
    private SocketProtocol protocol = SocketProtocol.SSE;

    /**
     * 多协议配置列表（可选），默认空列表；非空时忽略 {@link #protocol} 与 {@link #room}
     * <p>
     * 支持同时启用多种协议，每种协议可独立配置房间
     * 如果配置了此项，将忽略单一的 协议 和 room 配置
     * </p>
     * 示例配置：
     * <pre>
     * plugin:
     *   socket:
     *     enable: true
     *     protocols:
     *       - protocol: socketio
     *         room:
     *           - port: 9000
     *       - protocol: rsocket
     *         room:
     *           - port: 9001
     * </pre>
     */
    private List<ProtocolConfig> protocols = new ArrayList<>();

    /**
     * 获取有效的协议配置列表
     * 优先返回 协议 配置，如果为空则将单一 协议 配置转换为列表
     *
     * @return 协议配置列表
     */
    public List<ProtocolConfig> getEffectiveProtocols() {
        if (CollectionUtils.isNotEmpty(protocols)) {
            return protocols;
        }
        // 兼容旧配置：转换为单元素列表
        ProtocolConfig config = new ProtocolConfig();
        config.setProtocol(protocol);
        config.setRoom(room);
        return Collections.singletonList(config);
    }

    /**
     * 是否为多协议模式
     *
     * @return 是否配置了多协议
     */
    public boolean isMultiProtocol() {
        return CollectionUtils.isNotEmpty(protocols);
    }

    /**
     * 监听主机地址，默认 {@code 0.0.0.0}（监听全部网卡）
     * YAML 示例：
     * <pre>
     * plugin:
     *   socket:
     *     host: 0.0.0.0
     * </pre>
     */
    private String host = "0.0.0.0";


    /**
     * 编解码器类型，默认 {@code json}
     * YAML 示例：
     * <pre>
     * plugin:
     *   socket:
     *     codec-type: json
     * </pre>
     */
    private String codecType = "json";

    /**
     * 最大帧大小（字节），默认 {@code 1048576}（1MB）
     * YAML 示例：
     * <pre>
     * plugin:
     *   socket:
     *     max-frame-size: 1048576
     * </pre>
     */
    private int maxFrameSize = 1048576;

    /**
     * Boss 线程数，默认 {@code 1}
     * YAML 示例：
     * <pre>
     * plugin:
     *   socket:
     *     boss-count: 1
     * </pre>
     */
    private int bossCount = 1;

    /**
     * 工作线程数，默认 {@code 100}
     * YAML 示例：
     * <pre>
     * plugin:
     *   socket:
     *     work-count: 100
     * </pre>
     */
    private int workCount = 100;

    /**
     * 是否允许自定义请求，默认 {@code true}
     * YAML 示例：
     * <pre>
     * plugin:
     *   socket:
     *     allow-custom-requests: true
     * </pre>
     */
    private boolean allowCustomRequests = true;

    /**
     * Ping 消息超时时间（毫秒），默认 {@code 60000}（60 秒）
     * <p>NDJSON 传输复用该值作为连接超时：大于 0 时直接生效，≤0 时回落 30 分钟。</p>
     * YAML 示例：
     * <pre>
     * plugin:
     *   socket:
     *     ping-timeout: 60000
     * </pre>
     */
    private int pingTimeout = 60_000;

    /**
     * Ping 消息间隔（毫秒），默认 {@code 25000}（25 秒）
     * YAML 示例：
     * <pre>
     * plugin:
     *   socket:
     *     ping-interval: 25000
     * </pre>
     */
    private int pingInterval = 25_000;

    /**
     * 认证工厂类名（{@link com.chua.socket.support.auth.SocketAuthFactory} 实现类全限定名），默认空
     * <p>为空时不指定专属鉴权工厂，握手是否鉴权由协议实现模块决定。</p>
     * YAML 示例：
     * <pre>
     * plugin:
     *   socket:
     *     auth-factory: com.example.socket.MySocketAuthFactory
     * </pre>
     */
    private String authFactory;

    /**
     * 是否使用 Linux 的 Native Epoll，默认 {@code false}（非 Linux 环境保持 false）
     * YAML 示例：
     * <pre>
     * plugin:
     *   socket:
     *     use-linux-native-epoll: true
     * </pre>
     */
    private boolean useLinuxNativeEpoll;

    /**
     * 获取是否开启
     *
     * @return 是否开启
     */
    public boolean isEnable() {
        return enable;
    }

    /**
     * 设置是否开启
     *
     * @param enable 是否开启
     */
    public void setEnable(boolean enable) {
        this.enable = enable;
    }

    /**
     * 获取协议类型
     *
     * @return 协议类型
     */
    public SocketProtocol getProtocol() {
        return protocol;
    }

    /**
     * 设置协议类型
     *
     * @param protocol 协议类型
     */
    public void setProtocol(SocketProtocol protocol) {
        this.protocol = protocol;
    }

    /**
     * 获取房间配置列表
     *
     * @return 房间配置列表
     */
    public List<Room> getRoom() {
        return room;
    }

    /**
     * 设置房间配置列表
     *
     * @param room 房间配置列表
     */
    public void setRoom(List<Room> room) {
        this.room = room;
    }

    /**
     * 获取本地IP
     *
     * @return 本地IP
     */
    public String getHost() {
        return host;
    }

    /**
     * 设置本地IP
     *
     * @param host 本地IP
     */
    public void setHost(String host) {
        this.host = host;
    }

    /**
     * 获取编解码器类型
     *
     * @return 编解码器类型
     */
    public String getCodecType() {
        return codecType;
    }

    /**
     * 设置编解码器类型
     *
     * @param codecType 编解码器类型
     */
    public void setCodecType(String codecType) {
        this.codecType = codecType;
    }

    /**
     * 获取最大帧大小
     *
     * @return 最大帧大小
     */
    public int getMaxFrameSize() {
        return maxFrameSize;
    }

    /**
     * 设置最大帧大小
     *
     * @param maxFrameSize 最大帧大小
     */
    public void setMaxFrameSize(int maxFrameSize) {
        this.maxFrameSize = maxFrameSize;
    }

    /**
     * 获取Boss线程数
     *
     * @return Boss线程数
     */
    public int getBossCount() {
        return bossCount;
    }

    /**
     * 设置Boss线程数
     *
     * @param bossCount Boss线程数
     */
    public void setBossCount(int bossCount) {
        this.bossCount = bossCount;
    }

    /**
     * 获取工作线程数
     *
     * @return 工作线程数
     */
    public int getWorkCount() {
        return workCount;
    }

    /**
     * 设置工作线程数
     *
     * @param workCount 工作线程数
     */
    public void setWorkCount(int workCount) {
        this.workCount = workCount;
    }

    /**
     * 获取是否允许自定义请求
     *
     * @return 是否允许自定义请求
     */
    public boolean isAllowCustomRequests() {
        return allowCustomRequests;
    }

    /**
     * 设置是否允许自定义请求
     *
     * @param allowCustomRequests 是否允许自定义请求
     */
    public void setAllowCustomRequests(boolean allowCustomRequests) {
        this.allowCustomRequests = allowCustomRequests;
    }

    /**
     * 获取Ping消息超时时间
     *
     * @return Ping消息超时时间
     */
    public int getPingTimeout() {
        return pingTimeout;
    }

    /**
     * 设置Ping消息超时时间
     *
     * @param pingTimeout Ping消息超时时间
     */
    public void setPingTimeout(int pingTimeout) {
        this.pingTimeout = pingTimeout;
    }

    /**
     * 获取Ping消息间隔
     *
     * @return Ping消息间隔
     */
    public int getPingInterval() {
        return pingInterval;
    }

    /**
     * 设置Ping消息间隔
     *
     * @param pingInterval Ping消息间隔
     */
    public void setPingInterval(int pingInterval) {
        this.pingInterval = pingInterval;
    }

    /**
     * 获取认证工厂类名
     *
     * @return 认证工厂类名
     */
    public String getAuthFactory() {
        return authFactory;
    }

    /**
     * 设置认证工厂类名
     *
     * @param authFactory 认证工厂类名
     */
    public void setAuthFactory(String authFactory) {
        this.authFactory = authFactory;
    }

    /**
     * 获取是否使用Linux的NAT Epoll
     *
     * @return 是否使用Linux的Native Epoll
     */
    public boolean isUseLinuxNativeEpoll() {
        return useLinuxNativeEpoll;
    }

    /**
     * 设置是否使用Linux的NAT Epoll
     *
     * @param useLinuxNativeEpoll 是否使用Linux的NAT Epoll
     */
    public void setUseLinuxNativeEpoll(boolean useLinuxNativeEpoll) {
        this.useLinuxNativeEpoll = useLinuxNativeEpoll;
    }

    /**
     * 协议配置
     * @author CH
     * @since 4.0.0
     */
    @Data
    public static class ProtocolConfig {

        /**
         * 协议类型，默认 {@code sse}（与单协议 {@code plugin.socket.protocol} 的缺省值一致）
         * YAML 示例：
         * <pre>
         * plugin:
         *   socket:
         *     protocols:
         *       - protocol: socketio
         * </pre>
         */
        private SocketProtocol protocol = SocketProtocol.SSE;

        /**
         * 房间配置列表，默认空列表
         * YAML 示例：
         * <pre>
         * plugin:
         *   socket:
         *     protocols:
         *       - protocol: socketio
         *         room:
         *           - client-id: default
         *             port: 9000
         * </pre>
         */
        private List<Room> room = new ArrayList<>();

        /**
         * 获取协议类型
         *
         * @return 协议类型
         */
        public SocketProtocol getProtocol() {
            return protocol;
        }

        /**
         * 设置协议类型
         *
         * @param protocol 协议类型
         */
        public void setProtocol(SocketProtocol protocol) {
            this.protocol = protocol;
        }

        /**
         * 获取房间配置列表
         *
         * @return 房间配置列表
         */
        public List<Room> getRoom() {
            return room;
        }

        /**
         * 设置房间配置列表
         *
         * @param room 房间配置列表
         */
        public void setRoom(List<Room> room) {
            this.room = room;
        }
    }

    /**
     * 房间配置
     * @author CH
     * @since 4.0.0
     */
    @Data
    public static class Room {

        /**
         * 客户端标识，用于区分不同的服务实例，默认 {@code default}
         * YAML 示例：
         * <pre>
         * plugin:
         *   socket:
         *     room:
         *       - client-id: default
         * </pre>
         */
        private String clientId = "default";

        /**
         * 上下文路径，如 /WebRTC、/Shell 等，默认 {@code /socket.io}
         * YAML 示例：
         * <pre>
         * plugin:
         *   socket:
         *     room:
         *       - context-path: /socket.io
         * </pre>
         */
        private String contextPath = "/socket.io";

        /**
         * 端口号，默认 {@code -1}
         * <ul>
         *   <li>正数：使用指定端口启动独立服务</li>
         *   <li>-1：使用主配置的端口</li>
         *   <li>-2, -3...：使用主配置端口 + 偏移量（如主端口9000，-2表示9001）</li>
         * </ul>
         * YAML 示例：
         * <pre>
         * plugin:
         *   socket:
         *     room:
         *       - port: 9000
         * </pre>
         */
        private int port = -1;

        /**
         * 获取端口号
         *
         * @return 端口号
         */
        public int getPort() {
            return port;
        }

        /**
         * 设置端口号
         *
         * @param port 端口号
         */
        public void setPort(int port) {
            this.port = port;
        }

        /**
         * 本地IP（可选，默认空；不设置则回落主配置 {@code host}）
         * YAML 示例：
         * <pre>
         * plugin:
         *   socket:
         *     room:
         *       - host: 192.168.1.10
         * </pre>
         */
        private String host;

        /**
         * 认证工厂类名（可选，默认空；不设置则回落主配置 {@code authFactory}）
         * YAML 示例：
         * <pre>
         * plugin:
         *   socket:
         *     room:
         *       - auth-factory: com.example.socket.MySocketAuthFactory
         * </pre>
         */
        private String authFactory;

        /**
         * 是否启用此房间，默认 {@code true}
         * YAML 示例：
         * <pre>
         * plugin:
         *   socket:
         *     room:
         *       - enable: true
         * </pre>
         */
        private boolean enable = true;

        /**
         * 获取客户端标识
         *
         * @return 客户端标识
         */
        public String getClientId() {
            return clientId;
        }

        /**
         * 设置客户端标识
         *
         * @param clientId 客户端标识
         */
        public void setClientId(String clientId) {
            this.clientId = clientId;
        }

        /**
         * 获取上下文路径
         *
         * @return 上下文路径
         */
        public String getContextPath() {
            return contextPath;
        }

        /**
         * 设置上下文路径
         *
         * @param contextPath 上下文路径
         */
        public void setContextPath(String contextPath) {
            this.contextPath = contextPath;
        }

        /**
         * 获取是否启用
         *
         * @return 是否启用
         */
        public boolean isEnable() {
            return enable;
        }

        /**
         * 设置是否启用
         *
         * @param enable 是否启用
         */
        public void setEnable(boolean enable) {
            this.enable = enable;
        }

        /**
         * 获取实际端口
         *
         * @param mainPort 主配置端口
         * @return 实际端口
         */
        public int getActualPort(int mainPort) {
            if (port == -1) {
                return mainPort;
            }
            if (port < -1) {
                return mainPort + Math.abs(port) - 1;
            }
            return port;
        }

        /**
         * 获取实际主机地址
         *
         * @param mainHost 主配置主机地址
         * @return 实际主机地址
         */
        public String getActualHost(String mainHost) {
            return StringUtils.isNotEmpty(host) ? host : mainHost;
        }
    }
}
