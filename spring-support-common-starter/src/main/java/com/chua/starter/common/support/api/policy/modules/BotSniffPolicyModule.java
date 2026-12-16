package com.chua.starter.common.support.api.policy.modules;

import com.chua.starter.common.support.api.policy.PolicyApplyResult;
import com.chua.starter.common.support.api.policy.PolicyKeyMeta;
import com.chua.starter.common.support.api.policy.PolicyModule;
import com.chua.starter.common.support.api.policy.PolicyValidationResult;
import com.chua.starter.common.support.api.policy.PolicyValues;
import com.chua.starter.common.support.api.sniff.BotSniffFilter;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;

/**
 * 爬虫拦截策略模块（{@code bot-sniff}）：把「bot 挑战」的开关与参数接进统一策略中心。
 *
 * <p>判定引擎与挑战/签发协议仍归 utils 的
 * {@code com.chua.common.support.network.server.filter.security.BotSniffGuard}
 * （同一引擎也被 NIO 服务端的 {@code BotSniffServerFilter} 使用），spring 侧的
 * {@link BotSniffFilter} 只做 servlet 适配；本模块只负责把策略文件里的参数
 * <b>热写回</b>适配器，下一次请求即按新值判定，不需要重启。</p>
 *
 * <p>键：</p>
 * <ul>
 *   <li>{@code enable}：显式开关。设置后<b>优先</b>于 {@code sys_setting.CodecSniffOpen}
 *       与 yaml {@code plugin.security.sniff.enabled}，避免「策略中心打开了还要去改系统设置」；</li>
 *   <li>{@code includePaths}：需要嗅探的路径（空 = 内置 {@code /v2/**}、{@code /api/**}）；</li>
 *   <li>{@code excludePaths}：豁免路径（空 = 内置豁免：设置水合、登录、登出、验证码、第三方回调）；</li>
 *   <li>{@code ticketTtlSeconds}：ticket 有效期（秒）；</li>
 *   <li>{@code secretKey}：ticket 的 HMAC 密钥（回显掩码，提交 {@code ******} 视为未改）。</li>
 * </ul>
 *
 * <p><b>两段检验没有搬走</b>：挑战下发（428 + 一次性随机数加密的解答重放 + ticket 放行）
 * 本来就是前端 {@code @repo/core} 的 {@code botSniff.ts} 与后端 guard 的同一套协议，
 * 本模块只把参数纳入热更新；不存在第二份判定实现。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Slf4j
public class BotSniffPolicyModule implements PolicyModule {

    /**
     * 模块键。
     */
    public static final String NAME = "bot-sniff";

    private final BotSniffFilter filter;

    /**
     * 构造。
     *
     * @param filter 嗅探过滤器（热更新写回目标）
     */
    public BotSniffPolicyModule(BotSniffFilter filter) {
        this.filter = filter;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String displayName() {
        return "爬虫拦截（Bot 挑战）";
    }

    @Override
    public List<String> keys() {
        return List.of("enable", "includePaths", "excludePaths", "ticketTtlSeconds", "secretKey");
    }

    @Override
    public java.util.Map<String, PolicyKeyMeta> keyMetas() {
        return java.util.Map.of(
                "enable", PolicyKeyMeta.of("bool",
                        "总开关；显式设置后优先于 yaml 与 sys_setting 的 CodecSniffOpen"),
                "includePaths", PolicyKeyMeta.of("list",
                        "需要嗅探的路径（逗号分隔，如 /v2/**,/api/**）；留空 = 内置默认"),
                "excludePaths", PolicyKeyMeta.of("list",
                        "豁免路径（逗号分隔）；留空 = 内置豁免（设置水合/登录/验证码/第三方回调）"),
                "ticketTtlSeconds", PolicyKeyMeta.number(
                        "ticket 有效期（秒），改后新签发的 ticket 才按新值", 60, 86400),
                "secretKey", PolicyKeyMeta.of("secret",
                        "ticket 的 HMAC 密钥（≥16 字符）；留空表示不变，改后旧 ticket 仍按原密钥验签"));
    }

    @Override
    public PolicyValidationResult validate(String configKey, Object value) {
        switch (configKey) {
            case "ticketTtlSeconds": {
                long n = PolicyValues.number(Map.of(configKey, value), configKey, -1L);
                if (n < 60 || n > 86400) {
                    return PolicyValidationResult.rejected(NAME,
                            "ticketTtlSeconds 必须在 60~86400（秒），实际: " + value);
                }
                return PolicyValidationResult.ok(NAME);
            }
            case "includePaths":
            case "excludePaths": {
                for (String one : PolicyValues.list(value)) {
                    if (!one.startsWith("/")) {
                        return PolicyValidationResult.rejected(NAME,
                                configKey + " 每项必须以 / 开头，非法项: " + one);
                    }
                }
                return PolicyValidationResult.ok(NAME);
            }
            case "secretKey": {
                String text = value == null ? "" : String.valueOf(value).trim();
                if (!text.isEmpty() && !"******".equals(text) && text.length() < 16) {
                    return PolicyValidationResult.rejected(NAME,
                            "secretKey 至少 16 个字符（HMAC 密钥强度），实际长度: " + text.length());
                }
                return PolicyValidationResult.ok(NAME);
            }
            default:
                return PolicyValidationResult.ok(NAME);
        }
    }

    @Override
    public PolicyApplyResult apply(String trigger, Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return new PolicyApplyResult(NAME, true, false, "无爬虫拦截配置，沿用 YAML 与系统开关");
        }
        BotSniffFilter.Config current = filter.config();
        Boolean enable = config.containsKey("enable")
                ? PolicyValues.bool(config, "enable", current.enabled()) : null;
        List<String> include = config.containsKey("includePaths")
                ? PolicyValues.list(config, "includePaths") : null;
        List<String> exclude = config.containsKey("excludePaths")
                ? PolicyValues.list(config, "excludePaths") : null;
        Long ttl = config.containsKey("ticketTtlSeconds")
                ? PolicyValues.number(config, "ticketTtlSeconds", current.ticketTtlSeconds()) : null;
        String secret = config.containsKey("secretKey")
                ? PolicyValues.text(config, "secretKey", "") : null;
        filter.applyConfig(enable, include, exclude, ttl, secret);
        return PolicyApplyResult.ok(NAME);
    }
}
