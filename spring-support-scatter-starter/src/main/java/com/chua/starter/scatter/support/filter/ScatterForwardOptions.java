package com.chua.starter.scatter.support.filter;

/**
 * self-balance 转发容错选项（不可变）。
 *
 * @param timeoutMillis          连接/读取超时（毫秒）；&le;0 用 utils HTTP 缺省
 * @param retries                失败后最大重试次数（依次尝试其它 HTTP 实例）；0 = 不重试
 * @param breakerThreshold       熔断阈值（连续失败次数）；&le;0 关闭熔断
 * @param breakerCooldownMillis  熔断冷却时长（毫秒）
 * @param streaming              是否流式转发响应体（收到响应头即交付、逐块中继）；false 走整段快照
 * @author CH
 * @since 4.0.0.51
 */
public record ScatterForwardOptions(long timeoutMillis, int retries, int breakerThreshold,
                                    long breakerCooldownMillis) {

    /**
     * 紧凑构造器：负值归零，避免非法配置进入运行期。
     */
    public ScatterForwardOptions {
        timeoutMillis = Math.max(0L, timeoutMillis);
        retries = Math.max(0, retries);
        breakerThreshold = Math.max(0, breakerThreshold);
        breakerCooldownMillis = Math.max(0L, breakerCooldownMillis);
    }

    /**
     * 缺省选项：不超时覆盖、不重试、不熔断（与原行为一致）。
     *
     * @return 缺省选项
     */
    public static ScatterForwardOptions defaults() {
        return new ScatterForwardOptions(0L, 0, 0, 30000L);
    }
}
