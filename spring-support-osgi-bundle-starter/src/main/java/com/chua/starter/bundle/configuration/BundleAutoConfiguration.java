package com.chua.starter.bundle.configuration;

import com.chua.common.support.osgi.OsgiBundle;
import com.chua.common.support.osgi.OsgiLauncher;
import com.chua.osgi.support.FelixOsgiLauncher;
import com.chua.starter.bundle.service.BundleManagerService;
import com.chua.starter.bundle.properties.BundleProperties;
import com.chua.starter.common.support.serviceinfo.ServiceInfoContributor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.util.Map;

/**
 * Bundle 管理自动配置。
 *
 * <p>将 {@link OsgiLauncher} 包装为 {@link BundleManagerService}，
 * 提供 Maven 坐标驱动的 Bundle 安装/卸载/查询能力。</p>
 *
 * @since 4.0.0.43
 * @author CH
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass({FelixOsgiLauncher.class, OsgiLauncher.class})
@ConditionalOnProperty(prefix = "plugin.bundle", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(BundleProperties.class)
public class BundleAutoConfiguration {

    /**
     * 创建 Bundle 管理器服务。
     *
     * <p>默认开启后 {@link OsgiLauncher} 属可选依赖（由 spring-support-osgi-starter
     * 的 {@code plugin.osgi.server.enabled} 或宿主自定义 Bean 提供）：
     * 缺失时返回 {@code null} 不注册，仅 WARN 降级，不能因此让宿主启动失败。</p>
     *
     * @param launcherProvider osgi 启动器（可能不存在）
     * @param properties Bundle 配置
     * @return Bundle 管理器；无启动器时 {@code null}
     */
    @Bean
    public BundleManagerService bundleManagerService(
            ObjectProvider<OsgiLauncher> launcherProvider,
            BundleProperties properties) {
        OsgiLauncher launcher = launcherProvider.getIfAvailable();
        if (launcher == null) {
            log.warn("[Bundle] 未找到 OsgiLauncher（spring-support-osgi-starter 的 plugin.osgi.server.enabled 未开启且宿主未提供替代 Bean），bundle 管理已跳过");
            return null;
        }
        return new BundleManagerService(launcher, properties);
    }

    /**
     * 启动时按配置自动安装/卸载 bundle。
     *
     * <p>执行顺序：Spring 容器初始化完成后（SmartInitializingSingleton），
     * 先卸载 {@code uninstall-at-startup} 列表，再安装 {@code install-at-startup} 列表。</p>
     *
     * @param bundleManager  Bundle 管理器
     * @param properties Bundle 配置
     * @return 启动时 Bundle 处理器
     */
    @Bean
    public org.springframework.beans.factory.SmartInitializingSingleton bundleStartupProcessor(
            ObjectProvider<BundleManagerService> bundleManagerProvider,
            BundleProperties properties) {
        return () -> {
            BundleManagerService bundleManager = bundleManagerProvider.getIfAvailable();
            if (bundleManager == null) {
                return;
            }
            for (String symbolicName : properties.getUninstallAtStartup()) {
                if (symbolicName == null || symbolicName.isBlank()) {
                    continue;
                }
                try {
                    bundleManager.uninstall(symbolicName.trim());
                } catch (Exception e) {
                    log.warn("[Bundle] 启动卸载失败 [{}]: {}", symbolicName, e.getMessage());
                }
            }
            if (!properties.getInstallAtStartup().isEmpty()) {
                try {
                    bundleManager.installAll(properties.getInstallAtStartup());
                } catch (Exception e) {
                    log.warn("[Bundle] 启动安装失败: {}", e.getMessage());
                }
            }
        };
    }

    /**
     * 注册 Bundle 模块服务信息。
     * @return bundle服务信息contributor的结果
     */
    @Bean
    public ServiceInfoContributor bundleServiceInfoContributor() {
        return registry -> registry.registerFlag("bundle", "OSGi Bundle", true, "OSGi Bundle 生命周期管理");
    }
}
