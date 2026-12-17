package com.chua.starter.travel.guard;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 写端点准入判定的单元测试（纯逻辑，覆盖两种模式与来源边界）。
 */
class TravelAccessGuardTest {

    /**
     * 配令牌：必须带正确令牌，来源不限。
     */
    @Test
    void tokenModeRequiresMatchingToken() {
        TravelAccessGuard guard = new TravelAccessGuard("s3cr3t", true);
        assertTrue(guard.allowed("203.0.113.9", "Bearer s3cr3t", null), "Bearer 正确令牌应放行");
        assertTrue(guard.allowed("203.0.113.9", null, "s3cr3t"), "X-Travel-Token 正确令牌应放行");
        assertFalse(guard.allowed("203.0.113.9", "Bearer wrong", null), "错误令牌必须拒绝");
        assertFalse(guard.allowed("203.0.113.9", null, null), "缺令牌必须拒绝");
        assertFalse(guard.allowed("127.0.0.1", null, null), "配令牌时回环也要带令牌");
    }

    /**
     * 未配令牌：回环与私网放行，公网拒绝。
     */
    @Test
    void loopbackAndPrivateNetworkWithoutToken() {
        TravelAccessGuard guard = new TravelAccessGuard("", true);
        assertTrue(guard.allowed("127.0.0.1", null, null), "回环应放行");
        assertTrue(guard.allowed("::1", null, null), "IPv6 回环应放行");
        assertTrue(guard.allowed("192.168.1.5", null, null), "C 类私网应放行");
        assertTrue(guard.allowed("10.1.2.3", null, null), "A 类私网应放行");
        assertTrue(guard.allowed("172.16.3.4", null, null), "B 类私网（172.16-31）应放行");
        assertTrue(guard.allowed("172.31.0.9", null, null), "B 类私网上界应放行");
        assertFalse(guard.allowed("172.32.0.9", null, null), "172.32 不是私网，必须拒绝");
        assertFalse(guard.allowed("203.0.113.9", null, null), "公网必须拒绝");
    }

    /**
     * 关闭私网放行：只留回环。
     */
    @Test
    void disablingPrivateNetworkLeavesOnlyLoopback() {
        TravelAccessGuard guard = new TravelAccessGuard("", false);
        assertTrue(guard.allowed("127.0.0.1", null, null), "回环仍放行");
        assertFalse(guard.allowed("192.168.1.5", null, null), "关闭后私网必须拒绝");
        assertFalse(guard.allowed("10.1.2.3", null, null), "关闭后私网必须拒绝");
    }

    /**
     * 非 Bearer 的 Authorization 不当作令牌。
     */
    @Test
    void nonBearerAuthorizationIsNotAToken() {
        TravelAccessGuard guard = new TravelAccessGuard("s3cr3t", true);
        assertFalse(guard.allowed("127.0.0.1", "Basic s3cr3t", null), "Basic 头不得当令牌使用");
        assertFalse(guard.allowed("127.0.0.1", "s3cr3t", null), "裸值不得当令牌使用");
    }
}
