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

    /**
     * 捕获当前线程的用户上下文快照（供异步/组合式执行线程恢复身份）。
     *
     * <p>默认返回 {@code null}；业务侧实现应返回当前登录身份对象，未登录可返回 {@code null}。</p>
     *
     * @return 当前用户上下文快照
     */
    default Object capture() {
        return null;
    }

    /**
     * 把任务包装为在指定上下文快照中执行。
     *
     * <p>默认原样返回任务；业务侧实现应在任务执行期间恢复 {@code context} 对应用户身份，
     * 结束后还原线程原上下文。</p>
     *
     * @param context {@link #capture()} 返回的上下文快照，可能为 {@code null}
     * @param task    待执行任务
     * @return 包装后的任务
     */
    default Runnable wrap(Object context, Runnable task) {
        return task;
    }
}
