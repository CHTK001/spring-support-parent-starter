package com.chua.starter.datasearch.provider.spi.impl;

import com.chua.common.support.ai.chat.ModelDefinition;
import com.chua.common.support.datasearch.pricing.spi.ModelMetricsProvider;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.starter.datasearch.provider.model.ProviderModelInfo;
import com.chua.starter.datasearch.provider.spi.ProviderModelMetricsProvider;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Artificial Analysis 指标实现：把官方公开榜单采集到的智能指数 / 各项基准得分 /
 * 速度 / 延迟 / 单任务成本，按<b>模型 id</b> 提供给指标库。
 *
 * <p>为什么需要它：{@code ArtificialAnalysisModelMetricsProvider}（utils 层）已经能把
 * 官方榜单解析成 {@link ModelDefinition}，但那份数据此前只喂给价格同步（
 * {@code SysAiPricingService}），富指标（intelligence / gpqa / aime25 / mmmu-pro /
 * tau2 / lcr / elo …）从没进过指标表 {@code sys_ai_model_metrics}，导致模型管理雷达图
 * 的「推理 / 工具调用 / 多模态」维度数据全空。本实现把同一份 {@link ModelDefinition}
 * 转成 {@link ProviderModelInfo} 交给 {@link com.chua.starter.datasearch.provider.support.ProviderModelMetrics}
 * 合并落库，雷达图与模型统计页因此拿到真实分数。</p>
 *
 * <p>数据来源在 utils 层，按 SPI 名 {@code artificialanalysis} 取用，<b>不在这里重复抓取逻辑</b>
 * （同一能力两份实现 = R4 的 S0）。首次查询时触发一次线上同步，之后走内存缓存；
 * 线上不可达时回落 utils 层内置快照，再不行返回空（不伪造分数）。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
@Slf4j
public class ArtificialAnalysisMetricProvider implements ProviderModelMetricsProvider {

    /**
     * 数据源标识
     */
    private static final String SOURCE = "artificialanalysis";

    /**
     * 折叠后的模型键 → 官方指标定义
     */
    private volatile Map<String, ModelDefinition> index;

    @Override
    public String name() {
        return SOURCE;
    }

    @Override
    public boolean supportsModel(String model) {
        return index().containsKey(fold(model));
    }

    @Override
    public ProviderModelInfo query(String platform, String model) {
        if (model == null || model.isBlank()) {
            return null;
        }
        ModelDefinition src = index().get(fold(model));
        return src == null ? null : convert(src);
    }

    @Override
    public int modelCount() {
        return index().size();
    }

    @Override
    public List<ProviderModelInfo> listAll() {
        List<ProviderModelInfo> out = new ArrayList<>(index().size());
        for (ModelDefinition md : index().values()) {
            ProviderModelInfo info = convert(md);
            if (info != null) {
                out.add(info);
            }
        }
        return out;
    }

    /**
     * 懒加载官方指标（首次触发线上同步，之后复用内存缓存）。
     *
     * @return 折叠模型键 → 指标定义
     */
    private Map<String, ModelDefinition> index() {
        Map<String, ModelDefinition> current = index;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (index != null) {
                return index;
            }
            Map<String, ModelDefinition> built = new LinkedHashMap<>(512);
            try {
                ModelMetricsProvider provider = ServiceProvider.of(ModelMetricsProvider.class)
                        .getExtension(SOURCE);
                if (provider != null) {
                    List<ModelDefinition> metrics = loadMetrics(provider);
                    if (metrics != null) {
                        for (ModelDefinition md : metrics) {
                            if (md == null || md.getId() == null || md.getId().isBlank()) {
                                continue;
                            }
                            String key = fold(md.getId());
                            if (!key.isEmpty()) {
                                built.putIfAbsent(key, md);
                            }
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("[provider-metrics] Artificial Analysis 指标加载失败: {}", e.getMessage());
            }
            index = built;
            return built;
        }
    }

    /**
     * 取官方指标：优先线上同步结果，失败回落 utils 层内置缓存。
     *
     * @param provider utils 层 AA 指标提供者
     * @return 指标列表；不可用时为空列表
     */
    private static List<ModelDefinition> loadMetrics(ModelMetricsProvider provider) {
        try {
            provider.syncFromOnline();
        } catch (Exception e) {
            log.debug("[provider-metrics] Artificial Analysis 线上同步失败，回落本地缓存: {}", e.getMessage());
        }
        try {
            return provider.getMetrics();
        } catch (Exception e) {
            log.debug("[provider-metrics] Artificial Analysis 本地缓存读取失败: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 官方指标定义 → 指标库模型信息（只搬运非空值，缺项留 null）。
     *
     * @param md 官方指标定义
     * @return 模型信息；无 id 返回 null
     */
    private static ProviderModelInfo convert(ModelDefinition md) {
        if (md == null || md.getId() == null || md.getId().isBlank()) {
            return null;
        }
        ProviderModelInfo info = new ProviderModelInfo();
        info.setId(md.getId());
        info.setName(md.getName() != null ? md.getName() : md.getId());
        info.setDescription(md.getDescription());
        info.setPriceInputPerMusd(decimal(md.getInputUnitPrice()));
        info.setPriceOutputPerMusd(decimal(md.getOutputUnitPrice()));
        info.setPriceCacheHitPerMusd(decimal(md.getCacheHitPrice()));
        info.setPriceCacheWritePerMusd(decimal(md.getCacheWritePrice()));
        info.setContextWindow(md.getContextWindowTokens());
        info.setMaxOutputTokens(md.getMaxOutputTokens());
        info.setInputModalities(md.getInputModalities());
        info.setOutputModalities(md.getOutputModalities());
        info.setAttachment(md.getAttachment());
        info.setReasoning(md.getReasoning());
        info.setToolCall(md.getFunctionCalling());
        info.setOpenWeights(null);
        info.setIntelligenceIndex(decimal(md.getIntelligenceIndex()));
        info.setIntelligenceIndexEstimated(md.getIntelligenceIndexEstimated());
        info.setHleScore(decimal(md.getHleScore()));
        info.setOmniscienceIndex(decimal(md.getOmniscienceIndex()));
        info.setOmniscienceAccuracy(decimal(md.getOmniscienceAccuracy()));
        info.setOmniscienceNonHallucination(decimal(md.getOmniscienceNonHallucination()));
        info.setGpqaScore(decimal(md.getGpqaScore()));
        info.setAime25Score(decimal(md.getAime25Score()));
        info.setLivecodebenchScore(decimal(md.getLivecodebenchScore()));
        info.setScicodeScore(decimal(md.getScicodeScore()));
        info.setIfbenchScore(decimal(md.getIfbenchScore()));
        info.setCritptScore(decimal(md.getCritptScore()));
        info.setMmmuProScore(decimal(md.getMmmuProScore()));
        info.setTau2Score(decimal(md.getTau2Score()));
        info.setTauBankingScore(decimal(md.getTauBankingScore()));
        info.setLcrScore(decimal(md.getLcrScore()));
        info.setTerminalbenchHardScore(decimal(md.getTerminalbenchHardScore()));
        info.setTerminalBench21Score(decimal(md.getTerminalBench21Score()));
        info.setTerminalBench40Score(decimal(md.getTerminalBench40Score()));
        info.setAutomationBenchScore(decimal(md.getAutomationBenchScore()));
        info.setGdpvalNormalizedScore(decimal(md.getGdpvalNormalizedScore()));
        info.setBriefcaseScore(decimal(md.getBriefcaseScore()));
        info.setHarveyLabScore(decimal(md.getHarveyLabScore()));
        info.setApexAgentsScore(decimal(md.getApexAgentsScore()));
        info.setItbenchSreScore(decimal(md.getItbenchSreScore()));
        info.setElo(decimal(md.getElo()));
        info.setCostPerTask(decimal(md.getCostPerTask()));
        info.setOutputSpeedTps(decimal(md.getOutputSpeedTokensPerSecond()));
        info.setLatencyFirstTokenSeconds(decimal(md.getLatencyFirstTokenSeconds()));
        info.setEndToEndResponseTimeSeconds(decimal(md.getEndToEndResponseTimeSeconds()));
        info.setJsonMode(md.getJsonMode());
        info.setOpenaiCompatible(md.getOpenaiCompatible());
        info.setIconUrl(md.getIconUrl());
        return info;
    }

    /**
     * BigDecimal → Double（保留 null）。
     *
     * @param value 原值
     * @return Double 或 null
     */
    private static Double decimal(BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }

    /**
     * 折叠模型键：小写、只保留字母数字，兼容 {@code vendor/Model} 与短 slug 的差异。
     *
     * @param value 模型 id
     * @return 折叠值；空值返回空串
     */
    private static String fold(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) {
                builder.append(ch);
            } else if (ch >= 'A' && ch <= 'Z') {
                builder.append((char) (ch + ('a' - 'A')));
            }
        }
        return builder.toString();
    }
}
