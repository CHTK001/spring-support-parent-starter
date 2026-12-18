package com.chua.starter.captcha.support.captcha;

import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.utils.RandomUtils;
import com.chua.starter.captcha.support.constant.CaptchaTypeEnum;
import com.chua.starter.captcha.support.properties.CaptchaProperties;
import com.chua.starter.captcha.support.provider.CaptchaGenerator;
import com.wf.captcha.base.Captcha;

/**
 * 图形验证码签发：按 {@code plugin.captcha.*} 的形态与尺寸生成一张验证码。
 *
 * <p>登录页（{@code /v1/captcha} 与 {@code /v2/captcha}）都从这里出题，避免两处各写一份
 * 「按类型 new 某个 Captcha」的 switch；具体形态由 utils/spring 侧注册的
 * {@link CaptchaGenerator} SPI 提供。</p>
 *
 * <p>只负责生成，不负责保存与校验：答案保存与比对归 {@link CaptchaCodeStore} 与
 * utils 验证门户（{@code Verifications}）。</p>
 *
 * @author CH
 * @since 4.0.0
 */
public class CaptchaIssuer {

    private final CaptchaProperties properties;

    public CaptchaIssuer(CaptchaProperties properties) {
        this.properties = properties;
    }

    /**
     * 按配置签发一张验证码（RANDOM 时随机类型，长度按类型调整）。
     *
     * @return 签发结果（答案文本 + Base64 图片）
     */
    public IssuedCaptcha issue() {
        CaptchaTypeEnum configured = properties.getType();
        int length = 4;
        if (configured == CaptchaTypeEnum.CHINESE || configured == CaptchaTypeEnum.CHINESE_GIF) {
            length = RandomUtils.randomInt(4, 5);
        } else if (configured == CaptchaTypeEnum.ARITHMETIC) {
            length = RandomUtils.randomInt(2, 3);
        }
        CaptchaTypeEnum actual = configured == CaptchaTypeEnum.RANDOM
                ? RandomUtils.randomEnum(CaptchaTypeEnum.class)
                : configured;
        return issue(actual, length);
    }

    /**
     * 指定类型与长度签发。
     *
     * @param type   验证码类型
     * @param length 文本长度
     * @return 签发结果
     */
    public IssuedCaptcha issue(CaptchaTypeEnum type, int length) {
        Captcha captcha = create(type, length);
        return new IssuedCaptcha(captcha.text(), captcha.toBase64());
    }

    /**
     * 按类型由 SPI 创建验证码实例。
     *
     * @param type   类型
     * @param length 文本长度
     * @return 验证码实例
     */
    private Captcha create(CaptchaTypeEnum type, int length) {
        String spiName = type.name().toLowerCase();
        CaptchaGenerator generator = ServiceProvider.of(CaptchaGenerator.class).getExtension(spiName);
        if (generator == null) {
            throw new IllegalStateException("验证码配置信息错误！不支持的类型: " + spiName);
        }
        return generator.create(properties.getWidth(), properties.getHeight(), length);
    }

    /**
     * 签发结果。
     *
     * @param text   答案文本（只在服务端流转，绝不回传客户端）
     * @param base64 图片（Base64，可直接放进 img src）
     */
    public record IssuedCaptcha(String text, String base64) {
    }
}
