package com.chua.starter.logger.arthas;

/**
 * Arthas 桥客户端进程级持有者。
 * <p>
 * {@code OtnlEngine} 实现是 SPI 无参构造出来的，拿不到本模块的 Spring Bean；
 * 数据面（telnet 目标、环形缓冲、发布器）只能来自装配时建的那一个
 * {@link LoggerArthasClient}。因此自动配置创建客户端后登记到这里，SPI 引擎再来取；
 * 纯 Java 用法自行调用 {@link #register}。未登记时 {@link #get()} 返回 null，
 * 引擎据此报不可用（与 OTel 的 {@code OpenTelemetryClientHolder} 同口径）。
 * </p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public final class LoggerArthasHolder {

    private static volatile LoggerArthasClient client;

    private LoggerArthasHolder() {
    }

    /**
     * 登记当前客户端
     *
     * @param newClient 客户端
     */
    public static void register(LoggerArthasClient newClient) {
        client = newClient;
    }

    /**
     * 当前客户端，未装配返回 null
     *
     * @return 客户端
     */
    public static LoggerArthasClient get() {
        return client;
    }

    /**
     * 注销客户端（容器关闭时）
     *
     * @param removed 待注销的客户端，null 表示无条件清空
     */
    public static void unregister(LoggerArthasClient removed) {
        if (removed == null || client == removed) {
            client = null;
        }
    }
}
