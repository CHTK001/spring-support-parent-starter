package com.chua.starter.mcp.support.tool;

import java.util.Map;

/**
 * MCP 工具调用的参数视图。
 *
 * <p>封装 JSON-RPC 传入的参数 Map，提供带校验的类型读取：缺失必填项、
 * 数字格式非法时抛出 {@link IllegalArgumentException}，由框架转成
 * {@code isError=true} 的工具结果，避免把原始 {@link ClassCastException}
 * 暴露给客户端。</p>
 *
 * @param values 原始参数，允许为 null
 * @author CH
 * @since 4.0.0.51
 */
public record McpToolArguments(Map<String, Object> values) {

    /**
     * 紧凑构造器：null 归一为空 Map，非空做防御性拷贝
     */
    public McpToolArguments {
        values = values == null ? Map.of() : Map.copyOf(values);
    }

    /**
     * 读取可选字符串参数
     *
     * @param name 参数名
     * @return 参数值，缺失或空白返回 null
     */
    public String string(String name) {
        Object value = values.get(name);
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    /**
     * 读取必填字符串参数
     *
     * @param name 参数名
     * @return 参数值
     * @throws IllegalArgumentException 参数缺失或空白
     */
    public String requireString(String name) {
        String value = string(name);
        if (value == null) {
            throw new IllegalArgumentException("缺少必填参数: " + name);
        }
        return value;
    }

    /**
     * 读取可选整数参数
     *
     * @param name 参数名
     * @return 参数值，缺失返回 null
     * @throws IllegalArgumentException 参数不是整数
     */
    public Long longValue(String name) {
        Object value = values.get(name);
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            if (number instanceof Double || number instanceof Float) {
                double decimal = number.doubleValue();
                if (decimal != Math.rint(decimal)) {
                    throw new IllegalArgumentException("参数 " + name + " 必须是整数: " + decimal);
                }
            }
            return number.longValue();
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("参数 " + name + " 必须是整数: " + text);
        }
    }

    /**
     * 读取必填整数参数
     *
     * @param name 参数名
     * @return 参数值
     * @throws IllegalArgumentException 参数缺失或不是整数
     */
    public Long requireLong(String name) {
        Long value = longValue(name);
        if (value == null) {
            throw new IllegalArgumentException("缺少必填参数: " + name);
        }
        return value;
    }

    /**
     * 读取可选整数参数（缺省值兜底）
     *
     * @param name         参数名
     * @param defaultValue 缺省值
     * @return 参数值或缺省值
     */
    public long longValue(String name, long defaultValue) {
        Long value = longValue(name);
        return value == null ? defaultValue : value;
    }
}
