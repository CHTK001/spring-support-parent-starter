package com.chua.starter.captcha.support.captcha;

import com.chua.captcha.verify.CaptchaVerifier;
import com.chua.captcha.verify.CaptchaVerifiers;
import com.chua.captcha.verify.CaptchaVerifyConfig;
import com.chua.captcha.verify.CaptchaVerifyRequest;
import com.chua.captcha.verify.CaptchaVerifyResult;
import com.chua.common.support.utils.StringUtils;
import jakarta.servlet.http.HttpServletRequest;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 第三方人机验证服务端校验服务。
 *
 * <p>把 {@link ThirdPartyCaptchaProperties} 转成 utils 层门户 {@link CaptchaVerifiers} 的配置，
 * 业务侧只需要判断「是否启用」与「这次请求带的一次性凭证是否通过」，不关心服务商差异。
 * 未配置凭据时 {@link #isEnabled()} 恒为 false，调用方应直接放行。</p>
 *
 * @author CH
 * @since 4.0.0
 */
public class ThirdPartyCaptchaService {

    private final ThirdPartyCaptchaProperties properties;

    public ThirdPartyCaptchaService(ThirdPartyCaptchaProperties properties) {
        this.properties = properties;
    }

    /**
     * 是否已接入且凭据齐全。
     *
     * @return 已接入返回 true
     */
    public boolean isEnabled() {
        return properties != null && properties.available()
                && CaptchaVerifiers.supports(properties.normalizedProvider());
    }

    /**
     * 服务商别名（小写），未配置返回空串。
     *
     * @return 服务商别名
     */
    public String provider() {
        return properties == null ? "" : properties.normalizedProvider();
    }

    /**
     * 登录是否前置校验。
     *
     * @return 需要校验返回 true
     */
    public boolean loginProtected() {
        return isEnabled() && properties.isVerifyLogin();
    }

    /**
     * 发送短信/邮箱验证码是否前置校验。
     *
     * @return 需要校验返回 true
     */
    public boolean codeSendProtected() {
        return isEnabled() && properties.isVerifyCodeSend();
    }

    /**
     * 前端携带验证码凭证的请求头名。
     *
     * @return 请求头名
     */
    public String headerName() {
        return properties == null || StringUtils.isBlank(properties.getHeaderName())
                ? "X-Captcha-Token" : properties.getHeaderName();
    }

    /**
     * 从请求头取凭证并校验。
     *
     * @param request HTTP 请求
     * @return 校验结果；未启用时返回空结果（success=true），调用方无需再判启用
     */
    public CaptchaVerifyResult verify(HttpServletRequest request) {
        if (!isEnabled()) {
            return CaptchaVerifyResult.ok(provider(), "DISABLED", "未接入第三方人机验证");
        }
        if (request == null) {
            return CaptchaVerifyResult.fail(provider(), "EMPTY_TOKEN", "请先完成人机验证");
        }
        return verify(request.getHeader(headerName()), clientIp(request));
    }

    /**
     * 用一次性凭证执行校验。
     *
     * @param token    前端验证码组件给出的凭证
     * @param clientIp 用户出口 IP（可空）
     * @return 校验结果
     */
    public CaptchaVerifyResult verify(String token, String clientIp) {
        if (!isEnabled()) {
            return CaptchaVerifyResult.ok(provider(), "DISABLED", "未接入第三方人机验证");
        }
        return CaptchaVerifiers.verify(provider(), new CaptchaVerifyRequest(token, clientIp), buildConfig());
    }

    /**
     * 组装当前服务商的校验配置（密钥 + 地址 + 超时 + 代理）。
     *
     * @return 校验配置
     */
    public CaptchaVerifyConfig buildConfig() {
        Map<String, String> values = new LinkedHashMap<>();
        if (properties == null) {
            return CaptchaVerifyConfig.of(values);
        }
        put(values, "connectTimeout", String.valueOf(properties.getConnectTimeout()));
        put(values, "readTimeout", String.valueOf(properties.getReadTimeout()));
        put(values, "proxyHost", properties.getProxyHost());
        put(values, "proxyPort", properties.getProxyPort() > 0 ? String.valueOf(properties.getProxyPort()) : null);
        switch (provider()) {
            case "aliyun" -> {
                put(values, "accessKeyId", properties.getAliyunAccessKeyId());
                put(values, "accessKeySecret", properties.getAliyunAccessKeySecret());
                put(values, "sceneId", properties.getAliyunSceneId());
                put(values, "endpoint", properties.getAliyunEndpoint());
            }
            case "geetest" -> {
                put(values, "captchaKey", properties.getGeetestKey());
                put(values, "endpoint", properties.getGeetestEndpoint());
            }
            case "tencent" -> {
                put(values, "secretId", properties.getTencentSecretId());
                put(values, "secretKey", properties.getTencentSecretKey());
                put(values, "captchaAppId", properties.getTencentCaptchaAppId());
                put(values, "appSecretKey", properties.getTencentAppSecretKey());
                put(values, "region", properties.getTencentRegion());
                put(values, "endpoint", properties.getTencentEndpoint());
            }
            case "turnstile" -> {
                put(values, "secretKey", properties.getTurnstileSecret());
                put(values, "endpoint", properties.getTurnstileEndpoint());
            }
            default -> {
            }
        }
        return CaptchaVerifyConfig.of(values);
    }

    /**
     * 服务商实现（供诊断/自检使用）。
     *
     * @return SPI 实现，未接入返回 null
     */
    public CaptchaVerifier verifier() {
        return isEnabled() ? CaptchaVerifiers.get(provider()) : null;
    }

    /**
     * 取用户出口 IP：优先 X-Forwarded-For 首个地址，其次 remoteAddr。
     *
     * @param request HTTP 请求
     * @return IP 串，取不到返回空串
     */
    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.isNotBlank(forwarded)) {
            int comma = forwarded.indexOf(',');
            return (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
        }
        return request.getRemoteAddr();
    }

    private static void put(Map<String, String> values, String key, String value) {
        if (StringUtils.isNotBlank(value)) {
            values.put(key, value.trim());
        }
    }
}
