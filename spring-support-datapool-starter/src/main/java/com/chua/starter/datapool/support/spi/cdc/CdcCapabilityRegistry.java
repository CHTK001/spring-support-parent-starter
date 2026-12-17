package com.chua.starter.datapool.support.spi.cdc;

import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.spi.definition.ServiceDefinition;
import com.chua.starter.datapool.support.entity.MsDatasource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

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
     * 探测结果缓存：数据源页批量探测一次会连库 N 次，60s 内同源复用结果。
     */
    private static final long CACHE_TTL_MS = 60_000L;

    /**
     * 缓存条目上限：超出后按插入顺序淘汰最旧项，避免长期运行无限增长。
     */
    private static final int CACHE_MAX_ENTRIES = 256;

    /**
     * 按数据源 ID 缓存探测结果。
     */
    private final Map<Long, CachedCapability> cache = new ConcurrentHashMap<>();

    /**
     * 缓存条目：指纹用于「数据源被改过就失效」，时间戳用于 TTL。
     *
     * @param fingerprint 数据源指纹（类型/地址/库/账号/台账开关）
     * @param capability  探测结果
     * @param at          写入时刻
     */
    private record CachedCapability(String fingerprint, CdcCapability capability, long at) {
    }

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
     * <p><b>先看台账开关再看库</b>：{@code datasourceCdcSupported} 是数据源负责人对这个库的显式授权
     * （愿不愿意让它被读变更日志），与「源库 binlog 条件是否满足」是两回事。未勾选的库直接返回
     * 不可用并说明去哪开启——探测和执行都走这里，因此两条路径同时被这个开关拦住。</p>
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
        Long id = row.getId();
        String fingerprint = fingerprintOf(row);
        CdcCapability cached = cached(id, fingerprint);
        if (cached != null) {
            return cached;
        }
        CdcCapability result = doProbe(row, connection);
        remember(id, fingerprint, result);
        return result;
    }

    /**
     * 真正的探测（不含缓存）：先看台账开关，再按类型路由到首个接管的扩展点。
     */
    private CdcCapability doProbe(MsDatasource row, Connection connection) {
        if (row.getDatasourceCdcSupported() == null || row.getDatasourceCdcSupported() != 1) {
            return CdcCapability.unavailable(
                    "该数据源未开启 CDC 支持",
                    List.of("数据源台账里没有勾选「支持 CDC 变更捕获」"),
                    List.of("到数据源中心编辑该数据源，勾选「支持 CDC 变更捕获」后重试"),
                    List.of());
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

    /**
     * 数据源指纹：类型/地址/库/账号/台账开关任一变化即视为不同数据源，缓存立即失效。
     *
     * <p>不含口令：改口令不影响「库端是否满足 CDC 条件」，且口令不应进入任何可比较的字符串。</p>
     *
     * @param row 数据源台账记录
     * @return 指纹
     */
    private static String fingerprintOf(MsDatasource row) {
        return String.join("|",
                String.valueOf(row.getDatasourceType()),
                String.valueOf(row.getDatasourceHost()),
                String.valueOf(row.getDatasourcePort()),
                String.valueOf(row.getDatasourceDatabase()),
                String.valueOf(row.getDatasourceUsername()),
                String.valueOf(row.getDatasourceCdcSupported()));
    }

    /**
     * 读取未过期的缓存。
     *
     * @param id          数据源 ID
     * @param fingerprint 当前指纹
     * @return 命中且未过期返回结果，否则 null
     */
    private CdcCapability cached(Long id, String fingerprint) {
        if (id == null) {
            return null;
        }
        CachedCapability hit = cache.get(id);
        if (hit == null) {
            return null;
        }
        if (!hit.fingerprint().equals(fingerprint)
                || System.currentTimeMillis() - hit.at() > CACHE_TTL_MS) {
            cache.remove(id);
            return null;
        }
        return hit.capability();
    }

    /**
     * 写入缓存。
     *
     * <p><b>连不上不缓存</b>：`无法建立连接` 属瞬时状态，缓存 60 秒会让用户修好网络后仍看到旧失败。</p>
     *
     * @param id          数据源 ID
     * @param fingerprint 指纹
     * @param capability  探测结果
     */
    private void remember(Long id, String fingerprint, CdcCapability capability) {
        if (id == null || capability == null) {
            return;
        }
        String detail = capability.detail() == null ? "" : capability.detail();
        if (!capability.available() && detail.contains("无法建立连接")) {
            return;
        }
        if (cache.size() >= CACHE_MAX_ENTRIES) {
            cache.clear();
        }
        cache.put(id, new CachedCapability(fingerprint, capability, System.currentTimeMillis()));
    }
}
