package com.chua.starter.account.channel.service;

import com.chua.starter.account.channel.event.ChannelCreditTokenRejectedEvent;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.datasearch.credit.spi.CreditQueryProvider;
import com.chua.starter.datasearch.credit.support.CreditTokens;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import static com.chua.starter.account.channel.support.AccountChannelModelInput.str;
import static com.chua.starter.account.channel.view.AccountChannelView.maskKey;

/**
 * 渠道余额令牌续期：逐令牌回访、合并、状态写入及首次失败通知。
 *
 * <p>写入仍经渠道服务的事务代理，不扩大原事务边界；状态写入失败只记录警告。
 * 首次失败通过同步事件交给宿主投递告警，账号模块不依赖宿主的告警实现。</p>
 *
 * @author CH
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountChannelCreditRenewalService {

    private final AccountChannelService accountChannelService;
    private final AccountChannelCreditProviderService creditProviderService;
    private final ProviderCreditLoginService providerCreditLoginService;
    private final ApplicationEventPublisher events;

    /**
     * 余额令牌续期结果（手动续期接口与调度器共用）。
     *
     * @param providerId 供应商标识
     * @param status     renewed / valid-no-rotation / rejected / skipped
     * @param message    结果说明（skipped 时为跳过原因）
     * @param tokenMask  新令牌掩码（仅 renewed 时有值）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreditRenewReport(@JsonProperty("provider_id") String providerId, String status,
                                    String message, @JsonProperty("token_mask") String tokenMask) {

        /** 平台轮换了令牌，新令牌已回填 */
        public static final String RENEWED = ProviderCreditLoginService.RenewOutcome.RENEWED;

        /** 会话有效，本次回访未轮换令牌 */
        public static final String VALID_NO_ROTATION = ProviderCreditLoginService.RenewOutcome.VALID_NO_ROTATION;

        /** 续期失败，需人工重登 */
        public static final String REJECTED = ProviderCreditLoginService.RenewOutcome.REJECTED;

        /** 未参与续期（口径不符 / SPI 不支持 / 无令牌） */
        public static final String SKIPPED = "skipped";

        /**
         * 跳过报告。
         *
         * @param providerId 供应商标识
         * @param reason     跳过原因
         * @return 报告
         */
        public static CreditRenewReport skipped(String providerId, String reason) {
            return new CreditRenewReport(providerId, SKIPPED, reason, null);
        }
    }

    /**
     * 执行一次余额令牌续期，保留逐令牌处理及回写后通知的原有顺序。
     *
     * @param entity 供应商（须为新鲜读取的行，extra 反映当前库值）
     * @return 续期结果报告
     */
    public CreditRenewReport renewProviderCreditToken(SysAccountChannel entity) {
        Map<String, Object> extra = entity.getExtra() == null ? new HashMap<>(4) : entity.getExtra();
        // 判定依据是「候选链里有没有可登录实现」，不是 extra.credit_kind：
        // 后者只是历史显式口径，保存供应商时会被清除（账密登录是令牌来源，不是查询实现）
        CreditQueryProvider spi = creditProviderService.loginSpiFor(entity, extra);
        if (spi == null) {
            return CreditRenewReport.skipped(entity.getProviderId(), "该供应商不支持账号密码登录");
        }
        if (!spi.supportsTokenRenewal()) {
            return CreditRenewReport.skipped(entity.getProviderId(), "该供应商不支持静默续期");
        }
        List<String> keys = ProviderCreditLoginService.splitCreditKeys(str(extra, "credit_key"));
        if (keys.isEmpty()) {
            return CreditRenewReport.skipped(entity.getProviderId(), "无余额令牌，请先登录");
        }
        // 多账号逐令牌续期：每个 Key 独立回访一次，轮换的换新、失效的记失败，互不影响
        LinkedHashSet<String> merged = new LinkedHashSet<>(keys);
        int renewedCount = 0;
        int rejectedCount = 0;
        String firstRenewedToken = null;
        StringBuilder failReasons = new StringBuilder();
        for (String oldKey : keys) {
            ProviderCreditLoginService.RenewOutcome outcome =
                    providerCreditLoginService.renewByPageVisit(entity, spi, oldKey);
            if (ProviderCreditLoginService.RenewOutcome.RENEWED.equals(outcome.status())
                    && outcome.token() != null && !outcome.token().isBlank()) {
                merged.remove(oldKey);
                merged.add(outcome.token());
                renewedCount++;
                if (firstRenewedToken == null) {
                    firstRenewedToken = outcome.token();
                }
            } else if (ProviderCreditLoginService.RenewOutcome.REJECTED.equals(outcome.status())) {
                rejectedCount++;
                if (failReasons.length() > 0) {
                    failReasons.append("；");
                }
                failReasons.append(outcome.message());
            }
            // valid-no-rotation：门户会话仍有效，旧令牌原样保留
        }
        boolean anyRejected = rejectedCount > 0;
        String status = anyRejected ? CreditRenewReport.REJECTED
                : (renewedCount > 0 ? CreditRenewReport.RENEWED : CreditRenewReport.VALID_NO_ROTATION);
        String message;
        if (anyRejected) {
            message = renewedCount > 0
                    ? renewedCount + " 个账号令牌已续期，" + rejectedCount + " 个续期失败：" + failReasons
                    : rejectedCount + " 个账号令牌续期失败：" + failReasons;
        } else if (renewedCount > 0) {
            message = renewedCount + " 个账号令牌已轮换续期";
        } else {
            message = "门户会话仍有效，本次回访未轮换令牌";
        }
        int failCount = intOf(extra.get("credit_renew_fail_count"));
        failCount = anyRejected ? failCount + 1 : 0;
        // 读-合并-写：updateExtra 是整列覆盖，必须带着完整 extra 传；密钥列表与状态字段一次写入
        Map<String, Object> patch = new LinkedHashMap<>(extra);
        patch.put("credit_last_renew_at", System.currentTimeMillis());
        patch.put("credit_renew_status", status);
        patch.put("credit_renew_fail_count", failCount);
        patch.put("credit_key", String.join("\n", merged));
        String tokenMask = firstRenewedToken == null ? null : maskKey(firstRenewedToken);
        Long expireAt = earliestExpireAt(merged);
        if (expireAt != null) {
            patch.put("credit_token_expire_at", expireAt);
        } else {
            patch.remove("credit_token_expire_at");
        }
        try {
            accountChannelService.updateExtra(entity.getProviderId(), patch);
            // 同步内存 extra（与实体共享同一 Map），调度器循环里的后续读取与库一致
            extra.clear();
            extra.putAll(patch);
        } catch (RuntimeException e) {
            log.warn("[credit-renew] 供应商 {} 续期状态回写失败: {}", entity.getProviderId(), e.getMessage());
        }
        log.info("[credit-renew] 供应商 {} 续期完成：{}；{}（{} 个 Key，{} 个轮换，{} 个失败）",
                entity.getProviderId(), status, message, keys.size(), renewedCount, rejectedCount);
        if (anyRejected && failCount == 1) {
            notifyCreditTokenRejected(entity, extra, new ProviderCreditLoginService.RenewOutcome(
                    ProviderCreditLoginService.RenewOutcome.REJECTED, null, message, null));
        }
        return new CreditRenewReport(entity.getProviderId(), status, message, tokenMask);
    }

    /**
     * 取一组令牌里最早的到期时间（多账号下整表关注「最快过期的那一个」）。
     *
     * @param tokens 令牌列表
     * @return 最早到期时间（epoch 毫秒）；都不是 JWT（解不出 exp）时为 null
     */
    public static Long earliestExpireAt(Iterable<String> tokens) {
        Long earliest = null;
        for (String token : tokens) {
            Long expireAt = CreditTokens.expireAtMs(token);
            if (expireAt != null && (earliest == null || expireAt < earliest)) {
                earliest = expireAt;
            }
        }
        return earliest;
    }

    /**
     * 读扩展配置里的 int 值（缺失 / 非法回落 0）。
     *
     * @param v 原值
     * @return int 值
     */
    public static int intOf(Object v) {
        if (v instanceof Number n) {
            return n.intValue();
        }
        try {
            return v == null ? 0 : Integer.parseInt(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void notifyCreditTokenRejected(SysAccountChannel entity, Map<String, Object> extra,
                                          ProviderCreditLoginService.RenewOutcome outcome) {
        try {
            events.publishEvent(new ChannelCreditTokenRejectedEvent(entity, extra, outcome));
        } catch (Exception e) {
            log.warn("[credit-renew] 供应商 {} 续期失败告警推送异常: {}", entity.getProviderId(), e.getMessage());
        }
    }
}
