package com.chua.starter.datapool.support.spi.cdc;

import java.util.List;

/**
 * CDC 可用性探测结果。
 *
 * <p>之所以把「不可用原因」和「修复建议」拆成两个字段：原因是对当前状态的陈述
 * （{@code binlog_format=STATEMENT}），建议是用户可执行的动作（{@code 设为 ROW 并重启}）。
 * 界面两行都能显示，用户才知道下一步做什么，而不是只知道「不支持」。</p>
 *
 * <p>用 record 表达：纯数据载体，不可变，字段语义集中。</p>
 *
 * @param available 是否可用
 * @param kind      捕获方式标识（如 {@code mysql-binlog}）；不可用时为 null
 * @param detail    一句话结论（可用时说明捕获方式，不可用时说明缺口）
 * @param reasons   不可用原因列表（可用时为空列表）
 * @param hints     修复建议列表（不可用时给出可执行动作，可用时为空列表）
 * @param checks    逐项检查明细，便于界面展开排查
 * @author CH
 * @since 4.0.0.51
 */
public record CdcCapability(boolean available,
                            String kind,
                            String detail,
                            List<String> reasons,
                            List<String> hints,
                            List<Check> checks) {

    /**
     * 紧凑构造器：集合字段做防御性拷贝，避免调用方持有可变引用。
     */
    public CdcCapability {
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
        hints = hints == null ? List.of() : List.copyOf(hints);
        checks = checks == null ? List.of() : List.copyOf(checks);
    }

    /**
     * 构造「可用」结果。
     *
     * @param kind   捕获方式标识
     * @param detail 结论说明
     * @param checks 检查明细
     * @return 可用结果
     */
    public static CdcCapability available(String kind, String detail, List<Check> checks) {
        return new CdcCapability(true, kind, detail, List.of(), List.of(), checks);
    }

    /**
     * 构造「不可用」结果。
     *
     * @param detail  一句话结论
     * @param reasons 不可用原因
     * @param hints   修复建议
     * @param checks  检查明细
     * @return 不可用结果
     */
    public static CdcCapability unavailable(String detail, List<String> reasons,
                                            List<String> hints, List<Check> checks) {
        return new CdcCapability(false, null, detail, reasons, hints, checks);
    }

    /**
     * 单项检查明细。
     *
     * @param name    检查项名称（如 {@code log_bin}）
     * @param passed  是否通过
     * @param actual  实际值（无值时为 null）
     * @param expect  期望值说明
     * @author CH
     * @since 4.0.0.51
     */
    public record Check(String name, boolean passed, String actual, String expect) {
    }
}
