package com.chua.starter.job.support.engine;

import java.util.Set;

/**
 * 调度引擎能力快照。
 *
 * <p>治理层据此决定 UI 开关与保存校验，不假设所有引擎支持同一组能力。
 * 值必须是 {@link JobExecutionMode} 的名称集合；空集表示引擎只支持
 * {@link JobExecutionMode#STANDALONE} 之外没有任何扩展模式（等价于只含 STANDALONE）。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public record JobEngineCapabilities(
        Set<String> executionModes,
        boolean workflow,
        boolean broadcast,
        boolean mapReduce,
        boolean instanceStop,
        boolean instanceRetry,
        boolean workerManagement,
        boolean onlineLog
) {

    /**
     * 是否支持指定执行模式。
     *
     * @param mode 执行模式名
     * @return 支持返回 true
     */
    public boolean supports(String mode) {
        return mode != null && executionModes.contains(mode);
    }
}
