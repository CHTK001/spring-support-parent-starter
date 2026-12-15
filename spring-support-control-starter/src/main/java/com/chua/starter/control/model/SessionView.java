package com.chua.starter.control.model;

/**
 * 远控会话视图。
 *
 * <p>会话级短时令牌原文只在已鉴权的创建响应下发一次（页面立即用于信令握手，
 * 禁写日志、禁进截图）；列表恒为 {@code null}。该会话是否在采集只看其
 * 已连接端，不借全局视频轨道冒充。</p>
 *
 * @param sessionId   会话 ID
 * @param peerCount   连接数
 * @param capturing   该会话是否已有连接端在采集
 * @param sessionToken 会话级短时令牌（仅创建响应下发，列表为空）
 * @author CH
 * @since 4.0.0.51
 */
public record SessionView(String sessionId, int peerCount, boolean capturing, String sessionToken) {

    /**
     * 不带令牌的兼容构造器（列表场景）。
     *
     * @param sessionId 会话 ID
     * @param peerCount 连接数
     * @param capturing 是否正在采集桌面
     */
    public SessionView(String sessionId, int peerCount, boolean capturing) {
        this(sessionId, peerCount, capturing, null);
    }
}
