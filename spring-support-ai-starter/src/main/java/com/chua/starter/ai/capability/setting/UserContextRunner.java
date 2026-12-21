package com.chua.starter.ai.capability.setting;

/**
 * 用户上下文执行器：把一次构建/计算放进指定用户身份上下文（能力模块需要按用户构建 RAG 等实例时使用）。
 *
 * <p>实现由 api 业务侧提供（接入平台 OAuth 会话上下文）；任务结束后恢复原上下文。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface UserContextRunner {

    /**
     * 在指定用户身份上下文中执行任务。
     *
     * @param userId 用户标识；为空时按系统/无用户上下文执行
     * @param task   待执行任务
     */
    void runWith(String userId, Runnable task);
}
