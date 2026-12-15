package com.chua.starter.common.support.api.policy.modules;

import com.chua.common.support.application.GlobalSettingFactory;
import com.chua.starter.common.support.api.decode.ApiRequestDecodeSetting;
import com.chua.starter.common.support.api.encode.ApiResponseEncodeConfiguration;
import com.chua.starter.common.support.api.policy.PolicyApplyResult;
import com.chua.starter.common.support.api.policy.PolicyModule;
import com.chua.starter.common.support.api.policy.PolicyValidationResult;
import com.chua.starter.common.support.api.policy.PolicyValues;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;

/**
 * Codec 策略模块适配：写回 {@code GlobalSettingFactory} 的 {@code config} 分组运行时对象，
 * 复用既有 {@code upgrade/check/resolveCodecType/resolveCodecKey} 链路，
 * 下一次请求即按新开关/算法/密钥执行，不另造开关体系。
 *
 * <p>键名与 {@code sys_setting} 行及字段名对齐：{@code CodecRequestOpen}、
 * {@code CodecResponseOpen}、{@code CodecTraceOpen}、{@code CodecSniffOpen}、
 * {@code CodecType}、{@code ApiSignOpen}。请求密钥只写不回显（台账不存明文回读）。</p>
 *
 * <p>注意：两个 Register 在启动时还会按 YAML 初始化一次（decode.enable /
 * encode.response-enable）。策略保存后若不重启，启动初始化已过去，不会再覆盖；
 * 若宿主在运行期又触发 Register 构造（极少），以最新 GlobalSetting 为准。</p>
 */
@Slf4j
public class CodecPolicyModule implements PolicyModule {

    /**
     * 模块键。
     */
    public static final String NAME = "codec";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String displayName() {
        return "请求/响应加密";
    }

    @Override
    public List<String> keys() {
        return List.of("CodecRequestOpen", "CodecResponseOpen", "CodecTraceOpen",
                "CodecSniffOpen", "CodecType", "ApiSignOpen");
    }

    @Override
    public PolicyValidationResult validate(String configKey, Object value) {
        if ("CodecType".equals(configKey)) {
            String type = value == null ? "" : String.valueOf(value).trim();
            if (type.isEmpty() || "aes".equalsIgnoreCase(type) || "keylog".equalsIgnoreCase(type)) {
                return PolicyValidationResult.ok(NAME);
            }
            return PolicyValidationResult.rejected(NAME,
                    "CodecType 只接受 aes / keylog，实际: " + type);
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
        ApiResponseEncodeConfiguration response = factory.get("config", ApiResponseEncodeConfiguration.class);
        if (response == null) {
            response = new ApiResponseEncodeConfiguration();
            factory.register("config", response);
        }
        if (config.containsKey("CodecRequestOpen")) {
            setting.setCodecRequestOpen(PolicyValues.bool(config, "CodecRequestOpen", setting.isCodecRequestOpen()));
        }
        if (config.containsKey("CodecTraceOpen")) {
            setting.setCodecTraceOpen(PolicyValues.bool(config, "CodecTraceOpen", setting.isCodecTraceOpen()));
        }
        if (config.containsKey("CodecSniffOpen")) {
            setting.setCodecSniffOpen(PolicyValues.bool(config, "CodecSniffOpen", setting.isCodecSniffOpen()));
        }
        if (config.containsKey("ApiSignOpen")) {
            setting.setApiSignOpen(PolicyValues.bool(config, "ApiSignOpen", setting.isApiSignOpen()));
        }
        if (config.containsKey("CodecType")) {
            String type = PolicyValues.text(config, "CodecType", setting.getCodecType());
            // 校验在此拦截非法值：只接受 aes / keylog（与 ApiRequestDecodeSetting 口径一致）
            setting.setCodecType(ApiRequestDecodeSetting.requireSupportedCodecType(type));
        }
        // 密钥类只在显式传入时写，台账与回显一律掩码
        if (config.containsKey("CodecRequestKey")) {
            setting.setCodecRequestKey(PolicyValues.text(config, "CodecRequestKey", setting.getCodecRequestKey()));
            log.info("[policy:codec] 请求密钥已更新（不回显）");
        }
        if (config.containsKey("CodecResponseOpen")) {
            response.setCodecResponseOpen(PolicyValues.bool(config, "CodecResponseOpen", response.isCodecResponseOpen()));
        }
        // upgrade 自升级：Setting 的 upgrade 把新值刷进同一实例，Register.check 读到的即最新值
        setting.upgrade(setting);
        response.upgrade(response);
        log.info("[policy:codec] 已应用: requestOpen={}, responseOpen={}, traceOpen={}, sniffOpen={}, signOpen={}, type={}",
                setting.isCodecRequestOpen(), response.isCodecResponseOpen(),
                setting.isCodecTraceOpen(), setting.isCodecSniffOpen(), setting.isApiSignOpen(), setting.getCodecType());
        return PolicyApplyResult.ok(NAME);
    }
}
