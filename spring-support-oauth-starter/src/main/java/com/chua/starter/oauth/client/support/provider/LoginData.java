package com.chua.starter.oauth.client.support.provider;

import com.chua.starter.common.support.annotations.RequestParamMapping;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 登录信息
 *
 * @author CH
 * @since 4.0.0
 */
@Data
@Schema(description = "登录信息")
public class LoginData {

    /**
     * 账号
     */
    @Schema(description = "账号/微信code/微信openId")
    /**
     * 用户名
    */
    private String username;

    /**
     * 密码
     */
    @Schema(description = "密码(md5加密)/微信getphonenumber(code)")
    /**
     * 密码
    */
    private String password;
    /**
     * 校验码
     */
    @Schema(description = "校验码; 由服务器决定是否必填")
    @RequestParamMapping(name = {"verifyCode", "verifyCodeKey"})
    /**
     * 验证代码密钥
    */
    private String verifyCodeKey;
    /**
     * 校验码
     */
    @Schema(description = "校验码标识, 非必填")
    /**
     * 验证代码ulid
    */
    private String verifyCodeUlid;
    /**
     * 图形验证码标识（服务端签发，用于从答案存储取正确答案）。
     *
     * <p>与 {@link #securityCode} 配套：客户端回传标识 + 用户输入，服务端据此校验；
     * 旧字段 {@link #verifyCodeKey}（直接回传答案）仅作兼容。</p>
     */
    @Schema(description = "图形验证码标识, 由 /v1/captcha 或 /v2/captcha 下发")
    private String codeKey;
    /**
     * 用户输入的图形验证码。
     */
    @Schema(description = "用户输入的图形验证码")
    private String securityCode;
    /**
     * 登录类型
     */
    @Schema(description = "登录类型, 网页：WEB, 微信:WX, 后管: SYSTEM, 小程序: WX_MINI_APP, WX_MINI_APP_VISITOR等")
    /**
     * Login类型
    */
    private String loginType;


    /**
     * 账号类型
     */
    @Schema(description = "账号类型, 用于区分同一种登录方式")
    /**
     * 账户类型
    */
    private String accountType;


    /**
     * 租户标识
     */
    @Schema(description = "租户ID")
    /**
     * tenantid
    */
    private String tenantId;

    /**
     * 租户编码
     */
    @Schema(description = "租户编码")
    /**
     * Tenant代码
    */
    private String tenantCode;
    /**
     * 谷歌验证码
     */
    @Schema(description = "谷歌/其它验证码(2FA 动态码), 由服务器决定是否必填")
    /**
     * otp编码
    */
    private String otpCode;
    /**
     * 登录凭证
     */
    @Schema(description = "登录凭证(加密数据)")
    /**
     * wxencrypted数据
    */
    private String wxEncryptedData;

    /**
     * 登录凭证
     */
    @Schema(description = "登录凭证(Iv)")
    /**
     * WXIV
    */
    private String wxIv;


    /**
     * 登录凭证
     */
    @Schema(description = "登录凭证(会话Key)")
    /**
     * WX会话密钥
    */
    private String wxSessionKey;
}
