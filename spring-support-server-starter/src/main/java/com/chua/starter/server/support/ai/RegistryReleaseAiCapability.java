package com.chua.starter.server.support.ai;

import com.chua.common.support.ai.chat.ChatClient;
import com.chua.starter.common.support.ai.ChatClientCatalog;
import org.springframework.beans.factory.ObjectProvider;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 基于共享只读对话目录的发布能力适配。
 *
 * <p>每次取用当前目录 Bean；未装配目录时返回不可用，允许宿主提供任意契约实现。</p>
 *
 * <p>客户端选择顺序：默认客户端优先（UI 里通常配的是默认模型），
 * 拿不到再取注册表里的第一个——只要求「能对话」，不在这里做模型路由。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public class RegistryReleaseAiCapability implements ReleaseAiCapability {

    /**
     * 只读对话目录提供者
     */
    private final ObjectProvider<ChatClientCatalog> registryProvider;

    /**
     * 构造
     *
     * @param registryProvider 只读对话目录提供者
     */
    public RegistryReleaseAiCapability(ObjectProvider<ChatClientCatalog> registryProvider) {
        this.registryProvider = registryProvider;
    }

    @Override
    public boolean available() {
        return client() != null;
    }

    @Override
    public Set<String> providers() {
        try {
            ChatClientCatalog registry = registryProvider.getIfAvailable();
            if (registry == null) {
                return Set.of();
            }
            return new LinkedHashSet<>(registry.getProviders());
        } catch (Exception e) {
            return Set.of();
        }
    }

    @Override
    public Set<String> models() {
        try {
            ChatClientCatalog registry = registryProvider.getIfAvailable();
            if (registry == null) {
                return Set.of();
            }
            return new LinkedHashSet<>(registry.getModels());
        } catch (Exception e) {
            return Set.of();
        }
    }

    @Override
    public String chat(String prompt) {
        ChatClient client = client();
        if (client == null) {
            throw new IllegalStateException("没有可用的 AI 对话客户端");
        }
        return client.chatSync(prompt);
    }

    /**
     * 取一个可用客户端：默认优先，其次注册表第一个。
     *
     * @return 客户端；都没有返回 null
     */
    private ChatClient client() {
        ChatClientCatalog registry = registryProvider.getIfAvailable();
        if (registry == null) {
            return null;
        }
        ChatClient def = registry.getDefault();
        if (def != null) {
            return def;
        }
        for (ChatClient c : registry.getAll()) {
            if (c != null) {
                return c;
            }
        }
        return null;
    }
}
