package com.chua.starter.datapool.support.spi.cdc;

import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.spi.definition.ServiceDefinition;
import com.chua.datalake.support.cdc.capture.CdcCapture;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * CDC 捕获器路由：按**数据库产品名**解析 {@link CdcCapture} 扩展。
 *
 * <p>为什么按产品名而不是台账类型：台账里 MySQL/PostgreSQL 统一登记为 {@code jdbc}，
 * 类型分辨不出实现；产品名（{@code MySQL} / {@code PostgreSQL}）才是权威依据。</p>
 *
 * <p>与 {@code CdcCapabilityRegistry} 同口径：每次取用都走 SPI 实时解析，不缓存实例，
 * OSGi 装载/卸载后立刻生效；单个实现初始化失败只跳过它自己。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@Component
public class CdcCaptureRegistry {

    /**
     * 扩展点提供者。
     */
    private final ServiceProvider<CdcCapture> providers = ServiceProvider.of(CdcCapture.class);

    /**
     * 按优先级枚举所有可用实现（去重由 SPI 内部按定义名处理）。
     *
     * @return 实现列表；一个都没有时为空列表
     */
    public List<CdcCapture> ordered() {
        List<CdcCapture> result = new ArrayList<>();
        try {
            for (ServiceDefinition definition : providers.getPriorityServiceDefinitions()) {
                CdcCapture capture;
                try {
                    capture = definition.getObj(providers.getServiceAutowire());
                } catch (Throwable t) {
                    log.warn("[datapool] CDC 采集器初始化失败: {}", String.valueOf(definition.getName()), t);
                    continue;
                }
                if (capture != null) {
                    result.add(capture);
                }
            }
        } catch (Throwable t) {
            log.warn("[datapool] 扫描 CdcCapture 扩展失败: {}", t.getMessage());
        }
        return result;
    }

    /**
     * 按数据库产品名解析采集器。
     *
     * @param databaseProduct 数据库产品名（{@code DatabaseMetaData.getDatabaseProductName()}），可为空
     * @return 采集器；没有实现接管时返回 null
     */
    public CdcCapture resolve(String databaseProduct) {
        if (databaseProduct == null || databaseProduct.isBlank()) {
            return null;
        }
        for (CdcCapture capture : ordered()) {
            try {
                if (capture.supports(databaseProduct)) {
                    return capture;
                }
            } catch (Throwable t) {
                log.warn("[datapool] CDC 采集器 {} 类型判定异常: {}", capture.name(), t.getMessage());
            }
        }
        return null;
    }

    /**
     * 读取连接上的数据库产品名（失败返回 null，由调用方给出可读错误）。
     *
     * @param connection 连接
     * @return 产品名，可为 null
     */
    public String productName(Connection connection) {
        if (connection == null) {
            return null;
        }
        try {
            return connection.getMetaData().getDatabaseProductName();
        } catch (SQLException e) {
            log.debug("[datapool] 读取数据库产品名失败: {}", e.getMessage());
            return null;
        }
    }
}
