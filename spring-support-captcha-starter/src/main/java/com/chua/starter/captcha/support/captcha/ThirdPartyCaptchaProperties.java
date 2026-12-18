package com.chua.starter.captcha.support.captcha;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 第三方人机验证（验证码）配置。
 *
 * <p>前缀 {@code plugin.captcha.third-party}。用于把登录页/发信入口的人机验证交给第三方服务商，
 * 服务端用这里的密钥调服务商接口换取真实结论；前端 widget 的公开参数（场景 ID / sitekey）
 * 由前端 app.yaml 的 {@code login.thirdPartyCaptcha} 配置，两边必须选同一个 {@code provider}。</p>
 *
 * <p>是否生效由凭据决定（{@link #available()}）：{@code provider} 与对应服务商的密钥齐全才真正校验，
 * 缺任何一项都视为「未接入」，不拦截登录，避免部署侧漏配把所有人挡在门外。</p>
 *
 * <h3>配置示例</h3>
 * <pre>
 * plugin:
 *   captcha:
 *     third-party:
 *       provider: aliyun              # aliyun / geetest / tencent / turnstile
 *       aliyun-access-key-id: LTAI...
 *       aliyun-access-key-secret: ...
 *       aliyun-scene-id: 1abc23
 *       verify-login: true            # 登录前置校验（默认 true）
 *       verify-code-send: true        # 短信/邮箱验证码发送前置校验（默认 true）
 * </pre>
 *
 * @author CH
 * @since 4.0.0
 */
@ConfigurationProperties(prefix = ThirdPartyCaptchaProperties.PRE, ignoreInvalidFields = true)
public class ThirdPartyCaptchaProperties {

    /** 配置前缀 */
    public static final String PRE = "plugin.captcha.third-party";

    /** 请求头：前端携带的验证码一次性凭证 */
    private String headerName = "X-Captcha-Token";

    /** 服务商别名：aliyun / geetest / tencent / turnstile，留空表示未接入 */
    private String provider = "";

    /** 阿里云 AccessKey ID（RAM 子账号，只需验证码权限） */
    private String aliyunAccessKeyId;
    /** 阿里云 AccessKey Secret */
    private String aliyunAccessKeySecret;
    /** 阿里云验证码场景 ID（可选，服务端校验不强制） */
    private String aliyunSceneId;
    /** 阿里云服务地址（可选，默认 captcha.cn-shanghai.aliyuncs.com） */
    private String aliyunEndpoint;

    /** 极验 4 代私钥 */
    private String geetestKey;
    /** 极验服务地址（可选） */
    private String geetestEndpoint;

    /** 腾讯云 SecretId */
    private String tencentSecretId;
    /** 腾讯云 SecretKey */
    private String tencentSecretKey;
    /** 腾讯云验证码 CaptchaAppId（数字） */
    private String tencentCaptchaAppId;
    /** 腾讯云验证码 AppSecretKey */
    private String tencentAppSecretKey;
    /** 腾讯云地域（可选，默认空=全局） */
    private String tencentRegion;
    /** 腾讯云服务地址（可选） */
    private String tencentEndpoint;

    /** Cloudflare Turnstile 服务端密钥 */
    private String turnstileSecret;
    /** Turnstile 校验地址（可选） */
    private String turnstileEndpoint;

    /** 连接超时（毫秒） */
    private int connectTimeout = 5000;
    /** 读超时（毫秒） */
    private int readTimeout = 8000;
    /** 出网代理主机（可选，境内访问 Turnstile 等境外服务时配置） */
    private String proxyHost;
    /** 出网代理端口（可选） */
    private int proxyPort;

    /** 登录是否前置校验（账号密码/短信/邮箱三种登录都走这里） */
    private boolean verifyLogin = true;
    /** 发送短信/邮箱验证码是否前置校验 */
    private boolean verifyCodeSend = true;

    /**
     * 是否已具备生效条件：配置了服务商且对应密钥齐全。
     *
     * @return 生效返回 true
     */
    public boolean available() {
        String name = provider == null ? "" : provider.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (name) {
            case "aliyun" -> notBlank(aliyunAccessKeyId) && notBlank(aliyunAccessKeySecret);
            case "geetest" -> notBlank(geetestKey);
            case "tencent" -> notBlank(tencentSecretId) && notBlank(tencentSecretKey)
                    && notBlank(tencentCaptchaAppId) && notBlank(tencentAppSecretKey);
            case "turnstile" -> notBlank(turnstileSecret);
            default -> false;
        };
    }

    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    /**
     * 规范化后的服务商别名（小写），未配置返回空串。
     *
     * @return 服务商别名
     */
    public String normalizedProvider() {
        return provider == null ? "" : provider.trim().toLowerCase(java.util.Locale.ROOT);
    }

    public String getHeaderName() {
        return headerName;
    }

    public void setHeaderName(String headerName) {
        this.headerName = headerName;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getAliyunAccessKeyId() {
        return aliyunAccessKeyId;
    }

    public void setAliyunAccessKeyId(String aliyunAccessKeyId) {
        this.aliyunAccessKeyId = aliyunAccessKeyId;
    }

    public String getAliyunAccessKeySecret() {
        return aliyunAccessKeySecret;
    }

    public void setAliyunAccessKeySecret(String aliyunAccessKeySecret) {
        this.aliyunAccessKeySecret = aliyunAccessKeySecret;
    }

    public String getAliyunSceneId() {
        return aliyunSceneId;
    }

    public void setAliyunSceneId(String aliyunSceneId) {
        this.aliyunSceneId = aliyunSceneId;
    }

    public String getAliyunEndpoint() {
        return aliyunEndpoint;
    }

    public void setAliyunEndpoint(String aliyunEndpoint) {
        this.aliyunEndpoint = aliyunEndpoint;
    }

    public String getGeetestKey() {
        return geetestKey;
    }

    public void setGeetestKey(String geetestKey) {
        this.geetestKey = geetestKey;
    }

    public String getGeetestEndpoint() {
        return geetestEndpoint;
    }

    public void setGeetestEndpoint(String geetestEndpoint) {
        this.geetestEndpoint = geetestEndpoint;
    }

    public String getTencentSecretId() {
        return tencentSecretId;
    }

    public void setTencentSecretId(String tencentSecretId) {
        this.tencentSecretId = tencentSecretId;
    }

    public String getTencentSecretKey() {
        return tencentSecretKey;
    }

    public void setTencentSecretKey(String tencentSecretKey) {
        this.tencentSecretKey = tencentSecretKey;
    }

    public String getTencentCaptchaAppId() {
        return tencentCaptchaAppId;
    }

    public void setTencentCaptchaAppId(String tencentCaptchaAppId) {
        this.tencentCaptchaAppId = tencentCaptchaAppId;
    }

    public String getTencentAppSecretKey() {
        return tencentAppSecretKey;
    }

    public void setTencentAppSecretKey(String tencentAppSecretKey) {
        this.tencentAppSecretKey = tencentAppSecretKey;
    }

    public String getTencentRegion() {
        return tencentRegion;
    }

    public void setTencentRegion(String tencentRegion) {
        this.tencentRegion = tencentRegion;
    }

    public String getTencentEndpoint() {
        return tencentEndpoint;
    }

    public void setTencentEndpoint(String tencentEndpoint) {
        this.tencentEndpoint = tencentEndpoint;
    }

    public String getTurnstileSecret() {
        return turnstileSecret;
    }

    public void setTurnstileSecret(String turnstileSecret) {
        this.turnstileSecret = turnstileSecret;
    }

    public String getTurnstileEndpoint() {
        return turnstileEndpoint;
    }

    public void setTurnstileEndpoint(String turnstileEndpoint) {
        this.turnstileEndpoint = turnstileEndpoint;
    }

    public int getConnectTimeout() {
        return connectTimeout;
    }

    public void setConnectTimeout(int connectTimeout) {
        this.connectTimeout = connectTimeout;
    }

    public int getReadTimeout() {
        return readTimeout;
    }

    public void setReadTimeout(int readTimeout) {
        this.readTimeout = readTimeout;
    }

    public String getProxyHost() {
        return proxyHost;
    }

    public void setProxyHost(String proxyHost) {
        this.proxyHost = proxyHost;
    }

    public int getProxyPort() {
        return proxyPort;
    }

    public void setProxyPort(int proxyPort) {
        this.proxyPort = proxyPort;
    }

    public boolean isVerifyLogin() {
        return verifyLogin;
    }

    public void setVerifyLogin(boolean verifyLogin) {
        this.verifyLogin = verifyLogin;
    }

    public boolean isVerifyCodeSend() {
        return verifyCodeSend;
    }

    public void setVerifyCodeSend(boolean verifyCodeSend) {
        this.verifyCodeSend = verifyCodeSend;
    }
}
