package com.chua.starter.trace.controller;

import com.chua.common.support.trace.query.TraceEdge;
import com.chua.common.support.trace.query.TraceQueries;
import com.chua.common.support.trace.query.TraceQueryFilter;
import com.chua.common.support.trace.query.TraceSpan;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 链路追踪查询端点的唯一入口（归 spring-support-trace-starter）。
 *
 * <p>只读：按 traceId 看链路、检索、服务链路图谱、最近记录。数据源是 utils 侧的
 * {@link TraceQueries}（SPI 默认 {@code memory}，可换 Engine/文件实现），本类不做业务判定。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@RestController
@RequestMapping("/v2/trace")
public class TraceQueryController {

    /**
     * 按 traceId 看链路（节点按开始时刻升序，父在子前）。
     *
     * @param traceId 链路标识
     * @return 节点列表
     */
    @GetMapping("/spans")
    public List<TraceSpan> spans(@RequestParam("traceId") String traceId) {
        return TraceQueries.spans(traceId);
    }

    /**
     * 检索链路节点。
     *
     * @param traceId   链路标识（可空）
     * @param service   来源服务（可空）
     * @param nameLike  名称包含（可空）
     * @param errorOnly 仅异常（可空）
     * @param minCost   最小耗时毫秒（可空）
     * @param limit     上限
     * @return 命中记录
     */
    @GetMapping("/search")
    public List<TraceSpan> search(@RequestParam(required = false) String traceId,
                                  @RequestParam(required = false) String service,
                                  @RequestParam(required = false) String nameLike,
                                  @RequestParam(required = false) Boolean errorOnly,
                                  @RequestParam(required = false) Long minCost,
                                  @RequestParam(required = false, defaultValue = "200") Integer limit) {
        return TraceQueries.search(new TraceQueryFilter(traceId, service, nameLike, errorOnly, minCost, null, null, limit));
    }

    /**
     * 服务链路图谱（本地视角：来源 → 目标）。
     *
     * @param limit 参与聚合的最大记录数
     * @return 关系边列表
     */
    @GetMapping("/topology")
    public List<TraceEdge> topology(@RequestParam(required = false, defaultValue = "1000") Integer limit) {
        return TraceQueries.topology(limit);
    }

    /**
     * 最近记录。
     *
     * @param limit 上限
     * @return 记录列表（时间降序）
     */
    @GetMapping("/recent")
    public List<TraceSpan> recent(@RequestParam(required = false, defaultValue = "50") Integer limit) {
        return TraceQueries.recent(limit);
    }

    /**
     * 最近出现过的 traceId。
     *
     * @param limit 上限
     * @return 链路标识列表
     */
    @GetMapping("/recent/trace-ids")
    public List<String> traceIds(@RequestParam(required = false, defaultValue = "50") Integer limit) {
        return TraceQueries.traceIds(limit);
    }
}
