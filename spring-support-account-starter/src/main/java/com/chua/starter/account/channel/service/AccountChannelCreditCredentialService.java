package com.chua.starter.account.channel.service;

import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelConnection;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import static com.chua.starter.account.channel.support.AccountChannelCreditPolicy.isCopilotProvider;
import static com.chua.starter.account.channel.support.AccountChannelModelInput.str;

/**
 * 渠道余额凭据解析及存量凭据提升。
 *
 * <p>显式配置、连接候选、一次性回填及回填失败容错均由账号模块负责。
 * 写入仍经渠道服务的事务代理；本服务不扩大事务边界，回填失败不阻止本次余额查询。</p>
 *
 * @author CH
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountChannelCreditCredentialService {

    /** AK/SK 签名型余额查询的占位 Key。 */
    public static final String CREDIT_AKSK_KEY = "__aksk__";

    /** 渠道扩展配置的事务写入出口。 */
    private final AccountChannelService accountChannelService;

    /** Copilot 绑定连接的查询出口。 */
    private final AccountChannelConnectionService accountChannelConnectionService;

    /**
     * 拆分余额密钥：换行、逗号、分号（含全角）分隔，保序去重去空。
     * @param raw 页面保存的余额密钥原文
     * @return Key 列表
     */
    public static List<String> splitCreditKeys(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (String piece : raw.split("[\\r\\n,;，；]+")) {
            String key = piece.trim();
            if (!key.isBlank()) {
                keys.add(key);
            }
        }
        return new ArrayList<>(keys);
    }

    /**
     * 解析余额 Key；显式空串表示清空，仅历史未配置记录可以继承并回填。
     * @param entity 供应商行
     * @param extra 供应商扩展配置（回填成功后同步写入该 Map）
     * @return 参与查询的 Key；未配置时为空列表
     */
    public List<String> resolveCreditKeys(SysAccountChannel entity, Map<String, Object> extra) {
        Object configured = extra.get("credit_key");
        if (configured != null) {
            // 显式配置（含清空成空串）：空串表示「不查询余额」，不再回落、不再回填
            return splitCreditKeys(String.valueOf(configured));
        }
        List<String> inherited = extractAllKeys(entity.getCredentials());
        if (inherited.isEmpty() && isCopilotProvider(entity)) {
            // Copilot 渠道行没有 API Key：设备码授权的 ghu_ 长效令牌落在绑定连接
            // （连接表 credentials.refresh_token），从最近一条连接促升为余额密钥。
            inherited = copilotConnectionKeys(entity);
        }
        if (inherited.isEmpty()) {
            return List.of();
        }
        promoteCreditKey(entity, extra, inherited);
        return inherited;
    }

    /**
     * 从 Copilot 最近一次绑定连接取长效令牌，保留连接服务的既有排序。
     * @param entity 供应商行
     * @return 长效令牌列表；无连接或凭据缺失时为空
     */
    private List<String> copilotConnectionKeys(SysAccountChannel entity) {
        SysAccountChannelConnection conn = accountChannelConnectionService.findLatest(entity.getProviderId());
        if (conn == null || conn.getCredentials() == null) {
            return List.of();
        }
        String token = str(conn.getCredentials(), "refresh_token");
        return token == null || token.isBlank() ? List.of() : List.of(token);
    }

    /**
     * 显式余额密钥优先；无令牌但配齐 AK/SK 时返回签名占位 Key。
     * @param entity 供应商行
     * @param extra 供应商扩展配置
     * @return 参与查询的 Key
     */
    public List<String> effectiveCreditKeys(SysAccountChannel entity, Map<String, Object> extra) {
        List<String> keys = resolveCreditKeys(entity, extra);
        if (!keys.isEmpty()) {
            return keys;
        }
        return hasCreditAkSk(extra) ? List.of(CREDIT_AKSK_KEY) : keys;
    }

    /**
     * 判断 AK/SK 签名密钥是否均非空。
     * @param extra 供应商扩展配置
     * @return 是否配齐
     */
    public boolean hasCreditAkSk(Map<String, Object> extra) {
        String accessKey = str(extra, "credit_access_key");
        String secretKey = str(extra, "credit_secret_key");
        return accessKey != null && !accessKey.isBlank()
                && secretKey != null && !secretKey.isBlank();
    }

    /**
     * 将继承到的渠道 Key 显式落为余额密钥；失败仅记日志，本次仍使用候选 Key。
     * @param entity 供应商行
     * @param extra 供应商扩展配置
     * @param keys 渠道 Key 列表
     */
    private void promoteCreditKey(SysAccountChannel entity, Map<String, Object> extra, List<String> keys) {
        String joined = String.join("\n", keys);
        try {
            Map<String, Object> patch = new LinkedHashMap<>(extra);
            patch.put("credit_key", joined);
            accountChannelService.updateExtra(entity.getProviderId(), patch);
            extra.put("credit_key", joined);
            log.info("[credit] 供应商 {} 未配置余额密钥，已把渠道 API Key 回填为余额密钥", entity.getProviderId());
        } catch (Exception e) {
            log.warn("[credit] 供应商 {} 余额密钥回填失败（本次仍按渠道 Key 查询）: {}",
                    entity.getProviderId(), e.getMessage());
        }
    }

    /**
     * 提取历史管理口径中的全部 Key：数组元素原样保留，标量按逗号拆分。
     *
     * <p>此口径与运行期客户端的 ProviderCredentials 不同，不扩展历史余额候选集合。</p>
     * @param credentials 凭证
     * @return 去重保序的 Key 列表
     */
    public List<String> extractAllKeys(Map<String, Object> credentials) {
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        if (credentials != null) {
            Object multi = credentials.get("api_keys");
            if (multi instanceof List<?> list) {
                for (Object o : list) {
                    if (o != null && !o.toString().isBlank()) {
                        set.add(o.toString());
                    }
                }
            }
            Object single = credentials.get("api_key");
            if (single instanceof String s && !s.isBlank()) {
                // 多 Key 以逗号拼接存储（与 api_keys 列表、列表统计 api_key_count 的口径一致），
                // 按逗号拆开后逐项入集，避免只取到单个 Key 导致余额面板少显示
                for (String part : s.split(",")) {
                    String trimmed = part.trim();
                    if (!trimmed.isEmpty()) {
                        set.add(trimmed);
                    }
                }
            }
        }
        return new ArrayList<>(set);
    }
}
