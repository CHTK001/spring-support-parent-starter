package com.chua.starter.common.support.api.policy;

import java.util.Collection;

/**
 * 策略模块提供者（SPI 门户）。
 *
 * <p>策略中心默认只收集宿主容器里的 {@link PolicyModule} Bean；本接口让
 * <b>不在 Spring 容器里的模块</b>也能注册进来——典型场景是 OSGi 后装包：
 * bundle 内实现本接口并用 {@code @Spi("名字")} 标注、在
 * {@code META-INF/extensions/com.chua.starter.common.support.api.policy.PolicyModuleProvider}
 * 登记一行，OSGi 的 {@code BundleSpiAutoPublisher} 会把实现发布到宿主注册表，
 * 策略中心启动时经 {@code ServiceProvider} 发现并注册。</p>
 *
 * <p>为什么不让 bundle 直接实现 {@link PolicyModule}：模块一般需要宿主运行时对象
 * （过滤器、属性、存储），无法无参构造；提供者由包内代码自己拼装，不要求宿主替它注入。</p>
 *
 * <p>实现必须是<b>无参可构造</b>（SPI 按名/遍历创建），返回的模块会按 {@code name()}
 * 覆盖同名的既有模块；{@code provide()} 抛异常只跳过该提供者，不影响其它模块注册。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public interface PolicyModuleProvider {

    /**
     * 提供策略模块。
     *
     * @return 模块集合（可为空，不得返回 null）
     */
    Collection<PolicyModule> provide();
}
