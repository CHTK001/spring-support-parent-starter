package com.chua.starter.oauth.client.support.oauth;

import com.chua.common.support.lang.json.Json;
import com.chua.common.support.utils.BeanUtils;
import com.chua.starter.common.support.oauth.AuthService;
import com.chua.starter.common.support.oauth.CurrentUser;
import com.chua.starter.oauth.client.support.execute.AuthClientExecute;
import com.chua.starter.oauth.client.support.execute.AuthSessionUtils;
import com.chua.starter.oauth.client.support.user.UserResume;
import com.chua.starter.oauth.client.support.user.UserResult;

/**
 * 认证权限服务。
 *
 * <p>身份解析顺序（与操作日志的 {@code OperatorResolver} 同一口径）：</p>
 * <ol>
 *   <li>会话里的 {@code userInfo}（浏览器登录走会话的部署）；</li>
 *   <li>当前请求的令牌（{@code Authorization: Bearer} / {@code x-oauth-token} /
 *       {@code tokenName} 头 / Cookie），经 {@code AuthClientExecute#getUserResult(token)} 解析。</li>
 * </ol>
 *
 * <p>第 2 级是为了单一修好「{@code @Permission} 在 {@code /ms/**} 白名单路径上恒 403」的
 * 真实缺陷：单一进程部署时 {@code AuthFilter} 被 {@code @ConditionalOnMissingClass(SsoServer)}
 * 排除，请求只带 Bearer、会话为空，旧实现的第 2 级走
 * {@code getSafeUserResult()} → {@code WebRequest#getUserResult} →
 * {@code authentication()} 第一行 {@code isPass()} 对白名单路径恒 true 直接返回匿名，
 * 永远拿不到带角色的身份，于是 {@code @Permission} 把登录用户也拒之门外。
 * 而经令牌 approve 的 {@code getUserResult(token)} 不走白名单短路，
 * 能拿到协议返回的真实角色与权限。</p>
 *
 * <p>拷贝不用 {@code BeanUtils.copyProperties}：{@link UserResume}/{@link CurrentUser}
 * 带链式访问器，JavaBean 内省认不出写入方法，复制会静默丢字段（与
 * {@code UserResult.fromResume} 同理），改用 JSON 往返。</p>
 *
 * @author CH
 * @since 4.0.0
 */
public class OauthAuthService implements AuthService {

    /**
     * 获取当前用户。
     *
     * @return 当前用户；无身份时返回 null（留空比伪造「匿名管理员」诚实）
     */
    @Override
    public CurrentUser getCurrentUser() {
        UserResume userInfo = AuthSessionUtils.getUserInfo(UserResume.class);
        if (userInfo != null) {
            return toCurrentUser(userInfo);
        }
        String token = bearerToken();
        if (token == null || token.isBlank()) {
            return null;
        }
        UserResult userResult = AuthClientExecute.INSTANCE.getUserResult(token);
        if (userResult == null) {
            return null;
        }
        return toCurrentUser(userResult);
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
        jakarta.servlet.http.HttpServletRequest request = firstRequest();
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

    /**
     * 取当前请求（拿不到时返回 null）。
     *
     * @return 请求对象
     */
    private static jakarta.servlet.http.HttpServletRequest firstRequest() {
        org.springframework.web.context.request.RequestAttributes attributes =
                org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        if (attributes instanceof org.springframework.web.context.request.ServletRequestAttributes servlet) {
            return servlet.getRequest();
        }
        return null;
    }

    /**
     * 用户简历转当前用户（JSON 往返，绕过链式访问器导致的属性丢失）。
     *
     * @param resume 用户简历
     * @return 当前用户表示
     */
    private static CurrentUser toCurrentUser(UserResume resume) {
        return Json.fromJson(Json.toJson(resume), CurrentUser.class);
    }
}
