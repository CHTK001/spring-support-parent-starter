package com.chua.starter.common.support.api.policy.modules;

import com.chua.common.support.application.GlobalSettingFactory;
import com.chua.starter.common.support.api.decode.ApiRequestDecodeSetting;
import com.chua.starter.common.support.api.policy.PolicyApplyResult;
import com.chua.starter.common.support.api.policy.PolicyModule;
import com.chua.starter.common.support.api.policy.PolicyValidationResult;
import com.chua.starter.common.support.api.policy.PolicyValues;
import com.chua.starter.common.support.utils.NonceUtils;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;

/**
 * 防重放策略模块适配：时间窗口与强制签名开关复用既有运行时对象。
 *
 * <p>Nonce 本身的校验（一次性 nonce + 时间戳窗口 + 签名）在
 * {@code ApiFilterConfiguration.NonceXhrFilter} 里，本模块管两个开关面：</p>
 *
 * <ul>
 *   <li>{@code ApiSignOpen}（强制签名，缺签名头直接 403）：写回
 *       {@link ApiRequestDecodeSetting} 并 {@code upgrade} 通知既有监听方；</li>
 *   <li>{@code windowSeconds}（时间戳允许偏差）：写回 {@link NonceUtils#setMaxAgeMillis}，
 *       <b>下一次请求即按新窗口判定</b>，无需重启。已用 nonce 缓存的条目自带过期时刻，
 *       窗口调大后旧 nonce 不会被误当成「未使用」而重放。</li>
 * </ul>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Slf4j
public class NoncePolicyModule implements PolicyModule {

    /**
     * 模块键。
     */
    public static final String NAME = "nonce";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String displayName() {
        return "防重放（Nonce 签名）";
    }

    @Override
    public List<String> keys() {
        return List.of("ApiSignOpen", "windowSeconds");
    }

    @Override
    public PolicyValidationResult validate(String configKey, Object value) {
        if ("windowSeconds".equals(configKey)) {
            long window = PolicyValues.number(Map.of(configKey, value), configKey, -1L);
            if (window < 1 || window > 86400) {
                return PolicyValidationResult.rejected(NAME,
                        "windowSeconds 必须在 1~86400（秒），实际: " + value);
            }
        }
        return PolicyValidationResult.ok(NAME);
    }

    @Override
    public PolicyApplyResult apply(String trigger, Map<String, Object> config) {
        GlobalSettingFactory factory = GlobalSettingFactory.getInstance();
        ApiRequestDecodeSetting setting = factory.get("config", ApiRequestDecodeSetting.class);
        if (setting == null) {
            setting = new ApiRequestDecodeSetting();
            factory.register("config", setting);
        }
        if (config.containsKey("ApiSignOpen")) {
            setting.setApiSignOpen(PolicyValues.bool(config, "ApiSignOpen", setting.isApiSignOpen()));
            setting.upgrade(setting);
            log.info("[policy:nonce] 强制签名开关已更新: ApiSignOpen={}", setting.isApiSignOpen());
        }
        if (config.containsKey("windowSeconds")) {
            long window = PolicyValues.number(config, "windowSeconds", 0);
            if (window > 0) {
                NonceUtils.setMaxAgeMillis(window * 1000L);
                log.info("[policy:nonce] 时间窗口已热更新为 {} 秒", window);
            }
        }
        return PolicyApplyResult.ok(NAME);
    }
}
