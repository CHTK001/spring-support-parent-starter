package com.chua.starter.scatter.support.filter;

import java.util.List;

/**
 * self-balance 路由与路径排除选项（不可变）。
 *
 * <p>元数据路由：请求携带 {@code routeHeader} 时，只在 {@code metadata[metadataKey]}
 * 等于请求头值的业务实例中选择（用于按版本/机房做金丝雀分流或粘性路由）。</p>
 *
 * @param metadataKey    元数据键（空白 = 不启用元数据路由）
 * @param routeHeader    路由请求头名（缺省 {@code X-Scatter-Route}）
 * @param fallbackNormal 未命中时是否回退普通负载均衡（{@code false} = 本地处理并记 route-miss）
 * @param excludePrefixes 永远不转发的路径前缀（命中即本地处理，记 path-excluded）
 * @author CH
 * @since 4.0.0.51
 */
public record ScatterRoutingOptions(String metadataKey, String routeHeader,
                                    boolean fallbackNormal, List<String> excludePrefixes) {

    /**
     * 缺省路由请求头名。
     */
    public static final String DEFAULT_ROUTE_HEADER = "X-Scatter-Route";

    /**
     * 紧凑构造器：空白键归一为 {@code null}，请求头与路径前缀做防御性拷贝。
     */
    public ScatterRoutingOptions {
        metadataKey = metadataKey == null || metadataKey.isBlank() ? null : metadataKey.trim();
        routeHeader = routeHeader == null || routeHeader.isBlank() ? DEFAULT_ROUTE_HEADER : routeHeader.trim();
        excludePrefixes = excludePrefixes == null ? List.of() : List.copyOf(excludePrefixes);
    }

    /**
     * 关闭路由与路径排除。
     *
     * @return 关闭态选项
     */
    public static ScatterRoutingOptions disabled() {
        return new ScatterRoutingOptions(null, DEFAULT_ROUTE_HEADER, true, List.of());
    }
}
