package com.chua.starter.account.channel.credit;

import com.chua.common.support.spi.annotations.Spi;

/**
 * Qoder 国内版（{@code qoder.cn}）积分 / 额度查询实现。
 *
 * <p>与国际版同一套协议，只换 OpenAPI 站点与渠道标识。</p>
 *
 * @since 4.0.0.52
 * @author CH
 */
@Spi("qoder-cn")
public class QoderCnCreditQueryProvider extends QoderCreditQueryProvider {

    /**
     * 渠道标识
     */
    static final String CHANNEL = "qoder-cn";

    /**
     * 国内版 OpenAPI 站点
     */
    static final String CN_OPEN_API_BASE = "https://openapi.qoder.com.cn";

    /**
     * 构造国内版实现。
     */
    public QoderCnCreditQueryProvider() {
        super(CHANNEL, CN_OPEN_API_BASE);
    }
}
