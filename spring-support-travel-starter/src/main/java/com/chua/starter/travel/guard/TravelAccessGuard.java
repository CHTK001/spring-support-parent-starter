package com.chua.starter.travel.guard;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * 时间回溯写端点的准入判定（不涉及用户身份，只做「机器调用」闸门）。
 *
 * <p>两类模式：</p>
 * <ul>
 *   <li><b>配了令牌</b>（{@code plugin.travel.access-token}）：请求必须带
 *       {@code X-Travel-Token} 或 {@code Authorization: Bearer}，常量时间比较；</li>
 *   <li><b>未配令牌</b>：只放行回环与本机私网（{@code allow-private-network=true} 时），
 *       公网来源一律拒绝——避免无鉴权的清理/捕获启停暴露到网络。</li>
 * </ul>
 *
 * <p>本类只管「这次调用能不能进来」；用户级权限（管理员角色）仍由宿主网关或
 * 平台鉴权体系负责。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
public final class TravelAccessGuard {

    private final String token;

    private final boolean allowPrivateNetwork;

    /**
     * 构造。
     *
     * @param token               访问令牌（空表示仅回环/私网）
     * @param allowPrivateNetwork 未配令牌时是否放行私网来源
     */
    public TravelAccessGuard(String token, boolean allowPrivateNetwork) {
        this.token = token == null ? "" : token.trim();
        this.allowPrivateNetwork = allowPrivateNetwork;
    }

    /**
     * 判定是否放行。
     *
     * @param remoteAddr    客户端地址（{@code request.getRemoteAddr()}）
     * @param authorization {@code Authorization} 头（可空）
     * @param travelToken   {@code X-Travel-Token} 头（可空）
     * @return 放行返回 true
     */
    public boolean allowed(String remoteAddr, String authorization, String travelToken) {
        if (!token.isEmpty()) {
            String presented = travelToken == null || travelToken.isBlank() ? bearer(authorization) : travelToken.trim();
            return constantTimeEquals(token, presented);
        }
        if (isLoopback(remoteAddr)) {
            return true;
        }
        return allowPrivateNetwork && isPrivate(remoteAddr);
    }

    /**
     * 解析 Bearer 令牌。
     *
     * @param authorization 头值
     * @return 令牌；不是 Bearer 返回空串
     */
    private static String bearer(String authorization) {
        if (authorization == null) {
            return "";
        }
        String value = authorization.trim();
        if (value.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return value.substring(7).trim();
        }
        return "";
    }

    /**
     * 常量时间比较（长度不同也走比较，避免时序侧信道）。
     *
     * @param expected 期望值
     * @param actual   实际值
     * @return 相等返回 true
     */
    private static boolean constantTimeEquals(String expected, String actual) {
        if (actual == null) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 是否回环地址。
     *
     * @param addr 地址
     * @return 回环返回 true
     */
    static boolean isLoopback(String addr) {
        if (addr == null || addr.isBlank()) {
            return false;
        }
        String value = addr.trim().toLowerCase(Locale.ROOT);
        return value.startsWith("127.")
                || value.equals("::1")
                || value.equals("0:0:0:0:0:0:0:1")
                || value.equals("localhost");
    }

    /**
     * 是否本机私网/链路本地地址。
     *
     * @param addr 地址
     * @return 私网返回 true
     */
    static boolean isPrivate(String addr) {
        if (addr == null || addr.isBlank()) {
            return false;
        }
        String value = addr.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("10.") || value.startsWith("192.168.")
                || value.startsWith("169.254.") || value.startsWith("fc") || value.startsWith("fd")
                || value.startsWith("fe80")) {
            return true;
        }
        if (value.startsWith("172.")) {
            int index = value.indexOf('.', 4);
            if (index > 4) {
                try {
                    int second = Integer.parseInt(value.substring(4, index));
                    return second >= 16 && second <= 31;
                } catch (NumberFormatException e) {
                    return false;
                }
            }
        }
        return false;
    }
}
