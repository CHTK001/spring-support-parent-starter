package com.chua.starter.socket.discovery;

import java.util.Map;

/**
 * Socket 存活实例明细（只读视图）。
 *
 * <p>从服务发现中的注册实例（{@code Discovery}）投影而来，供参数配置页对
 * {@code SocketUrl} 行展示「谁在存活、地址、身份与权重」。字段名与
 * {@code /v2/setting/socket/instances} 端点 JSON 一一对应，均为只读信息，
 * 不参与注册 / 心跳 / 摘除等生命周期逻辑。</p>
 *
 * @param id        实例唯一标识（应用 UUID，生命周期内稳定）
 * @param serverId  地址指纹 {@code md5(host+port)}
 * @param scatterId 业务分组标识（可能为空）
 * @param protocol  通信协议（默认 http）
 * @param timeout   请求超时（毫秒）
 * @param weight    服务权重
 * @param host      发布主机
 * @param port      发布端口
 * @param env       运行环境（默认 prod）
 * @param metadata  扩展元数据（svcHost / svcPort / svcUrl 等）
 * @param url       对外访问地址（元数据 svcUrl 优先，回退 host:port 拼 http）
 * @since 4.0.0.53
 */
public record SocketInstanceDetail(
        String id,
        String serverId,
        String scatterId,
        String protocol,
        int timeout,
        double weight,
        String host,
        int port,
        String env,
        Map<String, String> metadata,
        String url) {
}
