package com.chua.starter.ai.support.manage.service;

import com.chua.common.support.utils.CollectionUtils;
import com.chua.starter.account.channel.service.AccountChannelCreditCredentialService;
import com.chua.starter.account.channel.service.AccountChannelCreditProviderService;
import com.chua.starter.account.channel.service.AccountChannelCreditQueryService;
import com.chua.starter.account.channel.service.AccountChannelCreditQueryService.CreditPart;
import com.chua.starter.account.channel.service.AccountChannelCreditQueryService.CreditReading;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.ai.support.manage.common.ApiResult;
import com.chua.starter.ai.support.manage.store.SysAiProviderCredit;
import com.chua.starter.ai.support.manage.store.SysAiProviderCreditHistory;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 余额面板与定时刷新的共享读数链路，管理 AI 快照、历史和进程内缓存。
 *
 * <p>渠道候选、鉴权及逐密钥回源由账号模块提供；实时面板告警由调用方传入。</p>
 *
 * @author CH
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ProviderCreditReadService {

    /** 余额快照与历史持久化。 */
    private final ProviderCreditSnapshotService providerCreditSnapshotService;
    /** 渠道余额凭据解析。 */
    private final AccountChannelCreditCredentialService creditCredentialService;
    /** 渠道余额候选与口径。 */
    private final AccountChannelCreditProviderService creditProviderService;
    /** 渠道逐密钥查询。 */
    private final AccountChannelCreditQueryService creditQueryService;
    /** 快照结构化字段序列化。 */
    private final ObjectMapper objectMapper;

    /** 仅在实时面板查询后执行的告警判定。 */
    @FunctionalInterface
    public interface CreditWarning {
        CreditWarn evaluate(SysAccountChannel entity, Map<String, Object> extra, boolean anyOk, CreditTotal total);
    }

    /**
     * 余额读数缓存时长：面板每次打开都会拉一次，逐 Key 出网不便宜，5 分钟内的重复打开直接回缓存
     */
    private static final long CREDIT_CACHE_TTL_MS = 5L * 60L * 1000L;

    /**
     * 缓存条数上限：超过先清过期，仍超就整体清空（供应商数量有限，正常到不了）
     */
    private static final int CREDIT_CACHE_LIMIT = 256;

    /**
     * 余额读数缓存：指纹 → 快照
     */
    private static final Map<String, CreditSnapshot> CREDIT_CACHE = new ConcurrentHashMap<>();

    /**
     * AK/SK 签名型余额查询的占位 Key：供应商没有余额令牌（extra.credit_key 为空）
     * 但配齐了 extra.credit_access_key / credit_secret_key 时，用这个占位串走
     * AK/SK 签名链路（火山 Billing / 百度财务 / 七牛 / 阿里云 BSS 等）。
     */
    private static final String CREDIT_AKSK_KEY = AccountChannelCreditCredentialService.CREDIT_AKSK_KEY;

    /**
     * AK/SK 占位 Key 在页面与快照里的展示掩码（不脱敏成 ****，让用户知道走的是签名链路）。
     */
    private static final String CREDIT_AKSK_MASK = "AK/SK";

    /**
     * 汇总余额：同币种各 Key 之和。
     *
     * @param remain 剩余之和
     * @param used   已用之和
     * @param total  总量（remain + used）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreditTotal(BigDecimal remain, BigDecimal used, BigDecimal total) {
    }

    /**
     * {@code /credit} 完整载荷（前端契约字段名保持 snake_case）。
     *
     * @param providerId 供应商标识
     * @param url        上游地址
     * @param kind       余额口径（显式配置或 auto）
     * @param candidates 候选实现清单
     * @param level      口径分级（official / openai / relay / manual / none / uncovered）
     * @param loginUrl   「账号登录」入口（无可登录实现时为 null）
     * @param ok         是否至少一个 Key 查到读数
     * @param currency   汇总币种（取第一条成功读数）
     * @param total      汇总余额
     * @param keys       逐 Key 读数
     * @param cached     是否命中缓存（缓存命中 / 快照回放为 true，实时查询为 false）
     * @param cachedAt   缓存时间（epoch 毫秒）
     * @param ageSeconds 缓存年龄（秒）
     * @param message    不可查询时的原因说明
     * @param warn       余额低量告警判定（未配置阈值为 null）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreditPanelPayload(@JsonProperty("provider_id") String providerId, String url, String kind,
                              List<String> candidates, String level,
                              @JsonProperty("login_url") String loginUrl, boolean ok, String currency,
                              CreditTotal total, List<CreditReading> keys, Boolean cached,
                              @JsonProperty("cached_at") Long cachedAt,
                              @JsonProperty("age_seconds") Long ageSeconds, String message,
                              @JsonProperty("warn") CreditWarn warn) {

        /**
         * 14 参便捷构造：warn 缺省 null，兼容存量构造点（告警信息只有实时回源路径会带）。
         */
        public CreditPanelPayload(String providerId, String url, String kind, List<String> candidates, String level,
                           String loginUrl, boolean ok, String currency, CreditTotal total, List<CreditReading> keys,
                           Boolean cached, Long cachedAt, Long ageSeconds, String message) {
            this(providerId, url, kind, candidates, level, loginUrl, ok, currency, total, keys,
                    cached, cachedAt, ageSeconds, message, null);
        }

        /**
         * 缓存命中副本：保留原读数，改写缓存三件套（cached / cached_at / age_seconds）。
         *
         * @param at 命中的快照时间（epoch 毫秒）
         * @return 带缓存标记的新载荷
         */
        public CreditPanelPayload cachedCopy(long at) {
            long now = System.currentTimeMillis();
            return new CreditPanelPayload(providerId, url, kind, candidates, level, loginUrl, ok,
                    currency, total, keys, true, at, (now - at) / 1000L, message, warn);
        }
    }

    /**
     * 余额低量告警判定结果（随 {@code /credit} 载荷回给前端展示）。
     *
     * @param threshold 命中档位的告警阈值（未触发时为最低档阈值，即 extra.credit_warn_threshold）
     * @param remain    本次汇总剩余余额（无读数为 null）
     * @param triggered 余额是否已低于等于某一档阈值
     * @param level     命中的最高告警档位（warn/critical/urgent；未触发为 null）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreditWarn(BigDecimal threshold, BigDecimal remain, boolean triggered, String level) {
    }

    /**
     * 余额同步报告（「同步」响应的 {@code credit} 分节）。
     *
     * @param keys     参与查询的 Key 数
     * @param ok       是否至少一个 Key 查到读数
     * @param success  查到读数的 Key 数
     * @param failed   失败的 Key 数
     * @param syncedAt 本次同步时间（epoch 毫秒；跳过时为 null）
     * @param message  跳过原因（正常同步时为 null）
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreditSyncReport(int keys, boolean ok, long success, long failed,
                                   @JsonProperty("synced_at") Long syncedAt, String message) {

        /**
         * 跳过报告：无 Key / 无余额口径，未出网。
         *
         * @param reason 跳过原因
         * @return 报告
         */
        public static CreditSyncReport skipped(String reason) {
            return new CreditSyncReport(0, false, 0, 0, null, reason);
        }
    }

    /**
     * 余额读数快照：缓存时间 + 完整响应载荷
     *
     * @param at      缓存时间（epoch 毫秒）
     * @param payload 完整响应
     */
    private record CreditSnapshot(long at, CreditPanelPayload payload) {
    }

    /**
     * 余额读数的缓存指纹：供应商 + 上游地址 + Key 列表 + 余额口径，任一变化即视为新键。
     *
     * @param providerId     供应商标识
     * @param baseUrl        上游地址
     * @param keys           参与查询的 Key
     * @param configuredKind 显式余额实现（可为 null）
     * @param extra          供应商扩展配置
     * @return 指纹串
     */
    private static String creditFingerprint(String providerId, String baseUrl, List<String> keys,
                                            String configuredKind, Map<String, Object> extra) {
        return providerId + "|" + baseUrl + "|" + keys + "|" + configuredKind
                + "|" + strOf(extra, "credit_url") + "|" + strOf(extra, "credit_expression")
                + "|" + strOf(extra, "credit_mapping");
    }

    /**
     * 写入余额读数缓存：超限时先清过期条目，仍超则整体清空。
     *
     * @param fingerprint 缓存指纹
     * @param payload     完整响应
     */
    private static void cacheCredit(String fingerprint, CreditPanelPayload payload) {
        if (CREDIT_CACHE.size() >= CREDIT_CACHE_LIMIT) {
            long now = System.currentTimeMillis();
            CREDIT_CACHE.values().removeIf(snapshot -> now - snapshot.at() > CREDIT_CACHE_TTL_MS);
            if (CREDIT_CACHE.size() >= CREDIT_CACHE_LIMIT) {
                CREDIT_CACHE.clear();
            }
        }
        CREDIT_CACHE.put(fingerprint, new CreditSnapshot(System.currentTimeMillis(), payload));
    }

    /**
     * 余额密钥哈希：SHA-256 十六进制（落库不存明文）。
     *
     * @param key 余额密钥明文
     * @return 64 位十六进制串
     */
    private static String creditKeyHash(String key) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16))
                        .append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            // JVM 必有 SHA-256；异常环境退化为哈希码，至少不落明文
            return String.format("%064x", key.hashCode());
        }
    }

    /**
     * 把本轮逐 Key 读数落库（先删后增，整批同一 synced_at）。
     *
     * <p>落库失败只记日志：余额面板的主链路（进程内缓存 + 实时查询）不受影响。</p>
     *
     * @param providerId 供应商标识
     * @param keys       参与查询的 Key（与 rows 同序）
     * @param rows       creditOfKey 产出的逐 Key 读数
     */
    private void persistCreditSnapshots(String providerId, List<String> keys, List<CreditReading> rows) {
        try {
            long now = System.currentTimeMillis();
            List<SysAiProviderCredit> snapshots = new ArrayList<>(rows.size());
            for (int i = 0; i < rows.size(); i++) {
                CreditReading row = rows.get(i);
                SysAiProviderCredit snapshot = new SysAiProviderCredit();
                snapshot.setProviderId(providerId);
                snapshot.setKeyHash(creditKeyHash(keys.get(i)));
                // 掩码取读数行自带值：正常 Key 是 maskKey(key)，AK/SK 占位链路是「AK/SK」
                snapshot.setKeyMask(rows.get(i).mask());
                snapshot.setOk(row.ok());
                snapshot.setRemain(row.remain() == null ? null : row.remain().doubleValue());
                snapshot.setUsed(row.used() == null ? null : row.used().doubleValue());
                snapshot.setTotal(row.total() == null ? null : row.total().doubleValue());
                snapshot.setCurrency(row.currency());
                snapshot.setSource(row.source());
                snapshot.setParts(objectMapper.writeValueAsString(row.parts()));
                snapshot.setExtra(row.extra() == null ? null : objectMapper.writeValueAsString(row.extra()));
                snapshot.setError(row.error());
                snapshot.setSyncedAt(now);
                snapshot.setCreateTime(now);
                snapshot.setUpdateTime(now);
                snapshots.add(snapshot);
            }
            providerCreditSnapshotService.replaceAll(snapshots);
            // 追加余额历史（趋势图取数）：与快照同批同参逐 Key 落一行；
            // 历史是增值数据，追加 / 清理失败只记日志，不影响快照主链路
            List<SysAiProviderCreditHistory> history = new ArrayList<>(snapshots.size());
            for (SysAiProviderCredit snapshot : snapshots) {
                SysAiProviderCreditHistory row = new SysAiProviderCreditHistory();
                row.setProviderId(snapshot.getProviderId());
                row.setKeyHash(snapshot.getKeyHash());
                row.setKeyMask(snapshot.getKeyMask());
                row.setOk(snapshot.getOk());
                row.setRemain(snapshot.getRemain());
                row.setUsed(snapshot.getUsed());
                row.setCurrency(snapshot.getCurrency());
                row.setSource(snapshot.getSource());
                row.setSyncedAt(now);
                row.setCreateTime(now);
                history.add(row);
            }
            providerCreditSnapshotService.appendHistory(history);
            providerCreditSnapshotService.pruneHistory(now);
        } catch (Exception e) {
            log.warn("[ProviderCredit] 余额快照落库失败 provider={}: {}", providerId, e.getMessage());
        }
    }

    /**
     * 读最近一次落库的按 Key 快照，拼成 /credit 页面载荷。
     *
     * <p>只在「快照未过期（TTL 内）、Key 清单与当前完全一致、且至少一个 Key 成功」
     * 时可用；否则返回 null 走实时回源——全失败快照是上一轮的失败现场，
     * 不当新鲜读数回放。汇总口径与实时查询一致：只累加与第一条
     * 成功读数同币种的行。</p>
     *
     * @param entity         供应商
     * @param extra          供应商扩展配置
     * @param keys           当前参与查询的 Key
     * @param configuredKind 显式余额实现（可为 null）
     * @return 页面载荷；快照不可用时为 null
     */
    private CreditPanelPayload persistedCreditPayload(SysAccountChannel entity, Map<String, Object> extra,
                                                      List<String> keys, String configuredKind) {
        List<SysAiProviderCredit> snapshots = providerCreditSnapshotService.listByProvider(entity.getProviderId());
        if (snapshots.isEmpty()) {
            return null;
        }
        long now = System.currentTimeMillis();
        Long syncedAt = snapshots.get(0).getSyncedAt();
        if (syncedAt == null || now - syncedAt > CREDIT_CACHE_TTL_MS) {
            return null;
        }
        // 全失败快照不回放：那是上一轮的失败现场（上游抖动 / 配置未就绪），当缓存
        // 供出去就是「面板首刷陈旧错误」；返回 null 走实时回源拿当下的真实结果
        boolean anyOkSnapshot = snapshots.stream().anyMatch(s -> Boolean.TRUE.equals(s.getOk()));
        if (!anyOkSnapshot) {
            return null;
        }
        Map<String, SysAiProviderCredit> byHash = new HashMap<>(snapshots.size() * 2);
        for (SysAiProviderCredit snapshot : snapshots) {
            byHash.put(snapshot.getKeyHash(), snapshot);
        }
        List<CreditReading> rows = new ArrayList<>(keys.size());
        for (int i = 0; i < keys.size(); i++) {
            SysAiProviderCredit snapshot = byHash.get(creditKeyHash(keys.get(i)));
            if (snapshot == null) {
                // Key 清单已变（增删改密钥）：落库快照与当前口径不一致，回源
                return null;
            }
            rows.add(creditRowOfSnapshot(snapshot, i));
        }
        BigDecimal sumRemain = BigDecimal.ZERO;
        BigDecimal sumUsed = BigDecimal.ZERO;
        boolean anyRemain = false;
        String currency = null;
        for (CreditReading row : rows) {
            if (row.remain() == null) {
                continue;
            }
            anyRemain = true;
            if (currency == null) {
                currency = row.currency();
            }
            if (currency == null || currency.equals(row.currency())) {
                sumRemain = sumRemain.add(row.remain());
                if (row.used() != null) {
                    sumUsed = sumUsed.add(row.used());
                }
            }
        }
        boolean anyOk = rows.stream().anyMatch(CreditReading::ok);
        return new CreditPanelPayload(entity.getProviderId(),
                entity.getBaseUrl() == null ? "" : entity.getBaseUrl().trim(),
                configuredKind == null ? "auto" : configuredKind,
                candidateKinds(entity, extra), creditLevel(entity, extra), findLoginUrl(entity, extra),
                anyOk, currency, creditTotal(anyRemain ? sumRemain : null, sumUsed), rows, true, syncedAt,
                (now - syncedAt) / 1000L, null);
    }

    /**
     * 落库快照 → /credit 逐 Key 行（结构与实时查询的 creditRow 一致）。
     *
     * @param snapshot 快照行
     * @param index    Key 序号
     * @return 页面行
     */
    private CreditReading creditRowOfSnapshot(SysAiProviderCredit snapshot, int index) {
        boolean ok = Boolean.TRUE.equals(snapshot.getOk());
        String error = !ok && snapshot.getError() != null && !snapshot.getError().isBlank()
                ? snapshot.getError() : null;
        return new CreditReading(index, snapshot.getKeyMask(), ok, snapshot.getSource(),
                snapshot.getRemain() == null ? null : BigDecimal.valueOf(snapshot.getRemain()),
                snapshot.getUsed() == null ? null : BigDecimal.valueOf(snapshot.getUsed()),
                snapshot.getTotal() == null ? null : BigDecimal.valueOf(snapshot.getTotal()),
                snapshot.getCurrency(), creditPartsOfSnapshot(snapshot.getParts()), error,
                creditExtraOfSnapshot(snapshot.getExtra()));
    }

    /**
     * 反序列化快照里的多段读数 JSON；损坏时返回空列表（不抛异常）。
     *
     * @param partsJson 快照 JSON
     * @return 多段读数
     */
    private List<CreditPart> creditPartsOfSnapshot(String partsJson) {
        if (partsJson == null || partsJson.isBlank()) {
            return List.of();
        }
        try {
            List<CreditPart> parts = objectMapper.readValue(partsJson, new TypeReference<List<CreditPart>>() {
            });
            return parts == null ? List.of() : parts;
        } catch (Exception ignored) {
            // 快照 JSON 损坏：按无多段读数处理
        }
        return List.of();
    }

    /**
     * 反序列化快照里的供应商专属结构化数据 JSON（sub2api 订阅明细等）；
     * 损坏时返回 null（不抛异常，前端按无 extra 渲染）。
     *
     * @param extraJson 快照 JSON
     * @return 供应商专属结构化数据；无 / 损坏时为 null
     */
    private Map<String, Object> creditExtraOfSnapshot(String extraJson) {
        if (extraJson == null || extraJson.isBlank()) {
            return null;
        }
        try {
            Map<String, Object> extra = objectMapper.readValue(extraJson, new TypeReference<Map<String, Object>>() {
            });
            return CollectionUtils.isEmpty(extra) ? null : extra;
        } catch (Exception ignored) {
            // 快照 JSON 损坏：按无 extra 处理
        }
        return null;
    }

    /**
     * 替换读数行的展示掩码（AK/SK 占位链路把 **** 换成「AK/SK」标识）。
     *
     * @param row  原读数行
     * @param mask 新掩码
     * @return 仅掩码不同的新读数行
     */
    public static CreditReading withMask(CreditReading row, String mask) {
        return new CreditReading(row.index(), mask, row.ok(), row.source(), row.remain(), row.used(),
                row.total(), row.currency(), row.parts(), row.error(), row.extra());
    }

    /**
     * 汇总余额。
     *
     * <p>没有任何带余额的行（如 ModelScope 只有当日用量、无主余额）时返回 null，
     * 载荷里省略 total，避免下游把占位的 0 当「余额 0.00」展示。</p>
     *
     * @param remain 各 Key 剩余之和；无余额行时为 null
     * @param used   各 Key 已用之和
     * @return 汇总余额（remain / used / total）；无余额行时为 null
     */
    public static CreditTotal creditTotal(BigDecimal remain, BigDecimal used) {
        if (remain == null) {
            return null;
        }
        return new CreditTotal(remain, used, remain.add(used == null ? BigDecimal.ZERO : used));
    }

    /**
     * 余额刷新：逐 Key 真查一次上游余额并按 Key 落库（sys_ai_provider_credit，先删后增）。
     *
     * <p>三个调用方共用本方法：「同步」的余额分节、面板的 {@code refresh=true} 强制回源
     * （经 {@code /credit}）、时间轮定时刷新（{@code CreditRefreshScheduler}）。候选实现与
     * 鉴权口径与面板查询完全一致，但不带面板的 5 分钟读缓存——每次调用都强制回源，
     * 并把读数写成新的按 Key 快照供重启后回放。</p>
     *
     * @param entity 提供商行
     * @return 余额报告（keys / ok / success / failed / synced_at）；无 Key 或无余额口径时返回 null
     */
    public CreditSyncReport refreshProviderCredit(SysAccountChannel entity) {
        Map<String, Object> extra = entity.getExtra() == null ? new HashMap<>(4) : entity.getExtra();
        // 与 /credit 同口径：显式余额密钥优先，无令牌但配齐 AK/SK 时走签名链路（见 effectiveCreditKeys）
        List<String> keys = effectiveCreditKeys(entity, extra);
        if (keys.isEmpty()) {
            return null;
        }
        // 无上游地址（none）或官方站点未收录余额接口（uncovered）：没有可查的口径，不浪费出网
        String level = creditLevel(entity, extra);
        if ("none".equals(level) || "uncovered".equals(level)) {
            return null;
        }
        List<CreditReading> rows = new ArrayList<>(keys.size());
        for (int i = 0; i < keys.size(); i++) {
            rows.add(creditOfKey(entity, extra, keys.get(i), i));
        }
        // AK/SK 占位链路：唯一读数行标「AK/SK」，快照与面板同口径
        if (keys.size() == 1 && CREDIT_AKSK_KEY.equals(keys.get(0)) && !rows.isEmpty()) {
            rows.set(0, withMask(rows.get(0), CREDIT_AKSK_MASK));
        }
        long success = rows.stream().filter(CreditReading::ok).count();
        persistCreditSnapshots(entity.getProviderId(), keys, rows);
        // 刷新后失效面板的进程内读缓存：下次打开 /credit 会读到刚落库的新快照
        CREDIT_CACHE.remove(creditFingerprint(entity.getProviderId(),
                entity.getBaseUrl() == null ? "" : entity.getBaseUrl().trim(),
                keys, str(extra, "credit_kind"), extra));
        return new CreditSyncReport(keys.size(), success > 0, success, keys.size() - success,
                System.currentTimeMillis(), null);
    }

    /**
     * 供应商余额与用量（只读）。
     *
     * <p>把一个供应商的每个 Key 当成一次独立的余额读数：Key 即令牌（或
     * {@code extra.credit_key} 余额专用密钥），地址取供应商的上游地址（或
     * {@code extra.credit_url}），查询实现由 {@code extra.credit_kind} 指定；
     * 没指定时按「厂商官方 → OpenAI 官方 → OpenAI 兼容计费 → Moss 非官方」
     * 依次回落，第一条查到数的实现胜出。余额口径完全复用账号模块查询服务
     * （与渠道管理页同一套 SPI），本接口只负责把 N 个 Key 的读数收成一份可直接渲染的
     * 结构，不承载任何厂商特有的字段解析。</p>
     *
     * <p>失败不抛异常：单个 Key 查不到只在该行写 {@code error}，页面照常有数据可看。
     * 汇总余额只累加与第一条成功读数同币种的行，避免 USD 与 CNY 直接相加。</p>
     *
     * <p>余额密钥支持多账号（换行 / 逗号 / 分号分隔），逐 Key 查询后分别展示并汇总；
     * 读数带 5 分钟缓存（{@code refresh=true} 强制回源），命中时响应多出
     * {@code cached / cached_at / age_seconds} 三个字段。失败读数不进缓存：
     * 全部 Key 都查失败只代表当下（上游抖动 / 配置未就绪），缓存或回放它会让面板
     * 首刷吃到上一轮的陈旧错误，因此只有至少一个 Key 成功的结果才可缓存复用。</p>
     *
     * @param providerId 供应商标识
     * @param entity     已校验可访问的渠道
     * @param refresh    跳过缓存强制回源
     * @param warning    实时读数的告警判定
     * @return { provider_id, url, kind, ok, currency, total:{remain,used,total}, keys:[...] }
     */
    public ApiResult<CreditPanelPayload> providerCredit(String providerId, SysAccountChannel entity,
                                                        boolean refresh, CreditWarning warning) {
        Map<String, Object> extra = entity.getExtra() == null ? new HashMap<>(4) : entity.getExtra();
        String baseUrl = entity.getBaseUrl() == null ? "" : entity.getBaseUrl().trim();
        String configuredKind = str(extra, "credit_kind");
        String kind = configuredKind == null ? "auto" : configuredKind;
        // 余额专用密钥（extra.credit_key）：Moss 这类「查询令牌 ≠ 渠道 Key」的上游用它查余额；
        // 支持多账号：换行 / 逗号 / 分号分隔逐个查。不再静默沿用渠道 API Key——沿用会让
        // 编辑页看不见真正查余额的 Key、无法删除，且同 Key 的新供应商会显示同一份余额；
        // 历史数据由 resolveCreditKeys 在首次查询时把渠道 Key 回填为显式余额密钥。
        // 无余额令牌但配齐 AK/SK（火山 Billing / 百度财务 / 七牛 / 阿里云 BSS 等签名型）时，
        // 用占位 Key 走签名链路，同样能查余额
        List<String> keys = effectiveCreditKeys(entity, extra);
        // 是否为 AK/SK 占位链路：读数行统一标「AK/SK」，让用户知道走的不是余额令牌
        boolean akSkOnly = keys.size() == 1 && CREDIT_AKSK_KEY.equals(keys.get(0));
        // 本次按哪条链路查的：自动识别时是「厂商官方 → OpenAI → OpenAI 兼容计费 → Moss 非官方 → 表达式」
        List<String> candidates = candidateKinds(entity, extra);
        // 余额口径分级：official（有官方预设）/ openai（OpenAI 官方）/ uncovered（官方站点但未收录余额接口）/
        // relay（中转站按协议探测）/ manual（页面上指定了唯一实现）/ none（没有上游地址，查不了）
        String level = creditLevel(entity, extra);
        // 「账号登录」入口：候选实现里能给出登录页的（如 Agnes），前端据此展示按钮
        String loginUrl = findLoginUrl(entity, extra);
        // 账密登录是令牌来源，与最终选择的余额查询类型无关；只要有可用登录页就引导登录
        boolean accountLogin = loginUrl != null;
        CreditPanelPayload blocked = null;
        if (baseUrl.isBlank() && str(extra, "credit_url") == null) {
            blocked = new CreditPanelPayload(providerId, baseUrl, kind, candidates, level, loginUrl,
                    false, null, null, List.of(), null, null, null, "未配置上游地址，无法查询余额");
        } else if ("uncovered".equals(level)) {
            String host = hostOf(baseUrl);
            String vendor = entity.getPlatform() == null || entity.getPlatform().isBlank()
                    ? "该厂商" : entity.getPlatform();
            blocked = new CreditPanelPayload(providerId, baseUrl, kind, candidates, level, loginUrl,
                    false, null, null, List.of(), null, null, null,
                    "上游是 " + vendor + " 官方站点（" + (host == null ? baseUrl : host) + "），"
                            + "本系统未收录它的余额接口；官方站点上没有中转计费协议，不做探测。"
                            + "可在「余额」里配自定义地址与字段表达式。");
        } else if (keys.isEmpty()) {
            blocked = new CreditPanelPayload(providerId, baseUrl, kind, candidates, level, loginUrl,
                    false, null, null, List.of(), null, null, null,
                    accountLogin
                            ? "尚未获取会话令牌：点击「登录」按钮打开上游门户完成登录，令牌会自动回填为余额密钥。"
                            : "未配置余额密钥，不查询余额；可在「编辑供应商 → 更多设置 → 余额 → 密钥」中填写。");
        }
        if (blocked != null) {
            return ApiResult.ok(blocked);
        }
        // 读数缓存：余额接口逐 Key 出网，面板每次打开都真查一遍太重；同一口径 5 分钟内直接回缓存，
        // 改了地址 / Key / 口径指纹即变，refresh=true 强制回源
        String fingerprint = creditFingerprint(providerId, baseUrl, keys, configuredKind, extra);
        if (!refresh) {
            CreditSnapshot hit = CREDIT_CACHE.get(fingerprint);
            if (hit != null && System.currentTimeMillis() - hit.at() <= CREDIT_CACHE_TTL_MS) {
                return ApiResult.ok(hit.payload().cachedCopy(hit.at()));
            }
            // 进程内缓存未命中（重启 / 过期）：读最近一次落库的按 Key 快照，TTL 内仍当缓存用，
            // 面板不再因为重启就显示「暂无数据」
            CreditPanelPayload persisted = persistedCreditPayload(entity, extra, keys, configuredKind);
            if (persisted != null) {
                CREDIT_CACHE.put(fingerprint, new CreditSnapshot(persisted.cachedAt(), persisted));
                return ApiResult.ok(persisted);
            }
        }
        List<CreditReading> rows = queryCreditRows(entity, extra, keys);
        BigDecimal sumRemain = BigDecimal.ZERO;
        BigDecimal sumUsed = BigDecimal.ZERO;
        boolean anyRemain = false;
        String currency = null;
        for (CreditReading row : rows) {
            if (row.remain() == null) {
                continue;
            }
            anyRemain = true;
            if (currency == null) {
                currency = row.currency();
            }
            if (currency == null || currency.equals(row.currency())) {
                sumRemain = sumRemain.add(row.remain());
                if (row.used() != null) {
                    sumUsed = sumUsed.add(row.used());
                }
            }
        }
        // AK/SK 占位链路：唯一读数行标「AK/SK」，页面与快照同口径
        if (akSkOnly && !rows.isEmpty()) {
            rows.set(0, withMask(rows.get(0), CREDIT_AKSK_MASK));
        }
        boolean anyOk = rows.stream().anyMatch(CreditReading::ok);
        CreditTotal total = creditTotal(anyRemain ? sumRemain : null, sumUsed);
        // 低量告警只挂实时回源路径：缓存命中 / 快照回放不重复评估，也不重复推送
        CreditWarn warn = warning.evaluate(entity, extra, anyOk, total);
        // 账密登录且全部读数失败：通常是会话令牌过期，引导回「登录」按钮重新登录
        String note = accountLogin && !anyOk
                ? "会话令牌可能已失效：请点击「登录」按钮重新登录后再查询。" : null;
        CreditPanelPayload payload = new CreditPanelPayload(providerId, baseUrl, kind, candidates, level,
                loginUrl, anyOk, currency, total, rows, false, null, null, note, warn);
        // 失败读数不进缓存：全部 Key 都查失败只代表当下，缓存它会让面板在 TTL 内
        // 反复吃到陈旧错误（只能靠 refresh 翻案）；成功读数才值得缓存复用
        if (payload.ok()) {
            cacheCredit(fingerprint, payload);
        }
        // 按 Key 持久化：重启 / 过期后面板仍能读到最近一次读数，时间轮也复用这张表
        persistCreditSnapshots(providerId, keys, rows);
        return ApiResult.ok(payload);
    }

    /**
     * 参与余额查询的有效 Key：显式余额密钥优先；没有令牌但配齐了 AK/SK 时用占位 Key
     * （{@link #CREDIT_AKSK_KEY}）走签名链路，让火山 Billing / 百度财务 / 七牛 /
     * 阿里云 BSS 这类「账户级 AK/SK 签名」供应商不填余额密钥也能查余额。
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 参与查询的 Key；两者都没有时为空列表
     */
    private List<String> effectiveCreditKeys(SysAccountChannel entity, Map<String, Object> extra) {
        return creditCredentialService.effectiveCreditKeys(entity, extra);
    }

    /**
     * 余额实现的候选链（显式口径优先，其次按厂商与地址自动回落）。
     *
     * <p>也是页面「已尝试」链路的唯一来源：查不到余额时把它显示出来，
     * 用户就能判断该换哪条口径（或该去配 credit_url + 表达式）。</p>
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 实现标识（按尝试顺序）
     */
    private List<String> candidateKinds(SysAccountChannel entity, Map<String, Object> extra) {
        return creditProviderService.candidateKinds(entity, extra);
    }

    /**
     * 余额口径分级（只读判定，不出网）。
     *
     * <p>200+ 家供应商不可能逐家写死余额实现，页面按这几级告诉用户「这家凭什么能查 /
     * 为什么查不到」，而不是只回一句失败：</p>
     * <ul>
     *   <li>{@code official}：厂商在余额登记表里有官方预设；</li>
     *   <li>{@code openai}：上游就是 OpenAI 官方；</li>
     *   <li>{@code uncovered}：上游是厂商官方站点，但没有可用的官方余额接口；</li>
     *   <li>{@code relay}：中转 / 聚合站，按协议依次探测（OpenAI 兼容计费）；</li>
     *   <li>{@code manual}：页面上指定了唯一实现（含自定义地址 + 表达式）；</li>
     *   <li>{@code none}：没有上游地址，没有可查的东西。</li>
     * </ul>
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 分级标识
     */
    private String creditLevel(SysAccountChannel entity, Map<String, Object> extra) {
        return creditProviderService.creditLevel(entity, extra);
    }

    /**
     * 找供应商的「账号登录」入口页。
     *
     * <p>优先级：页面显式配置（extra.credit_login_url）→ 候选余额实现里第一个
     * 给出登录页的（如 Agnes / DeepSeek / sub2api，其中 sub2api 按站点地址推出登录页）。</p>
     *
     * @param entity 供应商
     * @param extra  供应商扩展配置
     * @return 登录页地址；没有支持账号登录的实现为 null
     */
    private String findLoginUrl(SysAccountChannel entity, Map<String, Object> extra) {
        return creditProviderService.findLoginUrl(entity, extra);
    }

    /**
     * 取地址的域名。
     *
     * @param url 地址
     * @return 小写域名；地址非法或缺失时为 null
     */
    private static String hostOf(String url) {
        return AccountChannelCreditProviderService.hostOf(url);
    }

    /**
     * Map 取值（静态版，供静态辅助方法使用）。
     *
     * @param map 映射
     * @param key 键
     * @return 非空字符串；空串或缺失为 null
     */
    private static String strOf(Map<String, Object> map, String key) {
        return AccountChannelCreditProviderService.strOf(map, key);
    }

    /**
     * str。
     * @param map 映射
     * @param key Key
     * @return str的结果
     */
    private String str(Map<String, Object> map, String key) {
        return com.chua.starter.account.channel.support.AccountChannelModelInput.str(map, key);
    }

    private List<CreditReading> queryCreditRows(SysAccountChannel entity, Map<String, Object> extra,
                                               List<String> keys) {
        return creditQueryService.queryCreditRows(entity, extra, keys);
    }

    private CreditReading creditOfKey(SysAccountChannel entity, Map<String, Object> extra, String key, int index) {
        return creditQueryService.creditOfKey(entity, extra, key, index);
    }
}
