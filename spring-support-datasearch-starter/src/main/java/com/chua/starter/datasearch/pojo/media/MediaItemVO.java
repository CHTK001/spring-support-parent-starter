package com.chua.starter.datasearch.pojo.media;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 无 Key 影音检索结果条目。
 *
 * <p>各上游字段映射到统一口径；上游缺失的字段保持 null，界面显示「—」，不填假值。</p>
 *
 * @param id           上游条目标识
 * @param title        标题（歌曲名 / 片名 / 剧名）
 * @param artist       艺人 / 导演 / 主创
 * @param album        专辑 / 制作方 / 电视台
 * @param genre        类型 / 流派
 * @param releaseDate  发行 / 首播日期（原始字符串）
 * @param durationMillis 时长（毫秒，歌曲适用）
 * @param score        评分（剧集适用）
 * @param coverUrl     封面 / 海报地址
 * @param previewUrl   可试听 / 预告片段地址
 * @param detailUrl    上游详情页地址
 * @param price        价格（上游给出时）
 * @param currency     价格币种（上游给出时）
 * @param description  简介（上游给出时）
 * @author CH
 * @since 4.0.0.53
 */
@Schema(description = "影音检索结果条目")
public record MediaItemVO(
        @Schema(description = "上游条目标识") String id,
        @Schema(description = "标题") String title,
        @Schema(description = "艺人/导演") String artist,
        @Schema(description = "专辑/制作方") String album,
        @Schema(description = "类型/流派") String genre,
        @Schema(description = "发行/首播日期") String releaseDate,
        @Schema(description = "时长（毫秒）") Long durationMillis,
        @Schema(description = "评分") Double score,
        @Schema(description = "封面/海报地址") String coverUrl,
        @Schema(description = "试听/预告地址") String previewUrl,
        @Schema(description = "上游详情页地址") String detailUrl,
        @Schema(description = "价格") Double price,
        @Schema(description = "价格币种") String currency,
        @Schema(description = "简介") String description) {
}
