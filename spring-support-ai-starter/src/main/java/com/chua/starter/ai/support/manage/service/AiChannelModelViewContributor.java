package com.chua.starter.ai.support.manage.service;

import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelModel;
import com.chua.starter.account.channel.support.AccountChannelPlatforms;
import com.chua.starter.account.channel.view.AccountChannelModelViewContributor;
import com.chua.starter.ai.support.manage.store.SysAiModelMetrics;
import com.chua.starter.ai.support.util.AiModelMetricKeys;
import com.chua.starter.datasearch.provider.support.ProviderModelMetrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** AI runtime fields and metric caches shared by every channel model view. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChannelModelViewContributor implements AccountChannelModelViewContributor {

    /** Latest metric snapshot. */
    private final ModelMetricsSnapshotService metricsSnapshotService;
    /** Local model metric library. */
    private final SysAiModelMetricsService sysAiModelMetricsService;
    /** Local model price library. */
    private final SysAiModelPriceService modelPriceService;
    /** External ONNX directory entries. */
    private final OnnxExternalDirectoryService onnxExternalDirectoryService;

    /**
     * 指标索引构建时间戳（毫秒）
     */
    private volatile long metricsIndexLoadedAt = 0;

    /**
     * 指标索引（提供者标识::模型 → 快照行），供查询接口从 Redis 缓存组装指标
     */
    private volatile Map<String, Map<String, Object>> metricsIndex = Map.of();

    /**
     * 指标索引重建标记（单飞）：冷启动并发请求只放一个线程去建，其余直接用旧值返回。
     */
    private final java.util.concurrent.atomic.AtomicBoolean metricsIndexRefreshing =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    /**
     * 指标索引构建失败后的退避截止时间（毫秒）。
     *
     * <p>失败时既不能把可用索引覆盖成空表，也不能让后续每个请求都重查一次快照
     * （Redis 不可用时每次构建都要打两条全表 SQL，跨网络就是秒级）。</p>
     */
    private volatile long metricsIndexRetryAt = 0;

    /**
     * 指标索引 TTL（毫秒）：30 秒
     */
    private static final long METRICS_INDEX_TTL_MILLIS = 30_000;

    /**
     * 指标索引构建失败后的退避时长（毫秒）：3 秒
     */
    private static final long METRICS_INDEX_RETRY_BACKOFF_MILLIS = 3_000;

    /**
     * 本地指标库索引构建时间戳（毫秒）
     */
    private volatile long metricsLibraryLoadedAt = 0;

    /**
     * 本地指标库索引（归一化模型键 → 指标行）。
     *
     * <p>一次全量查询替代「每个模型查一次」：跨网络/慢库环境下逐模型查询会把
     * 一次列表请求放大成 N 次往返（实测远端 185 个模型耗时数分钟）。</p>
     */
    private volatile Map<String, SysAiModelMetrics> metricsLibraryIndex = Map.of();

    /**
     * 本地指标库索引重建标记（单飞）
     */
    private final java.util.concurrent.atomic.AtomicBoolean metricsLibraryRefreshing =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    /**
     * 本地指标库索引构建失败后的退避截止时间（毫秒）
     */
    private volatile long metricsLibraryRetryAt = 0;

    /**
     * 本地指标库索引 TTL（毫秒）：60 秒
     */
    private static final long METRICS_LIBRARY_TTL_MILLIS = 60_000;

    /**
     * 本地指标库索引构建失败后的退避时长（毫秒）：5 秒
     */
    private static final long METRICS_LIBRARY_RETRY_BACKOFF_MILLIS = 5_000;

    /**
     * 需要合并进模型行 指标 的快照指标键。
     */
    private static final String[] METRIC_KEYS = {
            "price_input_per_musd", "price_output_per_musd",
            "price_cache_hit_per_musd", "price_cache_write_per_musd",
            "intelligence_index", "output_speed_tps", "latency_first_token_seconds",
            "probe_latency_ms", "icon_url", "reasoning_model", "web_search",
            "image_input", "function_calling", "streaming", "async", "context_window_tokens",
            "hle_score", "omniscience_index",
            "gpqa_score",
            "aime25_score",
            "livecodebench_score",
            "scicode_score",
            "ifbench_score",
            "critpt_score",
            "mmmu_pro_score",
            "tau2_score",
            "tau_banking_score",
            "lcr_score",
            "terminalbench_hard_score",
            "terminal_bench21_score",
            "terminal_bench40_score",
            "automation_bench_score",
            "gdpval_normalized_score",
            "briefcase_score",
            "harvey_lab_score",
            "apex_agents_score",
            "itbench_sre_score",
            "omniscience_accuracy",
            "omniscience_non_hallucination",
            "elo",
            "cost_per_task",
            "json_mode",
            "openai_compatible",
            "intelligence_index_estimated"
    };

    /**
     * 免费通道模型名后缀（如 deepseek-v4.1-flash-free）：指标库里存的是去掉后缀的
     * 上游模型名，精确键取不到时按此后缀回退一次。
     */
    private static final String FREE_MODEL_SUFFIX = "-free";

    /**
     * 首字延迟按秒采信的上限：指标库该列混有历史毫秒数据，超过该值一律丢弃。
     */
    private static final long TRUSTED_FIRST_TOKEN_MAX_SECONDS = 30L;


    /** Add ONNX availability using the existing local registry rules. */
    @Override
    public void contributeRuntimeFields(SysAccountChannel provider, SysAccountChannelModel model,
                                        Map<String, Object> map) {
        // ONNX 模型补 external / available：设置页的模型选择器在 onnx 分支里
        // 按 `m.external === true` 过滤（见 DefaultModelSettings.loadModels），
        // 而本方法此前从不返回这两个键 —— 于是「图片识别/人脸/OCR」等分组的
        // 模型弹框里 ONNX 模型一个都不显示，提示「没有匹配类型的模型」，
        // 用户无从配置，只能靠接口写库绕过去。
        // external=true 表示该模型由「绑定外部目录」登记（模板模型名 + 独立权重目录），
        // 这类模型的权重一定在本地；内置模型则用 ModelRegistry 是否已注册判定可用性，
        // 避免把上百个未下载的候选也列出来。
        if (isOnnxRow(provider)) {
            boolean external = isExternalBoundModel(model.getModel());
            map.put("external", external);
            map.put("available", external || com.chua.deeplearning.support.engine.ModelRegistry
                    .isRegistered(model.getModel()));
        }
    }

    /** Preserve configured, snapshot, local library and public catalog priority. */
    @Override
    public void enrichMetrics(SysAccountChannel provider, SysAccountChannelModel model,
                              Map<String, Object> metrics) {
        Map<String, Object> cached = metricIndex().get(provider.getProviderId() + "::" + model.getModel());
        if (cached != null) {
            for (String key : METRIC_KEYS) {
                Object value = cached.get(key);
                if (value != null) {
                    metrics.putIfAbsent(key, value);
                }
            }
        }
        // 本地指标库兜底：速度 / 首字 / 智能 / 全知 / 价格 / 上下文。快照没给值的键
        // 从 sys_ai_model_metrics 补，已有的不动（模型自身配置和快照都优先）。
        try {
            fillFromMetricsLibrary(provider, model, metrics);
        } catch (Throwable e) {
            log.warn("[ApiProvider] 读取本地指标库失败: {}", e.getMessage());
        }
        // 公共目录兜底：免登录 / 未绑定账号的渠道没有 baseUrl，渠道目录取不到，
        // 历史模型行也从未写过模态，卡片上的「输入/输出」与输出上限就一直是空白。
        // 按模型 id 从 models.dev 快照补齐（只补缺，不覆盖已配置的值）。
        try {
            fillFromPublicCatalog(provider, model, metrics);
        } catch (Throwable e) {
            log.warn("[ApiProvider] 读取公共模型目录失败: {}", e.getMessage());
        }
    }

    /**
     * 将键截断为固定长度（可排序、可索引）
     *
     * @param value  原值
     * @param maxLen 最大长度
     * @return 截断后的值；入参为空时返回空串
     */
    private static String truncate(String value, int maxLen) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    /**
     * 用本地指标库（sys_ai_model_metrics）补齐模型指标里缺失的键。
     *
     * <p><b>为什么需要</b>：卡片的「速度 / 首字 / 智能 / 全知 / 价格 / 上下文」原本只靠
     * 指标快照填充，而快照来自 Artificial Analysis 网页的 Next.js flight 数据。该页面
     * 2026-11 起已抓不到 {@code medianOutputTokensPerSecond} /
     * {@code medianTimeToFirstTokenSeconds} / {@code hle} 三个键（实测抓下来 893KB，
     * 三个键出现 0 次），这批指标就恒为 —。本地指标库由同步任务写库，这些值是有数的
     * （hle 305 条、首字 241 条、速度 159 条），按同一归一化模型名兜底补上。</p>
     *
     * <p><b>写入规则</b>：</p>
     * <ul>
     *   <li>只补缺：模型自身配置、快照已有的键一律不动，不覆盖可信数据；</li>
     *   <li>速度优先本地均值 {@code avg_output_speed_tps}，其次官方中位
     *       {@code output_speed_tps}（前端本来就按这个顺序取值）；</li>
     *   <li>首字延迟列单位混杂（多数是秒，少量历史行是毫秒）：只在 (0, 30] 区间按秒
     *       写入，超过 30 视作毫秒脏值丢弃 —— 宁可不显示，也不显示 94174ms；</li>
     *   <li>免费通道的模型名带 {@code -free} 后缀（如 deepseek-v4.1-flash-free）：指标库里
     *       这种后缀行多数是全空壳，真正有数的是去掉后缀的上游模型行，所以两行都读、
     *       精确行优先，缺的键再由上游行补齐。</li>
     * </ul>
     *
     * @param provider 供应商行
     * @param model    模型行
     * @param metrics  待补充的指标映射（就地写入）
     */
    private void fillFromMetricsLibrary(SysAccountChannel provider, SysAccountChannelModel model, Map<String, Object> metrics) {
        String key = truncate(
                AiModelMetricKeys.normalizeKey(provider.getProviderId() + "/" + model.getModel()), 160);
        if (key.isEmpty()) {
            return;
        }
        Map<String, SysAiModelMetrics> index = metricsLibraryIndex();
        // 价格拆分后价格键以价格库为权威（先放），指标库旧列只补缺、不覆盖
        applyPriceRow(metrics, modelPriceService.findByKey(key));
        applyMetricsRow(metrics, index.get(key));
        if (key.endsWith(FREE_MODEL_SUFFIX)) {
            // 指标库里常常同时存在「-free 行」和「上游模型行」：前者多为全空壳，
            // 后者才有速度/智能/HLE。两行都取，精确行优先，缺的键由上游行补。
            String upstreamKey = key.substring(0, key.length() - FREE_MODEL_SUFFIX.length());
            if (!upstreamKey.isEmpty()) {
                applyPriceRow(metrics, modelPriceService.findByKey(upstreamKey));
                applyMetricsRow(metrics, index.get(upstreamKey));
            }
        }
    }

    /**
     * 把价格库里的一行并入模型指标（只补缺）。
     *
     * <p>价格拆分后 {@code sys_ai_model_price} 是价格字段的权威来源；指标库旧价格列
     * 不再更新，仅作历史数据回退，因此价格键先于指标行走本方法。</p>
     *
     * @param metrics 模型指标映射（就地写入）
     * @param price   价格库行，可为空
     */
    private void applyPriceRow(Map<String, Object> metrics,
                               com.chua.starter.ai.support.manage.store.SysAiModelPrice price) {
        if (price == null) {
            return;
        }
        putIfAbsentMetric(metrics, "price_input_per_musd", price.getPriceInput());
        putIfAbsentMetric(metrics, "price_output_per_musd", price.getPriceOutput());
    }

    /**
     * 用公开目录（models.dev 快照）按模型 id 补齐模态、上下限与能力位。
     *
     * <p><b>为什么走模型 id</b>：免登录渠道（DuckDuckGo / Pollinations / OpenCode）没有
     * {@code baseUrl}，登录型渠道在未绑定账号时也没有，「平台 + 上游地址」的渠道目录
     * 对它们一律落空；而 {@code sys_account_channel_model} 的历史行只存过 {@code tasks}，
     * 于是模型卡片的输入/输出一直是空白。这里按模型 id 查（{@link ProviderModelMetrics}），
     * 与渠道挂在哪家公司无关。</p>
     *
     * <p><b>写入规则</b>：只补缺，模型自身配置优先；目录没收录的模型什么都不写。</p>
     *
     * @param provider 供应商行
     * @param model    模型行
     * @param metrics  待补充的指标映射（就地写入）
     */
    private void fillFromPublicCatalog(SysAccountChannel provider, SysAccountChannelModel model,
                                       Map<String, Object> metrics) {
        Map<String, Object> catalog = ProviderModelMetrics.metricsOf(
                ProviderModelMetrics.of(provider.getProviderId(), model.getModel()));
        for (Map.Entry<String, Object> entry : catalog.entrySet()) {
            putIfAbsentMetric(metrics, entry.getKey(), entry.getValue());
        }
    }

    /**
     * 把指标库里的一行并入模型指标（只补缺）。
     *
     * @param metrics 模型指标映射（就地写入）
     * @param row     指标库行，可为空
     */
    private static void applyMetricsRow(Map<String, Object> metrics, SysAiModelMetrics row) {
        if (row == null) {
            return;
        }
        putIfAbsentMetric(metrics, "avg_output_speed_tps", row.getAvgOutputSpeedTps());
        putIfAbsentMetric(metrics, "output_speed_tps", row.getOutputSpeedTps());
        putIfAbsentMetric(metrics, "intelligence_index", row.getIntelligenceIndex());
        putIfAbsentMetric(metrics, "hle_score", row.getHleScore());
        putIfAbsentMetric(metrics, "omniscience_index", row.getOmniscienceIndex());
        putIfAbsentMetric(metrics, "price_input_per_musd", row.getPriceInputPerMusd());
        putIfAbsentMetric(metrics, "price_output_per_musd", row.getPriceOutputPerMusd());
        putIfAbsentMetric(metrics, "context_window_tokens", row.getContextWindowTokens());
        java.math.BigDecimal ttft = row.getLatencyFirstTokenSeconds();
        if (ttft != null && ttft.signum() > 0
                && ttft.compareTo(java.math.BigDecimal.valueOf(TRUSTED_FIRST_TOKEN_MAX_SECONDS)) <= 0) {
            putIfAbsentMetric(metrics, "latency_first_token_seconds", ttft);
        }
    }

    /**
     * 指标缺失时才写入（已有值不动）。
     *
     * @param metrics 指标映射
     * @param key     指标键
     * @param value   指标值，空则跳过
     */
    private static void putIfAbsentMetric(Map<String, Object> metrics, String key, Object value) {
        if (value != null) {
            metrics.putIfAbsent(key, value);
        }
    }

    /**
     * 构建（带 TTL 缓存）提供者标识::模型 → 缓存快照行的索引。
     *
     * <p>指标由 {@link ModelMetricsPushTask} 定时写入 Redis，本方法优先读取
     * Redis 快照并本地缓存 30 秒，避免每个模型行重复解析快照。</p>
     *
     * @return 指标索引，快照为空时返回空 映射
     */
    private Map<String, Map<String, Object>> metricIndex() {
        long now = System.currentTimeMillis();
        Map<String, Map<String, Object>> current = metricsIndex;
        if (now - metricsIndexLoadedAt <= METRICS_INDEX_TTL_MILLIS) {
            return current;
        }
        if (now < metricsIndexRetryAt) {
            // 上一次构建刚失败：退避期内直接给旧索引，别让每个请求都去打一次快照
            return current;
        }
        // 单飞：并发请求不排队也不重复重建，抢不到的那一个用旧索引立即返回。
        // 不加实例锁（锁会把外部延迟放大成全局串行），也不放任重复构建（冷启动 30 个并发
        // 就是 30 次全表查询，跨隧道等于 60 次往返）。
        if (!metricsIndexRefreshing.compareAndSet(false, true)) {
            return current;
        }
        try {
            Map<String, Map<String, Object>> index = new HashMap<>(64); // 提供者模型索引不可预估
            Map<String, Object> snapshot = metricsSnapshotService.latestSnapshot();
            Object modelsObj = snapshot.get("models");
            if (modelsObj instanceof List<?> list) {
                for (Object item : list) {
                    if (!(item instanceof Map<?, ?> row)) {
                        continue;
                    }
                    Object providerId = row.get("provider_id");
                    Object modelName = row.get("model");
                    if (providerId != null && modelName != null) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> rowMap = (Map<String, Object>) row;
                        index.put(providerId + "::" + modelName, rowMap);
                    }
                }
            }
            metricsIndex = index;
            metricsIndexLoadedAt = System.currentTimeMillis();
            return index;
        } catch (Exception e) {
            // 失败绝不能覆盖已有索引：原来这里无条件 metricsIndex = index，
            // 一次抖动就把整页指标清空，且空表不进 TTL 缓存 → 后续每个请求都重查。
            metricsIndexRetryAt = System.currentTimeMillis() + METRICS_INDEX_RETRY_BACKOFF_MILLIS;
            log.warn("[ApiProvider] 缓存指标索引构建失败，继续使用旧索引: {}", e.getMessage());
            return current;
        } finally {
            metricsIndexRefreshing.set(false);
        }
    }

    /**
     * 构建（带 TTL 缓存）本地指标库索引：归一化模型键 → 指标行。
     *
     * <p>一次 {@code selectList} 取全表（千行级别）在内存里建索引，替代原先
     * 「每个模型 getByKey 一次」的做法。后者在跨网络访问数据库时会把一次列表
     * 请求放大成上百次往返，把接口拖到分钟级；同时本方法不加锁，冷启动并发
     * 最多重复构建一次，不会互相阻塞。</p>
     *
     * @return 模型键 → 指标行，读取失败时返回上一次的索引（可能为空）
     */
    private Map<String, SysAiModelMetrics> metricsLibraryIndex() {
        long now = System.currentTimeMillis();
        Map<String, SysAiModelMetrics> current = metricsLibraryIndex;
        if (now - metricsLibraryLoadedAt <= METRICS_LIBRARY_TTL_MILLIS) {
            return current;
        }
        if (now < metricsLibraryRetryAt) {
            return current;
        }
        if (!metricsLibraryRefreshing.compareAndSet(false, true)) {
            return current;
        }
        try {
            Map<String, SysAiModelMetrics> index = new HashMap<>(1024);
            for (SysAiModelMetrics row : sysAiModelMetricsService.listAll()) {
                index.put(row.getModelKey(), row);
            }
            metricsLibraryIndex = index;
            metricsLibraryLoadedAt = System.currentTimeMillis();
            return index;
        } catch (Exception e) {
            metricsLibraryRetryAt = System.currentTimeMillis() + METRICS_LIBRARY_RETRY_BACKOFF_MILLIS;
            log.warn("[ApiProvider] 本地指标库索引构建失败，继续使用旧索引: {}", e.getMessage());
            return current;
        } finally {
            metricsLibraryRefreshing.set(false);
        }
    }

    /**
     * 判断某个 ONNX 模型名是否由「绑定外部目录」登记而来。
     *
     * <p>外部目录绑定时会把「模板模型名」写进条目（{@code template} 字段），
     * 所以拿模型名去比对 template 即可 —— 目录路径本身不是模型名，不参与比对。</p>
     *
     * <p>为什么需要：设置页模型选择器在 onnx 分支按 {@code external === true} 过滤，
     * 而 {@code /api/providers} 原先不返回该键，导致所有 ONNX 模型都选不到。</p>
     *
     * @param modelName 模型名（如 {@code image-colorize}）
     * @return true 表示由外部目录登记
     */
    private boolean isExternalBoundModel(String modelName) {
        if (modelName == null || modelName.isBlank()) {
            return false;
        }
        try {
            for (Map<String, String> en : onnxExternalDirectoryService.readEntries()) {
                String tpl = en.get("template");
                if (tpl != null && !tpl.isBlank() && tpl.trim().equals(modelName.trim())) {
                    return true;
                }
            }
        } catch (Exception e) {
            // 外部目录读取失败不能让整个 providers 列表挂掉，按「内置模型」处理
            log.debug("[ONNX] 读取外部目录失败，按内置处理: {}", e.getMessage());
        }
        return false;
    }

    /**
     * 判断供应商标识是否为 ONNX 本地推理供应商。
     *
     * @param providerId 供应商标识
     * @return true=ONNX 供应商
     */
    public static boolean isOnnxProvider(String providerId) {
        return AccountChannelPlatforms.isOnnxProvider(providerId);
    }

    /**
     * 判断平台标识是否属于 ONNX 本地推理。
     *
     * <p>前端选「ONNX 本地推理」模板后落的 platform 就是 onnx；这里用包含判断，
     * 与 {@link #isOnnxRow} / 模型拉取的平台分支同口径。</p>
     *
     * @param platform 平台标识
     * @return true=ONNX 平台
     */
    public static boolean isOnnxPlatform(String platform) {
        return AccountChannelPlatforms.isOnnxPlatform(platform);
    }

    /**
     * 判断供应商行是否为 ONNX 供应商（按标识或平台判定）。
     *
     * @param provider 供应商行
     * @return true=ONNX 供应商
     */
    public static boolean isOnnxRow(SysAccountChannel provider) {
        return AccountChannelPlatforms.isOnnxRow(provider);
    }
}
