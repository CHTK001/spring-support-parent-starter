package com.chua.starter.common.support.api.hotupdate;

import com.chua.common.support.spi.annotations.Spi;

/**
 * 热更新配置解析转化器 SPI：把原始配置文本转成归一键值并做合法性校验。
 *
 * <p>{@link #parse} 只转不落盘；{@link #validate} 在落盘前调用，
 * 拒绝时返回原因供前端拦截。默认实现走策略中心的归一与模块校验
 * （见 {@code PolicyCenter.validate}），业务自定义解析以 {@code @Spi} 名注册。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Spi("hotupdate-parser")
public interface HotUpdateConfigParser {

    /**
     * SPI 名（索引与按名取用共用）。
     */
    String SPI_NAME = "hotupdate-parser";

    /**
     * 解析：原始键值 → 归一资源。
     *
     * @param assetId 更新资源标识
     * @param raw     原始键值（值可为字符串/布尔/数字/列表）
     * @param traceId 串联标识（可空）
     * @return 归一后的配置资源
     */
    HotUpdateConfigAsset parse(String assetId, java.util.Map<String, Object> raw, String traceId);

    /**
     * 校验：只判合法性，不落盘、不应用。
     *
     * @param asset   已解析资源
     * @return 校验结果（true 表示可继续落盘与刷新）
     */
    HotUpdateState validate(HotUpdateConfigAsset asset);
}
