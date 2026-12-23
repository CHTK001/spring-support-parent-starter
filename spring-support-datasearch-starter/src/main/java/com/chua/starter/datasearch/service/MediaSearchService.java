package com.chua.starter.datasearch.service;

import com.chua.starter.datasearch.pojo.media.MediaSearchVO;

/**
 * 无 Key 影音检索服务（音乐 / 电影 / 剧集）。
 *
 * <p>只接免费公开、无需鉴权的上游；任何上游失败或不可用都如实返回空列表与原因，
 * 不返回伪造数据。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
public interface MediaSearchService {

    /**
     * 检索影音条目。
     *
     * @param category 分类：music / movie / tv
     * @param keyword  检索词
     * @param limit    条数上限（1..50）
     * @param country  店面（仅音乐/电影的 iTunes 生效，可空，默认 CN）
     * @return 统一检索结果
     */
    MediaSearchVO search(String category, String keyword, int limit, String country);
}
