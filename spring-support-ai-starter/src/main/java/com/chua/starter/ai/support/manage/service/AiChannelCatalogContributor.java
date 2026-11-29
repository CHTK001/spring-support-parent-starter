package com.chua.starter.ai.support.manage.service;

import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.view.AccountChannelCatalogContributor;
import com.chua.starter.ai.support.chat.RouterGroupService;
import com.chua.starter.ai.support.registry.ChatClientRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 对渠道列表的只读展示扩展：路由组虚拟模型与已注册的 Agent 目录。
 *
 * @author CH
 */
@Component
@RequiredArgsConstructor
public class AiChannelCatalogContributor implements AccountChannelCatalogContributor {

    /** 路由组运行时语义。 */
    private final RouterGroupService routerGroupService;
    /** 已注册 Agent 模型的当前视图，不缓存目录。 */
    private final ChatClientRegistry chatClientRegistry;

    @Override
    public void contributeItem(SysAccountChannel provider, Map<String, Object> response) {
        if (routerGroupService.isRouterGroup(provider)) {
            response.put("models", List.of(routerGroupVirtualModel(provider)));
        }
    }

    @Override
    public void contributeCatalog(List<Map<String, Object>> items) {
        List<String> registeredAgentModels = new ArrayList<>(chatClientRegistry.getRegisteredAgentModels());
        if (!registeredAgentModels.isEmpty()) {
            items.add(0, buildAgentProvider(registeredAgentModels));
        }
    }

    /** 路由组仅在列表中暴露一个可选的虚拟模型，不写入模型资产。 */
    private Map<String, Object> routerGroupVirtualModel(SysAccountChannel provider) {
        String providerId = provider.getProviderId();
        String modelName = provider.getName() == null || provider.getName().isBlank()
                ? providerId : provider.getName();
        Map<String, Object> model = new LinkedHashMap<>(16);
        model.put("provider_id", providerId);
        model.put("model", modelName);
        model.put("id", providerId + ":" + modelName);
        model.put("modelType", "text");
        model.put("enabled", Boolean.TRUE.equals(provider.getEnabled()));
        model.put("sort_order", 0);
        model.put("alias", modelName);
        model.put("router_group", true);
        Map<String, Object> capability = new LinkedHashMap<>(4);
        capability.put("task", "chat");
        capability.put("traits", List.of("input:text", "output:text"));
        model.put("capabilities", List.of(capability));
        return model;
    }

    /** 已注册 Agent 模型按原顺序投影，并置于持久化渠道目录之前。 */
    private Map<String, Object> buildAgentProvider(List<String> modelNames) {
        long now = System.currentTimeMillis();
        List<Map<String, Object>> models = new ArrayList<>(8);
        for (String modelName : modelNames) {
            Map<String, Object> model = new LinkedHashMap<>(10);
            model.put("provider_id", "agent");
            model.put("model", modelName);
            model.put("enabled", true);
            model.put("sort_order", 0);
            model.put("description", "Agent: " + modelName.replace("agent-", ""));
            Map<String, Object> capability = new LinkedHashMap<>(8);
            capability.put("task", "chat");
            capability.put("traits", List.of());
            capability.put("protocol", "agent");
            capability.put("connection_role", "user");
            capability.put("allow_cross_origin_credentials", false);
            capability.put("provider_params", null);
            capability.put("created_at", now);
            capability.put("updated_at", now);
            model.put("capabilities", List.of(capability));
            model.put("created_at", now);
            model.put("updated_at", now);
            models.add(model);
        }
        Map<String, Object> provider = new LinkedHashMap<>(10);
        provider.put("provider_id", "agent");
        provider.put("platform", "agent");
        provider.put("name", "Agent");
        provider.put("base_url", "");
        provider.put("auth_scheme", "none");
        provider.put("has_credentials", false);
        provider.put("models", models);
        provider.put("enabled", true);
        provider.put("sort_order", -1);
        provider.put("created_at", now);
        provider.put("updated_at", now);
        return provider;
    }
}
