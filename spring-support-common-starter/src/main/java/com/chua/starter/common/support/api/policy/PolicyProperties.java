package com.chua.starter.common.support.api.policy;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 统一策略中心配置（{@code plugin.policy.*}）。
 *
 * <p>策略文件默认落在 {@code ${user.home}/.chua/policy/policy.csv}；
 * {@code plugin.policy.file} 可改。{@code plugin.policy.enable=false} 时策略中心
 * 整体不装配（各模块回落 YAML），{@code engine} 指定存储引擎键
 * （当前仅 {@code file} 一个实现，后续可扩展）。</p>
 */
@ConfigurationProperties(prefix = "plugin.policy", ignoreInvalidFields = true)
public class PolicyProperties {

    /**
     * 是否启用统一策略中心（默认开启；关闭时各模块走 YAML）。
     */
    private boolean enable = true;

    /**
     * 存储引擎键（默认 {@code file}）。
     */
    private String engine = "file";

    /**
     * 策略文件路径（默认 {@code ${user.home}/.chua/policy/policy.csv}，支持 {@code ~} 前缀）。
     */
    private String file = "~/.chua/policy/policy.csv";

    /**
     * 策略文件外部变更轮询间隔（毫秒，默认 5000）。
     * 设为 0 或负数关闭轮询（手工改文件需重启或点页面「重新应用」）。
     */
    private long watchIntervalMs = 5000L;

    /**
     * 是否按应用名隔离策略文件（默认开启）。
     *
     * <p>同一台机器上常跑多个宿主（monitor / system / webacc / datalake / payment），
     * 若共用 {@code ~/.chua/policy/policy.csv}，各 JVM 会互相覆盖对方的写入，
     * 且彼此的 mtime 轮询会互相触发。开启后未显式配置 {@code file} 时，
     * 路径变为 {@code ~/.chua/policy/<spring.application.name>/policy.csv}；
     * 显式配置的 {@code file} 一律原样使用，不做任何改写。</p>
     */
    private boolean isolateByApp = true;

    /**
     * 取得启用开关。
     *
     * @return 是否启用
     */
    public boolean isEnable() {
        return enable;
    }

    /**
     * 设置启用开关。
     *
     * @param enable 是否启用
     */
    public void setEnable(boolean enable) {
        this.enable = enable;
    }

    /**
     * 取得存储引擎键。
     *
     * @return 引擎键
     */
    public String getEngine() {
        return engine;
    }

    /**
     * 设置存储引擎键。
     *
     * @param engine 引擎键
     */
    public void setEngine(String engine) {
        this.engine = engine;
    }

    /**
     * 取得策略文件路径。
     *
     * @return 文件路径
     */
    public String getFile() {
        return file;
    }

    /**
     * 设置策略文件路径。
     *
     * @param file 文件路径
     */
    public void setFile(String file) {
        this.file = file;
    }

    /**
     * 取得文件变更轮询间隔（毫秒）。
     *
     * @return 间隔毫秒，&lt;=0 表示关闭轮询
     */
    public long getWatchIntervalMs() {
        return watchIntervalMs;
    }

    /**
     * 设置文件变更轮询间隔（毫秒）。
     *
     * @param watchIntervalMs 间隔毫秒，&lt;=0 关闭
     */
    public void setWatchIntervalMs(long watchIntervalMs) {
        this.watchIntervalMs = watchIntervalMs;
    }

    /**
     * 是否按应用名隔离策略文件。
     *
     * @return true 表示按 {@code spring.application.name} 分目录
     */
    public boolean isIsolateByApp() {
        return isolateByApp;
    }

    /**
     * 设置是否按应用名隔离策略文件。
     *
     * @param isolateByApp true 表示按应用名分目录
     */
    public void setIsolateByApp(boolean isolateByApp) {
        this.isolateByApp = isolateByApp;
    }
}
