package com.chua.starter.captcha.support.provider;

import com.chua.common.support.annotation.Ignore;
import com.chua.common.support.constant.CaptchaConstant;
import com.chua.common.support.utils.IdUtils;
import com.chua.starter.captcha.support.captcha.CaptchaIssuer;
import com.chua.starter.captcha.support.properties.CaptchaProperties;
import com.chua.captcha.verify.CaptchaCodeStore;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 图形校验码端点（{@code plugin.captcha.context-path} 前缀，默认 {@code /v1/}）。
 *
 * <p>出题交给 {@link CaptchaIssuer}，答案存进 {@link CaptchaCodeStore}（key 回传客户端），
 * 校验交给 utils 验证门户（{@code Verifications} 的 graphical）。<b>答案绝不回传客户端</b>：
 * 旧实现的 {@code verifyCodeKey} 直接返回答案文本、响应头还带 Base64 答案，等于把答案交给浏览器，
 * 现在 {@code verifyCodeKey} 只是服务端签发的一次性标识。</p>
 *
 * <p>为兼容既有会话式校验，仍把答案写进 HTTP Session（旧客户端/统计登录路径在用），
 * 新调用方应使用 {@code verifyCodeKey + 用户输入} 的组合。</p>
 *
 * @author CH
 * @since 4.0.0
 */
@RestController
@Tag(name = "校验码")
@Ignore
@RequestMapping("${plugin.captcha.context-path:/v1/}")
@ConditionalOnProperty(prefix = CaptchaProperties.PRE, name = "enable", havingValue = "true", matchIfMissing = false)
public class CaptchaProvider {

    /** 日志 */
    private static final Logger log = LoggerFactory.getLogger(CaptchaProvider.class);

    @Autowired
    private CaptchaProperties captchaProperties;

    @Autowired
    private CaptchaIssuer captchaIssuer;

    @Autowired
    private CaptchaCodeStore captchaCodeStore;

    /**
     * 以 JPEG 图片返回验证码（答案不出现在任何响应头/响应体）。
     *
     * @param request  HTTP 请求
     * @param response HTTP 响应
     */
    @Operation(summary = "获取验证码")
    @GetMapping("captcha.jpg")
    public void captcha(HttpServletRequest request, HttpServletResponse response) {
        try {
            CaptchaIssuer.IssuedCaptcha issued = captchaIssuer.issue();
            String key = saveAnswer(request, issued.text());
            response.setDateHeader("Expires", 0);
            response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
            response.addHeader("Cache-Control", "post-check=0, pre-check=0");
            response.setHeader("Pragma", "no-cache");
            response.setContentType("image/png");
            response.setHeader("Access-Control-Captcha-Key", key);
            ServletOutputStream out = response.getOutputStream();
            String base64 = issued.base64();
            // IssuedCaptcha 只给 Base64，这里解码成字节直接写图片流
            out.write(java.util.Base64.getDecoder().decode(stripDataUrlPrefix(base64)));
            out.flush();
        } catch (Exception e) {
            log.error("生成验证码失败", e);
        }
    }

    /**
     * 以 Base64 返回验证码图片，并给出服务端签发的验证码标识。
     *
     * @param request  HTTP 请求
     * @param response HTTP 响应
     * @return 图片与标识
     */
    @Operation(summary = "获取验证码")
    @GetMapping("captcha")
    public CaptchaResult captchaBase64(HttpServletRequest request, HttpServletResponse response) {
        CaptchaIssuer.IssuedCaptcha issued = captchaIssuer.issue();
        String key = saveAnswer(request, issued.text());
        CaptchaResult captchaResult = new CaptchaResult();
        captchaResult.setVerifyCodeBase64(issued.base64());
        captchaResult.setVerifyCodeKey(key);
        return captchaResult;
    }

    /**
     * 保存答案并返回标识：同时写共享存储（新链路）与会话（兼容旧链路）。
     *
     * @param request 请求
     * @param answer  答案文本
     * @return 验证码标识
     */
    private String saveAnswer(HttpServletRequest request, String answer) {
        String key = IdUtils.simpleUuid();
        long ttlMillis = Math.max(0, captchaProperties.getTtl()) * 1000L;
        captchaCodeStore.save(key, answer, ttlMillis);
        HttpSession session = request.getSession();
        session.setAttribute(CaptchaConstant.CAPTCHA_SESSION_KEY, answer);
        return key;
    }

    /**
     * 去掉 Base64 的 data URI 前缀（easy-captcha 返回 {@code data:image/png;base64,...}）。
     *
     * @param base64 Base64 或 data URI
     * @return 纯 Base64
     */
    private static String stripDataUrlPrefix(String base64) {
        int index = base64 == null ? -1 : base64.indexOf("base64,");
        return index >= 0 ? base64.substring(index + 7) : base64;
    }

    /**
     * 验证码响应对象。
     *
     * @author haoxr
     * @since 2023/03/24
     */
    public static class CaptchaResult {
        /** 验证码标识（服务端签发的 key，不是答案） */
        private String verifyCodeKey;
        /** 验证码图片（Base64，可直接放进 img src） */
        private String verifyCodeBase64;

        public String getVerifyCodeKey() {
            return verifyCodeKey;
        }

        public void setVerifyCodeKey(String verifyCodeKey) {
            this.verifyCodeKey = verifyCodeKey;
        }

        public String getVerifyCodeBase64() {
            return verifyCodeBase64;
        }

        public void setVerifyCodeBase64(String verifyCodeBase64) {
            this.verifyCodeBase64 = verifyCodeBase64;
        }
    }

    /**
     * 获取 captcha 属性。
     *
     * @return captchaProperties
     */
    public CaptchaProperties getCaptchaProperties() {
        return captchaProperties;
    }

    /**
     * 设置 captcha 属性。
     *
     * @param captchaProperties 属性
     */
    public void setCaptchaProperties(CaptchaProperties captchaProperties) {
        this.captchaProperties = captchaProperties;
    }
}
