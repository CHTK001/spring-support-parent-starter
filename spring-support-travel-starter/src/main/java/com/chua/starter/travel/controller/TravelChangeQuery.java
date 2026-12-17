package com.chua.starter.travel.controller;

import com.chua.travel.model.TimeRawQuery;
import com.chua.travel.model.TimeRawWindow;

/**
 * 变更回溯查询参数（GET {@code /v2/travel/changes} 的绑定对象）。
 *
 * <p>时间参数一律毫秒时间戳：{@code ingestFrom/ingestTo} 为落库时间窗，
 * {@code eventFrom/eventTo} 为源端时间窗，{@code saveFrom/saveTo} 为业务写入时间窗；
 * 空值表示不限。</p>
 *
 * @param kind      记录类型
 * @param sourceId  来源标识
 * @param database  库名
 * @param table     表名
 * @param op        操作类型
 * @param pkHash    主键指纹
 * @param traceId   链路标识
 * @param field     出现过变更的列名
 * @param keyword   载荷关键字
 * @param seqFrom   位点起点（含）
 * @param seqTo     位点终点（不含）
 * @param ingestFrom 落库起点（含）
 * @param ingestTo  落库终点（不含）
 * @param eventFrom 源端起点（含）
 * @param eventTo   源端终点（不含）
 * @param saveFrom  业务写入起点（含）
 * @param saveTo    业务写入终点（不含）
 * @param pageNum   页码
 * @param pageSize  每页条数
 * @author CH
 * @since 4.0.0.53
 */
public record TravelChangeQuery(String kind, String sourceId, String database, String table, String op,
                                String pkHash, String traceId, String field, String keyword,
                                Long seqFrom, Long seqTo, Long ingestFrom, Long ingestTo,
                                Long eventFrom, Long eventTo, Long saveFrom, Long saveTo,
                                Integer pageNum, Integer pageSize) {

    /**
     * 紧凑构造器：分页默认值在此收敛（不依赖注解默认值）。
     */
    public TravelChangeQuery {
        pageNum = pageNum == null || pageNum <= 0 ? 1 : pageNum;
        pageSize = pageSize == null || pageSize <= 0 ? 20 : pageSize;
    }

    /**
     * 转门户查询条件。
     *
     * @return 查询条件
     */
    public TimeRawQuery toQuery() {
        return new TimeRawQuery(kind, sourceId, database, table, op, pkHash, traceId, field, keyword,
                seqFrom, seqTo,
                new TimeRawWindow(eventFrom, eventTo),
                new TimeRawWindow(ingestFrom, ingestTo),
                new TimeRawWindow(saveFrom, saveTo),
                pageNum, pageSize);
    }
}
