package com.chua.starter.datalake.service;

import java.util.List;
import java.util.Map;

/**
 * 数据湖服务定义。
 *
 * <p>一个服务 = 一套可独立启停的采集单元：绑定一条管线（编排 + Sink 在管线 DSL 里），
 * 按配置启动自己的一组被动采集器实例（同一协议可以各起一个，互不干扰）。</p>
 *
 * @param id          服务标识
 * @param name        展示名
 * @param pipelineId  绑定的管线
 * @param collectors  采集器配置列表
 * @param enabled     期望状态（是否随启动自启）
 * @param gmtCreate   创建时间（毫秒）
 * @param gmtModified 修改时间（毫秒）
 * @author CH
 * @since 4.0.0.51
 */
public record DlServiceDefinition(
        String id,
        String name,
        String pipelineId,
        List<CollectorSpec> collectors,
        boolean enabled,
        long gmtCreate,
        long gmtModified) {

    /**
     * 归一化：集合空值收敛为空列表，避免下游 NPE。
     */
    public DlServiceDefinition {
        collectors = collectors == null ? List.of() : List.copyOf(collectors);
    }

    /**
     * 单个采集器实例配置。
     *
     * @param kind    passive（默认）或 active
     * @param type    实现类型：内置协议名（如 HTTP）或 SPI 实现名（如 script / glue）
     * @param config  实现参数（如队列容量、脚本、间隔），由实现自行解释
     * @param sources 要绑定到本服务管线的源标识列表
     * @author CH
     * @since 4.0.0.51
     */
    public record CollectorSpec(String kind, String type, Map<String, Object> config, List<String> sources) {

        /**
         * 归一化空集合与缺省 kind。
         */
        public CollectorSpec {
            kind = kind == null || kind.isBlank() ? "passive" : kind.trim().toLowerCase();
            config = config == null ? Map.of() : Map.copyOf(config);
            sources = sources == null ? List.of() : List.copyOf(sources);
        }
    }
}
