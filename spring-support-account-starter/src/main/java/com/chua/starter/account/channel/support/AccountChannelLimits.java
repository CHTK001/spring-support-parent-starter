package com.chua.starter.account.channel.support;

import java.util.Map;

/** Provider-wide configured limits; model-specific limits deliberately do not participate. */
public record AccountChannelLimits(int concurrency, int rpm) {
    /** @param extra channel extras @return declared, manual, then form limits, resolved per dimension */
    public static AccountChannelLimits resolve(Map<String, Object> extra) {
        return new AccountChannelLimits(first(extra, "concurrency", "max_concurrency"),
                first(extra, "requests_per_minute", "requests_per_minute"));
    }

    /** @param extra extras @param key canonical key @param form form key @return first positive value, or unlimited */
    private static int first(Map<String, Object> extra, String key, String form) {
        int declared = positive(nested(nested(extra, "provider_limits"), "declared").get(key));
        if (declared > 0) return declared;
        int manual = positive(nested(extra, "limits_manual").get(key));
        return manual > 0 ? manual : positive(extra == null ? null : extra.get(form));
    }

    /** @param map source @param key child key @return child map or empty map */
    private static Map<?, ?> nested(Map<?, ?> map, String key) {
        return map != null && map.get(key) instanceof Map<?, ?> child ? child : Map.of();
    }

    /** @param raw stored scalar @return valid positive integer, otherwise zero */
    private static int positive(Object raw) {
        try {
            int value = new java.math.BigDecimal(String.valueOf(raw)).intValueExact();
            return Math.max(0, value);
        } catch (NumberFormatException | ArithmeticException ignored) {
            return 0;
        }
    }
}
