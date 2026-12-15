package com.chua.starter.common.support.api.hotupdate;

import com.chua.common.support.spi.annotations.Spi;

/**
 * 热更新刷新器 SPI：把已校验的配置资源真正落到运行时对象。
 *
 * <p>实现必须如实回 requiresRestart：装配期项（线程池规模、协议地址等）
 * 只保存不伪装已生效。setting 域统一走
 * {@code SettingHotUpdateRefresher}（只经 {@code GlobalSettingFactory.set}），
 * 不再在业务里直调 {@code Upgrade}。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Spi("hotupdate-refresher")
public interface HotUpdateRefresher {

    /**
     * SPI 名（索引与按名取用共用）。
     */
    String SPI_NAME = "hotupdate-refresher";

    /**
     * 是否接受该资源（按 assetId 前缀/模块键路由）。
     *
     * @param assetId 更新资源标识
     * @return true 表示本刷新器处理
     */
    boolean supports(String assetId);

    /**
     * 刷新：落运行时并回执。
     *
     * @param asset 已校验的配置资源
     * @return 刷新状态（已生效 / 需重启 / 失败）
     */
    HotUpdateState refresh(HotUpdateConfigAsset asset);
}
