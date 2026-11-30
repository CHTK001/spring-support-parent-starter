package com.chua.starter.ai.support.service.protocol;

import com.chua.common.support.network.ProtocolType;
import com.chua.common.support.network.server.filter.UrlMappingServerFilter;
import com.chua.starter.ai.support.entity.SysAiServiceInstance;

/**
 * 服务实例协议过滤器基类。
 *
 * <p>继承 {@link UrlMappingServerFilter} 获得 Ant 风格路由能力：未命中本过滤器注册的路径时
 * 自动放行到下一个过滤器，命中后直接交给服务实例网关处理。</p>
 *
 * <p>实例级开关由子类叠加协议开关：{@link #isEnabled()} 为 false 时整条过滤器链路跳过，
 * 不会对未开启的协议路径产生响应。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public abstract class AbstractServiceInstanceFilter extends UrlMappingServerFilter {

    /**
     * 协议网关，不能为 null
     */
    protected final ServiceInstanceGateway gateway;

    /**
     * 服务实例配置，不能为 null
     */
    protected final SysAiServiceInstance instance;

    /**
     * 过滤器唯一标识（类名 + 实例标识）
     */
    private final String filterId;

    /**
     * 创建协议过滤器。
     *
     * @param gateway  协议网关，不能为 null
     * @param instance 服务实例配置，不能为 null
     */
    protected AbstractServiceInstanceFilter(ServiceInstanceGateway gateway, SysAiServiceInstance instance) {
        this.gateway = gateway;
        this.instance = instance;
        this.filterId = getClass().getName() + "#" + instance.getInstanceId();
    }

    /**
     * 实例启用且协议开关打开时生效。
     *
     * @return true 表示本过滤器参与请求处理
     */
    @Override
    public boolean isEnabled() {
        return instance != null && enabled(instance.getEnabled());
    }

    /**
     * 过滤器唯一标识：基类固定返回 {@code UrlMappingServerFilter}，多实例会互相覆盖，
     * 因此按「类名 + 实例标识」生成。
     *
     * @return 过滤器唯一标识
     */
    @Override
    public String getFilterId() {
        return filterId;
    }

    /**
     * 服务实例只跑 HTTP 协议，显式收窄协议范围，避免被 WS/TCP 链路重复装配。
     *
     * @return 支持的协议类型
     */
    @Override
    public ProtocolType[] supportProtocols() {
        return new ProtocolType[]{ProtocolType.HTTP};
    }

    /**
     * 判断数据库开关值是否开启。
     *
     * @param value 开关值，可为 null
     * @return true 表示值为 1
     */
    protected boolean enabled(Integer value) {
        return Integer.valueOf(1).equals(value);
    }
}
