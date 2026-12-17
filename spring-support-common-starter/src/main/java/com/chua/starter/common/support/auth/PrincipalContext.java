package com.chua.starter.common.support.auth;

import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.io.Serializable;

/**
 * 当前请求的调用方身份域。
 *
 * <p>由鉴权侧写入：本地令牌鉴权写 {@link PrincipalScope#USER}；
 * 纯凭据鉴权（AK/SK、AppKey）写 {@link PrincipalScope#TEAM}。
 * 优先落在当前 HTTP 请求属性上（随请求销毁，无需清理）；无请求上下文（异步线程）时退化为线程变量。</p>
 *
 * <p>业务侧如需按身份域分支（例如 team 只能看团队数据），读 {@link #current()} 即可，
 * 不要自己去解析请求头。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public final class PrincipalContext {

    /**
     * 请求属性名。
     */
    private static final String ATTR = "chua.principal";

    /**
     * 无请求上下文时的退化存储。
     */
    private static final ThreadLocal<Principal> FALLBACK = new ThreadLocal<>();

    private PrincipalContext() {
    }

    /**
     * 调用方身份。
     *
     * @param scope        身份域
     * @param id           身份标识（USER=用户 ID；TEAM=凭据归属人/团队标识）
     * @param credentialId 凭据标识（TEAM 时用于审计，不含密钥本体）
     */
    public record Principal(PrincipalScope scope, String id, String credentialId) implements Serializable {

        /**
         * 未标注身份的默认值。
         */
        public static final Principal ANONYMOUS = new Principal(PrincipalScope.NONE, null, null);

        /**
         * 紧凑构造器：作用域为空按 NONE 处理。
         */
        public Principal {
            scope = scope == null ? PrincipalScope.NONE : scope;
        }
    }

    /**
     * 写入当前请求身份域。
     *
     * @param scope        身份域
     * @param id           身份标识
     * @param credentialId 凭据标识（可空）
     */
    public static void set(PrincipalScope scope, String id, String credentialId) {
        Principal principal = new Principal(scope, id, credentialId);
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            attributes.setAttribute(ATTR, principal, RequestAttributes.SCOPE_REQUEST);
            return;
        }
        FALLBACK.set(principal);
    }

    /**
     * 读取当前请求身份域。
     *
     * @return 身份（未写入时返回 {@link Principal#ANONYMOUS}）
     */
    public static Principal current() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            Object value = attributes.getAttribute(ATTR, RequestAttributes.SCOPE_REQUEST);
            if (value instanceof Principal principal) {
                return principal;
            }
        }
        Principal fallback = FALLBACK.get();
        return fallback == null ? Principal.ANONYMOUS : fallback;
    }

    /**
     * 清理线程变量（请求属性随请求销毁，只需清理退化存储）。
     */
    public static void clear() {
        FALLBACK.remove();
    }
}
