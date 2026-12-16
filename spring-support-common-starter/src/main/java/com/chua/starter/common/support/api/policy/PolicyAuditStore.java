package com.chua.starter.common.support.api.policy;

import java.util.List;

/**
 * 策略变更审计存储契约。
 *
 * <p>策略中心默认把审计放在内存环形队列（500 条，重启即丢）；
 * 装配了本接口的实现时改为落盘，重启后可查。默认实现
 * {@link FilePolicyAuditStore} 与策略文件同目录、独立 CSV
 * （{@code policy.csv.audit.csv}），复用 FileEngine 的 INSERT/SELECT。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public interface PolicyAuditStore {

    /**
     * 追加一条审计。
     *
     * @param entry 审计条目（密钥已掩码）
     */
    void append(PolicyAuditEntry entry);

    /**
     * 取最近 N 条（新 → 旧）。
     *
     * @param limit 最多条数
     * @return 审计条目
     */
    List<PolicyAuditEntry> tail(int limit);

    /**
     * 是否可用（初始化失败时为 false，策略中心回落内存环形）。
     *
     * @return true 表示可落盘
     */
    boolean available();
}
