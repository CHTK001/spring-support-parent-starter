package com.chua.starter.collect.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 任务质量报告。
 *
 * @author CH
 * @since 4.0.0.42
 */
@Data
@Schema(description = "任务质量报告")
public class CollectQualityVO {

    @Schema(description = "任务ID")
    private Long taskId;

    @Schema(description = "任务编号")
    private String taskNo;

    @Schema(description = "节点组总数，按来源流程、节点ID与类型区分")
    private int totalNodes;

    @Schema(description = "无失败且至少成功一次的节点组数")
    private int successNodes;

    @Schema(description = "至少失败一次的节点组数，优先于成功")
    private int failedNodes;

    @Schema(description = "没有成功或失败但有跳过日志的节点组数")
    private int skippedNodes;

    @Schema(description = "HTTP 请求总数")
    private int requestCount;

    @Schema(description = "HTTP 成功次数")
    private int requestSuccess;

    @Schema(description = "HTTP 失败次数（网络层）")
    private int requestFailed;

    @Schema(description = "任务记录计量，沿用任务行值；未记录时为空，不代表当前保留行数或新增行数")
    private Long recordCount;

    @Schema(description = "新增记录数；现有执行没有持久化该计量，返回空表示未统计")
    private Long newRecords;

    @Schema(description = "重复跳过记录数；现有执行没有持久化该计量，返回空表示未统计")
    private Long duplicateRecords;

    @Schema(description = "写入成功率；缺少同一写入通道的尝试数与成功数时为空，不能按HTTP请求数推算")
    private BigDecimal insertRate;

    @Schema(description = "节点组成功率：成功组/(成功组+失败组)，失败优先、跳过不计；空或全跳过为空")
    private BigDecimal nodeSuccessRate;

    @Schema(description = "总耗时 ms")
    private Long totalCostMs;

    @Schema(description = "最慢节点名称")
    private String slowestNode;

    @Schema(description = "最慢节点耗时 ms")
    private Long slowestNodeCostMs;

    @Schema(description = "质量评分0-100；缺少写入计量时为空，表示未评估")
    private Integer qualityScore;

    @Schema(description = "质量等级；缺少评分依据时为空，表示未评估")
    private String qualityLevel;

    @Schema(description = "错误摘要")
    private String errorSummary;

    @Schema(description = "质量详情列表")
    private java.util.List<QualityNode> nodes;

    @Data
    @Schema(description = "节点质量")
    public static class QualityNode {
        @Schema(description = "来源流程ID，与节点ID及类型共同组成节点身份")
        private Integer flowId;

        @Schema(description = "节点ID")
        private String nodeId;

        @Schema(description = "节点名称")
        private String nodeName;

        @Schema(description = "节点形状")
        private String nodeShape;

        @Schema(description = "执行次数")
        private int execCount;

        @Schema(description = "成功次数")
        private int successCount;

        @Schema(description = "失败次数")
        private int failedCount;

        @Schema(description = "跳过次数")
        private int skippedCount;

        @Schema(description = "平均耗时 ms")
        private Long avgCostMs;

        @Schema(description = "总耗时 ms")
        private Long totalCostMs;

        @Schema(description = "历史节点产出记录数；现有日志没有该计量，返回空表示未统计")
        private Long recordCount;

        @Schema(description = "执行成功率：成功次数/(成功次数+失败次数)，跳过不计；空或全跳过为空")
        private BigDecimal successRate;
    }
}
