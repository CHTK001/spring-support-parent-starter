package com.chua.starter.common.support.api.policy;

import com.chua.starter.common.support.api.policy.spi.ProbePolicyModuleProvider;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 策略模块 SPI 门户测试：入口 = {@link PolicyCenter#registerSpiModules()}。
 *
 * <p>证据链 = 测试资源的 {@code META-INF/extensions/...PolicyModuleProvider} 索引 →
 * {@code ServiceProvider} 发现提供者 → 提供者拼装模块 → 策略中心注册并可按名保存。
 * 这正是 OSGi 后装包（bundle 内 {@code @Spi} + 索引，由 {@code BundleSpiAutoPublisher}
 * 发布到宿主注册表）走的同一条路，故不需要真 Felix 也能验证门户契约。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
class PolicyModuleSpiPortalTest {

    /**
     * SPI 提供的模块被注册、且保存写回的是同一个实例。
     */
    @Test
    void spiProviderModulesAreRegisteredAndWritable() {
        PolicyCenter center = new PolicyCenter(new MemoryPolicyStore());
        int added = center.registerSpiModules();
        assertTrue(added >= 1, "至少应注册一个 SPI 模块，实际 " + added);
        assertTrue(center.modules().containsKey(ProbePolicyModuleProvider.MODULE),
                "SPI 模块必须出现在台账：" + center.modules().keySet());

        PolicyApplyResult result = center.save(ProbePolicyModuleProvider.MODULE, "value", "hello", "string", "");
        assertTrue(result.applied(), "SPI 模块保存必须生效，实际 " + result.message());
        assertEquals("hello", ProbePolicyModuleProvider.LAST_CONFIG.get("value"),
                "保存必须写回 SPI 提供者创建的那个实例，实际 " + ProbePolicyModuleProvider.LAST_CONFIG);
    }

    /**
     * 无 SPI 提供者时只返回 0、不抛异常（宿主不带后装包）。
     */
    @Test
    void registerSpiModulesIsIdempotent() {
        PolicyCenter center = new PolicyCenter(new MemoryPolicyStore());
        center.registerSpiModules();
        int again = center.registerSpiModules();
        assertEquals(0, again, "同一模块重复注册不应再计入新增");
        assertNotNull(center.modules().get(ProbePolicyModuleProvider.MODULE));
    }
}
