package com.chua.starter.account.channel.support;

import com.chua.starter.account.common.ApiErrorCode;
import com.chua.starter.account.common.ApiException;

/**
 * 渠道管理入口的输入与可见性校验异常。
 *
 * <p>与底层资产服务异常区分，允许宿主保留管理接口已有的响应契约。
 * 账号模块独立使用时仍由统一账号异常处理器解释。</p>
 *
 * @author CH
 */
public class ChannelManagementException extends ApiException {

    /**
     * 创建管理校验异常。
     *
     * @param errorCode 业务错误码
     * @param message 校验信息
     */
    public ChannelManagementException(ApiErrorCode errorCode, String message) {
        super(errorCode, message);
    }
}
