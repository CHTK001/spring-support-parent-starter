package com.chua.starter.datapool.support.model;

/**
 * 数据库连接的临时账号覆盖。
 *
 * <p>仅用于本次请求建连，不写入数据源台账，也不允许通过响应回传。
 * 账号为空时沿用台账或应用主数据源已配置的账号；密码允许显式传空串，
 * 供无口令账号使用。</p>
 *
 * @param username 数据库账号
 * @param password 数据库口令
 * @author CH
 * @since 4.0.0.51
 */
public record DbConnectionProperties(String username, String password) {

    /**
     * 规整账号并拒绝只覆盖口令的请求。
     */
    public DbConnectionProperties {
        username = username == null ? null : username.trim();
        if ((username == null || username.isBlank()) && password != null && !password.isBlank()) {
            throw new IllegalArgumentException("覆盖数据库口令时必须同时提供账号");
        }
    }

    /**
     * 是否显式覆盖了数据库账号。
     *
     * @return true=使用临时账号建连
     */
    public boolean hasUsername() {
        return username != null && !username.isBlank();
    }

    /**
     * 日志与异常信息不输出口令。
     *
     * @return 脱敏后的账号描述
     */
    @Override
    public String toString() {
        return "DbConnectionProperties[username=" + username + ", password=******]";
    }
}
