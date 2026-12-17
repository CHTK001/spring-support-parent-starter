package com.chua.starter.lowcode.model;

/**
 * 发布快照保留策略。
 *
 * <p>两项都是「0 表示不限制」，默认保留最近 20 个版本、180 天。
 * 裁剪永远跳过当前发布版本：哪怕它超龄，也不能删掉线上正在用的快照。</p>
 *
 * @param maxVersionsPerPage 每页最多保留的发布版本数，0 不限制
 * @param maxAgeDays         快照最长保留天数，0 不限制
 * @author CH
 * @since 4.0.0.51
 */
public record LowcodeRetention(int maxVersionsPerPage, int maxAgeDays) {

    /**
     * 默认策略：最近 20 个版本、180 天。
     */
    public static final LowcodeRetention DEFAULT = new LowcodeRetention(20, 180);

    /**
     * 紧凑构造器：负值按 0（不限制）处理，避免配置写错导致「全删」。
     */
    public LowcodeRetention {
        maxVersionsPerPage = Math.max(maxVersionsPerPage, 0);
        maxAgeDays = Math.max(maxAgeDays, 0);
    }

    /**
     * 计算超龄截止时间。
     *
     * @param nowMillis 当前时间
     * @return 早于该时间的快照超龄；不限制时返回 0
     */
    public long cutoffMillis(long nowMillis) {
        if (maxAgeDays <= 0) {
            return 0L;
        }
        return nowMillis - maxAgeDays * 24L * 60L * 60L * 1000L;
    }
}
