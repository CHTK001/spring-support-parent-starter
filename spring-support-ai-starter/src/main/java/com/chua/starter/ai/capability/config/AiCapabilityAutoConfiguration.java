package com.chua.starter.ai.capability.config;

import com.chua.common.support.ai.chat.ChatClient;
import com.chua.common.support.ai.chat.ChatClientSetting;
import com.chua.common.support.ai.chat.MemoryChatClient;
import com.chua.common.support.ai.chat.aggregate.AggregateChatClient;
import com.chua.common.support.ai.chat.aggregate.AggregateChatClientSetting;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.starter.ai.capability.registry.ChatClientRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * AI 能力底座自动配置：只装配对话客户端 Bean，不涉及渠道、会话、计费与持久层。
 *
 * <p>提供三件事：</p>
 * <ol>
 *   <li>{@link ChatClientRegistry}——已装配客户端的只读目录（实现 {@code ChatClientCatalog}）；</li>
 *   <li>{@link ChatClient} 聚合客户端——把 SPI 发现与容器内已有的客户端按 failover 聚合；</li>
 *   <li>YAML 配置驱动的客户端（{@code plugin.ai.chat.*}，需要 {@code enabled=true} 且密钥非空）。</li>
 * </ol>
 *
 * <p>业务侧（渠道解析、并发准入、用量计费、网关端点）仍在 api 的 AI 业务模块，
 * 通过 {@code TextChatService} 等契约消费本模块的 Bean。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@AutoConfiguration
@EnableConfigurationProperties(AiChatProperties.class)
@ComponentScan(basePackages = "com.chua.starter.ai.capability.setting")
public class AiCapabilityAutoConfiguration {

    /**
     * 已装配对话客户端的只读目录。
     *
     * @return 注册中心
     */
    @Bean
    @ConditionalOnMissingBean
    public ChatClientRegistry chatClientRegistry() {
        log.info("[AiCapability] 创建 ChatClientRegistry");
        return new ChatClientRegistry();
    }

    /**
     * YAML 配置的对话客户端。
     *
     * <p>声明在 {@link #defaultChatClient(ApplicationContext)} 之前：后者带
     * {@code @ConditionalOnMissingBean(ChatClient)}，本 bean 先注册后它就会被跳过，
     * 从而不会出现「聚合客户端」和「YAML 客户端」两个 ChatClient bean 相互干扰。</p>
     *
     * <p>只在 {@code plugin.ai.chat.enabled=true} 且 {@code app-key} 非空时创建；
     * 没配密钥的环境不会凭空多出一个必然调用失败的客户端。</p>
     *
     * @param properties YAML 配置
     * @return 对话客户端
     */
    @Bean
    @ConditionalOnProperty(prefix = "plugin.ai.chat", name = "enabled", havingValue = "true")
    @ConditionalOnExpression("'${plugin.ai.chat.app-key:}'.trim().length() > 0")
    public ChatClient yamlChatClient(AiChatProperties properties) {
        // YAML 没有指定厂商时，SPI 查不到空 provider（返回 null）。所有 OpenAI 兼容网关的
        // @Spi 都共用了 "openai" 别名，直接按它路由：没写 baseUrl 就走实现类内置默认地址。
        String provider = hasText(properties.provider())
                ? properties.provider().trim().toLowerCase(Locale.ROOT)
                : ChatClient.OPENAI_EXTENSION;
        ChatClientSetting setting = ChatClientSetting.builder()
                .provider(provider)
                .baseUrl(properties.baseUrl())
                .appKey(properties.appKey())
                .appSecret(properties.appSecret())
                .model(properties.model())
                .temperature(properties.temperature())
                .maxTokens(properties.maxTokens())
                .timeoutMillis(properties.timeoutMillis())
                .authScheme(properties.authScheme())
                .authHeader(properties.authHeader())
                .authPrefix(properties.authPrefix())
                .proxy(properties.proxy())
                .build();
        ChatClient client = ChatClient.create(setting);
        if (client == null) {
            throw new IllegalStateException("[AiCapability] 无法创建对话客户端，provider=" + provider);
        }
        log.info("[AiCapability] 已按 YAML 配置装配对话客户端: provider={}, model={}, baseUrl={}",
                provider,
                properties.model(),
                properties.baseUrl() == null ? "(实现类默认)" : properties.baseUrl());
        return client;
    }

    /**
     * 默认对话客户端（聚合客户端）。
     *
     * <p>通过 SPI 与容器收集 {@link ChatClient} 实现，聚合为 failover 客户端；
     * 一个实现都找不到时返回 null，由业务层明确报告「未配置可用 AI 客户端」。</p>
     *
     * @param applicationContext Spring 上下文
     * @return 聚合客户端，未发现实现时为 null
     */
    @Bean
    @ConditionalOnMissingBean
    public ChatClient defaultChatClient(ApplicationContext applicationContext) {
        log.info("[AiCapability] 发现 ChatClient 实现...");

        // collect() 返回不可变集合，removeIf 会抛 UnsupportedOperationException，必须先拷成可变列表
        List<ChatClient> spiClients = new ArrayList<>(ServiceProvider.of(ChatClient.class).collect());
        // 剔除演示用的内存客户端：它永远「成功」返回固定文案，一旦进入 failover 聚合且排在
        // 前面（SPI 收集顺序），真实供应商永远不会被调用，RAG 会静默产出「内存模式」假答案。
        spiClients.removeIf(c -> c instanceof MemoryChatClient);
        log.info("[AiCapability] SPI 发现 {} 个 ChatClient（已剔除内存演示客户端）", spiClients.size());

        Map<String, ChatClient> springClients = applicationContext.getBeansOfType(ChatClient.class);
        // 排除注册中心自身
        springClients.values().removeIf(c -> c instanceof ChatClientRegistry);

        log.info("[AiCapability] Spring 容器中有 {} 个 ChatClient Bean", springClients.size());

        if (spiClients.isEmpty() && springClients.isEmpty()) {
            log.warn("[AiCapability] 未发现任何 ChatClient 实现");
            return null;
        }

        AggregateChatClientSetting config = new AggregateChatClientSetting();
        config.setStrategy("failover");
        AggregateChatClient aggregate = new AggregateChatClient(config);
        // 必须把发现到的客户端**真正装载进聚合路由**，否则聚合是空壳：
        // AggregateChatClient 只持有 allClients，配置里的 clients 是「provider/apiKey」
        // 这类描述性 DTO，装不下已经是实例的 ChatClient，只能用 addClient 注入。
        List<ChatClient> loaded = new ArrayList<>(spiClients);
        int index = 0;
        for (ChatClient client : spiClients) {
            aggregate.addClient("spi-" + index++, null, 1, client);
        }
        for (Map.Entry<String, ChatClient> entry : springClients.entrySet()) {
            // 同一个实例可能既被 SPI 发现又被 Spring 收录，按身份去重避免重复装载
            if (loaded.contains(entry.getValue())) {
                continue;
            }
            loaded.add(entry.getValue());
            aggregate.addClient(entry.getKey(), null, 1, entry.getValue());
        }
        log.info("[AiCapability] 聚合客户端装载完成: spi={} spring={} 聚合内实例={}",
                spiClients.size(), springClients.size(), aggregate.clientCount());
        if (aggregate.clientCount() == 0) {
            // 走到这里说明发现到的客户端都装载失败，宁可返回 null 让上层明确报
            // 「未配置可用 AI 客户端」，也不要交出一个必然抛 No clients configured 的空壳
            log.error("[AiCapability] 聚合客户端为空，对话能力不可用");
            return null;
        }
        return aggregate;
    }

    /**
     * 是否有文本（避免为一点点判断引入 spring-core 的 StringUtils 依赖）。
     *
     * @param value 待判断值
     * @return 非空且不是纯空白
     */
    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
