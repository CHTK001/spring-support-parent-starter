package com.chua.starter.email.support.mail.temp;

import com.chua.common.support.utils.StringUtils;
import com.chua.starter.email.support.mail.MailboxAccountView;
import com.chua.starter.email.support.mail.MailboxCredentialResolver;
import com.chua.starter.email.support.mail.MailboxException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * tempfastmail.com 临时邮箱编排服务。
 *
 * <p>与其它临时邮箱同口径：账号落统一 sys_account 表，靠 config.tempProvider 区分；
 * 建号返回 uuid 作为 secret 加密落库，读接口只回 hasSecret。</p>
 *
 * @author CH
 * @since 4.0.0.63
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TempFastMailService {

    /** 临时邮箱服务标识 */
    public static final String PROVIDER = "temp-fast-mail";

    /** 账号厂商列展示值 */
    public static final String VENDOR = "tempfastmail";

    /** 本地租期：48 小时（上游 48 小时自动清理） */
    private static final long TTL_MILLIS = 48L * 60 * 60 * 1000;

    /** 统一账号服务 */
    private final MailboxCredentialResolver resolver;

    /** 客户端 */
    private final TempFastMailClient client = new TempFastMailClient();

    /**
     * 领取一个临时邮箱。
     *
     * @param name 自定义名称（可空）
     * @return 落库账号
     */
    public MailboxAccountView claim(String name) {
        TempFastMailClient.NewEmail created = client.newEmail();
        long now = System.currentTimeMillis();
        Map<String, Object> config = new LinkedHashMap<>(4);
        config.put(TempMailService.CONFIG_PROVIDER, PROVIDER);
        config.put("expireAt", now + TTL_MILLIS);
        config.put("tempUuid", created.uuid());

        MailboxCredentialResolver.MailboxAccountDraft input = new MailboxCredentialResolver.MailboxAccountDraft(
                // [P3C A20 豁免]
                "temp-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12),
                StringUtils.isBlank(name) ? created.email() : name.trim(),
                "EMAIL",
                VENDOR,
                created.email(),
                created.uuid(),
                TempFastMailClient.BASE_URL,
                config,
                1);
        MailboxAccountView saved = resolver.create(input);
        if (saved == null) {
            throw new MailboxException("UPSTREAM_ERROR", "临时邮箱账号登记失败");
        }
        log.info("[temp-fast-mail] 领取临时邮箱: id={}, address={}", saved.getAccountId(), created.email());
        return saved;
    }

    /**
     * 列出当前用户可见的临时邮箱。
     *
     * @return 账号列表
     */
    public List<MailboxAccountView> list() {
        List<MailboxAccountView> result = new ArrayList<>();
        for (MailboxAccountView account : resolver.list()) {
            if (!owns(account)) {
                continue;
            }
            if (TempMailService.isExpired(account)) {
                destroyQuietly(account);
                continue;
            }
            result.add(account);
        }
        return result;
    }

    /**
     * 销毁临时邮箱（远端无删除端点，直接逻辑删除本地账号）。
     *
     * @param accountId 账号标识
     * @return 是否成功
     */
    public boolean destroy(String accountId) {
        MailboxAccountView account = resolver.find(accountId);
        if (account == null) {
            throw new MailboxException("NOT_FOUND", "账号不存在或无权访问");
        }
        if (!owns(account)) {
            throw new MailboxException("INVALID_PARAM", "该账号不是 temp-fast-mail 临时邮箱");
        }
        return resolver.delete(accountId);
    }

    /** 该账号是否归本服务管 */
    public boolean owns(MailboxAccountView account) {
        return TempMailService.isTempMail(account)
                && PROVIDER.equalsIgnoreCase(TempMailService.providerOf(account));
    }

    /** 指定账号是否归本服务管 */
    public boolean ownsAccount(String accountId) {
        MailboxAccountView account = resolver.find(accountId);
        return account != null && owns(account);
    }

    private void destroyQuietly(MailboxAccountView account) {
        try {
            resolver.delete(account.getAccountId());
        } catch (Exception e) {
            log.debug("[temp-fast-mail] 清理过期账号失败: id={}, msg={}", account.getAccountId(), e.getMessage());
        }
    }
}
