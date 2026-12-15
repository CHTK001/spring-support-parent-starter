package com.chua.starter.common.support.api.hotupdate;

/**
 * 热更新状态（瘦身载体）：一次热更新的阶段与回执。
 *
 * <p>供 {@link HotUpdateFlow} 串联各阶段与前端/日志展示：
 * {@code phase} 取 {@code load/parse/validate/refresh/done/failed}，
 * {@code applied} 表示已真实落运行时，{@code requiresRestart} 表示装配期项需重启。
 * 本类型不做防御之外的任何状态持有——纯数据，无行为。</p>
 *
 * @param assetId  更新资源标识（如 {@code codec:CodecType}）
 * @param phase    当前阶段
 * @param applied  是否已应用到运行时
 * @param requiresRestart 是否必须重启才生效
 * @param message  说明文案（给前端/日志）
 * @param traceId  串联标识（优先取请求头，见 PolicyTraceContext；可空）
 * @author CH
 * @since 4.0.0.52
 */
public record HotUpdateState(
        String assetId,
        String phase,
        boolean applied,
        boolean requiresRestart,
        String message,
        String traceId) {

    /**
     * 紧凑构造：空值归一（phase 空回落 load，assetId/message 空回落空串）。
     */
    public HotUpdateState {
        assetId = assetId == null ? "" : assetId;
        phase = phase == null || phase.isBlank() ? "load" : phase;
        message = message == null ? "" : message;
    }

    /**
     * 已生效。
     *
     * @param assetId 更新资源标识
     * @param traceId 串联标识（可空）
     * @return 完成状态
     */
    public static HotUpdateState done(String assetId, String traceId) {
        return new HotUpdateState(assetId, "done", true, false, "已生效", traceId);
    }

    /**
     * 需重启。
     *
     * @param assetId 更新资源标识
     * @param message 说明
     * @param traceId 串联标识（可空）
     * @return 完成状态
     */
    public static HotUpdateState pendingRestart(String assetId, String message, String traceId) {
        return new HotUpdateState(assetId, "done", false, true, message, traceId);
    }

    /**
     * 失败。
     *
     * @param assetId 更新资源标识
     * @param phase   失败阶段
     * @param message 失败原因
     * @param traceId 串联标识（可空）
     * @return 失败状态
     */
    public static HotUpdateState failed(String assetId, String phase, String message, String traceId) {
        return new HotUpdateState(assetId, phase == null || phase.isBlank() ? "failed" : phase,
                false, false, message, traceId);
    }
}
