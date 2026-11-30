package com.chua.starter.account.channel.support;

import com.chua.starter.account.channel.service.ProviderCreditLoginService;
import com.chua.starter.datasearch.credit.support.CreditTokens;

import java.util.List;
import java.util.Map;

/**
 * 渠道余额令牌续期资格与到期策略。
 *
 * <p>渠道级续期开关、JWT 提前窗口与不透明令牌保活周期统一在渠道模块判定；
 * 调用方提供当前时间，调度时机与运行计数仍由各宿主负责。</p>
 *
 * @author CH
 */
public final class AccountChannelCreditRenewalPolicy {

    /** 到期前提前续期窗口（分钟）。 */
    public static final long DEFAULT_AHEAD_MINUTES = 30;

    /** 无到期时间令牌的保活回访周期（分钟）。 */
    public static final long DEFAULT_INTERVAL_MINUTES = 720;

    /** 工具类不允许外部实例化。 */
    private AccountChannelCreditRenewalPolicy() {
    }

    /**
     * 是否为「可参与续期」的供应商：用过账密登录或显式配置了登录钩子 + 渠道级续期开关未显式关闭。
     *
     * <p>账密登录是令牌来源，不是查询实现：保存供应商时会清除 {@code extra.credit_kind}，
     * 因此不能再要求 {@code credit_kind=account-login}。登录成功时服务端会写入
     * {@code extra.credit_login_used=true}；显式配置登录页或截获钩子的供应商同样视为候选。
     * 是否真正可续期还要看执行服务的 SPI 能力声明，不支持的候选由执行服务返回 skipped。</p>
     *
     * @param extra 供应商扩展配置
     * @return 是否参与续期巡检
     */
    public static boolean isRenewalCandidate(Map<String, Object> extra) {
        if (extra == null) {
            return false;
        }
        Object enabled = extra.get("credit_renew_enabled");
        if (enabled != null && !Boolean.parseBoolean(String.valueOf(enabled))) {
            return false;
        }
        if (ProviderCreditLoginService.KIND.equals(str(extra, "credit_kind"))
                || Boolean.parseBoolean(String.valueOf(extra.get("credit_login_used")))) {
            return true;
        }
        return str(extra, "credit_login_url") != null
                || str(extra, "credit_capture_pattern") != null
                || str(extra, "credit_cookie_name") != null
                || str(extra, "credit_storage_key") != null;
    }

    /**
     * 判断令牌是否「该续期了」。
     *
     * <p>多账号逐 Key 判定：{@code extra.credit_key} 里任一令牌到点即判到点。
     * JWT 按提前窗口判定，不透明令牌按上次续期时间与保活周期判定；从未续期过
     * 的不透明令牌立即到点。非法或非正分钟配置回落缺省值。</p>
     *
     * @param extra 供应商扩展配置
     * @param now 当前时间（epoch 毫秒）
     * @return 是否该续期
     */
    public static boolean isDue(Map<String, Object> extra, long now) {
        if (extra == null) {
            return false;
        }
        List<String> keys = ProviderCreditLoginService.splitCreditKeys(str(extra, "credit_key"));
        if (keys.isEmpty()) {
            return false;
        }
        long ahead = minutes(extra, "credit_renew_ahead_minutes", DEFAULT_AHEAD_MINUTES);
        long interval = minutes(extra, "credit_renew_interval_minutes", DEFAULT_INTERVAL_MINUTES);
        Long last = longOf(extra.get("credit_last_renew_at"));
        for (String token : keys) {
            Long expireAt = CreditTokens.expireAtMs(token);
            if (expireAt != null) {
                if (now >= expireAt - ahead * 60_000L) {
                    return true;
                }
            } else if (last == null || now >= last + interval * 60_000L) {
                return true;
            }
        }
        return false;
    }

    /**
     * 读扩展配置里的字符串值。
     *
     * @param map 扩展配置
     * @param key 键名
     * @return 非空字符串；空为 null
     */
    private static String str(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v);
        return s.isBlank() ? null : s;
    }

    /**
     * 读扩展配置里的分钟数（非法 / 非正值回落缺省）。
     *
     * @param map 扩展配置
     * @param key 键名
     * @param fallback 缺省值
     * @return 分钟数
     */
    private static long minutes(Map<String, Object> map, String key, long fallback) {
        Object v = map.get(key);
        if (v instanceof Number n) {
            return n.longValue() <= 0 ? fallback : n.longValue();
        }
        try {
            long parsed = v == null ? fallback : Long.parseLong(String.valueOf(v).trim());
            return parsed <= 0 ? fallback : parsed;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * 读扩展配置里的长整数（非法回落 null）。
     *
     * @param v 原值
     * @return 长整数；解析失败为 null
     */
    private static Long longOf(Object v) {
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            return v == null ? null : Long.parseLong(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
