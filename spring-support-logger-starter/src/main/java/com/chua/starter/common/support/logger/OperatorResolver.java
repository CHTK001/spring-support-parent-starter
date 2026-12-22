package com.chua.starter.common.support.logger;

import com.chua.spring.support.utils.RequestUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

import java.lang.reflect.Method;

/**
 * 操作人解析：网关注入头 → 会话 → 请求令牌。
 *
 * <p>操作日志的「谁做的」在两种部署形态下来源不同：</p>
 * <ul>
 *   <li>网关/SSO 前置时由网关注入 {@code X-Username} / {@code X-User-Id}，或登录后写进会话，
 *       这两种走 {@link RequestUtils}；</li>
 *   <li>单体部署（OAuth 服务端与本服务同进程）时没有网关写头，{@code AuthFilter} 也会被
 *       {@code @ConditionalOnMissingClass(SsoServer)} 排除，请求里只剩
 *       {@code Authorization: Bearer} / {@code x-oauth-token}，此时按令牌解析身份。</li>
 * </ul>
 *
 * <p>令牌解析走 {@code AuthClientExecute#getUserResult(token)}（与 {@code /v2/user/me}
 * 同一解析路径）。common-starter 不依赖 oauth-client（依赖倒置），所以这里用反射 + 一次性
 * 类探测：类不存在时永久跳过，任何一步失败都静默返回 {@code null} —— 操作人缺失只是少一个
 * 字段，不能拖垮主流程，但会留 debug 日志便于定位「为什么整列为空」。</p>
 *
 * <p>同类解析只有这一份实现：{@code AbstractLoggerPointcutAdvisor}（{@code @SysLog} 切面）
 * 与备份中心的操作日志写入器都调用本类，避免两处各写一套令牌回退。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public final class OperatorResolver {

    /**
     * 工具类不允许实例化。
     */
    private OperatorResolver() {
    }

    /**
     * 解析当前操作人的用户名。
     *
     * <p>优先网关头/会话，其次令牌；令牌结果里用户名与用户 ID 任一非空即返回，
     * 审计里有一个可追溯的标识比整列为空强。</p>
     *
     * @return 用户名或用户 ID；取不到返回 null
     */
    public static String username() {
        String value = blankToNull(RequestUtils.getUsername());
        return value != null ? value : tokenValue("getUsername");
    }

    /**
     * 解析当前操作人的用户 ID。
     *
     * <p>回退策略同 {@link #username()}。</p>
     *
     * @return 用户 ID；取不到返回 null
     */
    public static String userId() {
        String value = blankToNull(RequestUtils.getUserId());
        return value != null ? value : tokenValue("getUserId");
    }

    /**
     * 空串按「取不到」处理。
     *
     * <p>上游 {@code RequestUtils} 在头存在但值为空时会返回空串；空串不是 null，
     * 直接返回会让令牌回退永远不触发，「操作人整列为空」正是这样产生的。</p>
     *
     * @param value 原始值
     * @return 非空值或 null
     */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /**
     * 从当前请求的令牌解析身份字段。
     *
     * @param getter 结果对象上的取值方法名（getUserId / getUsername）
     * @return 身份字段；取不到返回 null
     */
    private static String tokenValue(String getter) {
        if (!OAUTH_CLIENT_PRESENT) {
            log.debug("[操作人解析] classpath 无 oauth-client，无法从令牌还原（{}）", getter);
            return null;
        }
        try {
            HttpServletRequest current = RequestUtils.getRequest();
            if (null == current) {
                log.debug("[操作人解析] 无当前请求（异步线程？），无法还原（{}）", getter);
                return null;
            }
            String token = current.getHeader("x-oauth-token");
            if (token == null || token.isBlank()) {
                String authorization = current.getHeader("Authorization");
                if (null != authorization && authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
                    token = authorization.substring(7).trim();
                }
            }
            if (token == null || token.isBlank()) {
                log.debug("[操作人解析] 请求未带 x-oauth-token / Authorization，无法还原（{}）", getter);
                return null;
            }
            // 方法句柄可能为 null（类在但签名变了）：直接 invoke 会 NPE 并被下面吞掉，
            // 表现为「操作人恒为空」而无任何线索。
            if (null == OAUTH_GET_INSTANCE || null == OAUTH_GET_USER_RESULT) {
                log.debug("[操作人解析] AuthClientExecute 方法句柄缺失（instance={} userResult={}）",
                        null != OAUTH_GET_INSTANCE, null != OAUTH_GET_USER_RESULT);
                return null;
            }
            Object execute = OAUTH_GET_INSTANCE.invoke(null);
            if (null == execute) {
                log.debug("[操作人解析] AuthClientExecute.getInstance() 返回 null");
                return null;
            }
            Object userResult = OAUTH_GET_USER_RESULT.invoke(execute, token);
            if (null == userResult) {
                log.debug("[操作人解析] getUserResult(token) 返回 null，令牌可能已失效");
                return null;
            }
            String value = readString(userResult, getter);
            if (value != null) {
                return value;
            }
            // 用户名取不到时用 userId 顶上，反之亦然
            return readString(userResult, "getUsername".equals(getter) ? "getUserId" : "getUsername");
        } catch (Exception e) {
            log.debug("[操作人解析] 令牌解析用户失败（{}）：{}", getter, e.toString());
            return null;
        }
    }

    /**
     * 读取结果对象上的字符串属性。
     *
     * @param target 结果对象
     * @param getter 取值方法名
     * @return 非空值或 null
     */
    private static String readString(Object target, String getter) {
        try {
            Method accessor = target.getClass().getMethod(getter);
            Object value = accessor.invoke(target);
            return value instanceof String text ? blankToNull(text) : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * oauth-client 是否在 classpath（懒探测，一次性）。
     */
    private static final boolean OAUTH_CLIENT_PRESENT = detectOauthClient();

    /**
     * {@code AuthClientExecute.getInstance()} 的反射句柄（classpath 有该类时才可用）。
     */
    private static final Method OAUTH_GET_INSTANCE = findOauthMethod("getInstance");

    /**
     * {@code AuthClientExecute.getUserResult(String)} 的反射句柄。
     */
    private static final Method OAUTH_GET_USER_RESULT = findOauthMethod("getUserResult");

    /**
     * 探测 oauth-client 是否在 classpath。
     *
     * @return 存在返回 true
     */
    private static boolean detectOauthClient() {
        try {
            com.chua.common.support.reflection.ReflectUtils.loadClass("com.chua.starter.oauth.client.support.execute.AuthClientExecute");
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * 反射定位 {@code AuthClientExecute} 的静态方法；类缺失或方法不存在时返回 null。
     *
     * @param name 方法名
     * @return 方法句柄或 null
     */
    private static Method findOauthMethod(String name) {
        try {
            Class<?> clazz = com.chua.common.support.reflection.ReflectUtils.loadClass("com.chua.starter.oauth.client.support.execute.AuthClientExecute");
            return "getInstance".equals(name)
                    ? com.chua.common.support.reflection.ReflectUtils.getMethod(clazz, "getInstance")
                    : com.chua.common.support.reflection.ReflectUtils.getMethod(clazz, name, String.class);
        } catch (Throwable e) {
            return null;
        }
    }
}
