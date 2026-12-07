package com.chua.starter.datapool.support.spi.cdc;

import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.spi.definition.ServiceDefinition;
import com.chua.starter.datapool.support.entity.MsDatasource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

/**
 * CDC 能力探测路由：按数据源类型选第一个「接管且探测成功」的扩展实现。
 *
 * <p>与 {@code DatasourceConnectorRegistry} 同口径：每次取用都走 SPI 实时解析，
 * 不缓存实例——OSGi bundle 装载/卸载后能立刻生效，单个实现初始化失败只跳过它
 * 自己，不影响整体探测（宁可返回「不支持」，也不要整个数据源页面报错）。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@Component
public class CdcCapabilityRegistry {

    /**
     * 扩展点提供者。
     */
    private final ServiceProvider<CdcCapabilityProbe> providers =
            ServiceProvider.of(CdcCapabilityProbe.class);

    /**
     * 按优先级枚举所有可用实现。
     *
     * @return 实现列表；一个都没有时为空列表
     */
    public List<CdcCapabilityProbe> ordered() {
        List<CdcCapabilityProbe> result = new ArrayList<>();
        try {
            for (ServiceDefinition definition : providers.getPriorityServiceDefinitions()) {
                CdcCapabilityProbe probe;
                try {
                    probe = definition.getObj(providers.getServiceAutowire());
                } catch (Throwable t) {
                    log.warn("[datapool] CDC 探测扩展初始化失败: {}",
                            String.valueOf(definition.getName()), t);
                    continue;
                }
                if (probe != null) {
                    result.add(probe);
                }
            }
        } catch (Throwable t) {
            log.warn("[datapool] 扫描 CdcCapabilityProbe 扩展失败: {}", t.getMessage());
        }
        return result;
    }

    /**
     * 探测指定数据源的 CDC 可用性。
     *
     * @param row        数据源台账记录
     * @param connection 已建立的连接，可为 null
     * @return 探测结果；没有任何实现接管该类型时返回「不支持」
     */
    public CdcCapability probe(MsDatasource row, Connection connection) {
        if (row == null) {
            return CdcCapability.unavailable(
                    "数据源不存在", List.of("未找到数据源记录"), List.of(), List.of());
        }
        String type = row.getDatasourceType();
        for (CdcCapabilityProbe probe : ordered()) {
            boolean supports;
            try {
                supports = probe.supports(type);
            } catch (Throwable t) {
                log.warn("[datapool] CDC 扩展 {} 类型判定异常: {}", probe.name(), t.getMessage());
                continue;
            }
            if (!supports) {
                continue;
            }
            try {
                CdcCapability capability = probe.probe(row, connection);
                if (capability != null) {
                    return capability;
                }
            } catch (Throwable t) {
                log.warn("[datapool] CDC 扩展 {} 探测异常: {}", probe.name(), t.getMessage());
            }
        }
        return CdcCapability.unavailable(
                "当前数据库类型（" + (type == null || type.isBlank() ? "未知" : type) + "）暂不支持 CDC",
                List.of("没有适配该数据库类型的 CDC 实现"),
                List.of("目前仅实现 MySQL 系列探测；其它库可按 CdcCapabilityProbe 扩展点补充"),
                List.of());
    }
}
