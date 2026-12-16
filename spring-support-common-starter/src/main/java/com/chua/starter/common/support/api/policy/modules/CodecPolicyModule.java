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
                "CodecSniffOpen", "CodecType", "CodecRequestKey", "ApiSignOpen");
    }

    @Override
    public Map<String, com.chua.starter.common.support.api.policy.PolicyKeyMeta> keyMetas() {
        return Map.ofEntries(
                Map.entry("CodecRequestOpen", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of(
                        "bool", "请求加密开关；关闭时请求按明文处理")),
                Map.entry("CodecResponseOpen", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of(
                        "bool", "响应加密开关；响应加密绑定请求侧材料，单开响应不产信封")),
                Map.entry("CodecTraceOpen", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of(
                        "bool", "分段传输开关（traceId 分片协议）")),
                Map.entry("CodecSniffOpen", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of(
                        "bool", "爬虫嗅探挑战开关；策略中心 bot-sniff 模块显式 enable 时优先")),
                Map.entry("CodecType", com.chua.starter.common.support.api.policy.PolicyKeyMeta.options(
                        "加密算法；留空按当前算法继续", "aes", "keylog")),
                Map.entry("CodecRequestKey", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of(
                        "secret", "请求/响应加密密钥；留空表示不变，回显恒为 ******")),
                Map.entry("ApiSignOpen", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of(
                        "bool", "强制签名：缺签名头直接 403（白名单除外）")));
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
        // 经 HotUpdateFlow 的 setting 刷新器落字段（只经 GlobalSettingFactory.set，
        // 不再直调 Upgrade.upgrade）：同一实例被原地改写，下一次请求即按新值执行。
        com.chua.starter.common.support.api.hotupdate.SettingHotUpdateRefresher settingRefresher =
                new com.chua.starter.common.support.api.hotupdate.SettingHotUpdateRefresher();
        java.util.Map<String, Object> reqParams = new java.util.LinkedHashMap<>();
        if (config.containsKey("CodecRequestOpen")) {
            reqParams.put("codecRequestOpen", setting.isCodecRequestOpen());
        }
        if (config.containsKey("CodecTraceOpen")) {
            reqParams.put("codecTraceOpen", setting.isCodecTraceOpen());
        }
        if (config.containsKey("CodecSniffOpen")) {
            reqParams.put("codecSniffOpen", setting.isCodecSniffOpen());
        }
        if (config.containsKey("ApiSignOpen")) {
            reqParams.put("apiSignOpen", setting.isApiSignOpen());
        }
        if (config.containsKey("CodecType")) {
            reqParams.put("codecType", setting.getCodecType());
        }
        if (config.containsKey("CodecRequestKey")) {
            reqParams.put("codecRequestKey", setting.getCodecRequestKey());
        }
        if (!reqParams.isEmpty()) {
            settingRefresher.refresh(new com.chua.starter.common.support.api.hotupdate.HotUpdateConfigAsset(
                    "setting:config", reqParams, trigger, null));
        }
        if (config.containsKey("CodecResponseOpen")) {
            java.util.Map<String, Object> respParams = new java.util.LinkedHashMap<>();
            respParams.put("codecResponseOpen", response.isCodecResponseOpen());
            settingRefresher.refresh(new com.chua.starter.common.support.api.hotupdate.HotUpdateConfigAsset(
                    "setting:config", respParams, trigger, null));
        }
        log.info("[policy:codec] 已应用: requestOpen={}, responseOpen={}, traceOpen={}, sniffOpen={}, signOpen={}, type={}",
                setting.isCodecRequestOpen(), response.isCodecResponseOpen(),
                setting.isCodecTraceOpen(), setting.isCodecSniffOpen(), setting.isApiSignOpen(), setting.getCodecType());
        return PolicyApplyResult.ok(NAME);
    }
}
