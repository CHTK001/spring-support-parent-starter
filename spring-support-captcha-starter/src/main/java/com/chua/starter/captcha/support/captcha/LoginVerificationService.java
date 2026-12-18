package com.chua.starter.captcha.support.captcha;

import com.chua.captcha.verify.CaptchaCodeStore;
import com.chua.captcha.verify.CaptchaVerifyResult;
import com.chua.captcha.verify.VerificationConfig;
import com.chua.captcha.verify.VerificationRequest;
import com.chua.captcha.verify.Verifications;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Map;

/**
 * 登录验证统一服务（spring 侧薄适配）。
 *
 * <p>把图形验证码、动态口令（TOTP）与第三方人机验证收口到一个 Bean：
 * 登录、二次认证等业务点只注入本服务，不再各自持有图形验证码存储、TOTP 算法或服务商实现。
 * 真正的校验逻辑在 utils 验证门户 {@link Verifications}。</p>
 *
 * @author CH
 * @since 4.0.0
 */
public class LoginVerificationService {

    private final ObjectProvider<CaptchaCodeStore> stores;
    private final ThirdPartyCaptchaService thirdParty;

    /** 运行期解析出的答案存储（宿主的 @Primary 实现优先） */
    private volatile CaptchaCodeStore resolvedStore;

    public LoginVerificationService(ObjectProvider<CaptchaCodeStore> stores, ThirdPartyCaptchaService thirdParty) {
        this.stores = stores;
        this.thirdParty = thirdParty;
    }

    /**
     * 图形验证码校验：key 取服务端签发的答案，与用户输入比对，通过后删除答案。
     *
     * @param key  服务端签发的验证码标识
     * @param code 用户输入的验证码
     * @return 校验结果
     */
    public CaptchaVerifyResult verifyGraphical(String key, String code) {
        return Verifications.verify("graphical", VerificationRequest.graphical(key, code), config());
    }

    /**
     * 动态口令（TOTP）校验。
     *
     * @param secret 用户绑定的 Base32 密钥
     * @param code   用户输入的 6 位码
     * @return 校验结果
     */
    public CaptchaVerifyResult verifyTotp(String secret, String code) {
        return Verifications.verify("totp", VerificationRequest.totp(secret, code),
                VerificationConfig.of(Map.of(), store()));
    }

    /**
     * 第三方人机验证校验：凭证从请求头取，服务商密钥来自 {@code plugin.captcha.third-party.*}。
     *
     * @param request HTTP 请求
     * @return 校验结果；未接入时返回成功（不拦截）
     */
    public CaptchaVerifyResult verifyThirdParty(HttpServletRequest request) {
        if (thirdParty == null) {
            return CaptchaVerifyResult.ok("third-party", "DISABLED", "未接入第三方人机验证");
        }
        return thirdParty.verify(request);
    }

    /**
     * 当前生效的答案存储（签发端点保存答案时用）：宿主的 {@code @Primary} 实现优先。
     *
     * @return 存储；宿主没有任何捕获时返回 null
     */
    public CaptchaCodeStore store() {
        CaptchaCodeStore current = resolvedStore;
        if (current == null) {
            current = stores == null ? null : stores.getIfAvailable();
            resolvedStore = current;
        }
        return current;
    }

    private VerificationConfig config() {
        return VerificationConfig.of(Map.of(), store());
    }
}
