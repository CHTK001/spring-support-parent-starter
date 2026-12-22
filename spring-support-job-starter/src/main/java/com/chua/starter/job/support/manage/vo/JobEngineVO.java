package com.chua.starter.job.support.manage.vo;

import com.chua.starter.job.support.engine.JobEngineCapabilities;
import com.chua.starter.job.support.engine.JobExecutionMode;

import java.util.ArrayList;
import java.util.List;

/**
 * 当前调度引擎身份与能力出参。
 *
 * <p>页面按这份快照决定「执行模式 / 工作流 / Worker 治理 / 在线日志」等区块是否出现，
 * 保存任务时也用同一份结果做能力校验，避免出现「选了广播却由本地引擎跑」这类静默错配。</p>
 *
 * @param engine           引擎名（{@code plugin.job.engine} 的生效值）
 * @param executionModes   支持的执行模式，元素是 {@link JobExecutionMode} 的名称，按枚举声明顺序
 * @param workflow         是否支持工作流编排
 * @param broadcast        是否支持广播执行
 * @param mapReduce        是否支持并行分片 / 分片归并
 * @param instanceStop     是否支持停止运行中的实例
 * @param instanceRetry    是否支持失败实例重试
 * @param workerManagement 是否支持 Worker 节点治理
 * @param onlineLog        是否支持实时读取实例运行日志
 * @since 4.0.0.51
 * @author CH
 */
public record JobEngineVO(
        String engine,
        List<String> executionModes,
        boolean workflow,
        boolean broadcast,
        boolean mapReduce,
        boolean instanceStop,
        boolean instanceRetry,
        boolean workerManagement,
        boolean onlineLog) {

    /**
     * 紧凑构造器：集合字段防御性拷贝，保证序列化与外部写入的不可变性。
     */
    public JobEngineVO {
        executionModes = executionModes == null ? List.of() : List.copyOf(executionModes);
    }

    /**
     * 由引擎名与能力快照构造；能力为 null 时按「只有单机执行」处理。
     *
     * @param engine 引擎名
     * @param caps   能力快照
     */
    public JobEngineVO(String engine, JobEngineCapabilities caps) {
        this(engine, orderModes(caps),
                caps != null && caps.workflow(),
                caps != null && caps.broadcast(),
                caps != null && caps.mapReduce(),
                caps != null && caps.instanceStop(),
                caps != null && caps.instanceRetry(),
                caps != null && caps.workerManagement(),
                caps != null && caps.onlineLog());
    }

    private static List<String> orderModes(JobEngineCapabilities caps) {
        List<String> modes = new ArrayList<>();
        for (JobExecutionMode mode : JobExecutionMode.values()) {
            boolean supported = caps == null ? mode == JobExecutionMode.STANDALONE : caps.supports(mode.name());
            if (supported) {
                modes.add(mode.name());
            }
        }
        return modes;
    }
}
