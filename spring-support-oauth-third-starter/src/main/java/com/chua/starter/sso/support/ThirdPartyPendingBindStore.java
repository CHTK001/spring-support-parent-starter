package com.chua.starter.sso.support;

import com.chua.common.support.utils.StringUtils;
import com.chua.common.support.lang.json.Json;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.zhyd.oauth.model.AuthUser;

import org.springframework.stereotype.Component;

/**
 * 三方登录「待绑定」身份的服务端一次性缓存
 *
 * <p>三方登录回调发现第三方账号尚未绑定本地用户时，回调控制器不再直接以失败告终，
 * 而是把三方身份（uid/用户名/昵称/头像/邮箱）暂存为本凭证，302 回前端并携带
 * {@code bindToken}；前端凭 token 回显三方身份，用户输入本地账号密码后调
 * {@code /v2/user/third/bind/complete} 核验并落绑定关系，绑定完成后才签发令牌。</p>
 *
 * <p>凭证特性对齐换票凭证 {@code redirectParam}：仅存服务端、一次性消费、短时效
 * （5 分钟），防止重放与长期挂起的三方身份。</p>
 *
 * @since 2026/11/21
 * @author CH
 */
@Slf4j
@Component
@RequiredArgsConstructor
public final class ThirdPartyPendingBindStore {
    private static final String PREFIX = "sso:pending-bind:";
    private final SsoTicketStore tickets;

    /**
     * 待绑定身份快照
     *
     * @param bindType     落库第三方类型（各平台存量口径：gitee/wechat 小写，其余为大写枚举名）
     * @param extLoginType 签发令牌 ext 使用的 loginType/thirdPartyType（小写平台名）
     * @param uid          三方唯一标识
     * @param username     三方用户名
     * @param nickname     三方昵称
     * @param avatar       三方头像
     * @param email        三方邮箱
     */
    public record PendingBind(
            String bindType,
            String extLoginType,
            String uid,
            String username,
            String nickname,
            String avatar,
            String email
    ) {
    }

    /**
     * 暂存三方身份并签发一次性 bindToken
     *
     * @param bindType     落库第三方类型
     * @param extLoginType 签发令牌 ext 使用的登录类型
     * @param authUser     三方授权用户
     * @return 一次性待绑定凭证
     */
    public String create(String bindType, String extLoginType, AuthUser authUser) {
        return create(new PendingBind(
                bindType,
                extLoginType,
                authUser.getUuid(),
                authUser.getUsername(),
                authUser.getNickname(),
                authUser.getAvatar(),
                authUser.getEmail()));
    }

    /**
     * 为已验证的身份签发一次性凭证，供短信等非 OAuth 身份复用绑定流程。
     *
     * @param bind 服务端完成身份验证后的快照，不得直接接收客户端自报身份
     * @return 五分钟内有效、一次性消费的待绑定凭证
     */
    public String create(PendingBind bind) {
        if (bind == null || StringUtils.isBlank(bind.bindType())
                || StringUtils.isBlank(bind.extLoginType()) || StringUtils.isBlank(bind.uid())) {
            throw new IllegalArgumentException("待绑定身份及其平台、唯一标识不能为空");
        }
        String token = "bind_" + tickets.issue(PREFIX, Json.toJson(bind));
        log.info("三方待绑定凭证签发: platform={}", bind.extLoginType());
        return token;
    }

    /**
     * 读取待绑定身份（不核销，供绑定页回显；complete 时才消费）
     *
     * @param token 待绑定凭证
     * @return 待绑定身份；凭证缺失或已过期返回 {@code null}
     */
    public PendingBind peek(String token) {
        String raw = tickets.peek(PREFIX, rawToken(token));
        return raw == null ? null : Json.fromJson(raw, PendingBind.class);
    }

    /**
     * 一次性核销待绑定身份：凭证存在且未过期则移除并返回，否则返回 {@code null}
     *
     * @param token 待绑定凭证
     * @return 待绑定身份；缺失、已使用或已过期返回 {@code null}
     */
    public PendingBind consume(String token) {
        String raw = tickets.consume(PREFIX, rawToken(token));
        return raw == null ? null : Json.fromJson(raw, PendingBind.class);
    }

    /**
     * 校验待绑定凭证前缀，避免串用其他业务凭证。
     */
    private static String rawToken(String token) {
        return token != null && token.startsWith("bind_") ? token.substring(5) : null;
    }
}
