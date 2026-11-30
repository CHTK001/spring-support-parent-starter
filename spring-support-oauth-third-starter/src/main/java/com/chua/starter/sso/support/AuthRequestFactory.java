package com.chua.starter.sso.support;

import me.zhyd.oauth.cache.AuthStateCache;
import me.zhyd.oauth.config.AuthConfig;
import me.zhyd.oauth.enums.scope.AuthMicrosoftScope;
import me.zhyd.oauth.request.*;
import me.zhyd.oauth.utils.AuthScopeUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * just认证 认证请求 工厂
 *
 * <p>
 * 根据平台标识创建对应的 just认证 {@link AuthRequest} 实例，
 * 集中管理各平台 {@code Auth*Request} 的构造逻辑，避免多处重复。
 * </p>
 *
 * <h3>支持的平台及对应的 AuthRequest</h3>
 * <ul>
 *   <li>gitee → AuthGiteeRequest</li>
 *   <li>github → AuthGithubRequest</li>
 *   <li>wechat/wechat_open → AuthWeChatOpenRequest（微信开放平台）</li>
 *   <li>wechat_mp → AuthWeChatMpRequest（微信公众号）</li>
 *   <li>wechat_enterprise → AuthWeChatEnterpriseQrcodeRequest（企业微信）</li>
 *   <li>qq → AuthQqRequest</li>
 *   <li>alipay → AuthAlipayRequest</li>
 *   <li>dingtalk → AuthDingTalkRequest</li>
 *   <li>weibo → AuthWeiboRequest</li>
 *   <li>baidu → AuthBaiduRequest</li>
 *   <li>google → AuthGoogleRequest</li>
 *   <li>microsoft → AuthMicrosoftRequest</li>
 *   <li>taobao → AuthTaobaoRequest</li>
 *   <li>douyin → AuthDouyinRequest</li>
 *   <li>feishu → AuthFeishuRequest</li>
 *   <li>oidc → AuthOidcRequest（OIDC 通用身份提供方，需额外提供 issuerUri / scope）</li>
 * </ul>
 *
 * @author CH
 * @since 2024/12/18
 */
public final class AuthRequestFactory {

    /**
     * 认证请求工厂。
     */
    private AuthRequestFactory() {
    }

    /**
     * 创建指定平台的 认证请求 实例
     *
     * @param platform 平台标识（不区分大小写）
     * @param authConfig 认证配置（包含 客户端id、客户端secret、redirecturi）
     * @param authStateCache 认证状态缓存
     * @return 对应平台的 认证请求 实例，若平台不支持则返回 空
     */
    public static AuthRequest createAuthRequest(String platform, AuthConfig authConfig, AuthStateCache authStateCache) {
        return createAuthRequest(platform, authConfig, authStateCache, null, null);
    }

    /**
     * 创建指定平台的 认证请求 实例（支持 OIDC 额外参数）
     *
     * @param platform 平台标识（不区分大小写）
     * @param authConfig 认证配置（包含 客户端id、客户端secret、redirecturi）
     * @param authStateCache 认证状态缓存
     * @param issuerUri OIDC IdP issuer；仅 oidc 平台使用
     * @param scope OIDC 请求 scope；仅 oidc 平台使用，为空时使用默认 openid profile email
     * @return 对应平台的 认证请求 实例；平台不支持或 OIDC 缺 issuerUri 时返回 空
     */
    public static AuthRequest createAuthRequest(String platform, AuthConfig authConfig, AuthStateCache authStateCache,
                                                String issuerUri, String scope) {
        return switch (platform.toLowerCase()) {
            case "gitee" -> new AuthGiteeRequest(authConfig, authStateCache);
            case "github" -> new AuthGithubRequest(authConfig, authStateCache);
            case "wechat" -> new AuthWeChatOpenRequest(authConfig, authStateCache);
            case "wechat_mp" -> new AuthWeChatMpRequest(authConfig, authStateCache);
            case "wechat_enterprise" -> new AuthWeChatEnterpriseQrcodeRequest(authConfig, authStateCache);
            case "qq" -> new AuthQqRequest(authConfig, authStateCache);
            case "alipay" -> new AuthAlipayRequest(authConfig, authStateCache);
            case "dingtalk" -> new AuthDingTalkRequest(authConfig, authStateCache);
            case "weibo" -> new AuthWeiboRequest(authConfig, authStateCache);
            case "baidu" -> new AuthBaiduRequest(authConfig, authStateCache);
            case "google" -> new AuthGoogleRequest(authConfig, authStateCache);
            case "microsoft" -> createMicrosoftRequest(authConfig, authStateCache);
            case "taobao" -> new AuthTaobaoRequest(authConfig, authStateCache);
            case "douyin" -> new AuthDouyinRequest(authConfig, authStateCache);
            case "feishu" -> new AuthFeishuRequest(authConfig, authStateCache);
            case "oidc" -> null == issuerUri || issuerUri.isBlank()
                    ? null
                    : new AuthOidcRequest(issuerUri, scope, authConfig, authStateCache);
            default -> null;
        };
    }

    /**
     * 创建微软请求，在 SDK 默认身份范围上补齐 Graph /me 所需的委托权限。
     *
     * <p>授权入口与回调换票均经此工厂，避免两段请求的 scope 不一致。
     * 显式传入的范围保留，并复制后补齐，不修改调用方持有的集合。</p>
     *
     * @param authConfig 认证配置
     * @param authStateCache 认证状态缓存
     * @return 微软认证请求
     */
    private static AuthRequest createMicrosoftRequest(AuthConfig authConfig, AuthStateCache authStateCache) {
        List<String> configuredScopes = authConfig.getScopes();
        Set<String> scopes = new LinkedHashSet<>(configuredScopes == null || configuredScopes.isEmpty()
                ? AuthScopeUtils.getDefaultScopes(AuthMicrosoftScope.values()) : configuredScopes);
        scopes.add(AuthMicrosoftScope.USER_READ.getScope());
        authConfig.setScopes(new ArrayList<>(scopes));
        return new AuthMicrosoftRequest(authConfig, authStateCache);
    }

}
