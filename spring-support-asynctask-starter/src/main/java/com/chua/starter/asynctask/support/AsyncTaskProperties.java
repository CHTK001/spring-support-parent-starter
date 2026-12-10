package com.chua.starter.asynctask.support;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 异步任务配置（前缀 {@code plugin.asynctask}）。
 *
 * @since 4.0.0.51
 * @author CH
 */
@ConfigurationProperties(prefix = AsyncTaskProperties.PRE)
public class AsyncTaskProperties {

    /**
     * 配置前缀
     */
    public static final String PRE = "plugin.asynctask";

    /**
     * 是否启用
     */
    private boolean enabled = true;

    /**
     * 节点标识，留空按运行时名推导
     */
    private String nodeId = "";

    /**
     * 全局最大并发
     */
    private int maxRunning = 16;

    /**
     * 受理队列容量
     */
    private int queueCapacity = 1024;

    /**
     * 默认超时毫秒，0 表示不限
     */
    private long defaultTimeoutMs = 0L;

    /**
     * 完成记录保留条数
     */
    private int retainCompleted = 1000;

    /**
     * 台账类型：mybatis（宿主有 MyBatis 时默认）/ memory
     */
    private String storeType = "mybatis";

    /**
     * 推送配置
     */
    private Push push = new Push();

    /**
     * 是否启用。
     *
     * @return 启用返回 true
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 设置是否启用。
     *
     * @param value 启用
     */
    public void setEnabled(boolean value) {
        this.enabled = value;
    }

    /**
     * 节点标识。
     *
     * @return 标识
     */
    public String getNodeId() {
        return nodeId;
    }

    /**
     * 设置节点标识。
     *
     * @param value 标识
     */
    public void setNodeId(String value) {
        this.nodeId = value;
    }

    /**
     * 全局最大并发。
     *
     * @return 并发
     */
    public int getMaxRunning() {
        return maxRunning;
    }

    /**
     * 设置全局最大并发。
     *
     * @param value 并发
     */
    public void setMaxRunning(int value) {
        this.maxRunning = value;
    }

    /**
     * 队列容量。
     *
     * @return 容量
     */
    public int getQueueCapacity() {
        return queueCapacity;
    }

    /**
     * 设置队列容量。
     *
     * @param value 容量
     */
    public void setQueueCapacity(int value) {
        this.queueCapacity = value;
    }

    /**
     * 默认超时毫秒。
     *
     * @return 毫秒
     */
    public long getDefaultTimeoutMs() {
        return defaultTimeoutMs;
    }

    /**
     * 设置默认超时毫秒。
     *
     * @param value 毫秒
     */
    public void setDefaultTimeoutMs(long value) {
        this.defaultTimeoutMs = value;
    }

    /**
     * 完成记录保留条数。
     *
     * @return 条数
     */
    public int getRetainCompleted() {
        return retainCompleted;
    }

    /**
     * 设置完成记录保留条数。
     *
     * @param value 条数
     */
    public void setRetainCompleted(int value) {
        this.retainCompleted = value;
    }

    /**
     * 台账类型。
     *
     * @return 类型
     */
    public String getStoreType() {
        return storeType;
    }

    /**
     * 设置台账类型。
     *
     * @param value 类型
     */
    public void setStoreType(String value) {
        this.storeType = value;
    }

    /**
     * 推送配置。
     *
     * @return 配置
     */
    public Push getPush() {
        return push;
    }

    /**
     * 设置推送配置。
     *
     * @param value 配置
     */
    public void setPush(Push value) {
        this.push = value == null ? new Push() : value;
    }

    /**
     * 推送配置。
     *
     * @since 4.0.0.51
     * @author CH
     */
    public static class Push {

        /**
         * 是否启用 SSE 端点
         */
        private boolean sse = true;

        /**
         * 是否启用 Socket 广播
         */
        private boolean socket = true;

        /**
         * Socket 事件名
         */
        private String event = "asynctask:progress";

        /**
         * SSE。
         *
         * @return 启用返回 true
         */
        public boolean isSse() {
            return sse;
        }

        /**
         * 设置 SSE 开关。
         *
         * @param value 开关
         */
        public void setSse(boolean value) {
            this.sse = value;
        }

        /**
         * Socket 广播开关。
         *
         * @return 启用返回 true
         */
        public boolean isSocket() {
            return socket;
        }

        /**
         * 设置 Socket 广播开关。
         *
         * @param value 开关
         */
        public void setSocket(boolean value) {
            this.socket = value;
        }

        /**
         * Socket 事件名。
         *
         * @return 事件名
         */
        public String getEvent() {
            return event;
        }

        /**
         * 设置 Socket 事件名。
         *
         * @param value 事件名
         */
        public void setEvent(String value) {
            this.event = value;
        }
    }
}
