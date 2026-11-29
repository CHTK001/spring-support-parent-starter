package com.chua.starter.account.channel.service;

/**
 * 渠道目录的平台访问校验契约，配置读取与密钥校验由宿主能力提供。
 *
 * <p>未安装校验实现时视为未配置平台门禁；安装多个实现时须全部放行。
 * 实现应对未配置访问控制的平台返回 {@code true}。</p>
 *
 * @author CH
 */
public interface AccountChannelPlatformAccess {

    /** 本地推理平台标识。 */
    String PLATFORM_ONNX = "onnx";
    /** 浏览器推理平台标识。 */
    String PLATFORM_WEB = "web";
    /** 本地推理平台密钥请求头。 */
    String HEADER_ONNX_APP_KEY = "X-Onnx-App-Key";
    /** 浏览器推理平台密钥请求头。 */
    String HEADER_WEB_APP_KEY = "X-Web-App-Key";

    /**
     * 校验请求携带的平台访问密钥。
     *
     * @param platform 平台标识
     * @param key 请求密钥，可为空
     * @return 是否允许访问
     */
    boolean verify(String platform, String key);
}
