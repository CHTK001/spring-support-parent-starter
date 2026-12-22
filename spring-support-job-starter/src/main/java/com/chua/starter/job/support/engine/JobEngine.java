package com.chua.starter.job.support.engine;

import com.chua.common.support.lang.code.PageResult;
import com.chua.starter.job.support.dispatch.JobQuery;
import com.chua.starter.job.support.dispatch.JobRuntime;
import com.chua.starter.job.support.dispatch.JobSpec;

import java.util.List;

/**
 * 调度引擎契约：基座的统一调度门面。
 *
 * <p>本接口只描述「治理面需要的能力」，不描述引擎内部实现（选主、扫描、传输都由实现自理）。
 * 基座以 {@code plugin.job.engine} 选择实现，缺省 {@code local} 保持既有行为完全不变。</p>
 *
 * <h3>定位</h3>
 * <ul>
 *   <li>{@code local}：现有 LeaderLoop + JobRepository + JobSyncBus 的进程内实现；</li>
 *   <li>外部引擎（如 PowerJob）：任务定义仍以本基座台账为唯一控制面，
 *       引擎侧保存执行实例与调度状态，经 externalId 与本基座映射。</li>
 * </ul>
 *
 * <h3>能力边界</h3>
 * <p>不同引擎支持的执行模式不同（STANDALONE / BROADCAST / MAP / MAP_REDUCE）。
 * 治理层必须读取 {@link #capabilities()} 按能力开关 UI 与校验，
 * 不得假设所有引擎都支持同一组执行模式。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface JobEngine {

    /**
     * 引擎名（配置 {@code plugin.job.engine} 的取值）。
     *
     * @return 引擎唯一名，小写
     */
    String name();

    /**
     * 引擎能力清单：治理层据此决定启用哪些 UI 与校验。
     *
     * @return 能力快照，不允许返回 null
     */
    JobEngineCapabilities capabilities();

    /**
     * 登记或更新任务（按 {@code jobKey} 幂等）。
     *
     * @param spec 任务规格
     * @return 成功返回 true
     */
    boolean declare(JobSpec spec);

    /**
     * 修改调度配置并立即生效。
     *
     * @param jobKey       任务键
     * @param scheduleType 调度类型
     * @param scheduleTime 调度配置
     * @return 成功返回 true
     */
    boolean updateSchedule(String jobKey, String scheduleType, String scheduleTime);

    /**
     * 启停任务调度。
     *
     * @param jobKey  任务键
     * @param enabled 启停
     * @return 成功返回 true
     */
    boolean changeStatus(String jobKey, boolean enabled);

    /**
     * 立即触发一次（不改启停与后续调度序列）。
     *
     * @param jobKey 任务键
     * @return 已投递返回 true
     */
    boolean trigger(String jobKey);

    /**
     * 删除任务（引擎侧立即不可调度）。
     *
     * @param jobKey 任务键
     * @return 成功返回 true
     */
    boolean remove(String jobKey);

    /**
     * 读取任务运行态。
     *
     * @param jobKey 任务键
     * @return 运行态，不存在返回 null
     */
    JobRuntime runtime(String jobKey);

    /**
     * 按分组列出任务运行态。
     *
     * @param group 分组，空列全部
     * @return 运行态列表
     */
    List<JobRuntime> list(String group);

    /**
     * 任务运行态分页。
     *
     * @param query 查询条件
     * @return 分页结果
     */
    PageResult<JobRuntime> page(JobQuery query);
}
