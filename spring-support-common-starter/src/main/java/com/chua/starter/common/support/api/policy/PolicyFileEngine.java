package com.chua.starter.common.support.api.policy;

import com.chua.common.support.lang.datasource.engine.Engine;
import com.chua.common.support.spi.ServiceProvider;
import lombok.extern.slf4j.Slf4j;

/**
 * 策略文件所用的 {@link Engine} SPI 入口（名称可配置，不写死）。
 *
 * <p>原先 {@code FilePolicyStore} 与 {@code FilePolicyAuditStore} 各自写死
 * {@code getNewExtension("file")}，同一能力两份实现、且换引擎要改源码。现统一到
 * 本类：引擎名取系统属性/环境变量 {@code plugin.common.file-policy.engine}，
 * 缺省 {@code file}；取不到实现时返回 {@code null}，由调用方降级为「策略不落盘」。</p>
 *
 * <p>为什么不用 {@code Engine.create(name)} 的单例：{@code load(...)} 会改写实例状态，
 * 多份策略文件（策略 + 审计）共用同一单例会互相覆盖；这里坚持每次新建。</p>
 *
 * @since 4.0.0.51
 */
@Slf4j
public final class PolicyFileEngine {

    /** 引擎 SPI 名配置键（系统属性优先，环境变量次之） */
    public static final String SPI_NAME_PROPERTY = "plugin.common.file-policy.engine";

    /** 缺省引擎 SPI 名 */
    public static final String DEFAULT_SPI_NAME = "file";

    private PolicyFileEngine() {
    }

    /**
     * 当前配置的引擎 SPI 名。
     *
     * @return 非空名称（缺省 {@code file}）
     */
    public static String spiName() {
        String name = System.getProperty(SPI_NAME_PROPERTY);
        if (name == null || name.isBlank()) {
            name = System.getenv(SPI_NAME_PROPERTY);
        }
        return name == null || name.isBlank() ? DEFAULT_SPI_NAME : name.trim();
    }

    /**
     * 新建一个引擎实例（不共用单例状态）。
     *
     * @return 引擎实例；该 SPI 名未注册时返回 null，调用方按「不落盘」降级
     */
    public static Engine create() {
        String name = spiName();
        try {
            Engine engine = ServiceProvider.of(Engine.class).getNewExtension(name);
            if (engine == null) {
                log.warn("[policy] 未注册的引擎 SPI 名: {}（{}），策略文件将不落盘；已注册: {}",
                        name, SPI_NAME_PROPERTY, ServiceProvider.of(Engine.class).getExtensions());
            }
            return engine;
        } catch (RuntimeException e) {
            log.warn("[policy] 引擎 SPI 创建失败: name={}, 原因={}", name, e.getMessage());
            return null;
        }
    }
}
