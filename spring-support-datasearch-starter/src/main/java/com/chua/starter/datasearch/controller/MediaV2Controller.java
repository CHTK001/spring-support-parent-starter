package com.chua.starter.datasearch.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.datasearch.pojo.media.MediaSearchVO;
import com.chua.starter.datasearch.service.MediaSearchService;
import com.chua.starter.common.support.api.annotation.TokenForIgnore;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 无 Key 影音检索接口（音乐 / 电影 / 剧集）。
 *
 * <p>统一走 {@code /v2/media/search}，匿名可访问；上游无数据时返回空列表与真实原因，
 * 不返回演示数据。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@Tag(name = "影音检索接口")
@RestController
@RequestMapping("/v2/media")
@RequiredArgsConstructor
public class MediaV2Controller {

    private final MediaSearchService mediaSearchService;

    /**
     * 检索影音条目。
     *
     * @param category 分类：music / movie / tv
     * @param keyword  检索词
     * @param limit    条数上限（1..50，默认 20）
     * @param country  店面（iTunes 生效，缺省 CN）
     * @return 统一检索结果
     */
    @Operation(summary = "影音检索（音乐/电影/剧集）")
    @Parameter(name = "category", description = "music / movie / tv")
    @Parameter(name = "keyword", description = "检索词")
    @Parameter(name = "limit", description = "条数上限，1..50，默认 20")
    @Parameter(name = "country", description = "iTunes 店面，如 CN / US / TW / HK / JP，默认 CN")
    @TokenForIgnore
    @GetMapping("/search")
    public ReturnResult<MediaSearchVO> search(
            @RequestParam("category") String category,
            @RequestParam("keyword") String keyword,
            @RequestParam(value = "limit", required = false, defaultValue = "20") int limit,
            @RequestParam(value = "country", required = false) String country) {
        return ReturnResult.ok(mediaSearchService.search(category, keyword, limit, country));
    }
}
