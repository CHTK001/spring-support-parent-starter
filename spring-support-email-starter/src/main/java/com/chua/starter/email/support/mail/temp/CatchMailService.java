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
 * Catchmail 临时邮箱编排服务。
 *
 * <p>与其它临时邮箱同口径：统一账号表 + config.tempProvider 区分；
 * Catchmail 没有远端建号/删号，地址本地生成，取信即建箱，销毁只做本地逻辑删除。</p>
 *
 * @author CH
 * @since 4.0.0.63
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CatchMailService {

    /** 临时邮箱服务标识 */
    public static final String PROVIDER = "catch-mail";

    /** 账号厂商展示值 */
    public static final String VENDOR = "catchmail";

    /** 本地租期：7 天（上游保留期） */
    private static final long TTL_MILLIS = 7L * 24 * 60 * 60 * 1000;

    private final MailboxCredentialResolver resolver;

    private final CatchMailClient client = new CatchMailClient();

    /**
     * 领取一个临时邮箱。
     *
     * @param name 自定义名称（可空）
     * @return 落库账号
     */
    public MailboxAccountView claim(String name) {
        CatchMailClient.NewEmail created = client.newEmail();
        long now = System.currentTimeMillis();
        Map<String, Object> config = new LinkedHashMap<>(4);
        config.put(TempMailService.CONFIG_PROVIDER, PROVIDER);
        config.put("expireAt", now + TTL_MILLIS);

        MailboxCredentialResolver.MailboxAccountDraft input = new MailboxCredentialResolver.MailboxAccountDraft(
                // [P3C A20 豁免]
                "temp-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12),
                StringUtils.isBlank(name) ? created.email() : name.trim(),
                "EMAIL",
                VENDOR,
                created.email(),
                null,
                CatchMailClient.API,
                config,
                1);
        MailboxAccountView saved = resolver.create(input);
        if (saved == null) {
            throw new MailboxException("UPSTREAM_ERROR", "临时邮箱账号登记失败");
        }
        log.info("[catch-mail] 领取临时邮箱: id={}, address={}", saved.getAccountId(), created.email());
        return saved;
    }

    /** 列出当前用户可见的临时邮箱 */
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

    /** 销毁临时邮箱（无远端删号端点，只做本地逻辑删除） */
    public boolean destroy(String accountId) {
        MailboxAccountView account = resolver.find(accountId);
        if (account == null) {
            throw new MailboxException("NOT_FOUND", "账号不存在或无权访问");
        }
        if (!owns(account)) {
            throw new MailboxException("INVALID_PARAM", "该账号不是 catch-mail 临时邮箱");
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
            log.debug("[catch-mail] 清理过期账号失败: id={}, msg={}", account.getAccountId(), e.getMessage());
        }
    }
}
