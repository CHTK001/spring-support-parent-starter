package com.chua.starter.oauth.client.support.policy;

import com.chua.starter.common.support.api.policy.PolicyApplyResult;
import com.chua.starter.common.support.api.policy.PolicyModule;
import com.chua.starter.common.support.api.policy.PolicyValues;
import com.chua.starter.oauth.client.support.filter.AuthFilter;
import com.chua.starter.oauth.client.support.properties.AuthClientProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * OAuth 策略模块适配（注册进统一策略中心）：只管真正可热更的两项——
 * 动态白名单（经既有 {@link AuthClientProperties#addWhitelist} 入口，下一次请求即生效）
 * 与 {@code useDefaultWhitelist}（内置白名单是否参与，改后下一次请求生效）。
 *
 * <p>其余 OAuth 配置（总开关 {@code enable}、协议、地址、加密方式等）在装配期
 * 决定 Bean 是否创建，运行期改了不重启不生效——本适配器如实回执
 * {@code requiresRestart=true}，不在值里伪装。</p>
 */
@Slf4j
@RequiredArgsConstructor
public class OauthPolicyModule implements PolicyModule {

    /**
     * 模块键。
     */
    public static final String NAME = "oauth";

    /**
     * OAuth 配置持有者。
     */
    private final AuthClientProperties properties;

    /**
     * AuthFilter（可缺失时走属性直写）。
     */
    private final ObjectProvider<AuthFilter> authFilterProvider;

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String displayName() {
        return "OAuth 鉴权";
    }

    @Override
    public List<String> keys() {
        return List.of("dynamicWhitelist", "useDefaultWhitelist", "enable", "protocol", "address", "encryption", "enableEncryption");
    }

    @Override
    public PolicyApplyResult apply(String trigger, Map<String, Object> config) {
        boolean restart = false;
        if (config.containsKey("dynamicWhitelist")) {
            Set<String> wanted = PolicyValues.set(config, "dynamicWhitelist");
            // 整表替换：先清动态集，再逐个加回（与 OAuthWhitelistController 同口径）
            properties.clearDynamicWhitelist();
            AuthFilter filter = authFilterProvider.getIfAvailable();
            for (String pattern : wanted) {
                if (filter != null) {
                    filter.addWhitelist(pattern);
                } else {
                    properties.addWhitelist(pattern);
                }
            }
            log.info("[policy:oauth] 动态白名单已更新: {} 条，下一次请求生效", wanted.size());
        }
        if (config.containsKey("useDefaultWhitelist")) {
            boolean useDefault = PolicyValues.bool(config, "useDefaultWhitelist", properties.isUseDefaultWhitelist());
            properties.setUseDefaultWhitelist(useDefault);
        }
        // 以下为装配期项：只记录意图，如实回执需重启
        if (config.containsKey("enable") || config.containsKey("protocol")
                || config.containsKey("address") || config.containsKey("encryption")
                || config.containsKey("enableEncryption")) {
            restart = true;
        }
        if (restart) {
            return PolicyApplyResult.pendingRestart(NAME,
                    "OAuth 装配期配置（开关/协议/地址/加密）已保存，需重启进程后生效；动态白名单已即时生效");
        }
        return PolicyApplyResult.ok(NAME);
    }
}
