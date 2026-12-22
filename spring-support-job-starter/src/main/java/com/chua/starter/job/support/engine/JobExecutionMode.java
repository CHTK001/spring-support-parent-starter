package com.chua.starter.job.support.engine;

/**
 * 任务执行模式。
 *
 * <p>本地引擎只支持 STANDALONE（现有无参 JobHandler 契约）；
 * 外部引擎（如 PowerJob）可声明 BROADCAST / MAP / MAP_REDUCE，
 * 但这些模式需要引擎侧的执行上下文与分片协议，治理层必须按
 * {@link JobEngineCapabilities} 开关，不得假设所有引擎都支持。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public enum JobExecutionMode {

    /**
     * 单机执行：一次派发到一个节点
     */
    STANDALONE,

    /**
     * 广播执行：所有节点各执行一次
     */
    BROADCAST,

    /**
     * 并行分片，无聚合
     */
    MAP,

    /**
     * 并行分片，最后聚合一次
     */
    MAP_REDUCE
}
