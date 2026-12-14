package com.chua.starter.support.support.config;

import com.chua.common.support.network.server.ServerSetting;
import com.chua.common.support.network.server.impl.JdkTcpServer;
import com.chua.common.support.network.tcp.JdkTcpClient;
import com.chua.support.support.client.SupportObjectClient;
import com.chua.support.support.client.SupportObjectHolder;
import com.chua.support.support.server.FileSupportPayloadStore;
import com.chua.support.support.server.InMemorySupportPayloadStore;
import com.chua.support.support.server.SupportTcpServerFactory;
import com.chua.support.support.spi.AppKeySupportAuthenticator;
import com.chua.support.support.spi.SupportAuthenticator;
import com.chua.support.support.spi.SupportMarkerResolver;
import com.chua.support.support.spi.SupportPayloadStore;
import com.chua.support.support.spi.SupportUpdateListener;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.util.List;
import java.util.Map;

/**
 * 认证对象分发自动配置：服务端、客户端拉取、持有器注册表三件套。
 *
 * <p>装配条件：{@code plugin.support.enabled=true}（缺省开启，显式 false 零装配）。
 * 服务端与客户端可独立开关（{@code plugin.support.server.enabled} /
 * {@code plugin.support.client.enabled}）。宿主已提供同类型 Bean 时尊重宿主，
 * 不用本配置覆盖。</p>
 *
 * <p>身份认证默认走 appkey：{@link AppKeySupportAuthenticator}。后续接 oauth
 * 各种协议时，宿主新增一个 {@link SupportAuthenticator} Bean 并关掉本默认
 * 实现的名（让 {@code @ConditionalOnMissingBean} 路径生效）即可，协议不需变。</p>
 */
@AutoConfiguration
@EnableConfigurationProperties(SupportProperties.class)
@ConditionalOnProperty(prefix = "plugin.support", name = "enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class SupportAutoConfiguration {

    /**
     * 内存载荷起点：把配置里的种子源码发布进内存存储（单机与测试兜底）。
     * 宿主注入自己的 {@link SupportPayloadStore} Bean 时跳过本默认实现。
     *
     * @param properties 配置
     * @return 载荷存储
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "plugin.support.server", name = "enabled", havingValue = "true", matchIfMissing = true)
    public SupportPayloadStore supportPayloadStore(SupportProperties properties) {
        SupportProperties.Server server = properties.getServer();
        SupportPayloadStore store = createStore(server);
        Map<String, String> sources = server.getSourcesBase64();
        if (sources != null) {
            sources.forEach((objectId, base64) -> {
                if (objectId != null && !objectId.isBlank() && base64 != null && !base64.isBlank()) {
                    String source;
                    try {
                        source = new String(java.util.Base64.getDecoder().decode(base64.trim()),
                                java.nio.charset.StandardCharsets.UTF_8);
                    } catch (IllegalArgumentException e) {
                        throw new IllegalStateException("种子源码 Base64 解码失败: objectId=" + objectId, e);
                    }
                    store.publish(objectId, source, server.getFragmentSize());
                }
            });
            log.info("[support] 种子源码已发布: {}", sources.keySet());
        }
        return store;
    }

    private SupportPayloadStore createStore(SupportProperties.Server server) {
        String type = server.getStoreType() == null ? "" : server.getStoreType().trim().toLowerCase(java.util.Locale.ROOT);
        if (type.isBlank() || type.equals("memory")) {
            return new InMemorySupportPayloadStore();
        }
        if (type.equals("file")) {
            if (server.getStoreDir() == null || server.getStoreDir().isBlank()) {
                throw new IllegalStateException("plugin.support.server.store-dir 未配置，file 存储无法启动");
            }
            return new FileSupportPayloadStore(java.nio.file.Path.of(server.getStoreDir()));
        }
        throw new IllegalStateException("不支持的 plugin.support.server.store-type: " + server.getStoreType());
    }

    /**
     * 身份认证默认实现（appkey 模式）。
     *
     * @param properties 配置
     * @return 认证器
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "plugin.support.server", name = "enabled", havingValue = "true", matchIfMissing = true)
    public SupportAuthenticator supportAuthenticator(SupportProperties properties) {
        SupportProperties.Server server = properties.getServer();
        return new AppKeySupportAuthenticator(server.getAppKeys(), server.getAuthWindowMillis());
    }

    /**
     * 分发服务端（JdkTcpServer + keylog 流式加密 + 分片帧处理）。
     *
     * @param properties    配置
     * @param store         载荷存储
     * @param authenticator 身份认证
     * @return 服务端
     */
    @Bean(destroyMethod = "stop")
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "plugin.support.server", name = "enabled", havingValue = "true", matchIfMissing = true)
    public JdkTcpServer supportTcpServer(SupportProperties properties, SupportPayloadStore store,
                                         SupportAuthenticator authenticator) {
        SupportProperties.Server serverConfig = properties.getServer();
        ServerSetting setting = ServerSetting.defaults();
        setting.setHost(serverConfig.getHost());
        setting.setPort(serverConfig.getPort());
        if (serverConfig.getPrivateKeyHex() != null && !serverConfig.getPrivateKeyHex().isBlank()) {
            setting.setEncrypt(true);
            setting.setEncryptType("keylog");
            setting.setEncryptKey("server:" + serverConfig.getPrivateKeyHex().trim());
        } else if (!serverConfig.isAllowPlaintext()) {
            throw new IllegalStateException("源码分发服务端必须配置 keylog 私钥，或显式设置 plugin.support.server.allow-plaintext=true");
        }
        JdkTcpServer server = SupportTcpServerFactory.createAndStart(setting, store, authenticator,
                serverConfig.getManifestSignSecret());
        log.info("[support] 分发服务端已启动: {}:{} encrypt={}", serverConfig.getHost(), server.getPort(),
                serverConfig.getPrivateKeyHex() != null && !serverConfig.getPrivateKeyHex().isBlank());
        return server;
    }

    /**
     * 客户端拉取器：按登记项本地初始化对象并定时拉取新版。
     *
     * @param properties 配置
     * @param listeners  宿主提供的更新监听（可空集）
     * @return 客户端
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "plugin.support.client", name = "enabled", havingValue = "true", matchIfMissing = true)
    public SupportObjectClient supportObjectClient(SupportProperties properties,
                                                   ObjectProvider<SupportUpdateListener> listeners,
                                                   ObjectProvider<SupportMarkerResolver> markerResolvers) {
        SupportProperties.Client clientConfig = properties.getClient();
        JdkTcpClient transport = new JdkTcpClient();
        if (clientConfig.getPublicKeyBinding() != null && !clientConfig.getPublicKeyBinding().isBlank()) {
            String binding = clientConfig.getPublicKeyBinding().trim();
            String clientKey = binding.startsWith("client:") ? binding : "client:" + binding;
            transport.encrypt("keylog", clientKey);
        }
        int port = clientConfig.getPort();
        SupportMarkerResolver resolver = markerResolvers.getIfAvailable();
        SupportObjectClient client = new SupportObjectClient(transport, clientConfig.getHost(), port,
                clientConfig.getAppKey(), clientConfig.getSecret(), clientConfig.getManifestVerifySecret(),
                clientConfig.getManifestMaxAgeMillis(), clientConfig.getMaxSourceBytes(),
                clientConfig.getMaxBackoffMillis(), resolver);
        if (clientConfig.getRegistrations() != null) {
            for (SupportProperties.Registration registration : clientConfig.getRegistrations()) {
                if (registration.getObjectId() == null || registration.getObjectId().isBlank()) {
                    continue;
                }
                Object[] args = registration.getArgs() == null
                        ? new Object[0]
                        : registration.getArgs().toArray(new Object[0]);
                client.register(new SupportObjectClient.Registration(
                        registration.getObjectId(), registration.getMarker(), args));
            }
        }
        listeners.orderedStream().forEach(client::addListener);
        client.start(clientConfig.getIntervalMillis(), clientConfig.getInitialDelayMillis());
        log.info("[support] 分发客户端已启动: {}:{} 登记={}", clientConfig.getHost(), port,
                clientConfig.getRegistrations() == null ? List.of() : clientConfig.getRegistrations().size());
        return client;
    }

    /**
     * 持有器注册表视图：从客户端拉取器聚合出 objectId → Holder（宿主按需注入取对象）。
     *
     * @param client 客户端（可缺失，缺失时空表）
     * @return 不可变 Map（实时视图仍走 {@link SupportObjectClient#holder}）
     */
    @Bean
    @ConditionalOnMissingBean(name = "supportObjectHolders")
    public Map<String, SupportObjectHolder> supportObjectHolders(ObjectProvider<SupportObjectClient> client) {
        SupportObjectClient supportClient = client.getIfAvailable();
        if (supportClient == null) {
            return Map.of();
        }
        // 登记表对外只读快照：实时取值走 SupportObjectClient.get/getAs
        java.util.Map<String, SupportObjectHolder> holders = new java.util.LinkedHashMap<>();
        supportClient.registeredObjectIds().forEach(id -> holders.put(id, supportClient.holder(id)));
        return java.util.Collections.unmodifiableMap(holders);
    }

    /**
     * 只读状态查询：供宿主管理端点/Actuator 映射使用，不直接暴露可写内部状态。
     *
     * @param client 客户端（可缺失）
     * @return 状态查询对象
     */
    @Bean
    @ConditionalOnMissingBean(SupportObjectStatusQuery.class)
    public SupportObjectStatusQuery supportObjectStatusQuery(ObjectProvider<SupportObjectClient> client) {
        return new SupportObjectStatusQuery(client.getIfAvailable());
    }

    /** 只读状态查询门面：实时从客户端快照派生，不缓存业务结论。 */
    public static final class SupportObjectStatusQuery {

        private final SupportObjectClient client;

        SupportObjectStatusQuery(SupportObjectClient client) {
            this.client = client;
        }

        /** 全部状态（客户端未装配时为空）。 */
        public List<com.chua.support.support.client.SupportObjectStatus> all() {
            return client == null ? List.of() : client.statuses();
        }

        /** 单对象状态，未登记返回 null。 */
        public com.chua.support.support.client.SupportObjectStatus get(String objectId) {
            return client == null ? null : client.status(objectId);
        }
    }
}
