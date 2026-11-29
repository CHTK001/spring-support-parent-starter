package com.chua.starter.account.channel.service;

import com.chua.common.support.ai.chat.AuthHeaders;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.datasearch.credit.model.BalancePart;
import com.chua.starter.datasearch.credit.model.CreditMapping;
import com.chua.starter.datasearch.credit.model.CreditQuery;
import com.chua.starter.datasearch.credit.model.CreditResult;
import com.chua.starter.datasearch.credit.support.CreditQueries;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.chua.starter.account.channel.support.AccountChannelModelInput.str;
import static com.chua.starter.account.channel.view.AccountChannelView.maskKey;

/**
 * 渠道余额逐密钥查询：候选请求、鉴权、回落与读数投影。
 *
 * <p>本服务只返回渠道读数，不管理宿主的快照、缓存、告警或调度。</p>
 *
 * @author CH
 */
@Service
@RequiredArgsConstructor
public class AccountChannelCreditQueryService {

    private static final int CREDIT_ERROR_LIMIT = 400;

    /** 渠道余额候选与厂商识别。 */
    private final AccountChannelCreditProviderService creditProviderService;

    /** 令牌到期声明解析。 */
    private final ObjectMapper objectMapper;

    /** 单段余额明细。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreditPart(String label, BigDecimal amount, String currency) {
    }

    /** 单密钥读数；失败字段与已有接口的非空 JSON 约定一致。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreditReading(int index, String mask, boolean ok, String source,
                                BigDecimal remain, BigDecimal used, BigDecimal total,
                                String currency, List<CreditPart> parts, String error,
                                Map<String, Object> extra) {
    }

    /**
     * 按密钥顺序逐个查询，每个密钥独立执行候选回落。
     *
     * @param entity 渠道
     * @param extra 渠道扩展配置
     * @param keys 查询密钥
     * @return 与密钥等长、同序的读数
     */
    public List<CreditReading> queryCreditRows(SysAccountChannel entity, Map<String, Object> extra,
                                               List<String> keys) {
        List<CreditReading> rows = new ArrayList<>(keys.size());
        for (int i = 0; i < keys.size(); i++) {
            rows.add(creditOfKey(entity, extra, keys.get(i), i));
        }
        return rows;
    }

    /** 单个密钥按候选顺序尝试，第一条成功读数胜出。 */
    public CreditReading creditOfKey(SysAccountChannel entity, Map<String, Object> extra,
                                      String key, int index) {
        List<CreditQuery> queries = creditCandidates(entity, extra, key);
        List<String> failures = new ArrayList<>(queries.size());
        for (CreditQuery query : queries) {
            CreditResult result = CreditQueries.query(query);
            if (result.isOk()) {
                return creditRow(result, index, key);
            }
            String reason = result.getError() == null ? "未返回余额" : result.getError();
            failures.add(query.getKind() + ": " + reason);
        }
        return new CreditReading(index, maskKey(key), false, null, null, null, null, null, null,
                creditErrorText(failures), null);
    }

    private List<CreditQuery> creditCandidates(SysAccountChannel entity, Map<String, Object> extra, String key) {
        List<String> kinds = creditProviderService.candidateKinds(entity, extra);
        String kind = creditProviderService.explicitCreditKind(extra);
        String explicitUrl = str(extra, "credit_url");
        String expression = str(extra, "credit_expression");
        String brand = AccountChannelCreditProviderService.creditBrand(entity, extra);
        List<String> attempts = kind != null && !ProviderCreditLoginService.KIND.equals(kind)
                ? List.of(kind) : kinds;
        List<CreditQuery> queries = new ArrayList<>(attempts.size());
        for (String candidate : attempts) {
            CreditQuery query = new CreditQuery();
            query.setKind(candidate);
            query.setProviderId(brand);
            query.setExpression(expression);
            query.setOriginUrl(entity.getBaseUrl());
            boolean builtinUrl = "host".equals(candidate) || "openai".equals(candidate)
                    || "registry".equals(candidate) || "moss".equals(candidate)
                    || "agnes".equals(candidate) || "deepseek".equals(candidate)
                    || "opencode".equals(candidate) || "opencode-console".equals(candidate)
                    || "shusheng".equals(candidate) || "zai".equals(candidate)
                    || "volc-plan".equals(candidate)
                    || "ppio".equals(candidate) || "anthropic".equals(candidate)
                    || "xai".equals(candidate) || "sensenova".equals(candidate)
                    || "qianfan".equals(candidate) || "copilot".equals(candidate);
            String url = explicitUrl != null ? explicitUrl : (builtinUrl ? null : entity.getBaseUrl());
            query.setUrl(url);
            query.setProxy(entity.getProxy());
            if ("custom".equals(candidate)) {
                query.setMapping(creditMappings(extra));
            }
            applyCreditAuth(query, entity, extra, key, candidate);
            applyCreditClientHeaders(query, extra);
            String accessKey = str(extra, "credit_access_key");
            String secretKey = str(extra, "credit_secret_key");
            if (accessKey != null && !accessKey.isBlank()) {
                query.setAccessKey(accessKey.trim());
            }
            if (secretKey != null && !secretKey.isBlank()) {
                query.setSecretKey(secretKey.trim());
            }
            queries.add(query);
        }
        return queries;
    }

    private static void applyCreditClientHeaders(CreditQuery query, Map<String, Object> extra) {
        String ua = strOf(extra, "credit_ua");
        if (ua != null && !ua.isBlank()) {
            query.header("User-Agent", ua.trim());
        }
        Object raw = extra.get("credit_headers");
        if (raw instanceof Map<?, ?> headers) {
            for (Map.Entry<?, ?> entry : headers.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) {
                    continue;
                }
                String name = entry.getKey().toString().trim();
                String value = entry.getValue().toString().trim();
                if (!name.isBlank() && !value.isBlank()) {
                    query.header(name, value);
                }
            }
        } else if (raw instanceof List<?> rows) {
            for (Object item : rows) {
                if (!(item instanceof Map<?, ?> map)) {
                    continue;
                }
                Object name = map.get("name");
                Object value = map.get("value");
                if (name == null || value == null) {
                    continue;
                }
                String nameText = name.toString().trim();
                String valueText = value.toString().trim();
                if (!nameText.isBlank() && !valueText.isBlank()) {
                    query.header(nameText, valueText);
                }
            }
        }
    }

    private static void applyCreditAuth(CreditQuery query, SysAccountChannel entity,
                                        Map<String, Object> extra, String key, String kind) {
        if ("moss".equals(kind) || "agnes".equals(kind) || "deepseek".equals(kind) || "sub2api".equals(kind)
                || "minimax-platform".equals(kind) || "zai".equals(kind) || "opencode".equals(kind)
                || "opencode-console".equals(kind) || "ppio".equals(kind)
                || "anthropic".equals(kind) || "xai".equals(kind) || "tokenrhythm".equals(kind)
                || "qianfan".equals(kind) || "copilot".equals(kind)) {
            query.setToken(key);
            return;
        }
        if (AuthHeaders.isNone(entity.getAuthScheme())) {
            return;
        }
        String rawHeader = strOf(extra, "auth_header");
        String header = AuthHeaders.headerName(rawHeader);
        String prefix = AuthHeaders.headerPrefix(rawHeader, strOf(extra, "auth_prefix"));
        String value = prefix + key;
        if (AuthHeaders.DEFAULT_HEADER.equalsIgnoreCase(header)) {
            query.setToken(value);
        } else {
            query.header(header, value);
        }
    }

    private static List<CreditMapping> creditMappings(Map<String, Object> extra) {
        Object raw = extra.get("credit_mapping");
        if (!(raw instanceof List<?> rows)) {
            return null;
        }
        List<CreditMapping> mappings = new ArrayList<>(rows.size());
        for (Object row : rows) {
            if (!(row instanceof Map<?, ?> map)) {
                continue;
            }
            Object field = map.get("field");
            Object expression = map.get("expression");
            if (!(field instanceof String fieldName) || fieldName.isBlank()
                    || !(expression instanceof String expr) || expr.isBlank()) {
                continue;
            }
            CreditMapping mapping = new CreditMapping();
            mapping.setField(fieldName.trim().toLowerCase(Locale.ROOT));
            mapping.setExpression(expr.trim());
            mappings.add(mapping);
        }
        return mappings.isEmpty() ? null : mappings;
    }

    private static String strOf(Map<String, Object> map, String key) {
        return AccountChannelCreditProviderService.strOf(map, key);
    }

    private CreditReading creditRow(CreditResult result, int index, String key) {
        List<BalancePart> rawParts = result.getParts() == null ? List.of() : result.getParts();
        List<CreditPart> parts = new ArrayList<>(rawParts.size());
        for (BalancePart part : rawParts) {
            parts.add(new CreditPart(part.getLabel(), part.getAmount(), part.getCurrency()));
        }
        BigDecimal remain = rawParts.isEmpty() ? null : rawParts.get(0).getAmount();
        BigDecimal used = rawParts.size() > 1 ? rawParts.get(1).getAmount() : null;
        Map<String, Object> extra = result.getExtra();
        Long expiresAt = jwtExpiresAt(key);
        if (expiresAt != null) {
            Map<String, Object> merged = extra == null
                    ? new LinkedHashMap<>(4) : new LinkedHashMap<>(extra);
            merged.put("expires_at", expiresAt);
            extra = merged;
        }
        return new CreditReading(index, maskKey(key), true, result.getSource(), remain, used,
                remain == null ? null : (used == null ? remain : remain.add(used)),
                result.getCurrency(), parts, null, extra);
    }

    private Long jwtExpiresAt(String key) {
        if (key == null) {
            return null;
        }
        String[] segments = key.split("\\.");
        if (segments.length != 3) {
            return null;
        }
        try {
            byte[] payload = java.util.Base64.getUrlDecoder().decode(segments[1]);
            com.fasterxml.jackson.databind.JsonNode node = objectMapper.readTree(payload);
            com.fasterxml.jackson.databind.JsonNode exp = node.get("exp");
            if (exp == null || !exp.canConvertToLong()) {
                return null;
            }
            long value = exp.asLong();
            return value < 100_000_000_000L ? value * 1000L : value;
        } catch (Exception e) {
            return null;
        }
    }

    private static String creditErrorText(List<String> failures) {
        String text = failures.isEmpty() ? "没有可用的余额查询实现" : String.join("；", failures);
        return text.length() <= CREDIT_ERROR_LIMIT ? text : text.substring(0, CREDIT_ERROR_LIMIT) + "…";
    }
}
