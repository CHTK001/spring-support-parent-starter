package com.chua.starter.socket.discovery;

import com.chua.starter.discovery.support.configuration.DiscoveryConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Import;

/**
 * Socket 实例注册、续期、停机摘除和存活地址聚合的独立扩展。
 *
 * <p>只使用统一服务发现，不绑定 Redis 或某个 Socket 协议实现。</p>
 */
@AutoConfiguration(after = DiscoveryConfiguration.class)
@Import(SocketInstanceRegistrar.class)
public class SocketDiscoveryAutoConfiguration {
}
