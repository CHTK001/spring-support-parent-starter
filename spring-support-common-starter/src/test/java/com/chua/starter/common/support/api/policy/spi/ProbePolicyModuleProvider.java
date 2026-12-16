package com.chua.starter.common.support.api.policy.spi;

import com.chua.starter.common.support.api.policy.PolicyApplyResult;
import com.chua.starter.common.support.api.policy.PolicyModule;
import com.chua.starter.common.support.api.policy.PolicyModuleProvider;
import com.chua.starter.common.support.api.policy.PolicyValidationResult;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SPI 门户测试用的策略模块提供者（模拟 OSGi 后装包：模块由包内代码自己拼装）。
 *
 * <p>通过 {@code src/test/resources/META-INF/extensions/...PolicyModuleProvider}
 * 登记，验证「不在 Spring 容器里的模块也能注册进策略中心」这条链路。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public class ProbePolicyModuleProvider implements PolicyModuleProvider {

    /**
     * 模块键。
     */
    public static final String MODULE = "probe-spi";

    /**
     * 最近一次应用到的配置（断言用）。
     */
    public static final Map<String, Object> LAST_CONFIG = new LinkedHashMap<>();

    @Override
    public Collection<PolicyModule> provide() {
        return List.of(new ProbeModule());
    }

    /**
     * 探针模块：任意键都接受，apply 时把配置记进静态表。
     */
    public static final class ProbeModule implements PolicyModule {

        @Override
        public String name() {
            return MODULE;
        }

        @Override
        public String displayName() {
            return "SPI 探针模块";
        }

        @Override
        public List<String> keys() {
            return List.of("value");
        }

        @Override
        public PolicyValidationResult validate(String configKey, Object value) {
            return PolicyValidationResult.ok(MODULE);
        }

        @Override
        public PolicyApplyResult apply(String trigger, Map<String, Object> config) {
            LAST_CONFIG.clear();
            LAST_CONFIG.putAll(config);
            return PolicyApplyResult.ok(MODULE);
        }
    }
}
