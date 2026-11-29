package com.chua.starter.server.support.schedule;

import java.util.List;

/**
 * 发布业务使用的排期契约；调度引擎适配由独立扩展提供。
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface ReleaseTaskScheduler {

    /**
     * 注册业务处理器，名称与任务键一致。
     *
     * @param handler 发布业务处理器
     */
    void register(Handler handler);

    /**
     * 撤销处理器注册。
     *
     * @param jobKey 任务键
     */
    void deregister(String jobKey);

    /**
     * 登记本地 cron 任务，错过触发不补跑，同一任务不并发执行。
     *
     * @param task 不可变的任务规格
     * @return 是否登记成功
     */
    boolean declare(Task task);

    /**
     * 移除任务台账，处理器由调用方另行撤销。
     *
     * @param jobKey 任务键
     * @return 是否移除成功
     */
    boolean remove(String jobKey);

    /**
     * 查询分组内的任务运行态。
     *
     * @param group 任务分组
     * @return 运行态列表
     */
    List<TaskState> list(String group);

    /**
     * 查询单个任务运行态。
     *
     * @param jobKey 任务键
     * @return 运行态，任务不存在时为 null
     */
    TaskState runtime(String jobKey);

    /**
     * 发布任务规格。
     *
     * @param jobKey 任务键，同时作为业务编号与处理器名
     * @param jobName 显示名称
     * @param group 分组
     * @param cron cron 表达式
     * @param description 说明
     * @param parameter 执行参数
     * @param author 负责人
     */
    record Task(String jobKey, String jobName, String group, String cron,
                String description, String parameter, String author) {
    }

    /**
     * 发布界面及残留任务清理需要的运行态。
     *
     * @param jobKey 任务键
     * @param nextFireMs 下次触发时间
     * @param lastFireMs 上次触发时间
     * @param enabled 是否启用
     */
    record TaskState(String jobKey, long nextFireMs, long lastFireMs, boolean enabled) {
    }

    /**
     * 由发布模块实现的处理器，不暴露调度引擎上下文。
     */
    interface Handler {

        /** @return 与任务键一致的处理器名称 */
        String name();

        /** @return 处理器说明 */
        String desc();

        /** @param parameter 当前执行参数 */
        void execute(String parameter);
    }
}
