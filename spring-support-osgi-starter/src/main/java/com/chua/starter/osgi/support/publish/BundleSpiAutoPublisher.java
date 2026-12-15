package com.chua.starter.osgi.support.publish;

import com.chua.osgi.support.FelixOsgiLauncher;
import com.chua.starter.osgi.properties.OsgiProperties;
import lombok.extern.slf4j.Slf4j;

/**
 * 外部 bundle SPI 自动发布器（Spring 侧薄委托）。
 *
 * <p>发现/发布/桥接主体已下沉到 utils 的纯 Java 实现
 * {@link BundleSpiAutoPublisher}（与纯 Java 宿主共用同一口径）；
 * 本类只把 Spring 配置 {@code plugin.osgi.spi.*} 翻译为该实现的参数，
 * 并保留既有构造签名（{@code launcher, publisher, options}）：
 * 传入的 {@link OsgiServicePublisher} 门面若为 {@link DefaultOsgiServicePublisher}，
 * 优先复用其内置的框架内发布门面；其余门面实现按 {@link OsgiServicePublisher}
 * 接口适配到框架内发布。</p>
 *
 * <p>框架已在 {@link FelixOsgiLauncher#start(java.util.Map)} 内置同实例自动发布时，
 * 本委托的 {@link #init()} 幂等返回（不重复挂第二套监听）；配置不一致时以
 * Spring 配置为准同步开关与扫描上限。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public class BundleSpiAutoPublisher implements com.chua.common.support.osgi.BundleLifecycleListener {

    /**
     * 显式 logger（与 {@code @Slf4j} 等价，避免同名导入冲突时注解处理失效）。
     */
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(BundleSpiAutoPublisher.class);

    /**
     * Felix osgi 启动器。
     */
    private final FelixOsgiLauncher launcher;

    /**
     * Spring 服务发布门面（保留引用，仅 Default 实现会露出框架内门面）。
     */
    private final OsgiServicePublisher publisher;

    /**
     * 自动发布配置。
     */
    private final OsgiProperties.Spi options;

    /**
     * 委托的框架内自动发布器；内置已存在时直接复用它。
     */
    private com.chua.osgi.support.publish.BundleSpiAutoPublisher delegate;

    /**
     * 本委托是否已向内置发布器同步过配置（避免重复 init）。
     */
    private boolean synced;

    /**
     * 构造自动发布器。
     *
     * @param launcher  Felix osgi 启动器
     * @param publisher 服务发布门面
     * @param options   自动发布配置
     */
    public BundleSpiAutoPublisher(FelixOsgiLauncher launcher,
                                  OsgiServicePublisher publisher,
                                  OsgiProperties.Spi options) {
        this.launcher = launcher;
        this.publisher = publisher;
        this.options = options == null ? new OsgiProperties.Spi() : options;
    }

    /**
     * 注册框架级监听器，并补发布启动时已处于 ACTIVE 状态 bundle 中的 SPI 实现。
     * <p>
     * 框架内置发布器已存在时复用它并同步本配置（开关/扫描上限），不另挂监听；
     * 否则用传入门面适配出框架内发布器并启动委托。
     * </p>
     */
    public void init() {
        if (launcher == null) {
            return;
        }
        com.chua.osgi.support.publish.BundleSpiAutoPublisher builtin = launcher.getAutoPublisher();
        if (builtin != null) {
            delegate = builtin;
            builtin.setEnabled(options.isEnabled());
            builtin.setMaxScanClasses(options.getMaxScanClasses());
            synced = true;
            log.info("[OSGi] 复用框架内置 SPI 自动发布器（配置 enabled={}，maxScanClasses={}）",
                    options.isEnabled(), options.getMaxScanClasses());
            return;
        }
        com.chua.osgi.support.publish.FelixServicePublisher felixPublisher = felixPublisherOf(publisher);
        if (felixPublisher == null) {
            log.warn("[OSGi] 无法从服务发布门面取得框架内发布器，跳过 bundle SPI 自动发布");
            return;
        }
        delegate = new com.chua.osgi.support.publish.BundleSpiAutoPublisher(launcher, felixPublisher);
        delegate.setEnabled(options.isEnabled());
        delegate.setMaxScanClasses(options.getMaxScanClasses());
        delegate.init();
        synced = true;
    }

    /**
     * 注销框架级监听器。
     * <p>
     * 内置发布器由框架 {@code stop()} 统一销毁，本委托不重复销毁；
     * 自建委托则在此销毁。
     * </p>
     */
    public synchronized void destroy() {
        if (delegate == null) {
            return;
        }
        if (delegate != launcher.getAutoPublisher()) {
            delegate.destroy();
        }
        delegate = null;
        synced = false;
    }

    /**
     * 委托是否已生效（内置复用或自建启动）。
     */
    public boolean isActive() {
        return delegate != null;
    }

    /**
     * 从 Spring 门面取得框架内发布门面：{@link DefaultOsgiServicePublisher}
     * 直接露出内部实例；其它实现按接口适配为转调门面。
     */
    private com.chua.osgi.support.publish.FelixServicePublisher felixPublisherOf(OsgiServicePublisher gate) {
        if (gate instanceof DefaultOsgiServicePublisher def) {
            return def.felixPublisher();
        }
        if (gate == null) {
            return null;
        }
        return new com.chua.osgi.support.publish.FelixServicePublisher() {
            @Override
            public boolean isActive() {
                return gate.isActive();
            }

            @Override
            public <T> boolean publish(Class<T> type, T service) {
                return gate.publish(type, service);
            }

            @Override
            public boolean unpublish(Object service) {
                return gate.unpublish(service);
            }
        };
    }

    @Override
    public void onBundleInstalled(String symbolicName) {
        if (delegate != null) {
            delegate.onBundleInstalled(symbolicName);
        }
    }

    @Override
    public void onBundleStarted(String symbolicName) {
        if (delegate != null) {
            delegate.onBundleStarted(symbolicName);
        }
    }

    @Override
    public void onBundleStopped(String symbolicName) {
        if (delegate != null) {
            delegate.onBundleStopped(symbolicName);
        }
    }

    @Override
    public void onBundleUpdated(String symbolicName, String newVersion) {
        if (delegate != null) {
            delegate.onBundleUpdated(symbolicName, newVersion);
        }
    }

    @Override
    public void onBundleUninstalled(String symbolicName) {
        if (delegate != null) {
            delegate.onBundleUninstalled(symbolicName);
        }
    }

    @Override
    public void onBundleStateChanged(String symbolicName, String oldState, String newState) {
        if (delegate != null) {
            delegate.onBundleStateChanged(symbolicName, oldState, newState);
        }
    }
}
