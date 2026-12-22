package com.chua.starter.ai.capability.agent;

import com.chua.starter.ai.capability.error.AiCapabilityException;
import com.chua.starter.ai.capability.setting.GlobalSettingReader;
import com.chua.starter.ai.capability.setting.UserIdentityProvider;
import lombok.extern.slf4j.Slf4j;

/**
 * 会话聊天与手动子 Agent 调用共用的工具访问策略。
 *
 * <p>读取全局设置中的普通账号工具开关（{@code runtime.user_tool_access}，管理员不受限），
 * 并在创建运行记录或子运行时之前检查登录身份与工具访问权限。身份与管理员判定经
 * {@link UserIdentityProvider} 契约取得，不直接依赖业务侧 OAuth 会话。</p>
 *
 * @author CH
 */
@Slf4j
public class AgentToolAccessPolicy {

    /**
     * 平台全局设置读取契约。
     */
    private final GlobalSettingReader settings;

    /**
     * 当前用户身份提供者。
     */
    private final UserIdentityProvider identity;

    /**
     * 构造工具访问策略。
     *
     * @param settings 平台设置契约
     * @param identity 当前用户身份提供者
     */
    public AgentToolAccessPolicy(GlobalSettingReader settings, UserIdentityProvider identity) {
        this.settings = settings;
        this.identity = identity;
    }

    /**
     * 读取普通账号的工具开关；缺省或读取失败时关闭。
     *
     * @return 普通账号是否获准使用工具
     */
    public boolean userToolsEnabled() {
        if (settings == null) {
            return false;
        }
        try {
            return settings.getBool("runtime", "user_tool_access", false);
        } catch (Exception failure) {
            log.warn("[Agent] 读取工具访问设置失败，按关闭处理（{}）", failure.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * 在创建运行记录或子运行时之前检查工具访问权限。
     *
     * @throws AiCapabilityException 当前用户无工具权限（业务侧映射为 403）
     */
    public void requireToolsAllowed() {
        if (identity == null) {
            throw new AiCapabilityException(AiCapabilityException.FORBIDDEN, "请先登录");
        }
        identity.requireUserId();
        if (!identity.isAdmin() && !userToolsEnabled()) {
            throw new AiCapabilityException(AiCapabilityException.FORBIDDEN, "当前账号未获准调用 Agent 工具");
        }
    }
}
