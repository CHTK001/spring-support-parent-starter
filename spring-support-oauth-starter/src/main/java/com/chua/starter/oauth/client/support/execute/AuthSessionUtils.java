package com.chua.starter.oauth.client.support.execute;

import com.chua.common.support.lang.json.Json;
import com.chua.common.support.utils.BeanUtils;
import com.chua.starter.common.support.oauth.CurrentUser;
import com.chua.starter.oauth.client.support.user.UserResume;
import com.chua.starter.oauth.client.support.user.UserResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 认证会话工具类
 * <p>提供 Session 相关的静态工具方法</p>
 *
 * @since 2024/12/11
 * @author CH
 */
public final class AuthSessionUtils {

    /**
     * 认证会话工具。
     */
    private AuthSessionUtils() {
    }

    /**
     * 会话 中存储用户信息的键
     */
    public static final String SESSION_USER_INFO = "userInfo";

    /**
     * 会话 中存储用户名的键
     */
    public static final String SESSION_USERNAME = "username";

    /**
     * 会话 中存储用户标识的键
     */
    public static final String SESSION_USERID = "userId";

    /**
     * 会话 中存储租户标识的键
     */
    public static final String SESSION_TENANT_ID = "tenantId";

    /**
     * 返回当前请求
     *
     * @return HttpServletRequest，如果不在请求上下文中返回 空
     */
    public static HttpServletRequest getRequest() {
        RequestAttributes requestAttributes = RequestContextHolder.getRequestAttributes();
        if (requestAttributes == null) {
            return null;
        }
        return ((ServletRequestAttributes) requestAttributes).getRequest();
    }

    /**
     * 获取租户标识
     *
     * @return 租户ID，例如："tenant_001"
     */
    public static String getTenantId() {
        HttpServletRequest request = getRequest();
        if (request == null) {
            return null;
        }
 // 读取操作不强制创建会话，避免无状态请求产生不必要的 会话
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object attribute = session.getAttribute(SESSION_TENANT_ID);
        return attribute == null ? null : attribute.toString();
    }

    /**
     * 获取用户标识
     *
     * @return 用户ID，例如："user_001"
     */
    public static String getUserId() {
        HttpServletRequest request = getRequest();
        if (request == null) {
            return null;
        }
 // 读取操作不强制创建会话，避免无状态请求产生不必要的 会话
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object attribute = session.getAttribute(SESSION_USERID);
        return attribute == null ? null : attribute.toString();
    }

    /**
     * 获取用户名
     *
     * @return 用户名，例如："zhangsan"
     */
    public static String getUsername() {
        HttpServletRequest request = getRequest();
        if (request == null) {
            return null;
        }
 // 读取操作不强制创建会话，避免无状态请求产生不必要的 会话
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object attribute = session.getAttribute(SESSION_USERNAME);
        return attribute == null ? null : attribute.toString();
    }

    /**
     * 设置用户名
     *
     * @param username 用户名，例如："zhangsan"
     */
    public static void setUsername(String username) {
        HttpServletRequest request = getRequest();
        if (request == null) {
            return;
        }
        request.getSession().setAttribute(SESSION_USERNAME, username);
    }

    /**
     * 设置用户信息
     *
     * @param userInfo 用户信息对象
     */
    public static void setUserInfo(Object userInfo) {
        HttpServletRequest request = getRequest();
        if (request == null) {
            return;
        }
        request.getSession().setAttribute(SESSION_USER_INFO, userInfo);
    }

    /**
     * 设置租户标识
     *
     * <p>与 {@link #getTenantId()} 成对使用。按租户切库的数据源过滤器直接读这个会话属性，
     * 因此身份建立时必须单独写一份，不能只依赖 {@code userInfo} 里的字段——
     * 读不到就回退主库，等于把租户请求放进平台共享库。</p>
     *
     * @param tenantId 租户标识
     */
    public static void setTenantId(String tenantId) {
        HttpServletRequest request = getRequest();
        if (request == null) {
            return;
        }
        request.getSession().setAttribute(SESSION_TENANT_ID, tenantId);
    }

    /**
     * 获取用户信息
     *
     * @param target 目标类型，例如：用户结果.类
     * @param <T>    泛型类型
     * @return 用户信息对象
     */
    @SuppressWarnings("unchecked")
    public static <T> T getUserInfo(Class<T> target) {
        HttpServletRequest request = getRequest();
        if (request == null) {
            return null;
        }
 // 读取操作不强制创建会话，避免无状态请求产生不必要的 会话
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object attribute = session.getAttribute(SESSION_USER_INFO);
        if (attribute == null) {
            return null;
        }
        if (target.isAssignableFrom(attribute.getClass())) {
            return (T) attribute;
        }
        return BeanUtils.copyProperties(attribute, target);
    }

    /**
     * 删除用户名
     */
    public static void removeUsername() {
        HttpServletRequest request = getRequest();
        if (request == null) {
            return;
        }
        request.getSession().removeAttribute(SESSION_USERNAME);
    }

    /**
     * 删除用户信息
     */
    public static void removeUserInfo() {
        HttpServletRequest request = getRequest();
        if (request == null) {
            return;
        }
        request.getSession().removeAttribute(SESSION_USER_INFO);
    }

    /**
     * 清除所有会话信息
     */
    public static void clearSession() {
        HttpServletRequest request = getRequest();
        if (request == null) {
            return;
        }
        request.getSession().removeAttribute(SESSION_USER_INFO);
        request.getSession().removeAttribute(SESSION_USERNAME);
        request.getSession().removeAttribute(SESSION_USERID);
        request.getSession().removeAttribute(SESSION_TENANT_ID);
        request.getSession().removeAttribute("userResume");
        request.getSession().removeAttribute("principal");
    }

    /**
     * 将用户简历转换为当前用户（供平台契约 {@code AuthService#getCurrentUser()} 使用）。
     *
     * <p>{@link UserResume} 与 {@link CurrentUser} 都用链式访问器，JavaBean 内省认不出写入
     * 方法，{@link BeanUtils#copyProperties(Object, Class)} 会静默丢字段（与
     * {@link UserResult#fromResume(UserResume)} 同理），故用 JSON 往返保证继承字段完整保留。</p>
     *
     * @param resume 用户简历
     * @return 当前用户；入参为 null 返回 null
     */
    public static CurrentUser toCurrent(UserResume resume) {
        if (resume == null) {
            return null;
        }
        return Json.fromJson(Json.toJson(resume), CurrentUser.class);
    }

    /**
     * 取得当前请求用户（会话优先，令牌兜底）。
     *
     * <p>与 {@code OauthAuthService#getCurrentUser} 同一条链，只是返回
     * {@link UserResume} 形态（权限切面与 {@code @UserValue} 用）：
     * 会话 {@code userInfo} 没有时，按当前请求的 {@code x-oauth-token} / {@code Authorization: Bearer}
     * 调 {@code AuthClientExecute#getUserResult(token)} 解析（不走白名单短路的 {@code authentication()}）。
     * 无请求上下文时返回 null。</p>
     *
     * @return 当前用户；取不到返回 null
     */
    public static UserResume currentUserInfo() {
        UserResume userInfo = getUserInfo(UserResume.class);
        if (userInfo == null) {
            String token = bearerToken();
            if (token == null || token.isBlank()) {
                return null;
            }
            userInfo = AuthClientExecute.INSTANCE.getUserResult(token);
        }
        if (userInfo != null && getRequest() != null) {
            // 会话/令牌鉴权通过即本系统登录用户：写请求级身份域，供 @Permission(scope) 判定
            com.chua.starter.common.support.auth.PrincipalContext.set(
                    com.chua.starter.common.support.auth.PrincipalScope.USER,
                    userInfo.getUserId(), null);
        }
        return userInfo;
    }

    /**
     * 当前请求的令牌（无请求上下文/无令牌返回 null）。
     *
     * <p>与 {@code WebRequest#getToken} 同三级来源：前端注入的令牌头
     * （{@code x-oauth-token}）→ {@code Authorization: Bearer} → 请求参数；
     * 不读会话。令牌值本身不写日志。</p>
     *
     * @return 令牌；取不到返回 null
     */
    private static String bearerToken() {
        HttpServletRequest request = getRequest();
        if (request == null) {
            return null;
        }
        String token = request.getHeader("x-oauth-token");
        if (token != null && !token.isBlank()) {
            return token.trim();
        }
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            String bearer = authorization.substring(7).trim();
            return bearer.isBlank() ? null : bearer;
        }
        return null;
    }
}
