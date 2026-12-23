package com.chua.starter.datasearch.pojo.media;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 无 Key 影音检索统一出参（音乐 / 电影 / 剧集共用同一列表契约）。
 *
 * @param source     数据源名称（如 iTunes / TVmaze）
 * @param category   分类：music / movie / tv
 * @param keyword    检索词
 * @param total      上游给出的总数；上游未给出时为当前条数
 * @param items      检索结果（为空表示上游无匹配或该域暂不可用，不伪造数据）
 * @param unavailableReason 该数据源当前不可用原因；可用时为 null
 * @author CH
 * @since 4.0.0.53
 */
@Schema(description = "影音检索结果")
public record MediaSearchVO(
        @Schema(description = "数据源名称") String source,
        @Schema(description = "分类：music/movie/tv") String category,
        @Schema(description = "检索词") String keyword,
        @Schema(description = "上游给出的总数") Long total,
        @Schema(description = "检索结果") List<MediaItemVO> items,
        @Schema(description = "数据源不可用原因；可用时为 null") String unavailableReason) {
}
