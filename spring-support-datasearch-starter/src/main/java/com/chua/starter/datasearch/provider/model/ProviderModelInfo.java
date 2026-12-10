package com.chua.starter.datasearch.provider.model;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 模型信息（来自公开目录或上游 /models）。
 *
 * <p>字段口径：价格都是 <b>USD / 百万 token</b>；{@link #streaming} 与
 * {@link #asyncSupported} 目前没有公开目录提供，由
 * {@link com.chua.starter.datasearch.provider.support.ProviderProtocolCapabilities}
 * 按「流式走协议、异步只认实测」的口径补位，{@code null} 表示「未收录」——
 * 调用方需要自己判断「未知」和「不支持」，不能把 null 当 false 用。</p>
 *
 * @author CH
 * @since 4.0.0.55
 */
@Data
public class ProviderModelInfo implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 模型标识（上游 id / slug）
     */
    private String id;

    /**
     * 展示名
     */
    private String name;

    /**
     * 模型说明（可空）
     */
    private String description;

    /**
     * 输入价（USD / 百万 token）
     */
    private Double priceInputPerMusd;

    /**
     * 输出价（USD / 百万 token）
     */
    private Double priceOutputPerMusd;

    /**
     * 缓存命中价（USD / 百万 token）
     */
    private Double priceCacheHitPerMusd;

    /**
     * 缓存写入价（USD / 百万 token）
     */
    private Double priceCacheWritePerMusd;

    /**
     * 上下文窗口（token）
     */
    private Long contextWindow;

    /**
     * 最大输出 token
     */
    private Long maxOutputTokens;

    /**
     * 输入模态（text / image / audio / video / pdf）
     */
    private List<String> inputModalities;

    /**
     * 输出模态
     */
    private List<String> outputModalities;

    /**
     * 是否支持附件
     */
    private Boolean attachment;

    /**
     * 是否支持深度思考
     */
    private Boolean reasoning;

    /**
     * 是否支持工具调用
     */
    private Boolean toolCall;

    /**
     * 是否支持结构化输出
     */
    private Boolean structuredOutput;

    /**
     * 是否支持温度调节
     */
    private Boolean temperature;

    /**
     * 是否开源权重
     */
    private Boolean openWeights;

    /**
     * 是否支持流式（目录未提供时为 null）
     */
    private Boolean streaming;

    /**
     * 流式结论的来源（protocol / doc / probe；未收录为 null）
     */
    private String streamingSource;

    /**
     * 是否支持异步调用（目录未提供时为 null）
     */
    private Boolean asyncSupported;

    /**
     * 异步结论的来源（protocol / doc / probe；未收录为 null）
     */
    private String asyncSource;

    /**
     * 知识截止日期
     */
    private String knowledge;

    /**
     * 发布日期
     */
    private String releaseDate;

    /**
     * 最后更新日期
     */
    private String lastUpdated;

    // ======================== Artificial Analysis 指标体系 ========================
    // 说明：这些字段只由 Artificial Analysis 指标源（官方公开榜单）提供，供模型管理
    // 雷达图与模型统计页使用；目录（models.dev）没有的项保持 null（未知），不当 0 用。

    /**
     * 智能指数（Artificial Analysis Intelligence Index，0-100）
     */
    private Double intelligenceIndex;

    /**
     * 智能指数是否为估算值
     */
    private Boolean intelligenceIndexEstimated;

    /**
     * HLE（Humanity's Last Exam）得分
     */
    private Double hleScore;

    /**
     * 全知指数（知识准确-幻觉，可为负）
     */
    private Double omniscienceIndex;

    /**
     * 全知指数-准确率
     */
    private Double omniscienceAccuracy;

    /**
     * 全知指数-非幻觉率
     */
    private Double omniscienceNonHallucination;

    /**
     * GPQA 得分
     */
    private Double gpqaScore;

    /**
     * AIME 2025 数学基准得分
     */
    private Double aime25Score;

    /**
     * LiveCodeBench 编程基准得分
     */
    private Double livecodebenchScore;

    /**
     * SciCode 科学编程基准得分
     */
    private Double scicodeScore;

    /**
     * IFBench 指令遵循基准得分
     */
    private Double ifbenchScore;

    /**
     * CritPt 物理基准得分
     */
    private Double critptScore;

    /**
     * MMMU-Pro 多模态基准得分
     */
    private Double mmmuProScore;

    /**
     * Tau2-Bench 工具调用基准得分
     */
    private Double tau2Score;

    /**
     * Tau-Banking 银行场景基准得分
     */
    private Double tauBankingScore;

    /**
     * LCR 长上下文推理得分
     */
    private Double lcrScore;

    /**
     * Terminal-Bench Hard 得分
     */
    private Double terminalbenchHardScore;

    /**
     * Terminal-Bench 2.1 得分
     */
    private Double terminalBench21Score;

    /**
     * Terminal-Bench 4.0 得分
     */
    private Double terminalBench40Score;

    /**
     * AutomationBench 自动化基准得分
     */
    private Double automationBenchScore;

    /**
     * GDPval 归一化得分
     */
    private Double gdpvalNormalizedScore;

    /**
     * Briefcase 专业任务基准得分
     */
    private Double briefcaseScore;

    /**
     * Harvey Lab 法律任务基准得分
     */
    private Double harveyLabScore;

    /**
     * Apex Agents 基准得分
     */
    private Double apexAgentsScore;

    /**
     * ITBench SRE 运维基准得分
     */
    private Double itbenchSreScore;

    /**
     * Artificial Analysis Elo 评分
     */
    private Double elo;

    /**
     * 单任务平均成本（USD）
     */
    private Double costPerTask;

    /**
     * 输出速度（token/秒）
     */
    private Double outputSpeedTps;

    /**
     * 首 token 延迟（秒）
     */
    private Double latencyFirstTokenSeconds;

    /**
     * 端到端响应时间（秒）
     */
    private Double endToEndResponseTimeSeconds;

    /**
     * 是否支持 JSON 输出模式
     */
    private Boolean jsonMode;

    /**
     * 是否兼容 OpenAI 协议
     */
    private Boolean openaiCompatible;

    /**
     * 图标地址
     */
    private String iconUrl;
}
