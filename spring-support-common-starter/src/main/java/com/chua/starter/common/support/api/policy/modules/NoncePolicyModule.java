package com.chua.starter.common.support.api.policy.modules;

import com.chua.common.support.application.GlobalSettingFactory;
import com.chua.starter.common.support.api.decode.ApiRequestDecodeSetting;
import com.chua.starter.common.support.api.policy.PolicyApplyResult;
import com.chua.starter.common.support.api.policy.PolicyModule;
import com.chua.starter.common.support.api.policy.PolicyValues;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;

/**
 * 防重放策略模块适配：签名校验的时间窗口与强制签名开关复用既有运行时对象。
 *
 * <p>Nonce 本身的校验（一次性 nonce + 时间戳窗口 + 签名）在
 * {@code ApiFilterConfiguration.NonceXhrFilter} 里，本模块只管两个开关面：
 * {@code ApiSignOpen}（强制签名，缺签名头直接 403）与 {@code windowSeconds}
 * （记录台账，实际窗口以 NonceUtils 实现为准，改此值需同步改 utils 实现后重启才生效，
 * 故如实回执 requiresRestart）。</p>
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
    public PolicyApplyResult apply(String trigger, Map<String, Object> config) {
        boolean restart = false;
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
                restart = true;
                log.info("[policy:nonce] 时间窗口记录为 {} 秒（实现以 NonceUtils 为准，重启后生效）", window);
            }
        }
        if (restart) {
            return PolicyApplyResult.pendingRestart(NAME, "时间窗口已保存，需重启进程后生效（当前仍按实现内置窗口执行）");
        }
        return PolicyApplyResult.ok(NAME);
    }
}
