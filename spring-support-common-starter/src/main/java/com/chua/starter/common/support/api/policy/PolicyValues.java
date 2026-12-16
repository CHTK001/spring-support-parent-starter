package com.chua.starter.common.support.api.policy;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 策略配置值解析工具：模块适配器共用。
 *
 * <p>配置值三态：布尔（{@code Boolean} 或 {@code "true"}）、数字（{@code Number} 或数字文本）、
 * 列表（{@code Collection} 或逗号分隔文本）。读不到键时按调用方默认值。</p>
 */
public final class PolicyValues {

    /**
     * 工具类不实例化。
     */
    private PolicyValues() {
    }

    /**
     * 取布尔值。
     *
     * @param config    配置
     * @param key       键
     * @param fallback  缺失时的默认值
     * @return 布尔值
     */
    public static boolean bool(Map<String, Object> config, String key, boolean fallback) {
        Object value = config.get(key);
        if (value == null) {
            return fallback;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        return Boolean.parseBoolean(String.valueOf(value).trim());
    }

    /**
     * 取文本值。
     *
     * @param config   配置
     * @param key      键
     * @param fallback 缺失时的默认值
     * @return 文本值
     */
    public static String text(Map<String, Object> config, String key, String fallback) {
        Object value = config.get(key);
        if (value == null) {
            return fallback;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? fallback : text;
    }

    /**
     * 取数字值。
     *
     * @param config   配置
     * @param key      键
     * @param fallback 缺失时的默认值
     * @return 数字值
     */
    public static long number(Map<String, Object> config, String key, long fallback) {
        Object value = config.get(key);
        if (value == null) {
            return fallback;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * 取集合值（Collection 或逗号分隔文本）。
     *
     * @param config 配置
     * @param key    键
     * @return 去空去重保序集合
     */
    public static Set<String> set(Map<String, Object> config, String key) {
        Object value = config.get(key);
        Set<String> result = new LinkedHashSet<>();
        if (value == null) {
            return result;
        }
        if (value instanceof Collection<?> collection) {
            for (Object item : collection) {
                add(result, item);
            }
            return result;
        }
        for (String part : String.valueOf(value).split(",")) {
            add(result, part);
        }
        return result;
    }

    /**
     * 取列表值（Collection 或逗号分隔文本），保留出现顺序。
     *
     * @param config 配置
     * @param key    键
     * @return 去空列表
     */
    public static java.util.List<String> list(Map<String, Object> config, String key) {
        return list((Object) config.get(key));
    }

    /**
     * 取列表值（单值或集合，兼容 validate 收到的原始值）。
     *
     * @param value 原始值
     * @return 去空列表
     */
    public static java.util.List<String> list(Object value) {
        java.util.List<String> result = new java.util.ArrayList<>();
        if (value == null) {
            return result;
        }
        if (value instanceof Collection<?> collection) {
            for (Object item : collection) {
                if (item != null) {
                    String text = String.valueOf(item).trim();
                    if (!text.isEmpty()) {
                        result.add(text);
                    }
                }
            }
            return result;
        }
        for (String part : String.valueOf(value).split(",")) {
            String text = part.trim();
            if (!text.isEmpty()) {
                result.add(text);
            }
        }
        return result;
    }

    /**
     * 加入非空项。
     *
     * @param target 目标集合
     * @param item   值
     */
    private static void add(Set<String> target, Object item) {
        if (item == null) {
            return;
        }
        String text = String.valueOf(item).trim();
        if (!text.isEmpty()) {
            target.add(text);
        }
    }
}
